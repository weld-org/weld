/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */
package org.kde.kdeconnect.plugins.clipboard

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Binder
import android.os.IBinder
import android.util.Log
import androidx.annotation.WorkerThread
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.content.getSystemService
import io.github.muntashirakon.adb.AdbPairingRequiredException
import org.kde.kdeconnect_tp.BuildConfig
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.security.SecureRandom
import java.util.concurrent.Executors
import kotlin.concurrent.thread

/**
 * Weld's side of the built-in watcher ([ClipboardMonitorMain]): stands in for the binder Shizuku
 * hands over, so [ClipboardListener] drives either one the same way.
 */
class BuiltInClipboardMonitor private constructor(
    private val socket: Socket,
    private val reader: BufferedReader,
) : IClipboardMonitorService {

    @Volatile private var callback: IClipboardMonitorCallback? = null
    // Until the watcher reports, assume both ways of noticing copies work, as with Shizuku.
    @Volatile private var lastHealth =
        ClipboardMonitorUserService.HEALTH_LOG_WATCHER or ClipboardMonitorUserService.HEALTH_LISTENER
    @Volatile var isClosed = false
        private set
    /** Called once, from a background thread, when the connection to the watcher ends. */
    @Volatile var onDisconnected: (() -> Unit)? = null

    private val writer = OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8)
    // Sockets can't be written from the main thread, where ClipboardListener calls in from.
    private val sender = Executors.newSingleThreadExecutor()
    private val binder = Binder()

    private fun listen() {
        thread(isDaemon = true, name = "weld-watcher-reader") {
            try {
                while (true) {
                    val line = reader.readLine() ?: break
                    when {
                        line.startsWith("CLIP ") ->
                            callback?.onClipboardChanged(ClipboardMonitorMain.decode(line.substring(5)))
                        line.startsWith("HEALTH ") ->
                            line.substring(7).toIntOrNull()?.let { lastHealth = it }
                    }
                }
            } catch (t: Throwable) {
                Log.d(TAG, "Built-in watcher connection ended", t)
            }
            close()
            onDisconnected?.invoke()
        }
    }

    private fun send(line: String) {
        if (isClosed) return
        sender.execute {
            try {
                writer.write(line)
                writer.write("\n")
                writer.flush()
            } catch (t: Throwable) {
                Log.w(TAG, "Couldn't reach the built-in watcher", t)
                close()
            }
        }
    }

    override fun start(callback: IClipboardMonitorCallback?, directRead: Boolean) {
        this.callback = callback
        send("START ${if (directRead) 1 else 0}")
    }

    override fun stop() = send("STOP")

    override fun health(): Int = lastHealth

    override fun setAppState(appInFront: Boolean, sharingOff: Boolean) =
        send("STATE ${if (appInFront) 1 else 0} ${if (sharingOff) 1 else 0}")

    override fun destroy() = send("DESTROY")

    override fun asBinder(): IBinder = binder

    fun close() {
        isClosed = true
        sender.shutdown()
        try {
            socket.close()
        } catch (_: Throwable) {
        }
    }

    enum class Failure {
        /** Android 10 or older: no Wireless debugging. */
        UNSUPPORTED,
        /** Never paired, or Android forgot Weld. */
        NOT_PAIRED,
        /** Wireless debugging is off and only works on Wi-Fi. */
        NO_WIFI,
        /** Wireless debugging couldn't be switched on or reached. */
        UNREACHABLE,
        /** Reached, but the watcher didn't come up. */
        FAILED,
    }

    sealed class Result {
        class Ready(val monitor: BuiltInClipboardMonitor) : Result()
        class Failed(val why: Failure) : Result()
    }

    companion object {
        private const val TAG = "KdeClipBridge"
        private const val PREFS = "weld_builtin_watcher"
        private const val PREF_PORT = "port"
        private const val PREF_SECRET = "secret"
        private val starting = Executors.newSingleThreadExecutor()

        /** [connectOrStart] off the main thread; [done] runs on that background thread. */
        fun connectOrStartAsync(context: Context, done: (Result) -> Unit) {
            val app = context.applicationContext
            starting.execute { done(connectOrStart(app)) }
        }

        /**
         * Connects to the watcher if it's already running (Weld restarted, or it was started
         * before); otherwise starts it through Wireless debugging - switching that on first if
         * needed, and back off afterwards if it was off, since the watcher doesn't need it once
         * running.
         */
        @WorkerThread
        fun connectOrStart(context: Context): Result {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val storedPort = prefs.getInt(PREF_PORT, 0)
            val storedSecret = prefs.getString(PREF_SECRET, null)
            if (storedPort != 0 && storedSecret != null) {
                connect(storedPort, storedSecret)?.let { return Result.Ready(it) }
            }

            if (!WeldAdb.isSupported()) return Result.Failed(Failure.UNSUPPORTED)
            if (!WeldAdb.hasKey(context)) return Result.Failed(Failure.NOT_PAIRED)

            val wasOn = WeldAdb.isWirelessDebuggingOn(context)
            if (!wasOn) {
                if (!isOnWifi(context)) return Result.Failed(Failure.NO_WIFI)
                if (!WeldAdb.switchWirelessDebuggingOn(context)) return Result.Failed(Failure.UNREACHABLE)
            }
            val adb = WeldAdb.get(context)
            try {
                val connected = try {
                    adb.connectToSelf(CONNECT_TIMEOUT_MS)
                } catch (_: AdbPairingRequiredException) {
                    return Result.Failed(Failure.NOT_PAIRED)
                }
                if (!connected) {
                    return Result.Failed(if (isOnWifi(context)) Failure.UNREACHABLE else Failure.NO_WIFI)
                }
                Log.i(TAG, "Wireless debugging reached, starting the built-in watcher")

                // Lets Weld switch Wireless debugging on by itself next time (eg. after a reboot).
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_SECURE_SETTINGS) != PackageManager.PERMISSION_GRANTED) {
                    adb.shell("pm grant ${BuildConfig.APPLICATION_ID} ${Manifest.permission.WRITE_SECURE_SETTINGS}")
                }

                val random = SecureRandom()
                val port = PORT_MIN + random.nextInt(PORT_RANGE)
                val secret = ByteArray(32).also(random::nextBytes).joinToString("") { "%02x".format(it) }
                adb.shell(startCommand(context, port, secret))
                prefs.edit(commit = true) {
                    putInt(PREF_PORT, port)
                    putString(PREF_SECRET, secret)
                }
                repeat(STARTUP_POLLS) {
                    Thread.sleep(STARTUP_POLL_MS)
                    connect(port, secret)?.let { return Result.Ready(it) }
                }
                Log.w(TAG, "Built-in watcher started but never answered")
                return Result.Failed(Failure.FAILED)
            } catch (t: Throwable) {
                Log.w(TAG, "Starting the built-in watcher failed", t)
                return Result.Failed(Failure.UNREACHABLE)
            } finally {
                try {
                    adb.disconnect()
                } catch (_: Throwable) {
                }
                if (!wasOn) {
                    try {
                        android.provider.Settings.Global.putInt(context.contentResolver, "adb_wifi_enabled", 0)
                    } catch (_: Throwable) {
                    }
                }
            }
        }

        /** Connects and authenticates; null if nothing answers, or it's from another version of Weld. */
        private fun connect(port: Int, secret: String): BuiltInClipboardMonitor? {
            val socket = Socket()
            return try {
                socket.connect(InetSocketAddress(InetAddress.getByName("127.0.0.1"), port), 1000)
                socket.soTimeout = 3000
                val writer = OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8)
                writer.write("AUTH $secret\n")
                writer.flush()
                val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
                val reply = reader.readLine() ?: throw IllegalStateException("no answer")
                val version = reply.removePrefix("OK ").toIntOrNull() ?: throw IllegalStateException("bad answer")
                if (version != BuildConfig.VERSION_CODE) {
                    // Started from an older Weld: replace it with this version's watcher.
                    Log.i(TAG, "Built-in watcher is from version $version, replacing it")
                    writer.write("DESTROY\n")
                    writer.flush()
                    socket.close()
                    return null
                }
                socket.soTimeout = 0
                BuiltInClipboardMonitor(socket, reader).also { it.listen() }
            } catch (_: Throwable) {
                try {
                    socket.close()
                } catch (_: Throwable) {
                }
                null
            }
        }

        private fun startCommand(context: Context, port: Int, secret: String): String {
            val apk = context.applicationInfo.sourceDir
            val name = "${BuildConfig.APPLICATION_ID}:clipmon"
            val main = ClipboardMonitorMain::class.java.name
            // Replaces any earlier watcher; setsid detaches it from this adb session. The shell
            // waits a moment before ending: ending at once took the new process down with it
            // before setsid had run (seen on-device).
            return "for p in \$(pidof $name); do kill \$p; done; " +
                "CLASSPATH='$apk' setsid app_process /system/bin --nice-name=$name $main $port $secret '$apk' " +
                "</dev/null >/dev/null 2>&1 & sleep 1"
        }

        fun isOnWifi(context: Context): Boolean {
            val cm = context.getSystemService<ConnectivityManager>() ?: return false
            val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
            return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
        }

        private const val CONNECT_TIMEOUT_MS = 15_000L
        private const val PORT_MIN = 20_000
        private const val PORT_RANGE = 40_000
        private const val STARTUP_POLLS = 25
        private const val STARTUP_POLL_MS = 200L
    }
}
