package com.tuvin.pixelautomations

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.tuvin.pixelautomations.editor.AppViewModel
import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.Slot
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.ui.LateTaps
import kotlin.test.assertNotEquals
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The second of two quick taps, with touches on the app's own pages. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = App::class, qualifiers = "w412dp-h915dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TapsTest {
    private val app: App = ApplicationProvider.getApplicationContext()
    private lateinit var activity: ActivityController<MainActivity>
    private var crash: Throwable? = null

    /** A window of the app: the page, or a question, a menu or a sheet over it. */
    private class Pane(val view: View, val root: RootForTest, val place: WindowManager.LayoutParams) {
        val isMenu = view.javaClass.simpleName == "PopupLayout"
    }

    private fun rootIn(view: View): RootForTest? =
        view as? RootForTest ?: (view as? ViewGroup)?.let { group -> (0 until group.childCount).firstNotNullOfOrNull { rootIn(group.getChildAt(it)) } }

    /** From the lowest to the one on top. Android tells nobody but itself what it shows. */
    private fun panes(): List<Pane> {
        val android = Class.forName("android.view.WindowManagerGlobal").getMethod("getInstance").invoke(null)!!
        fun list(name: String) = (android.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(android) as List<*>).toList()
        return list("mViews").zip(list("mParams")).mapNotNull { (view, place) ->
            rootIn(view as View)?.let { Pane(view, it, place as WindowManager.LayoutParams) }
        }
    }

    /** Lets time go by, frame by frame. Nothing is drawn here, so what changed has to be measured by hand. */
    @OptIn(ExperimentalComposeUiApi::class)
    private fun pass(ms: Int) = repeat(ms / 8) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(8))
        panes().forEach { it.root.measureAndLayoutForTest() }
    }

    private fun until(what: String, check: () -> Boolean) {
        repeat(500) {
            if (check()) return
            Thread.sleep(5)
            pass(16)
        }
        throw AssertionError("never: $what. On the screen: ${panes().size} ${words()}")
    }

    /** What stands in the window on top, as text or as what a screen reader says, and where. */
    private fun words(): List<Pair<String, Rect>> = panes().lastOrNull()?.let { pane ->
        pane.root.semanticsOwner.getAllSemanticsNodes(mergingEnabled = false).flatMap { node ->
            val said = node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
            said.map { it to if (pane.isMenu) node.boundsInRoot else node.boundsInWindow }
        }
    }.orEmpty()

    private fun find(words: String): Rect? = words().firstOrNull { it.first == words }?.second

    /** Android puts a menu where the app wants it, and anything else in the middle. */
    private fun Pane.corner() = if (isMenu) Offset(place.x.toFloat(), place.y.toFloat())
    else panes().first().view.let { Offset((it.width - view.width) / 2f, (it.height - view.height) / 2f) }

    private fun onScreen(words: String): Offset = assertNotNull(find(words), "“$words” isn't there. On the screen: ${words().map { it.first }}").center + panes().last().corner()

    /** A finger on the screen [until] something is the case, or for a moment. */
    private fun touch(at: Offset, until: () -> Unit = { pass(56) }) {
        val pane = panes().last()
        val (x, y) = at - pane.corner()
        val start = SystemClock.uptimeMillis()
        fun send(what: Int) = pane.view.dispatchTouchEvent(
            MotionEvent.obtain(start, SystemClock.uptimeMillis(), what, x, y, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN },
        )
        send(MotionEvent.ACTION_DOWN)
        until()
        send(MotionEvent.ACTION_UP)
    }

    private fun drag(from: Offset, up: Int) {
        val pane = panes().last()
        val (x, y) = from - pane.corner()
        val start = SystemClock.uptimeMillis()
        for (i in 0..12) {
            val what = if (i == 0) MotionEvent.ACTION_DOWN else if (i == 12) MotionEvent.ACTION_UP else MotionEvent.ACTION_MOVE
            pane.view.dispatchTouchEvent(MotionEvent.obtain(start, SystemClock.uptimeMillis(), what, x, y - up * i / 12f, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN })
            pass(16)
        }
    }

    private fun twice(at: Offset, pause: Int = 120) {
        touch(at)
        pass(pause)
        touch(at)
        pass(600)
    }

    private fun log() = runBlocking { app.repo.log.first() }.map { it.name }
    private val model get() = ViewModelProvider(activity.get())[AppViewModel::class.java]

    /** The app with [count] shortcuts that do [action], the last one first. */
    private fun start(action: Action, moving: Boolean = true, count: Int = 10, trigger: Trigger = Trigger.Manual) {
        // Compose tells nobody else about it.
        Thread.currentThread().uncaughtExceptionHandler = Thread.UncaughtExceptionHandler { _, e -> crash = e }
        runBlocking { for (i in 1..count) app.repo.save(Automation(name = "No. $i", trigger = trigger, actions = listOf(action))) }
        Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, if (moving) 1f else 0f)
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        activity = Robolectric.buildActivity(MainActivity::class.java).setup()
        until("the page") { panes().isNotEmpty() }
        activity.windowFocusChanged(true)
        until("the list") { find("No. $count") != null }
        pass(600)
        while (LateTaps.ignored) pass(80) // it outlives a test, whose clock starts again
    }

    @After fun close() {
        activity.pause().stop().destroy()
        pass(48) // or the next test waits for a frame that Compose has asked for here
        InstrumentationRegistry.getInstrumentation().setInTouchMode(true)
        crash?.let { throw AssertionError("the page crashed", it) }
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
            touch(onScreen("Cancel"))
            pass(800)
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
        for (what in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) sheet.view.dispatchKeyEvent(KeyEvent(what, KeyEvent.KEYCODE_TAB))
        pass(400)
        assertNotNull(find("No match for “zz”."))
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
