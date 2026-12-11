/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */

package org.kde.kdeconnect.ui

import android.view.View
import android.view.ViewGroup
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.shape.CornerFamily
import com.google.android.material.shape.MaterialShapeDrawable
import com.google.android.material.shape.ShapeAppearanceModel

/**
 * The tinted band behind the toolbar once a page scrolls under it: its lower corners rounded, so
 * it reads as a soft panel over the page rather than a strip cut across it. Its fade-in is the
 * toolbar theme's (ThemeOverlay.Weld.AppBar), and with it a soft shadow rises under it, so the band
 * stays apart from the page scrolling beneath it.
 */
object WeldToolbarBand {
    const val RADIUS_DP = 16f
    private const val SHADOW_DP = 2f
    private const val LIFT_MS = 420L

    /** Every toolbar under [root], both lower corners rounded. */
    fun style(root: View) {
        if (root is AppBarLayout) {
            setCorners(root, roundLeft = true, roundRight = true)
            // Lifted, the band also rises off the page - a soft shadow, shaped by its rounded
            // background rather than its square bounds - in step with its colour fading in.
            root.outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
            // Material's own lift turns the toolbar's shadow off (transparent shadow colours) when
            // the band is a colour change: brought back here.
            if (android.os.Build.VERSION.SDK_INT >= 28) {
                root.outlineAmbientShadowColor = android.graphics.Color.BLACK
                root.outlineSpotShadowColor = android.graphics.Color.BLACK
            }
            var lifted: Boolean? = null
            root.addLiftOnScrollListener { _, _ ->
                if (root.isLifted == lifted) return@addLiftOnScrollListener
                lifted = root.isLifted
                root.animate().cancel()
                root.animate()
                    .translationZ(if (root.isLifted) SHADOW_DP * root.resources.displayMetrics.density else 0f)
                    .setDuration(LIFT_MS)
                    .setInterpolator(androidx.interpolator.view.animation.FastOutSlowInInterpolator())
                    .start()
            }
        }
        if (root is ViewGroup) for (i in 0 until root.childCount) style(root.getChildAt(i))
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
}
