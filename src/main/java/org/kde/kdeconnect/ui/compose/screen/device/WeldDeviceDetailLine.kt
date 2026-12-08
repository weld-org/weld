/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */

package org.kde.kdeconnect.ui.compose.screen.device

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.getSystemService
import org.kde.kdeconnect_tp.R

/**
 * The line under a device's state on its page: its address - tap to copy (a small copy mark says
 * so) - then [extra] (eg. battery). [lastSeen]: the address is where it was last connected, not
 * where it is now. [onCopied] confirms the copy where Android doesn't itself (before 13).
 */
@Composable
internal fun DeviceDetailLine(address: String?, lastSeen: Boolean, extra: String?, onCopied: () -> Unit, modifier: Modifier = Modifier) {
    if (address == null && extra == null) return
    val context = LocalContext.current
    val style = MaterialTheme.typography.bodyMedium
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (address != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(MaterialTheme.shapes.extraSmall)
                    .clickable {
                        context.getSystemService<ClipboardManager>()?.setPrimaryClip(ClipData.newPlainText(address, address))
                        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) onCopied()
                    },
            ) {
                Text(
                    if (lastSeen) stringResource(R.string.weld_device_last_seen, address) else address,
                    style = style,
                    color = color,
                    maxLines = 1,
                )
                Icon(
                    painterResource(R.drawable.ic_weld_copy_24dp),
                    contentDescription = stringResource(R.string.weld_device_copy_address),
                    tint = color.copy(alpha = 0.7f),
                    modifier = Modifier.padding(start = 4.dp, end = 2.dp).size(13.dp),
                )
            }
        }
        if (extra != null) {
            Text(
                if (address != null) "  •  $extra" else extra,
                style = style,
                color = color,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
