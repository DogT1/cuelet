package com.tuvin.pixelautomations.editor

import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.BluetoothManager
import android.content.Context
import android.net.wifi.WifiManager
import android.nfc.NdefMessage
import android.nfc.NdefRecord
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.Ndef
import android.nfc.tech.NdefFormatable
import android.os.Handler
import android.os.Looper
import android.provider.Telephony
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Nfc
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import com.tuvin.pixelautomations.model.AppRef
import com.tuvin.pixelautomations.model.Apps
import com.tuvin.pixelautomations.model.BtDevice
import com.tuvin.pixelautomations.model.CalendarEvent
import com.tuvin.pixelautomations.model.CallEvent
import com.tuvin.pixelautomations.model.Place
import com.tuvin.pixelautomations.model.Slot
import com.tuvin.pixelautomations.model.TimeWindow
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.model.daysLabel
import com.tuvin.pixelautomations.model.workoutName
import com.tuvin.pixelautomations.model.workoutTypes
import com.tuvin.pixelautomations.setup.Clock
import com.tuvin.pixelautomations.setup.Permissions
import com.tuvin.pixelautomations.setup.numbers
import com.tuvin.pixelautomations.setup.t
import com.tuvin.pixelautomations.triggers.Locations
import com.tuvin.pixelautomations.triggers.NfcTrigger
import com.tuvin.pixelautomations.triggers.WifiTrigger
import com.tuvin.pixelautomations.ui.ActionRow
import com.tuvin.pixelautomations.ui.CardRow
import com.tuvin.pixelautomations.ui.DayRow
import com.tuvin.pixelautomations.ui.EntryRow
import com.tuvin.pixelautomations.ui.InfoRow
import com.tuvin.pixelautomations.ui.InputRow
import com.tuvin.pixelautomations.ui.LateTaps
import com.tuvin.pixelautomations.ui.ListInputRow
import com.tuvin.pixelautomations.ui.MenuRow
import com.tuvin.pixelautomations.ui.NoteRow
import com.tuvin.pixelautomations.ui.Sheet
import com.tuvin.pixelautomations.ui.SliderRow
import com.tuvin.pixelautomations.ui.SwitchRow
import com.tuvin.pixelautomations.ui.TickRow
import com.tuvin.pixelautomations.ui.ValueRow
import java.util.Locale

/** A page or a dialog on which a value is chosen; `close` takes it away. */
typealias Picker = @Composable (close: () -> Unit) -> Unit

/** Where [slot] of this trigger is chosen, or null if that happens in its card. */
fun Trigger.picker(slot: Slot, onChange: (Trigger) -> Unit): Picker? = when {
    this is Trigger.TimeOfDay && slot == Slot.TIME ->
        { close -> ClockDialog(t("Time"), hour * 60 + minute, close) { onChange(copy(hour = it / 60 % 24, minute = it % 60)) } }
    this is Trigger.Arrive && slot == Slot.PLACE -> { close -> PlaceSheet(t("Arrive"), place, close) { onChange(copy(place = it)) } }
    this is Trigger.Leave && slot == Slot.PLACE -> { close -> PlaceSheet(t("Leave"), place, close) { onChange(copy(place = it)) } }
    this is Trigger.BeforeCommute && slot == Slot.TIME ->
        { close -> ClockDialog(t("I usually leave at"), departHour * 60 + departMinute, close) { onChange(copy(departHour = it / 60 % 24, departMinute = it % 60)) } }
    this is Trigger.BeforeCommute && slot == Slot.PLACE ->
        { close -> PlaceSheet(t("From (usually Home)"), origin, close) { onChange(copy(origin = it)) } }
    this is Trigger.BeforeCommute && slot == Slot.DESTINATION ->
        { close -> PlaceSheet(t("To (usually Work)"), destination, close) { onChange(copy(destination = it)) } }
    this is Trigger.App && slot == Slot.APPS -> { close -> AppSheet(apps, many = true, close) { onChange(copy(apps = it)) } }
    this is Trigger.Notification && slot == Slot.APPS -> { close -> AppSheet(apps, many = true, close) { onChange(copy(apps = it, any = false)) } }
    this is Trigger.Workout && slot == Slot.WORKOUT -> { close -> WorkoutSheet(types, close) { onChange(copy(types = it)) } }
    this is Trigger.Calendar && slot == Slot.CALENDARS -> { close -> CalendarSheet(which.calendars, close) { onChange(copy(which = which.copy(calendars = it))) } }
    else -> null
}

/**
 * What can be set about a trigger besides which of its events counts, as rows. [once]: it only runs once. [missing]: what to say at the
 * values it still needs. [ready]: the value that was tapped in the sentence, so its field opens the keyboard. [sun]: the search for the
 * place of sunrise and sunset. [onOpen] shows the [picker] of a value.
 */
@Composable
fun TriggerFields(
    trigger: Trigger, once: Boolean, missing: Map<Slot, String>, ready: Ready?, sun: SunSearch, onOpen: (Slot) -> Unit, onChange: (Trigger) -> Unit,
) {
    when (trigger) {
        is Trigger.TimeOfDay -> {
            if (trigger.solar == null) {
                ValueRow(t("Time"), Clock.text(trigger.hour, trigger.minute)) { onOpen(Slot.TIME) }
            } else {
                MenuRow(t("When"), trigger.options(Slot.BEFORE).orEmpty(), trigger, onPick = onChange)
                SunLocation(trigger, missing[Slot.PLACE], sun)
            }
            Days(trigger.days, once) { onChange(trigger.copy(days = it)) }
        }
        is Trigger.Every -> {
            MenuRow(t("Every"), trigger.options(Slot.LENGTH).orEmpty(), trigger, onPick = onChange)
            Window(trigger.window) { onChange(trigger.copy(window = it)) }
            Days(trigger.days, once) { onChange(trigger.copy(days = it)) }
            NoteRow(aboutIntervals())
        }
        is Trigger.Arrive -> {
            PlaceRow(t("Place"), trigger.place, missing[Slot.PLACE]) { onOpen(Slot.PLACE) }
            Window(trigger.window) { onChange(trigger.copy(window = it)) }
        }
        is Trigger.Leave -> {
            PlaceRow(t("Place"), trigger.place, missing[Slot.PLACE]) { onOpen(Slot.PLACE) }
            Window(trigger.window) { onChange(trigger.copy(window = it)) }
        }
        is Trigger.BeforeCommute -> {
            PlaceRow(t("From (usually Home)"), trigger.origin, missing[Slot.PLACE]) { onOpen(Slot.PLACE) }
            PlaceRow(t("To (usually Work)"), trigger.destination, missing[Slot.DESTINATION]) { onOpen(Slot.DESTINATION) }
            ValueRow(t("I usually leave at"), Clock.text(trigger.departHour, trigger.departMinute)) { onOpen(Slot.TIME) }
            MenuRow(t("When"), trigger.options(Slot.BEFORE).orEmpty(), trigger, onPick = onChange)
            Days(trigger.days, once) { onChange(trigger.copy(days = it)) }
            NoteRow(t("Android can't predict when you leave, so set the time you usually go."))
        }
        is Trigger.Email -> {
            People(t("Sender"), trigger.senders, ready.at(Slot.SENDER)) { onChange(trigger.copy(senders = it)) }
            InputRow(t("Subject contains"), trigger.subjectContains, hint = t("Anything"), ready = ready.at(Slot.WORDS)) { onChange(trigger.copy(subjectContains = it)) }
            Inboxes(listOf(Apps.GMAIL, Apps.OUTLOOK), trigger.apps, missing[Slot.APPS]) { onChange(trigger.copy(apps = it)) }
        }
        is Trigger.Message -> {
            People(t("Sender"), trigger.senders, ready.at(Slot.SENDER)) { onChange(trigger.copy(senders = it)) }
            InputRow(t("Message contains"), trigger.contains, hint = t("Anything"), ready = ready.at(Slot.WORDS)) { onChange(trigger.copy(contains = it)) }
            Inboxes(listOf(textApp(LocalContext.current), Apps.WHATSAPP, Apps.TELEGRAM), trigger.apps, missing[Slot.APPS]) { onChange(trigger.copy(apps = it)) }
        }
        is Trigger.Call -> {
            if (trigger.event.named) People(t("Caller"), trigger.callers, ready.at(Slot.SENDER)) { onChange(trigger.copy(callers = it)) }
            NoteRow(aboutCalls(trigger.event))
        }
        is Trigger.Alarm -> NoteRow(t("Any alarm in the Clock app."))
        is Trigger.Sleep -> {
            TimeRow(t("From"), trigger.hours.fromMinute) { onChange(trigger.copy(hours = trigger.hours.copy(fromMinute = it))) }
            TimeRow(t("To"), trigger.hours.toMinute) { onChange(trigger.copy(hours = trigger.hours.copy(toMinute = it))) }
            NoteRow(t("Runs when Bedtime mode (or any Mode / Do Not Disturb) turns on or off within these hours. Android doesn't tell apps which Mode it was."))
        }
        is Trigger.Focus -> NoteRow(t("Do Not Disturb or any Mode. Android doesn't tell apps which Mode it was."))
        is Trigger.Transaction -> {
            InputRow(t("Merchant contains"), trigger.merchantContains, hint = t("Any payment"), ready = ready.at(Slot.WORDS)) { onChange(trigger.copy(merchantContains = it)) }
            NoteRow(t("Google Wallet payment notifications."))
        }
        is Trigger.SoundRecognition -> Words(
            trigger.sounds, t("Any sound"), t("Add Sound Word"), t("Sound word"),
            t("Uses Android's Sound Notifications app (turn it on in Accessibility). Type the word as its alerts show it in your phone's language, e.g. “doorbell” or “פעמון”."),
        ) { onChange(trigger.copy(sounds = it)) }
        is Trigger.App -> {
            Chosen(trigger.apps, missing[Slot.APPS], { onOpen(Slot.APPS) }) { onChange(trigger.copy(apps = it)) }
            NoteRow(t("Opened includes switching to the app; closed includes switching away, as on iPhone."))
        }
        is Trigger.Notification -> {
            SwitchRow(t("Any app"), trigger.any) { onChange(trigger.copy(any = it)) }
            if (!trigger.any) Chosen(trigger.apps, missing[Slot.APPS], { onOpen(Slot.APPS) }) { onChange(trigger.copy(apps = it)) }
            InputRow(
                t("Notification contains"), trigger.contains, hint = t(if (trigger.any) "Required" else "Anything"), problem = missing[Slot.WORDS], ready = ready.at(Slot.WORDS),
            ) { onChange(trigger.copy(contains = it)) }
            NoteRow(aboutNotifications())
        }
        is Trigger.Nfc -> NfcFields(trigger, missing[Slot.TAG], ready.at(Slot.TAG), onChange)
        is Trigger.Workout -> {
            ValueRow(t("Workout type"), trigger.types.joinToString { t(workoutName(it)) }.ifEmpty { t("Any workout") }) { onOpen(Slot.WORKOUT) }
            NoteRow(t("Needs the Cuelet app on your Galaxy Watch (installed from the PC)."))
        }
        is Trigger.Calendar -> {
            if (trigger.event == CalendarEvent.BEFORE) MenuRow(t("How long before"), trigger.options(Slot.BEFORE).orEmpty(), trigger, onPick = onChange)
            EventRows(trigger.which, ready, onOpen, { about(trigger) }) { onChange(trigger.copy(which = it)) }
        }
        is Trigger.BatteryLevel -> SliderRow(t("Level"), trigger.percent, (1..99).toList(), { "$it%" }) { onChange(trigger.copy(percent = it)) }
        is Trigger.Bluetooth -> Devices(trigger.devices) { onChange(trigger.copy(devices = it)) }
        is Trigger.WiFi -> Networks(trigger.networks) { onChange(trigger.copy(networks = it)) }
        is Trigger.Charger, is Trigger.LowPowerMode, is Trigger.AirplaneMode, is Trigger.Headphones, is Trigger.AndroidAuto, is Trigger.Manual -> {}
    }
}

/** The chosen apps, each with a button to take it away, and one to choose others. */
@Composable
private fun Chosen(apps: List<AppRef>, missing: String?, onOpen: () -> Unit, onChange: (List<AppRef>) -> Unit) {
    apps.forEach { app -> EntryRow(app.name, t("Remove %s", app.name), icon = { AppIcon(app.pkg) }) { onChange(apps - app) } }
    ActionRow(t("Choose Apps"), Icons.Rounded.Add, onClick = onOpen)
    Missing(missing)
}

fun aboutNotifications() = t("Looks at the title and the text. Leaves out what stays there, such as music, navigation and running downloads. The same notification counts again only with a new text, and at most once a minute.")

fun aboutIntervals() = t("The first one is at the beginning of the time range, or at midnight. While the phone lies unused, Android may let one come up to ten minutes late.")

fun aboutCalls(event: CallEvent) = when (event) {
    CallEvent.RINGS -> t("Calls to your number, and those in WhatsApp and similar apps. Type a name as the call shows it, or the number of someone who isn't in your contacts.")
    CallEvent.MISSED -> t("Missed calls to your number, and those in apps that report them as such. Telegram sends them as a message. Type a name as the call shows it, or the number of someone who isn't in your contacts.")
    CallEvent.BEGINS, CallEvent.ENDS -> t("Any call, also the ones you make and those in WhatsApp and similar apps. Android doesn't tell who is on the line.")
}

/** The phone's own app for texts: Samsung Messages on a Galaxy, Google Messages on a Pixel. */
fun textApp(ctx: Context): String = Telephony.Sms.getDefaultSmsPackage(ctx) ?: Apps.MESSAGES

@Composable
fun PlaceRow(label: String, place: Place?, missing: String?, onClick: () -> Unit) {
    val set = place?.isSet == true
    ValueRow(label, if (set) place!!.label else t("Choose"), blank = !set, missing, onClick)
}

/** What a row or a list still lacks, in red below it. */
@Composable
fun Missing(text: String?) {
    if (text != null) NoteRow(text, color = MaterialTheme.colorScheme.error)
}

@Composable
private fun Days(days: Set<Int>, once: Boolean, onChange: (Set<Int>) -> Unit) = Column {
    InfoRow(t("Repeat"), daysLabel(days, once))
    DayRow(days, every = emptySet(), onChange = onChange)
}

@Composable
private fun Window(window: TimeWindow?, onChange: (TimeWindow?) -> Unit) {
    MenuRow(t("Time"), listOf(t("Any Time") to null, t("Time Range") to (window ?: TimeWindow(8 * 60, 20 * 60))), window, onPick = onChange)
    if (window != null) {
        TimeRow(t("From"), window.fromMinute) { onChange(window.copy(fromMinute = it)) }
        TimeRow(t("To"), window.toMinute) { onChange(window.copy(toMinute = it)) }
    }
}

@Composable
private fun SunLocation(trigger: Trigger.TimeOfDay, missing: String?, sun: SunSearch) {
    val (state, search) = sunPlace(trigger, sun)
    ActionRow(if (trigger.lat == null) t("Use current location") else t("Update location"), Icons.Rounded.MyLocation, state, onClick = search)
    Missing(missing)
}

/**
 * Sunrise and sunset need a place. The phone fills it in by itself as soon as it is allowed to. Gives what to say about it, and
 * the search for a button.
 */
@Composable
fun sunPlace(trigger: Trigger.TimeOfDay, sun: SunSearch): Pair<String, () -> Unit> {
    val ctx = LocalContext.current
    fun locate() { sun.going = true }
    // Back from Android's settings, it may be allowed, or Location may be on.
    val back = LocalWindowInfo.current.isWindowFocused
    val allowed = remember(back) { Permissions.granted(ctx, Permissions.FINE_LOCATION) }
    LaunchedEffect(back, allowed) { if (back && allowed && trigger.lat == null) locate() }
    val allow = rememberAllow { if (Permissions.granted(ctx, Permissions.FINE_LOCATION)) locate() }
    val state = when {
        sun.going -> t("Finding your location…")
        sun.failed -> t("Couldn't get a location. Check that Location is on and allowed.")
        trigger.lat == null -> t("Uses your location to work out the times.")
        else -> t("Times for %s", numbers("%.3f, %.3f".format(Locale.ROOT, trigger.lat, trigger.lng)))
    }
    return state to { if (allowed) locate() else allow(listOf(Permissions.FINE_LOCATION)) }
}

/** Does the search that [sunPlace] asks for. */
@Composable
fun SearchForSun(editing: Editing) {
    val ctx = LocalContext.current
    if (editing.sun.going) LaunchedEffect(editing) {
        val spot = Locations.current(ctx)
        if (spot != null) editing.located(spot.latitude, spot.longitude)
        editing.sun.failed = spot == null
        editing.sun.going = false
    }
}

@Composable
private fun People(label: String, names: List<String>, ready: Ready?, onChange: (List<String>) -> Unit) =
    ListInputRow(label, names, hint = t("Anyone, or names with commas between them"), ready = ready, onChange = onChange)

@Composable
private fun Inboxes(offered: List<String>, chosen: List<String>, missing: String?, onChange: (List<String>) -> Unit) {
    val ctx = LocalContext.current
    (offered + chosen).distinct().forEach { pkg ->
        TickRow(appLabel(ctx, pkg), pkg in chosen, icon = { AppIcon(pkg) }) { on -> onChange(if (on) chosen + pkg else chosen - pkg) }
    }
    Missing(missing)
}

/** An app's name: the usual one, or what the phone calls it. */
fun appLabel(ctx: Context, pkg: String): String =
    Apps.names[pkg] ?: runCatching { ctx.packageManager.run { getApplicationLabel(getApplicationInfo(pkg, 0)) }.toString() }.getOrNull() ?: pkg

/** A list of words, each added in a dialog, so that nothing typed can get lost. */
@Composable
private fun Words(words: List<String>, none: String, add: String, label: String, note: String, onChange: (List<String>) -> Unit) {
    var adding by remember { mutableStateOf(false) }
    if (words.isEmpty()) NoteRow(none)
    words.forEach { word -> EntryRow(word, t("Remove %s", word)) { onChange(words - word) } }
    ActionRow(add, Icons.Rounded.Add) { adding = true }
    NoteRow(note)
    if (adding) TypeDialog(add, label, onClose = { adding = false }) { if (it !in words) onChange(words + it) }
}

@Composable
private fun Networks(networks: List<String>, onChange: (List<String>) -> Unit) {
    var adding by remember { mutableStateOf(false) }
    if (networks.isEmpty()) NoteRow(t("Any network"))
    networks.forEach { name -> EntryRow(name, t("Remove %s", name)) { onChange(networks - name) } }
    val here = currentNetwork()
    if (here != null && here !in networks) ActionRow(t("Add “%s”, the network you're on", here), Icons.Rounded.Wifi) { onChange(networks + here) }
    ActionRow(t("Add Network"), Icons.Rounded.Add) { adding = true }
    if (adding) TypeDialog(t("Add Network"), t("Network name"), exact = true, onClose = { adding = false }) { if (it !in networks) onChange(networks + it) }
}

/** The Wi-Fi network the phone is on now. It is looked up again when the app comes back: location may be allowed then. */
@Composable
fun currentNetwork(): String? {
    val ctx = LocalContext.current
    return remember(LocalWindowInfo.current.isWindowFocused) { currentSsid(ctx) }
}

/** Its name, if location access lets us read it. */
@Suppress("DEPRECATION")
fun currentSsid(ctx: Context): String? {
    if (!Permissions.granted(ctx, Permissions.FINE_LOCATION)) return null
    val info = ctx.getSystemService(WifiManager::class.java)?.connectionInfo ?: return null
    return WifiTrigger.normalize(info.ssid)
}

@Composable
private fun Devices(chosen: List<BtDevice>, onChange: (List<BtDevice>) -> Unit) {
    val paired = pairedDevices(onAsk = t("Allow Nearby devices to pick from your paired devices.")) ?: return
    TickRow(t("Any device"), chosen.isEmpty()) { onChange(emptyList()) }
    (chosen + paired).distinctBy { it.address }.forEach { d ->
        TickRow(d.name, chosen.any { it.address == d.address }, twinNote(d, paired)) { on ->
            onChange(if (on) chosen + d else chosen.filterNot { it.address == d.address })
        }
    }
}

/** Two devices of the same name are told apart by the end of their address. */
fun twinNote(d: BtDevice, all: List<BtDevice>): String? = d.address.takeLast(5).takeIf { all.count { it.name == d.name } > 1 }

/** The paired Bluetooth devices. Without permission to see them: null, and a row that asks for it. */
@Composable
fun pairedDevices(onAsk: String): List<BtDevice>? {
    val paired = paired()
    if (paired.devices == null) ActionRow(onAsk, Icons.Rounded.Bluetooth, onClick = paired.ask)
    else if (!paired.on) NoteRow(t("Turn on Bluetooth to see your devices."))
    return paired.devices
}

/** [devices]: null without permission to see them, which [ask] asks for. [on]: Bluetooth is on; else there are none to see. */
class Paired(val devices: List<BtDevice>?, val on: Boolean, val ask: () -> Unit)

/** The paired Bluetooth devices. */
@SuppressLint("MissingPermission")
@Composable
fun paired(): Paired {
    val ctx = LocalContext.current
    var answers by remember { mutableIntStateOf(0) }
    val allow = rememberAllow { answers++ }
    val back = LocalWindowInfo.current.isWindowFocused // the permission and Bluetooth may have been changed outside the app
    return remember(back, answers) {
        val adapter = ctx.getSystemService(BluetoothManager::class.java)?.adapter
        val devices = if (!Permissions.granted(ctx, Permissions.NEARBY)) null else runCatching {
            adapter?.bondedDevices.orEmpty()
                .map { BtDevice(it.address, it.name ?: it.address) }.sortedBy { it.name.lowercase() }
        }.getOrDefault(emptyList())
        Paired(devices, adapter?.isEnabled == true) { allow(listOf(Permissions.NEARBY)) }
    }
}

@Composable
private fun WorkoutSheet(chosen: List<String>, onClose: () -> Unit, onChange: (List<String>) -> Unit) = Sheet(t("Workout type"), onClose) { _ ->
    item { CardRow(first = true, last = false) { TickRow(t("Any workout"), chosen.isEmpty()) { onChange(emptyList()) } } }
    itemsIndexed(workoutTypes) { i, type ->
        CardRow(first = false, last = i == workoutTypes.lastIndex) {
            TickRow(t(workoutName(type)), type in chosen) { on -> onChange(if (on) chosen + type else chosen - type) }
        }
    }
}

// ---- NFC ----

@Composable
private fun NfcFields(trigger: Trigger.Nfc, missing: String?, scanNow: Ready?, onChange: (Trigger) -> Unit) {
    val scan = tagScan { onChange(trigger.copy(tagId = it)) }
    // Once there is a tag, a tap on it in the sentence is about its name.
    val named = trigger.tagId.isNotBlank()
    LaunchedEffect(scanNow, scan.problem) {
        if (scanNow != null && !named && scan.problem == null) {
            scanNow.granted = true
            if (!scan.going) scan.onTap()
        }
    }
    InputRow(t("Tag name"), trigger.name, hint = t("NFC tag"), ready = scanNow.takeIf { named }) { onChange(trigger.copy(name = it)) }
    ActionRow(
        if (scan.going) t("Cancel scan") else if (named) t("Scan again") else t("Scan tag"), Icons.Rounded.Nfc,
        scan.problem ?: scan.state ?: if (named) t("Tag ID: %s", trigger.tagId) else t("No tag scanned yet."),
        enabled = scan.problem == null, onClick = scan.onTap,
    )
    Missing(missing)
    TickRow(t("Write tag"), scan.write, t("Needed if the tag already holds a link. Erases what is on it."), onChange = scan.onWrite)
}

/**
 * The search for a tag, which a tap begins and ends. [problem]: why there can be none. [state]: how it goes, or how the last one ended.
 * [write]: the tag gets a record that brings Android here.
 */
class TagScan(
    val problem: String?, val going: Boolean, val state: String?, val write: Boolean, val onWrite: (Boolean) -> Unit, val onTap: () -> Unit,
)

/** Hold the phone to a tag while this scans. [onTag] gets the tag's number. */
@Composable
fun tagScan(onTag: (String) -> Unit): TagScan {
    val ctx = LocalContext.current
    val adapter = remember { NfcAdapter.getDefaultAdapter(ctx) }
    val back = LocalWindowInfo.current.isWindowFocused // NFC may have been turned on outside the app
    val works = remember(back) { adapter?.isEnabled == true }
    var scanning by remember { mutableStateOf(false) }
    var write by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }

    val activity = LocalActivity.current
    val found by rememberUpdatedState(onTag)
    val writing by rememberUpdatedState(write)
    DisposableEffect(scanning) {
        if (scanning && adapter != null && activity != null) {
            read(activity, adapter, { writing }) { result ->
                scanning = false
                result.onSuccess { id ->
                    found(id)
                    status = if (writing) t("Scanned and written.") else t("Scanned.")
                }.onFailure { status = t("Couldn't write the tag: %s. Try again or untick Write tag.", it.message ?: t("the tag was moved away")) }
            }
        }
        onDispose { if (adapter != null && activity != null) adapter.disableReaderMode(activity) }
    }
    val problem = if (adapter == null) t("This phone has no NFC.") else if (!works) t("Turn on NFC in quick settings first.") else null
    return TagScan(problem, scanning, if (scanning) t("Hold the top back of the phone against the tag…") else status, write, onWrite = { write = it }) {
        if (!scanning) LateTaps.ignore() // the same button ends it
        scanning = !scanning
        status = null
    }
}

/** Waits for a tag; the phone's own scan sound tells that it was read. */
private fun read(activity: Activity, adapter: NfcAdapter, write: () -> Boolean, onTag: (Result<String>) -> Unit) {
    val main = Handler(Looper.getMainLooper())
    val kinds = NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or NfcAdapter.FLAG_READER_NFC_F or NfcAdapter.FLAG_READER_NFC_V
    adapter.enableReaderMode(activity, { tag ->
        val id = NfcTrigger.idOf(tag.id)
        val result = runCatching {
            if (write()) writeTag(tag, id, activity.packageName)
            id
        }
        main.post { onTag(result) }
    }, kinds, null)
}

private fun writeTag(tag: Tag, id: String, pkg: String) {
    val message = NdefMessage(arrayOf(NdefRecord.createUri(NfcTrigger.uriFor(id)), NdefRecord.createApplicationRecord(pkg)))
    Ndef.get(tag)?.use { ndef ->
        ndef.connect()
        check(ndef.isWritable) { t("the tag is read-only") }
        check(ndef.maxSize >= message.byteArrayLength) { t("the tag is too small") }
        ndef.writeNdefMessage(message)
        return
    }
    NdefFormatable.get(tag)?.use { f ->
        f.connect()
        f.format(message)
        return
    }
    error(t("this tag type can't hold data"))
}
