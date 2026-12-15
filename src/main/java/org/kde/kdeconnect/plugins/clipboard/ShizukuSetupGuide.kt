/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */
package org.kde.kdeconnect.plugins.clipboard

import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.core.app.NotificationManagerCompat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.IconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
    /** Weld's built-in method (Wireless debugging) rather than Shizuku. */
    val builtIn: Boolean,
    val paired: Boolean,
    val pairing: Boolean,
    val notifications: Boolean,
    val installed: Boolean,
    val setup: ClipboardListener.ShizukuSetup,
    val status: Pair<Int, Int>,
    val syncOn: Boolean,
) {
    val complete get() = if (builtIn) {
        paired
    } else {
        installed && setup.running && setup.permitted && !setup.rootMode
    }
}

private fun snapshot(context: Context): SetupSnapshot {
    val listener = ClipboardListener.instance(context)
    return SetupSnapshot(
        builtIn = listener.usesBuiltIn(),
        paired = WeldPairing.isPaired(context),
        pairing = WeldPairing.isRunning,
        notifications = NotificationManagerCompat.from(context).areNotificationsEnabled(),
        installed = ShizukuSettingsFragment.isShizukuAppInstalled(context),
        setup = listener.shizukuSetup(),
        status = ShizukuSettingsFragment.statusTextAndColor(context),
        syncOn = ClipboardListener.isShizukuSyncPreferenceEnabled(context),
    )
}

/** Whether everything auto sync needs is in place, for whichever method is in use. */
fun isShizukuSetupComplete(context: Context): Boolean = snapshot(context).complete

/**
 * Auto sync's page, in three parts: its status (the same line the tile shows); which method it
 * uses - Weld's built-in one (Wireless debugging, set up once) or the Shizuku app - as two cards,
 * the one in use highlighted, a tap on the other switching; and the setup steps for that method,
 * each with a live check mark and one button, ticking themselves once the user is back.
 * Shown on the auto sync settings page, and from the Devices page's Auto Clipboard Sync tile when
 * sync can't work yet.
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
    val useShizuku: (Boolean) -> Unit = { shizuku ->
        if (shizuku == state.builtIn) {
            ClipboardListener.instance(context).setUseShizuku(shizuku)
            state = snapshot(context)
        }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        StatusCard(state)

        SectionLabel(stringResource(R.string.weld_autosync_method_heading))
        // Both ways in one card, as two rows - the one in use marked by its radio and a tint.
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth(),
        ) { Column {
        MethodCard(
            selected = state.builtIn,
            enabled = isWeldAdbSupported(),
            title = stringResource(R.string.weld_method_builtin_title),
            badge = stringResource(R.string.weld_method_builtin_badge),
            text = stringResource(if (isWeldAdbSupported()) R.string.weld_method_builtin_text else R.string.weld_method_builtin_unsupported),
            info = stringResource(R.string.weld_method_builtin_info),
            onSelect = { useShizuku(false) },
        )
        androidx.compose.material3.HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        MethodCard(
            selected = !state.builtIn,
            enabled = true,
            title = stringResource(R.string.weld_method_shizuku_title),
            badge = null,
            text = stringResource(R.string.weld_method_shizuku_text),
            info = stringResource(R.string.weld_method_shizuku_info),
            onSelect = { useShizuku(true) },
        )
        } }

        SectionLabel(stringResource(R.string.weld_autosync_setup_heading))
        InfoBox {
            if (state.builtIn) BuiltInSteps(state) else ShizukuSteps(state)
        }

        SectionLabel(stringResource(R.string.weld_autosync_advanced_heading))
        InfoBox { DirectReadRow() }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 4.dp, top = 6.dp),
    )
}

@Composable
private fun InfoBox(content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) { content() }
    }
}

/** Whether auto sync works right now, and the one button that helps when it's stuck. */
@Composable
private fun StatusCard(state: SetupSnapshot) {
    val context = LocalContext.current
    InfoBox {
        // Fixed height: just tall enough for the button, so the card doesn't jump when it comes
        // and goes - and no taller. "Auto sync" and how it is on one line, as on the Devices page.
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp)) {
            Box(Modifier.size(10.dp).background(Color(state.status.second), CircleShape))
            val label = stringResource(R.string.weld_autosync_status_label)
            val status = stringResource(state.status.first)
            val muted = MaterialTheme.colorScheme.onSurfaceVariant
            Text(
                androidx.compose.ui.text.buildAnnotatedString {
                    pushStyle(androidx.compose.ui.text.SpanStyle(color = muted)); append(label); pop()
                    append("  ")
                    append(status)
                },
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f).padding(start = 12.dp, top = 4.dp, bottom = 4.dp),
            )
            val retry = state.status.first == R.string.clipboard_shizuku_status_connecting ||
                state.status.first == R.string.clipboard_shizuku_status_start_failed ||
                state.status.first == R.string.clipboard_shizuku_status_needs_wifi
            if (state.syncOn && state.complete && retry) {
                TextButton(onClick = { ClipboardListener.instance(context).recheckShizukuConnection() }) {
                    Text(stringResource(R.string.clipboard_preference_title_shizuku_recheck))
                }
            }
        }
    }
}

/** One way of running auto sync, as a row of the methods card: tinted when it's the one in use. */
@Composable
private fun MethodCard(
    selected: Boolean,
    enabled: Boolean,
    title: String,
    badge: String?,
    text: String,
    info: String,
    onSelect: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onSelect,
        enabled = enabled,
        color = if (selected) colors.secondaryContainer else Color.Transparent,
        contentColor = if (selected) colors.onSecondaryContainer else colors.onSurface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.heightIn(min = 64.dp).padding(start = 4.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        ) {
            RadioButton(selected = selected, onClick = onSelect, enabled = enabled)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, style = MaterialTheme.typography.titleSmall)
                    if (badge != null) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = colors.primary,
                            contentColor = colors.onPrimary,
                            modifier = Modifier.padding(start = 8.dp),
                        ) {
                            Text(badge, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp))
                        }
                    }
                }
                Text(
                    text,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (selected) colors.onSecondaryContainer.copy(alpha = 0.85f) else colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
            }
            InfoButton(title, info)
        }
    }
}

/**
 * Weld's own method: pairing with Wireless debugging, once. One step, not two: Developer options
 * have to be on for it, but Android 17 tells apps they're off whatever they are, so that can't
 * get a check mark of its own - it's a second button instead.
 */
@Composable
private fun BuiltInSteps(state: SetupSnapshot) {
    val context = LocalContext.current
    val currentStep = if (state.paired) 2 else 1
    Step(
        number = 1,
        current = currentStep,
        title = stringResource(R.string.weld_builtin_step_pair),
        detail = stringResource(
            when {
                currentStep > 1 -> R.string.weld_builtin_step_pair_done
                !state.notifications -> R.string.weld_builtin_step_pair_notifications
                state.pairing -> R.string.weld_builtin_step_pair_waiting
                else -> R.string.weld_builtin_step_pair_todo
            },
        ),
        action = stringResource(if (state.notifications) R.string.weld_builtin_step_pair_action else R.string.weld_builtin_step_pair_notifications_action),
        onAction = {
            if (!state.notifications) {
                open(context, Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                WeldPairing.start(context)
            }
        },
        info = stringResource(R.string.weld_builtin_step_pair_info),
        secondaryAction = stringResource(R.string.weld_builtin_step_developer_action),
        onSecondaryAction = { open(context, Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)) },
    )
}

/** The Shizuku method: install it, start it, allow Weld. */
@Composable
private fun ShizukuSteps(state: SetupSnapshot) {
    val context = LocalContext.current
    val setup = state.setup
    val currentStep = when {
        !state.installed -> 1
        !setup.running || setup.rootMode -> 2
        !setup.permitted -> 3
        else -> 4
    }
    run {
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
            info = stringResource(R.string.weld_shizuku_step_start_info),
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
    info: String? = null,
    secondaryAction: String? = null,
    onSecondaryAction: () -> Unit = {},
) {
    val done = number < current
    val active = number == current
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = if (active) Alignment.Top else Alignment.CenterVertically) {
        Surface(
            shape = CircleShape,
            color = if (done) colors.primary else Color.Transparent,
            contentColor = if (done) colors.onPrimary else if (active) colors.primary else colors.outline,
            border = if (done) null else BorderStroke(1.5.dp, if (active) colors.primary else colors.outlineVariant),
            modifier = Modifier.size(24.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (done) {
                    Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(14.dp))
                } else {
                    Text(number.toString(), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                color = if (active || done) colors.onSurface else colors.onSurfaceVariant,
            )
            Text(detail, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            if (active) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                    FilledTonalButton(onClick = onAction, shape = RoundedCornerShape(28.dp)) { Text(action) }
                    if (secondaryAction != null) {
                        TextButton(onClick = onSecondaryAction, modifier = Modifier.padding(start = 4.dp)) { Text(secondaryAction) }
                    }
                }
            }
        }
        if (info != null && !done) InfoButton(title, info)
    }
}

/** Reading copies straight from the watcher instead of the invisible-window fallback. */
@Composable
private fun DirectReadRow() {
    val context = LocalContext.current
    var on by remember { mutableStateOf(ClipboardListener.isShizukuDirectReadPreferenceEnabled(context)) }
    val toggle: (Boolean) -> Unit = { value ->
        on = value
        androidx.preference.PreferenceManager.getDefaultSharedPreferences(context).edit()
            .putBoolean(context.getString(R.string.clipboard_preference_key_shizuku_direct_read), value).apply()
        // The watcher is told at its start whether to read: reconnect it so this applies now.
        ClipboardListener.instance(context).restartShizukuMonitor()
    }
    val title = stringResource(R.string.clipboard_preference_title_shizuku_direct_read)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable { toggle(!on) }.padding(vertical = 4.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(
                stringResource(R.string.clipboard_preference_summary_shizuku_direct_read),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        InfoButton(title, stringResource(R.string.clipboard_preference_full_description_shizuku_direct_read))
        Switch(checked = on, onCheckedChange = toggle)
    }
}

/** A small (i) opening the longer explanation in a dialog, like the Clipboard settings rows' (i). */
@Composable
private fun InfoButton(title: String, text: String) {
    var shown by remember { mutableStateOf(false) }
    IconButton(onClick = { shown = true }) {
        Icon(
            Icons.Outlined.Info,
            contentDescription = stringResource(R.string.weld_info_more),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
    if (shown) {
        org.kde.kdeconnect.ui.compose.components.WeldInfoDialog(title, text, onDismiss = { shown = false })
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
