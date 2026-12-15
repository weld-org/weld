/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */

package org.kde.kdeconnect.ui.compose.components

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material3.Snackbar
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.kde.kdeconnect.WeldMessageLog
import kotlin.math.abs
import kotlin.math.sign

/**
 * The app's one way of showing a short message: the latest replaces any still showing rather
 * than queueing behind it; it stays as long as Settings say (a little longer with an action, eg.
 * Undo), not counting while a finger holds it; its X, a tap or a swipe sideways closes it at once. Each message
 * also goes into the app's history ([WeldMessageLog]), to read again later.
 */
@Stable
class WeldSnackbarState internal constructor(
    internal val host: SnackbarHostState,
    private val scope: CoroutineScope,
    private val context: Context,
) {
    /** A finger is on it: its time doesn't run out meanwhile. */
    internal var held = false
    /** The message showing asked to be at the top (eg. the Devices list stacked from the bottom). */
    internal var atTop by androidx.compose.runtime.mutableStateOf(false)
    private var job: Job? = null

    /** [log]: whether it goes into the history too (not when it's about the history itself). */
    fun show(message: String, actionLabel: String? = null, onAction: (() -> Unit)? = null, top: Boolean = false, log: Boolean = true) {
        if (log) WeldMessageLog.message(context, message)
        job?.cancel()
        host.currentSnackbarData?.dismiss()
        held = false
        atTop = top
        job = scope.launch {
            val timer = launch {
                val shown = org.kde.kdeconnect.ui.WeldSettings.messageTime(context).ms
                var left = if (actionLabel != null) shown + ACTION_EXTRA_MS else shown
                while (left > 0) {
                    delay(TICK_MS)
                    if (!held) left -= TICK_MS
                }
                host.currentSnackbarData?.dismiss()
            }
            val result = host.showSnackbar(message, actionLabel, withDismissAction = true, duration = SnackbarDuration.Indefinite)
            timer.cancel()
            if (result == SnackbarResult.ActionPerformed) onAction?.invoke()
        }
    }

    private companion object {
        /** More time for a message with a button, to read it and decide. */
        const val ACTION_EXTRA_MS = 3000L
        const val TICK_MS = 100L
    }
}

/**
 * The app's messages: one for all its pages, shown by [installWeldSnackbarLayer] over them all,
 * so a message stays up when the page changes (eg. "Pairing request sent" while going from the
 * Devices list to the device's page) rather than going with the page that showed it.
 */
object WeldSnackbar {
    val shared: WeldSnackbarState by lazy {
        WeldSnackbarState(SnackbarHostState(), kotlinx.coroutines.MainScope(), org.kde.kdeconnect.KdeConnect.getInstance().applicationContext)
    }
}

/** The app's messages ([WeldSnackbar.shared]). */
@Composable
fun rememberWeldSnackbar(): WeldSnackbarState = WeldSnackbar.shared

/** Messages of a window of their own (the floating popup), shown by its own [WeldSnackbarHost]. */
@Composable
fun rememberLocalWeldSnackbar(): WeldSnackbarState {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current.applicationContext
    return remember { WeldSnackbarState(SnackbarHostState(), scope, context) }
}

/**
 * Lays the app's messages over all of [activity]'s pages: a see-through layer (taps go through
 * it, except on a message), above the bottom bar ([bottomClearance], in px, the bar's height with
 * the navigation bar) or, when asked, just under the toolbar.
 */
fun installWeldSnackbarLayer(activity: androidx.appcompat.app.AppCompatActivity, bottomClearance: () -> Int) {
    val root = activity.findViewById<android.widget.FrameLayout>(android.R.id.content) ?: return
    val layer = androidx.compose.ui.platform.ComposeView(activity).apply {
        setContent {
            org.kde.kdeconnect.ui.compose.KdeTheme(activity) {
                val density = androidx.compose.ui.platform.LocalDensity.current
                val state = WeldSnackbar.shared
                val nav = androidx.compose.foundation.layout.WindowInsets.navigationBars.getBottom(density)
                val bottom = with(density) { maxOf(nav, bottomClearance()).toDp() }
                val toolbar = with(density) { (activity.supportActionBar?.height ?: 0).toDp() }
                androidx.compose.foundation.layout.Box(
                    androidx.compose.ui.Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.statusBars)
                        .windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.displayCutout),
                ) {
                    WeldSnackbarHost(
                        state,
                        if (state.atTop) {
                            androidx.compose.ui.Modifier.align(androidx.compose.ui.Alignment.TopCenter).padding(top = toolbar)
                        } else {
                            androidx.compose.ui.Modifier.align(androidx.compose.ui.Alignment.BottomCenter).padding(bottom = bottom)
                        },
                    )
                }
            }
        }
    }
    root.addView(layer, android.view.ViewGroup.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT))
}

/** Where [state]'s messages show. */
@Composable
fun WeldSnackbarHost(state: WeldSnackbarState, modifier: Modifier = Modifier) {
    SnackbarHost(state.host, modifier) { data -> DismissibleSnackbar(data) { state.held = it } }
}

/** Follows a finger sideways, fading as it goes; let go far enough (or tapped) it's gone. */
@Composable
private fun DismissibleSnackbar(data: SnackbarData, onHold: (Boolean) -> Unit) {
    val offset = remember(data) { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var width by remember { mutableIntStateOf(1) }
    Snackbar(
        snackbarData = data,
        modifier = Modifier
            .onSizeChanged { width = it.width.coerceAtLeast(1) }
            .graphicsLayer {
                translationX = offset.value
                alpha = 1f - (abs(offset.value) / width).coerceIn(0f, 1f) * 0.85f
            }
            .pointerInput(data) {
                detectHorizontalDragGestures(
                    onDragStart = { onHold(true) },
                    onDragEnd = {
                        onHold(false)
                        scope.launch {
                            if (abs(offset.value) > width * DISMISS_FRACTION) {
                                offset.animateTo(sign(offset.value) * width, tween(140))
                                data.dismiss()
                            } else {
                                offset.animateTo(0f, spring())
                            }
                        }
                    },
                    onDragCancel = {
                        onHold(false)
                        scope.launch { offset.animateTo(0f, spring()) }
                    },
                ) { change, amount ->
                    change.consume()
                    scope.launch { offset.snapTo(offset.value + amount) }
                }
            }
            // Its action (eg. Undo) keeps its own tap; anywhere else closes it.
            .pointerInput(data) {
                detectTapGestures(
                    onPress = {
                        onHold(true)
                        tryAwaitRelease()
                        onHold(false)
                    },
                    onTap = { data.dismiss() },
                )
            },
    )
}

/** How far sideways (of its width) a let-go snackbar goes, rather than springing back. */
private const val DISMISS_FRACTION = 0.3f
