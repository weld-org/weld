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
import androidx.preference.PreferenceScreen
import androidx.preference.SwitchPreference
import org.kde.kdeconnect_tp.R

/**
 * Weld's own entries appended to upstream's SettingsFragment - kept here, behind a single hook
 * line there, so upstream changes to their settings list don't conflict with ours.
 */
object WeldSettings {
    private const val KEY_DEVICES_FROM_BOTTOM = "weld_devices_from_bottom"
    private const val KEY_ANIMATIONS = "weld_animations"
    private const val KEY_SHOW_ADDRESS = "weld_devices_show_address"
    private const val KEY_ADDRESS_OWN_LINE = "weld_devices_address_own_line"
    private const val KEY_SECTIONS = "weld_devices_sections"
    private const val KEY_SEARCH_IN_BAR = "weld_search_in_bar"

    /** The search as a round button in the middle of the bottom bar, instead of the toolbar's
     * magnifier on each page. */
    fun isSearchInBar(context: Context): Boolean =
        PreferenceManager.getDefaultSharedPreferences(context).getBoolean(KEY_SEARCH_IN_BAR, false)

    /** Devices page: section headings (Pinned, Connected, ...) over the groups of devices. */
    fun isDeviceSectionsShown(context: Context): Boolean =
        PreferenceManager.getDefaultSharedPreferences(context).getBoolean(KEY_SECTIONS, true)

    /** Page transitions between Weld's pages (see WeldBottomNav.animate). */
    fun isAnimationsEnabled(context: Context): Boolean =
        PreferenceManager.getDefaultSharedPreferences(context).getBoolean(KEY_ANIMATIONS, true)

    /** Devices page rows: whether they show each device's IP address at all (off: a cleaner list;
     * the address is still on the device's own page). */
    fun isAddressShown(context: Context): Boolean =
        PreferenceManager.getDefaultSharedPreferences(context).getBoolean(KEY_SHOW_ADDRESS, false)

    /** Devices page rows, when [isAddressShown]: the address on a third line of its own instead
     * of after the state. */
    fun isAddressOnOwnLine(context: Context): Boolean =
        PreferenceManager.getDefaultSharedPreferences(context).getBoolean(KEY_ADDRESS_OWN_LINE, false)

    /** Devices page layout: devices stacked up from the bottom instead of listed from the top. */
    fun isDevicesFromBottom(context: Context): Boolean =
        PreferenceManager.getDefaultSharedPreferences(context).getBoolean(KEY_DEVICES_FROM_BOTTOM, false)

    /** Called once upstream's rows are on [screen]: adds Weld's, and in the Weld design drops
     * upstream's "More settings" note - a non-tappable hint pointing to per-device settings, which
     * Weld's device page shows directly. The classic design keeps it. */
    fun addTo(fragment: Fragment, screen: PreferenceScreen) {
        val context = fragment.requireContext()
        // Only where Weld's own device page is used (the bottom bar), so not on tablets either.
        if (WeldBottomNav.isEnabled(context)) {
            val moreSettings = context.getString(R.string.settings_more_settings_title)
            (0 until screen.preferenceCount).map(screen::getPreference)
                .firstOrNull { !it.isSelectable && it.title == moreSettings }
                ?.let(screen::removePreference)
        }
        preferences(fragment).forEach(screen::addPreference)
        // The toolbar's search button - once the page is shown (the search itself builds this
        // page's settings without ever showing it, see WeldSearchDialog).
        fragment.viewLifecycleOwnerLiveData.observe(fragment) { owner ->
            owner ?: return@observe
            fragment.requireActivity().addMenuProvider(
                object : androidx.core.view.MenuProvider {
                    override fun onCreateMenu(menu: android.view.Menu, menuInflater: android.view.MenuInflater) =
                        WeldSearch.addMenuItem(menu, fragment.requireActivity())
                    override fun onMenuItemSelected(menuItem: android.view.MenuItem) = false
                },
                owner,
            )
        }
    }

    private fun preferences(fragment: Fragment): List<Preference> {
        val context = fragment.requireContext()
        val devicesFromBottom = SwitchPreference(context).apply {
            key = KEY_DEVICES_FROM_BOTTOM
            setDefaultValue(false)
            setTitle(R.string.settings_devices_from_bottom_title)
            setSummary(R.string.settings_devices_from_bottom_summary)
        }
        val sections = SwitchPreference(context).apply {
            key = KEY_SECTIONS
            setDefaultValue(true)
            setTitle(R.string.settings_device_sections_title)
            setSummary(R.string.settings_device_sections_summary)
        }
        val showAddress = SwitchPreference(context).apply {
            key = KEY_SHOW_ADDRESS
            setDefaultValue(false)
            setTitle(R.string.settings_show_address_title)
            setSummary(R.string.settings_show_address_summary)
        }
        val addressOwnLine = SwitchPreference(context).apply {
            key = KEY_ADDRESS_OWN_LINE
            setDefaultValue(false)
            setTitle(R.string.settings_address_own_line_title)
            setSummary(R.string.settings_address_own_line_summary)
            // Only means something while addresses are shown: greyed out otherwise. Done by hand
            // rather than with setDependency, which needs the finished screen upstream sets later.
            isEnabled = isAddressShown(context)
        }
        showAddress.setOnPreferenceChangeListener { _, newValue ->
            addressOwnLine.isEnabled = newValue as Boolean
            true
        }
        if (!WeldBottomNav.isPhoneLayout(context)) {
            return listOf(devicesFromBottom, sections, showAddress, addressOwnLine)
        }
        return buildList {
            add(devicesFromBottom)
            add(sections)
            add(showAddress)
            add(addressOwnLine)
            // Both only exist with the bottom bar, not in the classic design.
            if (!WeldBottomNav.isClassicDrawerPreferred(context)) {
                add(SwitchPreference(context).apply {
                    key = KEY_SEARCH_IN_BAR
                    setDefaultValue(false)
                    setTitle(R.string.settings_search_in_bar_title)
                    setSummary(R.string.settings_search_in_bar_summary)
                    setOnPreferenceChangeListener { _, _ ->
                        // After the value is saved, so the bar reads the new one.
                        fragment.view?.post { WeldBottomNav.of(fragment.activity)?.searchPlacementChanged() }
                        true
                    }
                })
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
