package com.tuvin.pixelautomations.editor

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Event
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.CalendarDay
import com.tuvin.pixelautomations.model.CalendarRef
import com.tuvin.pixelautomations.model.Condition
import com.tuvin.pixelautomations.model.EventFilter
import com.tuvin.pixelautomations.model.Slot
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.model.calendars
import com.tuvin.pixelautomations.setup.Permissions
import com.tuvin.pixelautomations.setup.t
import com.tuvin.pixelautomations.triggers.Agenda
import com.tuvin.pixelautomations.triggers.CalendarTrigger
import com.tuvin.pixelautomations.triggers.CalendarTrigger.span
import com.tuvin.pixelautomations.triggers.moment
import com.tuvin.pixelautomations.ui.ActionRow
import com.tuvin.pixelautomations.ui.CardRow
import com.tuvin.pixelautomations.ui.InputRow
import com.tuvin.pixelautomations.ui.Note
import com.tuvin.pixelautomations.ui.NoteRow
import com.tuvin.pixelautomations.ui.Sheet
import com.tuvin.pixelautomations.ui.SwitchRow
import com.tuvin.pixelautomations.ui.TickRow
import com.tuvin.pixelautomations.ui.ValueRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Goes up whenever something in the phone's calendars changes while this is on the screen, as after a sync. Android only says so if that is [allowed]. */
@Composable
private fun changes(allowed: Boolean): Int {
    val ctx = LocalContext.current
    var count by remember { mutableIntStateOf(0) }
    DisposableEffect(allowed) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(byItself: Boolean) { count++ }
        }
        // Android refuses it on a phone that has no storage for calendars.
        if (allowed) runCatching { ctx.contentResolver.registerContentObserver(CalendarContract.CONTENT_URI, true, observer) }
        onDispose { ctx.contentResolver.unregisterContentObserver(observer) }
    }
    return count
}

/** The next seven days in the phone's calendars. [agenda]: null while it isn't known, and [says] why. [ask]: for the permission, if that is missing. */
class Week(val agenda: Agenda?, val says: String, val ask: (() -> Unit)?)

@Composable
fun week(): Week {
    val ctx = LocalContext.current
    var answers by remember { mutableIntStateOf(0) }
    val allow = rememberAllow { answers++ }
    // The permission may have been changed outside the app. Someone who does that in the other half of the screen comes back with a tap.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { answers++ }
    val back = LocalWindowInfo.current.isWindowFocused
    val allowed = remember(back, answers) { CalendarTrigger.allowed(ctx) }
    val changes = changes(allowed)
    var looked by remember { mutableStateOf(false) }
    val agenda by produceState<Agenda?>(null, back, answers, allowed, changes) {
        if (!allowed) return@produceState
        value = withContext(Dispatchers.IO) { System.currentTimeMillis().let { CalendarTrigger.read(ctx, it, it + CalendarTrigger.WEEK) } }
        looked = true
    }
    return Week(
        agenda.takeIf { allowed }, if (looked) t("Couldn't read the calendar") else t("Looking at your calendars…"),
        { allow(listOf(Permissions.CALENDAR)) }.takeIf { !allowed },
    )
}

/** What would start [trigger] next, or why nothing does. */
fun Agenda.about(trigger: Trigger.Calendar, now: Long = System.currentTimeMillis()): String {
    val next = CalendarTrigger.dues(trigger, of(trigger.which)).firstOrNull { it.at in soon(now) }
    return about(trigger.which, now, next?.let { t("Next: %s · %s", moment(it.at, now), it.event.name) })
}

/** Which event [c] is about, or which one comes next. */
fun Agenda.about(c: Condition.InCalendar, now: Long = System.currentTimeMillis()): String {
    val (from, to) = c.day.span(now)
    val there = of(c.which).firstOrNull { it.begin < to && it.end > from }
    val next = of(c.which).firstOrNull { it.begin in soon(now) }
    return about(c.which, now, when {
        there == null -> next?.let { t("Next: %s · %s", moment(it.begin, now, it.allDay), it.name) }
        c.day == CalendarDay.NOW -> t("Now: %s", there.name)
        c.day == CalendarDay.TODAY -> t("Today: %s", there.name)
        else -> t("Tomorrow: %s", there.name)
    })
}

private fun soon(now: Long) = now + 1..now + CalendarTrigger.WEEK

/** Which of the chosen calendars aren't there, and then what [comes], or why nothing does. If nobody knows why, it says where to look. */
private fun Agenda.about(which: EventFilter, now: Long, comes: String?): String {
    val lost = which.calendars.filter { find(it).isEmpty() }
    val counts = of(which)
    val left = of(which.copy(allDay = true)).firstOrNull { e -> e.end > now && e.begin <= now + CalendarTrigger.WEEK && counts.none { it.print == e.print } }
    return listOfNotNull(
        if (lost.isEmpty()) null else t("“%s” isn't on this phone.", lost.joinToString { it.name }),
        comes ?: when {
            calendars.isEmpty() -> t("There are no calendars on this phone.") + " " + aboutCalendars()
            lost.isNotEmpty() && lost.size == which.calendars.size -> aboutCalendars()
            left != null -> t("“%s” lasts all day or is marked as free, so it doesn't count.", left.name)
            else -> t("Nothing in the next 7 days") + ". " + aboutCalendars()
        },
    ).joinToString(" ")
}

fun aboutCalendars() =
    t("Is one missing? In Google Calendar, look under Settings › General › “Share Google Calendar data with other apps”. In Outlook, look in the settings of your account for “Sync calendars”.")

/** Whether the switch for events that last all day changes anything: in a calendar that is only followed, all of them count. */
fun Week.asksForAllDay(which: EventFilter): Boolean = agenda == null || which.calendars.isEmpty() || agenda.from(which).run { isEmpty() || any { it.own } }

/** A calendar to choose. [note]: what comes next in it. [account]: whose it is, if there is another one of the same name. */
class CalendarChoice(val ref: CalendarRef, val note: String?, val chosen: Boolean, val account: String? = null)

/** The calendars on the phone, one's own first, and those of the [chosen] ones that aren't there. */
fun Week.choices(chosen: List<CalendarRef>, now: Long = System.currentTimeMillis()): List<CalendarChoice> {
    if (agenda == null) return chosen.map { CalendarChoice(it, null, true) }
    val on = chosen.flatMap(agenda::find)
    return agenda.calendars.sortedWith(compareBy({ !it.own }, { it.name.lowercase() })).map { c ->
        val ref = CalendarRef(c.id, c.name)
        val next = agenda.of(EventFilter(calendars = listOf(ref), allDay = true)).firstOrNull { it.begin in soon(now) }
        val note = next?.let { t("Next: %s · %s", moment(it.begin, now, it.allDay), it.name) } ?: t("Nothing in the next 7 days")
        CalendarChoice(ref, note, c in on, c.account.takeIf { agenda.calendars.count { it.name == c.name } > 1 })
    } + chosen.filter { agenda.find(it).isEmpty() }.map { CalendarChoice(it, t("Not on this phone"), true) }
}

/** The word of an If for [which] events. Someone who asks for “Vacation” means a day that is marked so, too. */
fun EventFilter.about(word: String): EventFilter = copy(contains = word, allDay = if (contains.isBlank() != word.isBlank()) word.isNotBlank() else allDay)

/** What the word and the switch below it change. In an If ([asks]) the word moves the switch, until somebody taps that. */
class Picking(val word: (String) -> Unit, val allDay: (Boolean) -> Unit)

@Composable
fun picking(which: EventFilter, asks: Boolean, onChange: (EventFilter) -> Unit): Picking {
    var byHand by rememberSaveable { mutableStateOf(!asks || which.allDay != which.contains.isNotBlank()) }
    return Picking({ onChange(if (byHand) which.copy(contains = it) else which.about(it)) }) { byHand = true; onChange(which.copy(allDay = it)) }
}

/** The rows that say which events count, for an If if it [asks]. [says]: the line below them, about what comes next. */
@Composable
fun EventRows(which: EventFilter, ready: Ready?, onOpen: (Slot) -> Unit, says: Agenda.() -> String, asks: Boolean = false, onChange: (EventFilter) -> Unit) {
    val week = week()
    val picking = picking(which, asks, onChange)
    InputRow(t("Title or place contains"), which.contains, hint = t("Anything"), ready = ready.at(Slot.WORDS), onChange = picking.word)
    ValueRow(t("Calendars"), which.calendars.joinToString { it.name }.ifEmpty { t("My calendars") }) { onOpen(Slot.CALENDARS) }
    if (week.asksForAllDay(which)) SwitchRow(t("All-day and free events"), which.allDay, onChange = picking.allDay)
    if (week.ask != null) ActionRow(t("Allow Calendar to see which event comes next."), Icons.Rounded.Event, onClick = week.ask)
    else NoteRow(week.agenda?.says() ?: week.says)
}

/** What the calendars on the phone are called, if that is [wanted]. Null as long as nobody knows. [refresh]: changes when the permission may have changed. */
@Composable
private fun calendarNames(wanted: Boolean, refresh: Int): Set<String>? {
    val ctx = LocalContext.current
    val changes = changes(remember(wanted, refresh) { wanted && CalendarTrigger.allowed(ctx) })
    // Android needs a moment for them, and nobody has to wait for that.
    val names by produceState<Set<String>?>(null, wanted, refresh, changes) { value = if (wanted) withContext(Dispatchers.IO) { CalendarTrigger.names(ctx) } else null }
    return names
}

/** What each of the automations still needs, by their ids. [refresh]: changes when that may have changed. */
@Composable
fun needs(all: List<Automation>, refresh: Int): Map<Long, List<String>> {
    val ctx = LocalContext.current
    val calendars = calendarNames(remember(all) { all.any { it.calendars(all).isNotEmpty() } }, refresh)
    return remember(all, refresh, calendars) { Permissions.missing(ctx, all, calendars) }
}

/** The calendars that [a] was made for, with the automations it runs, and that aren't on this phone. */
@Composable
fun lostCalendars(a: Automation, all: List<Automation>, refresh: Int): List<String> =
    Permissions.lost(a, all, calendarNames(a.calendars(all).isNotEmpty(), refresh))

@Composable
fun CalendarSheet(chosen: List<CalendarRef>, onClose: () -> Unit, onChange: (List<CalendarRef>) -> Unit) {
    val week = week()
    val choices = week.choices(chosen)
    val on = choices.filter { it.chosen }.map { it.ref }
    Sheet(t("Calendars"), onClose) { _ ->
        item {
            CardRow(first = true, last = choices.isEmpty() && week.ask == null) {
                TickRow(t("My calendars"), chosen.isEmpty(), t("Those you can add events to")) { onChange(emptyList()) }
            }
        }
        itemsIndexed(choices) { i, choice ->
            CardRow(first = false, last = i == choices.lastIndex && week.ask == null) {
                TickRow(choice.ref.name, choice.chosen, listOfNotNull(choice.account, choice.note).joinToString(" · ").ifEmpty { null }) { onChange(if (it) on + choice.ref else on - choice.ref) }
            }
        }
        week.ask?.let { ask -> item { CardRow(first = false, last = true) { ActionRow(t("Allow Calendar to pick from your calendars."), Icons.Rounded.Event, onClick = ask) } } }
        item { Note(aboutCalendars(), Modifier.padding(top = 8.dp)) }
    }
}
