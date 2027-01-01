# Changelog

Notable changes per release. **Before tagging a new version, add a `## vX.Y.Z` section here** — the release
workflow pulls the matching section into the GitHub Release notes, so every version ships with its fixes listed.

## v0.8.0

### Added
- **Calendar**, a new trigger, starts when an event in your phone's calendar begins, when it ends, or some time before it, from
  5 minutes to a day. You can limit it to a word in the title or the place, such as "dentist", or to certain calendars. The editor
  shows the next event that would start it.
- **Quiet in meetings:** with Put It Back Afterwards, the phone goes to vibrate when a meeting begins and rings again after it. If
  meetings overlap or follow each other, it waits for the last one.
- **Calendar in an If** asks whether there is an event now, today or tomorrow. So a wake-up shortcut can stay silent on a day that
  is marked "Vacation".
- Your texts can use the event's **title, place, start and end**, such as "Dentist at 09:30". Any shortcut can use your **Next Event**.
- The **Gallery** has three more ideas: Quiet in Meetings, Ten Minutes Before and What's Next?
- **Shortcuts by Voice** understands all of this in English and Hebrew: "When a meeting begins, set the phone to vibrate", "10 minutes
  before my dentist appointment remind me", "Tell me my next event".

### Fixed
- **Shortcuts by Voice** no longer mixes up the times when some days have one of their own. "Wake me up at 7, but at 9 on weekends"
  now rings at 7 from Monday to Friday, and Cuelet says that the second time needs a shortcut of its own.
- "Wake me every morning at 7 but not on the weekend" rings from Monday to Friday. It used to ring on weekends only.
- A day that belongs to the text stays in it. "Remind me at 8 that the party is on Friday" comes at 8 and says all of it. Before, it
  came on Fridays and said "The party is".
- What comes after a colon is the text, as in "Text Dana at 8: I'm on my way".
- "When my phone is at 100 percent" no longer means below 100, and "before midnight" and "after midnight" are the right hours.
- In Hebrew, "Set the clock for seven every day" rings at seven. It used to set that alarm at eight each day.

### Good to know
- There is one new permission, Calendar, and Cuelet asks for it only when a shortcut needs it. Android gives it for all calendars on
  the phone at once. Cuelet only reads them. Titles and places aren't saved and don't appear in the run log. They leave the phone
  only if a step of yours sends them.
- Events that were declined or called off never count. Invitations count until you decline them. In your own calendars, events that
  last all day and those marked as free start nothing unless you switch them on. An If counts them once you give it a word such as
  "Vacation".
- Unless you choose calendars, those you can add events to count, also a shared family calendar. Calendars that you only follow, such
  as holidays, have to be chosen, and then all of their events count. If a chosen calendar isn't on the phone any more, the shortcut
  says that it needs setup.
- Cuelet sees only what calendar apps share on the phone. Google Calendar and Outlook each have a switch for that, and Outlook's is
  off at first. If nothing is found, the editor says where to look. An event made on a computer counts once the phone has synced it.
- Google Tasks and the calendar of a separate work profile can't be read.
- It is tested with invented events on Android 16 and 17 emulators, not yet with a real Google, Outlook or Samsung calendar.

## v0.7.0

### Added
- **Gallery**, a new tab, has 22 ready-made shortcuts and automations, such as "Find My Phone", "Louder After a Missed Call"
  and "Tell Me Later". Tap one to see what it does, change what you like, and add it. In Classic you find it in the menu.
- **Phone Call**, a new trigger, starts when a call comes in, when you miss one, or when a call begins or ends. The first two
  can wait for certain people, and the steps can use who it is, such as "Dana is calling". It also hears calls in WhatsApp and
  other apps that show them the way Android asks them to.
- **Put It Back Afterwards**, a new option for automations, brings the settings back when the reason is over. "When I arrive at
  work, set the ringer to vibrate": when you leave, the phone rings again. It works for the volumes, the ringer, Do Not Disturb,
  brightness, the flashlight, the screen's rotation and timeout, and with Shizuku for Wi-Fi, Bluetooth and the like. For a time
  of day you choose until when. What you change yourself meanwhile stays, and the run log says what went back.
- **Only Once**, another new option, turns an automation off after it has run. So "At 08:00" can be for tomorrow only.
- **Add to Home Screen** and **Add to Quick Settings** let you start a shortcut without opening Cuelet. Hold a card for them, or
  open More in the editor. In Classic, the buttons are at the bottom of the editor. The icon has the colour and symbol of the
  card and changes with it. There is one tile, for a shortcut of your choice. A long press on Cuelet's own icon lists your
  newest shortcuts.
- **Keep Cuelet Running**, a new page in Settings, shows what could stop your automations on this phone, and a tap leads to the
  place where you change it. On phones by Samsung, Xiaomi, Oppo, OnePlus, vivo, Huawei, Honor, Motorola and others it also says
  which of the maker's own settings to change.
- **Regular Interval**, a new trigger, starts every few minutes or hours, all day or between two times, on the days you choose.
- **Headphones**, a new trigger, starts when headphones connect or disconnect, with a cable or over Bluetooth. An If for
  headphones no longer counts a Bluetooth speaker or a car. For that it needs "Nearby devices", so a shortcut with it may show
  "Needs setup" after the update.
- **Ring Until Stopped**, a new step, plays your alarm sound as loud as it gets until you tap Stop, also on silent. Unlocking the
  phone with a PIN, a fingerprint or the like stops it too.
- **Hide Notification** takes away the notification that started the automation, for good or for some time.
- **Screen Rotation**, **Screen Timeout**, **Set Dark Mode** and **Set Battery Saver** are new steps. The last two flip the
  switch with Shizuku, and otherwise open the page with it.
- **Shortcuts by Voice** understands all of these, and much more: "every hour between 9 and 5", "only once", "until 7 in the
  morning", "on weekdays except Friday", "and put it back when I leave". Of two shortcuts in one sentence it makes the first, and
  names the other.

### Fixed
- **Allow** in the note about the battery no longer closes Cuelet on a phone that lacks Android's question for it.
- Stopping a run that has turned on the flashlight turns it off, if a later step would have done so.
- In Hebrew, the step for Do Not Disturb shows both of its quotation marks.

### Good to know
- For calls that come in or are missed, Cuelet reads the notification of the phone app, so it needs notification access. Who
  called is kept in memory until the run is over, and never saved. On a Galaxy, a call counts about two seconds after it began
  to ring, and one that you answer sooner doesn't. This is built from other developers' reports, not tried on one yet.
- Put It Back Afterwards is offered where something ends the trigger, such as the charger, an app, a place or a time of day. A
  message or an NFC tag is over as soon as it comes, so there it isn't. A tap on Run begins the time of one that lasts until a
  time of day, too.
- Android ties a silent ringer to Do Not Disturb. If one of your schedules begins while an automation keeps the ringer silent,
  putting the ringer back ends that schedule too. On Android 14, which has one Do Not Disturb for all apps, the Do Not Disturb
  step does the same.
- A shortcut that sends a message asks first with a notification when you start it from an icon or the tile. Your home screen
  app gets the names and symbols of your newest shortcuts for the list over Cuelet's icon.
- When a hidden notification comes back after a time, new messages in the same chat have stayed hidden too, and they started no
  automation before that. Android does it that way.
- Total silence in Do Not Disturb also silences Ring Until Stopped.
- The buttons that open the makers' own settings haven't been tried on real phones of all of them. If such a page doesn't open,
  Cuelet's page in Android's settings opens instead.

## v0.6.0

### Added
- **Shortcuts by Voice**, an experiment that you switch on in Settings: say or type what should happen and when, such as "When
  I plug in the charger, turn on Do Not Disturb", and Cuelet puts the shortcut together. A microphone for it appears next to
  the plus, in the new design and in Classic. You check the shortcut, change what you like, and save it.
- Shortcuts by Voice understands English and Hebrew, by fixed rules on the phone. It needs no account and no permission. It is
  no AI that understands everything: what it couldn't use of your words, it tells you.
- For harder wishes there, **Ask an AI App** hands your words to an app of your choice, such as Gemini or ChatGPT, and
  **Paste Its Answer** makes a shortcut of what that app says.
- **Check for Updates** in Settings asks GitHub for the newest version, only when you tap it, and downloads it when you tap
  Download. Android asks before it installs.

### Fixed
- On Android 17, a message of an app that is locked with App Lock starts **Message** and **Notification** only once. It
  started them again whenever Android showed it anew.

### Good to know
- To hear you, Shortcuts by Voice opens the phone's own speech window, usually Google's, which may send what you say to its
  maker. Cuelet only gets the text. On a phone without one, you type, or use the microphone of your keyboard.
- While App Lock hides an app, Android tells Cuelet neither who wrote nor what. So an automation that waits for a sender or a
  word doesn't start for those messages, not even after you unlock the app.
- Check for Updates can only help from this version on: to get it, install this one by hand once more.

## v0.5.1

### Fixed
- **Message** and **Email** start once for each message and each mail. Apps show the same one again when the next one comes,
  after your answer, after a snooze or when they start, and the automation ran again each time. With Google Messages it could
  run twice for one text, because of the short notice "Messages is doing work in the background".
- "When I get a message" starts again when a text has a one-time code in it. In 0.4.0 and 0.5.0 such a text started nothing on
  Android 15 and newer. Android hides from Cuelet who sent it and what it says, and also hides the next ones in that chat until
  you have read it. So an automation that waits for a sender or a word doesn't start for them, and Reply treats the chat as a
  group. Your own answer in such a chat can count as a message.
- A running backup, download or call in WhatsApp doesn't start them any more, nor does a reminder from the calendar in Outlook.
- Messages that were sent while the phone was off count now, also for the Notification trigger. What was there before the
  restart doesn't count again. The same goes for the mails of a Google account in Gmail.

### Good to know
- If several messages come in one chat at once, only the newest counts.
- A missed call in WhatsApp still counts as a message, and so does its notice "You may have new messages".
- What was sent before you made, changed or switched on an automation doesn't start it, even if it arrives later.
- Outlook doesn't say when a mail came, nor does Gmail for accounts that aren't from Google. So unread mails that they show
  again can start a new automation, and after a restart of the phone or of Cuelet they count again.
- For this, Cuelet saves the time of the newest message, but never what a message says or who sent it.
- It is tested with Google Messages, and with stand-ins for the other apps.

## v0.5.0

### Added
- **Notification**, a new trigger: "When I get a notification from DHL containing “delivered”". Choose one or more apps. The
  word is optional, and Cuelet looks for it in the title and the text. With **Any app** it works for every app on the
  phone, and then it needs a word.
- With **Insert**, the steps can use the notification's title and text and the name of the app.
- **Reply** works with this trigger too, for chat apps whose notifications have a reply button. The same limits apply: one
  reply per chat in 5 minutes, and groups only if you allow them. If an app doesn't say whether a chat is a group, Cuelet
  treats it as one. It does the same with a chat that isn't called by the name of whoever wrote. It is tested with
  stand-ins, not with real chat apps yet.
- It is in the new design and in Classic, in English and Hebrew.

### Fixed
- If Cuelet asks before a Reply, the question now says who gets it. It names nobody if no reply may go there, as to a group
  that you didn't allow. When someone else writes meanwhile, a question about them takes its place, and a tap on the one
  before does nothing. A menu that comes before a Reply says who gets it, too.
- If you tap Run, or choose from a menu, and the reply doesn't go out, a notification tells you why. When it was held back,
  for example because the chat already got one in the last 5 minutes, only the run log said so. After a tap on a menu that was
  still there when Android had closed Cuelet, nothing said so.
- A quick second tap on Run does nothing any more. It could run the automation twice.
- The words you look for, also in the Message and Email triggers, are now found if the notification has invisible marks for
  the direction of writing between them, as on a phone in Hebrew.
- The run log no longer shows "Not run" with the green check of a run that worked.
- In Android Auto, a link in the text of a Reply step is now shortened to its site's name, as in other steps.
- An inserted text can no longer get into the run log when the site's name in a web address has a space in it.

### Good to know
- It leaves out what stays there, such as music, navigation and running downloads, and Cuelet's own notifications. That a
  download is done counts.
- A notification that is shown again only counts if its text is new, and starts the same automation at most once a minute.
  If it is a list, only its new lines count, unless you swiped it away in between. An automation starts at most 10 times a
  minute this way. After that, the run log says that it was held back.
- In a chat, only the newest message counts, and it starts the same automation only once, however often its app shows it,
  even if it is corrected or deleted later. Messages that were sent before the automation was set up or switched on, or
  before the phone was started, don't count. What other apps show again after a restart does.
- It needs no new permission, only the notification access that the Message trigger uses. Besides the mail, chat, clock,
  bedtime, Wallet and sound recognition apps that it always looks at, Cuelet reads the notifications of the apps you chose,
  or of all apps with "Any app", only while such an automation is switched on. What they say is never saved, and never in
  the run log.
- Only notifications that Android shows can start it. Android 15 and newer may hide the text of those with login codes. If
  such a code comes as a chat or text message, it starts nothing.
- Older versions of Cuelet can't open an exported file that has an automation with this trigger in it.

## v0.4.0

### Added
- **Insert: what started it, in your own texts.** In a step's text, tap **Insert** and choose a detail. It stands there as
  a coloured word, and the run fills it in: "**Sender** wrote: **Message**". A message gives its sender, text and app; a mail
  its sender, subject and app; a Wallet payment or a recognised sound the text of its notification; and an app, place,
  Wi-Fi network, Bluetooth device, NFC tag or workout its name. The time, the date, the battery level and what started
  the run are always there. It works in notifications, spoken text, text messages, the clipboard, web addresses and
  requests, Home Assistant data, the note of Send Location, and the names of alarms and timers. Phone numbers stay as you
  typed them, so nobody who writes to you can decide who gets a text.
- **Reply**, a new step for the Message trigger. It answers in the same chat, through the message's own notification, as if
  you had typed it there. So that two phones can't answer each other forever, a chat gets at most one reply in 5 minutes. Groups are
  only answered if you switch that on. It is tested with a stand-in for WhatsApp, not with the real apps yet.
- Both are in the new design and in Classic, in English and Hebrew.

### Changed
- What a message says is now kept in memory while a run that it started goes on, or until you answer or swipe away the question
  that comes first. Before, it was dropped as soon as it was compared. It is still never saved, and never in the run log. If
  Android closed Cuelet before you tapped Run, such an automation doesn't run, and says why.
- With **Run**, there is no message. The steps then use the name of the detail, such as "[Message]", and Reply sends nothing.

### Fixed
- The Message trigger no longer starts from a message that you wrote yourself, which chat apps show in the same
  notification.

## v0.3.0

The first release since v0.1.2. It also has everything listed under [v0.2.0](https://github.com/DogT1/cuelet/blob/main/CHANGELOG.md#v020),
which was never released by itself: most of all the new look, and that a tap on a card now runs it. "Changed" and
"Fixed" in this section compare with that version.

### Added
- **A tutorial.** Six short pages with cards to try out, then a first shortcut that you make yourself, with a hint for
  each step. It comes by itself when you first open the app and nothing is there yet. Later it's at the top of Settings,
  under **How to Use Cuelet**.
- **Your shortcuts in Android Auto.** The car's screen lists them, and a tap runs one. One that sends a message asks
  first, but not if you ask for it by voice with its exact name. Those that need you at the phone aren't shown, for
  example with **Choose from Menu**. Switch it on in Settings, under **Android Auto**. The page there says what to do
  once in Android Auto itself, which hides apps that don't come from the Play Store until you allow "Unknown sources".
  This is built from Google's documentation. It hasn't been tried in a real car yet, and neither has asking for a
  shortcut by voice there ("Play Good Night on Cuelet").
- **Swipe left or right** to go to the next tab.
- **The old design, for those who prefer it.** Settings, **Design**, **Classic** brings back the pages as they were up to
  version 0.1.2.

### Changed
- A row in Automation is no longer deleted by swiping it. Hold it and choose Delete. If you switch off **Swipe Between
  Tabs** in Settings, swiping deletes again.

### Fixed
- When you leave the editor with Android's Back, it goes by what is there now. It could save something unfinished without
  asking, or claim that something was still missing when nothing was. The x at the top was always right.
- After you delete something, a tap on the words beside **Undo** no longer reaches the card behind them.
- With a keyboard, Tab leads on from a long text to the next field instead of writing into the text.
- An If about a chosen Bluetooth device no longer says that any device counts while Cuelet may not see your devices.

## v0.2.0

### Changed
- **A new look, close to the iPhone's Shortcuts app.** Three tabs: **My Shortcuts**, with a coloured card for each,
  **Automation**, with those that wait for a trigger, and the **Run Log**. Settings are at the top left of My Shortcuts.
- **Tapping a card runs it**, also one that has a trigger. To change it, tap the round button on the card, or its row in
  Automation, where the on/off switches are now.
- **A new editor.** Each step is a sentence, and you tap the blue words in it to change them. Hold a step to drag it, also
  into and out of **If / Otherwise** and **Choose from Menu**, or move it with its menu. There is a search for actions,
  **Undo**, **Redo**, **Share** and **Run**. Closing the editor saves, and it only asks if something is still missing.
  What you haven't saved yet is still there after Android ended the app.
- Colours with more contrast, in Light, Dark and AMOLED. The pages work with text twice as large, on narrow phones, with
  a screen reader and with a keyboard.
- **Notify When Run** is off for new automations, and a new **Send SMS** step attaches your location only if you switch
  that on. What you already have keeps its settings.
- **Export** and **Import** are in Settings, under Backup. What you type in Connections is kept at once.
- New names: Webhook is **Get Contents of URL**, Run Another Automation is **Run Shortcut**, and Wi-Fi, Bluetooth, mobile
  data and airplane mode each have their own **Set** action.
- The new texts are complete in English and Hebrew. In Russian, German, French, Spanish and Italian, a good part of the
  app is still in English.

### Added
- Shortcuts without a trigger, which run when you tap their card.
- A card shows when it is running, whatever started it, and can stop it.
- An icon and a colour for each shortcut, a search, **Select** for several at once, **Duplicate**, and **Share** as a file.
- **Undo** after Delete. If another shortcut still runs the one you delete, the app asks first.
- A shortcut that still lacks something opens there when you run it or turn it on, instead of failing.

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
- If a run fails, a notification tells you, whether or not **Notify When Run** is on. While the app is open, it tells you
  itself about a run you started there.
- **Set Alarm** and **Start Timer** work. They need Android's "Set an alarm" permission, which every phone gives at
  install without asking.
- **Open URL** and **Get Contents of URL** also take addresses that begin with HTTPS:// in capitals, as some QR codes have
  them.
- Half an emoji in a name, which a keyboard can leave behind, can no longer keep the app from opening.
- What you run in the app opens other apps and pages at once, instead of leaving a notification to tap.
- "Needs setup" now names every permission an automation needs, also those of an automation that it runs.
- **Run Shortcut** in an imported file runs the imported one. If that is neither in the file nor on your phone, you choose
  again, so it can't run another of yours by mistake.
- Every weekday can be tapped on a narrow phone, and all choices of an If can be reached.
- A notification from Cuelet no longer opens the app a second time, on top of what you were editing.
- Hebrew and English names, times and numbers in one line keep their order.
- Connections says so if the Home Assistant address lacks its http:// or https://.
- An automation that runs long, such as a recording or a wait, no longer delays the others. It keeps the phone awake for
  up to 10 minutes and goes on after you leave the app, so that it can finish. The new permission for that, "Prevent phone
  from sleeping", is also given at install without asking.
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
