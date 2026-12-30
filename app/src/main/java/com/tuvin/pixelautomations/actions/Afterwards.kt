package com.tuvin.pixelautomations.actions

import android.app.NotificationManager
import android.app.UiModeManager
import android.app.NotificationManager.INTERRUPTION_FILTER_ALL
import android.app.NotificationManager.INTERRUPTION_FILTER_PRIORITY
import android.app.NotificationManager.INTERRUPTION_FILTER_UNKNOWN
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.AudioManager.RINGER_MODE_NORMAL
import android.media.AudioManager.RINGER_MODE_SILENT
import android.os.Build
import android.provider.Settings
import android.service.notification.Condition
import android.util.Log
import com.tuvin.pixelautomations.engine.TAG
import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.AutomationJson
import com.tuvin.pixelautomations.model.Internet
import com.tuvin.pixelautomations.model.LevelCondition
import com.tuvin.pixelautomations.model.Radio
import com.tuvin.pixelautomations.model.RingerMode
import com.tuvin.pixelautomations.model.Toggle
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.model.VolumeStream
import com.tuvin.pixelautomations.model.label
import com.tuvin.pixelautomations.setup.t
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable

/**
 * A setting that can be put back: the steps [by] which it is changed, how to [read] what it is now as a text, and how to [write] that again.
 *
 * - [loops]: the triggers that this setting can start or end itself, given what it was (null: not known yet). Put back, it would start them
 *   again, or their end would never come. For those it stays as the steps left it.
 * - [linked]: Android changes these along with each other, and they have to go back in this order.
 * - [ringing]: it is a volume that only counts while the phone rings.
 * - [each]: which of several is meant now, if Android keeps more than one of it.
 * - [gives]: what a step is about to make of what it is now, where that can't always be read right after it.
 * - [shows]: false if what was written can't be read right after that.
 * - [can]: whether Cuelet surely can write it now.
 */
class Restorable(
    val key: String, val name: () -> String, val by: (Action) -> Boolean, private val read: (Context) -> String?, val write: suspend (Context, String) -> Unit,
    val loops: (Trigger, String?) -> Boolean = { _, _ -> false }, val linked: Int? = null, private val ringing: Boolean = false,
    private val each: ((Context) -> Any?)? = null, val gives: ((Context, Action, String) -> String)? = null,
    val shows: Boolean = true, val can: () -> Boolean = { true },
) {
    /** Null if it can't be read. */
    fun now(ctx: Context): String? = runCatching { read(ctx) }.getOrNull()

    /** Whether it really is what was read. While the phone only vibrates or is silent, its volumes read 0. Put back like that, it would hardly ring later on. */
    fun isKnown(ctx: Context, value: String?): Boolean = !ringing || value != "0" || ctx.sound.ringerMode == RINGER_MODE_NORMAL

    /** Whether it may be written now. If somebody wants the phone to vibrate, one of its volumes would make it ring again. */
    fun fits(ctx: Context): Boolean = !ringing || ringer(ctx) == RINGER_MODE_NORMAL

    /** The [key] under which that is remembered. */
    fun keyNow(ctx: Context): String = each?.let { key + ":" + runCatching { it(ctx) }.getOrNull() } ?: key
}

private const val DND = "dnd"
private const val RINGER = "ringer"
private val Context.notices get() = getSystemService(NotificationManager::class.java)
private val Context.sound get() = getSystemService(AudioManager::class.java)

/** Whether Do Not Disturb is on, whoever turned it on. */
private val Context.isQuiet get() = notices.currentInterruptionFilter !in listOf(INTERRUPTION_FILTER_ALL, INTERRUPTION_FILTER_UNKNOWN)

/** Every setting that is put back. For one more, an entry here is all it takes. */
val restorables: List<Restorable> = listOf(
    Restorable(
        DND, { t("Do Not Disturb") }, by = { it is Action.SetDnd }, read = { doNotDisturb(it)?.toString() },
        write = { ctx, old -> ctx.notices.setInterruptionFilter(old.toInt()) },
        loops = { trigger, old -> trigger is Trigger.Focus || trigger is Trigger.Sleep && old != null && old.toInt() != INTERRUPTION_FILTER_ALL }, linked = 0,
    ),
    Restorable(
        RINGER, { t("Ringer") }, by = { it is Action.SetRinger }, read = { "${ringer(it)}" }, write = { ctx, old -> setRinger(ctx, old.toInt()) },
        loops = { trigger, old -> trigger is Trigger.Focus || trigger is Trigger.Sleep && old?.toInt() == RINGER_MODE_SILENT }, linked = 1,
        gives = { ctx, step, old -> (step as Action.SetRinger).mode.type.let { if (it == RINGER_MODE_SILENT && ctx.isQuiet) old else "$it" } }, // it is silent already
    ),
    volume(VolumeStream.RING, { t("Ring") }, linked = 2),
    volume(VolumeStream.NOTIFICATION, { t("Notification") }, linked = 3),
    volume(VolumeStream.ALARM, { t("Alarm") }, read = Ringing::alarms, write = Ringing::alarms),
    // One for the loudspeaker, one for headphones, and so on.
    volume(VolumeStream.MEDIA, { t("Media") }) { ctx ->
        ctx.sound.getAudioDevicesForAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()).firstOrNull()?.type
    },
    // The level first: adaptive brightness would take it for a wish of the user, and learn from it. It also changes the level all the time.
    settings("brightness", { t("Brightness") }, { it is Action.Brightness }, Settings.System.SCREEN_BRIGHTNESS, Settings.System.SCREEN_BRIGHTNESS_MODE, shows = false),
    settings("rotation", { t("Screen Rotation") }, { it is Action.RotateScreen }, Settings.System.USER_ROTATION, Settings.System.ACCELEROMETER_ROTATION),
    settings("timeout", { t("Screen Timeout") }, { it is Action.ScreenTimeout }, Settings.System.SCREEN_OFF_TIMEOUT),
    Restorable(
        "flashlight", { t("Flashlight") }, by = { it is Action.Flashlight }, read = { "${Torch.isOn(it)}" },
        write = { ctx, old -> Torch.set(ctx, if (old.toBoolean()) Toggle.ON else Toggle.OFF) },
    ),
    // The phone may go by a schedule, and a plain on or off would end that for good.
    Restorable(
        "theme", { Radio.DARK_MODE.label }, by = { it is Action.SetRadio && it.radio == Radio.DARK_MODE }, read = ::theme,
        write = { ctx, old ->
            val mode = THEMES.indexOf(old)
            if (mode <= UiModeManager.MODE_NIGHT_CUSTOM) ctx.getSystemService(UiModeManager::class.java).nightMode = mode // some makers let any app do that
            if (theme(ctx) != old) ShizukuShell.run("cmd uimode night $old")
        },
        gives = { ctx, step, _ -> if (turnsOn(ctx, step)) "yes" else "no" }, shows = false, can = ShizukuShell::permitted,
    ),
) + (Radio.entries - Radio.DARK_MODE).map { radio ->
    Restorable(
        "radio ${radio.name}", { radio.label }, by = { it is Action.SetRadio && it.radio == radio }, read = { "${ActionRunner.radioIsOn(it, radio) || radio.comesBack(it)}" },
        write = { _, old -> ShizukuShell.run(ShizukuShell.radioCommand(radio, old.toBoolean())) }, loops = { trigger, _ -> radio.carries(trigger) },
        gives = { ctx, step, _ -> "${turnsOn(ctx, step)}" },
        shows = false, can = ShizukuShell::permitted, // without it, only the user can switch
    )
}

/** What the dark theme goes by, in the words of Android's own command. The first four are the modes of [UiModeManager], in their order. */
private val THEMES = listOf("auto", "no", "yes", "custom_schedule", "custom_bedtime")

private fun theme(ctx: Context): String {
    val mode = ctx.getSystemService(UiModeManager::class.java).nightMode
    val bedtime = mode == UiModeManager.MODE_NIGHT_CUSTOM && runCatching { Settings.Secure.getInt(ctx.contentResolver, "ui_night_mode_custom_type", 0) }.getOrDefault(0) == 1
    return if (bedtime) THEMES.last() else THEMES[mode]
}

private fun turnsOn(ctx: Context, step: Action) = (step as Action.SetRadio).run { if (mode == Toggle.TOGGLE) !ActionRunner.radioIsOn(ctx, radio) else mode == Toggle.ON }

/** Whether it is off only because of Airplane Mode, and Android turns it on again after that. */
private fun Radio.comesBack(ctx: Context): Boolean = when (this) {
    Radio.WIFI -> Settings.Global.getInt(ctx.contentResolver, Settings.Global.WIFI_ON, 0) == 3
    Radio.BLUETOOTH -> Settings.Global.getInt(ctx.contentResolver, Settings.Global.BLUETOOTH_ON, 0) == 2
    else -> false
}

/** Android's own settings of these [names], written back in this order. One that wasn't there is gone again. */
private fun settings(key: String, name: () -> String, by: (Action) -> Boolean, vararg names: String, shows: Boolean = true) = Restorable(
    key, name, by, read = { ctx -> names.joinToString(" ") { runCatching { "${Settings.System.getInt(ctx.contentResolver, it)}" }.getOrDefault("") } },
    write = { ctx, old ->
        check(Settings.System.canWrite(ctx)) { t("Allow “Modify system settings” for Cuelet") }
        names.zip(old.split(' ')).forEach { (name, value) ->
            if (value.isEmpty()) Settings.System.putString(ctx.contentResolver, name, null) else Settings.System.putInt(ctx.contentResolver, name, value.toInt())
        }
    },
    shows = shows,
)

private fun volume(
    stream: VolumeStream, name: () -> String, linked: Int? = null,
    read: (Context) -> Int = { it.sound.getStreamVolume(stream.type) }, write: (Context, Int) -> Unit = { ctx, old -> ctx.sound.setStreamVolume(stream.type, old, 0) },
    each: ((Context) -> Any?)? = null,
) = Restorable(
    "volume ${stream.name}", { t("%s volume", name()) }, by = { it is Action.SetVolume && it.stream == stream }, read = { "${read(it)}" },
    write = { ctx, old -> write(ctx, old.toInt()) }, linked = linked, ringing = linked != null, each = each,
    // At a ring volume of 0 the phone vibrates, and when it rings again, Android makes that 1.
    gives = if (linked == null) null else { ctx, step, _ -> "${ctx.sound.level(step as Action.SetVolume).coerceAtLeast(if (stream == VolumeStream.RING) 1 else 0)}" },
)

/** From Android 15 on, an app can only end the Do Not Disturb that it turned on itself, so there only that counts. */
private fun doNotDisturb(ctx: Context): Int? = when (val now = ctx.notices.currentInterruptionFilter) {
    INTERRUPTION_FILTER_UNKNOWN -> null
    INTERRUPTION_FILTER_ALL -> now
    else -> if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) now
    else if (ctx.notices.automaticZenRules.keys.any { ctx.notices.getAutomaticZenRuleState(it) == Condition.STATE_TRUE }) INTERRUPTION_FILTER_PRIORITY
    else INTERRUPTION_FILTER_ALL
}

/** While Do Not Disturb is on, Android calls the ringer silent. If no run made it so, this is what it will be after that. */
private fun ringer(ctx: Context): Int {
    val now = ctx.sound.ringerMode
    if (now != RINGER_MODE_SILENT || !ctx.isQuiet || Afterwards.isSilenced(ctx)) return now
    return Settings.Global.getInt(ctx.contentResolver, Settings.Global.MODE_RINGER, now)
}

/**
 * Makes the ringer what it was. Android ties Do Not Disturb to it: an app that wants it silent turns that on, and one that wants anything else
 * ends it, whoever turned it on. So if somebody else did, only the volume can make the phone ring again, once that is over.
 */
private suspend fun setRinger(ctx: Context, old: Int) {
    val quiet = ctx.isQuiet
    if (quiet && !Afterwards.isSilenced(ctx)) {
        check(old == RINGER_MODE_NORMAL) { t("Do Not Disturb is on") }
        return ctx.sound.run { setStreamVolume(AudioManager.STREAM_RING, maxOf(1, getStreamVolume(AudioManager.STREAM_RING)), 0) }
    }
    ctx.sound.ringerMode = old
    if (old == RINGER_MODE_SILENT && !quiet) {
        delay(300)
        ctx.notices.setInterruptionFilter(INTERRUPTION_FILTER_ALL) // it was silent without that
    }
}

/** Whether what [trigger] waits for comes and goes with this switch. */
private fun Radio.carries(trigger: Trigger): Boolean = when (trigger) {
    is Trigger.WiFi -> this == Radio.WIFI || this == Radio.AIRPLANE
    is Trigger.Bluetooth -> this == Radio.BLUETOOTH || this == Radio.AIRPLANE
    is Trigger.Headphones -> this == Radio.BLUETOOTH || this == Radio.AIRPLANE
    is Trigger.AndroidAuto -> this in listOf(Radio.WIFI, Radio.BLUETOOTH, Radio.AIRPLANE)
    is Trigger.LowPowerMode -> this == Radio.BATTERY_SAVER
    is Trigger.AirplaneMode -> this != Radio.BATTERY_SAVER // Android itself turns them off with it and on again
    else -> false
}

/** The reason of automation [id] came at [since] and isn't over yet. [boot]: how many times the phone had been started by then. [ran]: it didn't only ask. */
@Serializable
data class Going(val id: Long, val name: String, val trigger: Trigger, val since: Long, val boot: Int = 0, val ran: Boolean = false)

/**
 * What a setting was [before] automation [id] changed it, and what it is [now], after its last step. That is null while the step is at it.
 * [side]: no step was meant to change it, but Android did along with another setting.
 */
@Serializable
data class Held(val id: Long, val key: String, val before: String, val now: String? = null, val side: Boolean = false)

@Serializable
private data class Records(val going: List<Going> = emptyList(), val held: List<Held> = emptyList())

// ---- What is remembered, in the order in which it was changed ----

private fun List<Held>.of(id: Long, key: String) = find { it.id == id && it.key == key }

/**
 * A step of automation [id] is about to change the setting, which is [value] now. What it was before the first step counts, unless another
 * automation has changed it since then.
 */
fun List<Held>.before(id: Long, key: String, value: String, side: Boolean = false): List<Held> {
    val mine = of(id, key)
    return when {
        mine == null || last { it.key == key } != mine -> without(id, key) + Held(id, key, value, side = side)
        side -> this
        else -> map { if (it == mine) it.copy(now = null, side = false) else it }
    }
}

/** The step has ended, and the setting is [value]. Null for a volume on a phone that is silent now: it is what this automation made of it before, if it did. */
fun List<Held>.after(id: Long, key: String, value: String?): List<Held> {
    val mine = of(id, key) ?: return this
    val now = value ?: mine.now ?: "0"
    return when {
        !mine.side || now != (mine.now ?: mine.before) -> this - mine + mine.copy(now = now)
        mine.now == null -> this - mine // Android left it alone
        else -> this
    }
}

/** Automation [id] doesn't hold the setting any more. Whoever changed it next found its value there, and now has to put back what was before that. */
fun List<Held>.without(id: Long, key: String): List<Held> {
    val mine = of(id, key) ?: return this
    val next = drop(indexOf(mine) + 1).firstOrNull { it.key == key }
    return (this - mine).map { if (it == next && mine.now in listOf(null, it.before)) it.copy(before = mine.before) else it }
}

/** What a volume will be when the phone rings again: what the last one who changed it made of it, or what it was before that one silenced the phone. */
fun List<Held>.unread(key: String): String? = lastOrNull { it.key == key }?.run { now.takeIf { it != "0" } ?: before }

/**
 * Whether this reason is over by the looks of the phone: nobody told Cuelet, if Android had closed it by then. False also if that can't be
 * known. [restarted]: the phone was, and whatever was connected, open or ringing before that isn't any more.
 */
fun Trigger.isOver(now: PhoneState, restarted: Boolean): Boolean = when (this) {
    is Trigger.Charger -> now.charging != connected
    is Trigger.BatteryLevel -> if (condition == LevelCondition.FALLS_BELOW) now.batteryPercent > percent else now.batteryPercent < percent
    is Trigger.LowPowerMode -> now.batterySaver != on
    is Trigger.AirplaneMode -> now.airplane != on
    is Trigger.Focus -> now.dndOn != on
    is Trigger.Sleep -> !now.dndOn && !hours.contains(now.minuteOfDay)
    is Trigger.WiFi -> {
        val there = if (networks.isEmpty()) now.ssid != null || now.internet == Internet.WIFI else now.ssid in networks
        // Without location access Android doesn't say which network it is.
        there != joins && (there || now.ssid != null || now.internet != Internet.WIFI)
    }
    is Trigger.Bluetooth -> {
        val there = if (devices.isEmpty()) now.bluetooth.isNotEmpty() else devices.any { it.address.uppercase() in now.bluetooth }
        if (connected) restarted && !there else there // some devices are connected without being seen there
    }
    is Trigger.Headphones -> now.headphones != connected
    is Trigger.Call -> !now.onCall
    is Trigger.App -> (restarted || now.foregroundApp != null) && apps.none { it.pkg == now.foregroundApp }
    is Trigger.AndroidAuto -> restarted && connects
    is Trigger.Alarm -> restarted
    else -> false
}

/**
 * For automations that put back afterwards what their steps changed. What has to be known for that is on the phone at once, because
 * Android may end the app at any time.
 */
object Afterwards {
    /** One step or one return at a time: what a setting is before and after it may not come from another one, and Android changes some of them late. */
    private val turn = Mutex()

    /** What the [steps] change that can go back when [trigger], which started them, is over. Some of it only while Cuelet [can][Restorable.can] write it. */
    fun of(trigger: Trigger, steps: List<Action>): List<Restorable> = restorables.filter { steps.any(it.by) && !it.loops(trigger, null) }

    /** The reasons that aren't over yet. */
    fun going(ctx: Context): List<Going> = load(ctx).going

    /**
     * The reason of [a] is there [since] then. If it was already, what was changed meanwhile still has to be put back. Null if nothing may run: it
     * was to run only once and has done so, or it isn't there [anew] and is over by now.
     */
    fun begins(ctx: Context, a: Automation, since: Long, anew: Boolean): Going? {
        val there = going(ctx).find { it.id == a.id && it.trigger == a.trigger }
        if (if (there == null) !anew else a.once && there.ran) return null
        // A tap on Run began it before its trigger did. What somebody has changed since then isn't its doing any more.
        if (there?.ran == false) change(ctx) { r ->
            fun changed(own: Held) = own.now != null && restorables.find { it.key == own.key.substringBefore(':') }?.let { Ending(it, own).run { isHere(ctx) && isNot(ctx, own.now) } } == true
            r.copy(held = r.held.filter { it.id == a.id && changed(it) }.fold(r.held) { rest, own -> rest.without(own.id, own.key) })
        }
        return there ?: Going(a.id, a.title, a.trigger, since, boots(ctx)).also { new -> change(ctx) { r -> r.copy(going = r.going.filter { it.id != a.id } + new) } }
    }

    fun runs(ctx: Context, id: Long) = change(ctx) { r -> r.copy(going = r.going.map { if (it.id == id) it.copy(ran = true) else it }) }

    /** Whether the phone was started again since then. */
    fun restarted(ctx: Context, since: Going) = since.boot != boots(ctx)
    private fun boots(ctx: Context) = Settings.Global.getInt(ctx.contentResolver, Settings.Global.BOOT_COUNT, 0)

    /** Does a [step], and remembers for automation [holder] what the settings that [action] changes were before it, and what they are after it. */
    suspend fun around(ctx: Context, holder: Long?, action: Action, step: suspend () -> Unit) {
        // Silent is Do Not Disturb to Android: while this run wants the one, the other has to stay, whoever turned it on first.
        val own = restorables.filter { it.by(action) || it.key == DND && action == Action.SetRinger(RingerMode.SILENT) }
        if (own.isEmpty()) step() else turn.withLock { if (holder == null) step() else around(ctx, holder, own, action, step) }
    }

    private suspend fun around(ctx: Context, holder: Long, own: List<Restorable>, action: Action, step: suspend () -> Unit) {
        // Its reason is over since a moment ago, and nobody would put this back any more.
        val trigger = going(ctx).find { it.id == holder }?.trigger ?: return currentCoroutineContext().run { cancel(); ensureActive() }
        val linked = own.any { it.linked != null }
        val held = load(ctx).held
        // Do Not Disturb that is on, but not because of such a run, is for whoever turned it on to end.
        val theirs = linked && ctx.isQuiet && held.none { it.key == DND && it.now != "$INTERRUPTION_FILTER_ALL" }
        if (theirs && action == Action.SetDnd(on = true) && isShared(trigger)) return
        val along = if (linked) restorables.filter { it.linked != null && it !in own } else emptyList()
        // On a silent phone, the volumes matter to a step that changes them, and to one that also silences it: whoever did so first may end first.
        val silences = action == Action.SetDnd(on = true) || action is Action.SetRinger && action.mode != RingerMode.NORMAL
        val old = (own + along).filterNot { theirs && it.key == DND && action !is Action.SetDnd }.mapNotNull { r ->
            val key = r.keyNow(ctx)
            val now = r.now(ctx) ?: return@mapNotNull null
            val first = held.lastOrNull { it.key == key }?.takeIf { it.id == holder }?.before
                ?: now.takeIf { r.isKnown(ctx, it) } ?: held.without(holder, key).unread(key).takeIf { r in own || silences }
            if (first == null || r.loops(trigger, first)) null else Was(r, r in along, key, first, if (r in own) r.gives?.invoke(ctx, action, now) else null)
        }
        hold(ctx, holder) { old.fold(it) { all, was -> all.before(holder, was.key, was.value, was.side) } }
        try {
            step()
        } finally {
            withContext(NonCancellable) {
                if (linked) delay(if (ctx.isQuiet) 700 else 300) // Android changes those a moment later, and writes the ringer down later still
                val new = old.mapNotNull { was ->
                    val now = was.gives ?: was.setting.now(ctx)
                    // That isn't known if the headphones connected in the middle of it.
                    if (now == null || was.key != was.setting.keyNow(ctx)) null else was.key to now.takeIf { was.gives != null || was.setting.isKnown(ctx, it) }
                }
                hold(ctx, holder) { new.fold(it) { all, (key, value) -> all.after(holder, key, value) } }
            }
        }
    }

    /** What a setting was before a step, and what the step gives it, if that is known. [side]: it is only changed along. */
    private class Was(val setting: Restorable, val side: Boolean, val key: String, val value: String, val gives: String?)

    /**
     * Whether there is only one Do Not Disturb, as up to Android 14: turned on once more, it would stay on after whoever did that first has ended
     * it. Since then every app has its own, and only what waits for all of them to end shares them.
     */
    private fun isShared(trigger: Trigger) = Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM || trigger is Trigger.Focus || trigger is Trigger.Sleep

    /** Whether a run made the ringer silent and hasn't put it back yet, so that Do Not Disturb is on because of that. */
    internal fun isSilenced(ctx: Context) = load(ctx).held.any { it.key == RINGER && !it.side && it.now == "$RINGER_MODE_SILENT" }

    /** What automation [id] changed goes back to how it was, except for what somebody has changed since then, and is forgotten. Gives what there is to tell about it. */
    suspend fun putBack(ctx: Context, id: Long): String? = turn.withLock {
        val held = load(ctx).held
        // The last one first, as far as Android doesn't ask for another order.
        val all = held.filter { it.id == id && it.now != it.before }
            .mapNotNull { own -> restorables.find { it.key == own.key.substringBefore(':') }?.let { Ending(it, own) } }
            .asReversed().sortedBy { it.setting.linked ?: Int.MAX_VALUE }
        val (here, away) = all.partition { it.isHere(ctx) }
        settle(ctx, here, held)
        if (away.isNotEmpty()) {
            // When the headphones go, Android takes a moment to turn to the loudspeaker and its volume.
            withTimeoutOrNull(3_000) { while (away.any { !it.isHere(ctx) }) delay(100) }
            settle(ctx, away, held)
        }
        change(ctx) { r -> Records(r.going.filter { it.id != id }, r.held.filter { it.id == id }.fold(r.held) { rest, own -> rest.without(id, own.key) }) }

        // Nobody asked for what changed along, so it is only worth a word if it doesn't come back, or if there is nothing else to tell.
        val told = all.filter { !it.held.side || it.fate == Fate.FAILED }.ifEmpty { all }
        fun names(fate: Fate) = told.filter { it.fate == fate }.joinToString { it.setting.name() + it.problem }.ifEmpty { null }
        listOfNotNull(
            names(Fate.FAILED)?.let { t("Not put back: %s", it) },
            names(Fate.BACK)?.let { t("Put back: %s", it) },
            names(Fate.CHANGED)?.let { t("Left as it is, because it was changed meanwhile: %s", it) },
            names(Fate.ELSEWHERE)?.let { t("Left as it is, because the sound plays on another device now: %s", it) },
            names(Fate.UNABLE)?.let { t("Not put back without Shizuku: %s", it) },
        ).joinToString(" · ").ifEmpty { null }
    }

    private enum class Fate { SAME, FAILED, BACK, CHANGED, ELSEWHERE, UNABLE }

    /** What becomes of a setting at the end, and what the [problem] with it was. */
    private class Ending(val setting: Restorable, val held: Held) {
        var fate = Fate.SAME
        var problem = ""

        fun isHere(ctx: Context) = held.key == setting.keyNow(ctx)
        fun isBack(ctx: Context) = setting.now(ctx) == held.before

        /** Whether it is something else than [value], as far as that can be seen. */
        fun isNot(ctx: Context, value: String) = setting.now(ctx).let { it != value && setting.isKnown(ctx, it) }
    }

    /** [all]: what every automation holds. */
    private suspend fun settle(ctx: Context, endings: List<Ending>, all: List<Held>) {
        // First for all of them, because writing one can change another one along.
        endings.forEach {
            it.fate = when {
                !it.isHere(ctx) -> Fate.ELSEWHERE
                it.isBack(ctx) -> Fate.SAME
                it.held != all.last { last -> last.key == it.held.key } || it.held.now != null && it.isNot(ctx, it.held.now) -> Fate.CHANGED
                else -> Fate.BACK
            }
        }
        val back = endings.filter { it.fate == Fate.BACK }
        fun missing() = back.filter { it.fate == Fate.BACK && it.setting.shows && it.isNot(ctx, it.held.before) }
        suspend fun moment(done: () -> Boolean) = withTimeoutOrNull(2_000) { while (!done()) delay(50) }
        back.forEach {
            try {
                if (!it.setting.fits(ctx)) {
                    // Another automation that keeps the phone silent puts it back once it rings again.
                    if (all.none { other -> other.key == it.held.key && other.id != it.held.id }) it.fate = Fate.CHANGED
                } else if (!it.isBack(ctx)) {
                    it.setting.write(ctx, it.held.before)
                    if (it.setting.linked != null) {
                        moment { it !in missing() }
                        delay(300) // then the next one has changed along, too, if it does
                    }
                }
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                Log.w(TAG, "${it.held.key} not put back", e)
                it.fate = if (it.setting.can()) Fate.FAILED else Fate.UNABLE
                if (it.fate == Fate.FAILED) it.problem = " (${e.reason})"
            }
        }
        moment { missing().isEmpty() }
        missing().forEach { it.fate = Fate.FAILED }
    }

    // ---- On the phone ----

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("afterwards", Context.MODE_PRIVATE)

    private fun load(ctx: Context): Records =
        prefs(ctx).getString(RECORDS, null)?.let { runCatching { AutomationJson.json.decodeFromString(Records.serializer(), it) }.getOrNull() } ?: Records()

    /** One at a time, and written before anything else happens. */
    @Synchronized
    private fun change(ctx: Context, how: (Records) -> Records) {
        prefs(ctx).edit().putString(RECORDS, AutomationJson.json.encodeToString(Records.serializer(), how(load(ctx)))).commit()
    }

    /** Not for a reason that is over by now. */
    private fun hold(ctx: Context, id: Long, how: (List<Held>) -> List<Held>) = change(ctx) { r -> if (r.going.any { it.id == id }) r.copy(held = how(r.held)) else r }

    private const val RECORDS = "records"
}
