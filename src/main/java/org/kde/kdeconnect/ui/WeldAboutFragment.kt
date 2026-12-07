/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */

package org.kde.kdeconnect.ui

import android.content.Intent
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
                KdeTheme(requireContext()) {
                    AnimatedContent(
                        targetState = showingUpstream,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "about",
                    ) { upstream ->
                        if (upstream) UpstreamAbout() else WeldAbout()
                    }
                }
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

    @Composable
    private fun WeldAbout() {
        val bottomInset = safeDrawingBottomPadding().calculateBottomPadding()
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 16.dp + bottomInset),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(key = "header") {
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
            item(key = "weld") {
                Card {
                    InfoRow(stringResource(R.string.weld_about_developer_label), stringResource(R.string.weld_about_developer_name))
                }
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
    }

    @Composable
    private fun Card(content: @Composable () -> Unit) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            tonalElevation = 3.dp,
            shadowElevation = 2.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column { content() }
        }
    }

    @Composable
    private fun InfoRow(label: String, value: String) {
        Column(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.Center) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodyLarge)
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
