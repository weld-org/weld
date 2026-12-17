/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */

package org.kde.kdeconnect.ui

import android.content.Intent
import kotlinx.coroutines.launch
import org.kde.kdeconnect.ui.compose.components.weldShadow
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.fragment.app.Fragment
import org.kde.kdeconnect.extensions.safeDrawingBottomPadding
import org.kde.kdeconnect.ui.about.AboutKDEActivity
import org.kde.kdeconnect.ui.about.EasterEggActivity
import org.kde.kdeconnect.ui.about.LicensesActivity
import org.kde.kdeconnect.ui.about.applicationAboutData
import org.kde.kdeconnect.ui.compose.KdeTheme
import org.kde.kdeconnect.ui.compose.screen.about.AboutScreen
import org.kde.kdeconnect_tp.BuildConfig
import org.kde.kdeconnect_tp.R

/**
 * Weld's own About page, standing in for upstream's AboutFragment while the bottom bar is on (see
 * WeldBottomNav.substitute). Upstream's About - its authors, website, donations, licenses - stays
 * one tap away under "Based on KDE Connect", drawn by upstream's own AboutScreen with upstream's
 * own data, so its credits keep following upstream; only its name is set back to KDE Connect
 * (the shared app-name string now reads Weld).
 */
class WeldAboutFragment : Fragment(), WeldBottomNav.BackHandler {

    private var showingUpstream by mutableStateOf(false)

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                KdeTheme(requireContext()) { org.kde.kdeconnect.ui.compose.components.UnderToolbar {
                    // Text outside a Surface would otherwise default to black, unreadable in dark theme.
                    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                    AnimatedContent(
                        targetState = showingUpstream,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "about",
                    ) { upstream ->
                        if (upstream) UpstreamAbout() else WeldAbout()
                    }
                    }
                }}
            }
        }

    override fun onResume() {
        super.onResume()
        updateTitle()
    }

    /** Back (and the toolbar arrow) first leaves the nested KDE Connect page. */
    override val hasWeldBack: Boolean get() = showingUpstream

    override fun handleWeldBack(): Boolean {
        if (!showingUpstream) return false
        showingUpstream = false
        updateTitle()
        WeldBottomNav.of(activity)?.pageBackStateChanged()
        return true
    }

    /** The app's log into a file the user picks, to go with a problem report - as upstream's
     * Settings row does it (that row isn't on Weld's Settings: it's here, by Report a problem). */
    private val exportLogs = registerForActivityResult(org.kde.kdeconnect.helpers.CreateFileResultContract()) { uri: android.net.Uri? ->
        val output = uri?.let { context?.contentResolver?.openOutputStream(it) } ?: return@registerForActivityResult
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            val process = Runtime.getRuntime().exec(arrayOf("logcat", "-d"))
            process.inputStream.reader(Charsets.UTF_8).use { reader ->
                output.writer(Charsets.UTF_8).use { writer ->
                    writer.write("Weld ${BuildConfig.VERSION_NAME}\n")
                    writer.write("Android ${android.os.Build.VERSION.RELEASE} (${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL})\n")
                    reader.copyTo(writer)
                }
            }
        }
    }

    private fun updateTitle() {
        (activity as? AppCompatActivity)?.supportActionBar?.apply {
            title = getString(if (showingUpstream) R.string.weld_about_kde_connect_title else R.string.about)
            subtitle = null
        }
    }

    private fun openUrl(url: String?) {
        url?.let { startActivity(Intent(Intent.ACTION_VIEW, it.toUri())) }
    }

    @Composable
    private fun UpstreamAbout() {
        val data = applicationAboutData.copy(name = R.string.weld_about_kde_connect)
        AboutScreen(
            aboutData = data,
            onEasterEggTriggered = { startActivity(Intent(requireContext(), EasterEggActivity::class.java)) },
            onReportBugClicked = { openUrl(data.bugURL) },
            onDonateClicked = { openUrl(data.donateURL) },
            onSourceCodeClicked = { openUrl(data.sourceCodeURL) },
            onLicensesClicked = { startActivity(Intent(requireContext(), LicensesActivity::class.java)) },
            onAboutKdeClicked = { startActivity(Intent(requireContext(), AboutKDEActivity::class.java)) },
            onWebsiteClicked = { openUrl(data.websiteURL) },
        )
    }

    /** Weld itself, as the developer's card shows who made it: the icon, the name and version,
     * what it does, and its pages - the website, the source code and what's new. */
    @Composable
    private fun AppCard() {
        val site = stringResource(R.string.weld_about_project_website)
        val repo = stringResource(R.string.weld_about_project_repo)
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // The launcher icon, drawn from its two layers (an adaptive icon can't be
                // painted directly), clipped to a circle like most launchers show it.
                Box(Modifier.size(64.dp).clip(CircleShape), contentAlignment = Alignment.Center) {
                    Image(painterResource(R.drawable.ic_launcher_background), null, Modifier.size(96.dp))
                    Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.size(96.dp))
                }
                Column(Modifier.padding(start = 16.dp)) {
                    Text(
                        stringResource(R.string.weld_about_version, BuildConfig.VERSION_NAME),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(stringResource(R.string.kde_connect), style = MaterialTheme.typography.titleLarge)
                }
            }
            Text(
                stringResource(R.string.weld_about_tagline),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 12.dp),
            )
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                LinkButton(R.drawable.ic_weld_globe_24dp, stringResource(R.string.weld_about_website), Modifier.weight(1f)) { openUrl(site) }
                LinkButton(R.drawable.ic_weld_code_24dp, stringResource(R.string.weld_about_source), Modifier.weight(1f)) { openUrl(repo) }
                LinkButton(R.drawable.ic_weld_changelog_24dp, stringResource(R.string.weld_about_changelog), Modifier.weight(1f)) { openUrl("$repo/releases") }
            }
        }
    }

    @Composable
    private fun WeldAbout() {
        val bottomInset = safeDrawingBottomPadding().calculateBottomPadding()
        val repo = stringResource(R.string.weld_about_project_repo)
        val appCard: LazyListScope.() -> Unit = {
            item(key = "app") { Card { AppCard() } }
        }
        val cards: LazyListScope.() -> Unit = {
            item(key = "weld") {
                Card { DeveloperCard() }
            }
            item(key = "links") {
                Card {
                    LinkRow(stringResource(R.string.weld_about_project_issues_title), stringResource(R.string.weld_about_project_issues_summary)) { openUrl("$repo/issues") }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), modifier = Modifier.padding(horizontal = 16.dp))
                    LinkRow(stringResource(R.string.settings_export_logs), stringResource(R.string.settings_export_logs_text)) {
                        try {
                            exportLogs.launch(org.kde.kdeconnect.helpers.CreateFileParams("text/plain", "weld-log.txt"))
                        } catch (_: android.content.ActivityNotFoundException) {
                            android.widget.Toast.makeText(requireContext(), R.string.no_file_browser, android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), modifier = Modifier.padding(horizontal = 16.dp))
                    LinkRow(stringResource(R.string.weld_about_based_on), stringResource(R.string.weld_about_based_on_summary)) {
                        showingUpstream = true
                        updateTitle()
                        WeldBottomNav.of(activity)?.pageBackStateChanged()
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), modifier = Modifier.padding(horizontal = 16.dp))
                    LinkRow(stringResource(R.string.licenses), null) {
                        startActivity(Intent(requireContext(), LicensesActivity::class.java))
                    }
                }
            }
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            if (org.kde.kdeconnect.ui.compose.screen.clipboard.isTwoPane(constraints)) {
                // Wide (landscape, tablets): Weld's card beside the others rather than above them.
                Row(Modifier.fillMaxSize()) {
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        contentPadding = PaddingValues(start = 16.dp, top = 16.dp, bottom = 16.dp + bottomInset),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) { appCard() }
                    LazyColumn(
                        modifier = Modifier.weight(1.2f).fillMaxHeight(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 16.dp + bottomInset),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) { cards() }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 16.dp + bottomInset),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    appCard()
                    cards()
                }
            }
        }
    }

    @Composable
    private fun Card(content: @Composable () -> Unit) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            tonalElevation = 3.dp,
            modifier = Modifier.fillMaxWidth().weldShadow(MaterialTheme.shapes.medium, 2.dp),
        ) {
            Column { content() }
        }
    }

    /** Who made Weld: a photo (or an initial, until there is one), the name, and links to the
     * developer's website, GitHub and a donation page - each shown once it's filled in
     * (strings.xml); debug builds show the website and Donate buttons before that, so the card
     * can be seen as it will be. */
    @Composable
    private fun DeveloperCard() {
        val name = stringResource(R.string.weld_about_developer_name)
        val website = stringResource(R.string.weld_about_developer_website)
        val github = stringResource(R.string.weld_about_developer_github)
        val donate = stringResource(R.string.weld_about_developer_donate)
        val preview = BuildConfig.DEBUG
        val open = { url: String ->
            if (url.isNotEmpty()) openUrl(url)
            else android.widget.Toast.makeText(requireContext(), R.string.weld_about_link_not_set, android.widget.Toast.LENGTH_SHORT).show()
        }
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(name)
                Column(Modifier.padding(start = 16.dp)) {
                    Text(stringResource(R.string.weld_about_developer_label), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(name, style = MaterialTheme.typography.titleLarge)
                }
            }
            val showWebsite = website.isNotEmpty() || preview
            val showDonate = donate.isNotEmpty() || preview
            if (showWebsite || github.isNotEmpty() || showDonate) {
                Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (showWebsite) {
                        LinkButton(R.drawable.ic_weld_globe_24dp, stringResource(R.string.weld_about_website), Modifier.weight(1f)) { open(website) }
                    }
                    if (github.isNotEmpty()) {
                        LinkButton(R.drawable.ic_weld_code_24dp, stringResource(R.string.weld_about_github), Modifier.weight(1f)) { open(github) }
                    }
                    if (showDonate) {
                        DonateButton(Modifier.weight(1f)) {
                            WeldMakerHint.tapped(requireContext())
                            open(donate)
                        }
                    }
                }
            }
        }
    }

    /** The developer's photo (res/drawable-nodpi/weld_developer_photo), otherwise their initial
     * on the accent colour. Named directly: looked up by name, release builds' resource
     * shrinking took it out as unused. */
    @Composable
    private fun Avatar(name: String) {
        val photo = R.drawable.weld_developer_photo
        Box(
            Modifier.size(64.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            if (photo != 0) {
                Image(painterResource(photo), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Text(
                    name.take(1).uppercase(),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
    }

    /** The one button in the accent colour, a heart on it: giving takes a single tap. */
    @Composable
    private fun DonateButton(modifier: Modifier, onClick: () -> Unit) {
        val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
        androidx.compose.material3.Button(
            onClick = {
                haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.ContextClick)
                onClick()
            },
            shape = RoundedCornerShape(28.dp),
            contentPadding = PaddingValues(horizontal = 12.dp),
            modifier = modifier.heightIn(min = 44.dp),
        ) {
            Icon(Icons.Filled.Favorite, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(stringResource(R.string.weld_about_donate), modifier = Modifier.padding(start = 8.dp), maxLines = 1)
        }
    }

    @Composable
    private fun LinkButton(icon: Int, label: String, modifier: Modifier, onClick: () -> Unit) {
        val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
        FilledTonalButton(
            onClick = {
                haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.ContextClick)
                onClick()
            },
            shape = RoundedCornerShape(28.dp),
            contentPadding = PaddingValues(horizontal = 12.dp),
            modifier = modifier.heightIn(min = 44.dp),
        ) {
            Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(18.dp))
            Text(label, modifier = Modifier.padding(start = 8.dp), maxLines = 1)
        }
    }

    @Composable
    private fun LinkRow(title: String, summary: String?, onClick: () -> Unit) {
        Row(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 64.dp).padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                if (summary != null) {
                    Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
