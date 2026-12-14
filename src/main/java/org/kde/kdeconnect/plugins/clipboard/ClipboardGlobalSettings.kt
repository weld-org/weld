/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */
package org.kde.kdeconnect.plugins.clipboard

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceManager
import org.kde.kdeconnect_tp.R

/**
 * The clipboard settings that apply to the whole phone, not to one paired PC: shown in the app's
 * Settings, with each device's Clipboard settings keeping a shortcut to Auto sync. They're stored
 * in plain global SharedPreferences keys, never in a device's own settings store.
 */
object ClipboardGlobalSettings {

    /** Settings' Clipboard group: Auto sync, then the experimental image/file and popup switches. */
    fun preferences(fragment: PreferenceFragmentCompat): List<Preference> {
        val context = fragment.requireContext()
        val autoSync = SubpageSwitchPreference(context, null).apply {
            key = context.getString(R.string.clipboard_preference_key_enable_shizuku)
            setTitle(R.string.shizuku_settings_title)
            setIcon(R.drawable.ic_status_dot)
            isSingleLineTitle = true
        }
        wireAutoSync(fragment, autoSync)
        val files = InfoSwitchPreference(context, null).apply {
            key = context.getString(R.string.clipboard_preference_key_files)
            isPersistent = false
            isSingleLineTitle = true
            setTitle(R.string.clipboard_preference_title_files)
            setSummary(R.string.clipboard_preference_summary_files)
            fullDescription = context.getString(R.string.clipboard_preference_full_description_files)
            isChecked = WeldClipboardFiles.isEnabled(context)
            onPreferenceChangeListener = saveGlobally(context, key)
        }
        val popup = InfoSwitchPreference(context, null).apply {
            key = context.getString(R.string.clipboard_preference_key_devices_popup)
            isPersistent = false
            isSingleLineTitle = true
            setTitle(R.string.clipboard_preference_title_devices_popup)
            setSummary(R.string.clipboard_preference_summary_devices_popup)
            isChecked = ClipboardListener.isDevicesPopupPreferenceEnabled(context)
            onPreferenceChangeListener = saveGlobally(context, key)
        }
        return listOf(autoSync, files, popup)
    }

    /**
     * Auto sync's on/off row, wherever it's shown: the switch turns sync on or off for every
     * device, the row's body opens the Auto sync page, and its dot shows the live status.
     */
    fun wireAutoSync(fragment: PreferenceFragmentCompat, row: SubpageSwitchPreference) {
        val context = fragment.requireContext()
        row.isPersistent = false
        row.isChecked = ClipboardListener.isShizukuSyncPreferenceEnabled(context)
        row.onPreferenceChangeListener = Preference.OnPreferenceChangeListener { _, newValue ->
            val enabled = newValue as Boolean
            ClipboardListener.instance(context).setShizukuSyncEnabled(enabled)
            if (enabled) promptForOverlayPermissionIfNeeded(fragment)
            refresh(fragment.context ?: return@OnPreferenceChangeListener true, row)
            true
        }
        row.onOpenSubpage = {
            // Into whichever container holds the calling page.
            val manager = fragment.parentFragmentManager
            if (!manager.isStateSaved) manager.beginTransaction()
                .setCustomAnimations(R.anim.slide_in_right, R.anim.slide_out_left, R.anim.slide_in_left, R.anim.slide_out_right)
                .replace(fragment.id, ShizukuSettingsFragment())
                .addToBackStack(null)
                .commit()
        }
        // The status dot stays live while the page is shown. Also when coming back from the
        // "Display over other apps" screen, in case it was just granted there.
        val handler = Handler(Looper.getMainLooper())
        val tick = object : Runnable {
            override fun run() {
                refresh(fragment.context ?: return, row)
                handler.postDelayed(this, ShizukuSettingsFragment.STATUS_POLL_INTERVAL_MS)
            }
        }
        fragment.lifecycle.addObserver(LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    row.isChecked = ClipboardListener.isShizukuSyncPreferenceEnabled(context)
                    tick.run()
                }
                Lifecycle.Event.ON_PAUSE -> handler.removeCallbacks(tick)
                else -> {}
            }
        })
        refresh(context, row)
    }

    private fun refresh(context: Context, row: SubpageSwitchPreference) {
        row.setSummary(
            if (Settings.canDrawOverlays(context)) R.string.clipboard_preference_summary_enable_shizuku
            else R.string.clipboard_preference_summary_enable_shizuku_needs_overlay
        )
        row.icon?.mutate()?.setTint(ShizukuSettingsFragment.statusTextAndColor(context).second)
    }

    /**
     * Auto sync reads the clipboard by briefly showing an invisible window when it can't read it
     * directly, which Android only allows from the background with "Display over other apps" -
     * a grant with no dialog of its own, only a system settings screen, so it opens that.
     */
    private fun promptForOverlayPermissionIfNeeded(fragment: PreferenceFragmentCompat) {
        val context = fragment.requireContext()
        if (Settings.canDrawOverlays(context)) return
        Toast.makeText(context, R.string.clipboard_shizuku_needs_overlay_toast, Toast.LENGTH_LONG).show()
        fragment.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, "package:${context.packageName}".toUri()))
    }

    private fun saveGlobally(context: Context, key: String) = Preference.OnPreferenceChangeListener { _, newValue ->
        PreferenceManager.getDefaultSharedPreferences(context).edit { putBoolean(key, newValue as Boolean) }
        true
    }
}
