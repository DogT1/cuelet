package com.tuvin.pixelautomations

import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.model.AlarmEvent
import com.tuvin.pixelautomations.model.AppRef
import com.tuvin.pixelautomations.model.Apps
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.BtDevice
import com.tuvin.pixelautomations.model.CalendarEvent
import com.tuvin.pixelautomations.model.Condition
import com.tuvin.pixelautomations.model.Detail
import com.tuvin.pixelautomations.model.Internet
import com.tuvin.pixelautomations.model.LevelCondition
import com.tuvin.pixelautomations.model.Place
import com.tuvin.pixelautomations.model.Radio
import com.tuvin.pixelautomations.model.SendVia
import com.tuvin.pixelautomations.model.SleepPhase
import com.tuvin.pixelautomations.model.TimeWindow
import com.tuvin.pixelautomations.model.Toggle
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.voice.Known
import com.tuvin.pixelautomations.voice.Role
import com.tuvin.pixelautomations.voice.Understood
import java.net.URLDecoder
import java.time.LocalDateTime

/*
 * Phones to say sentences to, and what became of a sentence in the short words that stand behind it in test/resources/voice:
 * “TIME 07:00 1,2,3,4,5 | WIFI on ; SAY good morning ; CANNOT order a pizza”.
 */

private val apps = listOf(
    "com.spotify.music" to "Spotify", "com.whatsapp" to "WhatsApp", "com.waze" to "Waze", "com.google.android.youtube" to "YouTube",
    "com.google.android.apps.youtube.music" to "YT Music", "com.google.android.apps.maps" to "Maps", "com.google.android.gm" to "Gmail",
    "com.android.chrome" to "Chrome", "com.instagram.android" to "Instagram", "org.telegram.messenger" to "Telegram", "com.netflix.mediaclient" to "Netflix",
    "com.google.android.GoogleCamera" to "Camera", "com.google.android.dialer" to "Phone", "com.google.android.apps.messaging" to "Messages",
    "com.google.android.calendar" to "Calendar", "com.google.android.deskclock" to "Clock", "com.android.settings" to "Settings",
    "com.google.android.calculator" to "Calculator", "com.google.android.apps.photos" to "Photos", "com.Slack" to "Slack", "com.facebook.katana" to "Facebook",
    "com.zhiliaoapp.musically" to "TikTok", "us.zoom.videomeetings" to "Zoom", "com.discord" to "Discord", "com.duolingo" to "Duolingo",
    "com.wolt.android" to "Wolt", "com.tranzmate" to "Moovit", "com.shazam.android" to "Shazam",
)
private val roles = mapOf(
    Role.CAMERA to "com.google.android.GoogleCamera", Role.PHONE to "com.google.android.dialer", Role.MESSAGES to "com.google.android.apps.messaging",
    Role.CALENDAR to "com.google.android.calendar", Role.CLOCK to "com.google.android.deskclock", Role.SETTINGS to "com.android.settings",
    Role.CALCULATOR to "com.google.android.calculator", Role.GALLERY to "com.google.android.apps.photos", Role.MAPS to "com.google.android.apps.maps",
    Role.BROWSER to "com.android.chrome", Role.MAIL to "com.google.android.gm", Role.MUSIC to "com.google.android.apps.youtube.music",
)
private val inHebrew = mapOf(
    "com.google.android.apps.maps" to "מפות", "com.google.android.GoogleCamera" to "מצלמה", "com.google.android.dialer" to "טלפון",
    "com.google.android.apps.messaging" to "הודעות", "com.google.android.calendar" to "יומן", "com.google.android.deskclock" to "שעון",
    "com.android.settings" to "הגדרות", "com.google.android.calculator" to "מחשבון", "com.google.android.apps.photos" to "תמונות",
    "com.google.android.apps.youtube.music" to "YouTube Music", "com.bnhp.payments.paymentsapp" to "ביט", "com.unicell.pangoandroid" to "פנגו",
)
private val home = Place("Home", 32.1, 34.8)
private val work = Place("Work", 32.0, 34.7)
private val gym = Place("Gym", 32.2, 34.9)

private fun phone(apps: Map<String, String>, places: List<Place>, shortcut: String, workdays: Set<Int>): Known {
    val all = apps.map { AppRef(it.key, it.value) }
    val car = BtDevice("1", "Mazda")
    return Known(
        all, roles.mapValues { (_, pkg) -> all.first { it.pkg == pkg } }, places, listOf(car, BtDevice("2", "JBL Flip 5"), BtDevice("3", "Pixel Buds Pro")), listOf(car),
        listOf("Home-5G", "Office"), listOf(Automation(7, shortcut, trigger = Trigger.Manual, actions = listOf(Action.LockScreen))), workdays,
        shizuku = true, now = { LocalDateTime.of(2026, 10, 27, 12, 0) }, // a Tuesday
    )
}

internal val englishPhone = phone(apps.toMap(), listOf(home, work, gym), "Good Night", setOf(1, 2, 3, 4, 5))
internal val hebrewPhone =
    phone(apps.toMap() + inHebrew, listOf(home.copy(name = "בית"), work.copy(name = "עבודה"), gym.copy(name = "חדר כושר")), "לילה טוב", setOf(7, 1, 2, 3, 4))

private fun on(it: Boolean) = if (it) "on" else "off"
private fun no(yes: Boolean) = if (yes) "" else "!"
private fun days(it: Set<Int>) = if (it.isEmpty() || it.size == 7) "daily" else it.sorted().joinToString(",")
private fun clock(it: TimeWindow) = "%02d:%02d-%02d:%02d".format(it.fromMinute / 60, it.fromMinute % 60, it.toMinute / 60, it.toMinute % 60)
private fun and(key: String, values: List<String>) = if (values.isEmpty()) "" else " $key=${values.joinToString("+")}"

/** The details in a text as “<message>”. */
private fun marks(text: String): String {
    var s = text
    listOf(Detail.SENDER to Detail.MESSAGE, Detail.SENDER to Detail.SUBJECT, Detail.TITLE to Detail.TEXT).forEach { (who, what) -> s = s.replace("${who.mark}: ${what.mark}", "<message>") }
    s = s.replace("${Detail.TITLE.mark}, ${Detail.BEGINS.mark}", "<event>")
    listOf(Detail.SENDER, Detail.TITLE, Detail.CALLER).forEach { s = s.replace(it.mark, "<sender>") }
    listOf(Detail.MESSAGE, Detail.TEXT, Detail.SUBJECT, Detail.NOTICE).forEach { s = s.replace(it.mark, "<message>") }
    s = s.replace(Detail.NEXT_EVENT.mark, "<next>").replace(Detail.BEGINS.mark, "<begins>")
    listOf("It is " to ".", "השעה " to ".").forEach { (a, b) -> s = s.replace(a + Detail.TIME.mark + b, "<time>") }
    listOf("Today is " to ".", "היום " to ".").forEach { (a, b) -> s = s.replace(a + Detail.DATE.mark + b, "<date>") }
    listOf("The battery is at " to ".", "הסוללה ב-" to ".").forEach { (a, b) -> s = s.replace(a + Detail.BATTERY.mark + b, "<battery>") }
    return s
}

private fun short(it: Trigger?): String = when (it) {
    null, Trigger.Manual -> "TAP"
    is Trigger.TimeOfDay -> if (it.solar != null) "${it.solar} ${it.offsetMinutes} ${days(it.days)}" else "TIME %02d:%02d %s".format(it.hour, it.minute, days(it.days))
    is Trigger.Arrive -> "ARRIVE ${it.place.name}" + it.window?.let { " " + clock(it) }.orEmpty()
    is Trigger.Leave -> "LEAVE ${it.place.name}" + it.window?.let { " " + clock(it) }.orEmpty()
    is Trigger.BeforeCommute -> "COMMUTE ${it.minutesBefore}"
    is Trigger.Charger -> "CHARGER ${on(it.connected)}"
    is Trigger.BatteryLevel -> "BATTERY " + when (it.condition) { LevelCondition.EQUALS -> "="; LevelCondition.FALLS_BELOW -> "<"; else -> ">" } + it.percent
    is Trigger.LowPowerMode -> "SAVER ${on(it.on)}"
    is Trigger.AirplaneMode -> "AIRPLANE ${on(it.on)}"
    is Trigger.Focus -> "FOCUS ${on(it.on)}"
    is Trigger.Bluetooth -> "BLUETOOTH ${it.devices.joinToString("+") { d -> d.name }.ifEmpty { "any" }} ${on(it.connected)}"
    is Trigger.WiFi -> "WIFI ${it.networks.joinToString("+").ifEmpty { "any" }} ${on(it.joins)}"
    is Trigger.AndroidAuto -> "ANDROIDAUTO ${on(it.connects)}"
    is Trigger.Headphones -> "HEADPHONES ${on(it.connected)}"
    is Trigger.Email -> "EMAIL" + and("from", it.senders) + and("text", listOf(it.subjectContains).filter(String::isNotEmpty))
    is Trigger.Message -> "MESSAGE" + and("from", it.senders) + and("text", listOf(it.contains).filter(String::isNotEmpty)) +
        and("app", listOfNotNull(it.apps.singleOrNull()).map { app -> when (app) { Apps.WHATSAPP -> "WhatsApp"; Apps.TELEGRAM -> "Telegram"; else -> "SMS" } })
    is Trigger.Notification -> "NOTIFICATION" + and("app", it.apps.map { app -> app.name }) + and("text", listOf(it.contains).filter(String::isNotEmpty))
    is Trigger.Alarm -> "ALARM " + when (it.event) { AlarmEvent.GOES_OFF -> "rings"; AlarmEvent.SNOOZED -> "snoozed"; else -> "stopped" }
    is Trigger.Sleep -> "SLEEP " + if (it.phase == SleepPhase.BEDTIME) "bed" else "wake"
    is Trigger.Transaction -> "PAY" + and("shop", listOf(it.merchantContains).filter(String::isNotEmpty))
    is Trigger.SoundRecognition -> "SOUND ${it.sounds.filter { name -> name[0] < 'z' }.joinToString("+")}"
    is Trigger.App -> "APP ${if (it.closed && !it.opened) "close" else "open"} ${it.apps.joinToString("+") { app -> app.name }}"
    is Trigger.Workout -> "WORKOUT ${if (it.starts) "start" else "end"} ${it.types.firstOrNull() ?: "ANY"}"
    is Trigger.Nfc -> "NFC"
    is Trigger.Every -> "EVERY ${it.minutes} ${it.window?.let(::clock) ?: "allday"} ${days(it.days)}"
    is Trigger.Call -> "CALL ${it.event.name.lowercase()}" + and("from", it.callers)
    is Trigger.Calendar -> "EVENT ${if (it.event == CalendarEvent.BEFORE) "before ${it.minutes}" else it.event.name.lowercase()}" + and("text", listOf(it.which.contains).filter(String::isNotEmpty))
}

private fun short(it: Condition): String = when (it) {
    is Condition.BatteryAbove -> "battery>${it.percent}"
    is Condition.BatteryBelow -> "battery<${it.percent}"
    is Condition.Charging -> no(it.yes) + "charging"
    is Condition.WifiIs -> "wifi=${it.ssid}"
    is Condition.TimeBetween -> "time=${clock(it.window)}"
    is Condition.DndOn -> no(it.yes) + "dnd"
    is Condition.Weekday -> "days=${days(it.days)}"
    is Condition.BatterySaver -> no(it.on) + "saver"
    is Condition.Airplane -> no(it.on) + "airplane"
    is Condition.DarkMode -> no(it.on) + "dark"
    is Condition.InternetVia -> when (it.via) { Internet.WIFI -> "wifi"; Internet.MOBILE -> "mobiledata"; else -> "offline" }
    is Condition.BluetoothConnected -> no(it.connected) + "bt=${it.device?.name ?: "any"}"
    is Condition.Headphones -> no(it.connected) + "headphones"
    is Condition.Ringer -> it.mode.name.lowercase()
    is Condition.Volume -> "volume${if (it.above) ">" else "<"}${it.percent}"
    is Condition.MusicPlaying -> no(it.yes) + "music"
    is Condition.OnCall -> no(it.yes) + "call"
    is Condition.AtPlace -> no(it.there) + "at=${it.place?.name}"
    is Condition.Locked -> no(it.yes) + "locked"
    is Condition.AppInFront -> no(it.yes) + "app=${it.app.name}"
    is Condition.Chance -> "chance"
    is Condition.InCalendar -> no(it.yes) + "event=${it.day.name.lowercase()}" + and("text", listOf(it.which.contains).filter(String::isNotEmpty))
}

private fun short(it: List<Action>): String = it.joinToString(" ; ") { step -> short(step) }

private fun short(it: Action): String = when (it) {
    is Action.ShowNotification -> "NOTIFY ${marks(if (Detail.BEGINS.mark in it.body) "${it.title}, ${Detail.BEGINS.mark}" else it.title)}"
    is Action.Speak -> "SAY ${marks(it.text)}"
    is Action.OpenApp -> "OPEN ${it.app.name}"
    is Action.OpenUrl -> {
        val address = URLDecoder.decode(it.url, "UTF-8")
        fun part(after: String) = address.substringAfter(after, "").substringBefore("&")
        when {
            "google.com/search" in address -> "SEARCH ${part("?q=")}"
            "youtube.com/results" in address -> "SEARCH ${part("query=")}"
            "waze.com/ul" in address -> "NAVIGATE ${spot(part("ll=").ifEmpty { part("q=") })} waze"
            "maps/dir" in address -> "NAVIGATE ${spot(part("destination="))}"
            else -> "URL ${it.url.removePrefix("https://")}"
        }
    }
    is Action.SetVolume -> "VOLUME ${it.stream.name.lowercase()} ${it.percent}"
    is Action.SetRinger -> "RINGER ${it.mode.name.lowercase()}"
    is Action.SetDnd -> "DND ${on(it.on)}"
    is Action.SetRadio -> "${if (it.radio == Radio.MOBILE_DATA) "DATA" else it.radio.name} ${it.mode.name.lowercase()}"
    is Action.Flashlight -> "FLASHLIGHT ${it.mode.name.lowercase()}"
    is Action.Brightness -> "BRIGHTNESS ${it.percent}"
    is Action.Media -> "MEDIA ${it.command.name.lowercase()}"
    is Action.Wait -> "WAIT ${it.seconds}"
    is Action.Vibrate -> "VIBRATE"
    Action.LockScreen -> "LOCK"
    Action.TakeScreenshot -> "SCREENSHOT"
    is Action.CapturePhoto -> "PHOTO ${if (it.front && it.back) "both" else if (it.front) "front" else "back"}"
    is Action.RecordAudio -> "RECORD ${it.seconds}"
    is Action.SendSms -> "SMS to=${it.to.ifEmpty { "?" }} text=${marks(it.body)}"
    is Action.SendLocation -> "LOCATION to=${it.toName.ifEmpty { it.to }} via=" + when (it.via) { SendVia.WHATSAPP -> "WhatsApp"; SendVia.TELEGRAM -> "Telegram"; else -> "SMS" }
    is Action.Reply -> "REPLY ${it.text}"
    is Action.SetAlarm -> "ALARM %02d:%02d".format(it.hour, it.minute)
    is Action.StartTimer -> "TIMER ${it.seconds}"
    is Action.CopyToClipboard -> "COPY ${marks(it.text)}"
    is Action.ForceStop -> "STOPAPP ${it.app.name}"
    is Action.RunAutomation -> "RUN ${it.name}"
    is Action.RotateScreen -> "ROTATE ${it.way.name.lowercase()}"
    is Action.ScreenTimeout -> "TIMEOUT ${it.seconds}"
    is Action.Ring -> "RING ${marks(it.text)}"
    is Action.HideNotification -> "HIDE ${it.minutes}"
    is Action.If -> "IF ${short(it.condition)} { ${short(it.then)} }" + if (it.otherwise.isEmpty()) "" else " ELSE { ${short(it.otherwise)} }"
    else -> it.toString()
}

private fun spot(at: String) = listOf(home, work, gym).firstOrNull { "${it.lat},${it.lng}" == at }?.name ?: at

internal fun short(it: Understood): String {
    val people = it.notes.mapNotNull { note -> Regex("Choose the number of (.+)\\.").find(note)?.groupValues?.get(1) }
    val steps = people.fold(short(it.draft.actions)) { steps, name -> steps.replaceFirst("to=?", "to=$name") }
    val ends = if (it.draft.trigger is Trigger.TimeOfDay) it.draft.putBack?.minute?.let { at -> " %02d:%02d".format(at / 60, at % 60) } else null
    return short(it.draft.trigger) + (if (it.draft.once) " once" else "") + (if (it.draft.putBack != null) " back" + ends.orEmpty() else "") + " | " + steps + it.missed.joinToString("") { part -> " ; CANNOT $part" } + it.second?.let { words -> " ; SECOND $words" }.orEmpty()
}

/** Capital letters, punctuation, and which part it is that can't be done, don't count. */
internal fun plain(meaning: String): String {
    val (start, steps) = meaning.replace("בית", "Home").replace("עבודה", "Work").replace("חדר כושר", "Gym").split("|", limit = 2)
    fun bare(part: String) = part.lowercase().replace(Regex("[.,!?\"'“”…\u2066-\u2069]"), "").replace(Regex("\\s+"), " ").trim()
    val (not, done) = steps.split(";").map(::bare).filter { it.isNotEmpty() }.partition { it.startsWith("cannot") }
    return bare(start) + " | " + done.joinToString(" ; ") + if (not.isEmpty()) "" else " ; cannot"
}
