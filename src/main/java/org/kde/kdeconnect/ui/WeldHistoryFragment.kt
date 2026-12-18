/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */
package org.kde.kdeconnect.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.view.MenuProvider
import androidx.core.view.doOnPreDraw
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import org.kde.kdeconnect.WeldMessageLog
import org.kde.kdeconnect.ui.compose.KdeTheme
import org.kde.kdeconnect.ui.compose.components.UnderToolbar
import org.kde.kdeconnect.ui.compose.screen.history.HistorySelection
import org.kde.kdeconnect.ui.compose.screen.history.WeldHistoryScreen
import org.kde.kdeconnect_tp.R

/**
 * The app's history, the toolbar's History button: a page of its own, opened over whichever page
 * is shown - the tab stays as it is - and back returns to that page (see
 * [WeldBottomNav.openHistoryPage]). Kept once built, hidden while another page shows, as the tab
 * pages are: building it takes a moment, every time.
 *
 * It comes in over the page it's opened from - fading in, settling from a little to the right -
 * once built: unseen until then, so building (the first time) isn't inside its entrance.
 */
class WeldHistoryFragment : Fragment(), WeldBottomNav.BackHandler {
    /** On screen (not hidden behind another page): left, the history goes back to a fresh start. */
    private var onScreen by mutableStateOf(true)
    private var confirmClear by mutableStateOf(false)

    /** Built and drawn once (see [comeIn]). */
    private var built = false
    private var entranceWaiting = false

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                KdeTheme(requireContext()) {
                    UnderToolbar {
                        LaunchedEffect(Unit) {
                            // The frame that builds it, then one more: anything started now plays in full.
                            withFrameNanos { }
                            withFrameNanos { }
                            built = true
                            if (entranceWaiting) playEntrance()
                        }
                        Box(
                            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
                            contentAlignment = Alignment.TopCenter,
                        ) {
                            // Short screens (landscape) use more of their width: the filters then fit
                            // beside the search, leaving more height for the list.
                            val short = LocalConfiguration.current.screenHeightDp < 500
                            WeldHistoryScreen(Modifier.widthIn(max = if (short) 900.dp else 640.dp), onScreen = onScreen)
                        }
                        if (confirmClear) ClearDialog()
                    }
                }
            }
        }

    @androidx.compose.runtime.Composable
    private fun ClearDialog() {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.weld_history_clear_confirm)) },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text(stringResource(android.R.string.cancel)) }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    WeldMessageLog.clear(requireContext())
                }) {
                    Text(stringResource(R.string.weld_history_clear), color = MaterialTheme.colorScheme.error)
                }
            },
        )
    }

    private val menuProvider = object : MenuProvider {
        override fun onCreateMenu(menu: Menu, menuInflater: MenuInflater) {
            menu.add(Menu.NONE, R.id.weld_menu_clear_history, Menu.NONE, R.string.weld_history_clear).apply {
                setIcon(R.drawable.ic_delete)
                setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
            }
        }

        override fun onMenuItemSelected(menuItem: MenuItem): Boolean {
            if (menuItem.itemId != R.id.weld_menu_clear_history) return false
            confirmClear = true
            return true
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        requireActivity().addMenuProvider(menuProvider, viewLifecycleOwner, Lifecycle.State.RESUMED)
    }

    // Back while on screen, asked before any other: the page under it is only hidden, and its own
    // back (a device's page has one) would otherwise go on acting from under the history.
    private val backCallback = object : androidx.activity.OnBackPressedCallback(true) {
        override fun handleOnBackPressed() {
            if (handleWeldBack()) return
            // Not the history's to handle: on to the rest, as if it weren't here.
            isEnabled = false
            activity?.onBackPressedDispatcher?.onBackPressed()
            isEnabled = true
        }
    }

    override fun onPause() {
        backCallback.remove()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        // Added again each time it shows: last added, first asked.
        backCallback.remove()
        requireActivity().onBackPressedDispatcher.addCallback(backCallback)
        onScreen = true
        (activity as? AppCompatActivity)?.supportActionBar?.apply {
            setTitle(R.string.weld_history)
            subtitle = null
        }
        if (comeInNext) {
            comeInNext = false
            comeIn()
        }
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (hidden) {
            onScreen = false
            view?.animate()?.cancel()
            view?.alpha = 1f
            view?.translationX = 0f
        }
    }

    /** Comes in over the page left (a still of it lies under this one meanwhile, see
     * [WeldBottomNav.dropUnderlay]): once built, or at once if it was already. */
    private fun comeIn() {
        val page = view ?: return
        if (!WeldSettings.isAnimationsEnabled(requireContext())) {
            WeldBottomNav.of(activity)?.dropUnderlay()
            return
        }
        page.animate().cancel()
        page.alpha = 0f
        page.translationX = 0.06f * page.width
        if (built) {
            page.doOnPreDraw { playEntrance() }
        } else {
            entranceWaiting = true
            // Never left unseen, should that not come.
            page.postDelayed({ if (entranceWaiting) playEntrance() }, 800)
        }
    }

    private fun playEntrance() {
        entranceWaiting = false
        val page = view ?: return
        page.translationX = 0.06f * page.width
        page.animate()
            .alpha(1f)
            .translationX(0f)
            .setDuration((220 * WeldSettings.animationScale(page.context)).toLong())
            .setInterpolator(androidx.interpolator.view.animation.LinearOutSlowInInterpolator())
            .withEndAction {
                page.alpha = 1f
                page.translationX = 0f
                WeldBottomNav.of(activity)?.dropUnderlay()
            }
            .start()
    }

    // Back: entries chosen are let go of first; then back to the page it was opened over.
    override val hasWeldBack: Boolean get() = true

    override fun handleWeldBack(): Boolean {
        if (HistorySelection.clearIfAny()) return true
        return WeldBottomNav.of(activity)?.backFromHistory() == true
    }

    companion object {
        /** Set by [WeldBottomNav.openHistoryPage]: the next showing comes in over the page left. */
        internal var comeInNext = false

        /**
         * The toolbar's History button, after search, on every Weld page (the same buttons in the
         * same places whichever tab is shown).
         */
        fun addMenuItem(menu: Menu, activity: androidx.fragment.app.FragmentActivity) {
            if (!WeldBottomNav.isEnabled(activity) || menu.findItem(R.id.weld_menu_history) != null) return
            menu.add(Menu.NONE, R.id.weld_menu_history, Menu.NONE, R.string.weld_history).apply {
                setIcon(R.drawable.ic_weld_history_24dp)
                setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
                setOnMenuItemClickListener {
                    open(activity)
                    true
                }
            }
        }

        /** Opens the history over the page shown. */
        fun open(activity: androidx.fragment.app.FragmentActivity) {
            WeldBottomNav.of(activity)?.openHistoryPage()
        }
    }
}
