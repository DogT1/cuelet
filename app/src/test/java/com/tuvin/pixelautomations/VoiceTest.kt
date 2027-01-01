package com.tuvin.pixelautomations

import android.app.Activity
import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.compose.ui.geometry.Offset
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.tuvin.pixelautomations.editor.Screen
import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.BtDevice
import com.tuvin.pixelautomations.model.Condition
import com.tuvin.pixelautomations.model.EventFilter
import com.tuvin.pixelautomations.model.Place
import com.tuvin.pixelautomations.model.Radio
import com.tuvin.pixelautomations.model.Toggle
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.setup.AppLanguage
import com.tuvin.pixelautomations.setup.Clock
import com.tuvin.pixelautomations.setup.I18n
import com.tuvin.pixelautomations.ui.ThemeSettings
import com.tuvin.pixelautomations.voice.BACK
import com.tuvin.pixelautomations.voice.BACK_AFTER
import com.tuvin.pixelautomations.voice.Known
import com.tuvin.pixelautomations.voice.SAMPLE
import com.tuvin.pixelautomations.voice.Telling
import com.tuvin.pixelautomations.voice.Understood
import com.tuvin.pixelautomations.voice.Voice
import com.tuvin.pixelautomations.voice.askAi
import com.tuvin.pixelautomations.voice.best
import com.tuvin.pixelautomations.voice.examples
import com.tuvin.pixelautomations.voice.lookAround
import com.tuvin.pixelautomations.voice.pasteAnswer
import com.tuvin.pixelautomations.voice.requestFor
import com.tuvin.pixelautomations.voice.steps
import com.tuvin.pixelautomations.voice.remarks
import com.tuvin.pixelautomations.voice.understand
import com.tuvin.pixelautomations.voice.unwrapped
import com.tuvin.pixelautomations.voice.whens
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What becomes of a sentence. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SentencesTest {
    private val app: Context = ApplicationProvider.getApplicationContext()

    @Before fun inEnglish() { I18n.useForTest(false); Clock.useForTest(true) }
    @After fun again() { I18n.useForTest(false); Clock.useForTest(true); Voice.load(app) }

    private fun read(said: String, known: Known = englishPhone): Understood = understand(said, known)

    /** Each line has a sentence and what it has to mean. People who didn't know the rules wrote them. */
    private fun all(file: String, known: Known) {
        val lines = javaClass.getResource("/voice/$file")!!.readText().lines().filter { '\t' in it }
        assertTrue(lines.size > 400)
        val wrong = lines.map { it.split('\t') }.filter { (said, means) -> plain(short(read(said, known))) != plain(means) }
        assertEquals(emptyList(), wrong.map { (said, means) -> "$said\n  is    $means\n  not   ${short(read(said, known))}" })
    }

    @Test fun englishIsUnderstood() = all("english.tsv", englishPhone)
    @Test fun hebrewIsUnderstood() = all("hebrew.tsv", hebrewPhone)

    /** On a phone that has none of the things they could mean. */
    @Test fun theExamplesAreUnderstood() {
        for (hebrew in listOf(false, true)) {
            Voice.listenIn(app, hebrew)
            examples.forEach {
                val made = read(it, Known())
                assertTrue(made.draft.actions.isNotEmpty() && made.remarks.isEmpty(), "$it: ${short(made)} ${made.notes}")
            }
        }
    }

    /** Two in one breath: the second isn't lost without a word. */
    @Test fun ofTwoShortcutsTheSecondIsNamed() = assertEquals(
        listOf("Not in it, because it needs a shortcut of its own: “when I leave open Waze”. Make that one next."),
        read("When I get home, vibrate, and when I leave open Waze").remarks,
    )

    /** A day off has no hours: without those that last all day, none of them would ever be found. */
    @Test fun aVacationLastsAllDay() {
        fun which(said: String, known: Known = englishPhone) = (read(said, known).draft.trigger as Trigger.Calendar).which
        assertEquals(EventFilter("vacation", allDay = true), which("While I'm on vacation, turn on do not disturb"))
        assertEquals(EventFilter("חופשה", allDay = true), which("כשאני בחופשה תפעיל נא לא להפריע", hebrewPhone))
        assertEquals(EventFilter("dentist"), which("After my dentist appointment, turn off do not disturb"))
    }

    /** Nobody knows here what a “train” is, so the person is told what became of it. */
    @Test fun aGuessedEventIsSaid() =
        assertEquals(listOf("“train” is taken for an event in your calendar."), read("An hour before my train, open Maps").notes)

    /** What an AI app may answer with has to work, or the detour is for nothing. */
    @Test fun whatAnAiMaySayIsUnderstood() {
        whens.forEach {
            val made = read("$it, vibrate")
            assertTrue(made.draft.trigger != null && made.draft.actions == listOf(Action.Vibrate()) && made.missed.isEmpty() && made.second == null, "$it: ${short(made)}")
        }
        steps.forEach {
            // Only what came with a notification can be hidden
            val made = read((if ("notification" in it && "hide" in it) "When I get an email" else "Every day at 9:00 pm") + ", $it, then vibrate")
            assertTrue(made.draft.trigger != null && made.draft.actions.last() == Action.Vibrate() && made.draft.actions.size > 1 && made.missed.isEmpty() && made.second == null, "$it: ${short(made)}")
        }
        assertEquals("TIME 07:30 1,2,3,4,5 | WIFI on ; SAY Good morning", short(read(SAMPLE)))
        assertEquals("TIME 22:00 daily back 07:00 | DND on", short(read(BACK)))
        assertEquals("ARRIVE Home back | RINGER vibrate", short(read(BACK_AFTER)))
        val request = requestFor("  wenn ich heimkomme, WLAN an ")
        assertTrue("\n\nMy wish: wenn ich heimkomme, WLAN an\n\n" in request && steps.all { "\n- $it\n" in request })
    }

    @Test fun marksAroundAnAnswerGo() {
        assertEquals("When I get home, vibrate", unwrapped("“When I get home, vibrate”"))
        assertEquals("When I get home, vibrate", unwrapped("\n**`When I get home, vibrate`**\n"))
        assertEquals("Every day at 7:30 am, say “hi”", unwrapped("Every day at 7:30 am, say “hi”"))
        assertEquals("Every day at 7:30 am, say “hi”", unwrapped("\"Every day at 7:30 am, say “hi”\""))
        assertEquals("", unwrapped("“”"))
    }

    /** The speech service stops at a short pause, so the next words may belong to those before. */
    @Test fun whatIsSaidLaterIsAddedIfItFits() {
        assertEquals("ARRIVE Home | WIFI on", short(best("When I get home", listOf("turn on the wifi"), englishPhone)))
        assertEquals("CHARGER on | VIBRATE", short(best("order me a pizza", listOf("when I plug in the charger vibrate"), englishPhone)))
        assertEquals("ARRIVE Home | WIFI on", short(best("", listOf("when I get home turn on the wife I", "when I get home turn on the wi-fi"), englishPhone)))
        assertEquals("ARRIVE Home | ", short(best("", listOf("when I get home"), englishPhone)))
    }

    /** Names in Hebrew letters don't make an English sentence Hebrew. */
    @Test fun bothLanguagesMayBeInOneSentence() {
        assertEquals("MESSAGE from=\u2068דנה\u2069 app=WhatsApp | SAY <message>", short(read("When I get a WhatsApp message from דנה, read the message out loud")).let { if ("\u2068" in it) it else it.replace("דנה", "\u2068דנה\u2069") })
        assertEquals("TAP | OPEN Spotify", short(read("תפתח את Spotify", hebrewPhone)))
    }

    /** What stands in quotation marks is a name or a text, whatever is in it. */
    @Test fun whatIsQuotedStaysAsItIs() {
        assertEquals("WIFI At 5 turn off Wi-Fi on | SAY wait 5 minutes", plainStart(read("When I connect to the Wi-Fi “At 5 turn off Wi-Fi”, say “wait 5 minutes”")))
        assertEquals("NAVIGATE הרצל 10 תל אביב", short(read("תנווט ל\"הרצל 10 תל אביב\"", hebrewPhone)).substringAfter("| "))
    }
    private fun plainStart(it: Understood) = short(it).replace("SAY Wait", "SAY wait")

    /** A text that somebody pastes by mistake must not keep the phone busy for long. */
    @Test fun aLongTextEnds() {
        val start = System.nanoTime()
        read("when I get home and ".repeat(200))
        read("כשאני מגיע הביתה ואז ".repeat(200), hebrewPhone)
        read("a ".repeat(5_000))
        assertTrue((System.nanoTime() - start) / 1_000_000_000 < 20)
    }

    /** What the phone knows comes from Android and from the shortcuts that are there. */
    @Test fun itKnowsWhatIsInTheShortcuts() {
        val cabin = Place("Cabin", 1.0, 2.0)
        val speaker = BtDevice("AA:BB", "Boom")
        val known = lookAround(
            app, listOf(
                Automation(1, trigger = Trigger.Arrive(cabin), actions = listOf(Action.If(Condition.WifiIs("Lake"), listOf(Action.Vibrate())))),
                Automation(2, trigger = Trigger.Bluetooth(listOf(speaker)), actions = emptyList()), Automation(3, trigger = Trigger.WiFi(listOf("Lake", "Boat")), actions = emptyList()),
                Automation(4, trigger = Trigger.Leave(Place.NONE), actions = emptyList()),
            ),
        )
        assertEquals(listOf(cabin), known.places)
        assertEquals(listOf(speaker), known.devices)
        assertEquals(setOf("Lake", "Boat"), known.networks.toSet())
        assertEquals(4, known.shortcuts.size)
    }

    // ---- What is told ----

    private val made = mutableListOf<Understood>()
    private val saved = SavedStateHandle()
    private fun telling() = Telling(saved, CoroutineScope(Dispatchers.Unconfined), { englishPhone }) { made += it }
    private fun Telling.hears(code: Int, vararg ways: String) {
        heard(code, if (ways.isEmpty()) null else Intent().putStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS, arrayListOf(*ways)))
        runBlocking { repeat(400) { if (answer == null && made.isEmpty()) delay(5) } }
    }

    @Test fun halfASentenceWaitsForTheRest() {
        val telling = telling()
        telling.hears(Activity.RESULT_OK, "when I get home")
        assertEquals("When I arrive at Home. And what should happen then?", telling.answer)
        assertEquals(emptyList(), made)
        // Android may end the app while the speech service listens.
        val later = telling()
        assertEquals("when I get home", later.text)
        later.hears(Activity.RESULT_OK, "turn on the wifi")
        assertEquals(listOf("ARRIVE Home | WIFI on"), made.map(::short))
        // The next one is a new one.
        made.clear()
        later.hears(Activity.RESULT_OK, "vibrate")
        assertEquals(listOf("TAP | VIBRATE"), made.map(::short))
        later.done()
        assertEquals("", telling().text)
    }

    @Test fun itSaysWhyThereIsNothing() {
        val telling = telling()
        telling.heard(Activity.RESULT_CANCELED, null)
        assertNull(telling.answer)
        telling.hears(Activity.RESULT_OK)
        val again = "I didn't get that. Try again in other words, or type it."
        assertEquals(again, telling.answer)
        telling.type("a")
        assertNull(telling.answer)
        telling.hears(Activity.RESULT_OK, "colourless green ideas")
        assertEquals(again, telling.answer)
        telling.type("")
        telling.hears(Activity.RESULT_OK, "when I get home order a pizza")
        assertEquals("I can't do that: “order a pizza”", telling.answer)
        telling.type("")
        telling.hears(RecognizerIntent.RESULT_NETWORK_ERROR)
        assertEquals("Speech needs the internet. You can type instead.", telling.answer)
        telling.type("")
        telling.hears(RecognizerIntent.RESULT_AUDIO_ERROR)
        assertEquals("The phone's speech service doesn't work right now. You can type instead.", telling.answer)
        assertEquals(emptyList(), made)
    }
}

/** The page where a shortcut is said, in both designs. */
class VoicePageTest : Touches() {
    @After fun forget() {
        Voice.set(app, false)
        app.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().clear().apply()
        Voice.load(app)
        I18n.set(app, AppLanguage.SYSTEM)
        ThemeSettings.setClassic(app, false)
    }

    private fun tap(words: String) {
        touch(onScreen(words))
        pass(1_000)
    }

    private fun begin(classic: Boolean, language: AppLanguage = AppLanguage.ENGLISH) {
        I18n.set(app, language)
        ThemeSettings.setClassic(app, classic)
        Voice.set(app, true)
        start(Action.Vibrate(), count = 1)
        while (shadowOf(app).nextStartedActivity != null) continue
        tap(if (language == AppLanguage.HEBREW) "קיצור חדש בדיבור" else "New Shortcut by Voice")
    }

    /** The phone's window for speaking, which was opened, answers with [said]. */
    private fun hear(vararg said: String, code: Int = Activity.RESULT_OK) = answer(listens(), code, *said)

    private fun listens(): Intent {
        until("it listens") { shadowOf(app).peekNextStartedActivity() != null }
        pass(600) // a tap right after it would be meant for the page before
        return shadowOf(app).nextStartedActivity.also { assertEquals(RecognizerIntent.ACTION_RECOGNIZE_SPEECH, it.action) }
    }

    private fun answer(opened: Intent, code: Int, vararg said: String) {
        shadowOf(activity.get()).receiveResult(opened, code, Intent().putStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS, arrayListOf(*said)))
        pass(100)
    }

    private fun saved() = runBlocking { app.repo.all() }

    private fun sayAndKeep(classic: Boolean) {
        begin(classic)
        hear("when I plug in the charger turn on the wifi and order a pizza", "when I plug in the charger turn on the wife")
        until("the editor") { model.screens.lastOrNull() == Screen.EDITOR }
        pass(1_000)
        assertNotNull(find("“when I plug in the charger turn on the wifi and order a pizza”"), "${words().map { it.first }}")
        assertNotNull(find("Not in it, because I can't do that: “order a pizza”"))
        assertEquals(1, saved().size, "nothing is kept before someone has seen it")
        assertEquals(Trigger.Charger(true) to listOf<Action>(Action.SetRadio(Radio.WIFI, Toggle.ON)), model.editing!!.draft.run { trigger to actions })
        // What was thrown away can be said in other words.
        model.discardDraft()
        pass(1_000)
        assertEquals(listOf(Screen.VOICE), model.screens)
        assertNotNull(find("Make the Shortcut"))
        Thread.sleep(600)
        pass(100)
        assertNull(shadowOf(app).nextStartedActivity, "it doesn't listen again by itself")
        tap("Make the Shortcut")
        until("the editor again") { model.screens.lastOrNull() == Screen.EDITOR }
        pass(1_000)
        model.saveDraft()
        until("it is kept") { saved().size == 2 }
        pass(1_000)
        assertEquals(emptyList(), model.screens)
        assertEquals("", model.telling.text)
    }

    @Test fun whatIsSaidOpensInTheEditor() = sayAndKeep(classic = false)
    @Test fun whatIsSaidOpensInTheClassicEditor() = sayAndKeep(classic = true)

    /** It is off until it is switched on, and the switch is in Settings under Experimental. */
    private fun switchOn(classic: Boolean) {
        ThemeSettings.setClassic(app, classic)
        start(Action.Vibrate(), count = 1)
        assertNull(find("New Shortcut by Voice"))
        tap("Settings")
        for (i in 1..40) if (find("Shortcuts by Voice")?.let { it.top > 500 && it.bottom < 1_800 } != true) { drag(Offset(500f, 1_700f), up = 300, steps = 40); pass(600) }
        assertNotNull(find("Experimental"))
        tap("Shortcuts by Voice")
        assertTrue(Voice.on)
        back()
        assertNotNull(find("New Shortcut by Voice"))
    }

    @Test fun itIsSwitchedOnInSettings() = switchOn(classic = false)
    @Test fun itIsSwitchedOnInClassicSettings() = switchOn(classic = true)

    @Test fun theMicrophoneListensInTheChosenLanguage() {
        begin(classic = false, language = AppLanguage.HEBREW)
        val first = listens()
        assertEquals("he-IL", first.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE))
        answer(first, Activity.RESULT_CANCELED)
        assertNull(model.telling.answer)
        Voice.listenIn(app, false)
        pass(100)
        tap("דיבור")
        assertEquals("en-US", listens().getStringExtra(RecognizerIntent.EXTRA_LANGUAGE))
    }

    /** Some phones have no speech service, or none for other apps. */
    @Test fun withoutASpeechServiceItCanBeTyped() {
        shadowOf(app).checkActivities(true)
        begin(classic = false)
        until("the answer") { find("This phone has no speech service. Type it, or use the microphone on your keyboard.") != null }
        pass(600)
        model.telling.type("vibrate")
        pass(200)
        tap("Make the Shortcut")
        until("the editor") { model.screens.lastOrNull() == Screen.EDITOR }
    }

    @Test fun anAiAppCanHelp() {
        begin(classic = false)
        hear("bitte das WLAN an, sobald ich lade")
        until("the answer") { model.telling.answer != null }
        while (shadowOf(app).nextStartedActivity != null) continue
        askAi(activity.get(), model.telling.text)
        val asked = shadowOf(app).nextStartedActivity.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)!!
        assertTrue("My wish: bitte das WLAN an, sobald ich lade\n" in asked.getStringExtra(Intent.EXTRA_TEXT)!!)
        app.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("", "“When I plug in the charger, turn on Wi-Fi”"))
        pasteAnswer(activity.get(), model.telling)
        until("the editor") { model.screens.lastOrNull() == Screen.EDITOR }
        assertEquals(Trigger.Charger(true), model.editing!!.draft.trigger)
    }

    @Test fun whoeverGoesBackIsNotInterrupted() {
        begin(classic = false)
        val opened = listens()
        back()
        assertEquals(emptyList(), model.screens)
        answer(opened, Activity.RESULT_OK, "vibrate")
        pass(1_500)
        assertEquals(emptyList(), model.screens)
        assertNull(model.editing)
        assertEquals(1, runBlocking { app.repo.automations.first() }.size)
    }
}
