package com.tuvin.pixelautomations.car

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tuvin.pixelautomations.setup.t
import com.tuvin.pixelautomations.ui.ActionRow
import com.tuvin.pixelautomations.ui.BackButton
import com.tuvin.pixelautomations.ui.Group
import com.tuvin.pixelautomations.ui.Note
import com.tuvin.pixelautomations.ui.NoteRow
import com.tuvin.pixelautomations.ui.Page
import com.tuvin.pixelautomations.ui.SwitchRow
import com.tuvin.pixelautomations.ui.reachable

/** What there is to say about the car, in both designs. */
object CarWords {
    val aTap get() = t("A tap on the car's screen runs a shortcut at once. One that sends a message asks first. Switching the car off may end one that is still running.")
    val voice get() = t("In the car, asking by voice may work too, with the assistant in English: “Play Good Night on Cuelet”. A shortcut that sends a message then runs without asking, if you say its exact name.")
    val hidden get() = t("Android Auto hides apps that don't come from the Play Store until you allow them.")
    val steps get() = listOf(
        t("Open Android Auto's settings with the button below."),
        t("At the bottom, tap “Version” and then “Version and permission info” ten times. Say yes when it asks about development settings."),
        t("Tap the three dots at the top, then “Developer settings”."),
        t("Turn on “Unknown sources”."),
        t("Connect the phone to the car again and open Cuelet there. If it isn't among the apps, tick it in Android Auto's settings, under “Customize launcher”."),
    )
    val names get() = t("The names there may differ a little from phone to phone.")
    val missing get() = t("This phone came without Android Auto. Cuelet doesn't work with one that was installed later.")
    val notShown get() = listOf(
        t("Shortcuts that need you at the phone: with Choose from Menu or Ring Until Stopped, with a location by WhatsApp or Telegram, or with something still missing."),
        t("Those that open something or set an alarm or a timer, while “Cuelet: App trigger” is off in Accessibility."),
        t("Those that set Wi-Fi, Bluetooth, mobile data, airplane mode, Dark Mode or Battery Saver, or force-stop an app, while Shizuku isn't running or doesn't allow Cuelet."),
    )
}

/** The switch for the shortcuts in the car, and what has to be done once in Android Auto itself. */
@Composable
fun CarPage(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var on by remember { mutableStateOf(CarService.isOn(ctx)) }
    val there = remember { CarService.hasAndroidAuto(ctx) }

    Page(t("Android Auto"), start = { BackButton(t("Settings"), onBack) }) {
        item { Group(note = CarWords.aTap) { SwitchRow(t("Show Shortcuts in Android Auto"), on) { on = it; CarService.turn(ctx, it) } } }
        item { Note(CarWords.voice, Modifier.padding(top = 8.dp)) }
        if (there) item {
            Group(title = t("Once, in Android Auto"), note = CarWords.names) {
                NoteRow(CarWords.hidden)
                CarWords.steps.forEachIndexed { i, step -> StepRow(i + 1, step) }
                ActionRow(t("Open Android Auto's Settings")) { openAndroidAuto(ctx) }
            }
        } else item { Note(CarWords.missing, Modifier.padding(top = 8.dp)) }
        item { Group(title = t("Not shown in the car")) { CarWords.notShown.forEach { NoteRow(it, Modifier.fillMaxWidth().reachable()) } } }
    }
}

@Composable
private fun StepRow(number: Int, text: String) = Row(
    Modifier.fillMaxWidth().reachable().semantics(mergeDescendants = true) {}.padding(horizontal = 16.dp, vertical = 11.dp), Arrangement.spacedBy(10.dp),
) {
    Text("$number.", color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(text)
}

/** The page behind “Additional settings in the app” in Android's own settings, or else what those say about Android Auto. */
fun openAndroidAuto(ctx: Context) {
    runCatching { ctx.startActivity(Intent(Intent.ACTION_APPLICATION_PREFERENCES).setPackage(CarService.ANDROID_AUTO)) }
        .onFailure { runCatching { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${CarService.ANDROID_AUTO}"))) } }
}
