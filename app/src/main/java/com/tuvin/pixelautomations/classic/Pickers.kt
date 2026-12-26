package com.tuvin.pixelautomations.classic

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.tuvin.pixelautomations.editor.addresses
import com.tuvin.pixelautomations.editor.installedApps
import com.tuvin.pixelautomations.editor.placeHere
import com.tuvin.pixelautomations.editor.rememberAllow
import com.tuvin.pixelautomations.editor.shortName
import com.tuvin.pixelautomations.editor.tagScan
import com.tuvin.pixelautomations.model.AppRef
import com.tuvin.pixelautomations.model.Place
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.setup.Clock
import com.tuvin.pixelautomations.setup.Permissions
import com.tuvin.pixelautomations.setup.numbers
import com.tuvin.pixelautomations.setup.t
import com.tuvin.pixelautomations.ui.Capped
import java.util.Locale
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** A time, in minutes since midnight, on a button that opens a clock face to set it. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TimeField(label: String, minuteOfDay: Int, onChange: (Int) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val time = Clock.text(minuteOfDay)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, Modifier.align(Alignment.CenterVertically).clearAndSetSemantics {}, style = MaterialTheme.typography.bodyLarge)
        OutlinedButton({ open = true }, Modifier.semantics { contentDescription = "$label: $time" }) { Text(time, style = MaterialTheme.typography.titleLarge) }
    }
    if (open) {
        val clock = rememberTimePickerState(minuteOfDay / 60 % 24, minuteOfDay % 60, Clock.is24Hour)
        Question(
            title = null, yes = t("Done"),
            onYes = {
                val picked = clock.hour * 60 + clock.minute
                if (picked != minuteOfDay % (24 * 60)) onChange(picked) // 24:00 stays what it is
            },
            no = t("Cancel"), onClose = { open = false },
        ) { Capped { TimePicker(clock, Modifier.verticalScroll(rememberScrollState())) } }
    }
}

/** Where: the phone's own location or an address, with a name and how near counts. */
@Composable
fun PlacePicker(title: String, place: Place, onChange: (Place) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val now by rememberUpdatedState(place)
    val set by rememberUpdatedState(onChange)
    var query by rememberSaveable { mutableStateOf("") }
    var status by remember { mutableStateOf<String?>(null) }

    // What is looked up next takes the place of what is being looked up.
    var looking by remember { mutableStateOf<Job?>(null) }
    fun look(doing: String, failed: String, how: suspend () -> Place?) {
        looking?.cancel()
        status = doing
        looking = scope.launch {
            val found = how()
            status = if (found == null) failed else null
            if (found != null) set(found.copy(radius = now.radius))
        }
    }
    fun here() = look(t("Finding your location…"), t("Couldn't get a location. Check that Location is on and allowed.")) { placeHere(ctx) }
    fun search() {
        val words = query.trim()
        if (words.isNotEmpty()) look(t("Searching…"), t("No match for “%s”.", words)) {
            addresses(ctx, words).firstOrNull()?.let { Place(it.shortName() ?: words, it.latitude, it.longitude) }?.also { query = "" }
        }
    }
    val allow = rememberAllow { if (Permissions.granted(ctx, Permissions.FINE_LOCATION)) here() }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Label(title)
        if (place.isSet) {
            Field(t("Place name"), place.name) { onChange(place.copy(name = it)) }
            Small(numbers("%.5f, %.5f".format(Locale.ROOT, place.lat, place.lng)))
            Amount(t("Radius"), place.radius, (100..2000 step 50).toList(), { "${t("Radius")}: ${t("%d m", it)}" }, MaterialTheme.typography.bodyMedium) {
                onChange(place.copy(radius = it))
            }
        }
        OutlinedButton({ if (Permissions.granted(ctx, Permissions.FINE_LOCATION)) here() else allow(listOf(Permissions.FINE_LOCATION)) }) {
            Text(t("Use current location"))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Field(t("Search address"), query, Modifier.weight(1f), enter = ImeAction.Search, onEnter = ::search) { query = it }
            TextButton(::search, enabled = query.isNotBlank()) { Text(t("Find")) }
        }
        status?.let { Small(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
    }
}

/** The phone's apps below a field to search in them. One of them, or [many]. */
@Composable
fun AppPicker(chosen: List<AppRef>, many: Boolean, onChange: (List<AppRef>) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    val all = installedApps()
    var query by rememberSaveable { mutableStateOf("") }
    Field(t("Search apps"), query) { query = it }
    if (all == null) CircularProgressIndicator(Modifier.padding(16.dp).align(Alignment.CenterHorizontally))
    // What is chosen stands on top. While others are ticked nothing moves, only with the next search.
    val shown = remember(all, query) {
        chosen + all.orEmpty().filter { app -> chosen.none { it.pkg == app.pkg } && app.name.contains(query.trim(), ignoreCase = true) }.take(40)
    }
    Column(Modifier.fillMaxWidth()) {
        shown.forEach { app ->
            val on = chosen.any { it.pkg == app.pkg }
            if (many) Check(app.name, on) { onChange(if (on) chosen.filterNot { it.pkg == app.pkg } else chosen + app) }
            else Choice(app.name, on) { onChange(listOf(app)) }
        }
    }
}

/** The tag that a trigger waits for: a button to scan one, and a name for it. */
@Composable
fun NfcPicker(trigger: Trigger.Nfc, onChange: (Trigger) -> Unit) {
    val scan = tagScan { onChange(trigger.copy(tagId = it)) }
    val none = trigger.tagId.isBlank()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        scan.problem?.let { Small(it) }
        Text(if (none) t("No tag scanned yet.") else t("Tag ID: %s", trigger.tagId), style = MaterialTheme.typography.bodyMedium)
        Check(t("Write tag"), scan.write, onChange = scan.onWrite)
        Small(t("Needed if the tag already holds a link. Erases what is on it."))
        OutlinedButton(scan.onTap, enabled = scan.problem == null) {
            Text(if (scan.going) t("Cancel scan") else if (none) t("Scan tag") else t("Scan again"))
        }
        scan.state?.let { Small(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
    }
    Field(t("Tag name"), trigger.name, hint = t("NFC tag")) { onChange(trigger.copy(name = it)) }
}
