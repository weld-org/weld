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
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import org.kde.kdeconnect.Device
import org.kde.kdeconnect.WeldDeviceAddresses
import org.kde.kdeconnect_tp.R

/** How the Devices page sorts its list. */
enum class DeviceSort { STATUS, NAME, LAST_CONNECTED }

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

/** Sort and which groups to show - kept across launches. */
data class DeviceListOptions(val sort: DeviceSort = DeviceSort.STATUS, val hidden: Set<DeviceGroup> = emptySet()) {
    val isDefault get() = this == DeviceListOptions()

    fun apply(context: Context, devices: Collection<Device>, query: String): List<Device> {
        val q = query.trim()
        val shown = devices.filter { (it.isReachable || it.isPaired) && it.group() !in hidden }
            .filter { q.isEmpty() || it.name.contains(q, ignoreCase = true) || it.lanAddresses.any { a -> a.contains(q) } }
        val byName = compareBy(String.CASE_INSENSITIVE_ORDER) { d: Device -> d.name }
        return when (sort) {
            DeviceSort.STATUS -> shown.sortedWith(compareBy<Device> { it.group().ordinal }.then(byName))
            DeviceSort.NAME -> shown.sortedWith(byName)
            // Connected ones first (they're connected now), then most recently seen.
            DeviceSort.LAST_CONNECTED -> shown.sortedWith(
                compareByDescending<Device> { it.isReachable }
                    .thenByDescending { WeldDeviceAddresses.lastConnectedAt(context, it.deviceId) }
                    .then(byName),
            )
        }
    }

    companion object {
        private const val KEY_SORT = "weld_devices_sort"
        private const val KEY_HIDDEN = "weld_devices_hidden_groups"

        fun load(context: Context): DeviceListOptions {
            val prefs = PreferenceManager.getDefaultSharedPreferences(context)
            val sort = prefs.getString(KEY_SORT, null)?.let { runCatching { DeviceSort.valueOf(it) }.getOrNull() } ?: DeviceSort.STATUS
            val hidden = prefs.getStringSet(KEY_HIDDEN, emptySet())!!.mapNotNull { runCatching { DeviceGroup.valueOf(it) }.getOrNull() }.toSet()
            return DeviceListOptions(sort, hidden)
        }

        fun save(context: Context, options: DeviceListOptions) {
            PreferenceManager.getDefaultSharedPreferences(context).edit {
                putString(KEY_SORT, options.sort.name)
                putStringSet(KEY_HIDDEN, options.hidden.map { it.name }.toSet())
            }
        }
    }
}

/** Sort and filter, in a bottom sheet from the toolbar's filter button. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DeviceListOptionsSheet(options: DeviceListOptions, onChange: (DeviceListOptions) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 16.dp)) {
            SheetLabel(stringResource(R.string.weld_devices_sort_by))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    DeviceSort.STATUS to R.string.weld_devices_sort_status,
                    DeviceSort.NAME to R.string.weld_devices_sort_name,
                    DeviceSort.LAST_CONNECTED to R.string.weld_devices_sort_last_connected,
                ).forEach { (sort, label) ->
                    Chip(stringResource(label), options.sort == sort) { onChange(options.copy(sort = sort)) }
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
                TextButton(onClick = { onChange(DeviceListOptions()) }, modifier = Modifier.padding(top = 8.dp)) {
                    Text(stringResource(R.string.weld_devices_options_reset))
                }
            }
        }
    }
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
