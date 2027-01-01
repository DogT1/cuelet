package com.tuvin.pixelautomations.editor

import android.os.Build
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.input.KeyboardType
import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.model.AppRef
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.Condition
import com.tuvin.pixelautomations.model.MenuOption
import com.tuvin.pixelautomations.model.Place
import com.tuvin.pixelautomations.model.SendMode
import com.tuvin.pixelautomations.model.SendVia
import com.tuvin.pixelautomations.model.Slot
import com.tuvin.pixelautomations.model.daysLabel
import com.tuvin.pixelautomations.model.duration
import com.tuvin.pixelautomations.setup.Clock
import com.tuvin.pixelautomations.setup.t
import com.tuvin.pixelautomations.ui.ActionRow
import com.tuvin.pixelautomations.ui.DayRow
import com.tuvin.pixelautomations.ui.InfoRow
import com.tuvin.pixelautomations.ui.InputRow
import com.tuvin.pixelautomations.ui.LateTaps
import com.tuvin.pixelautomations.ui.MenuRow
import com.tuvin.pixelautomations.ui.NoteRow
import com.tuvin.pixelautomations.ui.SliderRow
import com.tuvin.pixelautomations.ui.SwitchRow
import com.tuvin.pixelautomations.ui.TickRow
import com.tuvin.pixelautomations.ui.ValueRow

/** Where [slot] of this step is chosen, or null if that happens in its card. */
fun Action.picker(slot: Slot, onChange: (Action) -> Unit): Picker? = when {
    this is Action.OpenApp && slot == Slot.APPS -> { close -> OneApp(app, close) { onChange(copy(app = it)) } }
    this is Action.ForceStop && slot == Slot.APPS -> { close -> OneApp(app, close) { onChange(copy(app = it)) } }
    this is Action.SetAlarm && slot == Slot.TIME ->
        { close -> ClockDialog(t("Time"), hour * 60 + minute, close) { onChange(copy(hour = it / 60 % 24, minute = it % 60)) } }
    this is Action.If -> condition.picker(slot) { onChange(copy(condition = it)) }
    else -> null
}

private fun Condition.picker(slot: Slot, onChange: (Condition) -> Unit): Picker? = when {
    this is Condition.AtPlace && slot == Slot.PLACE -> { close -> PlaceSheet(t("Place"), place ?: Place.NONE, close) { onChange(copy(place = it)) } }
    this is Condition.AppInFront && slot == Slot.APPS -> { close -> OneApp(app, close) { onChange(copy(app = it)) } }
    this is Condition.InCalendar && slot == Slot.CALENDARS -> { close -> CalendarSheet(which.calendars, close) { onChange(copy(which = which.copy(calendars = it))) } }
    else -> null
}

@Composable
private fun OneApp(app: AppRef, onClose: () -> Unit, onPick: (AppRef) -> Unit) =
    AppSheet(listOf(app).filter { it.pkg.isNotBlank() }, many = false, onClose) { onPick(it.first()) }

private val percents = (0..100).toList()
internal val seconds = (1..60) + (65..300 step 5)
internal val timerLengths = ((10..60 step 5) + (90..570 step 60) + (1..20).map { it * 60 } + (25..60 step 5).map { it * 60 }).distinct().sorted()

internal fun aboutReply() = t("Answers in the same chat, through the message's own notification. It only works with the triggers “Message” and “Notification”, and a chat gets at most one reply in 5 minutes.")

internal fun aboutRinging() = t("Plays your alarm sound as loud as it gets, also when the phone is on silent, until you tap Stop or unlock the phone. After ten minutes it stops by itself.")
internal fun aboutHiding() = t("Takes away the notification that started the automation. It only works with triggers that come from one, such as “Message”, “Email” and “Notification”. When it comes back after a time, new messages in the same chat stay hidden until then too, and start no automation before that.")

/** What was typed as an address. Pasted behind the “https://” that already stands in the field, it would have that twice. */
internal fun address(typed: String) = typed.trim().replace(Regex("^https?://(?=\\w+://)"), "")

/** Everything that can be set about a step, as rows. The parameters are those of [TriggerFields]; [others] can be run. */
@Composable
fun ActionFields(
    a: Action, others: List<Automation>, missing: Map<Slot, String>, ready: Ready?, onOpen: (Slot) -> Unit, onChange: (Action) -> Unit,
) {
    /** A row for a value with a short list of choices. */
    @Composable
    fun Pick(label: String, slot: Slot) = MenuRow(label, a.options(slot, others).orEmpty(), a, t("Choose"), missing[slot], onChange)

    @Composable
    fun App(app: AppRef) = ValueRow(t("App"), app.name.ifBlank { t("Choose") }, blank = app.pkg.isBlank(), missing[Slot.APPS]) { onOpen(Slot.APPS) }

    when (a) {
        is Action.ShowNotification -> {
            InputRow(t("Title"), a.title, problem = missing[Slot.TEXT], ready = ready.at(Slot.TEXT), insert = true) { onChange(a.copy(title = it)) }
            InputRow(t("Text (optional)"), a.body, oneLine = false, insert = true) { onChange(a.copy(body = it)) }
        }
        is Action.Speak -> InputRow(t("Text to speak"), a.text, oneLine = false, problem = missing[Slot.TEXT], ready = ready.at(Slot.TEXT), insert = true) { onChange(a.copy(text = it)) }
        is Action.Vibrate -> NoteRow(t("Vibrates for half a second."))
        is Action.Ring -> {
            InputRow(t("Text (optional)"), a.text, insert = true) { onChange(a.copy(text = it)) }
            NoteRow(aboutRinging())
        }
        is Action.HideNotification -> {
            Pick(t("Comes back"), Slot.LENGTH)
            NoteRow(aboutHiding())
        }
        is Action.OpenApp -> App(a.app)
        is Action.ForceStop -> {
            App(a.app)
            NoteRow(t("With Shizuku running this happens by itself. Without it, the app's page opens and you tap Force stop."))
        }
        is Action.OpenUrl -> InputRow(t("Web address"), a.url, keyboard = KeyboardType.Uri, problem = missing[Slot.URL], ready = ready.at(Slot.URL), insert = true) { onChange(a.copy(url = address(it))) }
        is Action.CopyToClipboard -> InputRow(t("Text"), a.text, oneLine = false, problem = missing[Slot.TEXT], ready = ready.at(Slot.TEXT), insert = true) { onChange(a.copy(text = it)) }
        is Action.Webhook -> {
            Pick(t("Method"), Slot.METHOD)
            InputRow(t("Web address"), a.url, keyboard = KeyboardType.Uri, problem = missing[Slot.URL], ready = ready.at(Slot.URL), insert = true) { onChange(a.copy(url = address(it))) }
            InputRow(t("Headers"), a.headers, hint = t("One “Name: value” on each line"), oneLine = false, keyboard = KeyboardType.Email) { onChange(a.copy(headers = it)) }
            if (a.method != "GET") InputRow(t("Body (JSON)"), a.body, oneLine = false, keyboard = KeyboardType.Email, insert = true) { onChange(a.copy(body = it)) }
        }
        is Action.HomeAssistant -> {
            InputRow(t("Service"), a.service, hint = "light.turn_on", keyboard = KeyboardType.Ascii, problem = missing[Slot.SERVICE], ready = ready.at(Slot.SERVICE)) { onChange(a.copy(service = it.trim())) }
            InputRow(t("Entity"), a.entityId, hint = "light.living_room", keyboard = KeyboardType.Ascii, ready = ready.at(Slot.ENTITY)) { onChange(a.copy(entityId = it.trim())) }
            InputRow(t("Extra data JSON (optional)"), a.extraJson, hint = "{\"brightness_pct\": 40}", oneLine = false, keyboard = KeyboardType.Email, insert = true) { onChange(a.copy(extraJson = it)) }
        }
        is Action.SetVolume -> {
            Pick(t("Sound"), Slot.STREAM)
            SliderRow(t("Level"), a.percent, percents, { "$it%" }) { onChange(a.copy(percent = it)) }
        }
        is Action.SetRinger -> Pick(t("Ringer"), Slot.MODE)
        is Action.SetDnd -> {
            Pick(t("Do Not Disturb"), Slot.MODE)
            if (!a.on && Build.VERSION.SDK_INT >= 35) {
                NoteRow(t("Android lets Cuelet turn off only the Do Not Disturb that Cuelet turned on, not one from you, a schedule or another app."))
            }
        }
        is Action.Flashlight -> Pick(t("Flashlight"), Slot.MODE)
        is Action.Brightness -> SliderRow(t("Level"), a.percent, percents.drop(1), { "$it%" }) { onChange(a.copy(percent = it)) }
        is Action.RotateScreen -> Pick(t("Screen"), Slot.MODE)
        is Action.ScreenTimeout -> Pick(t("Turns off after"), Slot.LENGTH)
        is Action.Media -> Pick(t("Command"), Slot.COMMAND)
        is Action.Wait -> SliderRow(t("Length"), a.seconds, seconds, ::duration) { onChange(a.copy(seconds = it)) }
        is Action.RunAutomation -> {
            if (others.isEmpty()) NoteRow(t("No other shortcuts yet.")) else Pick(t("Shortcut"), Slot.AUTOMATION)
        }
        is Action.SendSms -> {
            InputRow(t("Phone number"), a.to, keyboard = KeyboardType.Phone, problem = missing[Slot.PHONE], ready = ready.at(Slot.PHONE)) { onChange(a.copy(to = it)) }
            ActionRow(t("Pick a contact"), Icons.Rounded.Person) { onOpen(Slot.CONTACT) }
            InputRow(
                if (a.includeLocation) t("Message (optional)") else t("Message"), a.body, oneLine = false, problem = missing[Slot.TEXT], ready = ready.at(Slot.TEXT), insert = true,
            ) { onChange(a.copy(body = it)) }
            SwitchRow(t("Append my location (Maps link)"), a.includeLocation) { onChange(a.copy(includeLocation = it)) }
            NoteRow(t("Texts silently, no unlock. SMS is text only — use Capture Photo for photos."))
        }
        is Action.Reply -> {
            InputRow(t("Message"), a.text, oneLine = false, problem = missing[Slot.TEXT], ready = ready.at(Slot.TEXT), insert = true) { onChange(a.copy(text = it)) }
            SwitchRow(t("Also in groups"), a.groups) { onChange(a.copy(groups = it)) }
            NoteRow(aboutReply())
        }
        is Action.SendLocation -> {
            Pick(t("Send via"), Slot.MODE)
            if (a.via != SendVia.TELEGRAM) {
                ActionRow(if (a.to.isBlank()) t("Pick a contact") else t("Change contact"), Icons.Rounded.Person, a.toName.ifBlank { null }) { onOpen(Slot.CONTACT) }
                // The name belongs to the number it came with.
                InputRow(t("Phone number"), a.to, keyboard = KeyboardType.Phone, problem = missing[Slot.CONTACT]) { onChange(a.copy(to = it, toName = if (it == a.to) a.toName else "")) }
            }
            if (a.via == SendVia.SMS) {
                NoteRow(t("Texts a Maps link silently — no unlock, no tap."))
            } else {
                MenuRow(
                    t("Sending"), listOf(t("Open, I tap send") to a.copy(mode = SendMode.PREFILLED), t("Auto-send") to a.copy(mode = SendMode.AUTO)), a,
                    onPick = onChange,
                )
                if (a.mode == SendMode.AUTO) {
                    NoteRow(
                        t("Auto-send taps the send button for you using the App-trigger accessibility service. It can break when the app changes its screen, and the phone must be unlocked and awake."),
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                } else {
                    NoteRow(t("Opens the chat with the Maps link ready; you tap send."))
                }
            }
            InputRow(t("Note (optional)"), a.note, insert = true) { onChange(a.copy(note = it)) }
        }
        is Action.CapturePhoto -> {
            Pick(t("Camera"), Slot.CAMERA)
            NoteRow(t("Takes photos silently in the background and saves them to your phone's photos.") + " " + t("To run without a tap, it needs the App-trigger accessibility service on."))
        }
        is Action.RecordAudio -> {
            SliderRow(t("Length"), a.seconds, (3..60).toList(), ::duration) { onChange(a.copy(seconds = it)) }
            NoteRow(t("Records from the mic and saves the file on the phone.") + " " + t("To run without a tap, it needs the App-trigger accessibility service on."))
        }
        is Action.LockScreen -> NoteRow(t("Locks the phone. Needs the App-trigger accessibility service on."))
        is Action.TakeScreenshot -> NoteRow(t("Needs the App-trigger accessibility service on."))
        is Action.SetAlarm -> {
            ValueRow(t("Time"), Clock.text(a.hour, a.minute)) { onOpen(Slot.TIME) }
            InputRow(t("Label (optional)"), a.label, insert = true) { onChange(a.copy(label = it)) }
        }
        is Action.StartTimer -> {
            SliderRow(t("Length"), a.seconds, timerLengths, ::duration) { onChange(a.copy(seconds = it)) }
            InputRow(t("Label (optional)"), a.label, insert = true) { onChange(a.copy(label = it)) }
        }
        is Action.If -> ConditionFields(a.condition, missing, ready, onOpen) { onChange(a.copy(condition = it)) }
        is Action.ChooseFromMenu -> {
            InputRow(t("Question"), a.prompt, hint = t("Heading out?")) { onChange(a.copy(prompt = it)) }
            a.options.forEachIndexed { i, o ->
                InputRow(
                    t("Button %d", i + 1), o.label, problem = t("Type the button's name").takeIf { o.label.isBlank() },
                    ready = ready.at(Slot.CHOICES).takeIf { i == a.options.indexOfFirst { it.label.isBlank() }.coerceAtLeast(0) },
                ) { label -> onChange(a.copy(options = a.options.mapIndexed { j, x -> if (j == i) x.copy(label = label) else x })) }
            }
            if (a.options.size < 3) {
                ActionRow(t("Add Button"), Icons.Rounded.Add) {
                    LateTaps.ignore(300) // its name comes to the same place
                    onChange(a.copy(options = a.options + MenuOption(t("Option %d", a.options.size + 1))))
                }
            }
            if (a.options.size > 1) {
                // Its steps go with it, so the row says which one, and Undo brings both back.
                ActionRow(t("Remove “%s”", a.options.last().label), danger = true) {
                    LateTaps.ignore(300)
                    onChange(a.copy(options = a.options.dropLast(1)))
                }
            }
            NoteRow(t("Shows a notification with up to 3 buttons (Android's limit). The chosen one runs, then the actions below."))
        }
        is Action.SetRadio -> {
            Pick(t("Switch"), Slot.RADIO)
            Pick(t("Mode"), Slot.MODE)
            NoteRow(t("With Shizuku running this switches by itself. Without it, the switch opens for you to tap."))
        }
    }
}

/** What to allow for the list of devices. The one that was chosen before counts without it, too. */
fun toPickOne(c: Condition.BluetoothConnected): String =
    if (c.device == null) t("Allow Nearby devices to pick a device. Until then, any device counts.") else t("Allow Nearby devices to pick from your paired devices.")

@Composable
private fun ConditionFields(c: Condition, missing: Map<Slot, String>, ready: Ready?, onOpen: (Slot) -> Unit, onChange: (Condition) -> Unit) {
    val entry = conditionCatalog().of(c)
    ValueRow(t("Condition"), entry.name) { onOpen(Slot.CONDITION) }
    c.options(Slot.EVENT)?.let { MenuRow(entry.name, it, c, onPick = onChange) }
    when (c) {
        is Condition.BatteryAbove -> SliderRow(t("Level"), c.percent, percents, { "$it%" }) { onChange(c.copy(percent = it)) }
        is Condition.BatteryBelow -> SliderRow(t("Level"), c.percent, percents, { "$it%" }) { onChange(c.copy(percent = it)) }
        is Condition.Volume -> SliderRow(t("Level"), c.percent, percents, { "$it%" }) { onChange(c.copy(percent = it)) }
        is Condition.Chance -> SliderRow(t("Chance"), c.percent, percents, { "$it%" }) { onChange(c.copy(percent = it)) }
        is Condition.WifiIs -> {
            InputRow(t("Network name"), c.ssid, keyboard = KeyboardType.Email, problem = missing[Slot.NETWORK], ready = ready.at(Slot.NETWORK)) { onChange(c.copy(ssid = it)) }
            val here = currentNetwork()
            if (here != null && here != c.ssid) ActionRow(t("Use “%s”, the network you're on", here)) {
                LateTaps.ignore() // the next step comes to the same place
                onChange(c.copy(ssid = here))
            }
        }
        is Condition.TimeBetween -> {
            TimeRow(t("From"), c.window.fromMinute) { onChange(c.copy(window = c.window.copy(fromMinute = it))) }
            TimeRow(t("To"), c.window.toMinute) { onChange(c.copy(window = c.window.copy(toMinute = it))) }
        }
        is Condition.Weekday -> {
            InfoRow(t("Days"), if (c.days.isEmpty()) "" else daysLabel(c.days))
            DayRow(c.days, every = (1..7).toSet()) { onChange(c.copy(days = it)) }
            Missing(missing[Slot.DAYS])
        }
        is Condition.BluetoothConnected -> {
            val paired = pairedDevices(onAsk = toPickOne(c)) ?: return
            TickRow(t("Any device"), c.device == null) { onChange(c.copy(device = null)) }
            (listOfNotNull(c.device) + paired).distinctBy { it.address }.forEach { d ->
                TickRow(d.name, c.device?.address == d.address, twinNote(d, paired)) { onChange(c.copy(device = d)) }
            }
        }
        is Condition.AtPlace -> PlaceRow(t("Place"), c.place, missing[Slot.PLACE]) { onOpen(Slot.PLACE) }
        is Condition.AppInFront -> {
            ValueRow(t("App"), c.app.name.ifBlank { t("Choose") }, blank = c.app.pkg.isBlank(), missing[Slot.APPS]) { onOpen(Slot.APPS) }
            NoteRow(t("Needs the App-trigger accessibility service on."))
        }
        is Condition.InCalendar -> EventRows(c.which, ready, onOpen, { about(c) }, asks = true) { onChange(c.copy(which = it)) }
        else -> {}
    }
}
