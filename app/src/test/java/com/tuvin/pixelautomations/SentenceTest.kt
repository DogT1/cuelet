package com.tuvin.pixelautomations

import com.tuvin.pixelautomations.editor.clusters
import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.model.AlarmEvent
import com.tuvin.pixelautomations.model.AppRef
import com.tuvin.pixelautomations.model.BtDevice
import com.tuvin.pixelautomations.model.Condition
import com.tuvin.pixelautomations.model.Internet
import com.tuvin.pixelautomations.model.LevelCondition
import com.tuvin.pixelautomations.model.MediaCommand
import com.tuvin.pixelautomations.model.MenuOption
import com.tuvin.pixelautomations.model.Place
import com.tuvin.pixelautomations.model.Radio
import com.tuvin.pixelautomations.model.RingerMode
import com.tuvin.pixelautomations.model.SendVia
import com.tuvin.pixelautomations.model.Sentence
import com.tuvin.pixelautomations.model.SleepPhase
import com.tuvin.pixelautomations.model.Slot
import com.tuvin.pixelautomations.model.Slot.*
import com.tuvin.pixelautomations.model.SolarEvent
import com.tuvin.pixelautomations.model.TimeWindow
import com.tuvin.pixelautomations.model.Toggle
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.model.VolumeStream
import com.tuvin.pixelautomations.model.label
import com.tuvin.pixelautomations.model.sentence
import com.tuvin.pixelautomations.model.text
import com.tuvin.pixelautomations.setup.Clock
import com.tuvin.pixelautomations.setup.I18n
import com.tuvin.pixelautomations.setup.apart
import com.tuvin.pixelautomations.setup.bare
import com.tuvin.pixelautomations.setup.t
import java.util.Locale
import org.junit.After
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The sentences on the cards. What can be tapped in them is cut out of the whole text, which has to stay as it is. */
class SentenceTest {
    @After fun reset() {
        I18n.useForTest(false)
        Clock.useForTest(true)
    }

    /** The background of a value stands for the quotes around it. A quote on one side only belongs to the words there. */
    @Test fun onlyTheQuotesAroundAValueAreLeftOut() {
        fun Sentence.shown() = clusters(this).joinToString(" ") { words -> words.joinToString("") { it.text } }
        assertEquals("Copy Hello", Action.CopyToClipboard("Hello").sentence().shown().bare())
        I18n.useForTest(true)
        val on = Action.SetDnd(true).label().bare()
        assertTrue('“' in on && '”' in on, on)
        assertEquals(on, Action.SetDnd(true).sentence().shown().bare())
    }

    /** A sentence, the values it must offer, and the same text made in one piece. */
    private class Case(val sentence: Sentence, val values: Set<Slot>, val plain: String)

    private fun Trigger.has(vararg values: Slot, plain: () -> String) = Case(sentence(), values.toSet(), plain())
    private fun Action.has(vararg values: Slot, plain: () -> String) = Case(sentence(), values.toSet(), plain())
    private fun Condition.has(vararg values: Slot, plain: () -> String) = Case(sentence(), values.toSet(), plain())

    private val home = Place("Home", 32.1, 34.8)
    private val work = Place("Work", 32.2, 34.9)
    private val buds = BtDevice("AA", "Buds")
    private val netflix = AppRef("com.netflix.mediaclient", "Netflix")
    private val night = TimeWindow(22 * 60, 6 * 60)

    private fun triggers() = listOf(
        Trigger.Manual.has { t("When I tap it") },
        Trigger.TimeOfDay(7, 5, setOf(1, 2, 3, 4, 5)).has(TIME, DAYS) { t("At %02d:%02d, %s", 7, 5, t("weekdays")) },
        Trigger.TimeOfDay(0, 0, solar = SolarEvent.SUNRISE).has(EVENT, DAYS) { t("At sunrise") + ", " + t("daily") },
        Trigger.TimeOfDay(0, 0, solar = SolarEvent.SUNSET, offsetMinutes = -30).has(EVENT, BEFORE, DAYS) {
            t("%s sunset", t("%d min before", 30)) + ", " + t("daily")
        },
        Trigger.Arrive(home).has(PLACE) { t("When I arrive at %s", "Home") },
        Trigger.Leave(home, night).has(PLACE, HOURS) { t("When I leave %s", "Home") + ", " + t("%s–%s", "22:00", "06:00") },
        Trigger.BeforeCommute(home, work, 8, 30).has(TIME, DESTINATION) { t("At my %02d:%02d commute to %s", 8, 30, "Work") },
        Trigger.BeforeCommute(home, work, 8, 30, 15).has(BEFORE, TIME, DESTINATION) { t("%d min before my %02d:%02d commute to %s", 15, 8, 30, "Work") },
        Trigger.Charger(true).has(EVENT) { t("When charger is connected") },
        Trigger.Charger(false).has(EVENT) { t("When charger is disconnected") },
        Trigger.BatteryLevel(LevelCondition.EQUALS, 55).has(EVENT, LEVEL) { t("When battery equals %d%%", 55) },
        Trigger.BatteryLevel(LevelCondition.RISES_ABOVE, 80).has(EVENT, LEVEL) { t("When battery rises above %d%%", 80) },
        Trigger.BatteryLevel(LevelCondition.FALLS_BELOW, 20).has(EVENT, LEVEL) { t("When battery falls below %d%%", 20) },
        Trigger.LowPowerMode(true).has(EVENT) { t("When Battery Saver is turned on") },
        Trigger.LowPowerMode(false).has(EVENT) { t("When Battery Saver is turned off") },
        Trigger.AirplaneMode(true).has(EVENT) { t("When Airplane Mode is turned on") },
        Trigger.AirplaneMode(false).has(EVENT) { t("When Airplane Mode is turned off") },
        Trigger.Bluetooth(listOf(buds, BtDevice("BB", "Car"))).has(EVENT, DEVICE) { t("When %s connects", "Buds, Car") },
        Trigger.Bluetooth(connected = false).has(EVENT, DEVICE) { t("When %s disconnects", t("any Bluetooth device")) },
        Trigger.WiFi(listOf("home")).has(EVENT, NETWORK) { t("When phone joins %s", "home") },
        Trigger.WiFi(joins = false).has(EVENT, NETWORK) { t("When phone leaves %s", t("any Wi-Fi")) },
        Trigger.AndroidAuto(true).has(EVENT) { t("When Android Auto connects") },
        Trigger.AndroidAuto(false).has(EVENT) { t("When Android Auto disconnects") },
        Trigger.Email().has { t("When I get an email") },
        Trigger.Email(listOf("Dana"), "invoice").has(SENDER, WORDS) { t("When I get an email") + t(" from %s", "Dana") + t(" subject has “%s”", "invoice") },
        Trigger.Message(listOf("Dana", "Mum"), "100%").has(SENDER, WORDS) { t("When I get a message") + t(" from %s", "Dana, Mum") + t(" containing “%s”", "100%") },
        Trigger.Notification(listOf(netflix), contains = "new").has(APPS, WORDS) { t("When I get a notification") + t(" from %s", "Netflix") + t(" containing “%s”", "new") },
        Trigger.Notification(listOf(netflix), any = true, contains = "new").has(APPS, WORDS) { t("When I get a notification") + t(" from %s", t("any app")) + t(" containing “%s”", "new") },
        Trigger.Alarm(AlarmEvent.GOES_OFF).has(EVENT) { t("When an alarm goes off") },
        Trigger.Alarm(AlarmEvent.SNOOZED).has(EVENT) { t("When an alarm is snoozed") },
        Trigger.Alarm(AlarmEvent.STOPPED).has(EVENT) { t("When an alarm is stopped") },
        Trigger.Sleep(SleepPhase.BEDTIME, night).has(EVENT, HOURS) { t("When Bedtime begins") + ", " + t("%s–%s", "22:00", "06:00") },
        Trigger.Sleep(SleepPhase.WAKING_UP, night).has(EVENT, HOURS) { t("When waking up") + ", " + t("%s–%s", "22:00", "06:00") },
        Trigger.Focus(true).has(EVENT) { t("When Do Not Disturb turns on") },
        Trigger.Focus(false).has(EVENT) { t("When Do Not Disturb turns off") },
        Trigger.Transaction("Cafe").has(WORDS) { t("When I pay with Wallet") + t(" at “%s”", "Cafe") },
        Trigger.SoundRecognition(listOf("Doorbell", "Dog")).has(WORDS) { t("When a sound is recognised") + ": Doorbell, Dog" },
        Trigger.App(listOf(netflix)).has(APPS, EVENT) { t("When %s is opened", "Netflix") },
        Trigger.App(listOf(netflix), opened = false, closed = true).has(APPS, EVENT) { t("When %s is closed", "Netflix") },
        Trigger.App(listOf(netflix), closed = true).has(APPS, EVENT) { t("When %s is opened or closed", "Netflix") },
        Trigger.Nfc("04", "Bedside").has(TAG) { t("When I tap %s", "Bedside") },
        Trigger.Workout(listOf("RUNNING", "YOGA")).has(EVENT, WORKOUT) { t("When %s starts on the watch", t("Running") + ", " + t("Yoga")) },
        Trigger.Workout(starts = false).has(EVENT, WORKOUT) { t("When %s ends on the watch", t("a workout")) },
    )

    private fun actions() = listOf(
        Action.ShowNotification("50% off: $1").has(TEXT) { t("Show notification “%s”", "50% off: $1") },
        Action.OpenApp(netflix).has(APPS) { t("Open %s", "Netflix") },
        Action.OpenUrl("https://example.com/%20").has(URL) { t("Open %s", "https://example.com/%20") },
        Action.Webhook("https://example.com/hook", "PUT").has(METHOD, URL) { "PUT example.com/hook" },
        Action.HomeAssistant("light.turn_on", "light.hall").has(SERVICE, ENTITY) { t("Home Assistant: %s", "light.turn_on") + t(" on %s", "light.hall") },
        Action.SetRinger(RingerMode.SILENT).has(MODE) { t("Set ringer to %s", t("silent")) },
        Action.SetDnd(true).has(MODE) { t("Turn Do Not Disturb on") },
        Action.SetDnd(false).has(MODE) { t("Turn Do Not Disturb off") },
        Action.Flashlight(Toggle.TOGGLE).has(MODE) { t("Flashlight %s", t("toggle")) },
        Action.Brightness(40).has(LEVEL) { t("Set brightness to %d%%", 40) },
        Action.Speak("Hi\nthere").has(TEXT) { t("Speak “%s”", "Hi there") },
        Action.CopyToClipboard("Hi").has(TEXT) { t("Copy “%s”", "Hi") },
        Action.Wait(90).has(LENGTH) { t("Wait %s", t("%d min %d s", 1, 30)) },
        Action.Vibrate().has { t("Vibrate") },
        Action.RunAutomation(3, "Morning").has(AUTOMATION) { t("Run “%s”", "Morning") },
        Action.SetRadio(Radio.MOBILE_DATA, Toggle.OFF).has(RADIO, MODE) { t("Mobile data") + (if (I18n.hebrew) ": " else " ") + t("off") },
        Action.ForceStop(netflix).has(APPS) { t("Force-stop %s", "Netflix") },
        Action.ChooseFromMenu("Which?", listOf(MenuOption("A"), MenuOption("B"))).has(CHOICES) { t("Choose: %s", "A / B") },
        Action.SendLocation(SendVia.WHATSAPP, to = "5551234", toName = "Dana").has(CONTACT, MODE) { t("Send location to %s via %s", "Dana", "WhatsApp") },
        Action.SendLocation(SendVia.TELEGRAM).has(MODE) { t("Send location via %s", "Telegram") },
        Action.CapturePhoto(front = true, back = true).has(CAMERA) { t("Capture front & back photo") },
        Action.CapturePhoto(front = false, back = true).has(CAMERA) { t("Capture back photo") },
        Action.CapturePhoto(front = true, back = false).has(CAMERA) { t("Capture front photo") },
        Action.RecordAudio(60).has(LENGTH) { t("Record %s of audio", t("%d min", 1)) },
        Action.SendSms("5551234").has(PHONE) { t("Text %s", "5551234") },
        Action.LockScreen.has { t("Lock the screen") },
        Action.TakeScreenshot.has { t("Take a screenshot") },
        Action.SetAlarm(6, 45).has(TIME) { t("Set alarm for %02d:%02d", 6, 45) },
        Action.StartTimer(300).has(LENGTH) { t("Start a %s timer", t("%d min", 5)) },
        Action.If(Condition.Volume(above = false, percent = 20)).has(CONDITION, EVENT, LEVEL) { t("If %s", t("volume is below %d%%", 20)) },
    ) + VolumeStream.entries.map { stream ->
        Action.SetVolume(stream, 30).has(STREAM, LEVEL) { t("Set %s volume to %d%%", t(stream.name.lowercase()), 30) }
    } + MediaCommand.entries.map { command ->
        Action.Media(command).has(COMMAND) { t("Media: %s", t(command.name.lowercase().replace('_', '/'))) }
    }

    private fun conditions() = listOf(
        Condition.BatteryAbove(50).has(CONDITION, LEVEL) { t("battery is above %d%%", 50) },
        Condition.BatteryBelow(20).has(CONDITION, LEVEL) { t("battery is below %d%%", 20) },
        Condition.Charging(true).has(CONDITION, EVENT) { t("phone is charging") },
        Condition.Charging(false).has(CONDITION, EVENT) { t("phone isn't charging") },
        Condition.WifiIs("home").has(CONDITION, NETWORK) { t("connected to Wi-Fi “%s”", "home") },
        Condition.TimeBetween(night).has(CONDITION, HOURS) { t("time is %s", t("%s–%s", "22:00", "06:00")) },
        Condition.DndOn(true).has(CONDITION, EVENT) { t("Do Not Disturb is on") },
        Condition.DndOn(false).has(CONDITION, EVENT) { t("Do Not Disturb is off") },
        Condition.Weekday(setOf(6, 7)).has(CONDITION, DAYS) { t("today is %s", t("a weekend day")) },
        Condition.BatterySaver(true).has(CONDITION, EVENT) { t("battery saver is on") },
        Condition.BatterySaver(false).has(CONDITION, EVENT) { t("battery saver is off") },
        Condition.Airplane(true).has(CONDITION, EVENT) { t("airplane mode is on") },
        Condition.Airplane(false).has(CONDITION, EVENT) { t("airplane mode is off") },
        Condition.DarkMode(true).has(CONDITION, EVENT) { t("dark mode is on") },
        Condition.DarkMode(false).has(CONDITION, EVENT) { t("dark mode is off") },
        Condition.InternetVia(Internet.WIFI).has(EVENT) { t("internet is over Wi-Fi") },
        Condition.InternetVia(Internet.MOBILE).has(EVENT) { t("internet is over mobile data") },
        Condition.InternetVia(Internet.NONE).has(EVENT) { t("there's no internet") },
        Condition.BluetoothConnected(null).has(DEVICE) { t("a Bluetooth device is connected") },
        Condition.BluetoothConnected(null, connected = false).has(DEVICE) { t("no Bluetooth device is connected") },
        Condition.BluetoothConnected(buds).has(CONDITION, EVENT, DEVICE) { t("%s is connected over Bluetooth", "Buds") },
        Condition.BluetoothConnected(buds, connected = false).has(CONDITION, EVENT, DEVICE) { t("%s isn't connected over Bluetooth", "Buds") },
        Condition.Headphones(true).has(CONDITION, EVENT) { t("headphones are connected") },
        Condition.Headphones(false).has(CONDITION, EVENT) { t("headphones aren't connected") },
        Condition.Ringer(RingerMode.NORMAL).has(CONDITION, EVENT) { t("ringer is normal") },
        Condition.Ringer(RingerMode.VIBRATE).has(CONDITION, EVENT) { t("ringer is on vibrate") },
        Condition.Ringer(RingerMode.SILENT).has(CONDITION, EVENT) { t("ringer is silent") },
        Condition.Volume(true, 70).has(CONDITION, EVENT, LEVEL) { t("volume is above %d%%", 70) },
        Condition.MusicPlaying(true).has(CONDITION, EVENT) { t("music is playing") },
        Condition.MusicPlaying(false).has(CONDITION, EVENT) { t("music isn't playing") },
        Condition.OnCall(true).has(CONDITION, EVENT) { t("I'm on a call") },
        Condition.OnCall(false).has(CONDITION, EVENT) { t("I'm not on a call") },
        Condition.AtPlace(home, true).has(CONDITION, EVENT, PLACE) { t("I'm at %s", "Home") },
        Condition.AtPlace(home, false).has(CONDITION, EVENT, PLACE) { t("I'm not at %s", "Home") },
        Condition.Locked(true).has(CONDITION, EVENT) { t("the phone is locked") },
        Condition.Locked(false).has(CONDITION, EVENT) { t("the phone is unlocked") },
        Condition.AppInFront(netflix, true).has(CONDITION, EVENT, APPS) { t("%s is in front", "Netflix") },
        Condition.AppInFront(netflix, false).has(CONDITION, EVENT, APPS) { t("%s isn't in front", "Netflix") },
        Condition.Chance(30).has(CONDITION, LEVEL) { t("%d%% of the time", 30) },
    )

    /** With what can be tapped in brackets. */
    private fun Sentence.shown() = joinToString("") { if (it.slot == null) it.text else "[${it.text}]" }

    private fun check(cases: List<Case>) = cases.forEach { case ->
        val shown = case.sentence.shown()
        assertEquals(case.plain.bare(), case.sentence.text().bare(), shown)
        val tappable = case.sentence.filter { it.slot != null }
        assertEquals(tappable.size, tappable.map { it.slot }.toSet().size, "the same value twice: $shown")
        assertTrue(tappable.none { it.text.isEmpty() || it.text != it.text.trim() || it.text.endsWith("-") }, "cut in the wrong place: $shown")
        assertTrue(tappable.none { it.blank }, "nothing is missing here: $shown")
        assertEquals(case.values, tappable.map { it.slot }.toSet(), shown)
    }

    @Test fun englishSentencesOfferTheirValues() {
        check(triggers())
        check(actions())
        check(conditions())
    }

    @Test fun hebrewSentencesOfferTheirValues() {
        I18n.useForTest(true)
        check(triggers())
        check(actions())
        check(conditions())
    }

    @Test fun whatCanBeTappedIsAWholeValue() {
        assertEquals("At [07:30], [daily]", Trigger.TimeOfDay(7, 30).sentence().shown())
        assertEquals("At [07:30], [once]", Trigger.TimeOfDay(7, 30).sentence(once = true).shown())
        assertEquals("When battery [falls below] [20%]", Trigger.BatteryLevel().sentence().shown())
        assertEquals("[battery is above] [50%]", Condition.BatteryAbove().sentence().shown())
        assertEquals("[connected to Wi-Fi] “[home]”", Condition.WifiIs("home").sentence().shown())
        assertEquals("[I'm] [not on] a call", Condition.OnCall(false).sentence().shown())
        assertEquals("If [phone] [is] charging", Action.If().sentence().shown())
        Clock.useForTest(false)
        assertEquals("At [7:30 PM], [daily]", Trigger.TimeOfDay(19, 30).sentence().shown())
    }

    /** What isn't chosen yet shows its name, and says that it is only that. */
    @Test fun missingValuesAreMarked() {
        fun blanks(s: Sentence) = s.filter { it.blank }.map { it.slot }
        assertEquals("Show notification “[Text]”", Action.ShowNotification("").sentence().shown())
        listOf(
            Action.ShowNotification("") to TEXT, Action.OpenApp(AppRef("", "")) to APPS, Action.OpenUrl("https://") to URL,
            Action.Webhook("http://") to URL, Action.Speak(" ") to TEXT, Action.CopyToClipboard("") to TEXT,
            Action.RunAutomation(0, "") to AUTOMATION, Action.ForceStop(AppRef("", "")) to APPS, Action.SendSms() to PHONE,
            Action.SendLocation() to CONTACT, Action.If(Condition.AtPlace()) to PLACE, Action.If(Condition.WifiIs()) to NETWORK,
            Action.If(Condition.AppInFront()) to APPS,
        ).forEach { (action, slot) -> assertEquals(listOf<Slot?>(slot), blanks(action.sentence()), action.sentence().shown()) }
        listOf(Trigger.Arrive(Place.NONE) to PLACE, Trigger.App() to APPS, Trigger.Nfc("", "") to TAG)
            .forEach { (trigger, slot) -> assertEquals(listOf<Slot?>(slot), blanks(trigger.sentence()), trigger.sentence().shown()) }
    }

    /** Between words of the other direction a name keeps its own order, with marks around it that can't be seen. */
    @Test fun namesOfTheOtherDirectionStayTogether() {
        fun kept(text: String) = assertEquals("\u2068$text\u2069", apart(text))
        fun plain(text: String) = assertEquals(text, apart(text))
        listOf("מה נשמע?", "דנה, אבא").forEach(::kept)
        listOf("Where are you?", "7:30 AM", "+972 50-123 4567", "20%", "?", "", "Café שלום Tel Aviv").forEach(::plain)
        // Both kinds: like the app's language, whatever comes first or last.
        listOf("דנה Cohen", "Dana כהן", "דנה Cohen כהן").forEach { assertEquals("\u2066$it\u2069", apart(it)) }
        val office = Trigger.Arrive(Place("Office תל אביב", 1.0, 1.0), TimeWindow(22 * 60, 6 * 60)).label()
        assertEquals("When I arrive at \u2066Office תל אביב\u2069, 22:00–06:00", office) // or it reads as from 6 to 22
        assertEquals("When I get a message from \u2068אבא\u2069", Trigger.Message(listOf("אבא")).label())

        I18n.useForTest(true)
        listOf("Where are you?", "7:30 AM", "+972 50-123 4567", "32.0853, 34.7818", "Привет!").forEach(::kept)
        listOf("מה נשמע?", "20%", "07:30", "01:00–02:00", "050-1234567", "?", "", "מכשיר Bluetooth כלשהו").forEach(::plain)
        listOf("Dana כהן", "דנה Cohen", "Dana כהן Cohen").forEach { assertEquals("\u2067$it\u2069", apart(it)) }
        assertEquals("Dana כהן", apart("Dana כהן").bare())
        val shown = Action.ShowNotification("Where are you?").label()
        assertEquals("הצגת התראה “\u2068Where are you?\u2069”", shown)
        assertEquals("הצגת התראה “Where are you?”", shown.bare())
        assertEquals("\u2068GET example.com\u2069", Action.Webhook("https://example.com", "GET").label())
        assertEquals("הפעלת “\u2068Good night!\u2069” נכשלה", t("“%s” failed", "Good night!"))
    }

    /** A Hebrew prefix has its hyphen only before figures and foreign words. */
    @Test fun hebrewPrefixesJoinHebrewWords() {
        I18n.useForTest(true)
        assertEquals("כשאני יוצא מהעבודה", Trigger.Leave(Place(t("Work"), 1.0, 1.0)).label())
        assertEquals("כשאני יוצא מ-Office", Trigger.Leave(Place("Office", 1.0, 1.0)).label().bare())
        assertEquals("כשהרכב שלי מתחבר", Trigger.Bluetooth(listOf(BtDevice("", "הרכב שלי"))).label())
        assertEquals("כשמכשיר Bluetooth כלשהו מתחבר", Trigger.Bluetooth().label())
        assertEquals("כשהטלפון מתנתק מרשת Wi-Fi כלשהי", Trigger.WiFi(joins = false).label())
        assertEquals("כשהסוללה יורדת מתחת ל-20%", Trigger.BatteryLevel().label())
        assertEquals("דולג: לא בבית", t("Skipped: not at %s", "בית"))
        assertEquals("דולג: לא ב-Home", t("Skipped: not at %s", "Home").bare())
        assertEquals("דולג: לא ב-הבית", t("Skipped: not at %s", "הבית")) // “בהבית” would be a mistake
        assertEquals("כשהטלפון מתחבר ל-הבית שלי", Trigger.WiFi(listOf("הבית שלי")).label())
        assertEquals("כשאני מגיע אל הבית", Trigger.Arrive(Place(t("Home"), 1.0, 1.0)).label())
        assertEquals("עוצמת מדיה ל-30%", t("Set %s volume to %d%%", t("media"), 30))
    }

    /** Without a name, a place is called by where it is, with points and not commas inside the figures. */
    @Test fun aPlaceWithoutANameHasItsCoordinates() {
        val before = Locale.getDefault()
        try {
            Locale.setDefault(Locale.GERMANY)
            assertEquals("When I arrive at 52.5200, 13.4050", Trigger.Arrive(Place("", 52.52, 13.405)).label())
            assertEquals("Home", Place("Home", 52.52, 13.405).label)
        } finally {
            Locale.setDefault(before)
        }
    }

    @Test fun aSpaceIsATextToCopy() = assertEquals("Copy “[ ]”", Action.CopyToClipboard(" ").sentence().shown())

    /** Never half an emoji: Android draws those as a question mark. */
    @Test fun longTextsAreCutBetweenLetters() {
        val label = Action.Speak("🎄".repeat(41)).label()
        assertEquals("Speak “" + "🎄".repeat(39) + "…”", label)
        assertEquals("Speak “" + "🎄".repeat(40) + "”", Action.Speak("🎄".repeat(40)).label())
    }
}
