/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */
package org.kde.kdeconnect.ui.compose.screen.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.kde.kdeconnect.extensions.safeDrawingBottomPadding
import org.kde.kdeconnect.ui.WeldSettings
import org.kde.kdeconnect.ui.compose.components.weldShadow
import org.kde.kdeconnect_tp.R

/**
 * What [WeldTrustedNetworksScreen] shows and changes: kept by the page's fragment, which reads
 * upstream's TrustedNetworkHelper (the same settings upstream's own page uses).
 */
class TrustedNetworksState(
    allAllowed: Boolean,
    networks: List<String>,
    current: String?,
) {
    /** Devices are looked for on any network (upstream: "Allow all"). */
    var allAllowed by mutableStateOf(allAllowed)
    /** The trusted networks' names as Android gives them (in quotes, as upstream keeps them). */
    var networks by mutableStateOf(networks)
    /** The Wi-Fi network the phone is on, if it's on one and its name can be read. */
    var current by mutableStateOf(current)
}

/** A network's name as said, without the quotes Android puts around it. */
private fun shown(ssid: String) = ssid.removeSurrounding("\"")

/**
 * Settings > Trusted networks, in Weld's look: whether devices are looked for on any network, or
 * only on the Wi-Fi networks listed - the one the phone is on added with a tap, any removed with
 * a tap (and back with Undo).
 */
@Composable
fun WeldTrustedNetworksScreen(
    state: TrustedNetworksState,
    onAllAllowedChange: (Boolean) -> Unit,
    onTrust: (String) -> Unit,
    onRemove: (String) -> Unit,
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val bottomInset = safeDrawingBottomPadding().calculateBottomPadding()
    val animated = remember { WeldSettings.isAnimationsEnabled(context) }
    val scale = remember { WeldSettings.animationScale(context) }
    fun ms(fast: Int) = (fast * scale).toInt()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 16.dp + bottomInset),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "intro") {
            Text(
                stringResource(R.string.weld_trusted_intro),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
        item(key = "any") {
            Surface(
                shape = MaterialTheme.shapes.medium,
                tonalElevation = 3.dp,
                modifier = Modifier.fillMaxWidth().weldShadow(MaterialTheme.shapes.medium, 2.dp),
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { onAllAllowedChange(!state.allAllowed) }
                        .heightIn(min = 72.dp)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f).padding(end = 16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(stringResource(R.string.weld_trusted_any_title), style = MaterialTheme.typography.titleMedium)
                        Text(
                            stringResource(if (state.allAllowed) R.string.weld_trusted_any_on else R.string.weld_trusted_any_off),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    Switch(checked = state.allAllowed, onCheckedChange = onAllAllowedChange)
                }
            }
        }
        // The list only means something while devices aren't looked for everywhere.
        item(key = "trusted") {
            AnimatedVisibility(
                visible = !state.allAllowed,
                enter = if (animated) fadeIn(tween(ms(220))) + expandVertically(tween(ms(260))) else fadeIn(tween(0)),
                exit = if (animated) fadeOut(tween(ms(150))) + shrinkVertically(tween(ms(220))) else fadeOut(tween(0)),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    CurrentNetwork(state.current, trusted = state.current in state.networks, onTrust = onTrust)
                    Text(
                        stringResource(R.string.trusted_networks),
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.primary,
                        modifier = Modifier.padding(start = 4.dp, top = 8.dp),
                    )
                    if (state.networks.isEmpty()) {
                        Text(
                            stringResource(R.string.weld_trusted_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    } else {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            tonalElevation = 3.dp,
                            modifier = Modifier.fillMaxWidth().weldShadow(MaterialTheme.shapes.medium, 2.dp),
                        ) {
                            Column {
                                state.networks.forEachIndexed { index, ssid ->
                                    if (index > 0) {
                                        HorizontalDivider(
                                            color = colors.outlineVariant.copy(alpha = 0.5f),
                                            modifier = Modifier.padding(horizontal = 16.dp),
                                        )
                                    }
                                    NetworkRow(ssid, isCurrent = ssid == state.current, onRemove = { onRemove(ssid) })
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The network the phone is on: trusted already, or a button to trust it. */
@Composable
private fun CurrentNetwork(ssid: String?, trusted: Boolean, onTrust: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = colors.secondaryContainer.copy(alpha = 0.5f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 68.dp).padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WifiMark()
            Column(Modifier.weight(1f).padding(start = 16.dp, end = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    stringResource(R.string.weld_trusted_current),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant,
                )
                if (ssid != null) {
                    NetworkName(ssid)
                } else {
                    Text(stringResource(R.string.weld_trusted_no_wifi), style = MaterialTheme.typography.bodyMedium)
                }
            }
            when {
                ssid == null -> {}
                trusted -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ic_weld_check_24dp), contentDescription = null, tint = colors.primary, modifier = Modifier.size(18.dp))
                    Text(
                        stringResource(R.string.weld_trusted_is_trusted),
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.primary,
                        modifier = Modifier.padding(start = 6.dp, end = 4.dp),
                    )
                }
                else -> FilledTonalButton(onClick = { onTrust(ssid) }, shape = RoundedCornerShape(20.dp)) {
                    Text(stringResource(R.string.weld_trusted_trust))
                }
            }
        }
    }
}

/** One trusted network: its name, "Connected" when the phone is on it, and removing it. */
@Composable
private fun NetworkRow(ssid: String, isCurrent: Boolean, onRemove: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WifiMark()
        Row(Modifier.weight(1f).padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            NetworkName(ssid, Modifier.weight(1f, fill = false))
            if (isCurrent) {
                Text(
                    stringResource(R.string.weld_trusted_connected),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
        IconButton(onClick = onRemove) {
            Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.weld_trusted_remove), tint = colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun WifiMark() {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.size(40.dp).background(colors.secondaryContainer, CircleShape), contentAlignment = Alignment.Center) {
        Icon(painterResource(R.drawable.ic_wifi), contentDescription = null, tint = colors.onSecondaryContainer, modifier = Modifier.size(20.dp))
    }
}

/** A network's name as names are shown in Weld: fixed-width, on a soft rounded background. */
@Composable
private fun NetworkName(ssid: String, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Text(
        shown(ssid),
        style = MaterialTheme.typography.bodyMedium,
        fontFamily = FontFamily.Monospace,
        fontSize = MaterialTheme.typography.bodyMedium.fontSize * 0.88f,
        color = colors.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .background(colors.secondaryContainer.copy(alpha = 0.7f), RoundedCornerShape(4.dp))
            .padding(horizontal = 5.dp, vertical = 1.dp),
    )
}

/** Why the network's name needs location access, before Android asks for it. */
@Composable
fun LocationNeededDialog(onContinue: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.weld_trusted_location_title)) },
        text = { Text(stringResource(R.string.weld_trusted_location_text)) },
        confirmButton = { TextButton(onClick = onContinue) { Text(stringResource(R.string.weld_trusted_location_continue)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } },
    )
}
