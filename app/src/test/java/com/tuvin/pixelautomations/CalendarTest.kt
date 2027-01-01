package com.tuvin.pixelautomations

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.tuvin.pixelautomations.FakeCalendar.Companion.FAMILY
import com.tuvin.pixelautomations.FakeCalendar.Companion.HIDDEN
import com.tuvin.pixelautomations.FakeCalendar.Companion.HOLIDAYS
import com.tuvin.pixelautomations.FakeCalendar.Companion.WORK
import com.tuvin.pixelautomations.actions.Afterwards
import com.tuvin.pixelautomations.actions.Conditions
import com.tuvin.pixelautomations.actions.PhoneState
import com.tuvin.pixelautomations.car.forTheCar
import com.tuvin.pixelautomations.editor.AppViewModel
import com.tuvin.pixelautomations.editor.Draft
import com.tuvin.pixelautomations.editor.Week
import com.tuvin.pixelautomations.editor.about
import com.tuvin.pixelautomations.editor.aboutCalendars
import com.tuvin.pixelautomations.editor.asksForAllDay
import com.tuvin.pixelautomations.editor.backNote
import com.tuvin.pixelautomations.editor.choices
import com.tuvin.pixelautomations.engine.AlarmReceiver
import com.tuvin.pixelautomations.engine.CalendarReceiver
import com.tuvin.pixelautomations.engine.Engine
import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.AutomationJson
import com.tuvin.pixelautomations.model.CalendarDay
import com.tuvin.pixelautomations.model.CalendarEvent
import com.tuvin.pixelautomations.model.CalendarRef
import com.tuvin.pixelautomations.model.Condition
import com.tuvin.pixelautomations.model.Detail
import com.tuvin.pixelautomations.model.EventFilter
import com.tuvin.pixelautomations.model.PutBack
import com.tuvin.pixelautomations.model.RingerMode
import com.tuvin.pixelautomations.model.RunMode
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.model.end
import com.tuvin.pixelautomations.model.label
import com.tuvin.pixelautomations.setup.Clock
import com.tuvin.pixelautomations.setup.I18n
import com.tuvin.pixelautomations.setup.Permissions
import com.tuvin.pixelautomations.setup.bare
import com.tuvin.pixelautomations.triggers.Agenda
import com.tuvin.pixelautomations.triggers.CalendarTrigger
import com.tuvin.pixelautomations.triggers.PhoneCalendar
import com.tuvin.pixelautomations.triggers.Planned
import com.tuvin.pixelautomations.triggers.holds
import com.tuvin.pixelautomations.triggers.moment
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.TimeZone
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val MINUTE = 60_000L
private const val HOUR = 60 * MINUTE

/** Which events count, when they start something and when not, and what becomes of that. All of them are invented. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = App::class)
class CalendarTest {
    private val app: App = ApplicationProvider.getApplicationContext()
    private val zone = TimeZone.getDefault()
    private val wednesday = LocalDate.of(2026, 12, 30)

    @Before fun phone() {
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Jerusalem"))
        Clock.useForTest(true)
        FakeCalendar.install()
    }

    @After fun close() {
        endRuns()
        Engine.asked.clear()
        I18n.useForTest(false)
        TimeZone.setDefault(zone)
    }

    private fun at(time: String, day: LocalDate = wednesday): Long = LocalTime.parse(time).atDate(day).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private fun time(at: Long): String = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalTime().toString()

    /** All-day events are stored as if the phone was in London. */
    private fun utc(day: LocalDate) = day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

    private var ids = 0L
    private fun event(title: String, from: String, to: String, day: LocalDate = wednesday, id: Long = ++ids): Planned =
        at(from, day).let { begin -> at(to, day).let { end -> Planned("$id", title, "", WORK, begin, end, allDay = false, free = false, from = begin, to = end) } }

    private fun read(from: Long = at("00:00"), to: Long = at("23:59")): Agenda = assertNotNull(CalendarTrigger.read(app, from, to))
    private fun Agenda.titles(which: EventFilter = EventFilter()) = of(which).map { it.title }

    // ---- Which ones count ----

    @Test fun onlyOnesOwnCalendarsCountUnlessOthersAreChosen() {
        listOf(WORK to "Mine", FAMILY to "Shared", HOLIDAYS to "Followed", HIDDEN to "Switched off").forEachIndexed { i, (calendar, title) ->
            FakeCalendar.event(calendar, title, at("10:0$i"), at("11:00"), calendar = calendar)
        }
        assertEquals(listOf("Mine", "Shared"), read().titles())
        fun chosen(vararg which: CalendarRef) = read().titles(EventFilter(calendars = which.asList()))
        assertEquals(listOf("Followed"), chosen(CalendarRef(HOLIDAYS, "Holidays")))
        assertEquals(listOf("Switched off"), chosen(CalendarRef(HIDDEN, "Old")), "whoever chooses it wants it")
        assertEquals(listOf("Shared"), chosen(CalendarRef(99, "Family")), "from another phone, where it has another number")
        assertEquals(emptyList(), chosen(CalendarRef(WORK, "Football")), "the number belongs to another one now")
        FakeCalendar.calendar(7, "Family")
        FakeCalendar.event(7, "Another family", at("12:00"), at("13:00"), calendar = 7)
        assertEquals(listOf("Shared"), chosen(CalendarRef(FAMILY, "Family")), "of two with the same name, the one that was chosen")
        assertEquals(listOf("Shared", "Another family"), chosen(CalendarRef(99, "Family")))
    }

    @Test fun whatWasDeclinedOrCalledOffNeverCounts() {
        FakeCalendar.event(1, "Declined", at("10:00"), at("11:00"), declined = true)
        FakeCalendar.event(2, "Cancelled", at("10:00"), at("11:00"), cancelled = true)
        FakeCalendar.event(3, "Meeting", at("10:00"), at("11:00"))
        assertEquals(listOf("Meeting"), read().titles(EventFilter(allDay = true)))
    }

    @Test fun aFrameForTheDayCountsOnlyWhenAskedFor() {
        val next = wednesday.plusDays(1)
        for (calendar in listOf(WORK, HOLIDAYS)) {
            FakeCalendar.event(1, "Birthday", utc(wednesday), utc(next), calendar = calendar, allDay = true)
            FakeCalendar.event(2, "Lunch, if I like", at("12:00"), at("13:00"), calendar = calendar, free = true)
            FakeCalendar.event(3, "Out of office", at("09:00"), at("09:00", wednesday.plusDays(14)), calendar = calendar)
            FakeCalendar.event(4, "Dentist", at("15:00"), at("16:00"), calendar = calendar)
        }
        val all = listOf("Birthday", "Out of office", "Lunch, if I like", "Dentist")
        assertEquals(listOf("Dentist"), read().titles())
        assertEquals(all, read().titles(EventFilter(allDay = true)))
        assertEquals(all, read().titles(EventFilter(calendars = listOf(CalendarRef(HOLIDAYS, "Holidays")))), "there, that is all there is")
    }

    @Test fun aWordIsLookedForInTheTitleAndThePlace() {
        FakeCalendar.event(1, "Check-up", at("10:00"), at("11:00"), place = "Dentist Cohen")
        FakeCalendar.event(2, "DENTIST", at("12:00"), at("13:00"))
        FakeCalendar.event(3, null, at("14:00"), at("15:00"))
        assertEquals(listOf("Check-up", "DENTIST"), read().titles(EventFilter("dentist ")))
        assertEquals(3, read().titles(EventFilter("  ")).size)

        assertTrue("Gym with Dana".holds("gym"))
        assertFalse("Gymnastics".holds("gym"), "a short word is a part of many others")
        assertTrue("1:1 with Ben".holds("1:1"))
        assertFalse("Meeting 11:15".holds("1:1"))
        assertTrue("Team meetings".holds("meeting"))
        assertTrue("איסוף מהגן".holds("גן") || "לגן של נועה".holds("גן"))
        assertTrue("בגן".holds("גן"))
        assertFalse("ארגון".holds("גן"))
        assertFalse("גנן".holds("גן"))
        assertTrue("C++ (exam)".holds("c++"))
    }

    // ---- What Android tells ----

    @Test fun allDayMeansTheDayWhereThePhoneIs() {
        FakeCalendar.event(1, "Vacation", utc(wednesday), utc(wednesday.plusDays(1)), allDay = true)
        for (id in listOf("Asia/Jerusalem", "America/Los_Angeles", "Pacific/Kiritimati", "UTC")) {
            TimeZone.setDefault(TimeZone.getTimeZone(id))
            val e = read(at("12:00"), at("12:01")).of(EventFilter(allDay = true)).single()
            assertEquals(at("00:00") to at("00:00", wednesday.plusDays(1)), e.begin to e.end, id)
        }
        // The night on which the clocks change has 23 hours.
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Jerusalem"))
        val spring = LocalDate.of(2027, 3, 26)
        FakeCalendar.event(2, "Trip", utc(spring), utc(spring.plusDays(1)), allDay = true)
        val e = read(at("12:00", spring), at("12:01", spring)).of(EventFilter(allDay = true)).single()
        assertEquals(23 * HOUR, e.end - e.begin)
        assertTrue(e.isLong)
    }

    @Test fun anEventWithoutLengthLastsAMinute() {
        FakeCalendar.event(1, "Candles", at("16:31"), at("16:31"))
        val e = read().of(EventFilter()).single()
        assertEquals(MINUTE, e.end - e.begin)
    }

    @Test fun everyTimeOfASeriesIsAnEventOfItsOwn() {
        FakeCalendar.event(5, "Stand-up", at("09:00"), at("09:15"), series = true)
        FakeCalendar.event(5, "Stand-up", at("09:00", wednesday.plusDays(1)), at("09:15", wednesday.plusDays(1)), series = true)
        // One that was moved is stored as an event of its own.
        FakeCalendar.event(6, "Stand-up", at("11:00", wednesday.plusDays(2)), at("11:15", wednesday.plusDays(2)), originalId = 5, originalFrom = at("09:00", wednesday.plusDays(2)))
        val found = read(to = at("23:59", wednesday.plusDays(3))).of(EventFilter())
        assertEquals((0L..2L).map { "5@${at("09:00", wednesday.plusDays(it))}" }, found.map { it.who })
        FakeCalendar.event(7, "Dentist", at("12:00"), at("13:00"))
        assertEquals("7", read().of(EventFilter("Dentist")).single().who, "it stays the same one if its begin is corrected")
    }

    @Test fun whatCannotBeReadIsNotAnEmptyCalendar() {
        FakeCalendar.broken = true
        assertNull(CalendarTrigger.read(app, at("00:00"), at("12:00")))
        assertNull(CalendarTrigger.going(app, Trigger.Calendar(), at("10:00")))
    }

    // ---- When it starts ----

    /** A phone on which [trigger] waits. It looks at the [events] when its alarm says so, which may come [late], and whenever something changes. */
    private inner class Phone(val trigger: Trigger.Calendar, from: String, vararg events: Planned, val lasts: Boolean = false, val late: Long = 0) {
        var events = events.toList()
        var now = at(from)
        private var watch: CalendarTrigger.Watch? = null
        private var next: Long? = null
        val started = mutableListOf<String>()

        init { look() }

        fun look() {
            // It goes through the storage every time, as on the phone.
            val before = watch?.let { AutomationJson.json.decodeFromString(CalendarTrigger.Watch.serializer(), AutomationJson.json.encodeToString(CalendarTrigger.Watch.serializer(), it)) }
            val found = Agenda(listOf(PhoneCalendar(WORK, "Work", own = true, shown = true)), events).of(trigger.which)
            val look = CalendarTrigger.look(before, 1, trigger, lasts, found, now)
            watch = look.watch
            next = look.next
            started += look.starts.map { "${time(now)} ${it.title}" }
            assertTrue(look.next.let { it == null || it > now }, "it would look again and again")
        }

        fun until(time: String, day: LocalDate = wednesday): Phone = apply {
            while (next != null && next!! + late <= at(time, day)) {
                now = next!! + late
                look()
            }
            now = at(time, day)
        }

        /** The phone is off, or Android let no alarm through. */
        fun offUntil(time: String): Phone = apply {
            now = at(time)
            look()
        }

        fun change(vararg to: Planned): Phone = apply {
            events = to.toList()
            look()
        }
    }

    private val begins = Trigger.Calendar()
    private val ends = Trigger.Calendar(CalendarEvent.ENDS)
    private fun before(minutes: Int) = Trigger.Calendar(CalendarEvent.BEFORE, minutes)

    @Test fun eachEventStartsItOnce() {
        val day = arrayOf(event("A", "09:00", "10:00"), event("B", "09:30", "11:00"), event("C", "11:00", "12:00"))
        assertEquals(listOf("09:00 A", "09:30 B", "11:00 C"), Phone(begins, "08:00", *day).until("20:00").started)
        assertEquals(listOf("08:50 A", "09:20 B", "10:50 C"), Phone(before(10), "08:00", *day).until("20:00").started)
        assertEquals(listOf("12:00 C"), Phone(ends, "08:00", *day).until("20:00").started, "only after the last one there is quiet")
        val gap = arrayOf(event("A", "08:00", "08:55"), event("B", "09:00", "10:00"))
        assertEquals(listOf("08:55 A", "10:00 B"), Phone(ends, "07:00", *gap).until("20:00").started)
        val twins = arrayOf(event("A", "09:00", "10:00"), event("B", "09:00", "10:00"))
        assertEquals(listOf("09:00 A", "09:00 B"), Phone(begins, "08:00", *twins).until("20:00").started, "each with its own title")
        assertEquals(listOf("10:00 A"), Phone(ends, "08:00", *twins).until("20:00").started, "but there is one end")
        // However often it looks.
        val often = Phone(begins, "08:00", *day)
        for (m in 0..300) often.offUntil(LocalTime.of(8, 0).plusMinutes(m.toLong()).toString())
        assertEquals(listOf("09:00 A", "09:30 B", "11:00 C"), often.started)
    }

    @Test fun whatHasBegunWhenItIsSavedStartsNothing() {
        val now = event("Now", "09:00", "10:00")
        val later = event("Later", "11:00", "12:00")
        assertEquals(listOf("11:00 Later"), Phone(begins, "09:30", now, later).until("20:00").started)
        assertEquals(listOf("11:00 Later"), Phone(begins, "09:30", now, later, lasts = true).until("20:00").started)
        assertEquals(listOf("10:50 Later"), Phone(before(10), "09:30", now, later).until("20:00").started)
        assertEquals(listOf("10:00 Now", "12:00 Later"), Phone(ends, "09:30", now, later).until("20:00").started, "that end is still to come")
        assertEquals(listOf("12:00 Later"), Phone(ends, "10:05", now, later).until("20:00").started)
    }

    @Test fun anAlarmMayComeLate() {
        val short = event("Short", "09:00", "09:05")
        assertEquals(listOf("09:10 Short"), Phone(begins, "08:00", short, late = 10 * MINUTE).until("20:00").started, "over already, but it was due just now")
        assertEquals(emptyList(), Phone(begins, "08:00", short, late = 20 * MINUTE).until("20:00").started)
        assertEquals(emptyList(), Phone(begins, "08:00", short, lasts = true, late = 10 * MINUTE).until("20:00").started, "nothing would end it any more")
        assertEquals(listOf("09:15 Short"), Phone(ends, "08:00", short, late = 10 * MINUTE).until("20:00").started)
        assertEquals(emptyList(), Phone(ends, "08:00", short, late = 20 * MINUTE).until("20:00").started, "that is no news any more")
        val long = event("Long", "09:00", "12:00")
        assertEquals(listOf("09:50 Long"), Phone(begins, "08:00", long, late = 50 * MINUTE).until("20:00").started, "it still goes on")
        assertEquals(emptyList(), Phone(before(30), "08:00", long, late = 20 * MINUTE).until("20:00").started, "ten minutes before it isn't half an hour before")
        assertEquals(listOf("08:50 Long"), Phone(before(30), "08:00", long, lasts = true, late = 20 * MINUTE).until("20:00").started, "but the reason is there")
    }

    @Test fun afterTheNightTheMeetingThatGoesOnStartsIt() {
        val morning = arrayOf(event("Over", "08:00", "08:30"), event("Going on", "09:00", "10:00"), event("Later", "11:00", "12:00"))
        assertEquals(listOf("09:20 Going on", "11:00 Later"), Phone(begins, "07:00", *morning).offUntil("09:20").until("20:00").started)
    }

    @Test fun oneThatIsEnteredWhileItGoesOnStartsItThen() {
        val late = event("Call", "09:00", "10:00")
        assertEquals(listOf("09:20 Call"), Phone(begins, "08:00").until("09:20").change(late).until("20:00").started)
        assertEquals(emptyList(), Phone(before(24 * 60), "08:00").until("09:20").change(event("Today", "18:00", "19:00")).until("20:00").started, "it isn't a day before any more")
        assertEquals(listOf("09:20 Soon"), Phone(before(10), "08:00").until("09:20").change(event("Soon", "09:25", "10:00")).until("20:00").started, "five minutes are left")
    }

    @Test fun movedDeletedOrRenamed() {
        val at9 = event("Dentist", "09:00", "10:00", id = 100)
        fun moved(from: String, to: String, title: String = "Dentist") = event(title, from, to, id = 100)
        assertEquals(listOf("11:00 Dentist"), Phone(begins, "08:00", at9).until("08:30").change(moved("11:00", "12:00")).until("20:00").started)
        assertEquals(emptyList(), Phone(begins, "08:00", at9).until("08:30").change().until("20:00").started)
        assertEquals(listOf("09:00 Dentist", "11:00 Dentist"), Phone(begins, "08:00", at9).until("09:10").change(moved("11:00", "12:00")).until("20:00").started, "it begins again")
        assertEquals(listOf("09:00 Dentist"), Phone(begins, "08:00", at9).until("09:10").change(moved("09:05", "10:05")).until("20:00").started, "only corrected")
        assertEquals(listOf("09:00 Dentist"), Phone(begins, "08:00", at9).until("09:10").change(moved("08:45", "10:00")).until("20:00").started)
        assertEquals(listOf("09:00 Dentist"), Phone(begins, "08:00", at9).until("09:10").change(moved("09:00", "10:30", "Dentist, longer")).until("20:00").started)
        // Some calendars store an event anew under another number.
        assertEquals(listOf("09:00 Dentist"), Phone(begins, "08:00", at9).until("09:10").change(event("Dentist", "09:00", "10:00", id = 200)).until("20:00").started)
        assertEquals(listOf("08:50 Dentist", "09:20 Dentist"), Phone(before(10), "08:00", at9).until("08:55").change(moved("09:30", "10:30")).until("20:00").started)
        assertEquals(listOf("10:30 Dentist"), Phone(ends, "08:00", at9).until("09:30").change(moved("09:00", "10:30")).until("20:00").started)
        assertEquals(listOf("09:40 Dentist"), Phone(ends, "08:00", at9).until("09:40").change(moved("09:00", "09:35")).until("20:00").started, "it was over sooner")
        assertEquals(emptyList(), Phone(ends, "08:00", at9).until("09:30").change().until("20:00").started, "what was called off doesn't end")
        // A sync takes the event out for a moment.
        assertEquals(listOf("09:00 Dentist"), Phone(begins, "08:00", at9).until("09:10").change().change(at9).until("20:00").started)
        assertEquals(listOf("10:00 Dentist"), Phone(ends, "08:00", at9).until("10:01").change().change(at9).until("20:00").started)
    }

    /** Both accounts were invited, or somebody has copied it into the family's calendar. */
    @Test fun theSameEventInTwoCalendarsStartsItOnce() {
        fun copy(id: Long, title: String = "Board", from: String = "09:00", to: String = "10:00") = event(title, from, to, id = id)
        fun phone(t: Trigger.Calendar, time: String = "09:20") = Phone(t, "08:00", copy(1), copy(2)).until(time)
        assertEquals(listOf("09:00 Board"), phone(begins).until("20:00").started)
        assertEquals(listOf("08:50 Board"), phone(before(10)).until("20:00").started)
        assertEquals(listOf("10:00 Board"), phone(ends).until("20:00").started)
        // One of them is changed first, or only one of them ever is.
        for (one in listOf(1L, 2L)) {
            for (changed in listOf(copy(one, "Board and dinner"), copy(one, to = "11:00"), copy(one, from = "08:45"))) {
                assertEquals(listOf("09:00 Board"), phone(begins).change(changed, copy(3 - one)).until("20:00").started, "$one: $changed")
            }
            assertEquals(listOf("09:00 Board", "11:00 Board"), phone(begins).change(copy(one, from = "11:00", to = "12:00"), copy(3 - one)).until("20:00").started, "that one begins again")
            assertEquals(listOf("08:50 Board", "09:50 Board"), phone(before(10), "08:55").change(copy(one, from = "10:00", to = "11:00"), copy(3 - one)).until("20:00").started)
        }
    }

    @Test fun anEndIsOneOnlyWhileNothingElseGoesOn() {
        val (a, b) = event("A", "09:00", "10:00") to event("B", "10:05", "11:00")
        assertEquals(listOf("10:00 A", "11:00 B"), Phone(ends, "08:00", a, b).until("20:00").started)
        assertEquals(listOf("11:00 B"), Phone(ends, "08:00", a, b).until("09:58").offUntil("10:08").until("20:00").started, "it comes too late for the first one")
        fun first(to: String) = event("A", "09:00", to, id = 50)
        assertEquals(listOf("11:00 B"), Phone(ends, "08:00", first("10:30"), b).until("10:15").change(first("10:02"), b).until("20:00").started, "it was over sooner, but the next one has begun")
    }

    @Test fun beforeAnEndThatHasCountedThereIsNoOther() {
        val team = event("Team", "09:00", "09:50")
        fun next(from: String, to: String) = event("Next", from, to, id = 50)
        fun phone() = Phone(ends, "08:00", team, next("09:50", "10:00")).until("10:02")
        assertEquals(listOf("10:00 Next"), phone().change(team).until("20:00").started, "taken out afterwards")
        assertEquals(listOf("10:00 Next", "15:00 Next"), phone().change(team, next("14:00", "15:00")).until("20:00").started)
        assertEquals(listOf("10:00 Next"), phone().change(team, next("09:50", "10:00"), event("Entered late", "09:30", "09:58")).until("20:00").started)
    }

    @Test fun aSeriesThatIsMovedAsAWhole() {
        fun series(from: String, to: String) = (0L..1L).map { day -> event("Team", from, to, wednesday.plusDays(day)).let { it.copy(who = "5@${it.from}") } }.toTypedArray()
        fun phone() = Phone(begins, "08:00", *series("09:00", "10:00")).until("09:10")
        assertEquals(listOf("09:00 Team"), phone().change(*series("08:45", "10:00")).until("20:00").started, "only corrected")
        assertEquals(listOf("09:00 Team", "09:30 Team"), phone().change(*series("09:30", "10:30")).until("20:00").started, "it begins again")
        assertEquals(listOf("09:00 Team", "14:00 Team"), phone().change(*series("14:00", "15:00")).until("20:00").started)
        // “This and the following events”: the rest of them become a series of their own.
        fun following(from: String, to: String) = series(from, to).map { it.copy(who = "7@${it.from}") }.toTypedArray()
        assertEquals(listOf("09:00 Team"), phone().change(*following("09:00", "10:30")).until("20:00").started, "only longer")
        assertEquals(listOf("09:00 Team"), phone().change(*following("08:55", "10:00")).until("20:00").started, "only corrected")
        assertEquals(listOf("09:00 Team"), phone().change(*following("09:05", "10:00")).until("20:00").started, "only corrected")
        assertEquals(listOf("09:00 Team", "09:30 Team"), phone().change(*following("09:30", "10:30")).until("20:00").started, "it begins again")
        assertEquals(listOf("09:00 Team"), phone().change(*following("09:00", "10:00").map { it.copy(title = "Squad") }.toTypedArray()).until("20:00").started, "only renamed")
        val hourly = (9..12).map { h -> event("Drink", "%02d:00".format(h), "%02d:45".format(h)).let { it.copy(who = "6@${it.from}") } }.toTypedArray()
        assertEquals((9..12).map { "%02d:00 Drink".format(it) }, Phone(begins, "08:00", *hourly).apply { (9..12).forEach { until("%02d:20".format(it)).change(*hourly) } }.until("20:00").started)
    }

    /** A meeting is called off, and somebody else gets its time. */
    @Test fun oneThatTakesThePlaceOfAnotherStartsItToo() {
        val team = event("Team", "09:00", "10:00")
        val client = event("Client", "09:00", "10:00")
        assertEquals(listOf("08:50 Team", "08:55 Client"), Phone(before(10), "08:00", team).until("08:53").change().until("08:55").change(client).until("20:00").started)
        assertEquals(listOf("08:50 Team", "08:55 Client"), Phone(before(10), "08:00", team).until("08:55").change(client).until("20:00").started, "both with one sync")
        val again = team.copy(who = "77")
        assertEquals(listOf("09:00 Team", "09:10 Client"), Phone(begins, "08:00", team).until("09:05").change(again).until("09:10").change(again, client).until("20:00").started)
    }

    /** What lasts all day is stored at midnight in London, and in Tokyo that is 09:00. */
    @Test fun whatLastsAllDayIsNoMeetingAtNine() {
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"))
        val report = event("Report", "00:00", "23:59").copy(end = at("00:00", wednesday.plusDays(1)), allDay = true, from = utc(wednesday), to = utc(wednesday.plusDays(1)))
        val standup = event("Standup", "09:00", "09:30")
        fun phone(vararg events: Planned) = Phone(Trigger.Calendar(which = EventFilter(allDay = true)), "07:00", *events).until("08:30")
        assertEquals(listOf("09:00 Standup"), phone(report, standup).change(standup).until("20:00").started, "the report is done and deleted")
        assertEquals(listOf("09:00 Report"), phone(report).change(standup.copy(who = report.who, title = "Report")).until("20:00").started, "now it has a time")
    }

    @Test fun aDayBeforeIsTheSameTimeOfDay() {
        val sunday = LocalDate.of(2027, 3, 28)
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Berlin")) // there, the clocks go from 2 to 3 in the night to that Sunday
        val e = event("Brunch", "10:00", "12:00", sunday)
        assertEquals(at("10:00", sunday.minusDays(1)), CalendarTrigger.dues(before(24 * 60), listOf(e)).single().at)
        assertEquals(at("06:00", sunday), CalendarTrigger.dues(before(4 * 60), listOf(e)).single().at)
        val day = Planned("1", "Vacation", "", WORK, at("00:00", sunday), at("00:00", sunday.plusDays(1)), allDay = true, free = true, from = 0, to = 0)
        assertEquals(at("20:00", sunday.minusDays(1)), CalendarTrigger.dues(before(4 * 60), listOf(day)).single().at, "the evening before")
    }

    @Test fun aPhoneThatTravelsStartsNothingTwice() {
        FakeCalendar.event(1, "Vacation", utc(wednesday), utc(wednesday.plusDays(1)), allDay = true)
        val which = EventFilter(allDay = true)
        fun look(before: CalendarTrigger.Watch?, now: Long) = CalendarTrigger.look(before, 1, Trigger.Calendar(which = which), false, read(now, now + 24 * HOUR).of(which), now)
        val evening = at("22:00", wednesday.minusDays(1))
        val first = look(null, evening)
        assertEquals(at("00:00"), first.next)
        val midnight = look(first.watch, at("00:00"))
        assertEquals(1, midnight.starts.size)
        val now = at("09:00")
        for (id in listOf("America/New_York", "Asia/Tokyo")) {
            TimeZone.setDefault(TimeZone.getTimeZone(id))
            assertEquals(0, look(midnight.watch, now).starts.size, id)
        }
    }

    // ---- What becomes of it ----

    private val sound = app.getSystemService(AudioManager::class.java)
    private val notices = app.getSystemService(NotificationManager::class.java)
    private val now = System.currentTimeMillis()

    private suspend fun until(what: String, check: suspend () -> Boolean) {
        withTimeoutOrNull(8_000) {
            while (!check()) {
                shadowOf(Looper.getMainLooper()).idle()
                delay(10)
            }
            true
        } ?: throw AssertionError("never: $what. In the log: ${lines()}")
    }

    private suspend fun lines() = app.repo.log.first().sortedBy { it.id }.map { "${it.trigger}: ${it.result}" }

    private suspend fun save(vararg steps: Action, trigger: Trigger = begins, back: Boolean = false, mode: RunMode = RunMode.IMMEDIATELY, once: Boolean = false): Automation {
        val a = Automation(0, "Test", true, trigger, steps.toList(), mode, notifyWhenRun = false, once = once, putBack = if (back) PutBack() else null)
        return a.copy(id = app.repo.save(a)).also { Engine.calendar(app) }
    }

    private suspend fun look() {
        Engine.calendar(app)
        until("the runs are over") { Engine.runs.isEmpty() }
    }

    private val vibrate = Action.SetRinger(RingerMode.VIBRATE)
    private fun note() = Action.ShowNotification(Detail.TITLE.mark, "${Detail.BEGINS.mark}-${Detail.ENDS.mark} ${Detail.PLACE.mark}")
    private fun shown() = shadowOf(notices).allNotifications.map { "${it.extras.getCharSequence("android.title")}|${it.extras.getCharSequence("android.text")}" }

    @Test fun itIsQuietUntilTheLastMeetingIsOver() = runBlocking {
        save(vibrate, back = true)
        FakeCalendar.event(1, "First", now - MINUTE, now + 30 * MINUTE)
        look()
        assertEquals(AudioManager.RINGER_MODE_VIBRATE, sound.ringerMode)
        FakeCalendar.events.clear()
        FakeCalendar.event(1, "First", now - MINUTE, now - 1_000)
        FakeCalendar.event(2, "Second", now - 1_000, now + 30 * MINUTE)
        look()
        assertEquals(AudioManager.RINGER_MODE_VIBRATE, sound.ringerMode, "the next one has begun")
        FakeCalendar.broken = true
        look()
        assertEquals(AudioManager.RINGER_MODE_VIBRATE, sound.ringerMode, "nobody knows whether it is over")
        FakeCalendar.broken = false
        FakeCalendar.events.clear()
        look()
        assertEquals(AudioManager.RINGER_MODE_NORMAL, sound.ringerMode, "called off")
        assertEquals("Calendar event ended: Put back: Ringer", lines().last())
        assertEquals(2, lines().count { it == "Calendar event began: Ran 1 action" }, "${lines()}")
        assertTrue(lines().none { "First" in it || "Second" in it }, "no title in the log")
    }

    @Test fun beforeItAndUntilItsEnd() = runBlocking {
        save(vibrate, trigger = before(10), back = true)
        FakeCalendar.event(1, "Meeting", now + 5 * MINUTE, now + 30 * MINUTE)
        look()
        assertEquals(AudioManager.RINGER_MODE_VIBRATE, sound.ringerMode)
        look()
        assertEquals(AudioManager.RINGER_MODE_VIBRATE, sound.ringerMode, "it hasn't even begun")
        FakeCalendar.events.clear()
        FakeCalendar.event(1, "Meeting", now + 60 * MINUTE, now + 90 * MINUTE)
        look()
        assertEquals(AudioManager.RINGER_MODE_NORMAL, sound.ringerMode, "it was moved")
    }

    @Test fun withoutThePermissionItGoesBackAtOnce() = runBlocking {
        save(vibrate, back = true)
        FakeCalendar.event(1, "Meeting", now - MINUTE, now + 30 * MINUTE)
        look()
        assertEquals(AudioManager.RINGER_MODE_VIBRATE, sound.ringerMode)
        FakeCalendar.allow(false)
        look()
        assertEquals(AudioManager.RINGER_MODE_NORMAL, sound.ringerMode)
        assertEquals("Calendar permission is off: Put back: Ringer", lines().last())
        FakeCalendar.allow(true)
        look()
        assertEquals(AudioManager.RINGER_MODE_NORMAL, sound.ringerMode, "giving it starts nothing")
    }

    @Test fun theStepsKnowTheEvent() = runBlocking {
        val soon = now + 5 * MINUTE
        save(note(), trigger = before(10))
        FakeCalendar.event(1, "Dentist", soon, soon + HOUR, place = "Main Street 5")
        look()
        until("the notification") { shown().isNotEmpty() }
        assertEquals(listOf("Dentist|${moment(soon, now)}-${moment(soon + HOUR, now)} Main Street 5".bare()), shown())
    }

    @Test fun theQuestionSaysWhichEvent() = runBlocking {
        val a = save(vibrate, mode = RunMode.AFTER_CONFIRMATION, back = true)
        FakeCalendar.event(1, "Board", now - MINUTE, now + 30 * MINUTE)
        look()
        val question = shadowOf(notices).allNotifications.single()
        assertEquals("Board, ${moment(now - MINUTE, now)}".bare(), question.extras.getCharSequence("android.text").toString().bare())
        question.actions[0].actionIntent.send()
        until("the run") { sound.ringerMode == AudioManager.RINGER_MODE_VIBRATE && Engine.runs.isEmpty() }
        assertEquals(listOf(a.id), Afterwards.going(app).map { it.id }, "the tap was an answer to its trigger")
        assertEquals("Calendar event began (confirmed): Ran 1 action", lines().last())
        FakeCalendar.events.clear()
        look()
        assertEquals(AudioManager.RINGER_MODE_NORMAL, sound.ringerMode)
    }

    /** Two that begin at the same minute: nobody can tap two questions of the same shortcut, but each event has its own run. */
    @Test fun thereIsOneQuestionForAllThatBeginTogether() = runBlocking {
        val a = save(note(), trigger = before(24 * 60), mode = RunMode.AFTER_CONFIRMATION)
        val day = 24 * HOUR
        FakeCalendar.event(1, "Dentist", now + day - 1_000, now + day + HOUR)
        FakeCalendar.event(2, "Lunch", now + day - 1_000, now + day + 2 * HOUR)
        look()
        val question = shadowOf(notices).allNotifications.single()
        val says = question.extras.getCharSequence("android.text").toString().bare()
        val time = moment(now + day - 1_000, now, stays = true).bare()
        assertEquals("Dentist, $time · Lunch, $time", says)
        assertFalse("tomorrow" in says, "it may be read tomorrow")
        question.actions[0].actionIntent.send()
        until("both runs") { lines().count { it == "Before a calendar event (confirmed): Ran 1 action" } == 2 && Engine.runs.isEmpty() }
        assertEquals(setOf("Dentist", "Lunch"), shown().map { it.substringBefore('|') }.toSet())
        assertTrue(shown().all { "|tomorrow at " in it }, "${shown()}")

        notices.cancelAll()
        app.repo.save(a.copy(runMode = RunMode.IMMEDIATELY))
        FakeCalendar.event(3, "Call", now + day - 500, now + day + HOUR)
        FakeCalendar.event(4, "Walk", now + day - 500, now + day + HOUR)
        look()
        until("both notifications") { shown().size == 2 }
        assertEquals(setOf("Call", "Walk"), shown().map { it.substringBefore('|') }.toSet())
    }

    /** It began long before it was entered, so it was too late for it. That may not change because its owner now wants the ringer back. */
    @Test fun wantingThingsBackStartsNothing() = runBlocking {
        val a = save(vibrate, trigger = before(60))
        FakeCalendar.event(1, "Meeting", now + 20 * MINUTE, now + 50 * MINUTE)
        look()
        app.repo.save(a.copy(putBack = PutBack()))
        look()
        assertEquals(emptyList(), lines())
        FakeCalendar.event(2, "Another", now + 30 * MINUTE, now + 50 * MINUTE)
        look()
        assertEquals(listOf("Before a calendar event: Ran 1 action"), lines(), "what is new does")
    }

    /** Somebody opens the shortcut during the meeting and takes out the step that made the phone quiet. */
    @Test fun itGoesBackAtTheEndAlsoWithoutItsStep() = runBlocking {
        val a = save(vibrate, back = true)
        FakeCalendar.event(1, "Meeting", now - MINUTE, now + 30 * MINUTE)
        look()
        app.repo.save(a.copy(actions = listOf(note())))
        look()
        assertEquals(AudioManager.RINGER_MODE_VIBRATE, sound.ringerMode, "it goes on")
        assertEquals(now + 30 * MINUTE, looks().single(), "somebody has to look at the end")
        FakeCalendar.events.clear()
        look()
        assertEquals(AudioManager.RINGER_MODE_NORMAL, sound.ringerMode)
        FakeCalendar.event(2, "Next", now - 1_000, now + 30 * MINUTE)
        look()
        assertTrue(shown().any { it.startsWith("Next|") }, "the new step runs for the next one: ${lines()}")
    }

    /** The editor doesn't show Put It Back where no step can go back. It may still be on, from before that step was changed. */
    @Test fun aWishThatCannotComeTrueChangesNothing() = runBlocking {
        save(note(), trigger = before(24 * 60), back = true)
        FakeCalendar.event(1, "Entered for today", now + 6 * HOUR, now + 7 * HOUR)
        look()
        assertEquals(emptyList(), lines(), "it isn't a day before any more")
    }

    @Test fun savingOrTurningOnStartsNothing() = runBlocking {
        FakeCalendar.event(1, "Meeting", now - MINUTE, now + 30 * MINUTE)
        val a = save(vibrate)
        look()
        app.repo.save(a.copy(enabled = false))
        look()
        app.repo.save(a)
        look()
        app.repo.save(a.copy(trigger = begins.copy(which = EventFilter("meet"))))
        look()
        assertEquals(emptyList(), lines())
        FakeCalendar.event(2, "Another meeting", now - 1_000, now + 10 * MINUTE)
        look()
        assertEquals(listOf("Calendar event began: Ran 1 action"), lines())
        look()
        assertEquals(1, lines().size)
    }

    @Test fun aTapOnRunLastsAsLongAsTheEvent() = runBlocking {
        FakeCalendar.event(1, "Meeting", now - MINUTE, now + 30 * MINUTE)
        val a = save(vibrate, note(), back = true)
        AppViewModel(app).runNow(a)
        until("the run by hand") { lines().size == 1 && Engine.runs.isEmpty() }
        assertTrue(shown().single().startsWith("Meeting|"))
        FakeCalendar.events.clear()
        FakeCalendar.event(2, "Next", now + 60 * MINUTE, now + 70 * MINUTE)
        look()
        assertEquals(AudioManager.RINGER_MODE_NORMAL, sound.ringerMode)
        notices.cancelAll()
        AppViewModel(app).runNow(a)
        until("the other run by hand") { shown().isNotEmpty() && Engine.runs.isEmpty() }
        assertTrue(shown().single().startsWith("Next|"), "${shown()}")
        assertEquals(emptyList(), Afterwards.going(app), "there is no event that would end it")
        assertEquals(AudioManager.RINGER_MODE_VIBRATE, sound.ringerMode)
    }

    @Test fun oneThatTurnsItselfOffRunsOnce() = runBlocking {
        val a = save(vibrate, once = true)
        FakeCalendar.event(1, "A", now - MINUTE, now + 30 * MINUTE)
        FakeCalendar.event(2, "B", now - MINUTE, now + 20 * MINUTE)
        look()
        assertEquals(listOf("Calendar event began: Ran 1 action"), lines())
        assertFalse(assertNotNull(app.repo.get(a.id)).enabled)
    }

    // ---- When it looks ----

    private val alarms = app.getSystemService(AlarmManager::class.java)
    private fun looks() = shadowOf(alarms).scheduledAlarms.filter { shadowOf(it.operation).savedIntent.action == AlarmReceiver.CALENDAR }.map { it.triggerAtMs }
    private fun hears() = app.packageManager.getComponentEnabledSetting(ComponentName(app, CalendarReceiver::class.java)) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED

    @Test fun itLooksAgainInTime() = runBlocking {
        val a = save(vibrate, trigger = before(10))
        assertTrue(looks().single() in now + 23 * HOUR..now + 25 * HOUR, "once a day in any case")
        FakeCalendar.event(1, "Meeting", now + 2 * HOUR, now + 3 * HOUR)
        look()
        assertEquals(now + 2 * HOUR - 10 * MINUTE, looks().single())
        FakeCalendar.event(2, "Tomorrow", now + 26 * HOUR, now + 27 * HOUR)
        FakeCalendar.broken = true
        look()
        val soon = looks().single()
        assertTrue(soon <= System.currentTimeMillis() + MINUTE, "it can be read again soon")
        repeat(20) { look() }
        assertTrue(looks().single() > now + 10 * HOUR, "but if that never works, it doesn't try every minute")
        FakeCalendar.broken = false
        look()
        assertEquals(now + 2 * HOUR - 10 * MINUTE, looks().single())
        FakeCalendar.allow(false)
        look()
        assertTrue(looks().single() > now + 23 * HOUR)
        app.repo.save(a.copy(enabled = false))
        look()
        assertEquals(emptyList(), looks())
        FakeCalendar.allow(true)
        FakeCalendar.broken = true
        assertNull(CalendarTrigger.going(app, begins))
        FakeCalendar.broken = false
        look()
        assertTrue(looks().single() <= System.currentTimeMillis() + MINUTE, "whoever waits for an end couldn't see it for a moment")
    }

    /** Android tells of changes in the calendar only while somebody wants to know. */
    @Test fun itHearsOfChangesOnlyWhileOneWaits() = runBlocking {
        assertFalse(hears())
        val a = save(vibrate)
        Engine.sync(app)
        until("it hears") { hears() }
        CalendarReceiver().onReceive(app, Intent(Intent.ACTION_PROVIDER_CHANGED))
        CalendarReceiver().onReceive(app, Intent(Intent.ACTION_PROVIDER_CHANGED))
        assertEquals(2, looks().size, "one look for what is due, and one for all the changes")
        FakeCalendar.event(1, "Meeting", now - MINUTE, now + 30 * MINUTE)
        AlarmReceiver().onReceive(app, Intent(AlarmReceiver.CALENDAR))
        until("the run") { lines() == listOf("Calendar event began: Ran 1 action") }
        app.repo.save(a.copy(enabled = false))
        Engine.sync(app)
        until("it is quiet") { !hears() }
    }

    /** What stands in the app's own storage about events can't be read by anybody. */
    @Test fun noTitleIsKept() = runBlocking {
        save(vibrate, back = true)
        FakeCalendar.event(1, "Secret", now - MINUTE, now + 30 * MINUTE, place = "Hideout")
        look()
        for (name in listOf("calendar", "afterwards")) {
            val kept = app.getSharedPreferences(name, Context.MODE_PRIVATE).all.values.joinToString()
            assertTrue(kept.isNotEmpty(), name)
            assertFalse("Secret" in kept || "Hideout" in kept, kept)
        }
    }

    // ---- The If and the next event ----

    @Test fun theIfAsksAboutADay() {
        fun holds(c: Condition.InCalendar, now: Long = at("10:00")) = Conditions.holds(c, state.copy(planned = CalendarTrigger.isPlanned(app, c, now)))
        val dentist = EventFilter("dentist")
        FakeCalendar.event(1, "Dentist", at("09:30"), at("10:30"))
        FakeCalendar.event(2, "Vacation", utc(wednesday.plusDays(1)), utc(wednesday.plusDays(2)), allDay = true)
        assertTrue(holds(Condition.InCalendar(which = dentist)))
        assertFalse(holds(Condition.InCalendar(yes = false, which = dentist)))
        assertFalse(holds(Condition.InCalendar(which = dentist), at("10:30")), "it is over")
        assertTrue(holds(Condition.InCalendar(which = dentist), at("09:30")))
        assertTrue(holds(Condition.InCalendar(CalendarDay.TODAY, which = dentist), at("23:00")), "it was today")
        assertFalse(holds(Condition.InCalendar(CalendarDay.TOMORROW, which = dentist)))
        val vacation = EventFilter().about("vacation")
        assertTrue(vacation.allDay, "whoever gives a word means a day that is marked so, too")
        assertTrue(holds(Condition.InCalendar(CalendarDay.TOMORROW, which = vacation)))
        assertFalse(holds(Condition.InCalendar(CalendarDay.TODAY, which = vacation), at("23:59")))
        assertTrue(holds(Condition.InCalendar(CalendarDay.TODAY, which = vacation), at("06:30", wednesday.plusDays(1))))
        assertFalse(holds(Condition.InCalendar(CalendarDay.TODAY, which = vacation), at("00:00", wednesday.plusDays(2))), "it ends at midnight")
        assertFalse(holds(Condition.InCalendar(CalendarDay.TOMORROW)), "without a word it is no appointment")
    }

    @Test fun theLogSaysThatTheIfCouldNotLook() = runBlocking {
        val asks = arrayOf(Action.If(Condition.InCalendar(yes = false), listOf(vibrate)))
        for (once in listOf(false, true)) {
            val a = save(*asks, trigger = Trigger.Charger(), once = once)
            FakeCalendar.allow(false)
            Engine.onTriggered(app, a.id, "Charger connected")
            until("the run") { Engine.runs.isEmpty() && sound.ringerMode == AudioManager.RINGER_MODE_VIBRATE }
            assertTrue("Couldn't read the calendar" in lines().last(), "${lines()}")
            assertEquals(AudioManager.RINGER_MODE_VIBRATE, sound.ringerMode, "without a look there is no event")
            sound.ringerMode = AudioManager.RINGER_MODE_NORMAL
            FakeCalendar.allow(true)
            Engine.onTriggered(app, app.repo.save(a.copy(id = 0)), "Charger connected")
            until("the other run") { sound.ringerMode == AudioManager.RINGER_MODE_VIBRATE && Engine.runs.isEmpty() }
            assertFalse("calendar" in lines().last(), "${lines()}")
            sound.ringerMode = AudioManager.RINGER_MODE_NORMAL
        }
    }

    @Test fun aNextEventThatCannotBeReadCostsOnlyItsStep() = runBlocking {
        val a = save(Action.ShowNotification("Next", Detail.NEXT_EVENT.mark), vibrate, trigger = Trigger.Charger())
        FakeCalendar.allow(false)
        Engine.onTriggered(app, a.id, "Charger connected")
        until("the run") { lines().size == 1 && Engine.runs.isEmpty() }
        assertEquals(AudioManager.RINGER_MODE_VIBRATE, sound.ringerMode, "the next step did its job")
        assertTrue(lines().single().startsWith("Charger connected: Failed: Calendar permission is off"), "${lines()}")
        assertTrue(shown().none { it.startsWith("Next|") }, "${shown()}")
    }

    private val state = PhoneState(50, false, null, 0, 1, false)

    @Test fun theNextEventIsAText() {
        val now = at("10:00")
        fun next() = CalendarTrigger.next(app, now)
        assertEquals("nothing planned", next())
        FakeCalendar.event(5, "In 8 days", at("09:30", wednesday.plusDays(8)), at("10:00", wednesday.plusDays(8)))
        assertEquals("nothing planned", next())
        FakeCalendar.event(1, "Going on", at("09:00"), at("11:00"))
        FakeCalendar.event(2, "Birthday", utc(wednesday), utc(wednesday.plusDays(1)), allDay = true)
        FakeCalendar.event(3, "Dentist", at("09:30", wednesday.plusDays(1)), at("10:00", wednesday.plusDays(1)))
        assertEquals("Dentist, tomorrow at 09:30", next())
        FakeCalendar.event(4, "Call", at("12:15"), at("12:30"))
        assertEquals("Call, 12:15", next())
        I18n.useForTest(true)
        assertEquals("Call, 12:15", next())
        assertEquals("מחר ב-09:30", moment(at("09:30", wednesday.plusDays(1)), now).bare())
        I18n.useForTest(false)
        FakeCalendar.allow(false)
        assertEquals("Calendar permission is off", runCatching { next() }.exceptionOrNull()?.message?.bare())
        FakeCalendar.allow(true)
        FakeCalendar.broken = true
        assertEquals("Couldn't read the calendar", runCatching { next() }.exceptionOrNull()?.message)
    }

    @Test fun aTimeSaysItsDayUnlessItIsToday() {
        val now = at("10:00")
        fun said(day: Long, allDay: Boolean = false) = moment(at("09:30", wednesday.plusDays(day)), now, allDay).bare()
        assertEquals(listOf("09:30", "tomorrow at 09:30", "Friday at 09:30", "Tuesday at 09:30"), listOf(0L, 1, 2, 6).map { said(it) })
        assertEquals(listOf("today", "tomorrow", "Friday"), listOf(0L, 1, 2).map { said(it, allDay = true) })
        assertEquals(listOf("09:30", "Thursday at 09:30"), listOf(0L, 1).map { moment(at("09:30", wednesday.plusDays(it)), now, stays = true).bare() })
        assertEquals("Wednesday", moment(at("00:00"), now, allDay = true, stays = true).bare())
        assertTrue("Jan 6, 2027" in said(7), said(7))
        assertTrue("Dec 29, 2026" in said(-1), "a long event began before today")
        val trip = Planned("1", "Trip", "", WORK, at("00:00"), at("00:00", wednesday.plusDays(2)), allDay = true, free = true, from = 0, to = 0)
        assertEquals("tomorrow", trip.details(now)[Detail.ENDS], "its last day")
        assertEquals("Event", trip.copy(title = " ").details(now)[Detail.TITLE])
    }

    // ---- What the editor says ----

    @Test fun theRowSaysWhatComesNext() {
        val now = at("10:00")
        val next = wednesday.plusDays(1)
        fun said(t: Trigger.Calendar) = read(now, now + CalendarTrigger.WEEK).about(t, now).bare()
        fun said(c: Condition.InCalendar) = read(now, now + CalendarTrigger.WEEK).about(c, now).bare()
        assertEquals("Nothing in the next 7 days. ${aboutCalendars()}", said(begins))
        FakeCalendar.event(1, "Vacation", utc(next), utc(next.plusDays(1)), allDay = true)
        assertEquals("“Vacation” lasts all day or is marked as free, so it doesn't count.", said(begins))
        assertEquals("Next: tomorrow at 00:00 · Vacation", said(Trigger.Calendar(which = EventFilter(allDay = true))))
        assertEquals("Next: 20:00 · Vacation", said(Trigger.Calendar(CalendarEvent.BEFORE, 240, EventFilter(allDay = true))))
        assertEquals("Next: tomorrow · Vacation", said(Condition.InCalendar(which = EventFilter("vacat", allDay = true))))
        FakeCalendar.event(2, "Meeting", at("09:00"), at("11:00"))
        assertEquals("Next: 11:00 · Meeting", said(ends))
        assertEquals("Now: Meeting", said(Condition.InCalendar()))
        val lost = EventFilter(calendars = listOf(CalendarRef(9, "Choir")))
        assertEquals("“Choir” isn't on this phone. ${aboutCalendars()}", said(Trigger.Calendar(which = lost)))
        assertEquals("“Choir” isn't on this phone. Next: 11:00 · Meeting", said(ends.copy(which = lost.copy(calendars = lost.calendars + CalendarRef(WORK, "Work")))))
        assertTrue(Agenda(emptyList(), emptyList()).about(begins, now).startsWith("There are no calendars on this phone."))
    }

    /** What is too close to start it any more isn't one that lasts all day. */
    @Test fun theRowSaysNothingWrong() {
        val now = at("10:00")
        fun said(t: Trigger.Calendar) = read(now, now + CalendarTrigger.WEEK).about(t, now).bare()
        FakeCalendar.event(1, "Dentist", at("09:00", wednesday.plusDays(1)), at("10:00", wednesday.plusDays(1)))
        assertEquals("Nothing in the next 7 days. ${aboutCalendars()}", said(before(24 * 60)))
        assertEquals("Next: tomorrow at 09:00 · Dentist", said(begins))
        FakeCalendar.event(2, "Party", at("20:00", wednesday.plusDays(7)), at("23:00", wednesday.plusDays(7)))
        assertEquals("Nothing in the next 7 days. ${aboutCalendars()}", said(begins.copy(which = EventFilter("party"))), "that is more than 7 days ahead")
        FakeCalendar.event(3, "Vacation", utc(wednesday), utc(wednesday.plusDays(1)), allDay = true)
        assertEquals("“Vacation” lasts all day or is marked as free, so it doesn't count.", said(before(24 * 60).copy(which = EventFilter("vacation"))))
    }

    /** An If about a day looks at the whole day, and so does the line below it. */
    @Test fun theRowOfAnIfIsAboutItsDay() {
        val now = at("10:00")
        fun said(day: CalendarDay) = read(now, now + CalendarTrigger.WEEK).about(Condition.InCalendar(day), now).bare()
        FakeCalendar.event(1, "Breakfast", at("08:00"), at("09:00"))
        FakeCalendar.event(2, "Concert", at("20:00", wednesday.plusDays(3)), at("22:00", wednesday.plusDays(3)))
        assertEquals("Today: Breakfast", said(CalendarDay.TODAY))
        assertEquals("Next: Saturday at 20:00 · Concert", said(CalendarDay.NOW))
        assertEquals("Next: Saturday at 20:00 · Concert", said(CalendarDay.TOMORROW))
        FakeCalendar.event(3, "Dentist", at("09:00", wednesday.plusDays(1)), at("10:00", wednesday.plusDays(1)))
        assertEquals("Tomorrow: Dentist", said(CalendarDay.TOMORROW))
    }

    @Test fun theCalendarsToChooseFrom() {
        val now = at("10:00")
        FakeCalendar.event(1, "Dentist", at("12:00"), at("13:00"))
        FakeCalendar.event(2, "New Year", utc(LocalDate.of(2027, 1, 1)), utc(LocalDate.of(2027, 1, 2)), calendar = HOLIDAYS, allDay = true, free = true)
        val week = Week(read(now, now + CalendarTrigger.WEEK), "", null)
        fun said(vararg chosen: CalendarRef) = week.choices(chosen.asList(), now).map { "${if (it.chosen) "+" else "-"}${it.ref.name}: ${it.note}".bare() }
        assertEquals(
            listOf("-Family: Nothing in the next 7 days", "-Old: Nothing in the next 7 days", "+Work: Next: 12:00 · Dentist", "-Holidays: Next: Friday · New Year", "+Choir: Not on this phone"),
            said(CalendarRef(77, "Work"), CalendarRef(9, "Choir")),
        )
        assertEquals(CalendarRef(WORK, "Work"), week.choices(listOf(CalendarRef(77, "Work")), now).first { it.chosen }.ref, "from now on with the number it has here")
        FakeCalendar.calendar(5, "Work", account = "choir@example.com")
        val twins = Week(read(now, now + CalendarTrigger.WEEK), "", null).choices(emptyList(), now)
        assertEquals(listOf("me@example.com", "choir@example.com"), twins.filter { it.ref.name == "Work" }.map { it.account }, "both are called the same")
        assertTrue(twins.filter { it.ref.name != "Work" }.all { it.account == null })
        val unknown = Week(null, "", null)
        assertEquals(listOf(null), unknown.choices(listOf(CalendarRef(9, "Choir"))).map { it.note }, "nobody knows yet")

        fun asks(vararg of: CalendarRef) = week.asksForAllDay(EventFilter(calendars = of.asList()))
        assertTrue(asks())
        assertFalse(asks(CalendarRef(HOLIDAYS, "Holidays")), "there, all of them count")
        assertTrue(asks(CalendarRef(HOLIDAYS, "Holidays"), CalendarRef(WORK, "Work")))
        assertTrue(asks(CalendarRef(9, "Choir")))
        assertTrue(unknown.asksForAllDay(EventFilter(calendars = listOf(CalendarRef(HOLIDAYS, "Holidays")))))
    }

    @Test fun theWordOfAnIfBringsAllDayEventsWithIt() {
        val typed = "Va".fold(EventFilter()) { which, c -> which.about(which.contains + c) }
        assertEquals(EventFilter("Va", allDay = true), typed)
        assertEquals(EventFilter("Vac"), typed.copy(allDay = false).about("Vac"), "who turned it off meant that")
        assertEquals(EventFilter(), typed.about(""))
    }

    // ---- As it stands in the app ----

    @Test fun itsSentences() {
        fun say(t: Trigger) = t.label().bare()
        assertEquals("When a calendar event begins", say(begins))
        assertEquals("When a calendar event with “gym” ends (Work, Family)", say(ends.copy(which = EventFilter("gym", listOf(CalendarRef(1, "Work"), CalendarRef(2, "Family"))))))
        assertEquals("10 min before a calendar event", say(before(10)))
        assertEquals("1 day before a calendar event with “gym”", say(before(1440).copy(which = EventFilter("gym"))))
        fun say(c: Condition) = c.label().bare()
        assertEquals("the calendar has an event now", say(Condition.InCalendar()))
        assertEquals("the calendar has no event tomorrow with “Vacation” (Work)", say(Condition.InCalendar(CalendarDay.TOMORROW, false, EventFilter("Vacation", listOf(CalendarRef(1, "Work"))))))
        I18n.useForTest(true)
        assertEquals("כשמתחיל אירוע ביומן עם “חוג”", say(begins.copy(which = EventFilter("חוג"))))
        assertEquals("10 דק׳ לפני אירוע ביומן", say(before(10)))
        assertEquals("אין מחר אירוע ביומן עם “חופשה”", say(Condition.InCalendar(CalendarDay.TOMORROW, false, EventFilter("חופשה"))))
    }

    @Test fun itIsSavedAndEndsAsItShould() {
        val which = EventFilter("gym", listOf(CalendarRef(1, "Work")), allDay = true)
        val a = Automation(
            1, "Gym", trigger = before(30).copy(which = which), actions = listOf(Action.If(Condition.InCalendar(CalendarDay.TODAY, false, which), listOf(vibrate))), putBack = PutBack(),
        )
        assertEquals(a, AutomationJson.decode(AutomationJson.encode(a)))
        assertEquals(before(30).copy(event = CalendarEvent.ENDS, which = which), a.trigger.end())
        assertNull(ends.end())
        assertNotNull(Draft(trigger = begins, actions = listOf(vibrate)).backNote(emptyList()))
        assertNull(Draft(trigger = ends, actions = listOf(vibrate)).backNote(emptyList()))
        assertEquals("gym", (a.forTheCar().trigger as Trigger.Calendar).which.contains)
        assertEquals(emptyList(), (a.forTheCar().trigger as Trigger.Calendar).which.calendars, "its name can be an address")
        assertEquals(EventFilter("gym", allDay = true), ((a.forTheCar().actions.single() as Action.If).condition as Condition.InCalendar).which)
    }

    /** One that was renamed, or never was on this phone. */
    @Test fun aChosenCalendarThatIsGoneNeedsSetup() {
        val gone = EventFilter(calendars = listOf(CalendarRef(9, "Choir"), CalendarRef(77, "Work")))
        val a = Automation(1, "A", trigger = begins.copy(which = gone), actions = listOf(vibrate), notifyWhenRun = false)
        val b = Automation(2, "B", trigger = Trigger.Manual, actions = listOf(Action.If(then = listOf(Action.If(Condition.InCalendar(which = gone), listOf(vibrate))))))
        val c = Automation(3, "C", trigger = Trigger.Manual, actions = listOf(Action.RunAutomation(2, "B")))
        val d = Automation(4, "D", trigger = begins, actions = listOf(vibrate), notifyWhenRun = false)
        fun missing() = Permissions.missing(app, listOf(a, b, c, d), CalendarTrigger.names(app)).values.map { all -> all.map { Permissions.describe(it).bare() }.filter { "Calendar" in it } }
        assertEquals(listOf(listOf("Calendar “Choir”"), listOf("Calendar “Choir”"), listOf("Calendar “Choir”"), emptyList()), missing())
        FakeCalendar.broken = true
        assertEquals(List(4) { emptyList<String>() }, missing(), "nobody knows")
        FakeCalendar.broken = false
        FakeCalendar.allow(false)
        assertEquals(List(4) { listOf("Calendar") }, missing())
    }

    @Test fun itAsksForThePermissionOnlyWhenItNeedsIt() {
        fun needs(trigger: Trigger, action: Action) = Permissions.CALENDAR in Permissions.needed(Automation(trigger = trigger, actions = listOf(action), notifyWhenRun = false), emptyList())
        assertTrue(needs(begins, vibrate))
        assertTrue(needs(Trigger.Charger(), Action.If(Condition.InCalendar(), listOf(vibrate))))
        assertTrue(needs(Trigger.Manual, Action.Speak(Detail.NEXT_EVENT.mark)))
        assertTrue(needs(Trigger.Manual, Action.If(then = listOf(Action.ShowNotification("a", Detail.NEXT_EVENT.mark)))))
        assertFalse(needs(Trigger.Charger(), Action.Speak(Detail.TIME.mark)))
    }
}
