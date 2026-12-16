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
     * The per-device Clipboard settings: skipping sensitive copies, and whether this device gets
     * auto sync and images/files - each on top of the phone-wide switch in the app's Settings
     * (see [ClipboardGlobalSettings]).
     */
    class ClipboardSettingsFragment : PluginSettingsFragment() {
        override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
            super.onCreatePreferences(savedInstanceState, rootKey)
            ClipboardGlobalSettings.wireDeviceRows(
                this,
                findPreference(KEY_DEVICE_AUTO_SYNC) ?: return,
                findPreference(KEY_DEVICE_FILES) ?: return,
            )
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
                if (!WeldClipboardFiles.isEnabled(context) || !filesHere() || !np.hasPayload()) {
                    np.payload?.close()
                    return true
                }
                WeldClipboardFiles.receiveAsync(context, np) { uri, name, fingerprint ->
                    // In the history only once written: a PC sends the same picture twice when its
                    // clipboard changes hands (eg. Spectacle's copy, then Klipper's ~2 s later).
                    ClipboardListener.instance(context).setFile(uri, name, fingerprint) {
                        org.kde.kdeconnect.WeldMessageLog.clipboard(context, device, sent = false, file = name, image = { context.contentResolver.openInputStream(uri) })
                    }
                }
                return true
            }
            (PACKET_TYPE_CLIPBOARD) -> {
                // Weld: the empty text a PC sends as its clipboard changes hands (eg. copying a
                // picture) isn't anything shared - not written (see setText), not in the history.
                if (!content.isNullOrEmpty()) org.kde.kdeconnect.WeldMessageLog.clipboard(context, device, sent = false, content = content)
                ClipboardListener.instance(context).setText(content)
                return true
            }
            (PACKET_TYPE_CLIPBOARD_CONNECT) -> {
                // Weld: off by default - only copies made while connected are shared, not what
                // happened to be on a device's clipboard when it (re)connected.
                if (!ClipboardGlobalSettings.isShareOnConnectEnabled(context)) {
                    Log.d("KdeClipBridge", "Clipboard on connect: not taken (sharing on connect is off)")
                    return true
                }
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
                    if (!content.isNullOrEmpty()) org.kde.kdeconnect.WeldMessageLog.clipboard(context, device, sent = false, content = content) // Weld
                    ClipboardListener.instance(context).setText(content)
                }
                return true
            }
            else -> throw UnsupportedOperationException("Unknown packet type: ${np.type}")
        }
    }

    private val observer: ClipboardObserver = object : ClipboardObserver {
        override fun clipboardChanged(content: String, contentType: ClipboardListener.ClipboardContentType) {
            if (isSendingHeld) return // Weld
            if (contentType == ClipboardListener.ClipboardContentType.Password &&
                preferences.getBoolean(
                    context.getString(R.string.clipboard_preference_key_skip_sensitive),
                    false,
                )
            ) {
                return
            }
            // Weld: with auto sync off for this device, only what the user sends on purpose.
            if (!autoSyncHere() && !ClipboardListener.instance(context).isManualChange) return
            propagateClipboard(content)
            // A copy marked sensitive (a password) is shared, but kept in the history only if
            // Settings > History say so.
            val sensitive = contentType == ClipboardListener.ClipboardContentType.Password
            org.kde.kdeconnect.WeldMessageLog.clipboard(context, device, sent = true, content = content, sensitive = sensitive)
        }

        override fun clipboardFileChanged(file: java.io.File, filename: String, contentType: ClipboardListener.ClipboardContentType) {
            if (isSendingHeld) return // Weld
            if (contentType == ClipboardListener.ClipboardContentType.Password &&
                preferences.getBoolean(context.getString(R.string.clipboard_preference_key_skip_sensitive), false)
            ) {
                return
            }
            if (!file.isFile || !filesHere() || !autoSyncHere()) return
            val np = NetworkPacket(PACKET_TYPE_CLIPBOARD_FILE)
            np["filename"] = filename
            np.payload = NetworkPacket.Payload(java.io.FileInputStream(file), file.length())
            device.sendPacket(np)
            val sensitive = contentType == ClipboardListener.ClipboardContentType.Password
            org.kde.kdeconnect.WeldMessageLog.clipboard(
                context, device, sent = true, file = filename,
                image = { java.io.FileInputStream(file) },
                sensitive = sensitive,
            )
        }
    }

    @VisibleForTesting
    fun propagateClipboard(content: String) {
        val np = NetworkPacket(PACKET_TYPE_CLIPBOARD)
        np["content"] = content
        device.sendPacket(np)
    }

    /** Weld: this device takes copies by itself (default), or only when sent on purpose. */
    private fun autoSyncHere() = preferences.getBoolean(KEY_DEVICE_AUTO_SYNC, true)

    /** Weld: images and files go to and come from this device, when they're on in Settings. */
    private fun filesHere() = preferences.getBoolean(KEY_DEVICE_FILES, true)

    private fun sendConnectPacket() {
        if (!autoSyncHere()) return // Weld: it's an automatic send too
        if (!ClipboardGlobalSettings.isShareOnConnectEnabled(context)) return // Weld: see onPacketReceived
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
                org.kde.kdeconnect.WeldMessageLog.clipboard(context, device, sent = true, content = content) // Weld
                Toast.makeText(this.context, R.string.pref_plugin_clipboard_sent, Toast.LENGTH_SHORT).show()
            }
        }
    }

    companion object {
        // Weld: nothing copied on this phone is sent while held (eg. the History page, to copy
        // something from it for here only); released a moment after, so a copy made just
        // before leaving, still on its way through, isn't sent either.
        @Volatile
        private var heldUntil = 0L
        @Volatile
        private var held = false

        val isSendingHeld: Boolean
            get() = held || android.os.SystemClock.elapsedRealtime() < heldUntil

        fun holdSending(hold: Boolean) {
            if (held && !hold) heldUntil = android.os.SystemClock.elapsedRealtime() + HOLD_GRACE_MS
            held = hold
            Log.d("KdeClipBridge", "Sending held: $hold")
        }

        private const val HOLD_GRACE_MS = 2000L

        // Weld: per-device switches, in the device's own Clipboard settings store.
        const val KEY_DEVICE_AUTO_SYNC = "weld_device_auto_sync"
        const val KEY_DEVICE_FILES = "weld_device_files"

        /** Weld: [KEY_DEVICE_AUTO_SYNC] for a device, read from outside its plugin instance. */
        fun isAutoSyncOn(context: Context, deviceId: String): Boolean =
            context.getSharedPreferences("${deviceId}_${Plugin.getPluginKey(ClipboardPlugin::class.java)}_preferences", Context.MODE_PRIVATE)
                .getBoolean(KEY_DEVICE_AUTO_SYNC, true)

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
