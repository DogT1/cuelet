package com.tuvin.pixelautomations.setup

import android.Manifest
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import com.tuvin.pixelautomations.engine.AppWatchService
import com.tuvin.pixelautomations.engine.NotifListener
import com.tuvin.pixelautomations.actions.ShizukuShell
import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.Condition
import com.tuvin.pixelautomations.model.Detail
import com.tuvin.pixelautomations.model.RingerMode
import com.tuvin.pixelautomations.model.RunMode
import com.tuvin.pixelautomations.model.SendMode
import com.tuvin.pixelautomations.model.SendVia
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.model.VolumeStream
import com.tuvin.pixelautomations.model.details
import com.tuvin.pixelautomations.model.calendars
import com.tuvin.pixelautomations.model.everyStep
import com.tuvin.pixelautomations.model.flatten

/** Which permissions each trigger needs. Asked for only when an automation uses that trigger. */
object Permissions {
    const val NEARBY = Manifest.permission.BLUETOOTH_CONNECT
    const val FINE_LOCATION = Manifest.permission.ACCESS_FINE_LOCATION
    const val BACKGROUND_LOCATION = Manifest.permission.ACCESS_BACKGROUND_LOCATION
    const val CAMERA = Manifest.permission.CAMERA
    const val RECORD_AUDIO = Manifest.permission.RECORD_AUDIO
    const val SEND_SMS = Manifest.permission.SEND_SMS
    /** Android has no permission for only one of the calendars, or for less than their events. */
    const val CALENDAR = Manifest.permission.READ_CALENDAR
    const val POST_NOTIFICATIONS = Manifest.permission.POST_NOTIFICATIONS
    /** Not a runtime permission: switched on in Settings › Notification read, reply & control. */
    const val NOTIFICATION_ACCESS = "special:notification_access"
    /** Not a runtime permission: switched on in Settings › Accessibility › Cuelet: App trigger. */
    const val ACCESSIBILITY = "special:accessibility"
    /** Do Not Disturb access: change ringer mode, Do Not Disturb, ring/notification volume. */
    const val DND_ACCESS = "special:dnd_access"
    /** "Modify system settings": screen brightness, rotation and timeout. */
    const val WRITE_SETTINGS = "special:write_settings"
    /** Shizuku running and this app allowed in it: Wi-Fi/Bluetooth/data/airplane switches, force-stop. */
    const val SHIZUKU = "special:shizuku"
    /** Details entered in the app's Connections screen. */
    const val HOME_ASSISTANT = "special:home_assistant"
    /** Battery optimisation exemption, so triggers fire on time in the background. */
    const val BATTERY = "special:battery"
    /** A chosen calendar that isn't on this phone, with its name behind this. There is nothing to allow: another one has to be chosen. */
    private const val LOST_CALENDAR = "lost_calendar:"

    /** Every permission the app can use, for the Settings checklist (ordered most-to-least foundational). */
    fun all(): List<String> = listOf(
        NOTIFICATION_ACCESS, ACCESSIBILITY, POST_NOTIFICATIONS,
        FINE_LOCATION, BACKGROUND_LOCATION, NEARBY,
        CAMERA, RECORD_AUDIO, SEND_SMS, CALENDAR,
        DND_ACCESS, WRITE_SETTINGS,
        SHIZUKU, HOME_ASSISTANT, BATTERY,
    )

    fun needed(a: Action): List<String> = if (Detail.NEXT_EVENT in a.details()) forItself(a) + CALENDAR else forItself(a)

    private fun forItself(a: Action): List<String> = when (a) {
        is Action.SetDnd -> listOf(DND_ACCESS)
        // Silent is a kind of Do Not Disturb to Android. Vibrate isn't, and any app may switch to it.
        is Action.SetRinger -> if (a.mode == RingerMode.VIBRATE) emptyList() else listOf(DND_ACCESS)
        is Action.SetVolume -> if (a.stream == VolumeStream.RING || a.stream == VolumeStream.NOTIFICATION) listOf(DND_ACCESS) else emptyList()
        is Action.Brightness, is Action.RotateScreen, is Action.ScreenTimeout -> listOf(WRITE_SETTINGS)
        // SetRadio / ForceStop work without Shizuku too (they open the switch for a tap), so not listed as needed.
        is Action.HomeAssistant -> listOf(HOME_ASSISTANT)
        is Action.ShowNotification, is Action.ChooseFromMenu, is Action.Ring -> listOf(POST_NOTIFICATIONS)
        is Action.HideNotification -> listOf(NOTIFICATION_ACCESS)
        // Anti-theft actions run from the background/lock screen, so location must be "all the time".
        is Action.SendLocation -> listOf(FINE_LOCATION, BACKGROUND_LOCATION) + when {
            a.via == SendVia.SMS -> listOf(SEND_SMS)
            a.mode == SendMode.AUTO -> listOf(ACCESSIBILITY) // it presses Send in the other app
            else -> emptyList()
        }
        is Action.CapturePhoto -> listOf(CAMERA)
        is Action.RecordAudio -> listOf(RECORD_AUDIO)
        is Action.LockScreen, is Action.TakeScreenshot -> listOf(ACCESSIBILITY)
        is Action.SendSms -> listOf(SEND_SMS) + if (a.includeLocation) listOf(FINE_LOCATION, BACKGROUND_LOCATION) else emptyList()
        is Action.If -> needed(a.condition)
        else -> emptyList()
    }

    fun needed(c: Condition): List<String> = when (c) {
        // The check runs from the background service. Android tells the name of a network only to apps that may know the place.
        is Condition.AtPlace, is Condition.WifiIs -> listOf(FINE_LOCATION, BACKGROUND_LOCATION)
        // Headphones: without it a car or a speaker counts as some, and private messages would be read out there.
        is Condition.BluetoothConnected, is Condition.Headphones -> listOf(NEARBY)
        is Condition.AppInFront -> listOf(ACCESSIBILITY)
        is Condition.InCalendar -> listOf(CALENDAR)
        else -> emptyList()
    }

    /**
     * Everything an automation needs for its trigger and for its steps, those of the automations it runs too. [all]: every
     * saved automation, to find those. [mayOpen]: the accessibility service is on, for whatever automation.
     */
    fun needed(a: Automation, all: List<Automation>, mayOpen: Boolean = false): List<String> {
        val byItself = a.trigger != Trigger.Manual
        val asks = byItself && a.runMode == RunMode.AFTER_CONFIRMATION
        // A tap on Run lets the app use the camera or microphone. Without a tap, only an app whose accessibility
        // service is on may use them in the background.
        val untapped = byItself && !asks && captures(a.actions, all).isNotEmpty()
        val tells = byItself && !asks && a.notifyWhenRun
        val steps = everyStep(a.actions, all)
        return buildList {
            addAll(needed(a.trigger))
            steps.forEach { addAll(needed(it)) }
            if (untapped) add(ACCESSIBILITY)
            // Only an app with the accessibility service may open something by itself. Any other shows a notification to tap.
            val taps = byItself && !mayOpen && ACCESSIBILITY !in this && steps.any(::opens)
            if (asks || tells || taps) add(POST_NOTIFICATIONS)
        }.distinct()
    }

    /** Whether a step puts something on the screen, or may have to: a switch needs a tap while Shizuku isn't running. */
    fun opens(a: Action): Boolean = when (a) {
        is Action.OpenApp, is Action.OpenUrl, is Action.SetAlarm, is Action.StartTimer, is Action.SetRadio, is Action.ForceStop -> true
        is Action.SendLocation -> a.via != SendVia.SMS
        else -> false
    }

    /** What an automation still needs. */
    fun missing(ctx: Context, a: Automation, all: List<Automation>): List<String> =
        needed(a, all, granted(ctx, ACCESSIBILITY)).filterNot { granted(ctx, it) }

    /**
     * The same for all of them at once, by their ids: Android is asked only once for each permission. [calendars]: the names of those on the
     * phone, if somebody knows them.
     */
    fun missing(ctx: Context, all: List<Automation>, calendars: Set<String>? = null): Map<Long, List<String>> {
        val answers = mutableMapOf<String, Boolean>()
        fun has(permission: String) = answers.getOrPut(permission) { granted(ctx, permission) }
        return all.associate { a -> a.id to needed(a, all, has(ACCESSIBILITY)).filterNot(::has) + lost(a, all, calendars).map { LOST_CALENDAR + it } }
    }

    /** Which of the calendars that [a] was made for, with the automations it runs, aren't among those [there]. None, as long as nobody knows them. */
    fun lost(a: Automation, all: List<Automation>, there: Set<String>?): List<String> =
        if (there == null) emptyList() else a.calendars(all).map { it.name }.distinct().filter { it !in there }

    /**
     * Whether [actions], with the automations they run, use the camera and the microphone. Stops at a Choose from Menu:
     * what comes after it follows a new tap.
     */
    fun captures(actions: List<Action>, all: List<Automation>, seen: MutableSet<Long> = mutableSetOf()): Set<String> =
        flatten(actions.takeWhile { it !is Action.ChooseFromMenu }).flatMap { a ->
            when {
                a is Action.CapturePhoto || a is Action.RecordAudio -> needed(a)
                a is Action.RunAutomation && seen.add(a.automationId) ->
                    captures(all.find { it.id == a.automationId }?.actions.orEmpty(), all, seen)
                else -> emptyList()
            }
        }.toSet()

    /**
     * Which of the [missing] permissions to ask for next. Android shows the pop-ups one after another and skips what was
     * refused for good. It shows none at all when background location is asked together with another permission, and
     * wants foreground location first.
     */
    fun nextPopUps(missing: List<String>): List<String> {
        val popUps = missing.filterNot(::isSpecial)
        val now = (popUps - BACKGROUND_LOCATION).ifEmpty { popUps }
        return if (FINE_LOCATION in now) now + Manifest.permission.ACCESS_COARSE_LOCATION else now
    }

    /**
     * The permission whose Settings page Allow opens after Android's pop-ups, or null to stay in the editor. [before]: what
     * was allowed already. [special]: the next one that only has a Settings page. [stillAsks]: Android didn't answer by
     * itself, as it does after a second refusal. (Also false when the very first pop-up was closed without an answer; the
     * page then opens one tap early.)
     */
    fun settingsAfter(answers: Map<String, Boolean>, before: Set<String>, special: String?, stillAsks: Boolean): String? = when {
        answers.isEmpty() -> null // an earlier pop-up is still open
        answers.any { (permission, allowed) -> allowed && permission !in before } -> null // the card shows what is left
        special != null -> special
        stillAsks -> null
        else -> answers.keys.first()
    }

    /** Special items that are set up inside this app rather than in Android's Settings. */
    fun isInApp(permission: String) = permission == HOME_ASSISTANT

    fun needed(t: Trigger): List<String> = when (t) {
        // Headphones: without it a car or a speaker starts it too.
        is Trigger.Bluetooth, is Trigger.Headphones -> listOf(NEARBY)
        // Reading a network's name needs location; "any network" works without it.
        is Trigger.WiFi -> if (t.networks.isEmpty()) emptyList() else listOf(FINE_LOCATION, BACKGROUND_LOCATION)
        // Geofences and the commute check run in the background.
        is Trigger.Arrive, is Trigger.Leave, is Trigger.BeforeCommute -> listOf(FINE_LOCATION, BACKGROUND_LOCATION)
        // Sunrise/sunset store the place when the automation is made; location is only needed then.
        is Trigger.TimeOfDay -> if (t.solar != null && t.lat == null) listOf(FINE_LOCATION) else emptyList()
        // Sleep works from Do Not Disturb/Mode changes, which need no special access.
        is Trigger.Email, is Trigger.Message, is Trigger.Notification, is Trigger.Alarm,
        is Trigger.Transaction, is Trigger.SoundRecognition -> listOf(NOTIFICATION_ACCESS)
        // Anyone may know that there is a call, but only the notification says that one rings, and whose it is.
        is Trigger.Call -> if (t.event.named) listOf(NOTIFICATION_ACCESS) else emptyList()
        is Trigger.App -> listOf(ACCESSIBILITY)
        is Trigger.Calendar -> listOf(CALENDAR)
        else -> emptyList()
    }

    fun granted(ctx: Context, permission: String): Boolean = when (permission) {
        NOTIFICATION_ACCESS -> ctx.getSystemService(NotificationManager::class.java)
            .isNotificationListenerAccessGranted(ComponentName(ctx, NotifListener::class.java))
        ACCESSIBILITY -> {
            val enabled = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
            val me = ComponentName(ctx, AppWatchService::class.java)
            enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
        }
        DND_ACCESS -> ctx.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted
        WRITE_SETTINGS -> Settings.System.canWrite(ctx)
        SHIZUKU -> ShizukuShell.permitted()
        HOME_ASSISTANT -> Connections(ctx).homeAssistantReady
        BATTERY -> ctx.getSystemService(android.os.PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName)
        else -> ctx.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
    }

    fun missing(ctx: Context, t: Trigger): List<String> = needed(t).filterNot { granted(ctx, it) }

    fun isSpecial(permission: String) = permission.startsWith("special:")

    /** The Settings page that turns on [permission]. */
    fun settingsIntent(ctx: Context, permission: String): Intent = when (permission) {
        NOTIFICATION_ACCESS -> Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
            .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, ComponentName(ctx, NotifListener::class.java).flattenToString())
        // The per-service details page needs a system-only permission, so open the Accessibility list.
        ACCESSIBILITY -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        DND_ACCESS -> Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
        WRITE_SETTINGS -> Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, android.net.Uri.parse("package:${ctx.packageName}"))
        // The app's own page, for what Android no longer asks in a pop-up.
        else -> Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:${ctx.packageName}"))
    }

    fun describe(permission: String): String =
        if (permission.startsWith(LOST_CALENDAR)) t("Calendar “%s”", permission.removePrefix(LOST_CALENDAR)) else t(describeEnglish(permission))

    private fun describeEnglish(permission: String): String = when (permission) {
        CAMERA -> "Camera"
        RECORD_AUDIO -> "Microphone"
        SEND_SMS -> "Send SMS"
        CALENDAR -> "Calendar"
        POST_NOTIFICATIONS -> "Show notifications"
        BATTERY -> "Unrestricted battery"
        NEARBY -> "Nearby devices"
        FINE_LOCATION -> "Location"
        BACKGROUND_LOCATION -> "Location: Allow all the time"
        NOTIFICATION_ACCESS -> "Notification access"
        ACCESSIBILITY -> "Accessibility (App trigger)"
        DND_ACCESS -> "Do Not Disturb access"
        WRITE_SETTINGS -> "Modify system settings"
        SHIZUKU -> "Shizuku"
        HOME_ASSISTANT -> "Home Assistant details (Connections)"
        else -> permission.substringAfterLast('.')
    }
}
