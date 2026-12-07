/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */

package org.kde.kdeconnect.ui.compose.screen.clipboard

import android.content.Intent
import android.util.Log
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import org.kde.kdeconnect.extensions.safeDrawingBottomPadding
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.kde.kdeconnect.BackgroundService
import org.kde.kdeconnect.Device
import org.kde.kdeconnect.KdeConnect
import org.kde.kdeconnect.plugins.Plugin
import org.kde.kdeconnect.plugins.clipboard.ClipboardListener
import org.kde.kdeconnect.plugins.clipboard.ClipboardPlugin
import org.kde.kdeconnect.ui.CustomDevicesActivity
import org.kde.kdeconnect.ui.MainActivity
import org.kde.kdeconnect.ui.PluginSettingsActivity
import org.kde.kdeconnect_tp.R
import kotlin.math.roundToInt

private val CLIPBOARD_PLUGIN_KEY = Plugin.getPluginKey(ClipboardPlugin::class.java)

/**
 * The in-app Devices page (the bottom bar's Devices tab, or the "Device controls" drawer entry in
 * classic-drawer mode), hosted by ClipboardDevicesFragment. Same rows as the floating popup
 * ([ClipboardDevicesScreen]), plus a [header] slot for the page's warnings/empty-state text.
 */
@Composable
fun ClipboardDevicesPageContent(
    onOpenDevice: (Device) -> Unit,
    modifier: Modifier = Modifier,
    header: @Composable (isEmpty: Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    // Bottom inset includes the floating bottom bar (WeldBottomNav), so the list scrolls under it
    // and its last entry can still be scrolled clear of it.
    val bottomInset = safeDrawingBottomPadding().calculateBottomPadding()
    Box(modifier.fillMaxSize()) {
        ClipboardDeviceList(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp + bottomInset),
            roundLastRowBottom = false,
            comfortable = true,
            pullToRefresh = true,
            onOpenDevice = onOpenDevice,
            header = header,
            footer = { AddDevicesByIpRow() },
            // A normal launch within our own task - back returns here, unlike the popup path.
            onOpenSettings = { device, pluginKey ->
                context.startActivity(PluginSettingsActivity.createIntent(context, device.deviceId, pluginKey))
            },
            onMessage = { message -> coroutineScope.launch {
                // The latest action replaces any message still showing, rather than queueing behind it.
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showSnackbar(message)
            } },
        )
        // At the top: the device rows sit at the bottom, next to the bar, and must stay tappable.
        SnackbarHost(snackbarHostState, Modifier.align(Alignment.TopCenter))
    }
}

/** The device rows plus the state behind them (polling, connection refresh), shared by the
 * floating popup and the full page so the two can't drift apart. */
@Composable
private fun ClipboardDeviceList(
    modifier: Modifier,
    roundLastRowBottom: Boolean,
    onOpenSettings: (Device, pluginKey: String?) -> Unit,
    onMessage: (String) -> Unit,
    onOpenDevice: (Device) -> Unit,
    comfortable: Boolean = false,
    pullToRefresh: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    header: @Composable (isEmpty: Boolean) -> Unit = {},
    footer: @Composable () -> Unit = {},
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var devices by remember { mutableStateOf(visibleDevices()) }

    // Bumped alongside the reachability poll below and threaded into DeviceRow as a remember()
    // key, so the per-device toggle buttons also pick up state changed from outside this screen
    // (eg. the quick tile's master on/off cascading to a device's Clipboard plugin) instead of
    // only updating in response to their own onCheckedChange - otherwise a toggle flipped
    // elsewhere while this popup happens to be open shows stale until it's closed and reopened.
    var refreshTick by remember { mutableStateOf(0) }

    // Reported on-device: right after a cold app start (eg. just reinstalled/force-stopped), the
    // popup can open with devices missing or stuck unreachable, resolving only once the user
    // separately opens Weld's own UI and comes back. MainActivity.onStart() already calls this
    // same refresh unconditionally (confirmed in code - it isn't skipped by the tile's trampoline
    // redirect, since Android still runs onStart/onResume after an early finish() call in
    // onCreate()), so this is likely a timing race - discovery's UDP broadcast/reply round trip
    // competing with the overlay opening on a cold, not-yet-warmed-up process - rather than
    // discovery never starting at all. Calling it again here directly is a cheap, safe nudge
    // either way. The logging below is there so a future repro gives real evidence instead of
    // more guessing. In a LaunchedEffect so it runs once when the list appears - called straight
    // from the composable body it re-ran on every recomposition, ie. every 2s poll below.
    LaunchedEffect(Unit) { BackgroundService.ForceRefreshConnections(context.applicationContext) }

    fun reloadDevices() {
        devices = visibleDevices()
        refreshTick++
    }

    // Pull-to-refresh: re-run discovery, give replies a moment to arrive, then reload the list.
    var isRefreshing by remember { mutableStateOf(false) }
    val onRefresh: () -> Unit = {
        coroutineScope.launch {
            isRefreshing = true
            BackgroundService.ForceRefreshConnections(context.applicationContext)
            delay(1500)
            reloadDevices()
            isRefreshing = false
        }
    }

    // Reachability can change while this screen is open (a device goes on/offline); cheap enough
    // to just re-poll - same approach the Clipboard plugin's own settings screen already uses for
    // its Shizuku status row.
    LaunchedEffect(Unit) {
        while (true) {
            delay(2000)
            val all = KdeConnect.getInstance().devices.values
            devices = visibleDevices()
            Log.d(
                "KdeClipBridge",
                "ClipboardDevicesScreen poll: total=${all.size} reachable=${all.count { it.isReachable }} " +
                    "shown=${devices.size} (${devices.joinToString { "${it.name}:paired=${it.isPaired},reachable=${it.isReachable}" }})",
            )
            refreshTick++
        }
    }

    val list = @Composable { listModifier: Modifier ->
    LazyColumn(
        modifier = listModifier,
        contentPadding = contentPadding,
        // The full page stacks up from the bottom, next to the bar and the thumb: first device
        // lowest, then "Add devices by IP" and any warnings above. The popup reads top-down.
        reverseLayout = comfortable,
        // The full page has room to breathe; the popup stays compact.
        verticalArrangement = if (comfortable) {
            // An explicit spacing drops reverseLayout's own bottom alignment - name it again.
            Arrangement.spacedBy(12.dp, Alignment.Bottom)
        } else {
            Arrangement.spacedBy(8.dp)
        },
    ) {
        if (!comfortable) item(key = "header") { header(devices.isEmpty()) }
        itemsIndexed(devices, key = { _, it -> it.deviceId }) { index, device ->
            DeviceRow(
                device,
                refreshTick,
                roundBottomCorners = roundLastRowBottom && index == devices.lastIndex,
                onOpenSettings = onOpenSettings,
                onMessage = onMessage,
                onOpenDevice = onOpenDevice,
                comfortable = comfortable,
            )
        }
        item(key = "footer") { footer() }
        if (comfortable) item(key = "header") { header(devices.isEmpty()) }
    }
    }

    if (pullToRefresh) {
        // The top edge fades, so the refresh wheel (and rows scrolling up) appear gradually
        // instead of being cut by a hard line under the title.
        val pullState = rememberPullToRefreshState()
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            state = pullState,
            modifier = modifier.fadeTopEdge(16.dp),
            indicator = { RefreshIndicator(pullState, isRefreshing, Modifier.align(Alignment.TopCenter)) },
        ) {
            list(Modifier.fillMaxSize())
        }
    } else {
        list(modifier)
    }
}

/** Shown devices: connected first, then those waiting to pair, then known-but-unreachable ones;
 * by name within each group. */
private fun visibleDevices(): List<Device> =
    KdeConnect.getInstance().devices.values
        .filter { it.isReachable || it.isPaired }
        .sortedWith(
            compareBy<Device> {
                when {
                    it.isPaired && it.isReachable -> 0
                    it.isReachable -> 1
                    else -> 2
                }
            }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name },
        )

/** The pull-to-refresh wheel, growing and fading in where it stops instead of sliding down from
 * under the title: it follows the pull, then spins while refreshing, then fades back out. */
@Composable
private fun RefreshIndicator(state: PullToRefreshState, isRefreshing: Boolean, modifier: Modifier) {
    val fraction = { if (isRefreshing) 1f else state.distanceFraction.coerceIn(0f, 1f) }
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 3.dp,
        modifier = modifier
            .padding(top = 16.dp)
            .size(40.dp)
            .graphicsLayer {
                val f = fraction()
                alpha = f
                scaleX = 0.5f + 0.5f * f
                scaleY = 0.5f + 0.5f * f
            },
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (isRefreshing) {
                CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp)
            } else {
                CircularProgressIndicator(progress = fraction, modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
            }
        }
    }
}

/** Upstream's "Add devices by IP" screen, previously only in its device list's overflow menu -
 * here as the last entry of the list, in the same shape as the device rows. */
@Composable
private fun AddDevicesByIpRow() {
    val context = LocalContext.current
    Surface(
        onClick = { context.startActivity(Intent(context, CustomDevicesActivity::class.java)) },
        shape = MaterialTheme.shapes.medium,
        color = Color.Transparent,
        // Transparent has no matching content color, so name one - else the text stays dark in dark theme.
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(stringResource(R.string.custom_device_list), style = MaterialTheme.typography.titleSmall)
        }
    }
}

/** The floating-overlay version, hosted by ClipboardDevicesOverlayService - opt-in via the
 * Clipboard settings' "open as a floating popup" switch; the default is [ClipboardDevicesPageContent]. */
@Composable
fun ClipboardDevicesScreen(onClose: () -> Unit) {
    val context = LocalContext.current

    // Confirms what a toggle tap in the list below actually did ("Clipboard sharing turned off
    // for <device>") - there's no other feedback for that otherwise, since the toggle's own
    // visual state change is easy to miss in a list that can already be re-polling/animating.
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val showMessage: (String) -> Unit = { message ->
        coroutineScope.launch {
                // The latest action replaces any message still showing, rather than queueing behind it.
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showSnackbar(message)
            }
    }

    // Lets the card be dragged by its title bar - plain Compose offset, not a WindowManager move:
    // the overlay's own window already spans the full screen (it has to, for the scrim/dimming),
    // so repositioning the window itself wouldn't move anything visible. No bounds-clamping yet -
    // it can be dragged off-screen; reopening the popup resets it.
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }

    // This is now hosted directly by WindowManager (see ClipboardDevicesOverlayService), not an
    // Activity, so it's free to genuinely span the full screen: the scrim IS the "outside" region,
    // dismissing on tap via a plain Compose clickable - no OS window-flag/task juggling needed.
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClose,
            )
            .background(Color.Black.copy(alpha = 0.4f)),
    ) {
        Card(
            modifier = Modifier
                // Real status-bar inset first (this window now extends under the status bar/
                // gesture nav area - see FLAG_LAYOUT_NO_LIMITS in ClipboardDevicesOverlayService -
                // so a fixed dp guess here landed inconsistently close to the true top edge
                // depending on device/cutout), then the extra breathing room on top of that.
                .statusBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(top = 32.dp)
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
                // Absorbs taps anywhere on the card (not just on a button) so they don't fall
                // through to the scrim's onClose behind it.
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
            shape = MaterialTheme.shapes.extraLarge,
            elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
        ) {
            // Handle + title bar together are the draggable region - scoped to just this area
            // (not the whole card) so dragging doesn't compete with taps on the device rows below.
            Column(
                modifier = Modifier.pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        offsetX += dragAmount.x
                        offsetY += dragAmount.y
                    }
                },
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    // A small pill handle, same convention as a bottom sheet's drag handle -
                    // nothing else on this screen read as an obvious "grab here" affordance.
                    Box(
                        modifier = Modifier
                            .size(width = 32.dp, height = 4.dp)
                            .background(
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                                MaterialTheme.shapes.small,
                            ),
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 4.dp, top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        stringResource(R.string.clipboard_devices_title),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                    IconButton(onClick = onClose) {
                        Icon(Icons.Default.Close, contentDescription = null)
                    }
                }
            }

            ClipboardDeviceList(
                modifier = Modifier.heightIn(max = 420.dp).padding(horizontal = 12.dp, vertical = 8.dp),
                roundLastRowBottom = true,
                onOpenSettings = { device, pluginKey ->
                    // PluginSettingsActivity shares MainActivity's default taskAffinity, so
                    // FLAG_ACTIVITY_NEW_TASK alone isn't enough - Android's task-matching would
                    // just find and reuse MainActivity's existing task (if still around) instead
                    // of creating a separate one. MULTIPLE_TASK forces a genuinely new task.
                    val intent = PluginSettingsActivity.createIntent(context, device.deviceId, pluginKey).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
                    }
                    context.startActivity(intent)
                    // An overlay has no automatic tie-in to anything launched from it (it would
                    // just stay floating on top of the new window) - dismiss explicitly.
                    onClose()
                },
                onMessage = showMessage,
                onOpenDevice = { device ->
                    context.startActivity(
                        Intent(context, MainActivity::class.java)
                            .putExtra(MainActivity.EXTRA_DEVICE_ID, device.deviceId)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                    onClose()
                },
            )
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter).statusBarsPadding().padding(bottom = 16.dp),
        )
    }
}

/** What a row's power button shows, and what tapping it does. */
private enum class DeviceState { ACTIVE, PAUSED, UNPAIRED, UNREACHABLE }

@Composable
private fun DeviceRow(
    device: Device,
    refreshTick: Int,
    roundBottomCorners: Boolean,
    onOpenSettings: (Device, pluginKey: String?) -> Unit,
    onMessage: (String) -> Unit,
    onOpenDevice: (Device) -> Unit,
    comfortable: Boolean,
) {
    val context = LocalContext.current

    // The full page scales every part of a row together (buttons, icons, gaps, height), so
    // alignment and proportions stay exactly as in the compact popup - just easier to hit.
    val buttonSize = if (comfortable) 40.dp else 36.dp
    val iconSize = if (comfortable) 20.dp else 18.dp
    val buttonShape = MaterialTheme.shapes.small
    val buttonSpacing = if (comfortable) 12.dp else 10.dp
    val rowCornerRadius = 12.dp // matches MaterialTheme.shapes.medium's actual radius

    // Keyed on refreshTick too, so the parent's poll re-reads these from the actual device - state
    // changed elsewhere (eg. the quick tile cascading to a device's Clipboard plugin) shows here.
    var paused by remember(device.deviceId, refreshTick) { mutableStateOf(device.isAllPluginsPaused()) }
    var clipboardEnabled by remember(device.deviceId, refreshTick) {
        mutableStateOf(device.isPluginEnabled(CLIPBOARD_PLUGIN_KEY))
    }
    val state = when {
        device.isPaired && device.isReachable -> if (paused) DeviceState.PAUSED else DeviceState.ACTIVE
        device.isReachable -> DeviceState.UNPAIRED
        else -> DeviceState.UNREACHABLE
    }

    // The popup sits on a card with much rounder corners; its last row's bottom corners follow them.
    val rowShape = if (roundBottomCorners) {
        RoundedCornerShape(topStart = rowCornerRadius, topEnd = rowCornerRadius, bottomStart = 20.dp, bottomEnd = 20.dp)
    } else {
        MaterialTheme.shapes.medium
    }

    // The whole row opens the device's own page; the buttons on it handle their own taps first.
    Surface(
        onClick = { onOpenDevice(device) },
        shape = rowShape,
        tonalElevation = 3.dp,
        shadowElevation = 2.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = if (comfortable) 76.dp else 52.dp)
            .padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(buttonSpacing),
    ) {
        PowerButton(
            state = state,
            size = buttonSize,
            iconSize = iconSize,
            onClick = {
                when (state) {
                    DeviceState.ACTIVE, DeviceState.PAUSED -> {
                        val resume = state == DeviceState.PAUSED
                        if (resume) device.resumeAllPlugins() else device.pauseAllPlugins()
                        paused = !resume
                        clipboardEnabled = device.isPluginEnabled(CLIPBOARD_PLUGIN_KEY)
                        // Resuming can bring Clipboard back on for this device; re-arm a global
                        // watcher the quick tile may have left dormant.
                        if (clipboardEnabled) ClipboardListener.instance(context).reArmShizukuSyncIfNeeded()
                        onMessage(
                            context.getString(
                                if (resume) R.string.clipboard_devices_toast_all_on else R.string.clipboard_devices_toast_all_off,
                                device.name,
                            ),
                        )
                    }
                    DeviceState.UNPAIRED -> {
                        device.requestPairing()
                        onMessage(context.getString(R.string.weld_device_toast_pairing, device.name))
                    }
                    DeviceState.UNREACHABLE -> {
                        BackgroundService.ForceRefreshConnections(context.applicationContext)
                        onMessage(context.getString(R.string.weld_device_toast_searching, device.name))
                    }
                }
            },
        )

        Column(modifier = Modifier.weight(1f)) {
            Text(
                device.name,
                // Trims the font's built-in ascent/descent padding so the glyphs themselves sit at
                // the row's vertical center, matching the buttons next to it.
                style = MaterialTheme.typography.titleMedium.copy(
                    lineHeightStyle = LineHeightStyle(
                        alignment = LineHeightStyle.Alignment.Center,
                        trim = LineHeightStyle.Trim.Both,
                    ),
                ),
                color = if (state == DeviceState.ACTIVE) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            // The state in words too, not only as the button's color.
            if (comfortable) {
                Text(
                    stringResource(
                        when (state) {
                            DeviceState.ACTIVE -> R.string.weld_device_state_active
                            DeviceState.PAUSED -> R.string.weld_device_state_paused
                            DeviceState.UNPAIRED -> R.string.weld_device_state_unpaired
                            DeviceState.UNREACHABLE -> R.string.weld_device_state_unreachable
                        },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }

        // Clipboard and settings only mean something for a connected device. Each button sits in
        // its own fixed-size, centered Box so every Material3 variant lines up the same way.
        if (state == DeviceState.ACTIVE || state == DeviceState.PAUSED) {
            Box(modifier = Modifier.size(buttonSize), contentAlignment = Alignment.Center) {
                FilledIconToggleButton(
                    modifier = Modifier.size(buttonSize),
                    shape = buttonShape,
                    checked = clipboardEnabled,
                    onCheckedChange = {
                        clipboardEnabled = it
                        device.setPluginEnabled(CLIPBOARD_PLUGIN_KEY, it)
                        // Re-arm the global watcher if the quick tile had turned it off.
                        if (it) ClipboardListener.instance(context).reArmShizukuSyncIfNeeded()
                        onMessage(
                            context.getString(
                                if (it) R.string.clipboard_devices_toast_clipboard_on else R.string.clipboard_devices_toast_clipboard_off,
                                device.name,
                            ),
                        )
                    },
                ) {
                    Icon(
                        painterResource(R.drawable.ic_baseline_content_paste_24),
                        modifier = Modifier.size(iconSize),
                        contentDescription = stringResource(R.string.clipboard_devices_toggle_clipboard),
                    )
                }
            }
            Box(modifier = Modifier.size(buttonSize), contentAlignment = Alignment.Center) {
                var settingsMenuOpen by remember { mutableStateOf(false) }
                FilledIconButton(
                    modifier = Modifier.size(buttonSize),
                    shape = buttonShape,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(),
                    onClick = { settingsMenuOpen = true },
                ) {
                    Icon(
                        painterResource(R.drawable.ic_settings_24dp),
                        contentDescription = stringResource(R.string.settings),
                        modifier = Modifier.size(iconSize),
                    )
                }
                DropdownMenu(expanded = settingsMenuOpen, onDismissRequest = { settingsMenuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.clipboard_devices_menu_clipboard_settings)) },
                        onClick = {
                            settingsMenuOpen = false
                            onOpenSettings(device, CLIPBOARD_PLUGIN_KEY)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.clipboard_devices_menu_plugin_settings)) },
                        onClick = {
                            settingsMenuOpen = false
                            onOpenSettings(device, null)
                        },
                    )
                }
            }
        }
        if (comfortable) OpenChevron()
    }
    }
}

/** The row's leading button: its color is the device's state, its tap the obvious next step -
 * pause or resume all features when connected, pair when available, search again when not. */
@Composable
private fun PowerButton(state: DeviceState, size: Dp, iconSize: Dp, onClick: () -> Unit) {
    val (container, content) = when (state) {
        DeviceState.ACTIVE -> Color(0xFF43A047) to Color.White
        DeviceState.PAUSED -> Color(0xFFFFB300) to Color(0xFF3E2C00)
        DeviceState.UNPAIRED -> Color.Transparent to MaterialTheme.colorScheme.primary
        DeviceState.UNREACHABLE -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.outline
    }
    val description = stringResource(
        when (state) {
            DeviceState.ACTIVE -> R.string.weld_device_action_pause
            DeviceState.PAUSED -> R.string.weld_device_action_resume
            DeviceState.UNPAIRED -> R.string.weld_device_action_pair
            DeviceState.UNREACHABLE -> R.string.weld_device_action_search
        },
    )
    Box(modifier = Modifier.size(size), contentAlignment = Alignment.Center) {
        Surface(
            onClick = onClick,
            shape = CircleShape,
            color = container,
            contentColor = content,
            border = if (state == DeviceState.UNPAIRED) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
            modifier = Modifier.size(size),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_weld_power_24dp), contentDescription = description, modifier = Modifier.size(iconSize))
            }
        }
    }
}

/** Divider and arrow at the end of a row, Android Settings style: the row itself opens a page. */
@Composable
private fun OpenChevron() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        VerticalDivider(modifier = Modifier.height(28.dp), color = MaterialTheme.colorScheme.outlineVariant)
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp).size(24.dp),
        )
    }
}

/** Fades whatever is drawn in the top [height] of this element in from transparent. */
private fun Modifier.fadeTopEdge(height: Dp): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        drawRect(
            Brush.verticalGradient(listOf(Color.Transparent, Color.Black), startY = 0f, endY = height.toPx()),
            blendMode = BlendMode.DstIn,
        )
    }
