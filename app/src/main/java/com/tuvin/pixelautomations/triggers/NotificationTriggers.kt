package com.tuvin.pixelautomations.triggers

import com.tuvin.pixelautomations.model.AlarmEvent
import com.tuvin.pixelautomations.model.Apps
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.Detail
import com.tuvin.pixelautomations.model.SleepPhase
import com.tuvin.pixelautomations.model.Trigger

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
    /** How many people wrote the messages in it, without oneself. */
    val writers: Int = 0,
    /** The newest message is one's own: a chat app shows the answer there, too. */
    val own: Boolean = false,
    val ongoing: Boolean = false,
    val groupSummary: Boolean = false,
    /** It shows that something goes on, such as music, a route or a download, and doesn't tell anything new. */
    val lasting: Boolean = false,
    /** When the newest message was sent. 0 if this isn't a chat. */
    val sentAt: Long = 0,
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
    fun asNotice() = mapOf(Detail.NOTICE to listOf(title, bigText.ifBlank { text }).filter { it.isNotBlank() }.joinToString(": "))

    companion object {
        /** Tells a message in a chat from all others, without keeping it. */
        fun hashOf(key: String, text: String, sentAt: Long) = listOf(key, text, sentAt).hashCode()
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
    private fun containsAny(haystack: String, needles: List<String>): Boolean {
        val text = haystack.plain()
        return needles.map { it.plain() }.any { it.isNotEmpty() && text.contains(it, ignoreCase = true) }
    }

    fun email(t: Trigger.Email, n: NotifInfo): Boolean {
        if (n.pkg !in t.apps || n.groupSummary) return false
        // Mail apps put the sender in the title and the subject in the first text line.
        val senderOk = t.senders.isEmpty() || containsAny(n.title, t.senders)
        val subjectOk = t.subjectContains.isBlank() || containsAny(n.text + "\n" + n.bigText, listOf(t.subjectContains))
        return senderOk && subjectOk
    }

    fun message(t: Trigger.Message, n: NotifInfo): Boolean {
        if (n.pkg !in t.apps || n.groupSummary || n.own) return false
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

    fun transaction(t: Trigger.Transaction, n: NotifInfo): Boolean =
        n.pkg == Apps.WALLET && !n.groupSummary && (t.merchantContains.isBlank() || containsAny(n.allText, listOf(t.merchantContains)))

    fun sound(t: Trigger.SoundRecognition, n: NotifInfo): Boolean =
        n.pkg == Apps.SOUND_NOTIFICATIONS && !n.groupSummary && (t.sounds.isEmpty() || containsAny(n.allText, t.sounds))
}

/**
 * Which automations a notification starts. Apps show the same one again and again, some with a text that keeps changing: it only
 * counts with a new text, and starts the same automation at most once a minute. Remembers no texts, only their hash codes.
 */
class NoticeWatcher {
    /** The ids of the automations to start, and those that start too often. The latter are told once. */
    class Found(val start: Set<Long> = emptySet(), val tooMany: List<Automation> = emptyList())

    /** What a notification said last: its text, and each line of its list. */
    private class Said(val what: Int, val lines: List<Int>, val postedAt: Long, val lasting: Boolean)

    private val said = HashMap<String, Said>()

    /** All messages in chats. The newest may be deleted, and an unread one that was swiped away is shown again with the next one. */
    private val messages = HashSet<Int>()

    /** Which message of a moment in a chat was one for which automation. Another one of that moment is the same, corrected or deleted. */
    private val moments = HashMap<Pair<Long, Int>, Int>()

    /** Since when each automation waits for what it waits for now. */
    private var since = emptyMap<Pair<Long, Trigger>, Long>()
    private val started = HashMap<Pair<Long, String>, Long>()
    private val starts = HashMap<Long, ArrayDeque<Long>>()
    private val told = HashSet<Long>()

    /** These wait, those that didn't before from [now] on. Messages from before that may be shown again, but aren't what they wait for. */
    fun begins(waiting: List<Automation>, now: Long) {
        since = waiting.map { it.id to it.trigger }.associateWith { since[it] ?: now }
    }

    /** Remembers it, and gives what is new in it: of a list only the new lines. Null if nothing is. */
    fun there(n: NotifInfo): NotifInfo? {
        val lines = n.entries
        val before = said.put(n.key, Said(n.hash, lines.map { it.hashCode() }, n.postedAt, n.lasting))
        val again = n.sentAt != 0L && !messages.add(n.hash)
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

    /** The next one like it is a new one, unless it is a message. */
    fun removed(key: String) { said -= key }

    /** [n] isn't the one from before, so it is new even if it says the same. If not, its app may only have changed it: then what is new in it counts. */
    fun another(n: NotifInfo) { if (said[n.key]?.lines == n.entries.map { it.hashCode() }) said -= n.key }

    /** [clock] is what the phone's shows. After Lockdown that is long after it was posted. */
    fun posted(n: NotifInfo, waiting: List<Automation>, now: Long, clock: Long = n.postedAt): Found {
        val new = there(n) ?: return Found()
        val age = if (n.sentAt == 0L) 0 else clock - n.sentAt
        val moment = listOf(n.key, n.sentAt).hashCode()
        started.values.removeAll { now - it >= MINUTE }
        val (start, tooMany) = waiting
            .filter { a -> age <= now - (since[a.id to a.trigger] ?: 0) + CLOCKS_DIFFER }
            .filter { a -> (a.trigger as? Trigger.Notification)?.let { NotificationMatch.notification(it, new) } == true }
            // Two may be from the same second: then the first one is still there, above this one.
            .filter { a -> n.sentAt == 0L || moments.put(a.id to moment, n.hash).let { it == null || it in n.older } }
            .filter { a -> a.id to n.key !in started }
            .partition { a ->
                val times = starts.getOrPut(a.id) { ArrayDeque() }
                times.removeAll { now - it >= MINUTE }
                if (times.isEmpty()) told -= a.id
                times.size < MOST
            }
        start.forEach { started[it.id to n.key] = now; starts.getValue(it.id) += now }
        return Found(start.map { it.id }.toSet(), tooMany.filter { told.add(it.id) })
    }

    /** Many apps show the first one as plain text, and a list only from the second one on. */
    private val NotifInfo.entries get() = if (lines.isBlank()) listOf(text) else lines.lines()

    /** The title of a chat may only count its messages. */
    private val NotifInfo.hash get() = if (sentAt == 0L) listOf(allText, bigTitle).hashCode() else NotifInfo.hashOf(key, text, sentAt)

    companion object {
        private const val MINUTE = 60_000L

        /** By how much at most. Longer than that, and a message from just before a quick restart would count twice. */
        private const val CLOCKS_DIFFER = 10_000L

        /** How often an automation may start in a minute. Its own steps can lead to a notification that starts it again. */
        const val MOST = 10
    }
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
