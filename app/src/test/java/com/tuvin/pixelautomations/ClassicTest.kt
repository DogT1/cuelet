package com.tuvin.pixelautomations

import java.time.LocalDate
import java.time.ZoneOffset
import android.Manifest
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.test.platform.app.InstrumentationRegistry
import com.tuvin.pixelautomations.car.CarService
import com.tuvin.pixelautomations.car.CarWords
import com.tuvin.pixelautomations.classic.actionGroups
import com.tuvin.pixelautomations.classic.conditionGroups
import com.tuvin.pixelautomations.classic.of
import com.tuvin.pixelautomations.editor.Kind
import com.tuvin.pixelautomations.editor.Screen
import com.tuvin.pixelautomations.editor.make
import com.tuvin.pixelautomations.engine.Engine
import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.model.AppRef
import com.tuvin.pixelautomations.model.Apps
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.BtDevice
import com.tuvin.pixelautomations.model.CalendarDay
import com.tuvin.pixelautomations.model.CalendarRef
import com.tuvin.pixelautomations.model.Condition
import com.tuvin.pixelautomations.model.Detail
import com.tuvin.pixelautomations.model.EventFilter
import com.tuvin.pixelautomations.model.MenuOption
import com.tuvin.pixelautomations.model.Place
import com.tuvin.pixelautomations.model.RunMode
import com.tuvin.pixelautomations.model.SolarEvent
import com.tuvin.pixelautomations.model.TimeWindow
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.setup.AppLanguage
import com.tuvin.pixelautomations.setup.Clock
import com.tuvin.pixelautomations.setup.Connections
import com.tuvin.pixelautomations.setup.HebrewStrings
import com.tuvin.pixelautomations.setup.I18n
import com.tuvin.pixelautomations.setup.bare
import com.tuvin.pixelautomations.setup.t
import com.tuvin.pixelautomations.ui.TabSwipes
import com.tuvin.pixelautomations.ui.ThemeMode
import com.tuvin.pixelautomations.ui.ThemeSettings
import kotlin.math.abs
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The classic design, from the first page to the last, with touches on the app's own pages. */
@Config(qualifiers = "w412dp-h915dp-320dpi")
class ClassicTest : Touches() {
    private val draft get() = model.editing!!.draft
    private val front get() = panes().last().root as View
    private fun saved() = runBlocking { app.repo.all() }

    /** Waits for it, and until the page has come to rest. */
    private fun soon(what: String, check: () -> Boolean) {
        until(what, check)
        pass(600)
    }

    /** What can be touched or read in the window on top. */
    private fun nodes() = panes().lastOrNull()?.root?.semanticsOwner?.getAllSemanticsNodes(mergingEnabled = true).orEmpty()
    private fun SemanticsNode.words() =
        (config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()).map { it.bare() }
    private fun read() = nodes().flatMap { it.words() }
    private fun shows(words: String) = words in read()

    /** Where a finger hits what is called [words], or the [last] thing with that name. It is scrolled into sight first. */
    private fun place(words: String, last: Boolean = false): Offset {
        for (step in 0..60) {
            val node = nodes().filter { words in it.words() && SemanticsActions.OnClick in it.config }.run { if (last) lastOrNull() else firstOrNull() }
            val seen = node?.boundsInRoot
            if (seen != null && seen.height > node.size.height * 0.9) return panes().last().run { (if (isMenu) seen else node.boundsInWindow).center + corner() }
            val list = nodes().firstOrNull { SemanticsProperties.VerticalScrollAxisRange in it.config } ?: break
            list.config[SemanticsActions.ScrollBy].action!!(0f, if (step == 0) -100_000f else 300f)
            pass(600) // before, a touch would only stop it
        }
        throw AssertionError("“$words” isn't there. On the screen: ${read()}")
    }

    private fun tap(words: String, last: Boolean = false) {
        touch(place(words, last))
        pass(800)
    }
    private fun tapTwice(words: String, pause: Int = 120) = twice(place(words), pause)

    private fun type(field: String, text: String, wait: Int = 100) {
        val node = nodes().firstOrNull { field in it.words() && SemanticsActions.SetText in it.config }
        assertNotNull(node, "no field “$field”: ${read()}").config[SemanticsActions.SetText].action!!(AnnotatedString(text))
        pass(wait)
    }

    private fun start(vararg all: Automation, classic: Boolean = true, language: AppLanguage = AppLanguage.ENGLISH) {
        runBlocking { all.forEach { app.repo.save(it) } }
        ThemeSettings.setClassic(app, classic)
        I18n.set(app, language)
        open { model.automations.value != null }
    }

    /** Ends the app the way Android does, and opens it again where it was. */
    private fun restart() {
        val state = Bundle()
        activity.pause().stop().saveInstanceState(state).destroy()
        open(state = state) { model.automations.value != null }
    }

    /** Puts [count] apps on the phone. */
    private fun install(count: Int) = (1..count).forEach { i ->
        val main = ComponentName("a.b$i", "a.b$i.Main")
        shadowOf(app.packageManager).addActivityIfNotPresent(main)
        shadowOf(app.packageManager).addIntentFilterForActivity(main, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
    }

    // ---- What it shows ----

    private val morning = Automation(name = "Morning", trigger = Trigger.TimeOfDay(7, 30), actions = listOf(Action.Vibrate(), Action.SetVolume()))
    private val copy = Automation(name = "Copy it", trigger = Trigger.Manual, actions = listOf(Action.CopyToClipboard("a")))

    @Test fun anAutomationIsMadeAndTurnedOff() {
        start()
        tap("New Automation")
        tap("Charger")
        tap("Is Disconnected")
        tap("Add Action")
        tap("Vibrate")
        tap("Add Action")
        tap("Show Notification")
        type("Title", "Charged")
        tap("Move Up", last = true)
        tap("Run Immediately")
        type("Name (optional)", "Full")
        tap("Done")
        soon("it is saved") { saved().isNotEmpty() }
        val made = saved().single()
        assertEquals(
            Automation(made.id, "Full", true, Trigger.Charger(false), listOf(Action.ShowNotification("Charged"), Action.Vibrate()), RunMode.IMMEDIATELY, false, made.color), made,
        )
        soon("the list shows it") { shows("Full") }
        tap("Full", last = true)
        soon("it is off") { !saved().single().enabled }
        assertNull(model.editing, "the switch doesn't open it")
    }

    /** The other design has more to choose from. */
    @Test fun whatThisEditorDoesNotShowIsKept() {
        val evening = Automation(
            name = "Evening", trigger = Trigger.App(listOf(AppRef("a.b", "B")), opened = true, closed = true), runMode = RunMode.IMMEDIATELY, notifyWhenRun = true,
            actions = listOf(Action.Wait(7), Action.SendSms("+15555550123", "hi")), color = "PINK", symbol = "home",
        )
        start(evening)
        tap("Evening")
        type("Name (optional)", "Night")
        tap("Done")
        soon("it is saved") { saved().single().name == "Night" }
        assertEquals(evening.copy(id = saved().single().id, name = "Night"), saved().single())
    }

    @Test fun aShortcutRunsWhenItIsTapped() {
        start()
        tap("New Automation")
        tap("When I tap it")
        tap("Add Action")
        tap("Copy to Clipboard")
        type("Text", "hello")
        type("Name (optional)", "Greeting")
        tap("Done")
        soon("it is saved") { saved().isNotEmpty() }
        assertEquals(Trigger.Manual, saved().single().trigger)
        soon("the list shows it") { shows("Greeting") }
        tap("Run “Greeting”")
        soon("it ran") { log() == listOf("Greeting") }
        assertEquals("hello", app.getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text)
        tap("Greeting")
        assertTrue(shows("When I tap it"))
        assertFalse(shows("Run After Confirmation"), "a tap is never asked about")
        tap("Change")
        tap("Charger")
        assertTrue(shows("Run After Confirmation"))
        assertEquals(Trigger.Charger(), draft.trigger)
    }

    @Test fun withoutATriggerNothingIsTurnedOff() {
        start(morning.copy(enabled = false))
        tap("Morning")
        tap("Change")
        tap("When I tap it")
        tap("Change")
        tap("Time of Day")
        assertFalse(model.editing!!.kept.changed, "with its trigger it is as it was: $draft")
        tap("Change")
        tap("When I tap it")
        tap("Done")
        soon("it is saved") { saved().single() == morning.copy(id = saved().single().id, trigger = Trigger.Manual) }
        soon("the list shows it") { shows("Run “Morning”") }
    }

    /** A slip in the list of triggers costs nothing. */
    @Test fun anotherTriggerKeepsWhatWasSetAboutTheFirst() {
        val gate = Trigger.Arrive(home.copy(radius = 400), hours)
        val mail = Trigger.Email(listOf("Dana"), "invoice", listOf(Apps.OUTLOOK))
        start(Automation(name = "Gate", trigger = gate, actions = listOf(Action.Vibrate())), Automation(name = "Mail", trigger = mail, actions = listOf(Action.Vibrate())))
        fun pick(kind: String): Trigger? {
            tap("Change")
            tap(kind)
            return draft.trigger
        }
        tap("Gate")
        assertEquals(Trigger.Charger(), pick("Charger"))
        assertEquals(Trigger.Leave(gate.place, gate.window), pick("Leave"), "they have the same to set")
        assertEquals(gate, pick("Arrive"))
        tap("Cancel")
        assertNull(model.editing, "nothing was changed")
        tap("Mail")
        assertEquals(mail.senders to mail.subjectContains, (pick("Message") as Trigger.Message).run { senders to contains })
        type("Message contains", "bill")
        assertEquals(mail.copy(subjectContains = "bill"), pick("Email"))
        tap("Cancel")
        tap("Discard Changes")
        tap("Gate")
        pick("Charger")
        resize(600)
        assertEquals(gate, pick("Arrive"), "the page was made anew")
        pick("Charger")
        pass(1_000)
        restart()
        assertEquals(gate, pick("Arrive"), "Android ended the app")
        tap("Cancel")
        tap("New Automation")
        tap("Arrive")
        assertEquals(Trigger.Arrive(Place.NONE), draft.trigger, "the next editor knows nothing about it")
    }

    /** There is no Undo for these. */
    @Test fun aLookAtAnotherChoiceCostsNothing() {
        val place = Condition.AtPlace(home.copy(radius = 400), there = false)
        val hours = TimeWindow(60, 120)
        val sunset = Trigger.TimeOfDay(7, 30, solar = SolarEvent.SUNSET, offsetMinutes = 15, lat = 32.0, lng = 34.0)
        start(
            Automation(name = "Gate", trigger = Trigger.Arrive(home, hours), actions = listOf(Action.If(place, listOf(Action.Vibrate())))),
            Automation(name = "Evening", trigger = sunset, actions = listOf(Action.Vibrate())),
        )
        tap("Gate")
        tap("Any Time")
        assertEquals(Trigger.Arrive(home), draft.trigger)
        tap("Time Range")
        assertEquals(Trigger.Arrive(home, hours), draft.trigger)
        fun condition() = (draft.actions.single() as Action.If).condition
        fun pick(kind: String): Condition {
            touch(place(conditionGroups().of(condition()).name))
            soon("the list") { panes().size == 2 }
            tap(kind)
            return condition()
        }
        pick("Charging")
        assertEquals(place, pick("At a place"))
        pick("Charging")
        tap("Change")
        tap("Cancel")
        assertEquals(place, pick("At a place"), "another page was there in between")
        pick("Charging")
        resize(600)
        assertEquals(place, pick("At a place"), "the page was made anew")
        tap("Cancel")
        assertNull(model.editing, "nothing was changed")
        tap("Evening")
        tap("Time of Day")
        assertNull((draft.trigger as Trigger.TimeOfDay).solar)
        tap("Sunrise")
        assertEquals(sunset.copy(solar = SolarEvent.SUNRISE), draft.trigger)
        tap("Sunset")
        assertEquals(sunset, draft.trigger)
    }

    @Test fun whatIsTakenAwayComesBack() {
        start(morning, copy)
        val before = saved()
        tap("Morning")
        tap("Remove Vibrate")
        assertEquals(listOf<Action>(Action.SetVolume()), draft.actions)
        tap("Undo")
        assertEquals(morning.actions, draft.actions)
        type("Name (optional)", "Evening")
        tap("Delete Automation")
        soon("it is gone") { saved().map { it.name } == listOf("Copy it") }
        tap("Undo")
        soon("it is back, without what was never saved") { saved() == before }
    }

    /** By then it would take back something else. */
    @Test fun undoGoesAwayWithTheNextChange() {
        start(morning)
        tap("Morning")
        tap("Remove Vibrate")
        assertTrue(shows("Undo"))
        tap("Run Immediately")
        tap("Run After Confirmation")
        assertFalse(shows("Undo"), "${read()}")
    }

    /** It is there for ten seconds. */
    @Test fun theBarWithUndoCoversNoButton() {
        start(morning, *Array(12) { copy })
        tap("Morning")
        tap("Remove Vibrate")
        assertTrue(shows("Undo"))
        tap("Delete Automation")
        soon("the list offers it back") { shows("New Automation") && shows("Undo") }
        val (undo, others) = nodes().filter { SemanticsActions.OnClick in it.config }.partition { "Undo" in it.words() }
        assertTrue(others.all { it.boundsInRoot.bottom <= undo.single().boundsInRoot.top }, "in the list: ${others.map { it.words() to it.boundsInRoot }}")
    }

    @Test fun changesAreNotThrownAwayWithoutAQuestion() {
        start(morning)
        tap("Morning")
        tap("Cancel")
        assertNull(model.editing, "nothing was changed")
        tap("Morning")
        type("Name (optional)", "Evening")
        back()
        tap("Keep Editing")
        assertEquals("Evening", draft.name)
        tap("Cancel")
        tap("Discard Changes")
        assertNull(model.editing)
        assertEquals("Morning", saved().single().name)
    }

    /** An automation that isn't finished never runs by itself. */
    @Test fun whatIsMissingIsNamed() {
        start()
        tap("New Automation")
        tap("NFC")
        tap("Done")
        assertTrue(shows("Scan a tag\nAdd at least one action"), "${read()}")
        tap("Keep Editing")
        assertTrue(shows("Scan a tag"))
        tap("Done")
        tap("Save Turned Off")
        soon("it is saved") { saved().isNotEmpty() }
        assertFalse(saved().single().enabled)
        soon("the list shows it") { shows("No actions") }
        tap("When I tap NFC tag", last = true)
        assertNotNull(model.editing, "it can't be turned on like this")
        assertTrue(shows("Scan a tag"))
        assertFalse(saved().single().enabled)
    }

    @Test fun aNetworkCountsAsSoonAsItIsTyped() {
        start()
        tap("New Automation")
        tap("Wi-Fi")
        fun networks() = (draft.trigger as Trigger.WiFi).networks
        type("Network name", "home")
        assertEquals(listOf("home"), networks())
        tap("Add")
        type("Network name", "wo")
        type("Network name", "work")
        assertEquals(listOf("home", "work"), networks())
        tap("Remove home")
        assertEquals(listOf("work"), networks())
        type("Network name", "")
        assertEquals(emptyList(), networks())
    }

    /** It can't be seen in the field, and Home Assistant shows it only once. */
    @Test fun aSlipInTheTokenIsNotKept() {
        val store = Connections(app)
        store.homeAssistantToken = "old"
        fun kept() = store.homeAssistantUrl to store.homeAssistantToken
        start()
        tap("Settings")
        tap("Connections")
        type("Address", "http://slip")
        type("Long-lived access token", "slip")
        back()
        tap("Discard Changes")
        tap("Connections")
        tap("Cancel")
        assertTrue(shows("Version ${BuildConfig.VERSION_NAME}"), "nothing is left to ask about: ${read()}")
        tap("Connections")
        type("Address", "http://slip")
        type("Long-lived access token", "slip")
        restart()
        tap("Done")
        assertEquals("" to "old", kept(), "Android isn't given a secret to keep, so the address goes with it")
        tap("Connections")
        type("Address", "http://ha.local")
        type("Long-lived access token", "new")
        resize(600)
        tap("Done")
        assertEquals("http://ha.local" to "new", kept(), "the page was made anew, but with both")
    }

    /** It may come while a finger is on Done already, and nobody would see that it is missing. */
    @Test fun theLastLetterOfTheTokenCounts() {
        start()
        tap("Settings")
        tap("Connections")
        type("Long-lived access token", "toke")
        touch(place("Done")) { type("Long-lived access token", "token", wait = 0) }
        assertEquals("token", Connections(app).homeAssistantToken)
    }

    /** The page shows only the first of many. */
    @Test fun anAppFoundBySearchingStaysInSight() {
        install(60)
        start()
        tap("New Automation")
        tap("App")
        soon("the apps") { shows("a.b1") }
        assertFalse(shows("a.b9"))
        type("Search apps", "b9")
        tap("a.b9")
        type("Search apps", "")
        assertTrue(shows("a.b9"), "${read()}")
        tap("a.b9")
        assertEquals(Trigger.App(), draft.trigger, "it can be taken away again")
    }

    @Test fun aMessageIsSentOnlyAfterAYes() {
        shadowOf(app).grantPermissions(Manifest.permission.SEND_SMS)
        start(Automation(name = "Text", trigger = Trigger.Manual, actions = listOf(Action.SendSms("555123", "hi", includeLocation = false))))
        tap("Run “Text”")
        assertTrue(shows("It sends a message without asking again."))
        tap("Cancel")
        assertEquals(emptyList(), log())
        tap("Run “Text”")
        tap("Run")
        soon("it ran") { log().isNotEmpty() }
    }

    @Test fun aFailureIsToldAtOnce() {
        start(Automation(name = "Photo", trigger = Trigger.Manual, actions = listOf(Action.CapturePhoto()))) // without the permission
        tap("Run “Photo”")
        soon("it failed") { shows("“Photo” failed") }
        tap("OK")
        assertNull(model.failure)
        tap("Run Log")
        soon("the log shows it") { shows("Photo") }
    }

    // ---- Both designs ----

    /** It opens where something is missing, nothing is kept before it is saved, and then the page shows where it is. */
    @Test fun aReadyMadeOneIsLookedAtFirst() {
        start(copy, classic = false)
        for (classic in listOf(false, true)) {
            ThemeSettings.setClassic(app, classic)
            pass(800)
            val before = saved()
            if (classic) tap("More")
            tap("Gallery")
            assertTrue(shows("Good Night") || nodes().any { node -> node.words().any { it.startsWith("Good Night") } }, "${read()}")
            fun look() = tap(nodes().flatMap { it.words() }.first { it.startsWith("Drink Water") })
            look()
            assertEquals(Trigger.Every(60), draft.trigger)
            tap(if (classic) "Cancel" else "Close")
            if (!classic) tap("Don't Add") // nothing is lost, so Classic doesn't ask
            assertEquals(3, model.tab)
            assertEquals(before, saved(), "it was only looked at")
            look()
            tap(if (classic) "Done" else "Close")
            if (!classic) {
                tap("Add")
                tap("Not Now") // the permission to show notifications
            }
            soon("it is kept") { saved().size == before.size + 1 }
            assertEquals("Drink Water", saved().last().name)
            assertEquals(1, model.tab, "where it stands from now on")
        }
    }

    @Test fun theDesignIsChosenInEitherSettings() {
        start(morning, classic = false)
        tap("Settings")
        tap("Classic")
        assertTrue(shows("Back"), "the same page in the classic design")
        ThemeSettings.load(app)
        assertTrue(ThemeSettings.classic, "it is kept")
        tap("Back")
        assertTrue(shows("Morning") && shows("New Automation"))
        tap("Settings")
        tap("New")
        assertTrue(shows("All Shortcuts"), "back in the new one")
    }

    @Test fun theCarHasItsPage() {
        start(morning)
        tap("Settings")
        tap("Android Auto")
        assertFalse(CarService.isOn(app))
        tap("Show Shortcuts in Android Auto")
        assertTrue(CarService.isOn(app))
        for (line in listOf(CarWords.missing) + CarWords.notShown) {
            assertTrue(SemanticsProperties.Focused in nodes().first { line in it.words() }.config, "a keyboard gets there: $line")
        }
        back()
        assertTrue(shows("Design"), "in the settings again")
        tap("Android Auto")
        tap("Show Shortcuts in Android Auto")
        assertFalse(CarService.isOn(app))
        tap("Back")
        assertTrue(shows("Design"))
    }

    /** It shows the new design, so it waits until that is chosen. */
    @Test fun theTutorialDoesNotComeHere() {
        start()
        assertEquals(emptyList(), model.screens)
        assertTrue(shows("New Automation"))
    }

    /** Android ends the app whenever it needs the memory. */
    @Test fun aDraftOutlivesTheAppAndTheDesign() {
        start(morning)
        touch(place("Morning"))
        pass(100) // typed before the draft is kept for the first time: on Windows its file can't be replaced
        type("Name (optional)", "Evening")
        restart()
        assertTrue(shows("Edit Automation"))
        assertEquals("Evening", draft.name)
        ThemeSettings.setClassic(app, false)
        pass(800)
        assertTrue(shows("Evening"), "the other editor has it too: ${read()}")
        ThemeSettings.setClassic(app, true)
        pass(800)
        tap("Done")
        soon("it is saved") { saved().single().name == "Evening" }
    }

    // ---- In every language and on every phone ----

    private val home = Place("Home", 32.0853, 34.7818)
    private val hours = TimeWindow(8 * 60, 20 * 60)

    /** Checks the page: no English is left in Hebrew, and nothing that can be tapped reaches over the edge. */
    private fun check(what: String) {
        val width = front.width
        nodes().forEach { node ->
            node.words().forEach { assertTrue(HebrewStrings.map[it].let { hebrew -> hebrew == null || hebrew == it }, "$what: “$it” is English") }
            val left = node.positionInRoot.x
            if (SemanticsActions.OnClick in node.config) assertTrue(left >= 0 && node.size.width > 0 && left + node.size.width <= width, "$what: ${node.words()}")
        }
    }

    /** The words of [text] as they stand on the screen, from left to right. */
    private fun seen(text: String): List<String> {
        val nodes = panes().last().root.semanticsOwner.getAllSemanticsNodes(mergingEnabled = false)
        val answers = mutableListOf<TextLayoutResult>()
        nodes.first { text in it.words() && SemanticsActions.GetTextLayoutResult in it.config }.config[SemanticsActions.GetTextLayoutResult].action!!(answers)
        val layout = answers.single()
        // By their second letters: where the direction changes, the first one has two places.
        return text.split(' ').sortedBy { word -> layout.getBoundingBox(layout.layoutInput.text.indexOf(word) + 1).left }
    }

    /** A name with words of both kinds runs like the app's language, or the hours after it would change places. */
    @Test fun aNameInTwoLanguagesKeepsItsOrder() {
        val name = "Waze לעבודה 8:00"
        start(copy.copy(name = name), morning.copy(name = "ב", actions = listOf(Action.RunAutomation(1, ""))), language = AppLanguage.HEBREW)
        assertEquals(listOf("8:00", "לעבודה", "Waze"), seen(name))
        tap("ב")
        assertEquals(listOf("8:00", "לעבודה", "Waze"), seen(name), "on the button that chooses it")
    }

    /** The clock can be read over a list to choose from, too, when the phone isn't dark but the app is. */
    @Test fun androidsBarsFollowTheAppsTheme() {
        ThemeSettings.set(app, ThemeMode.DARK)
        start(morning)
        tap("Morning")
        tap("Add Action")
        val window = (front.parent as DialogWindowProvider).window
        assertFalse(WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars)
    }

    /** What isn't in the lists could neither be chosen nor shown. */
    @Test fun everyKindIsInTheLists() {
        fun kinds(of: Class<*>) = of.declaredClasses.filter { of.isAssignableFrom(it) }.toSet()
        assertEquals(kinds(Action::class.java), actionGroups().flatMap { group -> group.entries.map { it.make().javaClass } }.toSet())
        assertEquals(kinds(Condition::class.java), conditionGroups().flatMap { group -> group.entries.map { it.make().javaClass } }.toSet())
        start()
        tap("New Automation")
        Kind.entries.forEach { place(it.label) }
    }

    /** One of each kind, as the lists of this design make it and with everything filled in. */
    @Config(qualifiers = "w360dp-h640dp-320dpi")
    @Test fun everyKindCanBeEditedOnASmallPhoneWithLargeText() {
        val triggers = Kind.entries.map { it.make(Apps.MESSAGES) } + listOf(
            Trigger.Manual, Trigger.TimeOfDay(0, 0, setOf(1, 7), SolarEvent.SUNSET, 15, 32.0, 34.8), Trigger.Arrive(home, hours), Trigger.Leave(home, hours),
            Trigger.WiFi(listOf("בית")), Trigger.App(listOf(AppRef("a.b", "B")), opened = true, closed = true), Trigger.Nfc("04A1", "דלת"),
        )
        val actions = actionGroups().flatMap { group -> group.entries.map { it.make() } } +
            Action.ChooseFromMenu("?", listOf(MenuOption("1", listOf(Action.Wait(7))), MenuOption("2"), MenuOption("3"))) + Action.RunAutomation(99, "")
        val conditions = conditionGroups().flatMap { group -> group.entries.map { it.make() } } + Condition.AtPlace(home) + Condition.AppInFront(AppRef("a.b", "B"))
        RuntimeEnvironment.setFontScale(2f)
        start(language = AppLanguage.HEBREW)
        fun look(a: Automation) {
            model.edit(a)
            pass(400)
            check("$a")
            assertFalse(model.editing!!.kept.changed, "only looked at: $a")
            model.discardDraft()
            pass(400)
        }
        triggers.forEach { look(Automation(trigger = it, actions = listOf(Action.Vibrate()))) }
        look(Automation(trigger = Trigger.Manual, actions = actions))
        look(Automation(trigger = Trigger.Manual, actions = conditions.map { Action.If(it, listOf(Action.If(it, listOf(Action.Vibrate())))) }))
    }

    @Test fun everyPageIsInHebrew() {
        start(morning.copy(name = "בוקר", actions = listOf(Action.If())), copy.copy(name = "העתקה"), language = AppLanguage.HEBREW)
        assertTrue(place(t("New Automation")).x < front.width / 2, "the button is on the left")
        fun visit(vararg taps: String) = taps.forEach {
            tap(it)
            check(it)
        }
        check("the list")
        visit(t("Settings"), t("Connections"), t("Done"), t("Android Auto"), t("Back"), t("Keep Cuelet Running"), t("Back"), t("Back"), t("Run Log"), t("Back"))
        visit(t("Run “%s”", "העתקה"), t("Run Log"), t("Back"))
        visit(t("New Automation"), t("Cancel"), "בוקר", t("Add Action"), t("Send SMS"), t("Charging"), t("On Wi-Fi network"))
        visit("${t("Time")}: ${Clock.text(450)}", t("Cancel"), t("Done"), t("Keep Editing"), t("Run Now"), t("OK"), t("Cancel"), t("Keep Editing"))
        model.discardDraft()
        pass(800)
        visit(t("More"), t("Export to a file…"))
    }

    // ---- Quick fingers and a keyboard ----

    @Test fun theSecondOfTwoQuickTapsDoesNothing() {
        start(morning, Automation(name = "Wait", trigger = Trigger.Manual, actions = listOf(Action.Wait(60))))
        tapTwice("Run “Wait”")
        assertEquals(1, Engine.runs.size, "it isn't stopped again")
        tapTwice("Stop Wait")
        soon("it is stopped") { log().isNotEmpty() }
        assertTrue(Engine.runs.isEmpty(), "and doesn't run again")
        tapTwice("New Automation")
        assertNull(model.editing, "no trigger was chosen")
        tapTwice("Cancel")
        assertTrue(shows("New Automation") && shows("Morning"))
        val run = place("Run “Wait”")
        tap("More")
        twice(run)
        assertEquals(1, panes().size, "the menu is closed")
        assertTrue(Engine.runs.isEmpty(), "and nothing runs")
        tapTwice("Morning")
        assertFalse(model.editing!!.kept.changed)
        type("Name (optional)", "Evening")
        val done = place("Done")
        tap("Cancel")
        twice(done)
        assertEquals(1, panes().size, "the question is closed")
        assertEquals("Evening", model.editing?.draft?.name, "but not the editor")
        tapTwice("Done")
        assertEquals(1, panes().size, "the menu of the list stays closed")
        assertEquals(emptyList(), model.screens)
    }

    /** The next page may come up under the finger before its second tap. */
    @Test fun aSecondTapIsTooLateOnABusyPhoneToo() {
        val all = Array(12) { copy.copy(name = "No. ${it + 1}") }
        start(*all)
        val before = saved()
        for (a in all.take(9)) {
            twiceWhileBusy(place(a.name))
            assertEquals(a.name, model.editing?.draft?.name, "the editor is open")
            assertFalse(model.editing!!.kept.changed, "${a.name}: $draft")
            assertEquals(1, panes().size, "${a.name}: ${read()}")
            tap("Cancel")
        }
        assertEquals(emptyList(), log(), "nothing ran")
        assertEquals(before, saved(), "nothing is gone")
        tap("Settings")
        twiceWhileBusy(place("New"))
        assertFalse(ThemeSettings.classic)
        assertTrue(TabSwipes.on)
        assertEquals(listOf(Screen.SETTINGS), model.screens)
    }

    /** What was just made is scrolled into sight, but a finger may stop that. */
    @Test fun aStoppedScrollDoesNotGoOnLater() {
        start(*Array(30) { morning.copy(name = "No. ${it + 1}") })
        tap("New Automation")
        tap("Charger")
        model.editing!!.edit { copy(name = "Fresh", actions = listOf(Action.Vibrate())) }
        pass(300)
        touch(place("Done"))
        until("it scrolls") { shows("More") && !shows("No. 1") }
        drag(Offset(412f, 900f), up = -500)
        pass(2_000)
        assertFalse(shows("Fresh"), "the finger stopped it: ${read()}")
        val switch = place("No. 2", last = true)
        touch(switch)
        soon("it is off") { !saved()[1].enabled }
        pass(2_000)
        assertTrue(shows("No. 1"), "the list stays: ${read()}")
    }

    /** The second one comes down beside what the first one opened, which usually closes it. */
    @Test fun aSecondTapLeavesOpenWhatTheFirstOneOpened() {
        start(morning)
        tapTwice("More")
        assertEquals(2, panes().size, "the menu is open")
        touch(Offset(412f, 1500f))
        pass(800)
        assertEquals(1, panes().size, "a tap beside it closes it later")
        tap("Morning")
        type("Name (optional)", "Evening")
        for (opens in listOf("Cancel", "Time: ${Clock.text(450)}", "Add Action")) {
            tapTwice(opens, if (opens == "Add Action") 80 else 120) // the list of steps is on its way up, and would be closed there only just now
            assertEquals(2, panes().size, "what “$opens” opens")
            back()
            assertEquals(1, panes().size, "“$opens” is closed again")
        }
    }

    /** On a narrow phone the answer comes up where the card's button is. */
    @Config(qualifiers = "w360dp-h640dp-320dpi")
    @Test fun aSecondTapDoesNotAnswerTheQuestion() {
        shadowOf(app).grantPermissions(Manifest.permission.SEND_SMS)
        start(*Array(9) { Automation(name = "Text $it", trigger = Trigger.Manual, actions = listOf(Action.SendSms("495", "hi", includeLocation = false))) })
        tap("Run “Text 4”")
        val yes = nodes().first { "Run" in it.words() }.boundsInWindow.translate(panes().last().corner())
        tap("Cancel")
        fun button() = nodes().filter { node -> node.words().any { it.startsWith("Run “") } }.map { it.boundsInWindow }.minBy { abs(it.center.y - yes.center.y) }
        nodes().first { SemanticsProperties.VerticalScrollAxisRange in it.config }.config[SemanticsActions.ScrollBy].action!!(0f, button().center.y - yes.center.y)
        pass(600)
        val both = button().intersect(yes)
        assertTrue(both.width > 0 && both.height > 0, "they lie over each other: $yes, ${button()}")
        twice(both.center)
        assertEquals(emptyList(), log())
        assertTrue(shows("It sends a message without asking again."), "it still asks: ${read()}")
    }

    /** There the next step has moved up under the finger, or the same one is on its way back. */
    @Test fun aSecondTapOnAStepDoesNothing() {
        val steps = listOf(Action.Vibrate(), Action.SetVolume(), Action.Wait(1))
        start(morning.copy(actions = steps))
        tap("Morning")
        tapTwice("Remove Vibrate")
        assertEquals(steps.drop(1), draft.actions)
        tap("Undo")
        assertEquals(steps, draft.actions)
        tapTwice("Move Down")
        assertEquals(listOf(steps[1], steps[0], steps[2]), draft.actions)
    }

    /** The page is still as it was when the second finger is lifted, so that one must not go by it. */
    @Test fun twoFingersAtOnceMoveOneStepAndRemoveTheOther() {
        start(morning)
        tap("Morning")
        val remove = place("Remove Set Volume")
        val move = place("Move Down")
        assertEquals(remove, place("Remove Set Volume"), "both can be seen")
        val start = SystemClock.uptimeMillis()
        hands(MotionEvent.ACTION_DOWN, 0 to remove, start = start)
        hands(MotionEvent.ACTION_POINTER_DOWN, 0 to remove, 1 to move, which = 1, start = start)
        pass(56)
        hands(MotionEvent.ACTION_POINTER_UP, 0 to remove, 1 to move, start = start)
        hands(MotionEvent.ACTION_UP, 1 to move, start = start)
        pass(800)
        assertEquals(listOf(Action.Vibrate()), draft.actions)
    }

    /** A list of steps that is still on its way up scrolls and stays, and while it glides one Back is enough. */
    @Test fun aSwipeMayComeEarly() {
        start(morning)
        tap("Morning")
        for (pause in 128..200 step 8) {
            touch(place("Add Action"))
            pass(pause)
            drag(Offset(412f, 1464f), up = 900)
            pass(1_000)
            assertEquals(2, panes().size, "it is still there after $pause ms")
            back()
            assertEquals(1, panes().size, "it is closed after $pause ms")
        }
    }

    /** With Android's animations turned off the list is there at once, and so may be the wish to leave it. */
    @Test fun backMayComeEarly() {
        start(morning)
        Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        tap("Morning")
        touch(place("Add Action"))
        pass(200)
        assertEquals(2, panes().size)
        back()
        assertEquals(1, panes().size)
    }

    /** The app that gets the focus is filtered away at the same moment. */
    @Test fun aQuickTabWhileSearchingAnAppDoesNotCrash() {
        install(3)
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        start()
        model.new(Trigger.App())
        soon("the apps") { shows("a.b1") }
        nodes().first { "Search apps" in it.words() }.config[SemanticsActions.RequestFocus].action!!()
        pass(400)
        assertNotNull(front.onCreateInputConnection(EditorInfo()), "the field has the focus").commitText("zz", 1)
        press(KeyEvent.KEYCODE_TAB)
        pass(400)
        assertFalse(shows("a.b1"))
    }

    /** Compose would write a tab into a text that may have several lines, and has no keys for a slider. */
    @Test fun aKeyboardIsEnough() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        start(Automation(name = "Both", trigger = Trigger.Manual, actions = listOf(Action.CopyToClipboard("a"), Action.RecordAudio(3))))
        tap("Both")
        fun focused() = nodes().filter { it.config.getOrNull(SemanticsProperties.Focused) == true }.flatMap { it.words() }
        fun focus(words: String) = nodes().first { words in it.words() && SemanticsActions.RequestFocus in it.config }.config[SemanticsActions.RequestFocus].action!!()
        focus("Text")
        pass(100)
        assertTrue("Text" in focused(), "${focused()}")
        press(KeyEvent.KEYCODE_TAB)
        pass(400)
        assertFalse("Text" in focused(), "${focused()}")
        focus("Length")
        fun length() = (draft.actions[1] as Action.RecordAudio).seconds
        for ((key, seconds) in listOf(KeyEvent.KEYCODE_DPAD_RIGHT to 4, KeyEvent.KEYCODE_DPAD_RIGHT to 5, KeyEvent.KEYCODE_DPAD_LEFT to 4)) {
            press(key)
            pass(100)
            assertEquals(seconds, length())
        }
        I18n.set(app, AppLanguage.HEBREW)
        pass(400)
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        pass(100)
        assertEquals(3, length(), "from right to left")
        val slider = nodes().first { t("Length") in it.words() }
        slider.config[SemanticsActions.CustomActions].first { it.label == t("More") }.action()
        pass(100)
        assertEquals(4, length(), "a screen reader can go step by step, too")
        assertEquals(Action.CopyToClipboard("a"), draft.actions[0])
    }

    /** Only this one counts, whether Cuelet may see the paired devices or not. */
    @Test fun aChosenDeviceIsNamedWithoutPermission() {
        val car = Condition.BluetoothConnected(BtDevice("AA:BB:CC:DD:EE:FF", "My car"))
        start(Automation(name = "Car", trigger = Trigger.Manual, actions = listOf(Action.If(car, listOf(Action.Vibrate())))))
        tap("Car")
        assertTrue(shows("My car") && shows("Allow Nearby devices to pick from your paired devices."), "${read()}")
        model.editing!!.edit { copy(actions = listOf(Action.If(car.copy(device = null), listOf(Action.Vibrate())))) }
        pass(400)
        assertTrue(shows("Allow Nearby devices to pick a device. Until then, any device counts."), "${read()}")
    }

    /** Both designs have it. The next letter goes behind what was inserted, and a letter deleted from its name takes all of it. */
    private fun insertsADetail(classic: Boolean) {
        start(classic = classic)
        model.new(Trigger.Message())
        model.editing!!.run { unfold(add(listOf(0), Action.Speak("From "))) }
        pass(1_000)
        fun text() = (draft.actions.single() as Action.Speak).text
        val field = nodes().first { SemanticsActions.SetText in it.config && it.config.getOrNull(SemanticsProperties.EditableText)?.text == "From " }
        field.config[SemanticsActions.RequestFocus].action!!()
        pass(200)
        tap("Insert into Text to speak")
        assertTrue(shows("Sender") && shows("Message") && shows("Battery Level") && !shows("Network"), "${read()}")
        tap("Sender")
        assertEquals("From ${Detail.SENDER.mark}", text())
        val keyboard = assertNotNull(front.onCreateInputConnection(EditorInfo()), "the field has the focus")
        keyboard.commitText("!", 1)
        pass(200)
        assertEquals("From ${Detail.SENDER.mark}!", text())
        repeat(2) {
            keyboard.deleteSurroundingText(1, 0)
            pass(200)
        }
        assertEquals("From ", text())
    }

    @Test fun aDetailIsInsertedInTheClassicDesign() = insertsADetail(classic = true)
    @Test fun aDetailIsInsertedInTheNewDesign() = insertsADetail(classic = false)

    private val hour = 3_600_000L

    /** Invented events: a dentist in two hours, a piano lesson in four, and a day off that lasts all day. */
    private fun fillCalendars() {
        val now = System.currentTimeMillis()
        val tomorrow = LocalDate.now().plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        FakeCalendar.event(1, "Dentist", now + 2 * hour, now + 3 * hour)
        FakeCalendar.event(2, "Piano lesson", now + 4 * hour, now + 5 * hour, calendar = FakeCalendar.FAMILY)
        FakeCalendar.event(3, "Vacation", tomorrow, tomorrow + 24 * hour, allDay = true)
    }

    private fun next(title: String) = soon("$title comes next") { read().any { it.startsWith("Next: ") && it.endsWith(title) } }

    /** Someone answers Android's question, or changes something in its settings, and comes back. */
    private fun comeBack() {
        activity.windowFocusChanged(false)
        pass(100)
        activity.windowFocusChanged(true)
    }

    /** Whatever is chosen, the page says at once what would start it. */
    private fun choosesEvents(classic: Boolean) {
        FakeCalendar.install(allowed = false)
        fillCalendars()
        start(classic = classic)
        model.new(Trigger.Calendar())
        fun which() = (draft.trigger as Trigger.Calendar).which
        soon("the question for the permission") { shows("Allow Calendar to see which event comes next.") }
        FakeCalendar.allow(true)
        comeBack()
        next("Dentist")

        type("Title or place contains", "piano")
        next("Piano lesson")
        type("Title or place contains", "vacation")
        soon("why it doesn't count") { shows("“Vacation” lasts all day or is marked as free, so it doesn't count.") }
        tap("All-day and free events")
        next("Vacation")
        assertEquals(EventFilter("vacation", allDay = true), which())
        tap("All-day and free events")
        type("Title or place contains", "")
        assertEquals(EventFilter(), which())

        if (!classic) tap("Calendars")
        soon("the calendars") { shows("Family") && shows("Holidays") }
        tap("Family")
        assertEquals(listOf("Family"), which().calendars.map { it.name })
        if (!classic) tap("Done")
        next("Piano lesson")
        if (!classic) tap("Calendars")
        tap("Holidays")
        tap("Family")
        assertEquals(listOf("Holidays"), which().calendars.map { it.name })
        if (!classic) tap("Done")
        soon("nothing") { findsNothing() && !shows("All-day and free events") }

        FakeCalendar.broken = true
        comeBack()
        soon("that it can't look") { shows("Couldn't read the calendar") }
        assertEquals(listOf("Holidays"), which().calendars.map { it.name })
    }

    @Test fun eventsAreChosenInTheClassicDesign() = choosesEvents(classic = true)
    @Test fun eventsAreChosenInTheNewDesign() = choosesEvents(classic = false)

    /** “Is there a Vacation today?” is about a day that is marked so, which no event with hours is. */
    private fun asksTheCalendar(classic: Boolean) {
        FakeCalendar.install()
        fillCalendars()
        start(classic = classic)
        model.new(null)
        model.editing!!.run { unfold(add(listOf(0), Action.If(Condition.InCalendar(CalendarDay.TOMORROW), listOf(Action.Vibrate())))) }
        fun asked() = (draft.actions.single() as Action.If).condition as Condition.InCalendar
        fun says(title: String) = soon("$title is what it asks about") { read().any { it.endsWith(title) && (it.startsWith("Next: ") || it.startsWith("Tomorrow: ")) } }
        says("Dentist")
        type("Title or place contains", "Vacation")
        soon("the day") { shows("Tomorrow: Vacation") }
        assertEquals(EventFilter("Vacation", allDay = true), asked().which)
        type("Title or place contains", "")
        says("Dentist")
        assertEquals(Condition.InCalendar(CalendarDay.TOMORROW), asked())
        // From the first tap on it, the switch is the owner's.
        tap("All-day and free events")
        type("Title or place contains", "Vac")
        type("Title or place contains", "")
        assertEquals(EventFilter(allDay = true), asked().which)
        tap("All-day and free events")
        type("Title or place contains", "Vac")
        assertEquals(EventFilter("Vac"), asked().which)
    }

    @Test fun anIfAsksTheCalendarInTheClassicDesign() = asksTheCalendar(classic = true)
    @Test fun anIfAsksTheCalendarInTheNewDesign() = asksTheCalendar(classic = false)

    /** The line that says so also says where to look, and nothing else on the page says it once more. */
    private fun findsNothing() = read().filter { "Is one missing?" in it }.let { it.size == 1 && it.single().startsWith("Nothing in the next 7 days. ") }

    /** Someone goes to the calendar app while the list of calendars is open, and comes back. */
    @Test fun theOpenListSeesWhatWasChangedOutside() {
        FakeCalendar.install()
        start(classic = false)
        model.new(Trigger.Calendar())
        soon("the card") { findsNothing() }
        tap("Calendars")
        soon("the calendars") { shows("Family") && read().none { it.endsWith("Dentist") } }
        FakeCalendar.calendar(9, "Choir")
        soon("the new one, without leaving the page") { shows("Choir") }
        activity.pause()
        fillCalendars()
        activity.resume()
        next("Dentist")
    }

    private fun missesACalendar(classic: Boolean) {
        FakeCalendar.install()
        start(Automation(name = "Choir practice", trigger = Trigger.Calendar(which = EventFilter(calendars = listOf(CalendarRef(9, "Choir")))), actions = listOf(Action.Vibrate())), classic = classic)
        soon("what it needs") { read().any { "Calendar “Choir”" in it } }
    }

    @Test fun aLostCalendarIsMissedInTheClassicDesign() = missesACalendar(classic = true)
    @Test fun aLostCalendarIsMissedInTheNewDesign() = missesACalendar(classic = false)

    /** The next sync brings it, and the app is still open. */
    private fun findsTheCalendarAgain(classic: Boolean) {
        missesACalendar(classic)
        FakeCalendar.calendar(9, "Choir")
        soon("it is there again") { read().none { "Calendar “Choir”" in it } }
    }

    @Test fun aCalendarThatIsBackIsSeenInTheClassicDesign() = findsTheCalendarAgain(classic = true)
    @Test fun aCalendarThatIsBackIsSeenInTheNewDesign() = findsTheCalendarAgain(classic = false)

    /** The page says what the list means, also if it is the shortcut that this one runs that misses a calendar. */
    private fun saysWhichCalendarIsGone(classic: Boolean) {
        FakeCalendar.install()
        val choir = Condition.InCalendar(which = EventFilter(calendars = listOf(CalendarRef(9, "Choir"))))
        start(
            Automation(1, "Quiet choir", trigger = Trigger.Manual, actions = listOf(Action.If(choir, listOf(Action.Vibrate())))),
            Automation(2, "Runs it", trigger = Trigger.Manual, actions = listOf(Action.RunAutomation(1, "Quiet choir"))), classic = classic,
        )
        saved().forEach { a ->
            model.edit(a)
            soon("what ${a.name} lacks") { shows(if (classic) "Needs setup: Calendar “Choir”" else "“Choir” isn't on this phone.") }
            assertFalse(shows("Allow"), "there is nothing to allow")
            back()
            soon("the list") { model.editing == null }
        }
    }

    @Test fun thePageSaysWhichCalendarIsGoneInTheClassicDesign() = saysWhichCalendarIsGone(classic = true)
    @Test fun thePageSaysWhichCalendarIsGoneInTheNewDesign() = saysWhichCalendarIsGone(classic = false)

    private fun hasNoCalendars(classic: Boolean) {
        FakeCalendar.install()
        FakeCalendar.none()
        start(classic = classic)
        model.new(Trigger.Calendar())
        soon("where to look") { read().any { it.startsWith("There are no calendars on this phone.") } }
        assertEquals(1, read().count { "Is one missing?" in it }, "${read()}")
    }

    /** There are calendars, but the one with the events may not be among them. */
    private fun findsNoEvents(classic: Boolean) {
        FakeCalendar.install()
        start(classic = classic)
        model.new(Trigger.Calendar())
        soon("where to look") { findsNothing() }
        model.new(null)
        model.editing!!.run { unfold(add(listOf(0), Action.If(Condition.InCalendar(), listOf(Action.Vibrate())))) }
        soon("where an If looks") { findsNothing() }
    }

    @Test fun aPhoneWithoutEventsInTheClassicDesign() = findsNoEvents(classic = true)
    @Test fun aPhoneWithoutEventsInTheNewDesign() = findsNoEvents(classic = false)
    @Test fun aPhoneWithoutCalendarsInTheClassicDesign() = hasNoCalendars(classic = true)
    @Test fun aPhoneWithoutCalendarsInTheNewDesign() = hasNoCalendars(classic = false)
}
