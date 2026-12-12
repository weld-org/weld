/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */

package org.kde.kdeconnect.ui.compose.components

import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties

/**
 * A menu opened by a long press, where the finger is: [at] is the press, relative to the anchor
 * (the element this is placed in). It grows out of that point with a soft spring while fading in,
 * and shrinks back into it as it closes - opening down and to the right of the finger, or up/left
 * where the screen has no room. Rounded, raised like the page's cards; a tap outside closes it.
 * Its items are ordinary DropdownMenuItems.
 */
@Composable
fun WeldContextMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    at: IntOffset,
    content: @Composable ColumnScope.() -> Unit,
) {
    val state = remember { MutableTransitionState(false) }
    state.targetState = expanded
    if (!state.currentState && !state.targetState && state.isIdle) return

    val density = LocalDensity.current
    // Room around the card inside the popup's window, for its shadow - the window ends there.
    val room = with(density) { SHADOW_ROOM.roundToPx() }
    val margin = with(density) { 8.dp.roundToPx() }
    // Which corner it opened from: it grows out of (and back into) that one, under the finger.
    val origin = remember { mutableStateOf(TransformOrigin(0f, 0f)) }
    val provider = remember(at, room, margin) {
        object : PopupPositionProvider {
            override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
                val pressX = anchorBounds.left + at.x
                val pressY = anchorBounds.top + at.y
                val w = popupContentSize.width - 2 * room
                val h = popupContentSize.height - 2 * room
                val left = pressX + w <= windowSize.width - margin
                val down = pressY + h <= windowSize.height - margin
                val x = (if (left) pressX else pressX - w).coerceIn(margin, (windowSize.width - margin - w).coerceAtLeast(margin))
                val y = (if (down) pressY else pressY - h).coerceIn(margin, (windowSize.height - margin - h).coerceAtLeast(margin))
                origin.value = TransformOrigin(if (left) 0f else 1f, if (down) 0f else 1f)
                return IntOffset(x - room, y - room)
            }
        }
    }
    Popup(popupPositionProvider = provider, onDismissRequest = onDismissRequest, properties = PopupProperties(focusable = true)) {
        val transition = rememberTransition(state, label = "contextMenu")
        val scale by transition.animateFloat(
            transitionSpec = { if (targetState) spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow) else tween(110) },
            label = "menuScale",
        ) { if (it) 1f else 0.6f }
        val alpha by transition.animateFloat(
            transitionSpec = { tween(if (targetState) 150 else 110) },
            label = "menuAlpha",
        ) { if (it) 1f else 0f }
        val shape = RoundedCornerShape(20.dp)
        Surface(
            shape = shape,
            color = MaterialTheme.colorScheme.surfaceContainer,
            tonalElevation = 2.dp,
            modifier = Modifier
                .padding(SHADOW_ROOM)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    this.alpha = alpha
                    transformOrigin = origin.value
                }
                .weldShadow(shape, 6.dp),
        ) {
            Column(Modifier.width(IntrinsicSize.Max).widthIn(min = 200.dp).padding(vertical = 8.dp), content = content)
        }
    }
}

private val SHADOW_ROOM = 16.dp
