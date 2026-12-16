/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */

package org.kde.kdeconnect.ui

import android.content.Intent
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

    /** Icon, name, version and tagline. */
    @Composable
    private fun Hero() {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            // The launcher icon, drawn from its two layers (an adaptive icon can't be
            // painted directly), clipped to a circle like most launchers show it.
            Box(Modifier.size(96.dp).clip(RoundedCornerShape(50)), contentAlignment = Alignment.Center) {
                Image(painterResource(R.drawable.ic_launcher_background), null, Modifier.size(144.dp))
                Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.size(144.dp))
            }
            Text(stringResource(R.string.kde_connect), style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 12.dp))
            Text(
                stringResource(R.string.weld_about_version, BuildConfig.VERSION_NAME),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                stringResource(R.string.weld_about_tagline),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 12.dp, start = 16.dp, end = 16.dp),
            )
        }
    }

    @Composable
    private fun WeldAbout() {
        val bottomInset = safeDrawingBottomPadding().calculateBottomPadding()
        val cards: LazyListScope.() -> Unit = {
            item(key = "weld") {
                Card { DeveloperCard() }
            }
            item(key = "project") {
                Card { ProjectLinks() }
            }
            item(key = "links") {
                Card {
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
                // Wide (landscape, tablets): the icon and name beside the cards rather than above
                // them - sideways they took the whole first screen.
                Row(Modifier.fillMaxSize()) {
                    // Centred top to bottom, still scrolling if the window is too short for it.
                    val paneHeight = this@BoxWithConstraints.maxHeight
                    Box(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())) {
                        Box(
                            Modifier.fillMaxWidth().heightIn(min = paneHeight)
                                .padding(start = 16.dp, top = 16.dp, bottom = 16.dp + bottomInset),
                            contentAlignment = Alignment.Center,
                        ) { Hero() }
                    }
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
                    item(key = "header") { Hero() }
                    cards()
                }
            }
        }
    }

    /** Weld's own pages - beside the developer's own ones above: its website, its code, where to
     * report a problem, and its releases. */
    @Composable
    private fun ProjectLinks() {
        val site = stringResource(R.string.weld_about_project_website)
        val repo = stringResource(R.string.weld_about_project_repo)
        val divider = @Composable {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), modifier = Modifier.padding(horizontal = 16.dp))
        }
        LinkRow(stringResource(R.string.weld_about_project_website_title), site.removePrefix("https://")) { openUrl(site) }
        divider()
        LinkRow(stringResource(R.string.weld_about_project_source_title), repo.removePrefix("https://")) { openUrl(repo) }
        divider()
        LinkRow(stringResource(R.string.weld_about_project_issues_title), stringResource(R.string.weld_about_project_issues_summary)) { openUrl("$repo/issues") }
        divider()
        LinkRow(stringResource(R.string.weld_about_project_releases_title), stringResource(R.string.weld_about_project_releases_summary)) { openUrl("$repo/releases") }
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
