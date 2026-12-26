package com.tuvin.pixelautomations.actions

import com.tuvin.pixelautomations.setup.t

import android.app.Notification
import android.app.NotificationManager
import android.bluetooth.BluetoothManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.VibratorManager
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import android.view.KeyEvent
import com.tuvin.pixelautomations.triggers.Locations
import android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN
import android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT
import com.tuvin.pixelautomations.R
import com.tuvin.pixelautomations.app
import com.tuvin.pixelautomations.engine.Notifications
import com.tuvin.pixelautomations.engine.TAG
import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.model.MediaCommand
import com.tuvin.pixelautomations.model.Radio
import com.tuvin.pixelautomations.model.RingerMode
import com.tuvin.pixelautomations.model.SendMode
import com.tuvin.pixelautomations.model.SendVia
import com.tuvin.pixelautomations.model.Toggle
import com.tuvin.pixelautomations.model.VolumeStream
import com.tuvin.pixelautomations.model.label
import com.tuvin.pixelautomations.setup.Connections
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.roundToInt

/** What the actions of one run did, for its line in the run log. */
class RunReport {
    val notes = mutableListOf<String>()
    val failures = mutableListOf<String>()
}

/** Why something failed, for the log. */
val Exception.reason: String get() = message ?: javaClass.simpleName

/** Runs one action. Throws with a readable message when it can't; the engine logs it and stops the automation. */
object ActionRunner {
    /** "Run automation" may nest, but not forever (a loop of automations running each other). */
    const val MAX_DEPTH = 5

    /**
     * [sender] is the phone number that triggered an SMS, for a "Send SMS" action that replies to it. What the action
     * did goes into [report].
     */
    suspend fun run(ctx: Context, action: Action, report: RunReport, depth: Int = 0, sender: String? = null): Unit = when (action) {
        is Action.ShowNotification -> attempt(report) { ShowNotificationAction.run(ctx, action) }
        is Action.OpenApp -> {
            val intent = ctx.packageManager.getLaunchIntentForPackage(action.app.pkg)
                ?: error(t("%s isn't installed", action.app.name))
            startFromBackground(ctx, intent, action.app.name, report)
        }
        is Action.OpenUrl -> startFromBackground(ctx, Intent(Intent.ACTION_VIEW, Uri.parse(action.url)), action.url, report)
        is Action.Webhook -> {
            val r = Http.request(action.url, action.method, Http.parseHeaders(action.headers), action.body.ifBlank { null })
            check(r.ok) { "${action.method} ${action.url} → HTTP ${r.code}" }
        }
        is Action.HomeAssistant -> {
            val c = Connections(ctx)
            check(c.homeAssistantReady) { t("Add the Home Assistant address and token in Connections") }
            val r = Http.request(
                c.homeAssistantUrl + HomeAssistantApi.path(action.service), "POST",
                mapOf("Authorization" to "Bearer ${c.homeAssistantToken}"),
                HomeAssistantApi.body(action.entityId, action.extraJson),
            )
            check(r.ok) { "Home Assistant → HTTP ${r.code}" }
        }
        is Action.SetVolume -> {
            val am = ctx.getSystemService(AudioManager::class.java)
            val stream = when (action.stream) {
                VolumeStream.MEDIA -> AudioManager.STREAM_MUSIC
                VolumeStream.RING -> AudioManager.STREAM_RING
                VolumeStream.NOTIFICATION -> AudioManager.STREAM_NOTIFICATION
                VolumeStream.ALARM -> AudioManager.STREAM_ALARM
            }
            val max = am.getStreamMaxVolume(stream)
            am.setStreamVolume(stream, (action.percent.coerceIn(0, 100) / 100.0 * max).roundToInt(), 0)
        }
        is Action.SetRinger -> {
            ctx.getSystemService(AudioManager::class.java).ringerMode = when (action.mode) {
                RingerMode.NORMAL -> AudioManager.RINGER_MODE_NORMAL
                RingerMode.VIBRATE -> AudioManager.RINGER_MODE_VIBRATE
                RingerMode.SILENT -> AudioManager.RINGER_MODE_SILENT
            }
        }
        is Action.SetDnd -> attempt(report) {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            nm.setInterruptionFilter(
                if (action.on) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL,
            )
            // From Android 15 an app can only end the Do Not Disturb it started itself. A change takes a moment to show.
            withTimeoutOrNull(2_000) {
                while ((nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL) != action.on) delay(50)
            } ?: error(t(if (action.on) "Do Not Disturb is still off" else "Do Not Disturb is still on: you, a schedule or another app turned it on"))
        }
        is Action.Flashlight -> Torch.set(ctx, action.mode)
        is Action.Brightness -> {
            check(Settings.System.canWrite(ctx)) { t("Allow “Modify system settings” for Cuelet") }
            val cr = ctx.contentResolver
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, (action.percent.coerceIn(1, 100) * 255 / 100))
            Unit
        }
        is Action.Speak -> attempt(report) { Speech.say(ctx, action.text) }
        is Action.CopyToClipboard -> ctx.getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText("Cuelet", action.text))
        is Action.Wait -> delay(action.seconds.coerceIn(0, 3600) * 1000L)
        is Action.Media -> {
            val am = ctx.getSystemService(AudioManager::class.java)
            val key = when (action.command) {
                MediaCommand.PLAY_PAUSE -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                MediaCommand.PLAY -> KeyEvent.KEYCODE_MEDIA_PLAY
                MediaCommand.PAUSE -> KeyEvent.KEYCODE_MEDIA_PAUSE
                MediaCommand.NEXT -> KeyEvent.KEYCODE_MEDIA_NEXT
                MediaCommand.PREVIOUS -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            }
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key))
        }
        is Action.Vibrate -> ctx.getSystemService(VibratorManager::class.java).defaultVibrator
            .vibrate(VibrationEffect.createOneShot(action.millis.coerceIn(10, 5_000).toLong(), VibrationEffect.DEFAULT_AMPLITUDE))
        is Action.RunAutomation -> {
            check(depth < MAX_DEPTH) { t("Stopped: automations run each other more than %d deep", MAX_DEPTH) }
            val other = ctx.app.repo.get(action.automationId) ?: error(t("“%s” no longer exists", action.name))
            other.actions.forEach { run(ctx, it, report, depth + 1, sender) }
        }
        is Action.SetRadio -> {
            val on = when (action.mode) {
                Toggle.ON -> true
                Toggle.OFF -> false
                Toggle.TOGGLE -> !radioIsOn(ctx, action.radio)
            }
            if (ShizukuShell.permitted()) {
                ShizukuShell.run(ShizukuShell.radioCommand(action.radio, on))
            } else {
                // Without Shizuku, Android only lets apps open the switch for the user (one tap). No tap is needed if it is
                // right already, but the mobile data setting isn't sure to be right: phones with two SIMs keep one per SIM.
                val right = action.radio != Radio.MOBILE_DATA && radioIsOn(ctx, action.radio) == on
                startFromBackground(ctx, Intent(radioPanel(action.radio)), action.radio.label, report, lastTapIsYours = !right)
            }
            Unit
        }
        is Action.SendLocation -> attempt(report) {
            val loc = Locations.current(ctx) ?: error(t("Couldn't get a location. Check that Location is on and allowed."))
            val maps = "https://maps.google.com/?q=${loc.latitude},${loc.longitude}"
            val text = if (action.note.isBlank()) maps else "${action.note}\n$maps"
            val number = action.to.ifBlank { sender }
            val byHand = action.mode != SendMode.AUTO
            when (action.via) {
                SendVia.SMS -> {
                    Sms.send(ctx, number ?: error(t("No one to send to; pick a contact")), text)
                    report.notes += t("Text sent")
                }
                SendVia.WHATSAPP -> {
                    val n = number ?: error(t("No one to send to; pick a contact"))
                    if (action.mode == SendMode.AUTO) AutoSend.arm(Messaging.WHATSAPP)
                    startFromBackground(ctx, Messaging.whatsappIntent(n, text), "WhatsApp", report, lastTapIsYours = byHand)
                }
                SendVia.TELEGRAM -> {
                    if (action.mode == SendMode.AUTO) AutoSend.arm(Messaging.TELEGRAM)
                    startFromBackground(ctx, Messaging.telegramShareIntent(text), "Telegram", report, lastTapIsYours = byHand)
                }
            }
        }
        is Action.CapturePhoto -> {
            check(action.front || action.back) { "pick at least one camera" }
            attempt(report) { Capture.photos(ctx, action.front, action.back, report) }
        }
        is Action.RecordAudio -> attempt(report) { Capture.audio(ctx, action.seconds, report) }
        is Action.LockScreen -> check(com.tuvin.pixelautomations.engine.AppWatchService.globalAction(GLOBAL_ACTION_LOCK_SCREEN)) {
            t("Turn on the App-trigger accessibility service first")
        }
        is Action.TakeScreenshot -> check(com.tuvin.pixelautomations.engine.AppWatchService.globalAction(GLOBAL_ACTION_TAKE_SCREENSHOT)) {
            t("Turn on the App-trigger accessibility service first")
        }
        is Action.SetAlarm -> {
            val intent = Intent(android.provider.AlarmClock.ACTION_SET_ALARM)
                .putExtra(android.provider.AlarmClock.EXTRA_HOUR, action.hour)
                .putExtra(android.provider.AlarmClock.EXTRA_MINUTES, action.minute)
                .putExtra(android.provider.AlarmClock.EXTRA_SKIP_UI, true)
            if (action.label.isNotBlank()) intent.putExtra(android.provider.AlarmClock.EXTRA_MESSAGE, action.label)
            startFromBackground(ctx, intent, "Clock", report)
        }
        is Action.StartTimer -> {
            val intent = Intent(android.provider.AlarmClock.ACTION_SET_TIMER)
                .putExtra(android.provider.AlarmClock.EXTRA_LENGTH, action.seconds)
                .putExtra(android.provider.AlarmClock.EXTRA_SKIP_UI, true)
            if (action.label.isNotBlank()) intent.putExtra(android.provider.AlarmClock.EXTRA_MESSAGE, action.label)
            startFromBackground(ctx, intent, "Clock", report)
        }
        is Action.SendSms -> attempt(report) {
            val to = action.to.ifBlank { sender } ?: error(t("No one to text; set a number"))
            val loc = if (action.includeLocation) Locations.current(ctx) else null
            val body = buildString {
                append(action.body)
                if (loc != null) {
                    if (isNotEmpty()) append("\n")
                    append("https://maps.google.com/?q=${loc.latitude},${loc.longitude}")
                }
            }
            if (body.isEmpty()) {
                error(t(if (action.includeLocation) "Couldn't get a location. Check that Location is on and allowed." else "The message is empty"))
            }
            Sms.send(ctx, to, body)
            report.notes += t(if (action.includeLocation && loc == null) "Text sent without your location" else "Text sent")
        }
        is Action.If -> {
            val branch = if (Conditions.holds(action.condition, Conditions.read(ctx, action.condition))) action.then else action.otherwise
            branch.forEach { run(ctx, it, report, depth, sender) }
        }
        // The engine handles menus at the top level; nested ones can't wait for a tap.
        is Action.ChooseFromMenu -> error(t("Choose from Menu only works as a top-level action"))
        is Action.ForceStop -> {
            if (ShizukuShell.permitted()) {
                ShizukuShell.run(ShizukuShell.forceStopCommand(action.app.pkg))
            } else {
                startFromBackground(
                    ctx, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${action.app.pkg}")),
                    t("%s info", action.app.name), report, lastTapIsYours = true,
                )
            }
            Unit
        }
    }

    /**
     * For photos, recordings, texts, the location, notifications, speech and Do Not Disturb: a failure goes into the log
     * but doesn't cancel the steps after it, so a text that can't be sent doesn't cost you the photo that follows.
     */
    private inline fun attempt(report: RunReport, step: () -> Unit) {
        try {
            step()
        } catch (e: Exception) {
            Log.w(TAG, "step failed, going on", e)
            report.failures += e.reason
        }
    }

    /**
     * Android blocks background apps from opening screens unless they hold an exemption: an enabled Accessibility
     * service (the App trigger) or "Display over other apps". Without one, the user gets a tap-to-open notification.
     * [lastTapIsYours]: the screen only holds the switch, Send or stop button, and pressing it is up to the user.
     */
    private fun startFromBackground(ctx: Context, intent: Intent, what: String, report: RunReport, lastTapIsYours: Boolean = false) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Settings.canDrawOverlays(ctx) || com.tuvin.pixelautomations.setup.Permissions.granted(
                ctx, com.tuvin.pixelautomations.setup.Permissions.ACCESSIBILITY,
            )
        ) {
            ctx.startActivity(intent)
            if (lastTapIsYours) report.notes += t("Opened %s: the last tap is yours", what)
        } else attempt(report) {
            ShowNotificationAction.tapToOpen(ctx, t("Tap to open %s", what), intent)
            report.notes += t("Waiting for your tap to open %s", what)
        }
    }

    /** The settings panel or page with the switch, for when Shizuku isn't available. */
    private fun radioPanel(radio: Radio): String = when (radio) {
        Radio.WIFI -> Settings.Panel.ACTION_WIFI
        Radio.MOBILE_DATA -> Settings.Panel.ACTION_INTERNET_CONNECTIVITY
        Radio.BLUETOOTH -> Settings.ACTION_BLUETOOTH_SETTINGS
        Radio.AIRPLANE -> Settings.ACTION_AIRPLANE_MODE_SETTINGS
    }

    private fun radioIsOn(ctx: Context, radio: Radio): Boolean = when (radio) {
        Radio.WIFI -> ctx.getSystemService(WifiManager::class.java).isWifiEnabled
        Radio.BLUETOOTH -> ctx.getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled == true
        Radio.MOBILE_DATA -> Settings.Global.getInt(ctx.contentResolver, "mobile_data", 1) == 1
        Radio.AIRPLANE -> Settings.Global.getInt(ctx.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1
    }
}

/** iOS "Show Notification". */
object ShowNotificationAction {
    private val nextId = AtomicInteger(300_000)

    fun run(ctx: Context, a: Action.ShowNotification) {
        val n = Notification.Builder(ctx, Notifications.FROM_ACTIONS)
            .setSmallIcon(R.drawable.ic_automation)
            .setContentTitle(a.title)
            .setContentText(a.body)
            .setStyle(Notification.BigTextStyle().bigText(a.body))
            .setAutoCancel(true)
            .build()
        Notifications.show(ctx, nextId.incrementAndGet(), n)
    }

    fun tapToOpen(ctx: Context, title: String, intent: Intent) {
        val pi = android.app.PendingIntent.getActivity(ctx, nextId.get(), intent, android.app.PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(ctx, Notifications.FROM_ACTIONS)
            .setSmallIcon(R.drawable.ic_automation)
            .setContentTitle(title)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        Notifications.show(ctx, nextId.incrementAndGet(), n)
    }
}

/** Flashlight on/off/toggle; tracks the torch state so Toggle works. */
object Torch {
    @Volatile private var on = false
    @Volatile private var watching = false

    fun set(ctx: Context, mode: Toggle) {
        val cm = ctx.getSystemService(CameraManager::class.java)
        val id = cm.cameraIdList.firstOrNull {
            cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        } ?: error(t("No flashlight on this phone"))
        if (!watching) {
            cm.registerTorchCallback(object : CameraManager.TorchCallback() {
                override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                    if (cameraId == id) on = enabled
                }
            }, android.os.Handler(android.os.Looper.getMainLooper())) // runner threads have no Looper
            watching = true
            SystemClock.sleep(150) // let the callback report the current state before toggling
        }
        val target = when (mode) {
            Toggle.ON -> true
            Toggle.OFF -> false
            Toggle.TOGGLE -> !on
        }
        cm.setTorchMode(id, target)
        on = target
    }
}

/** iOS "Speak Text" with the phone's text-to-speech; waits until speaking ends (max 60 s). Throws if it didn't get that far. */
object Speech {
    suspend fun say(ctx: Context, text: String) {
        val ready = CompletableDeferred<Int>()
        val spoken = CompletableDeferred<Unit>()
        fun fail(reason: String) { spoken.completeExceptionally(IllegalStateException(reason)) }
        val tts = TextToSpeech(ctx.applicationContext) { ready.complete(it) }
        try {
            withTimeoutOrNull(60_000) {
                check(ready.await() == TextToSpeech.SUCCESS) { t("Text-to-speech isn't available") }
                tts.language = Locale.getDefault()
                tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) {}
                    override fun onDone(id: String?) { spoken.complete(Unit) }
                    /** Another app, such as a screen reader, stopped all speech. */
                    override fun onStop(id: String?, interrupted: Boolean) = fail(t("Speech was interrupted"))
                    override fun onError(id: String?, errorCode: Int) = fail(t("Text not spoken (error %d)", errorCode))
                    @Deprecated("Deprecated in Java")
                    override fun onError(id: String?) = onError(id, TextToSpeech.ERROR)
                })
                val asked = tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "automation")
                if (asked != TextToSpeech.SUCCESS) fail(t("Text not spoken (error %d)", asked))
                spoken.await()
            } ?: error(t(if (ready.isCompleted) "Stopped speaking after one minute" else "Text-to-speech isn't available"))
        } finally {
            tts.shutdown()
        }
    }
}
