/*
 * SPDX-FileCopyrightText: 2014 Albert Vaca Cintora <albertvaka@gmail.com>
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */
package org.kde.kdeconnect.plugins.clipboard

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.Toast
import androidx.annotation.VisibleForTesting
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.content.getSystemService
import androidx.preference.Preference
import androidx.preference.PreferenceManager
import androidx.preference.SwitchPreference
import androidx.recyclerview.widget.RecyclerView
import org.kde.kdeconnect.NetworkPacket
import org.kde.kdeconnect.plugins.Plugin
import org.kde.kdeconnect.plugins.PluginFactory.LoadablePlugin
import org.kde.kdeconnect.plugins.clipboard.ClipboardListener.ClipboardObserver
import org.kde.kdeconnect.ui.PluginSettingsFragment
import org.kde.kdeconnect_tp.R
import rikka.shizuku.Shizuku

@LoadablePlugin
class ClipboardPlugin : Plugin() {
    override val displayName: String
        get() = context.resources.getString(R.string.pref_plugin_clipboard)

    override val description: String
        get() = context.resources.getString(R.string.pref_plugin_clipboard_desc)

    override val hasSettings: Boolean = true

    override val settingsScope = SettingsScope.PER_DEVICE

    override fun getSettingsFragment(activity: Activity): PluginSettingsFragment {
        return ClipboardSettingsFragment.newInstance(pluginKey, device.deviceId, R.xml.clipboardplugin_preferences)
    }

    /**
     * Wires up the global (not per-device) switches on this screen - Shizuku sync and the
     * experimental options - which need manual persistence, since this screen's own preference
     * store is per-device (see `persistent="false"` on them in clipboardplugin_preferences.xml).
     * Everything Shizuku-specific beyond the switch itself lives on [ShizukuSettingsFragment],
     * opened by tapping the switch row's body; this screen only keeps a status dot on that row.
     */
    class ClipboardSettingsFragment : PluginSettingsFragment() {
        private val statusHandler = Handler(Looper.getMainLooper())
        private val statusRefreshRunnable: Runnable = Runnable {
            updateShizukuDot()
            statusHandler.postDelayed(statusRefreshRunnable, ShizukuSettingsFragment.STATUS_POLL_INTERVAL_MS)
        }

        override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
            super.onCreatePreferences(savedInstanceState, rootKey)
            findPreference<SubpageSwitchPreference>(getString(R.string.clipboard_preference_key_enable_shizuku))?.apply {
                isChecked = ClipboardListener.isShizukuSyncPreferenceEnabled(requireContext())
                onPreferenceChangeListener = Preference.OnPreferenceChangeListener { _, newValue ->
                    val enabled = newValue as Boolean
                    ClipboardListener.instance(requireContext()).setShizukuSyncEnabled(enabled)
                    if (enabled) {
                        promptForOverlayPermissionIfNeeded()
                    }
                    updateShizukuDot()
                    true
                }
                onOpenSubpage = {
                    // Into whichever container holds this page: the settings screen's, or the
                    // device page's when it shows these settings itself.
                    if (!parentFragmentManager.isStateSaved) parentFragmentManager.beginTransaction()
                        .setCustomAnimations(R.anim.slide_in_right, R.anim.slide_out_left, R.anim.slide_in_left, R.anim.slide_out_right)
                        .replace(id, ShizukuSettingsFragment())
                        .addToBackStack(null)
                        .commit()
                }
            }
            findPreference<InfoSwitchPreference>(getString(R.string.clipboard_preference_key_shizuku_direct_read))?.apply {
                isChecked = ClipboardListener.isShizukuDirectReadPreferenceEnabled(requireContext())
                fullDescription = getString(R.string.clipboard_preference_full_description_shizuku_direct_read)
                onPreferenceChangeListener = Preference.OnPreferenceChangeListener { _, newValue ->
                    PreferenceManager.getDefaultSharedPreferences(requireContext()).edit {
                        putBoolean(getString(R.string.clipboard_preference_key_shizuku_direct_read), newValue as Boolean)
                    }
                    true
                }
            }
            findPreference<InfoSwitchPreference>(getString(R.string.clipboard_preference_key_files))?.apply {
                isChecked = WeldClipboardFiles.isEnabled(requireContext())
                fullDescription = getString(R.string.clipboard_preference_full_description_files)
                onPreferenceChangeListener = Preference.OnPreferenceChangeListener { _, newValue ->
                    PreferenceManager.getDefaultSharedPreferences(requireContext()).edit {
                        putBoolean(getString(R.string.clipboard_preference_key_files), newValue as Boolean)
                    }
                    true
                }
            }
            findPreference<SwitchPreference>(getString(R.string.clipboard_preference_key_devices_popup))?.apply {
                isChecked = ClipboardListener.isDevicesPopupPreferenceEnabled(requireContext())
                onPreferenceChangeListener = Preference.OnPreferenceChangeListener { _, newValue ->
                    PreferenceManager.getDefaultSharedPreferences(requireContext()).edit {
                        putBoolean(getString(R.string.clipboard_preference_key_devices_popup), newValue as Boolean)
                    }
                    true
                }
            }
        }

        override fun onResume() {
            super.onResume()
            // The "draw over other apps" grant screen is a separate system Activity, so refresh
            // when coming back to this one in case the user just granted it there. The poll loop
            // then keeps the status dot live while the screen stays open.
            updateShizukuSummary()
            updateShizukuDot()
            statusHandler.postDelayed(statusRefreshRunnable, ShizukuSettingsFragment.STATUS_POLL_INTERVAL_MS)
        }

        override fun onPause() {
            super.onPause()
            statusHandler.removeCallbacks(statusRefreshRunnable)
        }

        private fun updateShizukuSummary() {
            findPreference<SwitchPreference>(getString(R.string.clipboard_preference_key_enable_shizuku))?.summary =
                if (Settings.canDrawOverlays(requireContext())) {
                    getString(R.string.clipboard_preference_summary_enable_shizuku)
                } else {
                    getString(R.string.clipboard_preference_summary_enable_shizuku_needs_overlay)
                }
        }

        private fun updateShizukuDot() {
            val ctx = context ?: return
            val row = findPreference<SubpageSwitchPreference>(getString(R.string.clipboard_preference_key_enable_shizuku)) ?: return
            row.icon?.mutate()?.setTint(ShizukuSettingsFragment.statusTextAndColor(ctx).second)
        }

        /**
         * The Shizuku-triggered clipboard read works by briefly launching a transparent activity
         * to regain focus (the same trick the READ_LOGS fallback uses). On this Android version
         * that launch is blocked by Background Activity Launch restrictions unless the app holds
         * SYSTEM_ALERT_WINDOW - there's no runtime-permission dialog for it, only a dedicated
         * system settings screen, so send the user there directly instead of just explaining it.
         */
        private fun promptForOverlayPermissionIfNeeded() {
            val ctx = requireContext()
            if (Settings.canDrawOverlays(ctx)) {
                updateShizukuSummary()
                return
            }
            Toast.makeText(ctx, R.string.clipboard_shizuku_needs_overlay_toast, Toast.LENGTH_LONG).show()
            val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))
            startActivity(intent)
        }

        companion object {
            fun newInstance(pluginKey: String, deviceId: String, vararg settingsLayout: Int): ClipboardSettingsFragment {
                val fragment = ClipboardSettingsFragment()
                fragment.setArguments(pluginKey, deviceId, *settingsLayout)
                return fragment
            }
        }
    }

    override fun onPacketReceived(np: NetworkPacket): Boolean {
        val content = np.getString("content")
        when (np.type) {
            (PACKET_TYPE_CLIPBOARD_FILE) -> { // Weld
                if (!WeldClipboardFiles.isEnabled(context) || !np.hasPayload()) {
                    np.payload?.close()
                    return true
                }
                WeldClipboardFiles.receiveAsync(context, np) { uri, name ->
                    ClipboardListener.instance(context).setFile(uri, name)
                }
                return true
            }
            (PACKET_TYPE_CLIPBOARD) -> {
                ClipboardListener.instance(context).setText(content)
                return true
            }
            (PACKET_TYPE_CLIPBOARD_CONNECT) -> {
                val packetTime = np.getLong("timestamp")
                // If the packetTime is 0, it means the timestamp is unknown (so do nothing).
                if (packetTime == 0L || packetTime < ClipboardListener.instance(context).updateTimestamp) {
                    return false
                }
                // Weld: the text the two last shared - re-sent because the connection is new, not
                // because anything was copied; writing it again only pops up Android's "copied".
                if (ClipboardListener.instance(context).wasLastSynced(content)) {
                    Log.d("KdeClipBridge", "Clipboard on connect: already shared, not written again")
                    return true
                }
                if ("content" in np) { // change clipboard if content is in NetworkPacket
                    ClipboardListener.instance(context).setText(content)
                }
                return true
            }
            else -> throw UnsupportedOperationException("Unknown packet type: ${np.type}")
        }
    }

    private val observer: ClipboardObserver = object : ClipboardObserver {
        override fun clipboardChanged(content: String, contentType: ClipboardListener.ClipboardContentType) {
            if (contentType == ClipboardListener.ClipboardContentType.Password &&
                preferences.getBoolean(
                    context.getString(R.string.clipboard_preference_key_skip_sensitive),
                    false,
                )
            ) {
                return
            }
            propagateClipboard(content)
        }

        override fun clipboardFileChanged(file: java.io.File, filename: String, contentType: ClipboardListener.ClipboardContentType) {
            if (contentType == ClipboardListener.ClipboardContentType.Password &&
                preferences.getBoolean(context.getString(R.string.clipboard_preference_key_skip_sensitive), false)
            ) {
                return
            }
            if (!file.isFile) return
            val np = NetworkPacket(PACKET_TYPE_CLIPBOARD_FILE)
            np["filename"] = filename
            np.payload = NetworkPacket.Payload(java.io.FileInputStream(file), file.length())
            device.sendPacket(np)
        }
    }

    @VisibleForTesting
    fun propagateClipboard(content: String) {
        val np = NetworkPacket(PACKET_TYPE_CLIPBOARD)
        np["content"] = content
        device.sendPacket(np)
    }

    private fun sendConnectPacket() {
        val content = ClipboardListener.instance(context).currentContent ?: return // Send clipboard only if it had been initialized
        if (ClipboardListener.instance(context).currentContentType == ClipboardListener.ClipboardContentType.Password &&
            preferences.getBoolean(
                context.getString(R.string.clipboard_preference_key_skip_sensitive),
                false,
            )
        ) {
            return
        }
        val np = NetworkPacket(PACKET_TYPE_CLIPBOARD_CONNECT)
        val timestamp = ClipboardListener.instance(context).updateTimestamp
        np["timestamp"] = timestamp
        np["content"] = content
        device.sendPacket(np)
    }


    override fun onCreate() {
        ClipboardListener.instance(context).registerObserver(observer)
        sendConnectPacket()
    }

    override fun onDestroy() {
        ClipboardListener.instance(context).removeObserver(observer)
    }

    // Weld: the file type is always declared (capabilities go out once per connection), and
    // ignored on arrival unless the experimental setting is on.
    override val supportedPacketTypes: Array<String> = arrayOf(PACKET_TYPE_CLIPBOARD, PACKET_TYPE_CLIPBOARD_CONNECT, PACKET_TYPE_CLIPBOARD_FILE)

    override val outgoingPacketTypes: Array<String> = arrayOf(PACKET_TYPE_CLIPBOARD, PACKET_TYPE_CLIPBOARD_CONNECT, PACKET_TYPE_CLIPBOARD_FILE)

    override fun getUiButtons(): List<PluginUiButton> {
        return if (!canSyncAutomatically(context)) {
            listOf(PluginUiButton(context.getString(R.string.send_clipboard), R.drawable.ic_baseline_content_paste_24) { _: Activity? ->
                userInitiatedSendClipboard()
            })
        } else {
            emptyList()
        }
    }

    override fun getUiMenuEntries(): List<PluginUiMenuEntry> {
        return if (canSyncAutomatically(context)) {
            // If automatic sync is supported, add the manual action less prominently, as a menu entry instead of a button.
            listOf(PluginUiMenuEntry(context.getString(R.string.send_clipboard)) { _: Activity? ->
                userInitiatedSendClipboard()
            })
        } else {
            emptyList()
        }
    }

    private fun userInitiatedSendClipboard() {
        if (isDeviceInitialized) {
            val clipboardManager = context.getSystemService<ClipboardManager>()!!
            val item: ClipData.Item
            if (clipboardManager.hasPrimaryClip()) {
                item = clipboardManager.primaryClip!!.getItemAt(0)
                val content = item.coerceToText(this.context).toString()
                // Don't check if the content is sensitive, just send it
                this.propagateClipboard(content)
                Toast.makeText(this.context, R.string.pref_plugin_clipboard_sent, Toast.LENGTH_SHORT).show()
            }
        }
    }

    companion object {
        /**
         * Packet containing just clipboard contents, sent when a device updates its clipboard.
         *
         *
         * The body should look like so:
         * {
         * "content": "password"
         * }
         */
        private const val PACKET_TYPE_CLIPBOARD = "kdeconnect.clipboard"

        /**
         * Packet containing clipboard contents and a timestamp that the contents were last updated, sent
         * on first connection
         *
         *
         * The timestamp is milliseconds since epoch. It can be 0, which indicates that the clipboard
         * update time is currently unknown.
         *
         *
         * The body should look like so:
         * {
         * "timestamp": 542904563213,
         * "content": "password"
         * }
         */
        private const val PACKET_TYPE_CLIPBOARD_CONNECT = "kdeconnect.clipboard.connect"

        /** Weld: an image or file on the clipboard - a payload plus {"filename": "..."}, as the
         * desktop sends and expects it. */
        private const val PACKET_TYPE_CLIPBOARD_FILE = "kdeconnect.clipboard.file"

        fun canSyncAutomatically(context: Context): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                return true
            }
            // Check if hack to read clipboard changes from logs is enabled
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_LOGS) == PackageManager.PERMISSION_GRANTED) {
                return true
            }
            // Or if the user turned on the Shizuku-backed equivalent and it's actually authorized
            if (!ClipboardListener.isShizukuSyncPreferenceEnabled(context)) {
                return false
            }
            return try {
                Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
            } catch (_: Throwable) {
                false
            }
        }

    }
}
