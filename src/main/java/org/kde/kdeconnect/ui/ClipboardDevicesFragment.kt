/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */

package org.kde.kdeconnect.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.fragment.app.Fragment
import org.kde.kdeconnect.ui.compose.KdeTheme
import org.kde.kdeconnect.ui.compose.screen.clipboard.ClipboardDevicesPageContent
import org.kde.kdeconnect_tp.R

/** The Devices page shown inside MainActivity (Controls tab / "Device controls" menu entry),
 * rather than as its own Activity - same content as ClipboardDevicesActivity. */
class ClipboardDevicesFragment : Fragment() {
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                KdeTheme(requireContext()) {
                    ClipboardDevicesPageContent(onOpenDevice = { device ->
                        (activity as? MainActivity)?.onDeviceSelected(device.deviceId, fromDeviceList = true)
                    })
                }
            }
        }

    override fun onResume() {
        super.onResume()
        (activity as? AppCompatActivity)?.supportActionBar?.apply {
            setTitle(R.string.clipboard_devices_title)
            subtitle = null
        }
    }
}
