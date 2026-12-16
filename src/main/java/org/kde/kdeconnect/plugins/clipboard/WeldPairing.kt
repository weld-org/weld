/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */
package org.kde.kdeconnect.plugins.clipboard

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import androidx.core.content.edit
import androidx.core.content.getSystemService
import io.github.muntashirakon.adb.android.AdbMdns
import org.kde.kdeconnect_tp.R
import kotlin.concurrent.thread

/**
 * One-time pairing of Weld with the phone's own Wireless debugging, the way Shizuku does it:
 * Android only shows the pairing code while its "Pair device with pairing code" dialog is open,
 * and leaving Settings closes it - so Weld asks for the code in a notification, which can be
 * answered without leaving Settings, and finds the dialog's port itself through the network
 * announcement Android makes while the dialog is open.
 */
object WeldPairing {
    private const val TAG = "WeldPairing"
    // Pops up (heads-up) without a sound. A channel's settings can't change once created, so
    // this is a new one rather than the first "weld_setup" (which made no pop-up for the code).
    private const val CHANNEL = "weld_pairing"
    private const val NOTIFICATION_ID = 7301
    // Its own, not an update of the pairing one: posted as an update, Android folded its pop-up
    // away after a few seconds instead of keeping it on screen like the code request.
    private const val DONE_NOTIFICATION_ID = 7302
    private const val PREFS = "weld_builtin_watcher"
    private const val PREF_PAIRED = "paired"
    private const val TIMEOUT_MS = 10 * 60 * 1000L
    const val KEY_CODE = "code"
    const val ACTION_CODE = "org.kde.kdeconnect.plugins.clipboard.WELD_PAIRING_CODE"
    const val ACTION_CANCEL = "org.kde.kdeconnect.plugins.clipboard.WELD_PAIRING_CANCEL"

    private val main = Handler(Looper.getMainLooper())
    private var mdns: AdbMdns? = null
    @Volatile private var port = -1
    // The code request pops up once per port, not again on every repeated network announcement.
    @Volatile private var askedForPort = -1
    @Volatile var isRunning = false
        private set

    fun isPaired(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(PREF_PAIRED, false)

    /** Android forgot Weld (eg. "Revoke debugging authorizations"): pairing is needed again. */
    fun forget(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean(PREF_PAIRED, false) }
    }

    /** Starts listening for the pairing dialog, asks for the code, and opens Wireless debugging. */
    @RequiresApi(Build.VERSION_CODES.R)
    fun start(context: Context) {
        val app = context.applicationContext
        appContext = app
        if (!isRunning) {
            isRunning = true
            port = -1
            askedForPort = -1
            createChannel(app)
            notifySearching(app)
            mdns = AdbMdns(app, AdbMdns.SERVICE_TYPE_TLS_PAIRING) { _, found ->
                port = found
                if (!isRunning) return@AdbMdns
                if (found > 0) {
                    if (found != askedForPort) {
                        askedForPort = found
                        notifyEnterCode(app, failed = false)
                    }
                } else {
                    askedForPort = -1
                    notifySearching(app)
                }
            }.also { it.start() }
            main.postDelayed(timeout, TIMEOUT_MS)
        }
        openWirelessDebugging(app)
    }

    fun stop(context: Context) {
        isRunning = false
        main.removeCallbacks(timeout)
        try {
            mdns?.stop()
        } catch (_: Throwable) {
        }
        mdns = null
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
    }

    private val timeout = Runnable {
        Log.i(TAG, "Pairing timed out")
        appContext?.let { stop(it) }
    }
    private var appContext: Context? = null

    @RequiresApi(Build.VERSION_CODES.R)
    fun onCodeEntered(context: Context, code: String) {
        val app = context.applicationContext
        val target = port
        if (target <= 0) {
            notifySearching(app)
            return
        }
        notify(app, base(app).setSilent(true).setContentTitle(app.getString(R.string.weld_pair_working)).setProgress(0, 0, true))
        thread(name = "weld-pairing") {
            val ok = try {
                WeldAdb.get(app).pairWith(target, code.trim())
            } catch (t: Throwable) {
                Log.w(TAG, "Pairing failed", t)
                false
            }
            main.post {
                if (ok) {
                    Log.i(TAG, "Paired with Wireless debugging")
                    app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit(commit = true) { putBoolean(PREF_PAIRED, true) }
                    stop(app)
                    notifyDone(app)
                    ClipboardListener.instance(app).onBuiltInPaired()
                } else if (isRunning) {
                    notifyEnterCode(app, failed = true)
                }
            }
        }
    }

    private fun openWirelessDebugging(context: Context) {
        // Developer options, scrolled to and highlighting "Wireless debugging".
        val intent = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
            .putExtra(":settings:fragment_args_key", "toggle_adb_wireless")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
        } catch (t: Throwable) {
            Log.w(TAG, "Couldn't open Developer options", t)
        }
    }

    private fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService<NotificationManager>() ?: return
        // High importance: the notification has to pop up over Settings to be answered there.
        manager.deleteNotificationChannel("weld_setup")
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.weld_pair_channel), NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null)
                enableVibration(false)
            }
        )
    }

    private fun base(context: Context): NotificationCompat.Builder =
        NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setOngoing(true)

    private fun cancelAction(context: Context): NotificationCompat.Action {
        val intent = Intent(context, WeldPairingReceiver::class.java).setAction(ACTION_CANCEL)
        val pending = PendingIntent.getBroadcast(context, 1, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Action(0, context.getString(R.string.weld_pair_cancel), pending)
    }

    private fun notifySearching(context: Context) {
        val text = context.getString(R.string.weld_pair_searching_text)
        notify(context, base(context)
            .setSilent(true)
            .setContentTitle(context.getString(R.string.weld_pair_searching_title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .addAction(cancelAction(context)))
    }

    private fun notifyEnterCode(context: Context, failed: Boolean) {
        val input = RemoteInput.Builder(KEY_CODE).setLabel(context.getString(R.string.weld_pair_code_hint)).build()
        val intent = Intent(context, WeldPairingReceiver::class.java).setAction(ACTION_CODE)
        // Mutable: Android writes the typed code into it.
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
        val pending = PendingIntent.getBroadcast(context, 0, intent, flags)
        val action = NotificationCompat.Action.Builder(0, context.getString(R.string.weld_pair_enter_action), pending)
            .addRemoteInput(input)
            .build()
        // Not silent: this one pops up over the pairing dialog, to be answered right there. The
        // full-screen intent keeps the pop-up on screen until it's answered (without it, Android
        // folds it away after a few seconds); with the phone in use it never opens anything.
        val keepShown = PendingIntent.getActivity(
            context, 2,
            Intent(context, org.kde.kdeconnect.ui.MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        // As small as it can be - a title and the one button, as Shizuku's is: typing the code,
        // Android moves the pop-up up above the keyboard, and a taller one (a paragraph of text,
        // a second button) went off the top of the screen, leaving only the notification shade -
        // which covers the code it asks for. Cancel stays on the "searching" notification.
        notify(context, base(context)
            .setFullScreenIntent(keepShown, true)
            .setContentTitle(context.getString(if (failed) R.string.weld_pair_failed_title else R.string.weld_pair_enter_title))
            .addAction(action))
    }

    /**
     * Paired: pops up over Android's settings, where pairing leaves the user, and a tap (or its
     * button) brings Weld back as it was left - the setup guide or the Auto sync page, which then
     * show it done. Kept on screen like the code request, and gone once Weld is in front again,
     * however it got there.
     */
    private fun notifyDone(context: Context) {
        val back = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ?.let { PendingIntent.getActivity(context, 3, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE) }
        val text = context.getString(R.string.weld_pair_done_text)
        notify(context, DONE_NOTIFICATION_ID, base(context)
            .setContentTitle(context.getString(R.string.weld_pair_done_title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .apply {
                if (back != null) {
                    setContentIntent(back)
                    setFullScreenIntent(back, true)
                    addAction(0, context.getString(R.string.weld_pair_back), back)
                }
            })
        val lifecycle = androidx.lifecycle.ProcessLifecycleOwner.get().lifecycle
        lifecycle.addObserver(object : androidx.lifecycle.DefaultLifecycleObserver {
            override fun onStart(owner: androidx.lifecycle.LifecycleOwner) {
                lifecycle.removeObserver(this)
                NotificationManagerCompat.from(context).cancel(DONE_NOTIFICATION_ID)
            }
        })
    }

    @android.annotation.SuppressLint("MissingPermission") // Checked: areNotificationsEnabled.
    private fun notify(context: Context, builder: NotificationCompat.Builder) = notify(context, NOTIFICATION_ID, builder)

    @android.annotation.SuppressLint("MissingPermission") // Checked: areNotificationsEnabled.
    private fun notify(context: Context, id: Int, builder: NotificationCompat.Builder) {
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) {
            Log.w(TAG, "Notifications are off: can't ask for the pairing code")
            return
        }
        manager.notify(id, builder.build())
    }
}

/** Receives the code typed into the pairing notification, or its Cancel. */
class WeldPairingReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            WeldPairing.ACTION_CANCEL -> WeldPairing.stop(context)
            WeldPairing.ACTION_CODE -> {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
                val code = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(WeldPairing.KEY_CODE)?.toString()
                if (!code.isNullOrBlank()) WeldPairing.onCodeEntered(context, code)
            }
        }
    }
}
