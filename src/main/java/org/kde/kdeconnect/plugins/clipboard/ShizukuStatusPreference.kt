/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */
package org.kde.kdeconnect.plugins.clipboard

import android.content.Context
import android.util.AttributeSet
import android.view.View
import androidx.preference.Preference
import androidx.preference.PreferenceViewHolder
import org.kde.kdeconnect_tp.R

/**
 * The Shizuku sync status row, with a trailing "check connection" icon button in its standard
 * widget_frame slot (see [PluginPreference][org.kde.kdeconnect.ui.PluginPreference] for the same
 * pattern used elsewhere in this app) - previously a whole separate Preference row below this one
 * with its own title/summary, which read as "a setting" rather than "a button to press" on a
 * status row that already describes itself.
 */
class ShizukuStatusPreference(context: Context, attrs: AttributeSet?) : Preference(context, attrs) {
    init {
        layoutResource = R.layout.preference_fixed_height_with_icon
        widgetLayoutResource = R.layout.preference_widget_refresh_button
    }

    var onRecheckClick: (() -> Unit)? = null

    /** Nothing to retry while sync itself is off - hidden rather than just disabled, same as the
     * standalone row this replaced. */
    var showRecheckButton: Boolean = true
        set(value) {
            if (field == value) return
            field = value
            notifyChanged()
        }

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        val button = holder.findViewById(R.id.button_refresh)
        button.visibility = if (showRecheckButton) View.VISIBLE else View.GONE
        button.contentDescription = context.getString(R.string.clipboard_preference_title_shizuku_recheck)
        button.setOnClickListener {
            // The recheck is often effectively instant (already connected, nothing to do), so
            // without this the button just sat still after being tapped - no feedback that
            // anything happened at all until the Snackbar (which itself only shows briefly).
            // A quick spin is a cheap, immediate "yes, this did something" regardless of outcome.
            button.animate().rotationBy(360f).setDuration(400).start()
            onRecheckClick?.invoke()
        }
    }
}
