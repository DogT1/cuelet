package com.tuvin.pixelautomations.triggers

import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.model.AlarmEvent
import com.tuvin.pixelautomations.model.Apps
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.CallEvent
import com.tuvin.pixelautomations.model.Detail
import com.tuvin.pixelautomations.model.SleepPhase
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.model.flatten

/**
 * The parts of a notification the triggers look at. Built by the listener and kept only in memory: its text is matched
 * against the user's automations, and dropped unless one of them runs, whose steps may use it.
 */
data class NotifInfo(
    val key: String,
    val pkg: String,
    val channel: String? = null,
    val category: String? = null,
    val title: String = "",
    val text: String = "",
    val bigText: String = "",
    /** What only shows when it is opened: another title, and the lines of a list. */
    val bigTitle: String = "",
    val lines: String = "",
    /** Sender of the newest message, for chat apps using MessagingStyle. */
    val sender: String? = null,
    /** Who calls, if its app says it apart from the title. */
    val caller: String? = null,
    /** How many people wrote the messages in it, without oneself. */
    val writers: Int = 0,
    /** The newest message is one's own: a chat app shows the answer there, too. */
    val own: Boolean = false,
    val ongoing: Boolean = false,
    val groupSummary: Boolean = false,
    /** It shows that something goes on, such as music, a route or a download, and doesn't tell anything new. */
    val lasting: Boolean = false,
    /** When the newest message was sent, or a mail that Gmail shows. 0 if it doesn't say. */
    val sentAt: Long = 0,
    /** What Telegram calls the newest message. It corrects its time and text later, but not this. */
    val id: String? = null,
    /** Nothing but a time tells which message is the newest, and that may change: Android hides it, or it is from a secret chat in Telegram. */
    val vague: Boolean = false,
    /** The messages above it, as [hashOf] tells them. */
    val older: Set<Int> = emptySet(),
    /** When the app posted it. */
    val postedAt: Long = 0,
) {
    val allText: String get() = listOf(title, text, bigText).joinToString("\n")
    private val words: String get() = if (sender != null) text else bigText.ifBlank { lines }.ifBlank { text }

    // What the steps may use of it. [app]: its name.
    /** For Notification, too: its steps may have been written for the Message trigger, and would say “[Sender]”. */
    fun asMessage(app: String) = mapOf(
        Detail.SENDER to (sender ?: title), Detail.MESSAGE to words, Detail.TITLE to title, Detail.TEXT to words, Detail.APP to app,
    )
    fun asEmail(app: String) = mapOf(Detail.SENDER to title, Detail.SUBJECT to text.substringBefore('\n'), Detail.APP to app)
    fun asCall(app: String, missed: Boolean) =
        mapOf(Detail.CALLER to (caller ?: sender ?: if (missed && pkg in Apps.callerBelow) text else title).plain(), Detail.APP to app)
    fun asNotice() = mapOf(Detail.NOTICE to listOf(title, bigText.ifBlank { text }).filter { it.isNotBlank() }.joinToString(": "))

    companion object {
        /** The channels of missed calls in the phone apps of Google and of Android, and in Android itself. */
        val MISSED_CALLS = setOf("phone_missed_call", "TelecomMissedCalls")

        /** Tells a message in a chat from all others, without keeping it. */
        fun hashOf(key: String, text: String, sentAt: Long, sender: String?) = listOf(key, text, sentAt, sender).hashCode()
    }
}

/** As it reads: without the marks for the direction of writing, which can't be seen, and with one kind of space. */
fun String.plain(): String = replace(marks, "").replace(spaces, " ").trim()
private val marks = Regex("[\\u061C\\u200E\\u200F\\u202A-\\u202E\\u2066-\\u2069]")
private val spaces = Regex("[ \\t\\u00A0\\u202F]+")

/**
 * How a phone's own apps mark the notifications we watch, matched by channel ID or category so it works
 * whatever language the phone is in. Google signals calibrated on a Pixel 10 Pro XL (Android 17 beta,
 * see development/stage4-results.md); Samsung One UI signals added per-package alongside them.
 */
object PixelSignals {
    /**
     * A ringing alarm. Google Clock marks it channel "Firing" + category "alarm"; Samsung Clock posts a
     * non-ongoing category "alarm" notification. Both exclude the persistent "upcoming alarm" notice.
     */
    fun isAlarmFiring(n: NotifInfo) = !n.groupSummary && !n.ongoing && (
        (n.pkg == Apps.CLOCK && n.channel == "Firing" && n.category == "alarm") ||
            (n.pkg == Apps.SAMSUNG_CLOCK && n.category == "alarm")
    )

    /** The "snoozed" notice that follows a snooze (Google: channel "Snoozed Alarms v2"; Samsung: a snooze channel). */
    fun isSnoozeNotice(n: NotifInfo) = !n.groupSummary && (
        (n.pkg == Apps.CLOCK && n.channel?.startsWith("Snoozed Alarms") == true) ||
            (n.pkg == Apps.SAMSUNG_CLOCK && n.channel?.contains("snooze", ignoreCase = true) == true)
    )

    /** The ongoing "Bedtime mode is on" notification (Google Digital Wellbeing or Samsung's). */
    fun isBedtime(n: NotifInfo) = n.pkg in Apps.wellbeingApps &&
        (n.channel?.contains("bedtime", ignoreCase = true) == true || n.channel?.contains("sleep", ignoreCase = true) == true)
}

object NotificationMatch {
    /** Whether [t] waits for what this app shows. */
    fun waits(t: Trigger, pkg: String) = when (t) {
        is Trigger.Email -> pkg in t.apps
        is Trigger.Message -> pkg in t.apps
        is Trigger.Notification -> t.any || t.apps.any { it.pkg == pkg }
        else -> false
    }

    fun matches(t: Trigger, n: NotifInfo) = when (t) {
        is Trigger.Email -> email(t, n)
        is Trigger.Message -> message(t, n)
        is Trigger.Notification -> notification(t, n)
        else -> false
    }

    private fun containsAny(haystack: String, needles: List<String>): Boolean {
        val text = haystack.plain()
        return needles.map { it.plain() }.any { it.isNotEmpty() && text.contains(it, ignoreCase = true) }
    }

    fun email(t: Trigger.Email, n: NotifInfo): Boolean {
        if (n.pkg !in t.apps || n.lasting || n.groupSummary) return false
        // Gmail marks every mail as one, not that something was sent. Outlook shows dates in the calendar, too.
        if (n.category == "event" || n.pkg == Apps.GMAIL && n.category != "email") return false
        // Mail apps put the sender in the title and the subject in the first text line.
        val senderOk = t.senders.isEmpty() || containsAny(n.title, t.senders)
        val subjectOk = t.subjectContains.isBlank() || containsAny(n.text + "\n" + n.bigText, listOf(t.subjectContains))
        return senderOk && subjectOk
    }

    fun message(t: Trigger.Message, n: NotifInfo): Boolean {
        // WhatsApp shows a download anew several times a second, and doesn't say that it goes on.
        if (n.pkg !in t.apps || n.lasting || n.groupSummary || n.own || n.category == "progress" || n.category == "service") return false
        val from = n.sender ?: n.title
        val senderOk = t.senders.isEmpty() || containsAny(from, t.senders)
        val textOk = t.contains.isBlank() || containsAny(n.text + "\n" + n.bigText, listOf(t.contains))
        return senderOk && textOk
    }

    fun notification(t: Trigger.Notification, n: NotifInfo): Boolean {
        if (n.lasting || n.groupSummary || n.own) return false
        if (if (t.any) t.contains.isBlank() else t.apps.none { it.pkg == n.pkg }) return false
        return t.contains.isBlank() || containsAny(listOf(n.allText, n.bigTitle, n.lines).joinToString("\n"), listOf(t.contains))
    }

    fun call(t: Trigger.Call, event: CallEvent, n: NotifInfo): Boolean {
        val shown = listOfNotNull(n.caller, n.sender, n.title, n.text)
        return t.event == event && (t.callers.isEmpty() || t.callers.any { who -> shown.any { it.names(who) || sameNumber(who, it) } })
    }

    /** Only as whole words. The phone app's own ones are there too, and “Al” is in “Incoming call”. */
    private fun String.names(who: String): Boolean {
        val name = who.plain().ifEmpty { return false }
        return Regex("(?<![\\p{L}\\p{N}])${Regex.escape(name)}(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE).containsMatchIn(plain())
    }

    /** A number is written in many ways: with its country or without, and with all kinds of dashes. Its last eight digits are enough. */
    private fun sameNumber(typed: String, shown: String): Boolean {
        val wanted = typed.filter(Char::isDigit).takeLast(8)
        return wanted.length >= 5 && typed.none(Char::isLetter) && shown.filter(Char::isDigit).endsWith(wanted)
    }

    fun transaction(t: Trigger.Transaction, n: NotifInfo): Boolean =
        n.pkg == Apps.WALLET && !n.groupSummary && (t.merchantContains.isBlank() || containsAny(n.allText, listOf(t.merchantContains)))

    fun sound(t: Trigger.SoundRecognition, n: NotifInfo): Boolean =
        n.pkg == Apps.SOUND_NOTIFICATIONS && !n.groupSummary && (t.sounds.isEmpty() || containsAny(n.allText, t.sounds))
}

/**
 * Which automations a notification, a message or a mail starts. Apps show the same one again and again, some with a text that
 * keeps changing: it only counts with a new text, and starts the same automation at most once a minute. One that waits for
 * messages or mails starts with each of them. Remembers no texts, only their hash codes. [knownBefore]: until when, by the clock,
 * messages were known before a restart. After that, apps show again what is still unread.
 */
class NoticeWatcher(private val knownBefore: Long = 0) {
    /** The ids of the automations to start, and those that start too often. The latter are told once. */
    class Found(val start: Set<Long> = emptySet(), val tooMany: List<Automation> = emptyList())

    /** Until when they are known now, for the next start. */
    var known = knownBefore
        private set

    /** What a notification said last: its text, each line of its list, and which message was its newest. */
    private class Said(val what: Int, val lines: List<Int>, val postedAt: Long, val lasting: Boolean, val sentAt: Long, val vague: Boolean, val moment: Int)

    private val said = HashMap<String, Said>()

    /** All messages that say when they were sent. The newest may be deleted, and an unread one that was swiped away is shown again with the next one. */
    private val messages = HashSet<Int>()

    /** Which message of a moment in a chat was one for which automation. Another one of that moment is the same, corrected or deleted. */
    private val moments = HashMap<Pair<Long, Int>, Int>()

    /** Since when each automation waits for what it waits for now. */
    private var since: Map<Pair<Long, Trigger>, Long>? = null
    private val started = HashMap<Pair<Long, String>, Long>()
    private val starts = HashMap<Long, ArrayDeque<Long>>()
    private val told = HashSet<Long>()

    /**
     * These wait, those that didn't before from [now] on. Messages from before that may be shown again, but aren't what they wait
     * for. The first ones already waited before Cuelet started, also for what came while the phone was off.
     */
    fun begins(waiting: List<Automation>, now: Long, clock: Long = now) {
        val old = since
        since = waiting.map { it.id to it.trigger }.associateWith { if (old == null) Long.MIN_VALUE else old[it] ?: now }
        if (old != null) known = maxOf(known, clock - CLOCKS_DIFFER)
    }

    /** Remembers it, and gives what is new in it: of a list only the new lines. Null if nothing is. */
    fun there(n: NotifInfo): NotifInfo? {
        val lines = n.entries
        val before = said.put(n.key, Said(n.hash, lines.map { it.hashCode() }, n.postedAt, n.lasting, n.sentAt, n.vague, n.moment))
        val again = n.sentAt != 0L && isKnown(n) || n.sentAt in 1..knownBefore
        messages += n.older
        val gone = before?.lines.orEmpty().toMutableList()
        val fresh = lines.filterNot { gone.remove(it.hashCode()) }
        val isNew = when {
            before == null -> !again
            // Android itself hands one out again, too: with its text hidden or shown when its app gets locked, or because the
            // service behind it lets go of it. Only then is it over, whatever it said until now.
            before.postedAt == n.postedAt -> before.lasting
            n.sentAt != 0L -> !again
            // One less was read or deleted.
            !before.lasting && fresh.isEmpty() && gone.isNotEmpty() -> false
            else -> before.what != n.hash || n.lines.isNotBlank() && fresh.isNotEmpty()
        }
        return if (!isNew) null else if (before?.lasting == true) n else n.copy(lines = fresh.joinToString("\n")) // what was lasting never counted
    }

    /** Two messages can read the same and show the same second. Telegram tells them apart. In other apps it may be one picture that is listed twice. */
    private fun isKnown(n: NotifInfo): Boolean {
        if (n.id == null) return !messages.add(n.hash)
        return !messages.add(listOf(n.key, n.id, n.text).hashCode()) || n.hash in messages && n.hash !in n.older
    }

    /** The next one like it is a new one, unless it is a message. If only its time tells a message apart, that time is still needed. */
    fun removed(key: String) { if (said[key]?.run { vague && sentAt != 0L } != true) said -= key }

    /** [n] isn't the one from before, so it is new even if it says the same. If not, its app may only have changed it: then what is new in it counts. */
    fun another(n: NotifInfo) { if (said[n.key]?.lines == n.entries.map { it.hashCode() }) removed(n.key) }

    /** [clock] is what the phone's shows. After Lockdown that is long after it was posted. */
    fun posted(n: NotifInfo, waiting: List<Automation>, now: Long, clock: Long = n.postedAt): Found {
        val before = said[n.key]
        val new = there(n)
        if (n.sentAt != 0L) known = maxOf(known, minOf(n.sentAt, clock + CLOCKS_DIFFER))
        if (new == null) return Found()
        // Telegram sets the time back later, others may leave out the milliseconds, and Android may show after all what it hid.
        val shown = setOfNotNull(n.moment, before?.takeIf { (n.vague || it.vague) && n.sentAt < it.sentAt + 1_000 }?.moment)
        started.values.removeAll { now - it >= MINUTE }
        val (every, some) = waiting
            .filter { a -> n.sentAt == 0L || now - (clock - n.sentAt) + CLOCKS_DIFFER >= (since?.get(a.id to a.trigger) ?: Long.MIN_VALUE) }
            .filter { a -> NotificationMatch.matches(a.trigger, new) }
            // Two may be from the same second: then the first one is still there, above this one.
            .filter { a -> n.sentAt == 0L || shown.map { moments.put(a.id to it, n.hash) }.all { it == null || n.id == null && it in n.older } }
            .partition { a -> a.trigger !is Trigger.Notification }
        val (start, tooMany) = some
            // One that hides them hides each of them.
            .filter { a -> a.id to n.key !in started || flatten(a.actions).any { it is Action.HideNotification } }
            .partition { a ->
                val times = starts.getOrPut(a.id) { ArrayDeque() }
                times.removeAll { now - it >= MINUTE }
                if (times.isEmpty()) told -= a.id
                times.size < MOST
            }
        start.forEach { started[it.id to n.key] = now; starts.getValue(it.id) += now }
        return Found((every + start).map { it.id }.toSet(), tooMany.filter { told.add(it.id) })
    }

    /** Many apps show the first one as plain text, and a list only from the second one on. */
    private val NotifInfo.entries get() = if (lines.isBlank()) listOf(text) else lines.lines()

    /** The title of a chat may only count its messages. */
    private val NotifInfo.hash get() = if (sentAt == 0L) listOf(allText, bigTitle).hashCode() else NotifInfo.hashOf(key, text, sentAt, sender)

    private val NotifInfo.moment get() = listOf(key, id ?: sentAt).hashCode()

    companion object {
        private const val MINUTE = 60_000L

        /** By how much at most. */
        const val CLOCKS_DIFFER = 10_000L

        /** How often an automation may start in a minute. Its own steps can lead to a notification that starts it again. */
        const val MOST = 10
    }
}

/** Which notifications of calls are new. While a phone rings, its app shows the same one again and again, and some have only one for all missed calls. */
class CallWatcher {
    private class Shown(val event: CallEvent, val at: Long, var goneAt: Long? = null)

    private val known = mutableMapOf<String, Shown>()

    /**
     * [event]: what it tells. Null for all others, and once a call was answered: then the next one may ring in the same place. [at]: when it came.
     * When someone leaves the page of a call that still rings, Google's phone app takes it away and shows it anew.
     */
    fun isNew(key: String, event: CallEvent?, at: Long, now: Long): Boolean {
        val last = known.remove(key)?.takeIf { it.goneAt == null || event == CallEvent.RINGS && now - it.goneAt!! < AGAIN }
        if (event == null) return false
        known[key] = Shown(event, at)
        return last?.event != event || event == CallEvent.MISSED && at > last.at + 5_000
    }

    fun removed(key: String, now: Long) {
        known.values.removeAll { it.goneAt != null }
        known[key]?.goneAt = now
    }

    private companion object { const val AGAIN = 2_000L }
}

/**
 * Turns Clock notifications into iOS alarm events.
 * - Ringing notification appears → GOES_OFF.
 * - It disappears and a "snoozed" notice follows within the window → SNOOZED.
 * - A ringing or snoozed alarm goes away with nothing following (no snooze notice, no re-ring) → STOPPED.
 *   That covers stopping a ringing alarm and dismissing a snoozed one.
 */
class AlarmWatcher(private val snoozeWindowMs: Long = 4_000) {
    private val ringing = mutableSetOf<String>()
    private val snoozed = mutableSetOf<String>()
    private var goneAt: Long? = null

    fun posted(n: NotifInfo, now: Long): AlarmEvent? = when {
        PixelSignals.isAlarmFiring(n) -> {
            goneAt = null // a snoozed alarm ringing again isn't a stop
            if (ringing.add(n.key)) AlarmEvent.GOES_OFF else null
        }
        PixelSignals.isSnoozeNotice(n) -> {
            val afterRing = goneAt?.let { now - it <= snoozeWindowMs } == true
            if (snoozed.add(n.key) && afterRing) {
                goneAt = null
                AlarmEvent.SNOOZED
            } else {
                null
            }
        }
        else -> null
    }

    /** True when a ringing or snoozed alarm went away; call [settle] after [snoozeWindowMs] to learn the outcome. */
    fun removed(n: NotifInfo, now: Long): Boolean {
        if (!ringing.remove(n.key) && !snoozed.remove(n.key)) return false
        goneAt = now
        return true
    }

    /** STOPPED if nothing followed within the window; null otherwise (snooze or re-ring already handled). */
    fun settle(now: Long): AlarmEvent? {
        val at = goneAt ?: return null
        if (now - at < snoozeWindowMs) return null
        goneAt = null
        return AlarmEvent.STOPPED
    }
}

object SleepRules {
    /** A Do Not Disturb / Mode change counts as Bedtime begins (on) or Waking up (off) inside the bedtime hours. */
    fun matchesModeChange(t: Trigger.Sleep, modeOn: Boolean, minuteOfDay: Int): Boolean =
        t.phase == (if (modeOn) SleepPhase.BEDTIME else SleepPhase.WAKING_UP) && t.hours.contains(minuteOfDay)
}

/** Bedtime mode notification appearing = Bedtime begins; going away = waking up (phones that still post one). */
class SleepWatcher {
    private val active = mutableSetOf<String>()

    fun posted(n: NotifInfo): SleepPhase? =
        if (PixelSignals.isBedtime(n) && active.add(n.key)) SleepPhase.BEDTIME else null

    fun removed(n: NotifInfo): SleepPhase? =
        if (active.remove(n.key)) SleepPhase.WAKING_UP else null
}
