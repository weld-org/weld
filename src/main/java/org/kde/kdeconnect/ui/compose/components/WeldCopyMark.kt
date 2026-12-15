/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */

package org.kde.kdeconnect.ui.compose.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.delay
import org.kde.kdeconnect.ui.WeldSettings
import org.kde.kdeconnect_tp.R

/** Whether a copy just happened: [copied] for a moment after [copy]; copying again starts it over. */
@Stable
class CopyTick internal constructor() {
    internal var copies by mutableIntStateOf(0)
    var copied by mutableStateOf(false)
        internal set

    fun copy() {
        copies++
    }
}

@Composable
fun rememberCopyTick(): CopyTick {
    val tick = remember { CopyTick() }
    LaunchedEffect(tick.copies) {
        if (tick.copies == 0) return@LaunchedEffect
        tick.copied = true
        delay(COPIED_MARK_MS)
        tick.copied = false
    }
    return tick
}

/**
 * The copy mark, turning into a tick for a moment after a copy (see [rememberCopyTick]) - popping
 * in, at Weld's animation speed; with Weld's animations off it simply changes.
 */
@Composable
fun WeldCopyMark(
    copied: Boolean,
    size: Dp,
    tint: Color,
    copyDescription: String?,
    copiedDescription: String?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val on = remember { WeldSettings.isAnimationsEnabled(context) }
    val scale = remember { WeldSettings.animationScale(context) }
    fun ms(fast: Int) = (fast * scale).toInt()
    AnimatedContent(
        copied,
        transitionSpec = {
            if (!on) {
                EnterTransition.None togetherWith ExitTransition.None
            } else {
                (fadeIn(tween(ms(160))) + scaleIn(spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMedium / scale.coerceAtLeast(0.25f)), initialScale = 0.4f)) togetherWith
                    (fadeOut(tween(ms(120))) + scaleOut(tween(ms(120)), targetScale = 0.6f))
            }
        },
        contentAlignment = Alignment.Center,
        label = "copyMark",
        modifier = modifier.size(size),
    ) { done ->
        if (done) {
            Icon(Icons.Filled.Check, contentDescription = copiedDescription, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(size))
        } else {
            Icon(painterResource(R.drawable.ic_weld_copy_24dp), contentDescription = copyDescription, tint = tint, modifier = Modifier.size(size))
        }
    }
}

/** How long the tick stays after copying. */
const val COPIED_MARK_MS = 1800L
