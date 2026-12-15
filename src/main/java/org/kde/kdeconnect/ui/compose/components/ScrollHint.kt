/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */
package org.kde.kdeconnect.ui.compose.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.unit.dp

/** While [scroll] has more than fits: a slim thumb along the right edge (from [top] down),
 * saying there's more and where in it this is. */
fun Modifier.scrollHint(scroll: androidx.compose.foundation.ScrollState, color: androidx.compose.ui.graphics.Color, top: androidx.compose.ui.unit.Dp = 0.dp): Modifier =
    drawWithContent {
        drawContent()
        val max = scroll.maxValue
        if (max <= 0 || max == Int.MAX_VALUE) return@drawWithContent
        val topPx = top.toPx()
        val bottom = size.height - 8.dp.toPx()
        val track = bottom - topPx
        if (track <= 0f) return@drawWithContent
        val thumb = (track * size.height / (size.height + max)).coerceAtLeast(18.dp.toPx())
        val y = topPx + (track - thumb) * scroll.value / max
        val width = 3.dp.toPx()
        drawRoundRect(
            color.copy(alpha = 0.45f),
            topLeft = androidx.compose.ui.geometry.Offset(size.width - width - 5.dp.toPx(), y),
            size = androidx.compose.ui.geometry.Size(width, thumb),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(width / 2),
        )
    }
