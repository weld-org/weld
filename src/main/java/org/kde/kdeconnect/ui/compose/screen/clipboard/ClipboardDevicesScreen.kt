/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */

package org.kde.kdeconnect.ui.compose.screen.clipboard

import androidx.compose.animation.core.Spring
import org.kde.kdeconnect.ui.compose.components.weldShadow
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import org.kde.kdeconnect.plugins.clipboard.ShizukuSetupGuide
import org.kde.kdeconnect.plugins.clipboard.isShizukuSetupComplete
import android.content.Intent
import android.util.Log
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.DpOffset
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.material3.Surface
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.togetherWith
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.expandVertically
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.material3.AlertDialog
import androidx.compose.material.icons.outlined.Info
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.withStyle
import org.kde.kdeconnect.ui.WeldSettings
import org.kde.kdeconnect.plugins.clipboard.ShizukuSettingsFragment
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.material3.LocalContentColor
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.border
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.unit.Dp
import org.kde.kdeconnect.extensions.safeDrawingBottomPadding
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collectLatest
import org.kde.kdeconnect.BackgroundService
import org.kde.kdeconnect.Device
import org.kde.kdeconnect.KdeConnect
import org.kde.kdeconnect.PairingHandler
import org.kde.kdeconnect.WeldDeviceAddresses
import org.kde.kdeconnect.WeldReachability
import org.kde.kdeconnect.plugins.Plugin
import org.kde.kdeconnect.plugins.clipboard.ClipboardListener
import org.kde.kdeconnect.plugins.clipboard.ClipboardPlugin
import org.kde.kdeconnect.ui.MainActivity
import org.kde.kdeconnect.ui.PluginSettingsActivity
import org.kde.kdeconnect.ui.compose.screen.device.WeldPairing
import org.kde.kdeconnect_tp.R
import kotlin.math.roundToInt
import androidx.compose.ui.unit.IntSize
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.geometry.isSpecified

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
    // The device open beside the list (list-detail): its row is marked.
    selectedDeviceId: String? = null,
    optionsOpen: Boolean = false,
    onOpenOptions: () -> Unit = {},
    onCloseOptions: () -> Unit = {},
    onOptionsChanged: (DeviceListOptions) -> Unit = {},
    onAddByIp: () -> Unit = {},
    header: @Composable (isEmpty: Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    val snackbar = org.kde.kdeconnect.ui.compose.components.rememberWeldSnackbar()
    // Bottom inset includes the floating bottom bar (WeldBottomNav), so content can scroll under
    // it and still end clear of it.
    val bottomInset = safeDrawingBottomPadding().calculateBottomPadding()
    // Default: devices read top-down. Optional (Settings): they stack up from the bar, within
    // thumb reach. ("Add by IP" is the toolbar's IP+ button, see ClipboardDevicesFragment.)
    val fromBottom = remember { WeldSettings.isDevicesFromBottom(context) }
    // Bumped when the global sync switch changes, so device rows show its cascade immediately.
    var syncTick by remember { mutableIntStateOf(0) }
    // Sort, filter and pins (kept across launches).
    var options by remember { mutableStateOf(DeviceListOptions.load(context)) }
    // Settings' "Group devices into sections", also switched from the Sort and filter sheet.
    var sections by remember { mutableStateOf(WeldSettings.isDeviceSectionsShown(context)) }
    // The device list, wherever the page puts it (below the sync tile, or beside it).
    val listTools: @Composable () -> Unit = {
        DeviceListTools(customized = !options.isDefault, onOpenOptions = onOpenOptions, onAddByIp = onAddByIp)
    }
    val deviceList: @Composable (Modifier, Dp, Boolean) -> Unit = { listModifier, listTop, withTools ->
        ClipboardDeviceList(
            modifier = listModifier,
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = listTop,
                bottom = 16.dp + bottomInset,
            ),
            roundLastRowBottom = false,
            comfortable = true,
            pullToRefresh = true,
            fromBottom = fromBottom,
            externalRefreshKey = syncTick,
            options = options,
            sections = sections,
            spacious = remember { WeldSettings.isDeviceListSpacious(context) },
            onTogglePin = { device ->
                val pinning = device.deviceId !in options.pinned
                options = options.togglePin(device)
                DeviceListOptions.save(context, options)
                snackbar.show(
                    context.getString(if (pinning) R.string.weld_devices_toast_pinned else R.string.weld_devices_toast_unpinned, device.name),
                    // On the side away from the device rows, so they stay visible and tappable.
                    top = fromBottom,
                )
            },
            onOpenDevice = onOpenDevice,
            selectedDeviceId = selectedDeviceId,
            header = header,
            tools = if (withTools) listTools else null,
            // A feature's settings open on the device's own page, in the app with its bar (the
            // page picks them up as it shows); the plugin list still in its own screen.
            onOpenSettings = { device, pluginKey ->
                if (pluginKey != null) {
                    org.kde.kdeconnect.ui.WeldDeviceFragment.openFeatureSettingsWhenShown(device.deviceId, pluginKey)
                    onOpenDevice(device)
                } else {
                    context.startActivity(PluginSettingsActivity.createIntent(context, device.deviceId, pluginKey))
                }
            },
            onMessage = { message -> snackbar.show(message, top = fromBottom) },
        )
    }
    BoxWithConstraints(modifier.fillMaxSize()) {
        if (isTwoPane(constraints)) {
            // Wide (landscape, tablets): the sync tile in a column of its own, so the devices get
            // the page's whole height - sideways, the tile on top left little room for them.
            Row(Modifier.fillMaxSize()) {
                Column(
                    Modifier
                        .width(SIDE_PANE_WIDTH)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState())
                        // Top: level with the list's first card, which sits a little lower.
                        .padding(start = 16.dp, top = 20.dp, bottom = 16.dp + bottomInset),
                ) {
                    AutoClipboardSyncTile(onChanged = { syncTick++ })
                }
                deviceList(Modifier.weight(1f).fillMaxHeight(), 8.dp, true)
            }
        } else {
            val tucks = remember { WeldSettings.isSyncCardTuckedOnScroll(context) }
            val tuck = remember { SyncTileTuck() }
            Column(Modifier.fillMaxSize().then(if (tucks) Modifier.nestedScroll(tuck) else Modifier)) {
                AutoClipboardSyncTile(
                    onChanged = { syncTick++ },
                    modifier = Modifier
                        .then(if (tucks) Modifier.tuckable(tuck) else Modifier)
                        .padding(start = 16.dp, end = 16.dp, top = 8.dp),
                )
                deviceList(Modifier.weight(1f).fillMaxWidth(), 0.dp, true)
            }
        }
        if (optionsOpen) {
            DeviceListOptionsSheet(
                options = options,
                onChange = {
                    options = it
                    DeviceListOptions.save(context, it)
                    onOptionsChanged(it)
                },
                onDismiss = onCloseOptions,
                sections = sections,
                onSectionsChange = {
                    sections = it
                    WeldSettings.setDeviceSectionsShown(context, it)
                },
            )
        }
    }
}

/** The line opening the device list: [label] where a section heading would be, [tools] at its end. */
@Composable
private fun ListHeadLine(label: String?, tools: @Composable () -> Unit, spacious: Boolean) {
    Row(
        Modifier.fillMaxWidth().padding(top = if (spacious) 8.dp else 0.dp, bottom = if (spacious) 10.dp else 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) {
            androidx.compose.animation.Crossfade(label, animationSpec = tween(300), label = "listHead") { text ->
                if (text != null) {
                    Text(
                        text,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
        }
        tools()
    }
}

/**
 * The list's own buttons: Sort and filter (in the accent colour, with a dot, while the list
 * isn't in its default order and filter) and Add by IP - small round buttons on a soft tone, so
 * they read as buttons next to the cards; pressed, they sink a little, ripple and tick.
 */
@Composable
private fun DeviceListTools(customized: Boolean, onOpenOptions: () -> Unit, onAddByIp: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ListToolButton(stringResource(R.string.weld_devices_sort_filter), onOpenOptions, highlighted = customized) {
            Box {
                Icon(
                    painterResource(R.drawable.ic_weld_filter_24dp),
                    contentDescription = null,
                    tint = if (customized) colors.onPrimaryContainer else colors.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
                if (customized) {
                    Box(Modifier.align(Alignment.TopEnd).offset(x = 3.dp, y = (-2).dp).size(7.dp).background(colors.primary, CircleShape))
                }
            }
        }
        ListToolButton(stringResource(R.string.weld_add_by_ip), onAddByIp, wide = true) {
            Icon(
                painterResource(R.drawable.ic_weld_add_ip_24dp),
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(width = 28.dp, height = 20.dp),
            )
        }
    }
}

@Composable
private fun ListToolButton(
    description: String,
    onClick: () -> Unit,
    highlighted: Boolean = false,
    wide: Boolean = false,
    content: @Composable () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(50)
    androidx.compose.material3.Surface(
        shape = shape,
        color = if (highlighted) colors.primaryContainer else colors.surfaceContainerHigh,
        modifier = Modifier
            .pressScale(interaction, pressedScale = 0.9f)
            .weldShadow(shape, 1.dp)
            .clip(shape)
            .clickable(interactionSource = interaction, indication = androidx.compose.material3.ripple(), role = androidx.compose.ui.semantics.Role.Button) {
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                onClick()
            }
            .semantics { contentDescription = description },
    ) {
        Box(Modifier.size(width = if (wide) 52.dp else 40.dp, height = 36.dp), contentAlignment = Alignment.Center) { content() }
    }
}

/** The "Auto Clipboard Sync" quick settings tile, on the page: same state, same effect (turning it
 * off pauses clipboard sharing on every device), drawn like a tile - the whole thing is the
 * switch, filled with the accent colour while on - with its live status underneath. */
@Composable
private fun AutoClipboardSyncTile(onChanged: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val listener = remember { ClipboardListener.instance(context) }
    var status by remember { mutableStateOf(ShizukuSettingsFragment.statusTextAndColor(context)) }
    var on by remember { mutableStateOf(ClipboardListener.isShizukuSyncPreferenceEnabled(context)) }
    var compact by remember { mutableStateOf(WeldSettings.isSyncCardCompact(context)) }
    // Follows changes made from the tile while this page is open.
    LaunchedEffect(Unit) {
        while (true) {
            on = ClipboardListener.isShizukuSyncPreferenceEnabled(context)
            compact = WeldSettings.isSyncCardCompact(context)
            status = ShizukuSettingsFragment.statusTextAndColor(context)
            delay(1000)
        }
    }
    val colors = MaterialTheme.colorScheme
    // On: a soft tint of the accent rather than its full container colour, which read as too
    // loud in light mode; the badge carries the strong accent.
    val container by animateColorAsState(
        if (on) colors.primaryContainer.copy(alpha = 0.28f).compositeOver(colors.surfaceContainerHigh) else colors.surfaceContainerHigh,
        label = "tile",
    )
    val content = colors.onSurface
    val badge by animateColorAsState(if (on) colors.primary else colors.surfaceContainerHighest, label = "tileBadge")
    val badgeIcon by animateColorAsState(if (on) colors.onPrimary else colors.onSurfaceVariant, label = "tileBadgeIcon")
    var showGuide by remember { mutableStateOf(false) }
    // The status line is one line; when it doesn't fit, an info button shows it whole.
    var statusCut by remember { mutableStateOf(false) }
    var showStatus by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    val tileInteraction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    // A touch more lift than the rows below it, settling down while pressed.
    val tilePressed by tileInteraction.collectIsPressedAsState()
    val tileElevation by androidx.compose.animation.core.animateDpAsState(if (tilePressed) 1.dp else 4.dp, tween(if (tilePressed) 60 else 220), label = "tileElevation")
    val setSync = { enabled: Boolean ->
        haptics.performHapticFeedback(if (enabled) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
        listener.setShizukuSyncEnabled(enabled)
        on = enabled
        status = ShizukuSettingsFragment.statusTextAndColor(context)
        onChanged()
    }
    // Until Shizuku is set up, the tile leads to the setup guide instead of just going red:
    // turning on still turns on (so sync starts by itself once the steps are done), while
    // tapping it while on-but-stuck opens the guide, which has its own "turn off". A long
    // press opens the guide whatever the state.
    val toggle = {
        val enabled = !on
        val ready = isShizukuSetupComplete(context)
        when {
            enabled -> {
                setSync(true)
                if (!ready) showGuide = true
            }
            !ready -> {
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                showGuide = true
            }
            else -> setSync(false)
        }
    }
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = container,
        contentColor = content,
        modifier = modifier.fillMaxWidth().pressScale(tileInteraction, pressedScale = 0.97f).weldShadow(RoundedCornerShape(28.dp)) { tileElevation }
            .clip(RoundedCornerShape(28.dp))
            .combinedClickable(
                interactionSource = tileInteraction,
                indication = androidx.compose.material3.ripple(),
                role = androidx.compose.ui.semantics.Role.Switch,
                onClick = toggle,
                // The setup sheet at any time, not only while sync can't work yet.
                onLongClickLabel = stringResource(R.string.weld_shizuku_setup_title),
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    showGuide = true
                },
            )
            .semantics { toggleableState = androidx.compose.ui.state.ToggleableState(on) },
    ) {
      Box {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = if (compact) 48.dp else 64.dp)
                .padding(start = if (compact) 10.dp else 12.dp, end = if (statusCut) 8.dp else 20.dp, top = if (compact) 6.dp else 8.dp, bottom = if (compact) 6.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(if (compact) 32.dp else 40.dp).background(badge, CircleShape), contentAlignment = Alignment.Center) {
                Icon(
                    painterResource(R.drawable.ic_baseline_content_paste_24),
                    contentDescription = null,
                    tint = badgeIcon,
                    modifier = Modifier.size(if (compact) 18.dp else 20.dp),
                )
            }
            if (compact) {
                // Weld, compact: "Auto sync ● status" on a single line, the status cut when too
                // long (the info button then shows it whole).
                Row(Modifier.weight(1f).padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.weld_sync_card_short_title), style = MaterialTheme.typography.titleSmall, maxLines = 1)
                    // The same room on both sides of the dot, between the title and the status.
                    SyncStatusDot(status.second, Modifier.padding(horizontal = 7.dp))
                    SyncStatusText(status.first, onCut = { statusCut = it }, modifier = Modifier.weight(1f, fill = false))
                }
            } else Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(stringResource(R.string.clipboard_sync_tile_label), style = MaterialTheme.typography.titleSmall)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                    SyncStatusDot(status.second, Modifier.size(8.dp))
                    SyncStatusText(status.first, onCut = { statusCut = it }, modifier = Modifier.padding(start = 6.dp))
                }
            }
            // Its own tap target: tapping it shows the status, it doesn't switch sync.
            if (statusCut) {
                IconButton(onClick = { showStatus = true }, modifier = Modifier.padding(start = 4.dp).size(36.dp)) {
                    Icon(
                        Icons.Outlined.Info,
                        contentDescription = stringResource(R.string.weld_sync_status_more),
                        tint = LocalContentColor.current.copy(alpha = 0.8f),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
        // Weld: now and then, who made it (see WeldMakerHint).
        val monitor = listener.shizukuMonitorStatus()
        org.kde.kdeconnect.ui.WeldMakerHint.Hint(
            working = on && (monitor == ClipboardListener.ShizukuMonitorStatus.CONNECTED || monitor == ClipboardListener.ShizukuMonitorStatus.CONNECTED_FALLBACK),
            compact = compact,
            modifier = Modifier.align(Alignment.CenterEnd),
        )
      }
    }
    if (showStatus) {
        org.kde.kdeconnect.ui.compose.components.WeldInfoDialog(stringResource(R.string.clipboard_sync_tile_label), onDismiss = { showStatus = false }) {
            // The status with its coloured dot, as on the tile.
            Row {
                Box(Modifier.padding(top = 7.dp).size(8.dp).background(Color(status.second), CircleShape))
                Text(stringResource(status.first), modifier = Modifier.padding(start = 10.dp))
            }
        }
    }
    if (showGuide) {
        ShizukuSetupSheet(
            onDismiss = { showGuide = false },
            onTurnOff = {
                setSync(false)
                showGuide = false
            },
        )
    }
}

/** The sync status' coloured dot: blends to a new colour rather than switching. */
@Composable
private fun SyncStatusDot(color: Int, modifier: Modifier = Modifier) {
    val shown by animateColorAsState(Color(color), tween(400), label = "syncDot")
    Box(modifier.size(7.dp).background(shown, CircleShape))
}

/** The sync status in words. A new one (Off, Connecting..., Working) rises into place as the old
 * one drifts up and fades - a small move, a beat of the eye towards the change. */
@Composable
private fun SyncStatusText(textRes: Int, onCut: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    androidx.compose.animation.AnimatedContent(
        targetState = textRes,
        transitionSpec = {
            (androidx.compose.animation.slideInVertically(tween(320, easing = androidx.compose.animation.core.FastOutSlowInEasing)) { it / 2 } +
                fadeIn(tween(260, delayMillis = 60))) togetherWith
                (androidx.compose.animation.slideOutVertically(tween(220)) { -it / 2 } + fadeOut(tween(160))) using
                androidx.compose.animation.SizeTransform(clip = false) { _, _ -> tween(300) }
        },
        contentAlignment = Alignment.CenterStart,
        label = "syncStatus",
        modifier = modifier,
    ) { res ->
        Text(
            stringResource(res),
            style = MaterialTheme.typography.bodySmall,
            color = LocalContentColor.current.copy(alpha = 0.8f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (res == textRes) onCut(it.hasVisualOverflow) },
        )
    }
}

/** The Shizuku setup guide in a bottom sheet over the Devices page. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ShizukuSetupSheet(onDismiss: () -> Unit, onTurnOff: () -> Unit) {
    val context = LocalContext.current
    var complete by remember { mutableStateOf(isShizukuSetupComplete(context)) }
    LaunchedEffect(Unit) {
        while (true) {
            complete = isShizukuSetupComplete(context)
            delay(1000)
        }
    }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val animate = remember { WeldSettings.isAnimationsEnabled(context) }
    var closing by remember { mutableStateOf(false) }
    // Its buttons close it as a drag down or Back does: sliding away first (unless animations
    // are off), then gone. Dropped from the page at once, it just vanished.
    val close = { then: () -> Unit ->
        if (!closing) {
            closing = true
            if (animate) scope.launch { sheetState.hide() }.invokeOnCompletion { then() } else then()
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 16.dp)) {
            Text(stringResource(R.string.weld_shizuku_setup_title), style = MaterialTheme.typography.titleLarge)
            Text(
                stringResource(R.string.weld_shizuku_setup_intro),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp, bottom = 12.dp),
            )
            ShizukuSetupGuide()
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { close(onTurnOff) }) { Text(stringResource(R.string.weld_shizuku_turn_off)) }
                if (complete) {
                    Button(onClick = { close(onDismiss) }, modifier = Modifier.padding(start = 8.dp)) { Text(stringResource(R.string.weld_shizuku_done)) }
                }
            }
        }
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
    fromBottom: Boolean = false,
    externalRefreshKey: Int = 0,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    options: DeviceListOptions = DeviceListOptions(),
    // Section headings (Pinned, Connected, ...) when more than one section is there.
    sections: Boolean = false,
    // More room between sections and rows (Settings > Device list spacing).
    spacious: Boolean = false,
    selectedDeviceId: String? = null,
    // Long-press on a row pins it to the top / unpins it (the page; the popup has no pins).
    onTogglePin: ((Device) -> Unit)? = null,
    header: @Composable (isEmpty: Boolean) -> Unit = {},
    // The list's own buttons (the page's Sort and filter / Add by IP), at the end of a line that
    // opens the list: the top section's name (taking the place of its heading), or with
    // headings off, how many devices there are.
    tools: (@Composable () -> Unit)? = null,
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val currentOptions by rememberUpdatedState(options)
    fun visibleDevices(): List<Device> = currentOptions.apply(context, KdeConnect.getInstance().devices.values)
    var devices by remember { mutableStateOf(visibleDevices()) }
    // Whether anything at all is there before sort and filter (for the right empty text).
    val anyDevice = KdeConnect.getInstance().devices.values.any { it.isReachable || it.isPaired }
    // Devices already listed when the page opened just show; only ones that turn up later pop in.
    val shownDeviceIds = remember { devices.mapTo(mutableSetOf()) { it.deviceId } }
    // Forget ones that left, so a device coming back pops in again.
    LaunchedEffect(devices) { shownDeviceIds.retainAll(devices.map { it.deviceId }.toSet()) }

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

    LaunchedEffect(externalRefreshKey) { if (externalRefreshKey != 0) reloadDevices() }

    // A device connecting, leaving or (un)pairing reloads the list at once, rows included - with
    // only the poll below, the list could regroup under a new heading ("Connected") while the row
    // itself still said "Not reachable" until the next tick, up to 2s later.
    androidx.compose.runtime.DisposableEffect(Unit) {
        val key = "weldDevicesList@" + System.identityHashCode(this)
        // Changes come in bursts (just after launch: one device connects, another is found a
        // moment later); one reload once they settle, so the list regroups once rather than
        // twice in quick succession with headings and rows crossing over each other.
        var pending: kotlinx.coroutines.Job? = null
        KdeConnect.getInstance().addDeviceListChangedCallback(key) {
            coroutineScope.launch(kotlinx.coroutines.Dispatchers.Main) {
                pending?.cancel()
                pending = launch {
                    delay(250)
                    reloadDevices()
                }
            }
        }
        onDispose { KdeConnect.getInstance().removeDeviceListChangedCallback(key) }
    }
    LaunchedEffect(options) { devices = visibleDevices() }

    // Pull-to-refresh: re-run discovery, give replies a moment to arrive, then reload the list.
    var isRefreshing by remember { mutableStateOf(false) }
    // Bumped once a pull-to-refresh is done: the cards flip over, one after the other, so the
    // list visibly reloaded even when nothing in it changed.
    var reloadPulse by remember { mutableStateOf(0) }
    val onRefresh: () -> Unit = {
        coroutineScope.launch {
            isRefreshing = true
            BackgroundService.ForceRefreshConnections(context.applicationContext)
            delay(1500)
            reloadDevices()
            isRefreshing = false
            reloadPulse++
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
        // Optionally stacked up from the bottom, next to the bar and the thumb: first device
        // lowest, any warnings above the last one.
        reverseLayout = fromBottom,
        // The full page has room to breathe; the popup stays compact.
        // (An explicit spacing drops reverseLayout's own bottom alignment - so name it again.)
        verticalArrangement = Arrangement.spacedBy(
            if (comfortable && spacious) 16.dp else if (comfortable) 12.dp else 8.dp,
            if (fromBottom) Alignment.Bottom else Alignment.Top,
        ),
    ) {
        // One item with the warnings and hints under it: two would each get the list's spacing,
        // even with nothing in the second.
        // The line opening the list sits with the top device, where its section's heading would
        // be - a list item of its own would get the list's spacing under it, too much for a heading.
        val topDevice = if (fromBottom) devices.lastOrNull() else devices.firstOrNull()
        // Worked out where it's shown (the top device's row, refreshed with it), not here once:
        // the top device's section changes as it connects.
        fun headLabel(): String? = when {
            tools == null || topDevice == null -> null
            // A lone "Others" (sorted by name, nothing pinned) says nothing: the count then.
            sections && (options.sort == DeviceSort.STATUS || devices.map { options.sectionOf(it) }.distinct().size > 1) ->
                context.getString(options.sectionOf(topDevice))
            else -> context.resources.getQuantityString(R.plurals.weld_devices_count, devices.size, devices.size)
        }
        val top: @Composable () -> Unit = {
            Column {
                // No device for it to sit with: on its own, buttons only.
                if (tools != null && devices.isEmpty()) ListHeadLine(null, tools, spacious)
                header(!anyDevice)
            }
        }
        if (!fromBottom) item(key = "header") { top() }
        if (devices.isEmpty() && anyDevice) item(key = "nomatch") {
            Text(
                stringResource(R.string.weld_devices_no_match),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(24.dp).animateItem(),
            )
        }
        val showSections = sections && devices.map { options.sectionOf(it) }.distinct().size > 1
        itemsIndexed(devices, key = { _, it -> it.deviceId }) { index, device ->
            // A section's heading sits above its top device: the section's first one, or in the
            // stacked-from-the-bottom layout (drawn upwards) its last one.
            val section = options.sectionOf(device)
            val topOfSection = if (fromBottom) {
                index == devices.lastIndex || options.sectionOf(devices[index + 1]) != section
            } else {
                index == 0 || options.sectionOf(devices[index - 1]) != section
            }
            // New devices pop in: they grow from slightly smaller with a soft overshoot while
            // fading in; the others make room by sliding. Going away, they fade out.
            val isNew = remember(device.deviceId) { shownDeviceIds.add(device.deviceId) }
            val appear = remember(device.deviceId) { Animatable(if (isNew) 0f else 1f) }
            LaunchedEffect(device.deviceId) {
                // A beat late, so whatever sits below (eg. the hint) has started making room.
                if (appear.value < 1f) delay(120)
                if (appear.value < 1f) appear.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow))
            }
            // After a pull-to-refresh: each card in turn, down the list, flips over once around
            // its middle - turning edge-on, then the fresh side coming round (see reloadPulse).
            // Speeding into the turn and easing out of it, so it reads as one flip, not two moves.
            // At the chosen animation speed; not at all with animations off.
            // 0 → 0.5: from flat to edge-on; 0.5 → 1: from edge-on (the other way) back to flat.
            val flip = remember(device.deviceId) { Animatable(1f) }
            LaunchedEffect(reloadPulse) {
                if (reloadPulse == 0 || !WeldSettings.isAnimationsEnabled(context)) return@LaunchedEffect
                val k = WeldSettings.animationScale(context)
                delay((45L * index * k).toLong())
                flip.snapTo(0f)
                flip.animateTo(0.5f, tween((150 * k).toInt(), easing = androidx.compose.animation.core.FastOutLinearInEasing))
                flip.animateTo(1f, tween((320 * k).toInt(), easing = androidx.compose.animation.core.LinearOutSlowInEasing))
            }
            Column(
                Modifier.animateItem(
                    fadeInSpec = null,
                    placementSpec = spring(stiffness = Spring.StiffnessMediumLow, visibilityThreshold = IntOffset.VisibilityThreshold),
                    fadeOutSpec = tween(200),
                ),
            ) {
                // Comes and goes by unfolding (the row glides down to make room, eg. when a device
                // connects just after launch and the list splits into sections) rather than
                // pushing the row in one jump; a changed heading crossfades.
                // Fades in with its row when both turn up together (a new section's first device).
                if (tools != null && device == topDevice) ListHeadLine(headLabel(), tools, spacious)
                AnimatedVisibility(
                    modifier = Modifier.graphicsLayer { alpha = appear.value.coerceIn(0f, 1f) },
                    // The top section's name is the head line's, when there is one.
                    visible = showSections && topOfSection && !(tools != null && index == (if (fromBottom) devices.lastIndex else 0)),
                    enter = expandVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(tween(300, delayMillis = 80)),
                    exit = shrinkVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeOut(tween(150)),
                ) {
                    androidx.compose.animation.Crossfade(section, animationSpec = tween(300), label = "sectionHeading") { SectionHeading(it, spacious) }
                }
                Box(
                    Modifier.fadeLayerWithRoom(12.dp) {
                        val p = appear.value
                        val f = flip.value
                        // Away from the eye on the way in, towards it on the way out; a little
                        // dimmer while edge-on.
                        val turn = if (f < 0.5f) f * 180f else (f - 1f) * 180f
                        rotationX = turn
                        cameraDistance = 16f * density
                        alpha = p.coerceIn(0f, 1f) * (1f - 0.35f * kotlin.math.abs(turn) / 90f)
                        scaleX = 0.85f + 0.15f * p
                        scaleY = 0.85f + 0.15f * p
                    },
                ) {
                    DeviceRow(
                        device,
                        refreshTick,
                        roundBottomCorners = roundLastRowBottom && index == devices.lastIndex,
                        onOpenSettings = onOpenSettings,
                        onMessage = onMessage,
                        onOpenDevice = onOpenDevice,
                        comfortable = comfortable,
                        pinned = device.deviceId in options.pinned,
                        onTogglePin = onTogglePin?.let { { it(device) } },
                        selected = device.deviceId == selectedDeviceId,
                    )
                }
            }
        }
        // The full page says, once there are devices, where others will show up (the empty page
        // already says so in its header). Past the last device: below the list, or above it when
        // the list stacks up from the bar.
        // Not while filtering: it's about what the list will show, not what's left after a filter.
        if (comfortable && devices.isNotEmpty() && options.hidden.isEmpty()) item(key = "hint") {
            Box(
                Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 4.dp)
                    .animateItem(placementSpec = spring(stiffness = Spring.StiffnessMedium, visibilityThreshold = IntOffset.VisibilityThreshold)),
                contentAlignment = Alignment.Center,
            ) {
                org.kde.kdeconnect.ui.compose.components.DiscoveryHint()
            }
        }
        if (fromBottom) item(key = "header") { top() }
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
            // Faded where the list meets the elements above and (top-down layout) below it.
            modifier = modifier.fadeEdges(top = 16.dp, bottom = if (fromBottom) 0.dp else 16.dp),
            indicator = { RefreshIndicator(pullState, isRefreshing, Modifier.align(Alignment.TopCenter)) },
        ) {
            list(Modifier.fillMaxSize())
        }
    } else {
        list(modifier)
    }
}

/**
 * A [graphicsLayer] with [room] to spare around the element. Fading something draws it into a
 * buffer the size of its layer first, and a shadow falls outside that, so it was cut off square
 * (the refresh wheel, rows popping in). Here the layer is larger by [room] each way, and the
 * element still takes only its own size in the layout.
 */
private fun Modifier.fadeLayerWithRoom(room: androidx.compose.ui.unit.Dp, block: androidx.compose.ui.graphics.GraphicsLayerScope.() -> Unit): Modifier =
    this
        .layout { measurable, constraints ->
            val r = room.roundToPx()
            val placeable = measurable.measure(constraints.offset(2 * r, 2 * r))
            layout(placeable.width - 2 * r, placeable.height - 2 * r) { placeable.place(-r, -r) }
        }
        .graphicsLayer(block)
        .padding(room)

/**
 * Pressing visibly gives: the element dips to [pressedScale] and springs back with a little
 * bounce. A quick tap still dips all the way first (in a scrolling list, press and release can
 * arrive together), so every tap is felt.
 */
@Composable
internal fun Modifier.pressScale(interactionSource: androidx.compose.foundation.interaction.InteractionSource, pressedScale: Float = 0.9f): Modifier {
    val scale = remember { Animatable(1f) }
    LaunchedEffect(interactionSource) {
        interactionSource.interactions.collectLatest { interaction ->
            when (interaction) {
                is androidx.compose.foundation.interaction.PressInteraction.Press ->
                    scale.animateTo(pressedScale, spring(stiffness = Spring.StiffnessHigh))
                is androidx.compose.foundation.interaction.PressInteraction.Release,
                is androidx.compose.foundation.interaction.PressInteraction.Cancel -> {
                    if (scale.value > pressedScale + 0.01f) scale.animateTo(pressedScale, tween(70))
                    scale.animateTo(1f, spring(dampingRatio = 0.4f, stiffness = Spring.StiffnessMedium))
                }
            }
        }
    }
    return graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}

/** A small group heading in the list ("Connected", "Available to pair", "Not connected"). */
@Composable
private fun SectionHeading(title: Int, spacious: Boolean = false) {
    Text(
        stringResource(title),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        // Spacious: a section stands further apart from the one above it.
        modifier = Modifier.padding(start = 8.dp, top = if (spacious) 20.dp else 4.dp, bottom = if (spacious) 10.dp else 8.dp),
    )
}

/**
 * The Auto sync card above the list, tucking away as the devices scroll down - taking the
 * finger's movement itself until it's gone, so the rows never slide under it - and coming back as
 * soon as they scroll up (before a pull-to-refresh starts). Let go halfway, it settles the nearer
 * way.
 */
private class SyncTileTuck : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
    /** The card's full height (padding included), and how much of it is tucked away. */
    var height by androidx.compose.runtime.mutableFloatStateOf(0f)
    var hidden by androidx.compose.runtime.mutableFloatStateOf(0f)

    override fun onPreScroll(available: androidx.compose.ui.geometry.Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): androidx.compose.ui.geometry.Offset {
        val before = hidden
        hidden = (hidden - available.y).coerceIn(0f, height)
        return androidx.compose.ui.geometry.Offset(0f, before - hidden)
    }

    override suspend fun onPostFling(consumed: androidx.compose.ui.unit.Velocity, available: androidx.compose.ui.unit.Velocity): androidx.compose.ui.unit.Velocity {
        if (hidden > 0f && hidden < height) {
            val target = if (hidden > height / 2f) height else 0f
            androidx.compose.animation.core.animate(hidden, target, animationSpec = tween(200, easing = androidx.compose.animation.core.FastOutSlowInEasing)) { v, _ -> hidden = v }
        }
        return androidx.compose.ui.unit.Velocity.Zero
    }
}

/** Lays the card out [SyncTileTuck.hidden] shorter, the card itself rising a little, shrinking a
 * touch and fading as it goes - in a layer with room around the card, so its shadow fades with it
 * instead of being cut along the card's edge. Its top fades too, from the page's top edge down,
 * deeper the further it's tucked: rising, the card melts into the top of the page instead of
 * sliding under a hard line there (the edge of the page's area, which clips it). */
private fun Modifier.tuckable(tuck: SyncTileTuck): Modifier = this
    .layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        tuck.height = placeable.height.toFloat()
        val hidden = tuck.hidden.coerceAtMost(tuck.height)
        layout(placeable.width, (placeable.height - hidden).roundToInt().coerceAtLeast(0)) { placeable.place(0, 0) }
    }
    // The fade stays put on the page while the card moves through it - so it's a layer of its own,
    // outside the one that moves, with the same room around.
    .layout { measurable, constraints ->
        val r = TUCK_ROOM.roundToPx()
        val placeable = measurable.measure(constraints.offset(2 * r, 2 * r))
        layout(placeable.width - 2 * r, placeable.height - 2 * r) { placeable.place(-r, -r) }
    }
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val p = if (tuck.height > 0f) tuck.hidden.coerceAtMost(tuck.height) / tuck.height else 0f
        if (p > 0f) {
            // From the page's top edge (the layer's room above it is off the page anyway).
            val top = TUCK_ROOM.toPx()
            val len = TUCK_TOP_FADE.toPx() * (p * 2.5f).coerceAtMost(1f)
            drawRect(
                Brush.verticalGradient(listOf(Color.Transparent, Color.Black), startY = top, endY = top + len),
                blendMode = BlendMode.DstIn,
            )
        }
    }
    .padding(TUCK_ROOM)
    .fadeLayerWithRoom(TUCK_ROOM) {
        val hidden = tuck.hidden.coerceAtMost(tuck.height)
        val p = if (tuck.height > 0f) hidden / tuck.height else 0f
        translationY = -hidden * 0.5f
        alpha = 1f - p
        scaleX = 1f - 0.04f * p
        scaleY = 1f - 0.04f * p
        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0f)
    }

/** Room around the Auto sync card for its shadow, in the layers that fade it as it tucks away. */
private val TUCK_ROOM = 16.dp

/** How deep the Auto sync card's top fades once it's tucking away. */
private val TUCK_TOP_FADE = 28.dp

/** The pull-to-refresh wheel, growing and fading in where it stops instead of sliding down from
 * under the title: it follows the pull, then spins while refreshing, then fades back out. */
@Composable
private fun RefreshIndicator(state: PullToRefreshState, isRefreshing: Boolean, modifier: Modifier) {
    val fraction = { if (isRefreshing) 1f else state.distanceFraction.coerceIn(0f, 1f) }
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier
            .padding(top = 16.dp)
            .fadeLayerWithRoom(12.dp) {
                val f = fraction()
                alpha = f
                scaleX = 0.5f + 0.5f * f
                scaleY = 0.5f + 0.5f * f
            }
            .size(40.dp)
            .weldShadow(CircleShape, 3.dp),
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

/** The floating-overlay version, hosted by ClipboardDevicesOverlayService - opt-in via the
 * Clipboard settings' "open as a floating popup" switch; the default is [ClipboardDevicesPageContent]. */
@Composable
fun ClipboardDevicesScreen(onClose: () -> Unit) {
    val context = LocalContext.current

    // Confirms what a toggle tap in the list below actually did ("Clipboard sharing turned off
    // for <device>") - there's no other feedback for that otherwise, since the toggle's own
    // visual state change is easy to miss in a list that can already be re-polling/animating.
    val snackbar = org.kde.kdeconnect.ui.compose.components.rememberLocalWeldSnackbar()
    val showMessage: (String) -> Unit = { message -> snackbar.show(message) }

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

        org.kde.kdeconnect.ui.compose.components.WeldSnackbarHost(
            snackbar,
            modifier = Modifier.align(Alignment.BottomCenter).statusBarsPadding().padding(bottom = 16.dp),
        )
    }
}

/** What a row's power button shows, and what tapping it does. */
/** How long a row takes to show a new state (colours, text, icon). */
private const val STATE_CHANGE_MS = 450
// How long an unreachable device's button shows the "?" after searching again found nothing.

internal enum class DeviceState { ACTIVE, PAUSED, UNPAIRED, PAIRING, PAIR_REQUEST, UNREACHABLE }

@Composable
private fun DeviceRow(
    device: Device,
    refreshTick: Int,
    roundBottomCorners: Boolean,
    onOpenSettings: (Device, pluginKey: String?) -> Unit,
    onMessage: (String) -> Unit,
    onOpenDevice: (Device) -> Unit,
    comfortable: Boolean,
    pinned: Boolean = false,
    onTogglePin: (() -> Unit)? = null,
    selected: Boolean = false,
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    // Long-press menu: pin to the top / unpin.
    var rowMenuOpen by remember { mutableStateOf(false) }

    // The full page scales every part of a row together (buttons, icons, gaps, height), so
    // alignment and proportions stay exactly as in the compact popup - just easier to hit.
    val buttonSize = if (comfortable) 40.dp else 36.dp
    val iconSize = if (comfortable) 20.dp else 18.dp
    val buttonShape = MaterialTheme.shapes.small
    // A long press on the clipboard button: straight to this device's clipboard settings.
    val openClipboardSettings = {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        onOpenSettings(device, CLIPBOARD_PLUGIN_KEY)
    }
    val buttonSpacing = if (comfortable) 12.dp else 10.dp
    val rowCornerRadius = 12.dp // matches MaterialTheme.shapes.medium's actual radius

    // Keyed on refreshTick too, so the parent's poll re-reads these from the actual device - state
    // changed elsewhere (eg. the quick tile cascading to a device's Clipboard plugin) shows here.
    var paused by remember(device.deviceId, refreshTick) { mutableStateOf(device.isAllPluginsPaused()) }
    var clipboardEnabled by remember(device.deviceId, refreshTick) {
        mutableStateOf(device.isPluginEnabled(CLIPBOARD_PLUGIN_KEY))
    }
    // Bumped when a pairing request from this row is sent or ends, so the row shows it at once
    // rather than at the next poll.
    var pairTick by remember { mutableIntStateOf(0) }
    @Suppress("UNUSED_EXPRESSION") pairTick
    val state = when {
        device.isPaired && device.isReachable -> if (paused) DeviceState.PAUSED else DeviceState.ACTIVE
        device.isReachable -> when (device.pairStatus) {
            PairingHandler.PairState.Requested -> DeviceState.PAIRING
            PairingHandler.PairState.RequestedByPeer -> DeviceState.PAIR_REQUEST
            else -> DeviceState.UNPAIRED
        }
        else -> DeviceState.UNREACHABLE
    }

    // The popup sits on a card with much rounder corners; its last row's bottom corners follow them.
    val rowShape = if (roundBottomCorners) {
        RoundedCornerShape(topStart = rowCornerRadius, topEnd = rowCornerRadius, bottomStart = 20.dp, bottomEnd = 20.dp)
    } else {
        MaterialTheme.shapes.medium
    }

    // The whole row opens the device's own page (a long-press: pin/unpin); the buttons on it
    // handle their own taps first.
    val pinLabel = stringResource(if (pinned) R.string.weld_devices_unpin else R.string.weld_devices_pin)
    // The long-press menu also copies the device's address (or where it was last seen), whether
    // or not the row shows it.
    val menuAddress = remember(device.deviceId, refreshTick) {
        WeldDeviceAddresses.shown(context, device)
    }
    val hasMenu = onTogglePin != null || menuAddress != null || device.isPaired
    // Where the finger went down on the row: the long-press menu opens there.
    var pressAt by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Unspecified) }
    var rowSize by remember { mutableStateOf(IntSize.Zero) }
    var confirmUnpair by remember { mutableStateOf(false) }
    var showEncryption by remember { mutableStateOf(false) }
    Box(Modifier.onSizeChanged { rowSize = it }) {
    // The device open beside the list: tinted, with an accent edge - blending in as it's chosen
    // and out as another is, at the animation speed in Settings. Pressed, the card dips a touch.
    val selectMs = (STATE_CHANGE_MS * 0.6f * WeldSettings.animationScale(context)).toInt()
    val rowColor by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
        tween(selectMs),
        label = "rowSelected",
    )
    val edge by androidx.compose.animation.core.animateFloatAsState(if (selected) 1f else 0f, tween(selectMs), label = "rowEdge")
    val rowTone by androidx.compose.animation.core.animateDpAsState(if (selected) 0.dp else 4.dp, tween(selectMs), label = "rowTone")
    val rowInteraction = remember { MutableInteractionSource() }
    Surface(
        shape = rowShape,
        color = rowColor,
        // A touch more raised than the page's other cards: the devices are what the page is about.
        tonalElevation = rowTone,
        border = if (edge > 0f) androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.primary.copy(alpha = edge)) else null,
        modifier = Modifier.fillMaxWidth().pressScale(rowInteraction, pressedScale = 0.98f).weldShadow(rowShape, 5.dp),
    ) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(Unit) {
                awaitEachGesture {
                    pressAt = awaitFirstDown(requireUnconsumed = false).position
                }
            }
            .combinedClickable(
                interactionSource = rowInteraction,
                indication = androidx.compose.material3.ripple(),
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.VirtualKey)
                    onOpenDevice(device)
                },
                onLongClickLabel = if (onTogglePin != null) pinLabel else if (hasMenu) stringResource(R.string.weld_device_copy_address) else null,
                onLongClick = if (hasMenu) {
                    {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        rowMenuOpen = true
                    }
                } else {
                    null
                },
            )
            .heightIn(min = if (comfortable) 76.dp else 52.dp)
            .padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(buttonSpacing),
    ) {
        // Badge (Settings): the kind of device on the power button's corner.
        WithTypeBadge(device.deviceType, comfortable) {
        PowerButton(
            state = state,
            size = buttonSize,
            iconSize = iconSize,
            // Shared with the device's own page (WeldReachability), so both show the same search.
            busy = WeldReachability.isSearching(device.deviceId),
            failed = WeldPairing.recentlyFailed(device.deviceId),
            cancelled = WeldPairing.recentlyCancelled(device.deviceId),
            notFound = WeldReachability.recentlyNotFound(device.deviceId),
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
                        // Report how the request ends - accepted, rejected or timed out (upstream's
                        // pairing handler gives up after 30s) - instead of leaving the user guessing.
                        WeldPairing.request(context, device, haptics) { message ->
                            pairTick++
                            onMessage(message)
                        }
                        pairTick++
                    }
                    // Tapped again while waiting: the request is withdrawn.
                    DeviceState.PAIRING -> {
                        WeldPairing.cancel(context, device, haptics) { message ->
                            pairTick++
                            onMessage(message)
                        }
                        pairTick++
                    }
                    // The key to compare, and the accept/reject buttons, are on the device's page.
                    DeviceState.PAIR_REQUEST -> onOpenDevice(device)
                    // Search the network and check its (last known) address; say what was found.
                    DeviceState.UNREACHABLE -> WeldReachability.search(context, device) { message ->
                        pairTick++
                        onMessage(message)
                    }
                }
            },
        )
        }

        // Its width is the row's leftover space, whatever it holds - measured once laid out, to
        // tell whether the state and the address fit on one line (see addressBelow).
        var textWidth by remember { androidx.compose.runtime.mutableIntStateOf(0) }
        Column(modifier = Modifier.weight(1f).onSizeChanged { textWidth = it.width }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
            // What kind of device it is (phone, laptop, ...): a small glyph by its name, taking no
            // line or button of its own - after it by default, so the row's text all starts at one
            // edge; before it, or none, in Settings.
            val typeIcon = remember { WeldSettings.deviceTypeIcon(context) }
            val typeGlyph = @Composable { m: Modifier ->
                Icon(
                    painterResource(device.deviceType.toDrawableId()),
                    contentDescription = device.deviceType.toString(),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                    modifier = m.size(if (comfortable) 16.dp else 14.dp),
                )
            }
            if (typeIcon == WeldSettings.TypeIcon.BEFORE_NAME) typeGlyph(Modifier.padding(end = 6.dp))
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
                color = animateColorAsState(
                    if (state == DeviceState.ACTIVE) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    tween(STATE_CHANGE_MS),
                    label = "nameColor",
                ).value,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (typeIcon == WeldSettings.TypeIcon.AFTER_NAME) typeGlyph(Modifier.padding(start = 8.dp))
            if (pinned) PinMark(Modifier.padding(start = 6.dp))
            }
            // The state in words too, not only as the button's color.
            if (comfortable) {
                val stateText = stringResource(
                    when (state) {
                        DeviceState.ACTIVE -> R.string.weld_device_state_active
                        DeviceState.PAUSED -> R.string.weld_device_state_paused
                        DeviceState.UNPAIRED -> R.string.weld_device_state_unpaired
                        DeviceState.PAIRING -> R.string.weld_pairing_waiting
                        DeviceState.PAIR_REQUEST -> R.string.weld_device_state_pair_request
                        DeviceState.UNREACHABLE -> R.string.weld_device_state_unreachable
                    },
                )
                // Settings: no address (default), the address after the state, or on a line of its own.
                val showAddress = remember { WeldSettings.isAddressShown(context) }
                val ownLine = remember { showAddress && WeldSettings.isAddressOnOwnLine(context) }
                val address = remember(device.deviceId, refreshTick) {
                    // Away: where it was last seen (paired devices are remembered).
                    if (showAddress) WeldDeviceAddresses.shown(context, device) else null
                }
                // The address after the state, unless the two don't fit on one line (eg. "Waiting
                // for the other device…"): then it steps down to a small line of its own for as
                // long as that lasts, and back up beside the state after - instead of being cut off.
                // The row has room for that line either way (see ownLine), so nothing else moves.
                val lineStyle = MaterialTheme.typography.bodySmall
                val measurer = androidx.compose.ui.text.rememberTextMeasurer()
                val addressBelow = remember(stateText, address, ownLine, textWidth) {
                    address != null && !ownLine && textWidth > 0 &&
                        measurer.measure(
                            "$stateText · $address",
                            lineStyle,
                            maxLines = 1,
                            constraints = androidx.compose.ui.unit.Constraints(maxWidth = textWidth),
                        ).hasVisualOverflow
                }
                // A new state crossfades in (eg. "Not reachable" turning into "Connected").
                androidx.compose.animation.Crossfade(
                    (if (!ownLine && !addressBelow && address != null) "$stateText · $address" else stateText) to (state == DeviceState.PAIR_REQUEST),
                    animationSpec = tween(STATE_CHANGE_MS),
                    label = "stateLine",
                ) { (line, request) ->
                    Text(
                        line,
                        style = MaterialTheme.typography.bodySmall,
                        // A request waiting on this phone's answer stands out.
                        color = if (request) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 3.dp),
                    )
                }
                // The address on a smaller, dimmer line of its own. Always there (blank when
                // unknown) so every row keeps the same height - which it fits within anyway.
                if (ownLine) Text(
                    address ?: "",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    maxLines = 1,
                    minLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                // Stepped down for the moment (see addressBelow): the line unfolds as the address
                // drops into it, and folds away as it goes back up.
                if (!ownLine && showAddress) {
                    val shownAddress = remember { mutableStateOf(address) }
                    if (address != null) shownAddress.value = address
                    val k = WeldSettings.animationScale(context)
                    AnimatedVisibility(
                        visible = addressBelow,
                        enter = expandVertically(tween((STATE_CHANGE_MS * k).toInt())) +
                            fadeIn(tween((STATE_CHANGE_MS * k).toInt(), delayMillis = (120 * k).toInt())) +
                            androidx.compose.animation.slideInVertically(tween((STATE_CHANGE_MS * k).toInt())) { -it / 2 },
                        exit = shrinkVertically(tween((STATE_CHANGE_MS * k).toInt(), delayMillis = (80 * k).toInt())) +
                            fadeOut(tween((180 * k).toInt())) +
                            androidx.compose.animation.slideOutVertically(tween((STATE_CHANGE_MS * k).toInt())) { -it / 2 },
                    ) {
                        Text(
                            shownAddress.value ?: "",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        // Lined up (Settings): the kind of device in a column of its own by the buttons - the same
        // place on every row, whatever the name's length.
        if (remember { WeldSettings.deviceTypeIcon(context) } == WeldSettings.TypeIcon.LINED_UP) {
            Icon(
                painterResource(device.deviceType.toDrawableId()),
                contentDescription = device.deviceType.toString(),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                // A little further from the clipboard button than the row's usual gap, so the
                // two don't read as one group.
                modifier = Modifier.padding(end = 6.dp).size(if (comfortable) 20.dp else 18.dp),
            )
        }

        // Clipboard and settings only mean something for a connected device. Each button sits in
        // its own fixed-size, centered Box so every Material3 variant lines up the same way.
        if (state == DeviceState.ACTIVE || state == DeviceState.PAUSED) {
            Box(modifier = Modifier.size(buttonSize), contentAlignment = Alignment.Center) {
                ClipboardButton(
                    checked = clipboardEnabled,
                    size = buttonSize,
                    iconSize = iconSize,
                    shape = buttonShape,
                    description = stringResource(R.string.clipboard_devices_toggle_clipboard),
                    onLongClick = { openClipboardSettings() },
                    onCheckedChange = {
                        haptics.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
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
                )
            }
            // The page's rows open the device page, which has every setting; only the popup,
            // which has no such page, keeps a settings button.
            if (!comfortable) Box(modifier = Modifier.size(buttonSize), contentAlignment = Alignment.Center) {
                var settingsMenuOpen by remember { mutableStateOf(false) }
                val settingsInteraction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                FilledIconButton(
                    modifier = Modifier.size(buttonSize).pressScale(settingsInteraction),
                    interactionSource = settingsInteraction,
                    shape = buttonShape,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(),
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                        settingsMenuOpen = true
                    },
                ) {
                    Icon(
                        painterResource(R.drawable.ic_settings_24dp),
                        contentDescription = stringResource(R.string.settings),
                        modifier = Modifier.size(iconSize),
                    )
                }
                DropdownMenu(expanded = settingsMenuOpen, onDismissRequest = { settingsMenuOpen = false }) {
                    // Only there while this device's clipboard sharing is on - greyed out otherwise.
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.clipboard_devices_menu_clipboard_settings)) },
                        enabled = clipboardEnabled,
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
        // A device not paired yet shows the clipboard button too, faded: what pairing will give.
        // Tapped (or long-pressed), it says so.
        if (state == DeviceState.UNPAIRED || state == DeviceState.PAIRING || state == DeviceState.PAIR_REQUEST) {
            val pairFirst = {
                haptics.performHapticFeedback(HapticFeedbackType.Reject)
                onMessage(context.getString(R.string.weld_clipboard_pair_first, device.name))
            }
            Box(modifier = Modifier.size(buttonSize), contentAlignment = Alignment.Center) {
                ClipboardButton(
                    checked = false,
                    size = buttonSize,
                    iconSize = iconSize,
                    shape = buttonShape,
                    description = stringResource(R.string.clipboard_devices_toggle_clipboard),
                    modifier = Modifier.alpha(0.45f),
                    onLongClick = pairFirst,
                    onCheckedChange = { pairFirst() },
                )
            }
        }
        // A paired device that's away keeps its clipboard button - faded, marked offline - so
        // what it's set to stays visible; tapping it changes it for when the device is back, or
        // (Settings) only says it's offline.
        if (state == DeviceState.UNREACHABLE && device.isPaired) {
            val changeable = remember(refreshTick) { WeldSettings.isOfflineClipboardChangeable(context) }
            Box(modifier = Modifier.size(buttonSize), contentAlignment = Alignment.Center) {
                ClipboardButton(
                    checked = clipboardEnabled,
                    size = buttonSize,
                    iconSize = iconSize,
                    shape = buttonShape,
                    description = stringResource(R.string.weld_offline_clipboard_description),
                    modifier = Modifier.alpha(0.55f),
                    onLongClick = { openClipboardSettings() },
                    onCheckedChange = {
                        haptics.performHapticFeedback(
                            when {
                                !changeable -> HapticFeedbackType.Reject
                                it -> HapticFeedbackType.ToggleOn
                                else -> HapticFeedbackType.ToggleOff
                            },
                        )
                        if (changeable) {
                            clipboardEnabled = it
                            device.setPluginEnabled(CLIPBOARD_PLUGIN_KEY, it)
                            if (it) ClipboardListener.instance(context).reArmShizukuSyncIfNeeded()
                            onMessage(
                                context.getString(
                                    if (it) R.string.weld_offline_clipboard_on else R.string.weld_offline_clipboard_off,
                                    device.name,
                                ),
                            )
                        } else {
                            onMessage(context.getString(R.string.weld_offline_clipboard_unavailable, device.name))
                        }
                    },
                )
                // The offline mark, on the button's corner.
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .offset(x = 4.dp, y = 4.dp)
                        .size(18.dp)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(R.drawable.ic_weld_link_off_24dp),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(12.dp),
                    )
                }
            }
        }
        if (comfortable) OpenChevron()
    }
    }
    if (hasMenu) {
        val menuHaptics = LocalHapticFeedback.current
        // From the press; without one (eg. opened by an accessibility action), near the row's start.
        val at = if (pressAt.isSpecified) IntOffset(pressAt.x.roundToInt(), pressAt.y.roundToInt())
        else IntOffset((rowSize.width * 0.2f).roundToInt(), rowSize.height / 2)
        val pick = { action: () -> Unit ->
            menuHaptics.performHapticFeedback(HapticFeedbackType.ContextClick)
            rowMenuOpen = false
            action()
        }
        org.kde.kdeconnect.ui.compose.components.WeldContextMenu(expanded = rowMenuOpen, onDismissRequest = { rowMenuOpen = false }, at = at) {
            // Which device it's about, small, as the menu's heading.
            Text(
                device.name,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 6.dp),
            )
            if (onTogglePin != null) {
                DropdownMenuItem(
                    text = { Text(pinLabel) },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_weld_pin_24dp), contentDescription = null, modifier = Modifier.size(20.dp)) },
                    onClick = { pick { onTogglePin() } },
                )
            }
            if (menuAddress != null) {
                val copiedText = stringResource(R.string.weld_device_address_copied)
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(stringResource(R.string.weld_device_copy_address))
                            Text(menuAddress, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_weld_copy_24dp), contentDescription = null, modifier = Modifier.size(20.dp)) },
                    onClick = {
                        pick {
                            context.getSystemService(android.content.ClipboardManager::class.java)
                                ?.setPrimaryClip(android.content.ClipData.newPlainText(menuAddress, menuAddress))
                            // Android 13+ confirms copies itself.
                            if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU) onMessage(copiedText)
                        }
                    },
                )
            }
            if (device.isPaired) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.encryption_info_title)) },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_key), contentDescription = null, modifier = Modifier.size(20.dp)) },
                    onClick = { pick { showEncryption = true } },
                )
                HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.device_menu_unpair), color = MaterialTheme.colorScheme.error) },
                    leadingIcon = {
                        Icon(painterResource(R.drawable.ic_reject_pairing_24dp), contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(20.dp))
                    },
                    onClick = { pick { confirmUnpair = true } },
                )
            }
        }
    }
    if (showEncryption) {
        org.kde.kdeconnect.ui.compose.screen.device.WeldEncryptionInfoDialog(
            deviceName = device.name,
            ownHash = org.kde.kdeconnect.helpers.security.SslHelper.getCertificateHash(org.kde.kdeconnect.helpers.security.SslHelper.certificate),
            remoteHash = org.kde.kdeconnect.helpers.security.SslHelper.getCertificateHash(device.certificate),
            protocolVersion = device.protocolVersion,
            onDismiss = { showEncryption = false },
        )
    }
    // Asked first, as on the device's page: pairing again needs both devices.
    if (confirmUnpair) {
        AlertDialog(
            onDismissRequest = { confirmUnpair = false },
            title = { Text(stringResource(R.string.weld_device_unpair_title, device.name)) },
            text = { Text(stringResource(R.string.weld_device_unpair_message)) },
            dismissButton = { TextButton(onClick = { confirmUnpair = false }) { Text(stringResource(android.R.string.cancel)) } },
            confirmButton = {
                TextButton(onClick = {
                    confirmUnpair = false
                    device.unpair()
                    pairTick++
                    onMessage(context.getString(R.string.weld_device_toast_unpaired, device.name))
                }) { Text(stringResource(R.string.device_menu_unpair), color = MaterialTheme.colorScheme.error) }
            },
        )
    }
    }
}

/** The row's leading button: its color is the device's state, its tap the obvious next step -
 * pause or resume all features when connected, pair when available (a link icon instead of the
 * power one, so it reads as "pair"), open the device to finish a pairing in progress, search again
 * when not reachable. While a request waits for the other device, a ring spins around it.
 * Without [onClick] it's only an indicator. [busy] spins the ring too (eg. while searching).
 * [failed]: a pairing request just failed - for a moment the ring turns red around a "!", then
 * it's the pair button again. [notFound]: searching again found nothing - for a moment an amber
 * "?" with a puzzled tilt, then the power button again. Connected, it glows softly, slowly breathing - see [activeGlow];
 * ready to pair, a faint light travels round its ring - see [linkSpark]. Each change of [nudge]
 * draws the eye to it: a pop and a ring spreading out (eg. tapping "Pair to unlock" points here). */
@Composable
internal fun PowerButton(state: DeviceState, size: Dp, iconSize: Dp, onClick: (() -> Unit)?, busy: Boolean = false, failed: Boolean = false, notFound: Boolean = false, nudge: Int = 0, cancelled: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    // In light mode a soft tint with the symbol in the deep colour - a tonal button, light on the
    // page; on a dark page the full colour, which a light page made too heavy.
    val light = colors.surface.luminance() > 0.5f
    val showFailed = failed && state == DeviceState.UNPAIRED
    val showNotFound = notFound && state == DeviceState.UNREACHABLE && !busy
    // Withdrawn here: a broken link for a moment, in the quiet colour - not a failure.
    val showCancelled = cancelled && !showFailed && state == DeviceState.UNPAIRED
    // Amber, but outlined: a filled amber button means Paused.
    val amber = if (light) Color(0xFFB26A00) else Color(0xFFFFB74D)
    val (container, content) = if (showFailed) Color.Transparent to colors.error else if (showCancelled) Color.Transparent to colors.onSurfaceVariant else if (showNotFound) Color.Transparent to amber else when (state) {
        DeviceState.ACTIVE -> if (light) Color(0xFFC9EBCB) to Color(0xFF1E7B34) else Color(0xFF43A047) to Color.White
        DeviceState.PAUSED -> if (light) Color(0xFFFFE3A3) to Color(0xFF6E4E00) else Color(0xFFFFB300) to Color(0xFF3E2C00)
        DeviceState.UNPAIRED, DeviceState.PAIRING -> Color.Transparent to colors.primary
        DeviceState.PAIR_REQUEST -> colors.primary to colors.onPrimary
        DeviceState.UNREACHABLE -> colors.surfaceVariant to colors.outline
    }
    val description = stringResource(
        if (showFailed) R.string.weld_pairing_failed_mark else if (showNotFound) R.string.weld_device_not_found_mark else when (state) {
            DeviceState.ACTIVE -> R.string.weld_device_action_pause
            DeviceState.PAUSED -> R.string.weld_device_action_resume
            DeviceState.UNPAIRED -> R.string.weld_device_action_pair
            DeviceState.PAIRING -> R.string.weld_device_action_cancel_pairing
            DeviceState.PAIR_REQUEST -> R.string.weld_device_state_pair_request
            DeviceState.UNREACHABLE -> R.string.weld_device_action_search
        },
    )
    val icon = when {
        showFailed -> R.drawable.ic_weld_priority_24dp
        showCancelled -> R.drawable.ic_weld_link_off_24dp
        showNotFound -> R.drawable.ic_weld_question_24dp
        state == DeviceState.UNPAIRED || state == DeviceState.PAIRING || state == DeviceState.PAIR_REQUEST -> R.drawable.ic_weld_pair_24dp
        else -> R.drawable.ic_weld_power_24dp
    }
    // The outline blends too: the waiting ring's faint one hands over to the red one on failing.
    val borderColor by animateColorAsState(
        when {
            showFailed -> colors.error
            showCancelled -> colors.outline
            showNotFound -> amber
            state == DeviceState.UNPAIRED -> colors.primary
            state == DeviceState.PAIRING -> colors.primary.copy(alpha = 0.25f)
            // Connected: with no shadow under it (the glow lifts it), a rim in its own green
            // keeps its edge clear against the halo.
            state == DeviceState.ACTIVE -> if (light) Color(0xFF1E7B34).copy(alpha = 0.45f) else Color(0xFFA5D6A7).copy(alpha = 0.6f)
            else -> colors.primary.copy(alpha = 0f)
        },
        tween(STATE_CHANGE_MS),
        label = "powerBorder",
    )
    val border = if (borderColor.alpha > 0.01f) BorderStroke(1.5.dp, borderColor) else null
    // A change of state shows as one: the colours blend over, the icon crossfades - and on
    // becoming connected (or a request arriving) the icon pops and a ring spreads out once in the
    // new colour. Not on first showing: only a change.
    val containerColor by animateColorAsState(container, tween(STATE_CHANGE_MS), label = "powerContainer")
    val contentColor by animateColorAsState(content, tween(STATE_CHANGE_MS), label = "powerContent")
    val pop = remember { Animatable(1f) }
    val ring = remember { Animatable(0f) }
    var shownState by remember { mutableStateOf(state) }
    LaunchedEffect(state) {
        if (state == shownState) return@LaunchedEffect
        shownState = state
        if (state == DeviceState.ACTIVE || state == DeviceState.PAIR_REQUEST) {
            launch {
                pop.snapTo(0.55f)
                pop.animateTo(1f, spring(dampingRatio = 0.42f, stiffness = Spring.StiffnessMediumLow))
            }
            ring.snapTo(0.001f)
            ring.animateTo(1f, tween(750, easing = androidx.compose.animation.core.LinearOutSlowInEasing))
            ring.snapTo(0f)
        }
    }
    // Failing: the "!" pops in, a red ring spreads out once and the button gives a small shake -
    // a "no", a few pixels wide and over in under half a second.
    val shake = remember { Animatable(1f) }
    val squash = remember { Animatable(1f) }
    LaunchedEffect(showFailed) {
        if (!showFailed) return@LaunchedEffect
        launch {
            pop.snapTo(0.55f)
            pop.animateTo(1f, spring(dampingRatio = 0.42f, stiffness = Spring.StiffnessMediumLow))
        }
        launch {
            shake.snapTo(0f)
            shake.animateTo(1f, tween(420, easing = androidx.compose.animation.core.LinearEasing))
        }
        ring.snapTo(0.001f)
        ring.animateTo(1f, tween(750, easing = androidx.compose.animation.core.LinearOutSlowInEasing))
        ring.snapTo(0f)
    }
    // Not found: the "?" pops in, the button tilts its head one way then the other - a puzzled
    // "hm?", not the "no" of a failed pairing's shake - and an amber ring spreads out once.
    val tilt = remember { Animatable(0f) }
    LaunchedEffect(showNotFound) {
        if (!showNotFound) return@LaunchedEffect
        launch {
            pop.snapTo(0.55f)
            pop.animateTo(1f, spring(dampingRatio = 0.42f, stiffness = Spring.StiffnessMediumLow))
        }
        launch {
            tilt.snapTo(0f)
            tilt.animateTo(-14f, tween(160, easing = androidx.compose.animation.core.FastOutSlowInEasing))
            tilt.animateTo(10f, tween(220, easing = androidx.compose.animation.core.FastOutSlowInEasing))
            tilt.animateTo(0f, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessLow))
        }
        ring.snapTo(0.001f)
        ring.animateTo(1f, tween(750, easing = androidx.compose.animation.core.LinearOutSlowInEasing))
        ring.snapTo(0f)
    }
    // Withdrawn: the button gives a small squash, as if letting go, and a quiet ring closes in
    // on it - the reverse of the ring a request sends out. Only with animations on.
    val closing = remember { Animatable(0f) }
    val context = LocalContext.current
    LaunchedEffect(showCancelled) {
        if (!showCancelled || !WeldSettings.isAnimationsEnabled(context)) return@LaunchedEffect
        launch {
            pop.snapTo(0.7f)
            pop.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow))
        }
        launch {
            squash.snapTo(0f)
            squash.animateTo(1f, tween(360, easing = androidx.compose.animation.core.FastOutSlowInEasing))
        }
        closing.snapTo(0.001f)
        closing.animateTo(1f, tween(520, easing = androidx.compose.animation.core.FastOutSlowInEasing))
        closing.snapTo(0f)
    }
    LaunchedEffect(nudge) {
        if (nudge == 0) return@LaunchedEffect
        launch {
            pop.snapTo(0.6f)
            pop.animateTo(1f, spring(dampingRatio = 0.42f, stiffness = Spring.StiffnessMediumLow))
        }
        ring.snapTo(0.001f)
        ring.animateTo(1f, tween(750, easing = androidx.compose.animation.core.LinearOutSlowInEasing))
        ring.snapTo(0f)
    }
    val ringColor = when {
        showFailed -> colors.error
        showNotFound -> amber
        containerColor.alpha < 0.5f -> borderColor
        else -> containerColor
    }
    // Depth: a filled button sits a little above its row - a soft shadow and a faint light from
    // above - and sinks into it while pressed. An outlined one (pair) stays flat: a shadow under a
    // see-through button would show through it.
    val pressInteraction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed by pressInteraction.collectIsPressedAsState()
    val raised = container != Color.Transparent
    val elevation by androidx.compose.animation.core.animateDpAsState(
        when {
            !raised -> 0.dp
            pressed -> 0.5.dp
            // Connected, the glow lifts it instead: a shadow under it muddied the halo, and a
            // lighter one hugged the edge as a dark rim.
            state == DeviceState.ACTIVE -> 0.dp
            // Lighter under the soft light-mode tint, which a deeper shadow outweighed.
            light -> 2.dp
            else -> 3.dp
        },
        tween(if (pressed) 60 else 220),
        label = "powerElevation",
    )
    val highlight by androidx.compose.animation.core.animateFloatAsState(if (raised) 1f else 0f, tween(STATE_CHANGE_MS), label = "powerHighlight")
    val face: @Composable () -> Unit = {
        Box(
            Modifier.fillMaxSize().drawBehind {
                if (highlight > 0f) {
                    drawCircle(
                        androidx.compose.ui.graphics.Brush.verticalGradient(
                            0f to Color.White.copy(alpha = 0.22f * highlight),
                            0.55f to Color.Transparent,
                        ),
                    )
                }
            },
        )
        androidx.compose.animation.Crossfade(icon, animationSpec = tween(STATE_CHANGE_MS), label = "powerIcon") { shownIcon ->
            // Filling the button: a crossfade lays its content out from the top-left corner.
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(
                    painterResource(shownIcon),
                    contentDescription = description,
                    modifier = Modifier.size(iconSize).graphicsLayer {
                        scaleX = pop.value
                        scaleY = pop.value
                    },
                )
            }
        }
    }
    // A tap is felt: a toggle when it pauses or resumes, a click for the rest (pair, search again,
    // open the request) - how a pairing ends is felt too, see WeldPairing.request.
    val haptics = LocalHapticFeedback.current
    val tapped: (() -> Unit)? = onClick?.let { click ->
        {
            haptics.performHapticFeedback(
                when (state) {
                    DeviceState.ACTIVE -> HapticFeedbackType.ToggleOff
                    DeviceState.PAUSED -> HapticFeedbackType.ToggleOn
                    else -> HapticFeedbackType.ContextClick
                },
            )
            click()
        }
    }
    Box(
        modifier = Modifier.size(size).graphicsLayer {
            val t = shake.value
            if (t < 1f) translationX = kotlin.math.sin(t * 6f * kotlin.math.PI.toFloat()) * (1f - t) * 3.dp.toPx()
            rotationZ = tilt.value
            // The squash on withdrawing: flatter, then back, over a third of a second.
            val q = squash.value
            if (q < 1f) {
                val d = kotlin.math.sin(q * kotlin.math.PI.toFloat()) * 0.1f
                scaleX = 1f + d
                scaleY = 1f - d
            }
        }.activeGlow(state == DeviceState.ACTIVE, light).linkSpark(state == DeviceState.UNPAIRED && !showFailed && !showCancelled, light).drawBehind {
            val c = closing.value
            if (c > 0f) {
                drawCircle(
                    colors.outline,
                    radius = this.size.minDimension / 2f * (1.45f - 0.45f * c),
                    alpha = 0.7f * kotlin.math.sin(c * kotlin.math.PI.toFloat()),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2f * density),
                )
            }
            val r = ring.value
            if (r > 0f) {
                // Kept within the row around the button (rows clip to their card).
                drawCircle(
                    ringColor,
                    radius = this.size.minDimension / 2f * (1f + 0.45f * r),
                    alpha = 0.85f * (1f - r),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = (3f * (1f - r) + 1f) * density),
                )
            }
        },
        contentAlignment = Alignment.Center,
    ) {
        if (tapped != null) {
            Surface(
                onClick = tapped,
                shape = CircleShape,
                color = containerColor,
                contentColor = contentColor,
                border = border,
                interactionSource = pressInteraction,
                modifier = Modifier.size(size).pressScale(pressInteraction, pressedScale = 0.88f).weldShadow(CircleShape) { elevation },
                content = face,
            )
        } else {
            Surface(shape = CircleShape, color = containerColor, contentColor = contentColor, border = border, modifier = Modifier.size(size).weldShadow(CircleShape) { elevation }, content = face)
        }
        // The spinning ring fades out rather than vanishing - eg. into the red one when a
        // request fails.
        val spinning = state == DeviceState.PAIRING || busy
        val spinAlpha by androidx.compose.animation.core.animateFloatAsState(if (spinning) 1f else 0f, tween(if (spinning) 120 else 260), label = "powerSpin")
        if (spinAlpha > 0f) {
            CircularProgressIndicator(Modifier.size(size).graphicsLayer { alpha = spinAlpha }, strokeWidth = 1.5.dp, color = colors.primary)
        }
    }
}

/**
 * A device ready to pair: a faint light travels slowly round its link button's ring, as if
 * something were reaching out along it - one slow lap every nine seconds, faint, on the ring only, so the link
 * symbol stays clear. Drawn over the ring; only drawing changes as it moves. Still (and so not
 * drawn) with animations off.
 */
@Composable
private fun Modifier.linkSpark(shown: Boolean, light: Boolean): Modifier {
    val strength by androidx.compose.animation.core.animateFloatAsState(if (shown) 1f else 0f, tween(STATE_CHANGE_MS), label = "sparkStrength")
    if (!shown && strength == 0f) return this
    val context = LocalContext.current
    val moving = remember {
        WeldSettings.isAnimationsEnabled(context) &&
            (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.O || android.animation.ValueAnimator.areAnimatorsEnabled())
    }
    if (!moving) return this
    val turn = androidx.compose.animation.core.rememberInfiniteTransition(label = "spark").animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(tween(9000, easing = androidx.compose.animation.core.LinearEasing)),
        label = "sparkTurn",
    )
    val primary = MaterialTheme.colorScheme.primary
    // A lighter tint of the ring's own colour, so it reads as light passing along it.
    val spark = androidx.compose.ui.graphics.lerp(primary, Color.White, if (light) 0.6f else 0.45f)
    return this.drawWithContent {
        drawContent()
        val a = strength
        // Exactly the ring's own width and place, so the light stays on it, never past its edge.
        val stroke = 1.5.dp.toPx()
        val radius = size.minDimension / 2f - stroke / 2f
        rotate(turn.value, center) {
            drawCircle(
                Brush.sweepGradient(
                    0f to spark.copy(alpha = 0f),
                    0.6f to spark.copy(alpha = 0f),
                    0.92f to spark.copy(alpha = 0.3f * a),
                    1f to spark.copy(alpha = 0f),
                    center = center,
                ),
                radius = radius,
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = stroke),
            )
        }
    }
}

/**
 * A connected device's button glows: a soft halo of its green around it, slowly breathing - one
 * breath every five seconds or so, never more than a gentle swell in brightness, so it reads as
 * "on" without anything flashing or flickering. Only drawing changes as it breathes, no layout.
 * With Weld's animations or the system's turned off, the halo stays still at half strength.
 */
@Composable
private fun Modifier.activeGlow(active: Boolean, light: Boolean): Modifier {
    val strength by androidx.compose.animation.core.animateFloatAsState(if (active) 1f else 0f, tween(STATE_CHANGE_MS * 2), label = "glowStrength")
    if (!active && strength == 0f) return this
    val context = LocalContext.current
    val moving = remember {
        WeldSettings.isAnimationsEnabled(context) &&
            (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.O || android.animation.ValueAnimator.areAnimatorsEnabled())
    }
    val breath: androidx.compose.runtime.State<Float> = if (moving) {
        androidx.compose.animation.core.rememberInfiniteTransition(label = "glow").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = androidx.compose.animation.core.infiniteRepeatable(
                tween(4500, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                androidx.compose.animation.core.RepeatMode.Reverse,
            ),
            label = "glowBreath",
        )
    } else {
        remember { mutableStateOf(0.5f) }
    }
    // Light pages: a light mint - a deeper green, faint, turned into a grey-green shade around the
    // button rather than a glow.
    val glow = if (light) Color(0xFF8EDB92) else Color(0xFF66BB6A)
    val peak = if (light) 0.45f else 0.30f
    return this.drawBehind {
        val radius = this.size.minDimension / 2f
        // A small swell, not a blink: between 80 and 100% of its strength.
        val alpha = peak * strength * (0.8f + 0.2f * breath.value)
        drawCircle(
            androidx.compose.ui.graphics.Brush.radialGradient(
                0f to glow.copy(alpha = alpha),
                0.62f to glow.copy(alpha = alpha),
                1f to glow.copy(alpha = 0f),
                center = center,
                radius = radius * 1.6f,
            ),
            radius = radius * 1.6f,
        )
    }
}

/**
 * A device's clipboard sharing switch, as a filled toggle button that also takes a long press
 * (the Material one doesn't): its colours blend as it turns on or off, and it dips when pressed.
 */
@Composable
private fun ClipboardButton(
    checked: Boolean,
    size: Dp,
    iconSize: Dp,
    shape: androidx.compose.ui.graphics.Shape,
    description: String,
    onCheckedChange: (Boolean) -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = IconButtonDefaults.filledIconToggleButtonColors()
    val container by animateColorAsState(if (checked) colors.checkedContainerColor else colors.containerColor, label = "clipContainer")
    val content by animateColorAsState(if (checked) colors.checkedContentColor else colors.contentColor, label = "clipContent")
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier
            .size(size)
            .pressScale(interaction)
            .clip(shape)
            .background(container)
            .combinedClickable(
                interactionSource = interaction,
                indication = androidx.compose.material3.ripple(),
                role = androidx.compose.ui.semantics.Role.Switch,
                onLongClick = onLongClick,
                onClick = { onCheckedChange(!checked) },
            )
            .semantics { contentDescription = description; stateDescription = if (checked) "On" else "Off" },
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(R.drawable.ic_baseline_content_paste_24), contentDescription = null, tint = content, modifier = Modifier.size(iconSize))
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

/** Fades whatever is drawn in the top [top] and bottom [bottom] of this element in from transparent. */
internal fun Modifier.fadeEdges(top: Dp, bottom: Dp): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        if (top > 0.dp) {
            drawRect(
                Brush.verticalGradient(listOf(Color.Transparent, Color.Black), startY = 0f, endY = top.toPx()),
                blendMode = BlendMode.DstIn,
            )
        }
        if (bottom > 0.dp) {
            drawRect(
                Brush.verticalGradient(listOf(Color.Black, Color.Transparent), startY = size.height - bottom.toPx(), endY = size.height),
                blendMode = BlendMode.DstIn,
            )
        }
    }

/** From this page width on, the Devices page and a device's page lay out side by side. */
private val TWO_PANE_MIN_WIDTH = 600.dp

/**
 * Whether a page laid out within [constraints] (a BoxWithConstraints') is wide enough for two
 * columns. An unbounded width doesn't count: a View parent can measure a page that way once, in
 * passing (a baseline-aligned LinearLayout does), and taking it for "wide" swapped the layout to
 * two columns and back - rebuilding the list, which lost any drag under way.
 */
@Composable
fun isTwoPane(constraints: androidx.compose.ui.unit.Constraints): Boolean {
    if (!constraints.hasBoundedWidth) return false
    return with(androidx.compose.ui.platform.LocalDensity.current) { constraints.maxWidth.toDp() } >= TWO_PANE_MIN_WIDTH
}
/** The Devices page's side column, with the sync tile. */
private val SIDE_PANE_WIDTH = 300.dp

/** Where Settings put a device's kind (phone, laptop, ...): the Devices list and its pages alike. */
@Composable
internal fun deviceTypePlacement(): WeldSettings.TypeIcon {
    val context = LocalContext.current
    return remember { WeldSettings.deviceTypeIcon(context) }
}

/** A device's kind, as a small muted glyph. */
@Composable
internal fun DeviceTypeGlyph(type: org.kde.kdeconnect.DeviceType, size: Dp, modifier: Modifier = Modifier) {
    Icon(
        painterResource(type.toDrawableId()),
        contentDescription = type.toString(),
        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
        modifier = modifier.size(size),
    )
}

/** [content] (a power button) with, when Settings place it there, a badge of the device's kind
 * on its bottom-right corner. */
@Composable
internal fun WithTypeBadge(type: org.kde.kdeconnect.DeviceType, large: Boolean, shown: Boolean = true, content: @Composable () -> Unit) {
    Box {
        content()
        if (shown && deviceTypePlacement() == WeldSettings.TypeIcon.BADGE) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                border = androidx.compose.foundation.BorderStroke(1.5.dp, MaterialTheme.colorScheme.surface),
                modifier = Modifier.align(Alignment.BottomEnd).offset(x = 5.dp, y = 5.dp).size(if (large) 20.dp else 18.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painterResource(type.toDrawableId()),
                        contentDescription = type.toString(),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(if (large) 12.dp else 11.dp),
                    )
                }
            }
        }
    }
}
