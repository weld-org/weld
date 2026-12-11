/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */

package org.kde.kdeconnect.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.fragment.app.Fragment
import androidx.lifecycle.viewmodel.compose.viewModel
import org.kde.kdeconnect.BackgroundService
import org.kde.kdeconnect.ui.compose.KdeTheme
import org.kde.kdeconnect.ui.compose.screen.clipboard.WeldAddByIpScreen
import org.kde.kdeconnect_tp.R

/**
 * Settings > "Add devices by IP" while the bottom bar is on: the same Weld screen the Devices
 * page's IP+ button opens, shown as a sub-page of Settings (bar kept, back returns to Settings)
 * instead of upstream's separate CustomDevicesActivity.
 */
class WeldAddByIpFragment : Fragment(), WeldBottomNav.BackHandler {

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                KdeTheme(requireContext()) { org.kde.kdeconnect.ui.compose.components.UnderToolbar {
                    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                        WeldAddByIpScreen(viewModel())
                    }
                }}
            }
        }

    override fun onResume() {
        super.onResume()
        (activity as? AppCompatActivity)?.supportActionBar?.apply {
            setTitle(R.string.weld_add_by_ip)
            subtitle = null
        }
    }

    override val hasWeldBack: Boolean get() = true

    override fun handleWeldBack(): Boolean {
        // Pick up hosts added or changed here, as upstream does when its own screen closes.
        BackgroundService.ForceRefreshConnections(requireContext())
        return WeldBottomNav.of(activity)?.backToSettings() == true
    }
}
