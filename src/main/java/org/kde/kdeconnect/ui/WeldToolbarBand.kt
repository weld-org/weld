/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */

package org.kde.kdeconnect.ui

import android.animation.ValueAnimator
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.os.Build
import android.view.View
import android.view.ViewGroup
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.shape.CornerFamily
import com.google.android.material.shape.MaterialShapeDrawable
import com.google.android.material.shape.ShapeAppearanceModel
import org.kde.kdeconnect.ui.compose.components.WeldEffects

/**
 * The tinted band behind the toolbar once a page scrolls under it: its lower corners rounded, so
 * it reads as a soft panel over the page rather than a strip cut across it. Its colour fades in
 * with the toolbar theme's timing (ThemeOverlay.Weld.AppBar), and a soft shadow with it, so the
 * band stays apart from the page scrolling beneath it.
 *
 * The shadow is painted, not cast from an elevation: beside the bottom bar's rail the band is
 * three pieces (the toolbar, the rail's column, a camera cutout's strip - see WeldBottomNav), and
 * an elevation shadow came from the toolbar's piece only, stopping short of the band's ends. Here
 * the toolbar's parent paints it across its whole width, and the rail paints its own piece with
 * [drawShadow], at the same strength ([liftFraction]).
 */
object WeldToolbarBand {
    const val RADIUS_DP = 16f
    private const val LIFT_MS = 420L
    private const val SHADOW_BLUR_DP = 6f
    private const val SHADOW_DROP_DP = 2f
    private const val SHADOW_ALPHA = 0.16f

    private class Band(val appBar: AppBarLayout) {
        var fraction = 0f
        var lifted = false
        var roundLeft = true
        var roundRight = true
        val listeners = mutableListOf<() -> Unit>()
        val animator = ValueAnimator().apply {
            duration = LIFT_MS
            interpolator = FastOutSlowInInterpolator()
            addUpdateListener {
                fraction = it.animatedValue as Float
                changed()
            }
        }
        fun changed() {
            (appBar.parent as? View)?.invalidate()
            listeners.forEach { it() }
        }
    }

    private fun band(appBar: AppBarLayout): Band? = appBar.getTag(org.kde.kdeconnect_tp.R.id.weld_toolbar_band) as? Band

    /** Every toolbar under [root]: both lower corners rounded, its shadow set up. */
    fun style(root: View) {
        if (root is AppBarLayout) attach(root)
        if (root is ViewGroup) for (i in 0 until root.childCount) style(root.getChildAt(i))
    }

    private fun attach(appBar: AppBarLayout) {
        if (band(appBar) != null) return
        val band = Band(appBar)
        appBar.setTag(org.kde.kdeconnect_tp.R.id.weld_toolbar_band, band)
        setCorners(appBar, roundLeft = true, roundRight = true)
        appBar.addLiftOnScrollListener { _, _ ->
            if (appBar.isLifted == band.lifted) return@addLiftOnScrollListener
            band.lifted = appBar.isLifted
            band.animator.cancel()
            band.animator.setFloatValues(band.fraction, if (band.lifted) 1f else 0f)
            band.animator.start()
        }
        appBar.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> band.changed() }
        val host = appBar.parent as? ViewGroup ?: return
        host.overlay.add(object : Drawable() {
            override fun draw(canvas: Canvas) {
                val b = bounds
                drawShadow(canvas, appBar, 0f, b.width().toFloat(), appBar.bottom.toFloat(), band.roundLeft, band.roundRight)
            }
            override fun onBoundsChange(bounds: android.graphics.Rect) = invalidateSelf()
            override fun setAlpha(alpha: Int) {}
            override fun setColorFilter(colorFilter: ColorFilter?) {}
            @Deprecated("Deprecated in Java")
            override fun getOpacity() = PixelFormat.TRANSLUCENT
        }.also { d ->
            d.setBounds(0, 0, host.width, host.height)
            host.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ -> d.setBounds(0, 0, v.width, v.height) }
        })
    }

    /** Beside the rail, the band carries on across it (and across a cutout's strip): only its
     * outer ends are rounded, the side meeting the rest of the band stays square. */
    fun setCorners(appBar: AppBarLayout, roundLeft: Boolean, roundRight: Boolean) {
        val background = appBar.background as? MaterialShapeDrawable ?: return
        val radius = RADIUS_DP * appBar.resources.displayMetrics.density
        background.shapeAppearanceModel = ShapeAppearanceModel.builder()
            .setBottomLeftCorner(CornerFamily.ROUNDED, if (roundLeft) radius else 0f)
            .setBottomRightCorner(CornerFamily.ROUNDED, if (roundRight) radius else 0f)
            .build()
    }

    /** The ends of the shadow painted across the toolbar's parent (the page's column, a cutout's
     * strip included): rounded where the band ends there, square where the rail's piece takes
     * over. */
    fun setShadowEnds(appBar: AppBarLayout, roundLeft: Boolean, roundRight: Boolean) {
        val band = band(appBar) ?: return
        band.roundLeft = roundLeft
        band.roundRight = roundRight
        band.changed()
    }

    /** How far the band has lifted, 0 to 1: its shadow's strength. */
    fun liftFraction(appBar: AppBarLayout): Float = band(appBar)?.fraction ?: 0f

    /** [onChange] runs whenever the band's shadow changes (lifting, the toolbar resizing). */
    fun addShadowListener(appBar: AppBarLayout, onChange: () -> Unit) {
        attach(appBar)
        band(appBar)?.listeners?.add(onChange)
    }

    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bandPath = Path()
    private val rect = RectF()
    private var shadowBlur = 0f

    /**
     * The band's shadow from [left] to [right], under a band [height] tall, as strong as
     * [appBar]'s lift - for a piece of the band the toolbar's parent doesn't cover (the rail's).
     * Only below the band: the band itself stays clean, whatever is drawn over it.
     */
    fun drawShadow(canvas: Canvas, appBar: AppBarLayout, left: Float, right: Float, height: Float, roundLeft: Boolean, roundRight: Boolean) {
        val fraction = liftFraction(appBar)
        if (fraction <= 0f || right <= left || height <= 0f || !WeldEffects.shadowsEnabled(appBar.context)) return
        val density = appBar.resources.displayMetrics.density
        val r = minOf(RADIUS_DP * density, right - left, height)
        val blur = SHADOW_BLUR_DP * density
        // A square end carries on past the edge, so the shadow meets the next piece's at full
        // strength rather than fading out at the seam.
        bandPath.reset()
        rect.set(if (roundLeft) left else left - 2 * blur, 0f, if (roundRight) right else right + 2 * blur, height)
        bandPath.addRoundRect(
            rect,
            floatArrayOf(0f, 0f, 0f, 0f, if (roundRight) r else 0f, if (roundRight) r else 0f, if (roundLeft) r else 0f, if (roundLeft) r else 0f),
            Path.Direction.CW,
        )
        shadowPaint.color = android.graphics.Color.BLACK
        shadowPaint.alpha = (255 * SHADOW_ALPHA * fraction).toInt()
        if (shadowBlur != blur) {
            shadowBlur = blur
            shadowPaint.maskFilter = BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL)
        }
        canvas.save()
        // Only under its own stretch of the band: at a square end the next piece carries the
        // shadow on, and this one's blur spilling past the seam showed there as a shaded strip.
        canvas.clipRect(if (roundLeft) -Float.MAX_VALUE / 2 else left, 0f, if (roundRight) Float.MAX_VALUE / 2 else right, Float.MAX_VALUE / 2)
        if (Build.VERSION.SDK_INT >= 26) canvas.clipOutPath(bandPath)
        else @Suppress("DEPRECATION") canvas.clipPath(bandPath, android.graphics.Region.Op.DIFFERENCE)
        canvas.translate(0f, SHADOW_DROP_DP * density)
        canvas.drawPath(bandPath, shadowPaint)
        canvas.restore()
    }
}
