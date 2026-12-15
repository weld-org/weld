/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */

package org.kde.kdeconnect.ui.compose.screen.clipboard

import androidx.compose.foundation.background
import org.kde.kdeconnect.ui.compose.components.weldShadow
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.kde.kdeconnect.extensions.safeDrawingBottomPadding
import org.kde.kdeconnect.ui.compose.screen.customdevices.CustomDevicesViewModel
import org.kde.kdeconnect.ui.compose.screen.customdevices.DeviceHostUiModel
import org.kde.kdeconnect.ui.compose.screen.customdevices.DialogState
import org.kde.kdeconnect.ui.compose.screen.customdevices.PingState
import org.kde.kdeconnect.ui.compose.screen.customdevices.SaveResult
import org.kde.kdeconnect.ui.compose.screen.customdevices.UiEvent
import org.kde.kdeconnect_tp.R

/**
 * Weld's "Add by IP" view, opened in place on the Devices page (its toolbar's IP+ button) so the
 * bottom bar stays. All the logic - the saved list, validation, pings, undo - is upstream's
 * [CustomDevicesViewModel], which also backs upstream's own CustomDevicesActivity; only the look
 * is Weld's: rows on one rounded card, a ping-status dot per row, delete as a visible button.
 */
@Composable
fun WeldAddByIpScreen(viewModel: CustomDevicesViewModel) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = org.kde.kdeconnect.ui.compose.components.rememberWeldSnackbar()
    val undoLabel = stringResource(R.string.undo)
    val deletedLabel = stringResource(R.string.custom_device_deleted)
    val bottomInset = safeDrawingBottomPadding().calculateBottomPadding()

    LaunchedEffect(viewModel) {
        viewModel.uiEvents.collect { event ->
            when (event) {
                is UiEvent.ShowUndoSnackbar -> {
                    snackbar.show(deletedLabel, undoLabel, onAction = { viewModel.restoreDevice(event.deletedHost) })
                }
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 16.dp + bottomInset),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(key = "help") {
                Text(
                    stringResource(R.string.weld_add_by_ip_intro),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
            item(key = "add") {
                FilledTonalButton(
                    onClick = viewModel::openAddDialog,
                    shape = RoundedCornerShape(28.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(20.dp))
                    Text(stringResource(R.string.add_device_dialog_title), modifier = Modifier.padding(start = 8.dp))
                }
            }
            if (uiState.devices.isEmpty()) {
                item(key = "empty") { EmptyHosts(onAdd = viewModel::openAddDialog) }
            } else {
                item(key = "list") {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        tonalElevation = 3.dp,
                        modifier = Modifier.fillMaxWidth().weldShadow(MaterialTheme.shapes.medium, 2.dp),
                    ) {
                        Column {
                            uiState.devices.forEachIndexed { index, model ->
                                if (index > 0) {
                                    HorizontalDivider(
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                        modifier = Modifier.padding(horizontal = 16.dp),
                                    )
                                }
                                HostRow(
                                    model = model,
                                    onClick = { viewModel.openEditDialog(model.id) },
                                    onDelete = { viewModel.onDeviceDismissed(model.id) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (uiState.dialogState != DialogState.Hidden) {
        HostDialog(
            dialogState = uiState.dialogState,
            onConfirm = viewModel::onDialogConfirmed,
            onDismiss = viewModel::onDialogDismissed,
        )
    }
}

/**
 * One address: a network mark with its ping state as a dot on its corner; the nickname, if it
 * has one, over the address (in code style, as addresses are shown everywhere in Weld) and the
 * ping time; copy and remove at the end. A tap edits it.
 */
@Composable
private fun HostRow(model: DeviceHostUiModel, onClick: () -> Unit, onDelete: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val colors = MaterialTheme.colorScheme
    val address = model.host.toString()
    val nickname = WeldHostNames.get(context, address)
    val (statusText, dotColor) = when (val ping = model.pingState) {
        is PingState.InProgress -> stringResource(R.string.ping_in_progress) to colors.outline
        is PingState.Success -> stringResource(R.string.ping_result, ping.latencyMs) to Color(0xFF4CAF50)
        is PingState.Failed -> stringResource(R.string.ping_failed) to colors.error
    }
    val tick = org.kde.kdeconnect.ui.compose.components.rememberCopyTick()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .heightIn(min = 68.dp)
            .padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            Box(
                Modifier.size(40.dp).background(colors.secondaryContainer, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(R.drawable.ic_weld_lan_24dp), contentDescription = null, tint = colors.onSecondaryContainer, modifier = Modifier.size(20.dp))
            }
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = 2.dp, y = 2.dp)
                    .size(13.dp)
                    .background(colors.surfaceContainerHigh, CircleShape)
                    .padding(2.dp)
                    .background(dotColor, CircleShape),
            )
        }
        Column(Modifier.weight(1f).padding(start = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (nickname != null) {
                Text(nickname, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                AddressChip(address, Modifier.weight(1f, fill = false))
                Text(
                    statusText,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
        IconButton(onClick = {
            copyAddress(context, address)
            tick.copy()
        }) {
            org.kde.kdeconnect.ui.compose.components.WeldCopyMark(
                copied = tick.copied,
                size = 20.dp,
                tint = colors.onSurfaceVariant,
                copyDescription = stringResource(R.string.weld_add_by_ip_copy),
                copiedDescription = null,
            )
        }
        IconButton(onClick = onDelete) {
            Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.weld_add_by_ip_remove), tint = colors.onSurfaceVariant)
        }
    }
}

/** An address as code is shown in Weld: fixed-width, on a soft rounded background. */
@Composable
private fun AddressChip(address: String, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Text(
        address,
        style = MaterialTheme.typography.bodyMedium,
        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
        fontSize = MaterialTheme.typography.bodyMedium.fontSize * 0.88f,
        color = colors.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .background(colors.secondaryContainer.copy(alpha = 0.7f), RoundedCornerShape(4.dp))
            .padding(horizontal = 5.dp, vertical = 1.dp),
    )
}

private fun copyAddress(context: android.content.Context, address: String) {
    val clipboard = context.getSystemService(android.content.ClipboardManager::class.java) ?: return
    clipboard.setPrimaryClip(android.content.ClipData.newPlainText(null, address))
    // Android 13 and later say it themselves.
    if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU) {
        android.widget.Toast.makeText(context, R.string.weld_history_copied, android.widget.Toast.LENGTH_SHORT).show()
    }
}

/**
 * Nothing added yet: where the list will be, a glimpse of it - a few example rows, blurred and
 * fading out, their dots pulsing one after another as pings do - under a pill saying it's empty
 * (a tap on it adds one). As the locked features of a device not paired yet.
 */
@Composable
private fun EmptyHosts(onAdd: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val context = androidx.compose.ui.platform.LocalContext.current
    val animate = org.kde.kdeconnect.ui.WeldSettings.isAnimationsEnabled(context)
    val scale = org.kde.kdeconnect.ui.WeldSettings.animationScale(context)
    val pulse = if (animate) {
        val transition = androidx.compose.animation.core.rememberInfiniteTransition(label = "hostPings")
        transition.animateFloat(
            0f, 1f,
            androidx.compose.animation.core.infiniteRepeatable(
                androidx.compose.animation.core.tween((2400 * scale).toInt(), easing = androidx.compose.animation.core.LinearEasing),
            ),
            label = "hostPing",
        )
    } else {
        null
    }
    val examples = listOf("192.168.1.20", "laptop.local", "10.0.0.5")
    val label = stringResource(R.string.weld_add_by_ip_empty)
    Box(
        Modifier
            .fillMaxWidth()
            .emptyDescription(label),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .fadeDown(),
        ) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                tonalElevation = 3.dp,
                modifier = Modifier.fillMaxWidth().weldShadow(MaterialTheme.shapes.medium, 2.dp),
            ) {
                Column(
                    Modifier
                        .then(if (android.os.Build.VERSION.SDK_INT >= 31) Modifier.blur(2.5.dp, androidx.compose.ui.draw.BlurredEdgeTreatment.Unbounded) else Modifier)
                        .alpha(0.7f),
                ) {
                    examples.forEachIndexed { index, host ->
                        if (index > 0) {
                            HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f), modifier = Modifier.padding(horizontal = 16.dp))
                        }
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 68.dp).padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            // As a real row: the network mark, its ping dot on the corner -
                            // each dot lighting up in turn, then dimming back.
                            Box {
                                Box(
                                    Modifier.size(40.dp).background(colors.secondaryContainer, CircleShape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(painterResource(R.drawable.ic_weld_lan_24dp), contentDescription = null, tint = colors.onSecondaryContainer, modifier = Modifier.size(20.dp))
                                }
                                Box(
                                    Modifier
                                        .align(Alignment.BottomEnd)
                                        .offset(x = 2.dp, y = 2.dp)
                                        .size(13.dp)
                                        .background(colors.surfaceContainerHigh, CircleShape)
                                        .padding(2.dp)
                                        .graphicsLayer {
                                            val p = pulse?.value ?: return@graphicsLayer
                                            val phase = ((p - index / examples.size.toFloat()) % 1f + 1f) % 1f
                                            val glow = if (phase < 0.3f) kotlin.math.sin(phase / 0.3f * Math.PI).toFloat() else 0f
                                            alpha = 0.35f + 0.65f * glow
                                            scaleX = 1f + 0.35f * glow
                                            scaleY = scaleX
                                        }
                                        .background(Color(0xFF4CAF50), CircleShape),
                                )
                            }
                            Column(Modifier.weight(1f).padding(start = 16.dp)) {
                                Text(host, style = MaterialTheme.typography.bodyLarge, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, color = colors.onSurfaceVariant)
                                Box(Modifier.padding(top = 6.dp).size(width = 72.dp, height = 8.dp).background(colors.onSurfaceVariant.copy(alpha = 0.18f), CircleShape))
                            }
                        }
                    }
                }
            }
        }
        val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
        Surface(
            shape = CircleShape,
            color = colors.secondaryContainer,
            contentColor = colors.onSecondaryContainer,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 40.dp)
                .weldShadow(CircleShape, 4.dp)
                .clip(CircleShape)
                .clickable(interactionSource = interaction, indication = androidx.compose.material3.ripple(), onClick = onAdd),
        ) {
            Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp))
        }
    }
}

/** Fades what's under it out towards its bottom (the card and its shadow together). */
private fun Modifier.fadeDown(): Modifier = this
    .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        drawRect(
            androidx.compose.ui.graphics.Brush.verticalGradient(
                0f to Color.Black,
                0.35f to Color.Black.copy(alpha = 0.85f),
                1f to Color.Transparent,
            ),
            blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
        )
    }

private fun Modifier.emptyDescription(label: String): Modifier =
    this.clearAndSetSemantics { contentDescription = label }

/**
 * Same behaviour as upstream's add/edit dialog (it's private there), titled for what it does -
 * with a nickname besides, optional, Weld's own (see [WeldHostNames]).
 */
@Composable
private fun HostDialog(dialogState: DialogState, onConfirm: (String) -> SaveResult, onDismiss: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val initialText = (dialogState as? DialogState.Editing)?.initialText ?: ""
    var text by rememberSaveable(dialogState) { mutableStateOf(initialText) }
    var name by rememberSaveable(dialogState) { mutableStateOf(if (initialText.isEmpty()) "" else WeldHostNames.get(context, initialText).orEmpty()) }
    var errorMessage by remember(dialogState) { mutableStateOf<String?>(null) }
    val invalidLabel = stringResource(R.string.device_host_invalid)
    val duplicateLabel = stringResource(R.string.device_host_duplicate)
    val confirm = {
        when (onConfirm(text)) {
            SaveResult.Success -> {
                // Under the address as it's saved (tidied up by upstream's check).
                val saved = org.kde.kdeconnect.DeviceHost.toDeviceHostOrNull(text.trim())?.toString()
                if (saved != null) WeldHostNames.set(context, saved, name, old = initialText.ifEmpty { null })
            }
            SaveResult.InvalidHost -> errorMessage = invalidLabel
            SaveResult.Duplicate -> errorMessage = duplicateLabel
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(if (dialogState is DialogState.Editing) R.string.weld_add_by_ip_edit_title else R.string.add_device_dialog_title))
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = {
                        text = it
                        errorMessage = null
                    },
                    label = { Text(stringResource(R.string.add_device_hint)) },
                    isError = errorMessage != null,
                    supportingText = errorMessage?.let { msg -> { Text(msg, color = MaterialTheme.colorScheme.error) } },
                    singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.weld_add_by_ip_nickname)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { confirm() }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { TextButton(onClick = confirm) { Text(stringResource(R.string.ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
