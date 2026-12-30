package com.tuvin.pixelautomations

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.graphics.BitmapFactory
import android.media.MediaMetadata
import android.media.browse.MediaBrowser
import android.media.browse.MediaBrowser.MediaItem
import android.media.session.MediaSession
import android.media.session.MediaSessionManager.RemoteUserInfo
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Binder
import android.os.Looper
import android.os.Parcel
import android.os.Process
import android.provider.MediaStore
import android.provider.Settings
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.graphics.Color
import androidx.core.os.bundleOf
import androidx.test.core.app.ApplicationProvider
import com.tuvin.pixelautomations.actions.CaptureService
import com.tuvin.pixelautomations.car.CarList
import com.tuvin.pixelautomations.car.CarPictures
import com.tuvin.pixelautomations.car.CarService
import com.tuvin.pixelautomations.editor.look
import com.tuvin.pixelautomations.engine.AppWatchService
import com.tuvin.pixelautomations.engine.Engine
import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.model.AppRef
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.MenuOption
import com.tuvin.pixelautomations.model.Place
import com.tuvin.pixelautomations.model.Radio
import com.tuvin.pixelautomations.model.SendMode
import com.tuvin.pixelautomations.model.SendVia
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.setup.I18n
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter
import rikka.shizuku.Shizuku
import java.net.ServerSocket
import java.time.Duration
import kotlin.concurrent.thread
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What the car gets to see of a run, and the commands that come from there. Robolectric's own session keeps nothing. */
@Implements(MediaSession::class)
class CarSession {
    @JvmField var commands: MediaSession.Callback? = null
    @JvmField var sender = RemoteUserInfo("com.tuvin.pixelautomations", 1, Process.myUid())
    @JvmField var text: MediaMetadata? = null
    @JvmField var state: PlaybackState? = null
    @JvmField var active = false

    /** Everything it said, one after the other. */
    val said = mutableListOf<String>()

    @Implementation protected fun __constructor__(ctx: Context, tag: String) { last = this }
    @Implementation protected fun setCallback(callback: MediaSession.Callback?) { commands = callback }
    @Implementation protected fun getCurrentControllerInfo() = sender
    @Implementation protected fun setMetadata(metadata: MediaMetadata?) { text = metadata }
    @Implementation protected fun setPlaybackState(state: PlaybackState?) {
        this.state = state
        val name = when (state!!.state) {
            PlaybackState.STATE_NONE -> "none"
            PlaybackState.STATE_PLAYING -> "playing"
            PlaybackState.STATE_STOPPED -> "stopped"
            PlaybackState.STATE_ERROR -> "error"
            else -> "$state"
        }
        said += listOfNotNull(name, text?.description?.title, text?.description?.subtitle, state.errorMessage).joinToString(" | ")
    }
    @Implementation protected fun setActive(active: Boolean) { this.active = active }
    @Implementation protected fun release() {}
    @Implementation protected fun getSessionToken(): MediaSession.Token {
        val controller = Class.forName("android.media.session.ISessionController")
        return ReflectionHelpers.callConstructor(
            MediaSession.Token::class.java, ClassParameter.from(Int::class.java, 1), ClassParameter(controller, ReflectionHelpers.createNullProxy(controller)),
        )
    }

    companion object { lateinit var last: CarSession }
}

/** Shizuku, which has allowed the app everything. */
private class AllowingShizuku : Binder() {
    override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
        reply?.writeNoException()
        reply?.writeInt(1)
        return false // “never heard of that”: then the app takes it for an old version, and that one is ready at once
    }
}

/** The shortcuts in Android Auto: who gets to see them, which ones, what runs them, and what the car says about it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = App::class, shadows = [CarSession::class])
class CarTest {
    private val app: App = ApplicationProvider.getApplicationContext()
    private var service: ServiceController<CarService>? = null
    private val car get() = CarSession.last
    private val stranger = RemoteUserInfo("com.example.notifications", 1, 10_999)
    private val assistant = RemoteUserInfo("com.google.android.googlequicksearchbox", 1, 10_003)

    /** The pages as the car has them, by their ids: the titles on them. */
    private val pages = mutableMapOf<String, List<String>>()

    @After fun close() {
        service?.destroy()
        shizuku(comes = false)
        endRuns()
        I18n.useForTest(false)
    }

    private val harmless = Action.CopyToClipboard("a")
    private val text = Action.SendSms("555", "hi", includeLocation = false)
    private var number = 0L
    private fun shortcut(name: String, vararg steps: Action, trigger: Trigger = Trigger.Manual) = Automation(++number, name, trigger = trigger, actions = steps.toList())
    private fun list(vararg saved: Automation) = CarList(app, saved.toList())
    private fun CarList.titles(page: String) = on(page).map { "${it.description.title}" }

    private fun install(pkg: String, uid: Int, came: Boolean) = shadowOf(app.packageManager).installPackage(
        PackageInfo().apply {
            packageName = pkg
            applicationInfo = ApplicationInfo().apply { packageName = pkg; this.uid = uid; flags = if (came) ApplicationInfo.FLAG_SYSTEM else 0 }
        },
    )

    private fun shizuku(comes: Boolean) = Shizuku.onBinderReceived(if (comes) AllowingShizuku() else null, app.packageName)

    private fun turnOnAccessibility() = Settings.Secure.putString(
        app.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, ComponentName(app, AppWatchService::class.java).flattenToString(),
    )

    /** Android Auto tells other apps whether a car is connected. */
    @Suppress("DEPRECATION")
    private fun plug(car: Boolean) {
        val answer = org.robolectric.fakes.RoboCursor().apply { setColumnNames(listOf("CarConnectionState")); setResults(arrayOf(arrayOf(if (car) 2 else 0))) }
        shadowOf(app.contentResolver).setCursor(Uri.parse("content://androidx.car.app.connection"), answer)
        app.sendBroadcast(Intent("androidx.car.app.connection.action.CAR_CONNECTION_UPDATED"))
    }

    private fun pass(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    /** [ms]: how much of the car's time goes by with every look. */
    private fun until(what: String, ms: Long = 100, check: () -> Boolean) {
        repeat(500) {
            if (check()) return
            Thread.sleep(5)
            pass(ms)
        }
        throw AssertionError("never: $what. The car: ${car.said}, $pages")
    }

    /** Connects a car, which then has all pages. */
    private fun connect(vararg saved: Automation) {
        runBlocking { saved.forEach { app.repo.save(it.copy(id = 0)) } }
        val service = Robolectric.buildService(CarService::class.java).create().also { service = it }.get()
        val name = ComponentName(app, CarService::class.java)
        shadowOf(app).setComponentNameAndServiceForBindService(name, service.onBind(Intent("android.media.browse.MediaBrowserService")))
        lateinit var browser: MediaBrowser
        fun open(page: String): Unit = browser.subscribe(page, object : MediaBrowser.SubscriptionCallback() {
            override fun onChildrenLoaded(page: String, entries: List<MediaItem>) {
                pages[page] = entries.map { "${it.description.title}" }
                entries.forEach { if (it.isBrowsable && it.mediaId !in pages) open(it.mediaId!!) }
            }
        })
        browser = MediaBrowser(app, name, object : MediaBrowser.ConnectionCallback() {
            override fun onConnected() = open(browser.root)
        }, null)
        browser.connect()
        until("connected") { CarList.HOME in pages }
    }

    private fun tap(entry: String?) = car.commands!!.onPlayFromMediaId(entry, null)
    private fun say(name: String?) = car.commands!!.onPlayFromSearch(name, null)
    private fun log() = runBlocking { app.repo.log.first() }.map { "${it.name}: ${it.trigger}, ${it.result}" }

    // ---- What is on the pages ----

    @Test fun eachKindHasItsPageAndTheNewestComesFirst() {
        val old = shortcut("Old", harmless)
        val charging = shortcut("Charging", harmless, trigger = Trigger.Charger())
        val new = shortcut("New", harmless)
        val list = list(old, charging, new)
        assertEquals(listOf("Shortcuts", "Automation"), list.titles(CarList.HOME))
        assertTrue(list.on(CarList.HOME).all { it.isBrowsable }, "Android Auto shows no others there")
        assertEquals(listOf("New", "Old"), list.titles("shortcuts"))
        assertTrue(list.on("shortcuts").all { it.isPlayable && it.description.subtitle == null })
        assertEquals("Charging, When charger is connected", list.on("automation").single().description.run { "$title, $subtitle" })

        assertEquals(listOf("Shortcuts"), list(old).titles(CarList.HOME))
        assertEquals(listOf("Automation"), list(charging).titles(CarList.HOME))
        assertTrue(list().isEmpty && list().titles(CarList.HOME).isEmpty())
    }

    @Test fun thePagesSpeakTheAppsLanguage() {
        I18n.useForTest(true)
        val list = list(shortcut("לילה טוב", harmless), shortcut("", harmless, trigger = Trigger.Charger()), shortcut("בדרך", text))
        assertEquals(listOf("קיצורים", "אוטומציה"), list.titles(CarList.HOME))
        assertEquals(listOf("בדרך", "לילה טוב"), list.titles("shortcuts"))
        assertEquals(listOf("כשהמטען מתחבר"), list.titles("automation"))
        assertEquals(listOf("הפעלת “בדרך”"), list.titles("ask/3"))
    }

    /** A slip of the finger may run something, but it sends nobody a message. */
    @Test fun whatSendsAMessageAsksFirst() {
        val way = shortcut("On My Way", text)
        val leave = shortcut("Leave", Action.RunAutomation(way.id, "On My Way"))
        val list = list(way, leave)
        for ((entry, automation) in list.on("shortcuts").zip(listOf(leave, way))) {
            assertFalse(entry.isPlayable, "a tap opens it")
            assertNull(list.tapped(entry.mediaId))
            assertNull(list.tapped("run/${automation.id}"), "the list was an old one, from before it sent anything")
            val yes = list.on(entry.mediaId!!).single()
            assertEquals("Run “${automation.name}”: It sends a message without asking again.", yes.description.run { "$title: $subtitle" })
            assertTrue(yes.isPlayable)
            assertEquals(automation, list.tapped(yes.mediaId))
        }
    }

    /** Whoever sits in the car can read them. One without a name is called by what it does, and a web address in there may hold a key. */
    @Test fun aNameHasNoSecretsInIt() {
        turnOnAccessibility()
        val page = Action.OpenUrl("https://me:word@example.com:8123/hook?key=secret")
        val hook = Action.Webhook("HTTPS://hooks.example.com/T0/secret")
        val list = list(shortcut("", page), shortcut("", hook), shortcut("", Action.OpenUrl("chat://send?phone=555")), shortcut("Gate", page), shortcut("", page, trigger = Trigger.Charger()))
        assertEquals(listOf("Gate", "Open chat", "POST hooks.example.com", "Open example.com"), list.titles("shortcuts"))
        assertEquals("Open example.com", list.on("automation").single().description.subtitle)
        assertEquals(listOf(page), list.called("open example.com").single().actions, "it runs with all of it")
    }

    /** Nor does a text that it copies, speaks, shows or waits for. */
    @Test fun aTextHasNoSecretsInIt() {
        val address = "https://me:word@example.com:8123/hook?key=secret"
        val list = list(
            shortcut("", Action.CopyToClipboard("https://[2001:db8::1]:80/on my way?key=secret")), shortcut("", Action.Speak("See $address\nnow")), shortcut("", Action.Reply(address)),
            shortcut("", Action.ShowNotification(address)), shortcut("Open $address", harmless),
            shortcut("", harmless, trigger = Trigger.Message(contains = address)), shortcut("Mail", harmless, trigger = Trigger.Email(subjectContains = address)),
        )
        val names = listOf("Open example.com", "Show notification “example.com”", "Reply “example.com”", "Speak “See example.com”", "Copy “[2001:db8::1]”")
        assertEquals(names, list.titles("shortcuts"))
        assertEquals(
            listOf("Mail: When I get an email subject has “example.com”", "When I get a message containing “example.com”: Copy “a”"),
            list.on("automation").map { it.description.run { "$title: $subtitle" } },
        )
    }

    /** One without a name that runs another one is called after that one, which may be called after the next. */
    @Test fun noSecretComesThroughAnotherName() {
        turnOnAccessibility()
        val address = "https://example.com/hook?key=secret"
        connect(
            shortcut("", Action.OpenUrl(address)), shortcut("", Action.RunAutomation(1, "Open $address")), shortcut("", Action.RunAutomation(2, "Run “Open $address”")),
            shortcut("", Action.RunAutomation(5, "Open $address")), shortcut("", Action.RunAutomation(4, "Open $address")),
        )
        val ring = "Run “Run “Run “…”””"
        assertEquals(listOf(ring, ring, "Run “Run “Open example.com””", "Run “Open example.com”", "Open example.com"), pages["shortcuts"])
    }

    @Test fun whatNeedsThePhoneIsLeftOut() {
        turnOnAccessibility() // which is no help with these
        val menu = Action.ChooseFromMenu("Which?", listOf(MenuOption("This", listOf(harmless))))
        val asks = shortcut("Asks", menu)
        val lacks = shortcut("Lacks an address", Action.OpenUrl("https://"))
        fun runs(a: Automation) = shortcut("Runs it", Action.If(then = listOf(Action.RunAutomation(a.id, a.name))))
        val place = Action.SendLocation(SendVia.WHATSAPP, SendMode.PREFILLED, "555")
        val chats = listOf(place, place.copy(mode = SendMode.AUTO), place.copy(via = SendVia.TELEGRAM, mode = SendMode.AUTO)).map { shortcut("Opens a chat", it) }
        for (a in listOf(asks, lacks, runs(asks), runs(lacks), runs(shortcut("Deleted", harmless)), shortcut("No steps")) + chats) {
            assertEquals(emptyList(), list(asks, lacks, a).titles(CarList.HOME), "$a")
        }
        assertEquals(listOf("By text"), list(shortcut("By text", place.copy(via = SendVia.SMS))).titles("shortcuts"))
        assertEquals(listOf("No place"), list(shortcut("No place", harmless, trigger = Trigger.Arrive(Place.NONE))).titles("automation"), "a tap needs no place")
    }

    /** Without these two, Android only lets the app ask for a tap. */
    @Test fun whatThePhoneHasToAllowIsShownWhenItDoes() {
        val example = AppRef("com.example", "Example")
        val opening = listOf(Action.OpenApp(example), Action.OpenUrl("https://example.com"), Action.SetAlarm(), Action.StartTimer())
        val switching = listOf(Action.SetRadio(Radio.BLUETOOTH), Action.ForceStop(example))
        fun shown() = (opening + switching).filterNot { list(shortcut("", it)).isEmpty }
        assertEquals(emptyList(), shown())
        turnOnAccessibility()
        assertEquals(opening, shown())
        shizuku(comes = true)
        assertEquals(opening + switching, shown())
    }

    // ---- Said aloud ----

    @Test fun aNameIsKnownWhenItIsNearlyRight() {
        val list = list(
            shortcut("Good Night!", harmless), shortcut("Café", harmless), shortcut("לַיְלָה טוֹב", harmless),
            shortcut("Garage 1", harmless), shortcut("Garage 2", harmless), shortcut("Kitchen", harmless), shortcut("Kitchens", harmless),
            shortcut("On My Way", text), shortcut("Door A", harmless),
            // These aren't shown, but they may be the ones that were meant.
            shortcut("Asks me", Action.ChooseFromMenu("?")), shortcut("Open gate", Action.ChooseFromMenu("?")), shortcut("Open gates", harmless),
        )
        fun check(said: String, name: String?) = assertEquals(name, list.called(said).singleOrNull()?.name, "“$said”")
        check("good night", "Good Night!")
        check("Goodnight", "Good Night!")
        check("good nights", "Good Night!")
        check("food night", "Good Night!")
        check("good", null)
        check("good flight", null)
        check("cafe", "Café")
        check("cage", null)
        check("לילה טוב", "לַיְלָה טוֹב")
        check("garage 2", "Garage 2")
        check("garage 3", null)
        check("garage", null)
        check("kitchen", "Kitchen")
        check("kitchen s", "Kitchens")
        check("kitchan", "Kitchen")
        check("kitchent", null)
        check("on my way", "On My Way")
        check("on my day", null)
        check("door a", "Door A")
        check("door b", null)
        check("asks me", null)
        check("open gate", null)
        check("open gats", null)
        check("open gates", "Open gates")
        check(" ?! ", null)
    }

    @Test fun aDoubtRunsNothing() {
        val (louder, quieter) = shortcut("Volume +", harmless) to shortcut("Volume -", harmless)
        assertEquals(listOf(louder, quieter), list(louder, quieter).called("volume"))
        val asks = shortcut("Volume?", Action.ChooseFromMenu("?"))
        assertEquals(listOf(louder, asks), list(louder, asks).called("volume"), "the other one isn't shown")
        val (sends, copies) = shortcut("Text Dan", text) to shortcut("Text Dana", harmless)
        assertEquals(emptyList(), list(sends, copies).called("text dane"), "it was as near to the other one")
        assertEquals(emptyList(), list(shortcut("\uD83C\uDFE0", harmless)).called("Perfect Ed Sheeran", listOf("Perfect", "÷")), "no letters in either")
    }

    // ---- Who gets in ----

    @Test fun onlyAndroidAutoAndTheAssistantAreWelcome() {
        val auto = "com.google.android.projection.gearhead"
        fun welcome(pkg: String, uid: Int) = CarService.isWelcome(app, pkg, uid)
        assertTrue(welcome(app.packageName, Process.myUid()))
        assertFalse(welcome(auto, 10_001), "it isn't there")
        install(auto, 10_001, came = true)
        assertTrue(welcome(auto, 10_001) && CarService.hasAndroidAuto(app))
        assertFalse(welcome(auto, 10_002), "another app that says it was Android Auto")
        install("com.google.android.googlequicksearchbox", 10_003, came = true)
        assertTrue(welcome("com.google.android.googlequicksearchbox", 10_003))
        install(auto, 10_001, came = false)
        assertFalse(welcome(auto, 10_001) || CarService.hasAndroidAuto(app), "one that didn't come with the phone")
        install("com.android.systemui", 10_004, came = true)
        assertFalse(welcome("com.android.systemui", 10_004))

        connect(shortcut("One", harmless))
        assertNull(service!!.get().onGetRoot("com.android.systemui", 10_004, null))
        assertNotNull(service!!.get().onGetRoot("com.google.android.googlequicksearchbox", 10_003, null))
    }

    // ---- What runs ----

    @Test fun theCarFollowsARunToItsEnd() {
        connect(shortcut("Good Night", harmless))
        val always = PlaybackState.ACTION_PLAY_FROM_MEDIA_ID or PlaybackState.ACTION_PLAY_FROM_SEARCH
        assertEquals(always, car.state!!.actions)
        assertFalse(car.active, "it would take the place of the music")
        tap("run/1")
        assertEquals(always or PlaybackState.ACTION_STOP or PlaybackState.ACTION_PAUSE, car.state!!.actions)
        assertTrue(car.active)
        until("it is over") { car.said.size == 4 }
        assertEquals(listOf("none", "playing | Good Night | Running…", "stopped | Good Night | Done", "none"), car.said)
        assertEquals(always, car.state!!.actions)
        assertFalse(car.active)
        assertEquals(listOf("Good Night: Android Auto, Ran 1 action"), log())
    }

    /** Shizuku may have stopped since the list was made, and then the switch only opens. */
    @Test fun aRunThatIsNotQuiteDoneSaysSo() {
        shizuku(comes = true)
        connect(shortcut("Bluetooth on", Action.SetRadio(Radio.BLUETOOTH)))
        shizuku(comes = false)
        tap("run/1")
        until("it is over") { car.said.size == 4 }
        assertEquals("stopped | Bluetooth on | Waiting for your tap to open Bluetooth", car.said[2])
    }

    @Test fun aFailureSaysWhy() {
        connect(shortcut("Photo", Action.CapturePhoto()))
        tap("run/1")
        until("it is over") { car.said.size == 4 }
        val why = "Failed: Camera permission is off"
        assertEquals(listOf("none", "playing | Photo | Running…", "error | Photo | $why | $why", "none"), car.said)
    }

    /** The other one is stopped on the phone while the car still says why this one failed. */
    @Test fun aFailureStaysLongEnoughToBeRead() {
        connect(shortcut("Long", Action.Wait(600)), shortcut("Photo", Action.CapturePhoto()))
        tap("run/1")
        tap("run/2")
        until("it failed") { car.said.last().startsWith("error | Photo") }
        Engine.stop(app, 1)
        pass(5_000)
        assertTrue(car.said.last().startsWith("error | Photo"), "${car.said}")
        until("the car is quiet again") { car.said.last() == "none" }
    }

    /** The driver has only a moment to read it, and what follows the name in a web address may be a key. */
    @Test fun whatTheCarSaysIsShort() = ServerSocket(0).use { server ->
        thread {
            server.accept().use {
                it.getInputStream().bufferedReader().lineSequence().first(String::isEmpty) // the end of what is asked
                it.getOutputStream().write("HTTP/1.1 500 Oh no\r\nContent-Length: 0\r\n\r\n".toByteArray())
            }
        }
        val place = "127.0.0.1:${server.localPort}"
        connect(shortcut("", Action.Webhook("http://me:word@$place/on my ${"way/".repeat(30)}?key=secret")))
        tap("run/1")
        until("it is over") { car.said.size == 4 }
        assertEquals("playing | POST 127.0.0.1 | Running…", car.said[1])
        assertEquals("error | POST 127.0.0.1 | Failed: POST 127.0.0.1 → HTTP 500 | Failed: POST 127.0.0.1 → HTTP 500", car.said[2])
        say("some " + "music ".repeat(30))
        assertEquals("error | “some music music music music music musi…” isn't in the list.", car.said.last())
    }

    @Test fun aRunCanBeStopped() {
        connect(shortcut("Long", Action.Wait(600)))
        for (stop in listOf(MediaSession.Callback::onStop, MediaSession.Callback::onPause)) {
            car.said.clear()
            tap("run/1")
            tap("run/1")
            until("it runs") { 1L in Engine.runs }
            val driver = car.sender
            car.sender = stranger
            stop(car.commands!!)
            assertTrue(1L in Engine.runs, "that wasn't the driver")
            car.sender = driver
            stop(car.commands!!)
            until("the car knows") { car.said.last() == "none" }
            assertEquals(listOf("playing | Long | Running…", "none"), car.said.distinct())
        }
        until("both are over") { log().size == 2 }
        assertEquals(listOf("Long: Android Auto, Stopped after 0 actions"), log().distinct())
    }

    /** The phone's own pages take the second of two quick taps for a slip, too. */
    @Test fun aSecondQuickTapDoesNothing() {
        connect(shortcut("Good Night", harmless))
        tap("run/1")
        until("it ran", ms = 0) { log().size == 1 && Engine.runs.isEmpty() }
        pass(400)
        assertEquals(listOf("none", "playing | Good Night | Running…"), car.said)
        tap("run/1")
        until("it is over") { car.said.last() == "none" }
        assertEquals(1, log().size)
    }

    /** The driver has to be able to end a run, and to hear of its end, whatever else happens meanwhile. */
    @Test fun aRunIsNotForgottenForSomethingElse() {
        connect(shortcut("Long", Action.Wait(600)), shortcut("Good Night", harmless))
        fun ends() = car.active && car.state!!.actions and PlaybackState.ACTION_STOP != 0L
        tap("run/1")
        say("some music")
        assertEquals("error | “some music” isn't in the list.", car.said.last())
        assertTrue(ends())
        until("it is back") { car.said.last() == "playing | Long | Running…" }

        tap("run/2")
        assertEquals("playing | Good Night | Running…", car.said.last())
        say("some music")
        until("its end is told") { car.said.last() == "stopped | Good Night | Done" }
        assertTrue(ends())
        until("the first one is back") { car.said.last() == "playing | Long | Running…" }

        tap("run/2")
        tap("run/1")
        assertEquals("playing | Long | Running…", car.said.last(), "the driver went back to it")
        car.commands!!.onStop()
        until("both are over") { car.said.last() == "none" && !ends() }
        assertEquals(listOf("Good Night: Android Auto, Ran 1 action", "Long: Android Auto, Stopped after 0 actions"), log().distinct().sorted())
    }

    /** It would send the message before anybody has read the question. */
    @Test fun aQuestionIsNotAnsweredByTheTapThatOpenedIt() {
        connect(shortcut("On My Way", text), shortcut("Good Night", harmless))
        until("the car asks") { "ask/1" in pages }
        tap("send/1")
        assertEquals("error | Too quick: nothing was sent. Tap again.", car.said.last())
        tap("run/2")
        assertEquals("playing | Good Night | Running…", car.said.last(), "nobody asked about that")
        pass(1_000)
        runBlocking { app.repo.save(Automation(name = "New", trigger = Trigger.Manual, actions = listOf(harmless))) }
        until("the list has changed") { "New" in pages.getValue("shortcuts") }
        tap("send/1")
        assertEquals("playing | On My Way | Running…", car.said.last(), "the question was there long enough")
    }

    /** Android opens the camera to the app only for a moment after the tap, so the run asks for it at once. */
    @Test fun aTapOpensTheCameraToTheRun() {
        shadowOf(app).grantPermissions(Manifest.permission.CAMERA)
        connect(shortcut("Photo later", Action.Wait(600), Action.CapturePhoto()))
        tap("run/1")
        until("it asks") { shadowOf(app).nextStartedService?.component?.className == CaptureService::class.java.name }
    }

    /** Its trigger may be faster than the driver. */
    @Test fun whatRunsAlreadyIsNotRunTwice() {
        connect(shortcut("Charging", harmless, trigger = Trigger.Charger()))
        Engine.launchRun(app, 1) { awaitCancellation() }
        tap("run/1")
        assertEquals("playing | Charging | Running…", car.said.last())
        Engine.stop(app, 1)
        until("the car knows") { car.said.last() == "none" }
        assertEquals(emptyList(), log())
    }

    @Test fun aSpokenNameRunsAtOnce() {
        connect(shortcut("On My Way", text), shortcut("Good Night", harmless), shortcut("Volume +", harmless), shortcut("Volume -", harmless))
        say(null)
        assertEquals("error | Say which shortcut to run.", car.said.last())
        say("some music")
        assertEquals("error | “some music” isn't in the list.", car.said.last())
        say("volume")
        assertEquals("error | More than one is called “volume”.", car.said.last())
        until("that goes away") { car.said.last() == "none" }
        assertEquals(emptyList(), log())
        say("good night")
        until("it ran") { log().size == 1 }
        say("on my way")
        until("it was sent") { log().size == 2 }
    }

    /** The assistant may know a song of that name, and add who sings it. A message is only sent for its name alone. */
    @Suppress("DEPRECATION")
    @Test fun aNameThatIsTakenForASongIsKnown() {
        connect(shortcut("On My Way", text), shortcut("Good Night", harmless))
        fun play(kind: String, name: String, artist: String) =
            car.commands!!.onPlayFromSearch("$name $artist", bundleOf(kind to name, MediaStore.EXTRA_MEDIA_ARTIST to artist))
        play(MediaStore.EXTRA_MEDIA_TITLE, "On My Way", "Phil Collins")
        assertEquals("error | “On My Way Phil Collins” isn't in the list.", car.said.last())
        for (kind in listOf(MediaStore.EXTRA_MEDIA_TITLE, MediaStore.EXTRA_MEDIA_ALBUM, MediaStore.EXTRA_MEDIA_PLAYLIST)) {
            play(kind, "Good Night", "The Beatles")
            assertEquals("playing | Good Night | Running…", car.said.last(), kind)
            until("it is over") { car.said.last() == "none" }
        }
        assertEquals(List(3) { "Good Night: Android Auto, Ran 1 action" }, log())
    }

    /** Anyone near the phone can talk to it, even while it is locked. */
    @Test fun theAssistantIsOnlyHeardInTheCar() {
        install(assistant.packageName, assistant.uid, came = true)
        connect(shortcut("On My Way", text))
        car.sender = assistant
        say("on my way")
        assertEquals("error | Voice only works in Android Auto.", car.said.last())
        plug(car = true)
        until("it is heard") { say("on my way"); car.said.last() == "playing | On My Way | Running…" }
        plug(car = false)
        until("that is over", ms = 0) { say("on my way"); car.said.last() == "error | Voice only works in Android Auto." }
        until("it ran once") { log().size == 1 }
    }

    @Test fun nothingElseRunsAnything() {
        connect(shortcut("One", harmless), shortcut("On My Way", text))
        with(car.commands!!) {
            onPlay()
            onPrepare()
            onPrepareFromMediaId("run/1", null)
            onPrepareFromSearch("One", null)
            onPlayFromUri(Uri.EMPTY, null)
            onPrepareFromUri(Uri.EMPTY, null)
            onSkipToNext()
            onSkipToPrevious()
            onSkipToQueueItem(1)
            onSeekTo(1)
        }
        car.sender = stranger
        tap("run/1")
        say("One")
        assertEquals(listOf("none"), car.said)
        car.sender = RemoteUserInfo(app.packageName, 1, Process.myUid())
        for (entry in listOf("run/2", "ask/2", "run/7", "run", "shortcuts", "", null)) {
            car.said.clear()
            tap(entry)
            assertEquals(listOf("error | This one isn't in the list any more."), car.said, "or the car would wait for it")
        }
        assertEquals(emptySet(), Engine.runs)
        assertEquals(emptyList(), log())
    }

    // ---- What changes ----

    @Test fun theCarFollowsTheApp() {
        connect()
        assertEquals(listOf("error | No shortcuts for the car yet."), car.said)
        assertEquals(emptyList(), pages[CarList.HOME])
        runBlocking { app.repo.save(Automation(name = "One", trigger = Trigger.Manual, actions = listOf(harmless))) }
        until("it is there") { pages[CarList.HOME] == listOf("Shortcuts") }
        assertEquals("none", car.said.last())
        say("some music")
        I18n.useForTest(true)
        Snapshot.sendApplyNotifications()
        until("it is in Hebrew") { pages[CarList.HOME] == listOf("קיצורים") }
        assertEquals("error | “some music” isn't in the list.", car.said.last(), "the driver may not have read it yet")
    }

    /** One without a name is called by what it does, which may be to run another one. */
    @Test fun aNewNameIsUsedEverywhere() {
        connect(shortcut("Morning", harmless), shortcut("", Action.RunAutomation(1, "Morning")))
        assertEquals(listOf("Run “Morning”", "Morning"), pages["shortcuts"])
        runBlocking { app.repo.save(app.repo.get(1)!!.copy(name = "Evening")) }
        until("it has the new name") { pages["shortcuts"] == listOf("Run “Evening”", "Evening") }
    }

    /** Shizuku comes a moment after the app has started, and the rest may be different on every drive. */
    @Test fun whatThePhoneAllowsMayChange() {
        connect(shortcut("News", Action.OpenUrl("https://example.com")), shortcut("Bluetooth on", Action.SetRadio(Radio.BLUETOOTH)))
        assertEquals(emptyList(), pages[CarList.HOME])
        shizuku(comes = true)
        until("the switch is there") { pages["shortcuts"] == listOf("Bluetooth on") }
        turnOnAccessibility()
        plug(car = true)
        until("both are there") { pages["shortcuts"] == listOf("Bluetooth on", "News") }
    }

    @Test fun manyShortcutsAreNoProblem() {
        connect(*Array(300) { shortcut("No. $it", harmless) })
        until("all are there") { pages["shortcuts"]?.size == 300 }
    }

    @Test fun nobodyFindsItWhileItIsOff() {
        assertFalse(CarService.isOn(app))
        CarService.turn(app, true)
        assertTrue(CarService.isOn(app))
        CarService.turn(app, false)
        assertFalse(CarService.isOn(app))
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) fun aPictureIsTheSymbolOnItsColour() {
        val a = shortcut("One", harmless).copy(color = "TEAL", symbol = "star")
        runBlocking { app.repo.save(a.copy(id = 0)) }
        val picture = app.contentResolver.openInputStream(CarPictures.of(app, a)).use { BitmapFactory.decodeStream(it) }
        assertEquals(a.look.hue.usual.top.green, Color(picture.getPixel(0, 0)).green, 0.02f)
        assertEquals(Color.White, Color(picture.getPixel(picture.width / 2, picture.height / 2)))
        assertNotEquals(CarPictures.of(app, a), CarPictures.of(app, a.copy(color = "PINK")), "or the car would keep the old one")
    }
}
