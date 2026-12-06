# Weld

Weld is an unofficial, independently-named fork of [KDE Connect](https://invent.kde.org/network/kdeconnect-android) for Android. It is **not affiliated with, endorsed by, or supported by KDE e.V.**; all credit for the underlying app goes to the KDE Connect project and its contributors.

Everything KDE Connect does, Weld does too — it's the same app under the hood. The one thing Weld adds: **clipboard sync that actually runs automatically in the background**, with no manual "Send clipboard" tap required, using [Shizuku](https://shizuku.rikka.app/) instead of root.

## Why this exists

Android blocks background apps from reading the clipboard (since Android 10). KDE Connect's upstream workaround for this requires the user to manually grant the `READ_LOGS` permission over `adb` — a one-time terminal command, not something most people want to do, and something that doesn't survive every device/ROM combination well.

Weld adds a small [Shizuku](https://shizuku.rikka.app/) user service that runs as the shell user, which doesn't have that restriction. Turn on one toggle in Weld's Clipboard plugin settings, grant Shizuku permission once, and clipboard sync just works from then on — with a live status indicator in the settings screen so you can see at a glance whether it's actually connected.

Everything else — the manual "Send clipboard" button, the original `READ_LOGS` fallback, file sharing, notification sync, remote input, media control — is untouched, unofficial-fork-of-an-unofficial-fork caveats aside.

## Features

- **Automatic clipboard sync** via Shizuku (Weld's addition) — or the original manual button / `READ_LOGS` fallback if you'd rather not use Shizuku.
- **Shared clipboard**, **notification sync**, **file and URL sharing**, **multimedia remote control**, **virtual touchpad/keyboard** — everything from upstream KDE Connect.

All of this works over your existing Wi-Fi network, with TLS encryption, no cloud service involved.

## Requirements

- A desktop counterpart: [KDE Connect](https://invent.kde.org/network/kdeconnect-kde) (Linux/BSD) or [KDE Connect for Windows](https://community.kde.org/KDEConnect#Windows). Weld only changes the Android side; the protocol is unchanged, so it pairs with the same desktop apps as upstream.
- [Shizuku](https://shizuku.rikka.app/) installed and running, if you want automatic clipboard sync. Not required for anything else in the app.

## Building

JDK 21, the Android SDK command-line tools, and `adb` — no Android Studio required:

```sh
./gradlew assembleDebug    # build/outputs/apk/debug/*.apk
./gradlew assembleRelease  # needs your own signing config
```

## License

Same as upstream KDE Connect: [GNU GPL v2](https://www.gnu.org/licenses/gpl-2.0.html) and [GNU GPL v3](https://www.gnu.org/licenses/gpl-3.0.html) (see `COPYING`). Weld is a derivative work redistributed under those same terms.

## Upstream

- KDE Connect Android: https://invent.kde.org/network/kdeconnect-android
- KDE Connect desktop: https://invent.kde.org/network/kdeconnect-kde
- KDE Connect community wiki: https://community.kde.org/KDEConnect

If you hit a bug that isn't related to the Shizuku clipboard bridge, it's almost certainly an upstream KDE Connect issue — please report it to [KDE's Bugzilla](https://bugs.kde.org) rather than here.
