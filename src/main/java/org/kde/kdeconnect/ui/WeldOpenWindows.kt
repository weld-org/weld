/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */
package org.kde.kdeconnect.ui

import android.app.Activity
import android.os.Build
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.view.inspector.WindowInspector
import androidx.activity.findViewTreeOnBackPressedDispatcherOwner

/**
 * Weld: the windows an activity has open over its own - dialogs (Weld's, upstream's, Compose's),
 * menus, pop-ups. They belong to the activity, not to the page that opened them, so a page
 * switched away by an intent (eg. the tile's long-press opening the Devices page) would leave
 * them showing over the new page.
 */
object WeldOpenWindows {

    /** Closes them all, each as Back would, so whoever opened it hears it closed. */
    fun closeAll(activity: Activity) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val own = activity.window.peekDecorView() ?: return
        val ownToken = (own.layoutParams as? WindowManager.LayoutParams)?.token
        val owned = mutableSetOf(own.windowToken, ownToken).apply { remove(null) }
        // Newest last: close from the top, and take in windows opened over the ones found
        // (a menu inside a dialog).
        val mine = WindowInspector.getGlobalWindowViews().filter { root ->
            root !== own && ((root.layoutParams as? WindowManager.LayoutParams)?.token in owned).also {
                if (it) root.windowToken?.let(owned::add)
            }
        }
        for (root in mine.asReversed()) {
            if (!root.isAttachedToWindow) continue
            // AndroidX dialogs (Compose's, Material's sheets, AppCompat's) take Back through
            // their dispatcher: what a real Back does, predictive back included, which a key
            // can't reach. Never the activity's own: that would be Back on the page beneath.
            val back = root.findViewTreeOnBackPressedDispatcherOwner()?.takeIf { it !== activity }
            if (back != null) {
                back.onBackPressedDispatcher.onBackPressed()
            } else {
                press(root, KeyEvent.KEYCODE_ESCAPE)
                if (root.isAttachedToWindow) press(root, KeyEvent.KEYCODE_BACK)
            }
        }
    }

    private fun press(root: View, code: Int) {
        val now = SystemClock.uptimeMillis()
        root.dispatchKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0))
        root.dispatchKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, code, 0))
    }
}
