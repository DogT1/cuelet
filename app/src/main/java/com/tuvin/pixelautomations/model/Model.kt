package com.tuvin.pixelautomations.model

import com.tuvin.pixelautomations.setup.I18n
import java.util.Locale
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import com.tuvin.pixelautomations.setup.Clock
import com.tuvin.pixelautomations.setup.t
import com.tuvin.pixelautomations.setup.weekOrder

/** What starts an automation. One subtype per iOS trigger; more are added phase by phase. */
@Serializable
sealed interface Trigger {
    /** No trigger: a shortcut that runs when its card is tapped, or when another automation runs it. */
    @Serializable
    @SerialName("manual")
    data object Manual : Trigger

    /**
     * iOS "Time of Day". [days] are ISO day numbers (1 = Monday … 7 = Sunday); empty means every day.
     * With [solar] set it runs at sunrise or sunset (shifted by [offsetMinutes]) for the stored [lat]/[lng],
     * and [hour]/[minute] are ignored.
     */
    @Serializable
    @SerialName("time_of_day")
    data class TimeOfDay(
        val hour: Int,
        val minute: Int,
        val days: Set<Int> = emptySet(),
        val solar: SolarEvent? = null,
        val offsetMinutes: Int = 0,
        val lat: Double? = null,
        val lng: Double? = null,
    ) : Trigger

    /** iOS "Arrive": entering [place], optionally only within [window]. */
    @Serializable
    @SerialName("arrive")
    data class Arrive(val place: Place, val window: TimeWindow? = null) : Trigger

    /** iOS "Leave": exiting [place], optionally only within [window]. */
    @Serializable
    @SerialName("leave")
    data class Leave(val place: Place, val window: TimeWindow? = null) : Trigger

    /**
     * iOS "Before I Commute". iOS predicts the departure; here the user sets their usual departure time.
     * Runs [minutesBefore] before it on [days], only if the phone is at [origin] then.
     */
    @Serializable
    @SerialName("before_commute")
    data class BeforeCommute(
        val origin: Place,
        val destination: Place,
        val departHour: Int,
        val departMinute: Int,
        val minutesBefore: Int = 0,
        val days: Set<Int> = emptySet(),
    ) : Trigger

    /**
     * Again and again, [minutes] apart: within [window], counted from its start, or all day, counted from midnight. [days] as for
     * [TimeOfDay]. A window that goes past midnight belongs to the day it begins on.
     */
    @Serializable
    @SerialName("every")
    data class Every(val minutes: Int = 60, val window: TimeWindow? = TimeWindow(8 * 60, 20 * 60), val days: Set<Int> = emptySet()) : Trigger

    /** iOS "Charger": Is Connected / Is Disconnected. */
    @Serializable
    @SerialName("charger")
    data class Charger(val connected: Boolean = true) : Trigger

    /** iOS "Battery Level": Equals / Rises Above / Falls Below a percentage. */
    @Serializable
    @SerialName("battery_level")
    data class BatteryLevel(val condition: LevelCondition = LevelCondition.FALLS_BELOW, val percent: Int = 20) : Trigger

    /** iOS "Low Power Mode" → Android Battery Saver: Is Turned On / Off. */
    @Serializable
    @SerialName("low_power")
    data class LowPowerMode(val on: Boolean = true) : Trigger

    /** iOS "Airplane Mode": Is Turned On / Off. */
    @Serializable
    @SerialName("airplane_mode")
    data class AirplaneMode(val on: Boolean = true) : Trigger

    /** iOS "Bluetooth": chosen device(s) (empty = any) Is Connected / Is Disconnected. */
    @Serializable
    @SerialName("bluetooth")
    data class Bluetooth(val devices: List<BtDevice> = emptyList(), val connected: Boolean = true) : Trigger

    /** Any headphones, with a cable or over Bluetooth. Unlike [Bluetooth] it comes when they can be heard. */
    @Serializable
    @SerialName("headphones")
    data class Headphones(val connected: Boolean = true) : Trigger

    /** iOS "Wi-Fi": chosen network(s) (empty = any) Joins / Leaves. */
    @Serializable
    @SerialName("wifi")
    data class WiFi(val networks: List<String> = emptyList(), val joins: Boolean = true) : Trigger

    /** iOS "CarPlay" → Android Auto: Connects / Disconnects. */
    @Serializable
    @SerialName("android_auto")
    data class AndroidAuto(val connects: Boolean = true) : Trigger

    // Notification-based triggers (stage 4). App package names live in [Apps].

    /** iOS "Email": from sender(s) (empty = anyone), subject contains, in the chosen mail apps. */
    @Serializable
    @SerialName("email")
    data class Email(
        val senders: List<String> = emptyList(),
        val subjectContains: String = "",
        val apps: List<String> = listOf(Apps.GMAIL),
    ) : Trigger

    /** iOS "Message": from sender(s) (empty = anyone), message contains, in the chosen chat apps. */
    @Serializable
    @SerialName("message")
    data class Message(
        val senders: List<String> = emptyList(),
        val contains: String = "",
        val apps: List<String> = listOf(Apps.MESSAGES, Apps.WHATSAPP),
    ) : Trigger

    /** A phone call, also one in WhatsApp and the like. [callers] (empty = anyone) only count for those that ring or were missed. */
    @Serializable
    @SerialName("call")
    data class Call(val event: CallEvent = CallEvent.RINGS, val callers: List<String> = emptyList()) : Trigger

    /** iOS "Alarm": a Clock alarm Goes Off / Is Snoozed / Is Stopped. */
    @Serializable
    @SerialName("alarm")
    data class Alarm(val event: AlarmEvent = AlarmEvent.STOPPED) : Trigger

    /**
     * iOS "Sleep" → Pixel Bedtime mode: Bedtime Begins / Waking Up. On Android 15+ Bedtime is a Mode, and Android
     * doesn't tell apps which Mode turned on, so this fires when Do Not Disturb or a Mode turns on/off inside
     * the [hours] window (plus Digital Wellbeing's bedtime notification where a phone still posts one).
     */
    @Serializable
    @SerialName("sleep")
    data class Sleep(
        val phase: SleepPhase = SleepPhase.BEDTIME,
        val hours: TimeWindow = TimeWindow(21 * 60, 9 * 60),
    ) : Trigger

    /** iOS "Focus" → Do Not Disturb / any Mode turning on or off (Android doesn't say which Mode). */
    @Serializable
    @SerialName("focus")
    data class Focus(val on: Boolean = true) : Trigger

    /** iOS "Transaction" → a Google Wallet payment notification, optionally for a merchant. */
    @Serializable
    @SerialName("transaction")
    data class Transaction(val merchantContains: String = "") : Trigger

    /** iOS "Sound Recognition" → Android Sound Notifications alerts matching the chosen sound words. */
    @Serializable
    @SerialName("sound")
    data class SoundRecognition(val sounds: List<String> = emptyList()) : Trigger

    /** iOS "App": chosen app(s) Is Opened (opened or switched to) and/or Is Closed (closed or switched away from). */
    @Serializable
    @SerialName("app")
    data class App(
        val apps: List<AppRef> = emptyList(),
        val opened: Boolean = true,
        val closed: Boolean = false,
    ) : Trigger

    /** A notification of the chosen app(s), or of [any] app. With [any] it needs a word, or everything the phone shows would start it. */
    @Serializable
    @SerialName("notification")
    data class Notification(
        val apps: List<AppRef> = emptyList(),
        val any: Boolean = false,
        val contains: String = "",
    ) : Trigger

    /**
     * iOS "Apple Watch Workout" → Galaxy Watch (Wear OS): a workout Starts / Ends. [types] are Health Services
     * exercise type names (e.g. "RUNNING"); empty = any workout. Reported by the companion watch app.
     */
    @Serializable
    @SerialName("workout")
    data class Workout(val types: List<String> = emptyList(), val starts: Boolean = true) : Trigger

    /** iOS "NFC": a tag scanned and named in the editor, identified by its hardware ID. */
    @Serializable
    @SerialName("nfc")
    data class Nfc(val tagId: String, val name: String) : Trigger

    /**
     * An event in the phone's calendar begins, ends, or begins in [minutes]. iOS has nothing like it. Of events that overlap or follow one another
     * without a break, only the last one ends.
     */
    @Serializable
    @SerialName("calendar")
    data class Calendar(val event: CalendarEvent = CalendarEvent.BEGINS, val minutes: Int = 10, val which: EventFilter = EventFilter()) : Trigger
}

@Serializable
data class AppRef(val pkg: String, val name: String)

/** The workout types offered in the editor (Health Services ExerciseType names → English label). */
val workoutTypes = listOf(
    "RUNNING", "WALKING", "BIKING", "HIKING", "SWIMMING_POOL", "SWIMMING_OPEN_WATER", "STRENGTH_TRAINING",
    "YOGA", "ELLIPTICAL", "ROWING_MACHINE", "TREADMILL", "WORKOUT",
)

fun workoutName(type: String): String = when (type) {
    "RUNNING" -> "Running"
    "WALKING" -> "Walking"
    "BIKING" -> "Cycling"
    "HIKING" -> "Hiking"
    "SWIMMING_POOL" -> "Pool swim"
    "SWIMMING_OPEN_WATER" -> "Open-water swim"
    "STRENGTH_TRAINING" -> "Strength training"
    "YOGA" -> "Yoga"
    "ELLIPTICAL" -> "Elliptical"
    "ROWING_MACHINE" -> "Rowing machine"
    "TREADMILL" -> "Treadmill"
    "WORKOUT" -> "Other workout"
    else -> type.lowercase().replace('_', ' ').replaceFirstChar(Char::uppercase)
}

@Serializable
enum class AlarmEvent { GOES_OFF, SNOOZED, STOPPED }

/** [named]: its notification says who calls. A call that begins may also be one's own, and Android only tells that there is one. */
@Serializable
enum class CallEvent(val named: Boolean) { RINGS(true), MISSED(true), BEGINS(false), ENDS(false) }

/** iOS also has "Wind Down Begins"; Android exposes no wind-down signal, so it is not offered. */
@Serializable
enum class SleepPhase { BEDTIME, WAKING_UP }

@Serializable
enum class CalendarEvent { BEGINS, ENDS, BEFORE }

@Serializable
enum class CalendarDay { NOW, TODAY, TOMORROW }

/**
 * Which events in the phone's calendars count. [contains]: a word in the title or the place. [calendars]: none are all those to which events can
 * be added. [allDay]: also what lasts a whole day, and what is marked as free. In a calendar that is only followed, such as holidays, that always counts.
 */
@Serializable
data class EventFilter(val contains: String = "", val calendars: List<CalendarRef> = emptyList(), val allDay: Boolean = false)

/** A calendar on this phone. Another phone has the same one under another number, and knows it by its [name]. */
@Serializable
data class CalendarRef(val id: Long, val name: String)

object Apps {
    const val GMAIL = "com.google.android.gm"
    const val OUTLOOK = "com.microsoft.office.outlook"
    const val SAMSUNG_EMAIL = "com.samsung.android.email.provider"
    const val MESSAGES = "com.google.android.apps.messaging"
    const val SAMSUNG_MESSAGES = "com.samsung.android.messaging"
    const val WHATSAPP = "com.whatsapp"
    const val TELEGRAM = "org.telegram.messenger"
    const val CLOCK = "com.google.android.deskclock"
    const val SAMSUNG_CLOCK = "com.sec.android.app.clockpackage"
    const val WELLBEING = "com.google.android.apps.wellbeing"
    const val SAMSUNG_WELLBEING = "com.samsung.android.forest"
    /** Shows calls that ring or go on, on a Galaxy. */
    const val SAMSUNG_CALLS = "com.samsung.android.incallui"

    /** Samsung's phone app, Android's own and Android itself put a missed caller below the words “Missed call”. Google's has it the other way round. */
    val callerBelow = setOf("com.samsung.android.dialer", "com.android.dialer", "com.android.server.telecom")
    const val WALLET = "com.google.android.apps.walletnfcrel"
    const val SOUND_NOTIFICATIONS = "com.google.audio.hearing.visualization.accessibility.scribe"

    /** Clock apps whose alarm notifications the Alarm trigger reads (Google Clock + Samsung Clock). */
    val clockApps = setOf(CLOCK, SAMSUNG_CLOCK)

    /** Digital Wellbeing / bedtime providers the Sleep trigger reads (Google + Samsung). */
    val wellbeingApps = setOf(WELLBEING, SAMSUNG_WELLBEING)

    val names = mapOf(
        GMAIL to "Gmail", OUTLOOK to "Outlook", SAMSUNG_EMAIL to "Samsung Email",
        MESSAGES to "Messages", SAMSUNG_MESSAGES to "Samsung Messages",
        WHATSAPP to "WhatsApp", TELEGRAM to "Telegram",
    )
}

@Serializable
enum class LevelCondition { EQUALS, RISES_ABOVE, FALLS_BELOW }

@Serializable
data class BtDevice(val address: String, val name: String)

@Serializable
enum class SolarEvent { SUNRISE, SUNSET }

/** A named circle on the map. [radius] in metres (Android geofences work best from about 100 m). */
@Serializable
data class Place(val name: String, val lat: Double, val lng: Double, val radius: Int = 150) {
    /** False for [NONE], which stands in an automation being made until a place is chosen. */
    val isSet get() = lat != 0.0 || lng != 0.0

    /** Its name, or where it is if it has none. */
    val label: String get() = name.ifBlank { "%.4f, %.4f".format(Locale.ROOT, lat, lng) }

    companion object {
        val NONE = Place("", 0.0, 0.0)
    }
}

/** A daily window in minutes since midnight; may wrap past midnight (e.g. 22:00–06:00). */
@Serializable
data class TimeWindow(val fromMinute: Int, val toMinute: Int) {
    fun contains(minuteOfDay: Int): Boolean =
        if (fromMinute <= toMinute) minuteOfDay in fromMinute..toMinute
        else minuteOfDay >= fromMinute || minuteOfDay <= toMinute

    fun label() = t("%s–%s", Clock.text(fromMinute), Clock.text(toMinute))

    companion object {
        /** At any time. Nobody can pick a day this long, so a sentence can leave it out. */
        val ALWAYS = TimeWindow(0, 24 * 60)
    }
}

/** iOS sunrise/sunset offsets: at the event, 15/30/45 minutes or 1 hour before or after. */
val solarOffsets = listOf(-60, -45, -30, -15, 0, 15, 30, 45, 60)

fun offsetLabel(minutes: Int): String {
    val n = kotlin.math.abs(minutes)
    return when {
        minutes == 0 -> t("At")
        minutes % 60 == 0 -> t(if (minutes < 0) "%d h before" else "%d h after", n / 60)
        else -> t(if (minutes < 0) "%d min before" else "%d min after", n)
    }
}

/** What an automation does. */
@Serializable
sealed interface Action {
    @Serializable
    @SerialName("show_notification")
    data class ShowNotification(val title: String, val body: String = "") : Action

    @Serializable
    @SerialName("open_app")
    data class OpenApp(val app: AppRef) : Action

    @Serializable
    @SerialName("open_url")
    data class OpenUrl(val url: String) : Action

    /** iOS "Get Contents of URL". [headers] as "Name: value" lines. */
    @Serializable
    @SerialName("webhook")
    data class Webhook(
        val url: String,
        val method: String = "POST",
        val headers: String = "",
        val body: String = "",
    ) : Action

    /** Call a Home Assistant service, e.g. "light.turn_on" on "light.living_room"; URL and token from Connections. */
    @Serializable
    @SerialName("home_assistant")
    data class HomeAssistant(val service: String, val entityId: String = "", val extraJson: String = "") : Action

    @Serializable
    @SerialName("set_volume")
    data class SetVolume(val stream: VolumeStream = VolumeStream.MEDIA, val percent: Int = 50) : Action

    @Serializable
    @SerialName("set_ringer")
    data class SetRinger(val mode: RingerMode = RingerMode.VIBRATE) : Action

    /** iOS "Set Focus" → Do Not Disturb on/off. */
    @Serializable
    @SerialName("set_dnd")
    data class SetDnd(val on: Boolean = true) : Action

    @Serializable
    @SerialName("flashlight")
    data class Flashlight(val mode: Toggle = Toggle.TOGGLE) : Action

    @Serializable
    @SerialName("brightness")
    data class Brightness(val percent: Int = 50) : Action

    /** Whether the picture turns with the phone, or how it stays. */
    @Serializable
    @SerialName("rotate_screen")
    data class RotateScreen(val way: Turn = Turn.WITH_PHONE) : Action

    /** After how long without a touch the screen turns off. 0: it stays on. */
    @Serializable
    @SerialName("screen_timeout")
    data class ScreenTimeout(val seconds: Int = 120) : Action

    @Serializable
    @SerialName("speak")
    data class Speak(val text: String) : Action

    @Serializable
    @SerialName("clipboard")
    data class CopyToClipboard(val text: String) : Action

    @Serializable
    @SerialName("wait")
    data class Wait(val seconds: Int = 5) : Action

    @Serializable
    @SerialName("media")
    data class Media(val command: MediaCommand = MediaCommand.PLAY_PAUSE) : Action

    @Serializable
    @SerialName("vibrate")
    data class Vibrate(val millis: Int = 500) : Action

    /** iOS "Run Shortcut": run another automation's actions. */
    @Serializable
    @SerialName("run_automation")
    data class RunAutomation(val automationId: Long, val name: String) : Action

    /** Needs Shizuku: switch Wi-Fi, Bluetooth, mobile data, Airplane Mode or Battery Saver. Whether Dark Mode needs it too is up to the phone's maker. */
    @Serializable
    @SerialName("set_radio")
    data class SetRadio(val radio: Radio, val mode: Toggle = Toggle.ON) : Action

    /** Needs Shizuku: force-stop an app. */
    @Serializable
    @SerialName("force_stop")
    data class ForceStop(val app: AppRef) : Action

    /**
     * Send the phone's current location (a Maps link) to a contact over [via].
     * SMS sends silently and automatically. For WhatsApp/Telegram, [mode] is PREFILLED (opens the chat with the
     * link ready, you tap send) or AUTO (the accessibility service taps send for you — fragile; see the editor warning).
     */
    @Serializable
    @SerialName("send_location")
    data class SendLocation(
        val via: SendVia = SendVia.SMS,
        val mode: SendMode = SendMode.PREFILLED,
        val to: String = "",
        val toName: String = "",
        val note: String = "",
    ) : Action

    /** Capture a still from the chosen cameras in the background and save it to the gallery. */
    @Serializable
    @SerialName("capture_photo")
    data class CapturePhoto(val front: Boolean = true, val back: Boolean = true) : Action

    /** Record [seconds] of audio and save it on the phone. */
    @Serializable
    @SerialName("record_audio")
    data class RecordAudio(val seconds: Int = 10) : Action

    /**
     * Send a text message to the phone number [to].
     * With [includeLocation] a Google Maps link to the current location is appended.
     */
    @Serializable
    @SerialName("send_sms")
    data class SendSms(val to: String = "", val body: String = "", val includeLocation: Boolean = true) : Action

    /** Answer the message that started the run, in its own chat. In a group only with [groups]. */
    @Serializable
    @SerialName("reply")
    data class Reply(val text: String = "", val groups: Boolean = false) : Action

    /** The alarm sound at full volume until someone taps Stop, also on a phone that is on silent. */
    @Serializable
    @SerialName("ring")
    data class Ring(val text: String = "") : Action

    /** Take away the notification that started the run, for good or for some [minutes]. */
    @Serializable
    @SerialName("hide_notification")
    data class HideNotification(val minutes: Int = 0) : Action

    /** iOS "Lock Screen": lock the phone now (uses the accessibility service). */
    @Serializable
    @SerialName("lock_screen")
    data object LockScreen : Action

    /** iOS "Take Screenshot" (uses the accessibility service). */
    @Serializable
    @SerialName("take_screenshot")
    data object TakeScreenshot : Action

    /** iOS "Create Alarm": add a Clock alarm at [hour]:[minute]. */
    @Serializable
    @SerialName("set_alarm")
    data class SetAlarm(val hour: Int = 7, val minute: Int = 0, val label: String = "") : Action

    /** iOS "Start Timer". */
    @Serializable
    @SerialName("start_timer")
    data class StartTimer(val seconds: Int = 300, val label: String = "") : Action

    /** iOS "If": run [then] when [condition] holds, otherwise [otherwise]. */
    @Serializable
    @SerialName("if")
    data class If(
        val condition: Condition = Condition.Charging(),
        val then: List<Action> = emptyList(),
        val otherwise: List<Action> = emptyList(),
    ) : Action

    /**
     * iOS "Choose from Menu": a notification with up to 3 buttons (Android's limit); the tapped option's actions run,
     * then the rest of the automation. Only allowed at the top level of an automation.
     */
    @Serializable
    @SerialName("menu")
    data class ChooseFromMenu(val prompt: String = "", val options: List<MenuOption> = emptyList()) : Action
}

@Serializable
data class MenuOption(val label: String, val actions: List<Action> = emptyList())

/** How the phone reaches the internet. */
@Serializable
enum class Internet { WIFI, MOBILE, NONE }

/** What an If action can check. */
@Serializable
sealed interface Condition {
    @Serializable @SerialName("battery_above") data class BatteryAbove(val percent: Int = 50) : Condition
    @Serializable @SerialName("battery_below") data class BatteryBelow(val percent: Int = 20) : Condition
    @Serializable @SerialName("charging") data class Charging(val yes: Boolean = true) : Condition
    @Serializable @SerialName("wifi_is") data class WifiIs(val ssid: String = "") : Condition
    @Serializable @SerialName("time_between") data class TimeBetween(val window: TimeWindow = TimeWindow(8 * 60, 20 * 60)) : Condition
    @Serializable @SerialName("dnd_on") data class DndOn(val yes: Boolean = true) : Condition
    @Serializable @SerialName("weekday") data class Weekday(val days: Set<Int> = setOf(7, 1, 2, 3, 4)) : Condition
    /** With [yes] false: there is no such event. */
    @Serializable @SerialName("calendar") data class InCalendar(val day: CalendarDay = CalendarDay.NOW, val yes: Boolean = true, val which: EventFilter = EventFilter()) : Condition

    // Power & device
    @Serializable @SerialName("battery_saver") data class BatterySaver(val on: Boolean = true) : Condition
    @Serializable @SerialName("airplane") data class Airplane(val on: Boolean = true) : Condition
    @Serializable @SerialName("dark_mode") data class DarkMode(val on: Boolean = true) : Condition

    // Connections
    @Serializable @SerialName("internet") data class InternetVia(val via: Internet = Internet.WIFI) : Condition
    /** [device] null means any device. Sees audio devices and anything connected over Bluetooth LE. */
    @Serializable @SerialName("bluetooth_connected") data class BluetoothConnected(val device: BtDevice? = null, val connected: Boolean = true) : Condition
    @Serializable @SerialName("headphones") data class Headphones(val connected: Boolean = true) : Condition

    // Sound & calls
    @Serializable @SerialName("ringer") data class Ringer(val mode: RingerMode = RingerMode.NORMAL) : Condition
    @Serializable @SerialName("volume") data class Volume(val above: Boolean = true, val percent: Int = 50) : Condition
    @Serializable @SerialName("music_playing") data class MusicPlaying(val yes: Boolean = true) : Condition
    @Serializable @SerialName("on_call") data class OnCall(val yes: Boolean = true) : Condition

    // Place & screen
    @Serializable @SerialName("at_place") data class AtPlace(val place: Place? = null, val there: Boolean = true) : Condition
    @Serializable @SerialName("locked") data class Locked(val yes: Boolean = true) : Condition
    /** Known only while the App-trigger accessibility service runs. */
    @Serializable @SerialName("app_in_front") data class AppInFront(val app: AppRef = AppRef("", ""), val yes: Boolean = true) : Condition

    // Chance
    @Serializable @SerialName("chance") data class Chance(val percent: Int = 50) : Condition
}

/**
 * What the condition says, such as “battery is above 50%”, cut into words and values. Its first words that are no value
 * themselves say what is asked: a tap on them offers other conditions.
 */
fun Condition.sentence(): Sentence {
    val pieces = pieces()
    val at = pieces.indexOfFirst { it.slot == null && it.text.any(Char::isLetter) }
    if (at < 0) return pieces
    val (before, asked, after) = asking.matchEntire(pieces[at].text)!!.destructured
    val cut = listOf(Piece(before), Piece(asked, Slot.CONDITION), Piece(after)).filter { it.text.isNotEmpty() }
    return pieces.take(at) + cut + pieces.drop(at + 1)
}

/** Words without what only leads to the value next to them: a space, a quote, or a Hebrew prefix such as “ל-”. */
private val asking = Regex("([\\s“”„«»\"״]*)(.*?)((?:\\s+\\S*-)?[\\s“”„«»\"״]*)", RegexOption.DOT_MATCHES_ALL)

private fun Condition.pieces(): Sentence = when (this) {
    is Condition.BatteryAbove -> say("battery is above %d%%", Piece("$percent", Slot.LEVEL))
    is Condition.BatteryBelow -> say("battery is below %d%%", Piece("$percent", Slot.LEVEL))
    is Condition.Charging -> vary(Slot.EVENT, if (yes) 0 else 1, listOf("phone is charging", "phone isn't charging"))
    is Condition.WifiIs -> say("connected to Wi-Fi “%s”", value(Slot.NETWORK, ssid))
    is Condition.TimeBetween -> say("time is %s", Piece(window.label(), Slot.HOURS))
    is Condition.DndOn -> vary(Slot.EVENT, if (yes) 0 else 1, listOf("Do Not Disturb is on", "Do Not Disturb is off"))
    is Condition.Weekday -> say("today is %s", if (days.isEmpty()) Piece(t("Day of week"), Slot.DAYS, blank = true) else Piece(dayLabel(days), Slot.DAYS))
    is Condition.InCalendar -> vary(
        Slot.EVENT, day.ordinal * 2 + if (yes) 0 else 1,
        listOf(
            "the calendar has an event now", "the calendar has no event now", "the calendar has an event today", "the calendar has no event today",
            "the calendar has an event tomorrow", "the calendar has no event tomorrow",
        ),
    ) + holding(" with “%s”", which.contains) + which.only()
    is Condition.BatterySaver -> vary(Slot.EVENT, if (on) 0 else 1, listOf("battery saver is on", "battery saver is off"))
    is Condition.Airplane -> vary(Slot.EVENT, if (on) 0 else 1, listOf("airplane mode is on", "airplane mode is off"))
    is Condition.DarkMode -> vary(Slot.EVENT, if (on) 0 else 1, listOf("dark mode is on", "dark mode is off"))
    is Condition.InternetVia ->
        vary(Slot.EVENT, via.ordinal, listOf("internet is over Wi-Fi", "internet is over mobile data", "there's no internet"))
    is Condition.BluetoothConnected -> when (device) {
        null -> listOf(Piece(t(if (connected) "a Bluetooth device is connected" else "no Bluetooth device is connected"), Slot.DEVICE))
        else -> vary(
            Slot.EVENT, if (connected) 0 else 1, listOf("%s is connected over Bluetooth", "%s isn't connected over Bluetooth"),
            Piece(device.name, Slot.DEVICE),
        )
    }
    is Condition.Headphones -> vary(Slot.EVENT, if (connected) 0 else 1, listOf("headphones are connected", "headphones aren't connected"))
    is Condition.Ringer -> vary(Slot.EVENT, mode.ordinal, listOf("ringer is normal", "ringer is on vibrate", "ringer is silent"))
    is Condition.Volume ->
        vary(Slot.EVENT, if (above) 0 else 1, listOf("volume is above %d%%", "volume is below %d%%"), Piece("$percent", Slot.LEVEL))
    is Condition.MusicPlaying -> vary(Slot.EVENT, if (yes) 0 else 1, listOf("music is playing", "music isn't playing"))
    is Condition.OnCall -> vary(Slot.EVENT, if (yes) 0 else 1, listOf("I'm on a call", "I'm not on a call"))
    is Condition.AtPlace -> vary(Slot.EVENT, if (there) 0 else 1, listOf("I'm at %s", "I'm not at %s"), (place ?: Place.NONE).piece())
    is Condition.Locked -> vary(Slot.EVENT, if (yes) 0 else 1, listOf("the phone is locked", "the phone is unlocked"))
    is Condition.AppInFront ->
        vary(Slot.EVENT, if (yes) 0 else 1, listOf("%s is in front", "%s isn't in front"), value(Slot.APPS, app.name))
    is Condition.Chance -> say("%d%% of the time", Piece("$percent", Slot.LEVEL))
}

fun Condition.label(): String = sentence().text()

private fun Place.piece(slot: Slot = Slot.PLACE): Piece = when {
    !isSet -> Piece(t("a place"), slot, blank = true)
    else -> Piece(label, slot)
}

/** Every action in [actions], including those nested inside If and Choose from Menu. */
fun flatten(actions: List<Action>): List<Action> = actions.flatMap { a ->
    listOf(a) + when (a) {
        is Action.If -> flatten(a.then) + flatten(a.otherwise)
        is Action.ChooseFromMenu -> a.options.flatMap { flatten(it.actions) }
        else -> emptyList()
    }
}

/** The same, with the steps of the automations they run in place of “Run Shortcut”. [all]: the saved ones. */
fun everyStep(actions: List<Action>, all: List<Automation>, seen: MutableSet<Long> = mutableSetOf()): List<Action> = flatten(actions).flatMap { a ->
    if (a !is Action.RunAutomation) listOf(a)
    else if (seen.add(a.automationId)) everyStep(all.find { it.id == a.automationId }?.actions.orEmpty(), all, seen) else emptyList()
}

/** The calendars that were chosen for its trigger and for its Ifs. */
fun Automation.calendars(all: List<Automation>): List<CalendarRef> =
    (everyStep(actions, all).map { ((it as? Action.If)?.condition as? Condition.InCalendar)?.which } + (trigger as? Trigger.Calendar)?.which).flatMap { it?.calendars.orEmpty() }

/** Whether running it sends someone a message without another tap. */
fun Automation.sends(all: List<Automation>): Boolean = everyStep(actions, all).any {
    it is Action.SendSms || it is Action.SendLocation && (it.via == SendVia.SMS || it.mode == SendMode.AUTO)
}

@Serializable
enum class VolumeStream { MEDIA, RING, NOTIFICATION, ALARM }

@Serializable
enum class RingerMode { NORMAL, VIBRATE, SILENT }

@Serializable
enum class Toggle { ON, OFF, TOGGLE }

@Serializable
enum class MediaCommand { PLAY_PAUSE, PLAY, PAUSE, NEXT, PREVIOUS }

@Serializable
enum class Radio { WIFI, BLUETOOTH, MOBILE_DATA, AIRPLANE, DARK_MODE, BATTERY_SAVER }

@Serializable
enum class Turn { WITH_PHONE, UPRIGHT, SIDEWAYS }

@Serializable
enum class RunMode { AFTER_CONFIRMATION, IMMEDIATELY }

/** Where "Send Location" sends. SMS is silent/automatic; WhatsApp and Telegram open the app. */
@Serializable
enum class SendVia { SMS, WHATSAPP, TELEGRAM }

/** For WhatsApp/Telegram: open with the message ready (you tap send) or let the accessibility service tap send. */
@Serializable
enum class SendMode { PREFILLED, AUTO }

@Serializable
data class Automation(
    val id: Long = 0,
    val name: String = "",
    val enabled: Boolean = true,
    val trigger: Trigger,
    val actions: List<Action> = emptyList(),
    val runMode: RunMode = RunMode.AFTER_CONFIRMATION,
    /** iOS "Notify When Run"; only used with [RunMode.IMMEDIATELY]. */
    val notifyWhenRun: Boolean = true,
    /** The colour and the symbol picked for its card, by name. Null: those of its trigger. */
    val color: String? = null,
    val symbol: String? = null,
    /** After its trigger has made it run, it turns itself off. */
    val once: Boolean = false,
    /** Null: what its steps changed stays that way. */
    val putBack: PutBack? = null,
) {
    val title: String get() = name.ifBlank { titleFor(trigger, actions, once) }

    /** What ends its reason, if what its steps changed goes back then. */
    val end: Trigger? get() = putBack?.let { trigger.end(it.minute) }

    /** Whether the phone has to watch for something on its behalf. */
    val waits: Boolean get() = enabled && trigger != Trigger.Manual
}

/** What the steps changed goes back to how it was when the reason is over. [until]: for a time of day, the minute when that is; null is 07:00. */
@Serializable
data class PutBack(val until: Int? = null) {
    val minute: Int get() = (until ?: (7 * 60)).coerceIn(0, 24 * 60 - 1)
}

/**
 * What ends this reason: mostly the same thing the other way round. Null if it is over as soon as it is there, like a message.
 * [until]: the minute when a time of day is over.
 */
fun Trigger.end(until: Int = PutBack().minute): Trigger? = when (this) {
    is Trigger.TimeOfDay -> Trigger.TimeOfDay(until / 60, until % 60)
    is Trigger.Arrive -> Trigger.Leave(place)
    is Trigger.Leave -> Trigger.Arrive(place)
    is Trigger.Charger -> copy(connected = !connected)
    is Trigger.BatteryLevel -> when (condition) {
        LevelCondition.EQUALS -> null
        LevelCondition.RISES_ABOVE -> copy(condition = LevelCondition.FALLS_BELOW)
        LevelCondition.FALLS_BELOW -> copy(condition = LevelCondition.RISES_ABOVE)
    }
    is Trigger.LowPowerMode -> copy(on = !on)
    is Trigger.AirplaneMode -> copy(on = !on)
    is Trigger.Bluetooth -> copy(connected = !connected)
    is Trigger.WiFi -> copy(joins = !joins)
    is Trigger.AndroidAuto -> copy(connects = !connects)
    is Trigger.Headphones -> copy(connected = !connected)
    is Trigger.Call -> if (event == CallEvent.BEGINS) Trigger.Call(CallEvent.ENDS) else null
    is Trigger.Alarm -> if (event == AlarmEvent.GOES_OFF) copy(event = AlarmEvent.STOPPED) else null
    is Trigger.Sleep -> if (phase == SleepPhase.BEDTIME) Trigger.Sleep(SleepPhase.WAKING_UP, TimeWindow.ALWAYS) else null // whoever sleeps in wakes up later
    is Trigger.Focus -> copy(on = !on)
    is Trigger.App -> if (opened && !closed) copy(opened = false, closed = true) else null
    is Trigger.Workout -> copy(starts = !starts)
    is Trigger.Calendar -> if (event == CalendarEvent.ENDS) null else copy(event = CalendarEvent.ENDS)
    else -> null
}

/** What an automation without a name is called: by when it runs, or by what it does. */
fun titleFor(trigger: Trigger?, actions: List<Action>, once: Boolean = false): String =
    trigger?.takeIf { it != Trigger.Manual }?.label(once) ?: actions.firstOrNull()?.label() ?: t("New Shortcut")

object AutomationJson {
    internal val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        classDiscriminator = "type"
        prettyPrint = false
    }
    private val listSerializer = ListSerializer(Automation.serializer())

    /**
     * Half an emoji, which a keyboard can leave behind in a name, becomes a "?" here. In the database it would swallow the
     * quotation mark after it, and then the app could no longer read its list.
     */
    fun encode(a: Automation): String = json.encodeToString(Automation.serializer(), a).encodeToByteArray().decodeToString()

    /** An older version may have stored one like that. The quotation mark is then in the second half of a whole emoji. */
    fun decode(s: String): Automation = runCatching { read(s) }.getOrElse { read(s.replace('\uDC22', '"')) }
    private fun read(s: String) = json.decodeFromString(Automation.serializer(), s)
    fun encodeAll(list: List<Automation>): String = json.encodeToString(listSerializer, list)
    fun decodeAll(s: String): List<Automation> = json.decodeFromString(listSerializer, s)
}

private val dayNames = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

/** [once]: it only runs the next time. */
fun daysLabel(days: Set<Int>, once: Boolean = false): String = when {
    days.isEmpty() || days.size == 7 -> t(if (once) "once" else "daily")
    days == setOf(1, 2, 3, 4, 5) -> t("weekdays")
    days == setOf(6, 7) -> t("weekends")
    // Israeli work week, Sunday to Thursday.
    days == setOf(7, 1, 2, 3, 4) -> t("Sun–Thu")
    else -> weekOrder().filter { it in days }.joinToString(", ") { t(dayNames[it - 1]) }
}

/** The same for “today is …”. */
private fun dayLabel(days: Set<Int>): String = when {
    days.size == 7 -> t("any day")
    days == setOf(1, 2, 3, 4, 5) -> t("a weekday")
    days == setOf(6, 7) -> t("a weekend day")
    else -> daysLabel(days)
}

/** 90 seconds as “1 min 30 s”. */
fun duration(seconds: Int): String = when {
    seconds < 60 -> t("%d s", seconds)
    seconds % 60 == 0 -> t("%d min", seconds / 60)
    else -> t("%d min %d s", seconds / 60, seconds % 60)
}

/** 120 minutes as “2 hours”, for which Hebrew has a word of its own. */
fun hours(minutes: Int): String = when {
    minutes % 60 != 0 -> t("%d min", minutes)
    minutes == 60 -> t("1 hour")
    minutes == 120 -> t("2 hours")
    minutes == 24 * 60 -> t("1 day")
    else -> t("%d hours", minutes / 60)
}

/**
 * What starts the automation, e.g. “At 07:30, daily”, cut into words and values. Whole sentences, so Hebrew reads naturally. [once]: it only
 * runs once, and “daily” would be wrong.
 */
fun Trigger.sentence(once: Boolean = false): Sentence = when (this) {
    is Trigger.Manual -> say("When I tap it")
    is Trigger.TimeOfDay -> {
        val every = Piece(daysLabel(days, once), Slot.DAYS)
        val rise = solar == SolarEvent.SUNRISE
        when {
            solar == null -> say("At %02d:%02d, %s", Piece(Clock.text(hour, minute), Slot.TIME), every)
            offsetMinutes == 0 -> listOf(Piece(t(if (rise) "At sunrise" else "At sunset"), Slot.EVENT), Piece(", "), every)
            else -> vary(Slot.EVENT, if (rise) 0 else 1, listOf("%s sunrise", "%s sunset"), Piece(offsetLabel(offsetMinutes), Slot.BEFORE)) +
                Piece(", ") + every
        }
    }
    is Trigger.Every -> say("Every %s", Piece(if (minutes == 60) t("hour") else hours(minutes), Slot.LENGTH)) + within(window) + Piece(", ") + Piece(daysLabel(days, once), Slot.DAYS)
    is Trigger.Arrive -> say("When I arrive at %s", place.piece()) + within(window)
    is Trigger.Leave -> say("When I leave %s", place.piece()) + within(window)
    is Trigger.BeforeCommute -> {
        val time = Piece(Clock.text(departHour, departMinute), Slot.TIME)
        val to = destination.piece(Slot.DESTINATION)
        if (minutesBefore == 0) say("At my %02d:%02d commute to %s", time, to)
        else say("%d min before my %02d:%02d commute to %s", Piece("$minutesBefore", Slot.BEFORE), time, to)
    }
    is Trigger.Charger -> vary(Slot.EVENT, if (connected) 0 else 1, listOf("When charger is connected", "When charger is disconnected"))
    is Trigger.BatteryLevel -> vary(
        Slot.EVENT, condition.ordinal,
        listOf("When battery equals %d%%", "When battery rises above %d%%", "When battery falls below %d%%"), Piece("$percent", Slot.LEVEL),
    )
    is Trigger.LowPowerMode -> vary(Slot.EVENT, if (on) 0 else 1, listOf("When Battery Saver is turned on", "When Battery Saver is turned off"))
    is Trigger.AirplaneMode -> vary(Slot.EVENT, if (on) 0 else 1, listOf("When Airplane Mode is turned on", "When Airplane Mode is turned off"))
    is Trigger.Bluetooth -> {
        val who = if (devices.isEmpty()) t("any Bluetooth device") else devices.joinToString { it.name }
        vary(Slot.EVENT, if (connected) 0 else 1, listOf("When %s connects", "When %s disconnects"), Piece(who, Slot.DEVICE))
    }
    is Trigger.Headphones -> vary(Slot.EVENT, if (connected) 0 else 1, listOf("When headphones connect", "When headphones disconnect"))
    is Trigger.WiFi -> {
        val which = if (networks.isEmpty()) t("any Wi-Fi") else networks.joinToString()
        vary(Slot.EVENT, if (joins) 0 else 1, listOf("When phone joins %s", "When phone leaves %s"), Piece(which, Slot.NETWORK))
    }
    is Trigger.AndroidAuto -> vary(Slot.EVENT, if (connects) 0 else 1, listOf("When Android Auto connects", "When Android Auto disconnects"))
    is Trigger.Email -> say("When I get an email") + from(senders) + holding(" subject has “%s”", subjectContains)
    is Trigger.Message -> say("When I get a message") + from(senders) + holding(" containing “%s”", contains)
    is Trigger.Call ->
        vary(Slot.EVENT, event.ordinal, listOf("When a call comes in", "When I miss a call", "When a call begins", "When a call ends")) + from(callers.takeIf { event.named }.orEmpty())
    is Trigger.Alarm ->
        vary(Slot.EVENT, event.ordinal, listOf("When an alarm goes off", "When an alarm is snoozed", "When an alarm is stopped"))
    is Trigger.Sleep -> vary(Slot.EVENT, phase.ordinal, listOf("When Bedtime begins", "When waking up")) + within(hours)
    is Trigger.Focus -> vary(Slot.EVENT, if (on) 0 else 1, listOf("When Do Not Disturb turns on", "When Do Not Disturb turns off"))
    is Trigger.Transaction -> say("When I pay with Wallet") + holding(" at “%s”", merchantContains)
    is Trigger.SoundRecognition ->
        say("When a sound is recognised") + if (sounds.isEmpty()) emptyList() else listOf(Piece(": "), Piece(sounds.joinToString(), Slot.WORDS))
    is Trigger.App -> {
        val which = if (apps.isEmpty()) Piece(t("an app"), Slot.APPS, blank = true) else Piece(apps.joinToString { it.name }, Slot.APPS)
        val event = if (opened && closed) 2 else if (closed) 1 else 0
        vary(Slot.EVENT, event, listOf("When %s is opened", "When %s is closed", "When %s is opened or closed"), which)
    }
    is Trigger.Notification -> {
        val which = when {
            any -> Piece(t("any app"), Slot.APPS)
            apps.isEmpty() -> Piece(t("an app"), Slot.APPS, blank = true)
            else -> Piece(apps.joinToString { it.name }, Slot.APPS)
        }
        say("When I get a notification") + say(" from %s", which) + holding(" containing “%s”", contains)
    }
    is Trigger.Nfc -> say("When I tap %s", Piece(name.ifBlank { t("NFC tag") }, Slot.TAG, blank = tagId.isBlank()))
    is Trigger.Workout -> {
        val which = if (types.isEmpty()) t("a workout") else types.joinToString { t(workoutName(it)) }
        vary(Slot.EVENT, if (starts) 0 else 1, listOf("When %s starts on the watch", "When %s ends on the watch"), Piece(which, Slot.WORKOUT))
    }
    is Trigger.Calendar -> {
        val ahead = Piece(hours(minutes), Slot.BEFORE)
        val word = Piece(which.contains, Slot.WORDS)
        when {
            which.contains.isBlank() ->
                if (event == CalendarEvent.BEFORE) say("%s before a calendar event", ahead)
                else vary(Slot.EVENT, event.ordinal, listOf("When a calendar event begins", "When a calendar event ends"))
            event == CalendarEvent.BEFORE -> say("%s before a calendar event with “%s”", ahead, word)
            else -> vary(Slot.EVENT, event.ordinal, listOf("When a calendar event with “%s” begins", "When a calendar event with “%s” ends"), word)
        } + which.only()
    }
}

private fun EventFilter.only(): Sentence = if (calendars.isEmpty()) emptyList() else say(" (%s)", Piece(calendars.joinToString { it.name }, Slot.CALENDARS))

/** iOS-style summary, e.g. "At 07:30, daily" or "When charger is connected". */
fun Trigger.label(once: Boolean = false): String = sentence(once).text()

private fun within(window: TimeWindow?): Sentence =
    if (window == null || window == TimeWindow.ALWAYS) emptyList() else listOf(Piece(", "), Piece(window.label(), Slot.HOURS))

private fun from(senders: List<String>): Sentence =
    if (senders.isEmpty()) emptyList() else say(" from %s", Piece(senders.joinToString(), Slot.SENDER))

private fun holding(template: String, text: String): Sentence =
    if (text.isBlank()) emptyList() else say(template, Piece(text, Slot.WORDS))

/** The start of a long text, on one line. Never half of an emoji. */
fun short(text: String, most: Int = 40): String {
    val line = text.replace('\n', ' ')
    if (line.codePointCount(0, line.length) <= most) return line
    return line.substring(0, line.offsetByCodePoints(0, most - 1)).trimEnd() + "…"
}

/** What the action does, e.g. “Set media volume to 50%”, cut into words and values. */
fun Action.sentence(): Sentence = when (this) {
    is Action.ShowNotification -> say("Show notification “%s”", value(Slot.TEXT, title.shown()))
    is Action.OpenApp -> say("Open %s", value(Slot.APPS, app.name))
    is Action.OpenUrl -> say("Open %s", value(Slot.URL, url.shown(), blank = url.substringAfter("://").isBlank()))
    is Action.Webhook -> listOf(Piece(method, Slot.METHOD), Piece(" "), value(Slot.URL, url.substringAfter("://").shown().take(40)))
    is Action.HomeAssistant -> say("Home Assistant: %s", value(Slot.SERVICE, service)) +
        if (entityId.isBlank()) emptyList() else say(" on %s", Piece(entityId, Slot.ENTITY))
    is Action.SetVolume -> say("Set %s volume to %d%%", Piece(t(stream.name.lowercase()), Slot.STREAM), Piece("$percent", Slot.LEVEL))
    is Action.SetRinger -> say("Set ringer to %s", Piece(t(mode.name.lowercase()), Slot.MODE))
    is Action.SetDnd -> vary(Slot.MODE, if (on) 0 else 1, listOf("Turn Do Not Disturb on", "Turn Do Not Disturb off"))
    is Action.Flashlight -> say("Flashlight %s", Piece(t(mode.name.lowercase()), Slot.MODE))
    is Action.Brightness -> say("Set brightness to %d%%", Piece("$percent", Slot.LEVEL))
    is Action.RotateScreen -> vary(Slot.MODE, way.ordinal, listOf("Let the screen turn with the phone", "Keep the screen upright", "Keep the screen sideways"))
    is Action.ScreenTimeout ->
        if (seconds == 0) listOf(Piece(t("Keep the screen on"), Slot.LENGTH)) else say("Turn the screen off after %s", Piece(duration(seconds), Slot.LENGTH))
    is Action.Speak -> say("Speak “%s”", value(Slot.TEXT, short(text.shown())))
    is Action.CopyToClipboard -> say("Copy “%s”", value(Slot.TEXT, short(text.shown()), blank = text.isEmpty()))
    is Action.Wait -> say("Wait %s", Piece(duration(seconds), Slot.LENGTH))
    is Action.Media -> say("Media: %s", Piece(t(command.name.lowercase().replace('_', '/')), Slot.COMMAND))
    is Action.Vibrate -> say("Vibrate")
    is Action.RunAutomation -> say("Run “%s”", value(Slot.AUTOMATION, name, blank = automationId == 0L))
    is Action.SetRadio -> listOf(Piece(radio.label, Slot.RADIO), Piece(if (I18n.hebrew) ": " else " "), Piece(t(mode.name.lowercase()), Slot.MODE))
    is Action.ForceStop -> say("Force-stop %s", value(Slot.APPS, app.name))
    is Action.If -> say("If %s", condition.sentence())
    is Action.ChooseFromMenu -> say("Choose: %s", value(Slot.CHOICES, options.joinToString(" / ") { it.label }))
    // Telegram's own list asks which chat it goes to.
    is Action.SendLocation -> if (via == SendVia.TELEGRAM) say("Send location via %s", Piece(via.label, Slot.MODE))
        else say("Send location to %s via %s", value(Slot.CONTACT, toName.ifBlank { to }), Piece(via.label, Slot.MODE))
    is Action.CapturePhoto -> vary(
        Slot.CAMERA, if (front && back) 0 else if (back) 1 else 2,
        listOf("Capture front & back photo", "Capture back photo", "Capture front photo"),
    )
    is Action.RecordAudio -> say("Record %s of audio", Piece(duration(seconds), Slot.LENGTH))
    is Action.SendSms -> say("Text %s", value(Slot.PHONE, to))
    is Action.Reply -> say("Reply “%s”", value(Slot.TEXT, short(text.shown())))
    is Action.Ring -> say("Ring until I stop it")
    is Action.HideNotification ->
        if (minutes == 0) listOf(Piece(t("Hide the notification"), Slot.LENGTH)) else say("Hide the notification for %s", Piece(hours(minutes), Slot.LENGTH))
    is Action.LockScreen -> say("Lock the screen")
    is Action.TakeScreenshot -> say("Take a screenshot")
    is Action.SetAlarm -> say("Set alarm for %02d:%02d", Piece(Clock.text(hour, minute), Slot.TIME))
    is Action.StartTimer -> say("Start a %s timer", Piece(duration(seconds), Slot.LENGTH))
}

/** The action in one line, for the list, the log and notifications. */
fun Action.label(): String = when {
    this is Action.SendLocation && to.isBlank() -> t("Send location")
    this is Action.SendSms && to.isBlank() -> t("Send SMS")
    else -> sentence().text()
}

val SendVia.label: String get() = when (this) {
    SendVia.SMS -> "SMS"
    SendVia.WHATSAPP -> "WhatsApp"
    SendVia.TELEGRAM -> "Telegram"
}

val Radio.label: String get() = t(
    when (this) {
        Radio.WIFI -> "Wi-Fi"
        Radio.BLUETOOTH -> "Bluetooth"
        Radio.MOBILE_DATA -> "Mobile data"
        Radio.AIRPLANE -> "Airplane Mode"
        Radio.DARK_MODE -> "Dark Mode"
        Radio.BATTERY_SAVER -> "Battery Saver"
    },
)
