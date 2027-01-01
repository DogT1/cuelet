# Device support & compatibility

Cuelet is a no-root background-automation app, so it runs into the limits Android (and each phone maker) puts on
exactly that kind of app. It does **not** work on every Android device. Here is the honest picture.

## Hard requirements

- **Android 14 (API 34) or newer.** This is the biggest limit — Cuelet will not install on Android 13 or older.
  It relies on Android 14's foreground-service-type permission model for the Capture Photo / Record Audio / Send
  Location actions. Lowering the minimum is possible but needs per-API guards and testing on older versions, so it
  is the top item for reaching more devices (tracked as a known gap, not done yet).
- **Google Play Services** for anything location-based: the **Arrive**, **Leave** and **Before I Commute** triggers,
  sunrise and sunset, the If condition **At a place**, the **Send Location** action and the location in **Send SMS**. Also
  for the **Workout** trigger. On devices without Play Services (de-Googled / custom ROMs, some Huawei, Amazon Fire) those
  specific items don't work — everything else still does.

## Background reliability depends on the phone maker

Cuelet reacts to events while it isn't open, which OEMs restrict aggressively and *differently*. The in-app
**Unrestricted battery** permission (in Settings, or **Allow** on the Automation tab) covers the standard Android battery
exemption, but most skins add their own layer.

**Settings > Keep Cuelet Running** checks what Android can be asked about: the battery setting, the pausing of unused apps,
notifications, and the two services. On phones of the makers below it also says what to set. Its button opens the maker's page
if the phone lets other apps do that, and otherwise Cuelet's page in Android's settings.

- **Samsung (One UI):** Settings → Battery → Background usage limits → **Never sleeping apps** → add Cuelet.
- **Xiaomi / Redmi / POCO (MIUI / HyperOS):** enable **Autostart**, set battery to **No restrictions**, lock the app
  in recents.
- **Oppo / Realme / OnePlus (ColorOS / OxygenOS):** Cuelet's App info → Battery usage → **Allow background activity** and
  **Allow auto launch**.
- **Vivo / iQOO (Funtouch):** turn on **Autostart**, then Settings → Battery → **Background power consumption management** →
  **Don't restrict background power usage**.
- **Huawei / Honor (EMUI / Magic OS):** App launch → **Manage manually** (auto-launch, secondary launch, run in
  background). Also no Play Services — see above.
- **Tecno / Infinix / itel:** **Auto-start management**, in the app Phone Master or in the settings.
- **Asus:** Settings → Battery → **Auto-start Manager** → allow Cuelet.
- **Motorola:** Settings → Battery → **Background app use** or **Manage background apps** → **Always allow**. Not every model
  has it; Motorola names more than 4 GB of memory.
- **Lenovo:** if there is an app called Security, turn on **Autostart** in it.
- **Google, Nokia, Sony:** nothing beyond Android's own battery setting. On a Sony, STAMINA mode set to "Prefer battery time"
  can still hold apps back.

**Force stop** in Android's settings ends all automations until Cuelet is opened again. It also turns off Cuelet's
accessibility service, which the App trigger needs. On some makers' phones, swiping Cuelet away from the recent apps does the
same.

Without these, time / geofence / notification triggers may fire late or not at all. Per-brand steps:
[dontkillmyapp.com](https://dontkillmyapp.com).

## Per-feature needs (and what happens without them)

| Feature | Needs | Without it |
|---|---|---|
| Arrive / Leave / Before I Commute, sunrise / sunset, At a place, Send Location | GPS + Google Play Services | trigger / condition / action unavailable |
| Send SMS | a SIM / telephony (phones only); from Android 15, "Allow restricted settings" if you installed the app from a file | action fails, with the reason in the run log |
| Capture Photo | a camera; to run without a tap, also the App-trigger accessibility service | action fails, with the reason in the run log (saved photos go to the gallery) |
| Record Audio | a microphone; to run without a tap, also the App-trigger accessibility service | action fails, with the reason in the run log |
| Set Do Not Disturb | Do Not Disturb access; from Android 15, Cuelet can only end a Do Not Disturb that it turned on itself | action fails, with the reason in the run log |
| Screen Rotation, Screen Timeout, Set Brightness | "Modify system settings" allowed | action fails, with the reason in the run log |
| Phone Call, when it comes in or is missed | notification access, and a phone app that marks its notifications as calls, as Android asks for | nothing starts; "a call begins" and "a call ends" need neither |
| Calendar trigger and condition, Next Event | the Calendar permission, and a calendar app that shares its events with other apps. In Google Calendar that is Settings > General > "Share Google Calendar data with other apps", in Outlook "Sync calendars" in the settings of the account | nothing starts, and what such an automation had changed goes back; an If counts the calendar as empty, and Next Event says "nothing planned". Without the permission, a step that uses Next Event fails, with the reason in the run log |
| Headphones trigger and condition | "Nearby devices" allowed, to tell headphones from a speaker or a car | a Bluetooth speaker can count as headphones |
| Ring Until Stopped | notifications allowed, and full-screen notifications for the page over the lock screen | without notifications it doesn't ring, and the run log says why; without full-screen notifications it rings all the same, with Stop in the notification. It stops after ten minutes, or when the phone is unlocked, if that takes a PIN, a pattern, a password, a fingerprint or a face; silent if Do Not Disturb lets no alarms through |
| Hide Notification | notification access | action fails, with the reason in the run log |
| Add to Home Screen | a home screen app that takes icons from other apps | the entry isn't shown |
| Add to Quick Settings | your yes to Android's question; after three refusals Android stops asking until the phone restarts | add the Cuelet tile by hand where Quick Settings are edited, then choose the shortcut again |
| Put It Back Afterwards for Wi-Fi, Bluetooth, Mobile Data, Airplane Mode, Dark Mode and Battery Saver | [Shizuku](https://shizuku.rikka.app/) running + allowed | they stay as they are, and the run log says so |
| NFC trigger | NFC hardware | trigger unavailable |
| Bluetooth trigger | Bluetooth | trigger unavailable |
| Set Wi-Fi / Bluetooth / Mobile Data / Airplane Mode / Dark Mode / Battery Saver, Force-stop App | [Shizuku](https://shizuku.rikka.app/) running + allowed | opens the settings page with the switch or button for you to tap instead (from a trigger, after a tap on a notification) |
| Your shortcuts in Android Auto | Android Auto as it came with the phone, and "Unknown sources" allowed in its developer settings, because Cuelet doesn't come from the Play Store | the car's screen doesn't show Cuelet |
| Those that open something or set an alarm or timer, in the car | the App-trigger accessibility service enabled | the car's screen leaves them out |
| Those that switch Wi-Fi, Bluetooth, Mobile Data, Airplane Mode, Dark Mode or Battery Saver, or force-stop an app, in the car | [Shizuku](https://shizuku.rikka.app/) running + allowed | the car's screen leaves them out |
| Those with Choose from Menu or Ring Until Stopped, in the car | not possible, they need you at the phone | the car's screen leaves them out |
| Speaking in Shortcuts by Voice | a speech service: Google's app, or that of the phone's maker | you type instead, or use the microphone of your keyboard |
| Check for Updates | the APK from the Releases page, and "Install unknown apps" allowed for Cuelet | Android refuses an update that is signed with another key, such as over a build of your own |
| Workout trigger | Wear OS 3+ watch with Health Services + the `wear/` companion | trigger unavailable |
| Transaction trigger | Google Wallet | trigger unavailable |
| Alarm trigger | Google Clock or Samsung Clock | other clock apps may not be detected |
| Lock Screen / Take Screenshot | the App-trigger accessibility service enabled | action fails, with the reason in the run log |
| Auto-send in Send Location | the App-trigger accessibility service enabled | the chat opens (from a trigger, after a tap on a notification) and you tap Send |
| Open App / URL, Set Alarm, Start Timer from a trigger, or later than about 10 seconds after a tap on an icon or the tile | the App-trigger accessibility service enabled | a notification to tap |

The app installs on tablets and non-cellular devices (all hardware features are declared optional); the features
that need missing hardware are simply unavailable or fail gracefully — they don't crash the app.

## Tested on

- Pixel 10 Pro XL (Android 17 beta)
- Galaxy S23 FE (Android 16, One UI)
- Galaxy Watch7 (Wear OS)

Other brands and versions (on Android 14+) are expected to work but are **not** verified. The background-reliability
notes above are the most likely rough edges.

## Known gaps

- **Android 13 and older:** not supported (minSdk 34).
- **Non-Google-Play devices:** nothing that uses your location works there, nor does the watch Workout trigger.
- **Watch companion:** it only reaches a phone app signed with the same key, so not the APK from the Releases page.
- **Shortcuts in Android Auto:** built from Google's documentation and not tried in a real car yet. Cars that run Android
  themselves (Google built-in) aren't supported, only Android Auto from the phone.
- **Shizuku on the Android 17 beta:** blocked upstream
  ([issue #2180](https://github.com/RikkaApps/Shizuku/issues/2180)); radio toggles fall back to opening the settings
  panel.
- **Camera and microphone in the background:** Android lets an app that isn't on screen use them only with an
  exemption. For Cuelet that is the App-trigger accessibility service (checked with a locked screen on the Android 16 and
  17 emulators), or your tap on the notification of a "Run After Confirmation" automation. Phone makers can add their own
  limits, so try it once on your phone.
- **Calls on a Galaxy:** Samsung marks a call that rings like one that goes on. Cuelet tells them apart by the phone's sound, about
  two seconds after it began to ring, so one that you answer sooner doesn't count. Built from other developers' reports, and not
  tried on one yet.
- **Calendars:** Cuelet reads what is stored in Android's own calendar storage, where Google Calendar, Samsung Calendar and Outlook can put
  their events. It is tested with invented events, not with those apps. An event made on a computer counts once the phone has synced it.
  Google Tasks, apps that keep their events to themselves, and the calendar of a separate work profile can't be read.
- **Missed calls in chat apps** count only where the app marks them as such. Telegram, for one, reports them as a message.
- **Put It Back Afterwards and Do Not Disturb:** a silent ringer can only go back by ending every Do Not Disturb, so a schedule that
  began meanwhile ends with it. On Android 14, which has one Do Not Disturb for all apps, the Do Not Disturb step does the same.
  From Android 15 on, a phone that was silent without Do Not Disturb gets silent with it when it goes back.
- **Put It Back Afterwards and muted media:** if Do Not Disturb is set on the phone to mute media or alarms too, a media or alarm
  volume that an automation changed before turning it on may stay as it is.
- **Put It Back Afterwards and headphones:** Android keeps one media volume for each device. Once the headphones are gone, their own
  volume can't be put back. The phone's own is as before.
- **Icons and the Quick Settings tile:** built from Android's documentation and source, and not verified on phones of all makers.
  Some restrict what an app may open from the background.
- OEM background-killing (above) can delay or drop triggers until the app is allow-listed.
