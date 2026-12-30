package com.tuvin.pixelautomations

import android.app.AlarmManager
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.pm.ActivityInfo
import android.os.Looper
import androidx.compose.runtime.snapshots.Snapshot
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.tuvin.pixelautomations.editor.AppViewModel
import com.tuvin.pixelautomations.editor.Editing
import com.tuvin.pixelautomations.editor.Line
import com.tuvin.pixelautomations.editor.RunState
import com.tuvin.pixelautomations.editor.Screen
import com.tuvin.pixelautomations.editor.look
import com.tuvin.pixelautomations.engine.Engine
import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.model.AppRef
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.AutomationJson
import com.tuvin.pixelautomations.model.Place
import com.tuvin.pixelautomations.model.Slot
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.setup.I18n
import com.tuvin.pixelautomations.setup.bare
import com.tuvin.pixelautomations.ui.Hue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** What happens to an automation between the list, the editor and the phone's memory. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = App::class)
class AppViewModelTest {
    private val app: App = ApplicationProvider.getApplicationContext()
    private val file = File(app.noBackupFilesDir, "draft.json")

    private suspend fun until(what: String, check: suspend () -> Boolean) = withTimeoutOrNull(5_000) {
        while (!check()) {
            shadowOf(Looper.getMainLooper()).idle()
            delay(10)
        }
    } ?: throw AssertionError("never: $what")

    /** Opens the app with [saved], what Android kept of its pages. [new]: for the first time. */
    private fun open(saved: SavedStateHandle = SavedStateHandle(), new: Boolean = false, test: suspend (AppViewModel) -> Unit) = runBlocking {
        app.getSharedPreferences("settings", 0).edit().putBoolean("greeted", !new).commit()
        val model = AppViewModel(app, saved)
        val list = launch(Dispatchers.Default) { model.automations.collect {} } // as the page with the list does
        until("the list is read") { model.automations.value != null }
        test(model)
        list.cancel()
    }

    private fun AppViewModel.type(name: String) = editing!!.edit { copy(name = name) }
    private fun AppViewModel.names() = automations.value.orEmpty().map { it.title }
    private val morning = Automation(name = "Morning", trigger = Trigger.TimeOfDay(7, 0), actions = listOf(Action.Vibrate()))
    private fun alarms() = shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms.size

    /** Its trigger runs it again, and that works: the mark of the failure before would be wrong then. */
    @Test fun anOldFailureGoesWithTheNextRun() = open { model ->
        model.runNow(morning.copy(id = 5, actions = listOf(Action.CapturePhoto()))) // without the permission
        until("it failed") { model.runs[5] == RunState.FAILED }
        val again = Engine.launchRun(app, 5) { delay(300) }
        until("the page has seen it run") { model.runs[5] == RunState.RUNNING && true.also { Snapshot.sendApplyNotifications() } }
        until("it is over") { again.isCompleted && 5L !in Engine.runs }
        assertEquals(null, model.runs[5])

        model.runNow(morning.copy(id = 5, actions = listOf(Action.CapturePhoto())))
        until("it failed again") { model.runs[5] == RunState.FAILED }
        Engine.launchRun(app, 5) {}.join() // over before the page could look
        until("it is over") { 5L !in Engine.runs }
        assertEquals(null, model.runs[5])
    }

    /** Android ends an app behind your back whenever it needs the memory. */
    @Test fun aDraftSurvivesTheEndOfTheApp() {
        open { model ->
            model.new(Trigger.Arrive(Place.NONE))
            assertEquals(Editing.TRIGGER, model.editing!!.open, "unfolded, because the place is missing")
            assertTrue(model.editing!!.ready!!.at(Slot.PLACE) != null)
            model.type("Home")
            model.keepNow()
        }
        open { model ->
            assertEquals("Home", model.editing!!.draft.name)
            assertEquals(listOf(Screen.EDITOR), model.screens)
            model.discardDraft()
            until("the file is gone") { !file.exists() }
        }
        open { assertEquals(null, it.editing) }
    }

    /** The phone's storage is full, for example. Then the draft is only in the editor, but the app goes on. */
    @Test fun aDraftThatCannotBeKeptEndsNothing() = open { model ->
        app.noBackupFilesDir.run { deleteRecursively(); writeText("") }
        try {
            model.new()
            model.type("Evening")
            model.keepNow()
            assertEquals("Evening", model.editing!!.draft.name)
        } finally {
            app.noBackupFilesDir.delete()
        }
        model.saveDraft()
        until("it is saved") { "Evening" in model.names() }
    }

    @Test fun onlyAChangedDraftOpensByItself() {
        val id = runBlocking { app.repo.save(morning) }
        open { model ->
            model.edit(model.automations.value!!.single())
            model.keepNow()
        }
        open { model ->
            assertEquals(null, model.editing, "nothing was changed")
            assertEquals(emptyList(), model.screens)
        }
        // Unless its page was still open: then Android brings all of it back.
        open(SavedStateHandle(mapOf("screens" to "EDITOR", "tab" to 1))) { model ->
            assertEquals(id, model.editing!!.draft.id)
            assertEquals(1, model.tab)
        }
        file.writeText("{ half a fi")
        open { assertEquals(null, it.editing) }
    }

    @Test fun savingPutsItIntoTheListAndSetsItsAlarm() = open { model ->
        model.new(morning.trigger)
        model.editing!!.add(listOf(0), Action.Vibrate())
        model.type("  Morning ")
        model.saveDraft()
        assertEquals(null, model.editing)
        until("it is in the list") { model.names() == listOf("Morning") }
        assertEquals(model.automations.value!!.single().id, model.fresh)
        assertEquals(Hue.BLUE.name, model.automations.value!!.single().color)
        until("its alarm is set") { alarms() == 1 }
        until("the draft is gone") { !file.exists() }
        model.new()
        assertEquals(Hue.GREEN.name, model.editing!!.draft.color, "the next colour")
    }

    /** Its page was open while it ran and turned itself off. Whoever saves that page didn't ask for it to be on again. */
    @Test fun savingDoesNotTurnItOnAgain() = open { model ->
        val id = app.repo.save(morning.copy(once = true))
        until("it is there") { model.names().size == 1 }
        model.edit(model.automations.value!!.single())
        app.repo.change(id) { it.copy(enabled = false) }
        model.type("Evening")
        model.saveDraft()
        until("it is saved") { model.names() == listOf("Evening") }
        assertFalse(model.automations.value!!.single().enabled)
        model.edit(model.automations.value!!.single())
        model.editing!!.edit { copy(enabled = true) }
        model.saveDraft()
        until("the switch in the editor counts") { model.automations.value!!.single().enabled }
    }

    @Test fun aCopyDoesNotRunByItself() = open { model ->
        val names = listOf("Morning", "Light", "Morning 2", "Light 2")
        app.repo.save(morning)
        app.repo.save(morning.copy(name = "Light", trigger = Trigger.Manual))
        until("both are there") { model.names().size == 2 }
        val (first, second) = model.automations.value!!
        model.duplicate(listOf(first, second))
        until("their copies are there") { model.names() == names }
        val copies = model.automations.value!!.drop(2)
        assertEquals(listOf(false, true), copies.map { it.enabled }, "a shortcut only runs when it is tapped")
        assertEquals(listOf(first.look.hue, second.look.hue), copies.map { it.look.hue })
        assertEquals(first.copy(id = copies[0].id, name = "Morning 2", enabled = false, color = first.look.hue.name), copies[0])
    }

    /** “At 07:00, daily 2” would stay the name of the copy when it runs at another time. */
    @Test fun aCopyWithoutANameGetsNone() = open { model ->
        app.repo.save(morning.copy(name = ""))
        until("it is there") { model.names().size == 1 }
        model.duplicate(model.automations.value!!)
        until("so is its copy") { model.names().size == 2 }
        assertEquals("", model.automations.value!![1].name)
    }

    @Test fun deletingCanBeUndone() = open { model ->
        val id = app.repo.save(morning)
        app.repo.save(morning.copy(name = "Runs it", trigger = Trigger.Manual, actions = listOf(Action.RunAutomation(id, "Morning"))))
        until("both are there") { model.names().size == 2 }
        model.refresh()
        until("the alarm is set") { alarms() == 1 }
        val before = model.automations.value!!
        model.delete(listOf(before[0]))
        until("it is gone") { model.deleted.isNotEmpty() && model.names() == listOf("Runs it") && alarms() == 0 }
        model.undoDelete()
        until("it is back") { model.automations.value == before && alarms() == 1 }
        assertEquals(emptyList(), model.deleted)
        model.undoDelete() // a second tap finds nothing to do
        assertEquals(before, model.automations.value)
    }

    /** The bar with Undo speaks of all that were deleted since it came up. */
    @Test fun undoBringsBackTheOneBeforeToo() = open { model ->
        listOf("One", "Two", "Three").forEach { app.repo.save(morning.copy(name = it)) }
        until("all are there") { model.names().size == 3 }
        val before = model.automations.value!!
        model.delete(listOf(before[0]))
        model.delete(listOf(before[2]))
        until("two are gone") { model.names() == listOf("Two") && model.deleted.size == 2 }
        model.undoDelete()
        until("both are back") { model.automations.value == before }
    }

    private suspend fun results() = app.repo.log.first().map { it.result }

    /** What was started from a draft belongs to the automation that it becomes. */
    @Test fun aRunGoesOnUnderTheNewNumber() = open { model ->
        suspend fun begin(text: String) {
            model.new()
            model.editing!!.edit { copy(actions = listOf(Action.CopyToClipboard(text), Action.Wait(3_600))) }
            model.runNow(model.editing!!.draft.build())
            assertEquals(mapOf(0L to RunState.RUNNING), model.runs.toMap())
            until("“$text” is on its way") { app.getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text == text }
        }
        begin("Saved")
        model.saveDraft()
        until("it is in the list") { model.names().size == 1 && 0L !in model.runs }
        assertEquals(mapOf(model.automations.value!!.single().id to RunState.RUNNING), model.runs.toMap())
        model.delete(model.automations.value!!)
        until("its run is over") { results() == listOf("Stopped after 1 action") }
        assertEquals(emptyMap(), model.runs.toMap())
        begin("Thrown away")
        model.discardDraft()
        until("nothing goes on without its page") { results().size == 2 }
        assertEquals(emptyMap(), model.runs.toMap())
    }

    /** Its page keeps what it shows, such as how far it is scrolled, under this number. */
    @Test fun theEditorKeepsItsNumberWhenAndroidEndsTheApp() {
        val saved = SavedStateHandle()
        var number = 0
        open(saved) { model ->
            model.new()
            model.type("Half done")
            model.keepNow()
            number = model.number
        }
        open(SavedStateHandle(saved.keys().associateWith { saved.get<Any>(it) })) { model ->
            assertEquals("Half done", model.editing!!.draft.name)
            assertEquals(number, model.number)
            model.discardDraft()
            model.new()
            assertEquals(number + 1, model.number)
        }
    }

    /** Android may end the app while the contacts are open. The one that is picked goes to the step with the number that asked for it. */
    @Test fun theStepsKeepTheirNumbersWhenAndroidEndsTheApp() {
        fun AppViewModel.numbers() = editing!!.lines.filterIsInstance<Line.Step>().map { it.id }
        open { model ->
            model.new()
            repeat(2) { model.editing!!.add(listOf(it), Action.SendSms("$it")) }
            model.editing!!.add(listOf(1), Action.SendSms())
            assertEquals(listOf(0, 2, 1), model.numbers())
            model.keepNow()
        }
        open { model ->
            assertEquals(listOf(0, 2, 1), model.numbers())
            assertEquals(3, model.editing!!.add(listOf(0), Action.Vibrate()), "a new one has a number of its own")
        }
    }

    @Test fun turningOnOneThatLacksSomethingOpensIt() = open { model ->
        app.repo.save(morning.copy(enabled = false, actions = listOf(Action.ShowNotification(""))))
        app.repo.save(morning.copy(enabled = false))
        until("both are there") { model.names().size == 2 }
        val (lacks, fine) = model.automations.value!!
        model.save(fine.copy(enabled = true))
        until("it is on") { model.automations.value!![1].enabled }
        assertEquals(null, model.editing)
        model.save(lacks.copy(enabled = true))
        assertTrue(model.editing!!.strict, "what is missing is marked")
        assertTrue(model.editing!!.draft.enabled && model.editing!!.kept.changed)
        assertFalse(model.automations.value!![0].enabled, "it stays off until it is finished")
    }

    /** One that was saved although something was missing: its card leads there, instead of to a run that has to fail. */
    @Test fun runningOneThatLacksSomethingOpensIt() = open { model ->
        app.repo.save(Automation(name = "Half", trigger = Trigger.Manual, actions = listOf(Action.Vibrate(), Action.OpenApp(AppRef("", "")))))
        app.repo.save(morning.copy(trigger = Trigger.App(emptyList()), enabled = false))
        until("both are there") { model.names().size == 2 }
        val (half, noApp) = model.automations.value!!
        assertFalse(model.finish(noApp), "its steps can be tried while the trigger lacks something")
        assertEquals(null, model.editing)
        assertTrue(model.finish(half))
        val editing = model.editing!!
        assertTrue(editing.strict, "what is missing is marked")
        assertEquals(editing.idOf(listOf(1)), editing.open)
        assertEquals(editing.open, editing.goal?.id, "and comes into sight")
        assertFalse(editing.kept.changed)
    }

    /** A second copy of the app, over the first, once made it freeze. */
    @Test fun theAppIsOnlyOpenOnce() {
        val info = app.packageManager.getActivityInfo(ComponentName(app, MainActivity::class.java), 0)
        assertEquals(ActivityInfo.LAUNCH_SINGLE_TASK, info.launchMode)
    }

    /** One that is shared before it was ever saved has the number 0, and so has a step with nothing chosen. */
    @Test fun anImportedDraftDoesNotRunItself() = open { model ->
        val drafts = listOf("One", "Two").map { Automation(0, it, trigger = Trigger.Manual, actions = listOf(Action.RunAutomation(0, ""))) }
        assertEquals(2, model.importJson(AutomationJson.encodeAll(drafts)))
        until("they are there") { model.names() == listOf("One", "Two") }
        assertEquals(drafts.flatMap { it.actions }, model.automations.value!!.flatMap { it.actions })
    }

    @Test fun importedOnesRunEachOther() = open { model ->
        val id = app.repo.save(morning)
        app.repo.save(morning.copy(name = "Runs it", trigger = Trigger.Manual, actions = listOf(Action.If(then = listOf(Action.RunAutomation(id, "Morning"))))))
        assertEquals(2, model.importJson(model.exportJson()))
        until("all four are there") { model.names() == listOf("Morning", "Runs it", "Morning", "Runs it") }
        val (_, _, copy, runs) = model.automations.value!!
        assertNotEquals(id, copy.id)
        assertEquals(copy.id, ((runs.actions[0] as Action.If).then[0] as Action.RunAutomation).automationId)
    }

    /** One that isn't in the file is known by its number and its name. Without a name of its own, that comes from the one that it runs. */
    @Test fun anImportedOneFindsWhatItRuns() = open { model ->
        suspend fun runs(id: Long, called: String, name: String = "") =
            app.repo.save(Automation(name = name, trigger = Trigger.Manual, actions = listOf(Action.RunAutomation(id, called))))
        val first = app.repo.save(morning)
        val second = runs(first, "Morning")
        val third = runs(second, "Run “Morning”")
        runs(second, "Run “Morning”", "Evening")
        runs(third, "Run “Run “Morning””", "Night")
        until("all are there") { model.names().size == 5 }
        fun shared() = AutomationJson.encodeAll(model.automations.value!!.takeLast(2))
        suspend fun imported(file: String): List<Long> {
            val before = model.names().size
            model.importJson(file)
            until("the copies are there") { model.names().size == before + 2 }
            return model.automations.value!!.takeLast(2).map { (it.actions.single() as Action.RunAutomation).automationId }
        }
        val old = shared()
        assertEquals(listOf(second, third), imported(old))
        app.repo.save(morning.copy(id = first, name = "Early"))
        until("it has another name") { "Early" in model.names() }
        assertEquals(listOf(second, third), imported(shared()))
        assertEquals(listOf(second, third), imported(old), "the file is older than the name")
    }

    /** One without a name is called by its trigger, in the language that the app has now. */
    @Test fun namesInStepsFollowTheLanguage() = open { model ->
        val nameless = morning.copy(name = "")
        val id = app.repo.save(nameless)
        app.repo.save(morning.copy(name = "Runs it", trigger = Trigger.Manual, actions = listOf(Action.RunAutomation(id, "?"))))
        fun name() = (model.automations.value?.getOrNull(1)?.actions?.single() as? Action.RunAutomation)?.name
        suspend fun follows(language: String): String {
            until("it has its $language name") {
                Snapshot.sendApplyNotifications() // as Compose does while a page is there
                name() == nameless.title.bare()
            }
            return name()!!
        }
        val english = follows("English")
        try {
            I18n.useForTest(true)
            assertNotEquals(english, follows("Hebrew"))
        } finally {
            I18n.useForTest(false)
        }
    }

    /** What an automation is called now, not when it was picked. */
    @Test fun aRenamedAutomationIsRenamedWhereItIsRun() = open { model ->
        val id = app.repo.save(morning)
        app.repo.save(morning.copy(name = "", trigger = Trigger.Manual, actions = listOf(Action.RunAutomation(id, "Morning"))))
        app.repo.save(morning.copy(id = id, name = "Early"))
        until("the new name shows") { model.automations.value?.getOrNull(1)?.actions == listOf<Action>(Action.RunAutomation(id, "Early")) }
    }

    @Test fun theTutorialComesOnlyWhereNothingIsThere() {
        fun greeted() = app.getSharedPreferences("settings", 0).getBoolean("greeted", false)
        open(new = true) { model ->
            assertEquals(listOf(Screen.TUTORIAL), model.screens)
            assertFalse(greeted(), "it isn't through yet")
            model.close(Screen.TUTORIAL)
            assertTrue(greeted())
        }
        // A draft that was left is more important.
        open(new = true) { model ->
            model.close(Screen.TUTORIAL)
            model.new()
            model.type("Half")
            model.keepNow()
        }
        open(new = true) { assertEquals(listOf(Screen.EDITOR), it.screens) }
        file.delete()
        runBlocking { app.repo.save(morning) }
        open(new = true) { model ->
            assertEquals(emptyList(), model.screens)
            assertTrue(greeted(), "nor will it come once all are deleted")
        }
    }

    @Test fun aSecondTapOnBackClosesNoSecondPage() = open { model ->
        model.open(Screen.SETTINGS)
        model.open(Screen.CONNECTIONS)
        model.open(Screen.CONNECTIONS)
        model.close(Screen.SETTINGS)
        assertEquals(listOf(Screen.SETTINGS, Screen.CONNECTIONS), model.screens)
        model.close(Screen.CONNECTIONS)
        model.close(Screen.CONNECTIONS)
        assertEquals(listOf(Screen.SETTINGS), model.screens)
        model.new()
        assertFalse(model.editing!!.canUndo)
    }
}
