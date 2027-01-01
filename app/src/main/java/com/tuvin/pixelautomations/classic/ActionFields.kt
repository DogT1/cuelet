package com.tuvin.pixelautomations.classic

import android.os.Build
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.tuvin.pixelautomations.editor.about
import com.tuvin.pixelautomations.editor.address
import com.tuvin.pixelautomations.editor.currentNetwork
import com.tuvin.pixelautomations.editor.options
import com.tuvin.pixelautomations.editor.rememberContactPicker
import com.tuvin.pixelautomations.editor.seconds
import com.tuvin.pixelautomations.editor.timerLengths
import com.tuvin.pixelautomations.editor.toPickOne
import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.model.AppRef
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.Condition
import com.tuvin.pixelautomations.model.Place
import com.tuvin.pixelautomations.model.SendMode
import com.tuvin.pixelautomations.model.SendVia
import com.tuvin.pixelautomations.model.Slot
import com.tuvin.pixelautomations.model.duration
import com.tuvin.pixelautomations.setup.I18n
import com.tuvin.pixelautomations.setup.apart
import com.tuvin.pixelautomations.editor.aboutHiding
import com.tuvin.pixelautomations.editor.aboutReply
import com.tuvin.pixelautomations.editor.aboutRinging
import com.tuvin.pixelautomations.setup.t
import kotlin.reflect.KClass

/** Everything that can be set about a step, apart from its branches, the buttons of a menu and the condition of an If. [others]: those it can run. */
@Composable
fun ActionFields(a: Action, others: List<Automation>, onChange: (Action) -> Unit) {
    @Composable
    fun Pick(slot: Slot) = Chips(a.options(slot, others).orEmpty(), a, onChange)

    when (a) {
        is Action.ShowNotification -> {
            Field(t("Title"), a.title, insert = true) { onChange(a.copy(title = it)) }
            Field(t("Text (optional)"), a.body, oneLine = false, insert = true) { onChange(a.copy(body = it)) }
        }
        is Action.Speak -> Field(t("Text to speak"), a.text, oneLine = false, insert = true) { onChange(a.copy(text = it)) }
        is Action.Vibrate -> Small(t("Vibrates for half a second."))
        is Action.Ring -> {
            Field(t("Text (optional)"), a.text, insert = true) { onChange(a.copy(text = it)) }
            Small(aboutRinging())
        }
        is Action.HideNotification -> {
            Label(t("Comes back"))
            Pick(Slot.LENGTH)
            Small(aboutHiding())
        }
        is Action.OpenApp -> OneApp(a.app) { onChange(a.copy(app = it)) }
        is Action.ForceStop -> {
            OneApp(a.app) { onChange(a.copy(app = it)) }
            Small(t("With Shizuku running this happens by itself. Without it, the app's page opens and you tap Force stop."))
        }
        is Action.OpenUrl -> Field(t("Web address"), a.url, keyboard = KeyboardType.Uri, insert = true) { onChange(a.copy(url = address(it))) }
        is Action.CopyToClipboard -> Field(t("Text"), a.text, oneLine = false, insert = true) { onChange(a.copy(text = it)) }
        is Action.Webhook -> {
            Pick(Slot.METHOD)
            Field(t("Web address"), a.url, keyboard = KeyboardType.Uri, insert = true) { onChange(a.copy(url = address(it))) }
            Field(t("Headers"), a.headers, hint = t("One “Name: value” on each line"), oneLine = false, keyboard = KeyboardType.Email) { onChange(a.copy(headers = it)) }
            if (a.method != "GET") Field(t("Body (JSON)"), a.body, oneLine = false, keyboard = KeyboardType.Email, insert = true) { onChange(a.copy(body = it)) }
        }
        is Action.HomeAssistant -> {
            Field(t("Service"), a.service, hint = "light.turn_on", keyboard = KeyboardType.Ascii) { onChange(a.copy(service = it.trim())) }
            Field(t("Entity"), a.entityId, hint = "light.living_room", keyboard = KeyboardType.Ascii) { onChange(a.copy(entityId = it.trim())) }
            Field(t("Extra data JSON (optional)"), a.extraJson, hint = "{\"brightness_pct\": 40}", oneLine = false, keyboard = KeyboardType.Email, insert = true) { onChange(a.copy(extraJson = it)) }
        }
        is Action.SetVolume -> {
            Pick(Slot.STREAM)
            Percent(t("Level"), a.percent) { onChange(a.copy(percent = it)) }
        }
        is Action.SetRinger -> Pick(Slot.MODE)
        is Action.SetDnd -> {
            Pick(Slot.MODE)
            if (!a.on && Build.VERSION.SDK_INT >= 35) {
                Small(t("Android lets Cuelet turn off only the Do Not Disturb that Cuelet turned on, not one from you, a schedule or another app."))
            }
        }
        is Action.Flashlight -> Pick(Slot.MODE)
        is Action.Brightness -> Percent(t("Level"), a.percent, from = 1) { onChange(a.copy(percent = it)) }
        is Action.RotateScreen -> Pick(Slot.MODE)
        is Action.ScreenTimeout -> {
            Label(t("Turns off after"))
            Pick(Slot.LENGTH)
        }
        is Action.Media -> Pick(Slot.COMMAND)
        is Action.Wait -> Amount(t("Length"), a.seconds, seconds, ::duration) { onChange(a.copy(seconds = it)) }
        is Action.RunAutomation -> if (others.isEmpty()) Small(t("No other shortcuts yet.")) else Pick(Slot.AUTOMATION)
        is Action.SendSms -> {
            Field(t("Phone number"), a.to, keyboard = KeyboardType.Phone) { onChange(a.copy(to = it)) }
            ContactButton(t("Pick a contact")) { number, _ -> onChange(a.copy(to = number)) }
            Field(if (a.includeLocation) t("Message (optional)") else t("Message"), a.body, oneLine = false, insert = true) { onChange(a.copy(body = it)) }
            Check(t("Append my location (Maps link)"), a.includeLocation) { onChange(a.copy(includeLocation = it)) }
            Small(t("Texts silently, no unlock. SMS is text only — use Capture Photo for photos."))
        }
        is Action.Reply -> {
            Field(t("Message"), a.text, oneLine = false, insert = true) { onChange(a.copy(text = it)) }
            Check(t("Also in groups"), a.groups) { onChange(a.copy(groups = it)) }
            Small(aboutReply())
        }
        is Action.SendLocation -> {
            Label(t("Send via"))
            Pick(Slot.MODE)
            // Telegram's own list asks which chat it goes to.
            if (a.via != SendVia.TELEGRAM) {
                ContactButton(if (a.to.isBlank()) t("Pick a contact") else t("Change contact")) { number, name -> onChange(a.copy(to = number, toName = name)) }
                if (a.toName.isNotBlank()) Text(apart(a.toName), style = MaterialTheme.typography.bodyMedium)
                // The name belongs to the number it came with.
                Field(t("Phone number"), a.to, keyboard = KeyboardType.Phone) { onChange(a.copy(to = it, toName = if (it == a.to) a.toName else "")) }
            }
            if (a.via == SendVia.SMS) {
                Small(t("Texts a Maps link silently — no unlock, no tap."))
            } else {
                Chips(listOf(t("Open, I tap send") to SendMode.PREFILLED, t("Auto-send") to SendMode.AUTO), a.mode) { onChange(a.copy(mode = it)) }
                if (a.mode == SendMode.AUTO) {
                    Wrong(t("Auto-send taps the send button for you using the App-trigger accessibility service. It can break when the app changes its screen, and the phone must be unlocked and awake."))
                } else {
                    Small(t("Opens the chat with the Maps link ready; you tap send."))
                }
            }
            Field(t("Note (optional)"), a.note, insert = true) { onChange(a.copy(note = it)) }
        }
        is Action.CapturePhoto -> {
            Check(t("Front camera"), a.front) { onChange(a.copy(front = it)) }
            Check(t("Back camera"), a.back) { onChange(a.copy(back = it)) }
            Small(t("Takes photos silently in the background and saves them to your phone's photos.") + " " + t("To run without a tap, it needs the App-trigger accessibility service on."))
        }
        is Action.RecordAudio -> {
            Amount(t("Length"), a.seconds, (3..60).toList(), ::duration) { onChange(a.copy(seconds = it)) }
            Small(t("Records from the mic and saves the file on the phone.") + " " + t("To run without a tap, it needs the App-trigger accessibility service on."))
        }
        is Action.LockScreen -> Small(t("Locks the phone. Needs the App-trigger accessibility service on."))
        is Action.TakeScreenshot -> Small(t("Needs the App-trigger accessibility service on."))
        is Action.SetAlarm -> {
            TimeField(t("Time"), a.hour * 60 + a.minute) { onChange(a.copy(hour = it / 60, minute = it % 60)) }
            Field(t("Label (optional)"), a.label, insert = true) { onChange(a.copy(label = it)) }
        }
        is Action.StartTimer -> {
            Amount(t("Length"), a.seconds, timerLengths, ::duration) { onChange(a.copy(seconds = it)) }
            Field(t("Label (optional)"), a.label, insert = true) { onChange(a.copy(label = it)) }
        }
        is Action.SetRadio -> {
            Pick(Slot.RADIO)
            Pick(Slot.MODE)
            Small(t("With Shizuku running this switches by itself. Without it, the switch opens for you to tap."))
        }
        is Action.If -> {}
        is Action.ChooseFromMenu -> Field(t("Question"), a.prompt, hint = t("Heading out?")) { onChange(a.copy(prompt = it)) }
    }
}

/** The condition's name, on a button that opens the list of all, and what can be set about it. [seen]: what was set about each kind comes back with it. */
@Composable
fun ConditionFields(c: Condition, seen: MutableMap<KClass<out Condition>, Condition>, onChange: (Condition) -> Unit) {
    var picking by rememberSaveable { mutableStateOf(false) }
    val groups = remember(I18n.setting) { conditionGroups() }
    val entry = groups.of(c)
    OutlinedButton({ picking = true }) {
        Icon(entry.icon, null)
        Text(entry.name, Modifier.weight(1f, fill = false).padding(start = 8.dp))
        Icon(Icons.Filled.ExpandMore, null)
    }
    SideEffect { seen[c::class] = c }
    if (picking) EntrySheet(t("Pick a condition"), groups, entry, onClose = { picking = false }, onPick = { onChange(seen[it::class] ?: it) })

    c.options(Slot.EVENT)?.let { Chips(it, c, onChange) }
    when (c) {
        is Condition.BatteryAbove -> Percent(t("Level"), c.percent) { onChange(c.copy(percent = it)) }
        is Condition.BatteryBelow -> Percent(t("Level"), c.percent) { onChange(c.copy(percent = it)) }
        is Condition.Volume -> Percent(t("Level"), c.percent) { onChange(c.copy(percent = it)) }
        is Condition.Chance -> Percent(t("Chance"), c.percent) { onChange(c.copy(percent = it)) }
        is Condition.WifiIs -> {
            Field(t("Network name"), c.ssid, keyboard = KeyboardType.Email) { onChange(c.copy(ssid = it)) }
            val here = currentNetwork()
            if (here != null && here != c.ssid) OutlinedButton({ onChange(c.copy(ssid = here)) }) { Text(t("Use “%s”, the network you're on", here)) }
        }
        is Condition.TimeBetween -> Hours(c.window) { onChange(c.copy(window = it)) }
        is Condition.Weekday -> Days(c.days) { onChange(c.copy(days = it)) }
        is Condition.BluetoothConnected -> Devices(listOfNotNull(c.device), toPickOne(c)) { all ->
            Chips(listOf(t("Any device") to null) + all.map { deviceName(it, all) to it.address }, c.device?.address) { address ->
                onChange(c.copy(device = all.firstOrNull { it.address == address }))
            }
        }
        is Condition.AtPlace -> PlacePicker(t("Place"), c.place ?: Place.NONE) { onChange(c.copy(place = it)) }
        is Condition.AppInFront -> {
            OneApp(c.app) { onChange(c.copy(app = it)) }
            Small(t("Needs the App-trigger accessibility service on."))
        }
        is Condition.InCalendar -> Events(c.which, { about(c) }, asks = true) { onChange(c.copy(which = it)) }
        else -> {}
    }
}

@Composable
private fun Percent(label: String, percent: Int, from: Int = 0, onChange: (Int) -> Unit) = Amount(label, percent, (from..100).toList(), { "$it%" }, onChange = onChange)

@Composable
private fun OneApp(app: AppRef, onPick: (AppRef) -> Unit) {
    if (app.pkg.isNotBlank()) Text(t("App: %s", app.name), style = MaterialTheme.typography.bodyMedium)
    AppPicker(listOf(app).filter { it.pkg.isNotBlank() }, many = false) { onPick(it.first()) }
}

@Composable
private fun ContactButton(text: String, onPick: (number: String, name: String) -> Unit) = OutlinedButton(rememberContactPicker(onPick)) {
    Icon(Icons.Filled.Person, null)
    Text(text)
}
