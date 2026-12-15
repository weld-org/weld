/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */
package org.kde.kdeconnect.plugins.clipboard

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.preference.PreferenceFragmentCompat
import org.kde.kdeconnect_tp.R

/**
 * Sub-page for everything Shizuku-related, opened from the "Sync automatically via Shizuku" row on
 * the Clipboard settings screen (which itself only keeps the switch and a status dot): what it's
 * for, then the setup guide (installing Shizuku, starting it, allowing Weld) with live status.
 *
 * Global, not per-device - so a plain PreferenceFragmentCompat, not a PluginSettingsFragment.
 */
class ShizukuSettingsFragment : PreferenceFragmentCompat(), org.kde.kdeconnect.ui.WeldBottomNav.BackHandler {

    /** Opened from Settings as a page of the bottom bar's (not inside a device's page, whose own
     * back stack takes it back): back and the toolbar arrow return to Settings. */
    private val isBarPage: Boolean
        get() = isAdded && parentFragmentManager === activity?.supportFragmentManager &&
            org.kde.kdeconnect.ui.WeldBottomNav.of(activity)?.isActive == true

    override val hasWeldBack: Boolean get() = isBarPage

    override fun handleWeldBack(): Boolean =
        isBarPage && org.kde.kdeconnect.ui.WeldBottomNav.of(activity)?.backToSettings() == true

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        val context = preferenceManager.context
        val screen = preferenceManager.createPreferenceScreen(context)

        // One page of its own cards: a short intro, then status, method and setup.
        screen.addPreference(WeldComposePreference(context) {
            androidx.compose.foundation.layout.Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                androidx.compose.material3.Text(
                    androidx.compose.ui.res.stringResource(R.string.weld_autosync_intro),
                    style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                    color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 12.dp),
                )
                ShizukuSetupGuide()
            }
        })

        preferenceScreen = screen
    }

    // The device page titles its toolbar directly (it doesn't follow the activity's title), so
    // this page does the same, and puts back what was there when it goes.
    private var titleBefore: CharSequence? = null

    override fun onResume() {
        super.onResume()
        requireActivity().setTitle(R.string.shizuku_settings_title)
        (activity as? androidx.appcompat.app.AppCompatActivity)?.supportActionBar?.let { bar ->
            titleBefore = bar.title
            bar.setTitle(R.string.shizuku_settings_title)
        }
    }

    override fun onPause() {
        super.onPause()
        titleBefore?.let { (activity as? androidx.appcompat.app.AppCompatActivity)?.supportActionBar?.title = it }
        titleBefore = null
    }

    companion object {
        const val STATUS_POLL_INTERVAL_MS = 1000L
        const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
        // Shizuku's own docs site, which links out to Play Store/F-Droid/GitHub Releases -
        // not tied to one store, matching how this fork itself gets distributed.
        const val SHIZUKU_DOWNLOAD_URL = "https://shizuku.rikka.app/download/"
        private val COLOR_GREEN = Color.parseColor("#4CAF50")
        private val COLOR_AMBER = Color.parseColor("#FFA000")
        private val COLOR_RED = Color.parseColor("#F44336")
        private val COLOR_GRAY = Color.parseColor("#9E9E9E")

        fun isShizukuAppInstalled(ctx: Context): Boolean = try {
            ctx.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }

        /** Status text + dot color, shared by the setup guide, the Devices page tile, and
         * the status dot on the Clipboard settings screen - so they can never disagree. */
        fun statusTextAndColor(ctx: Context): Pair<Int, Int> {
            val status = ClipboardListener.instance(ctx).shizukuMonitorStatus()
            return when {
                status == ClipboardListener.ShizukuMonitorStatus.DISABLED ->
                    R.string.clipboard_shizuku_status_disabled to COLOR_GRAY
                status == ClipboardListener.ShizukuMonitorStatus.NOT_SET_UP ->
                    R.string.clipboard_shizuku_status_not_set_up to COLOR_RED
                status == ClipboardListener.ShizukuMonitorStatus.NEEDS_WIFI ->
                    R.string.clipboard_shizuku_status_needs_wifi to COLOR_AMBER
                status == ClipboardListener.ShizukuMonitorStatus.START_FAILED ->
                    R.string.clipboard_shizuku_status_start_failed to COLOR_RED
                status == ClipboardListener.ShizukuMonitorStatus.SHIZUKU_NOT_RUNNING && !isShizukuAppInstalled(ctx) ->
                    R.string.clipboard_shizuku_status_not_installed to COLOR_RED
                status == ClipboardListener.ShizukuMonitorStatus.SHIZUKU_NOT_RUNNING ->
                    R.string.clipboard_shizuku_status_not_running to COLOR_RED
                status == ClipboardListener.ShizukuMonitorStatus.AWAITING_PERMISSION ->
                    R.string.clipboard_shizuku_status_awaiting_permission to COLOR_AMBER
                status == ClipboardListener.ShizukuMonitorStatus.CONNECTING ->
                    R.string.clipboard_shizuku_status_connecting to COLOR_AMBER
                status == ClipboardListener.ShizukuMonitorStatus.NO_DEVICE_ENABLED ->
                    R.string.clipboard_shizuku_status_no_device_enabled to COLOR_AMBER
                status == ClipboardListener.ShizukuMonitorStatus.BLOCKED ->
                    R.string.clipboard_shizuku_status_blocked to COLOR_RED
                (status == ClipboardListener.ShizukuMonitorStatus.CONNECTED || status == ClipboardListener.ShizukuMonitorStatus.CONNECTED_FALLBACK) &&
                    !Settings.canDrawOverlays(ctx) ->
                    R.string.clipboard_shizuku_status_needs_overlay to COLOR_AMBER
                status == ClipboardListener.ShizukuMonitorStatus.CONNECTED_FALLBACK ->
                    R.string.clipboard_shizuku_status_fallback to COLOR_AMBER
                else ->
                    R.string.clipboard_shizuku_status_working to COLOR_GREEN
            }
        }
    }
}
