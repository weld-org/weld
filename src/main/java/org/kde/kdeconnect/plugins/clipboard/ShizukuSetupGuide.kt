/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */
package org.kde.kdeconnect.plugins.clipboard

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import kotlinx.coroutines.delay
import org.kde.kdeconnect_tp.R

/** What the guide shows, read fresh each second while it's on screen. */
private data class SetupSnapshot(
    val installed: Boolean,
    val setup: ClipboardListener.ShizukuSetup,
    val status: Pair<Int, Int>,
    val syncOn: Boolean,
) {
    val complete get() = installed && setup.running && setup.permitted && !setup.rootMode
}

private fun snapshot(context: Context): SetupSnapshot = SetupSnapshot(
    installed = ShizukuSettingsFragment.isShizukuAppInstalled(context),
    setup = ClipboardListener.instance(context).shizukuSetup(),
    status = ShizukuSettingsFragment.statusTextAndColor(context),
    syncOn = ClipboardListener.isShizukuSyncPreferenceEnabled(context),
)

/** Whether everything Shizuku needs is in place (installed, running as shell, Weld allowed). */
fun isShizukuSetupComplete(context: Context): Boolean = snapshot(context).complete

/**
 * The three steps auto sync needs - install Shizuku, start it, allow Weld - each with a live check
 * mark and one button, then auto sync's own status. Weld can't install or start Shizuku itself
 * (Android asks the user to confirm installs; starting it is Shizuku's own Wireless-debugging
 * pairing), so each step takes the user to the right place and ticks itself once they're back.
 * Shown from the Devices page's Auto Clipboard Sync tile when sync can't work yet, and on the
 * Shizuku settings page.
 */
@Composable
fun ShizukuSetupGuide(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var state by remember { mutableStateOf(snapshot(context)) }
    LaunchedEffect(Unit) {
        while (true) {
            state = snapshot(context)
            delay(1000)
        }
    }
    val setup = state.setup
    val currentStep = when {
        !state.installed -> 1
        !setup.running || setup.rootMode -> 2
        !setup.permitted -> 3
        else -> 4
    }
    Column(modifier) {
        Step(
            number = 1,
            current = currentStep,
            title = stringResource(R.string.weld_shizuku_step_install),
            detail = stringResource(if (currentStep > 1) R.string.weld_shizuku_step_install_done else R.string.weld_shizuku_step_install_todo),
            action = stringResource(R.string.weld_shizuku_step_install_action),
            onAction = { open(context, Intent(Intent.ACTION_VIEW, ShizukuSettingsFragment.SHIZUKU_DOWNLOAD_URL.toUri())) },
        )
        Step(
            number = 2,
            current = currentStep,
            title = stringResource(R.string.weld_shizuku_step_start),
            detail = stringResource(
                when {
                    currentStep > 2 -> R.string.weld_shizuku_step_start_done
                    setup.rootMode -> R.string.weld_shizuku_step_start_root
                    else -> R.string.weld_shizuku_step_start_todo
                },
            ),
            action = stringResource(R.string.weld_shizuku_open),
            onAction = { openShizuku(context) },
        )
        Step(
            number = 3,
            current = currentStep,
            title = stringResource(R.string.weld_shizuku_step_allow),
            detail = stringResource(
                when {
                    currentStep > 3 -> R.string.weld_shizuku_step_allow_done
                    setup.deniedForGood -> R.string.weld_shizuku_step_allow_denied
                    else -> R.string.weld_shizuku_step_allow_todo
                },
            ),
            action = stringResource(if (setup.deniedForGood) R.string.weld_shizuku_open else R.string.weld_shizuku_step_allow_action),
            onAction = {
                if (setup.deniedForGood) {
                    openShizuku(context)
                } else {
                    ClipboardListener.instance(context).requestShizukuPermissionFromSetup()
                }
            },
        )
        // Auto sync's own status - the same line the tile shows - once the steps are done (before
        // that, the steps themselves say what's missing).
        if (!state.complete) return@Column
        HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
            modifier = Modifier.padding(vertical = 8.dp),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(start = 4.dp, top = 4.dp, bottom = 4.dp),
        ) {
            Box(Modifier.size(10.dp).background(Color(state.status.second), CircleShape))
            Text(
                stringResource(R.string.weld_shizuku_status_line, stringResource(state.status.first)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f).padding(start = 12.dp),
            )
            if (state.syncOn && state.complete && state.status.first == R.string.clipboard_shizuku_status_connecting) {
                TextButton(onClick = { ClipboardListener.instance(context).recheckShizukuConnection() }) {
                    Text(stringResource(R.string.clipboard_preference_title_shizuku_recheck))
                }
            }
        }
    }
}

@Composable
private fun Step(
    number: Int,
    current: Int,
    title: String,
    detail: String,
    action: String,
    onAction: () -> Unit,
) {
    val done = number < current
    val active = number == current
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Surface(
            shape = CircleShape,
            color = if (done) colors.primary else Color.Transparent,
            contentColor = if (done) colors.onPrimary else if (active) colors.primary else colors.outline,
            border = if (done) null else BorderStroke(1.5.dp, if (active) colors.primary else colors.outlineVariant),
            modifier = Modifier.size(28.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (done) {
                    Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                } else {
                    Text(number.toString(), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        Column(Modifier.weight(1f).padding(start = 14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                color = if (active || done) colors.onSurface else colors.onSurfaceVariant,
            )
            Text(detail, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            if (active) {
                FilledTonalButton(
                    onClick = onAction,
                    shape = RoundedCornerShape(28.dp),
                    modifier = Modifier.padding(top = 8.dp),
                ) { Text(action) }
            }
        }
    }
}

private fun openShizuku(context: Context) {
    val launch = context.packageManager.getLaunchIntentForPackage(ShizukuSettingsFragment.SHIZUKU_PACKAGE)
    open(context, launch ?: Intent(Intent.ACTION_VIEW, ShizukuSettingsFragment.SHIZUKU_DOWNLOAD_URL.toUri()))
}

private fun open(context: Context, intent: Intent) {
    try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Throwable) {
        Toast.makeText(context, R.string.clipboard_shizuku_open_failed_toast, Toast.LENGTH_SHORT).show()
    }
}
