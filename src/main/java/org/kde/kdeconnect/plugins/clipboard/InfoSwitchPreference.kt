/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */
package org.kde.kdeconnect.plugins.clipboard

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.widget.TextView
import androidx.preference.PreferenceViewHolder
import androidx.preference.SwitchPreference
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.kde.kdeconnect_tp.R

/**
 * The switch row used throughout the Clipboard settings screen: fixed height, one-line title,
 * summary capped at two lines (preference_switch_with_info.xml), so every row is the same size.
 *
 * Because those caps can cut text short, a small (i) next to the title opens the full text in a
 * dialog - shown only when there actually is more to read: [fullDescription] was set, or the
 * title/summary is really ellipsized at its current width. With nothing hidden there's no (i), and
 * tapping anywhere on the row toggles the switch like any stock SwitchPreference; with an (i), the
 * title/summary area opens the dialog and the switch itself still toggles.
 */
class InfoSwitchPreference(context: Context, attrs: AttributeSet?) : SwitchPreference(context, attrs) {
    init {
        layoutResource = R.layout.preference_switch_with_info
    }

    var fullDescription: CharSequence? = null

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        val content = holder.findViewById(R.id.content) ?: return
        val info = holder.findViewById(R.id.button_info) ?: return
        val titleView = holder.findViewById(android.R.id.title) as? TextView
        val summaryView = holder.findViewById(android.R.id.summary) as? TextView

        // One line each (the library sets its own line count on bind, over the layout's): what
        // doesn't fit is behind the (i).
        summaryView?.apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        val divider = holder.findViewById(R.id.info_divider)
        info.setOnClickListener { showDialog() }
        // Same grey on every row; dimmed with the rest of a row that's off, still opening its text.
        (info as? android.widget.ImageView)?.let { icon ->
            val grey = com.google.android.material.color.MaterialColors.getColor(icon, com.google.android.material.R.attr.colorOnSurfaceVariant)
            icon.imageTintList = android.content.res.ColorStateList.valueOf(grey)
            icon.alpha = if (isEnabled) 1f else 0.38f
        }

        fun showInfo(show: Boolean) {
            info.visibility = if (show) View.VISIBLE else View.GONE
            divider?.visibility = info.visibility
            if (show) {
                content.setOnClickListener { showDialog() }
            } else {
                content.setOnClickListener(null)
                content.isClickable = false // let taps fall through to the row's own toggle
            }
        }

        val hasLongerText = fullDescription != null && fullDescription.toString() != summary?.toString()
        if (hasLongerText) {
            showInfo(true)
        } else {
            showInfo(false)
            // Ellipsizing is only known after layout, at the row's real width.
            content.post { showInfo(titleView.isEllipsized() || summaryView.isEllipsized()) }
        }
    }

    private fun showDialog() {
        val body = fullDescription ?: summary
        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle(title)
            .setMessage(body)
            .setPositiveButton(android.R.string.ok, null)
            .show()
        // It only tells something: a tap anywhere on it closes it (as Weld's other info dialogs).
        // Its text, when it scrolls, fades out towards an edge with more beyond it.
        val close = View.OnClickListener { dialog.dismiss() }
        dialog.window?.decorView?.findViewById<View>(androidx.appcompat.R.id.parentPanel)?.setOnClickListener(close)
        dialog.findViewById<TextView>(android.R.id.message)?.setOnClickListener(close)
        dialog.findViewById<View>(androidx.appcompat.R.id.scrollView)?.apply {
            isVerticalFadingEdgeEnabled = true
            setFadingEdgeLength((28 * resources.displayMetrics.density).toInt())
        }
        dialog.findViewById<View>(androidx.appcompat.R.id.alertTitle)?.setOnClickListener(close)
    }

    private fun TextView?.isEllipsized(): Boolean {
        val layout = this?.layout ?: return false
        return (0 until layout.lineCount).any { layout.getEllipsisCount(it) > 0 }
    }
}
