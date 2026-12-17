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

    private const val KEY_ABOUT = "weld_settings_about"

    private const val ADDRESSES_HIDDEN = "hidden"
    private const val ADDRESSES_BESIDE = "beside"
    private const val ADDRESSES_OWN_LINE = "own_line"
    private const val KEEP_NOTHING = "nothing"
    private const val KEEP_NOT_SENSITIVE = "not_sensitive"
    private const val KEEP_EVERYTHING = "everything"
    private const val SEARCH_TOOLBAR = "toolbar"
    private const val SEARCH_BAR = "bar"
    private const val SEARCH_BAR_MOVABLE = "bar_movable"
    private const val ANIMATIONS_OFF = "OFF"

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
            // The logs are exported from About, beside Report a problem.
            val exportLogs = context.getString(R.string.settings_export_logs)
            (0 until screen.preferenceCount).map(screen::getPreference)
                .firstOrNull { it.title == exportLogs }
                ?.let(screen::removePreference)
        }
        val weld = preferences(fragment)
        if (WeldBottomNav.isEnabled(context)) {
            when (val group = groupOf(fragment)) {
                null -> arrangeTopLevel(fragment, screen, weld)
                GROUP_ALL -> arrangeInGroups(context, screen, weld)
                else -> arrangeGroup(context, screen, weld, Group.entries.firstOrNull { it.name == group } ?: Group.MORE)
            }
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

    /**
     * The Settings page's groups, in page order. [TOP]'s rows are on Settings itself; every other
     * group is a page of its own, opened from a row on Settings ([summary] under its title).
     */
    private enum class Group(val title: Int, val summary: Int?, val icon: Int?, val onTop: Boolean = false) {
        TOP(R.string.weld_settings_group_phone, null, null, onTop = true),
        CLIPBOARD(R.string.weld_settings_group_clipboard, R.string.weld_settings_group_clipboard_summary, R.drawable.ic_baseline_content_paste_24),
        CONNECTION(R.string.weld_settings_group_connection, R.string.weld_settings_group_connection_summary, R.drawable.ic_wifi),
        DEVICES_PAGE(R.string.weld_settings_group_devices_page, R.string.weld_settings_group_devices_page_summary, R.drawable.ic_weld_devices_24dp),
        APPEARANCE(R.string.weld_settings_group_appearance, R.string.weld_settings_group_appearance_summary, R.drawable.ic_weld_palette_24dp),
        HISTORY(R.string.weld_settings_group_history, R.string.weld_settings_group_history_summary, R.drawable.ic_weld_history_24dp),
        BACKUP(R.string.weld_settings_group_backup, R.string.weld_settings_group_backup_summary, R.drawable.ic_weld_backup_24dp),
        // About and the logs: a card of their own at the end of Settings itself.
        HELP(R.string.weld_settings_group_help, null, null, onTop = true),
        // Whatever upstream adds that isn't sorted in below yet.
        MORE(R.string.weld_settings_group_more, null, R.drawable.ic_settings_24dp),
    }

    /** Where a row goes within its group's page: under the heading (a string) it's put in by
     * [inSection]; rows without one come first, under no heading. */
    private const val EXTRA_SECTION = "weld_settings_section"

    /** The headings in the order they come on a page (each page has some of them). */
    private val SECTION_ORDER = listOf(
        R.string.weld_settings_section_finding,
        R.string.weld_settings_section_background,
        R.string.weld_settings_section_layout,
        R.string.weld_settings_section_each_device,
        R.string.weld_settings_section_look,
        R.string.weld_settings_section_navigation,
        R.string.weld_settings_section_motion,
        R.string.weld_settings_section_backup_file,
    )

    private fun <P : Preference> P.inSection(title: Int): P = apply { extras.putInt(EXTRA_SECTION, title) }

    /** [icon] in the colour of the rows' secondary text, so the icons read as one set. */
    private fun Preference.tintedIcon(icon: Int) {
        val drawable = androidx.core.content.ContextCompat.getDrawable(context, icon)?.mutate() ?: return
        drawable.setTint(com.google.android.material.color.MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurfaceVariant, android.graphics.Color.GRAY))
        this.icon = drawable
    }

    /** Weld's icon as its launcher shows it (both layers, round): debug builds' adaptive icon
     * leaves its background out, so it's drawn from the layers, as About's card does. */
    private fun appIcon(context: Context, sizeDp: Int): android.graphics.drawable.Drawable {
        val px = (sizeDp * context.resources.displayMetrics.density).toInt()
        val bitmap = android.graphics.Bitmap.createBitmap(px, px, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        canvas.clipPath(android.graphics.Path().apply { addCircle(px / 2f, px / 2f, px / 2f, android.graphics.Path.Direction.CW) })
        // The layers are 108dp with the mark in their middle 72dp: drawn 1.5 times larger, cut to the circle.
        val layer = (px * 1.5f).toInt()
        val offset = (px - layer) / 2
        listOf(R.drawable.ic_launcher_background, R.drawable.ic_launcher_foreground).forEach { res ->
            androidx.core.content.ContextCompat.getDrawable(context, res)?.apply {
                setBounds(offset, offset, offset + layer, offset + layer)
                draw(canvas)
            }
        }
        return android.graphics.drawable.BitmapDrawable(context.resources, bitmap)
    }

    /** Settings' argument naming the group a page shows (see [groupPage]); none: the top level. */
    private const val ARG_GROUP = "weld_settings_group"

    /** Every group's rows under its heading, on one list: what the search looks through. */
    private const val GROUP_ALL = "ALL"

    private fun groupOf(fragment: Fragment): String? = fragment.arguments?.getString(ARG_GROUP)

    /** The Settings page showing only [group]'s rows (a name of [Group]); null for the top level. */
    fun groupPage(group: String?): SettingsFragment = SettingsFragment().apply {
        if (group != null) arguments = android.os.Bundle().apply { putString(ARG_GROUP, group) }
    }

    /** Opens Settings on its History page (from the history's own summary line). Returns false
     * when there's no bottom bar to do it with (the classic design). */
    fun openHistorySettings(activity: android.app.Activity?): Boolean {
        val bar = WeldBottomNav.of(activity as? androidx.fragment.app.FragmentActivity) ?: return false
        bar.showSettingsGroupNext(Group.HISTORY.name)
        return bar.backToSettings()
    }

    /** Settings with every row, each under its group's heading, for the search to read. */
    fun allSettingsPage(): SettingsFragment = groupPage(GROUP_ALL)

    /** Whether [fragment] is one group's page of Settings (not its top level). */
    fun isGroupPage(fragment: Fragment?): Boolean =
        fragment is SettingsFragment && groupOf(fragment).let { it != null && it != GROUP_ALL }

    /** The group [fragment] shows, for coming back to it; null on the top level. */
    fun groupShown(fragment: Fragment?): String? = if (isGroupPage(fragment)) groupOf(fragment!!) else null

    /** The toolbar's title for a page of Settings: the group's name, or Settings. */
    fun titleOf(fragment: Fragment): Int =
        Group.entries.firstOrNull { it.name == groupShown(fragment) }?.title ?: R.string.settings

    /** The group a row found by the search on [allSettingsPage] is in, from its heading's key;
     * null for the top level's rows. */
    fun groupOfCategoryKey(key: String?): String? =
        key?.removePrefix(CATEGORY_KEY_PREFIX)?.takeIf { key.startsWith(CATEGORY_KEY_PREFIX) }
            ?.uppercase()?.takeIf { name -> Group.entries.none { it.name == name && it.onTop } }

    private const val CATEGORY_KEY_PREFIX = "weld_settings_group_"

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
            preference.key == org.kde.kdeconnect.helpers.DeviceHelper.KEY_DEVICE_NAME_PREFERENCE -> Group.TOP
            // What keeps Weld running to stay connected: with the rest of Connection.
            titled(R.string.setting_persistent_notification_oreo, R.string.setting_persistent_notification) -> Group.CONNECTION
            preference.key == SettingsFragment.KEY_APP_THEME -> Group.APPEARANCE
            preference.key == SettingsFragment.KEY_BLUETOOTH_ENABLED -> Group.CONNECTION
            titled(R.string.trusted_networks, R.string.custom_device_list) -> Group.CONNECTION
            titled(R.string.settings_export_logs) -> Group.HELP
            else -> Group.MORE
        }
    }

    /** The heading upstream's rows go under on their group's page (see [inSection]). */
    private fun sectionUpstream(context: Context, preference: Preference) {
        val title = preference.title?.toString()
        fun titled(vararg res: Int) = res.any { context.getString(it) == title }
        when {
            preference.key == SettingsFragment.KEY_APP_THEME -> preference.inSection(R.string.weld_settings_section_look)
            preference.key == SettingsFragment.KEY_BLUETOOTH_ENABLED || titled(R.string.trusted_networks, R.string.custom_device_list) ->
                preference.inSection(R.string.weld_settings_section_finding)
            titled(R.string.setting_persistent_notification_oreo, R.string.setting_persistent_notification) ->
                preference.inSection(R.string.weld_settings_section_background)
        }
    }

    /** Upstream's rows and Weld's with their groups: upstream's first within each group (in
     * their order), then Weld's. Takes them all off [screen], to be put back where they go. */
    private fun sorted(context: Context, screen: PreferenceScreen, weld: List<Pair<Group, Preference>>): List<Pair<Group, Preference>> {
        val upstream = (0 until screen.preferenceCount).map(screen::getPreference)
        screen.removeAll()
        upstream.forEach { sectionUpstream(context, it) }
        val members = upstream.map { upstreamGroup(context, it) to it } + weld
        return Group.entries.flatMap { group -> members.filter { it.first == group } }
    }

    /** Settings itself: the top level's rows on one card, then a row for each other group with
     * rows, opening its page. */
    private fun arrangeTopLevel(fragment: Fragment, screen: PreferenceScreen, weld: List<Pair<Group, Preference>>) {
        val context = fragment.requireContext()
        val members = sorted(context, screen, weld)
        members.filter { it.first == Group.TOP }.forEach { (_, row) ->
            row.order = Preference.DEFAULT_ORDER
            screen.addPreference(row)
        }
        val pages = PreferenceCategory(context).apply {
            key = "weld_settings_pages"
            isIconSpaceReserved = false
        }
        screen.addPreference(pages)
        members.map { it.first }.distinct().filter { !it.onTop }.forEach { group ->
            pages.addPreference(Preference(context).apply {
                key = "weld_settings_open_${group.name.lowercase()}"
                isPersistent = false
                isSingleLineTitle = true
                setTitle(group.title)
                group.summary?.let(::setSummary)
                group.icon?.let { tintedIcon(it) }
                widgetLayoutResource = R.layout.weld_preference_chevron
                setOnPreferenceClickListener {
                    WeldBottomNav.of(fragment.activity)?.openSettingsSubPage(groupPage(group.name))
                    true
                }
            })
        }
        // About Weld and the logs, last: a card of their own.
        val help = members.filter { it.first == Group.HELP }
        if (help.isNotEmpty()) {
            val card = PreferenceCategory(context).apply {
                key = "weld_settings_help"
                isIconSpaceReserved = false
            }
            screen.addPreference(card)
            help.sortedBy { if (it.second.key == KEY_ABOUT) 0 else 1 }.forEach { (_, row) ->
                row.order = Preference.DEFAULT_ORDER
                card.addPreference(row)
            }
        }
    }

    /** One group's page: its rows on one card (the toolbar names the group). */
    private fun arrangeGroup(context: Context, screen: PreferenceScreen, weld: List<Pair<Group, Preference>>, group: Group) {
        val rows = sorted(context, screen, weld).filter { it.first == group }.map { it.second }
        // Under their headings, in [SECTION_ORDER]; rows without one first.
        val sections = rows.groupBy { it.extras.getInt(EXTRA_SECTION, 0) }
        sections.keys.sortedBy { if (it == 0) -1 else SECTION_ORDER.indexOf(it) }.forEach { section ->
            val parent = if (section == 0) screen else PreferenceCategory(context).apply {
                key = "weld_settings_section_$section"
                setTitle(section)
                isIconSpaceReserved = false
                screen.addPreference(this)
            }
            sections.getValue(section).forEach { row ->
                row.order = Preference.DEFAULT_ORDER
                parent.addPreference(row)
            }
        }
    }

    /** Every group under its heading, on one card each (the list the search reads). */
    private fun arrangeInGroups(context: Context, screen: PreferenceScreen, weld: List<Pair<Group, Preference>>) {
        val members = sorted(context, screen, weld)
        Group.entries.forEach { group ->
            val rows = members.filter { it.first == group }.map { it.second }
            if (rows.isEmpty()) return@forEach
            val category = PreferenceCategory(context).apply {
                key = CATEGORY_KEY_PREFIX + group.name.lowercase()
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

    /**
     * One choice standing for two of the settings it replaced: [current] works out which choice
     * they make now, and picking one has [save] write them, so everything reading them (and a
     * backup made before) carries on as it was. Kept by none of its own.
     */
    private fun mergedChoice(
        context: Context,
        key: String,
        title: Int,
        entries: Array<String>,
        values: Array<String>,
        default: String,
        current: String,
        save: (android.content.SharedPreferences.Editor, String) -> Unit,
        then: (String) -> Unit = {},
    ) = androidx.preference.ListPreference(context).apply {
        this.key = key
        isPersistent = false
        setTitle(title)
        setDialogTitle(title)
        this.entries = entries
        entryValues = values
        // Not persisted, the list starts on its default value: the current choice, then.
        setDefaultValue(current)
        value = current
        markDefaultChoice(this, default)
        setOnPreferenceChangeListener { _, newValue ->
            val chosen = newValue as String
            PreferenceManager.getDefaultSharedPreferences(context).edit().also { save(it, chosen) }.apply()
            then(chosen)
            true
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
        // The list's room between rows and the Auto sync card's size go together.
        val density = mergedChoice(
            context, "weld_devices_density", R.string.settings_density_title,
            arrayOf(context.getString(R.string.settings_device_spacing_spacious), context.getString(R.string.settings_device_spacing_compact)),
            arrayOf(SPACING_SPACIOUS, SPACING_COMPACT),
            default = SPACING_SPACIOUS,
            current = if (isDeviceListSpacious(context)) SPACING_SPACIOUS else SPACING_COMPACT,
            save = { edit, v ->
                edit.putString(KEY_LIST_SPACING, v)
                edit.putBoolean(KEY_SYNC_CARD_COMPACT, v == SPACING_COMPACT)
            },
        )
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
        val addresses = mergedChoice(
            context, "weld_devices_addresses", R.string.settings_addresses_title,
            arrayOf(
                context.getString(R.string.settings_addresses_hidden),
                context.getString(R.string.settings_addresses_beside),
                context.getString(R.string.settings_addresses_own_line),
            ),
            arrayOf(ADDRESSES_HIDDEN, ADDRESSES_BESIDE, ADDRESSES_OWN_LINE),
            default = ADDRESSES_HIDDEN,
            current = when {
                !isAddressShown(context) -> ADDRESSES_HIDDEN
                isAddressOnOwnLine(context) -> ADDRESSES_OWN_LINE
                else -> ADDRESSES_BESIDE
            },
            save = { edit, v ->
                edit.putBoolean(KEY_SHOW_ADDRESS, v != ADDRESSES_HIDDEN)
                if (v != ADDRESSES_HIDDEN) edit.putBoolean(KEY_ADDRESS_OWN_LINE, v == ADDRESSES_OWN_LINE)
            },
        )
        val offlineClipboard = org.kde.kdeconnect.plugins.clipboard.InfoSwitchPreference(context, null).apply {
            key = KEY_OFFLINE_CLIPBOARD
            setDefaultValue(true)
            setTitle(R.string.settings_offline_clipboard_title)
            setSummary(R.string.settings_offline_clipboard_summary)
            fullDescription = context.getString(R.string.settings_offline_clipboard_info)
        }
        val syncCardTucks = org.kde.kdeconnect.plugins.clipboard.InfoSwitchPreference(context, null).apply {
            key = KEY_SYNC_CARD_TUCKS
            setDefaultValue(true)
            setTitle(R.string.settings_sync_card_tucks_title)
            setSummary(R.string.settings_sync_card_tucks_summary)
            fullDescription = context.getString(R.string.settings_sync_card_tucks_info)
        }
        listOf(devicesFromBottom, sections, density, syncCardTucks).forEach { it.inSection(R.string.weld_settings_section_layout) }
        listOf(typeIcon, addresses).forEach { it.inSection(R.string.weld_settings_section_each_device) }
        val devicesPage = listOf(devicesFromBottom, sections, density, typeIcon, addresses, syncCardTucks).map { Group.DEVICES_PAGE to it }
        // What the history keeps of what was shared: nothing, all but the copies apps mark
        // sensitive (passwords, codes), or those too. Less than before takes what's kept out.
        val keepShared = mergedChoice(
            context, "weld_history_keep_shared", R.string.settings_history_content_title,
            arrayOf(
                context.getString(R.string.settings_history_keep_nothing),
                context.getString(R.string.settings_history_keep_not_sensitive),
                context.getString(R.string.settings_history_keep_everything),
            ),
            arrayOf(KEEP_NOTHING, KEEP_NOT_SENSITIVE, KEEP_EVERYTHING),
            default = KEEP_NOT_SENSITIVE,
            current = when {
                !org.kde.kdeconnect.WeldMessageLog.isContentKept(context) -> KEEP_NOTHING
                org.kde.kdeconnect.WeldMessageLog.isSensitiveKept(context) -> KEEP_EVERYTHING
                else -> KEEP_NOT_SENSITIVE
            },
            save = { edit, v ->
                edit.putBoolean(org.kde.kdeconnect.WeldMessageLog.KEY_KEEP_CONTENT, v != KEEP_NOTHING)
                edit.putBoolean(org.kde.kdeconnect.WeldMessageLog.KEY_KEEP_SENSITIVE, v == KEEP_EVERYTHING)
            },
            then = { v ->
                when (v) {
                    KEEP_NOTHING -> org.kde.kdeconnect.WeldMessageLog.forgetContent(context)
                    KEEP_NOT_SENSITIVE -> org.kde.kdeconnect.WeldMessageLog.forgetSensitive(context)
                }
            },
        )
        return buildList {
            // The phone-wide clipboard options (each device's Clipboard settings link to Auto sync).
            (fragment as? androidx.preference.PreferenceFragmentCompat)?.let { prefs ->
                // Auto sync, the switch used most, on Settings itself; the rest on Clipboard's page.
                val autoSyncKey = context.getString(R.string.clipboard_preference_key_enable_shizuku)
                addAll(org.kde.kdeconnect.plugins.clipboard.ClipboardGlobalSettings.preferences(prefs).map {
                    (if (it.key == autoSyncKey) Group.TOP else Group.CLIPBOARD) to it
                })
            }
            // How long the history goes back (a shorter time takes what's older out at once), what
            // it takes on the phone, and clearing it: one row, one dialog.
            val keep = WeldHistoryKeep.preference(context)
            add(Group.HISTORY to keep)
            add(Group.HISTORY to keepShared)
            // The app's search going through the history too.
            add(Group.HISTORY to org.kde.kdeconnect.plugins.clipboard.InfoSwitchPreference(context, null).apply {
                key = KEY_SEARCH_HISTORY
                setDefaultValue(true)
                setTitle(R.string.settings_search_history_title)
                setSummary(R.string.settings_search_history_summary)
                fullDescription = context.getString(R.string.settings_search_history_info)
            })
            // Clearing it straight from here; the keep row's size follows.
            // Shortening how long it's kept, or clearing from the keep dialog, changes what it takes.
            add(Group.HISTORY to WeldHistoryKeep.clearPreference(context).also { clear -> keep.changed = { clear.refresh() } })
            addAll(devicesPage)
            // Clipboard sharing set ahead for an offline device: clipboard behaviour, not the page's look.
            add(Group.CLIPBOARD to offlineClipboard)
            // Every setting into a file, and back.
            // With a note of the backup in use above them, if any: the two rows under their own heading.
            val backup = WeldSettingsBackup.preferences(context)
            if (backup.any { !it.isSelectable }) backup.filter { it.isSelectable }.forEach { it.inSection(R.string.weld_settings_section_backup_file) }
            addAll(backup.map { Group.BACKUP to it })
            // Both only exist with the bottom bar, not in the classic design.
            if (!WeldBottomNav.isClassicDrawerPreferred(context)) {
                // Where the search button is: the toolbar's magnifier, or a round button in the
                // bar, which can also be dragged along it.
                add(Group.APPEARANCE to mergedChoice(
                    context, "weld_search_button", R.string.settings_search_button_title,
                    arrayOf(
                        context.getString(R.string.settings_search_button_toolbar),
                        context.getString(R.string.settings_search_button_bar),
                        context.getString(R.string.settings_search_button_bar_movable),
                    ),
                    arrayOf(SEARCH_TOOLBAR, SEARCH_BAR, SEARCH_BAR_MOVABLE),
                    default = SEARCH_TOOLBAR,
                    current = when {
                        !isSearchInBar(context) -> SEARCH_TOOLBAR
                        isSearchDraggable(context) -> SEARCH_BAR_MOVABLE
                        else -> SEARCH_BAR
                    },
                    save = { edit, v ->
                        edit.putBoolean(KEY_SEARCH_IN_BAR, v != SEARCH_TOOLBAR)
                        if (v != SEARCH_TOOLBAR) edit.putBoolean(KEY_SEARCH_DRAGGABLE, v == SEARCH_BAR_MOVABLE)
                    },
                    // After the values are saved, so the bar reads the new ones.
                    then = { fragment.view?.post { WeldBottomNav.of(fragment.activity)?.searchPlacementChanged() } },
                ).inSection(R.string.weld_settings_section_navigation))
                add(Group.APPEARANCE to org.kde.kdeconnect.plugins.clipboard.InfoSwitchPreference(context, null).apply {
                    key = KEY_RAIL_ON_RIGHT
                    inSection(R.string.weld_settings_section_navigation)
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
                // Off, or how quick: one list.
                add(Group.APPEARANCE to mergedChoice(
                    context, "weld_animations_choice", R.string.settings_animations_title,
                    arrayOf(context.getString(R.string.settings_animations_off)) +
                        context.resources.getStringArray(R.array.settings_animation_speed_entries),
                    arrayOf(ANIMATIONS_OFF) + AnimationSpeed.entries.map { it.name },
                    default = AnimationSpeed.VERY_FAST.name,
                    current = if (isAnimationsEnabled(context)) animationSpeed(context).name else ANIMATIONS_OFF,
                    save = { edit, v ->
                        edit.putBoolean(KEY_ANIMATIONS, v != ANIMATIONS_OFF)
                        if (v != ANIMATIONS_OFF) edit.putString(KEY_ANIMATION_SPEED, v)
                    },
                ).inSection(R.string.weld_settings_section_motion))
            }
            // How strongly taps are felt, or not at all (see WeldHaptics). Choosing one plays it.
            add(Group.APPEARANCE to androidx.preference.ListPreference(context).apply {
                key = WeldHaptics.KEY_LEVEL
                inSection(R.string.weld_settings_section_motion)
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
                inSection(R.string.weld_settings_section_motion)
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
                inSection(R.string.weld_settings_section_look)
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
                inSection(R.string.weld_settings_section_look)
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
                    key = KEY_ABOUT
                    isPersistent = false
                    title = context.getString(R.string.weld_settings_about_title, context.getString(R.string.kde_connect))
                    summary = context.getString(R.string.weld_about_version, org.kde.kdeconnect_tp.BuildConfig.VERSION_NAME)
                    icon = appIcon(context, 40)
                    setOnPreferenceClickListener {
                        (fragment.activity as? MainActivity)?.openAbout()
                        true
                    }
                })
            }
        }
    }
}
