/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */

package org.kde.kdeconnect.ui.compose.components

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import org.kde.kdeconnect.ui.WeldSettings
import org.kde.kdeconnect_tp.R

/** How far in a picture can be zoomed. */
private const val MAX_ZOOM = 5f

/** A picture's zoom: how much, and where it's moved to (from its centre). */
class ZoomState {
    var scale by mutableFloatStateOf(1f)
        private set
    var offset by mutableStateOf(Offset.Zero)
        private set
    internal var size = IntSize.Zero
    /** The picture's width over its height, fitted in [size]; 0: it fills [size]. */
    internal var aspect = 0f

    /** Moved no further than the zoomed picture's edges reach - its black bands never shown. */
    private fun clamped(o: Offset, s: Float): Offset {
        var w = size.width.toFloat()
        var h = size.height.toFloat()
        if (aspect > 0f && h > 0f) {
            if (w / h > aspect) w = h * aspect else h = w / aspect
        }
        val maxX = ((s * w - size.width) / 2f).coerceAtLeast(0f)
        val maxY = ((s * h - size.height) / 2f).coerceAtLeast(0f)
        return Offset(o.x.coerceIn(-maxX, maxX), o.y.coerceIn(-maxY, maxY))
    }

    /** Zoomed by [zoom] around [centroid] (keeping what's under the fingers there), moved by [pan]. */
    internal fun transform(centroid: Offset, pan: Offset, zoom: Float) {
        val next = (scale * zoom).coerceIn(1f, MAX_ZOOM)
        val q = centroid - Offset(size.width / 2f, size.height / 2f)
        offset = clamped((offset - q) * (next / scale) + q + pan, next)
        scale = next
    }

    /** How far the picture, not zoomed, is pulled down to be closed. */
    var pull by mutableFloatStateOf(0f)
        internal set

    internal suspend fun release(ms: Int) {
        if (ms <= 0) {
            pull = 0f
            return
        }
        val from = pull
        animate(from, 0f, animationSpec = tween(ms)) { v, _ -> pull = v }
    }
}

/**
 * Pinch to zoom, in the picture's own frame; once zoomed, one finger moves it around. Not zoomed,
 * a drag down pulls it away ([ZoomState.pull]): far or fast enough, [onPulledAway]; else it
 * goes back. [onTap]: a single tap, at once (no waiting to see whether a second follows).
 * [aspect]: the picture's width over its height, when it's fitted inside (not filling) the frame.
 * Following Weld's animation settings.
 */
fun Modifier.zoomable(
    state: ZoomState,
    aspect: Float = 0f,
    onTap: (() -> Unit)? = null,
    onPulledAway: (() -> Unit)? = null,
): Modifier = composed {
    state.aspect = aspect
    val context = LocalContext.current
    val ms = remember { if (WeldSettings.isAnimationsEnabled(context)) (240 * WeldSettings.animationScale(context)).toInt() else 0 }
    val scope = rememberCoroutineScope()
    this
        .onSizeChanged { state.size = it }
        .clipToBounds()
        .pointerInput(state) {
            if (onTap != null) detectTapGestures(onTap = { onTap() })
        }
        .pointerInput(state) {
            val slop = viewConfiguration.touchSlop
            val away = 90.dp.toPx()
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val velocity = androidx.compose.ui.input.pointer.util.VelocityTracker()
                velocity.addPosition(down.uptimeMillis, down.position)
                var moved = Offset.Zero
                var panning = false
                var pulling = false
                do {
                    val event = awaitPointerEvent()
                    val fingers = event.changes.count { it.pressed }
                    if (fingers == 0) break
                    event.changes.firstOrNull { it.id == down.id }?.let { velocity.addPosition(it.uptimeMillis, it.position) }
                    val zoom = event.calculateZoom()
                    val pan = event.calculatePan()
                    if (fingers >= 2) {
                        pulling = false
                        state.pull = 0f
                        state.transform(event.calculateCentroid(useCurrent = true), pan, zoom)
                        event.changes.forEach { if (it.positionChange() != Offset.Zero) it.consume() }
                        continue
                    }
                    if (!panning && !pulling) {
                        moved += pan
                        if (moved.getDistance() > slop) {
                            if (state.scale > 1f) panning = true
                            else if (onPulledAway != null && moved.y > kotlin.math.abs(moved.x)) pulling = true
                        }
                    }
                    if (panning) {
                        state.transform(event.calculateCentroid(useCurrent = true), pan, 1f)
                        event.changes.forEach { if (it.positionChange() != Offset.Zero) it.consume() }
                    } else if (pulling) {
                        state.pull = (state.pull + pan.y).coerceAtLeast(0f)
                        event.changes.forEach { if (it.positionChange() != Offset.Zero) it.consume() }
                    }
                } while (event.changes.any { it.pressed })
                if (pulling) {
                    val fast = velocity.calculateVelocity().y > 1500f
                    if (state.pull > away || fast) onPulledAway?.invoke() else scope.launch { state.release(ms) }
                }
            }
        }
        .graphicsLayer {
            scaleX = state.scale
            scaleY = state.scale
            translationX = state.offset.x
            translationY = state.offset.y + state.pull
        }
}

/**
 * A picture on the whole screen, on black: pinch to zoom, one finger to move it once zoomed; a
 * tap, a pull down, back or the close button leave.
 */
@Composable
fun WeldImageViewer(bitmap: ImageBitmap, onDismiss: () -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val state = remember { ZoomState() }
        // Pulled down, the black thins out as the picture goes.
        Box(Modifier.fillMaxSize()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = (1f - state.pull / (size.height * 0.5f)).coerceIn(0.2f, 1f) }
                    .background(Color.Black),
            )
            Image(
                bitmap,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().zoomable(
                    state,
                    aspect = bitmap.width.toFloat() / bitmap.height.coerceAtLeast(1),
                    onTap = onDismiss,
                    onPulledAway = onDismiss,
                ),
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .safeDrawingPadding()
                    .padding(8.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.45f)),
            ) {
                Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.weld_history_close), tint = Color.White)
            }
        }
    }
}

/**
 * A picture pinched where it is comes out over everything, as big as the fingers make it and
 * following them; let go, it goes back into its place. [active] while it's out (the picture
 * itself hidden meanwhile, [PeekOverlay] drawing it); [bounds], where it is in its window.
 */
class PeekState {
    var scale by mutableFloatStateOf(1f)
        private set
    var offset by mutableStateOf(Offset.Zero)
        private set
    var active by mutableStateOf(false)
        private set
    internal var bounds by mutableStateOf(androidx.compose.ui.geometry.Rect.Zero)

    internal fun start() {
        scale = 1f
        offset = Offset.Zero
        active = true
    }

    /** Zoomed by [zoom] around [centroid] (in the picture's own frame), moved by [pan]. */
    internal fun transform(centroid: Offset, pan: Offset, zoom: Float) {
        val next = (scale * zoom).coerceIn(1f, MAX_PEEK)
        val q = centroid - Offset(bounds.width / 2f, bounds.height / 2f)
        offset = (offset - q) * (next / scale) + q + pan
        scale = next
    }

    internal suspend fun settle(ms: Int) {
        if (ms > 0) {
            val s0 = scale
            val o0 = offset
            animate(0f, 1f, animationSpec = tween(ms)) { v, _ ->
                scale = s0 + (1f - s0) * v
                offset = o0 * (1f - v)
            }
        }
        scale = 1f
        offset = Offset.Zero
        active = false
    }
}

private const val MAX_PEEK = 8f

/**
 * Two fingers on the picture bring it out ([PeekState]); one finger alone still scrolls what
 * it's in, a tap still reaches what's under it. Following Weld's animation settings.
 */
fun Modifier.pinchToPeek(state: PeekState): Modifier = composed {
    val context = LocalContext.current
    val ms = remember { if (WeldSettings.isAnimationsEnabled(context)) (220 * WeldSettings.animationScale(context)).toInt() else 0 }
    val scope = rememberCoroutineScope()
    this
        .onGloballyPositioned {
            val at = it.positionInRoot()
            state.bounds = androidx.compose.ui.geometry.Rect(at, androidx.compose.ui.geometry.Size(it.size.width.toFloat(), it.size.height.toFloat()))
        }
        .pointerInput(state) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                var peeking = false
                do {
                    val event = awaitPointerEvent()
                    val fingers = event.changes.count { it.pressed }
                    // Once out, it follows what fingers are left until the last lifts.
                    if (fingers >= 2 || (peeking && fingers > 0)) {
                        if (!peeking) {
                            peeking = true
                            state.start()
                        }
                        state.transform(event.calculateCentroid(useCurrent = true), event.calculatePan(), event.calculateZoom())
                        event.changes.forEach { if (it.positionChange() != Offset.Zero) it.consume() }
                    }
                } while (event.changes.any { it.pressed })
                if (peeking) scope.launch { state.settle(ms) }
            }
        }
        .graphicsLayer { alpha = if (state.active) 0f else 1f }
}

/** The picture out ([PeekState]): over a darkening screen, from its place, zoomed and moved. */
@Composable
fun PeekOverlay(state: PeekState, bitmap: ImageBitmap) {
    if (!state.active) return
    val density = androidx.compose.ui.platform.LocalDensity.current
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = ((state.scale - 1f) / 1.5f).coerceIn(0f, 1f) }
                .background(Color.Black.copy(alpha = 0.85f)),
        )
        val b = state.bounds
        Image(
            bitmap,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .offset { androidx.compose.ui.unit.IntOffset(b.left.toInt(), b.top.toInt()) }
                .size(with(density) { b.width.toDp() }, with(density) { b.height.toDp() })
                .graphicsLayer {
                    scaleX = state.scale
                    scaleY = state.scale
                    translationX = state.offset.x
                    translationY = state.offset.y
                },
        )
    }
}
