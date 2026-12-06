/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */
package org.kde.kdeconnect.plugins.clipboard

import android.content.Context
import android.util.AttributeSet
import androidx.preference.PreferenceViewHolder
import androidx.preference.SwitchPreference
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.kde.kdeconnect_tp.R

/**
 * A SwitchPreference whose row keeps a short one-line summary, with a small (i) icon next to the
 * title that shows the full explanation in a dialog instead - the long paragraphs this screen
 * used to show inline for the Shizuku sync switch and the experimental direct-read switch made
 * the screen feel dense; detail is still all there, just a tap away rather than always on screen.
 *
 * The info icon lives in the title/summary ("content") area, not next to the switch - tried that
 * first (combined into the switch's own widgetLayoutResource) and confirmed on-device it was too
 * easy to mis-tap one for the other, two small adjacent targets right at the row's edge. Putting
 * it over on the title side, with the switch's own full padding as a real gap between them, is
 * both a bigger overall tap target (title/summary area, not just a tiny icon) and structurally far
 * enough from the switch to not be confused for it. This does mean tapping the title/summary no
 * longer toggles the switch the way a stock SwitchPreference's full row does - only the switch
 * itself still toggles - which several Android settings screens already do for exactly this
 * "row carries extra detail" case.
 *
 * Uses its own layoutResource (preference_switch_with_info.xml, a field-for-field copy of the
 * library's stock preference_material.xml plus the info icon) rather than touching
 * widgetLayoutResource at all - the switch itself keeps the library's own default widget layout
 * completely untouched, so there's no chance of it rendering any differently from "skip sensitive"
 * or any other SwitchPreference on this screen.
 */
class InfoSwitchPreference(context: Context, attrs: AttributeSet?) : SwitchPreference(context, attrs) {
    init {
        layoutResource = R.layout.preference_switch_with_info
        // Confirmed on-device these two switches otherwise end up with icon space reserved
        // (a blank 56dp leading gap, pushing title/summary to the right) while "skip sensitive" -
        // a plain, untouched SwitchPreference, same style chain - does not. Forcing it off here
        // matches that row's actual rendering regardless of whatever is causing the difference.
        isIconSpaceReserved = false
    }

    var fullDescription: CharSequence? = null

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        holder.findViewById(R.id.content)?.setOnClickListener {
            MaterialAlertDialogBuilder(context)
                .setTitle(title)
                .setMessage(fullDescription ?: summary)
                .setPositiveButton(android.R.string.ok, null)
                .show()
        }
    }
}
