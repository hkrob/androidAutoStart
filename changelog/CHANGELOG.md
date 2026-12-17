# AutoStart changelog

Newest first. Each "## version" section becomes that version's GitHub release notes, which the app shows when it
offers the update, so write it for people, not for developers.

## 1.1.0
- AutoStart now updates itself. It checks for a new version twice a day and installs it in the background; from Android 12 that usually needs no tap at all. Android may ask you to confirm the first one. Turn it off, or check by hand, in the new Updates card.
- Each download is checked against GitHub's checksum and AutoStart's own signing key before it's installed.
- The watchdog restarts by itself after an update, so the chosen app stays covered.
- This is the first version signed with AutoStart's release key. A copy installed from an earlier build has to be uninstalled once and this one installed in its place; after that, updates install over it.
