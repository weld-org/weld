/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */
package org.kde.kdeconnect.plugins.clipboard

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.annotation.SuppressLint
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceGroupAdapter
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.color.MaterialColors

/**
 * A plain hairline between rows, the standard Android Settings look. Drawn directly because
 * Preference's own per-row divider opt-in (mAllowDividerAbove/Below) has no public setter in this
 * androidx.preference version - confirmed by decompiling the library.
 */
@SuppressLint("RestrictedApi") // PreferenceGroupAdapter.getItem: only used to spot category headings
fun RecyclerView.addHairlineDividers() {
    val paint = Paint().apply {
        color = MaterialColors.getColor(this@addHairlineDividers, com.google.android.material.R.attr.colorOutlineVariant, Color.GRAY)
        strokeWidth = resources.displayMetrics.density
    }
    addItemDecoration(object : RecyclerView.ItemDecoration() {
        override fun onDraw(canvas: Canvas, parent: RecyclerView, state: RecyclerView.State) {
            // No line below the last row (nothing to separate it from), nor below a category
            // heading - lines separate rows, they shouldn't underline headings.
            val adapter = parent.adapter as? PreferenceGroupAdapter
            for (i in 0 until parent.childCount - 1) {
                val child = parent.getChildAt(i)
                val position = parent.getChildAdapterPosition(child)
                if (position != RecyclerView.NO_POSITION && adapter?.getItem(position) is PreferenceCategory) continue
                val y = child.bottom.toFloat()
                canvas.drawLine(child.left.toFloat(), y, child.right.toFloat(), y, paint)
            }
        }
    })
}
