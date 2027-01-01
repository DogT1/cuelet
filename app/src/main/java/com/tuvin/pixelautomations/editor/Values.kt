package com.tuvin.pixelautomations.editor

import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.model.AlarmEvent
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.CalendarDay
import com.tuvin.pixelautomations.model.CalendarEvent
import com.tuvin.pixelautomations.model.CallEvent
import com.tuvin.pixelautomations.model.Condition
import com.tuvin.pixelautomations.model.Internet
import com.tuvin.pixelautomations.model.LevelCondition
import com.tuvin.pixelautomations.model.MediaCommand
import com.tuvin.pixelautomations.model.Radio
import com.tuvin.pixelautomations.model.RingerMode
import com.tuvin.pixelautomations.model.SendVia
import com.tuvin.pixelautomations.model.SleepPhase
import com.tuvin.pixelautomations.model.Slot
import com.tuvin.pixelautomations.model.SolarEvent
import com.tuvin.pixelautomations.model.Toggle
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.model.Turn
import com.tuvin.pixelautomations.model.VolumeStream
import com.tuvin.pixelautomations.model.duration
import com.tuvin.pixelautomations.model.hours
import com.tuvin.pixelautomations.model.label
import com.tuvin.pixelautomations.model.offsetLabel
import com.tuvin.pixelautomations.model.solarOffsets
import com.tuvin.pixelautomations.setup.bare
import com.tuvin.pixelautomations.setup.t

/**
 * What a value in a sentence can become: the words for each choice, and the whole trigger, step or condition with it
 * chosen. The menu at the value and the rows below the sentence both show these.
 */
typealias Options<T> = List<Pair<String, T>>

/** The choices for [slot], or null if it takes more than picking from a short list. */
fun Trigger.options(slot: Slot): Options<Trigger>? = when (this) {
    is Trigger.TimeOfDay -> when (slot) {
        Slot.EVENT -> listOf(
            t("Time of Day") to copy(solar = null, offsetMinutes = 0, lat = null, lng = null),
            t("Sunrise") to copy(solar = SolarEvent.SUNRISE), t("Sunset") to copy(solar = SolarEvent.SUNSET),
        )
        Slot.BEFORE -> solarOffsets.map { offsetLabel(it) to copy(offsetMinutes = it) }
        else -> null
    }
    is Trigger.BeforeCommute -> if (slot != Slot.BEFORE) null else listOf(0, 5, 10, 15, 30, 60).map {
        (if (it == 0) t("At departure") else t("%d min before", it)) to copy(minutesBefore = it)
    }
    is Trigger.Every -> if (slot != Slot.LENGTH) null else intervals.and(minutes).map { hours(it) to copy(minutes = it) }
    is Trigger.Calendar -> when (slot) {
        Slot.EVENT -> listOf(
            t("Starts") to copy(event = CalendarEvent.BEGINS), t("Ends") to copy(event = CalendarEvent.ENDS), t("Before It Starts") to copy(event = CalendarEvent.BEFORE),
        )
        Slot.BEFORE -> listOf(5, 10, 15, 30, 60, 120, 240, 480, 1440).and(minutes).map { hours(it) to copy(minutes = it) }
        else -> null
    }
    else -> if (slot == Slot.EVENT) events() else null
}

/** Each fits a whole number of times into a day, so that they come at the same times every day. */
private val intervals = listOf(5, 10, 15, 20, 30, 45, 60, 90, 120, 180, 240, 360, 480, 720)

/** These and the one that is [set], which was spoken if it is another one. None at all has its own words. */
private fun List<Int>.and(set: Int) = if (set == 0 || set in this) this else (this + set).sorted()

private fun Trigger.events(): Options<Trigger>? = when (this) {
    is Trigger.Charger -> listOf(t("Is Connected") to copy(connected = true), t("Is Disconnected") to copy(connected = false))
    is Trigger.BatteryLevel -> listOf(
        t("Equals") to copy(condition = LevelCondition.EQUALS), t("Rises Above") to copy(condition = LevelCondition.RISES_ABOVE),
        t("Falls Below") to copy(condition = LevelCondition.FALLS_BELOW),
    )
    is Trigger.LowPowerMode -> listOf(t("Is Turned On") to copy(on = true), t("Is Turned Off") to copy(on = false))
    is Trigger.AirplaneMode -> listOf(t("Is Turned On") to copy(on = true), t("Is Turned Off") to copy(on = false))
    is Trigger.Bluetooth -> listOf(t("Is Connected") to copy(connected = true), t("Is Disconnected") to copy(connected = false))
    is Trigger.Headphones -> listOf(t("Connect") to copy(connected = true), t("Disconnect") to copy(connected = false))
    is Trigger.WiFi -> listOf(t("Joins") to copy(joins = true), t("Leaves") to copy(joins = false))
    is Trigger.AndroidAuto -> listOf(t("Connects") to copy(connects = true), t("Disconnects") to copy(connects = false))
    is Trigger.Alarm -> listOf(
        t("Goes Off") to copy(event = AlarmEvent.GOES_OFF), t("Is Snoozed") to copy(event = AlarmEvent.SNOOZED),
        t("Is Stopped") to copy(event = AlarmEvent.STOPPED),
    )
    is Trigger.Call -> listOf(
        t("Comes In") to copy(event = CallEvent.RINGS), t("Is Missed") to copy(event = CallEvent.MISSED),
        t("Begins") to copy(event = CallEvent.BEGINS), t("Is Over") to copy(event = CallEvent.ENDS),
    )
    is Trigger.Sleep -> listOf(t("Bedtime Begins") to copy(phase = SleepPhase.BEDTIME), t("Waking Up") to copy(phase = SleepPhase.WAKING_UP))
    is Trigger.Focus -> listOf(t("When Turning On") to copy(on = true), t("When Turning Off") to copy(on = false))
    is Trigger.App -> listOf(
        t("Is Opened") to copy(opened = true, closed = false), t("Is Closed") to copy(opened = false, closed = true),
        t("Is Opened or Closed") to copy(opened = true, closed = true),
    )
    is Trigger.Workout -> listOf(t("Starts") to copy(starts = true), t("Ends") to copy(starts = false))
    else -> null
}

private fun toggles(make: (Toggle) -> Action): Options<Action> =
    listOf(t("Turn on") to make(Toggle.ON), t("Turn off") to make(Toggle.OFF), t("Toggle") to make(Toggle.TOGGLE))

/** [others]: the automations this one can run. */
fun Action.options(slot: Slot, others: List<Automation>): Options<Action>? = when (this) {
    is Action.SetVolume -> if (slot != Slot.STREAM) null else listOf(
        t("Media") to copy(stream = VolumeStream.MEDIA), t("Ring") to copy(stream = VolumeStream.RING),
        t("Notification") to copy(stream = VolumeStream.NOTIFICATION), t("Alarm") to copy(stream = VolumeStream.ALARM),
    )
    is Action.SetRinger -> listOf(
        t("Normal") to copy(mode = RingerMode.NORMAL), t("Vibrate") to copy(mode = RingerMode.VIBRATE), t("Silent") to copy(mode = RingerMode.SILENT),
    )
    is Action.SetDnd -> listOf(t("Turn on") to copy(on = true), t("Turn off") to copy(on = false))
    is Action.Flashlight -> toggles { copy(mode = it) }
    is Action.RotateScreen -> listOf(
        t("Turns with the phone") to copy(way = Turn.WITH_PHONE), t("Stays upright") to copy(way = Turn.UPRIGHT), t("Stays sideways") to copy(way = Turn.SIDEWAYS),
    )
    is Action.ScreenTimeout -> listOf(15, 30, 60, 120, 300, 600, 1800).and(seconds).map { duration(it) to copy(seconds = it) } + (t("Never") to copy(seconds = 0))
    is Action.HideNotification -> listOf(t("Never") to copy(minutes = 0)) + listOf(10, 30, 60, 120, 240, 480).and(minutes).map { t("After %s", hours(it)) to copy(minutes = it) }
    is Action.Media -> listOf(
        t("Play/Pause") to copy(command = MediaCommand.PLAY_PAUSE), t("Play") to copy(command = MediaCommand.PLAY),
        t("Pause") to copy(command = MediaCommand.PAUSE), t("Next") to copy(command = MediaCommand.NEXT),
        t("Previous") to copy(command = MediaCommand.PREVIOUS),
    )
    is Action.SetRadio -> if (slot == Slot.RADIO) Radio.entries.map { it.label to copy(radio = it) } else toggles { copy(mode = it) }
    is Action.RunAutomation -> others.map { other ->
        // Two of the same name are told apart by what they do.
        val twin = others.count { it.title == other.title } > 1
        val what = other.actions.firstOrNull()?.label()?.takeIf { twin }
        // The one it runs now stays the chosen one, also under a new name.
        val known = if (other.id == automationId) name else other.title.bare()
        listOfNotNull(other.title, what).joinToString(" · ") to copy(automationId = other.id, name = known)
    }.takeIf { it.isNotEmpty() }
    is Action.SendLocation -> if (slot != Slot.MODE) null else SendVia.entries.map { it.label to copy(via = it) }
    is Action.CapturePhoto -> listOf(
        t("Front & back") to copy(front = true, back = true), t("Back camera") to copy(front = false, back = true),
        t("Front camera") to copy(front = true, back = false),
    )
    is Action.Webhook -> if (slot != Slot.METHOD) null else listOf("GET", "POST", "PUT", "DELETE").map { it to copy(method = it) }
    is Action.If -> condition.options(slot)?.map { (label, c) -> label to copy(condition = c) }
    else -> null
}

private fun <T> onOrOff(make: (Boolean) -> T): Options<T> = listOf(t("Is on") to make(true), t("Is off") to make(false))

fun Condition.options(slot: Slot): Options<Condition>? = if (slot != Slot.EVENT) null else when (this) {
    is Condition.Charging -> listOf(t("Is charging") to copy(yes = true), t("Isn't charging") to copy(yes = false))
    is Condition.DndOn -> onOrOff { copy(yes = it) }
    is Condition.BatterySaver -> onOrOff { copy(on = it) }
    is Condition.Airplane -> onOrOff { copy(on = it) }
    is Condition.DarkMode -> onOrOff { copy(on = it) }
    is Condition.InternetVia -> listOf(
        t("Wi-Fi") to copy(via = Internet.WIFI), t("Mobile data") to copy(via = Internet.MOBILE), t("No internet") to copy(via = Internet.NONE),
    )
    is Condition.BluetoothConnected -> listOf(t("Is connected") to copy(connected = true), t("Isn't connected") to copy(connected = false))
    is Condition.Headphones -> listOf(t("Are connected") to copy(connected = true), t("Aren't connected") to copy(connected = false))
    is Condition.Ringer -> listOf(
        t("Normal") to copy(mode = RingerMode.NORMAL), t("Vibrate") to copy(mode = RingerMode.VIBRATE), t("Silent") to copy(mode = RingerMode.SILENT),
    )
    is Condition.Volume -> listOf(t("Above") to copy(above = true), t("Below") to copy(above = false))
    is Condition.MusicPlaying -> listOf(t("Is playing") to copy(yes = true), t("Isn't playing") to copy(yes = false))
    is Condition.OnCall -> listOf(t("On a call") to copy(yes = true), t("Not on a call") to copy(yes = false))
    is Condition.AtPlace -> listOf(t("I'm there") to copy(there = true), t("I'm not there") to copy(there = false))
    is Condition.Locked -> listOf(t("Is locked") to copy(yes = true), t("Is unlocked") to copy(yes = false))
    is Condition.AppInFront -> listOf(t("Is in front") to copy(yes = true), t("Isn't in front") to copy(yes = false))
    is Condition.InCalendar -> listOf(
        t("Event now") to copy(day = CalendarDay.NOW, yes = true), t("No event now") to copy(day = CalendarDay.NOW, yes = false),
        t("Event today") to copy(day = CalendarDay.TODAY, yes = true), t("No event today") to copy(day = CalendarDay.TODAY, yes = false),
        t("Event tomorrow") to copy(day = CalendarDay.TOMORROW, yes = true), t("No event tomorrow") to copy(day = CalendarDay.TOMORROW, yes = false),
    )
    else -> null
}
