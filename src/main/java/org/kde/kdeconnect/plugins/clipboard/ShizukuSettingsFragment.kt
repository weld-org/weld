/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */
package org.kde.kdeconnect.plugins.clipboard

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.Toast
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.snackbar.Snackbar
import org.kde.kdeconnect_tp.R

/**
 * Sub-page for everything Shizuku-related, opened from the "Sync automatically via Shizuku" row on
 * the Clipboard settings screen (which itself only keeps the switch and a status dot). The place
 * for future Shizuku setup help (installing it, starting it, granting permission) too.
 *
 * Global, not per-device - so a plain PreferenceFragmentCompat, not a PluginSettingsFragment.
 */
class ShizukuSettingsFragment : PreferenceFragmentCompat() {
    private val statusHandler = Handler(Looper.getMainLooper())
    private val statusRefreshRunnable: Runnable = Runnable {
        updateStatus()
        statusHandler.postDelayed(statusRefreshRunnable, STATUS_POLL_INTERVAL_MS)
    }

    private lateinit var statusPreference: ShizukuStatusPreference

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        val context = preferenceManager.context
        val screen = preferenceManager.createPreferenceScreen(context)

        screen.addPreference(Preference(context).apply {
            isPersistent = false
            isSelectable = false
            isIconSpaceReserved = false
            setSummary(R.string.clipboard_preference_full_description_enable_shizuku)
        })

        statusPreference = ShizukuStatusPreference(context, null).apply {
            isPersistent = false
            isSingleLineTitle = true
            setIcon(R.drawable.ic_status_dot)
            setTitle(R.string.clipboard_shizuku_status_title)
            onRecheckClick = {
                ClipboardListener.instance(requireContext()).recheckShizukuConnection()
                updateStatus()
                // The recheck is synchronous in the common case (already connected, nothing to
                // do), so by this point the status already reflects the outcome.
                Snackbar.make(requireView(), statusTextAndColor(requireContext()).first, Snackbar.LENGTH_SHORT).show()
            }
            // Tapping the row: get Shizuku if it's missing, otherwise jump straight to it.
            onPreferenceClickListener = Preference.OnPreferenceClickListener {
                val ctx = requireContext()
                val launchIntent = ctx.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)
                try {
                    startActivity(launchIntent ?: Intent(Intent.ACTION_VIEW, Uri.parse(SHIZUKU_DOWNLOAD_URL)))
                } catch (_: Throwable) {
                    Toast.makeText(ctx, R.string.clipboard_shizuku_open_failed_toast, Toast.LENGTH_SHORT).show()
                }
                true
            }
        }
        screen.addPreference(statusPreference)

        preferenceScreen = screen
    }

    override fun onCreateRecyclerView(inflater: LayoutInflater, parent: ViewGroup, savedInstanceState: Bundle?): RecyclerView =
        super.onCreateRecyclerView(inflater, parent, savedInstanceState).apply { addHairlineDividers() }

    override fun onResume() {
        super.onResume()
        requireActivity().setTitle(R.string.shizuku_settings_title)
        updateStatus()
        statusHandler.postDelayed(statusRefreshRunnable, STATUS_POLL_INTERVAL_MS)
    }

    override fun onPause() {
        super.onPause()
        statusHandler.removeCallbacks(statusRefreshRunnable)
    }

    private fun updateStatus() {
        val ctx = context ?: return
        val (textRes, color) = statusTextAndColor(ctx)
        statusPreference.summary = getString(textRes)
        statusPreference.icon?.mutate()?.setTint(color)
        // Nothing to retry if sync itself is off.
        statusPreference.showRecheckButton =
            ClipboardListener.instance(ctx).shizukuMonitorStatus() != ClipboardListener.ShizukuMonitorStatus.DISABLED
    }

    companion object {
        const val STATUS_POLL_INTERVAL_MS = 1000L
        private const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
        // Shizuku's own docs site, which links out to Play Store/F-Droid/GitHub Releases -
        // not tied to one store, matching how this fork itself gets distributed.
        private const val SHIZUKU_DOWNLOAD_URL = "https://shizuku.rikka.app/download/"
        private val COLOR_GREEN = Color.parseColor("#4CAF50")
        private val COLOR_AMBER = Color.parseColor("#FFA000")
        private val COLOR_RED = Color.parseColor("#F44336")
        private val COLOR_GRAY = Color.parseColor("#9E9E9E")

        private fun isShizukuAppInstalled(ctx: Context): Boolean = try {
            ctx.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }

        /** Status text + dot color, shared by this page's status row, its recheck Snackbar, and
         * the status dot on the Clipboard settings screen - so they can never disagree. */
        fun statusTextAndColor(ctx: Context): Pair<Int, Int> {
            val status = ClipboardListener.instance(ctx).shizukuMonitorStatus()
            return when {
                status == ClipboardListener.ShizukuMonitorStatus.DISABLED ->
                    R.string.clipboard_shizuku_status_disabled to COLOR_GRAY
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
                status == ClipboardListener.ShizukuMonitorStatus.CONNECTED && !Settings.canDrawOverlays(ctx) ->
                    R.string.clipboard_shizuku_status_needs_overlay to COLOR_AMBER
                else ->
                    R.string.clipboard_shizuku_status_working to COLOR_GREEN
            }
        }
    }
}
