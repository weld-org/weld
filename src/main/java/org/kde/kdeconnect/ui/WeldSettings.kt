/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */

package org.kde.kdeconnect.ui

import android.content.Context
import androidx.fragment.app.Fragment
import androidx.preference.Preference
import androidx.preference.PreferenceManager
import androidx.preference.SwitchPreference
import org.kde.kdeconnect_tp.R

/**
 * Weld's own entries appended to upstream's SettingsFragment - kept here, behind a single hook
 * line there, so upstream changes to their settings list don't conflict with ours.
 */
object WeldSettings {
    private const val KEY_DEVICES_FROM_BOTTOM = "weld_devices_from_bottom"
    private const val KEY_ANIMATIONS = "weld_animations"

    /** Page transitions between Weld's pages (see WeldBottomNav.animate). */
    fun isAnimationsEnabled(context: Context): Boolean =
        PreferenceManager.getDefaultSharedPreferences(context).getBoolean(KEY_ANIMATIONS, true)

    /** Devices page layout: devices stacked up from the bottom instead of listed from the top. */
    fun isDevicesFromBottom(context: Context): Boolean =
        PreferenceManager.getDefaultSharedPreferences(context).getBoolean(KEY_DEVICES_FROM_BOTTOM, false)

    fun preferences(fragment: Fragment): List<Preference> {
        val context = fragment.requireContext()
        val devicesFromBottom = SwitchPreference(context).apply {
            key = KEY_DEVICES_FROM_BOTTOM
            setDefaultValue(false)
            setTitle(R.string.settings_devices_from_bottom_title)
            setSummary(R.string.settings_devices_from_bottom_summary)
        }
        if (!WeldBottomNav.isPhoneLayout(context)) return listOf(devicesFromBottom)
        return buildList {
            add(devicesFromBottom)
            // Transitions are between the bottom bar's pages, which the classic design doesn't use.
            if (!WeldBottomNav.isClassicDrawerPreferred(context)) {
                add(SwitchPreference(context).apply {
                    key = KEY_ANIMATIONS
                    setDefaultValue(true)
                    setTitle(R.string.settings_animations_title)
                    setSummary(R.string.settings_animations_summary)
                })
            }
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
