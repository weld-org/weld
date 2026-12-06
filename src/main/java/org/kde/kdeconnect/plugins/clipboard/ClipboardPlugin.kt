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
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import android.os.Bundle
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
import com.google.android.material.color.MaterialColors
import com.google.android.material.snackbar.Snackbar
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
     * Wires up the "Sync automatically via Shizuku" switch. Everything else on this screen is
     * handled by the base [PluginSettingsFragment] as usual; this preference alone is special
     * because Shizuku access applies to this whole device, not just the PC being configured
     * here (see the `persistent="false"` on it in clipboardplugin_preferences.xml and
     * [ClipboardListener.setShizukuSyncEnabled]).
     */
    class ClipboardSettingsFragment : PluginSettingsFragment() {
        private val statusHandler = Handler(Looper.getMainLooper())
        private val statusRefreshRunnable: Runnable = Runnable {
            updateShizukuStatus()
            statusHandler.postDelayed(statusRefreshRunnable, STATUS_POLL_INTERVAL_MS)
        }

        override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
            super.onCreatePreferences(savedInstanceState, rootKey)
            findPreference<InfoSwitchPreference>(getString(R.string.clipboard_preference_key_enable_shizuku))?.apply {
                isChecked = ClipboardListener.isShizukuSyncPreferenceEnabled(requireContext())
                fullDescription = getString(R.string.clipboard_preference_full_description_enable_shizuku)
                onPreferenceChangeListener = Preference.OnPreferenceChangeListener { _, newValue ->
                    val enabled = newValue as Boolean
                    ClipboardListener.instance(requireContext()).setShizukuSyncEnabled(enabled)
                    if (enabled) {
                        promptForOverlayPermissionIfNeeded()
                    }
                    updateShizukuStatus()
                    true
                }
            }
            // persistent="false", same as the switch above and for the same reason (this is a
            // global, not per-device, choice) - so it needs the same manual read/write instead of
            // relying on the Preference framework's own persistence.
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
            findPreference<SwitchPreference>(getString(R.string.clipboard_preference_key_devices_popup))?.apply {
                isChecked = ClipboardListener.isDevicesPopupPreferenceEnabled(requireContext())
                onPreferenceChangeListener = Preference.OnPreferenceChangeListener { _, newValue ->
                    PreferenceManager.getDefaultSharedPreferences(requireContext()).edit {
                        putBoolean(getString(R.string.clipboard_preference_key_devices_popup), newValue as Boolean)
                    }
                    true
                }
            }
            findPreference<ShizukuStatusPreference>(getString(R.string.clipboard_preference_key_shizuku_status))?.apply {
                onRecheckClick = {
                    ClipboardListener.instance(requireContext()).recheckShizukuConnection()
                    updateShizukuStatus()
                    // Reports the actual resulting status, not a generic "checking..." placeholder -
                    // the recheck is synchronous in the common case (already connected, nothing to
                    // do), so by this point the status already reflects the outcome.
                    val (textRes, _) = shizukuStatusTextAndColor(requireContext())
                    Snackbar.make(requireView(), textRes, Snackbar.LENGTH_SHORT).show()
                }
            }

        }

        // A plain hairline divider between each top-level row - the standard Android Settings
        // look (lighter than wrapping each row in its own bordered/elevated card, which was the
        // other option on the table). Preference.mAllowDividerAbove/Below turned out to be
        // private fields with no public setter in this androidx.preference version (confirmed by
        // decompiling the library, not assumed) - likely only ever set internally at
        // PreferenceCategory boundaries, not something preference authors can opt individual rows
        // into. Drawing the line directly via ItemDecoration.onDraw() instead, replacing the
        // earlier spacing-only attempt (which read as too light even at 20dp).
        override fun onCreateRecyclerView(
            inflater: LayoutInflater,
            parent: ViewGroup,
            savedInstanceState: Bundle?,
        ): RecyclerView {
            val recyclerView = super.onCreateRecyclerView(inflater, parent, savedInstanceState)
            val dividerColor = MaterialColors.getColor(
                recyclerView,
                com.google.android.material.R.attr.colorOutlineVariant,
                Color.GRAY,
            )
            val paint = Paint().apply {
                color = dividerColor
                strokeWidth = resources.displayMetrics.density
            }
            recyclerView.addItemDecoration(object : RecyclerView.ItemDecoration() {
                override fun onDraw(canvas: Canvas, parent: RecyclerView, state: RecyclerView.State) {
                    // Skip the line below the last child - nothing to separate it from.
                    for (i in 0 until parent.childCount - 1) {
                        val child = parent.getChildAt(i)
                        val y = child.bottom.toFloat()
                        canvas.drawLine(child.left.toFloat(), y, child.right.toFloat(), y, paint)
                    }
                }
            })
            return recyclerView
        }

        override fun onResume() {
            super.onResume()
            // The "draw over other apps" grant screen is a separate system Activity, so refresh
            // when coming back to this one in case the user just granted it there. The poll loop
            // then keeps the status dot live (e.g. "Connecting..." -> "Working") while the
            // screen stays open, since nothing here pushes state-change events to the fragment.
            updateShizukuSummary()
            updateShizukuStatus()
            statusHandler.postDelayed(statusRefreshRunnable, STATUS_POLL_INTERVAL_MS)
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

        private fun isShizukuAppInstalled(ctx: Context): Boolean {
            return try {
                ctx.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
                true
            } catch (_: PackageManager.NameNotFoundException) {
                false
            }
        }

        /** Shared by the status row's own summary/icon and the recheck button's Snackbar, so the
         * two can never disagree about what the current status actually is. */
        private fun shizukuStatusTextAndColor(ctx: Context): Pair<Int, Int> {
            val shizukuStatus = ClipboardListener.instance(ctx).shizukuMonitorStatus()
            val overlayGranted = Settings.canDrawOverlays(ctx)
            val shizukuInstalled = isShizukuAppInstalled(ctx)

            return when {
                shizukuStatus == ClipboardListener.ShizukuMonitorStatus.DISABLED ->
                    R.string.clipboard_shizuku_status_disabled to COLOR_GRAY
                shizukuStatus == ClipboardListener.ShizukuMonitorStatus.SHIZUKU_NOT_RUNNING && !shizukuInstalled ->
                    R.string.clipboard_shizuku_status_not_installed to COLOR_RED
                shizukuStatus == ClipboardListener.ShizukuMonitorStatus.SHIZUKU_NOT_RUNNING ->
                    R.string.clipboard_shizuku_status_not_running to COLOR_RED
                shizukuStatus == ClipboardListener.ShizukuMonitorStatus.AWAITING_PERMISSION ->
                    R.string.clipboard_shizuku_status_awaiting_permission to COLOR_AMBER
                shizukuStatus == ClipboardListener.ShizukuMonitorStatus.CONNECTING ->
                    R.string.clipboard_shizuku_status_connecting to COLOR_AMBER
                shizukuStatus == ClipboardListener.ShizukuMonitorStatus.NO_DEVICE_ENABLED ->
                    R.string.clipboard_shizuku_status_no_device_enabled to COLOR_AMBER
                shizukuStatus == ClipboardListener.ShizukuMonitorStatus.CONNECTED && !overlayGranted ->
                    R.string.clipboard_shizuku_status_needs_overlay to COLOR_AMBER
                else ->
                    R.string.clipboard_shizuku_status_working to COLOR_GREEN
            }
        }

        private fun updateShizukuStatus() {
            val statusPreference = findPreference<ShizukuStatusPreference>(getString(R.string.clipboard_preference_key_shizuku_status)) ?: return
            val ctx = requireContext()
            val shizukuStatus = ClipboardListener.instance(ctx).shizukuMonitorStatus()
            val (textRes, color) = shizukuStatusTextAndColor(ctx)
            statusPreference.summary = getString(textRes)
            statusPreference.icon?.mutate()?.setTint(color)

            // Nothing to retry if the switch itself is off.
            statusPreference.showRecheckButton = shizukuStatus != ClipboardListener.ShizukuMonitorStatus.DISABLED

            // Tapping the row is always the single most useful next step for whatever state
            // it's showing: get Shizuku if it's missing, or jump straight to it to start/check
            // on it otherwise (nothing useful to do once everything's already connected, but
            // opening Shizuku's own status screen doesn't hurt).
            statusPreference.onPreferenceClickListener = Preference.OnPreferenceClickListener {
                val launchIntent = ctx.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)
                try {
                    if (launchIntent != null) {
                        startActivity(launchIntent)
                    } else {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(SHIZUKU_DOWNLOAD_URL)))
                    }
                } catch (_: Throwable) {
                    Toast.makeText(ctx, R.string.clipboard_shizuku_open_failed_toast, Toast.LENGTH_SHORT).show()
                }
                true
            }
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
            private const val STATUS_POLL_INTERVAL_MS = 1000L
            private const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
            // Shizuku's own docs site, which links out to Play Store/F-Droid/GitHub Releases -
            // not tied to one store, matching how this fork itself gets distributed.
            private const val SHIZUKU_DOWNLOAD_URL = "https://shizuku.rikka.app/download/"
            private val COLOR_GREEN = Color.parseColor("#4CAF50")
            private val COLOR_AMBER = Color.parseColor("#FFA000")
            private val COLOR_RED = Color.parseColor("#F44336")
            private val COLOR_GRAY = Color.parseColor("#9E9E9E")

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

    override val supportedPacketTypes: Array<String> = arrayOf(PACKET_TYPE_CLIPBOARD, PACKET_TYPE_CLIPBOARD_CONNECT)

    override val outgoingPacketTypes: Array<String> = arrayOf(PACKET_TYPE_CLIPBOARD, PACKET_TYPE_CLIPBOARD_CONNECT)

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
