/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */
package org.kde.kdeconnect.plugins.clipboard

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.util.Log
import androidx.core.content.getSystemService
import org.kde.kdeconnect_tp.BuildConfig
import java.io.BufferedReader
import java.io.InputStreamReader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
 * Experimental opt-in (directRead, see start()): read the clipboard directly from here instead,
 * skipping that focus-steal trick and the keyboard flicker it causes. A variant that instead
 * registered a ClipboardManager.OnPrimaryClipChangedListener directly from this shell-uid process
 * was tried first and verified not to work on this Android version: shell's exemption from the
 * "app not in focus" denial applies to direct getPrimaryClip() reads but not to listener delivery
 * - the listener registered fine and was simply never notified. A one-shot read triggered by the
 * same logcat signal (what this does instead) is a different code path and does work.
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
        }
    }

    override fun destroy() {
        Log.d(TAG, "destroy()")
        stop()
        System.exit(0)
    }

    /** Null whenever directRead is off (the default), or on but unable to actually read (no
     * Context, or the read itself failed/returned nothing) - callers fall back to the old
     * signal-only behavior in either case, exactly as if this feature didn't exist. */
    private fun readClipDataIfEnabled(): ClipData? {
        if (!directRead) return null
        val ctx = context
        if (ctx == null) {
            Log.w(TAG, "readClipDataIfEnabled: directRead on but no Context (Shizuku used the no-arg constructor)")
            return null
        }
        return try {
            val clip = readAsShell(ctx)
            Log.d(TAG, "readClipDataIfEnabled: direct read ${if (clip != null) "succeeded" else "returned null"}")
            clip
        } catch (t: Throwable) {
            Log.w(TAG, "Direct clipboard read failed", t)
            null
        }
    }

    /**
     * Reads the clipboard in the shell's own name. Through a normal ClipboardManager the read
     * carries the Context's package - Weld's, even from a Context created for another package -
     * and the system rejects Weld's package from uid 2000 ("Package ... does not belong to
     * 2000"), which silently sent every read back to the focus-steal fallback (the keyboard
     * flicker). So this calls the clipboard service directly, naming com.android.shell - the
     * package this uid really is, which may read in the background.
     *
     * The service method's parameters have changed across Android versions (package; then also
     * an attribution tag; then also a device id), so they're filled by type rather than by
     * position: the first String is the package, other Strings null, the first int the user id,
     * other ints 0 (the default device).
     */
    private fun readAsShell(ctx: Context): ClipData? {
        val manager = ctx.getSystemService<ClipboardManager>() ?: return null
        val service = ClipboardManager::class.java.getDeclaredField("mService")
            .apply { isAccessible = true }
            .get(manager) ?: return null
        val method = service.javaClass.methods.first { it.name == "getPrimaryClip" }
        var packageGiven = false
        var userGiven = false
        val args: List<Any?> = method.parameterTypes.map<Class<*>, Any?> { type ->
            when (type) {
                String::class.java -> if (!packageGiven) { packageGiven = true; SHELL_PACKAGE } else null
                // UserHandle.hashCode() is its user id (getIdentifier() is hidden).
                Int::class.javaPrimitiveType -> if (!userGiven) { userGiven = true; android.os.Process.myUserHandle().hashCode() } else 0
                else -> null
            }
        }
        return method.invoke(service, *args.toTypedArray()) as ClipData?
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

                BufferedReader(InputStreamReader(localProcess.inputStream)).useLines { lines ->
                    for (line in lines) {
                        if (Thread.currentThread().isInterrupted) break
                        if (!line.contains(BuildConfig.APPLICATION_ID)) continue
                        try {
                            callback?.onClipboardChanged(readClipDataIfEnabled())
                        } catch (t: Throwable) {
                            Log.w(TAG, "Callback delivery failed", t)
                        }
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
        private const val TAG = "KdeClipBridge"
        private const val SHELL_PACKAGE = "com.android.shell"
    }
}
