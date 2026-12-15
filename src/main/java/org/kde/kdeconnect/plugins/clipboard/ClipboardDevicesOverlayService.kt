/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */

package org.kde.kdeconnect.plugins.clipboard

import android.app.ActivityManager
import android.app.AppOpsManager
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Process
import android.provider.Settings
import android.util.Log
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import org.kde.kdeconnect.ui.compose.KdeTheme
import org.kde.kdeconnect.ui.compose.screen.clipboard.ClipboardDevicesScreen
import org.kde.kdeconnect_tp.R

/**
 * Shows the per-device clipboard/Weld-features popup as a genuine floating overlay (WindowManager
 * + SYSTEM_ALERT_WINDOW) instead of a launched Activity. That earlier approach fought Android's
 * task/recents/activity-transition machinery at every turn (a QS tile long-press can only launch
 * an Activity, but nothing says that Activity has to ever become visible) - a plain overlay view
 * has none of that: no task, no Recents entry, no activity-launch animation, and tap-outside is
 * just an ordinary Compose click handler on the scrim instead of fighting
 * FLAG_WATCH_OUTSIDE_TOUCH/windowCloseOnTouchOutside edge cases.
 *
 * Reuses the SYSTEM_ALERT_WINDOW permission this app already requests for the Shizuku clipboard
 * read trick (see ClipboardPlugin.promptForOverlayPermissionIfNeeded) - if that's already granted
 * (which it has to be for Shizuku auto-sync to work at all), this needs no extra prompt.
 */
class ClipboardDevicesOverlayService : Service() {

    private var overlayView: ComposeView? = null
    private var owner: OverlayLifecycleOwner? = null
    private var closeDialogsReceiver: BroadcastReceiver? = null
    private var visibleState: MutableState<Boolean>? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var dismissing = false
    private var baselineForegroundPackage: String? = null
    private var foregroundCheckRunnable: Runnable? = null
    private var windowAttachedAtMs: Long = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Proactive, not just MainActivity's own self-cleanup on its redirect path: confirmed via
        // logging that whenever a Weld task already exists, the system can bypass delivering the
        // tile's intent to any MainActivity callback at all and just resurface that task directly
        // (showing whatever was last on top of it) - including a task from the user having
        // genuinely opened the real app earlier, which MainActivity's own cleanup never touches.
        // Clearing every one of this app's own tasks here, every time the overlay is invoked,
        // means there's never a stale task left for a *future* long-press to fall back on.
        // Delayed, not immediate: MainActivity's own finishAndRemoveTask() for *this* invocation
        // (already transition-suppressed via overridePendingTransition) needs a head start to
        // finish cleanly first - calling finishAndRemoveTask() again on that same task from here,
        // mid-race, triggered a second, unsuppressed removal animation (seen on-device as
        // whatever app was behind briefly shifting/reappearing). By the time this runs, the
        // common case (nothing else lingering) finds appTasks already empty - nothing to animate.
        mainHandler.postDelayed(::clearOwnTasks, 500)
        if (overlayView != null) {
            // Already showing (eg. a second long-press while open) - leave it as is.
            return START_NOT_STICKY
        }
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, R.string.clipboard_shizuku_needs_overlay_toast, Toast.LENGTH_LONG).show()
            startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
            stopSelf()
            return START_NOT_STICKY
        }
        showOverlay()
        return START_NOT_STICKY
    }

    private fun clearOwnTasks() {
        try {
            getSystemService<ActivityManager>()?.appTasks?.forEach { it.finishAndRemoveTask() }
        } catch (_: Throwable) {
        }
    }

    private fun showOverlay() {
        val windowManager = getSystemService<WindowManager>() ?: return stopSelf()

        val lifecycleOwner = OverlayLifecycleOwner().apply { handleLifecycleEvent(Lifecycle.Event.ON_CREATE) }
        owner = lifecycleOwner

        val visible = mutableStateOf(false)
        visibleState = visible

        val composeView = ComposeView(this).apply {
            setViewTreeLifecycleOwner(lifecycleOwner)
            setViewTreeViewModelStoreOwner(lifecycleOwner)
            setViewTreeSavedStateRegistryOwner(lifecycleOwner)
            // ACTION_CLOSE_SYSTEM_DIALOGS (used elsewhere in this class) doesn't fire for a
            // gesture-nav swipe-to-home on this Android version, confirmed on-device - the popup
            // just stayed open. Window focus loss is the same mechanism
            // ClipboardFloatingActivity.onWindowFocusChanged already relies on elsewhere in this
            // app: this window is focusable (it has to be, for the switches/buttons to work), so
            // anything taking the user away - home gesture, switching apps, pulling down the
            // notification shade - genuinely steals window focus from it, unlike the broadcast.
            viewTreeObserver.addOnWindowFocusChangeListener { hasFocus ->
                val sinceAttach = System.currentTimeMillis() - windowAttachedAtMs
                if (!hasFocus && sinceAttach < FOCUS_LOSS_GRACE_PERIOD_MS) {
                    // Seen on-device as the popup appearing for a split second then vanishing,
                    // especially right after a cold app start (fresh install/force-stop): the
                    // trampoline MainActivity's window is still tearing down and the Quick
                    // Settings panel's own collapse animation is still settling at the same time
                    // this window is added, and that churn can cost it focus for an instant before
                    // things actually settle - indistinguishable from a real focus loss to this
                    // listener unless we give it a moment first.
                    Log.d(TAG, "window focus lost ${sinceAttach}ms after attach - within grace period, ignoring")
                } else if (!hasFocus) {
                    dismiss()
                }
            }
            // One more attempt at covering the gesture-nav strip with the scrim (FLAG_LAYOUT_
            // NO_LIMITS alone covered the status bar but not this) - the legacy View-level flags,
            // in case this window type still honors those even where the newer WindowManager.
            // LayoutParams-only approach didn't reach. If this still doesn't cover it, that's
            // likely Android deliberately keeping that strip exposed for any overlay window, to
            // guarantee the user can always navigate away - not something more flags will fix.
            @Suppress("DEPRECATION")
            systemUiVisibility = android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                android.view.View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            setContent {
                KdeTheme(this@ClipboardDevicesOverlayService) {
                    // A plain WindowManager-added view has no transition of its own (unlike an
                    // Activity's window), so without this it just popped in/out instantly with no
                    // animation at all - this is what gives it the fade in `showOverlay()` sets
                    // visible.value = true right after adding the view, and dismiss() flips it
                    // back to false and waits for the exit animation before actually removing it.
                    AnimatedVisibility(visible = visible.value, enter = fadeIn(), exit = fadeOut()) {
                        ClipboardDevicesScreen(onClose = ::dismiss)
                    }
                }
            }
        }
        overlayView = composeView

        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_SYSTEM_ALERT
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayType,
            // LAYOUT_IN_SCREEN + LAYOUT_NO_LIMITS: without these the window stops at the system
            // bars' edges, so the scrim visibly didn't dim the status bar / gesture nav area.
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            }
        }

        // A true overlay has no app-lifecycle tie-in (an Activity-hosted dialog would get
        // paused/stopped on its own), so without this it would float indefinitely over the home
        // screen/whatever app the user switched to instead of going away like a real popup would
        // once you navigate elsewhere - this is the standard system-overlay mechanism for that.
        closeDialogsReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) = dismiss()
        }
        ContextCompat.registerReceiver(
            this,
            closeDialogsReceiver,
            IntentFilter(Intent.ACTION_CLOSE_SYSTEM_DIALOGS),
            ContextCompat.RECEIVER_EXPORTED,
        )

        lifecycleOwner.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleOwner.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        windowManager.addView(composeView, params)
        windowAttachedAtMs = System.currentTimeMillis()
        // Posted rather than set before addView: needs the view actually attached first so
        // AnimatedVisibility has something to animate from (false -> true), not just appear
        // already-visible with no transition to play.
        mainHandler.post { visible.value = true }

        startForegroundAppWatch()
    }

    /**
     * Enhancement, not a requirement (the popup works fine without it): if Usage access is
     * granted, auto-dismiss when the user switches to a different app or goes Home - the same
     * behavior a real popup would have, filling the gap left by window-focus-loss and
     * ACTION_CLOSE_SYSTEM_DIALOGS both failing to fire for this window type/gesture-nav
     * combination (confirmed on-device). Polls rather than subscribes: there's no push-style
     * "foreground app changed" API available without an AccessibilityService, which would be a
     * much heavier ask than an optional Settings toggle for this.
     */
    private fun startForegroundAppWatch() {
        if (!hasUsageAccess()) {
            Toast.makeText(this, R.string.clipboard_devices_needs_usage_access_toast, Toast.LENGTH_LONG).show()
            return
        }
        // Baseline is established by the *first poll tick*, not a synchronous call here - confirmed
        // on-device that UsageEvents.queryEvents() has its own ingestion lag, so a query made right
        // as the overlay opens can still miss the "switched into the app you were already sitting
        // in" event even though it genuinely happened well before this point. That made the baseline
        // come back null, and the very next poll - once that same old event finally became visible -
        // looked exactly like a fresh switch and triggered an immediate false dismiss (seen on-device
        // as the popup appearing for a split second then vanishing). Waiting one full poll interval
        // before ever comparing gives that lag time to settle first.
        baselineForegroundPackage = null
        var baselineEstablished = false
        val runnable = object : Runnable {
            override fun run() {
                val current = currentForegroundPackage()
                if (!baselineEstablished) {
                    baselineEstablished = true
                    baselineForegroundPackage = current
                    Log.d(TAG, "foreground watch baseline=$current (from first poll)")
                    mainHandler.postDelayed(this, FOREGROUND_POLL_INTERVAL_MS)
                    return
                }
                Log.d(TAG,"foreground watch current=$current baseline=$baselineForegroundPackage")
                if (current != null && current != packageName && current != baselineForegroundPackage) {
                    dismiss()
                    return
                }
                mainHandler.postDelayed(this, FOREGROUND_POLL_INTERVAL_MS)
            }
        }
        foregroundCheckRunnable = runnable
        mainHandler.postDelayed(runnable, FOREGROUND_POLL_INTERVAL_MS)
    }

    private fun hasUsageAccess(): Boolean {
        val appOps = getSystemService<AppOpsManager>() ?: return false
        // unsafeCheckOpNoThrow is Android 10+; before, the same check under its older name.
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName)
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName)
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    private fun currentForegroundPackage(): String? {
        val usageStatsManager = getSystemService<UsageStatsManager>() ?: return null
        val end = System.currentTimeMillis()
        val events = usageStatsManager.queryEvents(end - FOREGROUND_QUERY_WINDOW_MS, end)
        val event = UsageEvents.Event()
        var lastForegroundPackage: String? = null
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            // Ignore our own package: MainActivity's invisible trampoline is still a real,
            // briefly-foregrounded Activity from the system's point of view, so it logs its own
            // MOVE_TO_FOREGROUND event too. Without this filter, that event (not the app the user
            // was actually using) became the baseline, and the *real* app's own foreground event
            // arriving a moment later then looked like "a switch" - causing an immediate false
            // dismiss (confirmed on-device: the popup closed itself within about a second).
            // Also ignore SystemUI: long-pressing the tile happens from inside its own Quick
            // Settings panel, which logs its own transient foreground event for showing/collapsing
            // that panel - not a real app switch, but was being treated as one (the popup
            // disappearing right after opening, needing a retry - confirmed to correlate with
            // interacting with the panel, not just reaching the home screen).
            if (event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND &&
                event.packageName != packageName &&
                event.packageName != SYSTEMUI_PACKAGE
            ) {
                lastForegroundPackage = event.packageName
            }
        }
        return lastForegroundPackage
    }

    private fun dismiss() {
        if (dismissing || overlayView == null) {
            return
        }
        dismissing = true
        closeDialogsReceiver?.let {
            try {
                unregisterReceiver(it)
            } catch (_: Throwable) {
            }
        }
        closeDialogsReceiver = null
        foregroundCheckRunnable?.let { mainHandler.removeCallbacks(it) }
        foregroundCheckRunnable = null

        // Flip to invisible and let the exit fade play before actually tearing down the window -
        // removeViewImmediate() has no concept of "wait for the animation", so without this delay
        // the popup just vanished with no animation at all, regardless of what AnimatedVisibility
        // was told to do.
        visibleState?.value = false
        mainHandler.postDelayed({ removeOverlay() }, EXIT_ANIMATION_DURATION_MS)
    }

    private fun removeOverlay() {
        val windowManager = getSystemService<WindowManager>()
        overlayView?.let { view ->
            owner?.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
            owner?.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
            owner?.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
            try {
                windowManager?.removeViewImmediate(view)
            } catch (_: Throwable) {
                // Already removed/detached - nothing to do.
            }
        }
        overlayView = null
        owner = null
        visibleState = null
        stopSelf()
    }

    override fun onDestroy() {
        // Immediate, not dismiss(): the service is already being torn down here, so playing a
        // 200ms exit animation and hoping the process sticks around for it isn't worth the risk
        // of leaking the window - just guarantee cleanup.
        mainHandler.removeCallbacksAndMessages(null)
        removeOverlay()
        super.onDestroy()
    }

    /** Minimal manual owner trio: Compose needs these set on the view tree, normally supplied for
     * free by ComponentActivity - a plain Service hosting a WindowManager overlay has to provide
     * them itself. */
    private class OverlayLifecycleOwner : LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {
        private val lifecycleRegistry = LifecycleRegistry(this)
        private val savedStateRegistryController = SavedStateRegistryController.create(this)

        override val lifecycle: Lifecycle get() = lifecycleRegistry
        override val savedStateRegistry: SavedStateRegistry get() = savedStateRegistryController.savedStateRegistry
        override val viewModelStore: ViewModelStore = ViewModelStore()

        fun handleLifecycleEvent(event: Lifecycle.Event) {
            if (event == Lifecycle.Event.ON_CREATE) {
                savedStateRegistryController.performAttach()
                savedStateRegistryController.performRestore(null)
            }
            lifecycleRegistry.handleLifecycleEvent(event)
        }
    }

    companion object {
        private const val TAG = "KdeClipBridge"
        private const val EXIT_ANIMATION_DURATION_MS = 200L
        private const val FOCUS_LOSS_GRACE_PERIOD_MS = 400L
        private const val FOREGROUND_POLL_INTERVAL_MS = 500L
        private const val FOREGROUND_QUERY_WINDOW_MS = 10_000L
        private const val SYSTEMUI_PACKAGE = "com.android.systemui"
    }
}
