/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */
package org.kde.kdeconnect.ui

import android.Manifest
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.fragment.app.Fragment
import org.kde.kdeconnect.BackgroundService
import org.kde.kdeconnect.helpers.TrustedNetworkHelper
import org.kde.kdeconnect.ui.compose.KdeTheme
import org.kde.kdeconnect.ui.compose.screen.settings.LocationNeededDialog
import org.kde.kdeconnect.ui.compose.screen.settings.TrustedNetworksState
import org.kde.kdeconnect.ui.compose.screen.settings.WeldTrustedNetworksScreen
import org.kde.kdeconnect_tp.R

/**
 * Settings > Trusted networks while the bottom bar is on: Weld's page for upstream's setting
 * (same TrustedNetworkHelper, same stored values), as a sub-page of Settings instead of
 * upstream's separate TrustedNetworksActivity - which stays, untouched, for the classic design.
 */
class WeldTrustedNetworksFragment : Fragment(), WeldBottomNav.BackHandler {
    private val helper by lazy { TrustedNetworkHelper(requireContext().applicationContext) }
    private val state by lazy { TrustedNetworksState(helper.allNetworksAllowed, helper.trustedNetworks, helper.getCurrentSSID()) }
    private val askingLocation = mutableStateOf(false)

    // Android's own question; granted, devices are looked for only on trusted networks from now.
    private val locationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            helper.allNetworksAllowed = false
            refresh()
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                KdeTheme(requireContext()) { org.kde.kdeconnect.ui.compose.components.UnderToolbar {
                    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                        WeldTrustedNetworksScreen(
                            state = state,
                            onAllAllowedChange = { any ->
                                when {
                                    any -> { helper.allNetworksAllowed = true; refresh() }
                                    // Without it the network's name can't be read: asked first, said why.
                                    !helper.hasPermissions -> askingLocation.value = true
                                    else -> { helper.allNetworksAllowed = false; refresh() }
                                }
                            },
                            onTrust = { ssid ->
                                if (ssid !in helper.trustedNetworks) helper.trustedNetworks = helper.trustedNetworks + ssid
                                refresh()
                            },
                            onRemove = { ssid -> remove(ssid) },
                        )
                        if (askingLocation.value) {
                            LocationNeededDialog(
                                onContinue = {
                                    askingLocation.value = false
                                    locationPermission.launch(Manifest.permission.ACCESS_FINE_LOCATION)
                                },
                                onDismiss = { askingLocation.value = false },
                            )
                        }
                    }
                }}
            }
        }

    /** Takes [ssid] off, with Undo putting it back where it was. */
    private fun remove(ssid: String) {
        val before = helper.trustedNetworks
        val at = before.indexOf(ssid)
        if (at < 0) return
        helper.trustedNetworks = before - ssid
        refresh()
        org.kde.kdeconnect.ui.compose.components.WeldSnackbar.shared.show(
            getString(R.string.weld_trusted_removed, ssid.removeSurrounding("\"")),
            getString(R.string.undo),
            onAction = {
                val now = helper.trustedNetworks
                if (ssid !in now) helper.trustedNetworks = now.toMutableList().apply { add(at.coerceAtMost(size), ssid) }
                refresh()
            },
        )
    }

    private fun refresh() {
        state.allAllowed = helper.allNetworksAllowed
        state.networks = helper.trustedNetworks
        state.current = helper.getCurrentSSID()
    }

    override fun onResume() {
        super.onResume()
        // Back from Android's settings (location given or taken away there), or another network.
        refresh()
        (activity as? AppCompatActivity)?.supportActionBar?.apply {
            setTitle(R.string.trusted_networks)
            subtitle = null
        }
    }

    override val hasWeldBack: Boolean get() = true

    override fun handleWeldBack(): Boolean {
        // Looks for devices again under the new rule, as upstream does when its own page closes.
        BackgroundService.ForceRefreshConnections(requireContext())
        return WeldBottomNav.of(activity)?.backToSettings() == true
    }
}
