package com.tuvin.pixelautomations.classic

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.tuvin.pixelautomations.BuildConfig
import com.tuvin.pixelautomations.actions.ShizukuShell
import com.tuvin.pixelautomations.car.CarService
import com.tuvin.pixelautomations.car.CarWords
import com.tuvin.pixelautomations.car.openAndroidAuto
import com.tuvin.pixelautomations.editor.AliveWords
import com.tuvin.pixelautomations.editor.AppViewModel
import com.tuvin.pixelautomations.editor.grants
import com.tuvin.pixelautomations.editor.languages
import com.tuvin.pixelautomations.editor.lastReaction
import com.tuvin.pixelautomations.editor.openFirst
import com.tuvin.pixelautomations.editor.openSettings
import com.tuvin.pixelautomations.editor.outcome
import com.tuvin.pixelautomations.editor.points
import com.tuvin.pixelautomations.editor.problemOf
import com.tuvin.pixelautomations.engine.Engine
import com.tuvin.pixelautomations.engine.Notifications
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.RunLogRow
import com.tuvin.pixelautomations.setup.Connections
import com.tuvin.pixelautomations.setup.I18n
import com.tuvin.pixelautomations.setup.Makers
import com.tuvin.pixelautomations.setup.Permissions
import com.tuvin.pixelautomations.setup.Updates
import com.tuvin.pixelautomations.setup.t
import com.tuvin.pixelautomations.ui.LateTaps
import com.tuvin.pixelautomations.ui.ThemeMode
import com.tuvin.pixelautomations.ui.ThemeSettings
import com.tuvin.pixelautomations.ui.reachable
import com.tuvin.pixelautomations.voice.Voice
import com.tuvin.pixelautomations.voice.VoiceWords

/** [refresh]: changes when permissions may have changed. [onUnblock]: asks Android not to hold the app back to save battery. */
@Composable
fun SettingsScreen(refresh: Int, onBack: () -> Unit, onConnections: () -> Unit, onCar: () -> Unit, onAlive: () -> Unit, onUnblock: () -> Unit) =
    CardPage(t("Settings"), start = { TextButton(onBack) { Text(t("Back")) } }) {
        val ctx = LocalContext.current
        TitledCard(t("Updates")) {
            val step = Updates.step
            step.says()?.let { Small(it, Modifier.reachable().semantics { liveRegion = LiveRegionMode.Polite }) }
            step.more()?.let { Small(it, Modifier.reachable(), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            OutlinedButton({
                LateTaps.ignore() // the same button does something else next
                Updates.tap(ctx)
            }, Modifier.fillMaxWidth()) { Text(step.button()) }
        }
        TitledCard(t("Language")) {
            Choices(languages(), I18n.setting) {
                I18n.set(ctx, it)
                Notifications.createChannels(ctx) // their names are in the app's language too
                Engine.sync(ctx) // and so are those outside the app
            }
        }
        TitledCard(t("Theme")) {
            val modes = listOf(t("System") to ThemeMode.SYSTEM, t("Light") to ThemeMode.LIGHT, t("Dark") to ThemeMode.DARK, t("AMOLED (black)") to ThemeMode.AMOLED)
            Choices(modes, ThemeSettings.mode) { ThemeSettings.set(ctx, it) }
        }
        TitledCard(t("Design")) {
            Choices(listOf(t("New") to false, t("Classic") to true), ThemeSettings.classic) { ThemeSettings.setClassic(ctx, it) }
            Small(t("Classic is how Cuelet looked up to version 0.1.2."), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TitledCard(t("Experimental")) {
            OnOff(t("Shortcuts by Voice"), Voice.on) { Voice.set(ctx, it) }
            Small(VoiceWords.about, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LinkCard(t("Connections"), t("Home Assistant and Shizuku"), onConnections)
        LinkCard(t("Android Auto"), t("Shortcuts on the car's screen"), onCar)
        LinkCard(t("Keep Cuelet Running"), AliveWords.about, onAlive)
        TitledCard(t("Permissions")) {
            Small(t("Grant what the features you use need. Tap an item to fix it."), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Column {
                grants(refresh, onConnections, onUnblock).forEach { grant ->
                    Row(
                        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = grant.onTap).semantics { stateDescription = grant.state }.heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            if (grant.given) Icons.Filled.CheckCircle else Icons.Outlined.RadioButtonUnchecked, null, Modifier.size(22.dp),
                            tint = if (grant.given) Tint.Green else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(grant.name, Modifier.padding(start = 12.dp))
                    }
                }
            }
        }
        Small(t("Version %s", BuildConfig.VERSION_NAME), Modifier.reachable())
    }

@Composable
private fun TitledCard(title: String, content: @Composable ColumnScope.() -> Unit) = Card(Modifier.fillMaxWidth()) {
    Column(Modifier.padding(16.dp), Arrangement.spacedBy(4.dp)) {
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        content()
    }
}

/** A card that opens a page. */
@Composable
private fun LinkCard(title: String, about: String, onClick: () -> Unit) = Card(onClick, Modifier.fillMaxWidth()) {
    Column(Modifier.padding(16.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Small(about)
    }
}

/** The switch for the shortcuts in the car, and what has to be done once in Android Auto itself. */
@Composable
fun CarScreen(onBack: () -> Unit) = CardPage(t("Android Auto"), start = { TextButton(onBack) { Text(t("Back")) } }) {
    val ctx = LocalContext.current
    var on by remember { mutableStateOf(CarService.isOn(ctx)) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
            OnOff(t("Show Shortcuts in Android Auto"), on) { on = it; CarService.turn(ctx, it) }
            Small(CarWords.aTap)
            Small(CarWords.voice)
        }
    }
    TitledCard(t("Once, in Android Auto")) {
        if (remember { CarService.hasAndroidAuto(ctx) }) {
            Small(CarWords.hidden, Modifier.reachable())
            CarWords.steps.forEachIndexed { i, step -> Item("${i + 1}.", step, Modifier.reachable()) }
            Small(CarWords.names)
            OutlinedButton({ openAndroidAuto(ctx) }, Modifier.fillMaxWidth()) { Text(t("Open Android Auto's Settings")) }
        } else Text(CarWords.missing, Modifier.reachable())
    }
    TitledCard(t("Not shown in the car")) { CarWords.notShown.forEach { Item("•", it, Modifier.reachable()) } }
}

/** What could stop Cuelet on this phone, and what to do about it. [log]: what ran, the latest first. The other parameters are those of [points]. */
@Composable
fun AliveScreen(refresh: Int, all: List<Automation>, log: List<RunLogRow>, onBack: () -> Unit, onUnblock: () -> Unit) =
    CardPage(t("Keep Cuelet Running"), start = { TextButton(onBack) { Text(t("Back")) } }) {
        val ctx = LocalContext.current
        val points = points(refresh, all, onUnblock)
        var done by remember { mutableStateOf(Makers.isDone(ctx)) }
        Text(outcome(points).second, Modifier.reachable().semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.titleMedium)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                points.forEach { point ->
                    Row(
                        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = point.onTap).heightIn(min = 48.dp).padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val (icon, color) = when (point.fine) {
                            true -> Icons.Filled.CheckCircle to Tint.Green
                            false -> Icons.Filled.ErrorOutline to Tint.Amber
                            null -> Icons.Outlined.RadioButtonUnchecked to MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Icon(icon, null, Modifier.size(22.dp), tint = color)
                        Column(Modifier.padding(start = 12.dp)) {
                            Text(point.name)
                            Small(point.state, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        lastReaction(log)?.let { Small(it, Modifier.reachable()) }
        Makers.find()?.let { (name, maker) ->
            TitledCard(name) {
                Text(maker.todo(), Modifier.reachable())
                OutlinedButton({ openFirst(ctx, maker.pages) }, Modifier.fillMaxWidth()) { Text(t("Open %s Settings", name)) }
                OutlinedButton({ openSettings(ctx, Permissions.BATTERY) }, Modifier.fillMaxWidth()) { Text(t("Open App Info")) }
                Check(t("I Did This"), done) { done = it; Makers.done(ctx, it) }
                Small(AliveWords.unseen, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Small(AliveWords.forceStop, Modifier.reachable())
    }

/** A line of a list with its number or its dot. */
@Composable
private fun Item(mark: String, text: String, modifier: Modifier = Modifier) = Row(
    modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(vertical = 4.dp), Arrangement.spacedBy(10.dp),
) {
    Text(mark, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(text)
}

/** Addresses and secrets for some actions. Done keeps them, on this phone only. */
@Composable
fun ConnectionsScreen(vm: AppViewModel, refresh: Int, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val store = remember { Connections(ctx) }
    val kept = store.homeAssistantUrl to store.homeAssistantToken
    fun typed() = vm.typed ?: kept
    val (url, token) = typed()
    var asking by remember { mutableStateOf(false) }
    fun leave() { if (typed() != kept) asking = true else onClose() }
    fun done() {
        typed().let { (address, secret) -> store.homeAssistantUrl = address; store.homeAssistantToken = secret }
        onClose()
    }
    BackHandler { leave() }
    CardPage(
        t("Connections"), start = { TextButton(::leave) { Text(t("Cancel")) } },
        end = { TextButton({ done() }) { Text(t("Done")) } },
    ) {
        Small(t("Stored only on this phone, never in exports."), color = MaterialTheme.colorScheme.onSurfaceVariant)
        ServiceCard(t("Home Assistant"), Icons.Filled.Home, Tint.Cyan) {
            Field(t("Address"), url, hint = "http://homeassistant.local:8123", keyboard = KeyboardType.Uri) { vm.typed = typed().copy(first = it) }
            problemOf(url)?.let { Wrong(it) }
            Field(t("Long-lived access token"), token, keyboard = KeyboardType.Password) { vm.typed = typed().copy(second = it) }
        }
        ServiceCard(t("Shizuku"), Icons.Filled.Terminal, Tint.Orange) {
            val running = remember(refresh) { ShizukuShell.available() }
            val allowed = remember(refresh) { ShizukuShell.permitted() }
            val (state, color) = when {
                !running -> t("Not running. Open Shizuku and start it (again after each reboot).") to Tint.Red
                !allowed -> t("Running, but Cuelet isn't allowed yet.") to Tint.Amber
                else -> t("Running and allowed.") to Tint.Green
            }
            Row(Modifier.reachable(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(9.dp).background(color, CircleShape))
                Text(state, Modifier.padding(start = 10.dp), style = MaterialTheme.typography.bodyMedium)
            }
            if (running && !allowed) OutlinedButton({ ShizukuShell.requestPermission() }) { Text(t("Allow")) }
        }
    }
    if (asking) Question(t("Discard your changes?"), yes = t("Discard Changes"), onYes = onClose, no = t("Keep Editing"), onClose = { asking = false })
}

@Composable
private fun ServiceCard(title: String, icon: ImageVector, color: Color, content: @Composable ColumnScope.() -> Unit) =
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Tile(icon, color, 36.dp)
                Text(title, Modifier.padding(start = 12.dp).semantics { heading() }, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
            }
            content()
        }
    }
