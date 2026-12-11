/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */

package org.kde.kdeconnect.ui.compose.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Softens the edges of a scrolling area where there's more to read past them: text fades out
 * towards that edge instead of being cut along a line. An edge with nothing beyond it stays sharp,
 * so text that fits is never faded, and the fade comes and goes as the scroll reaches an end.
 * Goes before the [state]'s verticalScroll, so it masks the visible area, not the content.
 */
@Composable
fun Modifier.scrollEdgeFade(state: ScrollState, length: Dp = 28.dp): Modifier {
    val top by animateFloatAsState(if (state.canScrollBackward) 1f else 0f, tween(180), label = "fadeTop")
    val bottom by animateFloatAsState(if (state.canScrollForward) 1f else 0f, tween(180), label = "fadeBottom")
    return this
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val len = length.toPx()
            if (top > 0f) {
                drawRect(
                    Brush.verticalGradient(listOf(Color.Black.copy(alpha = 1f - top), Color.Black), startY = 0f, endY = len),
                    blendMode = BlendMode.DstIn,
                )
            }
            if (bottom > 0f) {
                drawRect(
                    Brush.verticalGradient(listOf(Color.Black, Color.Black.copy(alpha = 1f - bottom)), startY = size.height - len, endY = size.height),
                    blendMode = BlendMode.DstIn,
                )
            }
        }
}
