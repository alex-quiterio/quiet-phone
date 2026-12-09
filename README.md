# Quiet

A home screen for Android that turns the phone into a plain tool: one
background colour, words instead of icons, no widgets.

## What it does

- **Home**: the time, the date and up to six apps you chose, as words.
- **Swipe up**: the app list, with the keyboard already open. Type a few
  letters; when one app is left it opens.
- **Swipe down**: notifications. **Swipe left**: camera. **Swipe right**: phone.
- **Hold an app** for its menu:
  - add it to home,
  - rename it ("instagram" can become "do you need this?"),
  - wait 10 seconds before it opens,
  - give it a daily allowance of 5, 15, 30 or 60 minutes; when the time is
    used up the app closes and is blocked until midnight,
  - block it for 1 hour, 2 hours, 24 hours or 7 days. A block cannot be undone,
  - keep it in quiet mode.
- **Tap the empty home screen twice**: the phone locks.
- **Hold the home screen** for quiet mode, night mode, basic apps, silenced
  notifications, the look, black and white, and making Quiet the home app.
- The line under the date shows the mode, the battery and how many times
  you unlocked the phone today.
- Tap the time for alarms, the date for the calendar.

## Quiet mode

On by default. While it is on:

- Only your **basic apps** are shown. On first run Quiet picks the phone's
  own apps for calls, texts, contacts, camera, clock, calendar, maps,
  calculator and settings. Change the set under **Choose basic apps**.
- Notifications from every other app are dismissed as they arrive, once you
  give Quiet notification access (**Let Quiet silence notifications**).
  The last 50 are listed under **Silenced notifications**, app and title
  only, kept on the phone. Calls, alarms and ongoing notifications such as
  music or navigation are left alone.

Android posts a notification before Quiet can remove it, so a sound or
vibration can still get through. To stop that too, turn notifications off
for that app in the phone's settings.

## Night mode

Off by default. Pick the hours, for example 22:00 to 07:00. In those hours
only the phone and the clock are shown, every other notification is
dismissed, and the home screen goes as dark as the display allows. Night
mode hides the other apps; it does not stop one that is already open.

## The three switches Android asks for

| Switch              | What needs it                                                                                   |
| ------------------- | ----------------------------------------------------------------------------------------------- |
| Home app            | everything                                                                                      |
| Notification access | dismissing notifications                                                                        |
| Accessibility       | two-tap lock, unlock count, daily allowances, and sending a blocked app back to the home screen |

Quiet uses accessibility only to lock the phone and to see which app is in
front. It does not read what is on the screen.

Android 13 and newer grey out the last two switches for apps installed from
a file. To allow them: Settings › Apps › Quiet › the three dots › **Allow
restricted settings**.

## Looks

Black (default), white, or purple. Text only in all three.

## Black and white for every app

To drain the colour from the other apps too, grant this once with the phone
on USB, then use the switch in the hold-the-home-screen menu:

```sh
adb shell pm grant dev.quiet.phone android.permission.WRITE_SECURE_SETTINGS
```

Without a computer: Settings › Accessibility › Colour correction › Greyscale.

## Build and install

Every push to `main` is built by GitHub Actions, and a tag such as `v0.1`
publishes the APK as a release.

To build on your own machine you need JDK 17 or 21, Gradle 8.11 and the
Android SDK (platform 35, build-tools 35):

```sh
gradle assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Then press the home button and choose **Quiet**, **Always**.

## Not in it

No reminder while you are inside an app, no screen-time charts, and no
schedule for quiet mode.

## Going back

Settings › Apps › Default apps › Home app, and pick the old launcher.

## Code style

- **ktlint** checks and formats the Kotlin code.
- **Android Lint** catches Android-specific mistakes.
- **Prettier** formats the web page, this file and the workflows.

All three run on every push. To fix style findings without installing
anything, open the Actions tab, pick **Format**, and press **Run workflow**:
it formats everything and commits the result.
