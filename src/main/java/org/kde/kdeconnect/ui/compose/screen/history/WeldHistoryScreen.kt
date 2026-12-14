/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */

package org.kde.kdeconnect.ui.compose.screen.history

import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import org.kde.kdeconnect.plugins.clipboard.ClipboardPlugin
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.kde.kdeconnect.WeldMessageLog
import org.kde.kdeconnect.WeldMessageLog.Kind
import org.kde.kdeconnect.WeldMessageLog.Topic
import org.kde.kdeconnect.extensions.safeDrawingBottomPadding
import org.kde.kdeconnect.ui.compose.components.scrollEdgeFade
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
    // What was there on opening shows at once; what comes after (new, or put back with Undo)
    // unfolds into its place.
    val atOpening = remember { WeldMessageLog.entries.toSet() }

    val shown = WeldMessageLog.entries.filter { entry ->
        when (kind) {
            null -> true
            CLIPBOARD -> entry.topic == Topic.CLIPBOARD_SENT || entry.topic == Topic.CLIPBOARD_RECEIVED
            else -> entry.kind.name == kind
        } && (query.isBlank() || entry.text.contains(query.trim(), ignoreCase = true) || entry.detail?.contains(query.trim(), ignoreCase = true) == true)
    }
    val days = shown.groupBy { dayStart(it.time) }

    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val anim = rememberHistoryMotion()
    // Scrolled down, the search and the chips stay, a little smaller - out of the way, yet there.
    val scrolled by remember { androidx.compose.runtime.derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0 } }
    val compact by androidx.compose.animation.core.animateFloatAsState(
        if (scrolled) 1f else 0f,
        if (anim.on) androidx.compose.animation.core.tween(anim.ms(240)) else androidx.compose.animation.core.snap(),
        label = "historyHeader",
    )

    Column(modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 8.dp - 4.dp * compact, bottom = 8.dp - 4.dp * compact)
                .shrink(1f - HEADER_SHRINK * compact),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                    modifier = Modifier.weight(1f),
                )
                HoldSendingToggle()
            }
            // Scrolls sideways when the chips don't all fit (large text, narrow screens).
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    null to R.string.weld_history_all,
                    Kind.MESSAGE.name to R.string.weld_history_messages,
                    Kind.EVENT.name to R.string.weld_history_events,
                    CLIPBOARD to R.string.weld_history_clipboard,
                )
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
        // The list goes on under the header: a faint line between them while it does.
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f * compact))
    LazyColumn(
        state = listState,
        modifier = Modifier.weight(1f).fillMaxWidth(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp + bottomInset),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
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
                    modifier = anim.item(this).padding(start = 4.dp, top = 8.dp),
                )
            }
            item(key = "card$day") {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    tonalElevation = 3.dp,
                    modifier = anim.item(this).fillMaxWidth().weldShadow(MaterialTheme.shapes.medium, 2.dp),
                ) {
                    Column {
                        entries.forEachIndexed { index, entry ->
                            androidx.compose.runtime.key(entry.time, entry.topic) {
                                val appears = entry !in atOpening || entry == WeldMessageLog.restored
                                SwipeAway(entry, divided = index > 0, appears = appears) { EntryRow(entry) }
                            }
                        }
                    }
                }
            }
        }
    }
    }
}

/** One entry: its icon, text and time. One with what was shared (a clipboard event's text or
 * image) shows a line of it, and opens on a tap to all of it - selectable, and to copy again. */
@Composable
private fun EntryRow(entry: WeldMessageLog.Entry) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val opens = entry.detail != null || entry.media != null
    var open by rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    val picture by androidx.compose.runtime.produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, entry.media) {
        val file = WeldMessageLog.mediaFile(context, entry) ?: return@produceState
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { android.graphics.BitmapFactory.decodeFile(file.path)?.asImageBitmap() }.getOrNull()
        }
    }
    Column(
        (if (opens) Modifier.clickable { open = !open } else Modifier)
            .fillMaxWidth()
            .then(if (rememberHistoryMotion().on) Modifier.animateContentSize() else Modifier)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        // Every row as tall as one with a line of what was shared under its title, and each line
        // cut short (…) rather than wrapping: a list of even rows.
        Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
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
            Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                Text(
                    entry.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (entry.kind == Kind.MESSAGE) colors.onSurface else colors.onSurfaceVariant,
                    // Open, all of it.
                    maxLines = if (open) Int.MAX_VALUE else 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!open && entry.detail != null) {
                    Text(
                        entry.detail.replace(Regex("""\s+"""), " ").trim(),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
            if (!open) {
                picture?.let {
                    Image(
                        it, contentDescription = null, contentScale = ContentScale.Crop,
                        modifier = Modifier.padding(end = 12.dp).size(36.dp).clip(RoundedCornerShape(6.dp)),
                    )
                }
            }
            Column(Modifier.widthIn(min = 40.dp), horizontalAlignment = Alignment.End) {
                Text(
                    DateFormat.getTimeFormat(context).format(entry.time),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.End,
                )
                // There's more to it: a chevron, turning up while it's open.
                if (opens) {
                    val motion = rememberHistoryMotion()
                    val turn by androidx.compose.animation.core.animateFloatAsState(
                        if (open) 180f else 0f,
                        if (motion.on) androidx.compose.animation.core.tween(motion.ms(220)) else androidx.compose.animation.core.snap(),
                        label = "chevron",
                    )
                    Icon(
                        Icons.Filled.KeyboardArrowDown,
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.padding(top = 2.dp).size(22.dp).graphicsLayer { rotationZ = turn },
                    )
                }
            }
        }
        if (open) {
            Column(Modifier.padding(start = 48.dp, top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                picture?.let {
                    Image(
                        it, contentDescription = null, contentScale = ContentScale.Fit,
                        modifier = Modifier.heightIn(max = 280.dp).clip(RoundedCornerShape(8.dp)),
                    )
                }
                entry.detail?.let { detail ->
                    val scroll = rememberScrollState()
                    // The text, and in its corner the button to copy it again.
                    Surface(shape = RoundedCornerShape(8.dp), color = colors.surfaceContainerHighest, modifier = Modifier.fillMaxWidth()) {
                        Box {
                            SelectionContainer {
                                Text(
                                    detail,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.onSurface,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 280.dp)
                                        .scrollEdgeFade(scroll)
                                        .verticalScroll(scroll)
                                        .padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 48.dp),
                                )
                            }
                            IconButton(onClick = { copyAgain(context, detail) }, modifier = Modifier.align(Alignment.TopEnd)) {
                                Icon(
                                    painterResource(R.drawable.ic_weld_copy_24dp),
                                    contentDescription = stringResource(R.string.weld_history_copy),
                                    tint = colors.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Puts [text] on the clipboard again (and so, with sync on, on the devices too). */
private fun copyAgain(context: android.content.Context, text: String) {
    val clipboard = context.getSystemService(android.content.ClipboardManager::class.java) ?: return
    clipboard.setPrimaryClip(android.content.ClipData.newPlainText(null, text))
    // Android 13 and later say it themselves.
    if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU) {
        android.widget.Toast.makeText(context, R.string.weld_history_copied, android.widget.Toast.LENGTH_SHORT).show()
    }
}

private const val KEY_KIND = "weld_history_kind"

/** The kind filter's value for clipboard events only (sent and received). */
private const val CLIPBOARD = "CLIPBOARD"

/**
 * An entry swiped sideways, either way, is deleted: it folds away, the entries under it sliding
 * up into its room, with Undo on the message saying so (a message the history itself doesn't
 * keep). [appears]: it unfolds into its place (new, or back from Undo) rather than being there.
 */
@Composable
private fun SwipeAway(entry: WeldMessageLog.Entry, divided: Boolean, appears: Boolean, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val snackbar = org.kde.kdeconnect.ui.compose.components.rememberWeldSnackbar()
    val removed = stringResource(R.string.weld_history_removed)
    val undo = stringResource(R.string.weld_history_undo)
    val state = rememberSwipeToDismissBoxState()
    val shown = remember { androidx.compose.animation.core.MutableTransitionState(!appears).apply { targetState = true } }
    // Folded away: only then out of the history (and the message up), so nothing jumps.
    if (shown.isIdle && !shown.currentState && !shown.targetState) {
        androidx.compose.runtime.LaunchedEffect(Unit) {
            WeldMessageLog.remove(context, entry)
            snackbar.show(removed, undo, onAction = { WeldMessageLog.restore(context, entry) }, log = false)
        }
    }
    val anim = rememberHistoryMotion()
    androidx.compose.animation.AnimatedVisibility(
        visibleState = shown,
        enter = if (!anim.on) androidx.compose.animation.EnterTransition.None else
            androidx.compose.animation.expandVertically(androidx.compose.animation.core.tween(anim.ms(260))) +
                androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(anim.ms(260), delayMillis = anim.ms(80))),
        exit = if (!anim.on) androidx.compose.animation.ExitTransition.None else
            androidx.compose.animation.shrinkVertically(androidx.compose.animation.core.tween(anim.ms(280))) +
                androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(anim.ms(200))),
    ) {
        Column {
            if (divided) {
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    modifier = Modifier.padding(start = 64.dp),
                )
            }
            SwipeToDismissBox(
                state = state,
                backgroundContent = {
                    val toStart = state.dismissDirection == SwipeToDismissBoxValue.EndToStart
                    Box(
                        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.errorContainer).padding(horizontal = 24.dp),
                        contentAlignment = if (toStart) Alignment.CenterEnd else Alignment.CenterStart,
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_delete),
                            contentDescription = stringResource(R.string.weld_history_delete),
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                },
                onDismiss = { shown.targetState = false },
            ) {
                // Opaque, so the red behind shows only where the entry has moved away from.
                Surface(color = MaterialTheme.colorScheme.surfaceColorAtElevation(3.dp)) { content() }
            }
        }
    }
}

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

/** How much smaller the header gets with the list scrolled down. */
private const val HEADER_SHRINK = 0.1f

/** The page's animations follow Settings: off ([on] false: things change at once), or at the
 * chosen speed ([ms] scales a duration timed at Fast). */
private class HistoryMotion(val on: Boolean, private val scale: Float) {
    fun ms(fast: Int) = (fast * scale).toInt()

    /** A list item sliding into its new place (eg. when one above goes), when animations are on. */
    fun item(scope: androidx.compose.foundation.lazy.LazyItemScope): Modifier =
        if (on) with(scope) { Modifier.animateItem() } else Modifier
}

@Composable
private fun rememberHistoryMotion(): HistoryMotion {
    val context = LocalContext.current
    return remember { HistoryMotion(org.kde.kdeconnect.ui.WeldSettings.isAnimationsEnabled(context), org.kde.kdeconnect.ui.WeldSettings.animationScale(context)) }
}

/** Lays out at [scale] of its size - taking that much less room, not only drawn smaller - from
 * its top-left corner, its content still laid out for the whole width. */
private fun Modifier.shrink(scale: Float): Modifier = if (scale >= 1f) this else layout { measurable, constraints ->
    val wide = constraints.copy(
        minWidth = (constraints.minWidth / scale).toInt(),
        maxWidth = if (constraints.hasBoundedWidth) (constraints.maxWidth / scale).toInt() else constraints.maxWidth,
    )
    val placeable = measurable.measure(wide)
    layout((placeable.width * scale).roundToInt(), (placeable.height * scale).roundToInt()) {
        placeable.placeWithLayer(0, 0) {
            scaleX = scale
            scaleY = scale
            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
        }
    }
}

/**
 * Holds back what's copied while the History page is open (eg. a text copied from it again, for
 * this phone only): on, nothing copied here is sent to the devices until the page is left. Its
 * place is beside the search, so it's always at hand; whether it's on is kept for next time.
 */
@Composable
private fun HoldSendingToggle() {
    val context = LocalContext.current
    val prefs = remember { androidx.preference.PreferenceManager.getDefaultSharedPreferences(context) }
    var hold by remember { androidx.compose.runtime.mutableStateOf(prefs.getBoolean(KEY_HOLD, false)) }
    val snackbar = org.kde.kdeconnect.ui.compose.components.rememberWeldSnackbar()
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    // Only while the page is in front: left (another tab, another app), copies go out again.
    androidx.compose.runtime.DisposableEffect(lifecycle, hold) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> ClipboardPlugin.holdSending(hold)
                androidx.lifecycle.Lifecycle.Event.ON_PAUSE -> ClipboardPlugin.holdSending(false)
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        if (lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) ClipboardPlugin.holdSending(hold)
        onDispose {
            lifecycle.removeObserver(observer)
            ClipboardPlugin.holdSending(false)
        }
    }
    val label = stringResource(R.string.weld_history_hold_label)
    val onMessage = stringResource(R.string.weld_history_hold_on)
    val offMessage = stringResource(R.string.weld_history_hold_off)
    val colors = MaterialTheme.colorScheme
    androidx.compose.material3.FilledTonalIconToggleButton(
        checked = hold,
        onCheckedChange = {
            hold = it
            prefs.edit().putBoolean(KEY_HOLD, it).apply()
            haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.ContextClick)
            snackbar.show(if (it) onMessage else offMessage, log = false)
        },
        colors = androidx.compose.material3.IconButtonDefaults.filledTonalIconToggleButtonColors(
            checkedContainerColor = colors.tertiaryContainer,
            checkedContentColor = colors.onTertiaryContainer,
        ),
        modifier = Modifier.size(52.dp).semantics { contentDescription = label },
    ) {
        val slash = colors.onTertiaryContainer
        val gap = colors.tertiaryContainer
        Icon(
            painterResource(R.drawable.ic_baseline_content_paste_24),
            contentDescription = null,
            modifier = Modifier.size(22.dp).drawWithContent {
                drawContent()
                // Held: struck through, like a muted sound.
                if (hold) {
                    val a = androidx.compose.ui.geometry.Offset(size.width * 0.08f, size.height * 0.08f)
                    val b = androidx.compose.ui.geometry.Offset(size.width * 0.92f, size.height * 0.92f)
                    drawLine(gap, a, b, strokeWidth = 5.dp.toPx())
                    drawLine(slash, a, b, strokeWidth = 2.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
                }
            },
        )
    }
}

private const val KEY_HOLD = "weld_history_hold_sending"
