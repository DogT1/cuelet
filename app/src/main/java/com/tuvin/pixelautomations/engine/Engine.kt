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
import com.tuvin.pixelautomations.actions.CaptureService
import com.tuvin.pixelautomations.actions.Details
import com.tuvin.pixelautomations.actions.RunReport
import com.tuvin.pixelautomations.actions.reason
import com.tuvin.pixelautomations.app
import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.Detail
import com.tuvin.pixelautomations.model.RunLogRow
import com.tuvin.pixelautomations.model.RunMode
import com.tuvin.pixelautomations.model.everyStep
import com.tuvin.pixelautomations.model.known
import com.tuvin.pixelautomations.setup.Permissions
import com.tuvin.pixelautomations.triggers.ArriveLeaveTrigger
import com.tuvin.pixelautomations.triggers.NfcTrigger
import com.tuvin.pixelautomations.triggers.TimeOfDayTrigger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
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

    /** A trigger fired for one known automation (e.g. its alarm). [details]: what its steps may use of it. */
    suspend fun onTriggered(ctx: Context, id: Long, why: String, details: Details = Details()) {
        val a = ctx.app.repo.get(id) ?: return
        if (a.enabled) fire(ctx, a, why, details)
    }

    /** A system event happened; fire every enabled automation whose trigger [matches] it. [details]: what its steps may use of it. */
    suspend fun onEvent(ctx: Context, why: String, details: Details = Details(), matches: (Automation) -> Boolean) {
        ctx.app.repo.all().filter { it.enabled && matches(it) }.forEach { fire(ctx, it, why, details) }
    }

    /** A question that is there, and what started the automation that asks. A tap on another one has another [number]. */
    class Asked(val number: Long, val details: Details)

    /** By the ids of the automations. */
    val asked = ConcurrentHashMap<Long, Asked>()
    private var questions = 0L

    /** Who would get the reply, if a step of [a] may send one there. */
    private suspend fun replyTo(ctx: Context, a: Automation, details: Details) =
        details.replyTo?.takeIf { everyStep(a.actions, ctx.app.repo.all()).any { it is Action.Reply && (it.groups || details.reply?.group == false) } }

    private suspend fun fire(ctx: Context, a: Automation, why: String, details: Details) {
        Log.i(TAG, "trigger: ${a.title} ($why)")
        when (val d = RunRules.decide(a)) {
            RunRules.Decision.AskFirst -> {
                val result = try {
                    val replyTo = replyTo(ctx, a, details)
                    synchronized(asked) { // of two messages at once, the question must name the one that gets the reply
                        asked[a.id] = Asked(++questions, details.orElse(mapOf(Detail.REASON to why)))
                        Notifications.askToRun(ctx, a, why, replyTo, questions)
                    }
                    t("Asked to run")
                } catch (e: Exception) {
                    asked -= a.id
                    t("Failed: %s", e.reason)
                }
                log(ctx, a, why, result)
            }
            is RunRules.Decision.RunNow -> launchRun(ctx, a.id) { run(ctx, a, why, d.notify, details) }
        }
    }

    /**
     * Gives a run its own coroutine: a long one (a recording, a Wait) may not hold up the next automation, the next
     * alarm or the broadcast that started it. Keeps the phone awake meanwhile, for at most 10 minutes, and the background
     * service, or Android would freeze the run soon after the app is left. [id]: its automation's, for [stop]. A run that comes
     * to its end by itself tells [done] the id it has by then.
     */
    fun launchRun(ctx: Context, id: Long, done: (Long) -> Unit = {}, run: suspend () -> Unit): Job {
        val awake = ctx.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "cuelet:run")
        awake.acquire(10 * 60_000L)
        synchronized(this) {
            running++
            AutomationService.update(ctx, needed = true)
        }
        begins(id)
        return scope.launchCatching(run).also { job ->
            synchronized(this) { going += job to id }
            job.invokeOnCompletion {
                awake.release()
                synchronized(this) { going[job].also { going -= job } }?.let(done)
                ended(ctx)
            }
        }
    }

    /** The runs that weren't stopped, whatever started them, with their automations' ids. A draft that was never saved has the id 0. */
    private var going by mutableStateOf(emptyMap<Job, Long>())

    /** Told whenever a run of that automation begins, whatever starts it. */
    var begins: (id: Long) -> Unit = {}

    /** The automations that are running, also those that were started before the app was closed and opened again. */
    val runs: Set<Long> get() = going.values.toSet()

    /**
     * Ends all of an automation's runs: the step they are at is cut off, and those after it don't start. One that waits for a
     * choice from a menu doesn't go on either.
     */
    fun stop(ctx: Context, id: Long) {
        val jobs = synchronized(this) { going.filterValues { it == id }.keys.also { going -= it } }
        jobs.forEach { it.cancel() }
        PendingMenus.drop(ctx, id)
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

    suspend fun run(
        ctx: Context, a: Automation, why: String, notify: Boolean, details: Details = Details(), tapped: Boolean = false, seen: () -> Boolean = { false },
    ): RunResult = runFrom(ctx, a, 0, why, notify, details = details, tapped = tapped, seen = seen)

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

    /** Bring alarms, geofences, the NFC listener and the background service in line with the saved automations. */
    fun sync(ctx: Context) {
        scope.launch {
            syncing.withLock {
                val all = ctx.app.repo.all()
                TimeOfDayTrigger.syncAlarms(ctx, all)
                ArriveLeaveTrigger.sync(ctx, all)
                NfcTrigger.sync(ctx, all)
                synchronized(this@Engine) { AutomationService.update(ctx, needed = running > 0 || all.any { it.waits }) }
            }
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

    /** Those of a deleted automation or of a draft that was thrown away. */
    fun drop(ctx: Context, id: Long) = pending.filterValues { it.first.id == id }.keys.forEach { if (take(it) != null) Notifications.cancelMenu(ctx, it) }

    /** The draft was saved as number [id]. */
    fun saved(id: Long) = pending.replaceAll { _, it -> if (it.first.id == 0L) it.copy(first = it.first.copy(id = id)) else it }
}

/** Launches [block], logging instead of crashing the service if it throws. */
fun CoroutineScope.launchCatching(block: suspend () -> Unit) = launch {
    try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(TAG, "event handling failed", e)
    }
}

/** Runs [block] off the main thread while keeping the receiver alive until it finishes. */
fun BroadcastReceiver.launchAsync(block: suspend () -> Unit) {
    val pending = goAsync()
    Engine.scope.launch {
        try {
            block()
        } catch (e: Exception) {
            Log.e(TAG, "receiver failed", e)
        } finally {
            pending.finish()
        }
    }
}
