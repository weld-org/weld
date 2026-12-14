/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */
package org.kde.kdeconnect.plugins.clipboard

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.os.Parcel
import android.os.SystemClock
import android.util.Log
import androidx.core.content.getSystemService
import org.kde.kdeconnect_tp.BuildConfig
import java.io.BufferedReader
import java.io.InputStreamReader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Runs as the shell user (uid 2000) once Shizuku starts it: shell has unrestricted log access,
 * which this app can't be granted directly on Android 10+ without the user manually running
 * `adb shell pm grant ... READ_LOGS`.
 *
 * By default this does *not* read the clipboard itself: it just watches logcat for the same
 * "clipboard access denied" line the existing READ_LOGS fallback already parses, and reports back
 * that something changed. [ClipboardListener] then does the actual read, through the existing
 * [ClipboardFloatingActivity] focus-steal trick - the same mechanism the READ_LOGS fallback uses,
 * verified working end-to-end on device (requires the app to hold SYSTEM_ALERT_WINDOW, or
 * Android's Background Activity Launch restrictions block it).
 *
 * directRead (on by default, see start()): read the clipboard directly from here instead,
 * skipping that focus-steal trick and the keyboard flicker it causes.
 *
 * Weld hardening - two independent ways of noticing a copy, either one enough on its own:
 *  1. the logcat line above (the original way);
 *  2. a clipboard-change listener registered with the clipboard service in the shell's own name
 *     (see registerClipListener). An earlier attempt through ClipboardManager was never notified
 *     because it carried Weld's package name, the same mistake that broke the direct read.
 * Both fire for the same copy, so triggers within [TRIGGER_DEBOUNCE_MS] count once. If Android
 * ever drops the log line, or stops notifying listeners, the other keeps sync working; [health]
 * tells the app which ones work, so it can say so when both are gone instead of failing silently.
 * The clipboard service itself is reached two ways as well (see clipboardService).
 *
 * Constructor must stay public and no-arg, OR public and taking a single Context: Shizuku
 * instantiates this class by reflection and supports either shape.
 */
class ClipboardMonitorUserService() : IClipboardMonitorService.Stub() {

    // Only populated when Shizuku instantiates via the Context constructor - directRead silently
    // can't do anything without it (falls back to signal-only; see runLoop).
    private var context: Context? = null

    init {
        // Also runs when the Context constructor below delegates to this one via this() - so
        // "Context constructor used" logged right after this is what confirms Shizuku actually
        // took that path, not this line alone.
        Log.d(TAG, "ClipboardMonitorUserService constructed")
    }

    constructor(context: Context) : this() {
        Log.d(TAG, "Context constructor used")
        this.context = context
    }

    private val lock = Any()
    private var worker: Thread? = null
    private var process: Process? = null
    private var callback: IClipboardMonitorCallback? = null
    @Volatile private var directRead = false
    @Volatile private var logWatcherRunning = false
    @Volatile private var listenerRegistered = false
    @Volatile private var directReadFailing = false
    @Volatile private var appInFront = false
    @Volatile private var sharingOff = false
    private var lastTriggerAt = 0L
    // Reads and callbacks happen here, off the binder thread the listener is called on.
    private val triggerExecutor = Executors.newSingleThreadExecutor()

    /** Called by the clipboard service on a change, as IOnPrimaryClipChangedListener (a hidden
     * interface, hence a raw Binder: its only call, dispatchPrimaryClipChanged, is the first
     * transaction code). */
    private val clipListener = object : Binder() {
        init {
            attachInterface(null, LISTENER_DESCRIPTOR)
        }

        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code == FIRST_CALL_TRANSACTION) {
                onTrigger(SOURCE_LISTENER)
                return true
            }
            return super.onTransact(code, data, reply, flags)
        }
    }

    override fun start(callback: IClipboardMonitorCallback?, directRead: Boolean) {
        synchronized(lock) {
            this.callback = callback
            this.directRead = directRead

            val existing = worker
            if (existing != null && existing.isAlive) {
                Log.d(TAG, "start(): already running")
                return
            }

            worker = Thread({ runLoop() }, "kdeconnect-clipboard-monitor").apply {
                isDaemon = true
                start()
            }
            registerClipListener()
        }
    }

    override fun stop() {
        synchronized(lock) {
            try {
                worker?.interrupt()
            } catch (_: Throwable) {
            }
            try {
                process?.destroy()
            } catch (_: Throwable) {
            }
            worker = null
            process = null
            callback = null
            unregisterClipListener()
        }
    }

    override fun setAppState(appInFront: Boolean, sharingOff: Boolean) {
        this.appInFront = appInFront
        this.sharingOff = sharingOff
        Log.d(TAG, "App state: inFront=$appInFront sharingOff=$sharingOff")
    }

    override fun health(): Int {
        var bits = 0
        if (logWatcherRunning) bits = bits or HEALTH_LOG_WATCHER
        if (listenerRegistered) bits = bits or HEALTH_LISTENER
        if (directRead && directReadFailing) bits = bits or HEALTH_DIRECT_READ_FAILING
        return bits
    }

    /** One copy, whichever way it was noticed (both usually are): read it if enabled and tell
     * the app - once. */
    private fun onTrigger(source: String) {
        // Nothing to share, or (listener only) Weld is in front and reads the copy itself: no
        // read, so no "Shell pasted from your clipboard" notice for nothing.
        if (sharingOff || (source == SOURCE_LISTENER && appInFront)) return
        synchronized(lock) {
            val now = SystemClock.elapsedRealtime()
            if (now - lastTriggerAt < TRIGGER_DEBOUNCE_MS) {
                Log.d(TAG, "Clipboard change also noticed via $source (same change)")
                return
            }
            lastTriggerAt = now
        }
        Log.d(TAG, "Clipboard change noticed via $source")
        triggerExecutor.execute {
            try {
                // Weld's own write (what a PC sent): Weld ignores it anyway, and reading it would
                // only show Android's "Shell pasted" notice for every copy from a PC.
                if (isWeldsOwnWrite()) {
                    Log.d(TAG, "Clipboard change is Weld's own write, not read")
                    return@execute
                }
                callback?.onClipboardChanged(readClipDataIfEnabled())
            } catch (t: Throwable) {
                Log.w(TAG, "Callback delivery failed", t)
            }
        }
    }

    private fun registerClipListener() {
        if (listenerRegistered) return
        try {
            callClipboard("addPrimaryClipChangedListener", listenerProxy())
            listenerRegistered = true
            Log.i(TAG, "Clipboard listener registered as $SHELL_PACKAGE")
        } catch (t: Throwable) {
            Log.w(TAG, "Clipboard listener not available, relying on the log watcher", t)
        }
    }

    private fun unregisterClipListener() {
        if (!listenerRegistered) return
        listenerRegistered = false
        try {
            callClipboard("removePrimaryClipChangedListener", listenerProxy())
        } catch (t: Throwable) {
            Log.w(TAG, "Removing the clipboard listener failed", t)
        }
    }

    /** [clipListener] wrapped as the IOnPrimaryClipChangedListener the service's methods take. */
    private fun listenerProxy(): Any =
        Class.forName("$LISTENER_DESCRIPTOR\$Stub")
            .getMethod("asInterface", IBinder::class.java)
            .invoke(null, clipListener)!!

    override fun destroy() {
        Log.d(TAG, "destroy()")
        stop()
        System.exit(0)
    }

    /**
     * Whether the clipboard holds what Weld itself put there, told by [EXTRA_OWN_WRITE] on its
     * description - which, unlike the clip itself, can be looked at without Android announcing
     * a read.
     */
    private fun isWeldsOwnWrite(): Boolean = try {
        val description = callClipboard("getPrimaryClipDescription") as ClipDescription?
        description?.extras?.getBoolean(EXTRA_OWN_WRITE, false) == true
    } catch (t: Throwable) {
        Log.w(TAG, "Couldn't look at the clipboard's description", t)
        false
    }

    /** Null whenever directRead is off (the default), or on but unable to actually read (no
     * Context, or the read itself failed/returned nothing) - callers fall back to the old
     * signal-only behavior in either case, exactly as if this feature didn't exist. */
    private fun readClipDataIfEnabled(): ClipData? {
        if (!directRead) return null
        return try {
            val clip = callClipboard("getPrimaryClip") as ClipData?
            Log.d(TAG, "readClipDataIfEnabled: direct read ${if (clip != null) "succeeded" else "returned null"}")
            directReadFailing = false
            clip
        } catch (t: Throwable) {
            Log.w(TAG, "Direct clipboard read failed", t)
            directReadFailing = true
            null
        }
    }

    /**
     * Calls the clipboard service in the shell's own name. Through a normal ClipboardManager the
     * call carries the Context's package - Weld's, even from a Context created for another
     * package - and the system rejects Weld's package from uid 2000 ("Package ... does not belong
     * to 2000"), which silently sent every read back to the focus-steal fallback (the keyboard
     * flicker). So this calls the service directly, naming com.android.shell - the package this
     * uid really is, which may read the clipboard in the background.
     *
     * The service methods' parameters have changed across Android versions (package; then also
     * an attribution tag; then also a device id), so they're filled by type rather than by
     * position: [first] for its own type (eg. the listener), the first String the package, other
     * Strings null, the first int the user id, other ints 0 (the default device).
     */
    private fun callClipboard(name: String, first: Any? = null): Any? {
        val service = clipboardService()
        val method = service.javaClass.methods.first { it.name == name }
        var firstGiven = first == null
        var packageGiven = false
        var userGiven = false
        val args: List<Any?> = method.parameterTypes.map<Class<*>, Any?> { type ->
            when {
                !firstGiven && type.isInstance(first) -> { firstGiven = true; first }
                type == String::class.java -> if (!packageGiven) { packageGiven = true; SHELL_PACKAGE } else null
                // UserHandle.hashCode() is its user id (getIdentifier() is hidden).
                type == Int::class.javaPrimitiveType -> if (!userGiven) { userGiven = true; android.os.Process.myUserHandle().hashCode() } else 0
                else -> null
            }
        }
        return method.invoke(service, *args.toTypedArray())
    }

    /** The clipboard service's binder interface: ClipboardManager's own handle to it if that
     * private field is still there, else straight from the system's service registry - so a
     * renamed field in some Android version doesn't take everything down with it. */
    private fun clipboardService(): Any {
        context?.getSystemService<ClipboardManager>()?.let { manager ->
            try {
                ClipboardManager::class.java.getDeclaredField("mService")
                    .apply { isAccessible = true }
                    .get(manager)
                    ?.let { return it }
            } catch (t: Throwable) {
                Log.w(TAG, "ClipboardManager.mService unavailable, using the service registry", t)
            }
        }
        val binder = Class.forName("android.os.ServiceManager")
            .getMethod("getService", String::class.java)
            .invoke(null, Context.CLIPBOARD_SERVICE) as IBinder
        return Class.forName("android.content.IClipboard\$Stub")
            .getMethod("asInterface", IBinder::class.java)
            .invoke(null, binder)!!
    }

    private fun runLoop() {
        while (!Thread.currentThread().isInterrupted) {
            var localProcess: Process? = null
            try {
                val timeStamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
                val logcatFilter = if (Build.VERSION.SDK_INT > Build.VERSION_CODES.VANILLA_ICE_CREAM) { "E ClipboardService" } else { "ClipboardService:E" }

                // This process already runs as shell (that's the whole point of being a Shizuku
                // UserService), so a plain ProcessBuilder here already has shell's log access -
                // no Shizuku API call needed from inside the service itself.
                localProcess = ProcessBuilder("logcat", "-T", timeStamp, logcatFilter, "*:S")
                    .redirectErrorStream(true)
                    .start()
                synchronized(lock) { process = localProcess }
                logWatcherRunning = true

                BufferedReader(InputStreamReader(localProcess.inputStream)).useLines { lines ->
                    for (line in lines) {
                        if (Thread.currentThread().isInterrupted) break
                        if (!line.contains(BuildConfig.APPLICATION_ID)) continue
                        onTrigger("log")
                    }
                }

                try {
                    localProcess.waitFor()
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                }
            } catch (t: Throwable) {
                Log.w(TAG, "runLoop() failure", t)
            } finally {
                logWatcherRunning = false
                try {
                    localProcess?.destroy()
                } catch (_: Throwable) {
                }
                synchronized(lock) {
                    if (process === localProcess) {
                        process = null
                    }
                }
            }

            // logcat exiting (crash, log buffer rotation, etc.) isn't fatal: wait a moment and
            // restart the watcher, as long as nobody called stop()/destroy() in the meantime.
            if (!Thread.currentThread().isInterrupted) {
                try {
                    Thread.sleep(1000)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                }
            }
        }
    }

    companion object {
        /** Marks clipboard writes Weld makes itself (from a PC), see isWeldsOwnWrite. */
        const val EXTRA_OWN_WRITE = "dev.weld.own_write"
        private const val TAG = "KdeClipBridge"
        private const val SHELL_PACKAGE = "com.android.shell"
        private const val LISTENER_DESCRIPTOR = "android.content.IOnPrimaryClipChangedListener"
        private const val TRIGGER_DEBOUNCE_MS = 400L
        private const val SOURCE_LISTENER = "listener"

        const val HEALTH_LOG_WATCHER = 1
        const val HEALTH_LISTENER = 2
        const val HEALTH_DIRECT_READ_FAILING = 4
    }
}
