package com.tuvin.pixelautomations.actions

import android.app.KeyguardManager
import android.app.PendingIntent
import com.tuvin.pixelautomations.setup.Permissions
import com.tuvin.pixelautomations.setup.t
import android.app.Notification
import android.app.NotificationManager
import android.app.UiModeManager
import android.bluetooth.BluetoothManager
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.display.DisplayManager
import android.graphics.Point
import android.media.AudioManager
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.VibratorManager
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import android.view.Display
import android.view.KeyEvent
import android.view.Surface
import com.tuvin.pixelautomations.triggers.Locations
import android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN
import android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT
import com.tuvin.pixelautomations.app
import com.tuvin.pixelautomations.engine.NotifListener
import com.tuvin.pixelautomations.engine.Notifications
import com.tuvin.pixelautomations.engine.TAG
import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.model.Detail
import com.tuvin.pixelautomations.model.MediaCommand
import com.tuvin.pixelautomations.model.Radio
import com.tuvin.pixelautomations.model.RingerMode
import com.tuvin.pixelautomations.model.SendMode
import com.tuvin.pixelautomations.model.SendVia
import com.tuvin.pixelautomations.model.Toggle
import com.tuvin.pixelautomations.model.Turn
import com.tuvin.pixelautomations.model.VolumeStream
import com.tuvin.pixelautomations.model.label
import com.tuvin.pixelautomations.model.shown
import com.tuvin.pixelautomations.model.texts
import com.tuvin.pixelautomations.setup.Connections
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.net.MalformedURLException
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.roundToInt

/** What the actions of one run did, for its line in the run log. */
class RunReport {
    val notes = mutableListOf<String>()
    val failures = mutableListOf<String>()

    /** The texts of the step that runs hold details of what started it. */
    var inserted = false

    /** A reply was left out on purpose. Whoever tapped Run for it would believe that it is on its way. */
    var leftOut = false
        private set

    fun leaveOut(why: String) {
        notes += why
        leftOut = true
    }
}

/** Why something failed, for the log. */
val Exception.reason: String get() = message ?: javaClass.simpleName

/** Runs one action. Throws with a readable message when it can't; the engine logs it and stops the automation. */
object ActionRunner {
    /** "Run Shortcut" may nest, but not forever (a loop of shortcuts running each other). */
    const val MAX_DEPTH = 5

    /**
     * [details]: what started the run, for the step's texts. What the action did goes into [report].
     */
    suspend fun run(ctx: Context, action: Action, report: RunReport, depth: Int = 0, details: Details = Details()) {
        currentCoroutineContext().ensureActive() // a run that was stopped starts no other step
        val filled = try {
            action.texts { text, into -> details.fill(ctx, text, into) }
        } catch (e: Exception) { // the next event can't be read: that costs this step, and not the ones after it
            currentCoroutineContext().ensureActive()
            report.failures += e.reason
            return
        }
        report.inserted = filled != action
        try {
            Afterwards.around(ctx, details.holder, filled) { step(ctx, filled, action, report, depth, details) }
        } catch (e: Exception) {
            throw report.safe(e)
        }
    }

    /** Android quotes what it couldn't open or read. What someone wrote may not get into the run log that way. */
    internal fun RunReport.safe(e: Exception): Exception =
        if (!inserted || e is IllegalStateException || e is IOException && e !is MalformedURLException && "://" !in e.message.orEmpty()) e
        else IllegalStateException(t("This step didn't work with the inserted details"))

    /** [written]: the [action] as it stands in the editor, for what is said about it. */
    private suspend fun step(ctx: Context, action: Action, written: Action, report: RunReport, depth: Int, details: Details): Unit = when (action) {
        is Action.ShowNotification -> attempt(report) { ShowNotificationAction.run(ctx, action) }
        is Action.OpenApp -> {
            val intent = ctx.packageManager.getLaunchIntentForPackage(action.app.pkg)
                ?: error(if (action.app.pkg.isBlank()) t("Choose an app") else t("%s isn't installed", action.app.name))
            startFromBackground(ctx, intent, action.app.name, report)
        }
        is Action.OpenUrl -> {
            // Browsers only know “https”, but a QR code may say “HTTPS”. How other apps want theirs is up to them.
            val address = Uri.parse(action.url).let { if (it.scheme?.lowercase() in setOf("http", "https")) it.normalizeScheme() else it }
            startFromBackground(ctx, Intent(Intent.ACTION_VIEW, address), (written as Action.OpenUrl).url.shown(), report)
        }
        is Action.Webhook -> {
            check(action.url.startsWith("http", ignoreCase = true)) { t("Type a web address") }
            val r = Http.request(action.url, action.method, Http.parseHeaders(action.headers), action.body.ifBlank { null })
            check(r.ok) { "${action.method} ${(written as Action.Webhook).url.shown()} → HTTP ${r.code}" }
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
        is Action.SetVolume -> ctx.getSystemService(AudioManager::class.java).run { setStreamVolume(action.stream.type, level(action), 0) }
        is Action.SetRinger -> {
            ctx.getSystemService(AudioManager::class.java).ringerMode = action.mode.type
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
        is Action.Brightness -> set(
            ctx, Settings.System.SCREEN_BRIGHTNESS_MODE to Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
            Settings.System.SCREEN_BRIGHTNESS to action.percent.coerceIn(1, 100) * 255 / 100,
        )
        is Action.RotateScreen ->
            if (action.way == Turn.WITH_PHONE) set(ctx, Settings.System.ACCELEROMETER_ROTATION to 1)
            else set(ctx, Settings.System.USER_ROTATION to rotation(ctx, upright = action.way == Turn.UPRIGHT), Settings.System.ACCELEROMETER_ROTATION to 0)
        is Action.ScreenTimeout -> set(ctx, Settings.System.SCREEN_OFF_TIMEOUT to if (action.seconds == 0) Int.MAX_VALUE else action.seconds * 1000)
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
            check(depth < MAX_DEPTH) { t("Stopped: shortcuts run each other more than %d deep", MAX_DEPTH) }
            val other = ctx.app.repo.get(action.automationId)
                ?: error(if (action.name.isBlank()) t("Choose a shortcut") else t("“%s” no longer exists", action.name))
            other.actions.forEach { run(ctx, it, report, depth + 1, details) }
        }
        is Action.SetRadio -> {
            val on = when (action.mode) {
                Toggle.ON -> true
                Toggle.OFF -> false
                Toggle.TOGGLE -> !radioIsOn(ctx, action.radio)
            }
            if (action.radio == Radio.DARK_MODE && darkMode(ctx, on)) {
                // done, without any help
            } else if (ShizukuShell.permitted()) {
                ShizukuShell.run(ShizukuShell.radioCommand(action.radio, on))
                // Android leaves it off while the phone charges, without a word.
                if (action.radio == Radio.BATTERY_SAVER && on) attempt(report) {
                    withTimeoutOrNull(1_000) { while (!radioIsOn(ctx, action.radio)) delay(50) } ?: error(t("Battery Saver stays off while the phone is charging"))
                }
            } else {
                // Without Shizuku, Android only lets apps open the switch for the user (one tap). No tap is needed if it is
                // right already, but the mobile data setting isn't sure to be right: phones with two SIMs keep one per SIM.
                val right = action.radio != Radio.MOBILE_DATA && radioIsOn(ctx, action.radio) == on
                // Not every maker has a page for it, and a notification that leads nowhere says nothing.
                val page = Intent(radioPanel(action.radio)).takeIf { it.resolveActivity(ctx.packageManager) != null } ?: Intent(Settings.ACTION_SETTINGS)
                startFromBackground(ctx, page, action.radio.label, report, lastTapIsYours = !right)
            }
            Unit
        }
        is Action.SendLocation -> attempt(report) {
            val loc = Locations.current(ctx) ?: error(t("Couldn't get a location. Check that Location is on and allowed."))
            val maps = "https://maps.google.com/?q=${loc.latitude},${loc.longitude}"
            val text = if (action.note.isBlank()) maps else "${action.note}\n$maps"
            val number = action.to.ifBlank { null }
            // The service in Accessibility presses Send, but only if it is on.
            val byHand = action.mode != SendMode.AUTO || !Permissions.granted(ctx, Permissions.ACCESSIBILITY)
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
            check(action.front || action.back) { t("Choose a camera") }
            attempt(report) { Capture.photos(ctx, action.front, action.back, report) }
        }
        is Action.RecordAudio -> attempt(report) { Capture.audio(ctx, action.seconds, report) }
        is Action.LockScreen -> check(com.tuvin.pixelautomations.engine.AppWatchService.globalAction(GLOBAL_ACTION_LOCK_SCREEN)) {
            t("Turn on the App-trigger accessibility service first")
        }
        is Action.TakeScreenshot -> check(com.tuvin.pixelautomations.engine.AppWatchService.globalAction(GLOBAL_ACTION_TAKE_SCREENSHOT)) {
            t("Turn on the App-trigger accessibility service first")
        }
        is Action.SetAlarm -> attempt(report) {
            val intent = Intent(android.provider.AlarmClock.ACTION_SET_ALARM)
                .putExtra(android.provider.AlarmClock.EXTRA_HOUR, action.hour)
                .putExtra(android.provider.AlarmClock.EXTRA_MINUTES, action.minute)
                .putExtra(android.provider.AlarmClock.EXTRA_SKIP_UI, true)
            if (action.label.isNotBlank()) intent.putExtra(android.provider.AlarmClock.EXTRA_MESSAGE, action.label)
            startFromBackground(ctx, intent, t("the Clock app"), report)
        }
        is Action.StartTimer -> attempt(report) {
            val intent = Intent(android.provider.AlarmClock.ACTION_SET_TIMER)
                .putExtra(android.provider.AlarmClock.EXTRA_LENGTH, action.seconds)
                .putExtra(android.provider.AlarmClock.EXTRA_SKIP_UI, true)
            if (action.label.isNotBlank()) intent.putExtra(android.provider.AlarmClock.EXTRA_MESSAGE, action.label)
            startFromBackground(ctx, intent, t("the Clock app"), report)
        }
        is Action.SendSms -> attempt(report) {
            val to = action.to.ifBlank { error(t("No one to text; set a number")) }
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
        is Action.Reply -> attempt(report) {
            check(action.text.isNotBlank()) { t("The message is empty") }
            when {
                details.reply != null -> Replies.send(ctx, details.reply, action.text, action.groups, report)
                Detail.MESSAGE in details || Detail.TEXT in details -> error(t("Not replied: this message's notification has no reply button"))
                else -> report.notes += t("Nothing to reply to: no message started this")
            }
        }
        is Action.Ring -> attempt(report) {
            // The page with its text comes up over the lock screen. Whose notifications hide what they say there doesn't want to read it there either.
            val secret = report.inserted && ctx.getSystemService(KeyguardManager::class.java).isDeviceLocked &&
                Settings.Secure.getInt(ctx.contentResolver, "lock_screen_allow_private_notifications", 0) == 0
            val mute = ctx.getSystemService(AudioManager::class.java).isStreamMute(AudioManager.STREAM_ALARM)
            Ringing.ring(ctx, if (secret) "" else action.text)
            if (mute) report.notes += t("Nobody heard it: Do Not Disturb lets no alarms through")
        }
        is Action.HideNotification -> attempt(report) {
            if (details.notice == null) report.notes += t("Nothing to hide: no notification started this")
            else NotifListener.hide(details.notice, action.minutes, details.sentAt)?.let { report.notes += it }
        }
        is Action.If -> {
            val now = Conditions.read(ctx, action.condition)
            if (now.planned == null) report.notes += t("Couldn't read the calendar")
            val branch = if (Conditions.holds(action.condition, now)) action.then else action.otherwise
            branch.forEach { run(ctx, it, report, depth, details) }
        }
        // The engine handles menus at the top level; nested ones can't wait for a tap.
        is Action.ChooseFromMenu -> error(t("Choose from Menu only works directly in the shortcut you start, not inside If or another shortcut"))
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
     * For photos, recordings, texts, the location, notifications, speech, ringing, Do Not Disturb, alarms and timers: a failure goes
     * into the log but doesn't cancel the steps after it, so a text that can't be sent doesn't cost you the photo that follows.
     */
    private suspend inline fun attempt(report: RunReport, step: () -> Unit) {
        try {
            step()
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive() // being stopped is no failure
            val said = report.safe(e)
            Log.w(TAG, "step failed, going on", said)
            report.failures += said.reason
        }
    }

    /**
     * Android blocks apps that aren't on the screen from opening something there unless they hold an exemption: an enabled
     * Accessibility service (the App trigger) or "Display over other apps". Without one, the user gets a tap-to-open notification.
     * [lastTapIsYours]: the screen only holds the switch, Send or stop button, and pressing it is up to the user.
     */
    private suspend fun startFromBackground(ctx: Context, intent: Intent, what: String, report: RunReport, lastTapIsYours: Boolean = false) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (ctx.app.mayOpen || Settings.canDrawOverlays(ctx) || Permissions.granted(ctx, Permissions.ACCESSIBILITY)) {
            ctx.startActivity(intent)
            if (lastTapIsYours) report.notes += t("Opened %s: the last tap is yours", what)
        } else attempt(report) {
            ShowNotificationAction.tapToOpen(ctx, t("Tap to open %s", what), intent)
            report.notes += t("Waiting for your tap to open %s", what)
        }
    }

    /** Changes Android's own settings, one after the other. The user has to allow it once. */
    private fun set(ctx: Context, vararg values: Pair<String, Int>) {
        check(Settings.System.canWrite(ctx)) { t("Allow “Modify system settings” for Cuelet") }
        values.forEach { (key, value) -> Settings.System.putInt(ctx.contentResolver, key, value) }
    }

    /** Android counts the turns from how the screen was built in. That is upright in a phone and sideways in most tablets. */
    @Suppress("DEPRECATION")
    internal fun rotation(ctx: Context, upright: Boolean): Int {
        val display = ctx.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
        val size = Point().also(display::getRealSize)
        val turned = display.rotation == Surface.ROTATION_90 || display.rotation == Surface.ROTATION_270
        val builtUpright = (size.x < size.y) != turned
        return if (upright == builtUpright) Surface.ROTATION_0 else Surface.ROTATION_90
    }

    /** Whether an app may switch it is up to the phone's maker. Google's phones leave it as it is, and only say so in the system log. */
    private suspend fun darkMode(ctx: Context, on: Boolean): Boolean {
        ctx.getSystemService(UiModeManager::class.java).nightMode = if (on) UiModeManager.MODE_NIGHT_YES else UiModeManager.MODE_NIGHT_NO
        return withTimeoutOrNull(1_500) {
            while (Conditions.isDark(ctx) != on) delay(50)
            true
        } ?: false
    }

    /** The settings panel or page with the switch, for when Shizuku isn't available. */
    private fun radioPanel(radio: Radio): String = when (radio) {
        Radio.WIFI -> Settings.Panel.ACTION_WIFI
        Radio.MOBILE_DATA -> Settings.Panel.ACTION_INTERNET_CONNECTIVITY
        Radio.BLUETOOTH -> Settings.ACTION_BLUETOOTH_SETTINGS
        Radio.AIRPLANE -> Settings.ACTION_AIRPLANE_MODE_SETTINGS
        Radio.DARK_MODE -> "android.settings.DARK_THEME_SETTINGS"
        Radio.BATTERY_SAVER -> Settings.ACTION_BATTERY_SAVER_SETTINGS
    }

    internal fun radioIsOn(ctx: Context, radio: Radio): Boolean = when (radio) {
        Radio.WIFI -> ctx.getSystemService(WifiManager::class.java).isWifiEnabled
        Radio.BLUETOOTH -> ctx.getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled == true
        Radio.MOBILE_DATA -> Settings.Global.getInt(ctx.contentResolver, "mobile_data", 1) == 1
        Radio.AIRPLANE -> Settings.Global.getInt(ctx.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1
        Radio.DARK_MODE -> Conditions.isDark(ctx)
        Radio.BATTERY_SAVER -> ctx.getSystemService(PowerManager::class.java).isPowerSaveMode
    }
}

/** What Android calls it. */
internal val RingerMode.type: Int
    get() = when (this) {
        RingerMode.NORMAL -> AudioManager.RINGER_MODE_NORMAL
        RingerMode.VIBRATE -> AudioManager.RINGER_MODE_VIBRATE
        RingerMode.SILENT -> AudioManager.RINGER_MODE_SILENT
    }

/** What Android calls it. */
internal val VolumeStream.type: Int
    get() = when (this) {
        VolumeStream.MEDIA -> AudioManager.STREAM_MUSIC
        VolumeStream.RING -> AudioManager.STREAM_RING
        VolumeStream.NOTIFICATION -> AudioManager.STREAM_NOTIFICATION
        VolumeStream.ALARM -> AudioManager.STREAM_ALARM
    }

/** What Android calls the percent of this [step]: it only knows a few volumes. */
internal fun AudioManager.level(step: Action.SetVolume): Int = (step.percent.coerceIn(0, 100) / 100.0 * getStreamMaxVolume(step.stream.type)).roundToInt()

/** iOS "Show Notification". */
object ShowNotificationAction {
    /** Goes on from the clock: with a fixed start, those after a restart would take the place of older ones that are still there. */
    private val nextId = AtomicInteger((System.currentTimeMillis() / 1000).toInt())

    fun run(ctx: Context, a: Action.ShowNotification) {
        val n = Notifications.builder(ctx, Notifications.FROM_ACTIONS)
            .setContentTitle(a.title)
            .setContentText(a.body)
            .setStyle(Notification.BigTextStyle().bigText(a.body))
            .setAutoCancel(true)
            .build()
        Notifications.show(ctx, nextId.incrementAndGet(), n)
    }

    fun tapToOpen(ctx: Context, title: String, intent: Intent) {
        val id = nextId.incrementAndGet()
        val pi = PendingIntent.getActivity(ctx, id, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = Notifications.builder(ctx, Notifications.FROM_ACTIONS)
            .setContentTitle(title)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        Notifications.show(ctx, id, n)
    }
}

/** Flashlight on/off/toggle; tracks the torch state so Toggle works. */
object Torch {
    @Volatile private var on = false
    @Volatile private var watching = false

    fun set(ctx: Context, mode: Toggle) {
        val id = watch(ctx)
        val target = when (mode) {
            Toggle.ON -> true
            Toggle.OFF -> false
            Toggle.TOGGLE -> !on
        }
        ctx.getSystemService(CameraManager::class.java).setTorchMode(id, target)
        on = target
    }

    fun isOn(ctx: Context): Boolean {
        watch(ctx)
        return on
    }

    /** Looks out for changes by others from the first time on. Gives the camera that has the light. */
    private fun watch(ctx: Context): String {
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
        return id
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
            tts.stop() // or it would go on talking after the run was stopped
            tts.shutdown()
        }
    }
}
