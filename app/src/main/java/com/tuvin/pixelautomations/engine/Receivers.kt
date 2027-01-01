package com.tuvin.pixelautomations.engine

import com.tuvin.pixelautomations.setup.t

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.tuvin.pixelautomations.actions.Details
import com.tuvin.pixelautomations.actions.Ringing
import com.tuvin.pixelautomations.app
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.model.needsItsStart
import com.tuvin.pixelautomations.triggers.ArriveLeaveTrigger
import com.tuvin.pixelautomations.triggers.CalendarTrigger
import com.tuvin.pixelautomations.triggers.CommuteTrigger
import com.tuvin.pixelautomations.triggers.Locations
import com.tuvin.pixelautomations.triggers.TimeOfDayTrigger
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import java.time.LocalTime

/**
 * A time-based alarm went off (Time of Day, Regular Interval or Before I Commute): fire, then schedule the next one. Or it is the end of one ([END]),
 * or time for a look at the [CALENDAR].
 */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action == END) return launchAsync { Engine.timeIsUp(ctx) }
        if (intent.action == CALENDAR) return launchAsync {
            if (ctx.app.repo.all().any { it.waits }) AutomationService.bringBack(ctx)
            Engine.calendar(ctx)
        }
        val id = intent.getLongExtra(EXTRA_ID, 0)
        launchAsync {
            val a = ctx.app.repo.get(id) ?: return@launchAsync
            if (a.enabled) AutomationService.bringBack(ctx)
            when (val trig = a.trigger) {
                is Trigger.BeforeCommute -> {
                    val here = Locations.current(ctx)
                    if (CommuteTrigger.isAt(trig.origin, here)) {
                        Engine.onTriggered(ctx, id, t("Before commute to %s", trig.destination.label))
                    } else {
                        Engine.logSkip(ctx, a, t("Before commute"), t("Skipped: not at %s", trig.origin.label))
                    }
                }
                is Trigger.TimeOfDay -> Engine.onTriggered(ctx, id, t(if (trig.solar == null) "Time of Day" else if (trig.solar == com.tuvin.pixelautomations.model.SolarEvent.SUNRISE) "Sunrise" else "Sunset"))
                is Trigger.Every -> Engine.onTriggered(ctx, id, t("Regular Interval"))
                else -> {}
            }
            // By now it may have turned itself off.
            ctx.app.repo.get(id)?.let { if (it.enabled) TimeOfDayTrigger.schedule(ctx, it) }
        }
    }

    companion object {
        const val EXTRA_ID = "id"
        const val END = "end"
        const val CALENDAR = "calendar"
    }
}

/** Play Services reports entering or leaving a geofence (iOS Arrive / Leave). */
class GeofenceReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val event = GeofencingEvent.fromIntent(intent) ?: return
        if (event.hasError()) {
            Log.w(TAG, "geofence error ${event.errorCode}")
            return
        }
        val entered = event.geofenceTransition == Geofence.GEOFENCE_TRANSITION_ENTER
        val ids = event.triggeringGeofences.orEmpty().mapNotNull { ArriveLeaveTrigger.automationId(it.requestId) }
        val now = LocalTime.now()
        launchAsync {
            fun place(trigger: Trigger) = (trigger as? Trigger.Arrive)?.place ?: (trigger as Trigger.Leave).place
            Engine.onEvent(ctx, { a -> t(if (entered) "Arrived at %s" else "Left %s", place(a.trigger).label) }) { a ->
                a.id in ids && ArriveLeaveTrigger.matches(a.trigger, entered, now.hour * 60 + now.minute)
            }
            if (ctx.app.repo.all().any { it.enabled && it.id in ids }) AutomationService.bringBack(ctx)
        }
    }
}

/** The user tapped Run on a "Run After Confirmation" notification. */
class ConfirmReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val id = intent.getLongExtra(EXTRA_ID, 0)
        val why = intent.getStringExtra(EXTRA_WHY) ?: t("Confirmed")
        val details = synchronized(Engine.asked) {
            val there = Engine.asked[id]
            // Meanwhile the next question has taken the place of this one. After a restart none is known.
            if (there != null && there.number != intent.getLongExtra(EXTRA_NUMBER, 0)) return
            Engine.asked -= id
            Notifications.cancelAsk(ctx, id)
            there?.details
        }
        if (intent.getBooleanExtra(EXTRA_DISMISSED, false)) return
        launchAsync {
            // A tap on its icon or on the tile made it ask, not its trigger.
            if (intent.getBooleanExtra(EXTRA_HAND, false)) ctx.app.repo.get(id)?.let { a ->
                Engine.launchRun(ctx, id) { Engine.run(ctx, a, t("%s (confirmed)", why), notify = false, tapped = true) }
            } else Engine.inOrder {
                val saved = ctx.app.repo.get(id) ?: return@inOrder
                if (details == null && saved.needsItsStart(ctx.app.repo.all())) return@inOrder forgotten(ctx, saved, why)
                for (one in details ?: listOf(Details())) {
                    // What it asked about may be over since a moment ago. If the question is older than the wish to put things back, nobody knows that yet.
                    val a = Engine.starts(ctx, saved, anew = details != null && one.holder == null) ?: return@inOrder
                    Engine.begin(ctx, a, t("%s (confirmed)", why), notify = false, one, tapped = true)
                }
            }
        }
    }

    companion object {
        const val EXTRA_ID = "id"
        const val EXTRA_NUMBER = "number"
        const val EXTRA_WHY = "why"
        const val EXTRA_HAND = "hand"
        const val EXTRA_DISMISSED = "dismissed"
    }
}

/** Whoever tapped waits for something to happen, but what started the run was only in memory. */
private suspend fun forgotten(ctx: Context, a: Automation, why: String) {
    val gone = t("Not run: what started it was forgotten, because Android closed Cuelet meanwhile")
    Engine.logSkip(ctx, a, why, gone)
    Notifications.ran(ctx, a, gone, failed = true)
}

/** A Choose from Menu button: run the chosen option's actions, then the rest of the automation. */
class MenuReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val token = intent.getIntExtra(EXTRA_TOKEN, -1)
        val option = intent.getIntExtra(EXTRA_OPTION, -1)
        Notifications.cancelMenu(ctx, token)
        val (a, index, details) = PendingMenus.take(token) ?: run {
            // Not for a second tap, nor for a swipe.
            if (option >= 0 && !PendingMenus.knows(token)) launchAsync {
                ctx.app.repo.get(intent.getLongExtra(ConfirmReceiver.EXTRA_ID, 0))?.let { forgotten(ctx, it, intent.getStringExtra(ConfirmReceiver.EXTRA_WHY).orEmpty()) }
            }
            return
        }
        val menu = a.actions.getOrNull(index) as? com.tuvin.pixelautomations.model.Action.ChooseFromMenu ?: return
        val chosen = menu.options.getOrNull(option) ?: return
        Engine.launchRun(ctx, a.id, held = details.holder != null) {
            Engine.runFrom(ctx, a, index + 1, t("Chose “%s”", chosen.label), notify = false, prefix = chosen.actions, details = details, tapped = true)
        }
    }

    companion object {
        const val EXTRA_TOKEN = "token"
        const val EXTRA_OPTION = "option"
    }
}

/** The user tapped Stop on the notification of a phone that rings, or swiped it away. */
class StopRinging : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        Ringing.stop()
        Notifications.cancelRinging(ctx) // nobody else would, if Android closed Cuelet meanwhile
    }
}

/** Something in the phone's calendars has changed. See [CalendarTrigger.sync]. */
class CalendarReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) = CalendarTrigger.changed(ctx)
}

/** Reboot, app update or clock change: re-arm alarms, geofences and the service. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        Engine.sync(ctx)
    }
}
