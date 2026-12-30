package com.tuvin.pixelautomations

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.os.SystemClock
import android.provider.Settings
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.test.platform.app.InstrumentationRegistry
import com.tuvin.pixelautomations.editor.Screen
import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.Slot
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.ui.LateTaps
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The second of two quick taps, with touches on the app's own pages. */
class TapsTest : Touches() {
    /** A busy phone hears of it when the question has long been there. What counts is when the finger was there. */
    @Test fun aSecondTapThatIsHeardOfLaterDoesNotAnswerAQuestion() {
        shadowOf(app).grantPermissions(Manifest.permission.SEND_SMS)
        start(Action.SendSms("495", "hi", includeLocation = false))
        touch(onScreen("No. 5"))
        pass(800)
        val yes = onScreen("Run")
        touch(onScreen("Cancel"))
        pass(800)
        val down = SystemClock.uptimeMillis() + 180
        touch(yes)
        pass(700)
        val (x, y) = yes - panes().last().corner()
        for ((what, at) in listOf(MotionEvent.ACTION_DOWN to down, MotionEvent.ACTION_UP to down + 50)) {
            panes().last().view.dispatchTouchEvent(MotionEvent.obtain(down, at, what, x, y, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN })
        }
        pass(600)
        assertEquals(emptyList(), log())
        assertNotNull(find("It sends a message without asking again."), "it still asks")
    }

    /** It would send the message before anybody has read the question. */
    @Test fun aQuestionIsNotAnsweredByThePersonWhoOpenedIt() {
        shadowOf(app).grantPermissions(Manifest.permission.SEND_SMS)
        start(Action.SendSms("555123", "hi", includeLocation = false))
        touch(onScreen("No. 5"))
        pass(800)
        val yes = onScreen("Run")
        touch(onScreen("Cancel"))
        pass(800)
        assertEquals(1, panes().size, "the question is gone")

        twice(yes) // there is a card in that place
        assertNotNull(find("It sends a message without asking again."), "it still asks")
        assertEquals(emptyList(), log())
        touch(yes)
        until("it ran") { log().isNotEmpty() }
    }

    /** The first one closes the menu. */
    @Test fun aTapNextToAMenuRunsNothing() {
        start(Action.CopyToClipboard("a"))
        val beside = onScreen("No. 9")
        touch(onScreen("No. 6")) { until("the menu") { find("Rename") != null } }
        pass(600)
        twice(beside, pause = 180) // the menu has faded by then
        assertEquals(1, panes().size, "the menu is gone")
        assertEquals(emptyList(), log())
        touch(beside)
        until("it ran") { log().isNotEmpty() }
    }

    /** A finger that comes to scroll may be early, too. */
    @Test fun aLateTapIsIgnoredButTheListScrolls() {
        start(Action.CopyToClipboard("a"), count = 30)
        val card = onScreen("No. 21")
        LateTaps.ignore()
        drag(card, up = 480)
        assertTrue(onScreen("No. 21").y < card.y - 200, "it followed the finger")
        assertEquals(emptyList(), log())
    }

    /** A question or a sheet that has just come up takes no tap yet. But a wheel turns at once, and a list scrolls. */
    @Test fun aSwipeMayComeEarly() {
        start(Action.Vibrate())
        model.new(Trigger.TimeOfDay(7, 30))
        pass(800)
        touch(assertNotNull(words().firstOrNull { it.first.startsWith("7:30") }, "the time").second.center)
        pass(300)
        drag(onScreen("Hour"), up = 200)
        pass(1_000)
        touch(onScreen("Done"))
        pass(800)
        assertNotEquals(7, (model.editing!!.draft.trigger as Trigger.TimeOfDay).hour)

        for (pause in 200..350 step 50) { // before that it is still on its way up
            touch(onScreen("Search for actions"))
            pass(pause)
            drag(panes().first().view.let { Offset(it.width / 2f, it.height * 0.8f) }, up = 900)
            pass(1_000)
            assertEquals(2, panes().size, "the actions are still there after $pause ms")
            assertNull(find("Suggestions"), "and they have moved after $pause ms")
            back()
            assertEquals(1, panes().size, "and while they glide one Back is enough, after $pause ms")
        }
    }

    /** It neither folds a card again nor closes what the first one opened, as a tap next to it would. */
    @Test fun aSecondTapLeavesOpenWhatTheFirstOneOpened() {
        start(Action.CopyToClipboard("a"))
        touch(onScreen("Edit No. 7"))
        pass(800)
        twice(onScreen("Copy “a”"))
        assertNotNull(model.editing?.open, "the step")
        twice(onScreen("More"))
        assertNotNull(find("Duplicate"), "the menu")
        touch(onScreen("Rename"))
        pass(800)
        touch(onScreen("Close"))
        pass(800)
        touch(onScreen("Automation"))
        pass(400)
        twice(onScreen("New Automation"))
        pass(800)
        assertNotNull(find("Time of Day"), "the triggers")
        touch(onScreen("Cancel"))
        pass(800)
        assertEquals(1, panes().size)
        touch(onScreen("My Shortcuts"))
        pass(400)
        touch(onScreen("Settings"))
        pass(800)
        while (shadowOf(app).nextStartedActivity != null) continue
        drag(Offset(540f, 1800f), up = 900)
        pass(1_200)
        twice(onScreen("Export to a file…"))
        assertEquals(Intent.ACTION_CREATE_DOCUMENT, shadowOf(app).nextStartedActivity?.action)
        assertNull(shadowOf(app).nextStartedActivity, "only one")
    }

    /** Android takes two taps for a double tap up to 300 ms after the finger went up. */
    @Test fun aSlowerSecondTapUndoesNothing() {
        start(Action.CopyToClipboard("a"))
        twice(onScreen("No. 5"), pause = 270)
        until("it ran") { log().isNotEmpty() }
        pass(600)
        assertEquals(1, log().size, "it ran once")
        touch(onScreen("Select"))
        pass(400)
        twice(onScreen("Select All"), pause = 270)
        assertNotNull(find("Deselect All"), "all are selected")
        touch(onScreen("Done"))
        pass(400)

        model.new(Trigger.TimeOfDay(7, 30))
        pass(800)
        touch(assertNotNull(words().firstOrNull { it.first.startsWith("7:30") }, "the time").second.center)
        pass(800)
        twice(onScreen("Type the time"), pause = 270)
        assertEquals(2, panes().size, "the time can be typed")
    }

    /** What was tapped goes away, and something else comes to its place. That takes a moment, and some people tap slowly. */
    @Test fun aSlowSecondTapHitsNothingElse() {
        shadowOf(app).grantPermissions(Manifest.permission.SEND_SMS)
        start(Action.SendSms("555123", "hi", includeLocation = false), count = 16)
        touch(onScreen("No. 9"))
        pass(800)
        twice(onScreen("Cancel"), pause = 350)
        assertEquals(1, panes().size, "the card below doesn't ask")
        touch(onScreen("No. 12")) { until("the menu") { find("Rename") != null } }
        pass(600)
        twice(onScreen("Duplicate"), pause = 350)
        assertEquals(1, panes().size, "nor does this one")

        val off = Automation(id = 1, name = "Off", enabled = false, trigger = Trigger.Charger(true), actions = listOf(Action.Vibrate()), symbol = "bluetooth")
        model.edit(off)
        pass(800)
        val editing = assertNotNull(model.editing)
        twice(onScreen("Turned Off"), pause = 350)
        assertTrue(editing.draft.enabled)
        assertNull(editing.open, "the trigger stays folded")
        touch(onScreen("Choose Icon"))
        pass(800)
        repeat(6) { drag(onScreen("Symbol").copy(y = 2000f), up = 1500); pass(400) }
        twice(onScreen("Use the Trigger's Symbol"), pause = 350)
        assertNull(editing.draft.symbol, "no other one was chosen")
        twice(onScreen("Done"), pause = 350)
        assertNotNull(model.editing, "the editor stays open")
    }

    /** The switch of an automation is where the button was. */
    @Test fun undoTurnsNothingOff() {
        start(Action.Vibrate(), count = 20, trigger = Trigger.Charger(true))
        touch(onScreen("Automation"))
        pass(600)
        for (up in 0..200 step 50) {
            model.delete(listOf(model.automations.value!![10]))
            until("the bar") { find("Undo") != null }
            if (up > 0) drag(onScreen("No. 16"), up)
            pass(800)
            twice(onScreen("Undo"), pause = 350)
            until("it is back") { model.automations.value!!.size == 20 }
            val all = runBlocking { app.repo.all() }
            assertEquals(emptyList(), all.filterNot { it.enabled }.map { it.name }, "scrolled by $up")
        }
    }

    /** The words beside Undo lie over a card. */
    @Test fun theUndoBarRunsNothingBehindIt() {
        start(Action.CopyToClipboard("a"), count = 20)
        model.delete(listOf(model.automations.value!![10]))
        until("the bar") { find("Undo") != null }
        pass(800)
        touch(words().first { it.first.startsWith("Deleted ") }.second.center)
        pass(600)
        assertEquals(emptyList(), log())
        assertNull(model.editing)
        twice(onScreen("Undo"))
        until("it is back") { model.automations.value!!.size == 20 }
    }

    /** Android's Back goes by what is on the page now, not by what was there when it opened. */
    @Test fun backAsksAboutWhatIsMissingNow() {
        start(Action.Vibrate())
        model.edit(model.automations.value!!.first())
        pass(800)
        assertNotNull(model.editing).add(listOf(1), Action.RunAutomation(0, ""))
        pass(800)
        back()
        assertNotNull(find("Something is still missing"), "it asks: ${words().map { it.first }}")
        touch(onScreen("Keep Editing"))
        pass(800)
        assertNotNull(model.editing).undo()
        assertNotNull(model.editing).add(listOf(1), Action.SendSms("495", "hi", includeLocation = false))
        pass(800)
        back()
        assertNotNull(find("“No. 1” needs your OK"), "it asks: ${words().map { it.first }}")
        back()
        assertNotNull(model.editing).undo()
        pass(800)
        back()
        assertNull(model.editing, "nothing is missing any more: ${words().map { it.first }}")
        model.new(null)
        pass(800)
        assertNotNull(model.editing).add(listOf(0), Action.Vibrate())
        pass(800)
        back()
        assertNull(model.editing, "a new one is finished, too: ${words().map { it.first }}")
    }

    /** With too little room above and below, a menu covers what opened it. */
    @Test fun aMenuOnTopOfItsValueWaits() {
        start(Action.RunAutomation(3, "No. 3"), count = 17)
        model.edit(Automation(id = 99, trigger = Trigger.Manual, actions = List(5) { Action.Wait(it + 1) } + Action.RunAutomation(3, "No. 3")))
        pass(800)
        val editing = assertNotNull(model.editing)
        editing.unfold(5, null)
        pass(800)
        fun chosen() = (editing.draft.actions.last() as Action.RunAutomation).name
        val value = words().last { it.first == "No. 3" }.second
        twice(value.center, pause = 200)
        assertEquals("No. 3", chosen())
        val menu = panes().last()
        assertTrue(menu.isMenu && menu.corner().y < value.top && menu.corner().y + menu.view.height > value.bottom, "the menu covers it")
        touch(onScreen("No. 9"))
        assertEquals("No. 9", chosen())
    }

    /**
     * The row that gets the focus is filtered away at the same moment, and the field gets it back with a text that Compose
     * hasn't measured yet.
     */
    @Test fun aQuickTabWhileSearchingDoesNotCrash() {
        for (i in 1..3) {
            val main = ComponentName("a.b$i", "a.b$i.Main")
            shadowOf(app.packageManager).addActivityIfNotPresent(main)
            shadowOf(app.packageManager).addIntentFilterForActivity(main, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
        }
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        start(Action.Vibrate())
        model.new(Trigger.App())
        pass(800)
        touch(words().first { "Not set" in it.first }.second.center)
        until("the apps") { find("a.b1") != null }
        pass(800)
        val sheet = panes().last()
        val field = sheet.root.semanticsOwner.getAllSemanticsNodes(mergingEnabled = true).first { it.config.contains(SemanticsProperties.EditableText) }
        field.config[SemanticsActions.RequestFocus].action?.invoke()
        pass(400)
        assertNotNull((sheet.root as View).onCreateInputConnection(EditorInfo()), "the field has the focus").commitText("zz", 1)
        press(KeyEvent.KEYCODE_TAB)
        pass(400)
        assertNotNull(find("No match for “zz”."))
    }

    /** Compose would write it into a text that may have several lines, and closing the page saves that. */
    @Test fun tabLeadsOnFromALongText() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        start(Action.CopyToClipboard("a"))
        touch(onScreen("Edit No. 10"))
        pass(800)
        model.editing!!.unfold(0, Slot.TEXT)
        pass(800)
        fun typing() = panes().last().root.semanticsOwner.getAllSemanticsNodes(mergingEnabled = true)
            .any { SemanticsProperties.EditableText in it.config && it.config.getOrNull(SemanticsProperties.Focused) == true }
        assertTrue(typing(), "the text has the focus")
        press(KeyEvent.KEYCODE_TAB)
        pass(400)
        assertFalse(typing())
        assertFalse(model.editing!!.kept.changed)
    }

    /** A page may end with a text, and it only scrolls to where the focus is. */
    @Config(qualifiers = "w412dp-h420dp-420dpi")
    @Test fun aKeyboardGetsToTheEndOfAPage() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        start(Action.Vibrate())
        val ends = listOf(Screen.SETTINGS to "Version ", Screen.CONNECTIONS to "Not running. ", Screen.TUTORIAL to "A shortcut does ", Screen.ALIVE to "“Force stop” ")
        for ((page, end) in ends) {
            model.open(page)
            pass(800)
            panes().last().view.requestFocus()
            fun there() = panes().last().root.semanticsOwner.getAllSemanticsNodes(mergingEnabled = true).any { node ->
                node.config.getOrNull(SemanticsProperties.Focused) == true && node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text.startsWith(end) }
            }
            for (i in 1..40) if (!there()) { press(KeyEvent.KEYCODE_TAB); pass(400) }
            assertTrue(there(), "$page. On the screen: ${words()}")
            model.close(page)
            pass(800)
        }
    }

    /** What is typed next would land in the middle of it. */
    @Test fun theCursorIsBehindATextThatCameFromOutside() {
        start(Action.SendSms("495", "hi", includeLocation = false))
        touch(onScreen("Edit No. 10"))
        pass(800)
        val editing = assertNotNull(model.editing)
        editing.unfold(0, Slot.PHONE)
        pass(800)
        val keyboard = assertNotNull(panes().last().root.let { (it as View).onCreateInputConnection(EditorInfo()) }, "a field has the focus")
        fun to() = (editing.draft.actions.single() as Action.SendSms).to
        keyboard.setSelection(2, 2)
        keyboard.commitText("1", 1)
        pass(100)
        assertEquals("4915", to(), "typed in the middle")
        keyboard.commitText("2", 1)
        pass(100)
        assertEquals("49125", to(), "and it stays there")
        editing.change(0, Action.SendSms("+15555550123", "hi", includeLocation = false)) // from the contacts
        pass(100)
        keyboard.commitText("8", 1)
        pass(100)
        assertEquals("+155555501238", to())
    }

    /** What opens is there at once if the phone's animations are switched off, and the second tap would change something in it. */
    @Test fun aSecondTapChangesNothingOnWhatHasOpened() {
        val action = Action.If(then = listOf(Action.Vibrate()))
        start(action, moving = false)
        for (i in 10 downTo 5) {
            val name = "No. $i"
            twice(onScreen("Edit $name"))
            val editing = assertNotNull(model.editing, "$name is open")
            fun check(what: String) = assertEquals(name to listOf<Action>(action), editing.draft.name to editing.draft.actions, what)
            check("the page")
            assertNull(editing.open, "$name: no step is unfolded")
            twice(onScreen("Add Action")) // in the middle of the page
            check("the actions")
            twice(onScreen("Flow"))
            check("the group of actions")
            twice(onScreen("Cancel"))
            check("the page again")
            twice(onScreen("Show Notification")) // a suggestion, and the next one takes its place
            assertEquals(2, editing.draft.actions.size)
            touch(onScreen("Undo"))
            pass(400)
            twice(onScreen("Close"))
            assertNull(model.editing, "and no new shortcut is open")
        }
    }
}
