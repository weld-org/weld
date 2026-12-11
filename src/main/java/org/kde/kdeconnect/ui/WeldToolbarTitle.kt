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

    private fun hook(toolbar: Toolbar): Boolean {
        val title = toolbar.title?.toString() ?: return false
        val view = (0 until toolbar.childCount).map(toolbar::getChildAt)
            .filterIsInstance<TextView>()
            .firstOrNull { it.text?.toString() == title } ?: return false
        (view.getTag(TAG) as? Crossfade)?.let {
            current = java.lang.ref.WeakReference(it)
            return true
        }
        val crossfade = Crossfade(toolbar, view)
        view.setTag(TAG, crossfade)
        view.addTextChangedListener(crossfade)
        current = java.lang.ref.WeakReference(crossfade)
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
            play()
        }

        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {
            before = s?.toString()
            snapshot()
        }

        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit

        override fun afterTextChanged(s: Editable?) {
            val now = s?.toString()
            ghost ?: return
            if (now == before && animator == null) {
                // Set to what it already was: no change to show.
                ghost = null
                ghostText = null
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

        private fun finish() {
            animator = null
            ghost?.let { toolbar.overlay.remove(it) }
            ghost = null
            ghostText = null
            moved = false
            view.alpha = 1f
            view.translationX = 0f
        }
    }
}
