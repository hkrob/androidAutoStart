# AutoStart

A small Android app for wall-mounted tablets and other always-on displays. Pick an app and AutoStart will:

- **Launch it at startup**, after a configurable delay.
- **Relaunch it if it closes or crashes.** Once the home screen has been in front for the grace period (15 s by default), the chosen app is brought back.

It doesn't need root and isn't a launcher replacement, so your normal home screen stays.

## How recovery works

A foreground service checks every 3 seconds. It relaunches the chosen app only when **all** of these are true:

- the screen is on and unlocked,
- the default home screen is the app in front,
- it has been there for at least the grace period,
- and no launch was attempted in the last 30 s, or the grace period if that is longer.

So opening Settings or any other app on purpose is left alone, and a screen turned off on purpose stays off.

The app in front is found with `UsageStatsManager` (`ACTIVITY_RESUMED` events), which is why Usage access is required.

## Permissions

| Permission | Why |
|---|---|
| Usage access | See which app is in front |
| Display over other apps | Android 10+ only lets an app start activities from the background if it holds this |
| Unrestricted battery | Stops Doze from pausing the watchdog |
| Notifications (Android 13+) | The watchdog's ongoing status notification |
| Run at startup | Receive `BOOT_COMPLETED` |
| Storage (Android 8 to 10, optional) | Clear old Reolink logs |

You can grant each one from the app. Over ADB:

```sh
P=com.hkrob.autostart
adb shell appops set $P GET_USAGE_STATS allow
adb shell appops set $P SYSTEM_ALERT_WINDOW allow
adb shell pm grant $P android.permission.POST_NOTIFICATIONS
adb shell dumpsys deviceidle whitelist +$P
```

Open the app once after installing it. Android doesn't deliver the boot broadcast to an app that has never been opened.

## Clearing Reolink logs

Left open all day, Reolink writes about 100 MB of diagnostic logs a day and never deletes them. With Reolink as the
chosen app, turn on **Clear old Reolink logs** and AutoStart deletes the day folders older than 7 days from
`Android/data/com.mcu.reolink/files/log`, once a day. It's off by default, and only available on Android 8 to 10:
later versions don't let one app into another's folder.

## Turning it off

Open AutoStart and turn off both switches, or tap **Clear**. The watchdog stops straight away.

## Building

Requires JDK 17+ (Android Studio's bundled `jbr` works) and the Android SDK.

```sh
JAVA_HOME="/path/to/Android Studio/jbr" ./gradlew assembleRelease
```

The APK is written to `app/build/outputs/apk/release/app-release.apk`. Release builds are signed with the local debug key. Updates must be signed with the same key, or you have to uninstall first.

On older kernels, `adb install` may fail with `splice failed: EINVAL`. If it does, use `adb install --no-streaming`.

## Compatibility

minSdk 26 (Android 8), targetSdk 34. Tested on a Galaxy Tab S 10.5 (SM-T800) running LineageOS 21 (Android 14).

## Releases and updates

Signed APKs are published on [GitHub Releases](../../releases/latest);
[`AutoStart.apk`](../../releases/latest/download/AutoStart.apk) is always the newest. Installed copies update
themselves: twice a day AutoStart checks the latest release, downloads the APK, checks GitHub's SHA-256 and the
signing key, and installs it in the background (Android 12+ skips the confirm dialog after the first update). The
Updates card in the app switches this off or checks by hand.

To release: bump `versionCode` and `versionName` in `app/build.gradle.kts`, add a `## <version>` section to
`changelog/CHANGELOG.md`, and push to `main`. The **Release** workflow builds, signs, checks the signature against
`EXPECTED_SIGNER` and publishes. It can also be run by hand from the Actions tab.

Signing uses four repository secrets: `KEYSTORE_BASE64` (the keystore, base64), `KEYSTORE_PASSWORD`, `KEY_ALIAS`
and `KEY_PASSWORD`. Locally, a gitignored `keystore.properties` (`storeFile`, `storePassword`, `keyAlias`,
`keyPassword`) does the same; without one, release builds use the debug key. Back the keystore up somewhere safe:
if it's lost, installed copies can't be updated, only uninstalled and reinstalled.
