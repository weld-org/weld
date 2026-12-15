/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */

package org.kde.kdeconnect.ui.compose.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

/**
 * A dialog that only tells something: a tap anywhere on it closes it, not only outside it or on
 * OK. Its text scrolls when it doesn't fit (eg. sideways), fading out towards an edge with more
 * beyond it rather than being cut along a line. Not for dialogs that ask something or take input:
 * a stray tap there would lose it.
 *
 * Inside [content], something that has its own tap (a copy button, a link) keeps it.
 */
@Composable
fun WeldInfoDialog(
    title: String,
    onDismiss: () -> Unit,
    icon: Painter? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val closeOnTap = Modifier.clickable(interactionSource = null, indication = null, onClick = onDismiss)
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = closeOnTap,
        icon = icon?.let { { Icon(it, contentDescription = null) } },
        title = { Text(title, closeOnTap) },
        text = {
            val scroll = rememberScrollState()
            Column(
                closeOnTap
                    .scrollHint(scroll, MaterialTheme.colorScheme.onSurfaceVariant)
                    .scrollEdgeFade(scroll)
                    .verticalScroll(scroll)
                    // Clear of the thumb at the right edge.
                    .padding(end = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                content = content,
            )
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.ok)) } },
    )
}

/** [WeldInfoDialog] with just a paragraph (or a few, separated by blank lines). */
@Composable
fun WeldInfoDialog(title: String, text: String, onDismiss: () -> Unit, icon: Painter? = null) {
    WeldInfoDialog(title, onDismiss, icon) {
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}
