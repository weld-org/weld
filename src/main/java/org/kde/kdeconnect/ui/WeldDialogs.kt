/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */
package org.kde.kdeconnect.ui

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.preference.ListPreference
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.radiobutton.MaterialRadioButton
import org.kde.kdeconnect_tp.R

/** Weld's dialogs made of Views (the settings screens'), looking like its Compose ones. */
object WeldDialogs {

    /**
     * A dialog that only tells something: a tap anywhere on it closes it. Its text, when it
     * doesn't fit (eg. sideways), fades out towards an edge with more beyond it and shows a slim
     * scroll thumb.
     */
    fun showInfo(context: Context, title: CharSequence?, message: CharSequence?): AlertDialog {
        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton(android.R.string.ok, null)
            .show()
        val close = View.OnClickListener { dialog.dismiss() }
        dialog.window?.decorView?.findViewById<View>(androidx.appcompat.R.id.parentPanel)?.setOnClickListener(close)
        dialog.findViewById<TextView>(android.R.id.message)?.setOnClickListener(close)
        dialog.findViewById<View>(androidx.appcompat.R.id.alertTitle)?.setOnClickListener(close)
        dialog.findViewById<View>(androidx.appcompat.R.id.scrollView)?.let { showScrolling(it) }
        return dialog
    }

    /** On a scrolling view: a fade at an edge with more beyond it, and a slim thumb kept in sight
     * (not only while moving) - drawn only when there is more than fits. */
    fun showScrolling(view: View) {
        val density = view.resources.displayMetrics.density
        view.isVerticalFadingEdgeEnabled = true
        view.setFadingEdgeLength((28 * density).toInt())
        view.isVerticalScrollBarEnabled = true
        view.isScrollbarFadingEnabled = false
        view.scrollBarStyle = View.SCROLLBARS_INSIDE_OVERLAY
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val color = MaterialColors.getColor(view, com.google.android.material.R.attr.colorOnSurfaceVariant)
            view.verticalScrollbarThumbDrawable = GradientDrawable().apply {
                cornerRadius = 2 * density
                setColor(color)
                alpha = 115
            }
            view.scrollBarSize = (3 * density).toInt()
        }
    }

    /**
     * [pref]'s choices, in Weld's dialog: a radio and the name each, and a small "Default" pill on
     * the one it starts on (see [WeldSettings.markDefaultChoice]), all pills lined up at the end.
     * A tap picks and closes, as the stock list does.
     */
    fun showChoices(pref: ListPreference) {
        val context = pref.context
        val entries = pref.entries ?: return
        val values = pref.entryValues ?: return
        val current = pref.findIndexOfValue(pref.value)
        val default = values.indexOfFirst { it.toString() == pref.extras.getString(WeldSettings.EXTRA_DEFAULT_CHOICE) }
        val adapter = object : BaseAdapter() {
            override fun getCount() = entries.size
            override fun getItem(position: Int) = entries[position]
            override fun getItemId(position: Int) = position.toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val row = convertView ?: LayoutInflater.from(parent.context).inflate(R.layout.weld_choice_row, parent, false)
                row.findViewById<MaterialRadioButton>(R.id.choice_radio).isChecked = position == current
                row.findViewById<TextView>(R.id.choice_label).text = entries[position]
                val tag = row.findViewById<TextView>(R.id.choice_default)
                tag.visibility = if (position == default) View.VISIBLE else View.GONE
                tag.background = GradientDrawable().apply {
                    cornerRadius = 100f
                    setColor(MaterialColors.getColor(tag, com.google.android.material.R.attr.colorSecondaryContainer))
                }
                return row
            }
        }
        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle(pref.dialogTitle ?: pref.title)
            .setAdapter(adapter) { _, which ->
                val value = values[which].toString()
                if (pref.callChangeListener(value)) pref.value = value
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
        dialog.listView?.let { showScrolling(it) }
    }
}
