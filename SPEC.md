# Spec: Pixel Automations

Status: APPROVED 2026-10-27 (with the decisions at the end). Modules and build order: see `CAPABILITY-MAP.md` (approved).

## Objective

The iPhone Shortcuts **Automation** tab on the user's Pixel 10 Pro XL, without root. The user creates a personal
automation the iOS way: **New Automation → pick a trigger → set its options → Run Immediately / Run After Confirmation
(+ Notify When Run) → add actions → Done**, and it fires reliably in the background. Phase 1 covers every iOS trigger
type; custom triggers and more actions come later.

### Research: what the iOS Automation tab offers

Sources: Apple's current Shortcuts User Guide ("Add automations", which lists the 20 trigger types for iOS 26/27) and
MacStories' full trigger list. Apple has since taken down its per-trigger detail pages, so options marked ⚠ come
from knowledge of iOS 17/18. Check them against an iPhone if you have one.

| # | iOS trigger | Options to reproduce |
|---|---|---|
| 1 | Time of Day | Time of Day / Sunrise / Sunset; offset ⚠ (at, 15/30/45 min, 1 h before or after); Repeat: Daily / Weekly (days) / Monthly (day) ⚠ |
| 2 | Alarm | Is Stopped / Is Snoozed (iOS 13 also had "goes off"); Any alarm / a specific one |
| 3 | Sleep | Wind Down Begins / Bedtime Begins / Waking Up ⚠ |
| 4 | Arrive | Location + radius; Any Time / Time Range |
| 5 | Leave | Location + radius; Any Time / Time Range |
| 6 | Before I Commute | Home or Work; at predicted time or 5/10/15/30/60 min before (MacStories: "Before I Leave") |
| 7 | CarPlay → Android Auto | Connects / Disconnects |
| 8 | Email | Sender(s), Subject Contains, Account, Recipient ⚠ |
| 9 | Message | Sender(s), Message Contains ⚠ |
| 10 | Transaction | Card(s), Merchant, Category ⚠ |
| 11 | Wi-Fi | Network(s) or Any; Joins / Leaves ⚠ |
| 12 | Bluetooth | Device(s); Is Connected / Is Disconnected ⚠ |
| 13 | Apple Watch Workout → **Galaxy Watch 7 workout** | Workout type(s); Starts / Ends ⚠. Small Wear OS companion app using Health Services passive monitoring (user activity state = exercise) sends start/end to the phone; Health Connect exercise sessions as a fallback for "Ends" (delayed until Samsung Health syncs) |
| 14 | NFC | A tag scanned and named in the app |
| 15 | App | App(s); Is Opened / Is Closed (Apple guide: opened = "open or switch to"; closed = "close or switch away") |
| 16 | Airplane Mode | Is Turned On / Is Turned Off |
| 17 | Do Not Disturb / Focus → Android Modes | Mode; When Turning On / When Turning Off ⚠ |
| 18 | Low Power Mode → Battery Saver | Is Turned On / Is Turned Off |
| 19 | Battery Level | Equals / Rises Above / Falls Below + percent slider ⚠ |
| 20 | Charger | Is Connected / Is Disconnected |
| 21 | Sound Recognition | Sound type (smoke/fire alarm, siren, doorbell, knock, baby crying, dog, cat, water running, appliance…) |

Not from iOS:

- 22, **Notification**. App(s) or Any app; Contains (required for Any app). Leaves out lasting ones and Cuelet's own.
- 23, **Regular Interval**. Every n minutes, all day or between two times (both ends count), on some days.
- 24, **Phone Call**. Comes in / Is missed (certain callers or any), from the phone app's notification; Begins / Ends (any call),
  from the phone's sound mode.
- 25, **Headphones**. Connect / Disconnect, with a cable or over Bluetooth.
- 26, **Calendar**. An event Starts / Ends / Before It Starts (5 min to a day before); a word in the title or place; certain calendars;
  all-day and free events or not.

Automation-wide options: **Run After Confirmation** (default, a notification you tap to run) or **Run Immediately**;
**Notify When Run** (only with Run Immediately). Each automation can be switched on or off in the list.
Not from iOS: **Only Once** (turns itself off after its trigger made it run; a run in which no condition held doesn't count) and
**Put It Back Afterwards** (what its steps changed goes back when the trigger's opposite happens, or for Time of Day at a chosen time).
A tap on Run begins the time of one that lasts until a chosen time, too. For other triggers it changes things for good, unless their
reason is there already.
Started from outside the app: an icon on the home screen, the list over Cuelet's own icon (the newest four without a trigger) and one
Quick Settings tile. A tap there follows the rules of a tap on the card: one that sends a message asks first, and the tile asks to
unlock a locked phone. An unfinished one runs as far as it gets, and a notification says what went wrong. No widget.
How the Android triggers work: see the mapping table in `CAPABILITY-MAP.md`.

### Acceptance criteria (phase 1)

- Every trigger above (13 is optional) can be created in the editor with the options listed, saved, and fires on the Pixel.
- Run After Confirmation shows a notification with a Run button; Run Immediately runs without asking and honours Notify When Run.
- Automations keep firing after a reboot, after the app is swiped away, and with the screen off (within Android's
  limits; known delays are written in the app's help per trigger).
- A trigger whose permission is missing shows as "Needs setup" in the list and links straight to the grant screen.
- Settings > Keep Cuelet Running shows what could stop Cuelet on this phone: battery, unused apps, notifications, the two services
  if an automation needs them, and the maker's own switch, which can only be ticked off. Each leads to the page where it is changed.
- Each run is logged (time, trigger, result, error) and visible in the app.
- Export and import of all automations as one JSON file.

## Tech Stack

- Kotlin 2.x, Jetpack Compose (Material 3), Android Gradle Plugin 8.x, JDK 17 (already on the PC)
- compileSdk/targetSdk 36 (Android 16), minSdk 34
- Room (storage), kotlinx.serialization (JSON), WorkManager (deferred work), Play Services Location (geofences)
- Shizuku API (`dev.rikka.shizuku:api`) for the optional privileged actions
- Tests: JUnit 5 / kotlin.test, Robolectric for Android-dependent units, Compose UI tests for the editor

## Commands

Run from the project folder on a local copy (Gradle must not build on the NAS share):

```
Build:     .\gradlew.bat assembleDebug
Unit test: .\gradlew.bat testDebugUnitTest
Lint:      .\gradlew.bat lintDebug
Install:   adb install -r app\build\outputs\apk\debug\app-debug.apk
UI test:   .\gradlew.bat connectedDebugAndroidTest   (phone attached)
Logs:      adb logcat -s PixelAutomations
```

## Project Structure

```
app/src/main/java/.../model/      Automation, Trigger*, Action*, RunMode; Room DAO; JSON codec
app/src/main/java/.../engine/     AutomationService (foreground), TriggerRegistry, Runner, RunLog, confirmation notifications
app/src/main/java/.../triggers/   one file per trigger provider (TimeOfDayTrigger.kt, ChargerTrigger.kt, …)
app/src/main/java/.../actions/    one file per action; shizuku/ for privileged ones
app/src/main/java/.../setup/      permission checks and grant screens
app/src/main/java/.../editor/     Compose screens: list, trigger picker, trigger options, actions, log
app/src/main/java/.../outside/    icons on the home screen, the list over the app's icon, the Quick Settings tile
app/src/main/java/.../voice/      the rules that turn a sentence into a draft, one file per language
app/src/test/                     unit tests (model, matching, codecs, scheduling math)
app/src/androidTest/              editor UI tests, on-device trigger smoke tests
docs/                             per-trigger notes: Android technique, permission, known limits
```

Source of truth lives on the NAS under git; builds run from a local
clone and are pushed back.

## Code Style

```kotlin
/** iOS "Battery Level": fires once each time the level crosses the threshold in the chosen direction. */
class BatteryLevelTrigger(
    private val condition: Condition,   // EQUALS, RISES_ABOVE, FALLS_BELOW
    private val percent: Int,
) : TriggerProvider {
    override val needs = emptySet<Permission>()

    override fun matches(previous: Int?, current: Int): Boolean = when (condition) {
        Condition.EQUALS -> current == percent && previous != percent
        Condition.RISES_ABOVE -> previous != null && previous <= percent && current > percent
        Condition.FALLS_BELOW -> previous != null && previous >= percent && current < percent
    }
}
```

One trigger or action per file, named after the iOS label. Pure matching logic kept apart from Android callbacks
so it can be unit-tested. User-facing labels match iOS wording where Android has the same concept.

## Testing Strategy

- Unit tests for each trigger's matching logic, time and sunrise/sunset maths, run-mode rules and JSON round-trips.
  Every trigger file has a test file.
- Robolectric for broadcast parsing (battery, power, airplane, Bluetooth).
- On-device smoke test per trigger: fire it for real (or with `adb shell` broadcasts and `cmd` commands where Android
  allows) and check the run log.
- Editor: Compose UI tests for create, edit, delete and enable/disable.

## Boundaries

- **Always:** keep everything on the phone; ask for a permission only when an automation needs it; log every run;
  run unit tests before each commit; build from the local clone.
- **Ask first:** adding a dependency not listed above; any network call other than a user-made webhook action;
  anything that needs Shizuku for a *trigger* (not just an action); publishing anywhere.
- **Never:** root, analytics or telemetry, copying code or assets from Apple or other apps, storing secrets in the
  repo, keeping Accessibility events beyond what a trigger needs to match, storing or logging notification
  text. A run may use such text for its steps: in memory only, until it ends or the question before it is answered.

## Success Criteria

1. Slice 1 (first build on the phone): Time of Day + Charger triggers, Show Notification action, both run modes,
   list/editor, run log, survives a reboot.
2. Phase 1 done: all 20 triggers (Workout optional) pass their on-device smoke test, with fidelity as in `CAPABILITY-MAP.md`.
3. The user can rebuild any of their iPhone automations from the iOS trigger list without workarounds, except the
   triggers marked Partial.
4. Battery: idle drain from the background service under 1% per day, measured with Battery Usage over 24 h.

## Decisions (2026-10-27)

1. ⚠ options stay as researched. The user has no iPhone to compare against, so they can be adjusted later in use.
2. Workout trigger: Galaxy Watch 7 (Wear OS) through a companion watch module, built after the phone triggers.
3. Webhook action ships with presets for the NAS, Pi-hole and Home Assistant. Tokens are
   entered on the phone and never stored in the repo.
4. Pixel: wireless debugging, paired with this PC. The phone runs the **Android 17 beta** (SDK 37); the app targets 36 and is tested on 17.

## Decisions (2026-12-30)

1. **Check for Updates** is the second network call of Cuelet's own (the first is Android's address service). It asks GitHub's
   API for the latest release, only after a tap, and needs `REQUEST_INSTALL_PACKAGES`. No check in the background.
2. **Shortcuts by Voice** is experimental and off by default. Fixed rules (`voice/`) turn a sentence into a draft that a person
   checks and saves; nothing is saved or run by voice alone. No language model in the app: the phone's own ones exist only on
   some phones, and those small enough to ship get most sentences wrong. The rules are held by the sentences in
   `app/src/test/resources/voice/`; new triggers and actions need sentences there in both languages.
3. An AI app gets the words only when the person shares them there. Its answer is read by the same rules, never run as it is.
4. **Put It Back Afterwards** remembers on the phone what each setting was before and after a step, only for runs that an end is
   known for, and forgets it at the end. `Trigger.end()` says what ends a trigger, and `restorables` in `actions/Afterwards.kt` which
   settings can go back. A new trigger needs an answer there, and a new step that changes a setting needs an entry.
5. A setting that the trigger itself waits for isn't put back (Wi-Fi for the Wi-Fi trigger, for example), or the automation would
   start itself again. Events are handled one after the other, so an end never overtakes its start. Steps that change such settings
   run one at a time too, or two automations would take each other's values for the old ones.
6. Calls are read from notifications, not with the phone permissions: those would show Cuelet every call and number, and Google
   Play and phone makers restrict them. What a call's notification says is treated like the text of a message.
7. Not built, on purpose: weather (needs a network service), a widget, several triggers joined by "or", repeat loops.

## Decisions (2026-12-31)

1. Events come from Android's calendar storage with `READ_CALENDAR`. Cuelet never writes there. What a title says is treated like the
   text of a message: in memory only, never in the run log. Of the events that a trigger has dealt with, only their numbers, their times
   and a checksum of title and times are saved, so that each starts it once, also after a restart or under a new number.
2. Without a choice, the calendars that the phone shows and that one can add events to count. Declined and cancelled events never do;
   all-day and free ones (and those of a day or longer) only with the switch, or in a chosen calendar that is only followed.
3. Begins, and whatever has Put It Back Afterwards, starts as long as the event isn't over, however late the phone notices it. Anything
   else starts if it was due at most 15 minutes ago. Saving, turning on or allowing it starts nothing. Ends, and Put It Back Afterwards,
   wait until no event that counts is going on. Each of several events that begin at the same minute has a run of its own (with Only
   Once, just the first), but there is only one question for all of them. Those that end together are one end.
4. A calendar that can't be read is not an empty one: nothing starts and nothing goes back until it can be read again. Without the
   permission, what such an automation had changed goes back at once. A chosen calendar that isn't on the phone counts as "Needs setup".
5. Not built, on purpose: adding or changing events, the end of each single event when several overlap, some time after an event,
   who takes part, several words at once.

