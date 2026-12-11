/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */

package org.kde.kdeconnect.ui.compose.screen.device

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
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
    // After a copy the copy mark turns into a tick for a moment; tapping again starts it over.
    var copies by remember { mutableIntStateOf(0) }
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copies) {
        if (copies == 0) return@LaunchedEffect
        copied = true
        delay(COPIED_MARK_MS)
        copied = false
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (address != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(MaterialTheme.shapes.extraSmall)
                    .clickable {
                        context.getSystemService<ClipboardManager>()?.setPrimaryClip(ClipData.newPlainText(address, address))
                        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) onCopied()
                        copies++
                    },
            ) {
                Text(
                    if (lastSeen) stringResource(R.string.weld_device_last_seen, address) else address,
                    style = style,
                    color = color,
                    maxLines = 1,
                )
                AnimatedContent(
                    copied,
                    transitionSpec = {
                        (fadeIn(tween(160)) + scaleIn(spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMedium), initialScale = 0.4f)) togetherWith
                            (fadeOut(tween(120)) + scaleOut(tween(120), targetScale = 0.6f))
                    },
                    contentAlignment = Alignment.Center,
                    label = "copyMark",
                    modifier = Modifier.padding(start = 4.dp, end = 2.dp).size(15.dp),
                ) { done ->
                    if (done) {
                        Icon(
                            Icons.Filled.Check,
                            contentDescription = stringResource(R.string.weld_device_address_copied),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp),
                        )
                    } else {
                        Icon(
                            painterResource(R.drawable.ic_weld_copy_24dp),
                            contentDescription = stringResource(R.string.weld_device_copy_address),
                            tint = color.copy(alpha = 0.7f),
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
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

/** How long the tick stays after copying the address. */
private const val COPIED_MARK_MS = 1800L
