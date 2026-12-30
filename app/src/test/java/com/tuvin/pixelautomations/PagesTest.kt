package com.tuvin.pixelautomations

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TimePickerState
import com.tuvin.pixelautomations.editor.Outcome
import com.tuvin.pixelautomations.editor.TypedTime
import com.tuvin.pixelautomations.editor.about
import com.tuvin.pixelautomations.editor.address
import com.tuvin.pixelautomations.editor.dayTitle
import com.tuvin.pixelautomations.editor.nextName
import com.tuvin.pixelautomations.editor.outcomeOf
import com.tuvin.pixelautomations.editor.runners
import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.model.AppRef
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.MenuOption
import com.tuvin.pixelautomations.model.Radio
import com.tuvin.pixelautomations.model.RingerMode
import com.tuvin.pixelautomations.model.RunMode
import com.tuvin.pixelautomations.model.SendMode
import com.tuvin.pixelautomations.model.SendVia
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.model.VolumeStream
import com.tuvin.pixelautomations.setup.Clock
import com.tuvin.pixelautomations.setup.I18n
import com.tuvin.pixelautomations.setup.Permissions
import com.tuvin.pixelautomations.setup.t
import org.junit.After
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** What the lists, the log and a shared file say about an automation. */
class PagesTest {
    @After fun reset() {
        I18n.useForTest(false)
        Clock.useForTest(true)
    }

    private fun shortcut(name: String = "", vararg actions: Action) = Automation(name = name, trigger = Trigger.Manual, actions = actions.toList())

    /** The log keeps each line in the language the app had then, and the marks have to be right in any of them. */
    @Test fun theLogKnowsHowARunEnded() {
        fun check(english: String, vararg values: Any?, outcome: Outcome) = I18n.inAllLanguages(english).forEach { text ->
            assertEquals(outcome, outcomeOf(text.format(*values)), text)
        }
        check("Ran 1 action", outcome = Outcome.RAN)
        check("Ran %d actions", 3, outcome = Outcome.RAN)
        check("Failed: %s", "Camera permission is off", outcome = Outcome.FAILED)
        check("Asked to run", outcome = Outcome.ASKED)
        check("Waiting for a choice in “%s”", "Which?", outcome = Outcome.ASKED)
        check("Skipped: not at %s", "Home", outcome = Outcome.SKIPPED)
        check("Stopped after 1 action", outcome = Outcome.SKIPPED)
        check("Stopped after %d actions", 2, outcome = Outcome.SKIPPED)
        check("Not run: it already started %d times within a minute", 10, outcome = Outcome.SKIPPED)
        check("Not run: what started it was forgotten, because Android closed Cuelet meanwhile", outcome = Outcome.SKIPPED)
        check("Put back: %s", "Ringer", outcome = Outcome.RAN)
        check("Not put back: %s", "Ringer", outcome = Outcome.FAILED)
        check("Not put back without Shizuku: %s", "Wi-Fi", outcome = Outcome.SKIPPED)
        check("Left as it is, because it was changed meanwhile: %s", "Ringer", outcome = Outcome.SKIPPED)
        check("Left as it is, because the sound plays on another device now: %s", "Media volume", outcome = Outcome.SKIPPED)
        I18n.useForTest(true)
        check("Failed: %s", "x", outcome = Outcome.FAILED)
        assertEquals(Outcome.SKIPPED, outcomeOf(t("Skipped: not at %s", "בית")), "without the hyphen")
    }

    @Test fun daysHaveNames() {
        val today = LocalDate.of(2027, 1, 1)
        assertEquals("Today", dayTitle(today, today))
        assertEquals("Yesterday", dayTitle(LocalDate.of(2026, 12, 31), today))
        assertEquals("30 December 2026", dayTitle(LocalDate.of(2026, 12, 30), today))
        assertEquals("Friday, 25 December", dayTitle(LocalDate.of(2026, 12, 25), LocalDate.of(2026, 12, 31)))
        I18n.useForTest(true)
        assertEquals("היום", dayTitle(today, today))
        assertEquals("יום שישי, 25 בדצמבר", dayTitle(LocalDate.of(2026, 12, 25), LocalDate.of(2026, 12, 31)))
    }

    /** 24:00 is midnight, too. */
    @Test fun midnightHasTwoNames() {
        assertEquals(listOf("00:00", "24:00"), listOf(Clock.text(0, 0), Clock.text(24, 0)))
        Clock.useForTest(false)
        assertEquals(listOf("12:00 AM", "12:00 AM"), listOf(Clock.text(0, 0), Clock.text(24, 0)))
    }

    /** Material takes a typed 5 for five in the morning, whatever was chosen before. */
    @OptIn(ExperimentalMaterial3Api::class)
    @Test fun aTypedHourKeepsAmAndPm() {
        fun typed(from: Int, hour: Int, hours24: Boolean = false) = TypedTime(TimePickerState(from, 0, hours24)).also { it.hour = hour }.hour
        assertEquals(17, typed(from = 19, hour = 5))
        assertEquals(5, typed(from = 7, hour = 5))
        assertEquals(12, typed(from = 19, hour = 12), "noon")
        assertEquals(0, typed(from = 7, hour = 12), "midnight")
        assertEquals(5, typed(from = 19, hour = 5, hours24 = true))
        assertEquals(19, typed(from = 7, hour = 19, hours24 = true))
    }

    /** The field for an address begins with “https://”, and most people paste a whole one behind that. */
    @Test fun aPastedAddressHasOneBeginning() {
        assertEquals("https://example.com/a?b=https://c.com", address(" https://https://example.com/a?b=https://c.com "))
        assertEquals("http://example.com", address("https://http://example.com"))
        assertEquals("spotify://track", address("https://spotify://track"))
        assertEquals("https://", address("https://"))
    }

    @Test fun aCardSaysWhatItsNameDoesNot() {
        val time = Trigger.TimeOfDay(7, 30)
        val one = listOf(Action.Vibrate())
        assertEquals("At 07:30, daily", Automation(name = "Morning", trigger = time, actions = one).about())
        assertEquals("At 07:30, once", Automation(name = "Morning", trigger = time, actions = one, once = true).about())
        assertEquals("Vibrate", Automation(trigger = time, actions = one).about(), "its name is the time already")
        assertEquals("2 actions", Automation(trigger = time, actions = one + one).about())
        assertEquals("1 action", shortcut("", Action.Vibrate()).about())
        assertEquals("Off · At 07:30, daily", Automation(name = "Morning", enabled = false, trigger = time).about())
    }

    @Test fun copiesGetTheNextFreeName() {
        assertEquals("Morning 2", nextName("Morning", setOf("Morning")))
        assertEquals("Morning 4", nextName("Morning 2", setOf("Morning", "Morning 2", "Morning 3")))
        assertEquals("Apollo 13 2", nextName("Apollo 13", setOf("Apollo 13")), "that is its name")
        assertEquals("Route 67", nextName("Route 66", setOf("Route 66", "Route") + (2..65).map { "Route $it" }), "but here it is a copy's number")
        assertEquals("Year 2026 2", nextName("Year 2026", setOf("Year 2026")), "that isn't a copy's number")
        assertEquals(" 7 2", nextName(" 7", emptySet()), "nothing would be left of it")
    }

    @Test fun aFileIsCalledLikeTheOnlyOneInIt() {
        assertEquals("Cuelet.json", fileNameFor(emptyList()))
        assertEquals("Cuelet.json", fileNameFor(listOf(shortcut("A"), shortcut("B"))))
        assertEquals("Good night.json", fileNameFor(listOf(shortcut("Good night"))))
        assertEquals("a b c.json", fileNameFor(listOf(shortcut("../a/b\\c:*?\"<>|%\n"))))
        assertEquals("Cuelet.json", fileNameFor(listOf(shortcut("..."))))
        assertEquals("🎄".repeat(40) + ".json", fileNameFor(listOf(shortcut("🎄".repeat(60)))), "never half an emoji")
        assertEquals("Sun.json", fileNameFor(listOf(shortcut("Sun \uD83D"))), "not even if there is one in the name")
        assertEquals("לילה טוב.json", fileNameFor(listOf(shortcut("לילה טוב"))))
        assertEquals("Speak “שלום”.json", fileNameFor(listOf(shortcut("", Action.Speak("שלום")))), "no marks that can't be seen")
    }

    @Test fun deletingTellsWhoStillNeedsIt() {
        val light = shortcut("Light", Action.Flashlight()).copy(id = 1)
        val night = shortcut("Night", Action.If(otherwise = listOf(Action.RunAutomation(1, "Light")))).copy(id = 2)
        val day = shortcut("Day", Action.ChooseFromMenu("?", listOf(MenuOption("Yes", listOf(Action.RunAutomation(2, "Night")))))).copy(id = 3)
        val all = listOf(light, night, day)
        assertEquals(listOf(night), runners(listOf(light), all))
        assertEquals(listOf(day), runners(listOf(light, night), all))
        assertEquals(emptyList(), runners(all, all))
        assertEquals(emptyList(), runners(listOf(day), all))
    }

    /** Asked for only what an automation really uses. */
    @Test fun permissionsFollowTheAutomation() = with(Permissions) {
        fun needs(trigger: Trigger, action: Action, mode: RunMode = RunMode.IMMEDIATELY, tell: Boolean = false) =
            needed(Automation(trigger = trigger, actions = listOf(action), runMode = mode, notifyWhenRun = tell), emptyList()).toSet()

        val charger = Trigger.Charger()
        assertEquals(emptySet(), needs(Trigger.Manual, Action.Vibrate(), RunMode.AFTER_CONFIRMATION, tell = true), "a tap is never asked about")
        assertEquals(emptySet(), needs(charger, Action.Vibrate()))
        assertEquals(setOf(POST_NOTIFICATIONS), needs(charger, Action.Vibrate(), RunMode.AFTER_CONFIRMATION))
        assertEquals(setOf(POST_NOTIFICATIONS), needs(charger, Action.Vibrate(), tell = true))
        assertEquals(setOf(CAMERA), needs(Trigger.Manual, Action.CapturePhoto()))
        assertEquals(setOf(CAMERA, ACCESSIBILITY), needs(charger, Action.CapturePhoto()), "without a tap, Android wants more")
        assertEquals(emptySet(), needs(charger, Action.SetRinger(RingerMode.VIBRATE)))
        assertEquals(setOf(DND_ACCESS), needs(charger, Action.SetRinger(RingerMode.SILENT)))
        assertEquals(emptySet(), needs(charger, Action.SetVolume(VolumeStream.MEDIA)))
        assertEquals(setOf(DND_ACCESS), needs(charger, Action.SetVolume(VolumeStream.RING)))
        assertEquals(setOf(SEND_SMS), needs(charger, Action.SendSms("555", "hi", includeLocation = false)))
        val place = setOf(FINE_LOCATION, BACKGROUND_LOCATION)
        assertEquals(place + POST_NOTIFICATIONS, needs(charger, Action.SendLocation(SendVia.TELEGRAM)))
        assertEquals(place + ACCESSIBILITY, needs(charger, Action.SendLocation(SendVia.WHATSAPP, SendMode.AUTO)))
        assertEquals(place + SEND_SMS, needs(charger, Action.SendLocation()))
        assertEquals(emptySet(), needs(Trigger.WiFi(), Action.Vibrate()), "any network needs no name")
        assertEquals(place, needs(Trigger.WiFi(listOf("home")), Action.Vibrate()))

        // Android lets an app in the background open something only by a tap on its notification, or with its accessibility service.
        val opens = Action.OpenApp(AppRef("com.example", "Example"))
        for (action in listOf(opens, Action.OpenUrl("https://example.com"), Action.SetAlarm(), Action.StartTimer(), Action.SetRadio(Radio.WIFI), Action.If(then = listOf(opens)))) {
            assertEquals(setOf(POST_NOTIFICATIONS), needs(charger, action), "$action")
            assertEquals(emptySet(), needs(Trigger.Manual, action), "$action after a tap in the app")
        }
        assertEquals(setOf(ACCESSIBILITY), needs(Trigger.App(listOf(AppRef("com.example", "Example"))), opens))
        val opensIt = Automation(trigger = charger, actions = listOf(opens), runMode = RunMode.IMMEDIATELY, notifyWhenRun = false)
        assertEquals(emptyList(), needed(opensIt, emptyList(), mayOpen = true), "the service is on for another one")

        // What the automations it runs need, too.
        val photo = Automation(5, trigger = Trigger.Manual, actions = listOf(Action.CapturePhoto()))
        val runsIt = Automation(6, trigger = charger, actions = listOf(Action.RunAutomation(5, "Photo")), runMode = RunMode.IMMEDIATELY, notifyWhenRun = false)
        assertEquals(setOf(CAMERA, ACCESSIBILITY), needed(runsIt, listOf(photo, runsIt)).toSet())
        assertFalse(CAMERA in needed(runsIt, listOf(runsIt)))
    }
}
