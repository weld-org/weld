/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */

package org.kde.kdeconnect.ui.compose.screen.device

import androidx.compose.foundation.clickable
import org.kde.kdeconnect.ui.compose.screen.clipboard.pressScale
import org.kde.kdeconnect.ui.compose.components.weldShadow
import androidx.preference.PreferenceManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.unit.offset
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.expandVertically
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import org.kde.kdeconnect.ui.compose.screen.clipboard.isTwoPane
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.delay
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.kde.kdeconnect.Device
import org.kde.kdeconnect.extensions.safeDrawingBottomPadding
import org.kde.kdeconnect.plugins.Plugin
import org.kde.kdeconnect.plugins.PluginFactory
import org.kde.kdeconnect.ui.compose.screen.clipboard.DeviceState
import org.kde.kdeconnect.ui.compose.screen.clipboard.PowerButton
import org.kde.kdeconnect.ui.compose.screen.clipboard.DeviceTypeGlyph
import org.kde.kdeconnect.ui.compose.screen.clipboard.WithTypeBadge
import org.kde.kdeconnect.ui.compose.screen.clipboard.deviceTypePlacement
import org.kde.kdeconnect_tp.R

/** A tappable entry on the page: one of a plugin's buttons or menu entries. */
class WeldDeviceAction(val name: String, val iconRes: Int?, val onClick: () -> Unit)

/**
 * Weld's page for a paired, reachable device (WeldDeviceFragment), in place of upstream's big
 * button tiles and permission list: a status card, the device's actions as a list, missing
 * permissions only when there are any, and every feature with its switch and settings - the
 * page upstream keeps behind "Plugin settings".
 */
@Composable
fun WeldDeviceScreen(
    device: Device,
    /** Space above the first card: more under a heading the page fades in beneath. */
    listTop: androidx.compose.ui.unit.Dp = 8.dp,
    refreshTick: Int,
    statusLine: String,
    // The status line is the device's name, copied with a tap (beside the Devices list, where the
    // toolbar doesn't name the device).
    statusIsName: Boolean = false,
    address: String?,
    detailExtra: String?,
    onAddressCopied: () -> Unit,
    actions: List<WeldDeviceAction>,
    needPermissions: List<Plugin>,
    needOptionalPermissions: List<Plugin>,
    onPowerClick: () -> Unit,
    // Bumped when the device has just come back: its power button pops and a green ring spreads.
    powerNudge: Int = 0,
    onEncryptionInfo: () -> Unit,
    onUnpair: () -> Unit,
    onNeedPermission: (Plugin) -> Unit,
    onNeedOptionalPermission: (Plugin) -> Unit,
    onFeatureToggled: (pluginKey: String, enabled: Boolean) -> Unit,
    onOpenFeatureSettings: (pluginKey: String) -> Unit,
    // A search result opened the page for this action or feature: its section opens and the row
    // scrolls into view with a brief highlight.
    highlightAction: String? = null,
    highlightFeature: String? = null,
) {
    remember(highlightAction, highlightFeature) {
        if (highlightAction != null) sectionOpenState["actions"] = true
        if (highlightFeature != null) sectionOpenState["features"] = true
    }
    val bottomInset = safeDrawingBottomPadding().calculateBottomPadding()
    val paused = remember(device.deviceId, refreshTick) { device.isAllPluginsPaused() }
    val features = remember(device.deviceId, refreshTick) { PluginFactory.sortPluginList(device.supportedPlugins) }

    val status: LazyListScope.() -> Unit = {
        item(key = "status") {
            // A little more room under it than between the sections: the device itself, then
            // what's done with it.
            Surface(
                shape = MaterialTheme.shapes.medium,
                tonalElevation = 3.dp,
                modifier = Modifier.padding(bottom = 8.dp).fillMaxWidth().weldShadow(MaterialTheme.shapes.medium, 2.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 76.dp).padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // Its kind (phone, laptop, ...) where Settings put it on the Devices list too.
                    val typeAt = deviceTypePlacement()
                    WithTypeBadge(device.deviceType, large = true) {
                        PowerButton(
                            state = if (paused) DeviceState.PAUSED else DeviceState.ACTIVE,
                            size = 48.dp,
                            iconSize = 24.dp,
                            onClick = onPowerClick,
                            nudge = powerNudge,
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        StatusTitle(statusLine, device.deviceType, typeAt, copyable = statusIsName)
                        DeviceDetailLine(address, lastSeen = false, extra = detailExtra, onCopied = onAddressCopied, modifier = Modifier.padding(top = 2.dp))
                    }
                    if (typeAt == org.kde.kdeconnect.ui.WeldSettings.TypeIcon.LINED_UP) DeviceTypeGlyph(device.deviceType, 20.dp, Modifier.padding(end = 4.dp))
                    FilledTonalIconButton(onClick = onEncryptionInfo) {
                        Icon(Icons.Filled.Lock, contentDescription = stringResource(R.string.encryption_info_title), modifier = Modifier.size(20.dp))
                    }
                    FilledIconButton(
                        onClick = onUnpair,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        ),
                    ) {
                        Icon(painterResource(R.drawable.ic_reject_pairing_24dp), contentDescription = stringResource(R.string.device_menu_unpair), modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }

    val actionsSection: LazyListScope.() -> Unit = {
        if (actions.isNotEmpty()) {
            item(key = "actions") {
                Section(stringResource(R.string.weld_device_section_actions), "actions", actions.size, Icons.AutoMirrored.Filled.List, openByDefault = true) {
                    actions.forEachIndexed { index, action ->
                        if (index > 0) RowDivider()
                        ActionRow(action, highlighted = action.name == highlightAction)
                    }
                }
            }
        }
    }

    val featuresSection: LazyListScope.() -> Unit = {
        item(key = "features") {
            Section(stringResource(R.string.weld_device_section_features), "features", features.size, Icons.Filled.Build) {
                features.forEachIndexed { index, key ->
                    if (index > 0) RowDivider()
                    FeatureRow(device, key, refreshTick, onFeatureToggled, onOpenFeatureSettings, highlighted = key == highlightFeature)
                }
            }
        }
    }

    val permissionsSection: LazyListScope.() -> Unit = {
        val permissionCount = needPermissions.size + needOptionalPermissions.size
        if (permissionCount > 0) {
            item(key = "permissions") {
                Section(
                    stringResource(R.string.weld_device_section_permissions),
                    "permissions",
                    permissionCount,
                    if (needPermissions.isNotEmpty()) Icons.Filled.Warning else Icons.Outlined.Info,
                    warning = needPermissions.isNotEmpty(),
                ) {
                    needPermissions.forEachIndexed { index, plugin ->
                        if (index > 0) RowDivider()
                        PermissionRow(plugin.displayName, stringResource(R.string.weld_device_permission_required), required = true) {
                            onNeedPermission(plugin)
                        }
                    }
                    needOptionalPermissions.forEachIndexed { index, plugin ->
                        if (index > 0 || needPermissions.isNotEmpty()) RowDivider()
                        PermissionRow(plugin.displayName, stringResource(R.string.weld_device_permission_optional), required = false) {
                            onNeedOptionalPermission(plugin)
                        }
                    }
                }
            }
        }
    }

    // A search result's row is only built once its section is on screen (a lazy list builds no
    // more than it shows): the list first scrolls to the section, the row then brings itself
    // fully into view. Needed on short screens - sideways, the Actions section alone can push
    // Features out of sight.
    val sectionKey = when {
        highlightFeature != null -> "features"
        highlightAction != null -> "actions"
        else -> null
    }
    val singleState = rememberLazyListState()
    val leftState = rememberLazyListState()
    val rightState = rememberLazyListState()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val spacing = Arrangement.spacedBy(12.dp)
        val twoPane = isTwoPane(constraints)
        LaunchedEffect(sectionKey, twoPane) {
            sectionKey ?: return@LaunchedEffect
            // Where the section is: after the status card, Actions (when there are any) and then
            // Features in one column; with two, Actions under the status card on the left,
            // Features at the top of the right.
            val (state, index) = when {
                !twoPane -> singleState to (if (sectionKey == "features" && actions.isNotEmpty()) 2 else 1)
                sectionKey == "features" -> rightState to 0
                else -> leftState to 1
            }
            // Once the list has its items.
            snapshotFlow { state.layoutInfo.totalItemsCount }.first { it > index }
            state.animateScrollToItem(index)
        }
        if (twoPane) {
            // Wide (landscape, tablets): two columns, each scrolling on its own - what you do with
            // the device on one side, how it's set up on the other - instead of one long column
            // stretched across the width.
            Row(Modifier.fillMaxSize()) {
                LazyColumn(
                    state = leftState,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    contentPadding = PaddingValues(start = 16.dp, end = 6.dp, top = listTop, bottom = 16.dp + bottomInset),
                    verticalArrangement = spacing,
                ) {
                    status()
                    actionsSection()
                }
                LazyColumn(
                    state = rightState,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    contentPadding = PaddingValues(start = 6.dp, end = 16.dp, top = listTop, bottom = 16.dp + bottomInset),
                    verticalArrangement = spacing,
                ) {
                    featuresSection()
                    permissionsSection()
                }
            }
        } else {
            LazyColumn(
                state = singleState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = listTop, bottom = 16.dp + bottomInset),
                verticalArrangement = spacing,
            ) {
                status()
                actionsSection()
                featuresSection()
                permissionsSection()
            }
        }
    }
}

/** Which sections were folded or unfolded by hand, per section, app-wide: kept while the app runs
 * (across devices, tabs and screens), so each new launch starts again from the defaults - Actions
 * open, the rest folded. */
private val sectionOpenState = mutableMapOf<String, Boolean>()

/** A titled group of rows: one card whose heading row (icon, title, how many entries) folds and
 * unfolds the rows under it. Folded unless [openByDefault] or unfolded by hand earlier in this run
 * (see [sectionOpenState]). [warning] marks the count when something there needs attention. */
@Composable
private fun Section(
    title: String,
    key: String,
    count: Int,
    icon: ImageVector,
    warning: Boolean = false,
    openByDefault: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val context = LocalContext.current
    // Earlier builds kept this across restarts in preferences; drop those leftovers.
    LaunchedEffect(Unit) {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val stale = prefs.all.keys.filter { it.startsWith("weld_device_section_open_") }
        if (stale.isNotEmpty()) prefs.edit().apply { stale.forEach(::remove) }.apply()
    }
    var open by remember { mutableStateOf(sectionOpenState[key] ?: openByDefault) }
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val arrowRotation by animateFloatAsState(if (open) 180f else 0f, label = "arrow")
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = MaterialTheme.shapes.medium,
        tonalElevation = 3.dp,
        modifier = Modifier.fillMaxWidth().weldShadow(MaterialTheme.shapes.medium, 2.dp),
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.VirtualKey)
                        open = !open
                        sectionOpenState[key] = open
                    }
                    .heightIn(min = 60.dp)
                    .padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(36.dp).background(if (warning) colors.errorContainer else colors.secondaryContainer, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        icon,
                        contentDescription = null,
                        tint = if (warning) colors.onErrorContainer else colors.onSecondaryContainer,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.onSurface,
                    modifier = Modifier.padding(start = 16.dp),
                )
                Spacer(Modifier.weight(1f))
                Text(
                    count.toString(),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (warning) colors.onErrorContainer else colors.onSurfaceVariant,
                    modifier = Modifier
                        .background(if (warning) colors.errorContainer else colors.surfaceContainerHighest, CircleShape)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                )
                Icon(
                    Icons.Filled.KeyboardArrowDown,
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.padding(start = 8.dp).rotate(arrowRotation),
                )
            }
            AnimatedVisibility(visible = open, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                Column {
                    HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))
                    content()
                }
            }
        }
    }
}

@Composable
private fun RowDivider() {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), modifier = Modifier.padding(horizontal = 16.dp))
}

@Composable
private fun ActionRow(action: WeldDeviceAction, highlighted: Boolean = false) {
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .searchHighlight(highlighted)
            .clickable {
                haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.VirtualKey)
                action.onClick()
            }
            .heightIn(min = 56.dp)
            .padding(start = 16.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Icon column kept even when an entry has no icon, so every label starts at the same spot.
        Box24 {
            if (action.iconRes != null) {
                Icon(painterResource(action.iconRes), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
            }
        }
        Text(action.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f).padding(start = 16.dp))
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Box24(content: @Composable () -> Unit) {
    androidx.compose.foundation.layout.Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) { content() }
}

@Composable
private fun PermissionRow(name: String, hint: String, required: Boolean, onClick: () -> Unit) {
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.VirtualKey)
                onClick()
            }
            .heightIn(min = 56.dp)
            .padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box24 {
            if (required) {
                Icon(painterResource(R.drawable.ic_warning), contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(24.dp))
            } else {
                Icon(Icons.Outlined.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(24.dp))
            }
        }
        Column(Modifier.weight(1f).padding(start = 16.dp)) {
            Text(name, style = MaterialTheme.typography.bodyLarge)
            Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Android Settings' primary-switch row: the text opens the feature's settings (when it has
 * some), the switch on the other side of the divider turns it on or off. */
@Composable
private fun FeatureRow(
    device: Device,
    pluginKey: String,
    refreshTick: Int,
    onToggled: (String, Boolean) -> Unit,
    onOpenSettings: (String) -> Unit,
    highlighted: Boolean = false,
) {
    val info = remember(pluginKey) { PluginFactory.getPluginInfo(pluginKey) }
    var enabled by remember(device.deviceId, pluginKey, refreshTick) { mutableStateOf(device.isPluginEnabled(pluginKey)) }
    val hasSettings = info.hasSettings && enabled
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val toggle = { value: Boolean ->
        haptics.performHapticFeedback(
            if (value) androidx.compose.ui.hapticfeedback.HapticFeedbackType.ToggleOn else androidx.compose.ui.hapticfeedback.HapticFeedbackType.ToggleOff,
        )
        enabled = value
        onToggled(pluginKey, value)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .searchHighlight(highlighted)
            .clickable {
                if (hasSettings) {
                    haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.VirtualKey)
                    onOpenSettings(pluginKey)
                } else {
                    toggle(!enabled)
                }
            }
            .heightIn(min = 64.dp)
            .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(info.displayName, style = MaterialTheme.typography.bodyLarge)
            Text(
                info.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (hasSettings) {
            VerticalDivider(
                color = MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier.padding(horizontal = 12.dp).height(32.dp),
            )
        } else {
            Spacer(Modifier.width(12.dp))
        }
        Switch(checked = enabled, onCheckedChange = toggle)
    }
}

/** The row a search result asked for: scrolled into view once its section has unfolded, then a
 * soft accent wash fades in and out over it. */
@Composable
private fun Modifier.searchHighlight(highlighted: Boolean): Modifier {
    if (!highlighted) return this
    val requester = remember { BringIntoViewRequester() }
    val wash = remember { Animatable(0f) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    LaunchedEffect(Unit) {
        delay(350) // the section's unfold
        // With room around it: the list runs on under the floating bottom bar, so "just in view"
        // could leave the row behind it.
        val margin = with(density) { 160.dp.toPx() }
        requester.bringIntoView(Rect(0f, -margin / 2, size.width.toFloat(), size.height + margin))
        wash.animateTo(1f, tween(200))
        delay(900)
        wash.animateTo(0f, tween(700))
    }
    val color = MaterialTheme.colorScheme.primary
    return this
        .onSizeChanged { size = it }
        .bringIntoViewRequester(requester)
        .drawBehind { drawRect(color.copy(alpha = 0.22f * wash.value)) }
}

/**
 * A paired device that's away: its features as on its own page, switches and settings working -
 * they're the device's saved settings, picked up when it connects (see
 * Device.getPluginForSettings). Its actions need it connected, so they're left out.
 */
fun LazyListScope.weldOfflineFeatures(
    device: Device,
    refreshTick: Int,
    onFeatureToggled: (pluginKey: String, enabled: Boolean) -> Unit,
    onOpenFeatureSettings: (pluginKey: String) -> Unit,
) {
    item(key = "features") {
        val features = remember(device.deviceId, refreshTick) { PluginFactory.sortPluginList(device.supportedPlugins) }
        Section(stringResource(R.string.weld_device_section_features), "features", features.size, Icons.Filled.Build, openByDefault = true) {
            features.forEachIndexed { index, key ->
                if (index > 0) RowDivider()
                FeatureRow(device, key, refreshTick, onFeatureToggled, onOpenFeatureSettings)
            }
        }
    }
}

/**
 * A device not paired yet: a glimpse of what pairing gives - its features card, blurred and
 * fading out, with a lock saying how many there are. Only the lock's pill can be tapped:
 * [onUnlock] (pointing at the pair button).
 */
fun LazyListScope.weldLockedFeaturesPreview(features: List<String>, onUnlock: () -> Unit) {
    if (features.isEmpty()) return
    item(key = "lockedFeatures") {
        val colors = MaterialTheme.colorScheme
        val label = androidx.compose.ui.res.pluralStringResource(R.plurals.weld_device_locked_features, features.size, features.size)
        // Where the card is on screen (its top and bottom), as the page scrolls: the pill keeps to
        // the part of it in view - see [unlockPillTop].
        val cardSpan = remember { androidx.compose.runtime.mutableStateOf<Pair<Float, Float>?>(null) }
        val visibleArea = LocalLockedPreviewViewport.current
        Box(
            Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
                .onGloballyPositioned { val b = it.boundsInRoot(); cardSpan.value = b.top to b.bottom }
                .clearAndSetSemantics { contentDescription = label },
        ) {
            // The card and its shadow fade out together towards the bottom, through a mask on a
            // layer with room for the shadow - a page-coloured wash over the card couldn't reach
            // the shadow below it, which ended in a hard line.
            Box(
                Modifier
                    .fillMaxWidth()
                    .layout { measurable, constraints ->
                        val r = LOCKED_PREVIEW_SHADOW_ROOM.roundToPx()
                        val placeable = measurable.measure(constraints.offset(2 * r, 2 * r))
                        layout(placeable.width - 2 * r, placeable.height - 2 * r) { placeable.place(-r, -r) }
                    }
                    .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            androidx.compose.ui.graphics.Brush.verticalGradient(
                                0f to androidx.compose.ui.graphics.Color.Black,
                                0.3f to androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.9f),
                                1f to androidx.compose.ui.graphics.Color.Transparent,
                                // Gone by the card's own bottom edge, the shadow below it too.
                                endY = size.height - LOCKED_PREVIEW_SHADOW_ROOM.toPx() * 1.5f,
                            ),
                            blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
                        )
                    }
                    .padding(LOCKED_PREVIEW_SHADOW_ROOM),
            ) {
                // On a dark page a shadow hardly shows, so the card stands out by its edge instead:
                // a thin light rim and a slightly lighter face, plus a faint light from above. On
                // a light page the shadow does it, with only a hairline rim.
                val dark = colors.surface.luminance() < 0.5f
                val cardShape = MaterialTheme.shapes.medium
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    // Raised a touch more than the page's other cards, so the glimpse reads as a
                    // solid card under frosted glass rather than a smudge on the page.
                    color = if (dark) colors.surfaceContainerHigh else colors.surface,
                    tonalElevation = if (dark) 0.dp else 4.dp,
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        if (dark) colors.outline.copy(alpha = 0.55f) else colors.outlineVariant.copy(alpha = 0.6f),
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weldShadow(MaterialTheme.shapes.medium, 6.dp)
                        .then(
                            if (dark) {
                                Modifier.drawWithContent {
                                    drawContent()
                                    drawOutline(
                                        cardShape.createOutline(size, layoutDirection, this),
                                        androidx.compose.ui.graphics.Brush.verticalGradient(
                                            0f to androidx.compose.ui.graphics.Color.White.copy(alpha = 0.06f),
                                            1f to androidx.compose.ui.graphics.Color.Transparent,
                                            endY = 72.dp.toPx(),
                                        ),
                                    )
                                }
                            } else {
                                Modifier
                            },
                        ),
                ) {
                    // The card's contents are blurred, not the card: a blur's layer is square, and
                    // on the card it squared off the rounded corners. Blur where the platform has it
                    // (12+); elsewhere the fade alone hides the detail.
                    Column(
                        Modifier
                            .then(if (android.os.Build.VERSION.SDK_INT >= 31) Modifier.blur(5.dp, androidx.compose.ui.draw.BlurredEdgeTreatment.Unbounded) else Modifier)
                            .alpha(0.75f),
                    ) {
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(36.dp).background(colors.secondaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                                Icon(Icons.Filled.Build, contentDescription = null, tint = colors.onSecondaryContainer, modifier = Modifier.size(18.dp))
                            }
                            Text(stringResource(R.string.weld_device_section_features), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 16.dp))
                        }
                        HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))
                        features.take(LOCKED_PREVIEW_ROWS).forEachIndexed { index, key ->
                            if (index > 0) RowDivider()
                            val info = PluginFactory.getPluginInfo(key)
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(info.displayName, style = MaterialTheme.typography.bodyLarge)
                                    Text(info.description, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Spacer(Modifier.width(12.dp))
                                Switch(checked = info.isEnabledByDefault, onCheckedChange = null, enabled = false)
                            }
                        }
                    }
                }
            }
            val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
            val unlockInteraction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
            var pillHeight by remember { androidx.compose.runtime.mutableIntStateOf(0) }
            Surface(
                shape = CircleShape,
                color = colors.secondaryContainer,
                contentColor = colors.onSecondaryContainer,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .onSizeChanged { pillHeight = it.height }
                    .offset { IntOffset(0, unlockPillTop(cardSpan.value, visibleArea.value, pillHeight)) }
                    .pressScale(unlockInteraction, pressedScale = 0.95f)
                    .weldShadow(CircleShape, 4.dp)
                    .clip(CircleShape)
                    .clickable(interactionSource = unlockInteraction, indication = androidx.compose.material3.ripple(), role = androidx.compose.ui.semantics.Role.Button) {
                        haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.ContextClick)
                        onUnlock()
                    },
            ) {
                Row(Modifier.padding(horizontal = 18.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
    }
}

/** Room around the locked preview card for its shadow, inside the layer that fades it out. */
private val LOCKED_PREVIEW_SHADOW_ROOM = 16.dp

/**
 * The page's visible area (top and bottom on screen, clear of the bottom bar), set by the page
 * showing [weldLockedFeaturesPreview]; null where it isn't known (the pill then sits mid-card).
 */
val LocalLockedPreviewViewport = androidx.compose.runtime.compositionLocalOf<androidx.compose.runtime.State<Pair<Float, Float>?>> {
    androidx.compose.runtime.mutableStateOf(null)
}

/**
 * Where the unlock pill goes in its card ([card]: the card's top and bottom on screen): the
 * middle of the part of the card in view, so it's there without scrolling - sideways, near the
 * pair button it points at - and moves along as the page scrolls, never out of the card, nor
 * onto its faded-out lower part.
 */
private fun androidx.compose.ui.unit.Density.unlockPillTop(card: Pair<Float, Float>?, view: Pair<Float, Float>?, pillHeight: Int): Int {
    if (card == null) return 0
    val (top, bottom) = card
    val height = bottom - top
    val shownTop = (view?.first ?: top).coerceAtLeast(top) - top
    val shownBottom = (view?.second ?: bottom).coerceAtMost(bottom) - top
    val margin = 72.dp.toPx() // below the card's heading row
    val lowest = height * 0.62f - pillHeight / 2f // where the card has mostly faded out
    val centre = ((shownTop + shownBottom) / 2f).coerceIn(margin + pillHeight / 2f, lowest.coerceAtLeast(margin + pillHeight / 2f))
    return (centre - pillHeight / 2f).toInt()
}

/** Enough rows to read as a list, few enough to keep it a glimpse. */
private const val LOCKED_PREVIEW_ROWS = 5

/** A device page's status line, with the device's kind before or after it when Settings put it
 * by the name (the name itself is the page's title). */
@Composable
internal fun StatusTitle(text: String, type: org.kde.kdeconnect.DeviceType?, typeAt: org.kde.kdeconnect.ui.WeldSettings.TypeIcon, copyable: Boolean = false) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val tick = org.kde.kdeconnect.ui.compose.components.rememberCopyTick()
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (type != null && typeAt == org.kde.kdeconnect.ui.WeldSettings.TypeIcon.BEFORE_NAME) DeviceTypeGlyph(type, 18.dp, Modifier.padding(end = 8.dp))
        // Copyable: the text and a copy mark after it, together one tap target.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f, fill = false).then(
                if (!copyable) Modifier else Modifier.clip(MaterialTheme.shapes.extraSmall).clickable {
                    context.getSystemService(android.content.ClipboardManager::class.java)?.setPrimaryClip(android.content.ClipData.newPlainText(text, text))
                    // Android 13 and later say it themselves.
                    if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU) {
                        android.widget.Toast.makeText(context, R.string.weld_device_name_copied, android.widget.Toast.LENGTH_SHORT).show()
                    }
                    tick.copy()
                },
            ),
        ) {
            Text(text, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            if (copyable) {
                org.kde.kdeconnect.ui.compose.components.WeldCopyMark(
                    copied = tick.copied,
                    size = 16.dp,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    copyDescription = stringResource(R.string.weld_device_copy_name),
                    copiedDescription = stringResource(R.string.weld_device_name_copied),
                    modifier = Modifier.padding(start = 6.dp, end = 2.dp),
                )
            }
        }
        if (type != null && typeAt == org.kde.kdeconnect.ui.WeldSettings.TypeIcon.AFTER_NAME) DeviceTypeGlyph(type, 18.dp, Modifier.padding(start = 8.dp))
    }
}
