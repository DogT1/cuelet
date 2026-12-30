package com.tuvin.pixelautomations

import com.tuvin.pixelautomations.model.AlarmEvent
import com.tuvin.pixelautomations.model.Apps
import com.tuvin.pixelautomations.model.AppRef
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.AutomationJson
import com.tuvin.pixelautomations.model.CallEvent
import com.tuvin.pixelautomations.model.Detail
import com.tuvin.pixelautomations.model.SleepPhase
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.model.label
import com.tuvin.pixelautomations.triggers.AlarmWatcher
import com.tuvin.pixelautomations.triggers.CallWatcher
import com.tuvin.pixelautomations.triggers.NoticeWatcher
import com.tuvin.pixelautomations.triggers.NotifInfo
import com.tuvin.pixelautomations.triggers.NotificationMatch
import com.tuvin.pixelautomations.triggers.SleepRules
import com.tuvin.pixelautomations.triggers.SleepWatcher
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StageFourTriggersTest {

    private fun gmail(from: String, subject: String, summary: Boolean = false) =
        NotifInfo("k", Apps.GMAIL, category = "email", title = from, text = subject, groupSummary = summary)

    @Test fun emailMatchesSenderAndSubject() {
        val t = Trigger.Email(senders = listOf("Dana", "bank@"), subjectContains = "invoice")
        assertTrue(NotificationMatch.email(t, gmail("Dana Levi", "Your Invoice for October")))
        assertFalse(NotificationMatch.email(t, gmail("Dana Levi", "Lunch?")))
        assertFalse(NotificationMatch.email(t, gmail("Someone", "invoice")))
        assertFalse(NotificationMatch.email(t, gmail("Dana", "invoice", summary = true)))
        assertTrue(NotificationMatch.email(Trigger.Email(), gmail("Anyone", "Anything")))
        assertFalse(NotificationMatch.email(Trigger.Email(apps = listOf(Apps.OUTLOOK)), gmail("A", "B")))
    }

    @Test fun messageUsesNewestSenderInGroupChats() {
        val group = NotifInfo("k", Apps.WHATSAPP, title = "Family", text = "dinner at 8", sender = "Mom")
        assertTrue(NotificationMatch.message(Trigger.Message(senders = listOf("mom")), group))
        assertTrue(NotificationMatch.message(Trigger.Message(contains = "DINNER"), group))
        assertFalse(NotificationMatch.message(Trigger.Message(senders = listOf("Dad")), group))
        assertFalse(NotificationMatch.message(Trigger.Message(apps = listOf(Apps.MESSAGES)), group))
    }

    @Test fun walletAndSoundMatching() {
        val pay = NotifInfo("k", Apps.WALLET, title = "₪42.00 at Aroma Espresso Bar", text = "Visa ••1234")
        assertTrue(NotificationMatch.transaction(Trigger.Transaction("aroma"), pay))
        assertFalse(NotificationMatch.transaction(Trigger.Transaction("shufersal"), pay))
        assertTrue(NotificationMatch.transaction(Trigger.Transaction(), pay))
        val bell = NotifInfo("k", Apps.SOUND_NOTIFICATIONS, title = "Doorbell", text = "Possible doorbell sound")
        assertTrue(NotificationMatch.sound(Trigger.SoundRecognition(listOf("doorbell")), bell))
        assertFalse(NotificationMatch.sound(Trigger.SoundRecognition(listOf("smoke")), bell))
    }

    @Test fun callsMatchByNameAndNumber() {
        fun call(title: String, caller: String? = null) = NotifInfo("k", "a.phone", title = title, text = "Incoming call", caller = caller)
        val dana = Trigger.Call(callers = listOf("dana"))
        assertTrue(NotificationMatch.call(dana, CallEvent.RINGS, call("Dana Levi")))
        assertTrue(NotificationMatch.call(dana, CallEvent.RINGS, call("Incoming video call", caller = "Dana")), "some apps put the name elsewhere")
        assertFalse(NotificationMatch.call(dana, CallEvent.RINGS, call("Tom")))
        assertFalse(NotificationMatch.call(dana, CallEvent.MISSED, call("Dana Levi")))
        assertTrue(NotificationMatch.call(Trigger.Call(), CallEvent.RINGS, call("Tom")))
        // The phone writes a number its own way, with marks nobody sees around it.
        val number = Trigger.Call(callers = listOf("050-123 4567"))
        assertTrue(NotificationMatch.call(number, CallEvent.RINGS, call("\u2066+972 50 123 4567\u2069")))
        assertFalse(NotificationMatch.call(number, CallEvent.RINGS, call("050-123-4568")))
        // The phone app's own words are there, too.
        assertFalse(NotificationMatch.call(Trigger.Call(callers = listOf("Al")), CallEvent.RINGS, call("Dana")))
        assertTrue(NotificationMatch.call(Trigger.Call(callers = listOf("al")), CallEvent.RINGS, call("Al (Work)")))
        assertFalse(NotificationMatch.call(Trigger.Call(callers = listOf("שי")), CallEvent.RINGS, call("דנה").copy(text = "שיחה נכנסת")))
        assertTrue(NotificationMatch.call(Trigger.Call(callers = listOf("שי")), CallEvent.RINGS, call("\u200Fשי\u200F כהן")))
        assertFalse(NotificationMatch.call(Trigger.Call(callers = listOf(" ")), CallEvent.RINGS, call("Dana")))
    }

    /** Samsung's and Android's own phone app write “Missed call” over the caller, Google's below. */
    @Test fun whoCalledIsNotTheHeading() {
        fun who(pkg: String, title: String, text: String, missed: Boolean) = NotifInfo("k", pkg, title = title, text = text).asCall("Phone", missed)[Detail.CALLER]
        assertEquals("Dana", who("com.samsung.android.dialer", "Missed call", "Dana", missed = true))
        assertEquals("Dana", who("com.android.dialer", "Missed call", "Dana", missed = true))
        assertEquals("Dana", who("com.android.dialer", "Dana", "Incoming call", missed = false))
        assertEquals("Dana", who("com.google.android.dialer", "Dana", "Missed call", missed = true))
        val number = Trigger.Call(CallEvent.MISSED, callers = listOf("050-1234567"))
        assertTrue(NotificationMatch.call(number, CallEvent.MISSED, NotifInfo("k", "com.samsung.android.dialer", title = "Missed call", text = "+972 50-123-4567")))
    }

    @Test fun aRingingPhoneStartsItOnce() {
        val w = CallWatcher()
        assertTrue(w.isNew("k", CallEvent.RINGS, 1, now = 10_000))
        assertFalse(w.isNew("k", CallEvent.RINGS, 2, now = 11_000), "it is shown again and again while it rings")
        w.removed("k", now = 12_000)
        assertFalse(w.isNew("k", CallEvent.RINGS, 3, now = 12_300), "someone has left its page")
        assertFalse(w.isNew("k", null, 3, now = 13_000), "answered")
        assertTrue(w.isNew("k", CallEvent.RINGS, 4, now = 14_000), "the next call in the same place")
        w.removed("k", now = 15_000)
        assertTrue(w.isNew("k", CallEvent.RINGS, 5, now = 18_000))
        assertTrue(w.isNew("m", CallEvent.MISSED, 1_000, now = 20_000))
        assertFalse(w.isNew("m", CallEvent.MISSED, 1_000, now = 21_000))
        assertTrue(w.isNew("m", CallEvent.MISSED, 60_000, now = 80_000), "one place for all missed calls")
        w.removed("m", now = 81_000)
        assertTrue(w.isNew("m", CallEvent.MISSED, 60_000, now = 81_500), "another one, right after the first was swiped away")
        assertFalse(w.isNew("x", null, 0, now = 90_000))
    }

    private val parcels = Trigger.Notification(listOf(AppRef("a.b", "Parcels")))
    private fun parcel(text: String, key: String = "k", sentAt: Long = 0) = NotifInfo(key, "a.b", title = "Your parcel", text = text, sentAt = sentAt)

    @Test fun notificationMatchesAppAndWord() {
        assertTrue(NotificationMatch.notification(parcels, parcel("is on its way")))
        assertTrue(NotificationMatch.notification(parcels.copy(contains = "PARCEL"), parcel("is on its way")), "the title counts too")
        assertFalse(NotificationMatch.notification(parcels.copy(contains = "delivered"), parcel("is on its way")))
        assertFalse(NotificationMatch.notification(parcels, parcel("hi").copy(pkg = "c.d")))
        val any = Trigger.Notification(any = true, contains = "way")
        assertTrue(NotificationMatch.notification(any, parcel("is on its way").copy(pkg = "c.d")))
        assertFalse(NotificationMatch.notification(any.copy(contains = " "), parcel("is on its way")), "any app needs a word")
        listOf(parcel("a").copy(lasting = true), parcel("a").copy(groupSummary = true), parcel("a").copy(own = true)).forEach {
            assertFalse(NotificationMatch.notification(parcels, it), "$it")
        }
    }

    @Test fun aWordIsFoundAsItReads() {
        fun finds(word: String, n: NotifInfo) = NotificationMatch.notification(parcels.copy(contains = word), n)
        // So Android writes the title of a group, and an amount, on a phone in Hebrew.
        assertTrue(finds("Family: Dana", parcel("hi").copy(title = "\u200F\u202AFamily\u202C\u200F: \u200F\u202ADana\u202C\u200F")))
        assertTrue(finds("50.00 ₪", parcel("\u200F50.00\u00A0\u200F₪")))
        assertTrue(finds("\u200F50.00\u00A0₪ ", parcel("50.00 ₪")))
        assertFalse(finds("parcel is", parcel("is on its way")), "the title ends there")
    }

    @Test fun aNotificationShownAgainIsNoNewOne() {
        val w = NoticeWatcher()
        val waiting = listOf(Automation(1, trigger = parcels), Automation(2, trigger = parcels.copy(contains = "delivered")))
        fun at(second: Int, n: NotifInfo) = w.posted(n.copy(postedAt = second + 1L), waiting, second * 1_000L).start
        w.there(parcel("packed"))
        assertEquals(emptySet(), at(0, parcel("packed")), "it was there before")
        assertEquals(setOf(1L), at(1, parcel("on its way")))
        assertEquals(emptySet(), at(2, parcel("on its way")))
        assertEquals(setOf(2L), at(20, parcel("delivered")), "the first one started less than a minute ago, the second one didn't")
        assertEquals(setOf(1L, 2L), at(90, parcel("delivered to a neighbour")))
        assertEquals(emptySet(), at(200, parcel("delivered to a neighbour")))
        w.removed("k")
        assertEquals(setOf(1L, 2L), at(201, parcel("delivered to a neighbour")), "swiped away, and then a new one")
        assertEquals(setOf(1L, 2L), at(300, parcel("delivered to a neighbour", sentAt = 5)), "a message that says the same again")
        w.there(parcel("lost"))
        assertEquals(emptySet(), at(400, parcel("lost")), "it came while nothing waited for it")
        assertEquals(setOf(1L), at(500, parcel("found")))
        assertEquals(setOf(1L), at(600, parcel("lost")), "a state may come back")
    }

    @Test fun androidHandsOutTheSameOneAgain() {
        val w = NoticeWatcher()
        fun starts(minute: Int, text: String, postedAt: Long) =
            w.posted(parcel(text).copy(postedAt = postedAt), listOf(Automation(1, trigger = parcels)), minute * 60_000L).start.isNotEmpty()
        assertTrue(starts(0, "at the door", postedAt = 1))
        assertFalse(starts(2, "hidden", postedAt = 1), "its app was locked")
        assertFalse(starts(4, "at the door", postedAt = 1), "and opened")
        assertTrue(starts(6, "hidden", postedAt = 2), "a new one")
    }

    /** Its service lets go of what may already say that it is done. The app may also show that afterwards. */
    @Test fun whatIsDoneCountsWhenItNoLongerGoesOn() {
        val w = NoticeWatcher()
        fun starts(minute: Int, text: String, lasting: Boolean, postedAt: Long) = w.posted(
            parcel(text).copy(lasting = lasting, postedAt = postedAt), listOf(Automation(1, trigger = parcels)), minute * 60_000L,
        ).start.isNotEmpty()
        assertFalse(starts(0, "under way", lasting = true, postedAt = 1))
        assertFalse(starts(2, "under way", lasting = false, postedAt = 2), "a full bar, but it still says the same")
        assertTrue(starts(4, "done", lasting = false, postedAt = 3))
        assertFalse(starts(6, "done again", lasting = true, postedAt = 4))
        assertTrue(starts(8, "done again", lasting = false, postedAt = 4), "Android hands it out again")
        assertFalse(starts(10, "done again", lasting = false, postedAt = 4))
        fun loads(minute: Int, text: String, lasting: Boolean) = w.posted(
            parcel(text).copy(lines = "Book\nShoes", lasting = lasting, postedAt = minute * 60_000L),
            listOf(Automation(1, trigger = parcels.copy(contains = "book"))), minute * 60_000L,
        ).start.isNotEmpty()
        assertFalse(loads(20, "Loading 2 files", lasting = true))
        assertTrue(loads(22, "2 files loaded", lasting = false), "the lines are the same, but never counted")
    }

    /** A bank or a delivery service may keep one notification, with a line for each thing. */
    @Test fun onlyTheNewLinesOfAListCount() {
        val w = NoticeWatcher()
        val waiting = listOf(Automation(1, trigger = parcels), Automation(2, trigger = parcels.copy(contains = "delivered")))
        fun at(minute: Int, vararg lines: String) =
            w.posted(parcel("news").copy(lines = lines.joinToString("\n"), postedAt = minute + 1L), waiting, minute * 60_000L).start
        assertEquals(setOf(1L, 2L), at(0, "Shoes: delivered"))
        assertEquals(setOf(1L), at(2, "Shoes: delivered", "Book: on its way"), "only the shoes were delivered")
        assertEquals(emptySet(), at(4, "Book: on its way"), "one less")
        assertEquals(setOf(1L, 2L), at(6, "Book: on its way", "Book: delivered"))
        assertEquals(setOf(1L, 2L), at(8, "Book: on its way", "Book: delivered", "Book: delivered"), "one more that says the same")
        assertEquals(emptySet(), at(10), "all read")
    }

    /** Many apps show the first one as plain text, and a list only from the second one on. */
    @Test fun aListMayBeginAndEndAsPlainText() {
        val w = NoticeWatcher()
        val waiting = listOf(Automation(1, trigger = parcels), Automation(2, trigger = parcels.copy(contains = "shoes")))
        fun at(minute: Int, text: String, vararg lines: String, lasting: Boolean = false) = w.posted(
            parcel(text).copy(lines = lines.joinToString("\n"), postedAt = minute + 1L, lasting = lasting), waiting, minute * 60_000L,
        ).start
        assertEquals(setOf(1L, 2L), at(0, "Shoes: delivered"))
        assertEquals(setOf(1L), at(2, "2 parcels", "Shoes: delivered", "Book: delivered"), "the shoes are known")
        assertEquals(emptySet(), at(4, "1 parcel", "Shoes: delivered"), "one less")
        assertEquals(setOf(1L), at(6, "2 parcels", "Shoes: delivered", "Lamp: delivered"))
        assertEquals(emptySet(), at(8, "Shoes: delivered"), "only the first one is left")
        assertEquals(setOf(1L), at(10, "Lamp: delivered"))
        assertEquals(emptySet(), at(12, "Loading", "Shoes", "Book", lasting = true))
        assertEquals(setOf(1L, 2L), at(14, "Done", "Shoes"), "one less, but none of them counted before")
        assertEquals(emptySet(), at(16, "Files", "Book", lasting = true))
        assertEquals(setOf(1L, 2L), at(18, "Files", "Book", "Shoes"), "the same text, but one more")
    }

    @Test fun aMessageThatIsCorrectedOrDeletedIsNoNewOne() {
        val w = NoticeWatcher()
        var posted = 0L
        fun starts(minute: Int, text: String, sentAt: Long, above: String? = null, a: Automation = Automation(1, trigger = parcels)) = w.posted(
            parcel(text, sentAt = sentAt).copy(postedAt = ++posted, older = setOfNotNull(above?.let { NotifInfo.hashOf("k", it, sentAt, null) })),
            listOf(a), minute * 60_000L,
        ).start.isNotEmpty()
        assertTrue(starts(1, "See you at 7", sentAt = 60_000))
        assertFalse(starts(10, "See you at 8", sentAt = 60_000))
        assertFalse(starts(20, "This message was deleted", sentAt = 60_000))
        assertTrue(starts(30, "Bring wine", sentAt = 1_800_000))
        assertTrue(starts(40, "And bread", sentAt = 1_800_000, above = "Bring wine"), "two in the same second")
        w.there(parcel("I will", sentAt = 2_460_000).copy(postedAt = ++posted, own = true))
        assertFalse(starts(50, "And cake", sentAt = 1_800_000), "one's own answer came in between")
        w.removed("k")
        assertFalse(starts(60, "And cheese", sentAt = 1_800_000), "swiped away in between")
        // So WhatsApp shows what it can't read yet.
        val urgent = Automation(2, trigger = parcels.copy(contains = "urgent"))
        assertFalse(starts(70, "Waiting for this message", sentAt = 4_200_000, a = urgent))
        assertTrue(starts(71, "Urgent: call me", sentAt = 4_200_000, a = urgent), "only now the word is there")
        assertFalse(starts(80, "Urgent: call me!", sentAt = 4_200_000, a = urgent))
        assertTrue(starts(90, "Urgent: where are you?", sentAt = 5_400_000, a = urgent))
        assertFalse(starts(90, "Urgent: hello?", sentAt = 5_430_000, a = urgent), "twice in a minute")
        assertFalse(starts(95, "Urgent: hello, hello?", sentAt = 5_430_000, a = urgent), "corrected")
    }

    /**
     * Of a message with a code Android leaves only the time, and it may change its mind. Telegram first shows the time of the push, and
     * WhatsApp may leave out the milliseconds.
     */
    @Test fun aMessageThatAndroidHidesOrShowsLaterIsNoNewOne() {
        val w = NoticeWatcher()
        var minute = 0L
        fun starts(n: NotifInfo) = w.posted(n.copy(postedAt = ++minute), listOf(Automation(1, trigger = parcels)), minute * 60_000).start.isNotEmpty()
        fun shown(id: Int, sentAt: Long) = parcel("Code $id", sentAt = sentAt).copy(sender = "Dana", id = "tg$id")
        fun hidden(sentAt: Long) = parcel("Hidden", sentAt = sentAt).copy(vague = true)
        assertTrue(starts(hidden(3_000)))
        assertFalse(starts(shown(1, 1_000)))
        assertFalse(starts(hidden(1_000)))
        assertTrue(starts(shown(2, 9_000)))
        assertFalse(starts(hidden(7_000)))
        assertTrue(starts(hidden(12_000)))
        assertFalse(starts(parcel("Code 3", sentAt = 12_345)))
        assertTrue(starts(parcel("Thanks", sentAt = 13_000)))
        assertTrue(starts(parcel("Bye", sentAt = 12_900)), "nothing is hidden any more, so it is another one")
    }

    @Test fun eachAutomationWaitsSinceItWasSwitchedOn() {
        val w = NoticeWatcher().apply { begins(emptyList(), 0) }
        val hour = 3_600_000L
        val first = Automation(1, trigger = parcels)
        val second = Automation(2, trigger = parcels.copy(contains = "parcel"))
        /** Written half an hour before the last change, when there was no reception. */
        fun late(hours: Long, vararg waiting: Automation): Set<Long> {
            w.begins(waiting.toList(), hours * hour)
            return w.posted(parcel("$hours", sentAt = hours * hour - hour / 2).copy(postedAt = hours * hour + 60_000), waiting.toList(), hours * hour + 60_000).start
        }
        assertEquals(emptySet(), late(1, first))
        assertEquals(setOf(1L), late(2, first, second), "the second one is new")
        assertEquals(setOf(1L, 2L), late(3, first.copy(name = "Another name"), second))
        assertEquals(setOf(2L), late(4, first.copy(trigger = parcels.copy(contains = "your")), second), "it waits for something else now")
        assertEquals(setOf(1L), late(5, first.copy(trigger = parcels.copy(contains = "your"))))
        assertEquals(setOf(1L), late(6, first.copy(trigger = parcels.copy(contains = "your")), second), "switched off and on")
    }

    /** Apps show again what is unread. Only the time of the newest one is left then. */
    @Test fun afterARestartOnlyLaterMessagesAreNew() {
        val waiting = listOf(Automation(1, trigger = parcels))
        val w = NoticeWatcher(knownBefore = 5_000_000).apply { begins(waiting, 4_100_000, 5_100_000) }
        fun starts(sentAt: Long) = w.posted(parcel("hi", key = "$sentAt", sentAt = sentAt), waiting, now = 4_100_000, clock = 5_100_000).start.isNotEmpty()
        assertFalse(starts(4_999_999))
        assertFalse(starts(5_000_000))
        assertEquals(5_000_000, w.known, "nothing new so far")
        assertTrue(starts(5_060_000), "sent while the phone was off")
        assertTrue(starts(5_000_001), "another app was slower")
        assertEquals(5_060_000, w.known)
        assertTrue(starts(9_000_000), "somebody else's clock is wrong")
        assertEquals(5_100_000 + NoticeWatcher.CLOCKS_DIFFER, w.known, "it hides no others")
        w.begins(waiting + Automation(2, trigger = parcels.copy(contains = "hi")), 4_500_000, 5_500_000)
        assertEquals(5_500_000 - NoticeWatcher.CLOCKS_DIFFER, w.known, "the new one doesn't wait for what came before it")
    }

    @Test fun anAutomationStartsAtMostTenTimesAMinute() {
        val w = NoticeWatcher()
        val waiting = listOf(Automation(1, trigger = parcels))
        val found = (0..14).map { w.posted(parcel("$it", key = "k$it"), waiting, it * 1_000L) }
        assertEquals(10, found.count { it.start.isNotEmpty() })
        assertEquals(listOf(1L), found.flatMap { it.tooMany }.map { it.id }, "told once")
        assertEquals(setOf(1L), w.posted(parcel("later", key = "later"), waiting, 75_000).start)
    }

    // Channels and categories as seen on the Pixel 10 Pro XL Clock app (2026-10-27).
    private val firing = NotifInfo("alarm1", Apps.CLOCK, channel = "Firing", category = "alarm")
    private val snoozeNotice = NotifInfo("snooze1", Apps.CLOCK, channel = "Snoozed Alarms v2")

    @Test fun alarmGoesOffOnceThenStops() {
        val w = AlarmWatcher(snoozeWindowMs = 4_000)
        assertEquals(AlarmEvent.GOES_OFF, w.posted(firing, 0))
        assertNull(w.posted(firing, 500)) // same alarm updated
        assertTrue(w.removed(firing, 10_000))
        assertNull(w.settle(12_000)) // still inside the snooze window
        assertEquals(AlarmEvent.STOPPED, w.settle(14_100))
        assertNull(w.settle(20_000))
    }

    @Test fun alarmSnoozeIsRecognisedAndNotReportedAsStopped() {
        val w = AlarmWatcher(snoozeWindowMs = 4_000)
        w.posted(firing, 0)
        w.removed(firing, 10_000)
        assertEquals(AlarmEvent.SNOOZED, w.posted(snoozeNotice, 10_300))
        assertNull(w.settle(15_000))
    }

    @Test fun dismissingASnoozedAlarmIsAStop() {
        val w = AlarmWatcher(snoozeWindowMs = 4_000)
        w.posted(firing, 0)
        w.removed(firing, 4_000)
        assertEquals(AlarmEvent.SNOOZED, w.posted(snoozeNotice, 4_250))
        assertTrue(w.removed(snoozeNotice, 13_000)) // user dismisses it from the shade
        assertEquals(AlarmEvent.STOPPED, w.settle(17_100))
    }

    @Test fun snoozedAlarmRingingAgainIsNotAStop() {
        val w = AlarmWatcher(snoozeWindowMs = 4_000)
        w.posted(firing, 0)
        w.removed(firing, 1_000)
        w.posted(snoozeNotice, 1_250)
        w.removed(snoozeNotice, 600_000) // snooze over: Clock swaps the notice for a ringing one
        assertEquals(AlarmEvent.GOES_OFF, w.posted(firing, 600_100))
        assertNull(w.settle(605_000))
    }

    @Test fun otherClockNotificationsAreIgnored() {
        val w = AlarmWatcher()
        assertNull(w.posted(NotifInfo("u", Apps.CLOCK, channel = "Upcoming Alarms v2"), 0))
        assertNull(w.posted(NotifInfo("s", Apps.CLOCK, channel = "Firing", category = "alarm", groupSummary = true), 0))
        assertFalse(w.removed(NotifInfo("u", Apps.CLOCK, channel = "Upcoming Alarms v2"), 0))
    }

    @Test fun bedtimeBeginsAndEnds() {
        val w = SleepWatcher()
        val bedtime = NotifInfo("b", Apps.WELLBEING, channel = "bedtime_mode", ongoing = true)
        assertEquals(SleepPhase.BEDTIME, w.posted(bedtime))
        assertNull(w.posted(bedtime))
        assertEquals(SleepPhase.WAKING_UP, w.removed(bedtime))
        assertNull(w.removed(bedtime))
        assertNull(w.posted(NotifInfo("o", Apps.WELLBEING, channel = "app_timer")))
    }

    @Test fun sleepFromModeChangesInsideBedtimeHours() {
        val bedtime = Trigger.Sleep(SleepPhase.BEDTIME) // default 21:00–09:00
        val waking = Trigger.Sleep(SleepPhase.WAKING_UP)
        assertTrue(SleepRules.matchesModeChange(bedtime, modeOn = true, minuteOfDay = 22 * 60 + 44))
        assertFalse(SleepRules.matchesModeChange(bedtime, modeOn = true, minuteOfDay = 14 * 60)) // afternoon DND
        assertFalse(SleepRules.matchesModeChange(bedtime, modeOn = false, minuteOfDay = 23 * 60))
        assertTrue(SleepRules.matchesModeChange(waking, modeOn = false, minuteOfDay = 7 * 60))
    }

    @Test fun jsonAndLabels() {
        val triggers = listOf(
            Trigger.Email(listOf("Dana"), "invoice"), Trigger.Message(contains = "hi"), Trigger.Alarm(AlarmEvent.SNOOZED),
            Trigger.Sleep(SleepPhase.WAKING_UP), Trigger.Focus(false), Trigger.Transaction("Aroma"),
            Trigger.SoundRecognition(listOf("doorbell")), Trigger.Notification(listOf(AppRef("a.b", "Parcels")), contains = "delivered"),
            Trigger.Every(90, window = null), Trigger.Every(120, days = setOf(6, 7)), Trigger.Call(CallEvent.MISSED, listOf("Dana")), Trigger.Call(CallEvent.ENDS),
        )
        triggers.forEach { t ->
            val a = Automation(id = 1, trigger = t)
            assertEquals(a, AutomationJson.decode(AutomationJson.encode(a)))
        }
        assertEquals("When I get an email from Dana subject has “invoice”", triggers[0].label())
        assertEquals("When an alarm is snoozed", triggers[2].label())
        assertEquals("When Do Not Disturb turns off", triggers[4].label())
        assertEquals(listOf("Every 90 min, daily", "Every 2 hours, 08:00–20:00, weekends", "When I miss a call from Dana", "When a call ends"), triggers.takeLast(4).map { it.label() })
    }
}
