/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */
package org.kde.kdeconnect.plugins.clipboard

import android.content.ClipData
import android.os.Parcel
import android.util.Base64
import android.util.Log
import org.kde.kdeconnect_tp.BuildConfig
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import kotlin.concurrent.thread

/**
 * The clipboard watcher as its own program, for Weld's built-in starter (no Shizuku): started
 * through Wireless debugging as the shell user with app_process from Weld's own APK, and running
 * the very same [ClipboardMonitorUserService] that Shizuku runs.
 *
 * Android's SELinux rules refuse Unix sockets between an app and the shell in either direction,
 * so the two talk over loopback TCP instead (verified on-device). Any app can reach a loopback
 * port, so the first line must carry the secret Weld generated and passed on the command line,
 * which other apps can't read; anything else is dropped.
 *
 * It outlives Weld's own process (Weld reconnects when it comes back), Wireless debugging (nothing
 * here needs it once started), and Weld updates: starting a new one goes through Wireless
 * debugging, and Android announces every such connection with its "debugging connected"
 * notification - so a running watcher is only replaced when [WATCHER_VERSION] changes, not on
 * every install. Its classes stay readable after an update deletes the APK they came from (the
 * file stays open). It exits when told to, or once Weld is uninstalled.
 *
 * One line per message, either way:
 *   Weld -> here:  AUTH <secret> | START <0|1 directRead> | STOP | STATE <0|1 inFront> <0|1 sharingOff> | DESTROY
 *   here -> Weld:  OK <WATCHER_VERSION> | CLIP <base64 parcel, or - when not read> | HEALTH <bits>
 */
object ClipboardMonitorMain {
    private const val TAG = "KdeClipBridge"
    private const val HEALTH_INTERVAL_MS = 2000L
    private const val INSTALLED_CHECK_MS = 60_000L

    /**
     * Bump on any change to this file or to [ClipboardMonitorUserService]: a watcher reporting
     * another number is replaced by Weld (see BuiltInClipboardMonitor.connect). Not the app's
     * versionCode, which would replace it - and show Android's notification - on every update.
     */
    const val WATCHER_VERSION = 2

    // Lazy: Weld's app process uses decode() below and must not build a watcher of its own.
    private val service by lazy { ClipboardMonitorUserService() }
    @Volatile private var current: Client? = null

    @JvmStatic
    fun main(args: Array<String>) {
        val port = args[0].toInt()
        val secret = args[1]
        val apk = File(args[2])
        Log.i(TAG, "Built-in watcher starting as uid ${android.os.Process.myUid()} on port $port")

        val server = try {
            ServerSocket(port, 4, InetAddress.getByName("127.0.0.1"))
        } catch (t: Throwable) {
            Log.e(TAG, "Built-in watcher can't listen on $port", t)
            return
        }

        thread(isDaemon = true, name = "weld-watcher-health") {
            var lastInstalledCheck = 0L
            while (true) {
                Thread.sleep(HEALTH_INTERVAL_MS)
                // The APK it came from goes on every update, and on uninstall: only the latter ends it.
                val now = android.os.SystemClock.elapsedRealtime()
                if (!apk.exists() && now - lastInstalledCheck > INSTALLED_CHECK_MS) {
                    lastInstalledCheck = now
                    if (!isWeldInstalled()) {
                        Log.i(TAG, "Built-in watcher: Weld was uninstalled, exiting")
                        exit()
                    }
                }
                current?.send("HEALTH ${service.health()}")
            }
        }

        while (true) {
            val socket = server.accept()
            thread(isDaemon = true, name = "weld-watcher-client") { serve(socket, secret) }
        }
    }

    private fun serve(socket: Socket, secret: String) {
        val client = Client(socket)
        try {
            socket.soTimeout = 5000
            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
            val auth = reader.readLine()?.removePrefix("AUTH ")
            if (auth == null || !MessageDigest.isEqual(auth.toByteArray(), secret.toByteArray())) {
                Log.w(TAG, "Built-in watcher: refused a connection without the secret")
                socket.close()
                return
            }
            socket.soTimeout = 0
            // Only one Weld at a time: a new connection replaces the old one.
            current?.close()
            current = client
            client.send("OK $WATCHER_VERSION")
            Log.i(TAG, "Built-in watcher: Weld connected")

            while (true) {
                val line = reader.readLine() ?: break
                val parts = line.split(' ')
                when (parts[0]) {
                    "START" -> service.start(client.callback, parts.getOrNull(1) == "1")
                    "STOP" -> service.stop()
                    "STATE" -> service.setAppState(parts.getOrNull(1) == "1", parts.getOrNull(2) == "1")
                    "DESTROY" -> exit()
                }
            }
        } catch (t: Throwable) {
            Log.d(TAG, "Built-in watcher: connection ended", t)
        } finally {
            client.close()
            if (current === client) {
                current = null
                // Nobody to tell: stop reading until Weld connects again.
                service.stop()
                Log.i(TAG, "Built-in watcher: Weld disconnected, idle")
            }
        }
    }

    private fun isWeldInstalled(): Boolean = try {
        val pm = ProcessBuilder("pm", "path", BuildConfig.APPLICATION_ID).redirectErrorStream(true).start()
        val out = pm.inputStream.bufferedReader().readText()
        pm.waitFor()
        out.contains("package:")
    } catch (_: Throwable) {
        true // Can't tell: keep running rather than stop sync by mistake.
    }

    private fun exit() {
        service.stop()
        System.exit(0)
    }

    private class Client(private val socket: Socket) {
        private val writer = OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8)

        val callback = object : IClipboardMonitorCallback.Stub() {
            override fun onClipboardChanged(clip: ClipData?) {
                send("CLIP ${encode(clip)}")
            }
        }

        @Synchronized
        fun send(line: String) {
            try {
                writer.write(line)
                writer.write("\n")
                writer.flush()
            } catch (_: Throwable) {
                close()
            }
        }

        fun close() {
            try {
                socket.close()
            } catch (_: Throwable) {
            }
        }
    }

    /** ClipData as one line, or "-" when there's none or it can't travel as plain bytes. */
    private fun encode(clip: ClipData?): String {
        if (clip == null) return "-"
        val parcel = Parcel.obtain()
        return try {
            clip.writeToParcel(parcel, 0)
            Base64.encodeToString(parcel.marshall(), Base64.NO_WRAP)
        } catch (t: Throwable) {
            Log.w(TAG, "Built-in watcher: clip can't be sent as is, sending the signal only", t)
            "-"
        } finally {
            parcel.recycle()
        }
    }

    /** The other side of [encode], for Weld's app process. */
    fun decode(text: String): ClipData? {
        if (text == "-") return null
        val parcel = Parcel.obtain()
        return try {
            val bytes = Base64.decode(text, Base64.NO_WRAP)
            parcel.unmarshall(bytes, 0, bytes.size)
            parcel.setDataPosition(0)
            ClipData.CREATOR.createFromParcel(parcel)
        } catch (t: Throwable) {
            Log.w(TAG, "Couldn't read the clip from the built-in watcher", t)
            null
        } finally {
            parcel.recycle()
        }
    }
}
