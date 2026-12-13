/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */

package org.kde.kdeconnect.plugins.clipboard

import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.util.Log
import androidx.annotation.RequiresApi
import org.kde.kdeconnect_tp.R

/**
 * Quick Settings toggle for "Sync automatically via Shizuku" - distinct from the upstream
 * ClipboardTileService, which is a one-shot "send clipboard now" action, not a switch.
 */
@RequiresApi(Build.VERSION_CODES.N)
class ClipboardSyncTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        Log.d(TAG, "onStartListening")
        activeInstance = this
        updateTile()
    }

    override fun onStopListening() {
        super.onStopListening()
        if (activeInstance === this) {
            activeInstance = null
        }
    }

    override fun onClick() {
        super.onClick()
        val listener = ClipboardListener.instance(applicationContext)
        val enabled = ClipboardListener.isShizukuSyncPreferenceEnabled(applicationContext)
        listener.setShizukuSyncEnabled(!enabled)
        updateTile()
    }

    private fun updateTile() {
        val tile = qsTile ?: return
        val status = ClipboardListener.instance(applicationContext).shizukuMonitorStatus()

        // Deliberately tracks only whether the global "Sync via Shizuku" preference is on - not
        // whether any device currently has clipboard sharing enabled (that's reported via the
        // subtitle below instead). A toggle tile that can flip to "off" on its own just because
        // every device happened to get disabled elsewhere - without the user ever touching this
        // tile - was confusing; WiFi/Bluetooth tiles show "on" based on what you set, not on
        // whether anything is currently making use of it.
        tile.state = if (status == ClipboardListener.ShizukuMonitorStatus.DISABLED) {
            Tile.STATE_INACTIVE
        } else {
            Tile.STATE_ACTIVE
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = getString(
                when (status) {
                    ClipboardListener.ShizukuMonitorStatus.DISABLED -> R.string.clipboard_shizuku_status_disabled
                    ClipboardListener.ShizukuMonitorStatus.NOT_SET_UP -> R.string.clipboard_shizuku_status_not_set_up
                    ClipboardListener.ShizukuMonitorStatus.NEEDS_WIFI -> R.string.clipboard_shizuku_status_needs_wifi
                    ClipboardListener.ShizukuMonitorStatus.START_FAILED -> R.string.clipboard_shizuku_status_start_failed
                    ClipboardListener.ShizukuMonitorStatus.SHIZUKU_NOT_RUNNING -> R.string.clipboard_shizuku_status_not_running
                    ClipboardListener.ShizukuMonitorStatus.AWAITING_PERMISSION -> R.string.clipboard_shizuku_status_awaiting_permission
                    ClipboardListener.ShizukuMonitorStatus.CONNECTING -> R.string.clipboard_shizuku_status_connecting
                    ClipboardListener.ShizukuMonitorStatus.NO_DEVICE_ENABLED -> R.string.clipboard_shizuku_status_no_device_enabled
                    ClipboardListener.ShizukuMonitorStatus.CONNECTED -> R.string.clipboard_shizuku_status_working
                    ClipboardListener.ShizukuMonitorStatus.CONNECTED_FALLBACK -> R.string.clipboard_shizuku_status_fallback
                    ClipboardListener.ShizukuMonitorStatus.BLOCKED -> R.string.clipboard_shizuku_status_blocked
                }
            )
        }

        tile.updateTile()
        Log.d(TAG, "updateTile: status=$status state=${tile.state}")
    }

    companion object {
        private const val TAG = "KdeClipBridge"

        // requestListeningState() only reliably (re-)starts a *dormant* tile - while this tile is
        // already in an active listening session (the common case: user just tapped it, panel
        // still open), it was observed to not re-deliver onStartListening() for the async status
        // change that follows a few seconds later. Keeping a direct reference to the live instance
        // lets ClipboardListener refresh it immediately instead, with requestListeningState() kept
        // only as a best-effort nudge for the case where the tile isn't currently listening at all.
        @Volatile
        private var activeInstance: ClipboardSyncTileService? = null

        fun refreshIfListening() {
            activeInstance?.updateTile()
        }
    }
}
