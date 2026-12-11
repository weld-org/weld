/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */

package org.kde.kdeconnect.ui.compose.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.withLink
import org.kde.kdeconnect.ui.compose.screen.clipboard.pressScale
import org.kde.kdeconnect_tp.R

/**
 * "Other devices running Weld appear here", kept short, on a soft pill whose info icon (or the
 * pill itself) opens the longer story: KDE Connect devices count too, the same network, and what
 * to check when one doesn't show up.
 */
@Composable
fun DiscoveryHint(modifier: Modifier = Modifier) {
    var open by rememberSaveable { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    HintPill(
        stringResource(R.string.pairing_description),
        infoDescription = stringResource(R.string.weld_discovery_help_title),
        onClick = { open = true },
        modifier = modifier,
    )
    if (open) {
        val close = { open = false }
        AlertDialog(
            onDismissRequest = close,
            // A tap anywhere on it closes it too, not only outside it or on OK.
            modifier = Modifier.clickable(interactionSource = null, indication = null, onClick = close),
            icon = { Icon(painterResource(R.drawable.ic_baseline_info_24), contentDescription = null) },
            title = { Text(stringResource(R.string.weld_discovery_help_title), Modifier.clickable(interactionSource = null, indication = null, onClick = close)) },
            text = {
                // Sideways it scrolls: the text fades out towards an edge with more beyond it,
                // rather than being cut along a line.
                val scroll = rememberScrollState()
                Column(
                    Modifier.clickable(interactionSource = null, indication = null, onClick = close).scrollEdgeFade(scroll).verticalScroll(scroll),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(stringResource(R.string.weld_discovery_help_who), style = MaterialTheme.typography.bodyMedium)
                    Text(
                        stringResource(R.string.weld_discovery_help_check),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            R.string.weld_discovery_help_network,
                            R.string.weld_discovery_help_app,
                            R.string.weld_discovery_help_firewall,
                            R.string.weld_discovery_help_vpn,
                        ).forEach { Bullet(stringResource(it)) }
                    }
                    // Where the page can open Add by IP, the sentence links straight to it
                    // instead of pointing up at the toolbar's IP+.
                    val addByIp = LocalAddByIp.current
                    if (addByIp != null) {
                        val linkStyle = androidx.compose.ui.text.TextLinkStyles(
                            androidx.compose.ui.text.SpanStyle(
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                                textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline,
                            ),
                        )
                        val prefix = stringResource(R.string.weld_discovery_help_manual_prefix)
                        val link = stringResource(R.string.weld_discovery_help_manual_link)
                        Text(
                            androidx.compose.ui.text.buildAnnotatedString {
                                append(prefix)
                                append(" ")
                                withLink(
                                    androidx.compose.ui.text.LinkAnnotation.Clickable("addByIp", linkStyle) {
                                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                        close()
                                        addByIp()
                                    },
                                ) { append(link) }
                                append(".")
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    } else {
                        Text(
                            stringResource(R.string.weld_discovery_help_manual),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = close) { Text(stringResource(android.R.string.ok)) } },
        )
    }
}

@Composable
private fun Bullet(text: String) {
    Row {
        Text("•", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.width(16.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

/** Opens the Devices page's Add by IP, where a page offers it (null elsewhere): the "Finding
 * devices" dialog then shows a button for it. */
val LocalAddByIp = androidx.compose.runtime.staticCompositionLocalOf<(() -> Unit)?> { null }

/**
 * A short hint on a soft pill, with an info mark at its end: tapping it (anywhere) tells more -
 * [onClick] opens that. The Devices page's "Other devices running Weld appear here", a device's
 * "Tap the link button to send a pairing request".
 */
@Composable
fun HintPill(text: String, infoDescription: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val haptics = LocalHapticFeedback.current
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val shape = RoundedCornerShape(50)
    // Not Surface(onClick): that grows to the 48dp touch minimum, and its shadow with it, around
    // a slimmer pill.
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
            .pressScale(interaction, pressedScale = 0.97f)
            .weldShadow(shape, 1.dp)
            .clip(shape)
            .clickable(interactionSource = interaction, indication = androidx.compose.material3.ripple(), role = androidx.compose.ui.semantics.Role.Button) {
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                onClick()
            },
    ) {
        Row(
            Modifier.padding(start = 16.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f, fill = false))
            Spacer(Modifier.width(8.dp))
            Icon(
                painterResource(R.drawable.ic_baseline_info_24),
                contentDescription = infoDescription,
                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.75f),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
