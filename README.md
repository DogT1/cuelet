# Cuelet

An Android app in the style of the iPhone's **Shortcuts**, with **no root**. "When this happens, do that" on your own
phone: when you arrive home, when a charger is connected, at sunset, when an app opens, and so on. Or just when you tap.

Everything runs and stays on the phone. There is no account, no cloud, and no analytics. Shortcuts can be
exported and imported as a JSON file. The only things that leave the phone are requests **you** configure (a
webhook, a Home Assistant call, or a message you send), the places you look up, which Android's own address
service answers, the question for a newer version when you tap **Check for Updates**, and, if you switch on Android
Auto, what the car's screen shows of your shortcuts.

**[⬇️ Download the latest APK](https://github.com/DogT1/cuelet/releases/latest)**  ·  **[🌐 Website](https://dogt1.github.io/cuelet/)**  ·  Android 14+

## Features

- **Nearly every iOS personal-automation trigger type** (20+), mapped to no-root Android equivalents:
  Time of Day (and sunrise/sunset), Alarm, Sleep, Arrive, Leave, Before I Commute, Android Auto (iOS CarPlay),
  Email, Message, Transaction (Wallet), Wi-Fi, Bluetooth, NFC, App opened/closed, Airplane Mode, Do Not Disturb
  (iOS Focus), Battery Saver (iOS Low Power), Battery Level, Charger, Sound Recognition, and **Galaxy Watch /
  Wear OS workout** (iOS Apple Watch Workout, via the companion app in `wear/`).
- **Triggers that iOS doesn't have:** a **notification** from the apps you choose, or from any app if it contains a word you
  typed; a **phone call** that comes in, is missed, begins or ends, also from certain people only; **headphones** that connect or
  disconnect; a **regular interval**, such as every hour between 9 and 5; and an event in your phone's **calendar** that begins,
  ends or is about to begin.
- **Gallery:** 25 ready-made shortcuts and automations to look at, change and add.
- **Shortcuts that run with a tap**, shown as cards with their own icon and colour, next to the automations that wait for
  a trigger. Search them, copy them, or share one as a file. Delete has an Undo.
- **Start a shortcut without opening Cuelet:** from an icon of its own on the home screen, from the list that comes with a long
  press on Cuelet's icon, or from one tile in Quick Settings.
- **Run After Confirmation** or **Run Immediately**, with **Notify When Run**, like iOS.
- **Put It Back Afterwards:** when the reason is over, the settings go back by themselves. "When I arrive at work, set the ringer
  to vibrate", and when you leave, the phone rings again. Or it is quiet during your meetings. What you change yourself meanwhile
  stays.
- **Only Once:** the automation turns itself off after its trigger has made it run, for tomorrow's early start, for example.
- **Actions:** show notification, open app / URL, get the contents of a URL (webhooks), Home Assistant service, set volume /
  ringer / Do Not Disturb, flashlight, brightness, screen rotation and timeout, speak text, clipboard, send SMS, reply to a
  message in its own chat, hide the notification that started it, ring until stopped, wait, media keys, vibrate, run another
  shortcut, **If / Otherwise**, **Choose from Menu**, lock screen, take screenshot, set alarm, start timer, plus
  **Send Location** (text or share a Maps link to a contact over SMS / WhatsApp / Telegram), **Capture Photo** and
  **Record Audio** (saved to the phone). Wi-Fi / Bluetooth / mobile data / Airplane / Dark Mode / Battery Saver toggles use
  [Shizuku](https://shizuku.rikka.app/) when available, and otherwise open the switch for you to tap.
- **Details in your texts:** insert who wrote, what they wrote, the app, the place, the time, the battery level or your next event
  into what a step says, shows or sends, such as “**Sender** wrote: **Message**”.
- **An editor like the iPhone's:** each step is a sentence, and you tap the blue words in it to change them. With a
  search for actions, Undo and Redo, and a Run button to try it out.
- **Shortcuts by Voice** (experimental, off until you switch it on in Settings): say or type "When I plug in the charger, turn on
  Do Not Disturb", in English or Hebrew, and check the shortcut that comes of it. Fixed rules on the phone do that, no AI
  model, so it works on any phone and doesn't understand everything. For harder wishes, hand your words to an AI app of
  your choice and paste its answer.
- **Check for Updates** in Settings: finds, downloads and opens a new version from this page, only when you tap it.
- **A tutorial** with pages to try out, which ends with a first shortcut of your own.
- **Your shortcuts in Android Auto**, to run with a tap on the car's screen. Off until you switch it on in Settings, and
  not tried in a real car yet.
- A **Run Log** that says what ran, what failed, and why.
- **Light / Dark / AMOLED** themes, and the design of the first versions as a choice (**Classic**).
- English and Hebrew (right-to-left) in full. In Russian, German, French, Spanish and Italian, most menus and most names of
  triggers and actions are translated. The rest is in English, also what came with 0.7.0 and 0.8.0.
- Clear **"Needs setup"** prompts for the permission each automation needs, requested only when used.
- **Keep Cuelet Running** in Settings: a checklist of what could stop automations on your phone, with the maker's own settings
  for Samsung, Xiaomi, Oppo, vivo, Huawei and others.

## No root, and what that costs

Android reserves some things for the Play Store or for root. This app uses the public, documented ways around that:
a foreground service, a notification listener, an accessibility service (to see which app is in front, and to act from
the background; it reads the screen only to press Send for Auto-send), geofences, and optional Shizuku for a few system
toggles. A sideloaded app also needs Android's "Allow restricted settings" step before Accessibility / Notification
access and, from Android 15, Send SMS can be switched on; the app explains this where it matters.

## Build

Android Studio, or the command line:

```
./gradlew :app:assembleDebug            # the phone app
./gradlew :wear:assembleDebug           # the Galaxy Watch / Wear OS companion
./gradlew :app:testDebugUnitTest :wear:testDebugUnitTest
```

JDK 17, Android SDK platform 36. Install your build with `adb install app/build/outputs/apk/debug/app-debug.apk`,
or just grab a ready-made signed APK from the [Releases page](https://github.com/DogT1/cuelet/releases/latest).
The watch companion is optional and only needed for the Workout trigger. It only reaches a phone app signed with the same
key, so build and install both yourself; it doesn't work with the APK from the Releases page. Open Cuelet on the watch
once and allow Physical activity.

## Privacy

- Automations, settings and what you enter in Connections live in the app's private storage, never in this repo. An
  exported or shared file holds your automations as they are, with the phone numbers, places and web requests in them.
  What you enter in Connections is never in it.
- The notification listener only looks at the apps its triggers support: mail, messages, clock, bedtime, Google Wallet
  and sound recognition. The **Notification** trigger adds the apps that you choose in it, or all apps if you switch on
  "Any app", but only while such an automation is switched on. **Phone Call** adds the notifications that Android marks as
  calls, and who calls is treated like the text of a message. The listener compares their notifications with your
  automations in memory, and drops the text at once if none of them runs. If one runs, its steps can use what you
  inserted, such as the sender or the message. The text is kept in memory until that run is over, or until you answer or
  swipe away the question that comes first. Cuelet never saves it, and the run log only has a generic reason ("Message
  (WhatsApp)"). It leaves the phone only if a step of yours sends it.
- **Calendar:** Android gives the permission for all calendars on the phone at once, and Cuelet asks for it only when a shortcut needs
  it. It only reads them, and never adds or changes anything. Titles and places are kept in memory only until a run is over, or until
  you answer the question that comes first, and the run log only says "Calendar event began". They leave the phone only if a step of
  yours sends them. So that each event starts a shortcut only once, Cuelet saves the event's number, its times and a checksum of title
  and times, but not the title. A calendar that you choose is saved by its name, which can be your email address, and goes along if you
  share that shortcut.
- With **Reply**, the chat app itself sends the answer, through the message's own notification. It doesn't answer your own
  messages, answers groups only if you allow it, and each chat at most once in 5 minutes.
- If you switch on shortcuts in Android Auto, then Android Auto and the Google app on your phone get what the car shows of
  them: names, symbols, triggers, and for some what they do, such as whom they text. Of a link (`https://…`) they only
  get the site's name. Android Auto can run them, and the Google app too while the phone is connected to a car. A tap on
  one that sends a message asks first; asked for by voice with its exact name, it runs at once. Cuelet refuses every
  other app. While one runs from the car, apps that may read your notifications can see its name too, as with any music
  player.
- Your home screen app gets the names and symbols of up to four of your newest shortcuts, for the long press on Cuelet's icon,
  and of those you add to it. Android keeps the name of the one on the Quick Settings tile. Of a link (`https://…`) in a name
  they only get the site's name. Android lets only your home screen app, the assistant chosen in its settings and parts of the
  system itself see and start these shortcuts, and one that sends a message still asks you first.
- To find an address, or the name of the place you are at, Cuelet asks Android's address service, which on most phones
  is Google's.
- **Shortcuts by Voice** opens the phone's own speech window, usually Google's, and only gets the text of what you said. That
  service may send your voice to its maker, by its own rules and settings. What you said is turned into a shortcut on the
  phone, isn't kept, and leaves it only if you tap **Ask an AI App**: then the app you choose gets your words, and a list
  of the sentences that Cuelet understands.
- **Check for Updates** in Settings asks GitHub for the newest release, and only when you tap it. As with any website,
  GitHub then sees your internet address, and also which version of Cuelet you have, but nothing about your shortcuts.
  An update is downloaded only when you tap Download, and Android asks you before it is installed.
- The accessibility service receives only "which app came to the front" events. It reads the screen only to press Send in
  WhatsApp or Telegram, if you choose Auto-send for Send Location. While it is on, the actions you choose can also open
  apps and links, lock the screen, take screenshots, and use the camera and microphone in the background.

## Device support

Cuelet needs **Android 14+** and does not run on every device. Google Play Services is required for everything that uses
your location and for the watch Workout trigger, and background reliability depends on your phone maker's battery
rules (Samsung, Xiaomi, Oppo, etc. each need the app allow-listed). **Settings > Keep Cuelet Running** in the app says
what to set on yours. The full matrix — minimum version, per-feature
hardware/service needs, per-brand background steps, and what's tested — is in **[COMPATIBILITY.md](COMPATIBILITY.md)**.

## Status / caveats

- Developed and tested on a Pixel 10 Pro XL (Android 17 beta), a Galaxy S23 FE (One UI) and a Galaxy Watch7.
- **Shizuku** doesn't run on the Android 17 beta yet ([upstream issue](https://github.com/RikkaApps/Shizuku/issues/2180));
  until it's fixed, the radio toggles open the relevant settings switch instead of flipping it.
- What came with 0.7.0 and 0.8.0 is checked with tests and on emulators. Phone calls on a Galaxy, real headphones, icons and the
  tile on the phones of other makers, and real Google, Outlook and Samsung calendars haven't been tried yet.
- **Capture Photo** and **Record Audio** save to the phone. To run without a tap, also on a locked phone, they need
  the App-trigger accessibility service on: Android allows the camera and microphone in the background only that way.
  Try it once on your phone, since phone makers can add limits of their own.

## License

MIT — see [LICENSE](LICENSE). Fork and rename freely; contributions welcome.
