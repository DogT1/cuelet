package com.tuvin.pixelautomations.editor

import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.service.notification.NotificationListenerService
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tuvin.pixelautomations.engine.AppWatchService
import com.tuvin.pixelautomations.engine.NotifListener
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.RunLogRow
import com.tuvin.pixelautomations.setup.Clock
import com.tuvin.pixelautomations.setup.I18n
import com.tuvin.pixelautomations.setup.Makers
import com.tuvin.pixelautomations.setup.Permissions
import com.tuvin.pixelautomations.setup.t
import com.tuvin.pixelautomations.ui.ActionRow
import com.tuvin.pixelautomations.ui.BackButton
import com.tuvin.pixelautomations.ui.Group
import com.tuvin.pixelautomations.ui.LinkRow
import com.tuvin.pixelautomations.ui.Note
import com.tuvin.pixelautomations.ui.NoteRow
import com.tuvin.pixelautomations.ui.Page
import com.tuvin.pixelautomations.ui.TickRow
import com.tuvin.pixelautomations.ui.reachable
import com.tuvin.pixelautomations.ui.signals
import com.tuvin.pixelautomations.ui.withText
import java.time.LocalDate
import kotlinx.coroutines.delay

/** What there is to say about keeping Cuelet running, in both designs. */
object AliveWords {
    val about get() = t("What could stop automations on this phone")
    val unseen get() = t("Android doesn't tell Cuelet whether this is set, so tick it off yourself.")
    val forceStop get() = t("“Force stop” in Android's settings, and on some phones also swiping Cuelet away from the recent apps, ends all automations until you open Cuelet again. Accessibility may have to be turned on again, too.")
}

/** Something that could stop Cuelet. [fine]: it doesn't, as [state] says, or null while nobody knows yet. A tap leads to where it can be changed. */
class Point(val name: String, val fine: Boolean?, val state: String, val onTap: () -> Unit)

/**
 * Everything of that kind that Android can be asked about. [all]: the saved automations. The two services are only in it if one of those needs
 * them. The other parameters are those of [SettingsPage].
 */
@Composable
fun points(refresh: Int, all: List<Automation>, onUnblock: () -> Unit): List<Point> {
    val ctx = LocalContext.current
    var answers by remember { mutableIntStateOf(0) }
    val allow = rememberAllow { answers++ }
    val given = remember(refresh, answers) {
        listOf(Permissions.BATTERY, Permissions.POST_NOTIFICATIONS, Permissions.NOTIFICATION_ACCESS, Permissions.ACCESSIBILITY).filter { Permissions.granted(ctx, it) }
    }
    val restricted = remember(refresh) { ctx.getSystemService(ActivityManager::class.java).isBackgroundRestricted }
    // Android never pauses an app with one of these two, and then its switch can't be changed.
    val exempt = remember(refresh) { ctx.packageManager.isAutoRevokeWhitelisted } || Permissions.NOTIFICATION_ACCESS in given || Permissions.ACCESSIBILITY in given
    val needed = remember(all) { all.filter { it.enabled }.flatMap { Permissions.needed(it, all) } }

    // Android connects the services a moment after Cuelet starts, or after they were allowed. Before that, nothing is wrong.
    var waited by remember(refresh) { mutableStateOf(false) }
    LaunchedEffect(refresh) {
        val listener = ComponentName(ctx, NotifListener::class.java)
        if (Permissions.NOTIFICATION_ACCESS in given && NotifListener.connected == null) runCatching { NotificationListenerService.requestRebind(listener) }
        delay(5_000)
        waited = true
    }

    fun point(name: String, fine: Boolean?, state: String, permission: String) = Point(name, fine, state) { openSettings(ctx, permission) }
    fun service(permission: String, runs: Boolean): Point {
        val name = Permissions.describe(permission)
        return when {
            permission !in given -> point(name, false, helpFor(permission).orEmpty(), permission)
            runs -> point(name, true, t("Running and allowed."), permission)
            !waited -> point(name, null, t("One moment…"), permission)
            else -> point(name, false, t("Allowed, but it isn't running. On the page that opens, turn it off and on again."), permission)
        }
    }
    return buildList {
        val battery = Permissions.BATTERY
        add(
            when {
                restricted -> point(
                    t("Battery"), false,
                    t("Restricted: Android stops automations in the background. On the page that opens, tap “Battery” or “App battery usage” and allow background usage."), battery,
                )
                battery in given -> point(t("Battery"), true, t("Unrestricted"), battery)
                else -> Point(t("Battery"), false, t("Optimised: Android may delay automations."), onUnblock)
            },
        )
        add(
            if (exempt) point(t("Unused apps"), true, t("Android won't pause Cuelet."), battery)
            else point(
                t("Unused apps"), false,
                t("Android may pause Cuelet if you don't open it for a few months. On the page that opens, turn off “Pause app activity if unused” or “Manage app if unused”."), battery,
            ),
        )
        val notify = Permissions.POST_NOTIFICATIONS
        add(
            if (notify in given) point(Permissions.describe(notify), true, t("Allowed"), notify)
            else Point(Permissions.describe(notify), false, t("Not allowed: Cuelet can't ask you anything, or tell you when a run fails.")) { allow(listOf(notify)) },
        )
        if (Permissions.NOTIFICATION_ACCESS in needed) add(service(Permissions.NOTIFICATION_ACCESS, NotifListener.connected != null))
        if (Permissions.ACCESSIBILITY in needed) add(service(Permissions.ACCESSIBILITY, AppWatchService.instance != null))
    }
}

/** What the [points] come to, and whether that is fine. The maker's own setting isn't in it, because nobody can ask for that. */
fun outcome(points: List<Point>): Pair<Boolean?, String> = when (val wrong = points.count { it.fine == false }) {
    0 -> if (points.any { it.fine == null }) null to t("One moment…") else true to t("Everything that Cuelet can check here is fine.")
    1 -> false to t("1 thing needs attention.")
    else -> false to t("%d things need attention.", wrong)
}

/** When Cuelet last did something that nobody tapped, or null: it shows that it works in the background. [rows]: the run log, the latest first. */
fun lastReaction(rows: List<RunLogRow>): String? = rows.firstOrNull { !it.tapped() }?.time()?.let {
    t("Cuelet last reacted to a trigger: %s", "${dayTitle(it.toLocalDate(), LocalDate.now())}, ${Clock.text(it.hour, it.minute)}")
}

/** Whether somebody's tap left this line. The log keeps its texts in the language the app had then. */
private fun RunLogRow.tapped(): Boolean {
    fun says(vararg reasons: String) = reasons.any { trigger in I18n.inAllLanguages(it) }
    // The last three are there when the settings went back because somebody changed the automation.
    return says("Run Now", "Android Auto", "Home screen", "Quick Settings", "Deleted", "Turned off", "Changed") || I18n.startsOf("Chose “%s”").any(trigger::startsWith) ||
        I18n.inAllLanguages("%s (confirmed)").any { trigger.endsWith(it.substringAfter("%s")) } ||
        // This one comes when a question is answered too late.
        result in I18n.inAllLanguages("Not run: what started it was forgotten, because Android closed Cuelet meanwhile")
}

/** Opens the first of these [pages] that the phone has and shows to other apps, or else Cuelet's own in Android's settings. */
fun openFirst(ctx: Context, pages: List<Intent>) {
    if (pages.none { runCatching { ctx.startActivity(it) }.isSuccess }) openSettings(ctx, Permissions.BATTERY)
}

/** What could stop Cuelet on this phone, and what to do about it. [from]: the page that Back leads to. [log]: what ran, the latest first. */
@Composable
fun AlivePage(refresh: Int, all: List<Automation>, log: List<RunLogRow>, from: String, onBack: () -> Unit, onUnblock: () -> Unit) {
    val ctx = LocalContext.current
    val points = points(refresh, all, onUnblock)
    val (fine, outcome) = outcome(points)
    var done by remember { mutableStateOf(Makers.isDone(ctx)) }

    Page(t("Keep Cuelet Running"), start = { BackButton(from, onBack) }) {
        item {
            Row(
                Modifier.fillMaxWidth().reachable().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
                    .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
                Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
            ) {
                Mark(fine)
                Text(outcome, style = MaterialTheme.typography.titleMedium)
            }
        }
        item {
            Group(note = lastReaction(log), inset = 28.dp + 24.dp.withText()) {
                points.forEach { LinkRow(it.name, note = it.state, icon = { Mark(it.fine) }, onClick = it.onTap) }
            }
        }
        Makers.find()?.let { (name, maker) ->
            item {
                Group(title = name, note = AliveWords.unseen) {
                    NoteRow(maker.todo(), Modifier.fillMaxWidth().reachable())
                    ActionRow(t("Open %s Settings", name)) { openFirst(ctx, maker.pages) }
                    ActionRow(t("Open App Info")) { openSettings(ctx, Permissions.BATTERY) }
                    TickRow(t("I Did This"), done, icon = { Mark(if (done) true else null) }) { done = it; Makers.done(ctx, it) }
                }
            }
        }
        item { Note(AliveWords.forceStop, Modifier.padding(top = 22.dp).reachable()) }
    }
}

/** A check mark for what is [fine], a warning for what isn't, and an empty circle while nobody knows. */
@Composable
private fun Mark(fine: Boolean?) = Icon(
    when (fine) {
        true -> Icons.Rounded.CheckCircle
        false -> Icons.Rounded.ErrorOutline
        null -> Icons.Rounded.RadioButtonUnchecked
    },
    null, Modifier.size(24.dp.withText()),
    tint = when (fine) {
        true -> MaterialTheme.signals.good
        false -> MaterialTheme.colorScheme.tertiary
        null -> MaterialTheme.colorScheme.outline
    },
)
