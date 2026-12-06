// SPDX-FileCopyrightText: 2026 Marco
//
// SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL

package org.kde.kdeconnect.plugins.clipboard;

import android.content.ClipData;

// Called from ClipboardMonitorUserService (running as the shell user) back into the app
// whenever it sees a clipboard-access-denied line from logcat.
//
// clip is non-null only when the experimental "direct read" mode is on (see
// ClipboardListener.isShizukuDirectReadPreferenceEnabled): the shell process already read the
// clipboard itself (a plain one-shot getPrimaryClip() - confirmed working from shell, unlike a
// registered OnPrimaryClipChangedListener, which this Android version simply never delivers to a
// shell-uid process) and sends the ClipData across directly, letting the app skip the floating-
// activity window-focus-steal trick (and the keyboard dismiss/reopen flicker that causes)
// entirely. When direct read is off (the default), clip is always null and the app re-reads the
// clipboard itself through that same floating-activity trick, exactly as before.
oneway interface IClipboardMonitorCallback {
    void onClipboardChanged(in ClipData clip);
}
