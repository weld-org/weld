/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */

package org.kde.kdeconnect.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback

/**
 * A quick look from the Auto Clipboard Sync tile: when long-pressing the tile is what started
 * the app's window (it wasn't already open), leaving it - Home, the recents gesture, or back -
 * closes that window and takes it out of Recents, so a glance at the Devices page doesn't leave
 * the app lying around. The background service and connections are untouched. Any other way of
 * opening the app (launcher, notification, an already-open window) behaves as before, and so
 * does locking the screen while it's shown.
 */
class WeldTileVisit(private val activity: ComponentActivity) {
    private var active = false
        set(value) {
            field = value
            backCallback.isEnabled = value
        }
    private var userLeft = false

    /** Back that would leave the app (Android 12+ only moves the window to the background then).
     * Registered first, so every page's own back handling still comes before it. */
    private val backCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            active = false
            activity.finishAndRemoveTask()
        }
    }

    /** From onCreate. [fromTileLongPress]: this launch is the tile's long-press. */
    fun onCreate(savedInstanceState: Bundle?, fromTileLongPress: Boolean) {
        activity.onBackPressedDispatcher.addCallback(backCallback)
        active = savedInstanceState?.getBoolean(STATE_KEY)
            ?: (fromTileLongPress && activity.isTaskRoot)
    }

    /** Opened again some other way (eg. a notification) while still shown: a normal visit now. */
    fun onNewIntent(fromTileLongPress: Boolean) {
        if (!fromTileLongPress) active = false
    }

    fun onUserLeaveHint() {
        userLeft = true
    }

    fun onStart() {
        userLeft = false
    }

    fun onStop() {
        if (active && !activity.isChangingConfigurations && (userLeft || activity.isFinishing)) {
            active = false
            activity.finishAndRemoveTask()
        }
    }

    fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean(STATE_KEY, active)
    }

    private companion object {
        const val STATE_KEY = "weld_tile_visit"
    }
}
