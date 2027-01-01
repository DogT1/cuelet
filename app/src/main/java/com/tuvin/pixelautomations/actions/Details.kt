package com.tuvin.pixelautomations.actions

import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.BatteryManager
import android.os.Bundle
import android.os.SystemClock
import android.service.notification.StatusBarNotification
import com.tuvin.pixelautomations.model.Detail
import com.tuvin.pixelautomations.model.Into
import com.tuvin.pixelautomations.model.endOfHost
import com.tuvin.pixelautomations.setup.Clock
import com.tuvin.pixelautomations.setup.I18n
import com.tuvin.pixelautomations.setup.t
import com.tuvin.pixelautomations.triggers.CalendarTrigger
import com.tuvin.pixelautomations.triggers.NotifInfo
import com.tuvin.pixelautomations.triggers.Planned
import com.tuvin.pixelautomations.triggers.plain
import kotlinx.serialization.json.JsonPrimitive
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * What started a run, for its steps: a message and who sent it, for example. It is only kept in memory, until the run has
 * ended or the question before it is answered, and never gets into the run log. [reply]: the way back to the sender. [notice]: the
 * notification that started it, by Android's key, and [sentAt] the time of its message. [holder]: the automation that puts back afterwards what the steps change, see [Afterwards].
 * [event]: in the calendar. What is “tomorrow” when it asks may be today when somebody answers, so its times are put into words by the step.
 */
class Details(
    private val values: Map<Detail, String> = emptyMap(), val reply: ReplyTo? = null, val notice: String? = null, val holder: Long? = null, val sentAt: Long = 0,
    private val event: Planned? = null,
) {
    /** The same, with [others] where nothing is known yet. */
    fun orElse(others: Map<Detail, String>) = Details(others + values, reply, notice, holder, sentAt, event)

    fun heldBy(id: Long) = Details(values, reply, notice, id, sentAt, event)

    operator fun contains(detail: Detail) = detail in values

    /** Who gets the reply, if there is a way to send one. In a group that's all of it, and the title has its name. */
    val replyTo: String? get() = reply?.let { values[if (it.group == false) Detail.SENDER else Detail.TITLE] }?.ifBlank { null }

    /** [text] with its details filled in. One that isn't known, as after a tap on Run, stays as its name. */
    fun fill(ctx: Context, text: String, into: Into): String {
        val from = if (into == Into.ADDRESS) endOfHost(text) else 0
        return text.take(from) + Detail.marks.replace(text.drop(from)) { mark ->
            val value = value(ctx, Detail.of(mark.value))
            when (into) {
                Into.TEXT -> value
                Into.ADDRESS, Into.FORM -> Uri.encode(value)
                // Outside of quotation marks it brings its own, or a message could add fields.
                Into.JSON -> JsonPrimitive(value).toString().let { if (inQuotes(text.take(mark.range.first))) it.substring(1, it.length - 1) else it }
            }
        }
    }

    private fun inQuotes(before: String) = before.replace(escaped, "").count { it == '"' } % 2 == 1

    private fun value(ctx: Context, detail: Detail): String = when (detail) {
        Detail.TIME -> LocalTime.now().let { Clock.text(it.hour, it.minute) }
        Detail.DATE -> LocalDate.now().format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(I18n.locale))
        Detail.BATTERY -> "${ctx.getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)}%"
        Detail.NEXT_EVENT -> CalendarTrigger.next(ctx).cut()
        else -> (event?.details()?.get(detail) ?: values[detail])?.cut() ?: detail.shown
    }

    private fun String.cut() = if (codePointCount(0, length) > MOST) substring(0, offsetByCodePoints(0, MOST)) + "…" else this

    private companion object {
        /** Someone else's text may become a text message, which is paid by its length, or be spoken. */
        const val MOST = 1_000
        val escaped = Regex("\\\\.")
    }
}

/** The reply button in a message's notification. [chat]: hash codes of what the conversation can be told by. [group]: null if the app doesn't say. */
class ReplyTo(val app: String, val chat: Set<Int>, val group: Boolean?, val button: PendingIntent, val fields: Array<RemoteInput>)

/** For the Reply step: the chat app sends the answer itself, as if it was typed in its notification. */
object Replies {
    /** Two phones that answer each other by themselves would never stop. */
    private const val PAUSE = 5 * 60_000L
    private val answered = HashMap<Int, Long>()

    /** Some apps count a chat's messages behind its name. In Hebrew, two of them may be a word. */
    private val count = Regex("\\s*\\([^()]*(\\d|הודעות)[^()]*\\)$")

    /** [info]: what the notification [sbn] says. */
    fun of(sbn: StatusBarNotification, app: String, info: NotifInfo): ReplyTo? {
        val n = sbn.notification
        val e = n.extras
        val action = runCatching { // an app can put something unreadable there
            (n.actions.orEmpty().toList() + Notification.WearableExtender(n).actions).firstOrNull { a ->
                // One that opens a page, or that nothing can be added to, can't take a text.
                a.remoteInputs.orEmpty().any { it.allowFreeFormInput } && a.actionIntent?.let { !it.isActivity && !it.isImmutable } == true
            }
        }.getOrNull() ?: return null
        val title = e.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString().orEmpty().plain()
        val name = title.replace(count, "")
        val group = when {
            // Not every app says so of a channel. In a chat with one person nobody else writes, and its name, if it has one, is that person's.
            e.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION) || info.writers > 1 -> true
            title.isNotEmpty() -> info.sender?.plain() !in listOf(title, name)
            else -> if (info.sender != null) false else null
        }
        // Some apps post every message as a new notification. If they don't number the chat either, it goes by its name, too, or by who wrote.
        val chat = n.shortcutId?.let { listOf(it) } ?: listOf(sbn.key, name.ifEmpty { (info.sender ?: info.title).plain() }).filter { it.isNotEmpty() }
        return ReplyTo(app, chat.map { "${sbn.packageName} $it".hashCode() }.toSet(), group, action.actionIntent, action.remoteInputs)
    }

    /** Hands [text] to the chat app and tells the [report] what became of it. Whether it is delivered, only that app knows. */
    fun send(ctx: Context, to: ReplyTo, text: String, groups: Boolean, report: RunReport) {
        if (!groups && to.group != false) {
            return report.leaveOut(t(if (to.group == true) "Not replied: it came from a group" else "Not replied: the app doesn't say whether it came from a group"))
        }
        val now = SystemClock.elapsedRealtime()
        synchronized(answered) {
            answered.values.removeAll { now - it >= PAUSE }
            if (to.chat.any { it in answered }) return report.leaveOut(t("Not replied: this chat got a reply less than 5 minutes ago"))
            to.chat.forEach { answered[it] = now }
        }
        val answer = Intent()
        RemoteInput.addResultsToIntent(to.fields, answer, Bundle().apply { to.fields.forEach { putCharSequence(it.resultKey, text) } })
        RemoteInput.setResultsSource(answer, RemoteInput.SOURCE_FREE_FORM_INPUT)
        try {
            to.button.send(ctx, 0, answer)
        } catch (e: PendingIntent.CanceledException) {
            synchronized(answered) { answered -= to.chat }
            error(t("Not replied: the message's notification is gone"))
        }
        report.notes += t("Reply handed to %s", to.app)
    }
}
