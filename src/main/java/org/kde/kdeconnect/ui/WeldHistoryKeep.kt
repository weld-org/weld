/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */
package org.kde.kdeconnect.ui

import android.content.Context
import android.content.res.ColorStateList
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.preference.Preference
import com.google.android.material.button.MaterialButton
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.slider.Slider
import org.kde.kdeconnect.WeldMessageLog
import org.kde.kdeconnect_tp.R

/**
 * Settings > History > Keep history for: how long, on a slider going from minutes through hours
 * and days to weeks (up to a month), with what the history takes on the phone and a way to clear
 * it, in one dialog. The row says both: "1 week · 3.2 MB".
 */
object WeldHistoryKeep {
    /** The slider's stops, in minutes: closer together where a step matters more. */
    val STEPS = listOf(
        5, 10, 15, 30,
        60, 2 * 60, 3 * 60, 6 * 60, 12 * 60,
        1440, 2 * 1440, 3 * 1440, 4 * 1440, 5 * 1440, 6 * 1440,
        7 * 1440, 10 * 1440, 14 * 1440, 21 * 1440, 30 * 1440,
    )

    /** [minutes] as said: "5 minutes", "6 hours", "3 days", "2 weeks", "1 month". */
    fun text(context: Context, minutes: Int): String {
        val r = context.resources
        return when {
            minutes < 60 -> r.getQuantityString(R.plurals.weld_duration_minutes, minutes, minutes)
            minutes < 1440 -> (minutes / 60).let { r.getQuantityString(R.plurals.weld_duration_hours, it, it) }
            minutes >= WeldMessageLog.MAX_KEEP_MINUTES -> context.getString(R.string.weld_duration_month)
            minutes % (7 * 1440) == 0 -> (minutes / (7 * 1440)).let { r.getQuantityString(R.plurals.weld_duration_weeks, it, it) }
            else -> (minutes / 1440).let { r.getQuantityString(R.plurals.weld_duration_days, it, it) }
        }
    }

    /** The stop nearest [minutes] (a value set before the slider had it). */
    private fun nearestStep(minutes: Int) = STEPS.indices.minBy { kotlin.math.abs(STEPS[it] - minutes) }

    /** Works out the history's size away from the main thread, then hands it over on it. */
    private fun measure(context: Context, done: (Long) -> Unit) {
        val app = context.applicationContext
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        Thread { val bytes = WeldMessageLog.sizeBytes(app); main.post { done(bytes) } }.start()
    }

    /** The Settings row. */
    fun preference(context: Context): KeepPreference = KeepPreference(context)

    class KeepPreference(context: Context) : Preference(context) {
        init {
            key = WeldMessageLog.KEY_KEEP_MINUTES
            isPersistent = false
            setTitle(R.string.settings_history_days_title)
            refresh()
            setOnPreferenceClickListener { showDialog(this) { refresh(); changed?.invoke() }; true }
        }

        /** Runs after its dialog changed something (how long, or cleared): for the rows around it. */
        var changed: (() -> Unit)? = null

        // How long only: what the history takes is under Clear history, right below.
        fun refresh() {
            summary = text(context, WeldMessageLog.keepMinutes(context))
        }
    }

    /**
     * Settings > History's own "Clear history" row, for clearing it in one tap (and a yes) rather
     * than through the keep dialog: what it takes under it, greyed out while there's nothing to
     * clear.
     */
    fun clearPreference(context: Context): ClearPreference = ClearPreference(context)

    class ClearPreference(context: Context) : Preference(context) {
        init {
            key = "weld_history_clear"
            isPersistent = false
            title = android.text.SpannableString(context.getString(R.string.weld_history_clear)).apply {
                // Red, as what can't be undone.
                val red = com.google.android.material.color.MaterialColors.getColor(context, androidx.appcompat.R.attr.colorError, android.graphics.Color.RED)
                setSpan(android.text.style.ForegroundColorSpan(red), 0, length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            refresh()
            setOnPreferenceClickListener {
                MaterialAlertDialogBuilder(context)
                    .setTitle(R.string.weld_history_clear_confirm)
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(R.string.weld_history_clear) { _, _ ->
                        WeldMessageLog.clear(context)
                        // After the deleting (queued on the history's own thread) has had its moment.
                        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ refresh() }, 300)
                    }
                    .show()
                true
            }
        }

        fun refresh() {
            measure(context) { bytes ->
                WeldMessageLog.ensureLoaded(context)
                val empty = WeldMessageLog.entries.isEmpty()
                summary = if (empty) context.getString(R.string.settings_history_size_empty)
                else context.getString(R.string.settings_history_size, WeldMessageLog.sizeText(context, bytes))
                isEnabled = !empty
            }
        }
    }

    private fun showDialog(pref: Preference, changed: () -> Unit) {
        val context = pref.context
        val density = context.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()
        val variant = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurfaceVariant, 0)

        val shown = TextView(context).apply {
            setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_HeadlineSmall)
            setTextColor(MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary, 0))
        }
        val slider = Slider(context).apply {
            valueFrom = 0f
            valueTo = (STEPS.size - 1).toFloat()
            stepSize = 1f
            value = nearestStep(WeldMessageLog.keepMinutes(context)).toFloat()
            // The value is said above it, larger: no bubble over the thumb.
            labelBehavior = com.google.android.material.slider.LabelFormatter.LABEL_GONE
            isTickVisible = false
        }
        fun show() { shown.text = text(context, STEPS[slider.value.toInt()]) }
        show()
        slider.addOnChangeListener { _, _, fromUser ->
            show()
            if (fromUser) slider.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
        }
        fun small(text: String, gravity: Int) = TextView(context).apply {
            this.text = text
            setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_LabelMedium)
            setTextColor(variant)
            this.gravity = gravity
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val ends = LinearLayout(context).apply {
            setPadding(dp(16), 0, dp(16), 0)
            addView(small(text(context, STEPS.first()), Gravity.START))
            addView(small(text(context, STEPS.last()), Gravity.END))
        }

        // What it takes, and clearing it - where how long it's kept is set.
        val size = TextView(context).apply {
            setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyMedium)
            setTextColor(variant)
            text = context.getString(R.string.settings_history_size_measuring)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val error = MaterialColors.getColor(context, androidx.appcompat.R.attr.colorError, 0)
        val clear = MaterialButton(context, null, androidx.appcompat.R.attr.borderlessButtonStyle).apply {
            setText(R.string.weld_history_clear)
            setTextColor(error)
            rippleColor = ColorStateList.valueOf(error and 0x1FFFFFFF)
            setIconResource(R.drawable.ic_delete)
            iconTint = ColorStateList.valueOf(error)
            iconSize = dp(18)
        }
        fun showSize() = measure(context) { bytes ->
            WeldMessageLog.ensureLoaded(context)
            val empty = WeldMessageLog.entries.isEmpty()
            size.text = if (empty) context.getString(R.string.settings_history_size_empty)
            else context.getString(R.string.settings_history_size, WeldMessageLog.sizeText(context, bytes))
            clear.isEnabled = !empty
            clear.alpha = if (empty) 0.38f else 1f
        }
        showSize()
        clear.setOnClickListener {
            MaterialAlertDialogBuilder(context)
                .setTitle(R.string.weld_history_clear_confirm)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.weld_history_clear) { _, _ ->
                    WeldMessageLog.clear(context)
                    // After the deleting (queued on the history's own thread) has had its moment.
                    size.postDelayed({ showSize(); changed() }, 300)
                }
                .show()
        }
        val storage = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(20), 0, 0)
            addView(size)
            addView(clear)
        }

        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(8), dp(24), 0)
            addView(shown)
            // The slider's track starts a thumb's width in: the bar reaches out to line it up.
            addView(slider, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8); marginStart = -dp(16); marginEnd = -dp(16) })
            addView(ends, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginStart = -dp(16); marginEnd = -dp(16) })
            addView(View(context).apply {
                setBackgroundColor(MaterialColors.getColor(context, com.google.android.material.R.attr.colorOutlineVariant, 0))
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)).apply { topMargin = dp(20) })
            addView(storage)
        }

        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.settings_history_days_title)
            .setView(content)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val minutes = STEPS[slider.value.toInt()]
                if (minutes != WeldMessageLog.keepMinutes(context)) WeldMessageLog.setKeepMinutes(context, minutes)
                changed()
            }
            .show()
    }
}
