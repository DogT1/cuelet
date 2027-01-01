package com.tuvin.pixelautomations.engine

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.tuvin.pixelautomations.setup.t
import android.content.BroadcastReceiver
import android.content.Context
import android.os.PowerManager
import android.util.Log
import com.tuvin.pixelautomations.actions.ActionRunner
import com.tuvin.pixelautomations.actions.Afterwards
import com.tuvin.pixelautomations.actions.CaptureService
import com.tuvin.pixelautomations.actions.Conditions
import com.tuvin.pixelautomations.actions.Details
import com.tuvin.pixelautomations.actions.Going
import com.tuvin.pixelautomations.actions.RunReport
import com.tuvin.pixelautomations.actions.isOver
import com.tuvin.pixelautomations.actions.reason
import com.tuvin.pixelautomations.app
import com.tuvin.pixelautomations.actions.Torch
import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.model.Condition
import com.tuvin.pixelautomations.model.Toggle
import com.tuvin.pixelautomations.model.flatten
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.CalendarEvent
import com.tuvin.pixelautomations.model.Detail
import com.tuvin.pixelautomations.model.RunLogRow
import com.tuvin.pixelautomations.model.RunMode
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.model.end
import com.tuvin.pixelautomations.model.everyStep
import com.tuvin.pixelautomations.model.known
import com.tuvin.pixelautomations.model.label
import com.tuvin.pixelautomations.outside.Outside
import com.tuvin.pixelautomations.setup.Clock
import com.tuvin.pixelautomations.setup.Permissions
import com.tuvin.pixelautomations.triggers.ArriveLeaveTrigger
import com.tuvin.pixelautomations.triggers.CalendarTrigger
import com.tuvin.pixelautomations.triggers.NfcTrigger
import com.tuvin.pixelautomations.triggers.TimeOfDayTrigger
import com.tuvin.pixelautomations.triggers.moment
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.ZonedDateTime
import java.util.concurrent.ConcurrentHashMap

const val TAG = "PixelAutomations"

/** What to do when a trigger fires, from the automation's iOS run options. */
object RunRules {
    sealed interface Decision {
        data class RunNow(val notify: Boolean) : Decision
        data object AskFirst : Decision
    }

    fun decide(a: Automation): Decision = when (a.runMode) {
        RunMode.IMMEDIATELY -> Decision.RunNow(a.notifyWhenRun)
        RunMode.AFTER_CONFIRMATION -> Decision.AskFirst
    }
}

/** How a run ended: what went wrong, if anything, whether it now waits for a choice from a menu, and what else there is to tell. */
class RunResult(val failure: String?, val waits: Boolean, val notes: List<String>)

object Engine {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val events = Mutex()

    /** One event after the other, in the order in which they came: the end of something may not overtake its start. Never within another one. */
    suspend fun inOrder(handle: suspend () -> Unit) = events.withLock { withContext(Dispatchers.IO) { handle() } }

    /** For the listeners, which are told on the main thread and can't wait there. */
    fun event(ctx: Context, why: String, details: Details = Details(), matches: (Trigger) -> Boolean) {
        scope.launchCatching(CoroutineStart.UNDISPATCHED) { onEvent(ctx, why, details) { matches(it.trigger) } }
    }

    /** A trigger fired for one known automation (e.g. its alarm). [details]: what its steps may use of it. */
    suspend fun onTriggered(ctx: Context, id: Long, why: String, details: Details = Details()) = inOrder {
        endWhatIsOver(ctx) // it may be over in the same minute in which it starts again
        ctx.app.repo.get(id)?.let { if (it.enabled) fire(ctx, it, why, listOf(details)) }
    }

    /** A system event happened; fire every enabled automation whose trigger [matches] it. [details]: what its steps may use of it. */
    suspend fun onEvent(ctx: Context, why: String, details: Details = Details(), matches: (Automation) -> Boolean) = onEvent(ctx, { why }, details, matches)

    /** The same, where [why] differs between them. What the event ends is put back before anything starts. */
    suspend fun onEvent(ctx: Context, why: (Automation) -> String, details: Details = Details(), matches: (Automation) -> Boolean) = inOrder {
        Afterwards.going(ctx).forEach { g ->
            val over = Automation(g.id, trigger = g.trigger.end() ?: return@forEach)
            if (matches(over)) finish(ctx, g, why(over))
        }
        ctx.app.repo.all().filter { it.enabled && matches(it) }.forEach { fire(ctx, it, why(it), listOf(details)) }
    }

    /** The clock has reached a time until which something is to stay. */
    suspend fun timeIsUp(ctx: Context) = inOrder { endWhatIsOver(ctx) }

    /** It is time for something in the calendar, or something there has changed. [look]: as in [endWhatIsOver]. */
    suspend fun calendar(ctx: Context, look: Boolean = false) = inOrder {
        val now = System.currentTimeMillis() // the same for both, or an end between them would be nobody's
        endWhatIsOver(ctx, look, now)
        startWhatIsDue(ctx, now)
    }

    private suspend fun startWhatIsDue(ctx: Context, now: Long) {
        for ((waiting, events) in CalendarTrigger.due(ctx, ctx.app.repo.all(), now).groupBy({ it.first }, { it.second })) {
            val a = ctx.app.repo.get(waiting.id)?.takeIf { it.enabled && it.trigger == waiting.trigger } ?: continue // it may have been changed just now
            val why = when ((waiting.trigger as Trigger.Calendar).event) {
                CalendarEvent.BEGINS -> t("Calendar event began")
                CalendarEvent.ENDS -> t("Calendar event ended")
                CalendarEvent.BEFORE -> t("Before a calendar event")
            }
            // Of several at the same minute each has a run of its own, but there is one question for all of them. The titles only stand there, and not in the run log.
            val those = if (a.once) events.take(1) else events
            val says = those.joinToString(" · ") { "${it.name}, ${moment(it.begin, System.currentTimeMillis(), it.allDay, stays = true)}" }
            fire(ctx, a, why, those.map { Details(event = it) }, says)
        }
    }

    /** A question that is there, and what started the automation that asks, with a run for each of them. A tap on another one has another [number]. */
    class Asked(val number: Long, val details: List<Details>)

    /** By the ids of the automations. */
    val asked = ConcurrentHashMap<Long, Asked>()
    private var questions = 0L

    /** Who would get the reply, if a step of [a] may send one there. */
    private suspend fun replyTo(ctx: Context, a: Automation, details: Details) =
        details.replyTo?.takeIf { everyStep(a.actions, ctx.app.repo.all()).any { it is Action.Reply && (it.groups || details.reply?.group == false) } }

    /**
     * What starts [a] is there, or still is if it isn't there [anew]. Gives what is to run for it. Nothing if it is over already, or if it was to run
     * only once and has done so. Where no step changes anything that can go back, the editor doesn't show that option, so it doesn't count either.
     */
    suspend fun starts(ctx: Context, a: Automation, anew: Boolean = true, byHand: Boolean = false): Automation? {
        val end = a.end ?: return a
        if (Afterwards.of(a.trigger, everyStep(a.actions, ctx.app.repo.all())).isEmpty()) return a.copy(putBack = null)
        val now = ZonedDateTime.now()
        val since = if (end is Trigger.TimeOfDay && !byHand) TimeOfDayTrigger.lastFire(now, a.trigger) ?: now else now
        val going = Afterwards.begins(ctx, a, since.toInstant().toEpochMilli(), anew) ?: return null
        return a.takeIf { end !is Trigger.TimeOfDay || TimeOfDayTrigger.scheduleEnd(ctx, a.id, going.since, end) }
    }

    /** What started [a] makes it run now. [tapped]: after it had asked. */
    suspend fun begin(ctx: Context, a: Automation, why: String, notify: Boolean, details: Details, tapped: Boolean = false) {
        val (steps, does) = if (a.once) settled(ctx, a.actions) else a.actions to true
        when {
            // Every step waits for something, such as a day, and none of that is so yet. This wasn't the one time that is meant.
            !does -> {}
            // If something is to be put back, it turns itself off after that.
            a.end != null -> Afterwards.runs(ctx, a.id)
            a.once && !turnOff(ctx, a.id) && !tapped -> return
        }
        launchRun(ctx, a.id, held = a.end != null) { run(ctx, if (a.once) a.copy(name = a.title, actions = steps) else a, why, notify, details.of(a), tapped) }
    }

    /**
     * These [steps] with what a look at their Ifs has shown, up to the first one that does something, and whether there is one. Only looked
     * at here: a second look may find another place, and “50% of the time” rolls again.
     */
    private suspend fun settled(ctx: Context, steps: List<Action>): Pair<List<Action>, Boolean> {
        val seen = steps.toMutableList()
        steps.forEachIndexed { i, step ->
            if (step !is Action.If) return seen to true
            val now = Conditions.read(ctx, step.condition)
            val holds = Conditions.holds(step.condition, now)
            val (inside, does) = settled(ctx, if (holds) step.then else step.otherwise)
            // If the calendar couldn't be read, the run has to say so.
            if (now.planned != null) seen[i] = if (holds) step.copy(condition = Condition.Chance(100), then = inside) else step.copy(condition = Condition.Chance(0), otherwise = inside)
            if (does) return seen to true
        }
        return seen to false
    }

    /**
     * Someone taps Run on [a]. If it lasts until a time of day, that begins now, or its own start would find everything changed already, and
     * nothing would go back. So does an event that is in the calendar now. Other reasons are there or not, whoever taps.
     */
    private suspend fun byHand(ctx: Context, a: Automation): Details {
        val known = Details(event = (a.trigger as? Trigger.Calendar)?.let { CalendarTrigger.example(ctx, it) })
        if (a.end == null) return known
        var held = false
        inOrder {
            endWhatIsOver(ctx, look = true)
            val saved = ctx.app.repo.get(a.id)?.takeIf { it.enabled && it.trigger == a.trigger } ?: return@inOrder
            val begins = saved.end is Trigger.TimeOfDay || saved.trigger is Trigger.Calendar && CalendarTrigger.going(ctx, saved.trigger) == true
            held = if (begins) starts(ctx, saved, byHand = true)?.end != null else Afterwards.going(ctx).any { it.id == a.id && it.trigger == a.trigger }
        }
        return if (held) known.heldBy(a.id) else known
    }

    private fun Details.of(a: Automation) = if (a.end == null) this else heldBy(a.id)

    /** False if it was off already. */
    private suspend fun turnOff(ctx: Context, id: Long): Boolean =
        ctx.app.repo.change(id) { a -> a.copy(enabled = false).takeIf { a.enabled } }.also { if (it) sync(ctx) }

    /** What started [g] is over. If its run or its question is still there, it ends, and what it changed goes back. */
    private suspend fun finish(ctx: Context, g: Going, why: String) {
        val awake = ctx.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "cuelet:back")
        awake.acquire(60_000L)
        try {
            if (ctx.app.repo.get(g.id)?.waits == true) AutomationService.bringBack(ctx)
            synchronized(asked) {
                asked -= g.id
                Notifications.cancelAsk(ctx, g.id)
            }
            stop(ctx, g.id, held = true)
            withTimeoutOrNull(3_000) { synchronized(this@Engine) { bound.filterValues { it == g.id }.keys }.joinAll() }
            val result = Afterwards.putBack(ctx, g.id)
            val a = ctx.app.repo.get(g.id)
            if (result != null) log(ctx, a ?: Automation(g.id, g.name, trigger = g.trigger), why, result)
            if (a != null && a.once && a.trigger == g.trigger && g.ran) turnOff(ctx, g.id)
        } finally {
            awake.release()
        }
    }

    /**
     * Puts back what no event will end any more: the automation was turned off, deleted or changed, or its time is up. With [look] also
     * what is over by the looks of the phone, but not at once, because some of that takes a moment to show.
     */
    private suspend fun endWhatIsOver(ctx: Context, look: Boolean = false, now: Long = System.currentTimeMillis()) {
        val going = Afterwards.going(ctx).ifEmpty { return }
        val all = ctx.app.repo.all()
        for (g in going) {
            val a = all.find { it.id == g.id }
            val end = a?.end
            val why = when {
                a == null -> t("Deleted")
                !a.enabled -> t("Turned off")
                a.trigger != g.trigger || end == null -> t("Changed")
                end is Trigger.TimeOfDay -> if (TimeOfDayTrigger.scheduleEnd(ctx, g.id, g.since, end)) null else t("Until %s", Clock.text(end.hour, end.minute))
                g.trigger is Trigger.Calendar -> when {
                    CalendarTrigger.going(ctx, g.trigger, now) != false -> null
                    CalendarTrigger.allowed(ctx) -> t("Calendar event ended")
                    else -> t("%s permission is off", Permissions.describe(Permissions.CALENDAR))
                }
                look && System.currentTimeMillis() - g.since > 10_000 && g.trigger.isOver(Conditions.read(ctx), Afterwards.restarted(ctx, g)) -> end.label()
                else -> null
            }
            if (why != null) finish(ctx, g, why)
        }
    }

    /** [details]: there is a run for each of them. */
    private suspend fun fire(ctx: Context, saved: Automation, why: String, details: List<Details>, says: String = why) {
        val a = starts(ctx, saved) ?: return
        Log.i(TAG, "trigger: ${a.title} ($why)")
        when (val d = RunRules.decide(a)) {
            RunRules.Decision.AskFirst -> ask(ctx, a, why, details.map { it.of(a) }, says)
            is RunRules.Decision.RunNow -> details.forEach { begin(ctx, a, why, d.notify, it) }
        }
    }

    /**
     * Asks with a notification whether [a] may run, and [ConfirmReceiver] hears the answer. Returns what went wrong if it couldn't ask.
     * [says] and [hand]: as in [Notifications.askToRun].
     */
    suspend fun ask(ctx: Context, a: Automation, why: String, details: List<Details> = listOf(Details()), says: String = why, hand: Boolean = false): String? {
        val failure = try {
            val replyTo = replyTo(ctx, a, details.first())
            synchronized(asked) { // of two messages at once, the question must name the one that gets the reply
                asked[a.id] = Asked(++questions, details.map { it.orElse(mapOf(Detail.REASON to why)) })
                Notifications.askToRun(ctx, a, why, replyTo, questions, says, hand)
            }
            null
        } catch (e: Exception) {
            asked -= a.id
            t("Failed: %s", e.reason)
        }
        log(ctx, a, why, failure ?: t("Asked to run"))
        return failure
    }

    /**
     * Gives a run its own coroutine: a long one (a recording, a Wait) may not hold up the next automation, the next
     * alarm or the broadcast that started it. Keeps the phone awake meanwhile, for at most 10 minutes, and the background
     * service, or Android would freeze the run soon after the app is left. [id]: its automation's, for [stop]. A run that comes
     * to its end by itself tells [done] the id it has by then. [held]: it ends together with what started it, see [Afterwards].
     */
    fun launchRun(ctx: Context, id: Long, done: (Long) -> Unit = {}, held: Boolean = false, run: suspend () -> Unit): Job {
        val awake = ctx.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "cuelet:run")
        awake.acquire(10 * 60_000L)
        synchronized(this) {
            running++
            AutomationService.update(ctx, needed = true)
        }
        begins(id)
        return scope.launchCatching(block = run).also { job ->
            synchronized(this) {
                going += job to id
                if (held) bound[job] = id
            }
            job.invokeOnCompletion {
                awake.release()
                synchronized(this) {
                    bound -= job
                    going[job].also { going -= job }
                }?.let(done)
                ended(ctx)
            }
        }
    }

    /** The runs that weren't stopped, whatever started them, with their automations' ids. A draft that was never saved has the id 0. */
    private var going by mutableStateOf(emptyMap<Job, Long>())

    /** The runs that end together with what started them, until they have ended. */
    private val bound = mutableMapOf<Job, Long>()

    /** Told whenever a run of that automation begins, whatever starts it. */
    var begins: (id: Long) -> Unit = {}

    /** The automations that are running, also those that were started before the app was closed and opened again. */
    val runs: Set<Long> get() = going.values.toSet()

    /**
     * Ends all of an automation's runs, or only those [held]: the step they are at is cut off, and those after it don't start. One that
     * waits for a choice from a menu doesn't go on either.
     */
    fun stop(ctx: Context, id: Long, held: Boolean = false) {
        val jobs = synchronized(this) { going.filter { (job, of) -> of == id && (!held || job in bound) }.keys.also { going -= it } }
        jobs.forEach { it.cancel() }
        PendingMenus.drop(ctx, id, held)
    }

    /** The draft was saved as number [id], and what it runs goes on under that. */
    fun saved(id: Long) = synchronized(this) {
        going = going.mapValues { (_, old) -> if (old == 0L) id else old }
        PendingMenus.saved(id)
    }

    /** How many runs haven't ended yet. One that was stopped may need a moment for that. */
    private var running = 0

    private fun ended(ctx: Context) = scope.launchCatching {
        syncing.withLock {
            // If the list can't be read, the service rather stays.
            val waits = runCatching { ctx.app.repo.all().any { it.waits } }.getOrDefault(true)
            synchronized(this) { if (--running == 0 && !waits) AutomationService.update(ctx, needed = false) }
        }
    }

    /** Runs [a], see [runFrom]. Without [details], nothing started it but a tap on Run. */
    suspend fun run(
        ctx: Context, a: Automation, why: String, notify: Boolean, details: Details? = null, tapped: Boolean = false, seen: () -> Boolean = { false },
    ): RunResult = runFrom(ctx, a, 0, why, notify, details = details ?: byHand(ctx, a), tapped = tapped, seen = seen)

    /**
     * Runs [a]'s top-level actions from [start]. A Choose from Menu pauses the run: its notification's buttons
     * resume it through [MenuReceiver] with the chosen option's actions, then the actions after the menu.
     * [tapped]: someone just tapped Run, which opens the camera and microphone to the run. A failure shows a notification
     * even without [notify], and so does a reply that was left out after a tap, unless the app is [seen] to be on the screen,
     * which then tells about it itself. [details]: what the steps may use of what started it.
     */
    suspend fun runFrom(
        ctx: Context, a: Automation, start: Int, why: String, notify: Boolean,
        prefix: List<Action> = emptyList(), details: Details = Details(), tapped: Boolean = false, seen: () -> Boolean = { false },
    ): RunResult {
        val report = RunReport()
        val known = details.orElse(a.trigger.known() + (Detail.REASON to t(why)))
        val job = currentCoroutineContext()[Job]
        var ran = 0
        var waiting: String? = null
        try {
            val captures = if (tapped) Permissions.captures(prefix + a.actions.drop(start), ctx.app.repo.all()) else emptySet()
            CaptureService.hold(ctx, captures.filter { Permissions.granted(ctx, it) }.toSet()) {
                prefix.forEach { ActionRunner.run(ctx, it, report, details = known); ran++ }
                for (i in start until a.actions.size) {
                    currentCoroutineContext().ensureActive() // a step may only notice at its end that the run was stopped
                    val action = a.actions[i]
                    if (action is Action.ChooseFromMenu) {
                        // The draft that this is may have been saved meanwhile.
                        val token = synchronized(this@Engine) { PendingMenus.put(a.copy(id = going[job] ?: a.id), i, known) }
                        Notifications.menu(ctx, a, i, action, token, replyTo(ctx, a, known))
                        waiting = t("Waiting for a choice in “%s”", action.prompt.ifBlank { t("Choose") })
                        break
                    }
                    ActionRunner.run(ctx, action, report, details = known)
                    ran++
                }
            }
        } catch (e: Exception) {
            if (!currentCoroutineContext().isActive) { // stopped by hand
                // It had turned on the light, and a step that was still to come would have put it out. Not everybody knows another way.
                val steps = prefix + a.actions.drop(start)
                fun light(part: List<Action>, not: Toggle) = flatten(part).any { it is Action.Flashlight && it.mode != not }
                if (light(a.actions.take(start) + steps.take(ran + 1), not = Toggle.OFF) && light(steps.drop(ran), not = Toggle.ON)) runCatching { Torch.set(ctx, Toggle.OFF) }
                val stopped = if (ran == 1) t("Stopped after 1 action") else t("Stopped after %d actions", ran)
                log(ctx, a, why, (listOf(stopped) + report.failures + report.notes).joinToString(" · "))
                throw e
            }
            Log.e(TAG, "run failed: ${a.title}", e)
            report.failures += e.reason
        }
        val failed = report.failures.isNotEmpty()
        val outcome = waiting ?: if (failed) null else if (ran == 1) t("Ran 1 action") else t("Ran %d actions", ran)
        val details = (report.failures + listOfNotNull(outcome) + report.notes).joinToString(" · ")
        val result = if (failed) t("Failed: %s", details) else details
        log(ctx, a, why, result)
        Log.i(TAG, "ran ${a.title}: $result")
        if (notify || (failed || tapped && report.leftOut) && !seen()) Notifications.ran(ctx, a, details, failed)
        return RunResult(details.takeIf { failed }, waits = waiting != null, notes = report.notes)
    }

    /** Bring alarms, geofences, the NFC listener, the background service, the icons and the tile in line with the saved automations. */
    fun sync(ctx: Context) {
        scope.launch {
            syncing.withLock {
                val all = ctx.app.repo.all()
                TimeOfDayTrigger.syncAlarms(ctx, all)
                ArriveLeaveTrigger.sync(ctx, all)
                NfcTrigger.sync(ctx, all)
                CalendarTrigger.sync(ctx, all)
                synchronized(this@Engine) { AutomationService.update(ctx, needed = running > 0 || all.any { it.waits }) }
                Outside.sync(ctx, all)
            }
            launchCatching { calendar(ctx, look = true) }
        }
    }

    /** One after the other, so that the last one goes by what is saved last. */
    private val syncing = Mutex()

    /** Record that a trigger fired but its condition wasn't met (e.g. Before I Commute away from home). */
    suspend fun logSkip(ctx: Context, a: Automation, why: String, result: String) = log(ctx, a, why, result)

    /** What ran gets its line, even if the run is stopped just now. */
    private suspend fun log(ctx: Context, a: Automation, why: String, result: String) = withContext(NonCancellable) {
        ctx.app.repo.addLog(
            RunLogRow(automationId = a.id, name = a.title, at = System.currentTimeMillis(), trigger = why, result = result)
        )
    }
}

/**
 * Menus waiting for a tap: token → (automation snapshot, index of the menu action, what started it). In memory only; the snapshot
 * also covers unsaved drafts run with Run Now. If Android kills the app meanwhile, a tap says so.
 */
object PendingMenus {
    private val pending = ConcurrentHashMap<Int, Triple<Automation, Int, Details>>()

    /** Not from 1 on: a menu from before the app was closed may still be there, and a tap on it must not answer someone else. */
    private val first = kotlin.random.Random.nextInt(1_000_000, 200_000_000) // times 10 it's a request code
    private val next = java.util.concurrent.atomic.AtomicInteger(first)

    /** Whether [token] was given out since the app was started. */
    fun knows(token: Int) = token in first until next.get()

    fun put(a: Automation, index: Int, details: Details = Details()): Int = next.getAndIncrement().also { pending[it] = Triple(a, index, details) }
    fun take(token: Int): Triple<Automation, Int, Details>? = pending.remove(token)

    /** Those of a deleted automation or of a draft that was thrown away. [held]: only those of runs that end with what started them. */
    fun drop(ctx: Context, id: Long, held: Boolean = false) = pending.filterValues { (a, _, details) -> a.id == id && (!held || details.holder != null) }.keys.forEach {
        if (take(it) != null) Notifications.cancelMenu(ctx, it)
    }

    /** The draft was saved as number [id]. */
    fun saved(id: Long) = pending.replaceAll { _, it -> if (it.first.id == 0L) it.copy(first = it.first.copy(id = id)) else it }
}

/** Launches [block], logging instead of crashing the service if it throws. */
fun CoroutineScope.launchCatching(start: CoroutineStart = CoroutineStart.DEFAULT, block: suspend () -> Unit) = launch(start = start) {
    try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(TAG, "event handling failed", e)
    }
}

/**
 * Runs [block] while keeping the receiver alive until it finishes: at once up to where it first waits, so that the first of two broadcasts is
 * also the first in the line, and the rest off the main thread.
 */
fun BroadcastReceiver.launchAsync(block: suspend () -> Unit) {
    val pending = goAsync()
    Engine.scope.launch(start = CoroutineStart.UNDISPATCHED) {
        try {
            block()
        } catch (e: Exception) {
            Log.e(TAG, "receiver failed", e)
        } finally {
            pending.finish()
        }
    }
}
