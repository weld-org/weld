/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */

package org.kde.kdeconnect.ui

import android.animation.ObjectAnimator
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.util.Log
import android.view.Menu
import android.view.MenuItem
import android.view.View
import androidx.core.animation.doOnEnd
import androidx.core.graphics.ColorUtils
import androidx.fragment.app.FragmentActivity
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceGroup
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.color.MaterialColors
import org.kde.kdeconnect.Device
import org.kde.kdeconnect.KdeConnect
import org.kde.kdeconnect.plugins.Plugin
import org.kde.kdeconnect.plugins.PluginFactory
import org.kde.kdeconnect_tp.R
import org.xmlpull.v1.XmlPullParser
import java.text.Normalizer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/**
 * Weld: one search over the whole app - devices, the app's settings, and each connected device's
 * actions, features and feature settings. Opened from the search button on the Devices,
 * Settings and device pages (Weld's layout only); a result opens where the entry lives and
 * briefly highlights it there.
 *
 * Nothing here is a hand-kept list: the app's settings are read from the real settings screen
 * (see WeldSearchDialog), feature settings from each plugin's own preference files, actions and
 * features from the devices themselves - so new upstream entries are found without changes here.
 */
object WeldSearch {
    private const val TAG = "KdeClipBridge"
    private const val DIALOG_TAG = "weld_search"

    /** Where a result leads. */
    sealed interface Target {
        data class OpenDevice(val deviceId: String) : Target
        /** [group]: the page of Settings it's on (see [WeldSettings.groupPage]), null for Settings itself. */
        data class AppSetting(val key: String?, val title: String, val group: String? = null) : Target
        data class DeviceAction(val deviceId: String, val name: String) : Target
        data class DeviceFeature(val deviceId: String, val pluginKey: String) : Target
        data class FeatureSetting(val deviceId: String, val pluginKey: String, val key: String?, val title: String) : Target
        /** An entry of the history, by its time and what it's about. */
        data class HistoryEntry(val time: Long, val topic: String) : Target
    }

    enum class Kind { DEVICE, SETTING, ACTION, FEATURE, FEATURE_SETTING, HISTORY }

    /**
     * One searchable entry. [group] is the heading it's listed under (Devices, Settings, or a
     * device's name); [detail] the line under its title; [extra] more text it can be found by
     * (a summary or description) without being shown.
     */
    class Item(
        val title: String,
        val detail: String?,
        val group: String,
        val groupOrder: Int,
        val kind: Kind,
        val iconRes: Int?,
        val target: Target,
        val extra: String = "",
    ) {
        internal val normalizedTitle = normalize(title)
        internal val haystack = normalize("$title ${detail.orEmpty()} $extra $group")
    }

    class Result(val item: Item, val score: Int)

    /** What a result opened, for the page that shows it to scroll to and highlight. Taken once. */
    private var pending: Target? = null

    // --- Opening ------------------------------------------------------------------------------

    /** The toolbar's search button, on Weld's pages (none in the classic layout). */
    fun addMenuItem(menu: Menu, activity: FragmentActivity) {
        if (!WeldBottomNav.isEnabled(activity) || menu.findItem(R.id.weld_menu_search) != null) return
        // Or in the bar instead, as its own button (Settings > Search button in the bar).
        if (WeldBottomNav.of(activity)?.showsSearchInBar == true) return
        menu.add(Menu.NONE, R.id.weld_menu_search, Menu.NONE, R.string.weld_search).apply {
            setIcon(R.drawable.ic_weld_search_24dp)
            setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
            setOnMenuItemClickListener {
                open(activity)
                true
            }
            // A view of its own (looking the same as a plain menu icon), so it can pop in and
            // out when the search moves between here and the bar - see [toolbarButtonEntering].
            actionView = toolbarButton(activity).also { button ->
                toolbarButton = java.lang.ref.WeakReference(button)
                if (toolbarButtonEntering) {
                    toolbarButtonEntering = false
                    button.scaleX = 0.4f
                    button.scaleY = 0.4f
                    button.alpha = 0f
                    // Once it's in the toolbar: started earlier, the toolbar's own rebuild used
                    // up most of the animation before its first frame.
                    button.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                        override fun onViewAttachedToWindow(v: View) {
                            v.removeOnAttachStateChangeListener(this)
                            v.post {
                                v.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(320)
                                    .setInterpolator(android.view.animation.OvershootInterpolator(1.8f)).start()
                            }
                        }
                        override fun onViewDetachedFromWindow(v: View) = Unit
                    })
                }
            }
        }
    }

    /** The toolbar's magnifier currently shown, if any (to animate it out). */
    private var toolbarButton: java.lang.ref.WeakReference<View>? = null

    /** Set when the search moves from the bar back to the toolbar: the next magnifier built pops in. */
    var toolbarButtonEntering = false

    /** Shrinks and fades the toolbar's magnifier away, then runs [then]; right away if there's
     * none on screen. */
    fun animateToolbarButtonOut(then: () -> Unit) {
        val button = toolbarButton?.get()?.takeIf { it.isAttachedToWindow && it.isShown }
        if (button == null) {
            then()
            return
        }
        button.animate().scaleX(0.4f).scaleY(0.4f).alpha(0f).setDuration(240)
            .setInterpolator(android.view.animation.AccelerateInterpolator()).withEndAction(then).start()
    }

    private fun toolbarButton(activity: FragmentActivity): View {
        val density = activity.resources.displayMetrics.density
        val ripple = android.util.TypedValue().also {
            activity.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, it, true)
        }.resourceId
        return android.widget.ImageView(activity).apply {
            setImageResource(R.drawable.ic_weld_search_24dp)
            val pad = (12 * density).toInt()
            setPadding(pad, pad, pad, pad)
            setBackgroundResource(ripple)
            contentDescription = activity.getString(R.string.weld_search)
            androidx.appcompat.widget.TooltipCompat.setTooltipText(this, contentDescription)
            setOnClickListener { open(activity) }
        }
    }

    fun open(activity: FragmentActivity) {
        val fm = activity.supportFragmentManager
        if (fm.isStateSaved || fm.findFragmentByTag(DIALOG_TAG) != null) return
        WeldSearchDialog().show(fm, DIALOG_TAG)
    }

    /** Opens where [target] lives (the search itself is already closing). */
    fun go(activity: FragmentActivity, target: Target) {
        val main = activity as? MainActivity ?: return
        pending = target
        when (target) {
            is Target.OpenDevice -> {
                pending = null
                main.onDeviceSelected(target.deviceId, fromDeviceList = true)
            }
            is Target.DeviceAction -> main.onDeviceSelected(target.deviceId, fromDeviceList = true)
            is Target.DeviceFeature -> main.onDeviceSelected(target.deviceId, fromDeviceList = true)
            is Target.AppSetting -> {
                val bar = WeldBottomNav.of(main)
                bar?.showSettingsGroupNext(target.group)
                if (bar?.backToSettings(fresh = true) != true) pending = null
            }
            is Target.FeatureSetting ->
                main.startActivity(PluginSettingsActivity.createIntent(main, target.deviceId, target.pluginKey))
            is Target.HistoryEntry -> {
                historyRequests++
                ClipboardDevicesFragment.openHistory(main)
            }
        }
    }

    /** Goes up with each history result opened: the history, even already open, looks again. */
    var historyRequests by androidx.compose.runtime.mutableIntStateOf(0)
        private set

    /** For the history, as it shows: the entry a result asked to open. Taken once. */
    fun takeHistoryEntry(): Target.HistoryEntry? {
        val target = pending as? Target.HistoryEntry ?: return null
        pending = null
        return target
    }

    /** Whether a result asked to show an action or feature of [deviceId], not yet taken. */
    fun hasDeviceHighlight(deviceId: String): Boolean {
        val target = pending
        return (target is Target.DeviceAction && target.deviceId == deviceId) ||
            (target is Target.DeviceFeature && target.deviceId == deviceId)
    }

    /** For the device page: an action or feature of [deviceId] a result asked to show. */
    fun takeDeviceHighlight(deviceId: String): Target? {
        val target = pending
        val match = (target is Target.DeviceAction && target.deviceId == deviceId) ||
            (target is Target.DeviceFeature && target.deviceId == deviceId)
        if (!match) return null
        pending = null
        return target
    }

    /**
     * For a settings list (the app's, or a feature's when [pluginKey] is given): scrolls to the
     * entry a result asked to show and highlights it. Call once the list exists.
     */
    fun highlightPending(fragment: PreferenceFragmentCompat, list: RecyclerView, pluginKey: String? = null) {
        val (key, title) = when (val target = pending) {
            is Target.AppSetting -> if (pluginKey == null) target.key to target.title else return
            is Target.FeatureSetting -> if (target.pluginKey == pluginKey) target.key to target.title else return
            else -> return
        }
        pending = null
        // Posted: the list gets its preferences bound a moment after it's created.
        list.post {
            val screen = fragment.preferenceScreen
            val preference = screen?.let { key?.let { k -> it.findPreference<Preference>(k) } ?: findByTitle(it, title) }
            Log.d(TAG, "Search: showing \"$title\" (${if (preference == null) "not found" else "found"})")
            preference ?: return@post
            fragment.scrollToPreference(preference)
            list.postDelayed({
                val adapter = list.adapter as? PreferenceGroup.PreferencePositionCallback ?: return@postDelayed
                val position = adapter.getPreferenceAdapterPosition(preference)
                val view = list.findViewHolderForAdapterPosition(position)?.itemView
                Log.d(TAG, "Search: highlight at $position (${if (view == null) "no view" else "flashing"})")
                view?.let(::flash)
            }, 300)
        }
    }

    private fun findByTitle(group: PreferenceGroup, title: String): Preference? {
        for (i in 0 until group.preferenceCount) {
            val p = group.getPreference(i)
            if (p.title?.toString() == title && p !is PreferenceCategory) return p
            if (p is PreferenceGroup) findByTitle(p, title)?.let { return it }
        }
        return null
    }

    /** A soft accent wash over [view] that fades in and out again. */
    private fun flash(view: View) {
        val color = MaterialColors.getColor(view, androidx.appcompat.R.attr.colorPrimary)
        val wash = GradientDrawable().apply {
            cornerRadius = 12 * view.resources.displayMetrics.density
            setColor(ColorUtils.setAlphaComponent(color, 0x38))
            alpha = 0
        }
        view.foreground = wash
        ObjectAnimator.ofInt(wash, "alpha", 0, 255, 255, 255, 0).apply {
            duration = 1800
            doOnEnd { if (view.foreground === wash) view.foreground = null }
            start()
        }
    }

    // --- Index --------------------------------------------------------------------------------

    /** Everything searchable right now; [appSettings] is the app's settings screen, as built. */
    fun buildIndex(activity: FragmentActivity, appSettings: PreferenceGroup?): List<Item> {
        val context: Context = activity
        val items = mutableListOf<Item>()
        val devicesGroup = context.getString(R.string.weld_search_group_devices)
        val settingsGroup = context.getString(R.string.weld_search_group_settings)
        val devices = KdeConnect.getInstance().devices.values.filter { it.isPaired || it.isReachable }

        devices.forEach { device ->
            val state = context.getString(
                when {
                    device.isPaired && device.isReachable -> R.string.weld_device_state_active
                    device.isReachable -> R.string.weld_device_state_unpaired
                    else -> R.string.weld_device_state_unreachable
                },
            )
            items += Item(device.name, state, devicesGroup, 0, Kind.DEVICE, device.iconDrawable, Target.OpenDevice(device.deviceId))
        }

        appSettings?.let { addSettings(it, null, null, settingsGroup, items) }

        // What a device page shows exists only while the device is connected.
        devices.filter { it.isPaired && it.isReachable }.sortedBy { it.name.lowercase() }.forEachIndexed { i, device ->
            addDevice(activity, device, 2 + i, items)
        }
        if (WeldSettings.isHistorySearched(context)) addHistory(context, items)
        return items
    }

    /**
     * The history's entries, after everything else: what was shared as the title (else the
     * entry's line), the line and when under it. Only the start of a long text is searched -
     * enough to find it by, without going through pages of it on every key typed.
     */
    private fun addHistory(context: Context, out: MutableList<Item>) {
        val log = org.kde.kdeconnect.WeldMessageLog
        log.ensureLoaded(context)
        val group = context.getString(R.string.weld_search_group_history)
        val whitespace = Regex("\\s+")
        log.entries.toList().forEach { entry ->
            val shared = entry.detail?.take(HISTORY_SEARCHED_CHARS)?.replace(whitespace, " ")?.trim()
            val time = android.text.format.DateUtils.formatDateTime(
                context, entry.time,
                android.text.format.DateUtils.FORMAT_SHOW_DATE or android.text.format.DateUtils.FORMAT_SHOW_TIME or android.text.format.DateUtils.FORMAT_ABBREV_MONTH,
            )
            out += Item(
                title = shared?.take(80) ?: entry.text,
                detail = if (shared != null) "${entry.text} · $time" else time,
                group = group,
                groupOrder = Int.MAX_VALUE,
                kind = Kind.HISTORY,
                iconRes = R.drawable.ic_weld_history_24dp,
                target = Target.HistoryEntry(entry.time, entry.topic.name),
                extra = shared.orEmpty(),
            )
        }
    }

    private const val HISTORY_SEARCHED_CHARS = 2000

    /** [page]: the group of Settings these rows are on (from their heading's key), null for the top level. */
    private fun addSettings(group: PreferenceGroup, category: String?, page: String?, groupName: String, out: MutableList<Item>) {
        for (i in 0 until group.preferenceCount) {
            val p = group.getPreference(i)
            if (!p.isVisible) continue
            if (p is PreferenceCategory) {
                addSettings(p, p.title?.toString(), WeldSettings.groupOfCategoryKey(p.key), groupName, out)
                continue
            }
            val title = p.title?.toString()?.takeIf { it.isNotBlank() } ?: continue
            val summary = runCatching { p.summary?.toString() }.getOrNull()
            out += Item(
                title,
                detail = summary?.takeIf { it.isNotBlank() } ?: category,
                group = groupName,
                groupOrder = 1,
                kind = Kind.SETTING,
                iconRes = null,
                target = Target.AppSetting(p.key, title, page),
                extra = category.orEmpty(),
            )
        }
    }

    private fun addDevice(activity: FragmentActivity, device: Device, order: Int, out: MutableList<Item>) {
        val actionsLabel = activity.getString(R.string.weld_device_section_actions)
        val featuresLabel = activity.getString(R.string.weld_device_section_features)
        // Actions: the same buttons and menu entries the device page lists.
        WeldDeviceFragment.actionPlugins(device).forEach { plugin ->
            val buttons = runCatching { plugin.getUiButtons().map { it.name to it.iconRes } }.getOrDefault(emptyList())
            val entries = runCatching { plugin.getUiMenuEntries().map { it.name to WeldDeviceFragment.menuEntryIcon(plugin) } }.getOrDefault(emptyList())
            (buttons + entries).forEach { (name, icon) ->
                out += Item(name, actionsLabel, device.name, order, Kind.ACTION, icon, Target.DeviceAction(device.deviceId, name))
            }
        }
        // Features: every one the page lists, on or off.
        PluginFactory.sortPluginList(device.supportedPlugins).forEach { key ->
            val info = runCatching { PluginFactory.getPluginInfo(key) }.getOrNull() ?: return@forEach
            out += Item(
                info.displayName, featuresLabel, device.name, order, Kind.FEATURE, null,
                Target.DeviceFeature(device.deviceId, key), extra = info.description,
            )
        }
        // Feature settings: read from each feature's own preference files - only for features
        // that are on, as their settings page needs the feature loaded.
        val plugins = device.loadedPlugins.values + device.pluginsWithoutPermissions.values + device.pluginsWithoutOptionalPermissions.values
        plugins.distinctBy { it.pluginKey }.forEach { plugin ->
            if (!PluginFactory.getPluginInfo(plugin.pluginKey).hasSettings) return@forEach
            val where = activity.getString(R.string.plugin_settings_with_name, plugin.displayName)
            featureSettings(activity, plugin).forEach { (key, title, summary) ->
                out += Item(
                    title, where, device.name, order, Kind.FEATURE_SETTING, null,
                    Target.FeatureSetting(device.deviceId, plugin.pluginKey, key, title), extra = summary.orEmpty(),
                )
            }
        }
    }

    /** (key, title, summary) of each entry in [plugin]'s settings files. */
    private fun featureSettings(activity: FragmentActivity, plugin: Plugin): List<Triple<String?, String, String?>> {
        // The files are what the plugin hands its settings page (PluginSettingsFragment's
        // "layout" argument); the page itself isn't created, as some do work when they are.
        val layouts = runCatching { plugin.getSettingsFragment(activity).arguments?.getIntArray("layout") }.getOrNull()
            ?: return emptyList()
        return layouts.flatMap { xml ->
            runCatching { readPreferences(activity, xml) }.getOrElse {
                Log.w(TAG, "Search: couldn't read settings of ${plugin.pluginKey}", it)
                emptyList()
            }
        }
    }

    private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
    private const val APP_NS = "http://schemas.android.com/apk/res-auto"

    private fun readPreferences(context: Context, xml: Int): List<Triple<String?, String, String?>> {
        val out = mutableListOf<Triple<String?, String, String?>>()
        val parser = context.resources.getXml(xml)
        parser.use {
            while (parser.next() != XmlPullParser.END_DOCUMENT) {
                if (parser.eventType != XmlPullParser.START_TAG) continue
                val name = parser.name
                if (name.endsWith("PreferenceScreen") || name.endsWith("PreferenceCategory")) continue
                val visible = parser.getAttributeBooleanValue(APP_NS, "isPreferenceVisible", true)
                val title = attribute(context, parser, "title") ?: continue
                if (!visible) continue
                out += Triple(attribute(context, parser, "key"), title, attribute(context, parser, "summary"))
            }
        }
        return out
    }

    private fun attribute(context: Context, parser: android.content.res.XmlResourceParser, name: String): String? {
        for (ns in arrayOf(ANDROID_NS, APP_NS)) {
            val res = parser.getAttributeResourceValue(ns, name, 0)
            if (res != 0) return runCatching { context.getString(res) }.getOrNull()
            parser.getAttributeValue(ns, name)?.let { return it }
        }
        return null
    }

    // --- Matching -----------------------------------------------------------------------------

    /** Lower case, accents dropped: "Réseau" is found by "reseau". */
    internal fun normalize(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase()

    /** Every word of [query] must appear; entries whose title starts with it rank first. */
    fun search(items: List<Item>, query: String): List<Result> {
        val words = normalize(query).split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()
        return items.mapNotNull { item ->
            if (!words.all { item.haystack.contains(it) }) return@mapNotNull null
            val title = item.normalizedTitle
            val score = when {
                title.startsWith(words.first()) -> 0
                title.split(' ', '-', '(').any { it.startsWith(words.first()) } -> 1
                words.all { title.contains(it) } -> 2
                else -> 3
            }
            Result(item, score)
        }
    }
}
