package org.kde.kdeconnect

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.util.Log

/**
 * Debug-only probe for the built-in starter: checks, from Weld's own process, whether
 * the app can switch Wireless debugging on and off with WRITE_SECURE_SETTINGS.
 *
 * adb shell am broadcast -n dev.weld.app.debug/org.kde.kdeconnect.WeldProbeReceiver --ei adbWifi 1
 */
class WeldProbeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val value = intent.getIntExtra("adbWifi", -1)
        val cr = context.contentResolver
        try {
            if (value >= 0) {
                val ok = Settings.Global.putInt(cr, "adb_wifi_enabled", value)
                Log.i(TAG, "putInt(adb_wifi_enabled, $value) returned $ok")
            }
        } catch (e: Exception) {
            Log.e(TAG, "putInt(adb_wifi_enabled, $value) failed", e)
        }
        Log.i(TAG, "adb_wifi_enabled is now ${Settings.Global.getString(cr, "adb_wifi_enabled")}")
    }

    companion object {
        private const val TAG = "WeldProbe"
    }
}
