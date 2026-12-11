/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */

package org.kde.kdeconnect.ui.compose.components

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.offset
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.preference.PreferenceManager

/**
 * Settings > Shadows: Weld's depth effects on or off. Read as Compose state, so a screen
 * already showing follows the switch at once.
 */
object WeldEffects {
    const val KEY_SHADOWS = "weld_shadows"

    var shadows by mutableStateOf(true)
        private set
    private var loaded = false

    /** Once per process, from the saved setting (KdeTheme calls this). */
    fun load(context: Context) {
        if (loaded) return
        loaded = true
        shadows = PreferenceManager.getDefaultSharedPreferences(context).getBoolean(KEY_SHADOWS, true)
    }

    fun setShadows(context: Context, enabled: Boolean) {
        loaded = true
        shadows = enabled
        PreferenceManager.getDefaultSharedPreferences(context).edit().putBoolean(KEY_SHADOWS, enabled).apply()
    }

    /** For View code, which can't observe the state: the setting as saved. */
    fun shadowsEnabled(context: Context): Boolean {
        load(context)
        return shadows
    }
}

/**
 * A soft shadow under [shape], as deep as [elevation] - or none, with Settings > Shadows off.
 *
 * Painted with the content rather than cast by the platform from an elevation, so it stays put
 * where elevation shadows drop out: inside a fading or scaling layer (an item appearing, a button
 * popping in, the list stretching at its end), where they vanished or came out boxed in. Place it
 * in a Surface's modifier, after any size and press-scale, with the Surface's own shadowElevation
 * left at zero.
 */
fun Modifier.weldShadow(shape: Shape, elevation: Dp): Modifier =
    if (!WeldEffects.shadows || elevation <= 0.dp) this
    else dropShadow(shape) {
        val e = elevation.toPx()
        radius = e * 1.8f
        offset = Offset(0f, e * 0.55f)
        color = Color.Black
        alpha = SHADOW_ALPHA
    }

/** [weldShadow] with an elevation that changes every frame (a press sinking): read while
 * drawing, so the animation redraws the shadow without recomposing. */
fun Modifier.weldShadow(shape: Shape, elevation: () -> Dp): Modifier =
    if (!WeldEffects.shadows) this
    else dropShadow(shape) {
        val e = elevation().toPx()
        radius = e * 1.8f
        offset = Offset(0f, e * 0.55f)
        color = Color.Black
        alpha = if (e <= 0f) 0f else SHADOW_ALPHA
    }

private const val SHADOW_ALPHA = 0.2f

/**
 * A page under the activity's toolbar: its scrolling reaches the toolbar too, so the toolbar's
 * band (and its shadow) comes in as the page scrolls under it - as it does for the settings lists,
 * which are Views and tell it by themselves.
 */
@androidx.compose.runtime.Composable
fun UnderToolbar(content: @androidx.compose.runtime.Composable () -> Unit) {
    androidx.compose.foundation.layout.Box(
        Modifier
            .fillMaxSize()
            .nestedScroll(androidx.compose.ui.platform.rememberNestedScrollInteropConnection()),
    ) { content() }
}

/**
 * Takes up [room] less on every side than its content, which is drawn [room] further out: give
 * the content padding(room) inside, and a layer applied here (an AnimatedVisibility's fade or
 * scale) has that room for the content's shadow, instead of cutting it along the content's edge.
 */
fun Modifier.shadowRoom(room: Dp): Modifier = layout { measurable, constraints ->
    val r = room.roundToPx()
    val placeable = measurable.measure(constraints.offset(2 * r, 2 * r))
    layout((placeable.width - 2 * r).coerceAtLeast(0), (placeable.height - 2 * r).coerceAtLeast(0)) { placeable.place(-r, -r) }
}
