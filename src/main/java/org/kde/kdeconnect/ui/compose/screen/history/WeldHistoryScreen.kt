/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */

package org.kde.kdeconnect.ui.compose.screen.history

import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.kde.kdeconnect.WeldMessageLog
import org.kde.kdeconnect.WeldMessageLog.Kind
import org.kde.kdeconnect.WeldMessageLog.Topic
import org.kde.kdeconnect.extensions.safeDrawingBottomPadding
import org.kde.kdeconnect.ui.compose.components.weldShadow
import org.kde.kdeconnect_tp.R
import java.util.Calendar

/**
 * The app's history ([WeldMessageLog]): what it said, and what happened - newest first, a day's
 * entries on one card under that day's heading. Searchable, and narrowed to messages or events.
 */
@Composable
fun WeldHistoryScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    remember { WeldMessageLog.ensureLoaded(context) }
    var query by rememberSaveable { androidx.compose.runtime.mutableStateOf("") }
    // Which kind is shown (all, messages, events) stays as it was left - leaving the history,
    // and the app, included.
    val prefs = remember { androidx.preference.PreferenceManager.getDefaultSharedPreferences(context) }
    var kind by remember { androidx.compose.runtime.mutableStateOf(prefs.getString(KEY_KIND, null)) }
    val bottomInset = safeDrawingBottomPadding().calculateBottomPadding()

    val shown = WeldMessageLog.entries.filter { entry ->
        (kind == null || entry.kind.name == kind) && (query.isBlank() || entry.text.contains(query.trim(), ignoreCase = true))
    }
    val days = shown.groupBy { dayStart(it.time) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp + bottomInset),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "search") {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(stringResource(R.string.weld_history_search)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_weld_search_24dp), contentDescription = null) },
                trailingIcon = if (query.isEmpty()) null else {
                    { IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Clear, contentDescription = null) } }
                },
                singleLine = true,
                shape = RoundedCornerShape(28.dp),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item(key = "kinds") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(null to R.string.weld_history_all, Kind.MESSAGE.name to R.string.weld_history_messages, Kind.EVENT.name to R.string.weld_history_events)
                    .forEach { (value, label) ->
                        FilterChip(
                            selected = kind == value,
                            onClick = {
                                kind = value
                                prefs.edit().putString(KEY_KIND, value).apply()
                            },
                            label = { Text(stringResource(label)) })
                    }
            }
        }
        if (shown.isEmpty()) {
            item(key = "empty") {
                Text(
                    stringResource(if (WeldMessageLog.entries.isEmpty()) R.string.weld_history_empty else R.string.weld_history_no_match),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 32.dp),
                )
            }
        }
        days.forEach { (day, entries) ->
            item(key = "day$day") {
                Text(
                    dayLabel(context, day),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 4.dp, top = 8.dp),
                )
            }
            item(key = "card$day") {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    tonalElevation = 3.dp,
                    modifier = Modifier.fillMaxWidth().weldShadow(MaterialTheme.shapes.medium, 2.dp),
                ) {
                    Column {
                        entries.forEachIndexed { index, entry ->
                            if (index > 0) {
                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                    modifier = Modifier.padding(start = 64.dp),
                                )
                            }
                            EntryRow(entry)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EntryRow(entry: WeldMessageLog.Entry) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val (icon, tint) = when (entry.topic) {
            Topic.NONE -> R.drawable.ic_baseline_info_24 to colors.primary
            Topic.CONNECTED -> R.drawable.ic_weld_power_24dp to colors.tertiary
            Topic.DISCONNECTED -> R.drawable.ic_weld_power_24dp to colors.onSurfaceVariant
            Topic.PAIRING, Topic.PAIRED -> R.drawable.ic_weld_pair_24dp to colors.primary
            Topic.UNPAIRED -> R.drawable.ic_weld_link_off_24dp to colors.error
            Topic.CLIPBOARD_SENT, Topic.CLIPBOARD_RECEIVED -> R.drawable.ic_baseline_content_paste_24 to colors.secondary
        }
        Box(
            Modifier.size(32.dp).background(tint.copy(alpha = 0.14f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(icon), contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
        }
        Text(
            entry.text,
            style = MaterialTheme.typography.bodyMedium,
            color = if (entry.kind == Kind.MESSAGE) colors.onSurface else colors.onSurfaceVariant,
            modifier = Modifier.weight(1f).padding(horizontal = 16.dp),
        )
        Text(
            DateFormat.getTimeFormat(context).format(entry.time),
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurfaceVariant,
            modifier = Modifier.widthIn(min = 40.dp),
            textAlign = TextAlign.End,
        )
    }
}

private const val KEY_KIND = "weld_history_kind"

private fun dayStart(time: Long): Long = Calendar.getInstance().apply {
    timeInMillis = time
    set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
}.timeInMillis

private fun dayLabel(context: android.content.Context, day: Long): String {
    val today = dayStart(System.currentTimeMillis())
    return when (day) {
        today -> context.getString(R.string.weld_history_today)
        today - DateUtils.DAY_IN_MILLIS -> context.getString(R.string.weld_history_yesterday)
        else -> DateUtils.formatDateTime(context, day, DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH)
    }
}
