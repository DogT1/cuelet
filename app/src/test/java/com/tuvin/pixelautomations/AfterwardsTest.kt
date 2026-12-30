package com.tuvin.pixelautomations

import android.Manifest
import android.app.AlarmManager
import android.app.AutomaticZenRule
import android.app.Notification
import android.app.NotificationManager
import android.app.UiModeManager
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.content.ClipboardManager
import android.hardware.camera2.CameraManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioManager.RINGER_MODE_NORMAL
import android.media.AudioManager.RINGER_MODE_SILENT
import android.media.AudioManager.RINGER_MODE_VIBRATE
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Looper
import android.provider.Settings
import android.service.notification.Condition
import android.view.accessibility.AccessibilityEvent
import androidx.compose.ui.geometry.Offset
import androidx.test.core.app.ApplicationProvider
import com.google.common.collect.ImmutableList
import com.tuvin.pixelautomations.actions.Afterwards
import com.tuvin.pixelautomations.actions.Details
import com.tuvin.pixelautomations.actions.Held
import com.tuvin.pixelautomations.actions.PhoneState
import com.tuvin.pixelautomations.actions.Ringing
import com.tuvin.pixelautomations.actions.ShizukuShell
import com.tuvin.pixelautomations.actions.Torch
import com.tuvin.pixelautomations.actions.after
import com.tuvin.pixelautomations.actions.before
import com.tuvin.pixelautomations.actions.isOver
import com.tuvin.pixelautomations.actions.type
import com.tuvin.pixelautomations.actions.unread
import com.tuvin.pixelautomations.actions.without
import com.tuvin.pixelautomations.editor.AppViewModel
import com.tuvin.pixelautomations.editor.Draft
import com.tuvin.pixelautomations.editor.Editing
import com.tuvin.pixelautomations.editor.backNote
import com.tuvin.pixelautomations.engine.AlarmReceiver
import com.tuvin.pixelautomations.engine.AppWatchService
import com.tuvin.pixelautomations.engine.AutomationService
import com.tuvin.pixelautomations.engine.ConfirmReceiver
import com.tuvin.pixelautomations.engine.Engine
import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.model.AlarmEvent
import com.tuvin.pixelautomations.model.AppRef
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.AutomationJson
import com.tuvin.pixelautomations.model.BtDevice
import com.tuvin.pixelautomations.model.CallEvent
import com.tuvin.pixelautomations.model.Condition.BatteryAbove
import com.tuvin.pixelautomations.model.Condition.Chance
import com.tuvin.pixelautomations.model.Internet
import com.tuvin.pixelautomations.model.LevelCondition
import com.tuvin.pixelautomations.model.MenuOption
import com.tuvin.pixelautomations.model.Place
import com.tuvin.pixelautomations.model.PutBack
import com.tuvin.pixelautomations.model.Radio
import com.tuvin.pixelautomations.model.RingerMode
import com.tuvin.pixelautomations.model.RunMode
import com.tuvin.pixelautomations.model.SleepPhase
import com.tuvin.pixelautomations.model.SolarEvent
import com.tuvin.pixelautomations.model.TimeWindow
import com.tuvin.pixelautomations.model.Toggle
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.model.Turn
import com.tuvin.pixelautomations.model.VolumeStream
import com.tuvin.pixelautomations.model.end
import com.tuvin.pixelautomations.model.label
import com.tuvin.pixelautomations.setup.AppLanguage
import com.tuvin.pixelautomations.setup.Clock
import com.tuvin.pixelautomations.setup.I18n
import com.tuvin.pixelautomations.triggers.AppTracker
import com.tuvin.pixelautomations.triggers.AppTrigger
import com.tuvin.pixelautomations.triggers.ArriveLeaveTrigger
import com.tuvin.pixelautomations.triggers.BatteryLevelTrigger
import com.tuvin.pixelautomations.triggers.ChargerTrigger
import com.tuvin.pixelautomations.triggers.SleepRules
import com.tuvin.pixelautomations.triggers.TimeOfDayTrigger
import com.tuvin.pixelautomations.ui.ThemeSettings
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.AudioDeviceInfoBuilder
import org.robolectric.shadows.ShadowAudioManager
import org.robolectric.shadows.ShadowCameraCharacteristics
import org.robolectric.shadows.ShadowNotificationManager
import org.robolectric.shadows.ShadowUIModeManager
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.concurrent.thread
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val QUIET = NotificationManager.INTERRUPTION_FILTER_PRIORITY
private const val LOUD = NotificationManager.INTERRUPTION_FILTER_ALL

/**
 * The ringer and Do Not Disturb, tied to each other as in Android's own code (AudioService and ZenModeHelper of Android 14 and 15): each may
 * change the other, and some of that takes a moment to show.
 */
private object Android {
    /** What it is without Do Not Disturb. */
    @Volatile var ringer = RINGER_MODE_NORMAL
    private var own = false
    private var silent = false // comes with a silent ringer, and up to Android 14 also when an app turns it on
    var others = false
        set(to) = turn { field = to }
    val quiet get() = own || silent || others
    private var turned = 0L
    private val app: App get() = ApplicationProvider.getApplicationContext()

    private fun turn(change: () -> Unit) {
        val before = quiet
        change()
        if (quiet != before) turned = System.nanoTime()
    }

    private fun end() {
        own = false
        silent = false
        others = false
    }

    fun reset() {
        end()
        ringer = RINGER_MODE_NORMAL
        settle()
    }

    /** Android writes down what the ringer is, but not at once. */
    fun settle() {
        Thread.sleep(60)
        Settings.Global.putInt(app.contentResolver, Settings.Global.MODE_RINGER, ringer)
    }

    @Implements(AudioManager::class)
    class Sound : ShadowAudioManager() {
        @Implementation public override fun getRingerMode(): Int {
            val seen = if (System.nanoTime() - turned < 50_000_000) !quiet else quiet
            return if (seen) RINGER_MODE_SILENT else ringer
        }

        @Implementation public override fun setRingerMode(mode: Int) {
            if (mode != RINGER_MODE_SILENT) {
                end()
                ringer = mode
            } else if (ringerMode != RINGER_MODE_SILENT) {
                if (!quiet) silent = true
                if (ringer != RINGER_MODE_VIBRATE) ringer = mode
            }
            turned = 0
            thread { settle() }
        }

        /** How loud a silent phone would ring can't be read. When it rings again, it does so with 1 at least. */
        @Implementation public override fun getStreamVolume(stream: Int): Int {
            val level = super.getStreamVolume(stream)
            return if (stream !in rings) level else if (quiet || ringer != RINGER_MODE_NORMAL) 0 else if (stream == AudioManager.STREAM_RING) maxOf(1, level) else level
        }
        @Implementation public override fun setStreamVolume(stream: Int, volume: Int, flags: Int) {
            super.setStreamVolume(stream, volume, flags)
            if (stream != AudioManager.STREAM_RING) return
            ringer = if (volume == 0) RINGER_MODE_VIBRATE else RINGER_MODE_NORMAL
            thread { settle() }
        }

        private val rings = listOf(AudioManager.STREAM_RING, AudioManager.STREAM_NOTIFICATION)
    }

    /** From Android 15 on every app has its own Do Not Disturb, and the phone is quiet while one of them is on. */
    @Implements(NotificationManager::class)
    class Notices : ShadowNotificationManager() {
        @Implementation public override fun setInterruptionFilter(filter: Int) = turn {
            if (Build.VERSION.SDK_INT >= 35) own = filter != LOUD else if (filter == LOUD) end() else silent = true
        }
        @Implementation public override fun getCurrentInterruptionFilter() = if (quiet) QUIET else LOUD
        @Suppress("DEPRECATION")
        @Implementation public override fun getAutomaticZenRules(): Map<String, AutomaticZenRule> =
            mapOf("mine" to AutomaticZenRule("Cuelet", null, Uri.EMPTY, QUIET, true))
        @Implementation(minSdk = 35) fun getAutomaticZenRuleState(id: String) = if (id == "mine" && own) Condition.STATE_TRUE else Condition.STATE_FALSE
    }
}

/** “Put It Back Afterwards” and “Only Once”: what ends what a trigger began, what goes back then, and what turns itself off. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = App::class)
class AfterwardsTest {
    private val app: App = ApplicationProvider.getApplicationContext()
    private val sound = app.getSystemService(AudioManager::class.java)
    private val notices = app.getSystemService(NotificationManager::class.java)
    private val charger = Trigger.Charger(true)
    private val home = Place("Home", 32.0, 34.8)

    @Before fun clock() = Clock.useForTest(true)

    @After fun close() {
        endRuns()
        Engine.asked.clear()
        I18n.useForTest(false)
    }

    private suspend fun until(what: String, check: suspend () -> Boolean) {
        withTimeoutOrNull(8_000) {
            while (!check()) {
                shadowOf(Looper.getMainLooper()).idle()
                delay(10)
            }
            true
        } ?: throw AssertionError("never: $what. In the log: ${lines()}")
    }

    /** What the log says, the last line at the end. */
    private suspend fun lines() = app.repo.log.first().sortedBy { it.id }.map { "${it.trigger}: ${it.result}" }

    private suspend fun save(
        vararg steps: Action, trigger: Trigger = charger, once: Boolean = false, putBack: PutBack? = PutBack(), mode: RunMode = RunMode.IMMEDIATELY, name: String = "Test",
    ): Automation {
        val a = Automation(0, name, true, trigger, steps.toList(), mode, notifyWhenRun = false, once = once, putBack = putBack)
        return a.copy(id = app.repo.save(a))
    }

    private suspend fun on(id: Long) = assertNotNull(app.repo.get(id)).enabled

    private suspend fun charge(on: Boolean) {
        Engine.onEvent(app, if (on) "Charger connected" else "Charger disconnected") { a -> (a.trigger as? Trigger.Charger)?.let { ChargerTrigger.matches(it, on) } == true }
        if (on) until("the runs are over") { Engine.runs.isEmpty() }
    }

    private suspend fun app(opened: Boolean, pkg: String = "a.b") {
        val event = if (opened) AppTracker.Event.Opened(pkg) else AppTracker.Event.Closed(pkg)
        Engine.onEvent(app, if (opened) "Opened $pkg" else "Closed $pkg") { a -> (a.trigger as? Trigger.App)?.let { AppTrigger.matches(it, event) } == true }
        if (opened) until("the runs are over") { Engine.runs.isEmpty() }
    }

    private var VolumeStream.level
        get() = sound.getStreamVolume(type)
        set(to) = sound.setStreamVolume(type, to, 0)
    private var dnd
        get() = notices.currentInterruptionFilter
        set(to) = notices.setInterruptionFilter(to)
    private val modeAndLevel = listOf(Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS)
    private var brightness
        get() = modeAndLevel.map { Settings.System.getInt(app.contentResolver, it) }
        set(to) = modeAndLevel.zip(to).forEach { (key, value) -> Settings.System.putInt(app.contentResolver, key, value) }

    // ---- The rules ----

    private val apps = listOf(AppRef("a.b", "Maps"))
    private val phones = listOf(BtDevice("aa:bb", "Buds"))

    @Test fun everyReasonThatLastsHasItsEnd() {
        fun ends(trigger: Trigger) = trigger.end()?.label()
        assertEquals("When charger is disconnected", ends(Trigger.Charger(true)))
        assertEquals("When charger is connected", ends(Trigger.Charger(false)))
        assertEquals("When battery rises above 20%", ends(Trigger.BatteryLevel(LevelCondition.FALLS_BELOW, 20)))
        assertEquals("When battery falls below 80%", ends(Trigger.BatteryLevel(LevelCondition.RISES_ABOVE, 80)))
        assertEquals("When Battery Saver is turned off", ends(Trigger.LowPowerMode(true)))
        assertEquals("When Airplane Mode is turned on", ends(Trigger.AirplaneMode(false)))
        assertEquals("When Do Not Disturb turns off", ends(Trigger.Focus(true)))
        assertEquals("When Buds disconnects", ends(Trigger.Bluetooth(phones, true)))
        assertEquals("When phone leaves Office", ends(Trigger.WiFi(listOf("Office"), true)))
        assertEquals("When Android Auto disconnects", ends(Trigger.AndroidAuto(true)))
        assertEquals("When Maps is closed", ends(Trigger.App(apps, opened = true, closed = false)))
        assertEquals("When a workout ends on the watch", ends(Trigger.Workout(emptyList(), true)))
        assertEquals("When waking up", ends(Trigger.Sleep(SleepPhase.BEDTIME, TimeWindow(22 * 60, 7 * 60))), "whenever that is")
        assertEquals("When I leave Home", ends(Trigger.Arrive(home, TimeWindow(8 * 60, 9 * 60))), "at any time")
        assertEquals("When I arrive at Home", ends(Trigger.Leave(home)))
        assertEquals("When an alarm is stopped", ends(Trigger.Alarm(AlarmEvent.GOES_OFF)))
        assertEquals(Trigger.TimeOfDay(7, 0), Trigger.TimeOfDay(22, 30).end())
        assertEquals(Trigger.TimeOfDay(23, 15), Trigger.TimeOfDay(0, 0, solar = SolarEvent.SUNSET).end(23 * 60 + 15))

        listOf(
            Trigger.Manual, Trigger.Nfc("04", "Desk"), Trigger.Message(), Trigger.Email(), Trigger.Notification(), Trigger.Transaction(), Trigger.SoundRecognition(),
            Trigger.BeforeCommute(home, home, 8, 0), Trigger.BatteryLevel(LevelCondition.EQUALS, 50), Trigger.Alarm(AlarmEvent.SNOOZED), Trigger.Alarm(AlarmEvent.STOPPED),
            Trigger.Sleep(SleepPhase.WAKING_UP), Trigger.App(apps, opened = true, closed = true), Trigger.App(apps, opened = false, closed = true),
        ).forEach { assertNull(it.end(), "$it") }
    }

    /** What ends something is found like what starts something, so the same rules have to say yes. */
    @Test fun theEndIsAnEventLikeAnyOther() {
        val low = Trigger.BatteryLevel(LevelCondition.FALLS_BELOW, 20).end() as Trigger.BatteryLevel
        assertEquals(listOf(false, true, false), listOf(19 to 20, 20 to 21, 21 to 22).map { (from, to) -> BatteryLevelTrigger.matches(low, from, to) })
        val asleep = Trigger.Sleep(SleepPhase.BEDTIME, TimeWindow(22 * 60, 7 * 60)).end() as Trigger.Sleep
        assertTrue(SleepRules.matchesModeChange(asleep, modeOn = false, 11 * 60), "on a Sunday")
        assertFalse(SleepRules.matchesModeChange(asleep, modeOn = true, 11 * 60))
        val there = Trigger.Arrive(home, TimeWindow(8 * 60, 9 * 60)).end()!!
        assertTrue(ArriveLeaveTrigger.matches(there, entered = false, 17 * 60))
        assertFalse(ArriveLeaveTrigger.matches(there, entered = true, 17 * 60))
        assertTrue(ArriveLeaveTrigger.matches(Trigger.Leave(home).end()!!, entered = true, 17 * 60))
    }

    @Test fun theChosenTimeMayBeAfterMidnight() {
        val evening = ZonedDateTime.of(2026, 10, 27, 22, 30, 0, 0, ZoneId.of("Asia/Jerusalem"))
        fun end(until: Int) = TimeOfDayTrigger.nextOccurrence(evening, Trigger.TimeOfDay(22, 30).end(until) as Trigger.TimeOfDay)
        assertEquals(evening.plusHours(8).plusMinutes(30), end(7 * 60))
        assertEquals(evening.plusMinutes(1), end(22 * 60 + 31))
        assertEquals(evening.plusDays(1), end(22 * 60 + 30), "the same time is a whole day")
    }

    /** An alarm can come late. In autumn the sun sets earlier every day, so within the day before a sunset there is another one. */
    @Test fun theStartIsTheLastOneThatWasDue() {
        val noon = ZonedDateTime.of(2026, 10, 27, 12, 0, 0, 0, ZoneId.of("Asia/Jerusalem"))
        val sunset = Trigger.TimeOfDay(0, 0, solar = SolarEvent.SUNSET, lat = home.lat, lng = home.lng)
        val today = TimeOfDayTrigger.nextFire(noon, sunset)!!
        assertEquals(listOf(today, today), listOf(1L, 900L).map { TimeOfDayTrigger.lastFire(today.plusSeconds(it), sunset) })
        assertEquals(noon.minusHours(13), TimeOfDayTrigger.lastFire(noon, Trigger.TimeOfDay(23, 0)))
        assertNull(TimeOfDayTrigger.lastFire(noon, Trigger.TimeOfDay(23, 0, setOf(5))), "not within a day")
    }

    @Test fun onlyOnceIsNotDaily() {
        assertEquals("At 08:00, once", Trigger.TimeOfDay(8, 0).label(once = true))
        assertEquals("At sunset, once", Trigger.TimeOfDay(0, 0, (1..7).toSet(), SolarEvent.SUNSET).label(once = true))
        assertEquals("At 08:00, weekdays", Trigger.TimeOfDay(8, 0, (1..5).toSet()).label(once = true), "the first of them")
        assertEquals("At 08:00, once", Automation(trigger = Trigger.TimeOfDay(8, 0), once = true).title)
        assertEquals("At 08:00, daily", Automation(trigger = Trigger.TimeOfDay(8, 0)).title)
        I18n.useForTest(true)
        assertEquals("ב-08:00, פעם אחת", Trigger.TimeOfDay(8, 0).label(once = true))
    }

    /** The first value counts, whatever the steps do with it after that. */
    @Test fun theFirstValueIsRemembered() {
        var held = emptyList<Held>().before(1, "a", "7")
        assertEquals(listOf(Held(1, "a", "7")), held, "known before the step, in case Android ends the app in the middle of it")
        held = held.after(1, "a", "4").before(1, "b", "x").after(1, "b", "y").before(1, "a", "4").after(1, "a", "2")
        assertEquals(listOf(Held(1, "b", "x", "y"), Held(1, "a", "7", "2")), held, "the one that was changed last is at the end")
    }

    /** Whichever of them is over last puts back what was there before the first. */
    @Test fun twoThatOverlapHandOnWhatTheyFound() {
        val both = emptyList<Held>().before(1, "a", "7").after(1, "a", "4").before(2, "a", "4").after(2, "a", "2")
        assertEquals(listOf(Held(2, "a", "7", "2")), both.without(1, "a"))
        assertEquals(listOf(Held(1, "a", "7", "4")), both.without(2, "a"))
        assertEquals(listOf(Held(2, "a", "7", "2"), Held(1, "a", "2", "5")), both.before(1, "a", "2").after(1, "a", "5"), "the first one changes it once more")
        val between = emptyList<Held>().before(1, "a", "7").after(1, "a", "4").before(2, "a", "5").after(2, "a", "2")
        assertEquals(listOf(Held(2, "a", "5", "2")), between.without(1, "a"), "someone chose the 5 in between")
        val three = both.before(3, "a", "2").after(3, "a", "1").before(3, "b", "x")
        assertEquals(listOf(Held(1, "a", "7", "4"), Held(3, "a", "4", "1"), Held(3, "b", "x")), three.without(2, "a"))
    }

    /** Android changes some settings along with others. Those that it left alone are none of ours. */
    @Test fun whatChangesAlongIsRememberedOnlyIfItDid() {
        val before = emptyList<Held>().before(1, "a", "7").before(1, "b", "x", side = true)
        assertEquals(listOf(Held(1, "a", "7", "4")), before.after(1, "a", "4").after(1, "b", "x"))
        val along = before.after(1, "a", "4").after(1, "b", "y")
        assertEquals(listOf(Held(1, "a", "7", "4"), Held(1, "b", "x", "y", side = true)), along)
        assertEquals(along, along.before(1, "b", "z", side = true).after(1, "b", "y"), "and once more, without a change")
        assertEquals(Held(1, "b", "x", "z"), along.before(1, "b", "y").after(1, "b", "z").last(), "now a step wants it")
    }

    /** Nobody can read how loud a silent phone would ring. */
    @Test fun theVolumesOfASilentPhoneAreRemembered() {
        val vibrates = emptyList<Held>().before(1, "ring", "5", side = true).after(1, "ring", null)
        assertEquals(listOf(Held(1, "ring", "5", "0", side = true)), vibrates)
        assertEquals("5", vibrates.unread("ring"))
        assertNull(vibrates.unread("notification"), "nobody knows")
        val loud = vibrates.before(2, "ring", "5").after(2, "ring", "7")
        assertEquals("7", loud.unread("ring"))
        assertEquals(loud, loud.before(2, "ring", "7", side = true).after(2, "ring", null), "silenced after that, it still is what the step chose")
    }

    private val phone = PhoneState(batteryPercent = 50, charging = false, ssid = null, minuteOfDay = 12 * 60, dayOfWeek = 1, dndOn = false)

    /** What happened while Android had closed the app, as far as the phone still shows it. */
    @Test fun whatIsOverByNowCanBeSeen() {
        fun over(trigger: Trigger, now: PhoneState, restarted: Boolean = false) = trigger.isOver(now, restarted)
        assertTrue(over(Trigger.Charger(true), phone))
        assertFalse(over(Trigger.Charger(true), phone.copy(charging = true)))
        val low = Trigger.BatteryLevel(LevelCondition.FALLS_BELOW, 20)
        assertEquals(listOf(false, false, true), listOf(19, 20, 21).map { over(low, phone.copy(batteryPercent = it)) })
        val high = Trigger.BatteryLevel(LevelCondition.RISES_ABOVE, 80)
        assertEquals(listOf(true, false, false), listOf(79, 80, 81).map { over(high, phone.copy(batteryPercent = it)) })
        assertTrue(over(Trigger.LowPowerMode(true), phone))
        assertTrue(over(Trigger.AirplaneMode(true), phone))
        assertTrue(over(Trigger.Focus(true), phone))
        assertFalse(over(Trigger.Focus(true), phone.copy(dndOn = true)))
        val asleep = Trigger.Sleep(SleepPhase.BEDTIME, TimeWindow(22 * 60, 7 * 60))
        assertTrue(over(asleep, phone))
        assertFalse(over(asleep, phone.copy(dndOn = true)), "sleeping in")
        assertFalse(over(asleep, phone.copy(minuteOfDay = 60)), "phones that show bedtime in a notification may not turn on Do Not Disturb")

        val office = Trigger.WiFi(listOf("Office"), true)
        assertFalse(over(office, phone.copy(ssid = "Office", internet = Internet.WIFI)))
        assertTrue(over(office, phone.copy(ssid = "Home", internet = Internet.WIFI)))
        assertTrue(over(office, phone.copy(internet = Internet.MOBILE)))
        assertFalse(over(office, phone.copy(internet = Internet.WIFI)), "Android doesn't say which one it is")
        assertTrue(over(Trigger.WiFi(emptyList(), false), phone.copy(internet = Internet.WIFI)))
        val buds = Trigger.Bluetooth(phones, true)
        assertFalse(over(buds, phone), "not every device is seen while it is connected")
        assertTrue(over(buds, phone, restarted = true))
        assertFalse(over(buds, phone.copy(bluetooth = setOf("AA:BB")), restarted = true))
        assertTrue(over(buds.copy(connected = false), phone.copy(bluetooth = setOf("AA:BB"))))
        val maps = Trigger.App(apps, opened = true, closed = false)
        assertFalse(over(maps, phone), "nobody knows which app is in front")
        assertFalse(over(maps, phone.copy(foregroundApp = "a.b")))
        assertTrue(over(maps, phone.copy(foregroundApp = "c.d")))
        for (what in listOf(maps, Trigger.AndroidAuto(true), Trigger.Alarm(AlarmEvent.GOES_OFF))) assertTrue(over(what, phone, restarted = true), "$what")
        for (what in listOf(Trigger.Arrive(home), Trigger.Leave(home), Trigger.Workout(), Trigger.AndroidAuto(true))) assertFalse(over(what, phone), "$what")
    }

    @Test fun headphonesACallAndTheScreenAreOverToo() = runBlocking {
        assertEquals("When headphones disconnect", Trigger.Headphones(true).end()?.label())
        assertEquals("When a call ends", Trigger.Call(CallEvent.BEGINS).end()?.label())
        listOf(Trigger.Every(), Trigger.Call(), Trigger.Call(CallEvent.MISSED), Trigger.Call(CallEvent.ENDS)).forEach { assertNull(it.end(), "$it") }
        assertEquals(listOf(true, false), listOf(false, true).map { Trigger.Headphones(true).isOver(phone.copy(headphones = it), restarted = false) })
        assertEquals(listOf(true, false), listOf(false, true).map { Trigger.Call(CallEvent.BEGINS).isOver(phone.copy(onCall = it), restarted = false) })

        val names = listOf(Settings.System.USER_ROTATION, Settings.System.ACCELEROMETER_ROTATION, Settings.System.SCREEN_OFF_TIMEOUT)
        fun now() = names.map { Settings.System.getInt(app.contentResolver, it, -1) }
        Settings.System.putInt(app.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 1)
        Settings.System.putInt(app.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, 30_000)
        save(Action.RotateScreen(Turn.SIDEWAYS), Action.ScreenTimeout(0))
        charge(true)
        assertEquals(listOf(1, 0, Int.MAX_VALUE), now())
        charge(false)
        assertEquals(listOf(-1, 1, 30_000), now(), "there was no angle before")
        assertEquals("Charger disconnected: Put back: Screen Timeout, Screen Rotation", lines().last())
    }

    // ---- With the engine ----

    private fun light() {
        val camera = ShadowCameraCharacteristics.newCameraCharacteristics()
        shadowOf(camera).set(CameraCharacteristics.FLASH_INFO_AVAILABLE, true)
        shadowOf(app.getSystemService(CameraManager::class.java)).addCamera("0", camera)
    }

    @Test fun whatTheStepsChangedGoesBack() = runBlocking {
        light()
        Torch.set(app, Toggle.OFF)
        VolumeStream.MEDIA.level = 9
        VolumeStream.ALARM.level = 3
        brightness = listOf(1, 77)
        save(
            Action.SetVolume(VolumeStream.MEDIA, 40), Action.SetVolume(VolumeStream.ALARM, 100), Action.SetDnd(true), Action.Brightness(50), Action.Flashlight(Toggle.ON),
            Action.Vibrate(),
        )
        fun all() = listOf(VolumeStream.MEDIA.level, VolumeStream.ALARM.level, dnd, brightness, Torch.isOn(app))
        charge(true)
        assertEquals(listOf(6, 7, QUIET, listOf(0, 127), true), all())
        charge(false)
        assertEquals(listOf(9, 3, LOUD, listOf(1, 77), false), all())
        assertEquals(
            listOf("Charger connected: Ran 6 actions", "Charger disconnected: Put back: Do Not Disturb, Flashlight, Brightness, Alarm volume, Media volume"), lines(),
        )
        assertEquals(emptyList(), Afterwards.going(app))
        charge(false)
        assertEquals(2, lines().size, "only once")
    }

    @Test fun whatThePersonChangesMeanwhileStays() = runBlocking {
        VolumeStream.MEDIA.level = 9
        VolumeStream.RING.level = 5
        save(Action.SetVolume(VolumeStream.MEDIA, 40), Action.SetVolume(VolumeStream.RING, 100), Action.SetDnd(true))
        charge(true)
        VolumeStream.MEDIA.level = 12
        VolumeStream.RING.level = 5
        charge(false)
        assertEquals(listOf(12, 5, LOUD), listOf(VolumeStream.MEDIA.level, VolumeStream.RING.level, dnd))
        assertEquals("Charger disconnected: Put back: Do Not Disturb · Left as it is, because it was changed meanwhile: Media volume", lines().last())
        assertEquals(emptyList(), Afterwards.going(app))
    }

    /** Without the option, and for a run by hand, everything stays. */
    @Test fun onlyWhatWasAskedForGoesBack() = runBlocking {
        VolumeStream.MEDIA.level = 9
        val a = save(Action.SetVolume(VolumeStream.MEDIA, 40), putBack = null)
        charge(true)
        charge(false)
        assertEquals(6, VolumeStream.MEDIA.level)
        val b = a.copy(putBack = PutBack(), actions = listOf(Action.SetVolume(VolumeStream.MEDIA, 100), Action.Wait(3_600))).also { app.repo.save(it) }
        AppViewModel(app).runNow(b)
        until("the step") { VolumeStream.MEDIA.level == 15 }
        charge(false)
        assertEquals(15, VolumeStream.MEDIA.level)
        assertEquals(setOf(a.id), Engine.runs, "it goes on")
        assertEquals(1, lines().size)
    }

    /**
     * What is left of [steps] in the ringer and in Do Not Disturb after the charger has gone, and what the log says then. [others]: a schedule had
     * turned that on before.
     */
    private suspend fun leaves(vararg steps: Action, ringer: Int = RINGER_MODE_NORMAL, others: Boolean = false, meanwhile: () -> Unit = {}): String {
        Android.reset()
        VolumeStream.RING.level = 5
        Android.ringer = ringer
        Android.others = others
        Android.settle()
        val a = save(*steps)
        charge(true)
        meanwhile()
        Android.settle()
        val before = lines()
        charge(false)
        app.repo.delete(a.id)
        val quiet = if (Android.others) "theirs" else if (Android.quiet) "quiet" else "loud"
        Android.others = false
        Android.settle()
        if (sound.ringerMode == RINGER_MODE_NORMAL) assertEquals(5, VolumeStream.RING.level, "its volume")
        val log = lines().drop(before.size).joinToString().substringAfter(": ").ifEmpty { null }
        return listOfNotNull(listOf("silent", "vibrates", "rings")[Android.ringer], quiet, log).joinToString()
    }

    private val silent = Action.SetRinger(RingerMode.SILENT)
    private val vibrate = Action.SetRinger(RingerMode.VIBRATE)
    private val ring = Action.SetRinger(RingerMode.NORMAL)

    /** From Android 15 on, an app can't have a silent ringer without Do Not Disturb, and only the ringer can end that. */
    private val old get() = Build.VERSION.SDK_INT < 35

    /** Silent turns Do Not Disturb on as well. That has to go with it, or nobody would hear the phone the next day. */
    @Test
    @Config(sdk = [34, 35], shadows = [Android.Sound::class, Android.Notices::class])
    fun whatChangesAlongGoesBackToo() = runBlocking {
        val both = if (old) "Do Not Disturb, Ringer" else "Ringer"
        assertEquals("rings, loud, Put back: $both", leaves(silent))
        assertEquals("vibrates, loud, Put back: $both", leaves(silent, ringer = RINGER_MODE_VIBRATE))
        assertEquals("rings, loud, Put back: Ringer", leaves(vibrate))
        assertEquals("rings, loud, Put back: Do Not Disturb, Ringer", leaves(vibrate, Action.SetDnd(true)))
        assertEquals("rings, loud, Put back: Do Not Disturb, Ring volume", leaves(Action.SetDnd(true), Action.SetVolume(VolumeStream.RING, 100)))
        assertEquals("rings, loud, Put back: Ring volume", leaves(Action.SetVolume(VolumeStream.RING, 0)), "without a volume it vibrates")
        assertEquals("vibrates, loud, Put back: Ringer", leaves(Action.SetVolume(VolumeStream.RING, 100), ringer = RINGER_MODE_VIBRATE))
        assertEquals("silent, ${if (old) "loud" else "quiet"}, Put back: Ringer", leaves(ring, ringer = RINGER_MODE_SILENT))
    }

    /** A volume that goes back would make it ring again. */
    @Test
    @Config(sdk = [34, 35], shadows = [Android.Sound::class, Android.Notices::class])
    fun whoWantsItToVibrateMeanwhileGetsThat() = runBlocking {
        assertEquals("vibrates, loud, Left as it is, because it was changed meanwhile: Ringer", leaves(silent) { sound.ringerMode = RINGER_MODE_VIBRATE })
        assertEquals("vibrates, loud, Put back: Do Not Disturb", leaves(Action.SetDnd(true)) { Android.ringer = RINGER_MODE_VIBRATE })
    }

    @Test
    @Config(sdk = [34, 35], shadows = [Android.Sound::class, Android.Notices::class])
    fun itStaysSilentUntilTheLastOneEnds() = runBlocking {
        Android.reset()
        save(silent)
        save(silent, trigger = Trigger.App(apps, opened = true, closed = false))
        charge(true)
        app(opened = true)
        charge(false)
        Android.settle()
        assertEquals(listOf(true, RINGER_MODE_SILENT), listOf(Android.quiet, sound.ringerMode))
        app(opened = false)
        assertEquals(listOf(false, RINGER_MODE_NORMAL), listOf(Android.quiet, sound.ringerMode))
    }

    /** What is left of a [first] and a [second] automation that overlap, after they have ended in the [order] given: true is the first one. */
    private suspend fun overlap(first: Action, second: Action, vararg order: Boolean, atOnce: Boolean = false): String {
        Android.reset()
        VolumeStream.RING.level = 5
        Android.settle()
        val both = listOf(save(first), save(second, trigger = if (atOnce) charger else Trigger.App(apps, opened = true, closed = false)))
        charge(true)
        if (!atOnce) app(opened = true)
        Android.settle()
        if (atOnce) charge(false) else order.forEach { if (it) charge(false) else app(opened = false) }
        Android.settle()
        both.forEach { app.repo.delete(it.id) }
        return "${listOf("silent", "vibrates", "rings")[sound.ringerMode]} at ${VolumeStream.RING.level}"
    }

    /** Each has to see what the other one did as a whole, or Do Not Disturb would stay on for good. */
    @Test
    @Config(sdk = [34, 35], shadows = [Android.Sound::class, Android.Notices::class])
    fun twoThatTheSameEventStartsDoNotGetMixedUp() = runBlocking {
        assertEquals("rings at 5", overlap(Action.SetDnd(true), vibrate, atOnce = true))
        assertEquals("rings at 5", overlap(silent, if (old) vibrate else silent, atOnce = true))
    }

    /** At work it vibrates, and the car makes it loud. On a silent phone, only the automations know how loud it was, and either may end first. */
    @Test
    @Config(shadows = [Android.Sound::class, Android.Notices::class])
    fun howLoudItWasIsHandedOnToo() = runBlocking {
        val (loud, mute) = listOf(100, 0).map { Action.SetVolume(VolumeStream.RING, it) }
        assertEquals("rings at 5", overlap(vibrate, loud, false, true))
        assertEquals("Closed a.b: Put back: Ring volume", lines().dropLast(1).last(), "it vibrates again. How loud it rings, work puts back")
        assertEquals("rings at 5", overlap(vibrate, loud, true, false))
        assertEquals("rings at 5", overlap(Action.SetDnd(true), loud, true, false))
        assertEquals("rings at 5", overlap(mute, silent, false, true))
        assertEquals("rings at 5", overlap(mute, silent, true, false))
    }

    /** When the phone rings again, Android takes the volume that a step chose, or 1 if that was 0. */
    @Test
    @Config(shadows = [Android.Sound::class, Android.Notices::class])
    fun whoMakesItRingAgainHasNotChosenAVolume() = runBlocking {
        val rings = { sound.ringerMode = RINGER_MODE_NORMAL }
        assertEquals("rings, loud, Put back: Ring volume", leaves(Action.SetVolume(VolumeStream.RING, 40), vibrate, meanwhile = rings))
        assertEquals("rings, loud, Put back: Ring volume", leaves(Action.SetVolume(VolumeStream.RING, 0), meanwhile = rings))
    }

    /** Bedtime, for example, begins while the charger is connected, or was there before it. */
    @Test
    @Config(sdk = [34, 35], shadows = [Android.Sound::class, Android.Notices::class])
    fun theDoNotDisturbOfOthersIsTheirs() = runBlocking {
        val begins = { Android.others = true }
        assertEquals("rings, theirs, Put back: Ringer", leaves(vibrate, meanwhile = begins), "as soon as that is over")
        assertEquals("rings, theirs, Not put back: Ringer (Do Not Disturb is on)", leaves(ring, ringer = RINGER_MODE_VIBRATE, meanwhile = begins))
        assertEquals("rings, theirs, Put back: Ring volume", leaves(Action.SetVolume(VolumeStream.RING, 100), meanwhile = begins))
        assertEquals("rings, loud, Put back: ${if (old) "Do Not Disturb, Ringer" else "Ringer"}", leaves(silent, meanwhile = begins), "a silent ringer only goes with all of them")
        assertEquals("rings, theirs", leaves(silent, others = true), "it was silent already")
        assertEquals("rings, theirs", leaves(Action.SetDnd(true), others = true).removeSuffix(", Put back: Do Not Disturb"))
        assertEquals("rings, loud", leaves(ring, others = true), "that ended it, and nobody would end a new one")
        assertEquals("rings, loud, Put back: Ringer", leaves(vibrate, others = true))
        assertEquals("rings, ${if (old) "loud" else "theirs"}, Put back: Do Not Disturb", leaves(Action.SetDnd(true), meanwhile = begins), "Android 14 has only one for all")
    }

    @Test fun stepsInsideOthersCount() = runBlocking {
        listOf(VolumeStream.MEDIA, VolumeStream.ALARM, VolumeStream.NOTIFICATION).forEach { it.level = 3 }
        val other = save(Action.SetVolume(VolumeStream.ALARM, 100), trigger = Trigger.Manual, putBack = null, name = "Loud")
        val menu = Action.ChooseFromMenu("Which?", listOf(MenuOption("This", listOf(Action.SetVolume(VolumeStream.NOTIFICATION, 100)))))
        save(Action.If(BatteryAbove(-1), listOf(Action.SetVolume(VolumeStream.MEDIA, 100))), Action.RunAutomation(other.id, "Loud"), menu)
        fun all() = listOf(VolumeStream.MEDIA.level, VolumeStream.ALARM.level, VolumeStream.NOTIFICATION.level)
        charge(true)
        shadowOf(notices).allNotifications.single().actions[0].actionIntent.send()
        until("the choice") { all() == listOf(15, 7, 7) }
        until("the run is over") { Engine.runs.isEmpty() }
        charge(false)
        assertEquals(listOf(3, 3, 3), all())

        charge(true)
        assertEquals(1, shadowOf(notices).size())
        charge(false)
        assertEquals(0, shadowOf(notices).size(), "the menu goes with its run")
        assertEquals(listOf(3, 3, 3), all())
    }

    /** An app is opened again before it was closed: what was there before the first time counts. */
    @Test fun startingAgainKeepsWhatWasFirst() = runBlocking {
        VolumeStream.MEDIA.level = 9
        save(Action.SetVolume(VolumeStream.MEDIA, 40), trigger = Trigger.App(apps, opened = true, closed = false))
        app(opened = true)
        app(opened = true)
        assertEquals(6, VolumeStream.MEDIA.level)
        app(opened = false)
        assertEquals(9, VolumeStream.MEDIA.level)
    }

    @Test fun theLastOneToEndPutsBackWhatWasThereBeforeTheFirst() = runBlocking {
        VolumeStream.MEDIA.level = 9
        save(Action.SetVolume(VolumeStream.MEDIA, 40))
        save(Action.SetVolume(VolumeStream.MEDIA, 100), trigger = Trigger.App(apps, opened = true, closed = false))
        charge(true)
        app(opened = true)
        charge(false)
        assertEquals(15, VolumeStream.MEDIA.level)
        assertEquals("Charger disconnected: Left as it is, because it was changed meanwhile: Media volume", lines().last())
        app(opened = false)
        assertEquals(9, VolumeStream.MEDIA.level)

        charge(true)
        app(opened = true)
        app(opened = false)
        assertEquals(6, VolumeStream.MEDIA.level, "the first one still holds it")
        charge(false)
        assertEquals(9, VolumeStream.MEDIA.level)
    }

    /** A Wait isn't over yet when the charger is unplugged. */
    @Test fun aRunThatStillGoesOnIsStoppedFirst() = runBlocking {
        VolumeStream.MEDIA.level = 9
        save(Action.SetVolume(VolumeStream.MEDIA, 40), Action.Wait(3_600), Action.SetVolume(VolumeStream.MEDIA, 100))
        Engine.onEvent(app, "Charger connected") { it.trigger == charger }
        until("the first step") { VolumeStream.MEDIA.level == 6 }
        charge(false)
        assertEquals(emptySet(), Engine.runs)
        assertEquals(9, VolumeStream.MEDIA.level)
        assertEquals(listOf("Charger connected: Stopped after 1 action", "Charger disconnected: Put back: Media volume"), lines())
    }

    /** The choice from a menu can come in the same moment as the end. Nobody would put back what it changes. */
    @Test fun aRunWhoseReasonIsOverChangesNothingMore() = runBlocking {
        VolumeStream.MEDIA.level = 9
        val a = save(Action.Vibrate(), Action.SetVolume(VolumeStream.MEDIA, 40))
        Engine.launchRun(app, a.id, held = true) { Engine.run(app, a, "Chose “This”", notify = false, details = Details().heldBy(a.id)) }
        until("the run is over") { Engine.runs.isEmpty() && lines().isNotEmpty() }
        assertEquals(9, VolumeStream.MEDIA.level)
        assertEquals(listOf("Chose “This”: Stopped after 1 action"), lines())
    }

    /** The option is still saved after the last step that can go back was removed, but nobody sees it any more. */
    @Test fun whereNothingCanGoBackNothingEnds() = runBlocking {
        val a = save(Action.Wait(3_600), once = true)
        assertNull(Draft.of(a).backNote(emptyList()))
        Engine.onEvent(app, "Charger connected") { it.trigger == charger }
        assertFalse(on(a.id), "after it has run, it turns itself off")
        charge(false)
        assertEquals(setOf(a.id), Engine.runs, "it goes on")
        Engine.stop(app, a.id)

        app.repo.save(a.copy(actions = listOf(Action.Vibrate()), runMode = RunMode.AFTER_CONFIRMATION))
        charge(true)
        charge(false)
        tapRun(questions().single())
        until("the run") { lines().last() == "Charger connected (confirmed): Ran 1 action" }
        assertFalse(on(a.id))
    }

    /** The listeners tell it on the main thread and don't wait. */
    @Test fun aStartAndItsEndStayInOrder() = runBlocking {
        VolumeStream.MEDIA.level = 9
        save(Action.SetVolume(VolumeStream.MEDIA, 40))
        repeat(20) {
            Engine.event(app, "Charger connected") { it == charger }
            Engine.event(app, "Charger disconnected") { it == charger.end() }
        }
        Engine.event(app, "Charger connected") { it == charger }
        until("the last start") { VolumeStream.MEDIA.level == 6 && Engine.runs.isEmpty() }
        assertEquals(1, Afterwards.going(app).size)
        charge(false)
        assertEquals(9, VolumeStream.MEDIA.level)
    }

    /** Someone took the permission away in the meantime. */
    @Implements(NotificationManager::class)
    class Refusing : ShadowNotificationManager() {
        @Implementation public override fun setInterruptionFilter(filter: Int) =
            if (filter == LOUD) throw SecurityException("Notification policy access denied") else super.setInterruptionFilter(filter)
    }

    @Test
    @Config(shadows = [Refusing::class])
    fun oneThatFailsDoesNotStopTheOthers() = runBlocking {
        VolumeStream.MEDIA.level = 9
        save(Action.SetVolume(VolumeStream.MEDIA, 40), Action.SetDnd(true))
        charge(true)
        charge(false)
        assertEquals(9, VolumeStream.MEDIA.level)
        assertEquals("Charger disconnected: Not put back: Do Not Disturb (Notification policy access denied) · Put back: Media volume", lines().last())
        assertEquals(emptyList(), Afterwards.going(app))
    }

    /** Bedtime or a schedule turned it on and will end it. A second Do Not Disturb from here would stay on after that. */
    @Test fun aDoNotDisturbThatIsOnAlreadyIsLeftToWhoeverTurnedItOn() = runBlocking {
        dnd = NotificationManager.INTERRUPTION_FILTER_ALARMS
        save(Action.SetDnd(true))
        charge(true)
        assertEquals(NotificationManager.INTERRUPTION_FILTER_ALARMS, dnd)
        dnd = LOUD
        charge(false)
        assertEquals(LOUD, dnd)
        assertEquals(listOf("Charger connected: Ran 1 action"), lines())
        // But not one that comes from here, too.
        save(Action.SetDnd(true), trigger = Trigger.App(apps, opened = true, closed = false))
        charge(true)
        app(opened = true)
        charge(false)
        assertEquals(QUIET, dnd, "the app is still open")
        app(opened = false)
        assertEquals(LOUD, dnd)
    }

    /** Put back, these would start their own trigger again, or keep its end from ever coming. */
    @Test fun whatItsTriggerWaitsForIsNotTouched() = runBlocking {
        fun named(trigger: Trigger, vararg steps: Action) = Afterwards.of(trigger, steps.toList()).map { it.name() }
        val quiet = arrayOf(Action.SetDnd(true), Action.SetRinger(RingerMode.SILENT), Action.SetVolume(VolumeStream.MEDIA, 10))
        assertEquals(listOf("Do Not Disturb", "Ringer", "Media volume"), named(charger, *quiet))
        assertEquals(listOf("Media volume"), named(Trigger.Focus(true), *quiet))
        val asleep = Trigger.Sleep(SleepPhase.BEDTIME, TimeWindow(22 * 60, 7 * 60))
        save(Action.SetDnd(false), Action.SetVolume(VolumeStream.MEDIA, 100), trigger = asleep)
        dnd = QUIET
        VolumeStream.MEDIA.level = 9
        Engine.onEvent(app, "Bedtime began") { it.trigger == asleep }
        until("the run is over") { Engine.runs.isEmpty() && lines().isNotEmpty() }
        assertEquals(LOUD, dnd)
        Engine.onEvent(app, "Woke up") { it.trigger is Trigger.Sleep && SleepRules.matchesModeChange(it.trigger as Trigger.Sleep, modeOn = false, 11 * 60) }
        assertEquals(LOUD, dnd, "or bedtime would begin again")
        assertEquals(9, VolumeStream.MEDIA.level)
        assertEquals("Woke up: Put back: Media volume", lines().last())
    }

    /** Android keeps a volume for the loudspeaker and another one for each kind of headphones. */
    @Test fun theVolumeOfHeadphonesThatAreGoneStays() = runBlocking {
        fun plays(on: Int) = shadowOf(sound).setAudioDevicesForAttributes(
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build(), ImmutableList.of(AudioDeviceInfoBuilder.newBuilder().setType(on).build()),
        )
        plays(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)
        VolumeStream.MEDIA.level = 9
        save(Action.SetVolume(VolumeStream.MEDIA, 40), Action.SetDnd(true))
        charge(true)
        assertEquals(6, VolumeStream.MEDIA.level)
        plays(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)
        VolumeStream.MEDIA.level = 12
        charge(false)
        assertEquals(listOf(12, LOUD), listOf(VolumeStream.MEDIA.level, dnd))
        assertEquals("Charger disconnected: Put back: Do Not Disturb · Left as it is, because the sound plays on another device now: Media volume", lines().last())

        // Usually the phone's own volume is changed, just before the headphones play, and it counts again a moment after they have gone.
        charge(true)
        plays(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)
        launch {
            delay(500)
            plays(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)
        }
        charge(false)
        assertEquals(12, VolumeStream.MEDIA.level)
        assertEquals("Charger disconnected: Put back: Do Not Disturb, Media volume", lines().last())
    }

    /** With Shizuku, the app switches by itself, and Android needs a moment for it. */
    @Implements(ShizukuShell::class)
    class Switching {
        @Implementation fun permitted() = allowed
        @Implementation suspend fun run(command: String): String {
            check(allowed) { "Shizuku isn't running." }
            commands += command
            return ""
        }

        companion object {
            var allowed = true
            val commands = mutableListOf<String>()
        }
    }

    @Test
    @Config(shadows = [Switching::class], instrumentedPackages = ["com.tuvin.pixelautomations.actions"])
    @Suppress("DEPRECATION")
    fun connectionsNeedShizuku() = runBlocking {
        val wifi = app.getSystemService(WifiManager::class.java)
        wifi.isWifiEnabled = true
        Switching.allowed = true
        Switching.commands.clear()
        save(Action.SetRadio(Radio.WIFI, Toggle.TOGGLE))
        charge(true)
        wifi.isWifiEnabled = false
        charge(false)
        assertEquals(listOf(false, true).map { ShizukuShell.radioCommand(Radio.WIFI, it) }, Switching.commands)
        assertEquals("Charger disconnected: Put back: Wi-Fi", lines().last())
        wifi.isWifiEnabled = true

        assertEquals(1, Afterwards.of(charger, listOf(Action.SetRadio(Radio.WIFI))).size)
        assertEquals(0, Afterwards.of(Trigger.WiFi(emptyList(), true), listOf(Action.SetRadio(Radio.WIFI))).size, "it would start itself")
        charge(true)
        wifi.isWifiEnabled = false
        Switching.allowed = false
        charge(false)
        assertEquals(3, Switching.commands.size)
        assertEquals("Charger disconnected: Not put back without Shizuku: Wi-Fi", lines().last())

        // It is off because of Airplane Mode, and Android turns it on again after that, unless somebody turns it off meanwhile.
        fun kept(value: Int) = Settings.Global.putInt(app.contentResolver, Settings.Global.WIFI_ON, value)
        Switching.allowed = true
        Switching.commands.clear()
        wifi.isWifiEnabled = false
        kept(3)
        charge(true)
        wifi.isWifiEnabled = true
        kept(2)
        charge(false)
        assertEquals(listOf(ShizukuShell.radioCommand(Radio.WIFI, true)), Switching.commands)

        Switching.allowed = false
        val draft = Draft(trigger = charger, actions = listOf(Action.SetRadio(Radio.WIFI)))
        assertNotNull(draft.copy(putBack = PutBack()).backNote(emptyList()), "what is on doesn't disappear until someone starts Shizuku again")
        assertNull(draft.backNote(emptyList()))
        assertEquals(
            "“When charger is disconnected”, this goes back to how it was: Media volume. What you change yourself meanwhile stays.\nThis goes back only while Shizuku is running: Wi-Fi",
            draft.copy(actions = draft.actions + Action.SetVolume(VolumeStream.MEDIA, 40), putBack = PutBack()).backNote(emptyList()),
        )
    }

    /** Google's phones let no app switch the theme. */
    @Implements(UiModeManager::class)
    class Theme : ShadowUIModeManager() {
        @Implementation public override fun getNightMode() = now
        @Implementation public override fun setNightMode(mode: Int) {
            if (!locked) now = mode
        }

        companion object {
            var locked = true
            var now = 0
        }
    }

    @Test
    @Config(shadows = [Switching::class, Theme::class], instrumentedPackages = ["com.tuvin.pixelautomations.actions"])
    fun theDarkThemeGoesBackToItsSchedule() = runBlocking {
        Switching.allowed = true
        Switching.commands.clear()
        Theme.locked = true
        Theme.now = UiModeManager.MODE_NIGHT_CUSTOM
        save(Action.SetRadio(Radio.DARK_MODE, Toggle.ON))
        charge(true)
        Theme.now = UiModeManager.MODE_NIGHT_YES
        charge(false)
        assertEquals(listOf("yes", "custom_schedule").map { "cmd uimode night $it" }, Switching.commands)

        // “At bedtime” is one of its own.
        Theme.now = UiModeManager.MODE_NIGHT_CUSTOM
        Settings.Secure.putInt(app.contentResolver, "ui_night_mode_custom_type", 1)
        charge(true)
        Theme.now = UiModeManager.MODE_NIGHT_YES
        charge(false)
        assertEquals("cmd uimode night custom_bedtime", Switching.commands.last())

        Theme.now = UiModeManager.MODE_NIGHT_NO
        charge(true)
        Theme.now = UiModeManager.MODE_NIGHT_YES
        Switching.allowed = false
        charge(false)
        assertEquals("Charger disconnected: Not put back without Shizuku: Dark Mode", lines().last())

        Theme.locked = false
        Theme.now = UiModeManager.MODE_NIGHT_AUTO
        charge(true)
        assertEquals(UiModeManager.MODE_NIGHT_YES, Theme.now)
        charge(false)
        assertEquals(UiModeManager.MODE_NIGHT_AUTO, Theme.now)
        assertEquals("Charger disconnected: Put back: Dark Mode", lines().last())
    }

    // ---- When nobody tells about the end ----

    @Test fun whatIsTurnedOffDeletedOrChangedPutsThingsBackAtOnce() = runBlocking {
        suspend fun after(what: String, change: suspend (Automation) -> Unit) {
            VolumeStream.MEDIA.level = 9
            val a = save(Action.SetVolume(VolumeStream.MEDIA, 40))
            charge(true)
            assertEquals(6, VolumeStream.MEDIA.level)
            Engine.sync(app)
            until("the sync") { Engine.scope.idle() }
            assertEquals(6, VolumeStream.MEDIA.level, "nothing has changed yet")
            change(a)
            Engine.sync(app)
            until(what) { VolumeStream.MEDIA.level == 9 && Afterwards.going(app).isEmpty() }
            until("the log") { lines().last() == "$what: Put back: Media volume" }
            app.repo.delete(a.id)
        }
        after("Turned off") { app.repo.save(it.copy(enabled = false)) }
        after("Deleted") { app.repo.delete(it.id) }
        after("Changed") { app.repo.save(it.copy(trigger = Trigger.Charger(false))) }
        after("Changed") { app.repo.save(it.copy(putBack = null)) }
    }

    private fun kotlinx.coroutines.CoroutineScope.idle() = coroutineContext[kotlinx.coroutines.Job]!!.children.none()

    /** Android closed the app, and the charger was unplugged before it came back. */
    @Test fun afterARestartWhatIsOverGoesBack() = runBlocking {
        VolumeStream.MEDIA.level = 9
        val a = save(Action.SetVolume(VolumeStream.MEDIA, 40))
        Afterwards.begins(app, a, System.currentTimeMillis() - 60_000, anew = true)
        charge(true)
        assertEquals(6, VolumeStream.MEDIA.level)
        Engine.sync(app)
        until("it is put back") { VolumeStream.MEDIA.level == 9 }
        until("the log") { lines().last() == "When charger is disconnected: Put back: Media volume" }
    }

    @Test fun whatCannotBeSeenWaitsForItsNextEnd() = runBlocking {
        VolumeStream.MEDIA.level = 9
        val a = save(Action.SetVolume(VolumeStream.MEDIA, 40), trigger = Trigger.App(apps, opened = true, closed = false))
        Afterwards.begins(app, a, System.currentTimeMillis() - 60_000, anew = true)
        app(opened = true)
        Engine.sync(app)
        until("the sync") { Engine.scope.idle() }
        assertEquals(6, VolumeStream.MEDIA.level)
        Settings.Global.putInt(app.contentResolver, Settings.Global.BOOT_COUNT, 5)
        Engine.sync(app)
        until("it is put back") { VolumeStream.MEDIA.level == 9 }
    }

    private fun alarms() = shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms
    private fun ends() = alarms().filter { shadowOf(it.operation).savedIntent.action == AlarmReceiver.END }

    @Test fun aTimeOfDayLastsUntilTheChosenTime() = runBlocking {
        VolumeStream.MEDIA.level = 9
        val now = ZonedDateTime.now()
        val (began, later) = now.minusMinutes(3) to now.plusMinutes(90)
        val a = save(
            Action.SetVolume(VolumeStream.MEDIA, 40), trigger = Trigger.TimeOfDay(began.hour, began.minute), putBack = PutBack(later.hour * 60 + later.minute),
        )
        Engine.onTriggered(app, a.id, "Time of Day")
        until("the run is over") { VolumeStream.MEDIA.level == 6 && Engine.runs.isEmpty() }
        assertEquals(later.withSecond(0).withNano(0).toInstant().toEpochMilli(), ends().single().triggerAtMs)

        shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms.toList().forEach { app.getSystemService(AlarmManager::class.java).cancel(it.operation!!) }
        Engine.sync(app)
        until("the alarm is there again after a restart of the phone") { ends().size == 1 }
        assertEquals(6, VolumeStream.MEDIA.level)

        val past = now.minusMinutes(1)
        app.repo.save(a.copy(putBack = PutBack(past.hour * 60 + past.minute)))
        app.sendBroadcast(shadowOf(ends().single().operation).savedIntent)
        until("the time is up") { VolumeStream.MEDIA.level == 9 }
        until("the log") { lines().last() == "Until %02d:%02d: Put back: Media volume".format(past.hour, past.minute) }
    }

    /** As if what is going on had begun that many [minutes] sooner. */
    private fun sooner(minutes: Int) = app.getSharedPreferences("afterwards", Context.MODE_PRIVATE).run {
        val began = Regex("\"since\":\\d+").replace(getString("records", null)!!) { "\"since\":${System.currentTimeMillis() - minutes * 60_000}" }
        edit().putString("records", began).commit()
    }

    /** Whoever goes to bed early taps Run. When the time comes, everything is changed already, and still has to go back in the morning. */
    @Test fun aTapOnRunBeforeItsTimeBeginsIt() = runBlocking {
        VolumeStream.MEDIA.level = 9
        VolumeStream.ALARM.level = 5
        val now = ZonedDateTime.now()
        val (begins, ends) = now.plusMinutes(3) to now.plusMinutes(90)
        val a = save(
            Action.SetVolume(VolumeStream.MEDIA, 40), Action.SetVolume(VolumeStream.ALARM, 20), once = true,
            trigger = Trigger.TimeOfDay(begins.hour, begins.minute), putBack = PutBack(ends.hour * 60 + ends.minute),
        )
        AppViewModel(app).runNow(a)
        until("the run by hand") { lines().size == 1 && Engine.runs.isEmpty() }
        assertEquals(6, VolumeStream.MEDIA.level)
        assertEquals(ends.withSecond(0).withNano(0).toInstant().toEpochMilli(), ends().single().triggerAtMs)
        VolumeStream.ALARM.level = 6
        Engine.onTriggered(app, a.id, "Time of Day")
        until("its own run") { lines().size == 2 && Engine.runs.isEmpty() }
        assertTrue(on(a.id))

        sooner(10)
        val past = now.minusMinutes(1)
        app.repo.save(a.copy(putBack = PutBack(past.hour * 60 + past.minute)))
        Engine.timeIsUp(app)
        assertEquals(listOf(9, 6), listOf(VolumeStream.MEDIA.level, VolumeStream.ALARM.level), "what someone changed between the two counts")
        assertFalse(on(a.id))
    }

    /** For anything else nobody knows whether it will come at all. */
    @Test fun aTapOnRunBeginsNothingElse() = runBlocking {
        val a = save(Action.SetVolume(VolumeStream.MEDIA, 40))
        AppViewModel(app).runNow(a)
        until("the run by hand") { lines().size == 1 && Engine.runs.isEmpty() }
        assertEquals(emptyList(), Afterwards.going(app))
        VolumeStream.MEDIA.level = 9
        charge(true)
        AppViewModel(app).runNow(a.copy(actions = listOf(Action.SetVolume(VolumeStream.MEDIA, 80))))
        until("the other run by hand") { lines().size == 3 && Engine.runs.isEmpty() }
        charge(false)
        assertEquals(9, VolumeStream.MEDIA.level, "while it lasts, it belongs to it")
    }

    /** Android had closed Cuelet while the app was open, so nobody saw it go. */
    @Test fun theNextAppThatIsSeenEndsWhatIsOver() = runBlocking {
        VolumeStream.MEDIA.level = 9
        save(Action.SetVolume(VolumeStream.MEDIA, 40), trigger = Trigger.App(apps, opened = true, closed = false))
        app(opened = true)
        assertEquals(6, VolumeStream.MEDIA.level)
        sooner(1)
        val service = Robolectric.setupService(AppWatchService::class.java)
        AppWatchService::class.java.getDeclaredMethod("onServiceConnected").apply { isAccessible = true }.invoke(service)
        // Robolectric can't be asked whether that is an activity.
        @Suppress("UNCHECKED_CAST")
        (AppWatchService::class.java.getDeclaredField("activityCache").apply { isAccessible = true }.get(service) as MutableMap<String, Boolean>)["${app.packageName}/Main"] = true
        service.onAccessibilityEvent(AccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED).apply { packageName = app.packageName; className = "Main" })
        until("it goes back") { VolumeStream.MEDIA.level == 9 && Engine.scope.idle() }
        service.onDestroy()
    }

    /** A phone that rings until someone finds it does so as loud as it gets, and has the volume from before in mind. */
    @Test fun theAlarmVolumeGoesBackBehindTheRinging() = runBlocking {
        VolumeStream.ALARM.level = 5
        save(Action.SetVolume(VolumeStream.ALARM, 20))
        charge(true)
        val loudest = sound.getStreamMaxVolume(AudioManager.STREAM_ALARM)
        app.getSharedPreferences("ringing", Context.MODE_PRIVATE).edit().putInt("volume", VolumeStream.ALARM.level).commit()
        VolumeStream.ALARM.level = loudest
        charge(false)
        assertEquals("Charger disconnected: Put back: Alarm volume", lines().last())
        assertEquals(loudest, VolumeStream.ALARM.level, "it still rings")
        Ringing.quieter(app)
        assertEquals(5, VolumeStream.ALARM.level)
    }

    /** Its alarm still comes after someone tapped Stop in Android's list of active apps. Without the service, Android 17 would let it change no volume. */
    @Test fun theServiceIsThereForTheEnd() = runBlocking {
        save(Action.SetVolume(VolumeStream.MEDIA, 40))
        charge(true)
        while (shadowOf(app).nextStartedService != null) Unit
        charge(false)
        assertEquals(AutomationService::class.java.name, shadowOf(app).nextStartedService?.component?.className)
    }

    /** Some phones hold alarms back to save power. */
    @Test fun aStartThatComesAfterItsEndDoesNothing() = runBlocking {
        VolumeStream.MEDIA.level = 9
        val now = ZonedDateTime.now()
        val (began, past) = now.minusMinutes(30) to now.minusMinutes(10)
        val a = save(Action.SetVolume(VolumeStream.MEDIA, 40), trigger = Trigger.TimeOfDay(began.hour, began.minute), putBack = PutBack(past.hour * 60 + past.minute))
        Engine.onTriggered(app, a.id, "Time of Day")
        assertEquals(emptySet(), Engine.runs)
        assertEquals(9, VolumeStream.MEDIA.level)
        Engine.timeIsUp(app)
        assertEquals(emptyList(), Afterwards.going(app))
        assertEquals(emptyList(), lines())
    }

    /** From 8 to 8 is a whole day: the end comes first, and then the next start. */
    @Test fun aWholeDayStartsAnew() = runBlocking {
        VolumeStream.MEDIA.level = 9
        val now = LocalTime.now().minusMinutes(1)
        val a = save(Action.SetVolume(VolumeStream.MEDIA, 40), trigger = Trigger.TimeOfDay(now.hour, now.minute), putBack = PutBack(now.hour * 60 + now.minute))
        Afterwards.begins(app, a, ZonedDateTime.now().minusDays(1).minusMinutes(1).withSecond(0).withNano(0).toInstant().toEpochMilli(), anew = true)
        Engine.onTriggered(app, a.id, "Time of Day")
        until("the run is over") { VolumeStream.MEDIA.level == 6 && Engine.runs.isEmpty() }
        assertEquals(1, Afterwards.going(app).size)
        assertTrue(Afterwards.going(app).single().since > System.currentTimeMillis() - 3_600_000, "since today")
    }

    // ---- The question, and Only Once ----

    private fun questions() = shadowOf(notices).allNotifications
    private fun tapRun(question: Notification) = question.actions[0].actionIntent.send()

    @Test fun theQuestionGoesWithItsReason() = runBlocking {
        VolumeStream.MEDIA.level = 9
        save(Action.SetVolume(VolumeStream.MEDIA, 40), mode = RunMode.AFTER_CONFIRMATION)
        charge(true)
        val old = questions().single()
        charge(false)
        assertEquals(0, questions().size)
        assertEquals(emptyMap(), Engine.asked)
        tapRun(old)
        until("the tap was heard") { Engine.scope.idle() }
        assertEquals(9, VolumeStream.MEDIA.level, "it is too late")

        charge(true)
        tapRun(questions().single())
        until("the run") { VolumeStream.MEDIA.level == 6 && Engine.runs.isEmpty() }
        charge(false)
        assertEquals(9, VolumeStream.MEDIA.level)

        // Android closes the app between the question and the tap.
        charge(true)
        Engine.asked.clear()
        tapRun(questions().single())
        until("the run") { VolumeStream.MEDIA.level == 6 && Engine.runs.isEmpty() }
        charge(false)
        assertEquals(9, VolumeStream.MEDIA.level)
    }

    /** The question was there before the option was turned on. */
    @Test fun anOlderQuestionStillRuns() = runBlocking {
        VolumeStream.MEDIA.level = 9
        val a = save(Action.SetVolume(VolumeStream.MEDIA, 40), mode = RunMode.AFTER_CONFIRMATION, putBack = null)
        charge(true)
        app.repo.save(a.copy(putBack = PutBack()))
        tapRun(questions().single())
        until("the run") { VolumeStream.MEDIA.level == 6 && Engine.runs.isEmpty() }
        charge(false)
        assertEquals(9, VolumeStream.MEDIA.level)
    }

    @Test fun onlyOnceTurnsItselfOff() = runBlocking {
        val a = save(Action.Vibrate(), once = true, putBack = null)
        Engine.event(app, "Charger connected") { it == charger }
        Engine.event(app, "Charger connected") { it == charger }
        until("it is off") { !on(a.id) && Engine.scope.idle() }
        assertEquals(listOf("Charger connected: Ran 1 action"), lines(), "two events at the same moment")
        charge(true)
        assertEquals(1, lines().size)
        app.repo.save(a)
        charge(true)
        assertEquals(2, lines().size, "someone turned it on again")
        assertFalse(on(a.id))
    }

    /** “When I get home tomorrow”: today isn't the one time that is meant. */
    @Test fun onlyOnceWaitsUntilItHasSomethingToDo() = runBlocking {
        fun inTheDark(yes: Boolean) = Action.If(BatteryAbove(if (yes) -1 else 100), listOf(Action.Vibrate()))
        val a = save(inTheDark(false), once = true, putBack = null)
        charge(true)
        assertTrue(on(a.id))
        app.repo.save(a.copy(actions = listOf(inTheDark(false), inTheDark(true))))
        charge(true)
        assertFalse(on(a.id))
        // “Tomorrow evening” is one inside the other.
        app.repo.save(a.copy(actions = listOf(Action.If(BatteryAbove(-1), listOf(inTheDark(false))), Action.If(BatteryAbove(100), listOf(Action.Vibrate()), listOf(inTheDark(false))))))
        charge(true)
        assertTrue(on(a.id))
        app.repo.save(a.copy(actions = listOf(Action.If(BatteryAbove(-1), listOf(inTheDark(false), inTheDark(true))))))
        charge(true)
        assertFalse(on(a.id))

        VolumeStream.MEDIA.level = 9
        val louder = Action.SetVolume(VolumeStream.MEDIA, 40)
        val b = save(Action.If(BatteryAbove(100), listOf(louder)), once = true, trigger = Trigger.App(apps, opened = true, closed = false))
        app(opened = true)
        app(opened = false)
        assertTrue(on(b.id), "nor where something would go back")
        app.repo.save(b.copy(actions = listOf(Action.If(BatteryAbove(-1), listOf(louder)))))
        app(opened = true)
        app(opened = false)
        assertFalse(on(b.id))
    }

    /** Whether this is the one time and whether the step goes ahead is one and the same throw. */
    @Test fun onlyOnceThrowsTheDiceOnce() = runBlocking {
        repeat(8) { i ->
            val a = save(Action.If(Chance(50), listOf(Action.CopyToClipboard("Now $i"))), once = true, putBack = null, name = "")
            val clipboard = app.getSystemService(ClipboardManager::class.java)
            fun done() = clipboard.primaryClip?.getItemAt(0)?.text?.toString() == "Now $i"
            while (on(a.id)) {
                assertFalse(done(), "it did its step and stays on")
                charge(true)
            }
            assertTrue(done(), "it turned itself off without having done anything")
        }
        assertEquals(setOf("When charger is connected"), app.repo.log.first().map { it.name }.toSet())
    }

    @Test fun onlyARunThatItsTriggerStartedCounts() = runBlocking {
        val a = save(Action.Vibrate(), once = true, putBack = null, mode = RunMode.AFTER_CONFIRMATION)
        AppViewModel(app).runNow(a)
        until("the run by hand") { lines().size == 1 && Engine.runs.isEmpty() }
        assertTrue(on(a.id))
        charge(true)
        assertTrue(on(a.id), "it only asked")
        val dismissed = Intent(app, ConfirmReceiver::class.java).putExtra(ConfirmReceiver.EXTRA_ID, a.id).putExtra(ConfirmReceiver.EXTRA_DISMISSED, true)
        app.sendBroadcast(dismissed.putExtra(ConfirmReceiver.EXTRA_NUMBER, Engine.asked[a.id]!!.number))
        until("the question is gone") { Engine.asked.isEmpty() && Engine.scope.idle() }
        assertTrue(on(a.id), "nobody wanted it")
        charge(true)
        tapRun(questions().single())
        until("it is off") { !on(a.id) }
        until("the run") { lines().last() == "Charger connected (confirmed): Ran 1 action" }
    }

    /** Otherwise nothing would be put back. */
    @Test fun onlyOnceWaitsForTheEnd() = runBlocking {
        VolumeStream.MEDIA.level = 9
        val a = save(Action.SetVolume(VolumeStream.MEDIA, 40), once = true, trigger = Trigger.App(apps, opened = true, closed = false))
        app(opened = true)
        assertTrue(on(a.id))
        app(opened = true)
        assertEquals(1, lines().size, "it doesn't run twice until then")
        app(opened = false)
        assertEquals(9, VolumeStream.MEDIA.level)
        assertFalse(on(a.id))
        app(opened = true)
        assertEquals(2, lines().size)

        app.repo.save(a.copy(runMode = RunMode.AFTER_CONFIRMATION))
        app(opened = true)
        app(opened = false)
        assertTrue(on(a.id), "a question that nobody answered doesn't count")
    }

    /** Its alarm for tomorrow would only wake the phone. */
    @Test fun onlyOnceAsksForNoSecondAlarm() = runBlocking {
        val now = LocalTime.now()
        val a = save(Action.Vibrate(), once = true, putBack = null, trigger = Trigger.TimeOfDay(now.hour, now.minute))
        app.sendBroadcast(Intent(app, AlarmReceiver::class.java).putExtra(AlarmReceiver.EXTRA_ID, a.id))
        until("it is off") { !on(a.id) && Engine.scope.idle() }
        assertEquals(emptyList(), alarms())
        assertEquals(listOf("Time of Day: Ran 1 action"), lines())
        app.repo.save(a.copy(once = false))
        app.sendBroadcast(Intent(app, AlarmReceiver::class.java).putExtra(AlarmReceiver.EXTRA_ID, a.id))
        until("the next one") { alarms().size == 1 }
    }

    @Test fun olderAutomationsHaveNeither() {
        val old = """{"id":3,"name":"Old","trigger":{"type":"charger","connected":true},"actions":[],"runMode":"IMMEDIATELY"}"""
        val read = AutomationJson.decode(old)
        assertEquals(false to null, read.once to read.putBack)
        val new = read.copy(once = true, putBack = PutBack(90))
        assertEquals(new, AutomationJson.decode(AutomationJson.encode(new)))
        assertEquals(7 * 60, PutBack().minute)
    }
}

/** The two options in both designs, with touches on the app's own pages. */
class AfterwardsPageTest : Touches() {
    private val draft get() = model.editing!!.draft

    @After fun forget() {
        ThemeSettings.setClassic(app, false)
        I18n.set(app, AppLanguage.SYSTEM)
    }

    /** Taps on [words], which are scrolled to a place where nothing lies over them. */
    private fun tap(words: String) {
        for (i in 1..20) if (panes().size == 1 && find(words)?.let { it.top > 300 && it.bottom < 1_800 } != true) {
            drag(Offset(500f, 1_500f), up = 300, steps = 40)
            pass(600)
        }
        touch(onScreen(words))
        pass(800)
    }

    private fun setBoth(classic: Boolean) {
        ThemeSettings.setClassic(app, classic)
        I18n.set(app, AppLanguage.ENGLISH)
        Settings.System.putString(app.contentResolver, Settings.System.TIME_12_24, "24")
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        shadowOf(app.getSystemService(NotificationManager::class.java)).setNotificationPolicyAccessGranted(true)
        start(Action.Vibrate(), count = 1)
        model.new(Trigger.TimeOfDay(22, 30))
        model.editing!!.edit { copy(actions = listOf(Action.Vibrate())) }
        model.editing!!.unfold(Editing.TRIGGER)
        pass(800)
        tap("Only Once")
        assertTrue(draft.once)
        assertNotNull(find("After it has run, it turns itself off."))
        assertNull(find("Put It Back Afterwards"), "nothing stays changed by a buzz")

        model.editing!!.edit { copy(actions = listOf(Action.If(then = listOf(Action.SetVolume(VolumeStream.MEDIA, 40))), Action.SetDnd(true))) }
        pass(400)
        tap("Put It Back Afterwards")
        assertEquals(PutBack(), draft.putBack)
        assertNotNull(find("It turns itself off once everything is back."))
        assertNotNull(find("At 07:00, this goes back to how it was: Do Not Disturb, Media volume. What you change yourself meanwhile stays."), "${words().map { it.first }}")
        if (classic) {
            tap("Until: 07:00")
            touch(onScreen("9 hours"))
        } else {
            tap("Until")
            drag(onScreen("Hour"), up = 200)
        }
        pass(1_000)
        tap("Done")
        val until = assertNotNull(draft.putBack?.until)
        assertNotEquals(7, until / 60)
        assertNotNull(find("At ${Clock.text(until)}, this goes back to how it was: Do Not Disturb, Media volume. What you change yourself meanwhile stays."))

        model.editing!!.edit { copy(trigger = charger) }
        pass(400)
        assertNotNull(find("“When charger is disconnected”, this goes back to how it was: Do Not Disturb, Media volume. What you change yourself meanwhile stays."))
        assertNull(find("Until"), "the charger tells when")
        model.editing!!.edit { copy(trigger = Trigger.Nfc("04", "Desk")) }
        pass(400)
        assertNull(find("Put It Back Afterwards"), "nothing ends it")
        model.editing!!.edit { copy(trigger = Trigger.TimeOfDay(22, 30)) }
        pass(400)
        if (classic) tap("Done") else back()
        until("it is saved") { runBlocking { app.repo.all() }.size == 2 }
        pass(800)
        val saved = runBlocking { app.repo.all() }.last()
        assertEquals(true to PutBack(until), saved.once to saved.putBack)
        if (!classic) tap("Automation")
        assertNotNull(find("At 22:30, once"), "${words().map { it.first }}")
    }

    @Test fun theNewDesignHasBoth() = setBoth(classic = false)
    @Test fun theClassicDesignHasBoth() = setBoth(classic = true)

    private val charger = Trigger.Charger(true)
}
