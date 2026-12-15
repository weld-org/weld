/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */
package org.kde.kdeconnect.plugins.clipboard

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceGroupAdapter
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.color.MaterialColors

/**
 * Draws a preference list the way Weld's Compose pages look (device page, Devices list): the rows
 * of each section sit on one rounded, slightly raised card, inset from the screen edges, with
 * hairlines between rows; category headings stay outside the cards, above them. Done purely as a
 * RecyclerView decoration, so the preference screens themselves - upstream's included - keep
 * their own code and only need this one call. Skipped in the classic design.
 */
@SuppressLint("RestrictedApi") // PreferenceGroupAdapter.getItem: only used to spot category headings
fun RecyclerView.addCardGroups() {
    // The classic design (Settings) keeps upstream's own flat lists.
    if (org.kde.kdeconnect.ui.WeldBottomNav.isClassicDrawerPreferred(context)) return
    val density = resources.displayMetrics.density
    val margin = (16 * density).toInt()
    val gap = (8 * density).toInt()
    val radius = 12 * density
    val inset = 16 * density
    // On wide screens (landscape, tablets) the cards stop growing and stay centred: rows
    // stretched across the whole width put the switches far from what they switch.
    val maxWidth = (MAX_CARD_LIST_WIDTH_DP * density).toInt()

    val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = MaterialColors.getColor(this@addCardGroups, com.google.android.material.R.attr.colorSurfaceContainer, Color.DKGRAY)
    }
    // Settings > Shadows: followed on every draw, so the switch shows at once.
    val shadowOn = { org.kde.kdeconnect.ui.compose.components.WeldEffects.shadowsEnabled(context) }
    var shadowShown: Boolean? = null
    val linePaint = Paint().apply {
        color = MaterialColors.getColor(this@addCardGroups, com.google.android.material.R.attr.colorOutlineVariant, Color.GRAY)
        alpha = 128
        strokeWidth = density
    }
    // Shadows from setShadowLayer need a software layer on old Android versions; harmless otherwise.
    if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.P) setLayerType(android.view.View.LAYER_TYPE_SOFTWARE, null)

    // The preference library adds its own full-width divider (above category headings) once the
    // list is created; the cards replace it.
    post {
        for (i in itemDecorationCount - 1 downTo 0) {
            val decoration = getItemDecorationAt(i)
            if (decoration.javaClass.name.endsWith("DividerDecoration")) removeItemDecoration(decoration)
        }
    }

    fun isCategory(adapter: PreferenceGroupAdapter?, position: Int): Boolean =
        position < 0 || adapter == null || position >= adapter.itemCount || adapter.getItem(position) is PreferenceCategory

    // Every tappable row gets the same height - one-line title, summary capped at two lines and
    // ended with "..." - however long its text, so the list reads evenly. Plain explanation text
    // (non-selectable rows) keeps its natural height. Applied on attach, after the row is bound;
    // views are recycled between row kinds, so both cases set their values explicitly.
    val rowHeight = resources.getDimensionPixelSize(org.kde.kdeconnect_tp.R.dimen.weld_settings_row_height)
    addOnChildAttachStateChangeListener(object : RecyclerView.OnChildAttachStateChangeListener {
        override fun onChildViewAttachedToWindow(view: android.view.View) {
            val adapter = adapter as? PreferenceGroupAdapter ?: return
            val position = getChildAdapterPosition(view)
            if (position == RecyclerView.NO_POSITION || position >= adapter.itemCount) return
            val preference = adapter.getItem(position) ?: return
            if (preference is PreferenceCategory) return
            val uniform = preference.isSelectable
            view.layoutParams = view.layoutParams.apply {
                height = if (uniform) rowHeight else android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            }
            // Upstream's row layout pads the text block 16dp above and below; within the fixed
            // height that would cut the summary's second line in half, so it's centered instead.
            ((view.findViewById<android.view.View>(android.R.id.title))?.parent as? android.view.View)?.let { block ->
                if (block !== view) {
                    val original = block.getTag(org.kde.kdeconnect_tp.R.id.weld_original_vertical_padding) as? IntArray
                        ?: intArrayOf(block.paddingTop, block.paddingBottom).also {
                            block.setTag(org.kde.kdeconnect_tp.R.id.weld_original_vertical_padding, it)
                        }
                    block.setPaddingRelative(
                        block.paddingStart,
                        if (uniform) 0 else original[0],
                        block.paddingEnd,
                        if (uniform) 0 else original[1],
                    )
                }
            }
            (view.findViewById<android.view.View>(android.R.id.title) as? android.widget.TextView)?.apply {
                maxLines = if (uniform) 1 else Int.MAX_VALUE
                ellipsize = if (uniform) android.text.TextUtils.TruncateAt.END else null
            }
            (view.findViewById<android.view.View>(android.R.id.summary) as? android.widget.TextView)?.apply {
                // Weld's switch rows: one line, the rest behind their (i).
                val oneLine = preference is InfoSwitchPreference || preference is SubpageSwitchPreference
                maxLines = if (!uniform) Int.MAX_VALUE else if (oneLine) 1 else 2
                ellipsize = if (uniform) android.text.TextUtils.TruncateAt.END else null
            }
            // A switch row whose text got cut: tapping the text shows all of it, the rest of the
            // row (the switch side) still toggles. Weld's own rows handle this themselves; rows
            // without a switch keep their tap for their own action.
            val block = (view.findViewById<android.view.View>(android.R.id.title))?.parent as? android.view.View
            if (block != null && block !== view && preference !is InfoSwitchPreference && preference !is SubpageSwitchPreference) {
                block.setOnClickListener(null)
                block.isClickable = false
                if (uniform && preference is androidx.preference.TwoStatePreference) {
                    block.post {
                        val cut = listOf(android.R.id.title, android.R.id.summary).any { id ->
                            val layout = (view.findViewById<android.view.View>(id) as? android.widget.TextView)?.layout
                            layout != null && (0 until layout.lineCount).any { layout.getEllipsisCount(it) > 0 }
                        }
                        if (cut) {
                            block.setOnClickListener {
                                com.google.android.material.dialog.MaterialAlertDialogBuilder(context)
                                    .setTitle(preference.title)
                                    .setMessage(preference.summary)
                                    .setPositiveButton(android.R.string.ok, null)
                                    .show()
                            }
                        }
                    }
                }
            }
        }

        override fun onChildViewDetachedFromWindow(view: android.view.View) = Unit
    })

    // The cards are centred by offsets worked out from the list's width, and RecyclerView keeps
    // each row's offsets until something marks them stale - a change of width alone doesn't. So
    // when the width changes (the landscape rail moving sides, the cutout strip with it), they're
    // all worked out again, or a row rebuilt at that moment (the switch just flipped) stays
    // where the old width put it.
    addOnLayoutChangeListener { v, left, _, right, _, oldLeft, _, oldRight, _ ->
        if (right - left != oldRight - oldLeft) v.post { invalidateItemDecorations() }
    }

    addItemDecoration(object : RecyclerView.ItemDecoration() {
        override fun getItemOffsets(outRect: Rect, view: android.view.View, parent: RecyclerView, state: RecyclerView.State) {
            val adapter = parent.adapter as? PreferenceGroupAdapter
            val position = parent.getChildAdapterPosition(view)
            if (position == RecyclerView.NO_POSITION) return
            val side = maxOf(0, (parent.width - parent.paddingLeft - parent.paddingRight - maxWidth) / 2)
            if (isCategory(adapter, position)) {
                // Heading text lines up with the cards' edge, like the Compose pages' section titles.
                outRect.left = (4 * density).toInt() + side
                outRect.right = side
                return
            }
            outRect.left = margin + side
            outRect.right = margin + side
            if (isCategory(adapter, position - 1)) outRect.top = if (position == 0) gap else 0
            if (isCategory(adapter, position + 1)) outRect.bottom = gap * 2
        }

        override fun onDraw(canvas: Canvas, parent: RecyclerView, state: RecyclerView.State) {
            val adapter = parent.adapter as? PreferenceGroupAdapter
            // Visible rows, in screen order, split into runs that belong to the same card.
            var runStart = -1
            val children = (0 until parent.childCount).map { parent.getChildAt(it) }
                .filter { parent.getChildAdapterPosition(it) != RecyclerView.NO_POSITION }
                .sortedBy { parent.getChildAdapterPosition(it) }
            fun drawRun(from: Int, to: Int) {
                val first = children[from]
                val last = children[to]
                val firstPos = parent.getChildAdapterPosition(first)
                val lastPos = parent.getChildAdapterPosition(last)
                val top = first.top + first.translationY
                val bottom = last.bottom + last.translationY
                val roundTop = if (isCategory(adapter, firstPos - 1)) radius else 0f
                val roundBottom = if (isCategory(adapter, lastPos + 1)) radius else 0f
                val path = Path().apply {
                    addRoundRect(
                        RectF(first.left.toFloat(), top, first.right.toFloat(), bottom),
                        floatArrayOf(roundTop, roundTop, roundTop, roundTop, roundBottom, roundBottom, roundBottom, roundBottom),
                        Path.Direction.CW,
                    )
                }
                val on = shadowOn()
                if (on != shadowShown) {
                    shadowShown = on
                    if (on) cardPaint.setShadowLayer(3 * density, 0f, 1 * density, 0x33000000) else cardPaint.clearShadowLayer()
                }
                canvas.drawPath(path, cardPaint)
                for (i in from until to) {
                    val child = children[i]
                    val y = child.bottom + child.translationY
                    canvas.drawLine(child.left + inset, y, child.right - inset, y, linePaint)
                }
            }
            for (i in children.indices) {
                val position = parent.getChildAdapterPosition(children[i])
                val category = isCategory(adapter, position)
                val contiguous = i > 0 && parent.getChildAdapterPosition(children[i - 1]) == position - 1
                if (category || !contiguous) {
                    if (runStart >= 0) drawRun(runStart, i - 1)
                    runStart = if (category) -1 else i
                } else if (runStart < 0) {
                    runStart = i
                }
            }
            if (runStart >= 0) drawRun(runStart, children.lastIndex)
        }
    })
}

/** The widest a card list gets (cards and their margins), see [addCardGroups]. */
private const val MAX_CARD_LIST_WIDTH_DP = 720
