package com.tuvin.pixelautomations

import android.Manifest
import android.app.ActivityManager
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.tuvin.pixelautomations.editor.AliveWords
import com.tuvin.pixelautomations.editor.AppViewModel
import com.tuvin.pixelautomations.editor.Point
import com.tuvin.pixelautomations.editor.Screen
import com.tuvin.pixelautomations.editor.helpFor
import com.tuvin.pixelautomations.editor.lastReaction
import com.tuvin.pixelautomations.editor.openFirst
import com.tuvin.pixelautomations.editor.outcome
import com.tuvin.pixelautomations.engine.AppWatchService
import com.tuvin.pixelautomations.engine.ConfirmReceiver
import com.tuvin.pixelautomations.engine.Engine
import com.tuvin.pixelautomations.engine.MenuReceiver
import com.tuvin.pixelautomations.engine.NotifListener
import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.MenuOption
import com.tuvin.pixelautomations.model.RunLogRow
import com.tuvin.pixelautomations.model.RunMode
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.setup.AppLanguage
import com.tuvin.pixelautomations.setup.Clock
import com.tuvin.pixelautomations.setup.I18n
import com.tuvin.pixelautomations.setup.Makers
import com.tuvin.pixelautomations.setup.Permissions
import com.tuvin.pixelautomations.setup.t
import com.tuvin.pixelautomations.ui.ThemeSettings
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowBuild
import org.robolectric.shadows.ShadowNotificationListenerService
import java.time.LocalDate
import java.time.ZoneId
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** What could stop Cuelet: the makers' own settings, and what the run log and the two services tell. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = App::class)
class AliveTest {
    private val app: App = ApplicationProvider.getApplicationContext()

    @After fun close() {
        endRuns()
        I18n.useForTest(false)
    }

    // ---- The makers ----

    /** The name of the setting, and whose phones have it. */
    private val settings = mapOf(
        "“Never sleeping apps”" to listOf("Samsung"),
        "“Background autostart”" to listOf("Xiaomi", "Redmi", "POCO"),
        "“Allow auto launch”" to listOf("OPPO", "realme", "OnePlus"),
        "“Background power consumption management”" to listOf("vivo", "iQOO"),
        "“App launch”" to listOf("Huawei", "Honor"),
        "“Auto-start management”" to listOf("TECNO", "Infinix", "itel"),
        "“Auto-start Manager”" to listOf("ASUS"),
        "“Security”" to listOf("Lenovo"),
        "“Manage background apps”" to listOf("Motorola"),
    )

    /** Phones write it in capitals, in small letters or as the maker does. */
    @Test fun eachMakerIsFoundByItsName() {
        for (hebrew in listOf(false, true)) {
            I18n.useForTest(hebrew)
            for ((setting, names) in settings) for (name in names) for (said in listOf(name, name.uppercase(), name.lowercase())) {
                val (found, maker) = assertNotNull(Makers.find(said, "somebody"), said)
                assertEquals(name, found)
                assertContains(maker.todo(), setting)
                assertTrue(maker.pages.isNotEmpty(), name)
                assertSame(maker, Makers.find("a brand", said)?.second, "by the one who made it: $said")
            }
        }
    }

    /** Honor's older phones say that Huawei made them. */
    @Test fun theBrandCountsFirst() {
        assertEquals("Honor", Makers.find("HONOR", "HUAWEI")?.first)
        assertEquals("POCO", Makers.find("POCO", "Xiaomi")?.first)
        assertEquals("TECNO", Makers.find("TECNO", "TECNO MOBILE LIMITED")?.first)
    }

    /** Advice that isn't meant for this phone would only confuse. */
    @Test fun whereNothingIsKnownNothingIsSaid() {
        val others = listOf("google" to "Google", "Nokia" to "HMD Global", "Sony" to "Sony", "Fairphone" to "Fairphone", "Samson" to "Honorable", "unknown" to "unknown", "" to "")
        for ((brand, maker) in others) assertNull(Makers.find(brand, maker), "$brand by $maker")
    }

    /** The only page that its maker documents. */
    @Test fun samsungsListOpensWhereAppsNeverSleep() {
        val list = Makers.find("samsung", "samsung")!!.second.pages.first()
        assertEquals("com.samsung.android.sm.ACTION_OPEN_CHECKABLE_LISTACTIVITY", list.action)
        assertEquals("com.samsung.android.lool", list.`package`)
        assertEquals(2, list.getIntExtra("activity_type", 0))
    }

    /** A phone may not have a page, or keep it for itself. A button that does nothing would be the worst. */
    @Test fun aPageThatFailsLeadsToTheNext() {
        val pages = Makers.find("honor", "honor")!!.second.pages
        fun opened(has: (Intent) -> Boolean): List<Intent> = buildList {
            var tries = 0
            openFirst(
                object : ContextWrapper(app) {
                    override fun startActivity(intent: Intent) {
                        if (has(intent)) add(intent) else throw if (tries++ % 2 == 0) SecurityException() else ActivityNotFoundException()
                    }
                },
                pages,
            )
        }
        assertSame(pages[0], opened { true }.single(), "one is enough")
        assertSame(pages[1], opened { it !== pages[0] }.single())
        assertSame(pages.last(), opened { it === pages.last() || it.component == null }.single())
        val info = opened { it.component == null }.single()
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, info.action)
        assertEquals("package:${app.packageName}", info.dataString)
        assertEquals(Settings.ACTION_SETTINGS, opened { it.action == Settings.ACTION_SETTINGS }.single().action)
        assertEquals(emptyList(), opened { false }, "and nothing crashes")
    }

    /** Some phones hand Cuelet's settings on to the next phone, and there nobody has changed anything yet. */
    @Test fun aNewPhoneBeginsWithoutTheTick() {
        assertFalse(Makers.isDone(app))
        Makers.done(app, true)
        assertTrue(Makers.isDone(app))
        ShadowBuild.setModel("Another")
        assertFalse(Makers.isDone(app))
    }

    // ---- What Cuelet knows about itself ----

    private fun row(trigger: String, at: Long = 0) = RunLogRow(automationId = 1, name = "Morning", at = at, trigger = trigger, result = "Ran 1 action")

    @Test fun theLastReactionHasItsTime() {
        Clock.useForTest(true)
        val at = LocalDate.now().atTime(7, 30).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        assertNull(lastReaction(emptyList()))
        assertNull(lastReaction(listOf(row("Run Now"), row("Android Auto"))))
        val rows = listOf(row("Run Now", at + 5), row("Android Auto", at + 4), row("Android Auto connected", at), row("Time of Day", at - 200_000_000))
        assertEquals("Cuelet last reacted to a trigger: Today, 07:30", lastReaction(rows))
        I18n.useForTest(true)
        assertEquals("הפעם האחרונה ש-Cuelet הגיבה לטריגר: היום, 07:30", lastReaction(rows)?.filterNot { it in '\u2066'..'\u2069' }, "the lines are still in English")
    }

    /** With the lines that the engine really leaves in the log. Someone's tap proves nothing about the background. */
    @Test fun onlyWhatNobodyTappedCounts() = runBlocking {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        suspend fun rows(count: Int): List<RunLogRow> = withTimeout(5_000) {
            while (app.repo.log.first().size < count) {
                shadowOf(Looper.getMainLooper()).idle()
                delay(20)
            }
            app.repo.log.first()
        }
        fun answer() = app.getSystemService(NotificationManager::class.java).activeNotifications.single { it.notification.actions.orEmpty().isNotEmpty() }
            .notification.actions[0].actionIntent.send()

        var lines = 0
        for (hebrew in listOf(false, true)) {
            I18n.useForTest(hebrew)
            val menu = Automation(
                name = "Test", trigger = Trigger.Charger(), runMode = RunMode.AFTER_CONFIRMATION,
                actions = listOf(Action.ChooseFromMenu("?", listOf(MenuOption("Yes", listOf(Action.CopyToClipboard("c")))))),
            )
            val asks = menu.copy(id = app.repo.save(menu))
            val runs = app.repo.save(menu.copy(runMode = RunMode.IMMEDIATELY, actions = listOf(Action.CopyToClipboard("a"))))
            Engine.onTriggered(app, asks.id, t("Before commute to %s", "Home"))
            rows(++lines)
            answer()
            rows(++lines)
            answer()
            rows(++lines)
            val old = Intent(app, MenuReceiver::class.java).putExtra(MenuReceiver.EXTRA_TOKEN, 5).putExtra(MenuReceiver.EXTRA_OPTION, 0)
            app.sendBroadcast(old.putExtra(ConfirmReceiver.EXTRA_ID, asks.id).putExtra(ConfirmReceiver.EXTRA_WHY, t("Time of Day")))
            rows(++lines)
            AppViewModel(app).runNow(asks.copy(actions = listOf(Action.CopyToClipboard("b"))))
            rows(++lines)
            Engine.onTriggered(app, runs, t("Time of Day"))
            rows(++lines)
            Engine.logSkip(app, asks, t("Before commute to %s", "Home"), t("Skipped: not at %s", "Home"))
            val (tapped, byItself) = rows(++lines).take(7).reversed().partition { lastReaction(listOf(it)) == null }
            val forgotten = t("Not run: what started it was forgotten, because Android closed Cuelet meanwhile")
            assertEquals(
                listOf(t("Waiting for a choice in “%s”", "?"), t("Ran 1 action"), forgotten, t("Ran 1 action")), tapped.map { it.result }, "${tapped.map { it.trigger }}",
            )
            assertEquals(listOf(t("Asked to run"), t("Ran 1 action"), t("Skipped: not at %s", "Home")), byItself.map { it.result }, "${byItself.map { it.trigger }}")
        }
    }

    @Test fun theOutcomeCountsWhatIsWrong() {
        fun of(vararg fine: Boolean?) = outcome(fine.map { Point("", it, "") {} })
        assertEquals(true to "Everything that Cuelet can check here is fine.", of(true, true))
        assertEquals(null to "One moment…", of(true, null), "nothing is promised yet")
        assertEquals(false to "1 thing needs attention.", of(true, false, null))
        assertEquals(false to "2 things need attention.", of(false, true, false))
    }

    /** It may be allowed and yet not run. */
    @Test fun theListenerTellsWhetherItRuns() {
        val listener = Robolectric.buildService(NotifListener::class.java).create()
        listener.get().onListenerConnected()
        assertSame(listener.get(), NotifListener.connected)
        listener.get().onListenerDisconnected()
        assertNull(NotifListener.connected)
        listener.get().onListenerConnected()
        listener.destroy()
        assertNull(NotifListener.connected, "Android ended it")
    }
}

/** The page about it in both designs, reached the way a person gets there. */
@Config(qualifiers = "w412dp-h2400dp-320dpi")
class AlivePageTest : Touches() {
    private val phone = shadowOf(app)
    private val listener = ComponentName(app, NotifListener::class.java)

    private fun unrestrict() = shadowOf(app.getSystemService(PowerManager::class.java)).setIgnoringBatteryOptimizations(app.packageName, true)
    private fun neverPause() = shadowOf(app.packageManager).setAutoRevokeWhitelisted(true)
    private fun notifications() = phone.grantPermissions(Manifest.permission.POST_NOTIFICATIONS)

    /** Another test may have left it running. */
    @Before fun stopListening() {
        Robolectric.buildService(NotifListener::class.java).create().destroy()
    }

    @After fun forget() = I18n.set(app, AppLanguage.SYSTEM)

    private fun tap(words: String) {
        touch(onScreen(words))
        pass(800)
    }

    /** The page that the last tap opened, if any. */
    private fun opened(): Intent? = phone.nextStartedActivity.also { phone.clearNextStartedActivities() }

    private fun comeBack() {
        activity.pause().resume()
        pass(800)
    }

    private fun assertShown(vararg words: String) = words.forEach { assertNotNull(find(it), "“$it” isn't there: ${words()}") }

    /** The page in the new design, with these automations. */
    private fun open(vararg saved: Automation, language: AppLanguage = AppLanguage.ENGLISH) {
        ThemeSettings.setClassic(app, false)
        I18n.set(app, language)
        runBlocking { saved.forEach { app.repo.save(it) } }
        open { model.automations.value != null }
        model.open(Screen.ALIVE)
        pass(800)
    }

    // ---- From one end to the other ----

    private fun oneAfterTheOther(classic: Boolean) {
        ShadowBuild.setBrand("samsung")
        ThemeSettings.setClassic(app, classic)
        start(Action.Vibrate(), count = 1)
        tap("Settings")
        tap("Keep Cuelet Running")
        assertShown("3 things need attention.", "Optimised: Android may delay automations.", AliveWords.forceStop)
        assertTrue(words().any { it.first.startsWith("Android may pause Cuelet if you don't open it") }, "${words()}")
        opened()

        tap("Battery")
        assertEquals(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, opened()?.action)
        unrestrict()
        comeBack()
        assertShown("2 things need attention.", "Unrestricted")
        tap("Battery")
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, opened()?.action)

        tap("Unused apps")
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, opened()?.action)
        neverPause()
        comeBack()
        assertShown("1 thing needs attention.", "Android won't pause Cuelet.")

        tap("Show notifications")
        val question = shadowOf(activity.get()).lastRequestedPermission
        assertEquals(listOf(Manifest.permission.POST_NOTIFICATIONS), question.requestedPermissions.toList())
        notifications()
        activity.get().onRequestPermissionsResult(question.requestCode, question.requestedPermissions, intArrayOf(PackageManager.PERMISSION_GRANTED))
        pass(800)
        assertShown("Everything that Cuelet can check here is fine.", "Allowed")

        tap("Open Samsung Settings")
        assertEquals("com.samsung.android.sm.ACTION_OPEN_CHECKABLE_LISTACTIVITY", opened()?.action)
        tap("Open App Info")
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, opened()?.action)

        tap("I Did This")
        assertTrue(Makers.isDone(app))
        back()
        tap("Keep Cuelet Running")
        tap("I Did This")
        assertFalse(Makers.isDone(app), "it was still ticked")
        tap(if (classic) "Back" else "Settings")
        assertEquals(listOf(Screen.SETTINGS), model.screens)
    }

    @Test fun theNewDesignLeadsToEachSetting() = oneAfterTheOther(classic = false)
    @Test fun theClassicDesignLeadsToEachSetting() = oneAfterTheOther(classic = true)

    /** Three rows with a check mark, and nothing that asks for more. */
    @Test fun aPixelHasNothingToDo() {
        ShadowBuild.setBrand("google")
        ShadowBuild.setManufacturer("Google")
        unrestrict()
        neverPause()
        notifications()
        open(Automation(trigger = Trigger.Charger(), actions = listOf(Action.Vibrate())))
        for (classic in listOf(false, true)) {
            ThemeSettings.setClassic(app, classic)
            pass(800)
            assertEquals(
                setOf(
                    if (classic) "Back" else "Automation", "Keep Cuelet Running", "Everything that Cuelet can check here is fine.", "Battery", "Unrestricted", "Unused apps",
                    "Android won't pause Cuelet.", "Show notifications", "Allowed", AliveWords.forceStop,
                ),
                words().map { it.first }.toSet(),
            )
        }
    }

    /** A phone that knows neither the question about the battery nor the maker's pages. */
    @Test fun aMissingPageIsReplacedByAnother() {
        ShadowBuild.setBrand("Xiaomi")
        open()
        val info = ComponentName("com.android.settings", "com.android.settings.Info")
        shadowOf(app.packageManager).addActivityIfNotPresent(info)
        shadowOf(app.packageManager).addIntentFilterForActivity(
            info, IntentFilter(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply { addCategory(Intent.CATEGORY_DEFAULT); addDataScheme("package") },
        )
        phone.checkActivities(true)
        for (button in listOf("Battery", "Open Xiaomi Settings")) {
            opened()
            tap(button)
            assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, opened()?.action, button)
        }
    }

    // ---- Single things ----

    /** What the person chose for the battery is worse than what Android does by itself. */
    @Test fun aRestrictedAppIsToldSo() {
        unrestrict()
        neverPause()
        notifications()
        shadowOf(app.getSystemService(ActivityManager::class.java)).setBackgroundRestricted(true)
        open()
        opened()
        assertShown("1 thing needs attention.")
        tap("Battery")
        assertTrue(words().any { it.first.startsWith("Restricted: ") }, "${words()}")
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, opened()?.action)
    }

    private val onMessage = Automation(name = "Message", trigger = Trigger.Message(), actions = listOf(Action.Vibrate()))
    private val onApp = Automation(name = "App", trigger = Trigger.App(), actions = listOf(Action.Vibrate()))

    /** Android may have ended what is allowed. It also never pauses an app that may read notifications. */
    @Test fun aServiceThatDoesNotRunIsNoticed() {
        unrestrict()
        notifications()
        open(onMessage, onApp.copy(enabled = false))
        assertNull(find("Accessibility (App trigger)"), "nothing that is on needs it")
        assertShown("Notification access", helpFor(Permissions.NOTIFICATION_ACCESS)!!, "2 things need attention.")
        assertEquals(0, ShadowNotificationListenerService.getRebindRequestCount())

        shadowOf(app.getSystemService(NotificationManager::class.java)).setNotificationListenerAccessGranted(listener, true)
        comeBack()
        assertShown("Android won't pause Cuelet.")
        assertEquals(2, words().count { it.first == "One moment…" }, "in its row and at the top: ${words()}")
        assertEquals(1, ShadowNotificationListenerService.getRebindRequestCount(), "Cuelet asks for it by itself")
        Thread.sleep(5_000) // this wait goes by the real clock
        until("it isn't there") { find("Allowed, but it isn't running. On the page that opens, turn it off and on again.") != null }
        assertShown("1 thing needs attention.")
        opened()
        tap("Notification access")
        assertEquals(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS, opened()?.action)

        for (classic in listOf(false, true)) {
            ThemeSettings.setClassic(app, classic)
            val service = Robolectric.buildService(NotifListener::class.java).create()
            service.get().onListenerConnected()
            pass(800)
            assertShown("Running and allowed.", "Everything that Cuelet can check here is fine.")
            service.destroy()
            pass(100)
            assertNull(find("Running and allowed."), "it is gone again")
        }
    }

    /** The same goes for the other one. */
    @Test fun theAppTriggersServiceIsLookedAfterToo() {
        unrestrict()
        notifications()
        val on = ComponentName(app, AppWatchService::class.java).flattenToString()
        Settings.Secure.putString(app.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, on)
        val service = Robolectric.setupService(AppWatchService::class.java)
        AppWatchService::class.java.getDeclaredMethod("onServiceConnected").apply { isAccessible = true }.invoke(service)
        open(onApp)
        assertShown("Android won't pause Cuelet.", "Accessibility (App trigger)", "Running and allowed.", "Everything that Cuelet can check here is fine.")
        service.onDestroy()
        pass(100)
        assertNull(find("Running and allowed."))
    }

    /** The other way there, and back. */
    @Test fun theNoteOnTheAutomationTabLeadsThere() {
        start(Action.Vibrate(), count = 1, trigger = Trigger.Charger())
        tap("Automation")
        assertShown("Let automations run in the background")
        tap("More")
        assertEquals(listOf(Screen.ALIVE), model.screens)
        tap("Automation")
        assertEquals(emptyList(), model.screens)
        opened()
        tap("Allow")
        assertEquals(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, opened()?.action)
    }

    /** The makers' words are English in between, but nothing else is. */
    @Test fun inHebrewItIsHebrew() {
        ShadowBuild.setBrand("Xiaomi")
        shadowOf(app.getSystemService(ActivityManager::class.java)).setBackgroundRestricted(true)
        open(onMessage, onApp, language = AppLanguage.HEBREW)
        for (classic in listOf(false, true)) {
            ThemeSettings.setClassic(app, classic)
            pass(800)
            val english = words().map { it.first }.filter { said -> said.none { it in 'א'..'ת' } }
            assertEquals(listOf("Xiaomi"), english)
            assertShown("5 דברים דורשים טיפול.", "פתיחת ההגדרות של Xiaomi", "עשיתי את זה")
        }
    }
}
