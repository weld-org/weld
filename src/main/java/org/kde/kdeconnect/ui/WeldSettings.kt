/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */

package org.kde.kdeconnect.ui

import androidx.fragment.app.Fragment
import androidx.preference.Preference
import androidx.preference.SwitchPreference
import org.kde.kdeconnect_tp.R

/**
 * Weld's own entries appended to upstream's SettingsFragment - kept here, behind a single hook
 * line there, so upstream changes to their settings list don't conflict with ours.
 */
object WeldSettings {
    fun preferences(fragment: Fragment): List<Preference> {
        val context = fragment.requireContext()
        if (!WeldBottomNav.isPhoneLayout(context)) return emptyList()
        return buildList {
            add(SwitchPreference(context).apply {
                isPersistent = false
                setTitle(R.string.settings_classic_drawer_title)
                setSummary(R.string.settings_classic_drawer_summary)
                isChecked = WeldBottomNav.isClassicDrawerPreferred(context)
                setOnPreferenceChangeListener { _, newValue ->
                    WeldBottomNav.setClassicDrawerPreferred(context, newValue as Boolean)
                    fragment.activity?.recreate()
                    true
                }
            })
            // With the bottom bar, About has no tab of its own - it's reached from here instead.
            if (WeldBottomNav.isEnabled(context)) {
                add(Preference(context).apply {
                    isPersistent = false
                    setTitle(R.string.about)
                    setOnPreferenceClickListener {
                        (fragment.activity as? MainActivity)?.openAbout()
                        true
                    }
                })
            }
        }
    }
}
