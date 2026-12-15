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
import org.kde.kdeconnect_tp.R

/**
 * A switch row whose body opens a sub-page ([onOpenSubpage]) while the switch itself toggles -
 * Android Settings' "primary switch" pattern. Taps on the body are consumed by its own click
 * listener; everything else on the row falls through to the stock SwitchPreference toggle.
 */
class SubpageSwitchPreference(context: Context, attrs: AttributeSet?) : SwitchPreference(context, attrs) {
    init {
        layoutResource = R.layout.preference_switch_with_subpage
    }

    var onOpenSubpage: (() -> Unit)? = null

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        holder.findViewById(R.id.content)?.setOnClickListener { onOpenSubpage?.invoke() }
        (holder.findViewById(android.R.id.summary) as? android.widget.TextView)?.apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
    }
}
