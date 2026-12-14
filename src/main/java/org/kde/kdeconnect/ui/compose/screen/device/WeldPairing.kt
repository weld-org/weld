/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */

package org.kde.kdeconnect.ui.compose.screen.device

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import org.kde.kdeconnect.Device
import org.kde.kdeconnect.PairingHandler
import org.kde.kdeconnect_tp.R

/**
 * Pairing from Weld's screens (the Devices page's row button, a device's own page), with the same
 * feedback everywhere: a message when the request goes out, and one when it ends - paired, failed
 * (with upstream's reason, eg. "Timed out" after its 30 s), or cancelled. The pairing itself is
 * upstream's [Device.requestPairing]; this only reports on it.
 */
object WeldPairing {

    /** When each device's last request failed (not one cancelled here), in uptime ms: its pair
     * button shows a red "!" for a moment after (see [recentlyFailed]). */
    private val failedAt = androidx.compose.runtime.mutableStateMapOf<String, Long>()

    /** How long a failed request's mark stays on the device's pair button. */
    const val FAILED_MARK_MS = 3500L

    /** Whether [deviceId]'s last pairing request failed in the last few seconds - true right
     * after, turning false by itself once the mark has been up long enough. */
    @androidx.compose.runtime.Composable
    fun recentlyFailed(deviceId: String): Boolean {
        val at = failedAt[deviceId]
        var shown by androidx.compose.runtime.remember(at) {
            androidx.compose.runtime.mutableStateOf(at != null && SystemClock.uptimeMillis() - at < FAILED_MARK_MS)
        }
        androidx.compose.runtime.LaunchedEffect(at) {
            if (at == null) return@LaunchedEffect
            val left = FAILED_MARK_MS - (SystemClock.uptimeMillis() - at)
            if (left > 0) kotlinx.coroutines.delay(left)
            shown = false
        }
        return shown
    }

    /** When each device's request was last withdrawn here ([cancel]): its pair button shows a
     * broken link for a moment (see [recentlyCancelled]). */
    private val cancelledAt = androidx.compose.runtime.mutableStateMapOf<String, Long>()

    /** How long a withdrawn request's mark stays on the device's pair button. */
    const val CANCELLED_MARK_MS = 1600L

    /** Whether this phone withdrew its request to [deviceId] in the last moment. */
    @androidx.compose.runtime.Composable
    fun recentlyCancelled(deviceId: String): Boolean {
        val at = cancelledAt[deviceId]
        var shown by androidx.compose.runtime.remember(at) {
            androidx.compose.runtime.mutableStateOf(at != null && SystemClock.uptimeMillis() - at < CANCELLED_MARK_MS)
        }
        androidx.compose.runtime.LaunchedEffect(at) {
            if (at == null) return@LaunchedEffect
            val left = CANCELLED_MARK_MS - (SystemClock.uptimeMillis() - at)
            if (left > 0) kotlinx.coroutines.delay(left)
            shown = false
        }
        return shown
    }

    /** Devices whose request was cancelled through [cancel], which says so itself: the request's
     * own callback then stays quiet, rather than saying it again on whichever page sent it. */
    private val cancelledHere = mutableSetOf<String>()

    /**
     * Withdraws this phone's pending request to [device] (tapping its pair button again while it
     * waits, or Cancel on its page): the other device's prompt goes away (upstream's
     * [Device.cancelPairing]), and [onMessage] says it was cancelled.
     */
    fun cancel(
        context: Context,
        device: Device,
        haptics: androidx.compose.ui.hapticfeedback.HapticFeedback? = null,
        onMessage: (String) -> Unit,
    ) {
        if (device.pairStatus != PairingHandler.PairState.Requested) return
        cancelledHere += device.deviceId
        cancelledAt[device.deviceId] = SystemClock.uptimeMillis()
        haptics?.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.ToggleOff)
        device.cancelPairing()
        onMessage(context.getString(R.string.weld_device_toast_pairing_canceled, device.name))
    }

    /** Sends a pairing request (or accepts the other device's, if it asked first). */
    /** [haptics], when given: how the request ends is felt too - a confirmation once paired, a
     * rejection when it failed or was turned down. */
    fun request(
        context: Context,
        device: Device,
        haptics: androidx.compose.ui.hapticfeedback.HapticFeedback? = null,
        onMessage: (String) -> Unit,
    ) {
        // Already waiting: a second request would only stack up a second set of messages.
        if (device.pairStatus == PairingHandler.PairState.Requested) {
            onMessage(context.getString(R.string.weld_device_toast_pairing, device.name))
            return
        }
        // A new try clears the last one's mark.
        failedAt.remove(device.deviceId)
        cancelledHere.remove(device.deviceId)
        val accepting = device.pairStatus == PairingHandler.PairState.RequestedByPeer
        val main = Handler(Looper.getMainLooper())
        device.addPairingCallback(object : PairingHandler.PairingCallback {
            override fun incomingPairRequest() = Unit
            override fun unpaired(device: Device) = Unit
            override fun pairingSuccessful() {
                device.removePairingCallback(this)
                main.post {
                    haptics?.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.Confirm)
                    onMessage(context.getString(R.string.weld_device_toast_paired, device.name))
                }
            }
            override fun pairingFailed(error: String) {
                device.removePairingCallback(this)
                main.post {
                    // Cancelled through cancel(), which has said so already.
                    if (cancelledHere.remove(device.deviceId) && isOwnCancel(context, error)) return@post
                    // Cancelling it here is no failure to feel.
                    if (!isOwnCancel(context, error)) {
                        failedAt[device.deviceId] = SystemClock.uptimeMillis()
                        haptics?.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.Reject)
                    }
                    onMessage(failureMessage(context, device, error))
                }
            }
        })
        device.requestPairing()
        // Only if it actually went out - unreachable fails at once, and accepting needs no "sent".
        if (!accepting && device.pairStatus == PairingHandler.PairState.Requested) {
            onMessage(context.getString(R.string.weld_device_toast_pairing, device.name))
        }
    }

    /** Whether [error] is upstream's reason for a pairing this phone's user cancelled themselves -
     * not a failure worth showing as one. */
    fun isOwnCancel(context: Context, error: String): Boolean =
        error == context.getString(R.string.error_canceled_by_user)

    private fun failureMessage(context: Context, device: Device, error: String): String =
        if (isOwnCancel(context, error)) {
            context.getString(R.string.weld_device_toast_pairing_canceled, device.name)
        } else {
            context.getString(R.string.weld_device_toast_pairing_failed, device.name, error)
        }
}
