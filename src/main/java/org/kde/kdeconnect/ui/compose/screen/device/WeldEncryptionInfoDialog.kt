/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */

package org.kde.kdeconnect.ui.compose.screen.device

import androidx.compose.foundation.verticalScroll
import org.kde.kdeconnect.ui.compose.components.scrollEdgeFade

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.getSystemService
import org.kde.kdeconnect_tp.R

/**
 * Weld's encryption info (upstream shows the same facts as one paragraph): each certificate's
 * SHA-256 fingerprint in its own monospace block, grouped eight bytes a line so two screens are
 * easy to compare, selectable and with a copy button; then the protocol version.
 * [ownHash]/[remoteHash] are as SslHelper.getCertificateHash returns them ("ab:cd:…:").
 */
@Composable
fun WeldEncryptionInfoDialog(
    deviceName: String,
    ownHash: String,
    remoteHash: String,
    protocolVersion: Int,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.encryption_info_title)) },
        text = {
            // Sideways it doesn't fit: scrolls, its edges fading where there's more.
            val scroll = androidx.compose.foundation.rememberScrollState()
            Column(
                Modifier.scrollEdgeFade(scroll).verticalScroll(scroll),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Fingerprint(stringResource(R.string.weld_encryption_this_device), ownHash)
                Fingerprint(deviceName, remoteHash)
                Text(
                    "${stringResource(R.string.protocol_version)} $protocolVersion",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.ok)) } },
    )
}

@Composable
private fun Fingerprint(label: String, rawHash: String) {
    val context = LocalContext.current
    val bytes = rawHash.trim(':', ' ').uppercase().split(':')
    val singleLine = bytes.joinToString(":")
    val copiedLabel = stringResource(R.string.weld_encryption_copied)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            stringResource(R.string.weld_encryption_fingerprint_of, label),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                SelectionContainer(Modifier.weight(1f).padding(start = 12.dp, top = 10.dp, bottom = 10.dp)) {
                    Text(
                        bytes.chunked(8).joinToString("\n") { it.joinToString(":") },
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 18.sp),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                IconButton(onClick = {
                    context.getSystemService<ClipboardManager>()?.setPrimaryClip(ClipData.newPlainText(label, singleLine))
                    // Android 13+ confirms copies itself.
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                        Toast.makeText(context, copiedLabel, Toast.LENGTH_SHORT).show()
                    }
                }) {
                    Icon(
                        painterResource(R.drawable.ic_weld_copy_24dp),
                        contentDescription = stringResource(R.string.weld_encryption_copy),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}
