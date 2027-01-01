package com.tuvin.pixelautomations.classic

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.tuvin.pixelautomations.editor.SunSearch
import com.tuvin.pixelautomations.editor.about
import com.tuvin.pixelautomations.editor.aboutCalendars
import com.tuvin.pixelautomations.editor.aboutCalls
import com.tuvin.pixelautomations.editor.aboutIntervals
import com.tuvin.pixelautomations.editor.aboutNotifications
import com.tuvin.pixelautomations.editor.appLabel
import com.tuvin.pixelautomations.editor.asksForAllDay
import com.tuvin.pixelautomations.editor.choices
import com.tuvin.pixelautomations.editor.picking
import com.tuvin.pixelautomations.editor.currentNetwork
import com.tuvin.pixelautomations.editor.options
import com.tuvin.pixelautomations.editor.paired
import com.tuvin.pixelautomations.editor.sunPlace
import com.tuvin.pixelautomations.editor.textApp
import com.tuvin.pixelautomations.editor.twinNote
import com.tuvin.pixelautomations.editor.week
import com.tuvin.pixelautomations.model.Apps
import com.tuvin.pixelautomations.model.BtDevice
import com.tuvin.pixelautomations.model.CalendarEvent
import com.tuvin.pixelautomations.model.EventFilter
import com.tuvin.pixelautomations.model.Slot
import com.tuvin.pixelautomations.model.TimeWindow
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.model.workoutName
import com.tuvin.pixelautomations.model.workoutTypes
import com.tuvin.pixelautomations.setup.apart
import com.tuvin.pixelautomations.setup.t
import com.tuvin.pixelautomations.triggers.Agenda

/**
 * Everything that can be set about a trigger. [before]: those it was before, the last one at the end. What a choice hides comes back with
 * the other one. [once]: it only runs once. [sun]: the search for the place of sunrise and sunset.
 */
@Composable
fun TriggerFields(trigger: Trigger, before: List<Trigger>, once: Boolean, sun: SunSearch, onChange: (Trigger) -> Unit) {
    val hours = before.mapNotNull { (it as? Trigger.Arrive)?.window ?: (it as? Trigger.Leave)?.window ?: (it as? Trigger.Every)?.window }.lastOrNull()
    // An app may count when it is opened and when it is closed, so it has boxes to tick instead.
    if (trigger !is Trigger.App) trigger.options(Slot.EVENT)?.let { choices ->
        Choices(choices, trigger) { new ->
            val last = before.filterIsInstance<Trigger.TimeOfDay>().lastOrNull { it.solar != null }
            onChange(if (new is Trigger.TimeOfDay && new.solar != null && last != null) new.copy(offsetMinutes = last.offsetMinutes, lat = last.lat, lng = last.lng) else new)
        }
    }
    when (trigger) {
        is Trigger.TimeOfDay -> {
            if (trigger.solar == null) {
                TimeField(t("Time"), trigger.hour * 60 + trigger.minute) { onChange(trigger.copy(hour = it / 60, minute = it % 60)) }
            } else {
                Chips(trigger.options(Slot.BEFORE).orEmpty(), trigger, onChange)
                val (state, search) = sunPlace(trigger, sun)
                Small(state)
                OutlinedButton(search) { Text(if (trigger.lat == null) t("Use current location") else t("Update location")) }
            }
            Repeat(trigger.days, once) { onChange(trigger.copy(days = it)) }
        }
        is Trigger.Every -> {
            Label(t("Every"))
            Chips(trigger.options(Slot.LENGTH).orEmpty(), trigger, onChange)
            Window(trigger.window, hours) { onChange(trigger.copy(window = it)) }
            Repeat(trigger.days, once) { onChange(trigger.copy(days = it)) }
            Small(aboutIntervals())
        }
        is Trigger.Arrive -> {
            PlacePicker(t("Location"), trigger.place) { onChange(trigger.copy(place = it)) }
            Window(trigger.window, hours) { onChange(trigger.copy(window = it)) }
        }
        is Trigger.Leave -> {
            PlacePicker(t("Location"), trigger.place) { onChange(trigger.copy(place = it)) }
            Window(trigger.window, hours) { onChange(trigger.copy(window = it)) }
        }
        is Trigger.BeforeCommute -> {
            Small(t("Android can't predict when you leave, so set the time you usually go."))
            PlacePicker(t("From (usually Home)"), trigger.origin) { onChange(trigger.copy(origin = it)) }
            PlacePicker(t("To (usually Work)"), trigger.destination) { onChange(trigger.copy(destination = it)) }
            TimeField(t("I usually leave at"), trigger.departHour * 60 + trigger.departMinute) { onChange(trigger.copy(departHour = it / 60, departMinute = it % 60)) }
            Chips(trigger.options(Slot.BEFORE).orEmpty(), trigger, onChange)
            Repeat(trigger.days, once) { onChange(trigger.copy(days = it)) }
        }
        is Trigger.Email -> {
            People(t("Sender"), trigger.senders) { onChange(trigger.copy(senders = it)) }
            Field(t("Subject contains"), trigger.subjectContains, hint = t("Anything")) { onChange(trigger.copy(subjectContains = it)) }
            Inboxes(listOf(Apps.GMAIL, Apps.OUTLOOK), trigger.apps) { onChange(trigger.copy(apps = it)) }
        }
        is Trigger.Message -> {
            People(t("Sender"), trigger.senders) { onChange(trigger.copy(senders = it)) }
            Field(t("Message contains"), trigger.contains, hint = t("Anything")) { onChange(trigger.copy(contains = it)) }
            Inboxes(listOf(textApp(LocalContext.current), Apps.WHATSAPP, Apps.TELEGRAM), trigger.apps) { onChange(trigger.copy(apps = it)) }
        }
        is Trigger.Call -> {
            if (trigger.event.named) People(t("Caller"), trigger.callers) { onChange(trigger.copy(callers = it)) }
            Small(aboutCalls(trigger.event))
        }
        is Trigger.Alarm -> Small(t("Any alarm in the Clock app."))
        is Trigger.Sleep -> {
            Label(t("Bedtime hours"))
            Hours(trigger.hours) { onChange(trigger.copy(hours = it)) }
            Small(t("Runs when Bedtime mode (or any Mode / Do Not Disturb) turns on or off within these hours. Android doesn't tell apps which Mode it was."))
        }
        is Trigger.Focus -> Small(t("Do Not Disturb or any Mode. Android doesn't tell apps which Mode it was."))
        is Trigger.Transaction -> {
            Field(t("Merchant contains"), trigger.merchantContains, hint = t("Any payment")) { onChange(trigger.copy(merchantContains = it)) }
            Small(t("Google Wallet payment notifications."))
        }
        is Trigger.SoundRecognition -> {
            Words(t("Sound word"), trigger.sounds, none = t("Any sound"), KeyboardType.Text) { onChange(trigger.copy(sounds = it)) }
            Small(t("Uses Android's Sound Notifications app (turn it on in Accessibility). Type the word as its alerts show it in your phone's language, e.g. “doorbell” or “פעמון”."))
        }
        is Trigger.App -> {
            // One of the two has to stay ticked.
            Check(t("Is Opened"), trigger.opened) { if (it || trigger.closed) onChange(trigger.copy(opened = it)) }
            Check(t("Is Closed"), trigger.closed) { if (it || trigger.opened) onChange(trigger.copy(closed = it)) }
            Small(t("Opened includes switching to the app; closed includes switching away, as on iPhone."))
            AppPicker(trigger.apps, many = true) { onChange(trigger.copy(apps = it)) }
        }
        is Trigger.Notification -> {
            Field(t("Notification contains"), trigger.contains, hint = t(if (trigger.any) "Required" else "Anything")) { onChange(trigger.copy(contains = it)) }
            Small(aboutNotifications())
            Check(t("Any app"), trigger.any) { onChange(trigger.copy(any = it)) }
            if (!trigger.any) AppPicker(trigger.apps, many = true) { onChange(trigger.copy(apps = it)) }
        }
        is Trigger.Nfc -> NfcPicker(trigger, onChange)
        is Trigger.Workout -> {
            Label(t("Workout type"))
            Picks(workoutTypes.map { t(workoutName(it)) to it }, trigger.types) { onChange(trigger.copy(types = it)) }
            if (trigger.types.isEmpty()) Small(t("Any workout"))
            Small(t("Needs the Cuelet app on your Galaxy Watch (installed from the PC)."))
        }
        is Trigger.Calendar -> {
            if (trigger.event == CalendarEvent.BEFORE) {
                Label(t("How long before"))
                Chips(trigger.options(Slot.BEFORE).orEmpty(), trigger, onChange)
            }
            Events(trigger.which, { about(trigger) }) { onChange(trigger.copy(which = it)) }
        }
        is Trigger.BatteryLevel ->
            Amount(t("Level"), trigger.percent, (1..99).toList(), { "$it%" }, MaterialTheme.typography.headlineSmall) { onChange(trigger.copy(percent = it)) }
        is Trigger.Bluetooth -> {
            Label(t("Device"))
            Devices(trigger.devices, t("Allow Nearby devices to pick from your paired devices.")) { all ->
                val on = trigger.devices.map { it.address }
                Picks(all.map { deviceName(it, all) to it.address }, on) { picked -> onChange(trigger.copy(devices = all.filter { it.address in picked })) }
                if (on.isEmpty()) Small(t("Any device"))
            }
        }
        is Trigger.WiFi -> {
            Label(t("Network"))
            Words(t("Network name"), trigger.networks, none = t("Any network"), KeyboardType.Email) { onChange(trigger.copy(networks = it)) }
            val here = currentNetwork()
            if (here != null && here !in trigger.networks) {
                // In front, because the last one may still be typed.
                OutlinedButton({ onChange(trigger.copy(networks = listOf(here) + trigger.networks)) }) { Text(t("Add “%s”, the network you're on", here)) }
            }
        }
        is Trigger.Charger, is Trigger.LowPowerMode, is Trigger.AirplaneMode, is Trigger.Headphones, is Trigger.AndroidAuto, is Trigger.Manual -> {}
    }
}

@Composable
private fun Repeat(days: Set<Int>, once: Boolean, onChange: (Set<Int>) -> Unit) {
    Label(t("Repeat"))
    Days(days, onChange)
    if (days.isEmpty() && !once) Small(t("No days picked: runs every day"))
}

@Composable
private fun Window(window: TimeWindow?, last: TimeWindow?, onChange: (TimeWindow?) -> Unit) {
    Choices(listOf(t("Any Time") to null, t("Time Range") to (window ?: last ?: TimeWindow(8 * 60, 20 * 60))), window, onChange)
    if (window != null) Hours(window, onChange)
}

@Composable
fun Hours(window: TimeWindow, onChange: (TimeWindow) -> Unit) {
    TimeField(t("From"), window.fromMinute) { onChange(window.copy(fromMinute = it)) }
    TimeField(t("To"), window.toMinute) { onChange(window.copy(toMinute = it)) }
}

@Composable
private fun People(label: String, names: List<String>, onChange: (List<String>) -> Unit) {
    fun read(text: String) = text.split(',').map(String::trim).filter(String::isNotEmpty)
    var typed by remember { mutableStateOf(names.joinToString()) } // as it is, a last comma too
    Field(label, typed, hint = t("Anyone, or names with commas between them"), keyboard = KeyboardType.Email) { typed = it; onChange(read(it)) }
}

@Composable
private fun Inboxes(offered: List<String>, chosen: List<String>, onChange: (List<String>) -> Unit) {
    val ctx = LocalContext.current
    Label(t("Apps"))
    Picks((offered + chosen).distinct().map { appLabel(ctx, it) to it }, chosen, onChange)
}

/** A list of words with a field for the next one. What stands in the field counts already, as the last of the [words]: Add only makes room for another. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Words(label: String, words: List<String>, none: String, keyboard: KeyboardType, onChange: (List<String>) -> Unit) {
    var typed by remember { mutableStateOf("") }
    var counts by remember { mutableStateOf(false) }
    val added = if (counts) words.dropLast(1) else words
    val rest = words.drop(added.size)
    fun next() { typed = ""; counts = false }
    if (added.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        added.forEach { word ->
            InputChip(
                true, { onChange(added - word + rest) }, { Text(apart(word)) }, Modifier.semantics { contentDescription = t("Remove %s", word); role = Role.Button },
                trailingIcon = { Icon(Icons.Filled.Close, null, Modifier.size(InputChipDefaults.IconSize)) },
            )
        }
    }
    if (words.isEmpty()) Small(none)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Field(label, typed, Modifier.weight(1f), keyboard = keyboard, onEnter = ::next) {
            val word = it.trim()
            typed = it
            counts = word.isNotEmpty() && word !in added
            onChange(if (counts) added + word else added)
        }
        TextButton(::next, enabled = typed.isNotBlank()) { Text(t("Add")) }
    }
}

/** Which events count, for an If if it [asks]. [says]: the line below that, about what comes next. */
@Composable
fun Events(which: EventFilter, says: Agenda.() -> String, asks: Boolean = false, onChange: (EventFilter) -> Unit) {
    val week = week()
    val choices = week.choices(which.calendars)
    val picking = picking(which, asks, onChange)
    Field(t("Title or place contains"), which.contains, hint = t("Anything"), onChange = picking.word)
    Label(t("Calendars"))
    Picks(choices.map { listOfNotNull(it.ref.name, it.account).joinToString(" · ") to it.ref }, choices.filter { it.chosen }.map { it.ref }) { onChange(which.copy(calendars = it)) }
    if (which.calendars.isEmpty()) Small(t("My calendars") + ": " + t("Those you can add events to"))
    if (week.asksForAllDay(which)) Check(t("All-day and free events"), which.allDay, onChange = picking.allDay)
    val line = if (week.ask != null) t("Allow Calendar to see which event comes next.") else week.agenda?.says() ?: week.says
    Small(line)
    if (week.ask != null) OutlinedButton(week.ask) { Text(t("Allow")) } else if (aboutCalendars() !in line) Small(aboutCalendars())
}

/** Lets [pick] show the paired Bluetooth devices and those that are [chosen]. [onAsk]: what to say while the permission to see them is missing. */
@Composable
fun Devices(chosen: List<BtDevice>, onAsk: String, pick: @Composable (List<BtDevice>) -> Unit) {
    val paired = paired()
    val devices = paired.devices
    if (devices == null) {
        chosen.forEach { Text(apart(deviceName(it, chosen))) }
        Small(onAsk)
        OutlinedButton(paired.ask) { Text(t("Allow")) }
        return
    }
    if (!paired.on) Small(t("Turn on Bluetooth to see your devices."))
    pick((devices + chosen).distinctBy { it.address })
}

/** Two devices of the same name are told apart by the end of their address. */
fun deviceName(device: BtDevice, all: List<BtDevice>): String = listOfNotNull(device.name, twinNote(device, all)).joinToString(" · ")
