/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */

package org.kde.kdeconnect.ui.compose.screen.device

import androidx.compose.animation.AnimatedContent
import org.kde.kdeconnect.ui.compose.components.weldShadow
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import org.kde.kdeconnect.ui.compose.components.HintPill
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.kde.kdeconnect.PairingHandler
import org.kde.kdeconnect.extensions.safeDrawingBottomPadding
import org.kde.kdeconnect.ui.compose.screen.clipboard.DeviceState
import org.kde.kdeconnect.ui.compose.screen.clipboard.PowerButton
import org.kde.kdeconnect.ui.compose.screen.clipboard.DeviceTypeGlyph
import org.kde.kdeconnect.ui.compose.screen.clipboard.WithTypeBadge
import org.kde.kdeconnect.ui.compose.screen.clipboard.deviceTypePlacement
import org.kde.kdeconnect_tp.R

/** What a device page shows when it can't show the device's features. */
enum class WeldPairingStage { NOT_PAIRED, REQUESTED, REQUESTED_BY_PEER, UNREACHABLE, PAIRED_UNREACHABLE }

fun weldPairingStage(pairState: PairingHandler.PairState, reachable: Boolean): WeldPairingStage = when {
    pairState == PairingHandler.PairState.Paired -> WeldPairingStage.PAIRED_UNREACHABLE
    !reachable -> WeldPairingStage.UNREACHABLE
    pairState == PairingHandler.PairState.Requested -> WeldPairingStage.REQUESTED
    pairState == PairingHandler.PairState.RequestedByPeer -> WeldPairingStage.REQUESTED_BY_PEER
    else -> WeldPairingStage.NOT_PAIRED
}

/**
 * Weld's page for a device that isn't paired, is being paired, or can't be reached (in place of
 * upstream's DevicePairingScreen and DeviceErrorScreen): the same status card as a paired
 * device's page, then one clear step - pair, compare the key, accept, or search again. The pairing
 * logic and wording are upstream's; [message] is upstream's reason when a pairing attempt failed.
 */
@Composable
fun WeldPairingScreen(
    stage: WeldPairingStage,
    address: String?,
    onAddressCopied: () -> Unit,
    /** The device's kind (phone, laptop, ...), shown where Settings put it on the Devices list. */
    deviceType: org.kde.kdeconnect.DeviceType? = null,
    verificationKey: String,
    message: String?,
    isRefreshing: Boolean,
    onPair: () -> Unit,
    onAccept: () -> Unit,
    onReject: () -> Unit,
    onCancel: () -> Unit,
    onSearchAgain: () -> Unit,
    onUnpair: () -> Unit,
    // A pairing request just failed: the button shows it for a moment (see WeldPairing.recentlyFailed).
    pairingFailed: Boolean = false,
    // This phone just withdrew its request: a broken link on the button for a moment.
    pairingCancelled: Boolean = false,
    // Searching again just found nothing: an amber "?" for a moment (see WeldReachability.recentlyNotFound).
    searchFoundNothing: Boolean = false,
    // Bumped to point at the pair button (eg. "Pair to unlock" tapped): it pops, a ring spreads.
    pairNudge: Int = 0,
    // Under the step: for a paired device that's away its features, for one not paired yet a
    // glimpse of them (see weldOfflineFeatures, weldLockedFeaturesPreview).
    below: LazyListScope.() -> Unit = {},
    // Beside the Devices list (where the toolbar doesn't name the device): the title is the
    // device's name, copied with a tap, instead of its state (the power button and the text
    // under the card already say that).
    name: String? = null,
) {
    val bottomInset = safeDrawingBottomPadding().calculateBottomPadding()
    // The step's buttons are felt as they're pressed.
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val felt = { action: () -> Unit -> { haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.ContextClick); action() } }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    // "Pair to unlock" pointing at the pair button: scrolled back up to it first, if it's out of
    // sight (sideways, the page is short).
    // The button's pop and ring wait until it's back in view, or they'd play out unseen.
    var shownNudge by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(pairNudge) }
    androidx.compose.runtime.LaunchedEffect(pairNudge) {
        if (pairNudge > 0 && (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0)) {
            listState.animateScrollToItem(0)
        }
        shownNudge = pairNudge
    }
    // What part of the screen the page shows, clear of the bottom bar: the locked preview's pill
    // keeps to the part of its card in view.
    val viewport = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<Pair<Float, Float>?>(null) }
    val bottomInsetPx = with(androidx.compose.ui.platform.LocalDensity.current) { bottomInset.toPx() }
    androidx.compose.runtime.CompositionLocalProvider(LocalLockedPreviewViewport provides viewport) {
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().onGloballyPositioned {
            val b = it.boundsInRoot()
            viewport.value = b.top to (b.bottom - bottomInsetPx)
        },
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp + bottomInset),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "status") {
            Card {
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 76.dp).padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // The page's one button for pairing or searching again - the same one, and the
                    // same look, as the device's row on the Devices page; the text under the card
                    // says what it does. Pending requests have their own buttons below instead.
                    val typeAt = deviceTypePlacement()
                    val badgeType = deviceType ?: org.kde.kdeconnect.DeviceType.PHONE
                    WithTypeBadge(badgeType, large = true, shown = deviceType != null) {
                    PowerButton(
                        state = when (stage) {
                            WeldPairingStage.NOT_PAIRED -> DeviceState.UNPAIRED
                            WeldPairingStage.REQUESTED -> DeviceState.PAIRING
                            WeldPairingStage.REQUESTED_BY_PEER -> DeviceState.PAIR_REQUEST
                            WeldPairingStage.UNREACHABLE, WeldPairingStage.PAIRED_UNREACHABLE -> DeviceState.UNREACHABLE
                        },
                        size = 48.dp,
                        iconSize = 24.dp,
                        onClick = when (stage) {
                            WeldPairingStage.NOT_PAIRED -> onPair
                            // Tapped again while waiting: withdraws the request.
                            WeldPairingStage.REQUESTED -> onCancel
                            WeldPairingStage.UNREACHABLE, WeldPairingStage.PAIRED_UNREACHABLE -> onSearchAgain.takeUnless { isRefreshing }
                            else -> null
                        },
                        busy = isRefreshing,
                        failed = pairingFailed,
                        cancelled = pairingCancelled,
                        notFound = searchFoundNothing,
                        nudge = shownNudge,
                    )
                    }
                    Column(Modifier.weight(1f)) {
                        StatusTitle(
                            name ?: stringResource(
                                when (stage) {
                                    WeldPairingStage.NOT_PAIRED -> R.string.device_not_paired
                                    WeldPairingStage.REQUESTED -> R.string.weld_pairing_waiting
                                    WeldPairingStage.REQUESTED_BY_PEER -> R.string.pair_requested
                                    WeldPairingStage.UNREACHABLE, WeldPairingStage.PAIRED_UNREACHABLE -> R.string.weld_device_state_unreachable
                                },
                            ),
                            deviceType,
                            typeAt,
                            copyable = name != null,
                        )
                        // Why the last request failed, for a moment (the page clears it), then
                        // back to the address - crossfading both ways.
                        AnimatedContent(message, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "pairingMessage") { shown ->
                        if (shown != null) {
                            Text(
                                shown,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        } else {
                            // Where it is, or for a paired device that's away, where it was last seen.
                            DeviceDetailLine(
                                address,
                                lastSeen = stage == WeldPairingStage.PAIRED_UNREACHABLE || stage == WeldPairingStage.UNREACHABLE,
                                extra = null,
                                onCopied = onAddressCopied,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                        }
                    }
                    if (deviceType != null && typeAt == org.kde.kdeconnect.ui.WeldSettings.TypeIcon.LINED_UP) {
                        DeviceTypeGlyph(deviceType, 20.dp, Modifier.padding(end = 4.dp))
                    }
                    if (stage == WeldPairingStage.PAIRED_UNREACHABLE) {
                        FilledIconButton(
                            onClick = onUnpair,
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            ),
                        ) {
                            Icon(painterResource(R.drawable.ic_reject_pairing_24dp), contentDescription = stringResource(R.string.device_menu_unpair), modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }

        item(key = "step") {
            AnimatedContent(stage, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "pairingStep") { current ->
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    when (current) {
                        // Just the one step, on a pill as the Devices page's hint is; what pairing
                        // means is a tap on it away.
                        WeldPairingStage.NOT_PAIRED -> {
                            var infoOpen by remember { mutableStateOf(false) }
                            Box(Modifier.fillMaxWidth().padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
                                HintPill(
                                    stringResource(R.string.weld_pairing_tap_to_pair),
                                    infoDescription = stringResource(R.string.weld_pairing_info_title),
                                    onClick = { infoOpen = true },
                                )
                            }
                            if (infoOpen) InfoDialog(
                                title = stringResource(R.string.weld_pairing_info_title),
                                text = stringResource(R.string.pairing_explanation),
                                onDismiss = { infoOpen = false },
                            )
                        }
                        WeldPairingStage.REQUESTED -> {
                            KeyCard(verificationKey, waiting = true)
                            OutlinedButton(onClick = felt(onCancel), shape = Pill, modifier = WideButton) {
                                Text(stringResource(R.string.cancel))
                            }
                        }
                        WeldPairingStage.REQUESTED_BY_PEER -> {
                            KeyCard(verificationKey, waiting = false)
                            Explanation(stringResource(R.string.pairing_explanation))
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                OutlinedButton(onClick = felt(onReject), shape = Pill, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) {
                                    Text(stringResource(R.string.pairing_reject))
                                }
                                Button(onClick = felt(onAccept), shape = Pill, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) {
                                    Text(stringResource(R.string.pairing_accept))
                                }
                            }
                        }
                        // Same as not paired: the one step on a pill, why it may not be found a tap away.
                        WeldPairingStage.UNREACHABLE, WeldPairingStage.PAIRED_UNREACHABLE -> {
                            var infoOpen by remember { mutableStateOf(false) }
                            Box(Modifier.fillMaxWidth().padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
                                HintPill(
                                    stringResource(R.string.weld_pairing_tap_to_search),
                                    infoDescription = stringResource(R.string.weld_unreachable_info_title),
                                    onClick = { infoOpen = true },
                                )
                            }
                            if (infoOpen) InfoDialog(
                                title = stringResource(R.string.weld_unreachable_info_title),
                                // A paired one's features stay settable below; that's said here too.
                                text = stringResource(R.string.weld_unreachable_info) +
                                    if (current == WeldPairingStage.PAIRED_UNREACHABLE) "\n\n" + stringResource(R.string.weld_unreachable_info_paired) else "",
                                onDismiss = { infoOpen = false },
                            )
                        }
                    }
                }
            }
        }

        below()
    }
    }
}

private val Pill = RoundedCornerShape(28.dp)
private val WideButton = Modifier.fillMaxWidth().heightIn(min = 52.dp)

@Composable
private fun Card(content: @Composable () -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        tonalElevation = 3.dp,
        modifier = Modifier.fillMaxWidth().weldShadow(MaterialTheme.shapes.medium, 2.dp),
    ) { content() }
}

/** What a step's pill is about: what pairing means, or why a device may not be found. */
@Composable
private fun InfoDialog(title: String, text: String, onDismiss: () -> Unit) =
    org.kde.kdeconnect.ui.compose.components.WeldInfoDialog(title, text, onDismiss, painterResource(R.drawable.ic_baseline_info_24))

/** [emphasis]: the line saying what the card's button does, in the accent colour. */
@Composable
private fun Explanation(text: String, emphasis: Boolean = false) {
    Text(
        text,
        style = if (emphasis) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
        color = if (emphasis) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
    )
}

/** The key both devices show while pairing, large enough to compare at a glance. */
@Composable
private fun KeyCard(key: String, waiting: Boolean) {
    Card {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_key), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                Text(
                    stringResource(R.string.weld_pairing_key_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
            Box(Modifier.padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                Text(
                    key.ifEmpty { "…" },
                    style = MaterialTheme.typography.headlineLarge.copy(fontFamily = FontFamily.Monospace, letterSpacing = 4.sp),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (waiting) {
                    CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                }
                Text(
                    stringResource(if (waiting) R.string.weld_pairing_key_waiting else R.string.weld_pairing_key_compare),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(start = if (waiting) 8.dp else 0.dp),
                )
            }
        }
    }
}
