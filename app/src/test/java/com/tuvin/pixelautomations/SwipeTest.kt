package com.tuvin.pixelautomations

import android.os.SystemClock
import android.view.MotionEvent
import android.view.inputmethod.EditorInfo
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.setup.I18n
import com.tuvin.pixelautomations.ui.TabSwipes
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A finger that goes to the side leads to the next tab. */
class SwipeTest : Touches() {
    @After fun reset() {
        TabSwipes.set(app, true)
        I18n.useForTest(false)
    }

    private val card = Offset(300f, 1400f)

    /** A finger goes this many pixels to the [left], and the pages come to rest if they get the time. */
    private fun swipe(left: Int, up: Int = 0, steps: Int = 12, rest: Int = 800) {
        drag(Offset(if (left > 0) 900f else 180f, 1400f), up, left, steps)
        pass(rest)
    }

    @Test fun aSwipeLeadsToTheNextTab() {
        start(Action.CopyToClipboard("a"), trigger = Trigger.Charger(true))
        for (steps in listOf(6, 12, 60)) { // a flick, a swipe, a slow pull
            swipe(700, steps = steps)
            assertEquals(1, model.tab, "$steps steps")
            assertNull(find("All Shortcuts"), "the page before has gone")
            swipe(700, steps = steps)
            assertEquals(2, model.tab)
            swipe(700, steps = steps)
            assertEquals(3, model.tab)
            swipe(700, steps = steps) // there is nothing beyond it
            assertEquals(3, model.tab)
            repeat(4) { swipe(-700, steps = steps) }
            assertEquals(0, model.tab)
            assertEquals(0f, find("All Shortcuts")!!.left - 42f, "in its place")
        }
        assertEquals(emptyList(), log(), "nothing ran")
    }

    @Test fun aShortPullComesBack() {
        start(Action.CopyToClipboard("a"))
        swipe(400, steps = 60)
        assertEquals(0, model.tab)
        assertEquals(42f, find("All Shortcuts")!!.left)
        drag(Offset(900f, 1400f), left = 600, steps = 60, back = 250) // far enough, but then flicked back
        pass(800)
        assertEquals(0, model.tab)
        swipe(150, steps = 5) // but a flick of this length counts
        assertEquals(1, model.tab)
    }

    /** Pulled a little and flicked back, but let go before the finger is where it began: that leads no page further back. */
    @Test fun aChangeOfMindStaysHere() {
        start(Action.CopyToClipboard("a"))
        touch(onScreen("Automation"))
        pass(800)
        drag(Offset(900f, 1400f), left = 600, back = 550)
        pass(800)
        assertEquals(1, model.tab)
    }

    @Test fun aListStillScrollsUpAndDown() {
        start(Action.CopyToClipboard("a"), count = 30)
        val before = find("No. 21")!!.top
        swipe(200, up = 500)
        assertEquals(0, model.tab)
        assertTrue(find("No. 21")!!.top < before - 300)
    }

    @Test fun aFlickCountsOnABusyPhoneToo() {
        start(Action.CopyToClipboard("a"))
        for (way in listOf(500, 500, -500, -500)) {
            val before = model.tab
            drag(Offset(if (way > 0) 900f else 180f, 1400f), left = way, steps = 5, atOnce = true)
            pass(800)
            assertEquals(before + way / 500, model.tab)
        }
    }

    /** Pulled on by a second finger before the first one lets go, a page can come further than one finger brings it. */
    @Test fun twoFingersInTurnGoOn() {
        start(Action.CopyToClipboard("a"))
        val begin = SystemClock.uptimeMillis()
        fun one(x: Float) = 0 to Offset(x, 1400f)
        fun two(x: Float) = 1 to Offset(x, 1500f)
        hands(MotionEvent.ACTION_DOWN, one(1000f), start = begin)
        for (i in 1..12) { pass(16); hands(MotionEvent.ACTION_MOVE, one(1000f - 75 * i), start = begin) }
        pass(16)
        hands(MotionEvent.ACTION_POINTER_DOWN, one(100f), two(900f), which = 1, start = begin)
        pass(16)
        hands(MotionEvent.ACTION_POINTER_UP, one(100f), two(900f), which = 0, start = begin)
        for (i in 1..12) { pass(16); hands(MotionEvent.ACTION_MOVE, two(900f - 60 * i), start = begin) }
        hands(MotionEvent.ACTION_UP, two(180f), start = begin)
        pass(800)
        assertEquals(2, model.tab)
    }

    /** One finger holds the pages between two tabs. What a second one hits there would be gone the next moment. */
    @Test fun aSecondFingerDoesNothingOnThePageThatLeaves() {
        start(Action.CopyToClipboard("a"))
        val select = onScreen("Select")
        val begin = SystemClock.uptimeMillis()
        fun one(x: Float) = 0 to Offset(x, 1400f)
        hands(MotionEvent.ACTION_DOWN, one(900f), start = begin)
        for (i in 1..40) { pass(16); hands(MotionEvent.ACTION_MOVE, one(900f - 16 * i), start = begin) }
        assertEquals(1, model.tab)
        val two = 1 to select - Offset(640f, 0f)
        assertTrue(two.second.x > 0, "it can still be seen")
        hands(MotionEvent.ACTION_POINTER_DOWN, one(260f), two, which = 1, start = begin)
        pass(56)
        hands(MotionEvent.ACTION_POINTER_UP, one(260f), two, which = 1, start = begin)
        pass(200)
        hands(MotionEvent.ACTION_UP, one(260f), start = begin)
        pass(800)
        assertEquals(1, model.tab)
        assertNotNull(find("Run Log"), "the tabs are still there")
    }

    /** Hardly anybody holds a mouse quite still while clicking. */
    @Test fun aMouseClickMayMoveABit() {
        start(Action.CopyToClipboard("a"))
        for (aside in listOf(0f, 1f, 3f)) {
            val begin = SystemClock.uptimeMillis()
            val at = 0 to card
            val then = 0 to card + Offset(aside, 0f)
            val before = log().size
            hands(MotionEvent.ACTION_HOVER_ENTER, at, start = begin, mouse = true)
            pass(48)
            hands(MotionEvent.ACTION_DOWN, at, start = begin, mouse = true)
            pass(32)
            hands(MotionEvent.ACTION_MOVE, then, start = begin, mouse = true)
            pass(32)
            hands(MotionEvent.ACTION_UP, then, start = begin, mouse = true)
            until("a click runs it, $aside pixels aside") { log().size == before + 1 }
            hands(MotionEvent.ACTION_HOVER_EXIT, then, start = begin, mouse = true)
            pass(800) // a second one right after the first is ignored
        }
        swipe(700)
        assertEquals(1, model.tab, "a finger still swipes")
    }

    /** Two swipes, the second one before the first has come to rest. */
    @Test fun twoQuickSwipesGoTwoTabsFurther() {
        start(Action.CopyToClipboard("a"))
        swipe(500, steps = 6, rest = 32)
        swipe(500, steps = 6)
        assertEquals(2, model.tab)
    }

    /** What flies by isn't run. Once it is there, the first tap counts. */
    @Test fun aTouchStopsThePages() {
        start(Action.CopyToClipboard("a"))
        swipe(500, steps = 6, rest = 32)
        touch(card)
        pass(800)
        assertEquals(emptyList(), log())
        touch(onScreen("My Shortcuts"))
        pass(400)
        assertEquals(0, model.tab, "a tab is there at once")
        touch(card)
        until("it ran") { log().isNotEmpty() }
    }

    /** A tab that is tapped while the pages still move. */
    @Test fun aTabWinsOverASwipe() {
        start(Action.CopyToClipboard("a"))
        val log = onScreen("Run Log")
        val first = onScreen("My Shortcuts")
        swipe(500, steps = 6, rest = 16)
        touch(log)
        pass(800)
        assertEquals(2, model.tab)
        swipe(-500, steps = 6, rest = 16)
        touch(first)
        pass(800)
        assertEquals(0, model.tab)
        assertEquals(42f, find("All Shortcuts")!!.left)
    }

    @Test fun inHebrewItGoesTheOtherWay() {
        I18n.useForTest(true)
        start(Action.CopyToClipboard("a"))
        swipe(700)
        assertEquals(0, model.tab)
        swipe(-700)
        assertEquals(1, model.tab)
        swipe(-150, steps = 5)
        assertEquals(2, model.tab)
    }

    @Test fun withoutAnimationsItIsThereAtOnce() {
        start(Action.CopyToClipboard("a"), moving = false, trigger = Trigger.Charger(true))
        for (to in listOf(1, 2, 3, 3)) {
            swipe(500, steps = 6, rest = 200)
            assertEquals(to, model.tab)
        }
        swipe(300, steps = 60, rest = 200)
        assertEquals(3, model.tab)
        for (to in listOf(2, 1)) {
            swipe(-500, steps = 6, rest = 200)
            assertEquals(to, model.tab)
        }
        touch(onScreen("No. 9")) { until("the menu") { find("Duplicate") != null } }
    }

    /** Those that are selected are on this page. */
    @Test fun whileSelectingThePageStays() {
        start(Action.CopyToClipboard("a"))
        touch(onScreen("Select"))
        pass(400)
        swipe(700)
        assertEquals(0, model.tab)
        assertNotNull(find("Select All"))
    }

    /** With the switch off, a swipe does what it does on the iPhone. */
    @Test fun withTheSwitchOffASwipeDeletesTheRow() {
        start(Action.CopyToClipboard("a"), trigger = Trigger.Charger(true))
        touch(onScreen("Automation"))
        pass(600)
        drag(onScreen("No. 9"), left = 900)
        pass(800)
        assertEquals(2, model.tab)
        assertEquals(10, model.automations.value!!.size, "nothing is deleted")
        TabSwipes.set(app, false)
        swipe(-900)
        assertEquals(2, model.tab)
        touch(onScreen("Automation"))
        pass(600)
        drag(onScreen("No. 9"), left = 900)
        until("it is deleted") { model.automations.value!!.size == 9 }
        assertEquals(1, model.tab)
    }

    /** The same automation was on both pages for a moment, and each has to know where it is on its own. */
    @Test fun aLongPressStillLiftsAfterASwipe() {
        start(Action.CopyToClipboard("a"), trigger = Trigger.Charger(true))
        repeat(2) {
            swipe(700)
            touch(onScreen("No. 6")) { until("the menu of the row") { find("Duplicate") != null } }
            assertNull(find("Rename"))
            shut()
            swipe(-700)
            touch(onScreen("No. 6")) { until("the menu of the card") { find("Rename") != null } }
            shut()
        }
    }

    private fun shut() {
        pass(600)
        touch(Offset(20f, 200f))
        pass(800)
        assertEquals(1, panes().size)
    }

    /** What is typed next would go to a field that nobody sees. */
    @Test fun theSearchLosesTheKeyboardButNotItsText() {
        start(Action.CopyToClipboard("a"))
        fun field() = panes().last().root.semanticsOwner.getAllSemanticsNodes(mergingEnabled = true).firstOrNull { SemanticsProperties.EditableText in it.config }
        field()!!.config[SemanticsActions.RequestFocus].action!!.invoke()
        pass(400)
        val view = panes().last().root as android.view.View
        view.onCreateInputConnection(EditorInfo())!!.commitText("No. 1", 1)
        pass(400)
        assertNull(find("No. 7"), "it searches")
        swipe(700)
        assertEquals(1, model.tab)
        assertNull(view.onCreateInputConnection(EditorInfo()), "nothing has the keyboard")
        swipe(-700)
        assertNull(find("No. 7"), "it is still what was searched for")
        assertNotNull(find("No. 10"))
        assertEquals(10, runBlocking { app.repo.all() }.size)
    }
}
