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
 * than queueing behind it; it stays [SHOWN_MS] ([SHOWN_WITH_ACTION_MS] with an action, eg. Undo),
 * not counting while a finger holds it; a tap or a swipe sideways closes it at once. Each message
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
    private var job: Job? = null

    fun show(message: String, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
        WeldMessageLog.message(context, message)
        job?.cancel()
        host.currentSnackbarData?.dismiss()
        held = false
        job = scope.launch {
            val timer = launch {
                var left = if (actionLabel != null) SHOWN_WITH_ACTION_MS else SHOWN_MS
                while (left > 0) {
                    delay(TICK_MS)
                    if (!held) left -= TICK_MS
                }
                host.currentSnackbarData?.dismiss()
            }
            val result = host.showSnackbar(message, actionLabel, withDismissAction = false, duration = SnackbarDuration.Indefinite)
            timer.cancel()
            if (result == SnackbarResult.ActionPerformed) onAction?.invoke()
        }
    }

    private companion object {
        const val SHOWN_MS = 3000L
        const val SHOWN_WITH_ACTION_MS = 6000L
        const val TICK_MS = 100L
    }
}

@Composable
fun rememberWeldSnackbar(): WeldSnackbarState {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current.applicationContext
    return remember { WeldSnackbarState(SnackbarHostState(), scope, context) }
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
