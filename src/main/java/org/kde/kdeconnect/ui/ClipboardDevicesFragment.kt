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
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.core.view.MenuProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.fragment.app.Fragment
import org.kde.kdeconnect.BackgroundService
import org.kde.kdeconnect.KdeConnect
import org.kde.kdeconnect.helpers.TrustedNetworkHelper
import org.kde.kdeconnect.ui.compose.KdeTheme
import org.kde.kdeconnect.ui.compose.screen.clipboard.ClipboardDevicesPageContent
import org.kde.kdeconnect.ui.compose.screen.clipboard.WeldAddByIpScreen
import org.kde.kdeconnect.ui.compose.screen.customdevices.CustomDevicesViewModel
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
class ClipboardDevicesFragment : Fragment(), WeldBottomNav.BackHandler {
    /** "Add by IP", opened in place from the toolbar's IP+ button so the bottom bar stays. */
    private var showingAddByIp by mutableStateOf(false)
    /** Each opening gets a fresh view model, so its hosts are pinged again. */
    private var addByIpSession = 0
    /** The search field over the list, and the sort & filter sheet - from toolbar buttons. */
    private var searching by mutableStateOf(false)
    private var showingListOptions by mutableStateOf(false)
    private var listOptionsCustomized = false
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
                    AnimatedContent(
                        targetState = showingAddByIp,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "devices",
                    ) { addByIp ->
                        if (addByIp) {
                            WeldAddByIpScreen(viewModel<CustomDevicesViewModel>(key = "add_by_ip_$addByIpSession"))
                        } else {
                            ClipboardDevicesPageContent(
                                onOpenDevice = { device ->
                                    (activity as? MainActivity)?.onDeviceSelected(device.deviceId, fromDeviceList = true)
                                },
                                searchOpen = searching,
                                onCloseSearch = { openSearch(false) },
                                optionsOpen = showingListOptions,
                                onCloseOptions = { showingListOptions = false },
                                onOptionsChanged = { options ->
                                    listOptionsCustomized = !options.isDefault
                                    requireActivity().invalidateOptionsMenu()
                                },
                                header = { isEmpty -> Header(isEmpty) },
                            )
                        }
                    }
                }
            }
        }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        listOptionsCustomized = !org.kde.kdeconnect.ui.compose.screen.clipboard.DeviceListOptions.load(requireContext()).isDefault
        BackgroundService.instance?.isConnectedToNonCellularNetwork?.observe(viewLifecycleOwner) { connected ->
            isWifiAvailable = connected
        }
        requireActivity().addMenuProvider(menuProvider, viewLifecycleOwner)
        // Without the bottom bar (classic drawer layout) nothing else closes Add by IP on back;
        // with it, the bar's own callback is registered later and so is asked first.
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, addByIpBackCallback)
    }

    private val addByIpBackCallback = object : androidx.activity.OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            handleWeldBack()
        }
    }

    private val menuProvider = object : MenuProvider {
        override fun onCreateMenu(menu: Menu, menuInflater: MenuInflater) {
            if (showingAddByIp) return
            if (!searching) {
                menu.add(Menu.NONE, R.id.weld_menu_search_devices, Menu.NONE, R.string.weld_devices_search).apply {
                    setIcon(R.drawable.ic_weld_search_24dp)
                    setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
                }
            }
            menu.add(Menu.NONE, R.id.weld_menu_filter_devices, Menu.NONE, R.string.weld_devices_sort_filter).apply {
                setIcon(R.drawable.ic_weld_filter_24dp)
                // In the accent colour while the list isn't in its default sort and filter.
                if (listOptionsCustomized) {
                    icon?.mutate()?.setTint(com.google.android.material.color.MaterialColors.getColor(requireContext(), androidx.appcompat.R.attr.colorPrimary, 0))
                }
                setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
            }
            menu.add(Menu.NONE, R.id.weld_menu_add_by_ip, Menu.NONE, R.string.weld_add_by_ip).apply {
                setIcon(R.drawable.ic_weld_add_ip_24dp)
                setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
                actionView = addByIpButton()
            }
        }

        override fun onMenuItemSelected(menuItem: MenuItem): Boolean {
            when (menuItem.itemId) {
                R.id.weld_menu_add_by_ip -> setAddByIp(true)
                R.id.weld_menu_search_devices -> openSearch(true)
                R.id.weld_menu_filter_devices -> showingListOptions = true
                else -> return false
            }
            return true
        }
    }

    /** IP+ as a custom view rather than a plain menu icon, which the toolbar caps at 32dp: the
     * glyph draws a little larger, with the usual round ripple of a toolbar button. */
    private fun addByIpButton(): View {
        val ctx = requireContext()
        val density = resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()
        val ripple = android.util.TypedValue().also {
            ctx.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, it, true)
        }.resourceId
        val button = android.widget.ImageView(ctx).apply {
            setImageResource(R.drawable.ic_weld_add_ip_24dp)
            scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setBackgroundResource(ripple)
            contentDescription = getString(R.string.weld_add_by_ip)
            androidx.appcompat.widget.TooltipCompat.setTooltipText(this, contentDescription)
            setOnClickListener { setAddByIp(true) }
        }
        // Wrapped so the button keeps its own size and its glyph lines up with the cards below.
        return android.widget.FrameLayout(ctx).apply {
            setPadding(0, 0, dp(4), 0)
            addView(button, android.widget.FrameLayout.LayoutParams(dp(56), dp(40), android.view.Gravity.CENTER))
        }
    }

    override val hasWeldBack: Boolean get() = showingAddByIp || searching

    override fun handleWeldBack(): Boolean {
        // Back closes the search first.
        if (searching && !showingAddByIp) {
            openSearch(false)
            return true
        }
        if (!showingAddByIp) return false
        setAddByIp(false)
        // Pick up hosts added or changed while it was open.
        BackgroundService.ForceRefreshConnections(requireContext())
        return true
    }

    private fun openSearch(open: Boolean) {
        searching = open
        addByIpBackCallback.isEnabled = showingAddByIp || open
        if (!open) {
            // The keyboard goes with the field.
            view?.let { v ->
                androidx.core.content.ContextCompat.getSystemService(v.context, android.view.inputmethod.InputMethodManager::class.java)
                    ?.hideSoftInputFromWindow(v.windowToken, 0)
            }
        }
        requireActivity().invalidateOptionsMenu()
        WeldBottomNav.of(activity)?.pageBackStateChanged()
    }

    private fun setAddByIp(show: Boolean) {
        if (show) addByIpSession++
        showingAddByIp = show
        addByIpBackCallback.isEnabled = show || searching
        updateTitle()
        requireActivity().invalidateOptionsMenu()
        WeldBottomNav.of(activity)?.pageBackStateChanged()
    }

    private fun updateTitle() {
        (activity as? AppCompatActivity)?.supportActionBar?.apply {
            setTitle(if (showingAddByIp) R.string.weld_add_by_ip else R.string.clipboard_devices_title)
            subtitle = null
        }
    }

    override fun onResume() {
        super.onResume()
        updateTitle()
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
