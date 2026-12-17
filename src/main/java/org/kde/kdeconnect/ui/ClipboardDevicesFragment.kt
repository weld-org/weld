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
import androidx.core.view.doOnPreDraw
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.unit.dp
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
    /** List and selected device side by side (WeldBottomNav.isListDetail): set per view. */
    private var listDetail = false
    /** The device shown beside the list (list-detail only), null for none. */
    private var selectedDevice by mutableStateOf<String?>(null)
    /** The device this page was opened for, see [showing]. */
    val requestedDevice: String? get() = arguments?.getString(ARG_SELECTED_DEVICE)
    private var listView: View? = null
    private var devicePane: View? = null
    private var placeholderView: View? = null

    private fun updatePlaceholder() {
        placeholderView?.visibility = if (selectedDevice == null) View.VISIBLE else View.GONE
    }

    /** "Add by IP", opened in place from the toolbar's IP+ button so the bottom bar stays. */
    private var showingAddByIp by mutableStateOf(false)
    /** The app's history (the toolbar's History button), shown in place like Add by IP. */
    private var showingHistory by mutableStateOf(false)
    /** The history's page is built (asked open, or still going away): built first, unseen under
     * the list, and only then shown - see [historyReady]. */
    private var historyMounted by mutableStateOf(false)

    /** The history's page has been built: from then on it stays, hidden while closed, so opening
     * it again needn't build it again (a third of a second, every time). */
    private var historyBuilt = false

    /** Opening was asked for (and not since closed): the page shows once built. */
    private var historyRequested = false
    private var confirmClearHistory by mutableStateOf(false)
    /** Open before the page was rebuilt (a rotation): the history is back as it was, at once
     * rather than opening again. */
    private var historyAtOnce = false
    // Closed by leaving the tab, unseen: no closing to play (see onHiddenChanged).
    private var historyClosedAtOnce = false
    /** Open when the page was rebuilt: History or Add by IP, put back in [onViewCreated]. */
    private var restoreHistory = false
    private var restoreAddByIp = false
    /** Add by IP or the history: the page shows that instead of the list (and device). */
    private val inSubPage: Boolean get() = showingAddByIp || showingHistory
    /** Each opening gets a fresh view model, so its hosts are pinged again. */
    private var addByIpSession = 0
    /** The sort & filter sheet, from the toolbar's filter button. */
    private var showingListOptions by mutableStateOf(false)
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        selectedDevice = savedInstanceState?.getString(ARG_SELECTED_DEVICE) ?: requestedDevice
        restoreHistory = savedInstanceState?.getBoolean(STATE_HISTORY) ?: false
        restoreAddByIp = savedInstanceState?.getBoolean(STATE_ADD_BY_IP) ?: false
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(ARG_SELECTED_DEVICE, selectedDevice)
        // Turning the phone rebuilds the page: what was open over the list stays open.
        outState.putBoolean(STATE_HISTORY, showingHistory || historyRequested)
        outState.putBoolean(STATE_ADD_BY_IP, showingAddByIp)
    }

    /**
     * The list, and - wide enough for both (list-detail) - the selected device's page beside it,
     * or a hint to pick one. The pane is there either way (hidden when not used), so a device
     * page restored from before a rotation always finds its place.
     */
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val ctx = requireContext()
        listDetail = WeldBottomNav.isListDetail(ctx)
        val list = listContent()
        // The hint and the device page each in a view of their own, the hint gone while a device shows.
        val placeholder = ComposeView(ctx).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent { KdeTheme(ctx) { PanePlaceholder() } }
        }
        placeholderView = placeholder
        val pane = android.widget.FrameLayout(ctx).apply {
            addView(placeholder)
            addView(android.widget.FrameLayout(ctx).apply { id = R.id.weld_device_pane })
        }
        updatePlaceholder()
        listView = list
        devicePane = pane
        return android.widget.LinearLayout(ctx).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            // Not baseline-aligned (a LinearLayout's default): finding the pane's baseline measured
            // it once more with no size limits at all, which threw the device page's list away
            // under the finger - it wouldn't scroll, nor scroll to a search result.
            isBaselineAligned = false
            addView(list)
            addView(pane, android.widget.LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
            updatePanes()
        }
    }

    /** Sizes the list and the device pane for the current mode (Add by IP takes the whole page). */
    private fun updatePanes() {
        val list = listView ?: return
        val pane = devicePane ?: return
        val split = listDetail && !inSubPage
        pane.visibility = if (split) View.VISIBLE else View.GONE
        list.layoutParams = if (split) {
            android.widget.LinearLayout.LayoutParams(listPaneWidth(), ViewGroup.LayoutParams.MATCH_PARENT)
        } else {
            android.widget.LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        }
    }

    /** About two fifths of the page, within what a device row needs and what still reads as a list. */
    private fun listPaneWidth(): Int {
        val config = resources.configuration
        val pageDp = config.screenWidthDp - RAIL_ALLOWANCE_DP
        val dp = (pageDp * 0.42f).coerceIn(300f, 420f)
        return (dp * resources.displayMetrics.density).toInt()
    }

    /** Shows [deviceId]'s page beside the list (list-detail), or the hint for none. */
    fun select(deviceId: String?) {
        val current = childFragmentManager.findFragmentById(R.id.weld_device_pane)
        val showing = (current as? WeldDeviceFragment)?.arguments?.getString(ARG_DEVICE_ID)
        // Asked again for the device already shown: only rebuilt if a search result wants a
        // feature or action of it pointed out (the page picks that up when built).
        val unchanged = deviceId == selectedDevice && showing == deviceId &&
            (deviceId == null || !WeldSearch.hasDeviceHighlight(deviceId))
        selectedDevice = deviceId
        updatePlaceholder()
        if (!listDetail || view == null || unchanged || childFragmentManager.isStateSaved) {
            WeldBottomNav.of(activity)?.pageBackStateChanged()
            return
        }
        val transaction = childFragmentManager.beginTransaction()
        // From one device to another: the new page rises into place as the old one fades, held
        // until the new one has been drawn once (WeldDeviceFragment) - built in its first frames,
        // a quick animation was otherwise over before the page showed.
        WeldBottomNav.paneAnimations(requireContext())?.let { (enter, exit) ->
            transaction.setReorderingAllowed(true)
            transaction.setCustomAnimations(enter, exit)
        }
        if (deviceId == null) current?.let(transaction::remove)
        else transaction.replace(R.id.weld_device_pane, WeldDeviceFragment.forDevice(deviceId))
        transaction.commit()
        WeldBottomNav.of(activity)?.pageBackStateChanged()
    }

    @Composable
    private fun PanePlaceholder() {
        androidx.compose.foundation.layout.Box(
            androidx.compose.ui.Modifier.fillMaxSize().padding(32.dp),
            contentAlignment = androidx.compose.ui.Alignment.Center,
        ) {
            Column(horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
                androidx.compose.material3.Icon(
                    androidx.compose.ui.res.painterResource(R.drawable.ic_phonelink_36dp),
                    contentDescription = null,
                    tint = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    modifier = androidx.compose.ui.Modifier.size(56.dp),
                )
                androidx.compose.material3.Text(
                    stringResource(R.string.weld_devices_pane_empty),
                    style = androidx.compose.material3.MaterialTheme.typography.bodyLarge,
                    color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = androidx.compose.ui.Modifier.padding(top = 16.dp),
                )
            }
        }
    }

    private fun listContent(): View =
        ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                KdeTheme(requireContext()) { androidx.compose.runtime.CompositionLocalProvider(org.kde.kdeconnect.ui.compose.components.LocalAddByIp provides { setAddByIp(true) }) { org.kde.kdeconnect.ui.compose.components.UnderToolbar {
                    androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()) {
                    // Add by IP opens as the history does: over the list (kept as it is under it),
                    // fading in as it settles from a little to the right; and back out the same way.
                    // Weld's animation setting and speed apply.
                    val context = androidx.compose.ui.platform.LocalContext.current
                    val animate = WeldSettings.isAnimationsEnabled(context)
                    val speed = WeldSettings.animationScale(context)
                    AnimatedContent(
                        targetState = if (showingAddByIp) 1 else 0,
                        transitionSpec = {
                            if (!animate) {
                                androidx.compose.animation.EnterTransition.None togetherWith androidx.compose.animation.ExitTransition.None
                            } else if (targetState == 1) {
                                val easing = androidx.compose.animation.core.LinearOutSlowInEasing
                                (fadeIn(androidx.compose.animation.core.tween((220 * speed).toInt(), easing = easing)) +
                                    androidx.compose.animation.slideInHorizontally(androidx.compose.animation.core.tween((220 * speed).toInt(), easing = easing)) { (it * 0.06f).toInt() }) togetherWith
                                    androidx.compose.animation.ExitTransition.KeepUntilTransitionsFinished
                            } else {
                                val easing = androidx.compose.animation.core.FastOutLinearInEasing
                                (androidx.compose.animation.EnterTransition.None togetherWith
                                    (fadeOut(androidx.compose.animation.core.tween((140 * speed).toInt(), easing = easing)) +
                                        androidx.compose.animation.slideOutHorizontally(androidx.compose.animation.core.tween((140 * speed).toInt(), easing = easing)) { (it * 0.06f).toInt() }))
                                    // The list back under the page going, not over it.
                                    .apply { targetContentZIndex = -1f }
                            }
                        },
                        label = "devices",
                    ) { subPage ->
                        if (subPage == 1) {
                            // Capped and centred on wide screens, rather than a button stretched edge to edge.
                            androidx.compose.foundation.layout.Box(
                                androidx.compose.ui.Modifier
                                    .fillMaxSize()
                                    .background(androidx.compose.material3.MaterialTheme.colorScheme.background),
                                contentAlignment = androidx.compose.ui.Alignment.TopCenter,
                            ) {
                                androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.widthIn(max = 640.dp)) {
                                    WeldAddByIpScreen(viewModel<CustomDevicesViewModel>(key = "add_by_ip_$addByIpSession"))
                                }
                            }
                        } else {
                            ClipboardDevicesPageContent(
                                onOpenDevice = { device ->
                                    (activity as? MainActivity)?.onDeviceSelected(device.deviceId, fromDeviceList = true)
                                },
                                selectedDeviceId = if (listDetail) selectedDevice else null,
                                optionsOpen = showingListOptions,
                                onOpenOptions = { showingListOptions = true },
                                onCloseOptions = { showingListOptions = false },
                                onAddByIp = { setAddByIp(true) },
                                header = { isEmpty -> Header(isEmpty) },
                            )
                        }
                    }
                    if (historyMounted) {
                        HistoryLayer(shown = showingHistory, onReady = {
                            historyBuilt = true
                            historyReady()
                            if (entranceWaiting) playEntrance()
                        })
                    }
                    }
                    if (confirmClearHistory) {
                        androidx.compose.material3.AlertDialog(
                            onDismissRequest = { confirmClearHistory = false },
                            title = { androidx.compose.material3.Text(stringResource(R.string.weld_history_clear_confirm)) },
                            dismissButton = {
                                androidx.compose.material3.TextButton(onClick = { confirmClearHistory = false }) {
                                    androidx.compose.material3.Text(stringResource(android.R.string.cancel))
                                }
                            },
                            confirmButton = {
                                androidx.compose.material3.TextButton(onClick = {
                                    confirmClearHistory = false
                                    org.kde.kdeconnect.WeldMessageLog.clear(requireContext())
                                }) {
                                    androidx.compose.material3.Text(stringResource(R.string.weld_history_clear), color = androidx.compose.material3.MaterialTheme.colorScheme.error)
                                }
                            },
                        )
                    }
                }}}
            }
        }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        if (restoreAddByIp) {
            restoreAddByIp = false
            setAddByIp(true)
        }
        if (restoreHistory) {
            // Shown from the page's very first frame - not built unseen first, as when opened:
            // meanwhile the Devices page showed, a flash between the two orientations.
            restoreHistory = false
            showHistoryAtOnce()
        }
        val restored = childFragmentManager.findFragmentById(R.id.weld_device_pane)
        if (!listDetail) {
            // From before a rotation to a narrower screen: MainActivity reopens it as a page.
            restored?.let { childFragmentManager.beginTransaction().remove(it).commit() }
        } else if (restored == null && selectedDevice != null) {
            val wanted = selectedDevice
            selectedDevice = null
            select(wanted)
        }
        BackgroundService.instance?.isConnectedToNonCellularNetwork?.observe(viewLifecycleOwner) { connected ->
            isWifiAvailable = connected
        }
        requireActivity().addMenuProvider(menuProvider, viewLifecycleOwner, androidx.lifecycle.Lifecycle.State.RESUMED)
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
            if (showingHistory) {
                menu.add(Menu.NONE, R.id.weld_menu_clear_history, Menu.NONE, R.string.weld_history_clear).apply {
                    setIcon(R.drawable.ic_delete)
                    setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
                }
                return
            }
            // The app-wide search (devices, settings, each device's features and actions) - here
            // unless it's the bottom bar's. Sort, filter and Add by IP are the list's own chips.
            WeldSearch.addMenuItem(menu, requireActivity())
            addHistoryMenuItem(menu, requireActivity())
        }

        override fun onMenuItemSelected(menuItem: MenuItem): Boolean {
            when (menuItem.itemId) {
                R.id.weld_menu_clear_history -> confirmClearHistory = true
                else -> return false
            }
            return true
        }
    }

    /** The device beside the list (list-detail), which may have one of its features' settings
     * open: back closes those first. */
    private val devicePage: WeldDeviceFragment?
        get() = if (isAdded) childFragmentManager.findFragmentById(R.id.weld_device_pane) as? WeldDeviceFragment else null

    override val hasWeldBack: Boolean get() = inSubPage || (listDetail && selectedDevice != null) || devicePage?.hasWeldBack == true

    // Clearing the device beside the list isn't going back a page: no arrow for it. Closing its
    // feature's settings is.
    override val weldBackShowsArrow: Boolean get() = inSubPage || devicePage?.hasWeldBack == true

    override fun handleWeldBack(): Boolean {
        if (devicePage?.handleWeldBack() == true) return true
        if (!inSubPage && listDetail && selectedDevice != null) {
            (activity as? MainActivity)?.onDeviceSelected(null)
            return true
        }
        if (showingHistory) {
            // Entries chosen: back lets go of them first, whatever else it would do.
            if (org.kde.kdeconnect.ui.compose.screen.history.HistorySelection.clearIfAny()) return true
            // Opened over another page: back to it. Else closed over the list.
            if (WeldBottomNav.of(activity)?.backFromHistory() != true) setHistory(false)
            return true
        }
        if (!showingAddByIp) return false
        setAddByIp(false)
        // Pick up hosts added or changed while it was open.
        BackgroundService.ForceRefreshConnections(requireContext())
        return true
    }

    /** Opens (or closes) the history. Opening builds its page first and shows it once built
     * ([historyReady]), so that building - the page's heaviest moment - isn't inside its opening:
     * the page and the toolbar title then fade over in full rather than jumping to the end. */
    internal fun setHistory(show: Boolean) {
        if (show) {
            historyClosedAtOnce = false
            historyRequested = true
            // Built already (opened before): it's kept, hidden - it shows at once.
            if (historyBuilt) historyReady() else historyMounted = true
            return
        }
        historyRequested = false
        if (!showingHistory) return
        showingHistory = false
        historyChanged()
    }

    /** The history shown from the page's next frame on, with no opening of its own - the page
     * itself comes in with it (restored, or opened from another tab). */
    private fun showHistoryAtOnce() {
        historyClosedAtOnce = false
        historyAtOnce = true
        historyRequested = true
        historyMounted = true
        showingHistory = true
        historyChanged()
    }

    /**
     * Opened from another tab for its history: the page comes in as the history does over the
     * list (see HistoryLayer) - fading in, settling from a little to the right - over the page
     * left, which WeldBottomNav holds as it is meanwhile. Unseen until laid out, history and all:
     * building the history the first time takes a moment, and an entrance started with it was
     * over before anything showed.
     */
    private fun enterAsHistory() {
        enterAsHistory = false
        val page = view ?: return
        if (!WeldSettings.isAnimationsEnabled(requireContext())) return
        page.animate().cancel()
        page.alpha = 0f
        page.translationX = 0.06f * page.width
        // Built before (kept, hidden): once laid out. Else once HistoryLayer says it's built.
        if (historyBuilt) {
            page.doOnPreDraw { playEntrance() }
        } else {
            entranceWaiting = true
            // Never left unseen, should that not come.
            page.postDelayed({ if (entranceWaiting) playEntrance() }, 800)
        }
    }

    /** Waiting for the history to be built, to come in (see [enterAsHistory]). */
    private var entranceWaiting = false

    private fun playEntrance() {
        entranceWaiting = false
        val page = view ?: return
        page.translationX = 0.06f * page.width
        page.animate()
            .alpha(1f)
            .translationX(0f)
            .setDuration((220 * WeldSettings.animationScale(page.context)).toLong())
            .setInterpolator(androidx.interpolator.view.animation.LinearOutSlowInInterpolator())
            .withEndAction {
                page.alpha = 1f
                page.translationX = 0f
                WeldBottomNav.of(activity)?.dropUnderlay()
            }
            .start()
    }

    /** The history's page is built and has been drawn once (unseen): now it shows. */
    private fun historyReady() {
        if (!historyRequested || showingHistory || view == null) return
        showingHistory = true
        historyChanged()
    }

    private fun historyChanged() {
        updatePanes()
        addByIpBackCallback.isEnabled = inSubPage
        updateTitle()
        requireActivity().invalidateOptionsMenu()
        WeldBottomNav.of(activity)?.pageBackStateChanged()
    }

    /** Back to the list itself: the history and Add by IP closed, as their Back would. For the
     * tile's long-press, which asks for the Devices page, not whatever was left open on it. */
    fun closeOverlays() {
        if (view == null) return
        setHistory(false)
        if (showingAddByIp) {
            setAddByIp(false)
            BackgroundService.ForceRefreshConnections(requireContext())
        }
    }

    private fun setAddByIp(show: Boolean) {
        if (show) addByIpSession++
        showingAddByIp = show
        updatePanes()
        addByIpBackCallback.isEnabled = inSubPage
        updateTitle()
        requireActivity().invalidateOptionsMenu()
        WeldBottomNav.of(activity)?.pageBackStateChanged()
    }

    private fun updateTitle() {
        (activity as? AppCompatActivity)?.supportActionBar?.apply {
            setTitle(
                when {
                    showingAddByIp -> R.string.weld_add_by_ip
                    showingHistory -> R.string.weld_history
                    else -> R.string.clipboard_devices_title
                },
            )
            subtitle = null
        }
    }

    /** The history is a page of its own: left by the tabs, it's closed - the Devices tab comes
     * back to its list. Closed as the page shows again, at once: not as it's hidden, as it may
     * still be on screen then (the next page held until built), the list showing for a moment. */
    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (hidden) {
            if ((showingHistory || historyRequested) && WeldBottomNav.of(activity)?.onDevicesTab != true) closeHistoryOnShow = true
        } else {
            closeHistoryIfLeft()
        }
    }

    // Left by the tabs with the history open (see onHiddenChanged).
    private var closeHistoryOnShow = false

    /** Back from the history to the page it was opened over (WeldBottomNav.backFromHistory):
     * closed once this page is shown again, as when left by the tabs. */
    fun closeHistoryWhenShownAgain() {
        if (showingHistory || historyRequested) closeHistoryOnShow = true
    }

    private fun closeHistoryIfLeft() {
        if (!closeHistoryOnShow) return
        closeHistoryOnShow = false
        if (historyWhenShown) return // Opened again from elsewhere: it stays.
        historyClosedAtOnce = true
        historyRequested = false
        showingHistory = false
        updatePanes()
        addByIpBackCallback.isEnabled = inSubPage
        WeldBottomNav.of(activity)?.pageBackStateChanged()
    }

    override fun onResume() {
        super.onResume()
        closeHistoryIfLeft()
        if (historyWhenShown) {
            // Opened from another tab: the page comes in already showing it (see openHistory).
            historyWhenShown = false
            if (!showingHistory) {
                if (enterAsHistory) enterAsHistory()
                showHistoryAtOnce()
            }
        }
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
                    androidx.compose.foundation.layout.Box(
                        androidx.compose.ui.Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                        contentAlignment = androidx.compose.ui.Alignment.Center,
                    ) {
                        org.kde.kdeconnect.ui.compose.components.DiscoveryHint()
                    }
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

    /**
     * The history over the list: built at once but unseen; [onReady] once it has been drawn, after
     * which [shown] fades it in while it settles from a little to the right - as other pages
     * open - and back out when [shown] goes false ([onGone] then). Weld's animation setting and
     * speed apply.
     */
    @androidx.compose.runtime.Composable
    private fun HistoryLayer(shown: Boolean, onReady: () -> Unit) {
        val context = androidx.compose.ui.platform.LocalContext.current
        // Read on each open (the layer is kept between visits): the setting may have changed.
        val animate = WeldSettings.isAnimationsEnabled(context)
        val scale = WeldSettings.animationScale(context)
        val reveal = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(if (historyAtOnce) 1f else 0f) }
        androidx.compose.runtime.LaunchedEffect(Unit) {
            // The frame that builds it, then one more: anything started now plays in full.
            androidx.compose.runtime.withFrameNanos { }
            androidx.compose.runtime.withFrameNanos { }
            onReady()
        }
        androidx.compose.runtime.LaunchedEffect(shown) {
            if (shown) {
                if (animate && !historyAtOnce) {
                    reveal.animateTo(1f, androidx.compose.animation.core.tween((220 * scale).toInt(), easing = androidx.compose.animation.core.LinearOutSlowInEasing))
                } else {
                    reveal.snapTo(1f)
                }
                historyAtOnce = false
            } else if (animate && !historyClosedAtOnce) {
                reveal.animateTo(0f, androidx.compose.animation.core.tween((140 * scale).toInt(), easing = androidx.compose.animation.core.FastOutLinearInEasing))
            } else {
                reveal.snapTo(0f)
                historyClosedAtOnce = false
            }
        }
        androidx.compose.foundation.layout.Box(
            androidx.compose.ui.Modifier
                .fillMaxSize()
                // Closed, it stays built (and up to date) but isn't placed: not seen, not touched.
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints)
                    layout(placeable.width, placeable.height) {
                        if ((reveal.value > 0f && !historyClosedAtOnce) || shown) placeable.place(0, 0)
                    }
                }
                .graphicsLayer {
                    // Shown, or closed, at once: from the first frame, before the snap below has run.
                    val v = if (shown && historyAtOnce) 1f else if (!shown && historyClosedAtOnce) 0f else reveal.value
                    alpha = v
                    translationX = (1f - v) * 0.06f * size.width
                }
                .background(androidx.compose.material3.MaterialTheme.colorScheme.background),
            contentAlignment = androidx.compose.ui.Alignment.TopCenter,
        ) {
            // Short screens (landscape) use more of their width: the filters then fit beside the
            // search, leaving more height for the list.
            val short = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 500
            org.kde.kdeconnect.ui.compose.screen.history.WeldHistoryScreen(
                androidx.compose.ui.Modifier.widthIn(max = if (short) 900.dp else 640.dp),
                onScreen = shown,
            )
        }
    }

    companion object {
        /** The history button was tapped on another page: the history opens as the list shows. */
        private var historyWhenShown = false

        /** ...and the page comes in with the history's own entrance (see [enterAsHistory]). */
        private var enterAsHistory = false

        /**
         * The toolbar's history button, after search, on every Weld page (the same buttons in the same
         * places whichever tab is shown): the app's history, which lives on the Devices page -
         * from elsewhere it goes there first.
         */
        fun addHistoryMenuItem(menu: Menu, activity: androidx.fragment.app.FragmentActivity) {
            if (!WeldBottomNav.isEnabled(activity) || menu.findItem(R.id.weld_menu_history) != null) return
            menu.add(Menu.NONE, R.id.weld_menu_history, Menu.NONE, R.string.weld_history).apply {
                setIcon(R.drawable.ic_weld_history_24dp)
                setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
                setOnMenuItemClickListener {
                    openHistory(activity)
                    true
                }
            }
        }

        /** Opens the history, from wherever: on the Devices page, where it lives. From another tab
         * it opens as a page of its own over the one shown (see WeldBottomNav.openHistoryPage): the
         * Devices page comes in already showing it, rather than sliding over as a tab change and
         * then opening the history over the list. */
        fun openHistory(activity: androidx.fragment.app.FragmentActivity) {
            val list = activity.supportFragmentManager.fragments
                .firstOrNull { it is ClipboardDevicesFragment && it.isResumed } as? ClipboardDevicesFragment
            if (list != null) {
                list.setHistory(true)
            } else {
                historyWhenShown = true
                enterAsHistory = true
                WeldBottomNav.of(activity)?.openHistoryPage() ?: run { historyWhenShown = false; enterAsHistory = false }
                // Only for the page change this starts.
                activity.window.decorView.post { enterAsHistory = false }
            }
        }

        // Shared with upstream's PairingFragment, so "already asked once" is remembered across both.
        private const val PERMISSION_PREFS = "permission_prefs"
        private const val ARG_SELECTED_DEVICE = "weld_selected_device"
        private const val STATE_HISTORY = "weld_history_open"
        private const val STATE_ADD_BY_IP = "weld_add_by_ip_open"
        // WeldDeviceFragment's (and upstream's DeviceFragment's) argument key.
        private const val ARG_DEVICE_ID = "deviceId"
        /** The rail and its margins, taken off the window's width (see WeldBottomNav). */
        private const val RAIL_ALLOWANCE_DP = 104

        /** The Devices page with [deviceId] beside the list (list-detail), or none. */
        fun showing(deviceId: String?) = ClipboardDevicesFragment().apply {
            arguments = Bundle().apply { putString(ARG_SELECTED_DEVICE, deviceId) }
        }
    }
}
