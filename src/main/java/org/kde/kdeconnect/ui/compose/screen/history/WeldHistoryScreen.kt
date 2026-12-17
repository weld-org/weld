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
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.TextButton
import androidx.compose.animation.togetherWith
import kotlinx.coroutines.launch
import androidx.compose.ui.composed
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.drawBehind
import org.kde.kdeconnect.ui.compose.components.scrollHint
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.gestures.draggable
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.verticalScrollAxisRange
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
import androidx.compose.ui.unit.em
import org.kde.kdeconnect.WeldMessageLog
import org.kde.kdeconnect.WeldMessageLog.Kind
import org.kde.kdeconnect.WeldMessageLog.Topic
import org.kde.kdeconnect.extensions.safeDrawingBottomPadding
import org.kde.kdeconnect.ui.compose.components.scrollEdgeFade
import org.kde.kdeconnect.ui.compose.components.weldShadow
import org.kde.kdeconnect_tp.R
import org.kde.kdeconnect.ui.compose.components.pinchToPeek
import java.util.Calendar

/** Entries chosen in the history, for back to let go of first (see the Devices page's back). */
object HistorySelection {
    internal var clear: (() -> Unit)? = null

    /** Lets go of the chosen entries, if any: true if there were. */
    fun clearIfAny(): Boolean {
        val clear = clear ?: return false
        clear()
        return true
    }
}

/**
 * The app's history ([WeldMessageLog]): what it said, and what happened - newest first, a day's
 * entries on one card under that day's heading. Searchable, and narrowed to messages or events.
 */
@Composable
fun WeldHistoryScreen(modifier: Modifier = Modifier, onScreen: Boolean = true) {
    val context = LocalContext.current
    // Read again as the page shows (kept between visits), but a new motion - which every row
    // reads - only when the setting did change.
    val on = org.kde.kdeconnect.ui.WeldSettings.isAnimationsEnabled(context)
    val scale = org.kde.kdeconnect.ui.WeldSettings.animationScale(context)
    val motion = remember(on, scale) { HistoryMotion(on, scale) }
    androidx.compose.runtime.CompositionLocalProvider(LocalHistoryMotion provides motion) { HistoryPage(modifier, onScreen) }
}


@Composable
private fun HistoryPage(modifier: Modifier, onScreen: Boolean) {
    val context = LocalContext.current
    remember { WeldMessageLog.ensureLoaded(context) }
    var query by rememberSaveable { androidx.compose.runtime.mutableStateOf("") }
    // Which kind is shown (all, messages, events) stays as it was left - leaving the history,
    // and the app, included.
    val prefs = remember { androidx.preference.PreferenceManager.getDefaultSharedPreferences(context) }
    // Never chosen yet: Clipboard, the one most looked for. ALL_KINDS stands for All once chosen.
    var kind by remember {
        androidx.compose.runtime.mutableStateOf(
            if (!prefs.contains(KEY_KIND)) CLIPBOARD else prefs.getString(KEY_KIND, null).takeUnless { it == ALL_KINDS },
        )
    }
    val bottomInset = safeDrawingBottomPadding().calculateBottomPadding()
    // What was there on opening shows at once; what comes after (new, or put back with Undo)
    // unfolds into its place.
    val atOpening = remember { WeldMessageLog.entries.toSet() }
    // Chosen with a long press, to delete together; and those folding away, deleted.
    var selected by remember { androidx.compose.runtime.mutableStateOf(emptySet<WeldMessageLog.Entry>()) }
    var deleting by remember { androidx.compose.runtime.mutableStateOf(emptySet<WeldMessageLog.Entry>()) }
    val selecting = selected.isNotEmpty()
    androidx.activity.compose.BackHandler(enabled = selecting) { selected = emptySet() }
    // Back with entries chosen lets go of them, whichever back callback gets it first - the
    // bottom bar's is added again each time the app comes back, ahead of this one (it asks
    // HistorySelection, through the Devices page).
    androidx.compose.runtime.DisposableEffect(selecting) {
        val clear = { selected = emptySet() }
        if (selecting) HistorySelection.clear = clear
        onDispose { if (HistorySelection.clear === clear) HistorySelection.clear = null }
    }

    // Worked out again only when the entries, the filter or the search change - not on every
    // frame of a scroll.
    val shown by remember(kind, query) {
        androidx.compose.runtime.derivedStateOf {
            WeldMessageLog.entries.filter { entry ->
                when (kind) {
                    null -> true
                    CLIPBOARD -> entry.topic == Topic.CLIPBOARD_SENT || entry.topic == Topic.CLIPBOARD_RECEIVED
                    else -> entry.kind.name == kind
                } && (query.isBlank() || entry.text.contains(query.trim(), ignoreCase = true) || entry.detail?.contains(query.trim(), ignoreCase = true) == true)
            }
        }
    }
    // Every day there at a glance, each with only its newest [DAY_FIRST] at first - and more, a
    // few at a time, on asking. Back to that when the filter or search changes, and when the page
    // is left.
    var perDay by remember(kind, query) { androidx.compose.runtime.mutableStateOf(emptyMap<Long, Int>()) }
    val allDays = remember(shown) { shown.groupBy { dayStart(it.time) } }
    val days = remember(allDays, perDay) { allDays.mapValues { (day, entries) -> entries.take(perDay[day] ?: DAY_FIRST) } }
    val visible = remember(days) { days.values.flatten() }
    val entryOfKey = remember(visible) { visible.associateBy { entryKey(it) } }
    // Chosen ones the filter or search no longer shows aren't deleted unseen.
    if (selecting && !visible.containsAll(selected)) selected = selected.intersect(visible.toSet())
    // Each row's day, by its key in the list - for the day pinned over the list while scrolling.
    val dayOfKey = remember(days) {
        HashMap<Any, Long>().also { map ->
            days.forEach { (day, entries) ->
                map["day$day"] = day
                map["more$day"] = day
                entries.forEach { map[entryKey(it)] = day }
            }
        }
    }

    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val anim = rememberHistoryMotion()
    val density = androidx.compose.ui.platform.LocalDensity.current
    // The header keeps its size and place; scrolled away from the top, a soft shadow comes in
    // under it, where the list goes beneath. Read only while drawing that shadow.
    val scrolled by remember(listState) { androidx.compose.runtime.derivedStateOf { listState.canScrollBackward } }
    val shade = androidx.compose.animation.core.animateFloatAsState(
        if (scrolled) 1f else 0f,
        if (anim.on) androidx.compose.animation.core.tween(anim.ms(220)) else androidx.compose.animation.core.snap(),
        label = "historyHeaderShade",
    )
    var headerPx by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val headerHeight = with(density) { headerPx.toDp() }

    // Left, the page is kept (built, hidden) for next time: it comes back as a fresh one would -
    // at the top, nothing searched or chosen.
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    androidx.compose.runtime.LaunchedEffect(onScreen) {
        // Shown again: never with the keyboard up from a search left typed in (the field would
        // otherwise take its focus back, keyboard and all).
        focus.clearFocus(force = true)
        if (onScreen) return@LaunchedEffect
        selected = emptySet()
        query = ""
        perDay = emptyMap()
        listState.scrollToItem(0)
    }

    // An entry the app's search asked for: opened as a tap on its row would.
    var fromSearch by remember { androidx.compose.runtime.mutableStateOf<WeldMessageLog.Entry?>(null) }
    androidx.compose.runtime.LaunchedEffect(onScreen, org.kde.kdeconnect.ui.WeldSearch.historyRequests) {
        if (!onScreen) return@LaunchedEffect
        val wanted = org.kde.kdeconnect.ui.WeldSearch.takeHistoryEntry() ?: return@LaunchedEffect
        fromSearch = WeldMessageLog.entries.firstOrNull { it.time == wanted.time && it.topic.name == wanted.topic }
    }
    fromSearch?.let { entry ->
        val line = remember(entry) { EntryLine.of(context, entry) }
        EntryDialog(entry, line, thumb = null, onDismiss = { fromSearch = null })
    }

    run {
    androidx.compose.foundation.layout.BoxWithConstraints(modifier.fillMaxSize()) {
    val pageWidth = maxWidth
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .dragToSelect(
                listState = listState,
                entryOf = { key -> entryOfKey[key] },
                order = visible,
                selected = { selected },
                onSelected = { selected = it },
                // The list's top is under the header, its bottom under the bar.
                topEdge = headerPx.toFloat(),
                bottomEdge = with(density) { bottomInset.toPx() },
            ),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = headerHeight + 4.dp, bottom = 16.dp + bottomInset),
    ) {
        if (shown.isEmpty()) {
            item(key = "empty") {
                Text(
                    if (WeldMessageLog.entries.isEmpty()) {
                        stringResource(R.string.weld_history_empty, org.kde.kdeconnect.ui.WeldHistoryKeep.text(context, WeldMessageLog.keepMinutes(context)))
                    } else stringResource(R.string.weld_history_no_match),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 32.dp),
                )
            }
        }
        days.forEach { (day, entries) ->
            item(key = "day$day", contentType = "day") {
                Text(
                    dayLabel(context, day),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = anim.item(this).padding(start = 4.dp, top = 16.dp, bottom = 8.dp),
                )
            }
            // Each entry an item of its own - only those on screen are built - together drawn as
            // the day's one card: rounded at its first and last.
            entries.forEachIndexed { index, entry ->
                item(key = entryKey(entry), contentType = "entry") {
                    val radius = 12.dp
                    val shape = RoundedCornerShape(
                        topStart = if (index == 0) radius else 0.dp,
                        topEnd = if (index == 0) radius else 0.dp,
                        bottomStart = if (index == entries.lastIndex) radius else 0.dp,
                        bottomEnd = if (index == entries.lastIndex) radius else 0.dp,
                    )
                    val isSelected = entry in selected
                    Surface(shape = shape, tonalElevation = 3.dp, modifier = anim.item(this).fillMaxWidth()) {
                        SwipeAway(
                            entry,
                            divided = index > 0,
                            appears = entry !in atOpening || entry in WeldMessageLog.restored,
                            selected = isSelected,
                            swipeable = !selecting,
                            deleting = entry in deleting,
                        ) {
                            EntryRow(
                                entry,
                                selecting = selecting,
                                selected = isSelected,
                                onSelect = { selected = if (isSelected) selected - entry else selected + entry },
                            )
                        }
                    }
                }
            }
            // The rest of the day, a few at a time.
            val left = (allDays[day]?.size ?: 0) - entries.size
            if (left > 0) {
                item(key = "more$day", contentType = "more") {
                    Box(anim.item(this).fillMaxWidth().padding(top = 4.dp), contentAlignment = Alignment.Center) {
                        androidx.compose.material3.TextButton(onClick = { perDay = perDay + (day to entries.size + DAY_MORE) }) {
                            val more = minOf(left, DAY_MORE)
                            Text(androidx.compose.ui.res.pluralStringResource(R.plurals.weld_history_show_more, more, more))
                        }
                    }
                }
            }
        }
        // Under it all: how much there is, what it takes on the phone, and for how long it's kept.
        if (WeldMessageLog.entries.isNotEmpty()) {
            item(key = "footer", contentType = "footer") { HistoryFooter() }
        }
    }
    // The header over the list's top: search, the hold toggle and the filters - or, while
    // entries are chosen, how many and what to do with them.
    val snackbar = org.kde.kdeconnect.ui.compose.components.rememberWeldSnackbar()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val pageColor = MaterialTheme.colorScheme.background
    // Wide (landscape, tablets): the filters beside the search rather than under it - a row less
    // above the list, where height is short.
    val wide = pageWidth >= WIDE_HEADER
    val filters: @Composable () -> Unit = {
        FilterChips(kind, fill = !wide) { value ->
            kind = value
            prefs.edit().putString(KEY_KIND, value ?: ALL_KINDS).apply()
            // The newest of what's now shown first.
            scope.launch { listState.scrollToItem(0) }
        }
    }
    // The day of what's at the list's top, pinned under the header once its own heading has
    // scrolled away - pushed up by the next day's heading as it comes, which then takes its place.
    var barPx by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val pinned by remember(listState, dayOfKey) {
        androidx.compose.runtime.derivedStateOf { pinnedDay(listState.layoutInfo, dayOfKey, days.keys.toList(), barPx, density) }
    }
    pinned?.let { (day, shift) ->
        Text(
            dayLabel(context, day),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .offset { androidx.compose.ui.unit.IntOffset(0, headerPx + shift) }
                .fillMaxWidth()
                .onSizeChanged { barPx = it.height }
                .background(pageColor)
                .padding(start = 20.dp, top = 8.dp, bottom = 8.dp),
        )
    }
    Column(
        Modifier
            .fillMaxWidth()
            .onSizeChanged { headerPx = it.height }
            .background(pageColor)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            androidx.compose.animation.AnimatedContent(
                selecting,
                transitionSpec = {
                    if (!anim.on) {
                        androidx.compose.animation.EnterTransition.None togetherWith androidx.compose.animation.ExitTransition.None
                    } else {
                        (androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(anim.ms(200), delayMillis = anim.ms(60))) +
                            androidx.compose.animation.slideInVertically(androidx.compose.animation.core.tween(anim.ms(260))) { -it / 3 }) togetherWith
                            (androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(anim.ms(140))) +
                                androidx.compose.animation.slideOutVertically(androidx.compose.animation.core.tween(anim.ms(260))) { it / 3 })
                    }
                },
                label = "historyHeaderMode",
                modifier = Modifier.weight(1f),
            ) { choosing ->
                if (choosing) {
                    SelectionBar(
                        count = selected.size,
                        allChosen = selected.size == visible.size,
                        onClose = { selected = emptySet() },
                        onAll = { selected = if (selected.size == visible.size) emptySet() else visible.toSet() },
                        onDelete = {
                            val batch = selected.toList()
                            selected = emptySet()
                            deleting = batch.toSet()
                            scope.launch {
                                // Once they've folded away, out of the history - with Undo.
                                kotlinx.coroutines.delay(if (anim.on) anim.ms(300).toLong() else 0L)
                                WeldMessageLog.removeAll(context, batch)
                                deleting = emptySet()
                                snackbar.show(
                                    context.resources.getQuantityString(R.plurals.weld_history_removed_count, batch.size, batch.size),
                                    context.getString(R.string.weld_history_undo),
                                    onAction = { WeldMessageLog.restoreAll(context, batch) },
                                    log = false,
                                )
                            }
                        },
                    )
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SearchField(query, onChange = { query = it }, modifier = Modifier.weight(1f))
                        HoldSendingToggle()
                    }
                }
            }
            if (wide) filters()
        }
        if (!wide) filters()
    }
    // Where the list goes under the header: a faint line and a short shadow, once scrolled.
    val shadow = MaterialTheme.colorScheme.scrim
    val lineColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
    Box(
        Modifier
            .fillMaxWidth()
            .height(10.dp)
            .offset { androidx.compose.ui.unit.IntOffset(0, headerPx + (pinned?.let { barPx + it.second } ?: 0)) }
            .drawBehind {
                val a = shade.value
                if (a == 0f) return@drawBehind
                drawRect(
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        listOf(shadow.copy(alpha = 0.22f * a), shadow.copy(alpha = 0f)),
                    ),
                )
                drawRect(lineColor.copy(alpha = lineColor.alpha * a), size = androidx.compose.ui.geometry.Size(size.width, 1.dp.toPx()))
            },
    )
    }
    }
}


/**
 * All, then the rest in alphabetical order - which puts Clipboard, the one most looked for,
 * first. Each with the symbol its entries carry. Always all in sight: when they don't fit as they
 * are, closer together; then only the chosen one with its symbol; then none (only for very large
 * text does the row still scroll sideways). [fill]: spread over the whole width, edge to edge.
 */
@Composable
private fun FilterChips(kind: String?, fill: Boolean, onPick: (String?) -> Unit) {
    val context = LocalContext.current
    val filters = remember {
        listOf(
            Triple(null, R.string.weld_history_all, R.drawable.ic_weld_history_all_24dp),
            Triple(CLIPBOARD, R.string.weld_history_clipboard, R.drawable.ic_baseline_content_paste_24),
            Triple(Kind.EVENT.name, R.string.weld_history_events, R.drawable.ic_weld_power_24dp),
            Triple(Kind.MESSAGE.name, R.string.weld_history_messages, R.drawable.ic_baseline_info_24),
        ).sortedBy { (value, label, _) -> if (value == null) "" else context.getString(label) }
    }
    // Symbols: 2 all, 1 the chosen one's, 0 none. [tight]: less room after each label.
    val tightEnd = with(androidx.compose.ui.platform.LocalDensity.current) { 6.dp.roundToPx() }
    val chips: @Composable (symbols: Int, tight: Boolean) -> Unit = { symbols, tight ->
        filters.forEach { (value, label, icon) ->
            val chosen = kind == value
            FilterChip(
                selected = chosen,
                onClick = { onPick(value) },
                leadingIcon = if (symbols == 2 || (symbols == 1 && chosen)) {
                    { Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
                } else {
                    null
                },
                label = {
                    Text(
                        stringResource(label),
                        maxLines = 1,
                        modifier = if (!tight) Modifier else Modifier.layout { measurable, constraints ->
                            val placeable = measurable.measure(constraints)
                            layout(placeable.width - tightEnd, placeable.height) { placeable.placeRelative(0, 0) }
                        },
                    )
                },
            )
        }
    }
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.then(if (fill) Modifier.fillMaxWidth() else Modifier)) {
        val room = if (constraints.hasBoundedWidth) constraints.maxWidth else Int.MAX_VALUE
        Box(Modifier.horizontalScroll(rememberScrollState())) {
            androidx.compose.ui.layout.SubcomposeLayout { _ ->
                // Tried in turn until one fits: (symbols, gap, tight) - every symbol kept as long
                // as it can be.
                val tries = listOf(Triple(2, 8.dp, false), Triple(2, 4.dp, false), Triple(2, 4.dp, true), Triple(1, 4.dp, false), Triple(0, 4.dp, false))
                var placeables = emptyList<androidx.compose.ui.layout.Placeable>()
                var gap = 0
                var total = 0
                // What fit last time at this width starts the tries: building the chips again for
                // each that doesn't fit cost the page's opening most of its time.
                val fitKey = "$room:$kind:$fontScale:$density"
                val from = chipFit[fitKey] ?: 0
                for ((index, attempt) in tries.withIndex()) {
                    if (index < from) continue
                    val (symbols, spacing, tight) = attempt
                    gap = spacing.roundToPx()
                    placeables = subcompose("chips$index") { chips(symbols, tight) }.map { it.measure(androidx.compose.ui.unit.Constraints()) }
                    total = placeables.sumOf { it.width } + gap * (placeables.size - 1)
                    if (total <= room) {
                        chipFit[fitKey] = index
                        break
                    }
                }
                val width = if (fill && total < room) room else total
                val spread = if (placeables.size > 1) (width - total) / (placeables.size - 1) else 0
                layout(width, placeables.maxOfOrNull { it.height } ?: 0) {
                    var x = 0
                    placeables.forEach {
                        it.placeRelative(x, 0)
                        x += it.width + gap + spread
                    }
                }
            }
        }
    }
}

/** Which of the filters' tries fit, by width, chosen filter and text size. */
private val chipFit = HashMap<String, Int>()

/** From this page width the filters sit beside the search (leaving it room enough). */
private val WIDE_HEADER = 680.dp

/** While entries are chosen, in the search's place: how many, all of them, delete them. */
@Composable
private fun SelectionBar(count: Int, allChosen: Boolean, onClose: () -> Unit, onAll: () -> Unit, onDelete: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(28.dp), color = colors.secondaryContainer, modifier = Modifier.fillMaxWidth().height(56.dp)) {
        Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) {
                Icon(Icons.Filled.Close, contentDescription = stringResource(android.R.string.cancel), tint = colors.onSecondaryContainer)
            }
            Text(
                pluralStringResource(R.plurals.weld_history_selected, count, count),
                style = MaterialTheme.typography.titleMedium,
                color = colors.onSecondaryContainer,
                modifier = Modifier.weight(1f).padding(start = 4.dp),
            )
            TextButton(onClick = onAll) {
                Text(stringResource(if (allChosen) R.string.weld_history_select_none else R.string.weld_history_select_all))
            }
            androidx.compose.material3.FilledIconButton(
                onClick = onDelete,
                colors = androidx.compose.material3.IconButtonDefaults.filledIconButtonColors(containerColor = colors.error, contentColor = colors.onError),
            ) {
                Icon(painterResource(R.drawable.ic_delete), contentDescription = stringResource(R.string.weld_history_delete), modifier = Modifier.size(20.dp))
            }
        }
    }
}

/**
 * Choosing by dragging: a long press on an entry chooses it (or, chosen already, leaves it out),
 * and dragging on goes on doing the same to every entry between it and the finger - back over
 * them, they're as they were. Near the list's top or bottom it scrolls on, faster the nearer
 * the edge. Each entry taken in or left is felt as a light tick.
 *
 * Read before the rows ([PointerEventPass.Initial]): once the long press is made, the moves are
 * taken (no scrolling, no swiping a row away), and so is the lift (no tap on the row under it).
 * Before that nothing is: a move first is a scroll or a swipe, a lift a tap.
 */
private fun Modifier.dragToSelect(
    listState: androidx.compose.foundation.lazy.LazyListState,
    entryOf: (Any) -> WeldMessageLog.Entry?,
    order: List<WeldMessageLog.Entry>,
    selected: () -> Set<WeldMessageLog.Entry>,
    onSelected: (Set<WeldMessageLog.Entry>) -> Unit,
    topEdge: Float,
    bottomEdge: Float,
): Modifier = composed {
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    // Read each time, not captured when the gesture started (the list may change meanwhile).
    val currentOrder = androidx.compose.runtime.rememberUpdatedState(order)
    val currentEntryOf = androidx.compose.runtime.rememberUpdatedState(entryOf)
    val currentSelected = androidx.compose.runtime.rememberUpdatedState(selected)
    val currentOnSelected = androidx.compose.runtime.rememberUpdatedState(onSelected)
    val edges = androidx.compose.runtime.rememberUpdatedState(topEdge to bottomEdge)
    pointerInput(listState) {
        /** The entry under [y] (in the list's own coordinates), if any. */
        fun entryAt(y: Float): WeldMessageLog.Entry? {
            val info = listState.layoutInfo
            val at = y + info.viewportStartOffset
            val item = info.visibleItemsInfo.firstOrNull { at >= it.offset && at < it.offset + it.size } ?: return null
            return currentEntryOf.value(item.key)
        }
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val anchor = entryAt(down.position.y) ?: return@awaitEachGesture
            // Held still until the long press, or not a long press at all.
            val ended = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                while (true) {
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: return@withTimeoutOrNull true
                    if (!change.pressed || change.isConsumed) return@withTimeoutOrNull true
                    if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) return@withTimeoutOrNull true
                }
                @Suppress("UNREACHABLE_CODE")
                true
            }
            if (ended != null) return@awaitEachGesture

            val before = currentSelected.value()
            // Chosen by the long press, or left out if it was chosen: the drag does the same.
            val choosing = anchor !in before
            haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
            var reached = anchor
            fun apply() {
                val list = currentOrder.value
                val from = list.indexOf(anchor)
                val to = list.indexOf(reached)
                if (from < 0 || to < 0) return
                val range = list.subList(minOf(from, to), maxOf(from, to) + 1).toSet()
                currentOnSelected.value(if (choosing) before + range else before - range)
            }
            apply()

            var fingerY = down.position.y
            fun follow() {
                val entry = entryAt(fingerY) ?: return
                if (entry == reached) return
                reached = entry
                haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.SegmentTick)
                apply()
            }
            // Near an edge, the list scrolls on by itself while the finger stays there.
            val zone = 56.dp.toPx()
            val fastest = 18.dp.toPx()
            val scrolling = scope.launch {
                while (true) {
                    androidx.compose.runtime.withFrameNanos { }
                    val (top, bottom) = edges.value
                    val topZone = top + zone
                    val bottomZone = size.height - bottom - zone
                    val speed = when {
                        fingerY < topZone -> -fastest * ((topZone - fingerY) / zone).coerceIn(0f, 1f)
                        fingerY > bottomZone -> fastest * ((fingerY - bottomZone) / zone).coerceIn(0f, 1f)
                        else -> 0f
                    }
                    if (speed != 0f) {
                        listState.scrollBy(speed)
                        follow()
                    }
                }
            }
            try {
                while (true) {
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                    change.consume()
                    if (!change.pressed) break
                    fingerY = change.position.y
                    follow()
                }
            } finally {
                scrolling.cancel()
            }
        }
    }
}

/** One entry: its icon, text and time. One with what was shared (a clipboard event's text or
 * image) shows a line of it, and opens on a tap to all of it - selectable, and to copy again. */
@Composable
private fun EntryRow(entry: WeldMessageLog.Entry, selecting: Boolean, selected: Boolean, onSelect: () -> Unit) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val motion = rememberHistoryMotion()
    // Who and what, the device first: names line up down the list whatever happened.
    val line = remember(entry.text, entry.topic) { EntryLine.of(context, entry) }
    // Its line cut short (…): it opens to all of it too.
    var cut by remember(entry) { androidx.compose.runtime.mutableStateOf(false) }
    val opens = entry.detail != null || entry.media != null || cut
    // Opened in a window of its own over the page, not unfolding in the list: the rows stay
    // plain and the list never moves.
    var showing by remember { androidx.compose.runtime.mutableStateOf(false) }
    var fullPicture by remember { androidx.compose.runtime.mutableStateOf(false) }
    // Only as big as the row shows it: the whole picture is read when it's opened.
    val picture = rememberPicture(entry, maxPx = THUMB_PX)
    Row(
        // A tap opens it (or, while choosing, chooses it); a long press starts choosing - the
        // list's (see dragToSelect), to go on choosing by dragging. Here only as an action for
        // TalkBack and the like.
        Modifier
            .combinedClickable(
                onClick = { if (selecting) onSelect() else if (opens) showing = true },
            )
            .semantics {
                onLongClick {
                    onSelect()
                    true
                }
            }
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EntryMark(entry, line, selecting, selected)
        Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            if (line.device != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // The name whole (what's after it gives way first).
                    DeviceChip(line.device)
                    // "Image" only when there's no picture saying it already.
                    line.label?.takeUnless { entry.media != null && line.isImage }?.let { label ->
                        Text(
                            label,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            onTextLayout = { cut = it.hasVisualOverflow },
                            modifier = Modifier.padding(start = 8.dp).weight(1f, fill = false),
                        )
                    }
                    line.count?.let { count ->
                        Text(
                            count,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.primary,
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                }
            } else {
                val title = withDeviceNames(entry.text, colors.onSurface)
                var titleLayout by remember { androidx.compose.runtime.mutableStateOf<androidx.compose.ui.text.TextLayoutResult?>(null) }
                val codeBackground = colors.secondaryContainer.copy(alpha = 0.7f)
                Text(
                    title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (entry.kind == Kind.MESSAGE) colors.onSurface else colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    onTextLayout = {
                        titleLayout = it
                        cut = it.hasVisualOverflow
                    },
                    modifier = Modifier.drawBehind { titleLayout?.let { drawCodeBackgrounds(it, title, codeBackground) } },
                )
            }
            if (entry.detail != null) {
                // Only its start: the line shows a few dozen characters, and laying out (or
                // tidying) all of a long copied text for it made opening the page stutter.
                // A password kept (Settings > History > Keep sensitive copies): dots here, the text
                // only once opened.
                val preview = remember(entry.detail, entry.sensitive) {
                    if (entry.sensitive) SENSITIVE_DOTS else entry.detail.take(PREVIEW_CHARS).replace(WHITESPACE, " ").trim()
                }
                Text(
                    preview,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    // In line with the device's name above it - the name's text, not its chip.
                    modifier = Modifier.padding(start = if (line.device != null) DEVICE_CHIP_PAD else 0.dp, top = 4.dp),
                )
            } else if (entry.media == null && line.label == null &&
                (entry.topic == Topic.CLIPBOARD_SENT || entry.topic == Topic.CLIPBOARD_RECEIVED)
            ) {
                // Shared, but what isn't here: "Keep what was shared" was off, or the copy was
                // marked sensitive (a password) - said, rather than a row with nothing in it.
                Text(
                    stringResource(R.string.weld_history_not_kept),
                    style = MaterialTheme.typography.bodySmall,
                    fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.padding(start = if (line.device != null) DEVICE_CHIP_PAD else 0.dp, top = 4.dp),
                )
            }
        }
        picture?.let {
            // A tap on the picture shows it on the whole screen.
            Image(
                it, contentDescription = stringResource(R.string.weld_image_full_screen), contentScale = ContentScale.Crop,
                modifier = Modifier
                    .padding(end = 12.dp)
                    .size(36.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(enabled = !selecting) { fullPicture = true },
            )
        }
        Text(
            remember(entry.time) { LocalTimeFormat.format(context, entry.time) },
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.End,
            modifier = Modifier.widthIn(min = 40.dp),
        )
    }
    if (showing) EntryDialog(entry, line, picture, onDismiss = { showing = false })
    if (fullPicture) {
        val whole = rememberPicture(entry, maxPx = 0) ?: picture
        whole?.let { org.kde.kdeconnect.ui.compose.components.WeldImageViewer(it, onDismiss = { fullPicture = false }) }
    }
}

/** A device's name as code is shown: in a fixed-width font on a soft rounded background, the
 * same room either side. */
@Composable
private fun DeviceChip(name: String, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Text(
        name,
        style = MaterialTheme.typography.bodyMedium,
        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
        fontSize = MaterialTheme.typography.bodyMedium.fontSize * 0.88f,
        color = colors.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .background(colors.secondaryContainer.copy(alpha = 0.7f), RoundedCornerShape(4.dp))
            .padding(horizontal = DEVICE_CHIP_PAD, vertical = 1.dp),
    )
}

/**
 * The row's icon, by what it's about - clipboard ones with a small arrow, in or out. A tap on it
 * copies what the entry holds, the icon turning into a tick for a moment; while choosing, it's a
 * tick when chosen.
 */
@Composable
private fun EntryMark(entry: WeldMessageLog.Entry, line: EntryLine, selecting: Boolean, selected: Boolean) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val motion = rememberHistoryMotion()
    val (icon, tint) = topicMark(entry.topic)
    val mark: @Composable (Boolean) -> Unit = { chosen ->
        Box(
            Modifier.size(32.dp).background(if (chosen) colors.primary else tint.copy(alpha = 0.14f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (chosen) {
                Icon(Icons.Filled.Check, contentDescription = null, tint = colors.onPrimary, modifier = Modifier.size(18.dp))
            } else {
                Icon(painterResource(icon), contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
            }
        }
    }
    Box {
        if (selecting || selected) {
            androidx.compose.animation.Crossfade(
                selected,
                animationSpec = if (motion.on) androidx.compose.animation.core.tween(motion.ms(180)) else androidx.compose.animation.core.snap(),
                label = "entryChosen",
            ) { mark(it) }
        } else if (entry.detail == null && entry.media == null && entry.kind != Kind.MESSAGE) {
            // Nothing kept to copy (only the line saying what happened).
            mark(false)
        } else {
            val tick = org.kde.kdeconnect.ui.compose.components.rememberCopyTick()
            val copyLabel = stringResource(R.string.weld_history_copy)
            Box(
                Modifier
                    .clip(CircleShape)
                    .clickable(onClickLabel = copyLabel) {
                        copyEntry(context, entry)
                        haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.ContextClick)
                        tick.copy()
                    },
            ) {
                // The tick pops in (a scale, not a crossfade container for every row).
                val pop = remember { androidx.compose.animation.core.Animatable(1f) }
                androidx.compose.runtime.LaunchedEffect(tick.copied) {
                    if (motion.on && tick.copied) {
                        pop.snapTo(0.6f)
                        pop.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.45f, stiffness = androidx.compose.animation.core.Spring.StiffnessMedium))
                    }
                }
                Box(Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value }) { mark(tick.copied) }
            }
        }
        // In or out, on the clipboard's corner.
        val incoming = line.incoming
        if (incoming != null && !selected) {
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .offset(4.dp, 4.dp)
                    .size(17.dp)
                    .background(colors.surfaceColorAtElevation(3.dp), CircleShape)
                    .padding(2.dp)
                    .background(colors.secondaryContainer, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(if (incoming) R.drawable.ic_weld_arrow_in_24dp else R.drawable.ic_weld_arrow_out_24dp),
                    contentDescription = stringResource(if (incoming) R.string.weld_history_received else R.string.weld_history_sent),
                    tint = colors.onSecondaryContainer,
                    modifier = Modifier.size(10.dp),
                )
            }
        }
    }
}

/** How big (longest side, px) a row's picture is read. */
private const val THUMB_PX = 160

/**
 * The picture [entry] keeps, read off the main thread. [maxPx] > 0: its small one, read at no
 * more than about that (never whole then shrunk) - for rows. 0: the whole one, as it was shared
 * (older entries, without one, their small one).
 */
@Composable
private fun rememberPicture(entry: WeldMessageLog.Entry, maxPx: Int): androidx.compose.ui.graphics.ImageBitmap? {
    val context = LocalContext.current
    val picture by androidx.compose.runtime.produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, entry.media, maxPx) {
        if (entry.media == null) return@produceState
        val file = (if (maxPx > 0) null else WeldMessageLog.fullMediaFile(context, entry))
            ?: WeldMessageLog.mediaFile(context, entry) ?: return@produceState
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                var sample = 1
                if (maxPx > 0) {
                    val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    android.graphics.BitmapFactory.decodeFile(file.path, bounds)
                    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxPx) sample *= 2
                }
                android.graphics.BitmapFactory.decodeFile(file.path, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
            }.getOrNull()
        }
    }
    return picture
}

/** Over a picture's corner: shows it on the whole screen. */
@Composable
private fun FullScreenButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(
        onClick = onClick,
        modifier = modifier
            .padding(6.dp)
            .size(36.dp)
            .clip(androidx.compose.foundation.shape.CircleShape)
            .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.45f)),
    ) {
        Icon(
            painterResource(R.drawable.ic_open_in_full_24dp),
            contentDescription = stringResource(R.string.weld_image_full_screen),
            tint = androidx.compose.ui.graphics.Color.White,
            modifier = Modifier.size(18.dp),
        )
    }
}

/**
 * An entry opened: all of what was shared (or of its line), the picture, copy again. Laid out as
 * the app's other pop-ups, in a window over the whole screen of its own, so a picture pinched in
 * it comes out over everything - to the whole screen - and goes back in its place once let go.
 */
@Composable
private fun EntryDialog(
    entry: WeldMessageLog.Entry,
    line: EntryLine,
    thumb: androidx.compose.ui.graphics.ImageBitmap?,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val tick = org.kde.kdeconnect.ui.compose.components.rememberCopyTick()
    val canCopy = entry.detail != null || entry.media != null || entry.kind == Kind.MESSAGE
    var fullScreen by remember { androidx.compose.runtime.mutableStateOf(false) }
    // The whole picture, read now; the row's small one meanwhile.
    val picture = rememberPicture(entry, maxPx = 0) ?: thumb
    if (fullScreen && picture != null) {
        org.kde.kdeconnect.ui.compose.components.WeldImageViewer(picture, onDismiss = { fullScreen = false })
    }
    val peek = remember { org.kde.kdeconnect.ui.compose.components.PeekState() }
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        // A tap anywhere closes it - outside, or in it (its buttons still do their own; a long
        // press still selects the text, a drag still scrolls).
        Box(
            Modifier
                .fillMaxSize()
                .clickable(interactionSource = null, indication = null, onClick = onDismiss)
                .safeDrawingPadding()
                .padding(horizontal = 24.dp, vertical = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                color = colors.surfaceContainerHigh,
                modifier = Modifier.widthIn(min = 280.dp, max = 560.dp),
            ) {
                Column(Modifier.padding(24.dp)) {
                    EntryDialogTitle(entry, line)
                    val scroll = rememberScrollState()
                    Column(
                        Modifier
                            .padding(top = 16.dp)
                            .weight(1f, fill = false)
                            .fillMaxWidth()
                            .scrollHint(scroll, colors.onSurfaceVariant)
                            .scrollEdgeFade(scroll)
                            .verticalScroll(scroll),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        picture?.let {
                            // The pop-up's width, at the picture's own proportions: pinched, it
                            // comes out over everything; or open it on the whole screen.
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(it.width.toFloat() / it.height.coerceAtLeast(1)),
                            ) {
                                Image(
                                    it, contentDescription = null, contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)).pinchToPeek(peek),
                                )
                                FullScreenButton(onClick = { fullScreen = true }, modifier = Modifier.align(Alignment.TopEnd))
                            }
                        }
                        val body = entry.detail
                            ?: entry.text.takeIf { line.device == null && entry.media == null }
                            ?: boxedLabel(entry, line)?.replaceFirstChar { it.titlecase() }
                        body?.let {
                            // What was shared, in a box of its own: where it starts and ends is
                            // plain to see (an address, a stray space), apart from the pop-up's words.
                            // Android's own selectable text rather than Compose's: Compose sends
                            // a handle to the end of the text as soon as the finger is below its
                            // last line - and the handles hang under the line, so dragging one
                            // along a short text (or onto the box's border) made it jump and stick.
                            // A tap on it still closes the pop-up, as anywhere else.
                            SelectableText(
                                it,
                                onTap = onDismiss,
                                modifier = Modifier
                                    .padding(end = 10.dp)
                                    .fillMaxWidth()
                                    .background(colors.surfaceContainerHighest, RoundedCornerShape(8.dp))
                                    .border(1.dp, colors.outlineVariant, RoundedCornerShape(8.dp))
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                            )
                        }
                    }
                    Row(
                        Modifier.align(Alignment.End).padding(top = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TextButton(onClick = onDismiss) { Text(stringResource(R.string.weld_history_close)) }
                        if (canCopy) {
                            TextButton(onClick = {
                                copyEntry(context, entry)
                                tick.copy()
                            }) {
                                org.kde.kdeconnect.ui.compose.components.WeldCopyMark(
                                    copied = tick.copied,
                                    size = 18.dp,
                                    tint = colors.primary,
                                    copyDescription = null,
                                    copiedDescription = null,
                                )
                                Text(stringResource(R.string.weld_history_copy), modifier = Modifier.padding(start = 8.dp))
                            }
                        }
                    }
                }
            }
        }
        // Over all of it, while a picture is pinched.
        picture?.let { org.kde.kdeconnect.ui.compose.components.PeekOverlay(peek, it) }
    }
}

/** Selectable text set as bodyMedium, in Android's own TextView (see where it's used). */
@Composable
private fun SelectableText(text: String, onTap: () -> Unit, modifier: Modifier = Modifier) {
    val style = MaterialTheme.typography.bodyMedium
    val color = MaterialTheme.colorScheme.onSurface.toArgb()
    val highlight = MaterialTheme.colorScheme.primary.copy(alpha = 0.3f).toArgb()
    val handles = MaterialTheme.colorScheme.primary.toArgb()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val lineHeightPx = with(density) { style.lineHeight.toPx() }
    androidx.compose.ui.viewinterop.AndroidView(
        factory = { context ->
            android.widget.TextView(context).apply {
                setTextIsSelectable(true)
                includeFontPadding = false
                setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, style.fontSize.value)
                letterSpacing = style.letterSpacing.value / style.fontSize.value
            }
        },
        update = { view ->
            if (view.text.toString() != text) view.text = text
            view.setTextColor(color)
            view.highlightColor = highlight
            // The handles in the app's colour, as Compose's were (the platform's default is grey here).
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q && view.tag != handles) {
                view.tag = handles
                view.textSelectHandle?.mutate()?.let { it.setTint(handles); view.setTextSelectHandle(it) }
                view.textSelectHandleLeft?.mutate()?.let { it.setTint(handles); view.setTextSelectHandleLeft(it) }
                view.textSelectHandleRight?.mutate()?.let { it.setTint(handles); view.setTextSelectHandleRight(it) }
            }
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) view.lineHeight = lineHeightPx.roundToInt()
            // A tap (not a long press, nor a tap that ends a selection) closes the pop-up, the
            // first one included. Told apart here rather than by the view's click: a selectable
            // view takes focus on its first tap instead of clicking, and taking focus scrolls the
            // box to bring the tapped spot into view - the text moved and the pop-up stayed. So
            // such a tap never reaches the view. (Whether there was a selection is noted as the
            // finger lands: the view drops it before the finger lifts, and that tap only clears it.)
            var hadSelection = false
            var downX = 0f
            var downY = 0f
            var downAt = 0L
            val slop = android.view.ViewConfiguration.get(view.context).scaledTouchSlop
            val longPress = android.view.ViewConfiguration.getLongPressTimeout()
            view.setOnTouchListener { _, event ->
                when (event.actionMasked) {
                    android.view.MotionEvent.ACTION_DOWN -> {
                        hadSelection = view.hasSelection()
                        downX = event.x
                        downY = event.y
                        downAt = event.eventTime
                        false
                    }
                    android.view.MotionEvent.ACTION_UP -> {
                        val tap = !hadSelection && !view.hasSelection() &&
                            event.eventTime - downAt < longPress &&
                            kotlin.math.abs(event.x - downX) < slop && kotlin.math.abs(event.y - downY) < slop
                        if (tap) {
                            // The view saw the finger land: let it know the gesture is over.
                            val cancel = android.view.MotionEvent.obtain(event).apply { action = android.view.MotionEvent.ACTION_CANCEL }
                            view.onTouchEvent(cancel)
                            cancel.recycle()
                            onTap()
                        }
                        tap
                    }
                    else -> false
                }
            }
            // Clicks that still come (eg. TalkBack's double tap) close it too.
            view.setOnClickListener { if (!hadSelection && !view.hasSelection()) onTap() }
        },
        modifier = modifier,
    )
}

/** The history's search: an outlined field as Material's, a little lower (48dp, not 56). */
@Composable
private fun SearchField(query: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    val colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors()
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val shape = RoundedCornerShape(28.dp)
    val textColor = MaterialTheme.colorScheme.onSurface
    androidx.compose.foundation.text.BasicTextField(
        value = query,
        onValueChange = onChange,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = textColor),
        cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary),
        interactionSource = interaction,
        modifier = modifier.height(48.dp),
    ) { field ->
        androidx.compose.material3.OutlinedTextFieldDefaults.DecorationBox(
            value = query,
            innerTextField = field,
            enabled = true,
            singleLine = true,
            visualTransformation = androidx.compose.ui.text.input.VisualTransformation.None,
            interactionSource = interaction,
            placeholder = { Text(stringResource(R.string.weld_history_search)) },
            leadingIcon = { Icon(painterResource(R.drawable.ic_weld_search_24dp), contentDescription = null) },
            trailingIcon = if (query.isEmpty()) null else {
                { IconButton(onClick = { onChange("") }) { Icon(Icons.Filled.Clear, contentDescription = null) } }
            },
            colors = colors,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
            container = {
                androidx.compose.material3.OutlinedTextFieldDefaults.Container(
                    enabled = true, isError = false, interactionSource = interaction, colors = colors, shape = shape,
                )
            },
        )
    }
}

/** "214 entries · 3.2 MB · kept 1 week", measured again as entries come and go. */
@Composable
private fun HistoryFooter() {
    val context = LocalContext.current
    val count = WeldMessageLog.entries.size
    val bytes by androidx.compose.runtime.produceState<Long?>(null, count) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { WeldMessageLog.sizeBytes(context) }
    }
    val parts = listOfNotNull(
        context.resources.getQuantityString(R.plurals.weld_history_entries, count, count),
        bytes?.let { WeldMessageLog.sizeText(context, it) },
        stringResource(R.string.weld_history_kept_for, org.kde.kdeconnect.ui.WeldHistoryKeep.text(context, WeldMessageLog.keepMinutes(context))),
    )
    // A tap opens Settings > History, where all of this is set (with Weld's bar: the classic
    // design has no such page, so there it's just the line).
    val activity = remember(context) {
        var c: android.content.Context? = context
        while (c is android.content.ContextWrapper && c !is android.app.Activity) c = c.baseContext
        c as? androidx.fragment.app.FragmentActivity
    }
    val opens = activity != null && org.kde.kdeconnect.ui.WeldBottomNav.of(activity) != null
    Box(Modifier.fillMaxWidth().padding(top = 12.dp), contentAlignment = Alignment.Center) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(RoundedCornerShape(16.dp))
                .then(if (opens) Modifier.clickable { org.kde.kdeconnect.ui.WeldSettings.openHistorySettings(activity) } else Modifier)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Text(
                parts.joinToString("  ·  "),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (opens) {
                Icon(
                    painterResource(R.drawable.ic_settings_24dp),
                    contentDescription = stringResource(R.string.weld_history_settings),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 6.dp).size(14.dp),
                )
            }
        }
    }
}

/** An entry's icon and its colour, by what it's about. */
@Composable
private fun topicMark(topic: Topic): Pair<Int, androidx.compose.ui.graphics.Color> {
    val colors = MaterialTheme.colorScheme
    return when (topic) {
        Topic.NONE -> R.drawable.ic_baseline_info_24 to colors.primary
        Topic.CONNECTED -> R.drawable.ic_weld_power_24dp to colors.tertiary
        Topic.DISCONNECTED -> R.drawable.ic_weld_power_24dp to colors.onSurfaceVariant
        Topic.PAIRING, Topic.PAIRED -> R.drawable.ic_weld_pair_24dp to colors.primary
        Topic.UNPAIRED -> R.drawable.ic_weld_link_off_24dp to colors.error
        Topic.CLIPBOARD_SENT, Topic.CLIPBOARD_RECEIVED -> R.drawable.ic_baseline_content_paste_24 to colors.secondary
    }
}

/** What kind of entry it is, in a word: the title of one whose line names no device (its
 * sentence is the content below, not repeated here). */
private fun topicName(topic: Topic): Int = when (topic) {
    Topic.NONE -> R.string.weld_history_type_message
    Topic.CONNECTED, Topic.DISCONNECTED -> R.string.weld_history_type_connection
    Topic.PAIRING, Topic.PAIRED, Topic.UNPAIRED -> R.string.weld_history_type_pairing
    Topic.CLIPBOARD_SENT, Topic.CLIPBOARD_RECEIVED -> R.string.weld_history_clipboard
}

/** Who (an arrow in or out, the device), how many times; when, and what in a word. Or, for a
 * line naming no device, what kind of entry it is. */
@Composable
private fun EntryDialogTitle(entry: WeldMessageLog.Entry, line: EntryLine) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (line.device != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                line.incoming?.let { incoming ->
                    Icon(
                        painterResource(if (incoming) R.drawable.ic_weld_arrow_in_24dp else R.drawable.ic_weld_arrow_out_24dp),
                        contentDescription = stringResource(if (incoming) R.string.weld_history_received else R.string.weld_history_sent),
                        tint = colors.secondary,
                        modifier = Modifier.padding(end = 8.dp).size(18.dp),
                    )
                }
                DeviceChip(line.device, Modifier.weight(1f, fill = false))
                line.count?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = colors.primary, modifier = Modifier.padding(start = 8.dp)) }
            }
        } else {
            val (icon, tint) = topicMark(entry.topic)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(icon), contentDescription = null, tint = tint, modifier = Modifier.padding(end = 8.dp).size(18.dp))
                Text(stringResource(topicName(entry.topic)), style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
            }
        }
        Text(
            remember(entry.time) {
                DateUtils.formatDateTime(context, entry.time, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH)
            } + (
                if (line.device != null && boxedLabel(entry, line) == null) {
                    line.label?.takeUnless { entry.media != null && line.isImage }?.let { "  ·  $it" } ?: ""
                } else ""
            ),
            style = MaterialTheme.typography.labelMedium,
            color = colors.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * What happened, for an entry about a device that holds nothing shared (a connection, a pairing,
 * a file without a picture): in the pop-up's box, as a message's own text is, rather than
 * squeezed after the date - a pairing error's reason can run long.
 */
private fun boxedLabel(entry: WeldMessageLog.Entry, line: EntryLine): String? =
    line.label.takeIf { line.device != null && entry.detail == null && entry.media == null }

/**
 * An entry's line taken apart, from the words it was logged with (in this language): the
 * [device] it's about, what happened in a word or two ([label]: "Image", a file's name,
 * "connected"), [incoming] for what was received (false: sent; null: not shared), and how many
 * times ([count], "3×"). [device] null: a line it doesn't know, shown as it is.
 */
private class EntryLine(val device: String?, val label: String?, val incoming: Boolean?, val count: String?, val isImage: Boolean = false) {
    private class Form(val regex: Regex, val args: List<Int>, val incoming: Boolean?, val take: (List<String>) -> Pair<String, String?>)

    companion object {
        private val COUNT = Regex("""\s*\((\d+)×\)$""")
        private var forms: List<Form> = emptyList()
        private var formsLocale: java.util.Locale? = null

        fun of(context: android.content.Context, entry: WeldMessageLog.Entry): EntryLine {
            val count = COUNT.find(entry.text)
            val text = if (count != null) entry.text.substring(0, count.range.first) else entry.text
            val times = count?.groupValues?.get(1)?.let { "$it×" }
            for (form in forms(context)) {
                val match = form.regex.matchEntire(text) ?: continue
                // The words in the order the template numbers them (%1$s, %2$s).
                val values = MutableList(form.args.maxOrNull() ?: 0) { "" }
                form.args.forEachIndexed { group, arg -> values[arg - 1] = match.groupValues[group + 1] }
                val (device, label) = form.take(values)
                val image = label != null && label == context.getString(R.string.weld_history_line_image)
                return EntryLine(device, label, form.incoming, times, image)
            }
            return EntryLine(null, null, null, null)
        }

        private fun forms(context: android.content.Context): List<Form> {
            val locale = context.resources.configuration.locales[0]
            if (locale == formsLocale && forms.isNotEmpty()) return forms
            fun s(id: Int) = context.getString(id)
            fun form(id: Int, incoming: Boolean?, take: (List<String>) -> Pair<String, String?>): Form {
                val template = s(id)
                val placeholder = Regex("""%(?:(\d+)\$)?s""")
                val pattern = StringBuilder()
                val args = mutableListOf<Int>()
                var from = 0
                var next = 1
                for (p in placeholder.findAll(template)) {
                    pattern.append(Regex.escape(template.substring(from, p.range.first)))
                    pattern.append("(.+?)")
                    args += p.groupValues[1].toIntOrNull() ?: next++
                    from = p.range.last + 1
                }
                pattern.append(Regex.escape(template.substring(from)))
                return Form(Regex(pattern.toString(), RegexOption.DOT_MATCHES_ALL), args, incoming, take)
            }
            forms = listOf(
                // Images before files: "Image received from X" also reads as "a file received from X".
                form(R.string.weld_log_image_sent, false) { it[0] to s(R.string.weld_history_line_image) },
                form(R.string.weld_log_image_received, true) { it[0] to s(R.string.weld_history_line_image) },
                form(R.string.weld_log_clipboard_sent, false) { it[0] to null },
                form(R.string.weld_log_clipboard_received, true) { it[0] to null },
                form(R.string.weld_log_file_sent, false) { it[1] to it[0] },
                form(R.string.weld_log_file_received, true) { it[1] to it[0] },
                form(R.string.weld_log_connected, null) { it[0] to s(R.string.weld_history_line_connected) },
                form(R.string.weld_log_disconnected, null) { it[0] to s(R.string.weld_history_line_disconnected) },
                form(R.string.weld_log_pair_request, null) { it[0] to s(R.string.weld_history_line_pair_request) },
                form(R.string.weld_log_paired, null) { it[0] to s(R.string.weld_history_line_paired) },
                form(R.string.weld_log_pair_failed, null) { it[0] to context.getString(R.string.weld_history_line_pair_failed, it[1]) },
                form(R.string.weld_log_unpaired, null) { it[0] to s(R.string.weld_history_line_unpaired) },
            )
            formsLocale = locale
            return forms
        }
    }
}

/** [text] with the names of known devices in it set apart as code is: in a fixed-width font, in
 * [color], marked for [drawCodeBackgrounds] to lay a rounded background under. */
@Composable
private fun withDeviceNames(text: String, color: androidx.compose.ui.graphics.Color): androidx.compose.ui.text.AnnotatedString {
    val names = remember {
        runCatching { org.kde.kdeconnect.KdeConnect.getInstance().devices.values.map { it.name } }.getOrDefault(emptyList())
            .filter { it.isNotBlank() }.distinct().sortedByDescending { it.length }
    }
    return remember(text, names, color) {
        // Where each name is (longer names first, so one inside another isn't marked twice).
        val found = mutableListOf<IntRange>()
        for (name in names) {
            var at = text.indexOf(name)
            while (at >= 0) {
                val range = at until at + name.length
                if (found.none { it.first <= range.last && range.first <= it.last }) found += range
                at = text.indexOf(name, at + name.length)
            }
        }
        if (found.isEmpty()) return@remember androidx.compose.ui.text.AnnotatedString(text)
        val code = androidx.compose.ui.text.SpanStyle(
            color = color,
            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
            fontSize = 0.88.em,
        )
        // The text itself unchanged (nothing added around the names): copied or searched, it's
        // what was logged.
        androidx.compose.ui.text.buildAnnotatedString {
            append(text)
            for (range in found) {
                addStyle(code, range.first, range.last + 1)
                // The spaces either side a little wider, for the background's room.
                for (i in listOf(range.first - 1, range.last + 1)) {
                    if (i in text.indices && text[i] == ' ') addStyle(androidx.compose.ui.text.SpanStyle(letterSpacing = 0.2.em), i, i + 1)
                }
                addStringAnnotation(CODE_TAG, "", range.first, range.last + 1)
            }
        }
    }
}

private const val CODE_TAG = "code"

/** Under each device name in [text] (as laid out in [layout]), a rounded background reaching a
 * little past its letters - as code is shown inline - and only over what's on screen (not past
 * an ellipsis). */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawCodeBackgrounds(
    layout: androidx.compose.ui.text.TextLayoutResult,
    text: androidx.compose.ui.text.AnnotatedString,
    color: androidx.compose.ui.graphics.Color,
) {
    val marks = text.getStringAnnotations(CODE_TAG, 0, text.length)
    if (marks.isEmpty()) return
    val padX = 3.dp.toPx()
    val padY = 1.dp.toPx()
    val radius = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx())
    for (mark in marks) {
        val firstLine = layout.getLineForOffset(mark.start)
        val lastLine = layout.getLineForOffset(mark.end - 1)
        for (line in firstLine..lastLine) {
            val shownEnd = layout.getLineEnd(line, visibleEnd = true)
            val start = maxOf(mark.start, layout.getLineStart(line))
            val end = minOf(mark.end, shownEnd)
            if (end <= start) continue
            val bounds = layout.getPathForRange(start, end).getBounds()
            drawRoundRect(
                color,
                topLeft = androidx.compose.ui.geometry.Offset(bounds.left - padX, bounds.top - padY),
                size = androidx.compose.ui.geometry.Size(bounds.width + 2 * padX, bounds.height + 2 * padY),
                cornerRadius = radius,
            )
        }
    }
}

/** Puts what [entry] holds on the clipboard: the text shared, else the picture kept of it (the
 * history's small copy), else the entry's own line. */
private fun copyEntry(context: android.content.Context, entry: WeldMessageLog.Entry) {
    val detail = entry.detail
    if (detail != null) return copyAgain(context, detail, sensitive = entry.sensitive)
    // The whole picture, as it was shared (older entries: their small one).
    val picture = WeldMessageLog.fullMediaFile(context, entry) ?: WeldMessageLog.mediaFile(context, entry)?.takeIf { it.exists() }
    if (picture != null) {
        val clipboard = context.getSystemService(android.content.ClipboardManager::class.java) ?: return
        runCatching {
            // Shared through the app's own file provider, from its clipboard folder.
            val copy = WeldMessageLog.copiedFile(context, picture.name).also { picture.copyTo(it, overwrite = true) }
            val uri = androidx.core.content.FileProvider.getUriForFile(context, org.kde.kdeconnect_tp.BuildConfig.APPLICATION_ID + ".fileprovider", copy)
            clipboard.setPrimaryClip(android.content.ClipData.newUri(context.contentResolver, copy.name, uri))
            if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU) {
                android.widget.Toast.makeText(context, R.string.weld_history_copied, android.widget.Toast.LENGTH_SHORT).show()
            }
        }
        return
    }
    copyAgain(context, entry.text)
}

/** Puts [text] on the clipboard again (and so, with sync on, on the devices too). */
private fun copyAgain(context: android.content.Context, text: String, sensitive: Boolean = false) {
    val clipboard = context.getSystemService(android.content.ClipboardManager::class.java) ?: return
    val clip = android.content.ClipData.newPlainText(null, text)
    // A password copied again is marked sensitive again: keyboards and Android's preview hide it.
    if (sensitive) clip.description.extras = android.os.PersistableBundle().apply { putBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE, true) }
    clipboard.setPrimaryClip(clip)
    // Android 13 and later say it themselves.
    if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU) {
        android.widget.Toast.makeText(context, R.string.weld_history_copied, android.widget.Toast.LENGTH_SHORT).show()
    }
}

private const val KEY_KIND = "weld_history_kind"
private const val ALL_KINDS = "all"


/** How much of a shared text its one-line preview is made from. */
private const val SENSITIVE_DOTS = "••••••••"
private const val PREVIEW_CHARS = 300
private val WHITESPACE = Regex("""\s+""")

/** The phone's time format (12 or 24 hours), made once - not for every row. */
private object LocalTimeFormat {
    private var format: java.text.DateFormat? = null
    private var is24: Boolean? = null

    fun format(context: android.content.Context, time: Long): String {
        val now24 = DateFormat.is24HourFormat(context)
        val f = format?.takeIf { is24 == now24 } ?: DateFormat.getTimeFormat(context).also {
            format = it
            is24 = now24
        }
        return f.format(time)
    }
}

/** The kind filter's value for clipboard events only (sent and received). */
private const val CLIPBOARD = "CLIPBOARD"

/**
 * An entry swiped sideways, either way, is deleted: it folds away, the entries under it sliding
 * up into its room, with Undo on the message saying so (a message the history itself doesn't
 * keep). [appears]: it unfolds into its place (new, or back from Undo) rather than being there.
 */
@Composable
private fun SwipeAway(
    entry: WeldMessageLog.Entry,
    divided: Boolean,
    appears: Boolean,
    selected: Boolean,
    swipeable: Boolean,
    deleting: Boolean,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val snackbar = org.kde.kdeconnect.ui.compose.components.rememberWeldSnackbar()
    val removed = stringResource(R.string.weld_history_removed)
    val undo = stringResource(R.string.weld_history_undo)
    // Swipe and fold are a few floats per row, not a dismiss box and an animated-visibility
    // container each: built for every row at once, those made the page slow to open and scroll.
    // The red behind is only built while a row is moved.
    val anim = rememberHistoryMotion()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    // Moved by the finger directly (not a coroutine per move: one landing after the release
    // stopped the way back, leaving the row where it was let go); animated only once let go.
    var swipeX by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val fold = remember { androidx.compose.animation.core.Animatable(if (appears && anim.on) 0f else 1f) }
    var leaving by remember { androidx.compose.runtime.mutableStateOf(false) }
    if (deleting) leaving = true
    androidx.compose.runtime.LaunchedEffect(leaving) {
        if (!leaving) {
            if (fold.value < 1f) {
                // Folds open, then shows.
                fold.animateTo(1f, androidx.compose.animation.core.tween(anim.ms(340)))
            }
            return@LaunchedEffect
        }
        if (anim.on) fold.animateTo(0f, androidx.compose.animation.core.tween(anim.ms(280))) else fold.snapTo(0f)
        // Folded away: only then out of the history (and the message up), so nothing jumps -
        // unless it went with others chosen, which the page takes out.
        if (!deleting) {
            WeldMessageLog.remove(context, entry)
            snackbar.show(removed, undo, onAction = { WeldMessageLog.restore(context, entry) }, log = false)
        }
    }
    var width by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val moved by remember { androidx.compose.runtime.derivedStateOf { swipeX != 0f } }
    val dragState = androidx.compose.foundation.gestures.rememberDraggableState { delta -> swipeX += delta }
    Column(
        Modifier
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                val f = fold.value
                val height = (placeable.height * f).roundToInt()
                layout(placeable.width, height) { placeable.placeRelative(0, 0) }
            }
            .clipToBounds()
            .graphicsLayer {
                // Fades in over the second half of the unfolding, out over the first of folding.
                alpha = ((fold.value - 0.3f) / 0.7f).coerceIn(0f, 1f)
            },
    ) {
        if (divided) {
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                modifier = Modifier.padding(start = 64.dp),
            )
        }
        Box(
            Modifier
                .onSizeChanged { width = it.width }
                .draggable(
                    dragState,
                    androidx.compose.foundation.gestures.Orientation.Horizontal,
                    enabled = swipeable && !leaving,
                    onDragStopped = { velocity ->
                    val far = kotlin.math.abs(swipeX) > width * 0.4f
                    val flung = kotlin.math.abs(velocity) > 2500f && kotlin.math.sign(velocity) == kotlin.math.sign(swipeX)
                    if (width > 0 && (far || flung)) {
                        val end = if (swipeX > 0) width.toFloat() else -width.toFloat()
                        if (anim.on) {
                            androidx.compose.animation.core.animate(swipeX, end, animationSpec = androidx.compose.animation.core.tween(anim.ms(180))) { v, _ -> swipeX = v }
                        } else {
                            swipeX = end
                        }
                        leaving = true
                    } else if (anim.on) {
                        androidx.compose.animation.core.animate(
                            swipeX, 0f,
                            animationSpec = androidx.compose.animation.core.spring(stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow),
                        ) { v, _ -> swipeX = v }
                    } else {
                        swipeX = 0f
                    }
                    },
                ),
        ) {
            if (moved) {
                val toStart = swipeX < 0
                Box(
                    Modifier.matchParentSize().background(MaterialTheme.colorScheme.errorContainer).padding(horizontal = 24.dp),
                    contentAlignment = if (toStart) Alignment.CenterEnd else Alignment.CenterStart,
                ) {
                    Icon(
                        painterResource(R.drawable.ic_delete),
                        contentDescription = stringResource(R.string.weld_history_delete),
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }
            // Opaque, so the red behind shows only where the entry has moved away from; tinted
            // while chosen.
            val tone by androidx.compose.animation.animateColorAsState(
                if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceColorAtElevation(3.dp),
                if (anim.on) androidx.compose.animation.core.tween(anim.ms(180)) else androidx.compose.animation.core.snap(),
                label = "entryTone",
            )
            Surface(
                color = tone,
                modifier = Modifier.offset { androidx.compose.ui.unit.IntOffset(swipeX.roundToInt(), 0) },
            ) { content() }
        }
    }
}

/** How many of each day's entries the history shows at first, and adds each time more are asked for. */
private const val DAY_FIRST = 5
private const val DAY_MORE = 10

private fun entryKey(entry: WeldMessageLog.Entry): String = "e${entry.time}-${entry.topic}"

/**
 * The day to pin over the list, and how far up it's pushed (0 or less, in px): null while the
 * top day's own heading is still in its place. A heading's text sits 16dp into it, the list 4dp
 * under the header, the pinned day's text 8dp into its bar - so at 12dp scrolled past, a heading
 * is exactly where the pinned day would be, and they swap unseen.
 */
private fun pinnedDay(
    info: androidx.compose.foundation.lazy.LazyListLayoutInfo,
    dayOfKey: Map<Any, Long>,
    dayList: List<Long>,
    barPx: Int,
    density: androidx.compose.ui.unit.Density,
): Pair<Long, Int>? {
    val swap = with(density) { 12.dp.roundToPx() }
    val edge = -with(density) { 4.dp.roundToPx() }
    val items = info.visibleItemsInfo
    val topIndex = items.indexOfFirst { it.offset + it.size > edge }
    if (topIndex < 0) return null
    val top = items[topIndex]
    val topIsHeading = (top.key as? String)?.startsWith("day") == true
    val day: Long = if (topIsHeading && top.offset >= -swap) {
        // A heading still about in its place: the day above it, if any, is the one pinned.
        dayList.getOrNull(dayList.indexOf(dayOfKey[top.key] ?: return null) - 1) ?: return null
    } else {
        dayOfKey[top.key] ?: items.take(topIndex).lastOrNull { dayOfKey[it.key] != null }?.let { dayOfKey[it.key] } ?: dayList.lastOrNull() ?: return null
    }
    // The next day's heading pushes it up as it comes.
    val next = items.drop(topIndex).firstOrNull { (it.key as? String)?.startsWith("day") == true && dayOfKey[it.key] != day }
    val shift = next?.let { minOf(0, it.offset + swap - barPx) } ?: 0
    return day to shift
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

/** The room either side of a device's name in its chip - also how far a row's preview sits in,
 * so it starts where the name does. */
private val DEVICE_CHIP_PAD = 5.dp

/** The page's animations follow Settings: off ([on] false: things change at once), or at the
 * chosen speed ([ms] scales a duration timed at Fast). */
private class HistoryMotion(val on: Boolean, private val scale: Float) {
    fun ms(fast: Int) = (fast * scale).toInt()

    /** A list item sliding into its new place (eg. when one above goes), when animations are on. */
    fun item(scope: androidx.compose.foundation.lazy.LazyItemScope): Modifier =
        if (on) with(scope) { Modifier.animateItem(fadeInSpec = androidx.compose.animation.core.tween(ms(220))) } else Modifier
}

/** The page's [HistoryMotion], read from Settings once for the page and handed down - not by
 * each of its rows. */
private val LocalHistoryMotion = androidx.compose.runtime.staticCompositionLocalOf { HistoryMotion(true, 1f) }

@Composable
private fun rememberHistoryMotion(): HistoryMotion = LocalHistoryMotion.current

/**
 * Holds back what's copied while the History page is open (eg. a text copied from it again, for
 * this phone only): on, nothing copied here is sent to the devices until the page is left. Its
 * place is beside the search, so it's always at hand; whether it's on is kept for next time.
 */
@Composable
private fun HoldSendingToggle() {
    val context = LocalContext.current
    val prefs = remember { androidx.preference.PreferenceManager.getDefaultSharedPreferences(context) }
    // On by default: the page is for looking back, and copying from it, more than for sharing.
    // Changed, it stays as it was left, next time and after a restart too.
    var hold by remember { androidx.compose.runtime.mutableStateOf(prefs.getBoolean(KEY_HOLD, true)) }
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
    val motion = rememberHistoryMotion()
    // Toggled: a small press-and-spring of the button, the stroke drawing itself across (or
    // drawing back), and the colour blending - all at once, all brief; the glyph stays upright.
    val bounce = remember { androidx.compose.animation.core.Animatable(1f) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val strike by androidx.compose.animation.core.animateFloatAsState(
        if (hold) 1f else 0f,
        if (motion.on) androidx.compose.animation.core.tween(motion.ms(260), easing = androidx.compose.animation.core.FastOutSlowInEasing) else androidx.compose.animation.core.snap(),
        label = "holdStrike",
    )
    androidx.compose.material3.FilledTonalIconToggleButton(
        checked = hold,
        onCheckedChange = {
            if (motion.on) scope.launch {
                bounce.animateTo(0.86f, androidx.compose.animation.core.tween(motion.ms(90)))
                bounce.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.45f, stiffness = androidx.compose.animation.core.Spring.StiffnessMedium))
            }
            hold = it
            prefs.edit().putBoolean(KEY_HOLD, it).apply()
            haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.ContextClick)
            snackbar.show(if (it) onMessage else offMessage, log = false)
        },
        colors = androidx.compose.material3.IconButtonDefaults.filledTonalIconToggleButtonColors(
            checkedContainerColor = colors.tertiaryContainer,
            checkedContentColor = colors.onTertiaryContainer,
        ),
        modifier = Modifier
            .size(52.dp)
            .graphicsLayer {
                scaleX = bounce.value
                scaleY = bounce.value
            }
            .semantics { contentDescription = label },
    ) {
        val slash = colors.onTertiaryContainer
        val gap = colors.tertiaryContainer
        Icon(
            painterResource(R.drawable.ic_baseline_content_paste_24),
            contentDescription = null,
            modifier = Modifier.size(22.dp).drawWithContent {
                drawContent()
                // Held: struck through, like a muted sound - drawn from corner to corner.
                if (strike > 0f) {
                    val a = androidx.compose.ui.geometry.Offset(size.width * 0.08f, size.height * 0.08f)
                    val end = androidx.compose.ui.geometry.Offset(size.width * 0.92f, size.height * 0.92f)
                    val b = androidx.compose.ui.geometry.lerp(a, end, strike)
                    drawLine(gap, a, b, strokeWidth = 5.dp.toPx())
                    drawLine(slash, a, b, strokeWidth = 2.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
                }
            },
        )
    }
}

private const val KEY_HOLD = "weld_history_hold_sending"
