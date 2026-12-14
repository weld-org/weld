package org.kde.kdeconnect

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.LocalServerSocket
import android.net.LocalSocket
import android.net.LocalSocketAddress
import android.provider.Settings
import android.util.Log
import kotlin.concurrent.thread

/**
 * Debug-only probes for the built-in starter.
 *
 * Switch Wireless debugging from Weld's own process (needs WRITE_SECURE_SETTINGS):
 *   adb shell am broadcast -n dev.weld.app.debug/org.kde.kdeconnect.WeldProbeReceiver --ei adbWifi 1
 * Connect to the shell-side socket started by [WeldProbeShellMain]:
 *   adb shell am broadcast -n dev.weld.app.debug/org.kde.kdeconnect.WeldProbeReceiver --ez socket true
 */
class WeldProbeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // The tile's / notification's "Send clipboard", for testing it over adb.
        if (intent.getBooleanExtra("manualSend", false)) {
            context.startActivity(org.kde.kdeconnect.plugins.clipboard.ClipboardFloatingActivity.getIntent(context, true))
        }
        if (intent.getBooleanExtra("pairFlow", false) && android.os.Build.VERSION.SDK_INT >= 30) {
            org.kde.kdeconnect.plugins.clipboard.WeldPairing.start(context)
        }
        if (intent.getBooleanExtra("readSettings", false)) {
            for (key in listOf(Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, Settings.Global.ADB_ENABLED, "adb_wifi_enabled")) {
                try {
                    Log.i(TAG, "read $key = ${Settings.Global.getString(context.contentResolver, key)}")
                } catch (t: Throwable) {
                    Log.e(TAG, "read $key failed", t)
                }
            }
        }
        val value = intent.getIntExtra("adbWifi", -1)
        val cr = context.contentResolver
        if (value >= 0) {
            try {
                val ok = Settings.Global.putInt(cr, "adb_wifi_enabled", value)
                Log.i(TAG, "putInt(adb_wifi_enabled, $value) returned $ok")
            } catch (e: Exception) {
                Log.e(TAG, "putInt(adb_wifi_enabled, $value) failed", e)
            }
            Log.i(TAG, "adb_wifi_enabled is now ${Settings.Global.getString(cr, "adb_wifi_enabled")}")
        }
        if (intent.getBooleanExtra("listen", false)) {
            // Reverse direction: Weld listens, the shell side connects.
            thread {
                try {
                    LocalServerSocket(APP_SOCKET_NAME).use { server ->
                        Log.i(TAG, "listen: unix socket ready")
                        server.accept().use { client ->
                            val peer = client.peerCredentials
                            val line = client.inputStream.bufferedReader().readLine()
                            Log.i(TAG, "listen: unix client uid=${peer.uid} said '$line'")
                            client.outputStream.write("hello from app\n".toByteArray())
                        }
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "listen: unix failed", e)
                }
            }
            thread {
                try {
                    java.net.ServerSocket(TCP_PORT, 1, java.net.InetAddress.getByName("127.0.0.1")).use { server ->
                        Log.i(TAG, "listen: tcp ready on $TCP_PORT")
                        server.soTimeout = 30000
                        server.accept().use { client ->
                            val line = client.getInputStream().bufferedReader().readLine()
                            Log.i(TAG, "listen: tcp client said '$line'")
                        }
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "listen: tcp failed", e)
                }
            }
        }
        val pairPort = intent.getIntExtra("pairPort", -1)
        val shellCommand = intent.getStringExtra("shell")
        if (pairPort > 0 || shellCommand != null) {
            val pending = goAsync()
            thread {
                try {
                    val adb = org.kde.kdeconnect.plugins.clipboard.WeldAdb.get(context)
                    if (pairPort > 0) {
                        val code = intent.getStringExtra("code")!!
                        Log.i(TAG, "adb: pair($pairPort) returned ${adb.pairWith(pairPort, code)}")
                    }
                    if (shellCommand != null) {
                        Log.i(TAG, "adb: connect returned ${adb.connectToSelf(15000)}")
                        Log.i(TAG, "adb: shell output: ${adb.shell(shellCommand).trim()}")
                    }
                } catch (e: Throwable) {
                    Log.e(TAG, "adb: failed", e)
                } finally {
                    pending.finish()
                }
            }
        }
        if (intent.getBooleanExtra("builtin", false)) {
            val pending = goAsync()
            org.kde.kdeconnect.plugins.clipboard.BuiltInClipboardMonitor.connectOrStartAsync(context) { result ->
                when (result) {
                    is org.kde.kdeconnect.plugins.clipboard.BuiltInClipboardMonitor.Result.Ready -> {
                        Log.i(TAG, "builtin: ready")
                        probeMonitor?.close()
                        probeMonitor = result.monitor
                        result.monitor.onDisconnected = { Log.i(TAG, "builtin: disconnected") }
                        result.monitor.start(object : org.kde.kdeconnect.plugins.clipboard.IClipboardMonitorCallback.Stub() {
                            override fun onClipboardChanged(clip: android.content.ClipData?) {
                                Log.i(TAG, "builtin: clipboard changed: '${clip?.getItemAt(0)?.text}'")
                            }
                        }, true)
                    }
                    is org.kde.kdeconnect.plugins.clipboard.BuiltInClipboardMonitor.Result.Failed ->
                        Log.i(TAG, "builtin: failed ${result.why}")
                }
                pending.finish()
            }
        }
        if (intent.getBooleanExtra("tcpConnect", false)) {
            val pending = goAsync()
            thread {
                try {
                    java.net.Socket("127.0.0.1", TCP_PORT).use { socket ->
                        socket.getOutputStream().write("hello from app over tcp\n".toByteArray())
                        val reply = socket.getInputStream().bufferedReader().readLine()
                        Log.i(TAG, "tcpConnect: reply '$reply'")
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "tcpConnect: failed", e)
                } finally {
                    pending.finish()
                }
            }
        }
        if (intent.getBooleanExtra("socket", false)) {
            val pending = goAsync()
            thread {
                try {
                    LocalSocket().use { socket ->
                        socket.connect(LocalSocketAddress(SOCKET_NAME, LocalSocketAddress.Namespace.ABSTRACT))
                        val peer = socket.peerCredentials
                        socket.outputStream.write("hello from app\n".toByteArray())
                        val reply = socket.inputStream.bufferedReader().readLine()
                        Log.i(TAG, "socket: connected, peer uid=${peer.uid} pid=${peer.pid}, reply='$reply'")
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "socket: connect failed", e)
                } finally {
                    pending.finish()
                }
            }
        }
    }

    companion object {
        const val TAG = "WeldProbe"
        const val SOCKET_NAME = "weld_probe"
        const val APP_SOCKET_NAME = "weld_probe_app"
        const val TCP_PORT = 38123
        @Volatile var probeMonitor: org.kde.kdeconnect.plugins.clipboard.BuiltInClipboardMonitor? = null
    }
}

/**
 * Shell side of the socket probe, started with app_process from Weld's APK:
 *   adb shell 'CLASSPATH=$(pm path dev.weld.app.debug | cut -d: -f2) app_process /system/bin org.kde.kdeconnect.WeldProbeShellMain'
 */
object WeldProbeShellMain {
    @JvmStatic
    fun main(args: Array<String>) {
        println("shell probe: uid=${android.os.Process.myUid()}")
        if (args.firstOrNull() == "connect") {
            try {
                LocalSocket().use { socket ->
                    socket.connect(LocalSocketAddress(WeldProbeReceiver.APP_SOCKET_NAME, LocalSocketAddress.Namespace.ABSTRACT))
                    println("shell probe: unix connected, app uid=${socket.peerCredentials.uid}")
                    socket.outputStream.write("hello from shell\n".toByteArray())
                    println("shell probe: unix reply '${socket.inputStream.bufferedReader().readLine()}'")
                }
            } catch (e: Exception) {
                println("shell probe: unix connect failed: $e")
            }
            try {
                java.net.Socket("127.0.0.1", WeldProbeReceiver.TCP_PORT).use { socket ->
                    socket.getOutputStream().write("hello over tcp\n".toByteArray())
                    println("shell probe: tcp connected")
                }
            } catch (e: Exception) {
                println("shell probe: tcp connect failed: $e")
            }
            return
        }
        if (args.firstOrNull() == "tcpListen") {
            java.net.ServerSocket(WeldProbeReceiver.TCP_PORT, 1, java.net.InetAddress.getByName("127.0.0.1")).use { server ->
                println("shell probe: tcp listening")
                server.accept().use { client ->
                    val line = client.getInputStream().bufferedReader().readLine()
                    println("shell probe: tcp client said '$line'")
                    client.getOutputStream().write("hello from shell over tcp\n".toByteArray())
                    client.getOutputStream().flush()
                }
            }
            return
        }
        LocalServerSocket(WeldProbeReceiver.SOCKET_NAME).use { server ->
            println("shell probe: listening")
            server.accept().use { client ->
                val peer = client.peerCredentials
                val line = client.inputStream.bufferedReader().readLine()
                println("shell probe: client uid=${peer.uid} said '$line'")
                client.outputStream.write("hello from shell uid ${android.os.Process.myUid()}\n".toByteArray())
                client.outputStream.flush()
            }
        }
    }
}
