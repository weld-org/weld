// SPDX-FileCopyrightText: 2026 Marco
//
// SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL

package org.kde.kdeconnect.plugins.clipboard;

import org.kde.kdeconnect.plugins.clipboard.IClipboardMonitorCallback;

// Implemented by ClipboardMonitorUserService, which Shizuku runs as the shell user (uid 2000).
// Method ids are explicit and stable because this interface is shared across app/service
// versions that may not be rebuilt in lockstep.
interface IClipboardMonitorService {
    // directRead: experimental, see IClipboardMonitorCallback. Passed at start() time rather than
    // read from preferences by the service itself, since it runs as a different uid (shell) and
    // can't assume read access to this app's private SharedPreferences file.
    void start(IClipboardMonitorCallback callback, boolean directRead) = 1;
    void stop() = 2;

    // Weld: which ways of noticing copies are working, as ClipboardMonitorUserService.HEALTH_*
    // bits, so the app can say so when Android has blocked them instead of failing silently.
    int health() = 3;

    // Weld: appInFront - Weld reads its own copies then, so the listener's signal is ignored
    // (the log line still counts: Android only logs it when Weld can't read for itself);
    // sharingOff - no device shares the clipboard, so nothing is read at all.
    void setAppState(boolean appInFront, boolean sharingOff) = 4;

    // Reserved transaction code Shizuku's server itself uses to tear the service down; must
    // keep this exact id. See the Shizuku-API UserService documentation.
    void destroy() = 16777114;
}
