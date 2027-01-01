package com.tuvin.pixelautomations.editor

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.automirrored.rounded.Launch
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AirplanemodeActive
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Battery3Bar
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryFull
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.Commute
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.HourglassEmpty
import androidx.compose.material.icons.rounded.Http
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Nfc
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Payment
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RingVolume
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Screenshot
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.Timelapse
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.WatchLater
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.ui.graphics.vector.ImageVector
import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.model.AlarmEvent
import com.tuvin.pixelautomations.model.AppRef
import com.tuvin.pixelautomations.model.Apps
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.BtDevice
import com.tuvin.pixelautomations.model.CalendarEvent
import com.tuvin.pixelautomations.model.Condition
import com.tuvin.pixelautomations.model.MenuOption
import com.tuvin.pixelautomations.model.Place
import com.tuvin.pixelautomations.model.Radio
import com.tuvin.pixelautomations.model.SolarEvent
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.model.flatten
import com.tuvin.pixelautomations.model.label
import com.tuvin.pixelautomations.setup.I18n
import com.tuvin.pixelautomations.setup.bare
import com.tuvin.pixelautomations.setup.t
import com.tuvin.pixelautomations.ui.Glyphs
import com.tuvin.pixelautomations.ui.Hue
import com.tuvin.pixelautomations.ui.Symbols

/** The trigger types offered in the editor, with their iOS names. */
enum class Kind(val label: String) {
    TIME("Time of Day"), EVERY("Regular Interval"), CHARGER("Charger"), BATTERY("Battery Level"), LOW_POWER("Battery Saver"),
    AIRPLANE("Airplane Mode"), BLUETOOTH("Bluetooth"), HEADPHONES("Headphones"), WIFI("Wi-Fi"), AUTO("Android Auto"),
    ARRIVE("Arrive"), LEAVE("Leave"), COMMUTE("Before I Commute"),
    EMAIL("Email"), MESSAGE("Message"), CALL("Phone Call"), NOTIFICATION("Notification"), ALARM("Alarm"), SLEEP("Sleep"), FOCUS("Do Not Disturb"),
    TRANSACTION("Transaction"), SOUND("Sound Recognition"), APP("App"), NFC("NFC"), WORKOUT("Workout"),
    CALENDAR("Calendar");

    companion object {
        /** Null for a shortcut that has no trigger. */
        fun of(t: Trigger): Kind? = when (t) {
            is Trigger.Manual -> null
            is Trigger.TimeOfDay -> TIME
            is Trigger.Every -> EVERY
            is Trigger.Charger -> CHARGER
            is Trigger.BatteryLevel -> BATTERY
            is Trigger.LowPowerMode -> LOW_POWER
            is Trigger.AirplaneMode -> AIRPLANE
            is Trigger.Bluetooth -> BLUETOOTH
            is Trigger.Headphones -> HEADPHONES
            is Trigger.WiFi -> WIFI
            is Trigger.AndroidAuto -> AUTO
            is Trigger.Arrive -> ARRIVE
            is Trigger.Leave -> LEAVE
            is Trigger.BeforeCommute -> COMMUTE
            is Trigger.Email -> EMAIL
            is Trigger.Message -> MESSAGE
            is Trigger.Call -> CALL
            is Trigger.Notification -> NOTIFICATION
            is Trigger.Alarm -> ALARM
            is Trigger.Sleep -> SLEEP
            is Trigger.Focus -> FOCUS
            is Trigger.Transaction -> TRANSACTION
            is Trigger.SoundRecognition -> SOUND
            is Trigger.App -> APP
            is Trigger.Nfc -> NFC
            is Trigger.Workout -> WORKOUT
            is Trigger.Calendar -> CALENDAR
        }
    }
}

/** What each trigger waits for: found by the search, and more general than the [example] shown in the list. */
fun hint(k: Kind): String = when (k) {
    Kind.TIME -> "At a time of day, sunrise or sunset"
    Kind.EVERY -> "Again and again, every few minutes or hours"
    Kind.CALENDAR -> "When an event or a meeting begins or ends, or some time before it"
    Kind.ALARM -> "When an alarm goes off, is snoozed or stopped"
    Kind.SLEEP -> "When Bedtime begins or you wake up"
    Kind.ARRIVE -> "When you arrive somewhere"
    Kind.LEAVE -> "When you leave somewhere"
    Kind.COMMUTE -> "Before your usual departure"
    Kind.AUTO -> "When Android Auto connects or disconnects"
    Kind.EMAIL -> "When you get an email"
    Kind.MESSAGE -> "When you get a message"
    Kind.CALL -> "When a call comes in, is missed, begins or ends"
    Kind.NOTIFICATION -> "When an app shows a notification"
    Kind.TRANSACTION -> "When you pay with Google Wallet"
    Kind.AIRPLANE -> "When Airplane Mode turns on or off"
    Kind.WIFI -> "When the phone joins or leaves Wi-Fi"
    Kind.BLUETOOTH -> "When a Bluetooth device connects or disconnects"
    Kind.HEADPHONES -> "When headphones connect or disconnect, with a cable or over Bluetooth"
    Kind.FOCUS -> "When Do Not Disturb turns on or off"
    Kind.LOW_POWER -> "When Battery Saver turns on or off"
    Kind.BATTERY -> "When the battery reaches a level"
    Kind.CHARGER -> "When a charger connects or disconnects"
    Kind.NFC -> "When you tap an NFC tag"
    Kind.APP -> "When an app is opened or closed"
    Kind.SOUND -> "When the phone recognises a sound"
    Kind.WORKOUT -> "When a workout starts or ends on your watch"
}

/** A trigger as someone might set it. Its sentence stands under the kind's name in the list. */
private fun Kind.example(): Trigger = when (this) {
    Kind.TIME -> Trigger.TimeOfDay(7, 30, setOf(1, 2, 3, 4, 5))
    Kind.CALENDAR -> Trigger.Calendar(CalendarEvent.BEFORE)
    Kind.ALARM -> Trigger.Alarm(AlarmEvent.STOPPED)
    Kind.WORKOUT -> Trigger.Workout(types = listOf("RUNNING"))
    Kind.ARRIVE -> Trigger.Arrive(Place(t("Home"), 1.0, 1.0))
    Kind.LEAVE -> Trigger.Leave(Place(t("Work"), 1.0, 1.0))
    Kind.COMMUTE -> Trigger.BeforeCommute(Place(t("Home"), 1.0, 1.0), Place(t("Work"), 1.0, 1.0), 8, 0, 15)
    Kind.EMAIL -> Trigger.Email(senders = listOf(t("Dana")))
    Kind.MESSAGE -> Trigger.Message(senders = listOf(t("Mum")))
    Kind.CALL -> Trigger.Call(callers = listOf(t("Mum")))
    Kind.NOTIFICATION -> Trigger.Notification(listOf(AppRef("", "DHL")), contains = t("delivered"))
    Kind.WIFI -> Trigger.WiFi(listOf("Home-5G"))
    Kind.BLUETOOTH -> Trigger.Bluetooth(listOf(BtDevice("", t("My car"))))
    Kind.NFC -> Trigger.Nfc("1", t("Bedside"))
    Kind.APP -> Trigger.App(listOf(AppRef("", "WhatsApp")))
    Kind.SOUND -> Trigger.SoundRecognition(listOf(t("Doorbell")))
    else -> make("")
}

val Kind.icon: ImageVector
    get() = when (this) {
        Kind.TIME -> Icons.Rounded.WatchLater
        Kind.EVERY -> Icons.Rounded.Repeat
        Kind.CALENDAR -> Icons.Rounded.Event
        Kind.ALARM -> Icons.Rounded.Alarm
        Kind.SLEEP -> Icons.Rounded.Bedtime
        Kind.ARRIVE -> Icons.Rounded.Place
        Kind.LEAVE -> Icons.AutoMirrored.Rounded.DirectionsWalk
        Kind.COMMUTE -> Icons.Rounded.Commute
        Kind.AUTO -> Icons.Rounded.DirectionsCar
        Kind.EMAIL -> Icons.Rounded.Email
        Kind.MESSAGE -> Icons.AutoMirrored.Rounded.Chat
        Kind.CALL -> Icons.Rounded.Call
        Kind.NOTIFICATION -> Icons.Rounded.Notifications
        Kind.TRANSACTION -> Icons.Rounded.Payment
        Kind.AIRPLANE -> Icons.Rounded.AirplanemodeActive
        Kind.WIFI -> Icons.Rounded.Wifi
        Kind.BLUETOOTH -> Icons.Rounded.Bluetooth
        Kind.HEADPHONES -> Icons.Rounded.Headphones
        Kind.FOCUS -> Icons.Rounded.DoNotDisturbOn
        Kind.LOW_POWER -> Icons.Rounded.BatterySaver
        Kind.BATTERY -> Icons.Rounded.Battery3Bar
        Kind.CHARGER -> Icons.Rounded.BatteryChargingFull
        Kind.NFC -> Icons.Rounded.Nfc
        Kind.APP -> Icons.Rounded.Apps
        Kind.SOUND -> Icons.Rounded.Hearing
        Kind.WORKOUT -> Icons.Rounded.FitnessCenter
    }

private val triggerGroups: List<Pair<String, List<Kind>>> = listOf(
    "Time & routine" to listOf(Kind.TIME, Kind.EVERY, Kind.CALENDAR, Kind.ALARM, Kind.SLEEP, Kind.WORKOUT),
    "Places & travel" to listOf(Kind.ARRIVE, Kind.LEAVE, Kind.COMMUTE, Kind.AUTO),
    "Calls, messages & payments" to listOf(Kind.EMAIL, Kind.MESSAGE, Kind.CALL, Kind.NOTIFICATION, Kind.TRANSACTION),
    "Connections" to listOf(Kind.WIFI, Kind.BLUETOOTH, Kind.HEADPHONES, Kind.AIRPLANE, Kind.NFC),
    "Battery & power" to listOf(Kind.CHARGER, Kind.BATTERY, Kind.LOW_POWER),
    "Apps & sound" to listOf(Kind.APP, Kind.SOUND, Kind.FOCUS),
)

/** The colour of a trigger's symbol, the same wherever it stands. */
val Kind.hue: Hue
    get() = when (this) {
        Kind.TIME, Kind.EVERY, Kind.ALARM, Kind.ARRIVE, Kind.LEAVE, Kind.COMMUTE, Kind.AUTO, Kind.WIFI, Kind.BLUETOOTH, Kind.NFC, Kind.EMAIL -> Hue.BLUE
        Kind.HEADPHONES -> Hue.PINK
        Kind.MESSAGE, Kind.CALL, Kind.CHARGER, Kind.BATTERY, Kind.WORKOUT -> Hue.GREEN
        Kind.SLEEP -> Hue.TEAL
        Kind.LOW_POWER -> Hue.YELLOW
        Kind.AIRPLANE -> Hue.ORANGE
        Kind.FOCUS -> Hue.INDIGO
        Kind.APP -> Hue.PURPLE
        Kind.SOUND -> Hue.PINK
        Kind.NOTIFICATION, Kind.CALENDAR -> Hue.RED
        Kind.TRANSACTION -> Hue.GREY
    }

val Trigger.icon: ImageVector
    get() = when {
        this is Trigger.TimeOfDay && solar == SolarEvent.SUNRISE -> Icons.Rounded.WbSunny
        this is Trigger.TimeOfDay && solar == SolarEvent.SUNSET -> Icons.Rounded.WbTwilight
        else -> Kind.of(this)?.icon ?: Glyphs.Stack
    }

val Trigger.hue: Hue get() = Kind.of(this)?.hue ?: Hue.BLUE

/** An automation's card: the colour that was picked for it, or else one by turns, and the symbol, or else that of its trigger. */
class Look(val hue: Hue, val icon: ImageVector)

private fun look(id: Long, trigger: Trigger, color: String?, symbol: String?) =
    Look(Hue.named(color) ?: Hue.byTurns(id), Symbols.named(symbol) ?: trigger.icon)
val Automation.look: Look get() = look(id, trigger, color, symbol)
val Draft.look: Look get() = look(id, trigger ?: Trigger.Manual, color, symbol)

/** A new trigger of this kind. [textApp]: the phone's own app for texts. */
fun Kind.make(textApp: String): Trigger = when (this) {
    Kind.TIME -> Trigger.TimeOfDay(8, 0)
    Kind.EVERY -> Trigger.Every()
    Kind.CHARGER -> Trigger.Charger()
    Kind.BATTERY -> Trigger.BatteryLevel()
    Kind.LOW_POWER -> Trigger.LowPowerMode()
    Kind.AIRPLANE -> Trigger.AirplaneMode()
    Kind.BLUETOOTH -> Trigger.Bluetooth()
    Kind.HEADPHONES -> Trigger.Headphones()
    Kind.WIFI -> Trigger.WiFi()
    Kind.AUTO -> Trigger.AndroidAuto()
    Kind.ARRIVE -> Trigger.Arrive(Place.NONE)
    Kind.LEAVE -> Trigger.Leave(Place.NONE)
    Kind.COMMUTE -> Trigger.BeforeCommute(Place.NONE, Place.NONE, 8, 0)
    Kind.EMAIL -> Trigger.Email()
    Kind.MESSAGE -> Trigger.Message(apps = listOf(textApp, Apps.WHATSAPP).distinct())
    Kind.CALL -> Trigger.Call()
    Kind.NOTIFICATION -> Trigger.Notification()
    Kind.ALARM -> Trigger.Alarm()
    Kind.SLEEP -> Trigger.Sleep()
    Kind.FOCUS -> Trigger.Focus()
    Kind.TRANSACTION -> Trigger.Transaction()
    Kind.SOUND -> Trigger.SoundRecognition()
    Kind.APP -> Trigger.App()
    Kind.NFC -> Trigger.Nfc("", "")
    Kind.WORKOUT -> Trigger.Workout()
    Kind.CALENDAR -> Trigger.Calendar()
}

/** One row of a list to choose from: its name, a line about it, and a new one of its kind. [about]: more words to find it by. */
class Entry<T>(val name: String, val hint: String, val icon: ImageVector, val hue: Hue, val about: String = "", val make: () -> T) {
    fun matches(query: String): Boolean = listOf(name, hint, about).any { it.bare().contains(query, ignoreCase = true) }

    /** The same row for what is chosen already: it says how that is set, and choosing it again changes nothing. */
    fun set(now: T, hint: String) = Entry(name, hint, icon, hue, about) { now }
}

/** [icon]: when the groups have one, they stand as buttons above the list. */
class EntryGroup<T>(val title: String, val entries: List<Entry<T>>, val icon: ImageVector? = null)

/** The groups with only the rows that [query] finds. */
fun <T> List<EntryGroup<T>>.search(query: String): List<EntryGroup<T>> {
    val words = query.trim()
    if (words.isEmpty()) return this
    return map { g -> EntryGroup(g.title, g.entries.filter { it.matches(words) }) }.filter { it.entries.isNotEmpty() }
}

fun triggerCatalog(): List<EntryGroup<Kind>> = triggerGroups.map { (title, kinds) ->
    EntryGroup(t(title), kinds.map { k ->
        val lines = listOf("“${k.example().label()}”", t(hint(k)))
        // The sentence of the example would be English in the languages that don't have every text.
        val (shown, about) = if (I18n.complete) lines else lines.reversed()
        Entry(t(k.label), shown, k.icon, k.hue, about) { k }
    })
}

private class Group<T>(val title: String, val hue: Hue) {
    val entries = mutableListOf<Entry<T>>()
    fun add(name: String, hint: String, icon: ImageVector, make: () -> T) {
        entries += Entry(name, hint, icon, hue, make = make)
    }
}

private fun <T> group(title: String, hue: Hue, icon: ImageVector? = null, fill: Group<T>.() -> Unit): EntryGroup<T> =
    Group<T>(title, hue).apply(fill).let { EntryGroup(it.title, it.entries, icon) }

private fun aboutSwitches() = t("On or off. Without Shizuku the switch opens and you tap it")

/** Every step an automation can take, each with a line that says what it does. */
fun actionCatalog(): List<EntryGroup<Action>> = listOf(
    group(t("Notify & speak"), Hue.RED, Icons.Rounded.Notifications) {
        add(t("Show Notification"), t("A message at the top of the screen"), Icons.Rounded.Notifications) { Action.ShowNotification("") }
        add(t("Speak Text"), t("The phone says it out loud"), Icons.Rounded.RecordVoiceOver) { Action.Speak("") }
        add(t("Vibrate"), t("A short buzz"), Icons.Rounded.Vibration) { Action.Vibrate() }
        add(t("Ring Until Stopped"), t("Like an alarm, also on silent. Finds a lost phone"), Icons.Rounded.RingVolume) { Action.Ring() }
        // A text that carries your location is asked for, not a given.
        add(t("Send SMS"), t("A text to a number, sent by itself"), Icons.Rounded.Sms) { Action.SendSms(includeLocation = false) }
        add(t("Reply"), t("Answers the message that started it"), Icons.AutoMirrored.Rounded.Reply) { Action.Reply() }
        add(t("Hide Notification"), t("Takes away the one that started it"), Icons.Rounded.NotificationsOff) { Action.HideNotification() }
    },
    group(t("Apps & web"), Hue.INDIGO, Icons.Rounded.Apps) {
        add(t("Open App"), t("Brings an app to the front"), Icons.AutoMirrored.Rounded.Launch) { Action.OpenApp(AppRef("", "")) }
        add(t("Open URL"), t("A web page, or a link into an app"), Icons.Rounded.Link) { Action.OpenUrl("https://") }
        add(t("Copy to Clipboard"), t("Ready to paste anywhere"), Icons.Rounded.ContentCopy) { Action.CopyToClipboard("") }
        add(t("Force-stop App"), t("Closes an app completely. Needs Shizuku"), Icons.Rounded.Block) { Action.ForceStop(AppRef("", "")) }
    },
    group(t("Sound & screen"), Hue.PINK, Icons.AutoMirrored.Rounded.VolumeUp) {
        add(t("Set Volume"), t("Media, ring, notification or alarm"), Icons.AutoMirrored.Rounded.VolumeUp) { Action.SetVolume() }
        add(t("Set Ringer"), t("Normal, vibrate or silent"), Icons.Rounded.NotificationsActive) { Action.SetRinger() }
        add(t("Do Not Disturb"), t("On or off"), Icons.Rounded.DoNotDisturbOn) { Action.SetDnd() }
        add(t("Media"), t("Play, pause or skip what's playing"), Icons.Rounded.PlayArrow) { Action.Media() }
        add(t("Flashlight"), t("On, off, or the other way round"), Icons.Rounded.FlashlightOn) { Action.Flashlight() }
        add(t("Brightness"), t("How bright the screen is"), Icons.Rounded.BrightnessMedium) { Action.Brightness() }
        add(t("Set Dark Mode"), aboutSwitches(), Icons.Rounded.DarkMode) { Action.SetRadio(Radio.DARK_MODE) }
        add(t("Screen Rotation"), t("Turns with the phone, or stays as it is"), Icons.Rounded.ScreenRotation) { Action.RotateScreen() }
        add(t("Screen Timeout"), t("How long the screen stays on without a touch"), Icons.Rounded.Timelapse) { Action.ScreenTimeout() }
    },
    group(t("Connections"), Hue.BLUE, Icons.Rounded.Wifi) {
        add(t("Set Wi-Fi"), aboutSwitches(), Icons.Rounded.Wifi) { Action.SetRadio(Radio.WIFI) }
        add(t("Set Bluetooth"), aboutSwitches(), Icons.Rounded.Bluetooth) { Action.SetRadio(Radio.BLUETOOTH) }
        add(t("Set Mobile Data"), aboutSwitches(), Icons.Rounded.SignalCellularAlt) { Action.SetRadio(Radio.MOBILE_DATA) }
        add(t("Set Airplane Mode"), aboutSwitches(), Icons.Rounded.AirplanemodeActive) { Action.SetRadio(Radio.AIRPLANE) }
    },
    group(t("Place & camera"), Hue.GREEN, Icons.Rounded.Place) {
        add(t("Send Location"), t("Where you are, as a Maps link"), Icons.Rounded.LocationOn) { Action.SendLocation() }
        add(t("Capture Photo"), t("From the front or back camera, into your phone's photos"), Icons.Rounded.PhotoCamera) { Action.CapturePhoto() }
        add(t("Record Audio"), t("A few seconds from the microphone"), Icons.Rounded.Mic) { Action.RecordAudio() }
        add(t("Take Screenshot"), t("A picture of what is on the screen"), Icons.Rounded.Screenshot) { Action.TakeScreenshot }
    },
    group(t("Device"), Hue.ORANGE, Icons.Rounded.PhoneAndroid) {
        add(t("Set Alarm"), t("A new alarm in the Clock app"), Icons.Rounded.Alarm) { Action.SetAlarm() }
        add(t("Start Timer"), t("A countdown in the Clock app"), Icons.Rounded.Timer) { Action.StartTimer() }
        add(t("Lock Screen"), t("Locks the phone"), Icons.Rounded.Lock) { Action.LockScreen }
        add(t("Set Battery Saver"), aboutSwitches(), Icons.Rounded.BatterySaver) { Action.SetRadio(Radio.BATTERY_SAVER) }
    },
    group(t("Flow"), Hue.GREY, Icons.AutoMirrored.Rounded.CallSplit) {
        add(t("If"), t("Steps that run only when something is true"), Icons.AutoMirrored.Rounded.CallSplit) { Action.If() }
        add(t("Choose from Menu"), t("Asks you with up to three buttons"), Icons.Rounded.Menu) {
            Action.ChooseFromMenu("", listOf(MenuOption(t("Yes")), MenuOption(t("No"))))
        }
        add(t("Wait"), t("A pause before the next step"), Icons.Rounded.HourglassEmpty) { Action.Wait() }
        add(t("Run Shortcut"), t("The steps of one you already made"), Icons.Rounded.PlayCircle) { Action.RunAutomation(0, "") }
    },
    group(t("Advanced"), Hue.TEAL, Icons.Rounded.Bolt) {
        add(t("Home Assistant"), t("Calls a service, such as turning on a light"), Icons.Rounded.Home) { Action.HomeAssistant("") }
        add(t("Get Contents of URL"), t("Calls a web address, such as a webhook"), Icons.Rounded.Http) { Action.Webhook("http://") }
    },
)

/** What an If can ask. The line under each name is what a new one says. */
fun conditionCatalog(): List<EntryGroup<Condition>> {
    fun Group<Condition>.add(name: String, icon: ImageVector, make: () -> Condition) = add(name, make().label(), icon, make)
    return listOf(
        group(t("Power & device"), Hue.GREEN) {
            add(t("Battery above"), Icons.Rounded.BatteryFull) { Condition.BatteryAbove() }
            add(t("Battery below"), Icons.Rounded.BatteryAlert) { Condition.BatteryBelow() }
            add(t("Charging"), Icons.Rounded.BatteryChargingFull) { Condition.Charging() }
            add(t("Battery saver"), Icons.Rounded.BatterySaver) { Condition.BatterySaver() }
            add(t("Airplane mode"), Icons.Rounded.AirplanemodeActive) { Condition.Airplane() }
            add(t("Dark mode"), Icons.Rounded.DarkMode) { Condition.DarkMode() }
        },
        group(t("Connections"), Hue.BLUE) {
            add(t("On Wi-Fi network"), Icons.Rounded.Wifi) { Condition.WifiIs() }
            add(t("Internet"), Icons.Rounded.Public) { Condition.InternetVia() }
            add(t("Bluetooth device"), Icons.Rounded.Bluetooth) { Condition.BluetoothConnected() }
            add(t("Headphones"), Icons.Rounded.Headphones) { Condition.Headphones() }
        },
        group(t("Sound & calls"), Hue.PINK) {
            add(t("Do Not Disturb"), Icons.Rounded.DoNotDisturbOn) { Condition.DndOn() }
            add(t("Ringer"), Icons.Rounded.Vibration) { Condition.Ringer() }
            add(t("Volume"), Icons.AutoMirrored.Rounded.VolumeUp) { Condition.Volume() }
            add(t("Music playing"), Icons.Rounded.MusicNote) { Condition.MusicPlaying() }
            add(t("On a call"), Icons.Rounded.Call) { Condition.OnCall() }
        },
        group(t("Place & screen"), Hue.INDIGO) {
            add(t("At a place"), Icons.Rounded.Place) { Condition.AtPlace() }
            add(t("Phone locked"), Icons.Rounded.Lock) { Condition.Locked() }
            add(t("App in front"), Icons.Rounded.Apps) { Condition.AppInFront() }
        },
        group(t("Time"), Hue.ORANGE) {
            add(t("Time between"), Icons.Rounded.WatchLater) { Condition.TimeBetween() }
            add(t("Day of week"), Icons.Rounded.CalendarToday) { Condition.Weekday() }
            add(t("Calendar"), Icons.Rounded.Event) { Condition.InCalendar() }
        },
        group(t("Chance"), Hue.GREY) {
            add(t("Random chance"), Icons.Rounded.Casino) { Condition.Chance() }
        },
    )
}

/** Two steps are of the same kind when they are the same class and, for a switch, set the same one. */
private fun sameKind(a: Action, b: Action) = a::class == b::class && (a as? Action.SetRadio)?.radio == (b as? Action.SetRadio)?.radio

/** The catalog's row for this step: its name, icon and colour. */
fun List<EntryGroup<Action>>.of(a: Action): Entry<Action> = firstNotNullOf { g -> g.entries.firstOrNull { sameKind(it.make(), a) } }

fun List<EntryGroup<Condition>>.of(c: Condition): Entry<Condition> = firstNotNullOf { g -> g.entries.firstOrNull { it.make()::class == c::class } }

/** What to do next, three ideas: first what goes well with the trigger, then what most automations do. */
fun suggestions(draft: Draft, all: List<EntryGroup<Action>>): List<Entry<Action>> {
    val fitting = when (draft.trigger) {
        is Trigger.TimeOfDay, is Trigger.Alarm -> listOf("Speak Text", "Set Volume", "Do Not Disturb")
        is Trigger.Calendar -> listOf("Set Ringer", "Show Notification", "Speak Text")
        is Trigger.Sleep -> listOf("Do Not Disturb", "Brightness", "Set Alarm")
        is Trigger.Arrive, is Trigger.Leave, is Trigger.BeforeCommute -> listOf("Set Ringer", "Send Location", "Show Notification")
        is Trigger.AndroidAuto, is Trigger.Bluetooth, is Trigger.Headphones -> listOf("Media", "Set Volume", "Open App")
        is Trigger.WiFi, is Trigger.AirplaneMode -> listOf("Set Ringer", "Set Bluetooth", "Show Notification")
        is Trigger.Charger, is Trigger.BatteryLevel, is Trigger.LowPowerMode -> listOf("Show Notification", "Brightness", "Speak Text")
        is Trigger.Message -> listOf("Speak Text", "Reply", "Show Notification")
        is Trigger.Notification -> listOf("Speak Text", "Vibrate", "Flashlight")
        is Trigger.Email, is Trigger.Transaction -> listOf("Speak Text", "Show Notification", "Vibrate")
        is Trigger.App -> listOf("Brightness", "Do Not Disturb", "Set Volume")
        is Trigger.Workout -> listOf("Media", "Do Not Disturb", "Set Volume")
        is Trigger.SoundRecognition -> listOf("Show Notification", "Flashlight", "Vibrate")
        else -> emptyList()
    }
    val used = flatten(draft.actions)
    val entries = all.flatMap { it.entries }
    return (fitting + listOf("Show Notification", "Open App", "Media", "Flashlight", "If", "Wait")).distinct()
        .mapNotNull { name -> entries.firstOrNull { it.name == t(name) } }
        .filter { entry -> used.none { sameKind(it, entry.make()) } }.take(3)
}
