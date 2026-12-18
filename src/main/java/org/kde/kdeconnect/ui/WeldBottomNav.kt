/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */

package org.kde.kdeconnect.ui

import android.content.Context
import org.kde.kdeconnect.ui.compose.components.weldShadow
import org.kde.kdeconnect.ui.compose.components.shadowRoom
import android.view.Menu
import android.view.MenuItem
import android.view.View
import androidx.core.view.drawToBitmap
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.border
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.lerp
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import kotlin.math.roundToInt
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import kotlinx.coroutines.launch
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.foundation.layout.absolutePadding
import android.view.ViewGroup
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.view.doOnPreDraw
import androidx.core.view.isVisible
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.drawerlayout.widget.DrawerLayout
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.fragment.app.FragmentTransaction
import androidx.preference.PreferenceManager
import com.google.android.material.navigation.NavigationView
import org.kde.kdeconnect.ui.compose.KdeTheme
import org.kde.kdeconnect_tp.R

/**
 * Weld's floating bottom navigation bar for phones (Devices, Settings), replacing upstream's
 * hamburger drawer.
 *
 * Compatibility layer, so upstream changes to the drawer flow through instead of conflicting:
 * upstream keeps building its drawer menu and handling selections exactly as before - the drawer
 * is just locked closed and its hamburger hidden. This bar *reads* that menu to decide its tabs,
 * and a tap calls upstream's own selection handler via [Menu.performIdentifierAction]. Entries
 * it doesn't recognise (eg. one added by a future upstream release) land in a "More" tab rather
 * than disappearing, and if the menu no longer has the entries the bar depends on, it switches
 * back to the stock drawer by itself ([refresh]) - the worst case after an upstream update is
 * "looks like stock KDE Connect", never broken navigation.
 *
 * Landscape and wide screens (tablets, unfolded foldables) get the same tabs as a vertical rail
 * at the side instead ([rail]): a bottom bar would take a big share of a landscape phone's short
 * height. The wide layout (layout-w820dp) has upstream's permanent sidebar instead of a drawer;
 * it's hidden there the same way, and shown again by [fallBackToDrawer].
 */
/** The bar's distance from the screen's sides, without and with the search button. */
private val BAR_INSET = 32.dp
private val SEARCH_BAR_INSET = 26.dp
private val SEARCH_BUTTON_SIZE = 52.dp
/** The bar's inset with the search button raised all the way: narrower than without it, the two
 * tabs close together and easier to reach with one thumb. */
private val LIFTED_BAR_INSET = 64.dp
/** Room added above the bar with the search button raised all the way (half the button). */
private val SEARCH_LIFT_ROOM = 22.dp

/** Room around the search button for its shadow while it fades in or out. */
private val SEARCH_SHADOW_ROOM = 20.dp

class WeldBottomNav private constructor(
    private val activity: AppCompatActivity,
    /** Null on the wide layout, whose sidebar is always shown rather than a drawer. */
    private val drawerLayout: DrawerLayout?,
    private val navigationView: NavigationView,
    /** The bottom bar's view, or the rail's when [rail]. */
    private val barView: ComposeView,
    private val rail: Boolean,
    /** Toolbar and page, beside the rail. */
    private val pageColumn: View,
    private val contentView: View,
    private val ids: MenuIds,
    private val currentDevice: () -> String?,
    private val openDevice: (String) -> Unit,
) {
    /** Upstream's (private) menu ids, handed over by MainActivity. */
    data class MenuIds(val devices: Int, val controls: Int, val settings: Int, val about: Int, val firstDeviceId: Int)

    private class ExtraEntry(val id: Int, val title: String)

    private var selectedEntry by mutableIntStateOf(0)
    private var extraEntries by mutableStateOf<List<ExtraEntry>>(emptyList())
    /** Settings > Search button in the bar: the search's round button between the tabs. */
    private var searchInBar by mutableStateOf(WeldSettings.isSearchInBar(activity))
    /** Settings: the search button can be dragged up and down along the bar ([searchLift]). */
    private var searchDraggable by mutableStateOf(WeldSettings.isSearchDraggable(activity))
    /** How far up the search button sits: 0 in the bar's middle, 1 its centre on the bar's top
     * edge. Kept between launches. */
    private var searchLift by androidx.compose.runtime.mutableFloatStateOf(WeldSettings.searchLift(activity))
    private var active = true

    /** Full height of the bar's view, fade included, measured from the bottom of the screen. */
    private var barHeight = 0
    /** The bar's height (navigation bar included) while it's at the bottom, as state: the app's
     * messages keep above it (see installWeldSnackbarLayer). 0 with the rail. */
    val bottomClearance = androidx.compose.runtime.mutableIntStateOf(0)

    // Where each tab was last left, so switching away and back returns there instead of to the
    // tab's top level. Controls has no sub-pages inside this screen, so nothing to remember.
    private var lastDevice: String? = null
    private var lastSettingsEntry = ids.settings

    /** The bar's tab for the current entry (-1 before the first one), and the direction of a tab
     * change not yet animated: +1 to a tab further right, -1 to one further left, 0 none. */
    private var currentTab = -1
    private var pendingTabSlide = 0

    /** The tab the bar shows as selected. Follows [currentTab] once the new page is laid out and
     * starts its slide, not at the tap: building the page holds up the screen for a few frames,
     * and a highlight sliding during them had its frames dropped and just jumped. */
    private var shownTab by mutableIntStateOf(-1)

    private fun tabOf(entry: Int): Int = when {
        entry == ids.devices || entry == ids.controls || entry >= ids.firstDeviceId -> 0
        entry == ids.settings || entry == ids.about -> 1
        else -> 2 // the "More" tab
    }

    /** With the bar, every device is opened from the Devices list, so back from one should return
     * there - upstream only does that for unconnected devices (connected ones are drawer entries). */
    val isActive: Boolean get() = active

    /** Back handled by the bar: a page's own inner view first (see [BackHandler]), then About
     * returns to Settings (it lives inside Settings in this layout) rather than upstream's
     * default, the device list. Registered after upstream's own back callbacks so it takes
     * priority while enabled. */
    private val pageBackCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            val page = currentPage()
            if (page is BackHandler && page.hasWeldBack && page.handleWeldBack()) return
            // A group's page of Settings: back to Settings itself.
            if (WeldSettings.isGroupPage(page)) {
                backToSettings()
                return
            }
            if (selectedEntry == ids.about) open(ids.settings)
        }
    }

    /** A Weld page with an inner view of its own (Devices > Add by IP, About > KDE Connect): while
     * [hasWeldBack], back and the toolbar arrow close that view first. Call [pageBackStateChanged]
     * when it changes. */
    interface BackHandler {
        val hasWeldBack: Boolean
        fun handleWeldBack(): Boolean
        /** Whether the toolbar shows the back arrow for it (not, eg., for clearing the Devices
         * page's selected device beside the list, which isn't a page of its own). */
        val weldBackShowsArrow: Boolean get() = hasWeldBack
    }

    /** The page on screen. Not findFragmentById: hidden tab pages (see [show]) share the container. */
    fun currentPage(): Fragment? =
        activity.supportFragmentManager.fragments.lastOrNull { it.id == contentView.id && !it.isHidden && !it.isRemoving }

    /** Tab pages (by tag) to build afresh next time instead of reusing: a setting they read when
     * built changed while they were hidden, or the search wants Settings to scroll to an entry. */
    private val stalePages = mutableSetOf<String>()

    private val stalenessListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        for (tag in listOf(TAG_DEVICES_PAGE, TAG_SETTINGS_PAGE)) {
            if (activity.supportFragmentManager.findFragmentByTag(tag)?.isHidden == true) stalePages += tag
        }
    }

    private fun keptTag(page: Fragment): String? = when (page) {
        is ClipboardDevicesFragment -> TAG_DEVICES_PAGE
        // Only Settings' top level is kept; a group's page is built each time.
        is SettingsFragment -> if (WeldSettings.isGroupPage(page)) null else TAG_SETTINGS_PAGE
        // Built once (it takes a moment), then kept as the tab pages are.
        is WeldHistoryFragment -> TAG_HISTORY_PAGE
        else -> null
    }

    /**
     * Shows upstream's [fragment] (or Weld's stand-in for it, see [substitute]) in place of the
     * current page. Returns false when the bar isn't in charge, leaving it to upstream's replace.
     *
     * The two tab pages, the Devices list and Settings, are built once and then kept, hidden,
     * while another page is shown - switching tabs just shows the kept one, instead of building
     * the whole page again (a visible wait before anything moved). Hidden, a page is held at
     * STARTED, so it isn't the resumed page: no toolbar buttons, and it sets its title again when
     * shown. Every other page is removed when left, as before.
     */
    fun show(fragment: Fragment): Boolean {
        if (!active) return false
        val fm = activity.supportFragmentManager
        val from = currentPage()
        var page = substitute(fragment)
        // Settings' top level asked for while a group's page is to come back: that page instead.
        // It is when left for a page opened from it (Trusted networks, About...) or another tab,
        // or when the search shows one of its rows.
        // The history over another page: that page is kept, hidden, under it - back shows it again
        // as it was ([backFromHistory]). Left by the tabs instead, it goes as it would have.
        val historyOver = page is WeldHistoryFragment && from != null && from !is WeldHistoryFragment
        if (page is SettingsFragment && !WeldSettings.isGroupPage(page)) {
            settingsGroupToReturn?.let { page = WeldSettings.groupPage(it) }
            settingsGroupToReturn = null
        } else if (page !is WeldHistoryFragment) {
            WeldSettings.groupShown(if (from is WeldHistoryFragment) historyUnder else from)?.let { settingsGroupToReturn = it }
        }
        val tag = keptTag(page)
        val kept = tag?.let { fm.findFragmentByTag(it) }?.takeIf { tag !in stalePages && !it.isRemoving }
        // The Devices page beside its device (list-detail): the kept page takes the device asked for.
        if (kept is ClipboardDevicesFragment && page is ClipboardDevicesFragment) kept.select(page.requestedDevice)
        val transaction = fm.beginTransaction()
        // As upstream's page, unless it's a group's page of Settings put in its place (a page below Settings).
        animate(transaction, from, if (WeldSettings.isGroupPage(page)) page else fragment)
        if (kept != null && kept === from) {
            // Already on screen (eg. back to Settings from Settings): nothing to change.
            pendingTabSlide = 0
            return true
        }
        for (f in fm.fragments) {
            if (f.id != contentView.id || f === kept || f.isRemoving) continue
            val fTag = keptTag(f)?.takeIf { f.tag == it && it !in stalePages }
            when {
                fTag == null && !(historyOver && f === from) -> transaction.remove(f)
                !f.isHidden -> transaction.hide(f).setMaxLifecycle(f, androidx.lifecycle.Lifecycle.State.STARTED)
            }
        }
        if (page !is WeldHistoryFragment || historyOver) historyUnder = if (historyOver) from else null
        if (kept != null) {
            transaction.show(kept).setMaxLifecycle(kept, androidx.lifecycle.Lifecycle.State.RESUMED)
        } else {
            transaction.add(contentView.id, page, tag)
            tag?.let { stalePages -= it }
        }
        transaction.commit()
        // A kept page is laid out already, so its slide (and the bar's with it) starts right away.
        if (kept != null) shownTab = currentTab
        return true
    }

    /** Re-reads whether back/the arrow apply on the current page. */
    fun pageBackStateChanged() {
        val pageBack = (currentPage() as? BackHandler)?.hasWeldBack == true || WeldSettings.isGroupPage(currentPage())
        pageBackCallback.isEnabled = active && (selectedEntry == ids.about || pageBack)
        updateUpArrow()
    }

    fun onEntrySelected(entry: Int) {
        selectedEntry = entry
        val tab = tabOf(entry)
        if (currentTab != -1 && tab != currentTab) pendingTabSlide = if (tab > currentTab) 1 else -1
        currentTab = tab
        when {
            entry == ids.devices || entry == ids.controls -> lastDevice = null
            entry >= ids.firstDeviceId -> lastDevice = currentDevice()
            entry == ids.settings || entry == ids.about -> lastSettingsEntry = entry
        }
        pageBackCallback.isEnabled = active && entry == ids.about
    }

    /** A back arrow on pages below a tab's top level (a device, About), none on the tabs themselves.
     * Applied when the new page is resumed - the same moment it sets its own title - rather than
     * when the entry is selected, which is a frame earlier: that showed the arrow next to the
     * previous page's title for an instant. */
    private fun updateUpArrow() {
        if (!active) return
        val entry = selectedEntry
        val page = currentPage()
        val pageBack = (page as? BackHandler)?.weldBackShowsArrow == true || WeldSettings.isGroupPage(page)
        // A device beside the list (list-detail) is still the Devices tab's top level.
        val devicePage = entry >= ids.firstDeviceId && page !is ClipboardDevicesFragment
        val arrow = devicePage || entry == ids.about || pageBack
        activity.supportActionBar?.let { bar ->
            val had = bar.displayOptions and androidx.appcompat.app.ActionBar.DISPLAY_HOME_AS_UP != 0
            if (had != arrow) WeldToolbarTitle.beforeTitleMoves()
            bar.setDisplayHomeAsUpEnabled(arrow)
        }
    }

    /**
     * Called by MainActivity for every fragment it's about to show. Wherever upstream would show
     * its own device list (PairingFragment) - the Devices entry, the default screen, back from a
     * device - Weld's Devices page is shown instead: one device list, with the clipboard and
     * all-features toggles on each row. Upstream's list still shows in classic-drawer mode.
     */
    fun substitute(fragment: Fragment): Fragment = when {
        !active -> fragment
        fragment is PairingFragment -> ClipboardDevicesFragment()
        // Wide enough for both: the device opens beside the list, on the Devices page itself.
        fragment is DeviceFragment && isListDetail(activity) -> ClipboardDevicesFragment.showing(WeldDeviceFragment.deviceIdOf(fragment))
        fragment is DeviceFragment -> WeldDeviceFragment.from(fragment)
        fragment is org.kde.kdeconnect.ui.about.AboutFragment -> WeldAboutFragment()
        else -> fragment
    }

    /** Page transitions (Settings > Animations): between tabs the pages slide side by side, in
     * the direction of the tab tapped; into a sub-page (a device, About) it fades in from
     * slightly right, back out it drifts right and fades; anything else a quick crossfade.
     * Called with the page being left and upstream's page about to be shown.
     *
     * Reordering is allowed so the new page can hold its start until it's laid out (see
     * [attach]): a heavy page (a connected device's lists) otherwise took longer to build than
     * the whole animation, which then had already ended by its first frame. */
    fun animate(transaction: FragmentTransaction, from: Fragment?, to: Fragment) {
        val slide = pendingTabSlide
        pendingTabSlide = 0
        // The history over another page, or back from it: its own entrance and exit (see
        // [openHistoryPage], [backFromHistory]), nothing of the pages'.
        if (pendingOwnTransition) {
            pendingOwnTransition = false
            return
        }
        if (!active || from == null || !WeldSettings.isAnimationsEnabled(activity)) return
        transaction.setReorderingAllowed(true)
        fun isSubPage(f: Fragment) = f is WeldHistoryFragment || f is DeviceFragment || f is WeldDeviceFragment || f is org.kde.kdeconnect.ui.about.AboutFragment || f is WeldAboutFragment || f is WeldAddByIpFragment || f is WeldTrustedNetworksFragment || f is org.kde.kdeconnect.plugins.clipboard.ShizukuSettingsFragment || WeldSettings.isGroupPage(f)
        val speed = WeldSettings.animationSpeed(activity)
        fun anim(normal: Int, fast: Int, relaxed: Int, veryFast: Int) = when (speed) {
            WeldSettings.AnimationSpeed.VERY_FAST -> veryFast
            WeldSettings.AnimationSpeed.FAST -> fast
            WeldSettings.AnimationSpeed.NORMAL -> normal
            WeldSettings.AnimationSpeed.RELAXED -> relaxed
        }
        val tabInFromRight = anim(R.anim.weld_tab_in_from_right, R.anim.weld_tab_in_from_right_fast, R.anim.weld_tab_in_from_right_relaxed, R.anim.weld_tab_in_from_right_veryfast)
        val tabOutToLeft = anim(R.anim.weld_tab_out_to_left, R.anim.weld_tab_out_to_left_fast, R.anim.weld_tab_out_to_left_relaxed, R.anim.weld_tab_out_to_left_veryfast)
        val tabInFromLeft = anim(R.anim.weld_tab_in_from_left, R.anim.weld_tab_in_from_left_fast, R.anim.weld_tab_in_from_left_relaxed, R.anim.weld_tab_in_from_left_veryfast)
        val tabOutToRight = anim(R.anim.weld_tab_out_to_right, R.anim.weld_tab_out_to_right_fast, R.anim.weld_tab_out_to_right_relaxed, R.anim.weld_tab_out_to_right_veryfast)
        val inDeeper = anim(R.anim.weld_page_in_deeper, R.anim.weld_page_in_deeper_fast, R.anim.weld_page_in_deeper_relaxed, R.anim.weld_page_in_deeper_veryfast)
        val outShallower = anim(R.anim.weld_page_out_shallower, R.anim.weld_page_out_shallower_fast, R.anim.weld_page_out_shallower_relaxed, R.anim.weld_page_out_shallower_veryfast)
        val fadeIn = anim(R.anim.weld_page_fade_in, R.anim.weld_page_fade_in_fast, R.anim.weld_page_fade_in_relaxed, R.anim.weld_page_fade_in_veryfast)
        val fadeOut = anim(R.anim.weld_page_fade_out, R.anim.weld_page_fade_out_fast, R.anim.weld_page_fade_out_relaxed, R.anim.weld_page_fade_out_veryfast)
        when {
            slide > 0 -> transaction.setCustomAnimations(tabInFromRight, tabOutToLeft)
            slide < 0 -> transaction.setCustomAnimations(tabInFromLeft, tabOutToRight)
            isSubPage(to) && !isSubPage(from) ->
                transaction.setCustomAnimations(inDeeper, fadeOut)
            !isSubPage(to) && isSubPage(from) ->
                transaction.setCustomAnimations(fadeIn, outShallower)
            else ->
                transaction.setCustomAnimations(fadeIn, fadeOut)
        }
    }

    /** The toolbar's up arrow on pages below a tab's top level; same as back. Returns false when
     * the bar isn't in charge, leaving the button to upstream (the drawer). */
    fun onUpPressed(): Boolean {
        if (!active) return false
        activity.onBackPressedDispatcher.onBackPressed()
        return true
    }

    fun registerBackCallback() = activity.onBackPressedDispatcher.addCallback(pageBackCallback)

    fun unregisterBackCallback() = pageBackCallback.remove()

    /** Whether the bar shows the search button right now (not with a third "More" tab, whose
     * middle it would cover - the toolbar keeps the magnifier then). */
    val showsSearchInBar: Boolean get() = active && searchInBar && extraEntries.isEmpty()

    /** Re-reads Settings > Search button in the bar: shows or hides it, and the toolbar's
     * magnifier with it (search is in one place or the other, never both). */
    fun searchPlacementChanged() {
        searchDraggable = WeldSettings.isSearchDraggable(activity)
        val inBar = WeldSettings.isSearchInBar(activity)
        if (inBar == searchInBar) return
        val animated = WeldSettings.isAnimationsEnabled(activity)
        if (inBar) {
            // The bar's button pops in (and the bar widens) while the toolbar's shrinks away.
            searchInBar = true
            if (animated) WeldSearch.animateToolbarButtonOut { activity.invalidateOptionsMenu() }
            else activity.invalidateOptionsMenu()
        } else {
            // The other way round: the toolbar's pops in as the bar's shrinks away.
            WeldSearch.toolbarButtonEntering = animated
            searchInBar = false
            activity.invalidateOptionsMenu()
        }
    }

    /** Call after upstream (re)builds its menu. */
    fun refresh() {
        if (!active) return
        val items = flatten(navigationView.menu)
        val hasRequired = items.any { it.itemId == ids.devices } && items.any { it.itemId == ids.settings }
        if (!hasRequired) {
            fallBackToDrawer()
            return
        }
        val known = setOf(ids.devices, ids.controls, ids.settings, ids.about)
        val before = showsSearchInBar
        extraEntries = items
            .filter { it.itemId !in known && it.itemId < ids.firstDeviceId }
            .map { ExtraEntry(it.itemId, it.title.toString()) }
        if (showsSearchInBar != before) activity.invalidateOptionsMenu()
    }

    /** Shows [page] below Settings - the bar stays on Settings, back returns to it (see
     * backToSettings). Returns false when the bar isn't in charge, so the caller does what
     * upstream would. */
    fun openSettingsSubPage(page: Fragment): Boolean = show(page)

    /** The group of Settings ([WeldSettings.groupPage]) to show next time Settings is opened,
     * in place of its top level (see [show]). */
    private var settingsGroupToReturn: String? = null

    /** The search shows a row of [group]'s page of Settings: Settings opens on that page. */
    fun showSettingsGroupNext(group: String?) {
        settingsGroupToReturn = group
    }

    /** [fresh]: rebuild Settings rather than reuse the kept one, so it runs what it does when
     * first shown (the search's scroll to an entry). */
    fun backToSettings(fresh: Boolean = false): Boolean {
        if (!active) return false
        if (fresh) stalePages += TAG_SETTINGS_PAGE
        open(ids.settings)
        return true
    }

    private fun open(id: Int) {
        navigationView.menu.performIdentifierAction(id, 0)
    }

    /** Goes to the Devices list. */
    fun openDevicesList() = open(ids.devices)

    // The next page change brings its own transition (the history's): none of the pages'.
    private var pendingOwnTransition = false

    // The page the history is open over, kept hidden under it (see [show]); and the still of that
    // page laid under the history while it comes in.
    private var historyUnder: Fragment? = null
    private var underlay: View? = null

    /**
     * The history (the toolbar's History button): a page of its own over the one shown now, in
     * the same tab - which it comes in over (a still of it lies under the history meanwhile, see
     * [dropUnderlay]), and which back shows again as it was ([backFromHistory]).
     */
    fun openHistoryPage() {
        if (!active) return
        val from = currentPage()
        if (from is WeldHistoryFragment) return
        val animate = WeldSettings.isAnimationsEnabled(activity)
        if (animate) layUnderlay()
        WeldHistoryFragment.comeInNext = true
        pendingOwnTransition = true
        show(WeldHistoryFragment())
        pendingOwnTransition = false
    }

    private fun layUnderlay() {
        dropUnderlay()
        val container = contentView as? android.view.ViewGroup ?: return
        val page = currentPage()?.view?.takeIf { it.isLaidOut && it.width > 0 && it.height > 0 } ?: return
        val shot = runCatching { page.drawToBitmap() }.getOrNull() ?: return
        val still = android.widget.ImageView(activity).apply {
            setImageBitmap(shot)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            layoutParams = android.widget.FrameLayout.LayoutParams(page.width, page.height).apply {
                leftMargin = page.left
                topMargin = page.top
            }
        }
        // Below every page.
        container.addView(still, 0)
        underlay = still
        // Never left there, should the entrance not say it's done.
        still.postDelayed({ if (underlay === still) dropUnderlay() }, 2000)
    }

    /** The history has come in over the page it was opened from (see [openHistoryPage]). */
    fun dropUnderlay() {
        underlay?.let { (it.parent as? android.view.ViewGroup)?.removeView(it) }
        underlay = null
    }

    /**
     * Back on the history: the page it was opened over shown again, as it was, the history fading
     * off it. That page gone (the app was rebuilt meanwhile, eg. turned): the tab's own page.
     */
    fun backFromHistory(): Boolean {
        if (!active) return false
        val fm = activity.supportFragmentManager
        val history = currentPage() as? WeldHistoryFragment ?: return false
        val under = historyUnder?.takeIf { it.isAdded && !it.isRemoving && it.id == contentView.id }
        historyUnder = null
        val container = contentView as? android.view.ViewGroup
        val view = history.view?.takeIf { it.isLaidOut && it.width > 0 && it.height > 0 }
        val shot = if (container != null && view != null && WeldSettings.isAnimationsEnabled(activity)) {
            runCatching { view.drawToBitmap() }.getOrNull()?.let { bitmap ->
                android.graphics.drawable.BitmapDrawable(activity.resources, bitmap).apply {
                    setBounds(view.left, view.top, view.left + view.width, view.top + view.height)
                }
            }
        } else {
            null
        }
        shot?.let { container?.overlay?.add(it) }
        if (under != null) {
            fm.beginTransaction()
                .hide(history).setMaxLifecycle(history, androidx.lifecycle.Lifecycle.State.STARTED)
                .show(under).setMaxLifecycle(under, androidx.lifecycle.Lifecycle.State.RESUMED)
                .commit()
        } else {
            pendingOwnTransition = true
            open(selectedEntry)
            pendingOwnTransition = false
        }
        if (shot != null && container != null) fadeOffWhenShown(container, shot, 12)
        return true
    }

    /** Fades [shot] (the history) off the page back has gone to, once that is on screen - a
     * page built anew is held until laid out. Tries a frame at a time, [tries] at most. */
    private fun fadeOffWhenShown(container: android.view.ViewGroup, shot: android.graphics.drawable.BitmapDrawable, tries: Int) {
        val page = currentPage()
        val shown = page != null && page !is WeldHistoryFragment && page.view?.let { it.isLaidOut && it.isShown } == true
        if (!shown && tries > 0) {
            container.postOnAnimation { fadeOffWhenShown(container, shot, tries - 1) }
            return
        }
        val left = shot.bounds.left
        val drift = 0.06f * shot.bounds.width()
        android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
            duration = (140 * WeldSettings.animationScale(activity)).toLong()
            interpolator = androidx.interpolator.view.animation.FastOutLinearInInterpolator()
            addUpdateListener {
                val t = it.animatedValue as Float
                shot.alpha = (255 * (1f - t)).toInt()
                val dx = (drift * t).toInt()
                shot.setBounds(left + dx, shot.bounds.top, left + dx + shot.bitmap.width, shot.bounds.top + shot.bitmap.height)
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    container.overlay.remove(shot)
                }
            })
            start()
        }
    }

    private fun fallBackToDrawer() {
        active = false
        pageBackCallback.isEnabled = false
        barView.isVisible = false
        ViewCompat.requestApplyInsets(contentView)
        ViewCompat.requestApplyInsets(pageColumn)
        if (drawerLayout != null) {
            drawerLayout.setDrawerLockMode(DrawerLayout.LOCK_MODE_UNLOCKED)
            activity.supportActionBar?.setDisplayHomeAsUpEnabled(true)
        } else {
            navigationView.isVisible = true
            activity.supportActionBar?.setDisplayHomeAsUpEnabled(false)
        }
    }

    private fun attach() {
        drawerLayout?.setDrawerLockMode(DrawerLayout.LOCK_MODE_LOCKED_CLOSED)
        // The wide layout's sidebar: the rail stands in for it.
        if (drawerLayout == null) navigationView.isVisible = false
        PreferenceManager.getDefaultSharedPreferences(activity).registerOnSharedPreferenceChangeListener(stalenessListener)
        activity.supportActionBar?.setDisplayHomeAsUpEnabled(false)
        // The drawer toggle set a hamburger as the up icon; sub-pages need the plain back arrow.
        activity.supportActionBar?.setHomeAsUpIndicator(null)
        activity.supportFragmentManager.registerFragmentLifecycleCallbacks(
            object : FragmentManager.FragmentLifecycleCallbacks() {
                override fun onFragmentResumed(fm: FragmentManager, f: Fragment) {
                    if (f.id != contentView.id) return
                    // Upstream's Settings sets its title only when its view is built; kept and
                    // shown again, it needs it set here.
                    if (f is SettingsFragment) activity.supportActionBar?.apply { setTitle(WeldSettings.titleOf(f)); subtitle = null }
                    pageBackStateChanged()
                    if (shownTab == -1) shownTab = currentTab // the first page: nothing to slide from
                }

                // Each new page holds its entering animation until its first layout is done (a
                // no-op unless the transaction allows reordering, see [animate]); capped, so a
                // page that never lays out can't hold navigation up.
                override fun onFragmentViewCreated(fm: FragmentManager, f: Fragment, v: View, savedInstanceState: android.os.Bundle?) {
                    if (f.id != contentView.id) return
                    // Upstream's Settings titles itself "Settings" as its view is built; a group
                    // page's own title follows at once, in the same frame - set only once resumed,
                    // the toolbar showed "Settings" for a moment and crossfaded twice.
                    // The back arrow first, so the title crossfades once, straight to where it ends up
                    // (else it showed a frame at the old place, then jumped as the arrow came). Only
                    // here, where the title is set too: other pages set theirs once resumed, and so
                    // get their arrow then (see [updateUpArrow]).
                    if (WeldSettings.isGroupPage(f)) {
                        if (f === currentPage()) pageBackStateChanged()
                        activity.supportActionBar?.setTitle(WeldSettings.titleOf(f))
                    }
                    f.postponeEnterTransition(400, java.util.concurrent.TimeUnit.MILLISECONDS)
                    v.doOnPreDraw {
                        f.startPostponedEnterTransition()
                        shownTab = currentTab
                    }
                }
            },
            false,
        )
        barView.isVisible = true
        barView.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        if (rail) {
            attachRail()
            return
        }
        // The content keeps its full height and scrolls on under the floating bar (visible beside
        // and through its fade, rather than cut off along a straight line). Its screens already
        // keep their last item clear of the system navigation bar via the bottom window inset, so
        // the bar's height is reported to them as part of that inset - no change to any of them.
        ViewCompat.setOnApplyWindowInsetsListener(contentView) { _, insets ->
            if (!active || barHeight == 0) return@setOnApplyWindowInsetsListener insets
            val nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
            WindowInsetsCompat.Builder(insets)
                .setInsets(
                    WindowInsetsCompat.Type.navigationBars(),
                    Insets.of(nav.left, nav.top, nav.right, maxOf(nav.bottom, barHeight)),
                )
                .build()
        }
        // Posted: re-dispatching insets from inside a layout pass may never get laid out (seen
        // after the activity is recreated, e.g. by the classic-drawer toggle).
        barView.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            if (v.height != barHeight) {
                barHeight = v.height
                bottomClearance.intValue = v.height
                contentView.post { ViewCompat.requestApplyInsets(contentView) }
            }
        }
        barView.setContent { KdeTheme(activity) { Bar() } }
    }

    /** The rail keeps the side it's on clear of the camera cutout and a sideways navigation bar
     * itself (see [Rail]); the toolbar and page beside it are kept clear of them on the far side.
     * Neither did before: upstream's pages assume portrait, where those are only at the top and
     * bottom. */
    private fun attachRail() {
        // Toolbar and page share the row with the rail, on whichever side it is (see [placeRail]):
        // the page takes the room the rail leaves. Not baseline-aligned: that measures a weighted
        // child once more with no size limits (see ClipboardDevicesFragment).
        (pageColumn.parent as? android.widget.LinearLayout)?.isBaselineAligned = false
        // The rail's shadow falls onto the page beside it, softly, instead of stopping dead at
        // the edge of the rail's column: drawn past the column, over the page (raised above it
        // only to be drawn after it - no shadow of its own).
        (pageColumn.parent as? ViewGroup)?.clipChildren = false
        barView.outlineProvider = null
        barView.translationZ = activity.resources.displayMetrics.density
        pageColumn.layoutParams = android.widget.LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        placeRail(animated = false)
        ViewCompat.setOnApplyWindowInsetsListener(pageColumn) { _, insets ->
            pageSides = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            padPageColumn()
            insets
        }
        // The toolbar tints once the page scrolls under it; the band carries on across the rail's
        // column, rather than stopping short beside the rail.
        val appBar = pageColumn.findViewById<com.google.android.material.appbar.AppBarLayout>(R.id.toolbar_layout)
        // ...and on the far side too, across the strip the page keeps clear of a camera cutout.
        val edgeBand = object : android.graphics.drawable.Drawable() {
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            override fun draw(canvas: android.graphics.Canvas) {
                if (!active) return
                val v = pageColumn
                paint.color = toolbarBandColor.toArgb()
                val h = toolbarBandHeight.toFloat()
                if (v.paddingLeft > 0) drawBand(canvas, paint, 0f, v.paddingLeft.toFloat(), h, roundLeft = true, roundRight = false)
                if (v.paddingRight > 0) drawBand(canvas, paint, (v.width - v.paddingRight).toFloat(), v.width.toFloat(), h, roundLeft = false, roundRight = true)
            }
            override fun setAlpha(alpha: Int) {}
            override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {}
            @Deprecated("Deprecated in Java")
            override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
        }
        pageColumn.foreground = edgeBand
        // The band across the rail's whole column, its padding included.
        barView.background = object : android.graphics.drawable.Drawable() {
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            override fun draw(canvas: android.graphics.Canvas) {
                if (!active) return
                paint.color = toolbarBandColor.toArgb()
                // Its outer end rounded, like the toolbar's own (WeldToolbarBand), and its shadow
                // carrying on the toolbar's - drawn under the rail, which sits over the band.
                drawBand(canvas, paint, 0f, bounds.width().toFloat(), toolbarBandHeight.toFloat(), roundLeft = !railOnRight, roundRight = railOnRight)
                appBar?.let { WeldToolbarBand.drawShadow(canvas, it, 0f, bounds.width().toFloat(), toolbarBandHeight.toFloat(), roundLeft = !railOnRight, roundRight = railOnRight) }
            }
            override fun setAlpha(alpha: Int) {}
            override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {}
            @Deprecated("Deprecated in Java")
            override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
        }
        appBar?.addLiftOnScrollListener { _, color ->
            toolbarBandColor = Color(color)
            edgeBand.invalidateSelf()
            barView.invalidate()
        }
        appBar?.let { WeldToolbarBand.addShadowListener(it) { barView.invalidate() } }
        appBar?.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            toolbarBandHeight = v.bottom
            edgeBand.invalidateSelf()
            barView.invalidate()
        }
        barView.setContent { KdeTheme(activity) { Rail() } }
    }

    /** Settings > Bar on the right side: the rail's side of the screen (left or right as seen,
     * whatever the language's direction). */
    private var railOnRight by mutableStateOf(WeldSettings.isRailOnRight(activity))

    /** Re-reads the rail's side (changed in Settings, or by the rail's own arrow) and moves it there. */
    fun railSideChanged() {
        val onRight = WeldSettings.isRailOnRight(activity)
        if (onRight == railOnRight) return
        railOnRight = onRight
        if (active && rail) placeRail(animated = WeldSettings.isAnimationsEnabled(activity))
    }

    /** The rail's arrow: to the other side, saved like the setting (and shown on the Settings
     * page at once, if that's the page beside it). */
    private fun moveRailToOtherSide() {
        val onRight = !railOnRight
        WeldSettings.setRailOnRight(activity, onRight)
        (currentPage() as? androidx.preference.PreferenceFragmentCompat)
            ?.findPreference<androidx.preference.TwoStatePreference>(WeldSettings.KEY_RAIL_ON_RIGHT)
            ?.isChecked = onRight
        railSideChanged()
    }

    /** Puts the rail before or after the page in the row, so it's on [railOnRight]'s side; the
     * move slides it across, the page sliding the other way. */
    private fun placeRail(animated: Boolean) {
        val row = barView.parent as? ViewGroup ?: return
        // A row lays out from the right in right-to-left languages.
        val rtl = row.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val railFirst = railOnRight == rtl
        if ((row.indexOfChild(barView) < row.indexOfChild(pageColumn)) == railFirst) return
        if (animated) {
            android.transition.TransitionManager.beginDelayedTransition(
                row,
                android.transition.ChangeBounds().apply {
                    // Only these two: inside them, lists rebuilding rows at the same moment (a
                    // Settings switch flipping) would be left where the slide caught them.
                    addTarget(barView)
                    addTarget(pageColumn)
                    duration = tabSlideMs(activity) * 2L
                    interpolator = android.view.animation.PathInterpolator(0.4f, 0f, 0.2f, 1f)
                },
            )
        }
        row.removeView(barView)
        val pageAt = row.indexOfChild(pageColumn)
        row.addView(barView, if (railFirst) pageAt else pageAt + 1)
        // In the same layout pass as the move, not after a later insets pass: the slide records
        // where the page ends up now, and padding arriving a frame later resized the page mid-
        // slide (its text re-wrapping and snapping back - seen moving the rail towards a cutout).
        padPageColumn()
    }

    /** A piece of the toolbar band, [roundLeft]/[roundRight]: its lower corner on that side
     * rounded, where the band ends (see WeldToolbarBand). */
    private fun drawBand(canvas: android.graphics.Canvas, paint: android.graphics.Paint, left: Float, right: Float, height: Float, roundLeft: Boolean, roundRight: Boolean) {
        if (right <= left || height <= 0f) return
        val r = minOf(WeldToolbarBand.RADIUS_DP * activity.resources.displayMetrics.density, right - left, height)
        val path = android.graphics.Path().apply {
            addRoundRect(
                android.graphics.RectF(left, 0f, right, height),
                floatArrayOf(0f, 0f, 0f, 0f, if (roundRight) r else 0f, if (roundRight) r else 0f, if (roundLeft) r else 0f, if (roundLeft) r else 0f),
                android.graphics.Path.Direction.CW,
            )
        }
        canvas.drawPath(path, paint)
    }

    /** The page's sides as last dispatched (system bars and camera cutout). */
    private var pageSides = Insets.NONE

    /** Keeps the page clear of the cutout or a sideways navigation bar on the side away from
     * the rail, and the rail clear of them on its own side, with its gaps (wider towards the
     * screen's edge). Both as view padding, set in one go: as Compose padding, the rail took its
     * new width a frame after a move, so the page beside it resized mid-slide. */
    private fun padPageColumn() {
        val sides = pageSides
        val near = (4 * activity.resources.displayMetrics.density).toInt()
        val far = (12 * activity.resources.displayMetrics.density).toInt()
        when {
            !active -> pageColumn.setPadding(0, 0, 0, 0)
            railOnRight -> pageColumn.setPadding(sides.left, 0, 0, 0)
            else -> pageColumn.setPadding(0, 0, sides.right, 0)
        }
        // The toolbar's own band: rounded only where the band ends, not where the rail's piece or
        // the cutout strip's carries it on.
        pageColumn.findViewById<com.google.android.material.appbar.AppBarLayout>(R.id.toolbar_layout)?.let { appBar ->
            // Its shadow, across the page's column (a cutout's strip included): square only where
            // the rail's piece carries it on.
            WeldToolbarBand.setShadowEnds(
                appBar,
                roundLeft = !(active && rail && !railOnRight),
                roundRight = !(active && rail && railOnRight),
            )
            if (!active || !rail) {
                WeldToolbarBand.setCorners(appBar, roundLeft = true, roundRight = true)
            } else {
                WeldToolbarBand.setCorners(
                    appBar,
                    roundLeft = railOnRight && pageColumn.paddingLeft == 0,
                    roundRight = !railOnRight && pageColumn.paddingRight == 0,
                )
            }
            barView.background?.invalidateSelf()
            pageColumn.foreground?.invalidateSelf()
        }
        if (rail) {
            if (!active) barView.setPadding(0, 0, 0, 0)
            else if (railOnRight) barView.setPadding(near, 0, far + sides.right, 0)
            else barView.setPadding(far + sides.left, 0, near, 0)
        }
    }

    /** The toolbar's lifted colour and its height (status bar included), see [attachRail]. */
    private var toolbarBandColor by mutableStateOf(Color.Transparent)
    private var toolbarBandHeight by mutableIntStateOf(0)

    /** What the Devices tab does when tapped. */
    private fun onDevicesTab() {
        val entry = selectedEntry
        val here = entry == ids.devices || entry == ids.controls || entry >= ids.firstDeviceId
        // Already on the list itself: nothing to reload (rebuilding it had both
        // pages' toolbar buttons showing for a moment) - only close Add by IP.
        val page = currentPage()
        if (here && page is ClipboardDevicesFragment) {
            page.handleWeldBack()
            return
        }
        // Tapping the current tab goes to its top level; another tab, to where it was left.
        val device = lastDevice
        if (!here && device != null) openDevice(device) else open(ids.devices)
    }

    /** What the Settings tab does when tapped. */
    private fun onSettingsTab() {
        val entry = selectedEntry
        val here = entry == ids.settings || entry == ids.about
        // On Settings' top level already: nothing; on a group's page, up to the top level.
        if (here && currentPage().let { it is SettingsFragment && !WeldSettings.isGroupPage(it) }) return
        open(if (here) ids.settings else lastSettingsEntry)
    }

    /** The tabs themselves, the same in the bar and the rail; [tabModifier] sizes each one. */
    @Composable
    private fun TabItems(selectedTab: Int, tabModifier: Modifier) {
        Tab(
            selected = selectedTab == 0,
            icon = { Icon(painterResource(R.drawable.ic_phonelink_36dp), null, Modifier.size(24.dp)) },
            label = stringResource(R.string.devices),
            modifier = tabModifier,
            onClick = ::onDevicesTab,
        )
        Tab(
            selected = selectedTab == 1,
            icon = { Icon(painterResource(R.drawable.ic_settings_24dp), null, Modifier.size(24.dp)) },
            label = stringResource(R.string.settings),
            modifier = tabModifier,
            onClick = ::onSettingsTab,
        )
        val extras = extraEntries
        if (extras.isNotEmpty()) {
            var expanded by remember { mutableStateOf(false) }
            Box(tabModifier) {
                Tab(
                    selected = selectedTab == 2,
                    icon = { Icon(Icons.Default.MoreVert, null, Modifier.size(24.dp)) },
                    label = stringResource(R.string.bottom_nav_more),
                    onClick = { expanded = true },
                    // The rail's tabs have a set height to fill; the bar's take their content's.
                    modifier = if (rail) Modifier.fillMaxSize() else Modifier.fillMaxWidth(),
                )
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    extras.forEach { extra ->
                        DropdownMenuItem(
                            text = { Text(extra.title) },
                            onClick = {
                                expanded = false
                                open(extra.id)
                            },
                        )
                    }
                }
            }
        }
    }

    /**
     * The tabs as a rail down the side, for landscape and wide screens: the same raised surface
     * and sliding pill as the bottom bar, standing upright and centred top to bottom - where the
     * thumbs are when a phone is held sideways. The search button, when it's in the bar
     * (Settings), sits just above it.
     */
    @Composable
    private fun Rail() {
        val showSearch = searchInBar && extraEntries.isEmpty()
        val tabCount = if (extraEntries.isEmpty()) 2 else 3
        val selectedTab = shownTab.takeIf { it < tabCount } ?: -1
        val onRight = railOnRight
        Column(
            Modifier
                .fillMaxHeight()
                // Its sides (clear of the camera cutout and a sideways navigation bar, and the
                // gaps) are the rail view's own padding, see [padPageColumn]; the toolbar band
                // behind it is the view's background.
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical))
                .padding(vertical = 8.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // The room for it opens smoothly, the tabs gliding aside, as the button pops into the
            // gap; leaving, it shrinks away first and then the gap closes behind it.
            AnimatedVisibility(
                visible = showSearch,
                // Not clipped while the gap opens and closes, and with room for the button's
                // shadow: it fades and scales with the button, not cut square around it.
                enter = expandVertically(
                    spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
                    expandFrom = Alignment.CenterVertically,
                    clip = false,
                ) + scaleIn(spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow), initialScale = 0.3f) + fadeIn(),
                exit = scaleOut(spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow), targetScale = 0.3f) +
                    fadeOut(tween(260, delayMillis = 60)) +
                    shrinkVertically(tween(320, delayMillis = 120, easing = FastOutSlowInEasing), shrinkTowards = Alignment.CenterVertically, clip = false),
                modifier = Modifier.shadowRoom(SEARCH_SHADOW_ROOM),
            ) {
                Box(Modifier.padding(start = SEARCH_SHADOW_ROOM, end = SEARCH_SHADOW_ROOM, top = SEARCH_SHADOW_ROOM, bottom = 16.dp + SEARCH_SHADOW_ROOM)) { SearchButton(travelPx = 0f) }
            }
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 6.dp,
                modifier = Modifier.weldShadow(RoundedCornerShape(28.dp), 8.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
            ) {
                Box(Modifier.padding(6.dp).width(RAIL_TAB_WIDTH)) {
                    TabIndicator(selectedTab, tabCount, RAIL_TAB_HEIGHT, vertical = true, Modifier.matchParentSize())
                    Column(verticalArrangement = Arrangement.spacedBy(TAB_SPACING)) {
                        TabItems(selectedTab, Modifier.fillMaxWidth().height(RAIL_TAB_HEIGHT))
                    }
                }
            }
            SideArrow(onRight, Modifier.padding(top = 12.dp))
        }
    }

    /**
     * A small round arrow under the rail, pointing to the other side of the screen: tapped, the
     * rail moves there (Settings > Bar on the right side). The arrow turns round as the rail
     * crosses, so it always points where a tap would send it.
     */
    @Composable
    private fun SideArrow(onRight: Boolean, modifier: Modifier) {
        val colors = MaterialTheme.colorScheme
        val haptics = LocalHapticFeedback.current
        val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
        // The glyph is mirrored in right-to-left languages; turned so it points left or right as seen.
        val pointsRightUnturned = !rtl
        val turn by animateFloatAsState(
            if (pointsRightUnturned == !onRight) 0f else 180f,
            tween(tabSlideMs(activity) * 2, easing = FastOutSlowInEasing),
            label = "railArrow",
        )
        val label = stringResource(if (onRight) R.string.weld_rail_move_left else R.string.weld_rail_move_right)
        Surface(
            shape = CircleShape,
            color = colors.surfaceContainerHigh,
            tonalElevation = 6.dp,
            border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.5f)),
            modifier = modifier
                .size(36.dp)
                .weldShadow(CircleShape, 4.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button) {
                    haptics.performHapticFeedback(HapticFeedbackType.VirtualKey)
                    moveRailToOtherSide()
                }
                .semantics { contentDescription = label },
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                    // Read while composing, not in a layer block: moving the rail across re-parents this view,
                    // and a layer then stops noticing the angle change.
                    modifier = Modifier.size(22.dp).rotate(turn),
                )
            }
        }
    }

    @Composable
    private fun Bar() {
        val showSearch = searchInBar && extraEntries.isEmpty()
        val animated = remember { WeldSettings.isAnimationsEnabled(activity) }
        // Dragged up (see [searchLift]) it's partly out of the bar: the bar narrows along with it,
        // to narrower than without the button, the tabs closer together (LIFTED_BAR_INSET).
        val lift = if (searchDraggable) searchLift else 0f
        // A touch wider with the search button, growing and shrinking along with it - only a
        // touch, so the tabs hardly move.
        val sideInset by animateDpAsState(
            if (showSearch) androidx.compose.ui.unit.lerp(SEARCH_BAR_INSET, LIFTED_BAR_INSET, lift) else BAR_INSET,
            if (animated) spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow) else androidx.compose.animation.core.snap(),
            label = "barInset",
        )
        var surfaceHeight by remember { mutableIntStateOf(0) }
        // Room above the bar for a raised button (and its shadow), so it's never cut off - and
        // the pages' content keeps clear of it.
        val headroom by animateDpAsState(
            if (showSearch) SEARCH_LIFT_ROOM * lift else 0.dp,
            if (animated) spring(stiffness = Spring.StiffnessMedium) else androidx.compose.animation.core.snap(),
            label = "searchHeadroom",
        )
        // Icon and label sit centred in their tab, search button or not: the highlight reaches
        // as far on both sides of them (partly under the search button) rather than further
        // towards the middle.
        // Content scrolling under the bar fades out into the page background instead of meeting a
        // hard edge. Only drawn, never touch-handling: taps on the fade fall through to the content.
        val background = MaterialTheme.colorScheme.background
        Box(
            Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        0f to background.copy(alpha = 0f),
                        0.5f to background.copy(alpha = 0.9f),
                        1f to background,
                    ),
                )
                .padding(top = 24.dp + headroom)
                .navigationBarsPadding()
                .padding(start = sideInset, end = sideInset, bottom = 12.dp),
        ) {
            // Depth without decoration: a slightly raised surface tone, a real shadow, and a
            // hairline edge so the bar reads as an object sitting above the content rather than
            // a flat strip painted onto it.
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 6.dp,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .weldShadow(RoundedCornerShape(28.dp), 12.dp)
                    .onSizeChanged { surfaceHeight = it.height },
            ) {
                val tabCount = if (extraEntries.isEmpty()) 2 else 3
                // What's highlighted follows the page on screen (see [shownTab]); what a tap does
                // follows the entry already selected.
                val selectedTab = shownTab.takeIf { it < tabCount } ?: -1
                BoxWithConstraints(Modifier.padding(6.dp)) {
                // The selection is one pill sliding from tab to tab (under the search button, when
                // there is one), rather than each tab lighting up on its own.
                val tabWidth = (maxWidth - TAB_SPACING * (tabCount - 1)) / tabCount
                TabIndicator(selectedTab, tabCount, tabWidth, vertical = false, Modifier.matchParentSize())
                Row(
                    horizontalArrangement = Arrangement.spacedBy(TAB_SPACING),
                ) {
                    TabItems(selectedTab, Modifier.weight(1f))
                }
                }
            }
            // The search's own button, optional (Settings): inside the bar, over the seam between
            // the two tabs, its shadow falling on both - the tabs keep their full width
            // underneath, so they're as easy to reach as without it.
            AnimatedVisibility(
                visible = showSearch,
                enter = scaleIn(spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                // Leaving as it came: shrinking over as long, just without the bounce - a quick
                // fade had it gone before the bar had moved at all.
                exit = scaleOut(spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)) +
                    fadeOut(tween(260, delayMillis = 60)),
                // Room for its shadow in the fade's layer, so the shadow comes and goes with it.
                // Centred on the bar (the room above it is padding), raised by [lift]: at 1 its
                // centre on the bar's top edge.
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset { androidx.compose.ui.unit.IntOffset(0, (-lift * surfaceHeight / 2f).roundToInt()) }
                    .shadowRoom(SEARCH_SHADOW_ROOM),
            ) {
                Box(Modifier.padding(SEARCH_SHADOW_ROOM)) { SearchButton(travelPx = surfaceHeight / 2f) }
            }
        }
    }

    /**
     * The round search button over the middle of the bar. Pressed, it sinks a little and fills
     * with the full accent colour; let go, a click from the vibration motor, the magnifier gives
     * a small turn and a ring ripples out from the button as the search opens.
     */
    @Composable
    private fun SearchButton(travelPx: Float) {
        val colors = MaterialTheme.colorScheme
        val haptics = LocalHapticFeedback.current
        val scope = rememberCoroutineScope()
        val interaction = remember { MutableInteractionSource() }
        val pressed by interaction.collectIsPressedAsState()
        // Springs that settle rather than wobble, and the shadow sinking with the button instead
        // of jumping, so a press reads as one smooth motion.
        val scale by animateFloatAsState(
            if (pressed) 0.92f else 1f,
            spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow),
            label = "searchPress",
        )
        val elevation by animateDpAsState(if (pressed) 2.dp else 6.dp, tween(140), label = "searchShadow")
        val container by animateColorAsState(if (pressed) colors.primary else colors.primaryContainer, tween(140), label = "searchFill")
        val content by animateColorAsState(if (pressed) colors.onPrimary else colors.onPrimaryContainer, tween(140), label = "searchGlyph")
        val pulse = remember { Animatable(1f) }
        val turn = remember { Animatable(0f) }
        val ring = colors.primary
        val label = stringResource(R.string.weld_search)
        // Solid, not flat: lit a touch from above, darker towards the bottom.
        val fill = Brush.verticalGradient(listOf(lerp(container, Color.White, 0.10f), container, lerp(container, Color.Black, 0.10f)))
        Surface(
            shape = CircleShape,
            color = Color.Transparent,
            // A rim in the bar's own colour sets it apart from the tab pill it partly covers.
            border = BorderStroke(3.dp, colors.surfaceContainerHigh),
            modifier = Modifier
                .size(SEARCH_BUTTON_SIZE)
                .drawBehind {
                    // The ring rippling out after a tap (drawn outside the button's bounds).
                    val p = pulse.value
                    if (p < 1f) {
                        drawCircle(
                            color = ring.copy(alpha = 0.5f * (1f - p)),
                            radius = size.minDimension / 2f * (1f + 0.7f * p),
                            style = Stroke(width = (4f - 3f * p) * density),
                        )
                    }
                }
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                // Painted, not cast: it fades and scales in with the button when the button
                // appears, rather than popping in boxed once the button has settled.
                .weldShadow(CircleShape) { elevation }
                // Dragged up or down (Settings), it slides along the bar - from its middle to its
                // top edge - and stays where it's let go; a tick at either end.
                .then(
                    if (!searchDraggable || travelPx <= 0f) Modifier else Modifier.pointerInput(travelPx) {
                        detectVerticalDragGestures(
                            onDragEnd = { WeldSettings.setSearchLift(activity, searchLift) },
                            onDragCancel = { WeldSettings.setSearchLift(activity, searchLift) },
                        ) { change, dragAmount ->
                            change.consume()
                            val before = searchLift
                            searchLift = (searchLift - dragAmount / travelPx).coerceIn(0f, 1f)
                            if (before != searchLift && (searchLift == 0f || searchLift == 1f)) {
                                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            }
                        }
                    },
                )
                .clickable(interactionSource = interaction, indication = null, role = Role.Button) {
                    haptics.performHapticFeedback(HapticFeedbackType.VirtualKey)
                    scope.launch {
                        launch { pulse.snapTo(0f); pulse.animateTo(1f, tween(480, easing = FastOutSlowInEasing)) }
                        launch {
                            turn.animateTo(-18f, tween(120, easing = FastOutSlowInEasing))
                            turn.animateTo(0f, spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow))
                        }
                        WeldSearch.open(activity)
                    }
                }
                .semantics { contentDescription = label },
        ) {
            Box(Modifier.background(fill), contentAlignment = Alignment.Center) {
                Icon(
                    painterResource(R.drawable.ic_weld_search_24dp),
                    contentDescription = null,
                    tint = content,
                    modifier = Modifier.size(26.dp).graphicsLayer { rotationZ = turn.value },
                )
            }
        }
    }

    /**
     * The selected tab's pill: a solid piece raised from the bar (a soft shadow, lit a touch from
     * above, a hairline edge) that slides to the tab tapped - passing under the search button
     * between the two - and fades away when no tab is selected. [tabSize] is each tab's length
     * along the bar (its width), or the rail when [vertical] (its height).
     */
    @Composable
    private fun TabIndicator(selectedTab: Int, tabCount: Int, tabSize: androidx.compose.ui.unit.Dp, vertical: Boolean, modifier: Modifier) {
        val colors = MaterialTheme.colorScheme
        val position by animateFloatAsState(
            maxOf(selectedTab, 0).toFloat(),
            tween(tabSlideMs(activity), easing = FastOutSlowInEasing),
            label = "tabIndicator",
        )
        val alpha by animateFloatAsState(if (selectedTab >= 0) 1f else 0f, tween(tabSlideMs(activity)), label = "tabIndicatorAlpha")
        val container = colors.secondaryContainer
        Box(
            modifier.graphicsLayer { this.alpha = alpha },
        ) {
            Box(
                if (vertical) {
                    Modifier
                        .offset(y = (tabSize + TAB_SPACING) * position)
                        .height(tabSize)
                        .fillMaxWidth()
                } else {
                    Modifier
                        .offset(x = (tabSize + TAB_SPACING) * position)
                        .width(tabSize)
                        .fillMaxHeight()
                }
                    .weldShadow(TAB_SHAPE, 3.dp)
                    .clip(TAB_SHAPE)
                    .background(Brush.verticalGradient(listOf(lerp(container, Color.White, 0.06f), container, lerp(container, Color.Black, 0.05f))))
                    .border(1.dp, colors.outlineVariant.copy(alpha = 0.35f), TAB_SHAPE),
            )
        }
    }

    /** One tab: the selection highlight wraps icon *and* label as a single pill - Material3's
     * NavigationBarItem only highlights the icon, which left the label hanging outside it. */
    @Composable
    private fun Tab(
        selected: Boolean,
        icon: @Composable () -> Unit,
        label: String,
        onClick: () -> Unit,
        modifier: Modifier,
        contentPadding: PaddingValues = PaddingValues(0.dp),
    ) {
        val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
        val colors = MaterialTheme.colorScheme
        // The highlight itself is [TabIndicator], sliding underneath; the tab only recolours.
        val content by animateColorAsState(if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant, tween(tabSlideMs(activity)), label = "tabContent")
        Column(
            modifier = modifier
                .clip(TAB_SHAPE)
                // A light tick, like the system's own tab bars.
                .clickable {
                    haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.SegmentTick)
                    onClick()
                }
                .padding(vertical = 8.dp)
                .padding(contentPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
        ) {
            CompositionLocalProvider(LocalContentColor provides content) {
                icon()
                Text(
                    label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                )
            }
        }
    }

    companion object {
        private const val TAG_DEVICES_PAGE = "weld_tab_devices"
        private const val TAG_SETTINGS_PAGE = "weld_tab_settings"
        private const val TAG_HISTORY_PAGE = "weld_history"
        private val TAB_SPACING = 4.dp
        private val TAB_SHAPE = RoundedCornerShape(22.dp)
        private val RAIL_TAB_WIDTH = 80.dp
        private val RAIL_TAB_HEIGHT = 64.dp
        /** As long as the pages' own slide (anim/weld_tab_*, per Settings > Animation speed), so
         * bar and page move as one. */
        /** Opening a page below the current one and leaving it again, at the chosen speed - for
         * pages shown inside another (a device's feature settings); null with animations off. */
        fun subPageAnimations(context: Context): Pair<Int, Int>? {
            if (!WeldSettings.isAnimationsEnabled(context)) return null
            return when (WeldSettings.animationSpeed(context)) {
                WeldSettings.AnimationSpeed.VERY_FAST -> R.anim.weld_page_in_deeper_veryfast to R.anim.weld_page_out_shallower_veryfast
                WeldSettings.AnimationSpeed.FAST -> R.anim.weld_page_in_deeper_fast to R.anim.weld_page_out_shallower_fast
                WeldSettings.AnimationSpeed.NORMAL -> R.anim.weld_page_in_deeper to R.anim.weld_page_out_shallower
                WeldSettings.AnimationSpeed.RELAXED -> R.anim.weld_page_in_deeper_relaxed to R.anim.weld_page_out_shallower_relaxed
            }
        }

        /** A device's page replacing another beside the Devices list: enter and exit animations
         * at the chosen speed, or null with animations off. */
        fun paneAnimations(context: Context): Pair<Int, Int>? {
            if (!WeldSettings.isAnimationsEnabled(context)) return null
            return when (WeldSettings.animationSpeed(context)) {
                WeldSettings.AnimationSpeed.VERY_FAST -> R.anim.weld_pane_in_veryfast to R.anim.weld_pane_out_veryfast
                WeldSettings.AnimationSpeed.FAST -> R.anim.weld_pane_in_fast to R.anim.weld_pane_out_fast
                WeldSettings.AnimationSpeed.NORMAL -> R.anim.weld_pane_in to R.anim.weld_pane_out
                WeldSettings.AnimationSpeed.RELAXED -> R.anim.weld_pane_in_relaxed to R.anim.weld_pane_out_relaxed
            }
        }

        private fun tabSlideMs(context: Context) = when (WeldSettings.animationSpeed(context)) {
            WeldSettings.AnimationSpeed.VERY_FAST -> 65
            WeldSettings.AnimationSpeed.FAST -> 100
            WeldSettings.AnimationSpeed.NORMAL -> 150
            WeldSettings.AnimationSpeed.RELAXED -> 210
        }
        private const val KEY_CLASSIC_DRAWER = "weld_classic_navigation_drawer"
        /** From this window width on, the rail is used even upright (tablets, unfolded foldables). */
        private const val RAIL_MIN_WIDTH_DP = 600

        fun isClassicDrawerPreferred(context: Context): Boolean =
            PreferenceManager.getDefaultSharedPreferences(context).getBoolean(KEY_CLASSIC_DRAWER, false)

        fun setClassicDrawerPreferred(context: Context, value: Boolean) =
            PreferenceManager.getDefaultSharedPreferences(context).edit().putBoolean(KEY_CLASSIC_DRAWER, value).apply()

        /** Weld's navigation, on every screen size - unless the classic design is chosen. */
        fun isEnabled(context: Context): Boolean = !isClassicDrawerPreferred(context)

        /** From this window width on (Material's "expanded"), a device opens beside the Devices
         * list instead of in its place. */
        private const val LIST_DETAIL_MIN_WIDTH_DP = 840

        /** Whether the Devices page shows the list and the selected device side by side. */
        fun isListDetail(context: Context): Boolean =
            isEnabled(context) && usesRail(context) && context.resources.configuration.screenWidthDp >= LIST_DETAIL_MIN_WIDTH_DP

        /** The rail rather than the bottom bar: sideways, or a wide window either way up. */
        fun usesRail(context: Context): Boolean {
            val config = context.resources.configuration
            return config.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE ||
                config.screenWidthDp >= RAIL_MIN_WIDTH_DP
        }

        private val instances = java.util.WeakHashMap<android.app.Activity, WeldBottomNav>()

        /** The bar attached to [activity], if any - for Weld pages to report inner-view changes. */
        fun of(activity: android.app.Activity?): WeldBottomNav? = activity?.let { instances[it] }

        /** Returns null (leaving upstream's navigation untouched) when disabled, or when the layout
         * lacks the view this screen shape needs. */
        fun attachIfEnabled(
            activity: AppCompatActivity,
            drawerLayout: DrawerLayout?,
            navigationView: NavigationView,
            barView: ComposeView?,
            railView: ComposeView?,
            pageColumn: View,
            contentView: View,
            ids: MenuIds,
            currentDevice: () -> String?,
            openDevice: (String) -> Unit,
        ): WeldBottomNav? {
            barView?.isVisible = false
            railView?.isVisible = false
            val rail = usesRail(activity)
            val view = (if (rail) railView else barView)
            if (view == null || !isEnabled(activity)) return null
            return WeldBottomNav(activity, drawerLayout, navigationView, view, rail, pageColumn, contentView, ids, currentDevice, openDevice)
                .also { it.attach() }
                .also { instances[activity] = it }
        }

        private fun flatten(menu: Menu): List<MenuItem> = buildList {
            for (i in 0 until menu.size()) {
                val item = menu.getItem(i)
                if (item.hasSubMenu()) addAll(flatten(item.subMenu!!)) else add(item)
            }
        }
    }
}
