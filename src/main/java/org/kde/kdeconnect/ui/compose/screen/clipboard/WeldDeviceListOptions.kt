/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */

package org.kde.kdeconnect.ui.compose.screen.clipboard

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.zIndex
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import org.kde.kdeconnect.Device
import org.kde.kdeconnect.KdeConnect
import org.kde.kdeconnect.WeldDeviceAddresses
import org.kde.kdeconnect_tp.R

/** How the Devices page sorts its list. CUSTOM is the user's own, arranged in the sort sheet. */
enum class DeviceSort { STATUS, NAME, LAST_CONNECTED, CUSTOM }

/** The Devices page's groups, in the order the status sort shows them. */
enum class DeviceGroup(val title: Int) {
    CONNECTED(R.string.weld_devices_group_connected),
    AVAILABLE(R.string.weld_devices_group_available),
    AWAY(R.string.weld_devices_group_away),
}

fun Device.group(): DeviceGroup = when {
    isPaired && isReachable -> DeviceGroup.CONNECTED
    isReachable -> DeviceGroup.AVAILABLE
    else -> DeviceGroup.AWAY
}

/**
 * Sort and which groups to show, plus the pinned devices (always on top, in whatever sort) and
 * the custom order (device ids, top first) - all kept across launches. Pins and the custom order
 * aren't a filter, so they don't count against [isDefault] (which tints the filter button).
 */
data class DeviceListOptions(
    val sort: DeviceSort = DeviceSort.STATUS,
    val hidden: Set<DeviceGroup> = emptySet(),
    val pinned: Set<String> = emptySet(),
    val order: List<String> = emptyList(),
) {
    val isDefault get() = sort == DeviceSort.STATUS && hidden.isEmpty()

    /** Back to the default sort and filter; pins and the custom order stay. */
    fun reset() = copy(sort = DeviceSort.STATUS, hidden = emptySet())

    fun togglePin(device: Device) =
        copy(pinned = if (device.deviceId in pinned) pinned - device.deviceId else pinned + device.deviceId)

    fun apply(context: Context, devices: Collection<Device>, query: String): List<Device> {
        val q = query.trim()
        val shown = devices.filter { (it.isReachable || it.isPaired) && it.group() !in hidden }
            .filter { q.isEmpty() || it.name.contains(q, ignoreCase = true) || it.lanAddresses.any { a -> a.contains(q) } }
        return sorted(context, shown, sort)
            // Pinned ones first, keeping the sort among them (sortedBy is stable).
            .sortedBy { it.deviceId !in pinned }
    }

    /** Every listed device (no filter, no pins) in the custom order: what the sheet arranges. */
    fun customOrder(context: Context, devices: Collection<Device>): List<Device> =
        sorted(context, devices.filter { it.isReachable || it.isPaired }, DeviceSort.CUSTOM)

    private fun sorted(context: Context, devices: List<Device>, sort: DeviceSort): List<Device> {
        val byName = compareBy(String.CASE_INSENSITIVE_ORDER) { d: Device -> d.name }
        return when (sort) {
            DeviceSort.STATUS -> devices.sortedWith(compareBy<Device> { it.group().ordinal }.then(byName))
            DeviceSort.NAME -> devices.sortedWith(byName)
            // Connected ones first (they're connected now), then most recently seen.
            DeviceSort.LAST_CONNECTED -> devices.sortedWith(
                compareByDescending<Device> { it.isReachable }
                    .thenByDescending { WeldDeviceAddresses.lastConnectedAt(context, it.deviceId) }
                    .then(byName),
            )
            // As arranged; devices not arranged yet (new ones) go last, by name.
            DeviceSort.CUSTOM -> devices.sortedWith(
                compareBy<Device> { order.indexOf(it.deviceId).let { i -> if (i < 0) Int.MAX_VALUE else i } }.then(byName),
            )
        }
    }

    /** The heading of the section [device] is listed under: Pinned, its status group (status
     * sort), or "Other devices" below the pinned ones in the other sorts. */
    fun sectionOf(device: Device): Int = when {
        device.deviceId in pinned -> R.string.weld_devices_group_pinned
        sort == DeviceSort.STATUS -> device.group().title
        else -> R.string.weld_devices_group_others
    }

    companion object {
        private const val KEY_SORT = "weld_devices_sort"
        private const val KEY_HIDDEN = "weld_devices_hidden_groups"
        private const val KEY_PINNED = "weld_devices_pinned"
        private const val KEY_ORDER = "weld_devices_custom_order"

        fun load(context: Context): DeviceListOptions {
            val prefs = PreferenceManager.getDefaultSharedPreferences(context)
            val sort = prefs.getString(KEY_SORT, null)?.let { runCatching { DeviceSort.valueOf(it) }.getOrNull() } ?: DeviceSort.STATUS
            val hidden = prefs.getStringSet(KEY_HIDDEN, emptySet())!!.mapNotNull { runCatching { DeviceGroup.valueOf(it) }.getOrNull() }.toSet()
            val pinned = prefs.getStringSet(KEY_PINNED, emptySet())!!.toSet()
            val order = prefs.getString(KEY_ORDER, "")!!.split(',').filter { it.isNotEmpty() }
            return DeviceListOptions(sort, hidden, pinned, order)
        }

        fun save(context: Context, options: DeviceListOptions) {
            PreferenceManager.getDefaultSharedPreferences(context).edit {
                putString(KEY_SORT, options.sort.name)
                putStringSet(KEY_HIDDEN, options.hidden.map { it.name }.toSet())
                putStringSet(KEY_PINNED, options.pinned)
                putString(KEY_ORDER, options.order.joinToString(","))
            }
        }
    }
}

/** Sort and filter, in a bottom sheet from the toolbar's filter button. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DeviceListOptionsSheet(options: DeviceListOptions, onChange: (DeviceListOptions) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 16.dp)) {
            SheetLabel(stringResource(R.string.weld_devices_sort_by))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    DeviceSort.STATUS to R.string.weld_devices_sort_status,
                    DeviceSort.NAME to R.string.weld_devices_sort_name,
                    DeviceSort.LAST_CONNECTED to R.string.weld_devices_sort_last_connected,
                    DeviceSort.CUSTOM to R.string.weld_devices_sort_custom,
                ).forEach { (sort, label) ->
                    Chip(stringResource(label), options.sort == sort) { onChange(options.copy(sort = sort)) }
                }
            }
            // The custom order is arranged right here, by dragging.
            if (options.sort == DeviceSort.CUSTOM) {
                val devices = options.customOrder(context, KdeConnect.getInstance().devices.values)
                SheetLabel(stringResource(R.string.weld_devices_arrange), Modifier.padding(top = 16.dp))
                if (devices.isEmpty()) {
                    Text(
                        stringResource(R.string.weld_devices_arrange_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    ArrangeList(devices, options.pinned) { onChange(options.copy(order = it)) }
                }
            }
            SheetLabel(stringResource(R.string.weld_devices_show), Modifier.padding(top = 16.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DeviceGroup.entries.forEach { group ->
                    val shown = group !in options.hidden
                    Chip(stringResource(group.title), shown) {
                        onChange(options.copy(hidden = if (shown) options.hidden + group else options.hidden - group))
                    }
                }
            }
            if (!options.isDefault) {
                TextButton(onClick = { onChange(options.reset()) }, modifier = Modifier.padding(top = 8.dp)) {
                    Text(stringResource(R.string.weld_devices_options_reset))
                }
            }
        }
    }
}

/**
 * The devices in the custom order, each with a drag handle: hold the handle and move it up or
 * down; the others make room as it passes them. [onArranged] gets the new order (device ids,
 * top first) when it's dropped.
 */
@Composable
private fun ArrangeList(devices: List<Device>, pinned: Set<String>, onArranged: (List<String>) -> Unit) {
    val haptics = LocalHapticFeedback.current
    var items by remember(devices.map { it.deviceId }) { mutableStateOf(devices) }
    var draggingId by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    val heights = remember { mutableMapOf<String, Int>() }
    Column(Modifier.fillMaxWidth()) {
        items.forEach { device ->
            key(device.deviceId) {
                val dragging = draggingId == device.deviceId
                val elevation by animateDpAsState(if (dragging) 6.dp else 0.dp, label = "drag")
                // The gap between cards is inside the measured height, so swapping by a
                // neighbour's height lands exactly on its place.
                Box(
                    Modifier
                        .fillMaxWidth()
                        .onSizeChanged { heights[device.deviceId] = it.height }
                        .zIndex(if (dragging) 1f else 0f)
                        .graphicsLayer { translationY = if (dragging) dragOffset else 0f }
                        .padding(vertical = 3.dp),
                ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (dragging) MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.surfaceContainerHigh,
                    shadowElevation = elevation,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(start = 16.dp, top = 2.dp, bottom = 2.dp),
                    ) {
                        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                device.name,
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (device.deviceId in pinned) PinMark(Modifier.padding(start = 6.dp))
                        }
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(48.dp)
                                .pointerInput(device.deviceId) {
                                    fun move(by: Int) {
                                        val i = items.indexOfFirst { it.deviceId == device.deviceId }
                                        items = items.toMutableList().apply { add(i + by, removeAt(i)) }
                                        haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                                    }
                                    fun end() {
                                        draggingId = null
                                        dragOffset = 0f
                                        onArranged(items.map { it.deviceId })
                                    }
                                    detectDragGestures(
                                        onDragStart = {
                                            draggingId = device.deviceId
                                            dragOffset = 0f
                                            haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                                        },
                                        onDragEnd = ::end,
                                        onDragCancel = ::end,
                                    ) { change, amount ->
                                        change.consume()
                                        dragOffset += amount.y
                                        val i = items.indexOfFirst { it.deviceId == device.deviceId }
                                        // Past half of the neighbour: swap places with it.
                                        if (dragOffset > 0 && i < items.lastIndex) {
                                            val h = heights[items[i + 1].deviceId] ?: return@detectDragGestures
                                            if (dragOffset > h / 2f) { move(1); dragOffset -= h }
                                        } else if (dragOffset < 0 && i > 0) {
                                            val h = heights[items[i - 1].deviceId] ?: return@detectDragGestures
                                            if (-dragOffset > h / 2f) { move(-1); dragOffset += h }
                                        }
                                    }
                                },
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_weld_drag_handle_24dp),
                                contentDescription = stringResource(R.string.weld_devices_drag_to_arrange, device.name),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                }
            }
        }
    }
}

/** The small pin shown next to a pinned device's name. */
@Composable
fun PinMark(modifier: Modifier = Modifier) {
    Icon(
        painterResource(R.drawable.ic_weld_pin_24dp),
        contentDescription = stringResource(R.string.weld_devices_pinned),
        tint = MaterialTheme.colorScheme.primary,
        modifier = modifier.size(14.dp),
    )
}

@Composable
private fun SheetLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(bottom = 8.dp),
    )
}

@Composable
private fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        leadingIcon = if (selected) {
            { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
        } else {
            null
        },
    )
}

/** The search field over the list, opened from the toolbar's search button; focused at once. */
@Composable
fun DeviceSearchField(query: String, onQueryChange: (String) -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        placeholder = { Text(stringResource(R.string.weld_devices_search_hint)) },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        trailingIcon = {
            IconButton(onClick = onClose) {
                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.weld_devices_search_close))
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        shape = RoundedCornerShape(28.dp),
        colors = OutlinedTextFieldDefaults.colors(
            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = modifier.fillMaxWidth().focusRequester(focus),
    )
}
