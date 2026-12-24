# AutoStart changelog

Newest first. Each "## version" section becomes that version's GitHub release notes, which the app shows when it
offers the update, so write it for people, not for developers.

## 1.2.1
- Fixed: the Clear old Reolink logs switch didn't change when tapped, so it could show the wrong setting until AutoStart was reopened.

## 1.2.0
- New switch: Clear old Reolink logs. Left open all day, Reolink writes about 100 MB of diagnostic logs a day and never deletes them, which eventually fills the tablet. AutoStart can now delete the ones older than 7 days, once a day. Recordings and settings aren't touched.
- The switch is off until you turn it on, and appears when Reolink is the chosen app. It needs storage permission and works on Android 8 to 10; later versions of Android don't let one app clear another's files.

## 1.1.0
- AutoStart now updates itself. It checks for a new version twice a day and installs it in the background; from Android 12 that usually needs no tap at all. Android may ask you to confirm the first one. Turn it off, or check by hand, in the new Updates card.
- Each download is checked against GitHub's checksum and AutoStart's own signing key before it's installed.
- The watchdog restarts by itself after an update, so the chosen app stays covered.
- This is the first version signed with AutoStart's release key. A copy installed from an earlier build has to be uninstalled once and this one installed in its place; after that, updates install over it.
