package com.tuvin.pixelautomations

import android.Manifest
import android.app.Activity
import android.app.AppOpsManager
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.UiModeManager
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorManager
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.location.Location
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.telephony.SmsManager
import android.view.KeyEvent
import android.view.Surface
import androidx.test.core.app.ApplicationProvider
import com.tuvin.pixelautomations.actions.CameraCapture
import com.tuvin.pixelautomations.actions.CaptureService
import com.tuvin.pixelautomations.actions.RingActivity
import com.tuvin.pixelautomations.actions.Ringing
import com.tuvin.pixelautomations.actions.Torch
import com.tuvin.pixelautomations.editor.AppViewModel
import com.tuvin.pixelautomations.editor.RunState
import com.tuvin.pixelautomations.engine.AlarmReceiver
import com.tuvin.pixelautomations.engine.AppWatchService
import com.tuvin.pixelautomations.engine.AutomationService
import com.tuvin.pixelautomations.engine.ConfirmReceiver
import com.tuvin.pixelautomations.engine.Engine
import com.tuvin.pixelautomations.engine.MenuReceiver
import com.tuvin.pixelautomations.engine.NfcTagActivity
import com.tuvin.pixelautomations.engine.Notifications
import com.tuvin.pixelautomations.engine.PendingMenus
import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.model.AppRef
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.Condition
import com.tuvin.pixelautomations.model.MenuOption
import com.tuvin.pixelautomations.model.Radio
import com.tuvin.pixelautomations.model.RunMode
import com.tuvin.pixelautomations.model.SendMode
import com.tuvin.pixelautomations.model.SendVia
import com.tuvin.pixelautomations.model.Toggle
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.setup.Connections
import com.tuvin.pixelautomations.setup.Permissions
import com.tuvin.pixelautomations.triggers.Locations
import com.tuvin.pixelautomations.ui.ThemeMode
import com.tuvin.pixelautomations.ui.ThemeSettings
import kotlin.test.assertNotNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.AudioDeviceInfoBuilder
import org.robolectric.shadows.SensorEventBuilder
import org.robolectric.shadows.ShadowCameraCaptureSessionImpl
import org.robolectric.shadows.ShadowCameraCharacteristics
import org.robolectric.shadows.ShadowCameraDeviceImpl
import org.robolectric.shadows.ShadowNotificationManager
import org.robolectric.shadows.ShadowSensor
import org.robolectric.shadows.ShadowService
import org.robolectric.shadows.ShadowSettings
import org.robolectric.shadows.ShadowSmsManager
import org.robolectric.shadows.ShadowSystemClock
import org.robolectric.shadows.ShadowTextToSpeech
import java.net.ServerSocket
import java.time.Duration
import java.util.concurrent.CompletableFuture
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Deferred
import org.robolectric.shadows.ShadowMediaPlayer
import org.robolectric.shadows.util.DataSource

/** The run log says what an action really did, and an action Android refuses fails instead of taking the app down. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = App::class)
class RunOutcomeTest {
    private val app: App = ApplicationProvider.getApplicationContext()

    @After fun close() = endRuns()

    private fun automation(action: Action, mode: RunMode = RunMode.IMMEDIATELY) =
        Automation(name = "Test", trigger = Trigger.Charger(true), actions = listOf(action), runMode = mode)

    /** Runs [action] through the engine and returns the line it leaves in the run log. */
    private fun logOf(action: Action): String = runBlocking {
        Engine.run(app, automation(action), "Test", notify = false)
        app.repo.log.first().first().result
    }

    private fun notifications() = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications

    /** The app's next request to start [service], if there was one. */
    private fun started(service: Class<out Service>): Intent? =
        generateSequence { shadowOf(app).nextStartedService }.firstOrNull { it.component?.className == service.name }

    private suspend fun <T : Any> eventually(what: String, get: suspend () -> T?): T = withTimeout(5_000) {
        var value = get()
        while (value == null) {
            shadowOf(Looper.getMainLooper()).idle()
            delay(20)
            value = get()
        }
        value
    }.also { println("$what: $it") }

    /** What Android 14+ does when an app that isn't on screen goes for the camera without an exemption. */
    @Implements(Service::class)
    class RefusingService : ShadowService() {
        @Implementation
        override fun startForeground(id: Int, notification: Notification?, foregroundServiceType: Int) {
            throw SecurityException("Starting FGS with type camera: the app must be in the eligible state")
        }
    }

    /** Takes a photo up to the point where Android decides about the camera, and returns the line in the run log. */
    private fun logOfPhoto(): String = runBlocking {
        shadowOf(app).grantPermissions(Manifest.permission.CAMERA)
        val run = async(Dispatchers.Default) { logOf(Action.CapturePhoto()) }
        val start = eventually("service start") { started(CaptureService::class.java) }

        // Android delivers the start on the main thread, where an exception ends the app.
        Robolectric.buildService(CaptureService::class.java, start).create().startCommand(0, 1)
        run.await()
    }

    @Test
    @Config(shadows = [RefusingService::class])
    fun aRefusedCameraFailsTheActionInsteadOfCrashingTheApp() {
        val line = logOfPhoto()
        assertTrue(line.startsWith("Failed: Camera"), line)
        assertContains(line, "Accessibility")
    }

    /** With "Camera access" off in Quick Settings, Android hands out black pictures without any error. */
    @Test fun aCameraSwitchedOffForTheWholePhoneIsLoggedAsFailed() {
        shadowOf(app.getSystemService(AppOpsManager::class.java))
            .setMode(AppOpsManager.OPSTR_CAMERA, Process.myUid(), app.packageName, AppOpsManager.MODE_IGNORED)
        val line = logOfPhoto()
        assertTrue(line.startsWith("Failed: Camera"), line)
        assertContains(line, "Quick Settings")
    }

    /** Another app takes the camera while it is being set up. Android reports that on a thread nobody else watches. */
    @Implements(className = "android.hardware.camera2.impl.CameraDeviceImpl")
    class LostCamera : ShadowCameraDeviceImpl() {
        @Implementation
        public override fun createCaptureRequest(templateType: Int): CaptureRequest.Builder =
            throw IllegalStateException("CameraDevice was already closed")
    }

    /** The same, a moment earlier. */
    @Implements(className = "android.hardware.camera2.impl.CameraDeviceImpl")
    class ClosedCamera : ShadowCameraDeviceImpl() {
        @Implementation
        public override fun createCaptureSession(outputs: List<Surface>, callback: CameraCaptureSession.StateCallback, handler: Handler): Unit =
            throw IllegalStateException("CameraDevice was already closed")
    }

    /** A camera whose chip sits turned by [chip] degrees in the phone. */
    private fun addCamera(front: Boolean, chip: Int) {
        val camera = ShadowCameraCharacteristics.newCameraCharacteristics()
        val facing = if (front) CameraMetadata.LENS_FACING_FRONT else CameraMetadata.LENS_FACING_BACK
        shadowOf(camera).set(CameraCharacteristics.LENS_FACING, facing)
        shadowOf(camera).set(CameraCharacteristics.SENSOR_ORIENTATION, chip)
        shadowOf(app.getSystemService(CameraManager::class.java)).addCamera(if (front) "1" else "0", camera)
    }

    private fun whyThePhotoFailed(): String? {
        addCamera(front = false, chip = 90)
        return assertFailsWith<IllegalStateException> { runBlocking { CameraCapture.capture(app, front = false) } }.message
    }

    @Test
    @Config(shadows = [LostCamera::class])
    fun aCameraLostToAnotherAppFailsInsteadOfCrashingTheApp() = assertEquals("another app is using it", whyThePhotoFailed())

    @Test
    @Config(shadows = [ClosedCamera::class])
    fun aCameraLostBeforeItIsSetUpSaysSo() = assertEquals("another app is using it", whyThePhotoFailed())

    @Implements(className = "android.hardware.camera2.impl.CameraDeviceImpl")
    class AskedCamera : ShadowCameraDeviceImpl() {
        @Implementation
        public override fun createCaptureRequest(templateType: Int): CaptureRequest.Builder =
            super.createCaptureRequest(templateType).also { request = it }

        companion object {
            var request: CaptureRequest.Builder? = null
        }
    }

    @Implements(className = "android.hardware.camera2.impl.CameraCaptureSessionImpl")
    class AskedSession : ShadowCameraCaptureSessionImpl() {
        @Implementation
        override fun capture(request: CaptureRequest, listener: CameraCaptureSession.CaptureCallback?, handler: Handler?): Int {
            asked = true
            return 1
        }

        companion object {
            @Volatile var asked = false
        }
    }

    /** How far the camera is told to turn the photo while gravity pulls along [held], or null if it isn't told. */
    private fun turnOfThePhoto(front: Boolean, held: FloatArray?): Int? = runBlocking {
        AskedSession.asked = false
        val photo = launch(Dispatchers.Default) { CameraCapture.capture(app, front) }
        eventually("photo") {
            val sensors = shadowOf(app.getSystemService(SensorManager::class.java))
            if (held != null) sensors.sendSensorEventToListeners(SensorEventBuilder.newBuilder().setSensor(gravity).setValues(held).build())
            ShadowSystemClock.advanceBy(Duration.ofMillis(100))
            true.takeIf { AskedSession.asked }
        }
        photo.cancelAndJoin()
        assertEquals(emptyList(), shadowOf(app.getSystemService(SensorManager::class.java)).listeners, "still listening after the photo")
        AskedCamera.request?.get(CaptureRequest.JPEG_ORIENTATION)
    }

    private val gravity by lazy { ShadowSensor.newInstance(Sensor.TYPE_ACCELEROMETER) }

    /** The camera chips sit sideways in a phone, so a picture is upright only if the camera knows how the phone is held. */
    @Test
    @Config(shadows = [AskedCamera::class, AskedSession::class])
    fun photosAreUprightHoweverThePhoneIsHeld() {
        addCamera(front = false, chip = 90)
        addCamera(front = true, chip = 270)
        assertEquals(listOf<Int?>(90, 270), listOf(turnOfThePhoto(false, null), turnOfThePhoto(true, null)), "no motion sensor")
        shadowOf(app.getSystemService(SensorManager::class.java)).addSensor(gravity)

        fun held(x: Float, y: Float, z: Float) = floatArrayOf(x, y, z).let { listOf(turnOfThePhoto(false, it), turnOfThePhoto(true, it)) }
        assertEquals(listOf<Int?>(90, 270), held(0.5f, 9.7f, 1f), "upright")
        assertEquals(listOf<Int?>(180, 180), held(-9.7f, 0.5f, 1f), "left side up")
        assertEquals(listOf<Int?>(270, 90), held(0.5f, -9.7f, 1f), "upside down")
        assertEquals(listOf<Int?>(0, 0), held(9.7f, 0.5f, 1f), "right side up")
        assertEquals(listOf<Int?>(90, 270), held(0.1f, 0.1f, 9.8f), "flat on a table")
    }

    /** A tap on Run allows the camera for only 10 seconds, so a later photo needs it claimed at the tap and kept. */
    @Test fun aTappedRunHoldsTheCameraFromTheTapToTheEnd() = runBlocking {
        shadowOf(app).grantPermissions(Manifest.permission.CAMERA)
        val a = automation(Action.Wait(3), RunMode.AFTER_CONFIRMATION)
        val id = app.repo.save(a.copy(actions = a.actions + Action.CapturePhoto()))
        app.sendBroadcast(Intent(app, ConfirmReceiver::class.java).putExtra(ConfirmReceiver.EXTRA_ID, id))
        val tapped = System.nanoTime()

        val claim = eventually("claim") { started(CaptureService::class.java) }
        assertTrue((System.nanoTime() - tapped) / 1e9 < 2.5, "claimed only when the photo was due")
        val service = Robolectric.buildService(CaptureService::class.java, claim).create().startCommand(0, 1)

        eventually("photo") { started(CaptureService::class.java) }
        assertEquals(null, shadowOf(app).nextStoppedService, "given up before the photo")
        service.startCommand(0, 2)
        assertContains(eventually("log") { app.repo.log.first().firstOrNull() }.result, "this phone doesn't have one")
        eventually("stop") { shadowOf(app).nextStoppedService }
        Unit
    }

    /** After Stop in Android's list of active apps, only alarms still arrive, and Android soon freezes what they start. */
    @Test fun anAlarmBringsTheBackgroundServiceBack() = runBlocking {
        val id = app.repo.save(automation(Action.Vibrate()).copy(trigger = Trigger.TimeOfDay(7, 0)))
        app.sendBroadcast(Intent(app, AlarmReceiver::class.java).putExtra(AlarmReceiver.EXTRA_ID, id))
        eventually("service start") { started(AutomationService::class.java) }
        Unit
    }

    @Test fun anNfcTagBringsTheBackgroundServiceBack() = runBlocking {
        assumeTrue("the stand-in for a tap is in debug builds only", BuildConfig.DEBUG)
        Robolectric.buildActivity(NfcTagActivity::class.java, Intent().putExtra("debug_tag_id", "0402")).create()
        eventually("service start") { started(AutomationService::class.java) }
        Unit
    }

    /** With background usage turned off in the battery settings, Android ignores startForeground without an error. */
    @Implements(Service::class)
    class IgnoredService : ShadowService() {
        @Implementation
        override fun startForeground(id: Int, notification: Notification?, foregroundServiceType: Int) {
            asked++
        }

        companion object {
            var asked = 0
        }
    }

    /** Android ends the app 30 seconds after a startForegroundService that no startForeground followed. */
    @Test
    @Config(shadows = [IgnoredService::class])
    fun theBackgroundServiceAnswersEveryStart() {
        val service = Robolectric.buildService(AutomationService::class.java).create()
        val asked = IgnoredService.asked
        service.startCommand(0, 1)
        assertEquals(asked + 1, IgnoredService.asked)
    }

    /** Android ends an app that stops the service before its notification is there, and forgets the one before at once. */
    @Test fun theBackgroundServiceIsNeverStoppedTooEarly() {
        fun stopped() = shadowOf(app).nextStoppedService
        val first = Robolectric.buildService(AutomationService::class.java).create()
        AutomationService.update(app, needed = false)
        assertNotNull(stopped())
        // The next run begins and ends before the first service has heard that it is over.
        AutomationService.update(app, needed = true)
        AutomationService.update(app, needed = false)
        assertNull(stopped())
        first.destroy()
        val next = Robolectric.buildService(AutomationService::class.java).create().startCommand(0, 1).get()
        assertTrue(shadowOf(next).isStoppedBySelf, "it goes by itself, once its notification is there")
        AutomationService.update(app, needed = true)
    }

    /** How Android answers once it has let the service go. */
    @Implements(Service::class)
    class LetGo : ShadowService() {
        @Implementation
        override fun stopSelfResult(id: Int): Boolean = false
    }

    /** A start can still be on its way to a service that was stopped meanwhile. The next service has nothing to do with it. */
    @Test
    @Config(shadows = [LetGo::class])
    fun aLateStartBringsNoServiceBack() {
        val first = Robolectric.buildService(AutomationService::class.java).create()
        AutomationService.update(app, needed = false)
        assertNotNull(shadowOf(app).nextStoppedService)
        first.startCommand(0, 1)
        AutomationService.update(app, needed = true)
        AutomationService.update(app, needed = false)
        assertNull(shadowOf(app).nextStoppedService, "the next one may not have its notification yet")
        first.destroy()
        AutomationService.update(app, needed = true)
    }

    /** Android may restart the service after a crash; there is no run left to answer to. */
    @Test fun aCaptureServiceWithNobodyWaitingJustStops() {
        val service = Robolectric.buildService(CaptureService::class.java).create().startCommand(0, 1).get()
        assertTrue(shadowOf(service).isStoppedBySelf)
    }

    @Test fun aPhotoWithoutPermissionIsLoggedAsFailed() {
        assertEquals("Failed: Camera permission is off", logOf(Action.CapturePhoto()))
        assertEquals("Failed: Microphone permission is off", logOf(Action.RecordAudio(3)))
    }

    /** Do Not Disturb that someone else turned on: from Android 15 an app can end only its own. */
    @Implements(NotificationManager::class)
    class StubbornDnd : ShadowNotificationManager() {
        @Implementation
        override fun setInterruptionFilter(interruptionFilter: Int) = Unit
        @Implementation
        override fun getCurrentInterruptionFilter(): Int = NotificationManager.INTERRUPTION_FILTER_PRIORITY
    }

    @Test
    @Config(shadows = [StubbornDnd::class])
    fun doNotDisturbThatStaysOnIsReported() {
        assertContains(logOf(Action.SetDnd(false)), "still on")
    }

    @Test fun doNotDisturbThatTurnsOffIsJustRan() {
        val dnd = app.getSystemService(NotificationManager::class.java)
        dnd.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
        assertEquals("Ran 1 action", logOf(Action.SetDnd(false)))
        assertEquals(NotificationManager.INTERRUPTION_FILTER_ALL, dnd.currentInterruptionFilter)
    }

    /** From a shortcut that was saved unfinished and that another one runs, or from a file. */
    @Test fun aStepThatLacksSomethingSaysWhat() {
        assertEquals("Failed: Choose an app", logOf(Action.OpenApp(AppRef("", ""))))
        assertEquals("Failed: Choose a shortcut", logOf(Action.RunAutomation(0, "")))
        assertEquals("Failed: “Lights” no longer exists", logOf(Action.RunAutomation(0, "Lights")))
        assertEquals("Failed: Type a web address", logOf(Action.Webhook("example.com/hook")))
        assertEquals("Failed: Choose a camera", logOf(Action.CapturePhoto(front = false, back = false)))
    }

    /** Without its beginning no address can be reached, and the token would be shown as set up all the same. */
    @Test fun homeAssistantNeedsAWholeAddress() {
        val store = Connections(app)
        store.homeAssistantToken = "secret"
        listOf("" to false, "homeassistant.local:8123" to false, "http://" to false, "http://homeassistant.local:8123" to true, "HTTPS://a.b" to true)
            .forEach { (address, ready) -> store.homeAssistantUrl = address; assertEquals(ready, store.homeAssistantReady, address) }
    }

    @Test fun anActionThatOnlyPostedATapToOpenSaysSo() {
        assertContains(logOf(Action.OpenUrl("https://example.com")), "Waiting for your tap")
    }

    /** Without Shizuku Android only lets the app open the page with the switch, so the log can't call that done. */
    @Test fun aSwitchThatWasOnlyOpenedSaysSo() {
        ShadowSettings.setCanDrawOverlays(true)
        app.getSystemService(WifiManager::class.java).isWifiEnabled = true
        assertEquals("Ran 1 action · Opened Wi-Fi: the last tap is yours", logOf(Action.SetRadio(Radio.WIFI, Toggle.OFF)))
        assertEquals("Ran 1 action", logOf(Action.SetRadio(Radio.WIFI, Toggle.ON)), "it was on already, a tap would turn it off")
        assertContains(logOf(Action.ForceStop(AppRef("com.example", "Example"))), "the last tap is yours")
    }

    @Implements(Locations::class)
    class SomewhereInLondon {
        @Implementation
        @Suppress("unused", "RedundantSuspendModifier", "UNUSED_PARAMETER")
        suspend fun current(ctx: Context, timeoutMs: Long): Location? = Location("test")
    }

    /** WhatsApp and Telegram open with the text filled in; without Auto-send, pressing Send is up to the user. */
    @Test
    @Config(shadows = [SomewhereInLondon::class], instrumentedPackages = ["com.tuvin.pixelautomations.triggers"])
    fun aChatThatWasOnlyOpenedSaysSo() {
        ShadowSettings.setCanDrawOverlays(true)
        val byHand = Action.SendLocation(SendVia.WHATSAPP, SendMode.PREFILLED, to = "5551234")
        assertEquals("Ran 1 action · Opened WhatsApp: the last tap is yours", logOf(byHand))
        assertEquals("Ran 1 action · Opened Telegram: the last tap is yours", logOf(byHand.copy(via = SendVia.TELEGRAM)))
        // Only the service in Accessibility can press Send, and it is off here.
        assertEquals("Ran 1 action · Opened WhatsApp: the last tap is yours", logOf(byHand.copy(mode = SendMode.AUTO)))
    }

    /** Android lets an app that is on the screen open others, so a shortcut that is run there doesn't ask for another tap. */
    @Test fun whatIsRunInTheAppOpensRightAway() {
        val page = Action.OpenUrl("https://example.com")
        assertEquals("Ran 1 action · Waiting for your tap to open https://example.com", logOf(page))
        assertNull(shadowOf(app).nextStartedActivity)
        app.inFront = true
        assertEquals("Ran 1 action", logOf(page))
        assertEquals("https://example.com", shadowOf(app).nextStartedActivity.dataString)
        // Android compares the beginning letter by letter, and browsers only know the small ones.
        assertContains(logOf(Action.OpenUrl("HTTPS://example.com/Menu")), "Ran 1 action")
        assertEquals("https://example.com/Menu", shadowOf(app).nextStartedActivity.dataString)
        assertContains(logOf(Action.OpenUrl("Some-App://Page")), "Ran 1 action")
        assertEquals("Some-App://Page", shadowOf(app).nextStartedActivity.dataString)
        assertEquals("Tap to open https://example.com", notifications().single().extras.getString(Notification.EXTRA_TITLE), "only the first time")
    }

    private val blocked = "Failed: Notification not shown: turned off in Android's settings"

    /** Android silently drops what an app posts while its notifications are off. */
    @Test fun aBlockedNotificationIsLoggedAsFailed() = runBlocking {
        shadowOf(app.getSystemService(NotificationManager::class.java)).setNotificationsEnabled(false)
        listOf(
            Action.ShowNotification("Hi"),
            Action.OpenUrl("https://example.com"), // posts a "Tap to open"
            Action.ChooseFromMenu("Which?", listOf(MenuOption("This one"))),
        ).forEach { assertEquals(blocked, logOf(it), "$it") }

        app.repo.save(automation(Action.Vibrate(), RunMode.AFTER_CONFIRMATION))
        Engine.onEvent(app, "Test") { true }
        assertEquals(blocked, app.repo.log.first().first().result, "the question whether to run")
    }

    @Test fun oneKindOfNotificationTurnedOffCountsAsBlocked() {
        app.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(Notifications.FROM_ACTIONS, "Off", NotificationManager.IMPORTANCE_NONE))
        assertEquals(blocked, logOf(Action.ShowNotification("Hi")))
    }

    @Test fun aBlockedNotificationDoesNotCancelTheStepsAfterIt() = runBlocking {
        shadowOf(app.getSystemService(NotificationManager::class.java)).setNotificationsEnabled(false)
        val steps = listOf(Action.ShowNotification("Hi"), Action.OpenUrl("https://example.com"), Action.CopyToClipboard("Still here"))
        Engine.run(app, automation(steps[0]).copy(actions = steps), "Test", notify = false)
        assertEquals("Still here", app.getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text)
    }

    /** Speech that ends with [end] instead of being spoken. */
    @Implements(TextToSpeech::class)
    class BrokenSpeech : ShadowTextToSpeech() {
        @Implementation
        override fun speak(text: CharSequence?, queueMode: Int, params: Bundle?, utteranceId: String?): Int {
            end(utteranceProgressListener)
            return TextToSpeech.SUCCESS
        }

        companion object {
            lateinit var end: (UtteranceProgressListener) -> Unit
        }
    }

    private fun assertSpeechFails(result: String, end: (UtteranceProgressListener) -> Unit) = runBlocking {
        BrokenSpeech.end = end
        val run = async(Dispatchers.Default) { assertTheNextStepRunsAfter(Action.Speak("Hi"), result) }
        shadowOf(eventually("voice") { ShadowTextToSpeech.getLastTextToSpeechInstance() }).onInitListener.onInit(TextToSpeech.SUCCESS)
        run.await()
    }

    /** What Android answers for a voice that isn't downloaded yet. */
    @Test
    @Config(shadows = [BrokenSpeech::class])
    fun aTextThatWasNotSpokenIsLoggedAsFailed() =
        assertSpeechFails("Failed: Text not spoken (error -9)") { it.onError("automation", TextToSpeech.ERROR_NOT_INSTALLED_YET) }

    /** A screen reader that starts talking stops all other speech. */
    @Test
    @Config(shadows = [BrokenSpeech::class])
    fun aTextThatWasInterruptedIsLoggedAsFailed() =
        assertSpeechFails("Failed: Speech was interrupted") { it.onStop("automation", true) }

    /** Robolectric's phone can't split a long text; this one puts 10 characters in each part. */
    @Implements(SmsManager::class)
    class SplittingSms : ShadowSmsManager() {
        @Implementation
        fun divideMessage(text: String): ArrayList<String> = ArrayList(text.chunked(10))
    }

    private val text = Action.SendSms(to = "5551234", body = "hi", includeLocation = false)

    /** Sends [action], lets the phone answer with one of [results] per part, and returns the line in the run log. */
    private fun logOfTextAnsweredWith(vararg results: Int, action: Action = text): String = runBlocking {
        shadowOf(app).grantPermissions(Manifest.permission.SEND_SMS)
        val run = async(Dispatchers.Default) { logOf(action) }
        val sms = shadowOf(app.getSystemService(SmsManager::class.java))
        val reports: List<PendingIntent?> = eventually("text") {
            sms.lastSentTextMessageParams?.let { listOf(it.sentIntent) } ?: sms.lastSentMultipartTextMessageParams?.let { it.sentIntents.orEmpty() }
        }
        assertEquals(results.size, reports.filterNotNull().size, "the phone must be asked whether each part went out")
        reports.filterNotNull().zip(results.toList()).forEach { (report, result) ->
            app.sendOrderedBroadcast(shadowOf(report).savedIntent, null, null, null, result, null, null)
            shadowOf(Looper.getMainLooper()).idle()
        }
        run.await()
    }

    @Test
    @Config(shadows = [SplittingSms::class])
    fun aTextWithoutSignalIsLoggedAsFailed() {
        assertEquals("Failed: Text not sent: no mobile signal", logOfTextAnsweredWith(SmsManager.RESULT_ERROR_NO_SERVICE))
    }

    @Test
    @Config(shadows = [SplittingSms::class])
    fun aTextInAirplaneModeIsLoggedAsFailed() {
        Settings.Global.putInt(app.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 1)
        assertEquals("Failed: Text not sent: airplane mode is on", logOfTextAnsweredWith(SmsManager.RESULT_ERROR_RADIO_OFF))
    }

    @Test
    @Config(shadows = [SplittingSms::class])
    fun aTextWithoutASimSaysSo() {
        assertEquals("Failed: Text not sent: no SIM, or no SIM chosen for texts", logOfTextAnsweredWith(SmsManager.RESULT_NO_DEFAULT_SMS_APP))
    }

    @Test
    @Config(shadows = [SplittingSms::class])
    fun aTextThatWentOutIsLoggedAsSent() {
        assertEquals("Ran 1 action · Text sent", logOfTextAnsweredWith(Activity.RESULT_OK))
    }

    @Test
    @Config(shadows = [SplittingSms::class])
    fun aLongTextIsSentOnlyWhenEveryPartIs() {
        val long = text.copy(body = "0123456789 and more")
        assertEquals(
            "Failed: Text not sent: no mobile signal",
            logOfTextAnsweredWith(Activity.RESULT_OK, SmsManager.RESULT_ERROR_NO_SERVICE, action = long),
        )
    }

    /** Android itself only says "Invalid message body". */
    @Test fun aTextWithNothingInItSaysWhy() {
        shadowOf(app).grantPermissions(Manifest.permission.SEND_SMS)
        assertEquals("Failed: Couldn't get a location. Check that Location is on and allowed.", logOf(Action.SendSms(to = "5551234", includeLocation = true)))
        assertEquals("Failed: The message is empty", logOf(text.copy(body = "")))
    }

    /** A lost phone without signal or location: that step fails, the ones after it still run. */
    private fun assertTheNextStepRunsAfter(action: Action, result: String) = runBlocking {
        val a = automation(action).copy(actions = listOf(action, Action.ShowNotification("Still here")))
        Engine.run(app, a, "Test", notify = false)
        assertEquals(result, app.repo.log.first().first().result)
        val (steps, notices) = notifications().partition { it.channelId == Notifications.FROM_ACTIONS }
        assertEquals("Still here", steps.single().extras.getString(Notification.EXTRA_TITLE))
        assertEquals("“Test” failed", notices.single().extras.getString(Notification.EXTRA_TITLE))
    }

    @Test fun aFailedTextDoesNotCancelTheStepsAfterIt() =
        assertTheNextStepRunsAfter(text, "Failed: Send SMS permission is off")

    @Test fun aMissingLocationDoesNotCancelTheStepsAfterIt() =
        assertTheNextStepRunsAfter(Action.SendLocation(to = "5551234"), "Failed: Couldn't get a location. Check that Location is on and allowed.")

    @Test fun aFailedAlarmDoesNotCancelTheStepsAfterIt() {
        app.inFront = true
        shadowOf(app).checkActivities(true) // a phone without a clock app
        val line = logOf(Action.SetAlarm())
        assertTrue(line.startsWith("Failed: "), line)
        app.getSystemService(NotificationManager::class.java).cancelAll()
        assertTheNextStepRunsAfter(Action.SetAlarm(), line)
    }

    /** Waiting for a recording or a Wait must not delay another automation with the same trigger. */
    @Test fun aLongRunDoesNotHoldUpTheNextAutomation() = runBlocking {
        app.repo.save(automation(Action.Wait(3_600)))
        app.repo.save(automation(Action.ShowNotification("On time")))
        withTimeout(5_000) { Engine.onEvent(app, "Test") { true } }
        eventually("notification") { notifications().firstOrNull() }
        Unit
    }

    /** Whoever tapped is waiting, so a failure can't stay in the log alone. */
    private fun assertAFailureIsShownAfter(tap: suspend () -> Unit) = runBlocking {
        tap()
        val shown = eventually("notification") { notifications().firstOrNull() }
        assertEquals("“Test” failed", shown.extras.getString(Notification.EXTRA_TITLE))
        assertEquals("Camera permission is off", shown.extras.getString(Notification.EXTRA_TEXT))
    }

    @Test fun aFailureAfterTappingRunShowsANotification() = assertAFailureIsShownAfter {
        val id = app.repo.save(automation(Action.CapturePhoto(), RunMode.AFTER_CONFIRMATION))
        app.sendBroadcast(Intent(app, ConfirmReceiver::class.java).putExtra(ConfirmReceiver.EXTRA_ID, id))
    }

    @Test fun aFailureAfterRunNowShowsANotification() = assertAFailureIsShownAfter {
        AppViewModel(app).runNow(automation(Action.CapturePhoto()))
    }

    @Test fun aFailureAfterAMenuChoiceShowsANotification() = assertAFailureIsShownAfter {
        val menu = automation(Action.ChooseFromMenu("Which?", listOf(MenuOption("Photo", listOf(Action.CapturePhoto())))))
        choose(PendingMenus.put(menu, 0))
    }

    /** Nobody may be watching, so a failure shows a notification even where “Notify When Run” is off; unless the app itself says it. */
    @Test fun aFailureIsShownOnlyOnce() = runBlocking {
        val photo = automation(Action.CapturePhoto())
        Engine.run(app, photo, "Test", notify = false, seen = { true })
        assertEquals(emptyList(), notifications())
        Engine.run(app, photo, "Test", notify = false)
        assertEquals("“Test” failed", notifications().single().extras.getString(Notification.EXTRA_TITLE))
        Engine.run(app, automation(Action.CopyToClipboard("Fine")), "Test", notify = false)
        assertEquals(1, notifications().size, "a run that worked stays quiet")
    }

    private fun clipboard() = app.getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text

    /**
     * Runs [step] between two others and stops it once [there] says it has begun; [then] lets it go on. Gives its line in the
     * log. [after] must not come any more.
     */
    private fun logOfARunStoppedIn(
        step: Action, there: suspend () -> Any?, then: () -> Unit = {}, after: Action = Action.CopyToClipboard("After"),
    ): String = runBlocking {
        val model = AppViewModel(app)
        val a = automation(step).copy(id = 5, actions = listOf(Action.CopyToClipboard("Before"), step, after))
        model.runNow(a)
        eventually("step") { there() }
        assertEquals(RunState.RUNNING, model.runs[5])
        model.stop(5)
        assertEquals(null, model.runs[5])
        then()
        val line = eventually("log") { app.repo.log.first().firstOrNull() }.result
        assertEquals("Before", clipboard(), "no step may follow")
        assertEquals(emptyList(), notifications(), "stopping is no failure")
        assertEquals(null, model.failure)
        line
    }

    @Test fun aRunThatIsStoppedSaysHowFarItCame() =
        assertEquals("Stopped after 1 action", logOfARunStoppedIn(Action.Wait(3_600), { clipboard() }))

    private fun light(mode: Toggle) {
        addCamera(front = false, chip = 90)
        shadowOf(app.getSystemService(CameraManager::class.java).getCameraCharacteristics("0")).set(CameraCharacteristics.FLASH_INFO_AVAILABLE, true)
        Torch.set(app, mode)
    }

    /** Whoever stops it because they still need the light would sit in the dark. */
    @Test fun aRunThatIsStoppedLeavesALightOnThatWasOn() {
        light(Toggle.ON)
        logOfARunStoppedIn(Action.Wait(3_600), { clipboard() }, after = Action.Flashlight(Toggle.OFF))
        assertTrue(Torch.isOn(app))
    }

    @Test fun aRunThatIsStoppedPutsOutItsOwnLight() {
        light(Toggle.OFF)
        logOfARunStoppedIn(
            Action.If(Condition.BatteryAbove(-1), listOf(Action.Flashlight(), Action.Wait(3_600))), { Torch.isOn(app).takeIf { it } }, after = Action.Flashlight(),
        )
        assertFalse(Torch.isOn(app), "the last step would have done so")
    }

    @Test fun aLightFromBeforeAMenuIsPutOutToo() = runBlocking {
        light(Toggle.ON)
        val a = automation(Action.Wait(1)).copy(id = 5, actions = listOf(Action.Flashlight(Toggle.ON), Action.Wait(1), Action.Flashlight(Toggle.OFF)))
        Engine.launchRun(app, 5) { Engine.runFrom(app, a, 2, "Test", notify = false, prefix = listOf(Action.Wait(3_600))) }
        delay(300)
        assertTrue(Torch.isOn(app))
        Engine.stop(app, 5)
        eventually("dark") { true.takeIf { !Torch.isOn(app) } }
        Unit
    }

    /** The text can't be called back, so the log still has to say that it went out. */
    @Test
    @Config(shadows = [SplittingSms::class])
    fun aTextOnItsWayStillReports() {
        shadowOf(app).grantPermissions(Manifest.permission.SEND_SMS)
        val sms = shadowOf(app.getSystemService(SmsManager::class.java))
        fun answer() = app.sendOrderedBroadcast(shadowOf(sms.lastSentTextMessageParams.sentIntent).savedIntent, null, null, null, Activity.RESULT_OK, null, null)
        val menu = Action.ChooseFromMenu("Which?", listOf(MenuOption("This one")))
        assertEquals("Stopped after 2 actions · Text sent", logOfARunStoppedIn(text, { sms.lastSentTextMessageParams }, ::answer, after = menu))
    }

    private fun choose(token: Int) = app.sendBroadcast(
        Intent(app, MenuReceiver::class.java).putExtra(MenuReceiver.EXTRA_TOKEN, token).putExtra(MenuReceiver.EXTRA_OPTION, 0),
    )

    /** Whatever started a run, its card shows it and can stop it, also after the app was closed and opened again. */
    @Test fun everyRunCanBeSeenAndStopped() = runBlocking {
        fun steps(text: String) = listOf(Action.CopyToClipboard(text), Action.Wait(3_600), Action.CopyToClipboard("Too far"))
        suspend fun stop(id: Long, text: String) {
            eventually("first step") { true.takeIf { clipboard() == text } }
            val model = AppViewModel(app) // another one than when it was started
            assertEquals(mapOf(id to RunState.RUNNING), model.runs)
            model.stop(id)
            assertEquals(emptyMap(), model.runs)
        }
        val id = app.repo.save(automation(Action.Vibrate()).copy(actions = steps("By its trigger")))
        Engine.onTriggered(app, id, "Test")
        stop(id, "By its trigger")
        choose(PendingMenus.put(Automation(5, trigger = Trigger.Manual, actions = listOf(Action.ChooseFromMenu("Which?", listOf(MenuOption("This", steps("From a menu")))))), 0))
        stop(5, "From a menu")
        val lines = eventually("log") { app.repo.log.first().takeIf { it.size == 2 } }
        assertEquals(listOf("Stopped after 1 action"), lines.map { it.result }.distinct())
        assertEquals("From a menu", clipboard())
    }

    /** What waits for a choice goes with a deleted shortcut, too, and a draft that is saved takes it along. */
    @Test fun aMenuBelongsToItsShortcut() = runBlocking {
        fun menu(id: Long) = PendingMenus.put(Automation(id, trigger = Trigger.Manual, actions = listOf(Action.ChooseFromMenu("?", listOf(MenuOption("Yes"))))), 0)
        val (draft, other) = menu(0) to menu(6)
        Engine.saved(5)
        AppViewModel(app).stop(5)
        assertNull(PendingMenus.take(draft))
        assertNotNull(PendingMenus.take(other))
        Unit
    }

    /** The same goes for a question that only comes after the draft was saved, while its run went on. */
    @Test fun aLaterMenuBelongsToItsShortcutToo() = runBlocking {
        val model = AppViewModel(app)
        val menu = Action.ChooseFromMenu("Which?", listOf(MenuOption("This", listOf(Action.CopyToClipboard("Chosen"), Action.Wait(3_600)))))
        suspend fun question(number: Long): Notification {
            model.runNow(Automation(trigger = Trigger.Manual, actions = listOf(Action.CopyToClipboard("Run $number"), Action.Wait(1), menu)))
            eventually("first step") { true.takeIf { clipboard() == "Run $number" } }
            Engine.saved(number)
            val question = eventually("question") { notifications().singleOrNull() }
            model.stop(0)
            assertEquals(1, notifications().size, "another new draft was thrown away")
            return question
        }
        question(5)
        model.stop(5)
        assertEquals(emptyList(), notifications(), "it was deleted")
        question(6).actions[0].actionIntent.send()
        eventually("choice") { true.takeIf { clipboard() == "Chosen" } }
        assertEquals(mapOf(6L to RunState.RUNNING), model.runs)
        model.stop(6)
    }

    /** Without a foreground service Android freezes an app about a minute after it was left, and what it is running with it. */
    @Test fun theBackgroundServiceIsThereForEveryRun() = runBlocking {
        val model = AppViewModel(app)
        Robolectric.buildService(AutomationService::class.java).create()
        suspend fun run(id: Long) {
            model.runNow(Automation(id, trigger = Trigger.Manual, actions = listOf(Action.CopyToClipboard("Run $id"), Action.Wait(3_600))))
            eventually("service start") { started(AutomationService::class.java) }
            eventually("first step") { true.takeIf { clipboard() == "Run $id" } }
        }
        run(5)
        run(6)
        model.stop(5)
        eventually("log") { app.repo.log.first().firstOrNull() }
        delay(200)
        assertNull(shadowOf(app).nextStoppedService, "the other one still goes on")
        model.stop(6)
        eventually("service stop") { shadowOf(app).nextStoppedService }

        app.repo.save(automation(Action.Vibrate()))
        Robolectric.buildService(AutomationService::class.java).create()
        run(7)
        model.stop(7)
        eventually("log") { app.repo.log.first().takeIf { it.size == 3 } }
        delay(200)
        assertNull(shadowOf(app).nextStoppedService, "an automation waits for its trigger")
    }

    /** Those that are there when the service begins are no news, and a loudspeaker is none at all. */
    @Test fun headphonesStartItOnceTheyCanBeHeard() = runBlocking {
        val sound = shadowOf(app.getSystemService(AudioManager::class.java))
        fun device(type: Int) = AudioDeviceInfoBuilder.newBuilder().setType(type).build()
        val cable = device(AudioDeviceInfo.TYPE_WIRED_HEADPHONES)
        sound.setOutputDevices(listOf(device(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER), cable))
        app.repo.save(automation(Action.CopyToClipboard("On")).copy(trigger = Trigger.Headphones()))
        app.repo.save(automation(Action.CopyToClipboard("Off")).copy(trigger = Trigger.Headphones(connected = false)))
        Robolectric.buildService(AutomationService::class.java).create()
        shadowOf(Looper.getMainLooper()).idle()
        sound.addOutputDevice(device(AudioDeviceInfo.TYPE_BLE_SPEAKER), true)
        shadowOf(Looper.getMainLooper()).idle()
        delay(300)
        assertEquals(emptyList(), app.repo.log.first())
        sound.removeOutputDevice(cable, true)
        eventually("off") { true.takeIf { clipboard() == "Off" } }
        // Bluetooth, and Android doesn't tell what kind it is
        sound.addOutputDevice(device(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP), true)
        eventually("on") { true.takeIf { clipboard() == "On" } }
        sound.addOutputDevice(cable, true)
        delay(300)
        assertEquals(2, app.repo.log.first().size, "a second pair changes nothing")
    }

    /** Whoever finds a phone that rings needs a button for it, also over the lock screen, or gets it to be quiet by unlocking it. */
    @Test fun aPhoneThatRingsIsEasyToStop() = runBlocking {
        val sound = app.getSystemService(AudioManager::class.java)
        val tune = Uri.parse("content://media/alarm")
        Settings.System.putString(app.contentResolver, Settings.System.ALARM_ALERT, "$tune")
        ShadowMediaPlayer.addMediaInfo(DataSource.toDataSource(app, tune), ShadowMediaPlayer.MediaInfo())
        sound.setStreamVolume(AudioManager.STREAM_ALARM, 2, 0)
        suspend fun ring(text: String): Pair<Deferred<String>, Notification> {
            val run = async(Dispatchers.Default) { logOf(Action.Ring(text)) }
            val shown = eventually("notification") { notifications().find { it.extras.getString(Notification.EXTRA_TITLE) == text.ifEmpty { "Your phone is ringing" } } }
            eventually("loud") { true.takeIf { sound.getStreamVolume(AudioManager.STREAM_ALARM) == sound.getStreamMaxVolume(AudioManager.STREAM_ALARM) } }
            return run to shown
        }
        suspend fun over(run: Deferred<String>) {
            assertEquals("Ran 1 action", run.await())
            assertEquals(2, sound.getStreamVolume(AudioManager.STREAM_ALARM))
            assertEquals(emptyList(), notifications().map { it.extras.getString(Notification.EXTRA_TITLE) })
        }

        shadowOf(app.getSystemService(KeyguardManager::class.java)).setIsDeviceSecure(true)
        val (byKey, shown) = ring("Here I am")
        assertEquals(RingActivity::class.java.name, shadowOf(shown.fullScreenIntent).savedIntent.component?.className)
        val page = Robolectric.buildActivity(RingActivity::class.java).setup().get()
        assertFalse(page.isFinishing)
        page.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_VOLUME_DOWN))
        over(byKey)
        eventually("closed") { true.takeIf { page.isFinishing } }

        val (byUnlocking, _) = ring("")
        fun hears(what: String) = app.sendBroadcast(Intent(what)).also { shadowOf(Looper.getMainLooper()).idle() }
        hears(Intent.ACTION_USER_PRESENT)
        over(byUnlocking)

        shadowOf(app.getSystemService(KeyguardManager::class.java)).setIsDeviceSecure(false)
        val (byButton, _) = ring("")
        hears(Intent.ACTION_USER_PRESENT)
        delay(300)
        assertTrue(byButton.isActive, "without a lock screen Android says that whenever the screen turns on")
        Ringing.stop()
        over(byButton)

        // Cuelet ended in the middle of it, with the volume from before still to come back.
        sound.setStreamVolume(AudioManager.STREAM_ALARM, sound.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0)
        app.getSharedPreferences("ringing", Context.MODE_PRIVATE).edit().putInt("volume", 2).commit()
        Ringing.quieter(app)
        assertEquals(2, sound.getStreamVolume(AudioManager.STREAM_ALARM))
        sound.setStreamVolume(AudioManager.STREAM_ALARM, sound.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0)
        Ringing.quieter(app)
        assertEquals(sound.getStreamMaxVolume(AudioManager.STREAM_ALARM), sound.getStreamVolume(AudioManager.STREAM_ALARM), "only once")
    }

    /** An If that asks for dark mode means the phone's. If Android knew of the theme picked in the app, it would hear of that one. */
    @Test fun theThemeIsNotThePhonesDarkMode() {
        val modes = shadowOf(app.getSystemService(UiModeManager::class.java))
        val before = modes.applicationNightMode
        ThemeSettings.set(app, ThemeMode.DARK)
        assertEquals(before, modes.applicationNightMode)
        logOf(Action.If(Condition.DarkMode(true), listOf(Action.CopyToClipboard("Dark")), listOf(Action.CopyToClipboard("Light"))))
        assertEquals("Light", clipboard())
        ThemeSettings.set(app, ThemeMode.SYSTEM)
    }

    /** A web address that never answers. */
    @Test fun aRequestIsCutOff() = ServerSocket(0).use { server ->
        val asked = async(server)
        val began = System.nanoTime()
        val line = logOfARunStoppedIn(Action.Webhook("http://127.0.0.1:${server.localPort}"), { asked.isDone.takeIf { it } })
        assertEquals("Stopped after 1 action", line)
        assertTrue((System.nanoTime() - began) / 1e9 < 10, "waited for the answer")
    }

    /** Done once someone has called [server]; the line stays open. */
    private fun async(server: ServerSocket) = CompletableFuture.supplyAsync { server.accept().also { it.getInputStream().read() } }

    /** A tap on Run lets the app use the camera; without one it needs the accessibility service. */
    @Test fun capturingUnaskedNeedsTheAccessibilityService() {
        val helper = automation(Action.CapturePhoto(), RunMode.AFTER_CONFIRMATION).copy(id = 7)
        fun asksForIt(a: Automation) = Permissions.ACCESSIBILITY in Permissions.missing(app, a, listOf(helper))

        val loop = Action.RunAutomation(8, "Loop") // names itself, which must not keep the check going forever
        listOf(Action.CapturePhoto(), Action.RecordAudio(3), Action.RunAutomation(7, "Photo")).forEach {
            assertTrue(asksForIt(automation(it)), "$it")
            assertTrue(!asksForIt(automation(it, RunMode.AFTER_CONFIRMATION)), "tapped: $it")
            assertTrue(!asksForIt(automation(Action.ChooseFromMenu("?", listOf(MenuOption("Go", listOf(it)))))), "chosen: $it")
        }
        assertTrue(!asksForIt(automation(Action.Vibrate())))
        assertEquals(emptySet(), Permissions.captures(listOf(loop), listOf(automation(loop).copy(id = 8))))
    }

    /** The accessibility service may open apps by itself, whichever automation it was turned on for. */
    @Test fun openingNeedsNoNotificationWithTheAccessibilityService() {
        val opens = automation(Action.OpenApp(AppRef("com.example", "Example"))).copy(id = 7, notifyWhenRun = false)
        assertEquals(listOf(Permissions.POST_NOTIFICATIONS), Permissions.missing(app, opens, emptyList()))
        val service = ComponentName(app, AppWatchService::class.java).flattenToString()
        Settings.Secure.putString(app.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, service)
        assertEquals(emptyList(), Permissions.missing(app, opens, emptyList()))
        assertEquals(mapOf(7L to emptyList()), Permissions.missing(app, listOf(opens)))
    }

    /** Android shows no pop-up at all for background location together with another permission. */
    @Test fun allowAsksForWhatAndroidCanShowTogether() = with(Permissions) {
        assertEquals(listOf(CAMERA), nextPopUps(listOf(CAMERA, ACCESSIBILITY)))
        // All in one go: Android skips the ones refused for good, so they can't keep the others from being asked.
        assertEquals(
            listOf(FINE_LOCATION, CAMERA, Manifest.permission.ACCESS_COARSE_LOCATION),
            nextPopUps(listOf(FINE_LOCATION, BACKGROUND_LOCATION, CAMERA)),
        )
        assertEquals(listOf(CAMERA), nextPopUps(listOf(BACKGROUND_LOCATION, CAMERA)))
        assertEquals(listOf(BACKGROUND_LOCATION), nextPopUps(listOf(BACKGROUND_LOCATION)))
        assertEquals(emptyList(), nextPopUps(listOf(ACCESSIBILITY)))
    }

    /** Allow must always lead somewhere, whatever was refused before. */
    @Test fun allowGoesOnToSettingsWhenThePopUpsBringNothingNew() = with(Permissions) {
        val coarse = Manifest.permission.ACCESS_COARSE_LOCATION
        fun after(vararg answers: Pair<String, Boolean>, before: Set<String> = emptySet(), special: String? = ACCESSIBILITY, stillAsks: Boolean = false) =
            settingsAfter(mapOf(*answers), before, special, stillAsks)

        assertEquals(null, after(CAMERA to true, RECORD_AUDIO to false), "something was allowed")
        assertEquals(null, after(), "tapped twice: the first pop-up is still open")
        assertEquals(ACCESSIBILITY, after(CAMERA to false))
        assertEquals(ACCESSIBILITY, after(FINE_LOCATION to false, coarse to true, before = setOf(coarse)), "kept approximate")
        assertEquals(null, after(CAMERA to false, special = null, stillAsks = true), "said no just now")
        assertEquals(CAMERA, after(CAMERA to false, special = null), "refused for good")
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, settingsIntent(app, CAMERA).action)
    }
}
