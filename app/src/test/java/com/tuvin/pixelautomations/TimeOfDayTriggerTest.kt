package com.tuvin.pixelautomations

import com.tuvin.pixelautomations.model.TimeWindow
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.triggers.TimeOfDayTrigger
import java.time.Duration
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.test.Test
import kotlin.test.assertEquals

class TimeOfDayTriggerTest {
    private val tz = ZoneId.of("Asia/Jerusalem")

    // 2026-10-27 is a Tuesday.
    private fun at(day: Int, h: Int, m: Int, month: Int = 10) = ZonedDateTime.of(2026, month, day, h, m, 0, 0, tz)

    @Test fun laterTodayWhenTimeNotPassed() {
        assertEquals(at(27, 21, 30), TimeOfDayTrigger.nextOccurrence(at(27, 20, 0), Trigger.TimeOfDay(21, 30)))
    }

    @Test fun tomorrowWhenTimePassed() {
        assertEquals(at(28, 7, 0), TimeOfDayTrigger.nextOccurrence(at(27, 20, 0), Trigger.TimeOfDay(7, 0)))
    }

    @Test fun sameMinuteMeansNextDay() {
        assertEquals(at(28, 20, 0), TimeOfDayTrigger.nextOccurrence(at(27, 20, 0), Trigger.TimeOfDay(20, 0)))
    }

    @Test fun skipsToNextAllowedDay() {
        // Weekends only, asked on Tuesday evening: Saturday 31 Oct.
        val t = Trigger.TimeOfDay(9, 0, days = setOf(6, 7))
        assertEquals(at(31, 9, 0), TimeOfDayTrigger.nextOccurrence(at(27, 20, 0), t))
    }

    @Test fun sameWeekdayNextWeekWhenTodayPassed() {
        val t = Trigger.TimeOfDay(8, 0, days = setOf(2)) // Tuesday
        assertEquals(at(3, 8, 0, month = 11), TimeOfDayTrigger.nextOccurrence(at(27, 9, 0), t))
    }

    @Test fun keepsWallClockTimeAcrossDstChange() {
        // Israel leaves summer time on Sunday 25 Oct 2026; an 08:00 alarm stays at 08:00 local.
        val now = ZonedDateTime.of(2026, 10, 24, 9, 0, 0, 0, tz)
        val next = TimeOfDayTrigger.nextOccurrence(now, Trigger.TimeOfDay(8, 0))
        assertEquals(8, next.hour)
        assertEquals(25, next.dayOfMonth)
    }

    private fun every(minutes: Int, from: Int, to: Int, vararg days: Int) = Trigger.Every(minutes, TimeWindow(from * 60, to * 60), days.toSet())

    @Test fun everyHourCountsFromTheBeginningOfItsHours() {
        val hourly = every(60, 8, 20)
        assertEquals(at(27, 11, 0), TimeOfDayTrigger.nextFire(at(27, 10, 20), hourly))
        assertEquals(at(27, 11, 0), TimeOfDayTrigger.nextFire(at(27, 10, 0), hourly), "not the one that is just running")
        assertEquals(at(27, 20, 0), TimeOfDayTrigger.nextFire(at(27, 19, 59), hourly), "the end counts, too")
        assertEquals(at(28, 8, 0), TimeOfDayTrigger.nextFire(at(27, 20, 0), hourly))
        assertEquals(at(27, 10, 15), TimeOfDayTrigger.nextFire(at(27, 9, 30), every(45, 8, 20)), "8:00, 8:45, 9:30, 10:15")
    }

    @Test fun everyHourOnSomeDays() {
        // Friday evening, then nothing until Monday
        assertEquals(at(2, 8, 0, month = 11), TimeOfDayTrigger.nextFire(at(30, 20, 0), every(60, 8, 20, 1, 2, 3, 4, 5)))
    }

    /** What comes after midnight belongs to the evening before. */
    @Test fun theHoursMayGoPastMidnight() {
        assertEquals(at(28, 0, 0), TimeOfDayTrigger.nextFire(at(27, 21, 0), every(180, 21, 6)))
        assertEquals(at(28, 6, 0), TimeOfDayTrigger.nextFire(at(28, 3, 0), every(180, 21, 6)))
        assertEquals(at(28, 21, 0), TimeOfDayTrigger.nextFire(at(28, 6, 0), every(180, 21, 6)))
        val fridays = every(60, 22, 2, 5)
        assertEquals(at(31, 1, 0), TimeOfDayTrigger.nextFire(at(31, 0, 30), fridays), "Saturday, but still the Friday night")
        assertEquals(at(6, 22, 0, month = 11), TimeOfDayTrigger.nextFire(at(31, 2, 0), fridays))
    }

    @Test fun allDayCountsFromMidnight() {
        val always = Trigger.Every(300, window = null)
        assertEquals(at(27, 20, 0), TimeOfDayTrigger.nextFire(at(27, 15, 0), always))
        assertEquals(at(28, 0, 0), TimeOfDayTrigger.nextFire(at(27, 20, 0), always), "it begins anew with each day")
    }

    @Test fun fromEightToEightIsAWholeDay() {
        val all = every(60, 8, 8)
        assertEquals(at(27, 21, 0), TimeOfDayTrigger.nextFire(at(27, 20, 0), all))
        assertEquals(at(28, 8, 0), TimeOfDayTrigger.nextFire(at(28, 7, 0), all))
        assertEquals(at(28, 9, 0), TimeOfDayTrigger.nextFire(at(28, 8, 0), all))
    }

    /** On the last Sunday of October, Israel's clocks go back from 2:00 to 1:00. */
    @Test fun theHourThatComesTwiceIsNotLeftOut() {
        val often = Trigger.Every(20, window = null)
        val first = at(25, 1, 40)
        val second = TimeOfDayTrigger.nextFire(first, often)!!
        assertEquals(Duration.ofMinutes(20), Duration.between(first, second), "1:00 again")
        assertEquals(1 to 0, second.hour to second.minute)
        val third = TimeOfDayTrigger.nextFire(second, often)!!
        assertEquals(Duration.ofMinutes(20), Duration.between(second, third))
        assertEquals(at(25, 2, 0), TimeOfDayTrigger.nextFire(third.plusMinutes(20), often))
    }
}
