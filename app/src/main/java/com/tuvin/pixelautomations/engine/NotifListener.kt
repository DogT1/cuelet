package com.tuvin.pixelautomations.engine

import com.tuvin.pixelautomations.setup.t

import android.app.Notification
import android.app.Person
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.tuvin.pixelautomations.BuildConfig
import com.tuvin.pixelautomations.actions.Details
import com.tuvin.pixelautomations.actions.Replies
import com.tuvin.pixelautomations.app
import com.tuvin.pixelautomations.model.AlarmEvent
import com.tuvin.pixelautomations.model.Apps
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.SleepPhase
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.triggers.AlarmWatcher
import com.tuvin.pixelautomations.triggers.NoticeWatcher
import com.tuvin.pixelautomations.triggers.NotifInfo
import com.tuvin.pixelautomations.triggers.NotificationMatch
import com.tuvin.pixelautomations.triggers.SleepWatcher
import com.tuvin.pixelautomations.triggers.plain
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * Reads notifications for the notification-based iOS triggers (Email, Message, Alarm, Sleep, Transaction,
 * Sound Recognition) and for Notification. Only the apps those triggers use are looked at, for Notification only while an
 * automation that waits for them is on; text stays in memory and is never stored.
 */
class NotifListener : NotificationListenerService() {

    private val alarms = AlarmWatcher()
    private val sleep = SleepWatcher()
    private val notices = NoticeWatcher()

    /** What is snoozed, and the time it shows. */
    private val snoozed = HashMap<String, Long>()
    private val handler = Handler(Looper.getMainLooper())
    private val main = MainScope()

    /** The automations that wait for a notification. Kept at hand, so that the text of any other app's isn't even read. */
    private var waiting = emptyList<Automation>()

    override fun onCreate() {
        super.onCreate()
        main.launchCatching {
            app.repo.automations.map { all -> all.filter { it.enabled && it.trigger is Trigger.Notification } }.distinctUntilChanged().collect {
                waiting = it
                notices.begins(it, SystemClock.elapsedRealtime())
                knowWhatIsThere()
            }
        }
    }

    override fun onDestroy() {
        main.cancel()
        super.onDestroy()
    }

    /** Whether an automation waits for this app's notifications. Never for Cuelet's own, or it could start itself. */
    internal fun waitsFor(pkg: String) = pkg != packageName && waiting.any { a -> (a.trigger as Trigger.Notification).run { any || apps.any { it.pkg == pkg } } }

    private fun knowWhatIsThere() {
        runCatching { activeNotifications }.getOrNull()?.filter { waitsFor(it.packageName) }?.mapNotNull(::info)?.forEach { notices.there(it) }
    }

    override fun onListenerConnected() {
        knowWhatIsThere()
        // Prime with what's already showing so a restart doesn't re-fire "goes off" or "bedtime".
        runCatching { activeNotifications }.getOrNull()?.filter { it.packageName in watched }?.mapNotNull(::info)?.forEach { n ->
            alarms.posted(n, System.currentTimeMillis())
            sleep.posted(n)
        }
        Log.i(TAG, "notification listener connected")
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val waitedFor = waitsFor(sbn.packageName)
        if (!waitedFor && sbn.packageName !in watched) return
        val n = info(sbn) ?: return
        if (waitedFor) notice(sbn, n)
        if (sbn.packageName !in watched) return
        spy("posted", n)
        val now = System.currentTimeMillis()

        alarms.posted(n, now)?.let(::fireAlarm)
        sleep.posted(n)?.let(::fireSleep)
        val app = Apps.names[n.pkg] ?: n.pkg
        if (n.pkg in mailApps) {
            fire(t("Email (%s)", app), Details(n.asEmail(app))) { t -> t is Trigger.Email && NotificationMatch.email(t, n) }
        }
        if (n.pkg in chatApps) {
            fire(t("Message (%s)", app), Details(n.asMessage(app), Replies.of(sbn, app, n))) { t -> t is Trigger.Message && NotificationMatch.message(t, n) }
        }
        if (n.pkg == Apps.WALLET) fire(t("Wallet payment"), Details(n.asNotice())) { t -> t is Trigger.Transaction && NotificationMatch.transaction(t, n) }
        if (n.pkg == Apps.SOUND_NOTIFICATIONS) fire(t("Sound recognised"), Details(n.asNotice())) { t -> t is Trigger.SoundRecognition && NotificationMatch.sound(t, n) }
    }

    private fun notice(sbn: StatusBarNotification, n: NotifInfo) {
        // An app can take away what is snoozed, and nobody is told. Its next one shows another time.
        if (snoozed.remove(sbn.key)?.let { it != sbn.notification.`when` } == true) notices.another(n)
        val found = notices.posted(n, waiting, SystemClock.elapsedRealtime(), System.currentTimeMillis())
        if (found.start.isEmpty() && found.tooMany.isEmpty()) return
        val ctx = applicationContext
        val app = Apps.names[n.pkg] ?: AppWatchService.appName(ctx, n.pkg)
        val why = t("Notification (%s)", app)
        val details = Details(n.asMessage(app), Replies.of(sbn, app, n))
        Engine.scope.launchCatching {
            Engine.onEvent(ctx, why, details) { it.id in found.start }
            found.tooMany.forEach { Engine.logSkip(ctx, it, why, t("Not run: it already started %d times within a minute", NoticeWatcher.MOST)) }
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification, rankingMap: RankingMap?, reason: Int) {
        // These come back as they were: after Lockdown, a snooze, or an update of the app.
        if (reason != REASON_LOCKDOWN && reason != REASON_SNOOZED && reason != REASON_PACKAGE_CHANGED) notices.removed(sbn.key)
        if (reason == REASON_SNOOZED) snoozed[sbn.key] = sbn.notification.`when`
        super.onNotificationRemoved(sbn, rankingMap, reason)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (sbn.packageName !in watched) return
        val n = info(sbn) ?: return
        spy("removed", n)
        if (alarms.removed(n, System.currentTimeMillis())) {
            handler.postDelayed({ alarms.settle(System.currentTimeMillis())?.let(::fireAlarm) }, 4_500)
        }
        sleep.removed(n)?.let(::fireSleep)
    }

    private fun fireAlarm(e: AlarmEvent) {
        val why = when (e) {
            AlarmEvent.GOES_OFF -> t("Alarm went off")
            AlarmEvent.SNOOZED -> t("Alarm snoozed")
            AlarmEvent.STOPPED -> t("Alarm stopped")
        }
        fire(why) { t -> t is Trigger.Alarm && t.event == e }
    }

    private fun fireSleep(p: SleepPhase) =
        fire(t(if (p == SleepPhase.BEDTIME) "Bedtime began" else "Woke up")) { t -> t is Trigger.Sleep && t.phase == p }

    private fun fire(why: String, details: Details = Details(), matches: (Trigger) -> Boolean) {
        val ctx = applicationContext
        Engine.scope.launchCatching { Engine.onEvent(ctx, why, details) { a -> matches(a.trigger) } }
    }

    /** Debug builds: log channel/category/flags (never text) to calibrate [com.tuvin.pixelautomations.triggers.PixelSignals]. */
    private fun spy(what: String, n: NotifInfo) {
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "notif $what pkg=${n.pkg} channel=${n.channel} category=${n.category} ongoing=${n.ongoing} summary=${n.groupSummary}")
        }
    }

    companion object {
        private val mailApps = setOf(Apps.GMAIL, Apps.OUTLOOK, Apps.SAMSUNG_EMAIL)
        private val chatApps = setOf(Apps.MESSAGES, Apps.SAMSUNG_MESSAGES, Apps.WHATSAPP, Apps.TELEGRAM)
        private val watched = mailApps + chatApps + Apps.clockApps + Apps.wellbeingApps + setOf(Apps.WALLET, Apps.SOUND_NOTIFICATIONS)

        private const val YEAR_2001 = 1_000_000_000_000L

        /** Not only the flags: paused music and many downloads can be swiped away. */
        private fun lasts(sbn: StatusBarNotification): Boolean = sbn.notification.run {
            val style = extras.getString(Notification.EXTRA_TEMPLATE).orEmpty()
            sbn.isOngoing || flags and Notification.FLAG_FOREGROUND_SERVICE != 0 || category == Notification.CATEGORY_TRANSPORT || "Media" in style ||
                // Android 16's bar with stops on it is for deliveries and the like, and tells something new at each of them.
                "ProgressStyle" !in style && (
                    extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE) ||
                        extras.getInt(Notification.EXTRA_PROGRESS) < extras.getInt(Notification.EXTRA_PROGRESS_MAX)
                    )
        }

        /** Null if it can't be read: an app can put something into its notification that no other app knows. */
        fun info(sbn: StatusBarNotification): NotifInfo? = runCatching {
            val e = sbn.notification.extras
            val messages = e.getParcelableArray(Notification.EXTRA_MESSAGES, android.os.Parcelable::class.java).orEmpty().filterIsInstance<Bundle>()
            val last = messages.lastOrNull()
            val from = last?.getParcelable("sender_person", Person::class.java)
            val me = e.getParcelable(Notification.EXTRA_MESSAGING_PERSON, Person::class.java)
            NotifInfo(
                key = sbn.key,
                pkg = sbn.packageName,
                channel = sbn.notification.channelId,
                category = sbn.notification.category,
                title = e.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty(),
                text = (last?.getCharSequence("text") ?: e.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty(),
                bigText = e.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty(),
                bigTitle = e.getCharSequence(Notification.EXTRA_TITLE_BIG)?.toString().orEmpty(),
                lines = e.getCharSequenceArray(Notification.EXTRA_TEXT_LINES).orEmpty().joinToString("\n"),
                sender = last?.getCharSequence("sender")?.toString(),
                writers = (messages.mapNotNull { it.getCharSequence("sender")?.toString()?.plain() }.toSet() - me?.name?.toString()?.plain()).size,
                // Android's rule for these notifications: no sender means the user.
                own = last != null && if (from == null) last.getCharSequence("sender") == null
                else me != null && from.key == me.key && from.name?.toString() == me.name?.toString(),
                ongoing = sbn.isOngoing,
                groupSummary = sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0,
                lasting = lasts(sbn),
                sentAt = last?.getLong("time")?.takeIf { it > YEAR_2001 } ?: 0, // an app may put something else there
                older = messages.dropLast(1).map { NotifInfo.hashOf(sbn.key, it.getCharSequence("text")?.toString().orEmpty(), it.getLong("time")) }.toSet(),
                postedAt = sbn.postTime,
            )
        }.getOrNull()
    }
}
