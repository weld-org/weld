/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */
package org.kde.kdeconnect.plugins.clipboard

import android.content.Context
import android.view.ViewGroup
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import androidx.preference.Preference
import androidx.preference.PreferenceViewHolder
import org.kde.kdeconnect.ui.compose.KdeTheme
import org.kde.kdeconnect_tp.R

/** A settings row drawn in Compose, for content richer than a title and summary (eg. the Shizuku
 * setup guide). Not tappable as a whole, so it keeps its natural height in the card lists. */
class WeldComposePreference(context: Context, private val content: @Composable () -> Unit) : Preference(context) {
    init {
        layoutResource = R.layout.weld_preference_compose
        isSelectable = false
        isPersistent = false
    }

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        val frame = holder.itemView as ViewGroup
        if (frame.childCount == 0) {
            frame.addView(ComposeView(context).apply { setContent { KdeTheme(context) { content() } } })
        }
    }
}
