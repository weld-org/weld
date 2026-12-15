/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */

package org.kde.kdeconnect.ui.compose.screen.clipboard

import android.content.Context
import androidx.compose.runtime.mutableStateMapOf
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import org.json.JSONObject

/**
 * Nicknames for the addresses added by IP, Weld's own: upstream's list (kept as it is) holds the
 * addresses only. Keyed by the address as saved. A removed address keeps its nickname, so Undo
 * brings both back; one that's edited takes it along.
 */
object WeldHostNames {
    private const val KEY = "weld_host_nicknames"
    private val names = mutableStateMapOf<String, String>()
    private var loaded = false

    private fun load(context: Context) {
        if (loaded) return
        loaded = true
        val json = PreferenceManager.getDefaultSharedPreferences(context).getString(KEY, null) ?: return
        runCatching {
            val o = JSONObject(json)
            o.keys().forEach { names[it] = o.getString(it) }
        }
    }

    fun get(context: Context, host: String): String? {
        load(context)
        return names[host]
    }

    /** [name] blank: none. [old]: the address it was under before an edit, let go. */
    fun set(context: Context, host: String, name: String?, old: String? = null) {
        load(context)
        if (old != null && old != host) names.remove(old)
        val clean = name?.trim().orEmpty()
        if (clean.isEmpty()) names.remove(host) else names[host] = clean
        PreferenceManager.getDefaultSharedPreferences(context).edit {
            putString(KEY, JSONObject(names.toMap()).toString())
        }
    }
}
