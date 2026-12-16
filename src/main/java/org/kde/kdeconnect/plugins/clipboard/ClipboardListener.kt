/*
 * SPDX-FileCopyrightText: 2014 Albert Vaca Cintora <albertvaka@gmail.com>
 * SPDX-FileCopyrightText: 2021 Ilmaz Gumerov <ilmaz1309@gmail.com>
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */
package org.kde.kdeconnect.plugins.clipboard

import android.Manifest
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.service.quicksettings.TileService
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.content.getSystemService
import androidx.preference.PreferenceManager
import org.kde.kdeconnect.KdeConnect
import org.kde.kdeconnect.helpers.ThreadHelper
import org.kde.kdeconnect.plugins.Plugin
import org.kde.kdeconnect_tp.BuildConfig
import org.kde.kdeconnect_tp.R
import rikka.shizuku.Shizuku
import java.io.BufferedReader
import java.io.InputStreamReader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ClipboardListener {
    enum class ClipboardContentType {
        Text,
        Password,
    }

    interface ClipboardObserver {
        fun clipboardChanged(content: String, contentType: ClipboardContentType)

        /** Weld: an image or other file was copied (see [WeldClipboardFiles]). */
        fun clipboardFileChanged(file: java.io.File, filename: String, contentType: ClipboardContentType) {}
    }

    private val observers: HashSet<ClipboardObserver> = HashSet()

    private val context: Context
    var currentContent: String? = null
        private set
    var currentContentType: ClipboardContentType = ClipboardContentType.Text
        private set
    var updateTimestamp: Long = 0
        private set

    private lateinit var cm: ClipboardManager

    private val mainHandler = Handler(Looper.getMainLooper())
    private val shizukuMonitorLock = Any()
    private var shizukuService: IClipboardMonitorService? = null
    private var shizukuBindingInFlight = false
    private var shizukuPermissionRequestPending = false
    private val shizukuRetryBackoff = ClipboardMonitorRetryBackoff()
    // Weld's built-in method (no Shizuku): a start through Wireless debugging is under way, and
    // why the last one failed, for the status line.
    private var builtInStartInFlight = false
    @Volatile private var builtInFailure: BuiltInClipboardMonitor.Failure? = null
    private var wifiCallback: ConnectivityManager.NetworkCallback? = null

    // Invoked on the shell-side ClipboardMonitorUserService's binder thread, so hop back onto the
    // main thread before touching Activity/Context APIs. clip is null unless the experimental
    // direct-read preference was on at the time the shell process checked it - see
    // ClipboardMonitorUserService.runLoop and isShizukuDirectReadPreferenceEnabled below.
    private val shizukuMonitorCallback = object : IClipboardMonitorCallback.Stub() {
        override fun onClipboardChanged(clip: ClipData?) {
            mainHandler.post {
                if (!isAnyDeviceClipboardEnabled(context)) {
                    // Nothing would be done with this content anyway (every device has clipboard
                    // sharing paused), so don't even read it - this was the real cause of
                    // "flickers/shows the OS paste indicator even though nothing gets shared":
                    // the per-device toggles in the devices popup only ever gated whether a
                    // device *received* content, never whether this local read happened at all,
                    // which is what actually triggers the flicker/indicator, independent of the
                    // per-device state that's supposed to look like it's in control of this.
                    Log.d(TAG, "onClipboardChanged: skipped, no device has clipboard sharing enabled")
                    updateShellWatcherState() // so it stops reading (and Android notifying) at all
                    return@post
                }
                if (clip != null && isShizukuDirectReadPreferenceEnabled(context)) {
                    onClipboardChangedWithContent(clip)
                } else if (isRecentOwnWrite()) {
                    // The signal was our own write of text from the PC (see setText): nothing to
                    // read, and the fallback read below is what makes the keyboard flicker.
                    Log.d(TAG, "onClipboardChanged: signal skipped, our own write")
                } else {
                    context.startActivity(ClipboardFloatingActivity.getIntent(context, false))
                }
            }
        }
    }

    private val shizukuUserServiceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            synchronized(shizukuMonitorLock) { shizukuBindingInFlight = false }
            if (binder == null || !binder.pingBinder()) {
                Log.w(TAG, "Shizuku user service connected with a dead binder")
                return
            }
            try {
                val service = IClipboardMonitorService.Stub.asInterface(binder)
                service.start(shizukuMonitorCallback, isShizukuDirectReadPreferenceEnabled(context))
                synchronized(shizukuMonitorLock) { shizukuService = service }
                updateShellWatcherState()
                shizukuRetryBackoff.reset()
                Log.i(TAG, "Shizuku clipboard monitor started")
                notifyTileStateMayHaveChanged()
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to start Shizuku clipboard monitor", t)
                synchronized(shizukuMonitorLock) { shizukuService = null }
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            synchronized(shizukuMonitorLock) {
                shizukuService = null
                shizukuBindingInFlight = false
            }
            Log.w(TAG, "Shizuku user service disconnected")
            notifyTileStateMayHaveChanged()
            if (isShizukuSyncPreferenceEnabled(context)) {
                scheduleShizukuRestart()
            }
        }
    }

    private val shizukuRestartRunnable = Runnable {
        if (!isShizukuSyncPreferenceEnabled(context)) return@Runnable
        if (usesBuiltIn()) {
            startBuiltInMonitor()
        } else if (isShizukuAvailableAndAuthorized()) {
            startShizukuClipboardMonitor()
        }
    }

    // Sticky: fires immediately on registration if Shizuku's binder is already available,
    // which covers "toggle was already on from a previous session, Shizuku is already running".
    private val shizukuBinderReceivedListener = Shizuku.OnBinderReceivedListener {
        Log.i(TAG, "Shizuku binder received")
        shizukuRetryBackoff.reset()
        notifyTileStateMayHaveChanged()
        if (!isShizukuSyncPreferenceEnabled(context) || usesBuiltIn()) {
            return@OnBinderReceivedListener
        }
        if (isShizukuAvailableAndAuthorized()) {
            startShizukuClipboardMonitor()
        } else {
            requestShizukuPermission()
        }
    }

    private val shizukuBinderDeadListener = Shizuku.OnBinderDeadListener {
        Log.w(TAG, "Shizuku binder died")
        synchronized(shizukuMonitorLock) {
            shizukuService = null
            shizukuBindingInFlight = false
        }
        mainHandler.removeCallbacks(shizukuRestartRunnable)
        notifyTileStateMayHaveChanged()
    }

    /**
     * Pushes a refresh to ClipboardSyncTileService so a status change that happens asynchronously
     * - Shizuku's user service actually finishing its bind, a permission result arriving - doesn't
     * leave the tile showing stale state. Two paths, since neither alone is reliable: if the tile
     * is currently in an active listening session (panel open, instance alive), refresh it
     * directly - requestListeningState() was observed to NOT reliably re-deliver
     * onStartListening() in that case. requestListeningState() is kept as a best-effort nudge for
     * the tile-not-currently-listening case.
     */
    private fun notifyTileStateMayHaveChanged() {
        // Posted rather than run inline: some callers (eg. Shizuku's sticky binder-received
        // listener) can invoke this synchronously from surprising places - including, it turns
        // out, from inside ClipboardListener's own constructor. Posting guarantees this always
        // runs after the current call stack has fully unwound, never nested inside it.
        mainHandler.post {
            ClipboardSyncTileService.refreshIfListening()
            try {
                TileService.requestListeningState(context, ComponentName(context, ClipboardSyncTileService::class.java))
                Log.d(TAG, "requestListeningState called")
            } catch (t: Throwable) {
                // Best-effort: eg. thrown if no such tile has ever been added by the user.
                Log.w(TAG, "requestListeningState failed", t)
            }
        }
    }

    private constructor(ctx: Context) {
        context = ctx.applicationContext
        // Published before any further work: addBinderReceivedListenerSticky() below can invoke
        // its listener synchronously, mid-construction, if Shizuku's binder is already available.
        // That listener (indirectly, via the QS tile) calls back into instance() - if _instance
        // were only assigned after this constructor returns (as Companion.instance() used to do
        // alone), that reentrant call would see null and recursively construct a second
        // ClipboardListener, whose constructor would do the same, forever (observed as a real
        // infinite-recursion freeze on-device). Assigning here first makes instance() reentrant-safe.
        _instance = this
        Handler(Looper.getMainLooper()).post {
            cm = context.getSystemService<ClipboardManager>()!!
            cm.addPrimaryClipChangedListener { this.onClipboardChanged() }
            // Weld: tell the shell watcher when Weld comes to the front or leaves it.
            androidx.lifecycle.ProcessLifecycleOwner.get().lifecycle.addObserver(object : androidx.lifecycle.DefaultLifecycleObserver {
                override fun onStart(owner: androidx.lifecycle.LifecycleOwner) = updateShellWatcherState()
                override fun onStop(owner: androidx.lifecycle.LifecycleOwner) = updateShellWatcherState()
            })
            // Weld's built-in method starts here (eg. after a reboot); Shizuku's starts when its
            // binder arrives (see shizukuBinderReceivedListener).
            if (isShizukuSyncPreferenceEnabled(context) && usesBuiltIn()) armShizukuMonitor()
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // Specifically READ_LOGS, not ClipboardPlugin.canSyncAutomatically(): that function
            // also returns true when Shizuku is the active mechanism (by design, it answers "can
            // we auto-sync at all, by any means"), which made this old fallback thread run
            // redundantly alongside the dedicated Shizuku shell watcher any time Shizuku sync was
            // on - two independent watchers both reacting to the same signal, which is almost
            // certainly why phone <-> PC copies were producing repeated/duplicate flicker events.
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_LOGS) == PackageManager.PERMISSION_GRANTED) {
                ThreadHelper.runOnNewThread {
                    try {
                        val timeStamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
                        // Listen only ClipboardService errors after now
                        val logcatFilter = if (Build.VERSION.SDK_INT > Build.VERSION_CODES.VANILLA_ICE_CREAM) { "E ClipboardService" } else { "ClipboardService:E" }
                        val process = Runtime.getRuntime().exec(arrayOf<String>("logcat", "-T", timeStamp, logcatFilter, "*:S"))
                        val bufferedReader = BufferedReader(InputStreamReader(process.inputStream))
                        bufferedReader.forEachLine { line ->
                            if (line.contains(BuildConfig.APPLICATION_ID) && !isRecentOwnWrite()) {
                                context.startActivity(ClipboardFloatingActivity.getIntent(context, false))
                            }
                        }
                    } catch (_: Exception) { }
                }
            }

            // Shizuku path: independent of the READ_LOGS fallback above, gated by the user's
            // explicit "Sync automatically via Shizuku" toggle (ClipboardPlugin settings).
            try {
                Shizuku.addBinderDeadListener(shizukuBinderDeadListener)
                Shizuku.addBinderReceivedListenerSticky(shizukuBinderReceivedListener)
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to register Shizuku binder listeners", t)
            }
        }
    }

    fun registerObserver(observer: ClipboardObserver) {
        observers.add(observer)
    }

    fun removeObserver(observer: ClipboardObserver) {
        observers.remove(observer)
    }

    /**
     * Weld: true while observers are told about a copy the user explicitly asked to send (the
     * tile's or notification's "Send clipboard"), which reaches even devices with auto sync off.
     */
    @Volatile var isManualChange = false
        private set

    fun onClipboardChanged(manual: Boolean = false) {
        if (isRecentOwnWrite()) {
            // Android notifying us of our own setText() write (PC -> phone), not an external copy.
            Log.d(TAG, "onClipboardChanged: skipped, our own write")
            return
        }
        Log.d(TAG, "onClipboardChanged: proceeding with read")
        try {
            processClip(cm.primaryClip!!, viaShell = false, manual = manual)
        } catch (_: Exception) {
            //Probably clipboard was not text
        }
    }

    /**
     * Shared by the normal path above (reads cm.primaryClip itself) and the experimental
     * Shizuku-direct-read path below (the shell process already has the ClipData and sends it
     * across directly) - same dedupe/sensitive-detection/observer-notify logic either way, so a
     * device marking something sensitive is respected identically regardless of which path read it.
     */
    private fun processClip(clip: ClipData, viaShell: Boolean, manual: Boolean = false) {
        if (handledAsFile(clip, viaShell)) return
        lastFileKey = null
        val item = clip.getItemAt(0)
        val content = item.coerceToText(context).toString()
        val contentType = detectContentType(clip)

        // Asked for explicitly: sent again, as devices with auto sync off didn't get it yet.
        if (content == currentContent && contentType == currentContentType && !manual) {
            return
        }
        updateTimestamp = System.currentTimeMillis()
        currentContent = content
        currentContentType = contentType
        rememberSynced(content)

        isManualChange = manual
        try {
            for (observer in observers) {
                observer.clipboardChanged(content, contentType)
            }
        } finally {
            isManualChange = false
        }
    }

    /**
     * Experimental: called when the shell-side ClipboardMonitorUserService already read the
     * clipboard itself and sent the ClipData across, instead of just signaling "something
     * changed" and making the app re-read it through ClipboardFloatingActivity's window-focus-
     * steal trick. Skips that trick entirely - which is what causes the brief keyboard
     * dismiss/reopen flicker on phone-side copies - at the cost of being a newer, less-tested
     * code path. Gated behind its own preference (default off); see
     * isShizukuDirectReadPreferenceEnabled.
     */
    fun onClipboardChangedWithContent(clip: ClipData) {
        // No own-write check needed: reading back text that came from the PC finds it equal to
        // currentContent (setText sets it) and processClip drops it as a duplicate.
        try {
            processClip(clip, viaShell = true)
        } catch (_: Exception) {
            //Probably clipboard was not text
        }
    }

    /**
     * When setText() last wrote to the clipboard (text from the PC). Android reports every
     * clipboard change - our own writes included - with the same "access denied" log line the
     * Shizuku watcher listens for, so a change signal shortly after one of our writes is that
     * write, not a copy on the phone. A time window rather than a one-shot "skip the next change"
     * flag: Android doesn't deliver change callbacks to a background app at all, so such a flag
     * was often never consumed and then swallowed the user's next real copy.
     */
    @Volatile private var lastOwnWriteAt = 0L

    private fun isRecentOwnWrite(): Boolean = SystemClock.elapsedRealtime() - lastOwnWriteAt < OWN_WRITE_WINDOW_MS

    /**
     * Weld: what was last shared either way, kept across restarts - only as a SHA-256 hash, never
     * the text itself. [currentContent] starts empty in every new process, so after a reboot or an
     * app restart the "clipboard on connect" packet a PC sends always looked new and got written
     * to the phone again (with Android's "copied" pop-up) although it was the very text the two
     * already shared. See [wasLastSynced].
     */
    private val syncPrefs by lazy { context.getSharedPreferences(SYNC_PREFS, Context.MODE_PRIVATE) }

    private fun rememberSynced(text: String?) {
        if (text != null) syncPrefs.edit().putString(SYNC_PREFS_LAST_HASH, sha256(text)).apply()
    }

    /** Whether [text] is what this phone and a PC last shared (in this or an earlier run). */
    fun wasLastSynced(text: String?): Boolean =
        text != null && (text == currentContent || sha256(text) == syncPrefs.getString(SYNC_PREFS_LAST_HASH, null))

    private fun sha256(text: String): String =
        java.security.MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

    /** Weld: the URI of the last image/file shared either way, so a re-read isn't sent again. */
    private var lastFileKey: String? = null

    /** Weld: the content fingerprint of the last file a PC sent, see [setFile]. */
    private var lastFileFingerprint: String? = null

    /**
     * Weld: images and files (experimental, off by default). True if [clip] was taken care of
     * here - sent as a file, or skipped as Weld's own - so the text path must not send it too
     * (as text it would only be a content:// address that means nothing on the PC).
     */
    private fun handledAsFile(clip: ClipData, viaShell: Boolean): Boolean {
        val uri = WeldClipboardFiles.fileUriOf(clip) ?: return false
        if (WeldClipboardFiles.isOwn(uri)) return true // a file a PC sent us, echoed back
        if (!WeldClipboardFiles.isEnabled(context)) return false
        val key = uri.toString()
        if (key == lastFileKey) return true
        val contentType = detectContentType(clip)
        WeldClipboardFiles.readAsync(context, uri) { result ->
            mainHandler.post {
                when (result) {
                    is WeldClipboardFiles.ReadResult.Ready -> {
                        if (key == lastFileKey) return@post
                        lastFileKey = key
                        lastFileFingerprint = null // the clipboard holds this phone's file now
                        updateTimestamp = System.currentTimeMillis()
                        currentContent = null
                        currentContentType = contentType
                        for (observer in observers) {
                            observer.clipboardFileChanged(result.file, result.name, contentType)
                        }
                    }
                    // The shell read the clip, so the URI grant went to the shell, not Weld:
                    // read it again in Weld's own name (the invisible-window read).
                    WeldClipboardFiles.ReadResult.NoAccess -> if (viaShell) {
                        Log.d(TAG, "Clipboard file: no access from the shell's read, reading it as Weld")
                        context.startActivity(ClipboardFloatingActivity.getIntent(context, false))
                    } else {
                        Log.w(TAG, "Clipboard file: no access")
                    }
                    WeldClipboardFiles.ReadResult.Failed -> Unit
                }
            }
        }
        return true
    }

    /**
     * Weld: marks a clip Weld writes itself, so the watcher can tell without reading it (a read
     * shows Android's "Shell pasted" notice). In the description's extras: what apps paste, and
     * the label, stay as they were.
     */
    private fun markedAsOwn(clip: ClipData): ClipData = clip.apply {
        description.extras = android.os.PersistableBundle().apply {
            putBoolean(ClipboardMonitorUserService.EXTRA_OWN_WRITE, true)
        }
    }

    /** Weld: puts a file a PC sent on the clipboard (experimental, see [WeldClipboardFiles]). */
    /** [onWritten] runs (on the main thread) only when the file is actually put on the clipboard. */
    fun setFile(uri: android.net.Uri, filename: String, fingerprint: String, onWritten: () -> Unit = {}) {
        mainHandler.post {
            if (!this::cm.isInitialized) return@post
            // The same file again while it's still on the clipboard: a PC re-sends a copy when its
            // clipboard changes hands (eg. Klipper keeping it once the app that copied lets go).
            // Writing it again would only pop up Android's "copied" preview once more.
            if (lastFileKey != null && fingerprint == lastFileFingerprint) {
                Log.d(TAG, "setFile: same file as on the clipboard already, skipped")
                return@post
            }
            lastFileFingerprint = fingerprint
            updateTimestamp = System.currentTimeMillis()
            currentContent = null
            currentContentType = ClipboardContentType.Text
            lastFileKey = uri.toString()
            lastOwnWriteAt = SystemClock.elapsedRealtime()
            Log.d(TAG, "setFile: writing a file from a PC to the clipboard")
            cm.setPrimaryClip(markedAsOwn(ClipData.newUri(context.contentResolver, filename, uri)))
            onWritten()
        }
    }

    fun setText(text: String?) {
        // Weld: a PC sends an empty text when its clipboard changes hands (before re-sending what's
        // on it); written here, it would only wipe the clipboard and pop up the preview.
        if (text.isNullOrEmpty()) {
            Log.d(TAG, "setText: empty text from a PC, skipped")
            return
        }
        if (this::cm.isInitialized) {
            if (text == currentContent) {
                return
            }
            lastFileKey = null
            updateTimestamp = System.currentTimeMillis()
            currentContent = text
            currentContentType = ClipboardContentType.Text
            rememberSynced(text)
            lastOwnWriteAt = SystemClock.elapsedRealtime()
            Log.d(TAG, "setText: writing text from a PC to the clipboard")
            cm.setPrimaryClip(markedAsOwn(ClipData.newPlainText(null, text)))
        }
    }

    /**
     * Called from the Clipboard plugin's settings screen and from the quick tile when the user
     * flips "Sync automatically via Shizuku". Persists the choice (in a device-wide
     * SharedPreferences, not the per-device store that screen otherwise uses, since Shizuku
     * access isn't tied to any one paired PC), starts or stops the monitor to match, and - this
     * is the tile's actual master on/off switch for clipboard sharing, not just the local
     * auto-read mechanism - cascades to every paired device's Clipboard plugin too. Without this,
     * turning the tile off only stopped the *phone -> PC* local-read path; a PC -> phone packet
     * from any device that still had its own Clipboard plugin enabled (set via the long-press
     * popup, untouched by this call) kept writing to the clipboard regardless of the tile - which
     * is exactly backwards from what a quick-settings kill switch should do.
     */
    fun setShizukuSyncEnabled(enabled: Boolean) {
        persistShizukuSyncPreference(enabled)
        if (!enabled) {
            pauseClipboardOnAllDevices(context)
            stopShizukuClipboardMonitor()
            notifyTileStateMayHaveChanged()
            return
        }
        resumeClipboardOnAllDevices(context)
        armShizukuMonitor()
    }

    /**
     * Called from the long-press popup when the user manually re-enables a single device's
     * Clipboard plugin while the global watcher happens to be off. Without this, the watcher
     * (and so the tile, since its status check looks at the global preference first) stayed off
     * regardless - re-enabling a device never implied "and also restart the thing that actually
     * detects/relays local copies". Deliberately *not* setShizukuSyncEnabled(true): that also
     * cascades every other device from the tile's last pause snapshot back on, which would
     * override the one-device choice the user just made here.
     */
    fun reArmShizukuSyncIfNeeded() {
        // Called whenever a device's clipboard sharing is turned on: the watcher may have been
        // told nothing is shared.
        updateShellWatcherState()
        if (isShizukuSyncPreferenceEnabled(context)) return
        persistShizukuSyncPreference(true)
        armShizukuMonitor()
    }

    /**
     * Weld: whether Weld is in front (it reads its own copies then, so the shell watcher's
     * listener needn't read and trigger Android's "Shell pasted" notice) and whether any device
     * shares the clipboard at all (if none, the watcher reads nothing). See
     * ClipboardMonitorUserService.setAppState.
     */
    fun updateShellWatcherState() {
        val service = synchronized(shizukuMonitorLock) { shizukuService } ?: return
        val inFront = androidx.lifecycle.ProcessLifecycleOwner.get().lifecycle.currentState
            .isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
        try {
            service.setAppState(inFront, !isAnyDeviceAutoSyncing(context))
        } catch (t: Throwable) {
            Log.w(TAG, "Couldn't update the shell watcher's state", t)
        }
    }

    /**
     * For the settings screen's "Check connection" row: retries getting the watcher into a
     * working state (re-pings Shizuku, re-requests permission if needed, re-attempts the bind)
     * without touching the on/off preference or any device's Clipboard-plugin state - a lighter
     * nudge than toggling the switch off and back on, which would also cascade the per-device
     * pause/resume behavior the tile's master switch uses.
     */
    fun recheckShizukuConnection() {
        if (!isShizukuSyncPreferenceEnabled(context)) return
        armShizukuMonitor()
        notifyTileStateMayHaveChanged()
    }

    /** Reconnects the watcher, so a changed direct-read setting (passed at its start) applies now. */
    fun restartShizukuMonitor() {
        if (!isShizukuSyncPreferenceEnabled(context)) return
        stopShizukuClipboardMonitor()
        armShizukuMonitor()
        notifyTileStateMayHaveChanged()
    }

    private fun persistShizukuSyncPreference(enabled: Boolean) {
        PreferenceManager.getDefaultSharedPreferences(context).edit {
            putBoolean(context.getString(R.string.clipboard_preference_key_enable_shizuku), enabled)
        }
    }

    private fun armShizukuMonitor() {
        if (usesBuiltIn()) {
            // Switched over from Shizuku: don't leave its watcher running alongside.
            if (synchronized(shizukuMonitorLock) { shizukuService } !is BuiltInClipboardMonitor?) {
                stopShizukuClipboardMonitor()
            }
            startBuiltInMonitor()
            return
        }
        if (!isShizukuAvailable()) {
            Log.w(TAG, "Shizuku sync enabled but Shizuku is not running")
            return
        }
        if (isShizukuAvailableAndAuthorized()) {
            shizukuRetryBackoff.reset()
            startShizukuClipboardMonitor()
        } else {
            requestShizukuPermission()
        }
    }

    private fun isShizukuAvailable(): Boolean {
        return try {
            Shizuku.pingBinder()
        } catch (_: Throwable) {
            false
        }
    }

    private fun isShizukuAvailableAndAuthorized(): Boolean {
        return try {
            Shizuku.pingBinder() &&
                Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED &&
                Shizuku.getUid() != 0 // Root mode can't read another app's clipboard; refuse rather than silently fail.
        } catch (_: Throwable) {
            false
        }
    }

    enum class ShizukuMonitorStatus {
        DISABLED,
        // Weld's built-in method: not paired with Wireless debugging yet.
        NOT_SET_UP,
        // Weld's built-in method: the watcher isn't running and Wireless debugging needs Wi-Fi.
        NEEDS_WIFI,
        // Weld's built-in method: Wireless debugging couldn't be reached or the watcher didn't start.
        START_FAILED,
        SHIZUKU_NOT_RUNNING,
        AWAITING_PERMISSION,
        CONNECTING,
        // Everything is technically working, but no paired device has clipboard sharing turned
        // on (see the per-device popup), so nothing is actually being read/shared right now -
        // distinct from CONNECTED so the tile/status row don't claim to be doing something they
        // aren't: previously the tile showed "active" and the local read (with its flicker/OS
        // paste indicator) still fired even when every device had sharing switched off.
        NO_DEVICE_ENABLED,
        CONNECTED,
        // Weld: connected, but the direct read keeps failing, so every copy goes through the
        // focus-steal fallback (works, with the keyboard flicker).
        CONNECTED_FALLBACK,
        // Weld: connected, but no way of noticing copies works any more (Android blocked both the
        // log line and the listener) - only the manual "Send clipboard" is left.
        BLOCKED,
    }

    /** Live status for the settings screen's indicator. Cheap enough to poll. */
    fun shizukuMonitorStatus(): ShizukuMonitorStatus {
        if (!isShizukuSyncPreferenceEnabled(context)) return ShizukuMonitorStatus.DISABLED
        val service = synchronized(shizukuMonitorLock) { shizukuService }
        if (usesBuiltIn()) {
            if (service == null) {
                if (!WeldPairing.isPaired(context)) return ShizukuMonitorStatus.NOT_SET_UP
                return when (builtInFailure) {
                    BuiltInClipboardMonitor.Failure.NOT_PAIRED -> ShizukuMonitorStatus.NOT_SET_UP
                    BuiltInClipboardMonitor.Failure.NO_WIFI -> ShizukuMonitorStatus.NEEDS_WIFI
                    BuiltInClipboardMonitor.Failure.UNREACHABLE,
                    BuiltInClipboardMonitor.Failure.FAILED -> ShizukuMonitorStatus.START_FAILED
                    else -> ShizukuMonitorStatus.CONNECTING
                }
            }
        } else {
            if (!isShizukuAvailable()) return ShizukuMonitorStatus.SHIZUKU_NOT_RUNNING
            if (!isShizukuAvailableAndAuthorized()) return ShizukuMonitorStatus.AWAITING_PERMISSION
        }
        if (service == null) return ShizukuMonitorStatus.CONNECTING
        if (!isAnyDeviceClipboardEnabled(context)) return ShizukuMonitorStatus.NO_DEVICE_ENABLED
        // An older watcher without health() just counts as working.
        val health = try { service.health() } catch (_: Throwable) { null } ?: return ShizukuMonitorStatus.CONNECTED
        val noticing = ClipboardMonitorUserService.HEALTH_LOG_WATCHER or ClipboardMonitorUserService.HEALTH_LISTENER
        return when {
            health and noticing == 0 -> ShizukuMonitorStatus.BLOCKED
            health and ClipboardMonitorUserService.HEALTH_DIRECT_READ_FAILING != 0 -> ShizukuMonitorStatus.CONNECTED_FALLBACK
            else -> ShizukuMonitorStatus.CONNECTED
        }
    }

    /** Each step of the Shizuku setup guide on its own, whatever the sync switch says. */
    data class ShizukuSetup(
        val running: Boolean,
        val permitted: Boolean,
        /** Started as root: can't read another app's clipboard, has to be started via Wireless debugging. */
        val rootMode: Boolean,
        /** Weld was denied with "don't ask again": only Shizuku's own app list can allow it now. */
        val deniedForGood: Boolean,
    )

    fun shizukuSetup(): ShizukuSetup {
        val running = isShizukuAvailable()
        if (!running) return ShizukuSetup(running = false, permitted = false, rootMode = false, deniedForGood = false)
        return try {
            val permitted = Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
            ShizukuSetup(
                running = true,
                permitted = permitted,
                rootMode = permitted && Shizuku.getUid() == 0,
                deniedForGood = !permitted && Shizuku.shouldShowRequestPermissionRationale(),
            )
        } catch (_: Throwable) {
            ShizukuSetup(running = true, permitted = false, rootMode = false, deniedForGood = false)
        }
    }

    /** The setup guide's "Allow" button: Shizuku's permission prompt, even while sync is off. */
    fun requestShizukuPermissionFromSetup() {
        if (isShizukuAvailable()) requestShizukuPermission()
    }

    private fun requestShizukuPermission() {
        synchronized(shizukuMonitorLock) {
            if (shizukuPermissionRequestPending) {
                return
            }
            shizukuPermissionRequestPending = true
        }

        val listener = object : Shizuku.OnRequestPermissionResultListener {
            override fun onRequestPermissionResult(requestCode: Int, grantResult: Int) {
                Shizuku.removeRequestPermissionResultListener(this)
                mainHandler.removeCallbacks(shizukuPermissionRequestTimeoutRunnable)
                synchronized(shizukuMonitorLock) { shizukuPermissionRequestPending = false }
                if (requestCode != SHIZUKU_PERMISSION_REQUEST_CODE) {
                    return
                }
                Log.i(TAG, "Shizuku permission result: $grantResult")
                if (grantResult == PackageManager.PERMISSION_GRANTED && isShizukuSyncPreferenceEnabled(context)) {
                    shizukuRetryBackoff.reset()
                    startShizukuClipboardMonitor()
                } else {
                    notifyTileStateMayHaveChanged()
                }
            }
        }
        Shizuku.addRequestPermissionResultListener(listener)
        try {
            Shizuku.requestPermission(SHIZUKU_PERMISSION_REQUEST_CODE)
            // Belt and braces: on some Android versions the permission dialog can silently fail to
            // show (eg. background-activity-launch restrictions) and no result ever arrives, which
            // would otherwise wedge shizukuPermissionRequestPending as "true" forever - every future
            // toggle/binder-reconnect would then skip requestPermission() and the status would be
            // stuck on AWAITING_PERMISSION until the process restarts. Time out and allow a retry.
            mainHandler.removeCallbacks(shizukuPermissionRequestTimeoutRunnable)
            mainHandler.postDelayed(shizukuPermissionRequestTimeoutRunnable, SHIZUKU_PERMISSION_REQUEST_TIMEOUT_MS)
        } catch (t: Throwable) {
            Shizuku.removeRequestPermissionResultListener(listener)
            synchronized(shizukuMonitorLock) { shizukuPermissionRequestPending = false }
            Log.w(TAG, "Shizuku.requestPermission failed", t)
        }
    }

    private val shizukuPermissionRequestTimeoutRunnable = Runnable {
        Log.w(TAG, "Shizuku permission result never arrived; allowing a retry")
        synchronized(shizukuMonitorLock) { shizukuPermissionRequestPending = false }
    }

    private fun userServiceArgs(): Shizuku.UserServiceArgs {
        return Shizuku.UserServiceArgs(ComponentName(context, ClipboardMonitorUserService::class.java))
            .daemon(false) // No point keeping the shell-side watcher alive once this app's process is gone.
            .processNameSuffix("clipboard_monitor") // Required: Shizuku throws NPE if this is left unset.
            .tag("kdeconnect_clipboard_monitor")
            .debuggable(BuildConfig.DEBUG)
            // Bumping this on every app update tells Shizuku's server to recreate the service
            // from the new APK/dex instead of reusing a stale one from a previous install.
            .version(BuildConfig.VERSION_CODE)
    }

    private fun startShizukuClipboardMonitor() {
        synchronized(shizukuMonitorLock) {
            if (shizukuService != null || shizukuBindingInFlight) {
                return
            }
            shizukuBindingInFlight = true
        }
        try {
            Shizuku.bindUserService(userServiceArgs(), shizukuUserServiceConnection)
        } catch (t: Throwable) {
            synchronized(shizukuMonitorLock) { shizukuBindingInFlight = false }
            Log.w(TAG, "Shizuku.bindUserService failed", t)
        }
    }

    private fun stopShizukuClipboardMonitor() {
        mainHandler.removeCallbacks(shizukuRestartRunnable)
        val service = synchronized(shizukuMonitorLock) {
            shizukuBindingInFlight = false
            shizukuService.also { shizukuService = null }
        }
        if (service is BuiltInClipboardMonitor) {
            // Closing is enough: the watcher stops reading when Weld goes, and stays ready, so
            // turning sync back on needs no Wireless debugging (or Wi-Fi).
            service.close()
            return
        }
        try {
            service?.stop()
        } catch (_: Throwable) {
        }
        try {
            Shizuku.unbindUserService(userServiceArgs(), shizukuUserServiceConnection, true)
        } catch (t: Throwable) {
            Log.w(TAG, "Shizuku.unbindUserService failed", t)
        }
    }

    /** Whether auto sync runs through Weld's built-in method rather than Shizuku. */
    fun usesBuiltIn(): Boolean {
        if (!isWeldAdbSupported()) return false
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        if (prefs.contains(PREF_KEY_USE_SHIZUKU)) return !prefs.getBoolean(PREF_KEY_USE_SHIZUKU, false)
        // No choice made: built-in once paired; Shizuku while it's already set up; else built-in.
        return WeldPairing.isPaired(context) || !isShizukuAvailableAndAuthorized()
    }

    /** The setup guide's "Use Shizuku instead" / "Use the built-in method instead". */
    fun setUseShizuku(useShizuku: Boolean) {
        PreferenceManager.getDefaultSharedPreferences(context).edit { putBoolean(PREF_KEY_USE_SHIZUKU, useShizuku) }
        stopShizukuClipboardMonitor()
        builtInFailure = null
        if (isShizukuSyncPreferenceEnabled(context)) armShizukuMonitor()
        notifyTileStateMayHaveChanged()
    }

    /** Pairing just succeeded: turn auto sync on (that's what it was set up for) and start it. */
    fun onBuiltInPaired() {
        builtInFailure = null
        shizukuRetryBackoff.reset()
        if (!isShizukuSyncPreferenceEnabled(context)) persistShizukuSyncPreference(true)
        if (usesBuiltIn()) armShizukuMonitor()
        notifyTileStateMayHaveChanged()
    }

    private fun startBuiltInMonitor() {
        synchronized(shizukuMonitorLock) {
            if (shizukuService != null || builtInStartInFlight) return
            builtInStartInFlight = true
        }
        mainHandler.removeCallbacks(shizukuRestartRunnable)
        notifyTileStateMayHaveChanged()
        BuiltInClipboardMonitor.connectOrStartAsync(context) { result ->
            mainHandler.post { onBuiltInResult(result) }
        }
    }

    private fun onBuiltInResult(result: BuiltInClipboardMonitor.Result) {
        synchronized(shizukuMonitorLock) { builtInStartInFlight = false }
        when (result) {
            is BuiltInClipboardMonitor.Result.Ready -> {
                val monitor = result.monitor
                if (!isShizukuSyncPreferenceEnabled(context) || !usesBuiltIn()) {
                    monitor.close() // Turned off (or switched to Shizuku) meanwhile.
                    return
                }
                builtInFailure = null
                monitor.onDisconnected = { mainHandler.post { onBuiltInDisconnected(monitor) } }
                monitor.start(shizukuMonitorCallback, isShizukuDirectReadPreferenceEnabled(context))
                synchronized(shizukuMonitorLock) { shizukuService = monitor }
                updateShellWatcherState()
                shizukuRetryBackoff.reset()
                Log.i(TAG, "Built-in clipboard monitor connected")
            }
            is BuiltInClipboardMonitor.Result.Failed -> {
                Log.w(TAG, "Built-in clipboard monitor couldn't start: ${result.why}")
                builtInFailure = result.why
                if (result.why == BuiltInClipboardMonitor.Failure.NOT_PAIRED) {
                    WeldPairing.forget(context)
                } else if (result.why != BuiltInClipboardMonitor.Failure.UNSUPPORTED) {
                    // Eg. just after a reboot: try again as Wi-Fi comes up, and a few times anyway.
                    watchWifi()
                    if (isShizukuSyncPreferenceEnabled(context)) scheduleShizukuRestart()
                }
            }
        }
        notifyTileStateMayHaveChanged()
    }

    private fun onBuiltInDisconnected(monitor: BuiltInClipboardMonitor) {
        synchronized(shizukuMonitorLock) {
            if (shizukuService !== monitor) return
            shizukuService = null
        }
        Log.w(TAG, "Built-in clipboard monitor disconnected")
        notifyTileStateMayHaveChanged()
        if (isShizukuSyncPreferenceEnabled(context) && usesBuiltIn()) scheduleShizukuRestart()
    }

    /** Retries the built-in start whenever Wi-Fi connects, which Wireless debugging needs. */
    private fun watchWifi() {
        if (wifiCallback != null) return
        val cm = context.getSystemService<ConnectivityManager>() ?: return
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                mainHandler.postDelayed({
                    val idle = synchronized(shizukuMonitorLock) { shizukuService == null }
                    if (idle && isShizukuSyncPreferenceEnabled(context) && usesBuiltIn()) {
                        shizukuRetryBackoff.reset()
                        startBuiltInMonitor()
                    }
                }, WIFI_SETTLE_MS)
            }
        }
        try {
            cm.registerNetworkCallback(
                NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(),
                callback,
            )
            wifiCallback = callback
        } catch (t: Throwable) {
            Log.w(TAG, "Couldn't watch for Wi-Fi", t)
        }
    }

    private fun scheduleShizukuRestart() {
        val delay = shizukuRetryBackoff.nextDelayMs()
        if (delay == null) {
            Log.e(TAG, "Shizuku clipboard monitor restart limit reached; waiting for a new binder")
            return
        }
        Log.i(TAG, "Restarting Shizuku clipboard monitor in ${delay}ms")
        mainHandler.removeCallbacks(shizukuRestartRunnable)
        mainHandler.postDelayed(shizukuRestartRunnable, delay)
    }

    companion object {
        private const val TAG = "KdeClipBridge"
        /** How long after our own clipboard write a change signal is taken to be that write. */
        private const val OWN_WRITE_WINDOW_MS = 1500L
        private const val SYNC_PREFS = "weld_clipboard_sync"
        private const val SYNC_PREFS_LAST_HASH = "last_synced_hash"
        private const val SHIZUKU_PERMISSION_REQUEST_CODE = 300
        private const val SHIZUKU_PERMISSION_REQUEST_TIMEOUT_MS = 15_000L
        private const val PREF_KEY_USE_SHIZUKU = "weld_auto_sync_use_shizuku"
        // Wireless debugging comes up a moment after Wi-Fi does.
        private const val WIFI_SETTLE_MS = 3_000L

        private var _instance: ClipboardListener? = null

        fun instance(context: Context): ClipboardListener {
            // FIXME: The _instance we return won't be completely initialized yet since initialization happens on a new thread (why?)
            return _instance ?: ClipboardListener(context).also { _instance = it }
        }

        /**
         * Weld: called each time Weld's process starts (after a reboot, an update, or Android
         * restarting it), so auto sync is up before any device connects rather than only once
         * the first one's Clipboard plugin loads.
         */
        fun startIfAutoSyncOn(context: Context) {
            if (isShizukuSyncPreferenceEnabled(context)) instance(context)
        }

        fun detectContentType(clip: ClipData?): ClipboardContentType {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
                return ClipboardContentType.Text
            }
            if (clip?.description?.extras
                    ?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false) == true
            ) {
                return ClipboardContentType.Password
            }
            return ClipboardContentType.Text
        }

        /** Whether the user has turned on "Sync automatically via Shizuku" in Clipboard plugin settings. */
        fun isShizukuSyncPreferenceEnabled(context: Context): Boolean {
            return PreferenceManager.getDefaultSharedPreferences(context)
                .getBoolean(context.getString(R.string.clipboard_preference_key_enable_shizuku), false)
        }

        /**
         * Experimental, off by default: whether the shell-side service should read the clipboard
         * itself and send the content across directly, instead of just signaling "something
         * changed" and making the app re-read it through ClipboardFloatingActivity's window-
         * focus-steal trick (which causes the brief keyboard dismiss/reopen flicker on phone-side
         * copies). Read by ClipboardMonitorUserService too (a separate process - it re-reads this
         * same global SharedPreferences key each time, not a cached value from this instance).
         */
        fun isShizukuDirectReadPreferenceEnabled(context: Context): Boolean {
            return PreferenceManager.getDefaultSharedPreferences(context)
                // On by default now that it works (it read in the wrong package's name before, so
                // every read failed over to the flickering fallback); still falls back by itself.
                .getBoolean(context.getString(R.string.clipboard_preference_key_shizuku_direct_read), true)
        }

        /** Whether the quick tile's long-press opens the floating popup (opt-in) instead of the
         * in-app devices page (default). Global, not per-device, like the Shizuku switches. */
        fun isDevicesPopupPreferenceEnabled(context: Context): Boolean {
            return PreferenceManager.getDefaultSharedPreferences(context)
                .getBoolean(context.getString(R.string.clipboard_preference_key_devices_popup), false)
        }

        /** Whether any paired device currently has the Clipboard plugin enabled - if none do,
         * there's no point reading the local clipboard at all (nothing would be done with it). */
        /** Weld: whether any device takes copies by itself - if none, the watcher reads nothing. */
        fun isAnyDeviceAutoSyncing(context: Context): Boolean {
            val clipboardPluginKey = Plugin.getPluginKey(ClipboardPlugin::class.java)
            return KdeConnect.getInstance().devices.values.any {
                it.isPaired && it.isPluginEnabled(clipboardPluginKey) && ClipboardPlugin.isAutoSyncOn(context, it.deviceId)
            }
        }

        fun isAnyDeviceClipboardEnabled(context: Context): Boolean {
            val clipboardPluginKey = Plugin.getPluginKey(ClipboardPlugin::class.java)
            // Paired ones only: a discovered, unpaired device (eg. a stranger's phone nearby) has
            // the plugin "enabled" by default but shares nothing - counting it made the status
            // say "Working" with clipboard sharing off on every real device.
            return KdeConnect.getInstance().devices.values.any { it.isPaired && it.isPluginEnabled(clipboardPluginKey) }
        }

        // Which devices' Clipboard plugin the tile's own master-off switched off, so turning the
        // tile back on restores exactly that set - not a blunt "turn it on everywhere", which
        // would re-enable clipboard sharing for a device the user had deliberately turned off
        // from the long-press popup before ever touching the tile.
        private const val PREF_KEY_CLIPBOARD_TILE_PAUSED_DEVICES = "clipboard_tile_paused_devices"

        private fun pauseClipboardOnAllDevices(context: Context) {
            val clipboardPluginKey = Plugin.getPluginKey(ClipboardPlugin::class.java)
            val devices = KdeConnect.getInstance().devices.values
            val currentlyEnabled = devices.filter { it.isPluginEnabled(clipboardPluginKey) }
                .map { it.deviceId }.toSet()
            PreferenceManager.getDefaultSharedPreferences(context).edit {
                putStringSet(PREF_KEY_CLIPBOARD_TILE_PAUSED_DEVICES, currentlyEnabled)
            }
            devices.forEach { it.setPluginEnabled(clipboardPluginKey, false) }
        }

        private fun resumeClipboardOnAllDevices(context: Context) {
            val prefs = PreferenceManager.getDefaultSharedPreferences(context)
            val snapshot = prefs.getStringSet(PREF_KEY_CLIPBOARD_TILE_PAUSED_DEVICES, null) ?: return
            val clipboardPluginKey = Plugin.getPluginKey(ClipboardPlugin::class.java)
            KdeConnect.getInstance().devices.values
                .filter { it.deviceId in snapshot }
                .forEach { it.setPluginEnabled(clipboardPluginKey, true) }
            prefs.edit { remove(PREF_KEY_CLIPBOARD_TILE_PAUSED_DEVICES) }
        }
    }
}

/**
 * Simple capped exponential backoff for retrying the Shizuku clipboard monitor binding after it
 * dies (e.g. Shizuku restarting, the shell process being killed). Stops suggesting retries after
 * [maximumAttempts]; a fresh Shizuku binder (see [ClipboardListener]'s binder-received listener)
 * resets it.
 */
internal class ClipboardMonitorRetryBackoff(
    private val initialDelayMs: Long = 1_000L,
    private val maximumDelayMs: Long = 30_000L,
    private val maximumAttempts: Int = 6,
) {
    private var nextDelayMs = initialDelayMs
    private var attempts = 0

    @Synchronized
    fun nextDelayMs(): Long? {
        if (attempts >= maximumAttempts) {
            return null
        }
        attempts++
        val delay = nextDelayMs
        nextDelayMs = (nextDelayMs * 2).coerceAtMost(maximumDelayMs)
        return delay
    }

    @Synchronized
    fun reset() {
        nextDelayMs = initialDelayMs
        attempts = 0
    }
}
