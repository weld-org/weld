/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */

package org.kde.kdeconnect

import android.content.Context
import android.util.Log
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.net.ConnectException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException

/**
 * Weld: the last network address each paired device was connected at, so a device that isn't
 * reachable right now can still show where it was last seen, and be checked there. Upstream only
 * knows a device's address while it's connected. Recorded from Device.addLink.
 */
object WeldDeviceAddresses {
    private const val PREFS = "weld_device_addresses"

    private const val CONNECTED_AT = "connected_at_"

    fun remember(context: Context, deviceId: String, address: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            putString(deviceId, address)
            putLong(CONNECTED_AT + deviceId, System.currentTimeMillis())
        }
    }

    /** When it last connected (0 if never seen by this version); for sorting by "last connected". */
    fun lastConnectedAt(context: Context, deviceId: String): Long =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(CONNECTED_AT + deviceId, 0L)

    fun lastKnown(context: Context, deviceId: String): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(deviceId, null)

    /**
     * Where the identity packet also goes, besides the broadcast: each paired device that isn't
     * connected, at its last known address - the same as upstream's "Add devices by IP", just
     * automatic. A broadcast that gets lost (Wi-Fi drops them more often than direct packets)
     * otherwise leaves the computer unaware of the phone until it searches itself. Only sent on
     * trusted networks (LanLinkProvider calls this in that branch).
     */
    fun unicastTargets(context: Context): List<InetAddress> {
        val addresses = KdeConnect.getInstance().devices.values
            .filter { it.isPaired && !it.isReachable }
            .mapNotNull { lastKnown(context, it.deviceId) }
            .distinct()
            .mapNotNull { runCatching { InetAddress.getByName(it) }.getOrNull() }
        if (addresses.isNotEmpty()) Log.d("KdeClipBridge", "Identity also sent directly to $addresses")
        return addresses
    }
}

/**
 * Weld: "is it there?" for a device that isn't connected - a network search (what upstream's
 * refresh does) plus a direct check of its current or last known address, so the answer can say
 * *why* it isn't connecting instead of just searching again in silence.
 */
object WeldReachability {
    enum class Result {
        /** It connected (again) during the check. */
        CONNECTED,
        /** Something answers on the KDE Connect port there; the connection should follow. */
        ANSWERS,
        /** The computer is there, but nothing answers on the KDE Connect port: not running, or a firewall. */
        HOST_UP,
        /** Nothing answers at that address: off, asleep, or on another network. */
        NO_ANSWER,
        /** No address known to check; only the network search ran. */
        NO_ADDRESS,
    }

    // KDE Connect listens on the first free TCP port from 1716 (up to 1764; in practice one of the first).
    private val PORTS = 1716..1720
    private const val TIMEOUT_MS = 1200
    // The search takes a moment to bring a connection up; the result waits at least this long.
    private const val MIN_DURATION_MS = 2000L

    /** Call from the main thread; does its network work in the background. */
    suspend fun check(context: Context, device: Device): Pair<Result, String?> {
        BackgroundService.ForceRefreshConnections(context.applicationContext)
        val address = device.lanAddresses.firstOrNull() ?: WeldDeviceAddresses.lastKnown(context, device.deviceId)
        val started = System.currentTimeMillis()
        val probed = if (address == null) null else withContext(Dispatchers.IO) { probe(address) }
        delay((MIN_DURATION_MS - (System.currentTimeMillis() - started)).coerceAtLeast(0))
        val result = when {
            device.isReachable -> Result.CONNECTED
            probed == null -> Result.NO_ADDRESS
            else -> probed
        }
        Log.d("KdeClipBridge", "Reachability of ${device.name} at $address: $result")
        return result to address
    }

    private fun probe(address: String): Result {
        var refused = false
        for (port in PORTS) {
            try {
                Socket().use { it.connect(InetSocketAddress(address, port), TIMEOUT_MS) }
                return Result.ANSWERS
            } catch (e: ConnectException) {
                // Refused means the computer is there, just not listening on this port.
                if (e.message?.contains("ECONNREFUSED") == true) refused = true else break
            } catch (_: SocketTimeoutException) {
                break // Nothing comes back at all: the other ports won't either.
            } catch (_: Exception) {
                break
            }
        }
        val hostUp = refused || try {
            InetAddress.getByName(address).isReachable(TIMEOUT_MS)
        } catch (_: Exception) {
            false
        }
        return if (hostUp) Result.HOST_UP else Result.NO_ANSWER
    }

    fun message(context: Context, device: Device, result: Pair<Result, String?>): String {
        val (outcome, address) = result
        return when (outcome) {
            Result.CONNECTED -> context.getString(org.kde.kdeconnect_tp.R.string.weld_reach_connected, device.name)
            Result.ANSWERS -> context.getString(org.kde.kdeconnect_tp.R.string.weld_reach_answers, device.name, address)
            Result.HOST_UP -> context.getString(org.kde.kdeconnect_tp.R.string.weld_reach_host_up, device.name, address)
            Result.NO_ANSWER -> context.getString(org.kde.kdeconnect_tp.R.string.weld_reach_no_answer, device.name, address)
            Result.NO_ADDRESS -> context.getString(org.kde.kdeconnect_tp.R.string.weld_reach_no_address, device.name)
        }
    }
}
