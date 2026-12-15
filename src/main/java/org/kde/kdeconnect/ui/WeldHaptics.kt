/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */

package org.kde.kdeconnect.ui

import android.content.Context
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.annotation.RequiresApi
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.preference.PreferenceManager

/**
 * Weld's taps you can feel, at the strength chosen in Settings > Vibration (or none).
 *
 * Every Weld screen in Compose gets these through LocalHapticFeedback (see [compose], provided by
 * KdeTheme), so a component just asks for a toggle or a click; settings rows ask through
 * [preferenceClicked]. They play the platform's own haptic primitives where the phone has them -
 * crisp, short taps - scaled to the chosen strength, and a short pulse of matching strength
 * elsewhere. They're touch feedback to the system too: turning touch feedback off in Android's
 * settings silences them as well.
 */
object WeldHaptics {
    const val KEY_LEVEL = "weld_haptics_level"

    enum class Level(val scale: Float) { OFF(0f), LIGHT(0.4f), MEDIUM(0.7f), STRONG(1f) }

    /** What happened, from the lightest feel to the most distinct. */
    enum class Kind {
        /** Touching an element: opening a row, a tab - the lightest. */
        TAP,
        /** A button: pair, search again, a menu. */
        CLICK,
        TOGGLE_ON,
        /** Lighter than on, so the two tell apart without looking. */
        TOGGLE_OFF,
        /** Something worked out (paired): two quick clicks. */
        CONFIRM,
        /** Something didn't (rejected, not allowed): a softer, duller double. */
        REJECT,
        LONG_PRESS,
    }

    fun level(context: Context): Level =
        PreferenceManager.getDefaultSharedPreferences(context).getString(KEY_LEVEL, null)
            ?.let { value -> Level.entries.firstOrNull { it.name == value } }
            ?: Level.MEDIUM

    fun perform(context: Context, kind: Kind, level: Level = level(context)) {
        if (level == Level.OFF) return
        val vibrator = vibrator(context) ?: return
        if (!vibrator.hasVibrator()) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            // Android 7: no vibration effects yet, only a plain pulse, its strength from its length.
            val (millis, _) = pulse(kind)
            @Suppress("DEPRECATION")
            vibrator.vibrate((millis * level.scale).toLong().coerceAtLeast(4L))
            return
        }
        val effect = effect(vibrator, kind, level.scale) ?: return
        if (Build.VERSION.SDK_INT >= 33) {
            vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH))
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(
                effect,
                android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).build(),
            )
        }
    }

    /** A settings row was tapped: a switch is felt as the toggle it is, anything else as a tap. */
    fun preferenceClicked(context: Context, preference: androidx.preference.Preference) {
        val kind = when (preference) {
            is androidx.preference.TwoStatePreference -> if (preference.isChecked) Kind.TOGGLE_ON else Kind.TOGGLE_OFF
            else -> Kind.TAP
        }
        perform(context, kind)
    }

    /** For LocalHapticFeedback: Compose's feedback types, played as Weld's. */
    fun compose(context: Context): HapticFeedback = object : HapticFeedback {
        override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
            val kind = when (hapticFeedbackType) {
                HapticFeedbackType.ToggleOn -> Kind.TOGGLE_ON
                HapticFeedbackType.ToggleOff -> Kind.TOGGLE_OFF
                HapticFeedbackType.Confirm -> Kind.CONFIRM
                HapticFeedbackType.Reject -> Kind.REJECT
                HapticFeedbackType.LongPress -> Kind.LONG_PRESS
                HapticFeedbackType.ContextClick, HapticFeedbackType.KeyboardTap -> Kind.CLICK
                // SegmentTick, VirtualKey, SegmentFrequentTick, TextHandleMove, gesture ticks...
                else -> Kind.TAP
            }
            perform(context, kind)
        }
    }

    private fun vibrator(context: Context): Vibrator? =
        if (Build.VERSION.SDK_INT >= 31) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun effect(vibrator: Vibrator, kind: Kind, scale: Float): VibrationEffect? {
        if (Build.VERSION.SDK_INT >= 30 && primitivesSupported(vibrator)) {
            val tick = VibrationEffect.Composition.PRIMITIVE_TICK
            val click = VibrationEffect.Composition.PRIMITIVE_CLICK
            fun s(v: Float) = (v * scale).coerceIn(0f, 1f)
            return VibrationEffect.startComposition().apply {
                when (kind) {
                    Kind.TAP -> addPrimitive(tick, s(0.6f))
                    Kind.CLICK -> addPrimitive(click, s(0.55f))
                    Kind.TOGGLE_ON -> addPrimitive(click, s(0.8f))
                    Kind.TOGGLE_OFF -> addPrimitive(tick, s(0.9f))
                    Kind.CONFIRM -> {
                        addPrimitive(click, s(0.6f))
                        addPrimitive(click, s(0.9f), 70)
                    }
                    Kind.REJECT -> {
                        addPrimitive(tick, s(0.9f))
                        addPrimitive(tick, s(0.6f), 90)
                    }
                    Kind.LONG_PRESS -> addPrimitive(click, s(1f))
                }
            }.compose()
        }
        // Without primitives: short pulses, their strength from the amplitude where it can be set.
        val (millis, amplitude) = pulse(kind)
        return if (vibrator.hasAmplitudeControl()) {
            VibrationEffect.createOneShot(millis, (255 * amplitude * scale).toInt().coerceIn(1, 255))
        } else {
            // On/off motors only: the strength has to come from the length instead.
            VibrationEffect.createOneShot((millis * scale).toLong().coerceAtLeast(4L), VibrationEffect.DEFAULT_AMPLITUDE)
        }
    }

    /** A plain pulse for [kind]: its length, and its strength where the amplitude can be set. */
    private fun pulse(kind: Kind): Pair<Long, Float> = when (kind) {
        Kind.TAP -> 8L to 0.5f
        Kind.CLICK -> 12L to 0.6f
        Kind.TOGGLE_ON -> 16L to 0.8f
        Kind.TOGGLE_OFF -> 10L to 0.7f
        Kind.CONFIRM, Kind.REJECT -> 22L to 0.8f
        Kind.LONG_PRESS -> 25L to 1f
    }

    private var primitivesChecked: Boolean? = null

    private fun primitivesSupported(vibrator: Vibrator): Boolean =
        primitivesChecked ?: (Build.VERSION.SDK_INT >= 30 && vibrator.areAllPrimitivesSupported(
            VibrationEffect.Composition.PRIMITIVE_TICK,
            VibrationEffect.Composition.PRIMITIVE_CLICK,
        )).also { primitivesChecked = it }
}
