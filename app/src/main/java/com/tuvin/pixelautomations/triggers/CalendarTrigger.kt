package com.tuvin.pixelautomations.triggers

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.provider.CalendarContract.Attendees
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import android.util.Log
import com.tuvin.pixelautomations.actions.Afterwards
import com.tuvin.pixelautomations.engine.AlarmReceiver
import com.tuvin.pixelautomations.engine.CalendarReceiver
import com.tuvin.pixelautomations.engine.TAG
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.AutomationJson
import com.tuvin.pixelautomations.model.CalendarDay
import com.tuvin.pixelautomations.model.CalendarEvent
import com.tuvin.pixelautomations.model.CalendarRef
import com.tuvin.pixelautomations.model.Condition
import com.tuvin.pixelautomations.model.Detail
import com.tuvin.pixelautomations.model.EventFilter
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.model.everyStep
import com.tuvin.pixelautomations.setup.Clock
import com.tuvin.pixelautomations.setup.I18n
import com.tuvin.pixelautomations.setup.Permissions
import com.tuvin.pixelautomations.setup.bare
import com.tuvin.pixelautomations.setup.dayName
import com.tuvin.pixelautomations.setup.t
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.ChronoUnit

/**
 * A calendar on the phone. [own]: events can be added to it; others are only followed, such as holidays. [shown]: it is switched on in the calendar app.
 * [account]: whose it is. Many are called “Calendar”.
 */
data class PhoneCalendar(val id: Long, val name: String, val own: Boolean, val shown: Boolean, val account: String = "")

/**
 * An event in one of them, or one time of an event that repeats. [begin] and [end] are as the clock on this phone has them. [from] and [to] are as they
 * are stored, and only change if somebody moves the event, while [who] stays the same.
 */
data class Planned(
    val who: String, val title: String, val place: String, val calendar: Long, val begin: Long, val end: Long, val allDay: Boolean, val free: Boolean,
    val from: Long, val to: Long,
) {
    /** As long as a day, such as two weeks out of office. In a calendar it is a frame, and not something to go to. */
    val isLong get() = allDay || end - begin >= DAY

    /** The same for the same event in another calendar, or under another number after a sync. It is saved, and the title is not. */
    val print get() = listOf(title, from, to).hashCode()

    val name get() = title.ifBlank { t("Event") }

    /** What the steps can know about it. */
    fun details(now: Long = System.currentTimeMillis()) = mapOf(
        Detail.TITLE to name, Detail.PLACE to place, Detail.BEGINS to moment(begin, now, allDay).bare(), Detail.ENDS to moment(if (allDay) end - 1 else end, now, allDay).bare(),
    )
}

/** What the calendars on the phone hold between two times. */
class Agenda(val calendars: List<PhoneCalendar>, private val events: List<Planned>) {
    /** What counts of it, by when it begins. An event that is in two of the calendars is in it twice. */
    fun of(which: EventFilter): List<Planned> {
        val from = from(which)
        return events.filter { e ->
            val calendar = from.find { it.id == e.calendar }
            calendar != null && (which.allDay || !calendar.own || !e.isLong && !e.free) && (e.title.holds(which.contains) || e.place.holds(which.contains))
        }.sortedBy { it.begin }
    }

    /** The calendars it looks at: those that were chosen, or else one's own. */
    fun from(which: EventFilter): List<PhoneCalendar> = if (which.calendars.isEmpty()) calendars.filter { it.own && it.shown } else which.calendars.flatMap(::find)

    /** The calendar that was chosen, which another phone knows by its name only. */
    fun find(chosen: CalendarRef): List<PhoneCalendar> = calendars.filter { it.name == chosen.name }.let { same -> same.filter { it.id == chosen.id }.ifEmpty { same } }
}

/** Whether [word] is in it. A short one is a part of many others, so it has to stand on its own, in Hebrew also behind a prefix as in “לגן”. */
fun String.holds(word: String): Boolean {
    val wanted = word.plain()
    if (wanted.length > 3) return plain().contains(wanted, ignoreCase = true)
    return wanted.isEmpty() || Regex("(?<![\\p{L}\\p{N}])[בהוכלמש]?${Regex.escape(wanted)}(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE).containsMatchIn(plain())
}

/** “09:30” today, and else with the day in front. An event that lasts [allDay] only has the day. [stays]: someone may read it only tomorrow. */
fun moment(at: Long, now: Long, allDay: Boolean = false, stays: Boolean = false): String {
    val zone = ZoneId.systemDefault()
    val then = Instant.ofEpochMilli(at).atZone(zone)
    val time = Clock.text(then.hour, then.minute)
    val days = ChronoUnit.DAYS.between(Instant.ofEpochMilli(now).atZone(zone).toLocalDate(), then.toLocalDate())
    if (days == 0L && !allDay) return time
    val day = when {
        days !in 0..6 -> then.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(I18n.locale))
        stays || days > 1 -> dayName(then.dayOfWeek.value)
        else -> t(if (days == 0L) "today" else "tomorrow")
    }
    return if (allDay) day else t("%s at %s", day, time)
}

private const val MINUTE = 60_000L
private const val DAY = 24 * 60 * MINUTE

/**
 * iOS has no such trigger. Android tells nobody when an event begins, so there is one exact alarm for the next thing to do, and a new look at the
 * calendars whenever something in them changes.
 */
object CalendarTrigger {
    /** An alarm can come late, or the phone was off. */
    private const val LATE = 15 * MINUTE

    /** An event that starts an automation, and when. */
    class Due(val at: Long, val event: Planned)

    /** What was dealt with: an event as it was then, and [until] when it was to last. */
    @Serializable
    data class Seen(val who: String, val mark: Long, val print: Int, val until: Long)

    /** What automation [id] had to do with events by the time when somebody [looked] last. [lasts]: as in [look]. */
    @Serializable
    data class Watch(val id: Long, val trigger: Trigger, val looked: Long, val seen: List<Seen>, val lasts: Boolean = false)

    @Serializable
    private data class Watches(val all: List<Watch> = emptyList())

    /** What a look finds: which events start the automation now, and when to look [next]. */
    class Look(val watch: Watch, val starts: List<Planned>, val next: Long?)

    fun allowed(ctx: Context) = Permissions.granted(ctx, Permissions.CALENDAR)

    /** What is in the calendars between [from] and [to], and up to a day around that. Null if they can't be read, which may be only for now. */
    fun read(ctx: Context, from: Long, to: Long): Agenda? = try {
        val zone = ZoneId.systemDefault()
        // What lasts all day is stored as if the phone was in London, so it can be up to 14 hours off.
        val events = ctx.rows(
            Uri.withAppendedPath(Instances.CONTENT_URI, "${from - DAY}/${to + DAY}"), Instances.EVENT_ID, Instances.BEGIN, Instances.END, Instances.TITLE, Instances.EVENT_LOCATION,
            Instances.CALENDAR_ID, Instances.ALL_DAY, Instances.AVAILABILITY, Instances.STATUS, Instances.SELF_ATTENDEE_STATUS, Instances.ORIGINAL_ID,
            Instances.ORIGINAL_INSTANCE_TIME, Instances.RRULE, Instances.RDATE,
        ) { event(this, zone) }
        Agenda(calendars(ctx), events.filterNotNull())
    } catch (e: Exception) {
        Log.w(TAG, "calendar not read: ${e.javaClass.simpleName}")
        null
    }

    private fun calendars(ctx: Context): List<PhoneCalendar> = ctx.rows(
        Calendars.CONTENT_URI, Calendars._ID, Calendars.CALENDAR_DISPLAY_NAME, Calendars.CALENDAR_ACCESS_LEVEL, Calendars.VISIBLE, Calendars.SYNC_EVENTS, Calendars.ACCOUNT_NAME,
    ) {
        PhoneCalendar(getLong(0), getString(1).orEmpty(), own = getInt(2) >= Calendars.CAL_ACCESS_CONTRIBUTOR, shown = getInt(3) == 1 && getInt(4) == 1, getString(5).orEmpty())
    }

    /** What the calendars on the phone are called. Null if nobody can know. */
    fun names(ctx: Context): Set<String>? = if (!allowed(ctx)) null else runCatching { calendars(ctx).map { it.name }.toSet() }.getOrNull()

    private fun <T> Context.rows(from: Uri, vararg columns: String, row: Cursor.() -> T): List<T> =
        checkNotNull(contentResolver.query(from, columns, null, null, null)).use { c -> buildList { while (c.moveToNext()) add(c.row()) } }

    /** Null for one that was called off or declined. */
    private fun event(c: Cursor, zone: ZoneId): Planned? {
        if (c.getInt(8) == Events.STATUS_CANCELED || c.getInt(9) == Attendees.ATTENDEE_STATUS_DECLINED) return null
        val (from, to) = c.getLong(1) to c.getLong(2)
        val allDay = c.getInt(6) == 1
        fun here(at: Long) = if (allDay) LocalDate.ofEpochDay(Math.floorDiv(at, DAY)).atStartOfDay(zone).toInstant().toEpochMilli() else at
        // One time of a series that was moved is an event of its own, which says whose time it was.
        val series = !c.isNull(10) || !c.isNull(12) || !c.isNull(13)
        return Planned(
            who = "${if (c.isNull(10)) c.getLong(0) else c.getLong(10)}" + if (series) "@${if (c.isNull(11)) from else c.getLong(11)}" else "",
            title = c.getString(3).orEmpty().trim(), place = c.getString(4).orEmpty().trim(), calendar = c.getLong(5),
            begin = here(from), end = here(maxOf(to, from + if (allDay) DAY else MINUTE)), allDay = allDay, free = c.getInt(7) == Events.AVAILABILITY_FREE, from = from, to = to,
        )
    }

    /** How long before the event it starts, in minutes. */
    private val Trigger.Calendar.ahead get() = if (event == CalendarEvent.BEFORE) minutes.coerceIn(0, 24 * 60) else 0

    /** When the reason begins. A day before means the same time of day, also if the clocks are changed that night. */
    private fun Trigger.Calendar.from(e: Planned): Long =
        Instant.ofEpochMilli(e.begin).atZone(ZoneId.systemDefault()).minusDays(ahead / (24 * 60L)).minusMinutes(ahead % (24 * 60L)).toInstant().toEpochMilli()

    /** Which of the [events] that count start [t], and when. Of those that overlap or follow one another without a break, only the last one ends. */
    fun dues(t: Trigger.Calendar, events: List<Planned>): List<Due> =
        if (t.event == CalendarEvent.ENDS) events.filter { e -> events.none { it.begin <= e.end && it.end > e.end } }.map { Due(it.end, it) }.sortedBy { it.at }
        else events.map { Due(t.from(it), it) }

    /**
     * Automation [id] with trigger [t] looks at the [events] that count for it. [before]: what it knew until then. Without that it is new, and what
     * has begun by now doesn't start it any more. [lasts]: it puts something back when the reason is over, so it can start as long as that is there.
     * Of an event that is in two calendars it knows both, because one of them may be changed before the other or without it.
     */
    fun look(before: Watch?, id: Long, t: Trigger.Calendar, lasts: Boolean, events: List<Planned>, now: Long): Look {
        val ends = t.event == CalendarEvent.ENDS
        // What lasts all day is stored at midnight in London, which is 09:00 in Tokyo. If somebody gives it that time later, it has been moved.
        fun mark(e: Planned) = (if (ends) e.to else e.from) + if (e.allDay) 1 else 0
        // One time of a series gets another name when somebody moves all of them. Changed along with those that follow, it belongs to a new series with the same title or the same begin.
        fun Seen.isOf(e: Planned) = who == e.who || until > e.begin && events.none { it.who == who } &&
            (who.substringBefore('@') == e.who.substringBefore('@') || '@' in who && ('@' in e.who && mark == mark(e) || print == e.copy(from = mark, to = until).print))
        val (due, ahead) = dues(t, events).partition { it.at <= now }
        // What was moved to a time that is still to come starts it again then.
        val seen = before?.seen.orEmpty().filter { s -> s.until > now - DAY && ahead.none { s.isOf(it.event) && mark(it.event) != s.mark } }.toMutableList()
        val starts = due.filter { d ->
            val e = d.event
            // An end is one only while nothing else goes on, and there is none before one that has counted already.
            val past = ends && (events.any { now in it.begin until it.end } || before?.seen.orEmpty().any { it.until in d.at..now })
            val known = past || seen.any { it.print == e.print || it.isOf(e) && it.until > e.begin }
            val soon = d.at > now - LATE
            val fresh = when {
                before == null || known -> false
                ends -> soon
                now < e.end && (lasts || t.event == CalendarEvent.BEGINS) -> true
                else -> !lasts && soon && (now < e.end || d.at > before.looked)
            }
            if (fresh || known || before == null) {
                seen.removeAll { it.who == e.who }
                seen += Seen(e.who, mark(e), e.print, e.end)
            }
            fresh
        }.map { it.event }
        val next = ahead.map { it.at } + if (lasts) events.map { it.end }.filter { it > now } else emptyList()
        // Two that end together are one end. Two that begin together are two events.
        return Look(Watch(id, t, now, seen, lasts), if (ends) starts.distinctBy { it.end } else starts, next.minOrNull())
    }

    /** Looks which events start which of the automations now, and sees to it that somebody looks again in time. */
    fun due(ctx: Context, all: List<Automation>, now: Long = System.currentTimeMillis()): List<Pair<Automation, Planned>> {
        val waiting = all.mapNotNull { a -> (a.trigger as? Trigger.Calendar)?.takeIf { a.enabled }?.let { a to it } }
        // Once it is allowed, everything is new.
        if (waiting.isEmpty() || !allowed(ctx)) {
            save(ctx, emptyList())
            wake(ctx, if (waiting.isEmpty()) null else now + DAY)
            return emptyList()
        }
        val agenda = read(ctx, now, now + DAY + waiting.maxOf { (_, t) -> t.ahead } * MINUTE)
        failed = if (agenda == null) failed + 1 else 0
        if (agenda == null) {
            wake(ctx, now + (MINUTE shl minOf(failed - 1, 10)))
            return emptyList()
        }
        val before = load(ctx)
        val going = Afterwards.going(ctx)
        val looks = waiting.map { (a, t) ->
            // As in Engine.starts. Once it is switched on, the automation is a new one, too, or what is going on would start it.
            // What it has changed goes back at the end, even if the step that did it was taken out meanwhile.
            val lasts = a.end != null && (going.any { it.id == a.id && it.trigger == t } || Afterwards.of(t, everyStep(a.actions, all)).isNotEmpty())
            a to look(before.find { it.id == a.id && it.trigger == t && it.lasts == lasts }, a.id, t, lasts, agenda.of(t.which), now)
        }
        save(ctx, looks.map { it.second.watch })
        wake(ctx, looks.mapNotNull { it.second.next }.plus(now + DAY).min())
        return looks.flatMap { (a, look) -> look.starts.map { a to it } }
    }

    /** How often in a row the calendars couldn't be read: on a phone where that never works, nobody has to try every minute. */
    private var failed = 0

    /** Whether the reason of [t] is there now: its event goes on, or begins soon enough. Null if that can't be known at the moment. */
    fun going(ctx: Context, t: Trigger.Calendar, now: Long = System.currentTimeMillis()): Boolean? {
        if (!allowed(ctx)) return false
        val agenda = read(ctx, now, now + t.ahead * MINUTE)
        // If it can be read again a moment later, nobody else would think of the end that was missed.
        if (agenda == null) wake(ctx, now + (MINUTE shl minOf(failed, 10)), code = 1)
        return agenda?.of(t.which)?.any { now in t.from(it) until it.end }
    }

    /** The event that a tap on Run is about: the one that goes on now, or else the next one. */
    fun example(ctx: Context, t: Trigger.Calendar, now: Long = System.currentTimeMillis()): Planned? =
        if (!allowed(ctx)) null else read(ctx, now, now + WEEK)?.of(t.which)?.firstOrNull { it.end > now }

    /** Whether there is such an event. Null if the calendars can't be read. */
    fun isPlanned(ctx: Context, c: Condition.InCalendar, now: Long = System.currentTimeMillis()): Boolean? {
        if (!allowed(ctx)) return null
        val (from, to) = c.day.span(now)
        return read(ctx, from, to)?.of(c.which)?.any { it.begin < to && it.end > from }
    }

    /** From when to when that day is. */
    fun CalendarDay.span(now: Long): Pair<Long, Long> {
        val zone = ZoneId.systemDefault()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        fun midnight(after: Long) = today.plusDays(after).atStartOfDay(zone).toInstant().toEpochMilli()
        return when (this) {
            CalendarDay.NOW -> now to now + 1
            CalendarDay.TODAY -> midnight(0) to midnight(1)
            CalendarDay.TOMORROW -> midnight(1) to midnight(2)
        }
    }

    /** The next event in one's own calendars, as a text for the steps. Throws with the reason if there can't be one. */
    fun next(ctx: Context, now: Long = System.currentTimeMillis()): String {
        check(allowed(ctx)) { t("%s permission is off", Permissions.describe(Permissions.CALENDAR)) }
        val agenda = checkNotNull(read(ctx, now, now + WEEK)) { t("Couldn't read the calendar") }
        val next = agenda.of(EventFilter()).firstOrNull { it.begin in now + 1..now + WEEK } ?: return t("nothing planned")
        return "${next.name}, ${moment(next.begin, now)}".bare()
    }

    const val WEEK = 7 * DAY

    /** The calendars tell when something in them changes. That is switched on only while an automation waits for it. */
    fun sync(ctx: Context, all: List<Automation>) = ctx.switch(CalendarReceiver::class.java, on = all.any { it.enabled && it.trigger is Trigger.Calendar })

    /** Something in the calendars has changed. The look waits for more of it to come, and that doesn't hold up what is due meanwhile. */
    fun changed(ctx: Context) = wake(ctx, System.currentTimeMillis() + 2_000, code = 1)

    private fun wake(ctx: Context, at: Long?, code: Int = 0) {
        val look = PendingIntent.getBroadcast(
            ctx, code, Intent(AlarmReceiver.CALENDAR, null, ctx, AlarmReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val alarms = ctx.getSystemService(AlarmManager::class.java)
        if (at == null) alarms.cancel(look) else alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, look)
    }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("calendar", Context.MODE_PRIVATE)
    private fun load(ctx: Context): List<Watch> =
        prefs(ctx).getString("watches", null)?.let { runCatching { AutomationJson.json.decodeFromString(Watches.serializer(), it).all }.getOrNull() }.orEmpty()

    private fun save(ctx: Context, watches: List<Watch>) {
        // At once: if Android closes the app now, nothing may start twice.
        prefs(ctx).edit().putString("watches", AutomationJson.json.encodeToString(Watches.serializer(), Watches(watches))).commit()
    }
}
