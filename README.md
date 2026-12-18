<div align="center">

<img src="docs/icon.png" alt="Weld" width="112" height="112">

# Weld

**Copy anywhere. Paste everywhere.**

Weld keeps your Android phone and your computers in step. Copy on one, paste on the other: the clipboard syncs by itself, both ways, in the background, with pictures and files too if you like. No root, no cloud, no tapping "Send". Notifications, media and remote control come along too.

Works with, and is based on, [KDE Connect](https://kdeconnect.kde.org).

<a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/weld-org/weld"><img src="https://github.com/ImranR98/Obtainium/blob/main/assets/graphics/badge_obtainium.png?raw=true" alt="Get it on Obtainium" height="80"></a>
<a href="https://github.com/weld-org/weld/releases/latest"><img src="https://raw.githubusercontent.com/Kunzisoft/Github-badge/main/get-it-on-github.png" alt="Get it on GitHub" height="80"></a>

[![Latest release](https://img.shields.io/github/v/release/weld-org/weld?style=flat-square&label=release&color=f57c00)](https://github.com/weld-org/weld/releases/latest)
![Android 7.0+](https://img.shields.io/badge/Android-7.0%2B-3ddc84?style=flat-square&logo=android&logoColor=white)
[![License: GPL](https://img.shields.io/badge/license-GPL--2.0%20%7C%20GPL--3.0-607d8b?style=flat-square)](COPYING)

[🌐 Website][website] · [⬇️ Download](https://github.com/weld-org/weld/releases/latest) · [📝 Changelog](CHANGELOG.md)

</div>

---

## ✨ Why Weld

Android doesn't let apps read the clipboard in the background, so phone-to-PC clipboard sharing usually means opening an app and pressing a button every time. Weld gets past that with a **one-time setup inside the app** and then simply works: copy something, and it's already on the other device.

Around that, Weld is a carefully designed app of its own: a Devices page built around one-tap actions, a searchable history of everything that happened, and motion, haptics and layouts you can tune to taste.

## 📋 Clipboard that just syncs

- **Automatic, both ways, in the background.** Copy on the phone, paste on the PC, and the other way round, with no taps.
- **No root, no extra apps.** Weld sets itself up once through Android's Wireless debugging, from a guided screen in the app.
- **Text, images and files.** Copy a picture or a file and it arrives as one (optional, per device).
- **No keyboard flicker.** Copies are read without Weld stealing focus, so your keyboard stays put.
- **Your passwords stay put.** Copies marked sensitive (password managers) can be left out.
- **Per-device control.** Turn sharing on or off per computer, or for everything at once from the **Quick Settings tile**.
- **No surprises on reconnect.** A computer that reconnects doesn't overwrite your clipboard (unless you want it to).

## 🕘 History

Every message Weld showed and everything that happened (connections, pairings, each copy sent or received) in one searchable place.

- **See what was copied.** Clipboard entries keep the text, or a preview of the image; tap to open, select or **copy it again**.
- **Copy from history without sharing it.** A toggle keeps what you copy there on the phone only.
- **Pictures too.** A small copy in the list, the full picture on opening; pinch to zoom.
- **Filter and search** by clipboard, events or messages; the app's search finds history entries too.
- **Tidy up your way.** Swipe an entry away, or long-press and drag to select a whole run of them; undo either. Keep it from 5 minutes to a month, clear it all from Settings.
- **Sensitive copies, if you want them.** Off by default; when kept, they show as dots.

## 📱 Devices, at a glance

- **One button per device** that does the right thing: pair, pause or resume everything, or look for it on the network, with clear feedback when it works, fails or is cancelled.
- **Know what's what.** Device-type icons (phone, laptop, desktop, tablet, TV), sections, pinning, sorting and filtering, compact or spacious lists.
- **Find devices that went quiet.** Reachability checks, last known address, and Add by IP right in the list.
- **A page for every device**, with its actions, features and settings, even while it's away.

## 🔎 Search everything

One search across your devices, your settings and every device's features. Put it in the toolbar, or as a round button in the bottom bar that you can **drag up** to bring the tabs closer together.

## 🎨 Made to feel right

- Floating bottom bar on phones; a side rail (left or right) in landscape and on tablets, with the device open beside the list.
- Animations you can speed up, slow down or switch off.
- Haptic feedback on every tap, from off to strong.
- Soft shadows and depth, or a flat look.
- Messages that stay up as you move between pages, and close with a tap or a swipe.
- Settings grouped into short pages, with details behind (i) instead of walls of text.
- **Backup:** export every setting to a file and import it on another phone (keys, pairings and history stay out).

## 🔒 Private by design

Everything travels directly between your devices over your own network, end-to-end encrypted with TLS. No account, no cloud, no tracking.

## 🧰 And everything else you'd expect

Share files and links, sync notifications and reply from the computer, control media, use your phone as a touchpad and keyboard, run commands, find your phone, and more.

## 💻 On your computer

Weld speaks the KDE Connect protocol, so on the computer you use the **KDE Connect** desktop app, available for [Linux, Windows and macOS](https://kdeconnect.kde.org/download.html). Pair once and you're set.

## ⬇️ Install

- **[Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/weld-org/weld)** (recommended): installs Weld from GitHub and keeps it up to date.
- **[GitHub releases](https://github.com/weld-org/weld/releases/latest)**: download the APK for your phone (`arm64-v8a` for almost every recent phone) or the `universal` one.

Weld installs next to KDE Connect without touching it, so you can try it side by side.

## 🛠️ Building

JDK 21 and the Android SDK command-line tools; no Android Studio needed.

```sh
./gradlew assembleDebug     # build/outputs/apk/debug/
./gradlew assembleRelease   # needs your own signing key
```

## 🙏 Credits and license

Weld is built on [KDE Connect](https://invent.kde.org/network/kdeconnect-android) and owes its foundations to the KDE Connect project and contributors. It's an independent project, **not affiliated with or endorsed by KDE e.V.**; please report Weld issues [here](https://github.com/weld-org/weld/issues), not to KDE.

Made by Marco: [marcocastellani.dev](https://marcocastellani.dev) · [GitHub](https://github.com/markcst).

Licensed, like KDE Connect, under the [GNU GPL v2 or v3](COPYING).

[website]: https://weld-org.github.io/weld
