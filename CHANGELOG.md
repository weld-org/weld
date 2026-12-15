# Changelog

## 1.37.6-weld.2

### Auto sync, built in
- **No Shizuku needed any more.** Weld sets up background clipboard sync itself, once, through Android's Wireless debugging, from a guided screen in the app.
- The watcher keeps running across Weld updates, so updating doesn't bring back Android's "debugging connected" notice.
- The Auto sync page shows status, method and setup as separate cards, with short texts and details behind (i) buttons.
- The pairing-code request pops up over Settings and stays until answered.

### Clipboard
- Phone-wide clipboard options moved to Settings; each device's Clipboard screen links to them, with per-device switches for auto sync and for images and files.
- Connecting no longer swaps clipboards: sharing on connect is now a setting, off by default.
- Copies from a computer arrive once: empty texts and the same image sent again are skipped.
- No more "Shell pasted" notices for copies coming from a computer.
- Images copied on a computer get readable names (`image-20261214-204855.png` rather than a timestamp).
- Fixed a crash in keyboards that read a pasted image after the clipboard has changed (FUTO's paste chip).

### History (new)
- Every message Weld shows and everything that happens (connections, pairing, clipboard sent and received) in one searchable list, under the bell.
- Clipboard entries keep what was copied: the text, or a preview of the image. Tap to open, select and copy again. Passwords marked sensitive are never kept; a setting turns this off and erases what was kept.
- Filters for all, clipboard, events and messages, with icons; search looks inside copied text.
- Swipe an entry away, or long-press to choose several and delete them together; Undo either way.
- A toggle keeps what you copy on the History page from being shared (on by default).
- Keep history for a day, a week or a month.
- The search and filters stay at the top while scrolling, shrinking slightly; scrolling is smooth even with a long history.

### Devices
- Device-type icons (phone, tablet, laptop, desktop, TV): lined up by the buttons, as a badge on the power button, before or after the name, or off. Also on each device's page.
- The list's buttons (sort and filter, Add by IP) sit on the list's first heading as round buttons.
- Spacious or compact list spacing.
- Searching again for a device that isn't found shows an amber "?".
- Withdrawing a pairing request shows a broken link on the button.
- A device coming back gets its page back in place, and a device that's away keeps its page with one clear next step.
- A disconnected device is noticed within seconds on refresh.
- Addresses show IPv4 when there is one, and IPv6 addresses without the network-interface suffix.

### Everywhere
- Messages stay up while you move between pages, and close with a tap or a swipe; a held message waits.
- Every info dialog closes with a tap on it.
- The bottom bar's search button can be dragged up along the bar; raised, the bar narrows and the tabs come closer together.
- The bar widens only slightly for the search button.
- New animations follow the Animations setting (speed, or off).
- "Unpaired" is no longer logged for devices that were never paired, and a cancelled pairing is logged once.

### Releases
- One APK per processor type, plus a universal one.

## 1.37.6-weld.1

First Weld release, based on KDE Connect 1.37.6.

- Automatic background clipboard sync, both ways, with no root.
- Quick Settings tile for auto sync; long-press it to manage your devices.
- A new Devices page and a floating bottom bar, with a side rail in landscape and on tablets.
- Universal search across devices, settings and features.
- Devices: pinning, sorting, filtering, sections, reachability checks and last known addresses, Add by IP.
- Device pages with foldable sections, a pairing screen and a locked preview before pairing.
- Animations with speed settings, haptic feedback levels, shadows, and a switch back to the classic KDE Connect design.
- Clipboard images and files, both ways (experimental).
