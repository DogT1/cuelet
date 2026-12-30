package com.tuvin.pixelautomations.editor

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.tuvin.pixelautomations.BuildConfig
import com.tuvin.pixelautomations.actions.ShizukuShell
import com.tuvin.pixelautomations.engine.Engine
import com.tuvin.pixelautomations.engine.Notifications
import com.tuvin.pixelautomations.setup.AppLanguage
import com.tuvin.pixelautomations.setup.Connections
import com.tuvin.pixelautomations.setup.I18n
import com.tuvin.pixelautomations.setup.Permissions
import com.tuvin.pixelautomations.setup.Updates
import com.tuvin.pixelautomations.setup.t
import com.tuvin.pixelautomations.ui.ActionRow
import com.tuvin.pixelautomations.ui.BackButton
import com.tuvin.pixelautomations.ui.ChoiceRow
import com.tuvin.pixelautomations.ui.Glyphs
import com.tuvin.pixelautomations.ui.Group
import com.tuvin.pixelautomations.ui.InputRow
import com.tuvin.pixelautomations.ui.LateTaps
import com.tuvin.pixelautomations.ui.LinkRow
import com.tuvin.pixelautomations.ui.MenuRow
import com.tuvin.pixelautomations.ui.Note
import com.tuvin.pixelautomations.ui.NoteRow
import com.tuvin.pixelautomations.ui.Page
import com.tuvin.pixelautomations.ui.SwitchRow
import com.tuvin.pixelautomations.ui.TabSwipes
import com.tuvin.pixelautomations.ui.ThemeMode
import com.tuvin.pixelautomations.ui.ThemeSettings
import com.tuvin.pixelautomations.ui.reachable
import com.tuvin.pixelautomations.ui.signals
import com.tuvin.pixelautomations.ui.withText
import com.tuvin.pixelautomations.voice.Voice
import com.tuvin.pixelautomations.voice.VoiceWords

/** [refresh]: changes when permissions may have changed. [onUnblock]: asks Android not to hold the app back to save battery. */
@Composable
fun SettingsPage(
    refresh: Int, onBack: () -> Unit, onTutorial: () -> Unit, onConnections: () -> Unit, onCar: () -> Unit, onExport: () -> Unit, onImport: () -> Unit,
    onAlive: () -> Unit, onUnblock: () -> Unit,
) {
    val ctx = LocalContext.current
    val grants = grants(refresh, onConnections, onUnblock)

    Page(t("Settings"), start = { BackButton(t("All Shortcuts"), onBack) }) {
        item { Group(Modifier.padding(bottom = 22.dp)) { LinkRow(t("How to Use Cuelet"), onClick = onTutorial) } }
        item {
            val step = Updates.step
            Group(Modifier.padding(bottom = 22.dp)) {
                step.says()?.let { NoteRow(it, Modifier.fillMaxWidth().reachable().semantics { liveRegion = LiveRegionMode.Polite }) }
                step.more()?.let { NoteRow(it, Modifier.fillMaxWidth().reachable()) }
                ActionRow(step.button()) {
                    LateTaps.ignore() // the same row does something else next
                    Updates.tap(ctx)
                }
            }
        }
        item {
            Group {
                MenuRow(t("Language"), languages(), I18n.setting) {
                    I18n.set(ctx, it)
                    Notifications.createChannels(ctx) // their names are in the app's language too
                    Engine.sync(ctx) // and so are those outside the app
                }
            }
        }
        item {
            Group(title = t("Theme")) {
                fun pick(mode: ThemeMode) = ThemeSettings.set(ctx, mode)
                ChoiceRow(t("System"), ThemeSettings.mode == ThemeMode.SYSTEM) { pick(ThemeMode.SYSTEM) }
                ChoiceRow(t("Light"), ThemeSettings.mode == ThemeMode.LIGHT) { pick(ThemeMode.LIGHT) }
                ChoiceRow(t("Dark"), ThemeSettings.mode == ThemeMode.DARK) { pick(ThemeMode.DARK) }
                ChoiceRow(t("AMOLED (black)"), ThemeSettings.mode == ThemeMode.AMOLED) { pick(ThemeMode.AMOLED) }
            }
        }
        item {
            Group(title = t("Design"), note = t("Classic is how Cuelet looked up to version 0.1.2.")) {
                ChoiceRow(t("New"), !ThemeSettings.classic) { ThemeSettings.setClassic(ctx, false) }
                ChoiceRow(t("Classic"), ThemeSettings.classic) { ThemeSettings.setClassic(ctx, true) }
            }
        }
        item {
            Group(Modifier.padding(top = 22.dp), note = t("While this is off, swiping an automation to the side deletes it.")) {
                SwitchRow(t("Swipe Between Tabs"), TabSwipes.on) { TabSwipes.set(ctx, it) }
            }
        }
        item {
            Group(title = t("Experimental"), note = VoiceWords.about) { SwitchRow(t("Shortcuts by Voice"), Voice.on) { Voice.set(ctx, it) } }
        }
        item {
            Group(Modifier.padding(top = 22.dp)) {
                LinkRow(t("Connections"), note = t("Home Assistant and Shizuku"), onClick = onConnections)
                LinkRow(t("Android Auto"), note = t("Shortcuts on the car's screen"), onClick = onCar)
            }
        }
        item {
            val note = t("One file with all shortcuts and everything in them, such as phone numbers, places and web requests. What you typed in Connections isn't in it.")
            Group(title = t("Backup"), note = note, inset = 28.dp + 22.dp.withText()) {
                ActionRow(t("Export to a file…"), Icons.Rounded.FileUpload, onClick = onExport)
                ActionRow(t("Import from a file…"), Icons.Rounded.FileDownload, onClick = onImport)
            }
        }
        item { Group(Modifier.padding(top = 22.dp)) { LinkRow(t("Keep Cuelet Running"), note = AliveWords.about, onClick = onAlive) } }
        item {
            Group(title = t("Permissions"), note = t("Grant what the features you use need. Tap an item to fix it."), inset = 28.dp + 24.dp.withText()) {
                grants.forEach {
                    LinkRow(
                        it.name, note = it.state,
                        icon = {
                            Icon(
                                if (it.given) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, null, Modifier.size(24.dp.withText()),
                                tint = if (it.given) MaterialTheme.signals.good else MaterialTheme.colorScheme.outline,
                            )
                        },
                        onClick = it.onTap,
                    )
                }
            }
        }
        item { Note(t("Version %s", BuildConfig.VERSION_NAME), Modifier.padding(top = 24.dp).reachable()) }
    }
}

/** Each in its own language, to be found whatever is chosen now. */
fun languages(): List<Pair<String, AppLanguage>> = listOf(
    t("Phone language") to AppLanguage.SYSTEM, "English" to AppLanguage.ENGLISH, "עברית" to AppLanguage.HEBREW, "Русский" to AppLanguage.RUSSIAN,
    "Deutsch" to AppLanguage.GERMAN, "Français" to AppLanguage.FRENCH, "Español" to AppLanguage.SPANISH, "Italiano" to AppLanguage.ITALIAN,
)

/** A permission in the list of all. [state] says whether it is [given]. A tap asks for it or opens the page where it can be changed. */
class Grant(val name: String, val given: Boolean, val state: String, val onTap: () -> Unit)

/** Every permission the app can use. The parameters are those of [SettingsPage]. */
@Composable
fun grants(refresh: Int, onConnections: () -> Unit, onUnblock: () -> Unit): List<Grant> {
    val ctx = LocalContext.current
    var answers by remember { mutableIntStateOf(0) }
    val allow = rememberAllow { answers++ }
    val granted = remember(refresh, answers) { Permissions.all().associateWith { Permissions.granted(ctx, it) } }
    fun fix(permission: String) = when (permission) {
        Permissions.HOME_ASSISTANT, Permissions.SHIZUKU -> onConnections()
        Permissions.BATTERY -> onUnblock()
        // Android wants location while using the app before it offers “all the time”.
        Permissions.BACKGROUND_LOCATION -> allow(listOf(if (granted[Permissions.FINE_LOCATION] == true) permission else Permissions.FINE_LOCATION))
        else -> allow(listOf(permission))
    }
    return granted.map { (permission, there) ->
        val own = permission == Permissions.HOME_ASSISTANT || permission == Permissions.SHIZUKU // set up here, not in Android's settings
        val state = if (own) { if (there) t("Set up") else t("Not set up") } else if (there) t("Allowed") else t("Not allowed")
        Grant(Permissions.describe(permission), there, state) { if (there && !own) openSettings(ctx, permission) else fix(permission) }
    }
}

/** What is wrong with a web [address] as far as it is typed, or null. */
fun problemOf(address: String): String? {
    val starts = listOf("http://", "https://")
    val fine = starts.any { address.trim().startsWith(it, ignoreCase = true) || it.startsWith(address.trim(), ignoreCase = true) }
    return if (fine) null else t("It has to begin with %s or %s", starts[0], starts[1])
}

/** Addresses and secrets for some actions. What is typed is kept at once, on this phone only. [from]: the page that Back leads to. */
@Composable
fun ConnectionsPage(refresh: Int, from: String, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val store = remember { Connections(ctx) }
    var url by remember { mutableStateOf(store.homeAssistantUrl) }
    var token by remember { mutableStateOf(store.homeAssistantToken) }
    // A slip in the token can't be seen, and Home Assistant shows a token only once.
    val before = remember { url to token }
    fun keep(address: String, secret: String) { url = address; token = secret; store.homeAssistantUrl = address; store.homeAssistantToken = secret }
    val running = remember(refresh) { ShizukuShell.available() }
    val allowed = remember(refresh) { ShizukuShell.permitted() }

    Page(t("Connections"), start = { BackButton(from, onBack) }) {
        item {
            Group(title = t("Home Assistant"), note = t("Stored only on this phone, never in exports.")) {
                InputRow(t("Address"), url, hint = "http://homeassistant.local:8123", keyboard = KeyboardType.Uri, problem = problemOf(url)) { keep(it, token) }
                InputRow(t("Long-lived access token"), token, hint = t("Not set"), secret = true) { keep(url, it) }
                if (before != "" to "" && before != url to token) ActionRow(t("Undo Changes"), Glyphs.Undo) { keep(before.first, before.second) }
            }
        }
        item {
            Group(title = t("Shizuku")) {
                NoteRow(
                    when {
                        !running -> t("Not running. Open Shizuku and start it (again after each reboot).")
                        !allowed -> t("Running, but Cuelet isn't allowed yet.")
                        else -> t("Running and allowed.")
                    },
                    Modifier.fillMaxWidth().reachable(),
                )
                if (running && !allowed) ActionRow(t("Allow")) { ShizukuShell.requestPermission() }
            }
        }
    }
}
