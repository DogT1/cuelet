package com.tuvin.pixelautomations.editor

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.location.Address
import android.location.Geocoder
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.util.LruCache
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.TimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.tuvin.pixelautomations.engine.AppWatchService
import com.tuvin.pixelautomations.model.AppRef
import com.tuvin.pixelautomations.model.Place
import com.tuvin.pixelautomations.setup.Clock
import com.tuvin.pixelautomations.setup.Permissions
import com.tuvin.pixelautomations.setup.numbers
import com.tuvin.pixelautomations.setup.t
import com.tuvin.pixelautomations.triggers.Locations
import com.tuvin.pixelautomations.ui.ActionRow
import com.tuvin.pixelautomations.ui.Alert
import com.tuvin.pixelautomations.ui.Answer
import com.tuvin.pixelautomations.ui.BarButton
import com.tuvin.pixelautomations.ui.CardRow
import com.tuvin.pixelautomations.ui.ChoiceRow
import com.tuvin.pixelautomations.ui.Group
import com.tuvin.pixelautomations.ui.GroupTitle
import com.tuvin.pixelautomations.ui.Hue
import com.tuvin.pixelautomations.ui.InputRow
import com.tuvin.pixelautomations.ui.LateTaps
import com.tuvin.pixelautomations.ui.Note
import com.tuvin.pixelautomations.ui.NoteRow
import com.tuvin.pixelautomations.ui.SearchField
import com.tuvin.pixelautomations.ui.Sheet
import com.tuvin.pixelautomations.ui.SliderRow
import com.tuvin.pixelautomations.ui.TickRow
import com.tuvin.pixelautomations.ui.Tile
import com.tuvin.pixelautomations.ui.TimeWheels
import com.tuvin.pixelautomations.ui.ValueRow
import com.tuvin.pixelautomations.ui.signals
import com.tuvin.pixelautomations.ui.withText
import java.util.Locale
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Triggers, steps or conditions to choose from: a search field and a row for each. Without a [title] the search field is the
 * top of the page, and [ready] opens the keyboard for it. Groups that have a symbol stand as buttons above the list, to
 * jump there. [suggested] come first, and [chosen] is ticked and in sight; a tap on it only closes the page. [bare]: symbols
 * without a square behind them.
 */
@Composable
fun <T> CatalogSheet(
    groups: List<EntryGroup<T>>, onClose: () -> Unit, onPick: (T) -> Unit, title: String? = null, label: String = t("Search"),
    chosen: Entry<T>? = null, suggested: List<Entry<T>> = emptyList(), ready: Boolean = false, bare: Boolean = false,
) {
    var query by remember { mutableStateOf("") }
    val found = remember(groups, query) { groups.search(query) }
    val whole = query.isBlank()
    val buttons = groups.all { it.icon != null }
    // How many rows stand above a group while nothing is searched for.
    fun above(group: Int) =
        (if (buttons) 1 else 0) + (if (suggested.isEmpty()) 0 else suggested.size + 1) + groups.take(group).sumOf { it.entries.size + 1 }
    val list = rememberLazyListState(if (chosen == null) 0 else above(groups.indexOfFirst { g -> g.entries.any { it.name == chosen.name } }))
    val scope = rememberCoroutineScope()
    Sheet(
        title ?: label, onClose, cancel = t("Cancel"), heading = title != null, list = list,
        top = { close ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                SearchField(query, { query = it }, label, Modifier.weight(1f), ready = ready)
                if (title == null) BarButton(t("Cancel"), Modifier.offset(x = 10.dp), onClick = close)
            }
        },
    ) { close ->
        if (whole && buttons) item(key = "groups") {
            GroupButtons(groups) {
                LateTaps.ignore() // a row comes to where the button was
                scope.launch { list.animateScrollToItem(above(it)) }
            }
        }
        fun rows(name: String, entries: List<Entry<T>>) {
            item(key = name) { GroupTitle(name) }
            itemsIndexed(entries, key = { _, e -> name + e.name }) { i, e ->
                val now = chosen?.takeIf { it.name == e.name }
                CardRow(first = i == 0, last = i == entries.lastIndex, inset = if (bare) 52.dp else 58.dp) {
                    EntryLine(now ?: e, now != null, bare) {
                        if (now == null) onPick(e.make())
                        close()
                    }
                }
            }
        }
        if (whole && suggested.isNotEmpty()) rows(t("Suggestions"), suggested)
        found.forEach { rows(it.title, it.entries) }
        if (found.isEmpty()) item { Note(t("No match for “%s”.", query.trim()), Modifier.padding(vertical = 24.dp)) }
    }
}

/** The groups as buttons, two next to each other if their names fit. */
@Composable
private fun <T> GroupButtons(groups: List<EntryGroup<T>>, onClick: (Int) -> Unit) = Column(Modifier.padding(top = 4.dp)) {
    val inOne = if (LocalDensity.current.fontScale > 1.4f) 1 else 2
    groups.indices.chunked(inOne).forEach { line ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            line.forEach { i ->
                Row(
                    Modifier.weight(1f).clip(MaterialTheme.shapes.small).clickable(role = Role.Button) { onClick(i) }
                        .heightIn(min = 48.dp).padding(horizontal = 4.dp, vertical = 6.dp),
                    Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
                ) {
                    Icon(groups[i].icon!!, null, Modifier.size(24.dp.withText()), tint = MaterialTheme.signals.fill)
                    Text(groups[i].title, color = MaterialTheme.colorScheme.primary, maxLines = 2)
                }
            }
            if (line.size < inOne) Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun <T> EntryLine(entry: Entry<T>, chosen: Boolean, bare: Boolean, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick)
        .semantics { if (chosen) stateDescription = t("Chosen") }
        .heightIn(min = 61.dp).padding(horizontal = if (bare) 12.dp else 14.dp, vertical = 9.dp),
    horizontalArrangement = Arrangement.spacedBy(if (bare) 12.dp else 14.dp), verticalAlignment = Alignment.CenterVertically,
) {
    if (bare) Icon(entry.icon, null, Modifier.size(28.dp.withText()), tint = entry.hue.solid) else Tile(entry.icon, entry.hue.solid)
    Column(Modifier.weight(1f)) {
        Text(entry.name, style = if (bare) LocalTextStyle.current else MaterialTheme.typography.titleMedium)
        Text(
            entry.hint.replace(Regex("(?<=\\d) (?=[AP]M)"), "\u00A0"), // no line ends between a time and its AM
            style = MaterialTheme.typography.bodyMedium.copy(lineBreak = LineBreak.Heading), color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (chosen) Icon(Icons.Rounded.Check, null, Modifier.size(24.dp.withText()), tint = MaterialTheme.signals.fill)
    else if (bare) Icon(
        Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.offset(x = 3.5.dp.withText()).size(22.dp.withText()), tint = MaterialTheme.signals.pale,
    )
}

// ---- Apps ----

private val icons = LruCache<String, ImageBitmap>(200)

/** An app's own icon; a plain tile while there is none. */
@Composable
fun AppIcon(pkg: String, modifier: Modifier = Modifier, size: Dp = 30.dp) {
    val ctx = LocalContext.current
    val side = size.withText()
    val pixels = with(LocalDensity.current) { side.roundToPx() }
    val icon by produceState(icons[pkg], pkg, pixels) {
        value = icons[pkg] ?: withContext(Dispatchers.IO) {
            runCatching { ctx.packageManager.getApplicationIcon(pkg).toBitmap(pixels, pixels).asImageBitmap() }.getOrNull()
        }?.also { icons.put(pkg, it) }
    }
    icon?.let { Image(it, null, modifier.size(side)) } ?: Tile(Icons.Rounded.Apps, Hue.PURPLE.solid, modifier, size)
}

/** The phone's apps, or null until they are read. */
@Composable
fun installedApps(): List<AppRef>? {
    val ctx = LocalContext.current
    return produceState<List<AppRef>?>(null) {
        value = withContext(Dispatchers.IO) {
            AppWatchService.launchablePackages(ctx).filter { it != ctx.packageName }.map { AppRef(it, AppWatchService.appName(ctx, it)) }
                .sortedBy { it.name.lowercase() }
        }
    }.value
}

/** The phone's apps, with search. One of them ([many] false: a tap chooses it and closes the page) or several. */
@Composable
fun AppSheet(chosen: List<AppRef>, many: Boolean, onClose: () -> Unit, onChange: (List<AppRef>) -> Unit) {
    val all = installedApps()
    // What was chosen when the page opened stands on top, and stays there while you tick others.
    val first = remember { chosen }
    var query by remember { mutableStateOf("") }
    val shown = remember(all, query) {
        (first + all.orEmpty().filter { app -> first.none { it.pkg == app.pkg } }).filter { it.name.contains(query.trim(), ignoreCase = true) }
    }
    Sheet(
        if (many) t("Choose Apps") else t("Choose App"), onClose, cancel = t("Cancel").takeIf { !many },
        top = { SearchField(query, { query = it }, t("Search apps")) },
    ) { close ->
        if (all == null) {
            item { Box(Modifier.fillMaxWidth().padding(48.dp), Alignment.Center) { CircularProgressIndicator() } }
            return@Sheet
        }
        if (shown.isEmpty()) item { Note(t("No match for “%s”.", query.trim()), Modifier.padding(vertical = 24.dp)) }
        itemsIndexed(shown, key = { _, app -> app.pkg }) { i, app ->
            val on = chosen.any { it.pkg == app.pkg }
            CardRow(first = i == 0, last = i == shown.lastIndex, inset = 58.dp) {
                if (many) {
                    TickRow(app.name, on, icon = { AppIcon(app.pkg) }) { onChange(if (on) chosen.filterNot { it.pkg == app.pkg } else chosen + app) }
                } else {
                    ChoiceRow(app.name, on, icon = { AppIcon(app.pkg) }) { onChange(listOf(app)); close() }
                }
            }
        }
    }
}

// ---- Times ----

/** A time to turn to on wheels, or to type in. Times are minutes since midnight. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClockDialog(title: String, minuteOfDay: Int, onClose: () -> Unit, onPick: (Int) -> Unit) {
    var time by remember { mutableIntStateOf(minuteOfDay) }
    var typed by remember { mutableStateOf<TimePickerState?>(null) }
    Alert(
        title, onClose = onClose, wide = true,
        answers = listOf(
            Answer(t("Cancel"), onClick = onClose),
            Answer(t("Done"), strong = true) { onPick(typed?.run { hour * 60 + minute }?.takeIf { it != time % (24 * 60) } ?: time); onClose() },
        ),
    ) {
        val fields = typed
        if (fields != null) {
            val blue = MaterialTheme.colorScheme.primaryContainer
            val colors = TimePickerDefaults.colors(periodSelectorSelectedContainerColor = blue, periodSelectorSelectedContentColor = MaterialTheme.colorScheme.onPrimaryContainer)
            TimeInput(fields, Modifier.padding(top = 10.dp), colors)
        } else {
            TimeWheels(time) { time = it }
            BarButton(t("Type the time")) {
                LateTaps.ignore() // the answers come to the same place
                typed = TypedTime(TimePickerState(time / 60 % 24, time % 60, Clock.is24Hour))
            }
        }
    }
}

/** A typed hour leaves AM and PM as they are. Material takes every hour up to 11 for one in the morning. */
@OptIn(ExperimentalMaterial3Api::class)
internal class TypedTime(private val own: TimePickerState) : TimePickerState by own {
    override var hour: Int
        get() = own.hour
        set(value) {
            val afternoon = isAfternoon
            own.hour = value
            if (!is24hour) isAfternoon = afternoon
        }
}

@Composable
fun TimeRow(label: String, minuteOfDay: Int, onChange: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    ValueRow(label, Clock.text(minuteOfDay)) { open = true }
    if (open) ClockDialog(label, minuteOfDay, onClose = { open = false }, onPick = onChange)
}

// ---- Words and people ----

/** Asks for one name or word. [exact]: it counts letter by letter, so the keyboard changes nothing about it. */
@Composable
fun TypeDialog(
    title: String, label: String, note: String? = null, start: String = "", yes: String = t("Add"), exact: Boolean = false, onClose: () -> Unit, onAdd: (String) -> Unit,
) {
    var text by remember { mutableStateOf(start) }
    Alert(
        title, note, onClose, wide = true,
        answers = listOf(
            Answer(t("Cancel"), onClick = onClose),
            Answer(yes, strong = true, enabled = text.isNotBlank()) { onAdd(text.trim()); onClose() },
        ),
    ) {
        Box(Modifier.padding(top = 8.dp).clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceVariant)) {
            InputRow(label, text, keyboard = if (exact) KeyboardType.Email else KeyboardType.Text, ready = true) { text = it }
        }
    }
}

/** Opens the phone's contacts and gives back a number with its name. */
@Composable
fun rememberContactPicker(onPick: (number: String, name: String) -> Unit): () -> Unit {
    val ctx = LocalContext.current
    val picked by rememberUpdatedState(onPick)
    val contacts = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { answer ->
        val uri = answer.data?.data ?: return@rememberLauncherForActivityResult
        runCatching {
            ctx.contentResolver.query(uri, arrayOf(Phone.NUMBER, Phone.DISPLAY_NAME), null, null, null)?.use { row ->
                if (row.moveToFirst()) picked((row.getString(0) ?: "").filter { it.isDigit() || it == '+' }, row.getString(1) ?: "")
            }
        }
    }
    return {
        try {
            contacts.launch(Intent(Intent.ACTION_PICK).apply { type = Phone.CONTENT_TYPE })
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(ctx, t("This phone has no contacts app. Type the number instead."), Toast.LENGTH_LONG).show()
        }
    }
}

// ---- Places ----

/** Where: the phone's own location or an address, then a name and how near counts. Changes take effect at once. */
@Composable
fun PlaceSheet(title: String, place: Place, onClose: () -> Unit, onChange: (Place) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val set by rememberUpdatedState(onChange)
    val now by rememberUpdatedState(place)
    var query by remember { mutableStateOf("") }
    var status by remember { mutableStateOf<String?>(null) }
    var found by remember { mutableStateOf(emptyList<Address>()) }

    // What is being looked up. Whatever is looked up or chosen next takes its place.
    var looking by remember { mutableStateOf<Job?>(null) }
    fun look(how: suspend () -> Unit) {
        looking?.cancel()
        looking = scope.launch { how() }
    }

    fun here() = look {
        status = t("Finding your location…")
        val spot = placeHere(ctx)
        status = if (spot == null) t("Couldn't get a location. Check that Location is on and allowed.") else null
        if (spot != null) set(spot.copy(radius = now.radius))
    }

    fun search() {
        if (query.isNotBlank()) look {
            status = t("Searching…")
            found = addresses(ctx, query.trim())
            status = if (found.isEmpty()) t("No match for “%s”.", query.trim()) else null
        }
    }

    val allow = rememberAllow { if (Permissions.granted(ctx, Permissions.FINE_LOCATION)) here() }
    Sheet(title, onClose, top = { SearchField(query, { query = it }, t("Search address"), onSearch = { search() }) }) { _ ->
        item {
            Group(Modifier.padding(top = 8.dp)) {
                if (query.isNotBlank()) ActionRow(t("Find “%s”", query.trim()), Icons.Rounded.Search) { search() }
                found.forEach { address ->
                    val name = address.shortName() ?: query
                    ActionRow(name, Icons.Rounded.Place, address.getAddressLine(0)?.takeIf { it != name }) {
                        LateTaps.ignore() // the chosen place comes up under the finger
                        looking?.cancel()
                        status = null
                        set(now.copy(name = name, lat = address.latitude, lng = address.longitude))
                        found = emptyList()
                        query = ""
                    }
                }
                ActionRow(t("Use current location"), Icons.Rounded.MyLocation) {
                    if (Permissions.granted(ctx, Permissions.FINE_LOCATION)) here() else allow(listOf(Permissions.FINE_LOCATION))
                }
            }
        }
        status?.let { item { Note(it, Modifier.padding(top = 10.dp).semantics { liveRegion = LiveRegionMode.Polite }) } }
        if (place.isSet) {
            item {
                Group(title = t("Chosen place"), note = t("Phones notice arriving and leaving best from about 150 m.")) {
                    InputRow(t("Place name"), place.name) { onChange(place.copy(name = it)) }
                    SliderRow(t("Radius"), place.radius, (100..2000 step 50).toList(), { t("%d m", it) }) { onChange(place.copy(radius = it)) }
                    NoteRow(numbers("%.5f, %.5f".format(Locale.ROOT, place.lat, place.lng)))
                }
            }
        }
    }
}

/** Where the phone is, called by its address, or null if that can't be found out. */
suspend fun placeHere(ctx: Context): Place? = Locations.current(ctx)?.let {
    val name = withTimeoutOrNull(5_000) { nameOf(ctx, it.latitude, it.longitude) }
    Place(name ?: t("Current location"), it.latitude, it.longitude)
}

fun Address.shortName(): String? =
    listOfNotNull(thoroughfare?.let { street -> subThoroughfare?.let { "$street $it" } ?: street }, locality)
        .joinToString(", ").ifBlank { getAddressLine(0) }

suspend fun addresses(ctx: Context, query: String): List<Address> = suspendCancellableCoroutine { cont ->
    if (!Geocoder.isPresent()) return@suspendCancellableCoroutine cont.resume(emptyList())
    Geocoder(ctx, Locale.getDefault()).getFromLocationName(query, 5, object : Geocoder.GeocodeListener {
        override fun onGeocode(addresses: MutableList<Address>) = cont.resume(addresses.filter { it.hasLatitude() && it.hasLongitude() })
        override fun onError(errorMessage: String?) = cont.resume(emptyList())
    })
}

private suspend fun nameOf(ctx: Context, lat: Double, lng: Double): String? = suspendCancellableCoroutine { cont ->
    if (!Geocoder.isPresent()) return@suspendCancellableCoroutine cont.resume(null)
    Geocoder(ctx, Locale.getDefault()).getFromLocation(lat, lng, 1, object : Geocoder.GeocodeListener {
        override fun onGeocode(addresses: MutableList<Address>) = cont.resume(addresses.firstOrNull()?.shortName())
        override fun onError(errorMessage: String?) = cont.resume(null)
    })
}
