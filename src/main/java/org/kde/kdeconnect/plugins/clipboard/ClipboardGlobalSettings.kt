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
            fullDescription = context.getString(R.string.clipboard_preference_info_devices_popup)
            isChecked = ClipboardListener.isDevicesPopupPreferenceEnabled(context)
            onPreferenceChangeListener = saveGlobally(context, key)
        }
        val onConnect = InfoSwitchPreference(context, null).apply {
            key = KEY_SHARE_ON_CONNECT
            isPersistent = false
            isSingleLineTitle = true
            setTitle(R.string.weld_share_on_connect_title)
            setSummary(R.string.weld_share_on_connect_summary)
            fullDescription = context.getString(R.string.weld_share_on_connect_info)
            isChecked = isShareOnConnectEnabled(context)
            onPreferenceChangeListener = saveGlobally(context, key)
        }
        return listOf(autoSync, files, onConnect, popup)
    }

    @androidx.annotation.VisibleForTesting
    const val KEY_SHARE_ON_CONNECT = "weld_clipboard_share_on_connect"

    /**
     * Whether a device connecting sends its clipboard and takes the other's when newer - KDE
     * Connect's behavior. Off by default: a PC starting up offers whatever was last copied on it
     * (its clipboard manager restores it at login, as a fresh copy), which then replaced the
     * phone's clipboard out of the blue.
     */
    fun isShareOnConnectEnabled(context: Context): Boolean =
        PreferenceManager.getDefaultSharedPreferences(context).getBoolean(KEY_SHARE_ON_CONNECT, false)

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
        row.onOpenSubpage = { openAutoSyncPage(fragment) }
        // The status dot stays live while the page is shown. Also when coming back from the
        // "Display over other apps" screen, in case it was just granted there.
        whileShown(fragment) { ctx ->
            row.isChecked = ClipboardListener.isShizukuSyncPreferenceEnabled(ctx)
            refresh(ctx, row)
        }
    }

    /**
     * A device's own Clipboard settings: its auto sync and images/files switches, stored in that
     * device's settings (the screen persists them). They only count while the phone-wide ones in
     * Settings are on too, which the rows say. The Auto sync row's body opens the shared page.
     */
    fun wireDeviceRows(fragment: PreferenceFragmentCompat, autoSync: SubpageSwitchPreference, files: InfoSwitchPreference) {
        val context = fragment.requireContext()
        autoSync.onOpenSubpage = { openAutoSyncPage(fragment) }
        autoSync.onPreferenceChangeListener = Preference.OnPreferenceChangeListener { _, _ ->
            // After it's saved: the watcher stops reading if no device takes copies by itself.
            Handler(Looper.getMainLooper()).post { ClipboardListener.instance(context).updateShellWatcherState() }
            true
        }
        files.fullDescription = context.getString(R.string.weld_device_files_info)
        whileShown(fragment) { ctx ->
            val syncOn = ClipboardListener.isShizukuSyncPreferenceEnabled(ctx)
            autoSync.setSummary(if (syncOn) R.string.weld_device_autosync_summary else R.string.weld_device_autosync_summary_all_off)
            autoSync.icon?.mutate()?.setTint(ShizukuSettingsFragment.statusTextAndColor(ctx).second)
            val filesOn = WeldClipboardFiles.isEnabled(ctx)
            files.isEnabled = filesOn
            files.setSummary(if (filesOn) R.string.weld_device_files_summary else R.string.weld_device_files_summary_all_off)
        }
    }

    private fun openAutoSyncPage(fragment: PreferenceFragmentCompat) {
        val manager = fragment.parentFragmentManager
        // From the app's Settings, with the bottom bar: a page of the bar's, as Add by IP is, so
        // going to another tab leaves nothing behind - a back-stack entry of its own outlived the
        // tab change, and back on the Devices page then put the old Settings page over it.
        val activity = fragment.activity
        if (manager === activity?.supportFragmentManager &&
            org.kde.kdeconnect.ui.WeldBottomNav.of(activity)?.openSettingsSubPage(ShizukuSettingsFragment()) == true
        ) return
        // Otherwise (a device's feature settings) into whichever container holds the calling page.
        if (!manager.isStateSaved) manager.beginTransaction()
            .setCustomAnimations(R.anim.slide_in_right, R.anim.slide_out_left, R.anim.slide_in_left, R.anim.slide_out_right)
            .replace(fragment.id, ShizukuSettingsFragment())
            .addToBackStack(null)
            .commit()
    }

    /** Runs [update] now, and every second while [fragment] is resumed. */
    private fun whileShown(fragment: PreferenceFragmentCompat, update: (Context) -> Unit) {
        val handler = Handler(Looper.getMainLooper())
        val tick = object : Runnable {
            override fun run() {
                update(fragment.context ?: return)
                handler.postDelayed(this, ShizukuSettingsFragment.STATUS_POLL_INTERVAL_MS)
            }
        }
        fragment.lifecycle.addObserver(LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> tick.run()
                Lifecycle.Event.ON_PAUSE -> handler.removeCallbacks(tick)
                else -> {}
            }
        })
        update(fragment.requireContext())
    }

    private fun refresh(context: Context, row: SubpageSwitchPreference) {
        val (status, _) = ShizukuSettingsFragment.statusTextAndColor(context)
        row.summary = when {
            !Settings.canDrawOverlays(context) -> context.getString(R.string.clipboard_preference_summary_enable_shizuku_needs_overlay)
            // Off: what setting it up takes.
            !ClipboardListener.isShizukuSyncPreferenceEnabled(context) -> context.getString(R.string.clipboard_preference_summary_enable_shizuku)
            // On: how it's doing, and which method runs it.
            else -> context.getString(
                R.string.weld_autosync_summary_status_method,
                context.getString(status),
                context.getString(if (ClipboardListener.instance(context).usesBuiltIn()) R.string.weld_method_builtin_title else R.string.weld_method_shizuku_title),
            )
        }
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
