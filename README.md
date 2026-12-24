<img src="assets/icon.svg" width="64" height="64" alt="">

# Material Island

Created in [T3 Code](https://t3.codes).

An Android app that draws a Dynamic-Island-style pill around the front camera, on top of other apps, the status bar and the lock screen. On phones without a camera cutout it sits at the top centre.

## What it shows

- **Media:** artwork, play and pause, skip, and a seek bar. Paused media goes away after two minutes.
- **Calls:** caller, answer and decline, call time and hang up.
- **Live activities:** timers, navigation, progress such as downloads, and Android 16 live updates.
- **Messages:** ordinary notifications pop up for a few seconds. Expand one to use its buttons or type a reply. By default only urgent ones appear, meaning those Android itself would pop up.
- **Phone status:** charging and low battery, silent and vibrate, Do Not Disturb, headphones, flashlight and, if turned on, unlocking.

When two activities are running, the second one sits in a small bubble next to the pill. Tap the bubble to expand it.

Each type can be switched off, and single apps can be muted. By default the island hides in landscape, in full screen, and for whatever the open app already shows. Incoming calls still appear.

## Gestures

| Gesture | Result |
| --- | --- |
| Tap | Expand an activity, or open its app if you choose that in settings. Opens the app from a message or an expanded activity. Opens the quick panel when idle. |
| Hold the closed island | Open the quick panel |
| Swipe down | Expand, or open the quick panel when idle |
| Swipe up | Close, or clear what is showing |
| Swipe sideways | Switch between activities, or clear a message |
| Tap outside | Close |

The quick panel has media volume, optional brightness, flashlight, screenshot, lock, settings and up to five apps of your choice.

## Install

You need JDK 17 or newer, Android SDK platform 37, and a phone with Android 11 or newer.

```sh
./gradlew :app:assembleRelease
adb install app/build/outputs/apk/release/app-release.apk
```

The release build is signed with your local debug key; use your own before sharing it. `assembleDebug` works too, but its animations are noticeably less smooth.

Then open the app and grant the two permissions it asks for:

1. **Accessibility service**, which draws the island.
2. **Notification access**, which brings in media, calls, live activities and messages.

On Android 13 and newer, these switches can be greyed out for sideloaded apps. Try the switch once, then open App info, tap the menu in the corner and choose "Allow restricted settings".

## Permissions and privacy

- **Accessibility service:** draws over the status bar and lock screen, tells the island which app is open, and runs the lock and screenshot buttons. `canRetrieveWindowContent` is false, so it cannot read what is on the screen.
- **Notification access:** reads notifications and media sessions, runs their buttons, and clears a notification when you open it from the island, if its app allows that.
- **Change system settings (`WRITE_SETTINGS`):** optional, only for the brightness slider. Using the slider turns off adaptive brightness.

There is no `INTERNET` permission, so the app cannot open network connections. It saves only its own settings, which Android may include in your device backup. On the lock screen, notifications follow your Android setting for sensitive content, except calls, which always show the caller.

## Known limits

- **Android's own pop-ups:** Android still shows its heads-up pop-up behind the island for urgent notifications, and an app cannot turn that off. You can, for all apps at once, over adb:

  ```sh
  adb shell settings put global heads_up_notifications_enabled 0  # 1 restores it
  ```

- **Full screen:** the island can take about a second to notice full screen, because Android does not announce it to the overlay and the app has to poll.
- **Screen readers:** TalkBack reads the island as one item, with its buttons offered as actions. Replies cannot be started that way; open the app instead.

## How it fits together

Code is in `app/src/main/kotlin/app/materialisland`:

- `island`: state, priorities and settings. `present()` in `IslandState.kt` decides what to show.
- `sources`: turns notifications, media sessions and phone events into island items.
- `service`: the accessibility service that hosts the overlay, and the notification listener.
- `overlay`: the two windows, placement around the camera, gestures and all island content.
- `ui`: the settings app.

The overlay uses two windows. The canvas draws everything; it is full width, never resizes and ignores touches, so animations do not reallocate its surface. An invisible touch window follows the island's bounds and passes touches to the canvas, so the area around the island stays usable.
