<img src="assets/icon.svg" width="64" height="64" alt="">

# Material Island

Created in [T3 Code](https://t3.codes).

An Android app that draws a Dynamic-Island-style pill around the front camera, on top of other apps, the status bar and the lock screen. On phones without a camera cutout it sits at the top centre. When nothing is going on, nothing is drawn, unless you turn on the battery ring.

## What it shows

Closed, the island is only as wide as it has to be: the app's icon on one side of the camera, and a ring or a small symbol on the other. The ring fills with the song, the download, the battery or the torch level, and drains with a timer. Text appears when you expand it.

- **Media:** artwork, play and pause, skip, a seek bar, and up to two of the app's own buttons, such as like or shuffle. Podcasts and videos get rewind and fast forward, if their app offers them. If you turn it on, the title of a song shows for a moment when it starts. Media goes away when you dismiss its notification, or once it has been paused for two minutes. You can choose another time, or have it go as soon as it is paused.
- **Calls:** caller, answer and decline, call time and hang up. On some phones hanging up only opens the phone app. If so, tap "Hang up without the phone app" under "What it shows".
- **Live activities:** timers, navigation, progress such as downloads, and Android 16 live updates, whose progress bars show the segments, points and tracker the app gave them.
- **Messages:** ordinary notifications appear for a few seconds, as an icon unless you turn on "Show the text right away". Expand one to see its picture and more of a long text, use its buttons or type a reply. If you turn it on, swiping a message off the island also removes it from the notification shade. By default only urgent ones appear, meaning those Android itself would pop up.
- **Cloudive:** if you use [Cloudive](https://github.com/bigboom137/cloudive), the app in which an AI works your phone, its status appears here instead of in its own strip at the top. Expand it to stop it, let it carry on, or send it a message. Only calls come before it.
- **Phone status:** charging and low battery, silent and vibrate, Do Not Disturb, headphones, flashlight and, if turned on, unlocking and having charged to 80, 90 or 100%.
- **Headphone battery:** a ring when Bluetooth headphones connect and when they drop to 20%, and the number in the quick panel. Needs the Nearby devices permission, under "What it shows".
- **Battery ring:** if you turn it on under Look, a thin ring around the camera shows the phone's battery while nothing else is showing. It is green while charging and red at 15% or less. It needs a camera cutout, or a camera you placed by hand, and stays away in full screen.

When two activities are running, the second one sits in a small bubble next to the pill. Tap the bubble to expand it, or swipe the pill sideways to switch between them.

Each type can be switched off. Under Apps, you can hide the island while chosen apps are open, or keep everything from chosen apps off it. By default the island hides whatever the open app already shows, such as its own music. Under "When to hide" you can also keep it away in full screen and in landscape. Incoming calls still appear.

**Quick Settings tile:** turns the island on and off from Android's quick settings. On Android 13 and newer you can add it under "When to hide"; on older versions, edit the quick settings and drag it in. Hold it to open the app.

## Gestures

Under Gestures in the settings, you choose what each one does. This is how they start out:

| Gesture | On the closed island | On the camera, when nothing is showing |
| --- | --- | --- |
| Tap | Expand | Open the quick panel |
| Double tap | Nothing | Nothing |
| Hold | Open the quick panel | Open the quick panel |
| Swipe down | Expand | Open the quick panel |
| Swipe up | Clear what is showing | |
| Swipe left or right | Switch between activities | Nothing |

Each can also open the app, play or pause, skip a track, or do what any of the quick panel's buttons does, such as the flashlight, a screenshot or locking the screen. The music ones work on whatever played last, even with nothing on the island. If every gesture on the camera is set to "Nothing", touches there go to the status bar.

Open cards always work the same, so there is always a way out of them: tap to open the app, swipe sideways to switch, and swipe up or tap outside to close.

## Quick panel

You choose what is in it, under Quick panel in the settings:

- **Buttons:** as many as you like, in your order. Flashlight, screenshot, lock, island settings, ring or vibrate, Do Not Disturb, auto-rotate, adaptive brightness, Wi-Fi and mobile data, Bluetooth, camera, notifications, Android's quick settings, recent apps, the power menu, keep the screen on, and a timer. "Keep the screen on" lasts until you turn the screen off. "Timer" starts one in your clock app, which then shows on the island.
- **Player:** what is playing, with previous, play and next. Tap its text for the whole card.
- **Sliders:** media, ring and alarm volume, and brightness, which stops before the screen gets too dark to see. The first buttons sit beside them, one each, unless you turn that off.
- **Apps:** up to ten.
- **Cloudive:** while it is turned on, a button to ask it something and one to talk to it.
- **Beside the camera:** a title, the time or the date, and the battery of the phone and of your headphones.

It can also close by itself after a while without a touch. In landscape it uses two columns if one would be too tall.

## Install

On a phone with Android 11 or newer, download the APK from the [latest release](https://github.com/bigboom137/material-island/releases/latest) and open it.

To build it yourself, you need JDK 17 or newer and Android SDK platform 37.

```sh
./gradlew :app:assembleRelease
adb install app/build/outputs/apk/release/app-release.apk
```

This build is signed with your computer's debug key. The published ones have a key of their own, so uninstall one before installing the other. Save your settings to a file first, under "Backup and about", and load them again after. The camera's position only comes back on the same phone model. `scripts/sign-release.sh` makes the published kind, for whoever has that key. `assembleDebug` works too, but its animations are noticeably less smooth.

Then open the app. Setup starts by lining the island up:

1. **Camera:** drag anywhere to move the ring onto your camera, then match its size. It starts from the cutout your phone reports.
2. **Size:** adjust the island's height and width while you see it in place.

You can come back to both later under "Camera and size". Last, setup asks for two permissions:

1. **Accessibility service**, which draws the island.
2. **Notification access**, which brings in media, calls, live activities and messages.

On Android 13 and newer, these switches can be greyed out for sideloaded apps. Try the switch once, then open App info, tap the menu in the corner and choose "Allow restricted settings".

## Permissions and privacy

- **Accessibility service:** draws over the status bar and lock screen, tells the island which app is open, and runs the quick panel's lock, screenshot, notifications, quick settings, recent apps and power buttons. `canRetrieveWindowContent` is false, so it cannot read what is on the screen.
- **Notification access:** reads notifications and media sessions, runs their buttons, and clears a notification when you open it from the island, if its app allows that, or when you swipe it off the island, if you turned that on.
- **Nearby devices (`BLUETOOTH_CONNECT`):** optional, only for the battery of paired headphones.
- **Phone (`ANSWER_PHONE_CALLS`):** optional, only to hang up or decline a phone call when you press that button. Without it, the island presses the button in the phone app's notification. Internet calls, such as WhatsApp's, always work that way.
- **Do Not Disturb access (`ACCESS_NOTIFICATION_POLICY`):** only for the Do Not Disturb button. Notification access already includes it. Since Android 15, an app can't end a Do Not Disturb it didn't start, so the button then opens Android's own page.
- **Change system settings (`WRITE_SETTINGS`):** optional, only for the brightness slider and the auto-rotate and adaptive brightness buttons. Using the slider turns off adaptive brightness.
- **Set an alarm (`SET_ALARM`):** only for the Timer button, which asks your clock app to start a timer. Android grants it without asking.

- **Cloudive:** the island takes messages from Cloudive only, and only while it is on in Accessibility settings. They say what it is doing, and when to step aside so that the island is not in the AI's screenshots or under its touches. The only things that go back are whether the island has room, that it was touched, and which of Cloudive's buttons you tapped. Cloudive's questions, such as before buying something, are always answered in Cloudive itself.

There is no `INTERNET` permission, so the app cannot open network connections. It saves only its own settings, which Android may include in your device backup. On the lock screen, notifications follow your Android setting for sensitive content, except calls, which always show the caller. "Show notification content" under "When to hide" shows the content of the others too, even where Android hides it. Notifications that Android keeps off the lock screen altogether stay off it.

## Known limits

- **Android's own pop-ups:** Android still shows its heads-up pop-up behind the island for urgent notifications, and an app cannot turn that off. You can, for all apps at once, over adb:

  ```sh
  adb shell settings put global heads_up_notifications_enabled 0  # 1 restores it
  ```

- **Full screen:** if you hide the island there, or use the battery ring, it can take about a second to notice, because Android does not announce it to the overlay and the app has to poll.
- **Dismissing media:** on newer Android versions, swiping the player sideways in the notification shade only hides it there, and no other app is told. Hold it and choose Hide, use Clear all, or swipe up on the island.
- **Headphone battery:** many headphones report one level for both sides, and some report none. Android keeps the separate levels for each earbud and the case to itself. Reading the level uses a call outside the public Android API, which a future version could close.
- **Screen readers:** TalkBack reads the island as one item, with its buttons, the quick panel's buttons and the second activity offered as actions. Sliders and replies cannot be used that way; open the app instead.

- **Foldables:** the camera you set by hand applies to the screen you set it on. The other screen uses the cutout the phone reports.

## How it fits together

Code is in `app/src/main/kotlin/app/materialisland`:

- `island`: state, priorities and settings. `present()` in `IslandState.kt` decides what to show.
- `sources`: turns notifications, media sessions and phone events into island items.
- `service`: the accessibility service that hosts the overlay, the notification listener, and the link with Cloudive (its other half is `IslandLink.cs` there).
- `overlay`: the two windows, placement around the camera, gestures and all island content.
- `ui`: first-time setup and the settings app.

The overlay uses two windows. The canvas draws everything; it is full width, never resizes and ignores touches, so animations do not reallocate its surface. An invisible touch window follows the island's bounds and passes touches to the canvas, so the area around the island stays usable.

## License

[MIT](LICENSE)
