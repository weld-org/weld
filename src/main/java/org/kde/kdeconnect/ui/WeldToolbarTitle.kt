/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */

package org.kde.kdeconnect.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.graphics.drawable.BitmapDrawable
import android.text.Editable
import android.text.TextWatcher
import android.view.ViewTreeObserver
import android.widget.TextView
import androidx.appcompat.widget.Toolbar
import androidx.core.view.drawToBitmap
import androidx.core.view.isVisible
import androidx.interpolator.view.animation.FastOutSlowInInterpolator

/**
 * The toolbar's title changes by crossfading - the old one drifting a few pixels and fading out as
 * the new one fades in - rather than being swapped in one frame. Pages set their title with a
 * plain setTitle (upstream's too), so this watches the title's own TextView instead: every title
 * change in the app gets it, eg. back from a device's page to "Devices", which otherwise cut over
 * while the page itself faded.
 *
 * The old title is a snapshot drawn on the toolbar's overlay; nothing is laid out again for it.
 * Several changes in a row (a page setting its title twice in one go) keep the snapshot of what
 * was on screen first, and a change straight back to it shows no animation at all. At Weld's
 * animation speed; with Weld's animations off, titles just change.
 */
object WeldToolbarTitle {
    /** At Fast; scaled by Weld's animation speed. Long enough to be seen as a fade even at Very
     * fast, where the page transitions themselves are shorter. */
    private const val DURATION_MS = 300L

    /** The latest hooked title's crossfade (one activity at a time shows a toolbar). */
    private var current: java.lang.ref.WeakReference<Crossfade>? = null

    /** Hooks [toolbar]'s title. Its TextView is made with the first title: if there's none yet,
     * this waits for it. */
    fun attach(toolbar: Toolbar) {
        if (!hook(toolbar)) {
            toolbar.viewTreeObserver.addOnGlobalLayoutListener(object : ViewTreeObserver.OnGlobalLayoutListener {
                override fun onGlobalLayout() {
                    if (hook(toolbar)) toolbar.viewTreeObserver.removeOnGlobalLayoutListener(this)
                }
            })
        }
    }

    /** Call right before the back arrow comes or goes: the title then moves along, and it
     * crossfades from where it was rather than jumping - the arrow changes a frame before the
     * new page's title is set, so on its own the old title visibly jumped first. */
    fun beforeTitleMoves() {
        current?.get()?.move()
    }

    /** A title that can be copied (a device's name on its page): while the toolbar shows exactly
     * this, a copy mark follows it, and a tap on it copies it. */
    private var copyable: String? = null

    /** Makes [text] the copyable title (see [copyable]); null: none. */
    fun setCopyable(text: String?) {
        copyable = text
        current?.get()?.refreshMark()
    }

    /** No copyable title any more - if it's still [text] (a page leaving after the next set its own). */
    fun clearCopyable(text: String?) {
        if (copyable == text) setCopyable(null)
    }

    private fun hook(toolbar: Toolbar): Boolean {
        val title = toolbar.title?.toString() ?: return false
        val view = (0 until toolbar.childCount).map(toolbar::getChildAt)
            .filterIsInstance<TextView>()
            .firstOrNull { it.text?.toString() == title } ?: return false
        (view.getTag(TAG) as? Crossfade)?.let {
            current = java.lang.ref.WeakReference(it)
            it.refreshMark()
            return true
        }
        val crossfade = Crossfade(toolbar, view)
        view.setTag(TAG, crossfade)
        view.addTextChangedListener(crossfade)
        current = java.lang.ref.WeakReference(crossfade)
        crossfade.refreshMark()
        return true
    }

    private val TAG = org.kde.kdeconnect_tp.R.id.weld_toolbar_title_crossfade

    private class Crossfade(private val toolbar: Toolbar, private val view: TextView) : TextWatcher {
        private var ghost: BitmapDrawable? = null
        private var ghostText: String? = null
        // Where the old title was: it fades there, even if the new one moves (eg. the back arrow
        // coming or going shifts the title along).
        private var ghostLeft = 0
        private var ghostTop = 0
        private var before: String? = null
        private var animator: ValueAnimator? = null
        // The title moved (see beforeTitleMoves): even the same text crossfades, from the old place.
        private var moved = false
        // The back arrow, which comes or goes as the title moves: going, a snapshot of it fades
        // where it was ([arrowGhost]); coming, the arrow itself fades in ([arrowComing]) - else it
        // popped in over the old title, or vanished a frame before the title moved along.
        private var arrowGhost: BitmapDrawable? = null
        private var arrowComing = false

        /** The toolbar's back arrow button, if it's showing one. */
        private fun arrowButton(): android.view.View? {
            val icon = toolbar.navigationIcon ?: return null
            return (0 until toolbar.childCount).map(toolbar::getChildAt)
                .filterIsInstance<android.widget.ImageButton>()
                .firstOrNull { it.drawable === icon && it.isVisible && it.isLaidOut && it.width > 0 }
        }

        /** Takes a snapshot of the title as it's shown now, unless one is already fading. */
        private fun snapshot(): Boolean {
            if (ghost != null) return true
            if (!WeldSettings.isAnimationsEnabled(view.context)) return false
            if (!view.isAttachedToWindow || !view.isLaidOut || !view.isVisible || view.width == 0 || view.height == 0) return false
            val text = view.text?.toString()
            if (text.isNullOrEmpty() || view.alpha < 0.5f) return false
            val bitmap = runCatching { view.drawToBitmap() }.getOrNull() ?: return false
            ghostLeft = view.left
            ghostTop = view.top
            ghost = BitmapDrawable(view.resources, bitmap).apply {
                setBounds(ghostLeft, ghostTop, ghostLeft + view.width, ghostTop + view.height)
            }
            ghostText = text
            return true
        }

        fun move() {
            if (!snapshot()) return
            moved = true
            val button = arrowButton()
            if (button != null) {
                // Going: fades out where it is, as the old title does.
                arrowGhost?.let { toolbar.overlay.remove(it) }
                arrowGhost = runCatching { button.drawToBitmap() }.getOrNull()?.let { bitmap ->
                    BitmapDrawable(view.resources, bitmap).apply {
                        setBounds(button.left, button.top, button.left + button.width, button.top + button.height)
                        toolbar.overlay.add(this)
                    }
                }
                arrowComing = false
            } else {
                // Coming: shown faded in as the new title comes in, from the first frame on.
                arrowComing = true
                toolbar.post { if (arrowComing) toolbar.navigationIcon?.alpha = 0 }
            }
            play()
        }

        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {
            before = s?.toString()
            snapshot()
        }

        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit

        override fun afterTextChanged(s: Editable?) {
            refreshMark()
            val now = s?.toString()
            ghost ?: return
            if (now == before) {
                // Set to what it already was: no change to show - and a fade already on its way
                // carries on rather than starting over.
                if (animator == null) {
                    ghost = null
                    ghostText = null
                }
                return
            }
            if (now == ghostText && !moved) {
                // Back to what was showing, where it was: nothing to animate.
                animator?.cancel()
                finish()
                return
            }
            play()
        }

        private fun play() {
            val shot = ghost ?: return
            animator?.cancel()
            toolbar.overlay.remove(shot)
            toolbar.overlay.add(shot)
            val drift = 6f * view.resources.displayMetrics.density
            val startAlpha = shot.alpha / 255f
            view.alpha = 0f
            animator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = (DURATION_MS * WeldSettings.animationScale(view.context)).toLong()
                interpolator = android.view.animation.LinearInterpolator()
                val ease = FastOutSlowInInterpolator()
                addUpdateListener {
                    // The fade itself is even, so it's seen as a blend however quick the speed;
                    // only the small drift is eased.
                    val t = it.animatedValue as Float
                    val e = ease.getInterpolation(t)
                    // The old one is gone a little past the middle; the new one comes in over the whole.
                    val out = (1f - t * 1.6f).coerceAtLeast(0f)
                    shot.alpha = (255 * startAlpha * out).toInt()
                    val dx = (-drift * e).toInt()
                    shot.setBounds(ghostLeft + dx, ghostTop, ghostLeft + dx + shot.bitmap.width, ghostTop + shot.bitmap.height)
                    view.alpha = (t * 1.2f).coerceAtMost(1f)
                    view.translationX = drift * (1f - e)
                    arrowGhost?.alpha = (255 * out).toInt()
                    if (arrowComing) toolbar.navigationIcon?.alpha = (255 * (t * 1.2f).coerceAtMost(1f)).toInt()
                }
                addListener(object : AnimatorListenerAdapter() {
                    private var cancelled = false
                    override fun onAnimationCancel(animation: Animator) { cancelled = true }
                    override fun onAnimationEnd(animation: Animator) {
                        if (!cancelled) finish()
                    }
                })
                start()
            }
        }

        // The copy mark after a copyable title (see [copyable]).
        private var marked = false
        private var ticked = false
        private val untick = Runnable { showMark(copied = false) }

        fun refreshMark() {
            val want = copyable != null && view.text?.toString() == copyable
            if (want == marked) return
            marked = want
            view.removeCallbacks(untick)
            if (want) {
                showMark(copied = false)
                view.compoundDrawablePadding = (8 * view.resources.displayMetrics.density).toInt()
                view.setOnClickListener { copy() }
            } else {
                view.setCompoundDrawablesRelative(null, null, null, null)
                view.setOnClickListener(null)
                view.isClickable = false
                androidx.core.view.ViewCompat.setTooltipText(view, null)
            }
        }

        private fun copy() {
            val text = view.text?.toString() ?: return
            val context = view.context
            context.getSystemService(android.content.ClipboardManager::class.java)
                ?.setPrimaryClip(android.content.ClipData.newPlainText(text, text))
            // Android 13 and later say it themselves.
            if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU) {
                android.widget.Toast.makeText(context, org.kde.kdeconnect_tp.R.string.weld_device_name_copied, android.widget.Toast.LENGTH_SHORT).show()
            }
            view.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK)
            showMark(copied = true)
            view.removeCallbacks(untick)
            view.postDelayed(untick, org.kde.kdeconnect.ui.compose.components.COPIED_MARK_MS)
        }

        /** The mark: a copy symbol, or for a moment after copying a tick - popping in at Weld's
         * animation speed (with animations off, it just changes). */
        private fun showMark(copied: Boolean) {
            if (!marked) return
            val context = view.context
            val size = (18 * view.resources.displayMetrics.density).toInt()
            val drawable = androidx.appcompat.content.res.AppCompatResources.getDrawable(
                context,
                if (copied) org.kde.kdeconnect_tp.R.drawable.ic_weld_check_24dp else org.kde.kdeconnect_tp.R.drawable.ic_weld_copy_24dp,
            )?.mutate() ?: return
            val color = if (copied) {
                com.google.android.material.color.MaterialColors.getColor(view, androidx.appcompat.R.attr.colorPrimary)
            } else {
                androidx.core.graphics.ColorUtils.setAlphaComponent(view.currentTextColor, 0x99)
            }
            androidx.core.graphics.drawable.DrawableCompat.setTint(drawable, color)
            drawable.setBounds(0, 0, size, size)
            view.setCompoundDrawablesRelative(null, null, drawable, null)
            view.contentDescription = null
            androidx.core.view.ViewCompat.setTooltipText(view, context.getString(
                if (copied) org.kde.kdeconnect_tp.R.string.weld_device_name_copied else org.kde.kdeconnect_tp.R.string.weld_device_copy_name,
            ))
            if (copied == ticked && !copied) return
            ticked = copied
            if (!WeldSettings.isAnimationsEnabled(context)) return
            // Grows from small to full size, with a little overshoot, fading in.
            ValueAnimator.ofFloat(0f, 1f).apply {
                duration = (220 * WeldSettings.animationScale(context)).toLong()
                interpolator = android.view.animation.OvershootInterpolator(2f)
                addUpdateListener {
                    val t = it.animatedValue as Float
                    val scale = 0.4f + 0.6f * t
                    val inset = ((size - size * scale) / 2).toInt()
                    drawable.setBounds(inset, inset, size - inset, size - inset)
                    drawable.alpha = (255 * t.coerceIn(0f, 1f)).toInt()
                    view.invalidate()
                }
                start()
            }
        }

        private fun finish() {
            animator = null
            ghost?.let { toolbar.overlay.remove(it) }
            ghost = null
            ghostText = null
            moved = false
            view.alpha = 1f
            view.translationX = 0f
            arrowGhost?.let { toolbar.overlay.remove(it) }
            arrowGhost = null
            if (arrowComing) toolbar.navigationIcon?.alpha = 255
            arrowComing = false
        }
    }
}
