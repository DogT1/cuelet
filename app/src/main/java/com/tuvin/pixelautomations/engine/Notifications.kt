package com.tuvin.pixelautomations.engine

import com.tuvin.pixelautomations.setup.apart
import com.tuvin.pixelautomations.setup.t

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.tuvin.pixelautomations.MainActivity
import com.tuvin.pixelautomations.R
import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.actions.RingActivity
import com.tuvin.pixelautomations.model.Automation

object Notifications {
    const val SERVICE = "service"
    const val CONFIRM = "confirm"
    const val RAN = "ran"
    const val FROM_ACTIONS = "actions"
    private const val RINGING = "ringing"

    const val SERVICE_ID = 1
    const val CAPTURE_ID = 2
    private const val RINGING_ID = 3

    fun createChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannels(
            listOf(
                NotificationChannel(SERVICE, t("Watching for triggers"), NotificationManager.IMPORTANCE_MIN),
                NotificationChannel(CONFIRM, t("Run automation?"), NotificationManager.IMPORTANCE_HIGH),
                NotificationChannel(RAN, t("Automation ran"), NotificationManager.IMPORTANCE_DEFAULT),
                NotificationChannel(FROM_ACTIONS, t("Notifications from automations"), NotificationManager.IMPORTANCE_HIGH),
                // One of its own, so that it still shows the button when somebody has turned off or muted the others. The sound is the alarm's.
                NotificationChannel(RINGING, t("Ring Until Stopped"), NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null) },
            )
        )
    }

    /** Every notification has the app's symbol, in the app's blue. */
    fun builder(ctx: Context, channel: String): Notification.Builder =
        Notification.Builder(ctx, channel).setSmallIcon(R.drawable.ic_automation).setColor(0xFF007AFF.toInt())

    /** Shown while CaptureService grabs location/photo/audio (a foreground service must show something). */
    fun capture(ctx: Context): Notification =
        builder(ctx, SERVICE)
            .setContentTitle(t("Shortcut running"))
            .build()

    fun service(ctx: Context): Notification =
        builder(ctx, SERVICE)
            .setContentTitle(t("Active in the background"))
            .setContentIntent(openApp(ctx))
            .setOngoing(true)
            .build()

    /**
     * iOS "Run After Confirmation": tap the notification (or Run) to run. [replyTo]: who would get a reply. That changes with the
     * next message, so the question says it, and has a [number]. [says]: what stands under it, by default what started the run.
     * [hand]: a tap made it ask, and not its trigger.
     */
    fun askToRun(ctx: Context, a: Automation, why: String, replyTo: String?, number: Long, says: String = why, hand: Boolean = false) {
        val run = PendingIntent.getBroadcast(
            ctx, a.id.toInt(),
            Intent(ctx, ConfirmReceiver::class.java).putExtra(ConfirmReceiver.EXTRA_ID, a.id).putExtra(ConfirmReceiver.EXTRA_NUMBER, number)
                .putExtra(ConfirmReceiver.EXTRA_WHY, why).putExtra(ConfirmReceiver.EXTRA_HAND, hand),
            // A second tap does nothing, and neither does one on the question before, which names someone else.
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_ONE_SHOT,
        )
        val n = builder(ctx, CONFIRM)
            .setContentTitle(t("Run “%s”?", a.title))
            .setContentText(listOfNotNull(says, replyTo).joinToString(" · ") { apart(it) })
            .setContentIntent(run)
            .setDeleteIntent(
                PendingIntent.getBroadcast(
                    ctx, a.id.toInt(),
                    // An action of its own tells it from the one that runs.
                    Intent(ctx, ConfirmReceiver::class.java).setAction("dismissed").putExtra(ConfirmReceiver.EXTRA_ID, a.id)
                        .putExtra(ConfirmReceiver.EXTRA_NUMBER, number).putExtra(ConfirmReceiver.EXTRA_DISMISSED, true),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_CANCEL_CURRENT,
                ),
            )
            .addAction(Notification.Action.Builder(null, t("Run"), run).build())
            // ConfirmReceiver takes it away. Android would take away what is there by then, and that may be the next question.
            .build()
        show(ctx, confirmId(a.id), n)
    }

    /** Android silently drops what an app posts while its notifications, or this kind of them, are off. This throws. */
    fun show(ctx: Context, id: Int, n: Notification) {
        val nm = nm(ctx)
        check(nm.areNotificationsEnabled() && nm.getNotificationChannel(n.channelId)?.importance != NotificationManager.IMPORTANCE_NONE) {
            t("Notification not shown: turned off in Android's settings")
        }
        nm.notify(id, n)
    }

    fun cancelAsk(ctx: Context, id: Long) = nm(ctx).cancel(confirmId(id))

    /** iOS "Choose from Menu": one button per option (Android shows up to 3). [replyTo]: who would get a reply. */
    fun menu(ctx: Context, a: Automation, index: Int, menu: Action.ChooseFromMenu, token: Int, replyTo: String?) {
        val b = builder(ctx, CONFIRM)
            .setContentTitle(menu.prompt.ifBlank { a.title })
            .setContentText(listOfNotNull(a.title, replyTo).joinToString(" · ") { apart(it) })
            .setAutoCancel(true)
            // Swiped away, nothing is chosen, and what started the run is forgotten.
            .setDeleteIntent(
                PendingIntent.getBroadcast(
                    ctx, token * 10 + 9, Intent(ctx, MenuReceiver::class.java).putExtra(MenuReceiver.EXTRA_TOKEN, token),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )
        menu.options.take(3).forEachIndexed { option, o ->
            val pi = PendingIntent.getBroadcast(
                ctx, token * 10 + option,
                Intent(ctx, MenuReceiver::class.java)
                    .putExtra(MenuReceiver.EXTRA_TOKEN, token)
                    .putExtra(MenuReceiver.EXTRA_OPTION, option)
                    .putExtra(ConfirmReceiver.EXTRA_ID, a.id)
                    .putExtra(ConfirmReceiver.EXTRA_WHY, t("Chose “%s”", o.label)),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            b.addAction(Notification.Action.Builder(null, o.label, pi).build())
        }
        show(ctx, menuId(token), b.build())
    }

    fun cancelMenu(ctx: Context, token: Int) = nm(ctx).cancel(menuId(token))

    private fun menuId(token: Int) = 400_000 + token

    /** iOS "Notify When Run". Also shown when a run you tapped has [failed]. */
    fun ran(ctx: Context, a: Automation, details: String, failed: Boolean) {
        val n = builder(ctx, RAN)
            .setContentTitle(t(if (failed) "“%s” failed" else "Ran “%s”", a.title))
            .setContentText(details)
            .setStyle(Notification.BigTextStyle().bigText(details))
            .setContentIntent(openApp(ctx))
            .setAutoCancel(true)
            .build()
        nm(ctx).notify(ranId(a.id), n)
    }

    /** For as long as the phone rings. It ends with a tap on Stop, or when this is swiped away. While nobody uses the phone, Android opens the page instead. */
    fun ringing(ctx: Context, text: String) {
        val stop = PendingIntent.getBroadcast(ctx, 0, Intent(ctx, StopRinging::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val page = PendingIntent.getActivity(ctx, 0, Intent(ctx, RingActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = builder(ctx, RINGING)
            .setContentTitle(text)
            .setContentText(t("Tap Stop to end it"))
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setContentIntent(stop)
            .setDeleteIntent(stop)
            .setFullScreenIntent(page, true)
            .addAction(Notification.Action.Builder(null, t("Stop"), stop).build())
            .build()
        show(ctx, RINGING_ID, n)
    }

    fun cancelRinging(ctx: Context) = nm(ctx).cancel(RINGING_ID)

    private fun confirmId(id: Long) = 100_000 + id.toInt()
    private fun ranId(id: Long) = 200_000 + id.toInt()

    private fun nm(ctx: Context) = ctx.getSystemService(NotificationManager::class.java)

    /** Brings back the app as it was left, instead of a second one over it. */
    fun openApp(ctx: Context): PendingIntent = PendingIntent.getActivity(
        ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}
