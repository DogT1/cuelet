package com.tuvin.pixelautomations.classic

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Launch
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AirplanemodeActive
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Battery3Bar
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.BatterySaver
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BrightnessMedium
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Commute
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.DoNotDisturbOn
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Hearing
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.Http
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Nfc
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Payment
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RingVolume
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Screenshot
import androidx.compose.material.icons.filled.SettingsInputAntenna
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Timelapse
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.WbTwilight
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tuvin.pixelautomations.editor.Kind
import com.tuvin.pixelautomations.editor.aboutGallery
import com.tuvin.pixelautomations.editor.actionCatalog
import com.tuvin.pixelautomations.editor.conditionCatalog
import com.tuvin.pixelautomations.editor.gallery
import com.tuvin.pixelautomations.editor.hint
import com.tuvin.pixelautomations.editor.pitch
import com.tuvin.pixelautomations.editor.textApp
import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.Condition
import com.tuvin.pixelautomations.model.Radio
import com.tuvin.pixelautomations.model.SolarEvent
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.setup.I18n
import com.tuvin.pixelautomations.setup.t
import com.tuvin.pixelautomations.ui.LateTaps
import com.tuvin.pixelautomations.ui.ThemedBars
import com.tuvin.pixelautomations.ui.justOpened
import com.tuvin.pixelautomations.ui.numb
import kotlin.reflect.KClass

/** A row of a list to choose from. [make] gives a new one of its kind. */
class Entry<T>(val name: String, val icon: ImageVector, val make: () -> T)

class EntryGroup<T>(val title: String, val color: Color, vararg val entries: Entry<T>)

/** The row of the list that a step or a condition [now] came from. One row stands for all connections. */
fun <T : Any> List<EntryGroup<T>>.of(now: T): Entry<T> {
    fun switch(step: Any) = (step as? Action.SetRadio)?.radio
    val same = flatMap { it.entries.asList() }.filter { it.make()::class == now::class }
    return same.firstOrNull { switch(it.make()) == switch(now) } ?: same.first()
}

// ---- Triggers ----

/** The symbol of a kind of trigger; null: none, it runs when it is tapped. */
fun symbolOf(kind: Kind?): ImageVector = when (kind) {
    Kind.TIME -> Icons.Filled.Schedule
    Kind.EVERY -> Icons.Filled.Repeat
    Kind.CALENDAR -> Icons.Filled.Event
    Kind.ALARM -> Icons.Filled.Alarm
    Kind.SLEEP -> Icons.Filled.Bedtime
    Kind.WORKOUT -> Icons.Filled.FitnessCenter
    Kind.ARRIVE -> Icons.Filled.Place
    Kind.LEAVE -> Icons.AutoMirrored.Filled.DirectionsWalk
    Kind.COMMUTE -> Icons.Filled.Commute
    Kind.AUTO -> Icons.Filled.DirectionsCar
    Kind.EMAIL -> Icons.Filled.Email
    Kind.MESSAGE -> Icons.AutoMirrored.Filled.Chat
    Kind.CALL -> Icons.Filled.Call
    Kind.NOTIFICATION -> Icons.Filled.Notifications
    Kind.TRANSACTION -> Icons.Filled.Payment
    Kind.AIRPLANE -> Icons.Filled.AirplanemodeActive
    Kind.WIFI -> Icons.Filled.Wifi
    Kind.BLUETOOTH -> Icons.Filled.Bluetooth
    Kind.HEADPHONES -> Icons.Filled.Headphones
    Kind.FOCUS -> Icons.Filled.DoNotDisturbOn
    Kind.LOW_POWER -> Icons.Filled.BatterySaver
    Kind.BATTERY -> Icons.Filled.Battery3Bar
    Kind.CHARGER -> Icons.Filled.BatteryChargingFull
    Kind.NFC -> Icons.Filled.Nfc
    Kind.APP -> Icons.Filled.Apps
    Kind.SOUND -> Icons.Filled.Hearing
    null -> Icons.Filled.TouchApp
}

fun symbolOf(trigger: Trigger): ImageVector = when ((trigger as? Trigger.TimeOfDay)?.solar) {
    SolarEvent.SUNRISE -> Icons.Filled.WbSunny
    SolarEvent.SUNSET -> Icons.Filled.WbTwilight
    null -> symbolOf(Kind.of(trigger))
}

fun colorOf(kind: Kind?): Color = when (kind) {
    Kind.TIME, Kind.EVERY, Kind.CALENDAR, Kind.ALARM, Kind.SLEEP, Kind.WORKOUT, null -> Tint.Teal
    Kind.ARRIVE, Kind.LEAVE, Kind.COMMUTE, Kind.AUTO -> Tint.Orange
    Kind.EMAIL, Kind.MESSAGE, Kind.CALL, Kind.NOTIFICATION -> Tint.Indigo
    Kind.AIRPLANE, Kind.WIFI, Kind.BLUETOOTH, Kind.HEADPHONES, Kind.FOCUS, Kind.LOW_POWER, Kind.BATTERY, Kind.CHARGER -> Tint.Cyan
    Kind.TRANSACTION, Kind.NFC, Kind.APP, Kind.SOUND -> Tint.Violet
}

/** Every kind of trigger, and at the end a shortcut without one. Gives the kind that was tapped, or null for that. */
@Composable
fun TriggerPage(onCancel: () -> Unit, onPick: (Kind?) -> Unit) {
    val groups = listOf(
        t("Event") to listOf(Kind.TIME, Kind.EVERY, Kind.CALENDAR, Kind.ALARM, Kind.SLEEP, Kind.WORKOUT),
        t("Travel") to listOf(Kind.ARRIVE, Kind.LEAVE, Kind.COMMUTE, Kind.AUTO),
        t("Communication") to listOf(Kind.EMAIL, Kind.MESSAGE, Kind.CALL, Kind.NOTIFICATION),
        t("Transaction") to listOf(Kind.TRANSACTION),
        t("Setting") to listOf(
            Kind.AIRPLANE, Kind.WIFI, Kind.BLUETOOTH, Kind.HEADPHONES, Kind.FOCUS, Kind.LOW_POWER, Kind.BATTERY, Kind.CHARGER, Kind.NFC, Kind.APP, Kind.SOUND,
        ),
        t("Shortcut") to listOf(null),
    )
    BarPage(t("New Automation"), start = { TextButton(onCancel) { Text(t("Cancel")) } }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp, 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            groups.forEach { (group, kinds) ->
                item { Caption(group, Modifier.padding(start = 8.dp, top = 18.dp, bottom = 8.dp)) }
                itemsIndexed(kinds) { i, kind ->
                    EntryRow(
                        if (kind == null) t("When I tap it") else t(kind.label), symbolOf(kind), colorOf(kind), i == 0, i == kinds.lastIndex,
                        hint = if (kind == null) t("It doesn't run by itself.") else t(hint(kind)),
                    ) { onPick(kind) }
                }
            }
        }
    }
}

/** The corners of a group's row: all of them together look like one card with thin gaps. */
private fun rowShape(first: Boolean, last: Boolean): RoundedCornerShape {
    val top = if (first) 18.dp else 4.dp
    val bottom = if (last) 18.dp else 4.dp
    return RoundedCornerShape(top, top, bottom, bottom)
}

/** Ready-made ones to begin with. */
@Composable
fun GalleryScreen(onBack: () -> Unit, onPick: (Automation) -> Unit) = BarPage(t("Gallery"), start = { TextButton(onBack) { Text(t("Back")) } }) { padding ->
    val ctx = LocalContext.current
    val groups = remember(I18n.setting) { gallery(textApp(ctx)) }
    LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp, 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        item { Small(aboutGallery(), Modifier.padding(horizontal = 8.dp), MaterialTheme.colorScheme.onSurfaceVariant) }
        groups.forEach { (group, ideas) ->
            item { Caption(group, Modifier.padding(start = 8.dp, top = 18.dp, bottom = 8.dp)) }
            itemsIndexed(ideas) { i, a ->
                EntryRow(a.title, symbolOf(a.trigger), colorOf(Kind.of(a.trigger)), i == 0, i == ideas.lastIndex, hint = a.pitch()) { onPick(a) }
            }
        }
    }
}

/** One of a group's rows. With a [hint] below its name it also has an arrow. [chosen]: it is what is set now. */
@Composable
private fun EntryRow(name: String, icon: ImageVector, color: Color, first: Boolean, last: Boolean, hint: String? = null, chosen: Boolean = false, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clip(rowShape(first, last)).background(if (chosen) color.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceContainer)
        .clickable(role = Role.Button, onClick = onClick).semantics { if (chosen) stateDescription = t("Chosen") }.padding(horizontal = 12.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Tile(icon, color)
    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
        Text(name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        if (hint != null) Small(hint, color = quiet)
    }
    if (hint != null) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = quiet)
}

// ---- Steps and conditions ----

/** Every step an automation can take, in this design's order. Its name and what a new one starts with are those of the other design. */
fun actionGroups(): List<EntryGroup<Action>> {
    val all = actionCatalog().flatMap { it.entries }
    fun row(icon: ImageVector, which: (Action) -> Boolean) = all.first { which(it.make()) }.let { Entry(it.name, icon, it.make) }
    fun row(kind: KClass<out Action>, icon: ImageVector) = row(icon) { it::class == kind }
    fun row(switch: Radio, icon: ImageVector) = row(icon) { it is Action.SetRadio && it.radio == switch }
    return listOf(
        EntryGroup(
            t("Notify & speak"), Tint.Teal,
            row(Action.ShowNotification::class, Icons.Filled.Notifications),
            row(Action.Speak::class, Icons.Filled.RecordVoiceOver),
            row(Action.Vibrate::class, Icons.Filled.Vibration),
            row(Action.Ring::class, Icons.Filled.RingVolume),
            row(Action.SendSms::class, Icons.Filled.Sms),
            row(Action.Reply::class, Icons.AutoMirrored.Filled.Reply),
            row(Action.HideNotification::class, Icons.Filled.NotificationsOff),
        ),
        EntryGroup(
            t("Apps & web"), Tint.Indigo,
            row(Action.OpenApp::class, Icons.AutoMirrored.Filled.Launch),
            row(Action.OpenUrl::class, Icons.Filled.Link),
            row(Action.Webhook::class, Icons.Filled.Http),
            row(Action.CopyToClipboard::class, Icons.Filled.ContentCopy),
        ),
        EntryGroup(t("Home"), Tint.Cyan, row(Action.HomeAssistant::class, Icons.Filled.Home)),
        EntryGroup(
            t("Sound & screen"), Tint.Violet,
            row(Action.SetVolume::class, Icons.AutoMirrored.Filled.VolumeUp),
            row(Action.SetRinger::class, Icons.Filled.NotificationsActive),
            row(Action.SetDnd::class, Icons.Filled.DoNotDisturbOn),
            row(Action.Flashlight::class, Icons.Filled.FlashlightOn),
            row(Action.Brightness::class, Icons.Filled.BrightnessMedium),
            row(Radio.DARK_MODE, Icons.Filled.DarkMode),
            row(Action.RotateScreen::class, Icons.Filled.ScreenRotation),
            row(Action.ScreenTimeout::class, Icons.Filled.Timelapse),
            row(Action.Media::class, Icons.Filled.PlayArrow),
        ),
        EntryGroup(
            t("Connections (Shizuku)"), Tint.Orange,
            Entry(t("Wi-Fi / Bluetooth / Data / Airplane"), Icons.Filled.SettingsInputAntenna) { Action.SetRadio(Radio.WIFI) },
            row(Action.ForceStop::class, Icons.Filled.Block),
        ),
        EntryGroup(
            t("Place & camera"), Tint.Emerald,
            row(Action.SendLocation::class, Icons.Filled.LocationOn),
            row(Action.CapturePhoto::class, Icons.Filled.PhotoCamera),
            row(Action.RecordAudio::class, Icons.Filled.Mic),
        ),
        EntryGroup(
            t("Device"), Tint.Slate,
            row(Action.LockScreen::class, Icons.Filled.Lock),
            row(Action.TakeScreenshot::class, Icons.Filled.Screenshot),
            row(Action.SetAlarm::class, Icons.Filled.Alarm),
            row(Action.StartTimer::class, Icons.Filled.Timer),
            row(Radio.BATTERY_SAVER, Icons.Filled.BatterySaver),
        ),
        EntryGroup(
            t("Flow"), Tint.Amber,
            row(Action.If::class, Icons.AutoMirrored.Filled.CallSplit),
            row(Action.ChooseFromMenu::class, Icons.Filled.Menu),
            row(Action.Wait::class, Icons.Filled.HourglassEmpty),
            row(Action.RunAutomation::class, Icons.Filled.PlayCircle),
        ),
    )
}

/** Everything an If can ask, as in the other design. */
fun conditionGroups(): List<EntryGroup<Condition>> {
    val colors = listOf(Tint.Slate, Tint.Indigo, Tint.Violet, Tint.Emerald, Tint.Cyan, Tint.Pink)
    return conditionCatalog().mapIndexed { i, group ->
        EntryGroup(group.title, colors[i % colors.size], *group.entries.map { Entry(it.name, symbolOf(it.make()), it.make) }.toTypedArray())
    }
}

private fun symbolOf(condition: Condition): ImageVector = when (condition) {
    is Condition.BatteryAbove -> Icons.Filled.BatteryFull
    is Condition.BatteryBelow -> Icons.Filled.BatteryAlert
    is Condition.Charging -> Icons.Filled.BatteryChargingFull
    is Condition.BatterySaver -> Icons.Filled.BatterySaver
    is Condition.Airplane -> Icons.Filled.AirplanemodeActive
    is Condition.DarkMode -> Icons.Filled.DarkMode
    is Condition.WifiIs -> Icons.Filled.Wifi
    is Condition.InternetVia -> Icons.Filled.Public
    is Condition.BluetoothConnected -> Icons.Filled.Bluetooth
    is Condition.Headphones -> Icons.Filled.Headphones
    is Condition.DndOn -> Icons.Filled.DoNotDisturbOn
    is Condition.Ringer -> Icons.Filled.Vibration
    is Condition.Volume -> Icons.AutoMirrored.Filled.VolumeUp
    is Condition.MusicPlaying -> Icons.Filled.MusicNote
    is Condition.OnCall -> Icons.Filled.Call
    is Condition.AtPlace -> Icons.Filled.Place
    is Condition.Locked -> Icons.Filled.Lock
    is Condition.AppInFront -> Icons.Filled.Apps
    is Condition.TimeBetween -> Icons.Filled.Schedule
    is Condition.Weekday -> Icons.Filled.CalendarToday
    is Condition.InCalendar -> Icons.Filled.Event
    is Condition.Chance -> Icons.Filled.Casino
}

/** The [groups] to choose from. A tap on the [chosen] one only closes the sheet. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> EntrySheet(title: String, groups: List<EntryGroup<T>>, chosen: Entry<T>? = null, onClose: () -> Unit, onPick: (T) -> Unit) {
    val just = justOpened(500)
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true, confirmValueChange = remember { { it != SheetValue.Hidden || !just(SystemClock.uptimeMillis()) } })
    // Material calls this also when a quick swipe up stops the sheet on its way up.
    ModalBottomSheet({ if (state.isVisible || state.targetValue == SheetValue.Hidden) onClose() }, sheetState = state) {
        ThemedBars()
        LazyColumn(
            Modifier.fillMaxWidth().numb(just).padding(horizontal = 16.dp), contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            item {
                Text(title, Modifier.padding(start = 8.dp, bottom = 8.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
            groups.forEach { group ->
                item { Caption(group.title, Modifier.padding(start = 8.dp, top = 16.dp, bottom = 8.dp), group.color) }
                itemsIndexed(group.entries) { i, entry ->
                    val now = entry.name == chosen?.name
                    EntryRow(entry.name, entry.icon, group.color, i == 0, i == group.entries.lastIndex, chosen = now) {
                        LateTaps.ignore()
                        if (!now) onPick(entry.make())
                        onClose()
                    }
                }
            }
        }
    }
}
