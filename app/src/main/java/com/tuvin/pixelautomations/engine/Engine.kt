package com.tuvin.pixelautomations.engine

import com.tuvin.pixelautomations.setup.t

import android.content.BroadcastReceiver
import android.content.Context
import android.os.PowerManager
import android.util.Log
import com.tuvin.pixelautomations.actions.ActionRunner
import com.tuvin.pixelautomations.actions.CaptureService
import com.tuvin.pixelautomations.actions.RunReport
import com.tuvin.pixelautomations.actions.reason
import com.tuvin.pixelautomations.app
import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.RunLogRow
import com.tuvin.pixelautomations.model.RunMode
import com.tuvin.pixelautomations.setup.Permissions
import com.tuvin.pixelautomations.triggers.ArriveLeaveTrigger
import com.tuvin.pixelautomations.triggers.NfcTrigger
import com.tuvin.pixelautomations.triggers.TimeOfDayTrigger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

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

object Engine {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** A trigger fired for one known automation (e.g. its alarm). */
    suspend fun onTriggered(ctx: Context, id: Long, why: String) {
        val a = ctx.app.repo.get(id) ?: return
        if (a.enabled) fire(ctx, a, why)
    }

    /**
     * A system event happened; fire every enabled automation whose trigger [matches] it. [sender] carries the
     * phone number that triggered an SMS, so a "Send SMS" action can reply to it.
     */
    suspend fun onEvent(ctx: Context, why: String, sender: String? = null, matches: (Automation) -> Boolean) {
        ctx.app.repo.all().filter { it.enabled && matches(it) }.forEach { fire(ctx, it, why, sender) }
    }

    private suspend fun fire(ctx: Context, a: Automation, why: String, sender: String? = null) {
        Log.i(TAG, "trigger: ${a.title} ($why)")
        when (val d = RunRules.decide(a)) {
            RunRules.Decision.AskFirst -> {
                val result = try {
                    Notifications.askToRun(ctx, a, why)
                    t("Asked to run")
                } catch (e: Exception) {
                    t("Failed: %s", e.reason)
                }
                log(ctx, a, why, result)
            }
            is RunRules.Decision.RunNow -> launchRun(ctx) { run(ctx, a, why, d.notify, sender) }
        }
    }

    /**
     * Gives a run its own coroutine: a long one (a recording, a Wait) may not hold up the next automation, the next
     * alarm or the broadcast that started it. Keeps the phone awake meanwhile, for at most 10 minutes.
     */
    fun launchRun(ctx: Context, run: suspend () -> Unit) {
        val awake = ctx.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "cuelet:run")
        awake.acquire(10 * 60_000L)
        scope.launchCatching(run).invokeOnCompletion { awake.release() }
    }

    suspend fun run(ctx: Context, a: Automation, why: String, notify: Boolean, sender: String? = null, tapped: Boolean = false) =
        runFrom(ctx, a, 0, why, notify, sender = sender, tapped = tapped)

    /**
     * Runs [a]'s top-level actions from [start]. A Choose from Menu pauses the run: its notification's buttons
     * resume it through [MenuReceiver] with the chosen option's actions, then the actions after the menu.
     * [tapped]: someone just tapped Run and is waiting for it, so a failure shows a notification even without [notify].
     * The tap also opens the camera and microphone to the run.
     */
    suspend fun runFrom(
        ctx: Context, a: Automation, start: Int, why: String, notify: Boolean,
        prefix: List<Action> = emptyList(), sender: String? = null, tapped: Boolean = false,
    ) {
        val report = RunReport()
        var ran = 0
        var waiting: String? = null
        try {
            val captures = if (tapped) Permissions.captures(prefix + a.actions.drop(start), ctx.app.repo.all()) else emptySet()
            CaptureService.hold(ctx, captures.filter { Permissions.granted(ctx, it) }.toSet()) {
                prefix.forEach { ActionRunner.run(ctx, it, report, sender = sender); ran++ }
                for (i in start until a.actions.size) {
                    val action = a.actions[i]
                    if (action is Action.ChooseFromMenu) {
                        Notifications.menu(ctx, a, i, action, PendingMenus.put(a, i))
                        waiting = t("Waiting for a choice in “%s”", action.prompt.ifBlank { t("Choose") })
                        break
                    }
                    ActionRunner.run(ctx, action, report, sender = sender)
                    ran++
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "run failed: ${a.title}", e)
            report.failures += e.reason
        }
        val failed = report.failures.isNotEmpty()
        val outcome = waiting ?: if (failed) null else t("Ran %d action(s)", ran)
        val details = (report.failures + listOfNotNull(outcome) + report.notes).joinToString(" · ")
        val result = if (failed) t("Failed: %s", details) else details
        log(ctx, a, why, result)
        Log.i(TAG, "ran ${a.title}: $result")
        if (notify || (tapped && failed)) Notifications.ran(ctx, a, details, failed)
    }

    /** Bring alarms, geofences, the NFC listener and the background service in line with the saved automations. */
    fun sync(ctx: Context) {
        scope.launch {
            val all = ctx.app.repo.all()
            TimeOfDayTrigger.syncAlarms(ctx, all)
            ArriveLeaveTrigger.sync(ctx, all)
            NfcTrigger.sync(ctx, all)
            AutomationService.update(ctx, needed = all.any { it.enabled })
        }
    }

    /** Record that a trigger fired but its condition wasn't met (e.g. Before I Commute away from home). */
    suspend fun logSkip(ctx: Context, a: Automation, why: String, result: String) = log(ctx, a, why, result)

    private suspend fun log(ctx: Context, a: Automation, why: String, result: String) {
        ctx.app.repo.addLog(
            RunLogRow(automationId = a.id, name = a.title, at = System.currentTimeMillis(), trigger = why, result = result)
        )
    }
}

/**
 * Menus waiting for a tap: token → (automation snapshot, index of the menu action). In memory only; the snapshot
 * also covers unsaved drafts run with Run Now. If Android kills the app meanwhile, the tap is logged as expired.
 */
object PendingMenus {
    private val pending = java.util.concurrent.ConcurrentHashMap<Int, Pair<Automation, Int>>()
    private val next = java.util.concurrent.atomic.AtomicInteger(1)

    fun put(a: Automation, index: Int): Int = next.getAndIncrement().also { pending[it] = a to index }
    fun take(token: Int): Pair<Automation, Int>? = pending.remove(token)
}

/** Launches [block], logging instead of crashing the service if it throws. */
fun CoroutineScope.launchCatching(block: suspend () -> Unit) = launch {
    try {
        block()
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
