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
 * toolbar theme's (ThemeOverlay.Weld.AppBar).
 */
object WeldToolbarBand {
    const val RADIUS_DP = 16f

    /** Every toolbar under [root], both lower corners rounded. */
    fun style(root: View) {
        if (root is AppBarLayout) setCorners(root, roundLeft = true, roundRight = true)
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
