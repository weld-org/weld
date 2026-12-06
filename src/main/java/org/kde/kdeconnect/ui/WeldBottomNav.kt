/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */

package org.kde.kdeconnect.ui

import android.content.Context
import android.view.Menu
import android.view.MenuItem
import android.view.View
import androidx.activity.OnBackPressedCallback
import androidx.annotation.DrawableRes
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.drawerlayout.widget.DrawerLayout
import androidx.preference.PreferenceManager
import com.google.android.material.navigation.NavigationView
import org.kde.kdeconnect.ui.compose.KdeTheme
import org.kde.kdeconnect_tp.R

/**
 * Weld's floating bottom navigation bar for phones, replacing upstream's hamburger drawer.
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
 * Tablets keep upstream's permanent sidebar: the wide layout has no DrawerLayout and no bar view.
 */
class WeldBottomNav private constructor(
    private val activity: AppCompatActivity,
    private val drawerLayout: DrawerLayout,
    private val navigationView: NavigationView,
    private val barView: ComposeView,
    private val contentView: View,
    private val ids: MenuIds,
) {
    /** Upstream's (private) menu ids, handed over by MainActivity. */
    data class MenuIds(val devices: Int, val controls: Int, val settings: Int, val about: Int, val firstDeviceId: Int)

    private class ExtraEntry(val id: Int, val title: String)

    private var selectedEntry by mutableIntStateOf(0)
    private var extraEntries by mutableStateOf<List<ExtraEntry>>(emptyList())
    private var active = true

    /** With the bar, every device is opened from the Devices list, so back from one should return
     * there - upstream only does that for unconnected devices (connected ones are drawer entries). */
    val isActive: Boolean get() = active

    /** About lives inside Settings in this layout, so back from it returns to Settings rather
     * than upstream's default (the device list). Registered after upstream's own back callbacks
     * so it takes priority while enabled. */
    private val aboutBackCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = open(ids.settings)
    }

    fun onEntrySelected(entry: Int) {
        selectedEntry = entry
        aboutBackCallback.isEnabled = active && entry == ids.about
    }

    fun registerBackCallback() = activity.onBackPressedDispatcher.addCallback(aboutBackCallback)

    fun unregisterBackCallback() = aboutBackCallback.remove()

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
        extraEntries = items
            .filter { it.itemId !in known && it.itemId < ids.firstDeviceId }
            .map { ExtraEntry(it.itemId, it.title.toString()) }
    }

    private fun open(id: Int) {
        navigationView.menu.performIdentifierAction(id, 0)
    }

    private fun fallBackToDrawer() {
        active = false
        aboutBackCallback.isEnabled = false
        barView.isVisible = false
        contentView.updatePadding(bottom = 0)
        drawerLayout.setDrawerLockMode(DrawerLayout.LOCK_MODE_UNLOCKED)
        activity.supportActionBar?.setDisplayHomeAsUpEnabled(true)
    }

    private fun attach() {
        drawerLayout.setDrawerLockMode(DrawerLayout.LOCK_MODE_LOCKED_CLOSED)
        activity.supportActionBar?.setDisplayHomeAsUpEnabled(false)
        barView.isVisible = true
        // Content ends where the floating bar starts, so nothing scrolls out of reach behind it.
        barView.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            if (active) contentView.updatePadding(bottom = v.height)
        }
        barView.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        barView.setContent { KdeTheme(activity) { Bar() } }
    }

    @Composable
    private fun Bar() {
        val entry = selectedEntry
        Box(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 12.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(32.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                tonalElevation = 3.dp,
                shadowElevation = 8.dp,
            ) {
                NavigationBar(
                    containerColor = Color.Transparent,
                    tonalElevation = 0.dp,
                    windowInsets = WindowInsets(0),
                ) {
                    Tab(
                        selected = entry == ids.devices || entry >= ids.firstDeviceId,
                        icon = R.drawable.ic_phonelink_36dp,
                        label = R.string.devices,
                        onClick = { open(ids.devices) },
                    )
                    Tab(
                        selected = entry == ids.controls,
                        icon = R.drawable.ic_baseline_content_paste_24,
                        label = R.string.bottom_nav_controls,
                        onClick = { open(ids.controls) },
                    )
                    Tab(
                        selected = entry == ids.settings || entry == ids.about,
                        icon = R.drawable.ic_settings_24dp,
                        label = R.string.settings,
                        onClick = { open(ids.settings) },
                    )
                    val extras = extraEntries
                    if (extras.isNotEmpty()) {
                        var expanded by remember { mutableStateOf(false) }
                        NavigationBarItem(
                            selected = extras.any { it.id == entry },
                            onClick = { expanded = true },
                            icon = {
                                Box {
                                    Icon(Icons.Default.MoreVert, contentDescription = null)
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
                            },
                            label = { Text(stringResource(R.string.bottom_nav_more)) },
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun androidx.compose.foundation.layout.RowScope.Tab(
        selected: Boolean,
        @DrawableRes icon: Int,
        label: Int,
        onClick: () -> Unit,
    ) {
        NavigationBarItem(
            selected = selected,
            onClick = onClick,
            icon = { Icon(painterResource(icon), contentDescription = null, modifier = Modifier.padding(2.dp)) },
            label = { Text(stringResource(label)) },
        )
    }

    companion object {
        private const val KEY_CLASSIC_DRAWER = "weld_classic_navigation_drawer"
        // Matches the layout-w820dp qualifier: at and above this, upstream's sidebar layout is used.
        private const val SIDEBAR_MIN_WIDTH_DP = 820

        fun isClassicDrawerPreferred(context: Context): Boolean =
            PreferenceManager.getDefaultSharedPreferences(context).getBoolean(KEY_CLASSIC_DRAWER, false)

        fun setClassicDrawerPreferred(context: Context, value: Boolean) =
            PreferenceManager.getDefaultSharedPreferences(context).edit().putBoolean(KEY_CLASSIC_DRAWER, value).apply()

        /** Whether this screen width uses the phone (drawer) layout at all. */
        fun isPhoneLayout(context: Context): Boolean =
            context.resources.configuration.screenWidthDp < SIDEBAR_MIN_WIDTH_DP

        fun isEnabled(context: Context): Boolean = isPhoneLayout(context) && !isClassicDrawerPreferred(context)

        /** Returns null (leaving upstream's navigation untouched) when disabled, or on the wide
         * sidebar layout, which has no DrawerLayout and no bar view. */
        fun attachIfEnabled(
            activity: AppCompatActivity,
            drawerLayout: DrawerLayout?,
            navigationView: NavigationView,
            barView: ComposeView?,
            contentView: View,
            ids: MenuIds,
        ): WeldBottomNav? {
            if (drawerLayout == null || barView == null || !isEnabled(activity)) {
                barView?.isVisible = false
                return null
            }
            return WeldBottomNav(activity, drawerLayout, navigationView, barView, contentView, ids).also { it.attach() }
        }

        private fun flatten(menu: Menu): List<MenuItem> = buildList {
            for (i in 0 until menu.size()) {
                val item = menu.getItem(i)
                if (item.hasSubMenu()) addAll(flatten(item.subMenu!!)) else add(item)
            }
        }
    }
}
