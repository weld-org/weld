/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */

package org.kde.kdeconnect.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.fragment.app.Fragment
import org.kde.kdeconnect.BackgroundService
import org.kde.kdeconnect.KdeConnect
import org.kde.kdeconnect.helpers.TrustedNetworkHelper
import org.kde.kdeconnect.ui.compose.KdeTheme
import org.kde.kdeconnect.ui.compose.screen.clipboard.ClipboardDevicesPageContent
import org.kde.kdeconnect.ui.compose.screen.pairing.DuplicateNamesWarning
import org.kde.kdeconnect.ui.compose.screen.pairing.EmptyPlaceholder
import org.kde.kdeconnect.ui.compose.screen.pairing.PairingExplanationRow
import org.kde.kdeconnect_tp.R

/**
 * Weld's Devices page inside MainActivity: the bottom bar's Devices tab (standing in for upstream's
 * own device list, see WeldBottomNav.substitute) or the "Device controls" drawer entry. Above the
 * device rows it carries over the parts of upstream's list worth keeping - missing-permission and
 * untrusted-network warnings, and help text when no devices are found - reusing upstream's own
 * composables for them so they look the same and pick up upstream's future changes.
 */
class ClipboardDevicesFragment : Fragment() {
    private var hasNotificationsPermission by mutableStateOf(true)
    private var hasLocalNetworkPermission by mutableStateOf(true)
    private var isWifiAvailable by mutableStateOf(true)
    private var isTrustedNetwork by mutableStateOf(true)

    private val notificationsPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            refreshStatus()
            if (granted) KdeConnect.getInstance().reloadAllDevicePlugins()
        }

    private val localNetworkPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            refreshStatus()
            if (granted) BackgroundService.ForceRefreshConnections(requireContext())
        }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                KdeTheme(requireContext()) {
                    ClipboardDevicesPageContent(
                        onOpenDevice = { device ->
                            (activity as? MainActivity)?.onDeviceSelected(device.deviceId, fromDeviceList = true)
                        },
                        header = { isEmpty -> Header(isEmpty) },
                    )
                }
            }
        }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        BackgroundService.instance?.isConnectedToNonCellularNetwork?.observe(viewLifecycleOwner) { connected ->
            isWifiAvailable = connected
        }
    }

    override fun onResume() {
        super.onResume()
        (activity as? AppCompatActivity)?.supportActionBar?.apply {
            setTitle(R.string.clipboard_devices_title)
            subtitle = null
        }
        // Permissions can be granted from system settings while this screen is in the background.
        refreshStatus()
    }

    private fun refreshStatus() {
        val ctx = context ?: return
        hasNotificationsPermission = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        hasLocalNetworkPermission = Build.VERSION.SDK_INT < Build.VERSION_CODES.CINNAMON_BUN ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_LOCAL_NETWORK) == PackageManager.PERMISSION_GRANTED
        isTrustedNetwork = TrustedNetworkHelper.isTrustedNetwork(ctx)
    }

    /** Same order and conditions as upstream's PairingExplanations, minus the line that's always
     * there - the "other devices should appear here" help only shows when the list is empty. */
    @Composable
    private fun Header(isEmpty: Boolean) {
        Column {
            if (!hasLocalNetworkPermission) {
                PairingExplanationRow(
                    text = stringResource(R.string.pairing_missing_local_network_permission),
                    icon = R.drawable.ic_warning,
                    onClick = { requestPermission(Manifest.permission.ACCESS_LOCAL_NETWORK) },
                )
            }
            if (!hasNotificationsPermission) {
                PairingExplanationRow(
                    text = stringResource(R.string.no_notifications),
                    icon = R.drawable.ic_warning,
                    onClick = { requestPermission(Manifest.permission.POST_NOTIFICATIONS) },
                )
            }
            val names = KdeConnect.getInstance().devices.values.filter { it.isReachable || it.isPaired }.map { it.name }
            if (names.size != names.toSet().size) {
                DuplicateNamesWarning()
            }
            if (!isTrustedNetwork) {
                PairingExplanationRow(text = stringResource(R.string.on_non_trusted_message), icon = R.drawable.ic_warning)
            }
            if (isEmpty) {
                if (isWifiAvailable) {
                    PairingExplanationRow(text = stringResource(R.string.pairing_description))
                } else {
                    PairingExplanationRow(
                        text = stringResource(R.string.no_wifi),
                        icon = R.drawable.ic_wifi,
                        onClick = { startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) },
                    )
                }
                EmptyPlaceholder()
            }
        }
    }

    /** Ask with the system dialog the first time (or when Android still allows asking again);
     * otherwise the dialog would silently not appear, so send the user to the app's settings. */
    private fun requestPermission(permission: String) {
        val prefs = requireContext().getSharedPreferences(PERMISSION_PREFS, Context.MODE_PRIVATE)
        val requestedBefore = prefs.getBoolean(permission, false)
        if (requestedBefore && !shouldShowRequestPermissionRationale(permission)) {
            startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", requireContext().packageName, null)),
            )
            return
        }
        prefs.edit { putBoolean(permission, true) }
        when (permission) {
            Manifest.permission.POST_NOTIFICATIONS -> notificationsPermissionLauncher.launch(permission)
            else -> localNetworkPermissionLauncher.launch(permission)
        }
    }

    companion object {
        // Shared with upstream's PairingFragment, so "already asked once" is remembered across both.
        private const val PERMISSION_PREFS = "permission_prefs"
    }
}
