<div align="center">

<img src="docs/logo.svg" width="96" height="96" alt="The Quiet logo: a ring with a short tail">

# Quiet

**A plain home screen for Android. Words instead of icons, only your basic apps, no notifications from the rest.**

[Website](https://alex-quiterio.github.io/quiet-phone/) · [Download the APK](https://github.com/alex-quiterio/quiet-phone/releases/latest) · [All releases](https://github.com/alex-quiterio/quiet-phone/releases)

[![Check](https://github.com/alex-quiterio/quiet-phone/actions/workflows/check.yml/badge.svg)](https://github.com/alex-quiterio/quiet-phone/actions/workflows/check.yml)
[![Latest release](https://img.shields.io/github/v/release/alex-quiterio/quiet-phone?color=000000&label=release)](https://github.com/alex-quiterio/quiet-phone/releases/latest)
![Android 8+](https://img.shields.io/badge/Android-8%2B-000000)
![No internet permission](https://img.shields.io/badge/internet-none-000000)

<img src="docs/screens/home.png" width="230" alt="The home screen: the time, the date and a status line on black">
&nbsp;
<img src="docs/screens/apps.png" width="230" alt="The app list: a search field and eight basic apps as words">
&nbsp;
<img src="docs/screens/options.png" width="230" alt="The options menu, opened by holding the home screen">

</div>

Quiet turns the phone into a tool you pick up for a reason and put down
again. It replaces the home screen; your apps and data stay as they are, and
you can switch back at any time.

## What it does

|                                 |                                                                                                       |
| ------------------------------- | ----------------------------------------------------------------------------------------------------- |
| **Words, not icons**            | The time, the date and up to six apps you chose.                                                      |
| **Quiet mode**                  | Only your basic apps are shown: calls, texts, camera, maps, calendar.                                 |
| **Silenced notifications**      | Notifications from every other app are dismissed as they arrive. Read the list later.                 |
| **A pause before opening**      | A marked app waits 10 seconds before it opens.                                                        |
| **A daily allowance**           | 5, 15, 30 or 60 minutes of an app a day. Then it closes and is blocked until midnight.                |
| **Blocks you cannot undo**      | Block an app for 1 hour, 2 hours, 24 hours or 7 days.                                                 |
| **Night mode**                  | In the hours you set, only the phone and the clock are left and the screen goes dark.                 |
| **Your own names**              | Rename any app. "instagram" can become "do you need this?".                                           |
| **One line of intent**          | Write what today is for. It sits under the clock and clears itself at midnight.                       |
| **Notes from the search field** | Start a line with a full stop, such as ".buy oat milk", and it is kept as a note.                     |
| **Two taps to lock**            | Tap the empty home screen twice. A small count shows today's unlocks.                                 |
| **Black and white, everywhere** | One switch drains the colour from every app on the phone.                                             |
| **Three looks**                 | Black, white or purple.                                                                               |
| **A quiet fractal**             | A faint Julia set behind the words, turning once around in a day. Switch it off under **Background**. |
| **Nothing leaves the phone**    | No account, no ads, no analytics, no internet permission.                                             |

## Install

1. On the phone, open the [newest release](https://github.com/alex-quiterio/quiet-phone/releases/latest), download the file
   named like `quiet-0.2.apk` and open it. Android asks you to allow the install.
2. Press the home button, choose **Quiet**, then **Always**.
3. On Android 13 or newer: Settings › Apps › Quiet › the three dots ›
   **Allow restricted settings**. Android asks this of every app installed
   from a file, before it may have notification or accessibility access.
4. Hold the home screen to choose your basic apps and switch on what you want.

To go back: Settings › Apps › Default apps › Home app, and pick the old one.

## How to use it

| Do this                    | To get this                                                                                |
| -------------------------- | ------------------------------------------------------------------------------------------ |
| Swipe up                   | The app list, with the keyboard open. Type a few letters; when one app is left it opens.   |
| Swipe down                 | Notifications                                                                              |
| Swipe left / right         | Camera / phone                                                                             |
| Tap the time / the date    | Alarms / calendar                                                                          |
| Tap the empty screen twice | Lock the phone                                                                             |
| Hold an app                | Its menu: add to home, rename, pause, daily allowance, block, keep in quiet mode           |
| A full stop, then words    | A note instead of a search. Enter keeps it. Read and delete notes in the options.          |
| Tap the line of intent     | Change it. Write the first one from the options.                                           |
| Hold the empty screen      | Options: quiet mode, basic apps, night mode, silenced notifications, look, black and white |

The line under the date shows the mode, the battery and how many times you
unlocked the phone today.

Under it sits your **line of intent**, if you wrote one: a few words on what
today is for. It clears itself at midnight. To keep it until you change it,
switch **Intent** in the options to _stays until changed_.

**Notes** are kept on the phone only. They are listed under **Notes** in the
options; tap one to delete it.

## Quiet mode

On by default. While it is on:

- Only your **basic apps** are shown. On first run Quiet picks the phone's
  own apps for calls, texts, contacts, camera, clock, calendar, maps,
  calculator and settings. Change the set under **Choose basic apps**.
- Notifications from every other app are dismissed as they arrive. The last
  50 are listed under **Silenced notifications**, app and title only, kept
  on the phone. Calls, alarms and ongoing notifications such as music or
  navigation are left alone.

A silenced app makes no sound and no vibration either. Android would sound
a notification before Quiet can remove it, so while quiet mode, night mode
or a block is on, Quiet asks Android to keep every notification silent and
plays the sound of the ones that stay by itself. Calls ring as before.

## Night mode

Off by default. Pick the hours, for example 22:00 to 07:00. In those hours
only the phone and the clock are shown, every other notification is
dismissed, and the home screen goes as dark as the display allows. Night
mode hides the other apps; it does not stop one that is already open.

## The switches Android asks for

| Switch              | What needs it                                                                                   |
| ------------------- | ----------------------------------------------------------------------------------------------- |
| Home app            | Everything                                                                                      |
| Notification access | Dismissing notifications                                                                        |
| Accessibility       | Two-tap lock, unlock count, daily allowances, and sending a blocked app back to the home screen |

Quiet uses accessibility only to lock the phone and to see which app is in
front. It does not read what is on the screen.

### Black and white for every app

Quiet itself has no colour. To drain the colour from the other apps too,
grant this once with the phone on USB, then use the switch in the options:

```sh
adb shell pm grant dev.quiet.phone android.permission.WRITE_SECURE_SETTINGS
```

Without a computer: Settings › Accessibility › Colour correction › Greyscale.

## Not in it

No reminder while you are inside an app, no screen-time charts, no schedule
for quiet mode, and no work-profile apps.

## For developers

### How the code is laid out

Domain-driven, in layers under `app/src/main/java/dev/quiet/phone`. Each
layer only knows the ones above it in this table.

| Folder           | What is in it                                                                                                                                                                   |
| ---------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `domain`         | The rules, in plain Kotlin with no Android: apps, modes, the night schedule, blocks, allowances, which notifications are silenced. Also the interfaces for what must be stored. |
| `application`    | The use cases: `Launcher` (the home screen), `NotificationFilter`, `AllowanceTracker`.                                                                                          |
| `data`, `system` | Android adapters: storage, the installed-apps list, the notification listener and the accessibility service.                                                                    |
| `ui`             | The two screens and the three looks.                                                                                                                                            |

`QuietApp.kt` wires the layers together. The domain and the use cases have
unit tests under `app/src/test`.

### Checks

Every push runs the **Check** workflow:

- **ktlint** checks the Kotlin style.
- **detekt** adds stricter checks. One of them: every `if` has braces, so
  `if (done) return` does not pass; it has to be `if (done) { return }`.
- **Android Lint** catches Android-specific mistakes.
- **Unit tests** cover the domain and the use cases.
- **Prettier** checks the web page, this file and the workflows.

To fix style findings without installing anything, open the Actions tab,
pick **Format**, and press **Run workflow**. It formats everything and
commits the result.

### Releases

The APK is built in one place only: the **Release** workflow. Open the
Actions tab, pick **Release**, press **Run workflow** and type a version
such as `0.2` (or push a tag such as `v0.2`). It runs the checks, builds
the APK, tries it on an emulator, and then publishes a GitHub release with
the APK attached, named with its version (`quiet-0.2.apk`). The download
links above always point at the newest release.

Every release is signed with the same key, so a new version installs over
the old one and keeps its settings. The key is kept as two repository
secrets, `QUIET_KEYSTORE_BASE64` and `QUIET_KEYSTORE_PASSWORD`, and the
workflow checks each APK's certificate before publishing. Keep a backup of
the keystore and its password: without them no further update can be
signed, and everyone would have to uninstall and install again.

Versions up to 0.2 were signed with throwaway debug keys. To move from one
of those to a newer version, uninstall Quiet once.

### Building on your own machine

You need JDK 17 or 21, Gradle 8.11 and the Android SDK (platform 35,
build-tools 35).

```sh
gradle assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```
