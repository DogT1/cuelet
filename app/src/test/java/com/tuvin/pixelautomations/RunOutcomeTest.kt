package com.tuvin.pixelautomations

import android.Manifest
import android.app.Activity
import android.app.AppOpsManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ClipboardManager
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
import android.net.wifi.WifiManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.telephony.SmsManager
import android.view.Surface
import androidx.test.core.app.ApplicationProvider
import com.tuvin.pixelautomations.actions.CameraCapture
import com.tuvin.pixelautomations.actions.CaptureService
import com.tuvin.pixelautomations.editor.AppViewModel
import com.tuvin.pixelautomations.engine.AlarmReceiver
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
import com.tuvin.pixelautomations.model.MenuOption
import com.tuvin.pixelautomations.model.Radio
import com.tuvin.pixelautomations.model.RunMode
import com.tuvin.pixelautomations.model.SendMode
import com.tuvin.pixelautomations.model.SendVia
import com.tuvin.pixelautomations.model.Toggle
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.setup.Permissions
import com.tuvin.pixelautomations.triggers.Locations
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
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
import java.time.Duration
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** The run log says what an action really did, and an action Android refuses fails instead of taking the app down. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = App::class)
class RunOutcomeTest {
    private val app: App = ApplicationProvider.getApplicationContext()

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
        assertEquals("Ran 1 action(s)", logOf(Action.SetDnd(false)))
        assertEquals(NotificationManager.INTERRUPTION_FILTER_ALL, dnd.currentInterruptionFilter)
    }

    @Test fun anActionThatOnlyPostedATapToOpenSaysSo() {
        assertContains(logOf(Action.OpenUrl("https://example.com")), "Waiting for your tap")
    }

    /** Without Shizuku Android only lets the app open the page with the switch, so the log can't call that done. */
    @Test fun aSwitchThatWasOnlyOpenedSaysSo() {
        ShadowSettings.setCanDrawOverlays(true)
        app.getSystemService(WifiManager::class.java).isWifiEnabled = true
        assertEquals("Ran 1 action(s) · Opened Wi-Fi: the last tap is yours", logOf(Action.SetRadio(Radio.WIFI, Toggle.OFF)))
        assertEquals("Ran 1 action(s)", logOf(Action.SetRadio(Radio.WIFI, Toggle.ON)), "it was on already, a tap would turn it off")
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
        assertEquals("Ran 1 action(s) · Opened WhatsApp: the last tap is yours", logOf(byHand))
        assertEquals("Ran 1 action(s) · Opened Telegram: the last tap is yours", logOf(byHand.copy(via = SendVia.TELEGRAM)))
        assertEquals("Ran 1 action(s)", logOf(byHand.copy(mode = SendMode.AUTO)))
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
        assertEquals("Ran 1 action(s) · Text sent", logOfTextAnsweredWith(Activity.RESULT_OK))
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
        assertEquals("Still here", notifications().single().extras.getString(Notification.EXTRA_TITLE))
    }

    @Test fun aFailedTextDoesNotCancelTheStepsAfterIt() =
        assertTheNextStepRunsAfter(text, "Failed: Send SMS permission is off")

    @Test fun aMissingLocationDoesNotCancelTheStepsAfterIt() =
        assertTheNextStepRunsAfter(Action.SendLocation(to = "5551234"), "Failed: Couldn't get a location. Check that Location is on and allowed.")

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
        app.sendBroadcast(
            Intent(app, MenuReceiver::class.java).putExtra(MenuReceiver.EXTRA_TOKEN, PendingMenus.put(menu, 0)).putExtra(MenuReceiver.EXTRA_OPTION, 0),
        )
    }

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
