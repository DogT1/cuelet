package com.tuvin.pixelautomations

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.content.pm.ActivityInfo
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.os.Looper
import android.service.quicksettings.TileService
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.test.core.app.ApplicationProvider
import com.tuvin.pixelautomations.actions.Afterwards
import com.tuvin.pixelautomations.editor.AppViewModel
import com.tuvin.pixelautomations.editor.look
import com.tuvin.pixelautomations.editor.symbol
import com.tuvin.pixelautomations.editor.withCurrentNames
import com.tuvin.pixelautomations.engine.Engine
import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.CalendarRef
import com.tuvin.pixelautomations.model.EventFilter
import com.tuvin.pixelautomations.model.MenuOption
import com.tuvin.pixelautomations.model.PutBack
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.model.VolumeStream
import com.tuvin.pixelautomations.outside.Outside
import com.tuvin.pixelautomations.outside.RunActivity
import com.tuvin.pixelautomations.outside.RunTile
import com.tuvin.pixelautomations.setup.AppLanguage
import com.tuvin.pixelautomations.setup.I18n
import com.tuvin.pixelautomations.ui.ThemeSettings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowShortcutManager
import org.robolectric.shadows.ShadowStatusBarManager
import org.robolectric.shadows.ShadowSystemClock
import org.robolectric.shadows.ShadowTileService
import org.robolectric.shadows.ShadowToast
import org.robolectric.util.ReflectionHelpers
import java.time.Duration
import java.time.ZonedDateTime
import java.util.concurrent.Executor
import java.util.function.Consumer
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The icons as Android keeps them. Robolectric's own list takes every change, and forgets what an icon says that does nothing any more. */
@Implements(ShortcutManager::class)
class IconKeeper : ShadowShortcutManager() {
    @Implementation
    override fun disableShortcuts(ids: List<String>, message: CharSequence) {
        super.disableShortcuts(ids, message)
        off += ids.associateWith { "$message" }
    }

    @Implementation
    override fun enableShortcuts(ids: List<String>) {
        super.enableShortcuts(ids)
        off -= ids.toSet()
    }

    @Implementation
    override fun updateShortcuts(icons: List<ShortcutInfo>): Boolean {
        changes++
        return listens() && super.updateShortcuts(icons)
    }

    @Implementation
    override fun requestPinShortcut(icon: ShortcutInfo, result: IntentSender?): Boolean {
        questions++
        return super.requestPinShortcut(icon, result)
    }

    companion object {
        /** What the icons say that were switched off. */
        val off = mutableMapOf<String, String>()
        var changes = 0

        /** How often the home screen was asked for a place. */
        var questions = 0
        var listens = { true }

        fun forget() {
            off.clear()
            changes = 0
            questions = 0
            listens = { true }
        }
    }
}

/** Quick Settings, and what the person says there. */
@Implements(StatusBarManager::class)
class Panel : ShadowStatusBarManager() {
    @Implementation
    fun requestAddTileService(service: ComponentName, name: CharSequence, icon: Icon, executor: Executor, result: Consumer<Int>) {
        asked += "$name"
        executor.execute { result.accept(answer) }
    }

    @Implementation
    fun requestTileServiceListeningState(service: ComponentName) {
        looks++
    }

    companion object {
        /** The names under which a tile was to be added. */
        val asked = mutableListOf<String>()
        var answer = StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED

        /** How often the tile was told to look what it shows. */
        var looks = 0

        fun forget() {
            asked.clear()
            answer = StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED
            looks = 0
        }
    }
}

/** Robolectric's own tile only opens something in the way that Android doesn't allow any more. */
@Implements(TileService::class)
class OpeningTile : ShadowTileService() {
    @Implementation
    fun startActivityAndCollapse(opens: PendingIntent) = opens.send()
}

private val harmless = Action.CopyToClipboard("a")
private fun icons(ctx: Context) = ctx.getSystemService(ShortcutManager::class.java)
private fun pinned(ctx: Context) = icons(ctx).pinnedShortcuts.map { "${it.shortLabel}" }
private fun listed(ctx: Context) = icons(ctx).dynamicShortcuts.sortedBy { it.rank }.map { "${it.shortLabel}" }

/** What runs a shortcut without opening the app: icons on the home screen, the list over the app's own icon, and the tile in Quick Settings. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = App::class, shadows = [IconKeeper::class, Panel::class, OpeningTile::class])
class OutsideTest {
    private val app: App = ApplicationProvider.getApplicationContext()
    private val tile by lazy { Robolectric.buildService(RunTile::class.java).create().get() }

    @Before fun forget() {
        IconKeeper.forget()
        Panel.forget()
    }

    @After fun close() {
        endRuns()
        I18n.useForTest(false)
    }

    private fun save(name: String, vararg steps: Action, trigger: Trigger = Trigger.Manual) = runBlocking {
        val a = Automation(name = name, trigger = trigger, actions = steps.toList())
        a.copy(id = app.repo.save(a))
    }

    private fun until(what: String, check: () -> Boolean) {
        repeat(500) {
            shadowOf(Looper.getMainLooper()).idle()
            if (check()) return
            Thread.sleep(10)
        }
        throw AssertionError("never: $what. ${pinned(app)} ${IconKeeper.off} ${listed(app)} ${log()}")
    }

    /** Until nothing goes on any more. */
    private fun rest() = until("it is over") { Engine.scope.coroutineContext.job.children.none() }
    private fun later(ms: Long) = ShadowSystemClock.advanceBy(Duration.ofMillis(ms))
    private fun log() = runBlocking { app.repo.log.first() }.map { "${it.name}: ${it.trigger}, ${it.result}" }
    private fun toast() = ShadowToast.getTextOfLatestToast().also { ShadowToast.reset() }
    private fun opened() = shadowOf(app).nextStartedActivity?.component?.className
    private fun notifications() = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications
        .map { it.extras.run { "${getCharSequence(Notification.EXTRA_TITLE)}: ${getCharSequence(Notification.EXTRA_TEXT)}" } }

    /** What Android does after a tap on the icon number [id]. Returns what the phone shows for a moment. */
    private fun tap(id: Long, opens: Intent = RunActivity.of(app, id)): String? {
        val activity = Robolectric.buildActivity(RunActivity::class.java, opens).create().get()
        assertTrue(activity.isFinishing, "it isn't there to be seen")
        return toast()
    }

    // ---- Icons ----

    @Test fun anIconFollowsItsShortcut() {
        val old = save("Lights", harmless)
        Outside.pin(app, old)
        val a = old.copy(name = "All Lights")
        val vm = AppViewModel(app)
        vm.save(a)
        until("it has the new name") { pinned(app) == listOf("All Lights") }
        vm.delete(listOf(a))
        until("it does nothing any more") { IconKeeper.off == mapOf("${a.id}" to "This shortcut was deleted in Cuelet.") }
        vm.undoDelete()
        until("it works again") { IconKeeper.off.isEmpty() }
        assertEquals(listOf("All Lights"), pinned(app))
    }

    @Test fun oneThatCameBackCanBeAddedAtOnce() {
        val a = save("Lights", harmless)
        Outside.pin(app, a)
        Outside.sync(app, emptyList())
        Outside.pin(app, a) // Android would take an icon that is switched off for a mistake
        assertEquals(emptyMap(), IconKeeper.off)
    }

    /** Android had switched the icon off when it broke off, so all of it has to be told again, also if it is as before then. */
    @Test fun undoWorksEvenIfAndroidBrokeOff() {
        val a = save("Lights", harmless)
        Outside.pin(app, a)
        Outside.sync(app, listOf(a))
        IconKeeper.listens = { throw IllegalStateException("User 0 is locked or not running") }
        Outside.sync(app, emptyList())
        assertEquals(setOf("${a.id}"), IconKeeper.off.keys)
        IconKeeper.listens = { true }
        Outside.sync(app, listOf(a))
        assertEquals(emptyMap(), IconKeeper.off)
    }

    @Test fun theNewestFourWithoutATriggerAreListed() {
        val all = (1..6).map { save("No. $it", harmless, trigger = if (it == 5) Trigger.Charger() else Trigger.Manual) }
        Outside.sync(app, all)
        assertEquals(listOf("No. 6", "No. 4", "No. 3", "No. 2"), listed(app))
        Outside.sync(app, all - all[3])
        assertEquals(listOf("No. 6", "No. 3", "No. 2", "No. 1"), listed(app))
        shadowOf(icons(app)).setMaxShortcutCountPerActivity(2)
        Outside.sync(app, all)
        assertEquals(listOf("No. 6", "No. 4"), listed(app), "Android takes no more than that")
    }

    /** It counts what it hears, and has enough of an app that isn't open after a few times a day. */
    @Test fun androidHearsOnlyWhatIsNew() {
        val a = save("Lights", harmless)
        Outside.sync(app, listOf(a))
        Outside.sync(app, listOf(a))
        assertEquals(1 to 1, IconKeeper.changes to Panel.looks)
        for (answer in listOf({ false }, { throw IllegalStateException("User 0 is locked or not running") })) {
            IconKeeper.listens = answer
            Outside.sync(app, listOf(a.copy(name = "Lamps")))
            assertEquals(listOf("Lights"), listed(app))
        }
        IconKeeper.listens = { true }
        Outside.sync(app, listOf(a.copy(name = "Lamps")))
        assertEquals(listOf("Lamps"), listed(app), "what it didn't take is told again")
    }

    /** Home screens and Quick Settings keep the names, and others may read them there. A web address may hold a key. */
    @Test fun aNameHasNoSecretsInIt() {
        val hook = save("", Action.Webhook("https://hooks.example.com/T0/secret"))
        val runs = save("", Action.RunAutomation(hook.id, "POST https://hooks.example.com/T0/secret"))
        val (short, runsShort) = "POST hooks.example.com" to "Run “POST hooks.example.com”"
        Outside.pin(app, runs)
        Outside.addTile(app, runs)
        assertEquals(listOf(runsShort), pinned(app))
        assertEquals(listOf(runsShort), Panel.asked)
        assertEquals("Running “$short”…", tap(hook.id))
        Outside.sync(app, listOf(hook, runs))
        tile.onStartListening()
        rest()
        assertEquals(listOf(runsShort), pinned(app))
        assertEquals(listOf(short), listed(app))
        assertEquals(runsShort, tile.qsTile.label)
    }

    /** A calendar is often called after somebody's address. In the app the shortcut that runs the other one names it, too. */
    @Test fun aNameHasNoCalendarInIt() {
        val quiet = save("", harmless, trigger = Trigger.Calendar(which = EventFilter(calendars = listOf(CalendarRef(1, "dana@example.com")))))
        val runs = save("", Action.RunAutomation(quiet.id, ""))
        val inTheApp = runBlocking { app.repo.all() }.withCurrentNames().single { it.id == runs.id }
        assertTrue("dana@example.com" in inTheApp.title)
        val clean = "Run “When a calendar event begins”"
        Outside.pin(app, inTheApp)
        Outside.addTile(app, inTheApp)
        assertEquals(listOf(clean), pinned(app))
        assertEquals(clean, Panel.asked.last())
        assertEquals("Running “$clean”…", tap(runs.id))
    }

    @Test fun theySpeakTheAppsLanguage() {
        val a = save("", harmless)
        Outside.sync(app, listOf(a))
        assertEquals(listOf("Copy “a”"), listed(app))
        I18n.useForTest(true)
        Outside.sync(app, listOf(a))
        assertEquals(listOf("העתקת “a”"), listed(app))
        Outside.sync(app, emptyList())
        val looks = Panel.looks
        I18n.useForTest(false)
        Outside.sync(app, emptyList())
        assertEquals(looks + 1, Panel.looks, "the tile has a text of its own while there is no shortcut")
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun anIconLooksLikeItsCard() {
        val a = save("Lights", harmless).copy(color = "TEAL", symbol = "star")
        Outside.pin(app, a)
        fun icon() = ReflectionHelpers.getField<Icon>(icons(app).pinnedShortcuts.single(), "mIcon").also { assertEquals(Icon.TYPE_ADAPTIVE_BITMAP, it.type) }
        fun picture() = shadowOf(icon()).bitmap
        fun Bitmap.at(x: Int, y: Int) = Color(getPixel(x, y))
        val picture = picture()
        val side = picture.width
        assertEquals(Color.White, picture.at(side / 2, side / 2))
        assertEquals(a.look.hue.usual.bottom.green, picture.at(side - 1, side - 1).green, 0.02f)
        // The home screen may cut off a sixth on every side, and then the corners. The symbol takes up 60 % of the rest, and so it stays whole.
        assertEquals(a.look.hue.usual.top.green, picture.at(side / 6, side / 6).green, 0.02f)
        val white = (0 until side).flatMap { x -> (0 until side).map { y -> x to y } }.filter { (x, y) -> picture.at(x, y).red > 0.5f }.flatMap { it.toList() }
        assertTrue(white.min() >= side * 0.3f - 1 && white.max() <= side * 0.7f + 1, "${white.min()} to ${white.max()} of $side")

        Outside.sync(app, listOf(a))
        Outside.sync(app, listOf(a.copy(color = "PINK")))
        assertEquals(a.copy(color = "PINK").look.hue.usual.top.green, picture().run { at(side / 6, side / 6) }.green, 0.02f)

        val alone = a.look.symbol(96)
        assertEquals(listOf(0, Color.White.toArgb()), listOf(alone.getPixel(0, 0), alone.getPixel(48, 48)), "Quick Settings give it its colour")
    }

    // ---- A tap ----

    @Test fun aTapRunsItOnce() {
        val a = save("Lights", harmless)
        assertEquals("Running “Lights”…", tap(a.id))
        assertNull(tap(a.id), "the second of two quick taps")
        rest()
        assertEquals(listOf("Lights: Home screen, Ran 1 action"), log())
        later(500)
        assertEquals("Running “Lights”…", tap(a.id))
        rest()
        assertEquals(2, log().size)
        assertEquals(emptyList(), notifications(), "nobody needs to hear that it went well")
    }

    @Test fun whatIsRunningGoesOn() {
        val a = save("Tea", Action.Wait(300))
        tap(a.id)
        later(1_000)
        assertEquals("Running “Tea”…", tap(a.id))
        Engine.stop(app, a.id)
        rest()
        assertEquals(listOf("Tea: Home screen, Stopped after 0 actions"), log())
    }

    @Test fun aDeletedOneSaysSo() {
        assertEquals("This one isn't in the list any more.", tap(7))
        rest()
        assertEquals(emptyList(), log())
    }

    /** Nobody sees the app, so the phone has to say it. */
    @Test fun whatGoesWrongAndWhatWaitsIsShown() {
        tap(save("Selfie", Action.CapturePhoto()).id)
        rest()
        assertTrue(notifications().single().startsWith("“Selfie” failed: "), "${notifications()}")
        tap(save("Movie", Action.ChooseFromMenu("Which?", listOf(MenuOption("This", listOf(harmless))))).id)
        rest()
        assertTrue("Which?: Movie" in notifications(), "${notifications()}")
    }

    /** Android allows it for ten seconds after a tap, and later only a notification is left. */
    @Test fun itMayOpenSomethingRightAfterTheTap() {
        val page = save("Page", Action.OpenUrl("https://example.com"))
        assertFalse(app.mayOpen, "nothing was tapped yet")
        tap(page.id)
        rest()
        assertEquals("https://example.com", shadowOf(app).nextStartedActivity?.dataString)
        assertEquals(emptyList(), notifications())
        later(8_000)
        runBlocking { Engine.run(app, page, "Test", notify = false) }
        assertNull(shadowOf(app).nextStartedActivity)
        assertEquals(1, notifications().size)
    }

    /** An icon is hit by mistake more easily than a card, and there is nobody to ask on the screen. */
    @Test fun whatSendsAMessageAsksFirst() {
        val a = save("On My Way", Action.SendSms("555", "hi", includeLocation = false))
        assertNull(tap(a.id))
        assertEquals(listOf("Run “On My Way”?: It sends a message without asking again."), notifications())
        assertEquals(listOf("On My Way: Home screen, Asked to run"), log())
        shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications.single().contentIntent.send()
        until("it runs") { log().any { it.startsWith("On My Way: Home screen (confirmed), ") } }

        later(1_000)
        shadowOf(app.getSystemService(NotificationManager::class.java)).setNotificationsEnabled(false)
        assertEquals("Failed: Notification not shown: turned off in Android's settings", tap(a.id))
    }

    /** Its trigger didn't start it. So it runs at any time, doesn't use up Only Once, and what goes back does so at the chosen time. */
    @Test fun afterTheQuestionItRunsLikeAnyRunByHand() = runBlocking {
        val now = ZonedDateTime.now()
        val (began, over) = now.minusHours(3) to now.minusHours(2)
        val a = save("Good Night", Action.SetVolume(VolumeStream.MEDIA, 40), Action.SendSms("555", "hi", includeLocation = false), trigger = Trigger.TimeOfDay(began.hour, began.minute))
        app.repo.save(a.copy(once = true, putBack = PutBack(over.hour * 60 + over.minute)))
        tap(a.id)
        shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications.single().contentIntent.send()
        until("it runs") { log().any { it.startsWith("Good Night: Home screen (confirmed), ") } }
        assertEquals(listOf(a.id), Afterwards.going(app).map { it.id })
        assertTrue(app.repo.get(a.id)!!.enabled)
    }

    /** Any other app could run somebody's shortcuts. */
    @Test fun noOtherAppCanTap() {
        val (activity, service) = listOf(RunActivity::class.java, RunTile::class.java).map { ComponentName(app, it) }
        app.packageManager.getActivityInfo(activity, 0).run {
            assertFalse(exported)
            assertTrue(taskAffinity.isNullOrEmpty(), "or the app would come to the front with it")
            assertTrue(flags and ActivityInfo.FLAG_EXCLUDE_FROM_RECENTS != 0)
        }
        assertEquals("android.permission.BIND_QUICK_SETTINGS_TILE", app.packageManager.getServiceInfo(service, 0).permission)
    }

    // ---- The tile ----

    @Test fun theTileRunsTheChosenOne() {
        val a = save("Lights", harmless)
        Outside.addTile(app, a)
        assertEquals(listOf("Lights"), Panel.asked)
        tile.onTileAdded()
        rest()
        assertEquals("Lights" to Icon.TYPE_BITMAP, tile.qsTile.run { "$label" to icon.type })
        tile.onClick()
        rest()
        assertEquals("Running “Lights”…", tap(a.id, opens = shadowOf(app).nextStartedActivity))
        rest()
        assertEquals(listOf("Lights: Quick Settings, Ran 1 action"), log())
    }

    @Test fun theTileHearsOfItsShortcut() {
        val a = save("Lights", harmless, trigger = Trigger.Charger()) // it is in no other list
        Outside.choose(app, a.id)
        val looks = listOf(listOf(a), listOf(a.copy(name = "Lamps")), emptyList(), listOf(a)).map {
            Outside.sync(app, it)
            Panel.looks
        }
        assertEquals(listOf(2, 3, 4, 5), looks, "after the choice: new, renamed, deleted and back")
    }

    /** Anybody could hold it. */
    @Test fun aLockedPhoneIsUnlockedFirst() {
        Outside.choose(app, save("Door", harmless).id)
        Shadow.extract<OpeningTile>(tile).setLocked(true)
        tile.onClick()
        rest()
        assertFalse(tile.isLocked)
        assertEquals(RunActivity::class.java.name, opened())
    }

    @Test fun withoutAShortcutTheTileOpensTheApp() {
        fun name(): String {
            tile.onStartListening()
            tile.onClick()
            rest()
            return "${tile.qsTile.label}"
        }
        assertEquals("Choose a shortcut" to MainActivity::class.java.name, name() to opened())
        val a = save("Lights", harmless)
        Outside.choose(app, a.id)
        runBlocking { app.repo.delete(a.id) }
        assertEquals("Choose a shortcut" to MainActivity::class.java.name, name() to opened())
        runBlocking { app.repo.restore(a) } // Undo
        assertEquals("Lights" to RunActivity::class.java.name, name() to opened())
    }

    /** What the tile runs after [it] was to be added and Android gave this [answer], and what the phone says. */
    private fun add(it: Automation, answer: Int): Pair<Long, String?> {
        Panel.answer = answer
        Outside.addTile(app, it)
        shadowOf(Looper.getMainLooper()).idle()
        return Outside.tile to toast()
    }

    @Test fun theTileKeepsItsShortcutWhenAnotherOneIsNotAdded() {
        val (a, b) = listOf("A", "B").map { save(it, harmless) }
        val not = "Not added. To do it by hand, edit the tiles in Quick Settings."
        assertEquals(0L to not, add(a, StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED))
        assertEquals(a.id to null, add(a, StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED))
        assertEquals(b.id to "The tile in Quick Settings now runs “B”.", add(b, StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED))
        assertEquals(b.id to not, add(a, StatusBarManager.TILE_ADD_REQUEST_ERROR_APP_NOT_IN_FOREGROUND))
        assertEquals(a.id to null, add(a, StatusBarManager.TILE_ADD_REQUEST_ERROR_REQUEST_IN_PROGRESS), "the question is still open")

        Outside.load(app) // as after a restart
        assertEquals(a.id, Outside.tile)
        tile.onTileRemoved()
        Outside.load(app)
        assertEquals(0L, Outside.tile)
    }

    /** After three refusals Android says no at once, without a look whether somebody has put the tile there by hand since then. */
    @Test fun aTileThatWasAddedByHandTakesAShortcut() {
        val a = save("Lights", harmless)
        val no = StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED
        tile.onTileAdded()
        Outside.load(app) // as after a restart
        assertEquals(a.id to "The tile in Quick Settings now runs “Lights”.", add(a, no))
        tile.onTileRemoved()
        assertEquals(0L to "Not added. To do it by hand, edit the tiles in Quick Settings.", add(a, no))
    }

    /** Android cuts off what doesn't fit into two lines of 254 dp, and what one can do stands at the end. */
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun whatIsSaidAboutTheTileFits() {
        val a = save("Lights", harmless)
        val large = TextPaint().apply { textSize = 14 * 1.3f }
        for (hebrew in listOf(false, true)) {
            I18n.useForTest(hebrew)
            val not = add(a, StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED).second
            Outside.clearTile(app)
            for (text in listOf(not, toast()).map { assertNotNull(it) }) {
                assertTrue(StaticLayout.Builder.obtain(text, 0, text.length, large, 254).build().lineCount <= 2, text)
            }
        }
    }
}

/** Where a shortcut gets its icon and the tile, in both designs. */
@Config(shadows = [IconKeeper::class, Panel::class])
class OutsidePagesTest : Touches() {
    @Before fun forget() {
        IconKeeper.forget()
        Panel.forget()
    }

    @After fun usual() {
        I18n.set(app, AppLanguage.SYSTEM)
        ThemeSettings.setClassic(app, false)
    }

    private fun tap(words: String) {
        touch(onScreen(words))
        pass(1_000)
    }

    private fun hold(card: String) {
        touch(onScreen(card)) { until("the menu") { find("Edit") != null } }
        pass(600)
    }

    /** Down the page until [words] are in the middle of it. */
    private fun reach(words: String) {
        for (i in 1..40) if (find(words)?.let { it.top > 400 && it.bottom < 1_900 } != true) { drag(Offset(500f, 1_700f), up = 300, steps = 40); pass(600) }
    }

    /** [open] leads to the two entries, each time anew. */
    private fun addAndRemove(name: String, open: () -> Unit) {
        val id = runBlocking { app.repo.all() }.single { it.name == name }.id
        open()
        tap("Add to Home Screen")
        assertEquals(listOf(name), pinned(app))
        open()
        tap("Add to Quick Settings")
        assertEquals(listOf(name) to id, Panel.asked to Outside.tile)
        open()
        assertNull(find("Add to Quick Settings"))
        tap("Remove from Quick Settings")
        assertEquals(0L, Outside.tile)
        assertEquals("The tile is empty now. To take it away, edit Quick Settings.", ShadowToast.getTextOfLatestToast())
    }

    @Test fun aCardIsAdded() {
        start(harmless)
        addAndRemove("No. 6") { hold("No. 6") }
    }

    @Test fun oneWithATriggerIsAdded() {
        start(harmless, trigger = Trigger.Charger())
        touch(onScreen("Automation"))
        pass(600)
        addAndRemove("No. 9") { hold("No. 9") }
    }

    @Test fun whatIsOpenIsAdded() {
        start(harmless)
        tap("Edit No. 7")
        addAndRemove("No. 7") { tap("More") }
    }

    @Test fun whatIsOpenIsAddedInTheClassicDesign() {
        ThemeSettings.setClassic(app, true)
        start(harmless, count = 1)
        tap("No. 1")
        addAndRemove("No. 1") { reach("Delete") }
    }

    /** The second of two quick taps would take the shortcut off the tile again, and ask the home screen for a second icon. */
    @Test fun twoQuickTapsAddItOnceInTheClassicDesign() {
        ThemeSettings.setClassic(app, true)
        start(harmless, count = 1)
        tap("No. 1")
        reach("Delete")
        twice(onScreen("Add to Home Screen"))
        twice(onScreen("Add to Quick Settings"))
        assertEquals(1 to listOf("No. 1"), IconKeeper.questions to Panel.asked)
        assertEquals(runBlocking { app.repo.all() }.single().id, Outside.tile)
    }

    /** Nobody answers there. */
    private fun withoutIcons(classic: Boolean, open: () -> Unit) {
        shadowOf(icons(app)).setIsRequestPinShortcutSupported(false)
        ThemeSettings.setClassic(app, classic)
        start(harmless, count = 1)
        open()
        assertNotNull(find("Add to Quick Settings"))
        assertNull(find("Add to Home Screen"))
    }

    @Test fun aHomeScreenThatTakesNoIconsIsNotOffered() = withoutIcons(classic = false) { hold("No. 1") }
    @Test fun aHomeScreenThatTakesNoIconsIsNotOfferedInTheClassicDesign() = withoutIcons(classic = true) { tap("No. 1"); reach("Delete") }

    private fun changeLanguage(classic: Boolean) {
        ThemeSettings.setClassic(app, classic)
        I18n.set(app, AppLanguage.ENGLISH)
        runBlocking { app.repo.save(Automation(trigger = Trigger.Manual, actions = listOf(harmless))) }
        open { find("Copy “a”") != null }
        until("it is listed") { listed(app) == listOf("Copy “a”") }
        tap("Settings")
        if (!classic) {
            reach("Language")
            tap("Language")
        }
        tap("עברית")
        until("it is in Hebrew") { listed(app) == listOf("העתקת “a”") }
    }

    @Test fun theyFollowTheLanguage() = changeLanguage(classic = false)
    @Test fun theyFollowTheLanguageInClassicSettings() = changeLanguage(classic = true)
}
