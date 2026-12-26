# Changelog

Notable changes per release. **Before tagging a new version, add a `## vX.Y.Z` section here** — the release
workflow pulls the matching section into the GitHub Release notes, so every version ships with its fixes listed.

## Unreleased

### Fixed
- **Capture Photo** and **Record Audio** no longer crash the app when Android refuses the camera or microphone, which
  also stopped every other automation for a while. Without a tap they need the App-trigger accessibility service on;
  the editor now asks for it.
- Photos from **Capture Photo** are upright, however you hold the phone. They used to be saved lying on their side.
- With background usage turned off in its battery settings, the app no longer crashes half a minute after you open it
  a second time.
- The run log says what really happened. A photo, a recording, a text, a spoken text or a Do Not Disturb change that
  didn't work, a notification or question that Android blocked, or a **Send Location** that couldn't get your location, is
  logged as Failed with the reason, for example no permission, airplane mode, or camera access turned off for the whole
  phone. The steps after it still run, except after a question: without an answer the automation stops there. If a step
  only opened a page where you press the switch, **Send** or **Force stop** yourself, the log says that the last tap is
  yours. It can't tell whether Auto-send pressed Send in WhatsApp or Telegram.
- **Auto-send** presses Send only in WhatsApp or Telegram itself. If another app came to the front just after the
  chat opened, it could press a Send button there.
- If a run you started with a tap fails, a notification tells you.
- An automation that runs long, such as a recording or a wait, no longer delays the others, and it keeps the phone
  awake for up to 10 minutes so that it can finish.
- After Stop in Android's list of active apps, the next alarm, place, NFC tag or Run tap switches the background service
  on again.
- **Allow** in the editor leads somewhere: first Android's pop-ups, then the Settings page for what is left, also for a
  permission you refused earlier. For Send SMS the editor now explains the extra step that Android 15 and later want from
  an app installed from a file.
- The Accessibility page and the README now say everything the App-trigger service is used for, and hints no longer call
  the app Automations.

## v0.1.2

### Fixed
- NFC: the app no longer reacts to every NFC card near the phone (a transit or bank card in the case made it
  scan nonstop). The tag listener now only runs while an automation with an NFC trigger is switched on.

### Added
- 14 more conditions for **If / Otherwise**, in the spirit of iPhone Shortcuts: battery saver, airplane mode,
  dark mode, internet over Wi-Fi / mobile data / none, Bluetooth device connected (any or a specific one),
  headphones, ringer mode, volume above / below, music playing, on a call, at a place, phone locked,
  app in front, and a random chance.
- A grouped **Pick a condition** sheet, like Add Action, now that the If step has 21 conditions.

## v0.1.1

### Fixed
- Rotating the phone no longer bounces you back to the automations list — the app is locked to portrait.

## v0.1.0

First public release — iPhone-style automations for Android, with no root.

### Added
- 20+ triggers: time & sun, alarm, sleep, arrive / leave, commute, Android Auto, email, message, Wi-Fi, Bluetooth,
  NFC, app open/close, airplane, Do Not Disturb, battery, charger, sound — and a Wear OS workout.
- A When → Do editor with **If / Otherwise** and **Choose from Menu**.
- Rich actions: notify, speak, open app / URL, webhook, Home Assistant, volume / ringer / DND, flashlight,
  brightness, send SMS, send location (to a contact over SMS / WhatsApp / Telegram), capture photo, record audio,
  lock screen, screenshot, set alarm, start timer.
- Seven languages (English, Hebrew RTL, Russian, German, French, Spanish, Italian) and Light / Dark / AMOLED themes.
