/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */

package org.kde.kdeconnect.ui.compose.screen.clipboard

import androidx.compose.foundation.background
import org.kde.kdeconnect.ui.compose.components.weldShadow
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
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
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
    val snackbarHostState = remember { SnackbarHostState() }
    val undoLabel = stringResource(R.string.undo)
    val deletedLabel = stringResource(R.string.custom_device_deleted)
    val bottomInset = safeDrawingBottomPadding().calculateBottomPadding()

    LaunchedEffect(viewModel) {
        viewModel.uiEvents.collect { event ->
            when (event) {
                is UiEvent.ShowUndoSnackbar -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    val result = snackbarHostState.showSnackbar(deletedLabel, undoLabel, duration = SnackbarDuration.Long)
                    if (result == SnackbarResult.ActionPerformed) viewModel.restoreDevice(event.deletedHost)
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
                    stringResource(R.string.custom_device_list_help),
                    style = MaterialTheme.typography.bodyMedium,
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
            if (uiState.devices.isNotEmpty()) {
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
        SnackbarHost(snackbarHostState, Modifier.align(Alignment.BottomCenter).padding(bottom = bottomInset))
    }

    if (uiState.dialogState != DialogState.Hidden) {
        HostDialog(
            dialogState = uiState.dialogState,
            onConfirm = viewModel::onDialogConfirmed,
            onDismiss = viewModel::onDialogDismissed,
        )
    }
}

@Composable
private fun HostRow(model: DeviceHostUiModel, onClick: () -> Unit, onDelete: () -> Unit) {
    val (statusText, dotColor) = when (val ping = model.pingState) {
        is PingState.InProgress -> stringResource(R.string.ping_in_progress) to MaterialTheme.colorScheme.outline
        is PingState.Success -> stringResource(R.string.ping_result, ping.latencyMs) to Color(0xFF4CAF50)
        is PingState.Failed -> stringResource(R.string.ping_failed) to MaterialTheme.colorScheme.error
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .heightIn(min = 64.dp)
            .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(10.dp).background(dotColor, CircleShape))
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(model.host.toString(), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                statusText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onDelete) {
            Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.weld_add_by_ip_remove), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Same behaviour as upstream's add/edit dialog (it's private there), titled for what it does. */
@Composable
private fun HostDialog(dialogState: DialogState, onConfirm: (String) -> SaveResult, onDismiss: () -> Unit) {
    val initialText = (dialogState as? DialogState.Editing)?.initialText ?: ""
    var text by rememberSaveable(dialogState) { mutableStateOf(initialText) }
    var errorMessage by remember(dialogState) { mutableStateOf<String?>(null) }
    val invalidLabel = stringResource(R.string.device_host_invalid)
    val duplicateLabel = stringResource(R.string.device_host_duplicate)
    val confirm = {
        when (onConfirm(text)) {
            SaveResult.Success -> Unit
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
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { confirm() }),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { TextButton(onClick = confirm) { Text(stringResource(R.string.ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
