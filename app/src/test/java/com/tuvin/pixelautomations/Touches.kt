package com.tuvin.pixelautomations

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.Choreographer
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.MotionEvent.PointerCoords
import android.view.MotionEvent.PointerProperties
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.findViewTreeOnBackPressedDispatcherOwner
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.tuvin.pixelautomations.editor.AppViewModel
import com.tuvin.pixelautomations.engine.Engine
import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.setup.bare
import com.tuvin.pixelautomations.ui.LateTaps
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration
import kotlin.coroutines.ContinuationInterceptor
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame

/** What still runs would go on in the next test. The engine also counts its runs, so each of them has to be over. */
fun endRuns() {
    val app: App = ApplicationProvider.getApplicationContext()
    val going = Engine.scope.coroutineContext.job.children
    repeat(1_000) {
        Engine.runs.forEach { Engine.stop(app, it) }
        if (going.none()) return
        shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(5)
    }
    throw AssertionError("it doesn't end: ${going.toList()}")
}

/** The app's own pages on a phone, with touches on them. Time goes by only when a test lets it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = App::class, qualifiers = "w412dp-h915dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
abstract class Touches {
    protected val app: App = ApplicationProvider.getApplicationContext()
    protected lateinit var activity: ActivityController<MainActivity>
    private var crash: Throwable? = null

    /**
     * Compose does its work with the next frame. If the test before this one ended while it waited for one, that frame never came, because
     * Android starts anew for every test, but Compose doesn't: it would go on waiting, and all pages stay empty. So it gets the frame here.
     */
    @Before fun wake() {
        val compose = AndroidUiDispatcher.Main[ContinuationInterceptor]!!
        val waiting = compose.javaClass.getDeclaredField("dispatchCallback").apply { isAccessible = true }.get(compose) as Choreographer.FrameCallback
        waiting.doFrame(SystemClock.uptimeMillis() * 1_000_000)
    }

    /** A window of the app: the page, or a question, a menu or a sheet over it. */
    protected class Pane(val view: View, val root: RootForTest, val place: WindowManager.LayoutParams) {
        val isMenu = view.javaClass.simpleName == "PopupLayout"
    }

    protected fun rootIn(view: View): RootForTest? =
        view as? RootForTest ?: (view as? ViewGroup)?.let { group -> (0 until group.childCount).firstNotNullOfOrNull { rootIn(group.getChildAt(it)) } }

    /** From the lowest to the one on top. Android tells nobody but itself what it shows. */
    protected fun panes(): List<Pane> {
        val android = Class.forName("android.view.WindowManagerGlobal").getMethod("getInstance").invoke(null)!!
        fun list(name: String) = (android.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(android) as List<*>).toList()
        return list("mViews").zip(list("mParams")).mapNotNull { (view, place) ->
            rootIn(view as View)?.let { Pane(view, it, place as WindowManager.LayoutParams) }
        }
    }

    /** Lets time go by, frame by frame. Nothing is drawn here, so what changed has to be measured by hand. */
    @OptIn(ExperimentalComposeUiApi::class)
    protected fun pass(ms: Int) = repeat(ms / 8) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(8))
        panes().forEach { it.root.measureAndLayoutForTest() }
    }

    protected fun until(what: String, check: () -> Boolean) {
        repeat(500) {
            if (check()) return
            Thread.sleep(5)
            pass(16)
        }
        throw AssertionError("never: $what. On the screen: ${panes().size} ${words()}")
    }

    /** What stands in the window on top, as text or as what a screen reader says, without marks for its direction, and where. */
    protected fun words(): List<Pair<String, Rect>> = panes().lastOrNull()?.let { pane ->
        pane.root.semanticsOwner.getAllSemanticsNodes(mergingEnabled = false).flatMap { node ->
            val said = node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
            said.map { it.bare() to if (pane.isMenu) node.boundsInRoot else node.boundsInWindow }
        }
    }.orEmpty()

    protected fun find(words: String): Rect? = words().firstOrNull { it.first == words }?.second

    /** Android puts a menu where the app wants it, and anything else in the middle. */
    protected fun Pane.corner() = if (isMenu) Offset(place.x.toFloat(), place.y.toFloat())
    else panes().first().view.let { Offset((it.width - view.width) / 2f, (it.height - view.height) / 2f) }

    protected fun onScreen(words: String): Offset = assertNotNull(find(words), "“$words” isn't there. On the screen: ${words().map { it.first }}").center + panes().last().corner()

    /** A finger on the screen [until] something is the case, or for a moment. */
    protected fun touch(at: Offset, until: () -> Unit = { pass(56) }) {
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

    /**
     * A finger that goes this many pixels [up] or to the [left], in as many [steps] of 16 ms. In the last five it may come [back] a bit.
     * [atOnce]: a busy phone hears of all of it in the same moment, and Android makes one event of the whole way.
     */
    protected fun drag(from: Offset, up: Int = 0, left: Int = 0, steps: Int = 12, back: Int = 0, atOnce: Boolean = false) {
        val pane = panes().last()
        val start = SystemClock.uptimeMillis()
        val turn = if (back == 0) steps else steps - 5
        var move: MotionEvent? = null
        for (i in 0..steps) {
            val what = if (i == 0) MotionEvent.ACTION_DOWN else if (i == steps) MotionEvent.ACTION_UP else MotionEvent.ACTION_MOVE
            val way = minOf(i, turn).toFloat() / turn
            val (x, y) = from - pane.corner() - Offset(left * way - back * maxOf(0, i - turn) / 5f, up * way)
            fun event() = MotionEvent.obtain(start, start + i * 16, what, x, y, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }
            if (atOnce && what == MotionEvent.ACTION_MOVE) {
                move?.addBatch(start + i * 16, x, y, 1f, 1f, 0) ?: run { move = event() }
                continue
            }
            move?.let(pane.view::dispatchTouchEvent)
            pane.view.dispatchTouchEvent(event())
            if (!atOnce) pass(16)
        }
    }

    /** Several fingers at once, or a [mouse]: [what] happens with the one that is at place [which] among those that are [at] the page. */
    protected fun hands(what: Int, vararg at: Pair<Int, Offset>, which: Int = 0, start: Long, mouse: Boolean = false) {
        val ids = at.map { (id, _) -> PointerProperties().also { it.id = id; it.toolType = if (mouse) MotionEvent.TOOL_TYPE_MOUSE else MotionEvent.TOOL_TYPE_FINGER } }
        val places = at.map { (_, to) -> PointerCoords().also { it.x = to.x; it.y = to.y; it.pressure = 1f; it.size = 1f } }
        val button = if (mouse && what in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE)) MotionEvent.BUTTON_PRIMARY else 0
        val event = MotionEvent.obtain(
            start, SystemClock.uptimeMillis(), what or (which shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), at.size, ids.toTypedArray(), places.toTypedArray(),
            0, button, 1f, 1f, 0, 0, if (mouse) InputDevice.SOURCE_MOUSE else InputDevice.SOURCE_TOUCHSCREEN, 0,
        )
        val hovers = what in listOf(MotionEvent.ACTION_HOVER_ENTER, MotionEvent.ACTION_HOVER_MOVE, MotionEvent.ACTION_HOVER_EXIT)
        panes().last().view.run { if (hovers) dispatchGenericMotionEvent(event) else dispatchTouchEvent(event) }
    }

    protected fun twice(at: Offset, pause: Int = 120) {
        touch(at)
        pass(pause)
        touch(at)
        pass(600)
    }

    /**
     * The second of two quick taps on a phone that needs longer for what the first one opens. Android hands it over right after the first
     * frame of the new page, before anything else that waits its turn.
     */
    @OptIn(ExperimentalComposeUiApi::class)
    protected fun twiceWhileBusy(at: Offset) {
        fun seen() = panes().size to words().map { it.first }
        val before = seen()
        touch(at)
        val next = SystemClock.uptimeMillis() + 120
        for (i in 1..60) {
            if (seen() != before) break
            shadowOf(Looper.getMainLooper()).runOneTask()
            panes().forEach { it.root.measureAndLayoutForTest() }
        }
        ShadowSystemClock.advanceBy(Duration.ofMillis(maxOf(0, next - SystemClock.uptimeMillis())))
        touch(at)
        pass(1_000)
    }

    /** A key of a keyboard, pressed in the window on top. */
    protected fun press(key: Int) = listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP).forEach { panes().last().view.rootView.dispatchKeyEvent(KeyEvent(it, key)) }

    /** Another app comes next to this one: Android makes the page anew, and what the app has in memory stays. */
    protected fun resize(height: Int) {
        val old = activity.get()
        val to = Configuration(old.resources.configuration).apply { screenHeightDp = height }
        activity.configurationChange(to, old.resources.displayMetrics, ActivityInfo.CONFIG_SCREEN_SIZE)
        assertNotSame(old, activity.get())
        activity.visible()
        until("the page again") { panes().isNotEmpty() }
        activity.windowFocusChanged(true)
        pass(1_000)
    }

    protected fun back() {
        (panes().last().root as View).findViewTreeOnBackPressedDispatcherOwner()!!.onBackPressedDispatcher.onBackPressed()
        pass(800)
    }

    protected fun log() = runBlocking { app.repo.log.first() }.map { it.name }
    protected val model get() = ViewModelProvider(activity.get())[AppViewModel::class.java]

    /** The app with [count] shortcuts that do [action], the last one first. */
    protected fun start(action: Action, moving: Boolean = true, count: Int = 10, trigger: Trigger = Trigger.Manual) {
        runBlocking { for (i in 1..count) app.repo.save(Automation(name = "No. $i", trigger = trigger, actions = listOf(action))) }
        open(moving) { find("No. $count") != null }
    }

    /** The app as it starts, or as it comes back with what Android kept of its pages in [state]. [ready]: once this is so, it is there. */
    protected fun open(moving: Boolean = true, state: Bundle? = null, ready: () -> Boolean) {
        // Compose tells nobody else about it.
        Thread.currentThread().uncaughtExceptionHandler = Thread.UncaughtExceptionHandler { _, e -> crash = e }
        Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, if (moving) 1f else 0f)
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        activity = Robolectric.buildActivity(MainActivity::class.java).run { if (state == null) setup() else setup(state) }
        until("the page") { panes().isNotEmpty() }
        activity.windowFocusChanged(true)
        until("the first page", ready)
        pass(600)
        while (LateTaps.ignores()) pass(80) // it outlives a test, whose clock starts again
    }

    @After fun close() {
        activity.pause().stop().destroy()
        endRuns()
        pass(48) // what the page still had to do may crash, too
        InstrumentationRegistry.getInstrumentation().setInTouchMode(true)
        crash?.let { throw AssertionError("the page crashed", it) }
    }
}
