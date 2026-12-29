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
import kotlinx.serialization.json.JsonPrimitive
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * What started a run, for its steps: a message and who sent it, for example. It is only kept in memory, until the run has
 * ended or the question before it is answered, and never gets into the run log. [reply]: the way back to the sender.
 */
class Details(private val values: Map<Detail, String> = emptyMap(), val reply: ReplyTo? = null) {
    /** The same, with [others] where nothing is known yet. */
    fun orElse(others: Map<Detail, String>) = Details(others + values, reply)

    operator fun contains(detail: Detail) = detail in values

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
        else -> values[detail]?.let { if (it.codePointCount(0, it.length) > MOST) it.substring(0, it.offsetByCodePoints(0, MOST)) + "…" else it } ?: detail.shown
    }

    private companion object {
        /** Someone else's text may become a text message, which is paid by its length, or be spoken. */
        const val MOST = 1_000
        val escaped = Regex("\\\\.")
    }
}

/** The reply button in a message's notification. [chat] tells one conversation from another. */
class ReplyTo(val app: String, val chat: String, val group: Boolean, val button: PendingIntent, val fields: Array<RemoteInput>)

/** For the Reply step: the chat app sends the answer itself, as if it was typed in its notification. */
object Replies {
    /** Two phones that answer each other by themselves would never stop. */
    private const val PAUSE = 5 * 60_000L
    private val answered = HashMap<String, Long>()

    fun of(sbn: StatusBarNotification, app: String): ReplyTo? {
        val n = sbn.notification
        val e = n.extras
        val action = (n.actions.orEmpty().toList() + Notification.WearableExtender(n).actions).firstOrNull { a ->
            // One that opens a page, or that nothing can be added to, can't take a text.
            a.remoteInputs.orEmpty().any { it.allowFreeFormInput } && a.actionIntent?.let { !it.isActivity && !it.isImmutable } == true
        } ?: return null
        val group = if (e.containsKey(Notification.EXTRA_IS_GROUP_CONVERSATION)) e.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION)
        else !e.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE).isNullOrBlank()
        return ReplyTo(app, "${sbn.packageName} ${n.shortcutId ?: sbn.key}", group, action.actionIntent, action.remoteInputs)
    }

    /** Hands [text] to the chat app and says what became of it. Whether it is delivered, only that app knows. */
    fun send(ctx: Context, to: ReplyTo, text: String, groups: Boolean): String {
        if (to.group && !groups) return t("Not replied: it came from a group")
        val now = SystemClock.elapsedRealtime()
        synchronized(answered) {
            answered.values.removeAll { now - it >= PAUSE }
            if (to.chat in answered) return t("Not replied: this chat got a reply less than 5 minutes ago")
            answered[to.chat] = now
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
        return t("Reply handed to %s", to.app)
    }
}
