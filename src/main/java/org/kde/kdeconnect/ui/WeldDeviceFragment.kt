/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */

package org.kde.kdeconnect.ui

import org.kde.kdeconnect.ui.compose.screen.clipboard.fadeEdges
import android.os.Bundle
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.core.view.MenuProvider
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import androidx.compose.animation.togetherWith
import androidx.fragment.app.Fragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.kde.kdeconnect.BackgroundService
import org.kde.kdeconnect.Device
import org.kde.kdeconnect.KdeConnect
import org.kde.kdeconnect.PairingHandler
import org.kde.kdeconnect.helpers.security.SslHelper
import org.kde.kdeconnect.plugins.Plugin
import org.kde.kdeconnect.plugins.battery.BatteryPlugin
import org.kde.kdeconnect.plugins.findremotedevice.FindRemoteDevicePlugin
import org.kde.kdeconnect.plugins.ping.PingPlugin
import org.kde.kdeconnect.plugins.clipboard.ClipboardListener
import org.kde.kdeconnect.plugins.clipboard.ClipboardPlugin
import org.kde.kdeconnect.plugins.connectivityreport.ConnectivityReportPlugin
import org.kde.kdeconnect.ui.compose.KdeTheme
import org.kde.kdeconnect.ui.compose.screen.device.WeldPairing
import org.kde.kdeconnect.ui.compose.screen.device.WeldPairingScreen
import org.kde.kdeconnect.ui.compose.screen.device.weldPairingStage
import org.kde.kdeconnect.ui.compose.screen.device.WeldDeviceAction
import org.kde.kdeconnect.ui.compose.screen.device.WeldDeviceScreen
import org.kde.kdeconnect.ui.compose.screen.device.weldLockedFeaturesPreview
import org.kde.kdeconnect.ui.compose.screen.device.weldOfflineFeatures
import org.kde.kdeconnect.plugins.PluginFactory
import androidx.compose.foundation.lazy.LazyListScope
import org.kde.kdeconnect_tp.R
import org.kde.kdeconnect.extensions.setupBottomPadding

/**
 * Weld's device page, standing in for upstream's DeviceFragment while the bottom bar is on (see
 * WeldBottomNav.substitute). A paired, reachable device gets [WeldDeviceScreen]; pairing and
 * unreachable states keep upstream's own screens, so their logic stays theirs.
 */
class WeldDeviceFragment : Fragment(), WeldBottomNav.BackHandler {

    private val deviceId: String by lazy { requireArguments().getString(ARG_DEVICE_ID)!! }

    /** Shown beside the Devices list (list-detail, see ClipboardDevicesFragment) rather than as a
     * page of its own: the toolbar, its buttons and back stay the Devices page's. */
    private val embedded: Boolean get() = parentFragment is ClipboardDevicesFragment
    /**
     * The device as last seen. A device that isn't paired is dropped from the list a second after
     * it goes away (KdeConnect.scheduleForDeletion): its page keeps it, "Not reachable" with its
     * search button, rather than going blank - a search's message, too, had nowhere to show. If
     * it turns up again it's a new Device: the page's listeners move over to it.
     */
    private var lastSeen: Device? = null
    /** Whether the page's listeners are on [lastSeen] (from its view's creation to destruction). */
    private var listening = false
    private val device: Device?
        get() {
            val live = KdeConnect.getInstance().getDevice(deviceId)
            if (live != null && live !== lastSeen) {
                if (listening) {
                    lastSeen?.let(::stopListening)
                    startListening(live)
                }
                lastSeen = live
            }
            return live ?: lastSeen
        }

    private fun startListening(device: Device) {
        device.removePairingCallback(pairingCallback)
        device.addPairingCallback(pairingCallback)
        device.removePluginsChangedListener(pluginsChangedListener)
        device.addPluginsChangedListener(pluginsChangedListener)
    }

    private fun stopListening(device: Device) {
        device.removePluginsChangedListener(pluginsChangedListener)
        device.removePairingCallback(pairingCallback)
    }

    private val listKey: String get() = "WeldDeviceFragment:" + System.identityHashCode(this)

    // Bumped whenever the device's plugins or pairing change, re-reading everything shown.
    private var tick by mutableIntStateOf(0)
    private var pairNudge by mutableIntStateOf(0)
    private var pairingError by mutableStateOf<String?>(null)
    private var showingEncryptionInfo by mutableStateOf(false)

    private val pluginsChangedListener = Device.PluginsChangedListener { refreshOnUi() }

    /** The feature whose settings are open over the page (see [openFeatureSettings]), if any. */
    private var openFeature: String? = null
    /** The feature's settings were what this page was opened for (the clipboard button's long
     * press on the Devices list): back goes straight back to the list, not to the device's page
     * the user never meant to visit. */
    private var featureFromList = false
    /** Shown before: settings asked for now open over a page already there, not as it arrives. */
    private var resumedBefore = false
    /** The toolbar's title before they opened, given back when they close. */
    private var titleBeforeFeature: CharSequence? = null

    private val pairingCallback = object : PairingHandler.PairingCallback {
        override fun incomingPairRequest() = refreshOnUi()
        override fun pairingSuccessful() = refreshOnUi()
        override fun pairingFailed(error: String) {
            // Cancelling on this phone isn't an error to keep showing on the card (the
            // snackbar already confirms it).
            activity?.runOnUiThread {
                pairingError = error.takeUnless { WeldPairing.isOwnCancel(requireContext(), it) }
                refresh()
            }
        }
        override fun unpaired(device: Device) {
            activity?.runOnUiThread { pairingError = null; refresh() }
        }
    }

    private fun refreshOnUi() {
        activity?.runOnUiThread { refresh() }
    }

    private fun refresh() {
        tick++
        activity?.invalidateOptionsMenu()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        openFeature = savedInstanceState?.getString(STATE_OPEN_FEATURE)
        titleBeforeFeature = savedInstanceState?.getCharSequence(STATE_TITLE_BEFORE_FEATURE)
        featureFromList = savedInstanceState?.getBoolean(STATE_FEATURE_FROM_LIST) ?: false
        // A feature's settings, shown over the page: on the page's own background (the container
        // is see-through, so the page shows again as they leave) and clear of the bottom bar.
        // A page opened from within a feature's settings (Shizuku's, from Clipboard's): the two
        // settings pages crossfade, and halfway through both are see-through - the device's own
        // page showed through for a moment. From then until the settings close, their container
        // is solid. Not from the start: opening the settings fades them in over the page.
        childFragmentManager.addOnBackStackChangedListener {
            if (childFragmentManager.backStackEntryCount > 0) {
                view?.findViewById<View>(R.id.weld_feature_settings)?.let {
                    it.setBackgroundColor(com.google.android.material.color.MaterialColors.getColor(it, android.R.attr.colorBackground))
                }
            }
        }
        childFragmentManager.registerFragmentLifecycleCallbacks(
            object : androidx.fragment.app.FragmentManager.FragmentLifecycleCallbacks() {
                override fun onFragmentViewCreated(fm: androidx.fragment.app.FragmentManager, f: Fragment, v: View, savedInstanceState: Bundle?) {
                    if (f.id != R.id.weld_feature_settings) return
                    v.setBackgroundColor(com.google.android.material.color.MaterialColors.getColor(v, android.R.attr.colorBackground))
                    (f as? androidx.preference.PreferenceFragmentCompat)?.listView?.apply {
                        clipToPadding = false
                        setupBottomPadding()
                        androidx.core.view.ViewCompat.requestApplyInsets(this)
                    }
                }
            },
            false,
        )
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_OPEN_FEATURE, openFeature)
        outState.putCharSequence(STATE_TITLE_BEFORE_FEATURE, titleBeforeFeature)
        outState.putBoolean(STATE_FEATURE_FROM_LIST, featureFromList)
    }

    /**
     * A feature's settings, opened over this page rather than as a screen of their own, so the
     * bottom bar (or rail) stays: back and the toolbar arrow return to the device (see
     * [handleWeldBack]). Its settings while the device is away too (Device.getPluginForSettings).
     */
    private fun openFeatureSettings(pluginKey: String, arriving: Boolean = false) {
        val device = device ?: return
        if (childFragmentManager.isStateSaved) return
        val settings = device.getPluginForSettings(pluginKey)?.getSettingsFragment(requireActivity()) ?: return
        if (openFeature == null) titleBeforeFeature = (activity as? AppCompatActivity)?.supportActionBar?.title
        openFeature = pluginKey
        showFeatureTitle()
        val transaction = childFragmentManager.beginTransaction().apply {
            // Arriving with the page: already in place, the page and its settings coming in as
            // one - not the device's page first, then the settings over it in a second move.
            if (!arriving) WeldBottomNav.subPageAnimations(requireContext())?.let { (enter, exit) -> setCustomAnimations(enter, exit, enter, exit) }
            replace(R.id.weld_feature_settings, settings)
        }
        if (arriving) transaction.commitNow() else transaction.commit()
        featureSettingsChanged()
    }

    private fun closeFeatureSettings() {
        openFeature = null
        featureFromList = false
        // See-through again, so closing fades back to the page (see the back stack listener).
        view?.findViewById<View>(R.id.weld_feature_settings)?.background = null
        // Closing from a page within the settings (Shizuku's) closes both.
        if (childFragmentManager.backStackEntryCount > 0 && !childFragmentManager.isStateSaved) {
            childFragmentManager.popBackStackImmediate(null, androidx.fragment.app.FragmentManager.POP_BACK_STACK_INCLUSIVE)
        }
        childFragmentManager.findFragmentById(R.id.weld_feature_settings)?.let { settings ->
            if (!childFragmentManager.isStateSaved) {
                childFragmentManager.beginTransaction().apply {
                    WeldBottomNav.subPageAnimations(requireContext())?.let { (enter, exit) -> setCustomAnimations(enter, exit, enter, exit) }
                    remove(settings)
                }.commit()
            }
        }
        (activity as? AppCompatActivity)?.supportActionBar?.title = titleBeforeFeature ?: device?.name
        titleBeforeFeature = null
        featureSettingsChanged()
    }

    /** "<Feature> settings" in the toolbar while a feature's settings are open - set on the
     * toolbar itself: the settings page names the activity, which this screen's toolbar doesn't
     * follow. */
    private fun showFeatureTitle() {
        val key = openFeature ?: return
        (activity as? AppCompatActivity)?.supportActionBar?.apply {
            title = getString(R.string.plugin_settings_with_name, org.kde.kdeconnect.plugins.PluginFactory.getPluginInfo(key).displayName)
            subtitle = null
        }
    }

    private fun featureSettingsChanged() {
        activity?.invalidateOptionsMenu()
        WeldBottomNav.of(activity)?.pageBackStateChanged()
    }

    override val hasWeldBack: Boolean get() = openFeature != null

    override fun handleWeldBack(): Boolean {
        if (openFeature == null) return false
        // A page opened from the feature's settings (Shizuku's) goes back to them first.
        if (childFragmentManager.backStackEntryCount > 0 && !childFragmentManager.isStateSaved) {
            childFragmentManager.popBackStack()
            return true
        }
        // Opened from the list for its settings alone: back to the list.
        if (featureFromList && !embedded) {
            featureFromList = false
            (activity as? MainActivity)?.onDeviceSelected(null)
            return true
        }
        closeFeatureSettings()
        return true
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        // Back (and the toolbar's up arrow) returns to the Devices list.
        if (!embedded) {
            requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    // A feature's settings open over the page close first.
                    if (handleWeldBack()) return
                    (activity as? MainActivity)?.onDeviceSelected(null)
                }
            })
        }
        val page = ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent { KdeTheme(requireContext()) { org.kde.kdeconnect.ui.compose.components.UnderToolbar { PageContent() }} }
        }
        // Over the page: a feature's settings, when one is open (see openFeatureSettings).
        val featureSettings = androidx.fragment.app.FragmentContainerView(requireContext()).apply { id = R.id.weld_feature_settings }
        return android.widget.FrameLayout(requireContext()).apply {
            addView(page, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            addView(featureSettings, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        // Beside the list, arriving with an animation (ClipboardDevicesFragment.select): held
        // until this page has drawn once, so the animation shows the page rather than playing
        // out while it's still being built. Never longer than a moment.
        if (embedded) {
            postponeEnterTransition(300, java.util.concurrent.TimeUnit.MILLISECONDS)
            androidx.core.view.OneShotPreDrawListener.add(view) { startPostponedEnterTransition() }
        }
        val device = device ?: run {
            (activity as? MainActivity)?.onDeviceSelected(null)
            return
        }
        startListening(device)
        listening = true
        // A device coming back after it was dropped (see [lastSeen]) only shows in the list.
        KdeConnect.getInstance().addDeviceListChangedCallback(listKey) { refreshOnUi() }
        if (!embedded) requireActivity().addMenuProvider(menuProvider, viewLifecycleOwner, androidx.lifecycle.Lifecycle.State.RESUMED)
    }

    override fun onResume() {
        super.onResume()
        val device = device ?: return
        if (openFeature != null) {
            showFeatureTitle()
        } else if (!embedded) {
            (activity as? AppCompatActivity)?.supportActionBar?.apply {
                title = device.name
                subtitle = null
            }
            // The name in the toolbar copies with a tap (a copy mark after it says so).
            WeldToolbarTitle.setCopyable(device.name)
        }
        // Once in-app, there is no point in keep displaying the notification if any
        device.hidePairingNotification()
        // Permissions or feature settings may have changed on another screen.
        refresh()
        shown += this
        takePendingFeatureSettings()
        resumedBefore = true
    }

    override fun onPause() {
        shown -= this
        super.onPause()
    }

    /** Opens the feature settings asked for this device (openFeatureSettingsWhenShown), if any. */
    private fun takePendingFeatureSettings() {
        val (id, key) = pendingFeatureSettings ?: return
        if (id != deviceId) return
        pendingFeatureSettings = null
        if (openFeature != key && device?.supportedPlugins?.contains(key) == true) {
            // A page of its own opened for these settings (not one beside the list, nor one
            // already showing).
            val arriving = !resumedBefore && !embedded
            openFeatureSettings(key, arriving)
            featureFromList = arriving
        }
    }

    override fun onDestroyView() {
        // Beside the list, replaced while a feature's settings were open (another device picked):
        // the toolbar goes back to the list's title. A page of its own needs nothing - the page
        // shown next sets its own.
        if (embedded && openFeature != null && activity?.isChangingConfigurations != true) {
            (activity as? AppCompatActivity)?.supportActionBar?.setTitle(R.string.clipboard_devices_title)
        }
        if (!embedded) WeldToolbarTitle.clearCopyable(device?.name)
        KdeConnect.getInstance().removeDeviceListChangedCallback(listKey)
        listening = false
        lastSeen?.let(::stopListening)
        super.onDestroyView()
    }

    @androidx.compose.runtime.Composable
    private fun PageContent() {
        @Suppress("UNUSED_EXPRESSION") tick // read, so every refresh() recomposes
        val device = device ?: return
        // Crossfade between the device's own page and the pairing/unreachable one - eg. right
        // after launch, while the connection comes up, it went from "Not reachable" to the
        // device's page in one hard cut.
        val ready = device.pairStatus == PairingHandler.PairState.Paired && device.isReachable
        // Each time the page turns from "away" (or pairing) into the device's own: its power
        // button greets it with a pop and a green ring. Not when the page opens on it already there.
        var arrivals by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(0) }
        var wasAway by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(!ready) }
        androidx.compose.runtime.LaunchedEffect(ready) {
            if (!ready) wasAway = true else if (wasAway) { wasAway = false; arrivals++ }
        }
        // Same pairing messages as the Devices page's rows; outside the crossfade, so "Paired"
        // stays up while the page turns into the device's own.
        val context = androidx.compose.ui.platform.LocalContext.current
        val snackbar = org.kde.kdeconnect.ui.compose.components.rememberWeldSnackbar()
        val showMessage: (String) -> Unit = { message -> snackbar.show(message) }
        val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
        // A failed request's reason stays a moment under the state - as long as the button's red
        // mark - then the line is the address again, as on the Devices page.
        androidx.compose.runtime.LaunchedEffect(pairingError) {
            if (pairingError != null) {
                kotlinx.coroutines.delay(WeldPairing.FAILED_MARK_MS)
                pairingError = null
            }
        }
        val pairWithFeedback = {
            pairingError = null
            WeldPairing.request(context, device, haptics, showMessage)
            refresh()
        }
        androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.fillMaxSize()) {
        // Beside the list there's no heading of the page's own: the device is the one highlighted
        // in the list, its name right there. Its top fades in rather than being cut along a line
        // as it scrolls, as at the top of the Devices list beside it.
        androidx.compose.foundation.layout.Box(
            androidx.compose.ui.Modifier.fillMaxWidth().weight(1f).then(
                if (embedded) androidx.compose.ui.Modifier.fadeEdges(top = PANE_FADE, bottom = 0.dp) else androidx.compose.ui.Modifier,
            ),
        ) {
        androidx.compose.animation.AnimatedContent(
            targetState = ready,
            transitionSpec = {
                // Coming back: the device's page rises gently into place as it fades in.
                if (targetState) {
                    (androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(260, delayMillis = 60)) +
                        androidx.compose.animation.scaleIn(androidx.compose.animation.core.tween(320), initialScale = 0.97f) +
                        androidx.compose.animation.slideInVertically(androidx.compose.animation.core.tween(320)) { it / 40 }) togetherWith
                        androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(150))
                } else {
                    androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(220)) togetherWith
                        androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(150))
                }
            },
            label = "devicePage",
        ) { showDevicePage ->
        when {
            showDevicePage -> PairedPage(device, showMessage, arrivals)
            else -> WeldPairingScreen(
                stage = weldPairingStage(device.pairStatus, device.isReachable),
                address = org.kde.kdeconnect.WeldDeviceAddresses.shown(context, device, orLastKnown = false)
                    ?: org.kde.kdeconnect.WeldDeviceAddresses.shown(org.kde.kdeconnect.WeldDeviceAddresses.lastKnown(context, device.deviceId)).takeIf { device.isPaired },
                onAddressCopied = { showMessage(getString(R.string.weld_device_address_copied)) },
                deviceType = device.deviceType,
                verificationKey = device.verificationKey ?: "",
                message = pairingError,
                // Shared with the device's row on the Devices page, so both show the same search.
                isRefreshing = org.kde.kdeconnect.WeldReachability.isSearching(device.deviceId),
                searchFoundNothing = org.kde.kdeconnect.WeldReachability.recentlyNotFound(device.deviceId),
                pairingFailed = WeldPairing.recentlyFailed(device.deviceId),
                pairingCancelled = WeldPairing.recentlyCancelled(device.deviceId),
                pairNudge = pairNudge,
                onPair = pairWithFeedback,
                // Accepting goes through the same request (upstream accepts a pending one).
                onAccept = pairWithFeedback,
                onReject = {
                    device.removePluginsChangedListener(pluginsChangedListener)
                    device.removePairingCallback(pairingCallback)
                    device.cancelPairing()
                    (activity as? MainActivity)?.onDeviceSelected(null)
                },
                onCancel = {
                    WeldPairing.cancel(context, device, haptics, showMessage)
                    refresh()
                },
                // Search the network and check its (last known) address; say what was found.
                onSearchAgain = {
                    org.kde.kdeconnect.WeldReachability.search(context, device) { message ->
                        refresh()
                        showMessage(message)
                    }
                },
                onUnpair = { confirmUnpair(device) },
                // "Pair to unlock" points at the button that pairs: it pops, a ring spreads.
                below = belowPairing(device) { pairNudge++ },
                name = device.name.takeIf { embedded },
            )
        }
        }
        if (showingEncryptionInfo) {
            org.kde.kdeconnect.ui.compose.screen.device.WeldEncryptionInfoDialog(
                deviceName = device.name,
                ownHash = SslHelper.getCertificateHash(SslHelper.certificate),
                remoteHash = SslHelper.getCertificateHash(device.certificate),
                protocolVersion = device.protocolVersion,
                onDismiss = { showingEncryptionInfo = false },
            )
        }
        }
        }
    }

    /** Under the pairing or "not reachable" card: a paired device's features, settable while
     * it's away; for one not paired yet, a glimpse of them. Nothing while a request is pending -
     * the key to compare is what matters then. */
    private fun belowPairing(device: Device, onUnlock: () -> Unit): LazyListScope.() -> Unit = when {
        device.isPaired -> {
            {
                weldOfflineFeatures(
                    device,
                    tick,
                    onFeatureToggled = { key, enabled ->
                        device.setPluginEnabled(key, enabled)
                        reArmClipboardIfOn(device)
                    },
                    onOpenFeatureSettings = { key -> openFeatureSettings(key) },
                )
            }
        }
        device.pairStatus == PairingHandler.PairState.NotPaired ->
            PluginFactory.sortPluginList(device.supportedPlugins).let { features -> { weldLockedFeaturesPreview(features, onUnlock) } }
        else -> { {} }
    }

    @androidx.compose.runtime.Composable
    private fun PairedPage(device: Device, showMessage: (String) -> Unit, arrivals: Int) {
        val activity = requireActivity()
        val actions = actionPlugins(device).flatMap { plugin ->
            plugin.getUiButtons().map { b -> WeldDeviceAction(b.name, b.iconRes) { b.onClick(activity) } } +
                plugin.getUiMenuEntries().map { e -> WeldDeviceAction(e.name, menuEntryIcon(plugin)) { e.onClick(activity) } }
        }
        val address = org.kde.kdeconnect.WeldDeviceAddresses.shown(requireContext(), device, orLastKnown = false)
        val state = getString(if (device.isAllPluginsPaused()) R.string.weld_device_state_paused else R.string.weld_device_state_active)
        // An action or feature a search result opened this page for.
        val highlight = androidx.compose.runtime.remember { WeldSearch.takeDeviceHighlight(device.deviceId) }
        WeldDeviceScreen(
            device = device,
            listTop = 8.dp,
            highlightAction = (highlight as? WeldSearch.Target.DeviceAction)?.name,
            highlightFeature = (highlight as? WeldSearch.Target.DeviceFeature)?.pluginKey,
            refreshTick = tick,
            // Beside the list the toolbar says "Devices": the device's name goes here instead of its
            // state (which the list's row and the power button already show), to copy with a tap.
            statusLine = if (embedded) device.name else state,
            statusIsName = embedded,
            address = address,
            detailExtra = batteryAndNetwork(device),
            onAddressCopied = { showMessage(getString(R.string.weld_device_address_copied)) },
            actions = actions,
            needPermissions = device.pluginsWithoutPermissions.values.filter { device.isPluginEnabled(it.pluginKey) },
            needOptionalPermissions = device.pluginsWithoutOptionalPermissions.values.filter { device.isPluginEnabled(it.pluginKey) },
            onPowerClick = {
                if (device.isAllPluginsPaused()) device.resumeAllPlugins() else device.pauseAllPlugins()
                reArmClipboardIfOn(device)
                refresh()
            },
            powerNudge = arrivals,
            onEncryptionInfo = { showEncryptionInfo(device) },
            onUnpair = { confirmUnpair(device) },
            onNeedPermission = { plugin -> plugin.permissionExplanationDialog.show(childFragmentManager, null) },
            onNeedOptionalPermission = { plugin -> plugin.optionalPermissionExplanationDialog.show(childFragmentManager, null) },
            onFeatureToggled = { key, enabled ->
                device.setPluginEnabled(key, enabled)
                reArmClipboardIfOn(device)
            },
            onOpenFeatureSettings = { key -> openFeatureSettings(key) },
        )
    }


    /** Clipboard sharing back on for this device should also re-arm a global watcher the quick
     * tile may have left dormant - same as the Devices page's toggles. */
    private fun reArmClipboardIfOn(device: Device) {
        if (device.isPluginEnabled(Plugin.getPluginKey(ClipboardPlugin::class.java))) {
            ClipboardListener.instance(requireContext()).reArmShizukuSyncIfNeeded()
        }
    }

    /** Same information upstream puts in the toolbar subtitle: battery, then network type. */
    private fun batteryAndNetwork(device: Device): String? {
        val battery = device.getPlugin<BatteryPlugin>()?.remoteBatteryInfo?.let { info ->
            val res = when {
                info.isCharging -> R.string.battery_status_charging_format
                BatteryPlugin.isLowBattery(info) -> R.string.battery_status_low_format
                else -> R.string.battery_status_format
            }
            getString(res, info.currentCharge)
        }
        val network = device.getPlugin<ConnectivityReportPlugin>()?.remoteConnectivityInfo?.values
            ?.map { it.networkType }?.filter { it.isNotEmpty() }?.distinct()?.joinToString(", ")?.ifEmpty { null }
        return listOfNotNull(battery, network).joinToString("  •  ").ifEmpty { null }
    }

    private fun showEncryptionInfo(device: Device) {
        showingEncryptionInfo = true
    }

    /** Asked first: the button is one tap away on the page, and pairing again needs both devices. */
    private fun confirmUnpair(device: Device) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(getString(R.string.weld_device_unpair_title, device.name))
            .setMessage(R.string.weld_device_unpair_message)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.device_menu_unpair) { _, _ ->
                device.removePairingCallback(pairingCallback)
                device.removePluginsChangedListener(pluginsChangedListener)
                device.unpair()
                (activity as? MainActivity)?.onDeviceSelected(null)
            }
            .show()
            // The button that unpairs reads as a warning.
            .getButton(android.content.DialogInterface.BUTTON_POSITIVE)
            ?.setTextColor(
                com.google.android.material.color.MaterialColors.getColor(
                    requireContext(), androidx.appcompat.R.attr.colorError, android.graphics.Color.RED,
                ),
            )
    }

    // Encryption info and unpairing are buttons on the page now; the menu is left with what only
    // applies while a pairing request is pending.
    private val menuProvider = object : MenuProvider {
        override fun onCreateMenu(menu: Menu, menuInflater: MenuInflater) {
            // Upstream's device menu has nothing this page doesn't show itself (cancelling a pair
            // request is the page's own Cancel button).
            menu.clear()
            WeldSearch.addMenuItem(menu, requireActivity())
            ClipboardDevicesFragment.addHistoryMenuItem(menu, requireActivity())
        }

        override fun onMenuItemSelected(menuItem: MenuItem): Boolean = true
    }

    companion object {
        /** A feature's settings to open as soon as its device's page shows (the clipboard
         * button's long press on the Devices list), and the pages showing now. */
        private var pendingFeatureSettings: Pair<String, String>? = null
        private val shown = mutableSetOf<WeldDeviceFragment>()

        /** Opens [pluginKey]'s settings on [deviceId]'s page: at once if that page is showing
         * (beside the list), otherwise as it opens. */
        fun openFeatureSettingsWhenShown(deviceId: String, pluginKey: String) {
            pendingFeatureSettings = deviceId to pluginKey
            shown.firstOrNull { it.deviceId == deviceId }?.takePendingFeatureSettings()
        }

        // Same argument key as upstream's DeviceFragment, whose arguments this takes over as-is.
        private const val ARG_DEVICE_ID = "deviceId"
        private const val STATE_OPEN_FEATURE = "weld_open_feature"
        private const val STATE_TITLE_BEFORE_FEATURE = "weld_title_before_feature"
        private const val STATE_FEATURE_FROM_LIST = "weld_feature_from_list"

        fun from(upstream: DeviceFragment): WeldDeviceFragment = WeldDeviceFragment().apply { arguments = upstream.arguments }

        fun forDevice(deviceId: String): WeldDeviceFragment =
            WeldDeviceFragment().apply { arguments = android.os.Bundle().apply { putString(ARG_DEVICE_ID, deviceId) } }

        fun deviceIdOf(upstream: DeviceFragment): String? = upstream.arguments?.getString(ARG_DEVICE_ID)

        /**
         * The device's plugins in the order their actions are listed (here and in the search's
         * results): the everyday ones first - send the clipboard, send files, ping, ring - then
         * controlling the other device, the drawing tablet last. Any other after them, by name.
         */
        fun actionPlugins(device: org.kde.kdeconnect.Device): List<Plugin> =
            device.loadedPlugins.values.sortedWith(
                compareBy<Plugin> { ACTION_ORDER.indexOf(it.pluginKey).let { i -> if (i < 0) ACTION_ORDER.size else i } }
                    .thenBy { it.pluginKey },
            )

        private val ACTION_ORDER = listOf(
            "ClipboardPlugin", "SharePlugin", "PingPlugin", "FindRemoteDevicePlugin",
            "MprisPlugin", "MousePadPlugin", "RunCommandPlugin", "PresenterPlugin", "DigitizerPlugin",
        )

        /** Upstream's menu entries carry no icon; the ones it ships get one by plugin so the list
         * reads evenly (here and in the search's results). */
        fun menuEntryIcon(plugin: Plugin): Int? = when (plugin) {
            is FindRemoteDevicePlugin -> R.drawable.ic_volume
            is ClipboardPlugin -> R.drawable.ic_baseline_content_paste_24
            is PingPlugin -> R.drawable.ic_baseline_send_24
            else -> null
        }
    }
}

/** Beside the Devices list: how far the page fades in at its top, as the list beside it does. */
private val PANE_FADE = 16.dp
