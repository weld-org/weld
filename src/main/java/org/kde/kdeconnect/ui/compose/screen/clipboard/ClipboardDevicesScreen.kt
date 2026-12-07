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
            onMessage = { message -> coroutineScope.launch { snackbarHostState.showSnackbar(message) } },
        )
        SnackbarHost(snackbarHostState, Modifier.align(Alignment.BottomCenter).padding(bottom = bottomInset))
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
    var devices by remember {
        mutableStateOf(KdeConnect.getInstance().devices.values.filter { it.isReachable || it.isPaired })
    }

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
        devices = KdeConnect.getInstance().devices.values.filter { it.isReachable || it.isPaired }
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
            devices = all.filter { it.isReachable || it.isPaired }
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
        // The full page has room to breathe; the popup stays compact.
        verticalArrangement = Arrangement.spacedBy(if (comfortable) 12.dp else 8.dp),
    ) {
        item(key = "header") { header(devices.isEmpty()) }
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
    }
    }

    if (pullToRefresh) {
        // The top edge fades, so the refresh wheel (and rows scrolling up) appear gradually
        // instead of being cut by a hard line under the title.
        PullToRefreshBox(isRefreshing = isRefreshing, onRefresh = onRefresh, modifier = modifier.fadeTopEdge(16.dp)) {
            list(Modifier.fillMaxSize())
        }
    } else {
        list(modifier)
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
        coroutineScope.launch { snackbarHostState.showSnackbar(message) }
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
    val connected = device.isPaired && device.isReachable

    // The full page scales every part of a row together (buttons, icons, gaps, dot, height), so
    // alignment and proportions stay exactly as in the compact popup - just easier to hit.
    val buttonSize = if (comfortable) 40.dp else 36.dp
    val iconSize = if (comfortable) 20.dp else 18.dp
    val buttonShape = MaterialTheme.shapes.small
    val buttonSpacing = if (comfortable) 12.dp else 10.dp
    val rowCornerRadius = 12.dp // matches MaterialTheme.shapes.medium's actual radius

    // The gear icon only lands in the same horizontal spot across every row - forming a clean
    // column down the list - if the *total* width of whatever follows the (weight(1f)) device
    // name is the same regardless of row type. A connected row's trailing width is
    // gear + gap + clipboard + gap + wrench; reserving that same total width for the "Connect"
    // affordance on a disconnected row (instead of letting it size to its own text) is what keeps
    // the gear column aligned - confirmed on-device that without this, a disconnected row's
    // narrower trailing content let its own weight(1f) name take extra space, nudging that row's
    // gear button left of every connected row's.
    val connectBoxWidth = buttonSize * 2 + buttonSpacing

    // The last row's bottom edge sits close to the outer Card's own bottom corners (just the
    // LazyColumn's 8dp vertical padding away) - at shapes.medium's 12dp radius there, right next
    // to the card's much more rounded shapes.extraLarge (28dp) corners, the mismatch reads as
    // unpleasant specifically at that shared corner. Every other row is far enough from the
    // card's edge that the same 12dp radius isn't bothered by the comparison. Only the last row's
    // bottom corners get the increased radius - its top corners, and every corner of every other
    // row, stay at the normal 12dp.
    val rowShape = if (roundBottomCorners) {
        RoundedCornerShape(topStart = rowCornerRadius, topEnd = rowCornerRadius, bottomStart = 20.dp, bottomEnd = 20.dp)
    } else {
        MaterialTheme.shapes.medium
    }

    // A visible "perimeter" per device, sitting between the outer card's large rounding and the
    // buttons' small rounding instead of jumping straight from one to the other - was previously
    // just a bare Row separated by a HorizontalDivider, which read as a flat, undifferentiated
    // list rather than distinct device entries. Went through two looks before this one: a tonal
    // fill (surfaceVariant) was indistinguishable from the outer card's own background in both
    // themes, and a flat 1dp outline (no fill) was visible but read as a bare, lifeless rectangle.
    // Elevation (tonal + shadow) is the same technique the outer Card already uses to separate
    // itself from the screen behind it - applying it again here, at a lower elevation, gives a
    // nested "card on a card" depth cue instead of a flat line.
    // The whole row opens the device's own page (same one the Devices tab opens); the buttons on
    // it handle their own taps first, so they keep doing just their own thing.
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
            .padding(start = 20.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(buttonSpacing),
    ) {
        // Fixed size and always present (just a different color), regardless of connection state -
        // the gear-column alignment fix earlier in this file depends on every row reserving the
        // same amount of space before the weight(1f) name; a dot that only sometimes existed would
        // reopen that same bug from the other side of the row.
        Box(
            modifier = Modifier
                .size(if (comfortable) 10.dp else 8.dp)
                .background(
                    color = if (connected) Color(0xFF4CAF50) else MaterialTheme.colorScheme.outlineVariant,
                    shape = CircleShape,
                ),
        )
        Text(
            device.name,
            // Trims the font's built-in ascent/descent padding so the glyphs themselves sit at
            // the row's vertical center, matching the icon buttons next to it - without this, the
            // text's layout box (which CenterVertically actually centers) is taller and offset
            // from its visible glyphs, so the name looked vertically misaligned from the buttons
            // despite the Row's own centering being correct (confirmed on-device, both themes).
            style = MaterialTheme.typography.titleMedium.copy(
                lineHeightStyle = LineHeightStyle(
                    alignment = LineHeightStyle.Alignment.Center,
                    trim = LineHeightStyle.Trim.Both,
                ),
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )

        // Every button in this row sits in its own fixed-size, center-aligned Box rather than
        // relying solely on the Row's CenterVertically + each button's own .size() modifier -
        // confirmed on-device that the settings button could still end up visibly offset from the
        // others despite both having identical size modifiers, most likely from a touch-target
        // minimum-size inset that isn't applied identically by every Material3 button variant
        // (FilledIconButton vs FilledIconToggleButton vs TextButton). This Box is an external,
        // consistent bounding box none of that internal variation can affect.
        Box(modifier = Modifier.size(buttonSize), contentAlignment = Alignment.Center) {
            // A small menu rather than a second button: both destinations stay one tap away
            // without crowding the row (a fourth button would break the gear-column alignment).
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

        if (!connected) {
            // A filled tonal button, not a plain borderless TextButton: every other button in
            // this row has a visible filled shape it "sits inside" - a borderless TextButton has
            // no such shape, so it looked unboxed next to them despite being sized correctly.
            // widthIn(min=), not a hard width(): guarantees the column-alignment reasoning above
            // while still letting a longer translation of "Connect" grow past it rather than clip.
            FilledTonalButton(
                onClick = { device.requestPairing() },
                modifier = Modifier.widthIn(min = connectBoxWidth).height(buttonSize),
                shape = buttonShape,
                contentPadding = PaddingValues(horizontal = 12.dp),
            ) {
                Text(
                    stringResource(R.string.clipboard_devices_action_connect),
                    style = LocalTextStyle.current.copy(
                        lineHeightStyle = LineHeightStyle(
                            alignment = LineHeightStyle.Alignment.Center,
                            trim = LineHeightStyle.Trim.Both,
                        ),
                    ),
                )
            }
            if (comfortable) OpenChevron()
            return@Row
        }

        // Keyed on refreshTick too, so the poll in the parent screen re-seeds these from the
        // actual device state - not just device.deviceId, which never changes and so would
        // otherwise only read this once for the row's whole lifetime.
        var clipboardEnabled by remember(device.deviceId, refreshTick) {
            mutableStateOf(device.isPluginEnabled(CLIPBOARD_PLUGIN_KEY))
        }
        // "All Weld features" is a pause/resume, not a blunt force-everything-on: resuming
        // restores exactly whichever plugins were enabled before pausing (see
        // Device.pauseAllPlugins/resumeAllPlugins), so it never grants something the user had
        // deliberately left off. "Enabled" here means "not currently paused."
        var allEnabled by remember(device.deviceId, refreshTick) { mutableStateOf(!device.isAllPluginsPaused()) }

        Box(modifier = Modifier.size(buttonSize), contentAlignment = Alignment.Center) {
            FilledIconToggleButton(
                modifier = Modifier.size(buttonSize),
                shape = buttonShape,
                checked = clipboardEnabled,
                onCheckedChange = {
                    clipboardEnabled = it
                    device.setPluginEnabled(CLIPBOARD_PLUGIN_KEY, it)
                    if (it) {
                        // Re-arm the global watcher if the quick tile had turned it off -
                        // otherwise the tile (and the actual phone -> PC auto-detection) stays
                        // dormant even though this device is now nominally "enabled" again.
                        ClipboardListener.instance(context).reArmShizukuSyncIfNeeded()
                    }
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
            FilledIconToggleButton(
                modifier = Modifier.size(buttonSize),
                shape = buttonShape,
                checked = allEnabled,
                onCheckedChange = { checked ->
                    allEnabled = checked
                    if (checked) {
                        device.resumeAllPlugins()
                    } else {
                        device.pauseAllPlugins()
                    }
                    clipboardEnabled = device.isPluginEnabled(CLIPBOARD_PLUGIN_KEY)
                    if (clipboardEnabled) {
                        // Same reasoning as the clipboard toggle above: resuming "all features"
                        // can bring Clipboard back on for this device too (if it was on before
                        // pausing), and that should likewise re-arm a dormant global watcher.
                        ClipboardListener.instance(context).reArmShizukuSyncIfNeeded()
                    }
                    onMessage(
                        context.getString(
                            if (checked) R.string.clipboard_devices_toast_all_on else R.string.clipboard_devices_toast_all_off,
                            device.name,
                        ),
                    )
                },
            ) {
                Icon(
                    Icons.Default.Build,
                    modifier = Modifier.size(iconSize),
                    contentDescription = stringResource(R.string.clipboard_devices_toggle_all),
                )
            }
        }
        if (comfortable) OpenChevron()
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
