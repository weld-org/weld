/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */

package org.kde.kdeconnect.ui

import android.content.res.Configuration
import org.kde.kdeconnect.ui.compose.components.weldShadow
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.fragment.app.DialogFragment
import androidx.preference.PreferenceGroup
import org.kde.kdeconnect.ui.compose.KdeTheme
import org.kde.kdeconnect_tp.R

/**
 * Weld's search page (see [WeldSearch]): a field on top, results grouped below - over whatever
 * page it was opened from, which stays where it was when it's closed.
 */
class WeldSearchDialog : DialogFragment() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setStyle(STYLE_NO_TITLE, 0)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        return ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                KdeTheme(requireContext()) {
                    // Built just after the page is first drawn, so it appears without waiting
                    // for it (results only show once something's typed anyway).
                    var index by remember { mutableStateOf<List<WeldSearch.Item>>(emptyList()) }
                    LaunchedEffect(Unit) {
                        withFrameNanos { }
                        index = WeldSearch.buildIndex(requireActivity(), appSettings())
                    }
                    SearchPage(
                        index = index,
                        onClose = { dismiss() },
                        onOpen = { target ->
                            val activity = requireActivity()
                            dismiss()
                            WeldSearch.go(activity, target)
                        },
                    )
                }
            }
        }
    }

    /**
     * The app's settings as the Settings page builds them: the real page, created only as far as
     * its list of settings (never shown, no view) and removed again right away - so the search
     * always has exactly what that page has, upstream's settings and Weld's alike.
     */
    private fun appSettings(): PreferenceGroup? = runCatching {
        // Building the page sets the toolbar's title to "Settings" (upstream's page does that as
        // its view is made); the page underneath the search keeps its own.
        val bar = (activity as? androidx.appcompat.app.AppCompatActivity)?.supportActionBar
        val title = bar?.title
        val subtitle = bar?.subtitle
        // Every group's rows, not only Settings' top level.
        val page = WeldSettings.allSettingsPage()
        try {
            childFragmentManager.beginTransaction().add(page, "weld_search_settings").commitNow()
            val screen = page.preferenceScreen
            childFragmentManager.beginTransaction().remove(page).commitNow()
            screen
        } finally {
            bar?.title = title
            bar?.subtitle = subtitle
        }
    }.onFailure { android.util.Log.w("KdeClipBridge", "Search: couldn't read the settings", it) }.getOrNull()

    override fun onStart() {
        super.onStart()

        val window = dialog?.window ?: return
        // A whole page: edge to edge, the keyboard up at once, a quick fade in and out.
        window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.setWindowAnimations(R.style.WeldSearchWindowAnimation)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val night = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = !night
            isAppearanceLightNavigationBars = !night
        }
    }
}

@Composable
private fun SearchPage(index: List<WeldSearch.Item>, onClose: () -> Unit, onOpen: (WeldSearch.Target) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val results = remember(query) { WeldSearch.search(index, query) }
    // Groups in the order of their best match, then Devices, Settings, devices by name.
    val groups = remember(results) {
        results.groupBy { it.item.group }
            .entries
            .sortedWith(compareBy({ e -> e.value.minOf { it.score } }, { e -> e.value.first().item.groupOrder }))
            .map { (group, list) -> group to list.sortedWith(compareBy({ it.score }, { it.item.title.lowercase() })) }
    }
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                placeholder = { Text(stringResource(R.string.weld_search_hint), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.weld_search_close))
                    }
                },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.weld_search_clear))
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                shape = RoundedCornerShape(28.dp),
                colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp).focusRequester(focus),
            )
            when {
                query.isBlank() -> Message(stringResource(R.string.weld_search_empty))
                groups.isEmpty() -> Message(stringResource(R.string.weld_search_nothing, query.trim()))
                else -> LazyColumn(
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 8.dp,
                        bottom = 16.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
                    ),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    groups.forEach { (group, list) ->
                        item(key = "h:$group") {
                            Text(
                                group,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(start = 8.dp, top = 12.dp, bottom = 4.dp),
                            )
                        }
                        item(key = "g:$group") {
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                tonalElevation = 3.dp,
                                modifier = Modifier.fillMaxWidth().weldShadow(MaterialTheme.shapes.medium, 1.dp),
                            ) {
                                Column {
                                    list.forEachIndexed { i, result ->
                                        if (i > 0) {
                                            HorizontalDivider(
                                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                                modifier = Modifier.padding(start = 68.dp),
                                            )
                                        }
                                        ResultRow(result.item, query) { onOpen(result.item.target) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Message(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(32.dp),
    )
}

@Composable
private fun ResultRow(item: WeldSearch.Item, query: String, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .heightIn(min = 60.dp)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Box(
            Modifier.size(40.dp).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            val tint = MaterialTheme.colorScheme.onSecondaryContainer
            val res = item.iconRes
            if (res != null && res != 0) {
                Icon(painterResource(res), contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
            } else {
                Icon(defaultIcon(item.kind), contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
            }
        }
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(
                highlighted(item.title, query),
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            item.detail?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun defaultIcon(kind: WeldSearch.Kind): ImageVector = when (kind) {
    WeldSearch.Kind.ACTION -> Icons.AutoMirrored.Filled.List
    WeldSearch.Kind.FEATURE -> Icons.Filled.Build
    else -> Icons.Filled.Settings
}

/** [title] with the typed words in bold, where they appear as typed (case aside). */
@Composable
private fun highlighted(title: String, query: String): AnnotatedString {
    val words = query.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    val bold = SpanStyle(fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
    return buildAnnotatedString {
        append(title)
        words.forEach { word ->
            var from = 0
            while (true) {
                val at = title.indexOf(word, from, ignoreCase = true)
                if (at < 0) break
                addStyle(bold, at, at + word.length)
                from = at + word.length
            }
        }
    }
}
