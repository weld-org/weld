/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */

package org.kde.kdeconnect.ui

import android.content.Context
import androidx.fragment.app.Fragment
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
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
    private const val KEY_ANIMATION_SPEED = "weld_animation_speed"

    /** Where a choice list keeps the value it starts on, for [WeldDialogs.showChoices]. */
    const val EXTRA_DEFAULT_CHOICE = "weld_default_choice"

    /**
     * [pref]'s choices show which one it starts on ([default]): a small "Default" pill in its
     * dialog ([WeldDialogs.showChoices]). The summary under the row says only the value.
     */
    fun markDefaultChoice(pref: androidx.preference.ListPreference, default: String) {
        pref.extras.putString(EXTRA_DEFAULT_CHOICE, default)
        pref.summaryProvider = androidx.preference.ListPreference.SimpleSummaryProvider.getInstance()
    }

    private const val KEY_MESSAGE_TIME = "weld_message_time"
    private const val KEY_SHOW_ADDRESS = "weld_devices_show_address"
    private const val KEY_ADDRESS_OWN_LINE = "weld_devices_address_own_line"
    private const val KEY_SECTIONS = "weld_devices_sections"
    private const val KEY_LIST_SPACING = "weld_devices_spacing"
    private const val KEY_TYPE_ICON = "weld_devices_type_icon"
    private const val KEY_SEARCH_IN_BAR = "weld_search_in_bar"
    const val KEY_RAIL_ON_RIGHT = "weld_rail_on_right"
    private const val KEY_OFFLINE_CLIPBOARD = "weld_offline_clipboard_changeable"
    private const val KEY_SYNC_CARD_COMPACT = "weld_sync_card_compact"
    private const val KEY_SYNC_CARD_TUCKS = "weld_sync_card_tucks_away"

    /** Devices page: the Auto sync card slides away while the list scrolls down, and back on
     * scrolling up, so it never sits over the devices. */
    fun isSyncCardTuckedOnScroll(context: Context): Boolean =
        PreferenceManager.getDefaultSharedPreferences(context).getBoolean(KEY_SYNC_CARD_TUCKS, true)

    /** Devices page: the Auto Clipboard Sync card as a short one-text card ("Auto sync", dot and
     * status running on, two lines at most). */
    fun isSyncCardCompact(context: Context): Boolean =
        PreferenceManager.getDefaultSharedPreferences(context).getBoolean(KEY_SYNC_CARD_COMPACT, false)

    /** Devices page: whether a paired device's clipboard button, while it's offline, changes its
     * sharing for when it's back (default) or only says it's offline. */
    fun isOfflineClipboardChangeable(context: Context): Boolean =
        PreferenceManager.getDefaultSharedPreferences(context).getBoolean(KEY_OFFLINE_CLIPBOARD, true)

    /** The search as a round button in the middle of the bottom bar, instead of the toolbar's
     * magnifier on each page. */
    fun isSearchInBar(context: Context): Boolean =
        PreferenceManager.getDefaultSharedPreferences(context).getBoolean(KEY_SEARCH_IN_BAR, false)

    private const val KEY_SEARCH_HISTORY = "weld_search_history"

    /** The app's search also finds what's in the history (what was shared, events, messages). */
    fun isHistorySearched(context: Context): Boolean =
        PreferenceManager.getDefaultSharedPreferences(context).getBoolean(KEY_SEARCH_HISTORY, true)

    private const val KEY_SEARCH_DRAGGABLE = "weld_search_draggable"
    private const val KEY_SEARCH_LIFT = "weld_search_lift"

    /** The bar's search button can be dragged up and down along the bar. */
    fun isSearchDraggable(context: Context): Boolean =
        PreferenceManager.getDefaultSharedPreferences(context).getBoolean(KEY_SEARCH_DRAGGABLE, true)

    /** Where it was left: 0 in the bar's middle, 1 its centre on the bar's top edge. */
    fun searchLift(context: Context): Float =
        PreferenceManager.getDefaultSharedPreferences(context).getFloat(KEY_SEARCH_LIFT, 0f).coerceIn(0f, 1f)

    fun setSearchLift(context: Context, value: Float) =
        PreferenceManager.getDefaultSharedPreferences(context).edit().putFloat(KEY_SEARCH_LIFT, value).apply()

    /** Sideways and on wide screens: the tabs' rail on the right of the screen instead of the left. */
    fun isRailOnRight(context: Context): Boolean =
        PreferenceManager.getDefaultSharedPreferences(context).getBoolean(KEY_RAIL_ON_RIGHT, false)

    fun setRailOnRight(context: Context, value: Boolean) =
        PreferenceManager.getDefaultSharedPreferences(context).edit().putBoolean(KEY_RAIL_ON_RIGHT, value).apply()

    /** The Devices list's room between its sections and rows: spacious (default) or compact. */
    /** Devices page: where a device's kind (phone, laptop, ...) shows as a small glyph. */
    enum class TypeIcon { LINED_UP, BADGE, AFTER_NAME, BEFORE_NAME, OFF }

    fun deviceTypeIcon(context: Context): TypeIcon =
        PreferenceManager.getDefaultSharedPreferences(context).getString(KEY_TYPE_ICON, null)
            ?.let { runCatching { TypeIcon.valueOf(it) }.getOrNull() } ?: TypeIcon.BADGE

    fun isDeviceListSpacious(context: Context): Boolean =
        PreferenceManager.getDefaultSharedPreferences(context).getString(KEY_LIST_SPACING, SPACING_SPACIOUS) != SPACING_COMPACT

    private const val SPACING_SPACIOUS = "spacious"
    private const val SPACING_COMPACT = "compact"

    fun isDeviceSectionsShown(context: Context): Boolean =
        PreferenceManager.getDefaultSharedPreferences(context).getBoolean(KEY_SECTIONS, true)

    fun setDeviceSectionsShown(context: Context, shown: Boolean) =
        PreferenceManager.getDefaultSharedPreferences(context).edit().putBoolean(KEY_SECTIONS, shown).apply()

    /** Page transitions between Weld's pages (see WeldBottomNav.animate). */
    fun isAnimationsEnabled(context: Context): Boolean =
        PreferenceManager.getDefaultSharedPreferences(context).getBoolean(KEY_ANIMATIONS, true)

    /** How quick Weld's page transitions and the bar's tab highlight are. */
    enum class AnimationSpeed { VERY_FAST, FAST, NORMAL, RELAXED }

    fun animationSpeed(context: Context): AnimationSpeed =
        PreferenceManager.getDefaultSharedPreferences(context).getString(KEY_ANIMATION_SPEED, null)
            ?.let { value -> AnimationSpeed.entries.firstOrNull { it.name == value } }
            ?: AnimationSpeed.VERY_FAST

    /** How long the app's messages (snackbars) stay on screen. */
    enum class MessageTime(val ms: Long) { SHORT(3000), NORMAL(4000), LONG(8000), VERY_LONG(12000) }

    fun messageTime(context: Context): MessageTime =
        PreferenceManager.getDefaultSharedPreferences(context).getString(KEY_MESSAGE_TIME, null)
            ?.let { value -> MessageTime.entries.firstOrNull { it.name == value } }
            ?: MessageTime.NORMAL

    /** How much longer than at Fast a Weld animation takes at the chosen speed - for animations
     * timed in place rather than through the page transitions. */
    fun animationScale(context: Context): Float = when (animationSpeed(context)) {
        AnimationSpeed.VERY_FAST -> 0.65f
        AnimationSpeed.FAST -> 1f
        AnimationSpeed.NORMAL -> 1.35f
        AnimationSpeed.RELAXED -> 1.8f
    }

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
        // Only where Weld's own device page is used (Weld's navigation, not the classic design).
        if (WeldBottomNav.isEnabled(context)) {
            val moreSettings = context.getString(R.string.settings_more_settings_title)
            (0 until screen.preferenceCount).map(screen::getPreference)
                .firstOrNull { !it.isSelectable && it.title == moreSettings }
                ?.let(screen::removePreference)
        }
        val weld = preferences(fragment)
        if (WeldBottomNav.isEnabled(context)) {
            arrangeInGroups(context, screen, weld)
        } else {
            // The classic design keeps upstream's single list, Weld's rows after it.
            weld.forEach { (_, preference) -> screen.addPreference(preference) }
        }
        // The toolbar's search button - once the page is shown (the search itself builds this
        // page's settings without ever showing it, see WeldSearchDialog).
        fragment.viewLifecycleOwnerLiveData.observe(fragment) { owner ->
            owner ?: return@observe
            fragment.requireActivity().addMenuProvider(
                object : androidx.core.view.MenuProvider {
                    override fun onCreateMenu(menu: android.view.Menu, menuInflater: android.view.MenuInflater) {
                        WeldSearch.addMenuItem(menu, fragment.requireActivity())
                        ClipboardDevicesFragment.addHistoryMenuItem(menu, fragment.requireActivity())
                    }
                    override fun onMenuItemSelected(menuItem: android.view.MenuItem) = false
                },
                owner,
                // Only while shown: a page on its way out must not add its buttons next to the new one's.
                androidx.lifecycle.Lifecycle.State.RESUMED,
            )
        }
    }

    /** The Settings page's groups, in page order: each is a card of its own under its title. */
    private enum class Group(val title: Int) {
        PHONE(R.string.weld_settings_group_phone),
        CLIPBOARD(R.string.weld_settings_group_clipboard),
        CONNECTION(R.string.weld_settings_group_connection),
        APPEARANCE(R.string.weld_settings_group_appearance),
        DEVICES_PAGE(R.string.weld_settings_group_devices_page),
        HISTORY(R.string.weld_settings_group_history),
        BACKUP(R.string.weld_settings_group_backup),
        HELP(R.string.weld_settings_group_help),
        // Whatever upstream adds that isn't sorted in below yet.
        MORE(R.string.weld_settings_group_more),
    }

    /** Where each of upstream's rows goes - recognised by key or title, as upstream builds them
     * without a group (SettingsFragment). Anything new lands in [Group.MORE] until sorted here. */
    private fun invalidateTree(view: android.view.View) {
        view.invalidate()
        if (view is android.view.ViewGroup) for (i in 0 until view.childCount) invalidateTree(view.getChildAt(i))
    }

    private fun upstreamGroup(context: Context, preference: Preference): Group {
        val title = preference.title?.toString()
        fun titled(vararg res: Int) = res.any { context.getString(it) == title }
        return when {
            preference.key == org.kde.kdeconnect.helpers.DeviceHelper.KEY_DEVICE_NAME_PREFERENCE -> Group.PHONE
            titled(R.string.setting_persistent_notification_oreo, R.string.setting_persistent_notification) -> Group.PHONE
            preference.key == SettingsFragment.KEY_APP_THEME -> Group.APPEARANCE
            preference.key == SettingsFragment.KEY_BLUETOOTH_ENABLED -> Group.CONNECTION
            titled(R.string.trusted_networks, R.string.custom_device_list) -> Group.CONNECTION
            titled(R.string.settings_export_logs) -> Group.HELP
            else -> Group.MORE
        }
    }

    /** Moves upstream's rows and Weld's into their groups: upstream's first within each group
     * (in their order), then Weld's. */
    private fun arrangeInGroups(context: Context, screen: PreferenceScreen, weld: List<Pair<Group, Preference>>) {
        val upstream = (0 until screen.preferenceCount).map(screen::getPreference)
        screen.removeAll()
        val members = upstream.map { upstreamGroup(context, it) to it } + weld
        Group.entries.forEach { group ->
            val rows = members.filter { it.first == group }.map { it.second }
            if (rows.isEmpty()) return@forEach
            val category = PreferenceCategory(context).apply {
                key = "weld_settings_group_${group.name.lowercase()}"
                setTitle(group.title)
                isIconSpaceReserved = false
            }
            // The group goes on the page first: its rows need it attached to be added.
            screen.addPreference(category)
            rows.forEach {
                // Its place on the flat list doesn't apply here: numbered afresh, in this order.
                it.order = Preference.DEFAULT_ORDER
                category.addPreference(it)
            }
        }
    }

    private fun preferences(fragment: Fragment): List<Pair<Group, Preference>> {
        val context = fragment.requireContext()
        val devicesFromBottom = org.kde.kdeconnect.plugins.clipboard.InfoSwitchPreference(context, null).apply {
            key = KEY_DEVICES_FROM_BOTTOM
            setDefaultValue(false)
            setTitle(R.string.settings_devices_from_bottom_title)
            setSummary(R.string.settings_devices_from_bottom_summary)
            fullDescription = context.getString(R.string.settings_devices_from_bottom_info)
        }
        val sections = org.kde.kdeconnect.plugins.clipboard.InfoSwitchPreference(context, null).apply {
            key = KEY_SECTIONS
            setDefaultValue(true)
            setTitle(R.string.settings_device_sections_title)
            setSummary(R.string.settings_device_sections_summary)
            fullDescription = context.getString(R.string.settings_device_sections_info)
        }
        val spacing = androidx.preference.ListPreference(context).apply {
            key = KEY_LIST_SPACING
            setDefaultValue(SPACING_SPACIOUS)
            setTitle(R.string.settings_device_spacing_title)
            setDialogTitle(R.string.settings_device_spacing_title)
            entries = arrayOf(context.getString(R.string.settings_device_spacing_spacious), context.getString(R.string.settings_device_spacing_compact))
            entryValues = arrayOf(SPACING_SPACIOUS, SPACING_COMPACT)
            markDefaultChoice(this, SPACING_SPACIOUS)
        }
        val typeIcon = androidx.preference.ListPreference(context).apply {
            key = KEY_TYPE_ICON
            setDefaultValue(TypeIcon.BADGE.name)
            setTitle(R.string.settings_type_icon_title)
            setDialogTitle(R.string.settings_type_icon_title)
            entries = arrayOf(
                context.getString(R.string.settings_type_icon_lined_up),
                context.getString(R.string.settings_type_icon_badge),
                context.getString(R.string.settings_type_icon_after),
                context.getString(R.string.settings_type_icon_before),
                context.getString(R.string.settings_type_icon_off),
            )
            entryValues = TypeIcon.entries.map { it.name }.toTypedArray()
            markDefaultChoice(this, TypeIcon.BADGE.name)
        }
        val showAddress = org.kde.kdeconnect.plugins.clipboard.InfoSwitchPreference(context, null).apply {
            key = KEY_SHOW_ADDRESS
            setDefaultValue(false)
            setTitle(R.string.settings_show_address_title)
            setSummary(R.string.settings_show_address_summary)
            fullDescription = context.getString(R.string.settings_show_address_info)
        }
        val addressOwnLine = org.kde.kdeconnect.plugins.clipboard.InfoSwitchPreference(context, null).apply {
            key = KEY_ADDRESS_OWN_LINE
            setDefaultValue(false)
            setTitle(R.string.settings_address_own_line_title)
            setSummary(R.string.settings_address_own_line_summary)
            fullDescription = context.getString(R.string.settings_address_own_line_info)
            // Only means something while addresses are shown: greyed out otherwise. Done by hand
            // rather than with setDependency, which needs the finished screen upstream sets later.
            isEnabled = isAddressShown(context)
        }
        showAddress.setOnPreferenceChangeListener { _, newValue ->
            addressOwnLine.isEnabled = newValue as Boolean
            true
        }
        val offlineClipboard = org.kde.kdeconnect.plugins.clipboard.InfoSwitchPreference(context, null).apply {
            key = KEY_OFFLINE_CLIPBOARD
            setDefaultValue(true)
            setTitle(R.string.settings_offline_clipboard_title)
            setSummary(R.string.settings_offline_clipboard_summary)
            fullDescription = context.getString(R.string.settings_offline_clipboard_info)
        }
        val syncCardCompact = org.kde.kdeconnect.plugins.clipboard.InfoSwitchPreference(context, null).apply {
            key = KEY_SYNC_CARD_COMPACT
            setDefaultValue(false)
            setTitle(R.string.settings_sync_card_compact_title)
            setSummary(R.string.settings_sync_card_compact_summary)
            fullDescription = context.getString(R.string.settings_sync_card_compact_info)
        }
        val syncCardTucks = org.kde.kdeconnect.plugins.clipboard.InfoSwitchPreference(context, null).apply {
            key = KEY_SYNC_CARD_TUCKS
            setDefaultValue(true)
            setTitle(R.string.settings_sync_card_tucks_title)
            setSummary(R.string.settings_sync_card_tucks_summary)
            fullDescription = context.getString(R.string.settings_sync_card_tucks_info)
        }
        val devicesPage = listOf(syncCardCompact, syncCardTucks, devicesFromBottom, sections, spacing, typeIcon, showAddress, addressOwnLine, offlineClipboard).map { Group.DEVICES_PAGE to it }
        // Passwords and other copies apps mark sensitive kept too - off unless chosen; turned off,
        // the ones kept go. Only means something while what was shared is kept.
        val keepSensitive = org.kde.kdeconnect.plugins.clipboard.InfoSwitchPreference(context, null).apply {
            key = org.kde.kdeconnect.WeldMessageLog.KEY_KEEP_SENSITIVE
            setDefaultValue(false)
            setTitle(R.string.settings_history_sensitive_title)
            setSummary(R.string.settings_history_sensitive_summary)
            fullDescription = context.getString(R.string.settings_history_sensitive_info)
            isEnabled = org.kde.kdeconnect.WeldMessageLog.isContentKept(context)
            setOnPreferenceChangeListener { _, newValue ->
                if (newValue == false) org.kde.kdeconnect.WeldMessageLog.forgetSensitive(context)
                true
            }
        }
        return buildList {
            // The phone-wide clipboard options (each device's Clipboard settings link to Auto sync).
            (fragment as? androidx.preference.PreferenceFragmentCompat)?.let { prefs ->
                addAll(org.kde.kdeconnect.plugins.clipboard.ClipboardGlobalSettings.preferences(prefs).map { Group.CLIPBOARD to it })
            }
            // How long the history goes back (a shorter time takes what's older out at once), what
            // it takes on the phone, and clearing it: one row, one dialog.
            add(Group.HISTORY to WeldHistoryKeep.preference(context))
            // What was shared, readable again in the history; turned off, what's kept goes too.
            add(Group.HISTORY to org.kde.kdeconnect.plugins.clipboard.InfoSwitchPreference(context, null).apply {
                key = org.kde.kdeconnect.WeldMessageLog.KEY_KEEP_CONTENT
                setDefaultValue(true)
                setTitle(R.string.settings_history_content_title)
                setSummary(R.string.settings_history_content_summary)
                fullDescription = context.getString(R.string.settings_history_content_info)
                setOnPreferenceChangeListener { _, newValue ->
                    if (newValue == false) org.kde.kdeconnect.WeldMessageLog.forgetContent(context)
                    keepSensitive.isEnabled = newValue as Boolean
                    true
                }
            })
            add(Group.HISTORY to keepSensitive)
            // The app's search going through the history too.
            add(Group.HISTORY to org.kde.kdeconnect.plugins.clipboard.InfoSwitchPreference(context, null).apply {
                key = KEY_SEARCH_HISTORY
                setDefaultValue(true)
                setTitle(R.string.settings_search_history_title)
                setSummary(R.string.settings_search_history_summary)
                fullDescription = context.getString(R.string.settings_search_history_info)
            })
            addAll(devicesPage)
            // Every setting into a file, and back.
            addAll(WeldSettingsBackup.preferences(context).map { Group.BACKUP to it })
            // Both only exist with the bottom bar, not in the classic design.
            if (!WeldBottomNav.isClassicDrawerPreferred(context)) {
                // Moves the bar's search button: greyed out while there is none (by hand, as for
                // the animation speed below).
                val draggable = org.kde.kdeconnect.plugins.clipboard.InfoSwitchPreference(context, null).apply {
                    key = KEY_SEARCH_DRAGGABLE
                    setDefaultValue(true)
                    setTitle(R.string.settings_search_draggable_title)
                    setSummary(R.string.settings_search_draggable_summary)
                    fullDescription = context.getString(R.string.settings_search_draggable_info)
                    isEnabled = isSearchInBar(context)
                    setOnPreferenceChangeListener { _, _ ->
                        fragment.view?.post { WeldBottomNav.of(fragment.activity)?.searchPlacementChanged() }
                        true
                    }
                }
                add(Group.APPEARANCE to org.kde.kdeconnect.plugins.clipboard.InfoSwitchPreference(context, null).apply {
                    key = KEY_SEARCH_IN_BAR
                    setDefaultValue(false)
                    setTitle(R.string.settings_search_in_bar_title)
                    setSummary(R.string.settings_search_in_bar_summary)
                    fullDescription = context.getString(R.string.settings_search_in_bar_info)
                    setOnPreferenceChangeListener { _, newValue ->
                        draggable.isEnabled = newValue as Boolean
                        // After the value is saved, so the bar reads the new one.
                        fragment.view?.post { WeldBottomNav.of(fragment.activity)?.searchPlacementChanged() }
                        true
                    }
                })
                add(Group.APPEARANCE to draggable)
                add(Group.APPEARANCE to org.kde.kdeconnect.plugins.clipboard.InfoSwitchPreference(context, null).apply {
                    key = KEY_RAIL_ON_RIGHT
                    setDefaultValue(false)
                    setTitle(R.string.settings_rail_on_right_title)
                    setSummary(R.string.settings_rail_on_right_summary)
                    fullDescription = context.getString(R.string.settings_rail_on_right_info)
                    setOnPreferenceChangeListener { _, _ ->
                        // After the value is saved, so the rail reads the new one.
                        fragment.view?.post { WeldBottomNav.of(fragment.activity)?.railSideChanged() }
                        true
                    }
                })
                val speed = androidx.preference.ListPreference(context).apply {
                    key = KEY_ANIMATION_SPEED
                    setDefaultValue(AnimationSpeed.VERY_FAST.name)
                    setTitle(R.string.settings_animation_speed_title)
                    setDialogTitle(R.string.settings_animation_speed_title)
                    entries = context.resources.getStringArray(R.array.settings_animation_speed_entries)
                    entryValues = AnimationSpeed.entries.map { it.name }.toTypedArray()
                    markDefaultChoice(this, AnimationSpeed.VERY_FAST.name)
                    // Greyed out while animations are off (by hand, as for the address line above).
                    isEnabled = isAnimationsEnabled(context)
                }
                add(Group.APPEARANCE to org.kde.kdeconnect.plugins.clipboard.InfoSwitchPreference(context, null).apply {
                    key = KEY_ANIMATIONS
                    setDefaultValue(true)
                    setTitle(R.string.settings_animations_title)
                    setSummary(R.string.settings_animations_summary)
                    fullDescription = context.getString(R.string.settings_animations_info)
                    setOnPreferenceChangeListener { _, newValue ->
                        speed.isEnabled = newValue as Boolean
                        true
                    }
                })
                add(Group.APPEARANCE to speed)
            }
            // How strongly taps are felt, or not at all (see WeldHaptics). Choosing one plays it.
            add(Group.APPEARANCE to androidx.preference.ListPreference(context).apply {
                key = WeldHaptics.KEY_LEVEL
                setDefaultValue(WeldHaptics.Level.MEDIUM.name)
                setTitle(R.string.settings_haptics_title)
                setDialogTitle(R.string.settings_haptics_title)
                entries = context.resources.getStringArray(R.array.settings_haptics_entries)
                entryValues = WeldHaptics.Level.entries.map { it.name }.toTypedArray()
                markDefaultChoice(this, WeldHaptics.Level.MEDIUM.name)
                setOnPreferenceChangeListener { _, newValue ->
                    val level = WeldHaptics.Level.valueOf(newValue as String)
                    WeldHaptics.perform(context, WeldHaptics.Kind.TOGGLE_ON, level)
                    true
                }
            })
            // How long messages stay (one with a button, eg. Undo, a little longer).
            add(Group.APPEARANCE to androidx.preference.ListPreference(context).apply {
                key = KEY_MESSAGE_TIME
                setDefaultValue(MessageTime.NORMAL.name)
                setTitle(R.string.settings_message_time_title)
                setDialogTitle(R.string.settings_message_time_title)
                entries = context.resources.getStringArray(R.array.settings_message_time_entries)
                entryValues = MessageTime.entries.map { it.name }.toTypedArray()
                markDefaultChoice(this, MessageTime.NORMAL.name)
            })
            // Depth (shadows under cards, buttons and the toolbar), or a flat, lighter look.
            add(Group.APPEARANCE to org.kde.kdeconnect.plugins.clipboard.InfoSwitchPreference(context, null).apply {
                isPersistent = false
                setTitle(R.string.settings_shadows_title)
                setSummary(R.string.settings_shadows_summary)
                fullDescription = context.getString(R.string.settings_shadows_info)
                isChecked = org.kde.kdeconnect.ui.compose.components.WeldEffects.shadowsEnabled(context)
                setOnPreferenceChangeListener { _, newValue ->
                    org.kde.kdeconnect.ui.compose.components.WeldEffects.setShadows(context, newValue as Boolean)
                    // Compose screens follow by themselves; the settings cards and the toolbar
                    // redraw here.
                    fragment.activity?.window?.decorView?.let { root -> invalidateTree(root) }
                    true
                }
            })
            add(Group.APPEARANCE to org.kde.kdeconnect.plugins.clipboard.InfoSwitchPreference(context, null).apply {
                isPersistent = false
                setTitle(R.string.settings_classic_drawer_title)
                setSummary(R.string.settings_classic_drawer_summary)
                fullDescription = context.getString(R.string.settings_classic_drawer_info)
                isChecked = WeldBottomNav.isClassicDrawerPreferred(context)
                setOnPreferenceChangeListener { _, newValue ->
                    WeldBottomNav.setClassicDrawerPreferred(context, newValue as Boolean)
                    fragment.activity?.recreate()
                    true
                }
            })
            // With the bottom bar, About has no tab of its own - it's reached from here instead.
            if (WeldBottomNav.isEnabled(context)) {
                add(Group.HELP to Preference(context).apply {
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
