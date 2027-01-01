package com.tuvin.pixelautomations.voice

import com.tuvin.pixelautomations.actions.restorables
import com.tuvin.pixelautomations.editor.Draft
import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.model.AppRef
import com.tuvin.pixelautomations.model.BtDevice
import com.tuvin.pixelautomations.model.CalendarDay
import com.tuvin.pixelautomations.model.CalendarEvent
import com.tuvin.pixelautomations.model.CallEvent
import com.tuvin.pixelautomations.model.Condition
import com.tuvin.pixelautomations.model.Detail
import com.tuvin.pixelautomations.model.EventFilter
import com.tuvin.pixelautomations.model.Internet
import com.tuvin.pixelautomations.model.LevelCondition
import com.tuvin.pixelautomations.model.MediaCommand
import com.tuvin.pixelautomations.model.Place
import com.tuvin.pixelautomations.model.PutBack
import com.tuvin.pixelautomations.model.Radio
import com.tuvin.pixelautomations.model.RingerMode
import com.tuvin.pixelautomations.model.RunMode
import com.tuvin.pixelautomations.model.SendVia
import com.tuvin.pixelautomations.model.SleepPhase
import com.tuvin.pixelautomations.model.SolarEvent
import com.tuvin.pixelautomations.model.TimeWindow
import com.tuvin.pixelautomations.model.Toggle
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.model.Turn
import com.tuvin.pixelautomations.model.duration
import com.tuvin.pixelautomations.model.end
import com.tuvin.pixelautomations.model.everyStep
import com.tuvin.pixelautomations.model.hours
import com.tuvin.pixelautomations.setup.Clock
import com.tuvin.pixelautomations.setup.t
import java.util.IdentityHashMap
import java.util.regex.Matcher
import java.util.regex.Pattern

/** What a sentence became. [missed]: the parts of it that nothing could be made of. [notes]: what was filled in without being said. [second]: the words that need a shortcut of their own. */
class Understood(val said: String, val draft: Draft, val missed: List<String> = emptyList(), val notes: List<String> = emptyList(), val second: String? = null)

/**
 * Makes a shortcut out of a sentence, in English or Hebrew, with nothing but rules. It needs no AI and no internet, so it is the
 * same on every phone. What it can't make out it says, rather than guess.
 */
fun understand(said: String, known: Known): Understood {
    if (said.none { it in 'א'..'ת' }) return Reader(English, known).read(said)
    val best = Reader(Hebrew, known).read(said)
    if (best.missed.isEmpty() || said.none { it in 'a'..'z' }) return best
    // “When דנה texts me” is English with a name in it.
    val other = Reader(English, known).read(said)
    return if (other.draft.actions.isNotEmpty() && other.missed.sumOf { it.length } < best.missed.sumOf { it.length }) other else best
}

/** One way to say something: [words] in small letters, with named groups, and what they mean. Nothing if they mean something else. */
internal class Rule<T>(val words: String, val make: Found.() -> T?) {
    val pattern: Pattern by lazy { Pattern.compile(words) }
}

/** The words that fit a rule. [sure]: a name nobody knows doesn't count, because the words may mean something else. */
internal class Found(private val match: Matcher, private val said: String, val reader: Reader, val sure: Boolean) {
    val known: Known get() = reader.known
    val whole: String get() = said.substring(match.start(), match.end())
    val earlier: String get() = said.substring(0, match.start())
    val later: String get() = said.substring(match.end())
    val trigger: Trigger? get() = reader.trigger
    /** What the steps before this one do. */
    val before: List<Action> get() = reader.last
    /** The words after “when”, for a message that says what happened. */
    val cause: String get() = reader.cause
    val notes = mutableListOf<String>()

    /** Someone's own words stand at the end: what follows may belong to them. */
    var open = false

    /** They were asked to do several things: “remind me to buy milk and call Dana”. */
    var listing = false

    /** Only a name, without a word that says what to do with it, or a “before the meeting” in what somebody wants to be told: another way to read it is better. */
    var weak = false

    /** “My next meeting” is a single one. */
    var once = false

    /** “When I'm in a meeting” is about all of it: what the steps change goes back after it. */
    var lasts = false

    /** “Ten minutes after the meeting”: so many seconds pass before the first step. */
    var wait = 0

    /** Who gets it, for a later “send him my location”. */
    var person: String? = null

    /** What stands in the place of the words from now on: “mute notifications from Instagram” says what starts it, and that these are to be hidden. */
    var leaves: String? = null

    operator fun get(group: String): String? = if (has(group)) plain(said.substring(match.start(group), match.end(group))).ifEmpty { null } else null

    /** Also false for a group that this rule doesn't have. */
    fun has(group: String): Boolean = match.has(group)

    /** What someone wants to be said or written, as they said it. */
    fun words(group: String): String {
        if (!has(group)) return ""
        if (match.end(group) == match.end()) open = true
        return get(group).orEmpty().replaceFirstChar(Char::uppercase)
    }

    fun plain(text: String): String = reader.shown(text)

    fun note(text: String) { notes += text }

    /** For what isn't known on this phone: nothing at first, and only if the words can't mean anything else, what [other] makes of them. */
    fun <V> unless(sure: Boolean, other: () -> V?): V? = if (sure) null else other()
}

private fun Matcher.has(group: String): Boolean = try { start(group) >= 0 } catch (_: IllegalArgumentException) { false }

internal class Moment(val hour: Int, val minute: Int, val fixed: Boolean) {
    /** On a clock with 24 hours. Someone who says “at five” means the afternoon, unless [part] says otherwise. */
    fun on(part: DayPart?): Moment = when {
        fixed -> this
        part == DayPart.MORNING -> Moment(if (hour == 12) 0 else hour, minute, true)
        part == DayPart.NOON || part == DayPart.EVENING -> Moment(if (hour in 1..11) hour + 12 else hour, minute, true)
        part == DayPart.NIGHT -> Moment(if (hour == 12) 0 else if (hour in 6..11) hour + 12 else hour, minute, true)
        hour in 1..5 -> Moment(hour + 12, minute, true)
        else -> Moment(hour, minute, true)
    }

    /** For an alarm “at five” is the morning. */
    fun early(part: DayPart?): Moment = if (part == null) Moment(hour, minute, true) else on(part)

    /** The minutes of the day that it can mean: a number without anything else is twice a day. */
    fun all(part: DayPart?): List<Int> = (if (fixed || part != null) listOf(on(part)) else listOf(this, Moment(hour + 12, minute, true))).map { (it.hour * 60 + it.minute) % DAY }
    fun after(start: Int, part: DayPart?): Int = all(part).minBy { (it - start + DAY - 1) % DAY }
    fun before(end: Int, part: DayPart?): Int = all(part).minBy { (end - it + DAY - 1) % DAY }
}
private const val DAY = 24 * 60
/** As long as a run may wait, in seconds. */
internal const val HOUR = 3600

/** Hours of the day. [vague]: “from ten to six” can be a night or a day at work. [open]: “not after six” says nothing about when it begins. */
internal class Hours(val window: TimeWindow, val vague: Boolean = false, val open: Boolean = false) {
    /** “Not between ten and six” is all the rest of the day. */
    fun others() = Hours(TimeWindow(window.toMinute, window.fromMinute))
}

/** From one time to another. Where only a number was said, it is the one that fits the other time. [part]: of all of it, as in “every evening from seven to nine”. */
internal class Span(private val from: Pair<Moment, DayPart?>, private val to: Pair<Moment, DayPart?>) {
    fun hours(part: DayPart? = null): Hours {
        val (first, last) = (from.second ?: part) to to.second
        val vague = !from.first.fixed && first == null && !to.first.fixed && last == null
        val start = if (vague) from.first.on(null).let { if (it.hour in 10..11 && to.first.hour in 5..8) it.hour + 12 else it.hour } * 60 + from.first.minute
        else if (from.first.fixed || first != null) from.first.all(first).single() else from.first.before(to.first.all(last).single(), null)
        return Hours(TimeWindow(start, to.first.after(start, last)), vague)
    }

    /** “At eight in the morning and at eight in the evening”: every twelve hours from the first on. Not if there is more than half a day between them, unless it is [daily] and can begin with the other one. */
    fun twice(part: DayPart?, daily: Boolean): Trigger.Every? {
        val one = hours(part).window
        val length = (one.toMinute - one.fromMinute + DAY) % DAY
        return if (length in 5..DAY / 2) Trigger.Every(length, one) else if (daily && length > DAY / 2) Trigger.Every(DAY - length, TimeWindow(one.toMinute, one.fromMinute)) else null
    }
}

/** [at]: when it is, if no time was said. [window]: how long it lasts. */
internal enum class DayPart(val at: Int, val window: TimeWindow) {
    MORNING(8 * 60, TimeWindow(5 * 60, 12 * 60)), NOON(14 * 60, TimeWindow(12 * 60, 18 * 60)),
    EVENING(19 * 60, TimeWindow(17 * 60, 23 * 60)), NIGHT(22 * 60, TimeWindow(21 * 60, 6 * 60)),
}

/** The days of a schedule. [without]: “except on Fridays”. [once]: only the next one, like today or tomorrow. [lasts]: “during the night”, so it ends as well. */
internal class Days(val days: Set<Int>, val part: DayPart? = null, val without: Boolean = false, val once: Boolean = false, val lasts: Boolean = false)

/** How a language says all this. */
internal abstract class Tongue {
    /** What someone could say, understood on every phone. */
    abstract val examples: List<String>

    /** What starts a shortcut, as it is said after “when” or “if”; and the ways to say it without them. */
    abstract val events: List<Rule<Trigger>>
    abstract val openings: List<Rule<Trigger>>
    abstract val whenever: Pattern
    abstract val whether: Pattern
    abstract val sun: List<Rule<Trigger.TimeOfDay>>
    abstract val days: List<Rule<Days>>
    abstract val times: List<Rule<Pair<Moment, DayPart?>>>
    abstract val windows: List<Rule<Hours>>
    /** “From eleven to seven”: with a time of day it is when something begins and ends. */
    abstract val span: Rule<Span>
    /** “At eight and at six”. */
    abstract val twice: Rule<Span>
    /** “In twenty minutes” and “for two hours”, in seconds. */
    abstract val later: Rule<Int>
    abstract val long: Rule<Int>
    /** What says when in a way that nothing here can: “on the 15th”, “every other day”. */
    abstract val stray: List<Rule<String>>
    /** “Every day at 5 wake me up” is in the morning. */
    abstract val waking: Pattern
    /** “…, but | at 9 on weekends”: what joins another time to the first. */
    abstract val besides: Pattern
    /** “…, and | at 7 on the other days”, as the group said. */
    abstract val remaining: Pattern
    /** Days that come again and again: “on weekends”, but not “on Friday”. */
    abstract val often: Pattern
    /** “Every time”, and what is answered or said: a “tomorrow” in it is no reason to do it a single time. */
    abstract val always: Pattern

    /** “Only once”, wherever it stands, and the “when” that means the same: “the next time I get home”. */
    abstract val once: Pattern
    abstract val next: Pattern

    /** The “when” of the end, which may have an “and” before it that belongs to the same word. */
    open val andWhen: Pattern get() = whenever

    /** “While I'm at work”: it begins with that, and what the steps change goes back when that is over. After it can stand what is in [tests], or in [meanwhile] (“a call”). */
    abstract val during: Pattern
    abstract val meanwhile: List<Rule<Trigger>>

    /**
     * “Put it all back”, “until”, and “turn it off again”, which only means that if it also says when. The group what is there if a thing is named,
     * and the group phone if that is only “my phone”, which can also be about its ringer.
     */
    abstract val undo: Pattern
    abstract val until: Pattern
    abstract val reverse: Pattern
    /** When that is: a time, no exact time (“in the morning”), or an end that doesn't say of what (“when it's over”). */
    abstract val clock: Rule<Pair<Moment, DayPart?>>
    abstract val morning: Pattern
    abstract val over: Pattern

    /** Whether [said] is one of [over], and fits the [end] of what started it. */
    open fun isOver(said: String, end: Trigger): Boolean = over.matcher(Reader.low(said)).matches()

    /** Here a day is enough, without a time: “remind me tomorrow”. */
    abstract val reminding: Pattern

    /** What has to be true, after “if” or “only when”. With the group not it is an “unless”. */
    abstract val tests: List<Rule<Condition>>
    /** The group joined: an “and” or “but” before it, so that it is about what comes after it. */
    abstract val given: Pattern

    /** After these it is about the step before them, even if more follows: “turn on Wi-Fi only if I'm at home, then vibrate”. That step begins after a [then]. */
    abstract val back: Pattern
    abstract val then: Pattern
    abstract val steps: List<Rule<List<Action>>>

    /** “… for ten minutes”, “… in ten minutes”: with the groups what and long. */
    abstract val lasting: Rule<Pair<String, Int>>
    abstract val delayed: Rule<Pair<String, Int>>
    abstract val names: List<Rule<String>>

    /** What stands between two steps, and the words with which one can begin when nothing stands between them. */
    abstract val between: Pattern
    abstract val begin: Pattern
    abstract val otherwise: Pattern
    abstract val unless: Pattern

    /** Words without a meaning of their own, before and after a step; and those after it that can also be a part of what is said. */
    abstract val before: Pattern
    abstract val after: Pattern
    abstract val ending: Pattern

    /** The first word of a step, for one that is left out: “turn on Wi-Fi and Bluetooth”. */
    abstract val verb: Pattern

    /** The step as an order: “opens Spotify” is “open Spotify”. */
    open fun order(step: String): String = step

    /** Without the sounds people make while they think. */
    open fun clean(said: String): String = said

    /** Where a day stands that is a part of what someone wants to be told, and says nothing about when. */
    open fun theirs(said: String): IntRange? = null

    /** What someone leaves out: “home” is “I'm home”. But “leave Wi-Fi on” is no “I leave”: with a word of [orders] nothing is added. */
    abstract val subjects: List<String>
    abstract val commands: Pattern

    /** “… because we are in church”: why someone wants it is no part of it. */
    abstract val reason: Pattern

    /** “Open Waze, no, sorry, open Maps”: what stood before it doesn't count. */
    abstract val instead: Pattern

    /** What starts it can't end before [more] (“a message | from Dana”) nor after [dangling] (“a message from | Dana”). */
    abstract val more: Pattern
    abstract val dangling: Pattern

    /** These words go on with the step before it: “remind me when I get home | to buy milk”. */
    abstract val goesOn: Pattern
}

/**
 * One sentence on its way to a shortcut: what is understood is cut out of [rest]. Most sentences can be read in more than one way (is it
 * “when I get a message from Dana | read it” or “… from Dana read it”?), so another reader tries each, and the one with the least left over wins.
 */
internal class Reader(
    private val tongue: Tongue, val known: Known, private val quotes: MutableList<String> = mutableListOf(), private val tries: IntArray = IntArray(1),
    private val fits: MutableMap<List<Rule<*>>, MutableMap<String, List<Rule<*>>>> = IdentityHashMap(),
) {
    var trigger: Trigger? = null
        private set
    var cause = ""
        private set
    var last: List<Action> = emptyList()
        private set
    var person: String? = null
        private set
    private var rest = ""
    private var actions: List<Action> = emptyList()
    private val limits = mutableListOf<Condition>()
    private var days: List<Days> = emptyList()
    /** “Wake me at 7” is an alarm for the next morning, but “wake me at 7 every weekday” is a schedule. So is “… if I have a meeting” or “… if it's Friday”, because that has to be asked on that morning, unless it is about tomorrow. */
    val repeats: Boolean get() = days.any { !it.once } || days.all { it.part == null || it.part == DayPart.MORNING } && find(tongue.times, sure = true).all { it.weak } &&
        (asked?.takeIf { it.first == rest } ?: (rest to after(tongue.given, tongue.tests, rest, sure = true).mapNotNull { (it.made as? Condition.InCalendar)?.day ?: CalendarDay.TODAY.takeIf { _ -> it.made is Condition.Weekday } }.toList().let { it.isNotEmpty() && CalendarDay.TOMORROW !in it }).also { asked = it }).second
    /** What came of that for these words: it takes long, and each time in them wants to know. */
    private var asked: Pair<String, Boolean>? = null
    private var hours: Hours? = null
    /** The words that said between which hours. */
    private var between = ""
    /** Not on these, because another time was said for them. */
    private var others: Days? = null
    private var once = false
    private var putBack: PutBack? = null
    /** Something ends at this minute of the day, and what was said about it. */
    private var until: Pair<Int, String>? = null
    /** It goes on as long as what started it. */
    private var lasts = false
    private var stays = false
    /** “… and when I leave turn it off | and lock the phone”: the words of another shortcut. */
    private var apart: String? = null
    private var wait = 0
    /** “Vibrate during meetings” is about all of them, and not one buzz when they begin. */
    val lasting: Boolean get() = lasts || stays
    /** Whether that can be asked. */
    fun knows(said: String): Boolean = clause(tongue.tests, said, sure = true) != null || clause(tongue.tests, said, sure = false) != null
    /** What starts it was said without a “when”, so one that is left over says what has to be true. */
    private var named = false
    /** Nobody said at what time, so it is the usual one. [dated]: but on which day, or in which part of it. */
    private var vague = false
    private var dated = false
    /** Steps that a schedule can't have been meant for: in “text Mom that I'll be late tonight” the day is a part of the text. */
    private var unlikely: (Action) -> Boolean = { false }
    private val notes = mutableListOf<String>()
    private val missed = mutableListOf<String>()
    private var guesses = 0

    fun read(said: String): Understood {
        // “Send Dad a text: "I'm late"” is one step.
        rest = quoted.replace(tidy(said)) { quotes += it.groupValues[2]; it.groupValues[1] + (QUOTE + quotes.lastIndex) }.replace(colon, " ").let(tongue::clean)
        // “At 8 text Mom that I have an exam tomorrow” is true only once.
        val passing = generateSequence { tongue.theirs(rest) }.take(5).map { day -> rest.substring(day).also { rest = rest.replaceRange(day, quote(it)) } }.toList()
        once = passing.any { find(tongue.days, sure = true, it).any { day -> day.made.once } } && find(tongue.days, sure = true).none() && !tongue.always.matcher(low(rest)).find()
        val name = cut(tongue.names, sure = false)
        // The last one: “… saying only this once, only once”
        tongue.once.matcher(low(rest)).let { m -> generateSequence { if (m.find()) m.start() to m.end() else null }.lastOrNull() }?.let { (from, to) -> once = true; rest = rest.replaceRange(from, to, " ").trim() }
        generateSequence { find(tongue.stray, sure = true).firstOrNull() }.take(5).forEach { take(it); missed += it.made; once = once || it.once }
        val all = fork { }
        val later = leaveTimes()
        leaveSecond()
        val whole = best(readings())!!
        val (best, second) = all.halves(whole) ?: (whole to (whole.apart ?: later))
        return Understood(
            said,
            Draft(
                name = name?.let(::shown).orEmpty(), trigger = best.trigger, actions = best.actions, runMode = RunMode.IMMEDIATELY,
                once = best.once && best.trigger != null, putBack = best.putBack,
            ),
            best.missed.map(::shown), (notes + best.notes).distinct(), second?.let(::shown),
        )
    }

    /**
     * “When I get home turn on Wi-Fi, and when I leave open Waze” would be two shortcuts, and the step of the second has no place in the first.
     * So only the first is made, and the words of the second come with it.
     */
    private fun halves(whole: Reader): Pair<Reader, String>? {
        val left = whole.missed.size > missed.size
        if (!left && (whole.putBack != null || whole.trigger == null && whole.actions.all { it is Action.SetAlarm })) return null
        // Nothing may be left over, because a text took it: “say good morning and every evening at 10 say good night”.
        fun told(words: String) = whole.actions.any { it.toString().contains(words, ignoreCase = true) }
        // An alarm has its time in it.
        fun alone(words: String, before: List<Action>): Reader? =
            fork { rest = words; last = before }.run { best(readings()) }?.takeIf { (it.trigger != null || whole.others == null && it.actions.all { step -> step is Action.SetAlarm }) && it.actions.isNotEmpty() && it.missed.size == missed.size }
        val pairs = bits(rest).zipWithNext()
        // “Remind me to stretch at eleven, remind me to eat at one and …”
        for ((before, bit) in pairs) {
            val said = rest.substring(bit.from, bit.to)
            if (listOf(said, rest.substring(before.from, before.to)).any { !tongue.reminding.matcher(low(it)).lookingAt() } || find(tongue.times, sure = true, said).none { told(it.words.trim()) }) continue
            alone(rest.substring(0, before.to), emptyList())?.takeIf { it.trigger is Trigger.TimeOfDay }?.let { return it to rest.substring(bit.from).trim() }
        }
        var tries = 4
        for ((before, bit) in pairs.asReversed()) {
            val said = rest.substring(bit.from, bit.to)
            val begins = tongue.whenever.matcher(low(said)).lookingAt()
            val times = (find(tongue.times, sure = true, said) + find(tongue.days, sure = true, said) + find(tongue.sun, sure = true, said)).toList()
            // “Text Mom when I get to work, and text Dana when I leave work”: it would be a part of her name.
            val named = tongue.between.matcher(low(rest.substring(before.to, bit.from))).lookingAt() &&
                after(tongue.whenever, tongue.events, said, sure = true).any { hit -> hit.from > 0 && whole.notes.any { it.contains(hit.words, ignoreCase = true) } }
            val taken = named || begins && told(said.trim()) || times.any { it.from == 0 } && times.any { told(it.words.trim()) } || times.any { told("=" + it.words.trim()) }
            // “Wake me up at 7 and when I leave home open Waze”, “… and remind me at 8 to take my pills”
            val alarm = whole.actions.firstOrNull() is Action.SetAlarm && (begins || whole.trigger is Trigger.TimeOfDay && times.any())
            // “Every day at 8 open Spotify and on Fridays turn on Wi-Fi”: as one, it would all be for Fridays.
            if (!taken && !alarm && if (left) !begins && times.isEmpty() && !tongue.whenever.matcher(low(said)).find() && !tongue.during.matcher(low(said)).find() && find(tongue.openings, sure = true, said).none() else times.none { it.from == 0 }) continue
            if (tries-- == 0) break
            val first = alone(rest.substring(0, before.to), emptyList())?.takeIf { left || taken || it.trigger == null || it.trigger is Trigger.TimeOfDay } ?: continue
            val words = rest.substring(bit.from).trim()
            // What follows may even be more than one.
            if (begins || bits(words).any { alone(words.substring(0, it.to), first.last) != null }) return first to words
        }
        return null
    }

    private fun fork(change: Reader.() -> Unit): Reader {
        val other = Reader(tongue, known, quotes, tries, fits)
        other.rest = rest
        other.trigger = trigger
        other.cause = cause
        other.limits += limits
        other.days = days
        other.hours = hours
        other.between = between
        other.others = others
        other.once = once
        other.until = until
        other.lasts = lasts
        other.stays = stays
        other.wait = wait
        other.named = named
        other.notes += notes
        other.missed += missed
        other.guesses = guesses
        other.person = person
        other.last = last
        other.change()
        return other
    }

    /** How much of it was not understood, in letters. */
    private val cost: Int get() = missed.sumOf { it.count(::counts) } + guesses * GUESS + if (actions.isEmpty()) NOTHING else 0

    private fun best(readers: Sequence<Reader>): Reader? {
        var best: Reader? = null
        for (one in readers) {
            if (best == null || one.cost < best.cost) best = one
            if (best.cost == 0) break
        }
        return best
    }

    /** All ways to read the whole sentence, the likeliest first. */
    private fun readings(): Sequence<Reader> = sequence {
        // “Wake me at 7 and at 7:30” is two alarms, and nothing that comes every day.
        if (tongue.waking.matcher(low(rest)).find() && find(tongue.days, sure = true).none()) fork { finish() }.takeIf { it.cost == 0 && it.actions.size > 1 && it.actions.all { step -> step is Action.SetAlarm } }?.let { yield(it) }
        // “On weekdays when I leave work”, “when I get home in the evening”: what narrows it down is cut out first.
        val event = fork {
            days = cutDays()
            // “Tonight before the concert” is not only from nine on, and “this evening after the party” not only until eleven.
            val window = find(tongue.windows, sure = true).firstOrNull()?.also(::take)
            between = window?.words?.trim().orEmpty()
            hours = window?.made ?: days.firstNotNullOfOrNull { it.part }?.let { Hours(if (it in setOf(DayPart.EVENING, DayPart.NIGHT) && days.any { day -> day.once && day.days.isEmpty() }) TimeWindow(DayPart.EVENING.window.fromMinute, DayPart.NIGHT.window.toMinute) else it.window) }
        }
        fun started(hits: Sequence<Hit<Trigger>>, sure: Boolean = true): Sequence<Reader> =
            hits.map { event.late(it.from, event.fork { if (!sure) guesses += 1 + 5 * (bits(it.words).size - 1); start(it) }) }
        // With an “otherwise” the “if” is a question and no start.
        val question = tongue.otherwise.matcher(low(rest)).find()
        val weak = mutableListOf<Hit<Trigger>>()
        fun opened(hit: Hit<Trigger>) = event.late(hit.from, event.fork { named = true; start(hit) })
        yieldAll(event.find(tongue.openings, sure = true).filter { hit -> !hit.weak || !weak.add(hit) }.map(::opened))
        yieldAll(started(event.after(tongue.whenever, tongue.events, event.rest, sure = true)))
        val timed = fork { trigger = schedule() }.takeIf { it.trigger != null }?.apply { finish() }?.takeIf { it.actions.none(it.unlikely) }
        // “Open Zoom before the meeting at 3”: that time is the meeting's own.
        val time = find(tongue.times, sure = true).minByOrNull { it.from }?.words?.trim().orEmpty()
        val own = time.isNotEmpty() && weak.any { time in it.words }
        // “Open Slack before the standup”: there it got into a name, or nothing was understood. In what somebody wants to be told it may stay.
        val spoilt = timed != null && weak.map { it.words.replace(time, "").trim() }.any { words ->
            timed.actions.isEmpty() || timed.notes.any { it.contains(words, ignoreCase = true) } || timed.actions.any { it.toString().contains("=$words", ignoreCase = true) }
        }
        // “Remind me at 7 to call Dana before the meeting”: it starts at 7. With a “tomorrow” or “every evening” it does so then, because that comes for sure. Else the meeting says when.
        val sure = timed?.takeIf { if (spoilt) !it.vague && !own else !it.vague || it.dated }
        val first = if (sure == null || !spoilt) sure else fork {
            generateSequence { find(tongue.openings, sure = true).firstOrNull { it.weak } }.take(3).forEach { take(it); notes -= it.notes.toSet(); missed += it.words.trim() }
            trigger = schedule()
            finish()
        }
        first?.let { yield(it) }
        if (spoilt && !first?.actions.isNullOrEmpty()) return@sequence
        if (soon() == null && first?.actions.isNullOrEmpty()) yieldAll(weak.asSequence().map(::opened))
        if (sure == null) timed?.let { yield(it) }
        yieldAll(event.whiles())
        // “Wake me up at 6 if I have a meeting before 9”: that is asked at six.
        val daily = repeats && event.find(tongue.openings, sure = true).any { it.made is Trigger.TimeOfDay }
        fun starts(sure: Boolean) = if (question) emptySequence() else started(event.after(tongue.whether, tongue.events, event.rest, sure).filter { !daily || it.made !is Trigger.Calendar }, sure)
        yieldAll(starts(sure = true))
        yieldAll(started(event.bare()))
        yieldAll(started(event.after(tongue.whenever, tongue.events, event.rest, sure = false), sure = false))
        yieldAll(starts(sure = false))
        yield(fork {
            finish()
            // “Remind me to water the plants when it rains”: it says so, instead of leaving it in the text without a word.
            val m = tongue.whenever.matcher(low(rest))
            if (m.find() && m.start() > 0) rest.substring(m.start()).let { it.substring(0, bits(it).first().to).trim() }.let { part -> if (missed.none { part in it || it in part }) missed += part }
            // The same for “say good night at 10 and …”
            val left = find(tongue.times, sure = true).map { it.words } + find(tongue.days, sure = true).map { it.words } + find(tongue.openings, sure = true).filter { !it.weak || soon() == null }.map { it.words }
            for (words in left.map { it.trim() }) if (missed.none { words in it } && actions.any { it.toString().contains(words, ignoreCase = true) }) { missed += words; guesses++ }
        })
    }

    // ---- What starts it ----

    private fun start(hit: Hit<Trigger>) {
        cause = shown(hit.words).replaceFirstChar(Char::uppercase)
        once = once || hit.once || days.any { it.once }
        stays = hit.lasts
        wait = hit.wait
        take(hit, goesOn = tongue.goesOn.matcher(low(rest.substring(hit.to))).lookingAt())
        val on = daysOf(days)
        // “A day before the exam on Monday” is on Sunday.
        val early = (hit.made as? Trigger.Calendar)?.run { event == CalendarEvent.BEFORE && minutes == DAY } == true
        if (hit.made !is Trigger.Every && hit.made !is Trigger.TimeOfDay) on?.let { limits += Condition.Weekday(if (early) it.map { day -> (day + 5) % 7 + 1 }.toSet() else it) }
        trigger = when (val made = hit.made) {
            is Trigger.Every -> {
                val usual = made.window
                if (hours == null && usual != null) until(usual.fromMinute)?.let { (minute, range) -> hours = Hours(TimeWindow(usual.fromMinute, minute)); rest = rest.replaceRange(range, "\n") }
                if (hours == null && usual != null) notes += t("You didn't say between which hours, so it is %s to %s.", Clock.text(usual.fromMinute), Clock.text(usual.toMinute))
                val said = hours?.run {
                    if (vague && window.fromMinute > window.toMinute) TimeWindow(window.fromMinute - DAY / 2, window.toMinute + DAY / 2)
                    else if (open && usual != null && usual.fromMinute < window.toMinute) TimeWindow(usual.fromMinute, window.toMinute) else window
                }
                made.copy(window = (said ?: usual)?.takeIf { it.fromMinute != it.toMinute }, days = on.orEmpty())
            }
            // “Wake me up at 6 if I have a meeting | before 9”
            is Trigger.TimeOfDay -> made.copy(days = on.orEmpty()).also { if (between.isNotEmpty()) missed += between }
            is Trigger.Arrive -> made.copy(window = hours?.window)
            is Trigger.Leave -> made.copy(window = hours?.window)
            else -> made.also { hours?.let { limits += Condition.TimeBetween(it.window) } }
        }
        // A place nobody knows, and all the more if there is a step in its name: “home unlock the front door”
        val place = (trigger as? Trigger.Arrive)?.place ?: (trigger as? Trigger.Leave)?.place
        if (place != null && !place.isSet && !isPlace(place.name)) {
            guesses += 1 + 5 * (bits(place.name).size - 1) + if (tongue.given.matcher(low(place.name)).find()) 5 else 0
            notes += t("“%s” is taken for a place. Choose where it is.", place.name)
        }
        finish()
    }

    private fun finish() {
        val end = trigger?.end()?.takeIf { until == null }
        for (undo in end?.let(::undoings).orEmpty()) {
            val more = undo.own?.let { rest.substring(undo.to) }?.let { words -> tongue.between.matcher(low(words)).let { if (it.lookingAt()) words.substring(it.end()) else null } }?.takeIf(::begins)
            val without = fork { rest = rest.replaceRange(undo.from, if (more == null) undo.to else rest.length, "\n"); fill() }
            if (!without.canGoBack(undo.what)) continue
            if (more != null) apart = (rest.substring(undo.from, undo.own!!).trim() + " " + more).trim()
            rest = without.rest
            actions = without.actions
            listOf(notes to without.notes, missed to without.missed).forEach { (mine, others) -> mine.clear(); mine += others }
            guesses = without.guesses
            putBack(undo.until)
            return
        }
        fill()
        askSooner()
        until?.let { (minute, words) -> if (canGoBack()) putBack(minute) else missed += words }
        if (lasts) { if (canGoBack()) putBack(null) else if (actions.any { it is Action.SetRadio }) notes += t("Cuelet can only switch that back by itself with Shizuku.") }
        if (stays && canGoBack()) putBack(null)
    }

    /** Whether the [words] are something to do, and no start of their own. */
    private fun begins(words: String): Boolean {
        val from = tongue.before.matcher(low(words)).let { if (it.lookingAt()) it.end() else 0 }
        return tongue.begin.matcher(low(words)).region(from, words.length).useTransparentBounds(true).lookingAt()
    }

    /** “If I have no class wake me up at 9, otherwise at 7”: at nine it is too late for the alarm at seven, so that is when it asks. */
    private fun askSooner() {
        val at = (trigger as? Trigger.TimeOfDay)?.takeIf { it.solar == null } ?: return
        val choice = actions.singleOrNull() as? Action.If ?: return
        val alarm = choice.otherwise.singleOrNull() as? Action.SetAlarm ?: return
        if (choice.then.singleOrNull() !is Action.Ring || alarm.hour * 60 + alarm.minute >= at.hour * 60 + at.minute) return
        trigger = at.copy(hour = alarm.hour, minute = alarm.minute)
        actions = listOf(choice.copy(then = listOf(Action.SetAlarm(at.hour, at.minute)), otherwise = choice.then))
    }

    private fun putBack(until: Int?) {
        putBack = PutBack(until)
        if (until == null && trigger is Trigger.TimeOfDay) notes += t("You didn't say until when, so it is %s.", Clock.text(PutBack().minute))
    }

    /** Whether the steps change something that can go back when the trigger is over. [what]: if it was named, it has to be that. */
    private fun canGoBack(what: String? = null): Boolean {
        val steps = everyStep(actions, known.shortcuts)
        val named = what?.let { parse(it, sure = true) }?.actions
        // From vibrate to silent is no way back.
        fun quiet(steps: List<Action>?) = steps.orEmpty().any { it is Action.SetRinger && it.mode != RingerMode.NORMAL }
        if (quiet(named) && quiet(steps)) return false
        return restorables.any { one ->
            steps.any(one.by) && !one.loops(trigger!!, null) && (known.shizuku || steps.none { it is Action.SetRadio && one.by(it) }) && (named == null || named.any(one.by))
        }
    }

    private fun fill() {
        val steps = branches(rest).let { if (wait == 0 || it.isEmpty()) it else listOf(Action.Wait(wait)) + it }
        actions = limits.fold(steps) { inner, limit -> if (inner.isEmpty()) inner else listOf(Action.If(limit, inner)) }
        // “At bedtime, when I go to sleep”: said twice.
        if (trigger != null) missed.removeAll { part -> clause(tongue.events, part, sure = true)?.first == trigger || find(tongue.openings, sure = true, part).any { it.made == trigger } }
    }

    /** “… and put it all back when I leave”, from its first to its last letter. [until]: the minute, for a time of day. [what]: the words with the thing that goes back, if it was named. [own]: where these begin, if the “when” stands before them. */
    private class Undo(val from: Int, val to: Int, val until: Int? = null, val what: String? = null, val own: Int? = null)

    /** Where it is said that what the steps changed goes back at the [end] of what started them. */
    private fun undoings(end: Trigger): Sequence<Undo> = sequence {
        for (words in listOf(tongue.undo, tongue.until, tongue.reverse)) {
            val m = words.matcher(low(rest))
            while (m.find()) {
                val text = rest.substring(m.start(), m.end())
                val what = text.takeIf { m.has("what") }
                val after = ending(m.end(), end, direct = words == tongue.until)
                if (after != null) yield(Undo(m.start(), after.first, after.second, what))
                if (words == tongue.until) continue
                ended(m.start(), end)?.let { (from, until) -> yield(Undo(from, m.end(), until, what, own = m.start())) }
                // Nothing says when, so it is as soon as that is over. “When Dana calls, put it back” does say when.
                if (words == tongue.undo && after == null && at(tongue.whenever, m.end()) == null && !whenBefore(m.start())) yield(Undo(m.start(), m.end(), null, what ?: text.takeIf { m.has("phone") }))
            }
        }
        // “At two do not disturb for two hours”: longer than a wait may be.
        // Not after sunset: that comes at another time each day, and what goes back does so at one.
        if ((trigger as? Trigger.TimeOfDay)?.solar == null) start?.let { start -> for (hit in find(listOf(tongue.long), sure = true)) if (hit.made in HOUR + 1..<DAY * 60) yield(Undo(hit.from, hit.to, (start + hit.made / 60) % DAY)) }
    }

    /** Where the [words] end that stand there, or null if they don't. */
    private fun at(words: Pattern, from: Int): Int? =
        words.matcher(low(rest)).region(skip(from), rest.length).useTransparentBounds(true).let { if (it.lookingAt()) it.end() else null }
    private fun skip(from: Int) = (from until rest.length).firstOrNull { rest[it] !in " ,.;" } ?: rest.length

    /** Whether the words from there on say when it is over: where they end, and the minute, for a time of day. [direct]: without a “when”, because an “until” stands before them. */
    private fun ending(from: Int, end: Trigger, direct: Boolean): Pair<Int, Int?>? {
        start?.let { start -> clock(from, start)?.let { return it.second to it.first } ?: at(tongue.morning, from)?.let { return it to null } }
        val at = if (direct) from else at(tongue.whenever, from) ?: return null
        val to = at + (bits(rest.substring(at)).firstOrNull() ?: return null).to
        return if (isEnd(rest.substring(at, to), end)) to to null else null
    }

    /** The same for the words that end there: “… and when I leave | put it back”. */
    private fun ended(to: Int, end: Trigger): Pair<Int, Int?>? {
        fun all(words: Pattern) = words.matcher(low(rest)).region(0, to).let { m -> generateSequence { if (m.find()) m.start() to m.end() else null } }
        start?.let { start ->
            all(tongue.clock.pattern).firstOrNull { skip(it.second) == to }?.let { (from, _) -> clock(from, start)?.let { return from to it.first } }
            all(tongue.morning).firstOrNull { skip(it.second) == to }?.let { return it.first to null }
        }
        return all(tongue.andWhen).firstOrNull { (_, at) -> isEnd(rest.substring(at, to), end) }?.let { it.first to null }
    }

    /** Whether a “when” with nothing but its own words stands right before that. */
    private fun whenBefore(to: Int): Boolean {
        val m = tongue.andWhen.matcher(low(rest)).region(0, to)
        return generateSequence { if (m.find()) m.end() else null }.lastOrNull()?.let { bits(rest.substring(it, to)).size <= 1 } == true
    }

    /** The minute at which it starts, for a time of day. */
    private val start: Int? get() = (trigger as? Trigger.TimeOfDay)?.run { if (solar == null) hour * 60 + minute else if (solar == SolarEvent.SUNSET) 18 * 60 else 6 * 60 }

    /** The time that stands there, as the first one after the minute [start], and where it ends. */
    private fun clock(from: Int, start: Int): Pair<Int, Int>? {
        val m = tongue.clock.pattern.matcher(low(rest)).region(skip(from), rest.length).useTransparentBounds(true)
        if (!m.lookingAt()) return null
        return tongue.clock.make(Found(m, rest, this, sure = true))?.let { (moment, part) -> moment.after(start, part) to m.end() }
    }

    /** “Until ten in the evening”: the minute, and where it says so. */
    private fun until(start: Int): Pair<Int, IntRange>? {
        val m = tongue.until.matcher(low(rest))
        while (m.find()) clock(m.end(), start)?.let { (minute, to) -> return minute to (m.start() until to) }
        return null
    }

    /** Whether these words after a “when” or “until” mean the [end] of what started it. */
    private fun isEnd(words: String, end: Trigger): Boolean {
        val said = trimmed(words, tongue.ending)
        if (tongue.isOver(said, end)) return true
        val made = (clause(tongue.events, said, sure = true) ?: clause(tongue.events, said, sure = false))?.first ?: return false
        return made == end || when (made) {
            is Trigger.Arrive -> end is Trigger.Arrive && made.place.name == end.place.name
            is Trigger.Leave -> end is Trigger.Leave && made.place.name == end.place.name
            is Trigger.Bluetooth -> end is Trigger.Bluetooth && made.connected == end.connected && made.devices.isEmpty()
            is Trigger.Headphones -> end is Trigger.Bluetooth && made.connected == end.connected
            is Trigger.WiFi -> end is Trigger.WiFi && made.joins == end.joins && made.networks.isEmpty()
            is Trigger.Workout -> end is Trigger.Workout && made.starts == end.starts
            is Trigger.Sleep -> end is Trigger.Sleep && made.phase == end.phase
            is Trigger.AndroidAuto -> end is Trigger.Bluetooth && made.connects == end.connected
            is Trigger.Calendar -> end is Trigger.Calendar && made.event == end.event
            else -> false
        }
    }

    /** “Do not disturb while I'm at the gym”: it begins with that, and ends with it. */
    private fun whiles(): Sequence<Reader> = sequenceOf(true, false).flatMap { sure ->
        after(tongue.during, tongue.tests, rest, sure).mapNotNull { hit ->
            hit.made.begins()?.takeIf { it.end() != null }?.let { fork { if (hit.made is Condition.TimeBetween) until = hit.made.window.toMinute to hit.words else lasts = true; start(Hit(it, hit.from, hit.to, hit.words, hit.notes, once = hit.once)) } }
        } + after(tongue.during, tongue.meanwhile, rest, sure).map { hit -> late(hit.from, fork { lasts = true; if (!sure) guesses += 1 + 5 * (bits(hit.words).size - 1); start(hit) }) }
    }

    /** “When I get to work open Slack and mute my phone during meetings”: what is said first starts it. If a meeting does, and leaves some of it over, that is a worse guess. */
    private fun late(from: Int, one: Reader): Reader = one.apply {
        if (trigger !is Trigger.Calendar) return@apply
        val times = this@Reader.find(tongue.times, sure = true).filter { it.from < from }.toList()
        // “Remind me at 10 to ask Dana when the concert begins”: that hour is no part of the text.
        val told = times.any { time -> actions.any { it.toString().contains("=" + time.words.trim(), ignoreCase = true) } }
        if (told || cost > 0 && (times.isNotEmpty() || this@Reader.run { tongue.during.matcher(low(rest)).run { find() && start() < from } ||
                (after(tongue.whenever, tongue.events, rest, sure = true) + after(tongue.whether, tongue.events, rest, sure = true)).any { it.from < from } })) guesses += 5
    }

    /** What happens, without a “when” before it: “Battery full, say unplug me”. Only at the beginning, and only if it can't be a step. */
    private fun bare(): Sequence<Hit<Trigger>> = sequence {
        val from = tongue.before.matcher(low(rest)).let { if (it.lookingAt()) it.end() else 0 }
        for (to in ends(rest.substring(from))) {
            val words = rest.substring(from, from + to).trim()
            if (from + to >= rest.trimEnd().length || parse(words, sure = true) != null) continue
            clause(tongue.events, words, sure = true, if (tongue.commands.matcher(low(words)).lookingAt()) 1 else 9)?.let { (made, by) -> yield(Hit(made, from, from + to, words, by.notes, once = by.once, lasts = by.lasts)) }
        }
    }

    /** “Wake me up at 7, but at 9 on weekends”: the first time is for the other days then, and the second needs a shortcut of its own. */
    private fun leaveTimes(): String? {
        val left = mutableListOf<String>()
        fun woken() = tongue.waking.matcher(low(rest)).let { if (it.find()) it.end() else null }
        fun timed(to: Int) = (find(tongue.times, sure = true).filter { !it.weak } + find(tongue.sun, sure = true)).any { it.to <= to } ||
            woken()?.let { it <= to && tongue.clock.pattern.matcher(low(rest)).region(it, to).find() } == true
        // “Wake me up at 5 on Mondays, and at 7 on the other days”
        val m = tongue.remaining.matcher(low(rest))
        if (m.find() && timed(m.start()) && find(tongue.days, sure = true).any { it.to <= m.start() && it.made.days.isNotEmpty() && !it.made.without } && !tongue.given.matcher(low(rest)).region(0, m.start()).find()) {
            left += rest.substring(m.start("said"), m.end("said"))
            rest = rest.substring(0, m.start())
        }
        while (left.size < 4) {
            val small = low(rest)
            val waking = woken()
            // “At 8 and at 10 on Fridays” is both times on that day, but nobody wants to be woken twice.
            if (waking == null && find(listOf(tongue.twice), sure = true).any()) break
            val times = find(tongue.times, sure = true).filter { !it.weak }.toList()
            val (never, days) = find(tongue.days, sure = true).filter { it.made.days.isNotEmpty() }.partition { it.made.without }
            fun last(to: Int) = trimmed(never.filter { it.from >= to }.foldRight(rest) { hit, text -> text.removeRange(hit.from, hit.to) }.substring(to), tongue.ending).isEmpty()
            // The last thing that is said, but for “not on Saturdays”: a time and its days, in this order or the other
            val (time, day) = times.flatMap { time -> days.map { time to it } }.firstOrNull { (time, day) ->
                val (one, two) = if (time.from < day.from) time.to to day.from else day.to to time.from
                one <= two && rest.substring(one, two).none(::counts) && last(maxOf(time.to, day.to))
            } ?: break
            val from = minOf(time.from, day.from)
            val joint = tongue.besides.matcher(small)
            val (cut, begin) = generateSequence { if (joint.find()) joint.start() to joint.end() else null }.firstOrNull { (start, end) -> start <= from && end >= from } ?: (from to from).takeIf { waking != null } ?: break
            if (!timed(cut)) break
            // “Remind me at 8 about lunch, at 12 on Friday”: with nothing but a comma, that may be a part of the text. Not right after the first time, nor with “on weekends”.
            if (waking == null && rest.substring(cut, begin).none(Char::isLetter) && times.none { it.to <= cut && rest.substring(it.to, cut).isBlank() } && !tongue.often.matcher(low(day.words)).find()) break
            left.add(0, rest.substring(begin, maxOf(time.to, day.to)).trim())
            // “… but tomorrow at 8” says nothing about any other week.
            if (days.none { it.made.once }) others = Days(others?.days.orEmpty() + day.made.days, without = true)
            rest = rest.replaceRange(cut, maxOf(time.to, day.to), " ")
        }
        return left.joinToString().ifEmpty { null }
    }

    /** “At 7 on weekdays and at 9 on weekends” would be two shortcuts: the first is made, and the other is shown as not understood. */
    private fun leaveSecond() {
        val days = find(tongue.days, sure = true).filter { it.made.days.isNotEmpty() && !it.made.without }.sortedBy { it.from }.toList()
        val one = days.firstOrNull() ?: return
        val two = days.firstOrNull { it.from >= one.to } ?: return
        // “On Monday open Spotify and on Friday open Waze”, without a time: two as well, unless nothing comes after it
        val amid = low(rest.substring(one.to, two.from))
        val apart = tongue.between.matcher(amid).let { m -> generateSequence { if (m.find()) m.start() to m.end() else null }.any { (from, to) -> amid.substring(0, from).any(::counts) && amid.substring(to).isBlank() } }
        if (apart && rest.substring(two.to).any(::counts) && (tongue.begin.matcher(amid).find() || tongue.goesOn.matcher(low(rest.substring(two.to))).lookingAt())) {
            missed += rest.substring(two.from, two.to).trim()
            rest = rest.replaceRange(two.from, two.to, "\n")
            return
        }
        val times = find(tongue.times, sure = true).sortedBy { it.from }.toList()
        val between = times.firstOrNull { it.from >= one.to && it.to <= two.from } ?: return
        val after = times.firstOrNull { it.from >= two.to }
        val (from, to) = if (after != null) two.from to after.to else if (times.any { it.to <= one.from } || tongue.waking.matcher(low(rest).substring(0, one.from)).find()) between.from to two.to else return
        missed += rest.substring(from, to).trim()
        rest = rest.replaceRange(from, to, "\n")
    }

    private fun schedule(): Trigger? {
        val from = tongue.before.matcher(low(rest)).let { if (it.lookingAt()) it.end() else 0 }
        val first = find(tongue.days, sure = true).any { it.made.once && it.from <= from }
        val sun = cut(tongue.sun, sure = true)
        val twice = if (sun == null) find(listOf(tongue.twice), sure = true).firstOrNull()?.also(::take) else null
        val span = if (sun == null && twice == null) find(listOf(tongue.span), sure = true).firstOrNull()?.also(::take) else null
        // “From ten tonight until six”
        val days = (span ?: twice)?.let { find(tongue.days, sure = true, it.words).map { day -> day.made }.toList() }.orEmpty() + cutDays()
        // Not the one in “if I have a meeting at 9”, as long as there is another.
        val time = if (sun == null && span == null && twice == null) find(tongue.times, sure = true).minWithOrNull(compareBy({ it.weak }, { it.from }))?.also(::take)?.made else null
        val part = time?.second ?: days.firstNotNullOfOrNull { it.part }
        if (sun == null && span == null && twice == null && time == null && days.all { it.once }) {
            if (days.isEmpty()) return later()
            // “Wake me up tomorrow at 6”: that is the time of the alarm, and it can be set right now.
            val reminds = tongue.reminding.matcher(low(rest)).find()
            if (tongue.waking.matcher(low(rest)).find() || part == null && !(reminds && days.any { it.days.isNotEmpty() })) return null
            unlikely = { step ->
                step is Action.SetAlarm || !first && !reminds && (step is Action.SendSms || step is Action.Speak || step is Action.Reply || step is Action.CopyToClipboard || step is Action.OpenUrl)
            }
        }
        once = once || days.any { it.once }
        lasts = days.any { it.lasts }
        val on = daysOf(days).orEmpty()
        if (sun != null) return sun.copy(days = on)
        if (twice != null) return twice.made.twice(part, daily = on.isEmpty())?.copy(days = on) ?: twice.made.hours(part).window.fromMinute.let { missed += twice.words.trim(); Trigger.TimeOfDay(it / 60, it % 60, on) }
        if (span != null) return span.made.hours(part).window.let { until = it.toMinute to span.words; Trigger.TimeOfDay(it.fromMinute / 60, it.fromMinute % 60, on) }
        val at = time?.first?.let { if (tongue.waking.matcher(low(rest)).find()) it.early(part) else it.on(part) } ?: (if (part == DayPart.NIGHT && once) 20 * 60 else part?.at ?: (8 * 60)).let { Moment(it / 60, it % 60, true) }
        vague = time == null
        dated = once || part != null || on.isNotEmpty()
        if (vague) notes += t("You didn't say a time, so it is %s.", Clock.text(at.hour, at.minute))
        return Trigger.TimeOfDay(at.hour, at.minute, on)
    }

    /** “In half an hour remind me”: a time of its own, because Android may let a long wait take much longer while the phone lies unused. */
    private fun later(): Trigger? {
        val hit = soon()?.takeIf { it.made > 10 * 60 && it.made < DAY * 60 } ?: return null
        take(hit)
        once = true
        val at = known.now().plusSeconds(hit.made + 59L)
        return Trigger.TimeOfDay(at.hour, at.minute)
    }

    /** “In five minutes”. Only a “… and in an hour turn it off” is a wait between two steps. */
    private fun soon(): Hit<Int>? = find(listOf(tongue.later), sure = true).firstOrNull { bits(rest.substring(0, it.to)).size <= 1 }

    /** Null if it is every day. */
    private fun daysOf(said: List<Days>): Set<Int>? {
        val some = said.filter { !it.without }.flatMap { it.days }.toSet()
        val without = said.filter { it.without }.flatMap { it.days }.toSet()
        val left = some.ifEmpty { (1..7).toSet() } - without
        return left.takeIf { it.size in 1..6 }
    }

    // ---- Steps ----

    /** The steps, with an If around those that a condition is about. */
    private fun branches(text: String): List<Action> {
        // “At 8 when I'm home open Netflix”
        val also = trigger is Trigger.TimeOfDay || trigger is Trigger.Every || named && (trigger is Trigger.Message || trigger is Trigger.Email || trigger is Trigger.Notification || trigger is Trigger.Calendar)
        val words = listOfNotNull(tongue.given, tongue.whenever.takeIf { also })
        val hits = sequenceOf(true, false).flatMap { sure -> words.asSequence().flatMap { after(it, tongue.tests, text, sure) }.flatMap { together(it, text) }.map { it to if (sure) 0 else 1 } }
        val best = best(hits.map { (hits, guess) -> fork { missed.clear(); notes.clear(); guesses = guess; actions = branch(hits, text) } })
        if (best == null || (best.actions.isEmpty() && text.isNotBlank())) return steps(text)
        missed += best.missed
        notes += best.notes
        guesses += best.guesses
        last = best.last
        return best.actions
    }

    /** “If I'm at home and it's after 6 and …”: what belongs together, and also only the first of it. The last one knows what comes [Hit.next]. */
    private fun together(hit: Hit<Condition>, text: String): Sequence<List<Hit<Condition>>> = sequence {
        // Where something was cut out there is a line break, so “… | and it's after 6” is found as another condition.
        hit.next = "\n" + text.substring(hit.to)
        for (more in after(tongue.given, tongue.tests, hit.next, sure = true).takeWhile { it.from == 0 }) yieldAll(together(more, hit.next).map { listOf(hit) + it })
        yield(listOf(hit))
    }

    private fun branch(hits: List<Hit<Condition>>, text: String): List<Action> {
        val said = text.substring(0, hits.first().from)
        hits.forEach { notes += it.notes }
        val hit = hits.first()
        // “Tell me if I have a meeting tomorrow”: that is what it tells.
        val asked = (hit.made as? Condition.InCalendar)?.takeIf { it.yes && !hit.unless }?.which?.contains?.run { ifEmpty { Detail.NEXT_EVENT.mark }.replaceFirstChar(Char::uppercase) }
        fun told(steps: List<Action>) = if (asked == null) steps else steps.map {
            if (it is Action.ShowNotification && it.title.isEmpty()) it.copy(title = asked) else if (it is Action.Speak && it.text.isEmpty()) it.copy(text = asked) else it
        }
        val first = told(steps(said))
        // “If do not disturb is on, turn it off”
        if (first.isEmpty()) last = listOfNotNull(hit.made.thing())
        val left = missed.size
        val (then, otherwise) = halves(hits.last().next).mapIndexed { half, words ->
            // “Wake me up at 7 if I have class, otherwise at 9”: what rings at 7 is an alarm as well.
            if (half == 1 && last.lastOrNull() is Action.Ring) last = listOf(Action.SetAlarm(0, 0))
            if (words.isBlank()) emptyList() else branches(words).let { if (half == 0) told(it) else it }
        }
        // “Wake me up at 7, but if I have nothing planned let me sleep”: the alarm doesn't depend on what nobody understood.
        if (hit.joined && !hit.back && first.isNotEmpty() && then.isEmpty() && otherwise.isEmpty() && missed.size > left) {
            missed.subList(left, missed.size).clear()
            missed += strip(text.substring(hit.from), tongue.after)
            notes -= hits.flatMap { it.notes }.toSet()
            return first
        }
        fun all(steps: List<Action>, others: List<Action>) = hits.foldRight(steps) { one, inner -> listOf(Action.If(one.made, inner, others)) }.single()
        fun branch(steps: List<Action>, others: List<Action>): Action =
            if (!hit.unless) all(steps, others) else hit.made.not()?.takeIf { hits.size == 1 }?.let { Action.If(it, steps, others) } ?: all(others, steps)
        // “Open Spotify if I'm at home” is about what was said before it.
        if (first.isEmpty() || (then.isNotEmpty() && !hit.back)) return if (then.isEmpty() && otherwise.isEmpty()) emptyList() else first + branch(then, otherwise)
        val apart = tongue.then.matcher(low(said)).takeIf { hit.back }?.run { generateSequence { if (find()) end() else null }.lastOrNull() }
            ?.let { fork {}.steps(said.substring(0, it)).size }?.takeIf { it < first.size } ?: 0
        return first.take(apart) + branch(first.drop(apart), otherwise) + then
    }

    private fun halves(text: String): List<String> {
        val m = tongue.otherwise.matcher(low(text))
        return if (m.find()) listOf(text.substring(0, m.start()), text.substring(m.end())) else listOf(text, "")
    }

    /** A piece of the text that may be a step. [listed]: only an “and” stands before it. [apart]: something was cut out before it. [instead]: it replaces the one before. */
    private class Bit(val from: Int, val to: Int, val listed: Boolean, val apart: Boolean, val instead: Boolean)

    private class Step(
        val actions: List<Action>, val open: Boolean = false, val listing: Boolean = false, val notes: List<String>, val guess: Boolean, val weak: Boolean = false, val person: String? = null,
    )

    private fun bits(text: String): List<Bit> = buildList {
        val small = low(text)
        val parts = tongue.between.matcher(small)
        var from = 0
        var listed = false
        var apart = false
        var instead = false
        fun add(from: Int, to: Int, first: Boolean) {
            if (small.substring(from, to).isNotBlank()) add(Bit(from, to, first && listed, first && apart, first && instead))
        }
        fun add(to: Int) {
            var at = from
            val begin = tongue.begin.matcher(small).region(from, to).useTransparentBounds(true)
            while (begin.find()) {
                add(at, begin.start(), at == from)
                at = begin.start()
            }
            add(at, to, at == from)
        }
        while (parts.find()) {
            add(parts.start())
            from = parts.end()
            listed = parts.start("and") >= 0
            apart = '\n' in parts.group()
            instead = tongue.instead.matcher(parts.group()).find()
        }
        add(text.length)
    }

    private fun steps(text: String): List<Action> {
        val bits = bits(text)
        val done = mutableListOf<List<Action>>()
        var last: Step? = null
        var lastFrom = 0
        var verb = ""
        var i = 0
        while (i < bits.size) {
            // The words may go on over an “and” or a word that looks like the beginning of a step.
            fun reach(sure: Boolean, verb: String = ""): Pair<Step, Int>? = (1..minOf(5, bits.size - i)).firstNotNullOfOrNull { n ->
                parse(verb + text.substring(bits[i].from, bits[i + n - 1].to), sure)?.let { it to n }
            }
            /** “Do not disturb until 7”, “Wi-Fi off at 11”, where that is one time too many: only that isn't understood. */
            fun shorter(): Pair<Step, Int>? {
                val said = text.substring(bits[i].from, bits[i].to)
                fun without(from: Int, to: Int) = parse(said.replaceRange(from, to, " "), sure = true)?.takeIf { !it.open }?.let { missed += said.substring(from, to).trim(' ', ','); it to 1 }
                val until = tongue.until.matcher(low(said))
                while (until.find()) without(until.start(), said.length)?.let { return it }
                val hits = find(listOf(tongue.span), sure = true, said) + find(tongue.windows, sure = true, said) + find(tongue.times, sure = true, said) + find(listOf(tongue.long), sure = true, said) + find(tongue.days, sure = true, said)
                return hits.firstNotNullOfOrNull { without(it.from, it.to) }
            }
            val words = last?.takeIf { it.open }
            val longer = words?.let { parse(text.substring(lastFrom, bits[i].to), sure = false) }
            // What stands in quotation marks belongs to a step of its own.
            val more = words?.listing == true && bits[i].listed && text.substring(bits[i].from, bits[i].to).none(::quote)
            val next = if (more) null else reach(sure = true)
            // “Turn on Wi-Fi and Bluetooth”, but “say I'm driving, I'll call you” is one text.
            val again = if (verb.isEmpty() || bits[i].apart || next?.first?.weak == false) null else reach(sure = true, "$verb ")?.takeIf { !it.first.open }
            val hit = again ?: next ?: if (longer != null) null else reach(sure = false) ?: shorter()
            when {
                hit != null -> {
                    // “Hide it, and show it again in an hour” is one step.
                    val hidden = done.indexOfLast { it.singleOrNull() is Action.HideNotification }.takeIf { hit.first.actions.singleOrNull() is Action.HideNotification } ?: -1
                    if (bits[i].instead) done.removeLastOrNull() else if (hidden >= 0) done.removeAt(hidden)
                    done += hit.first.actions
                    notes += hit.first.notes
                    if (hit.first.guess || hit.first.weak) guesses++
                    this.last = done.flatten()
                    person = hit.first.person ?: person
                    last = hit.first
                    lastFrom = bits[i].from
                    val spoken = strip(text.substring(bits[i].from, bits[i + hit.second - 1].to), tongue.after)
                    tongue.verb.matcher(low(spoken)).let { if (it.lookingAt()) verb = spoken.substring(0, it.end()).trim() }
                    i += hit.second
                }
                longer != null -> {
                    done[done.lastIndex] = longer.actions
                    notes -= words?.notes.orEmpty().toSet()
                    notes += longer.notes
                    last = longer
                    i++
                }
                else -> {
                    strip(text.substring(bits[i].from, bits[i].to), tongue.after).takeIf { it.any(::counts) }?.let { missed += it }
                    last = null
                    i++
                }
            }
        }
        return done.flatten()
    }

    /** What one step says, or null. */
    private fun parse(text: String, sure: Boolean): Step? {
        for (words in listOf(strip(text, tongue.after), strip(text, tongue.ending)).distinct()) {
            if (words.isEmpty()) continue
            for (rule in fitting(tongue.steps, words)) whole(rule, words, sure)?.let { (made, found) -> return Step(made, found.open, found.listing, found.notes, guess = !sure, found.weak, found.person) }
            whole(tongue.lasting, words, sure)?.first?.let { (what, seconds) ->
                val step = parse(what, sure)
                val back = step?.actions?.singleOrNull()?.back()
                if (back != null) return Step(step.actions + Action.Wait(seconds) + back, notes = step.notes, guess = step.guess, person = step.person)
            }
            // “Text Dana I'm there in five minutes” is all one text.
            whole(tongue.delayed, words, sure)?.let { (made, found) ->
                val step = parse(made.first, sure)
                if (step != null && !step.open) return Step(listOf(Action.Wait(made.second)) + step.actions, notes = step.notes + found.notes, guess = step.guess, person = step.person)
            }
            val why = tongue.reason.matcher(low(words))
            if (why.find() && why.start() > 0) return parse(words.substring(0, why.start()), sure)
        }
        return null
    }

    private fun strip(text: String, ending: Pattern): String {
        val body = text.substring(tongue.before.matcher(low(text)).let { if (it.lookingAt()) it.end() else 0 })
        return tongue.order(trimmed(body, ending))
    }

    private fun trimmed(text: String, ending: Pattern): String =
        text.substring(0, ending.matcher(low(text)).let { if (it.find()) it.start() else text.length }).trim()

    // ---- Finding ----

    /** [words]: what was said, without the “when”. */
    private class Hit<T>(
        val made: T, val from: Int, val to: Int, val words: String, val notes: List<String>, val unless: Boolean = false, val back: Boolean = false, val once: Boolean = false,
        val lasts: Boolean = false, val leaves: String? = null, val weak: Boolean = false, val wait: Int = 0, val joined: Boolean = false,
    ) {
        var next = ""
    }

    private fun <T> find(rules: List<Rule<T>>, sure: Boolean, text: String = rest): Sequence<Hit<T>> = sequence {
        val small = low(text)
        for (rule in rules) {
            val m = rule.pattern.matcher(small)
            while (m.find()) {
                if (m.end() == m.start()) continue
                val found = Found(m, text, this@Reader, sure)
                val made = rule.make(found) ?: continue
                yield(Hit(made, m.start(), m.end(), found.whole, found.notes, once = found.once, lasts = found.lasts, leaves = found.leaves, weak = found.weak, wait = found.wait))
            }
        }
    }

    /** Where a clause at the beginning of [text] may end: after each of its first words, because nothing says where (“when I get home open Spotify”). */
    private fun ends(text: String): List<Int> =
        (space.findAll(text).filter { space ->
            space.range.first > 0 && !tongue.more.matcher(low(text)).region(space.range.last + 1, text.length).useTransparentBounds(true).lookingAt() &&
                !tongue.dangling.matcher(low(text.substring(0, space.range.first))).find()
        }.map { it.range.first } + text.length).take(16).toList()

    /** What [rules] make of the words after a [word] such as “when”, for each place where they may end. */
    private fun <T> after(word: Pattern, rules: List<Rule<T>>, text: String, sure: Boolean): Sequence<Hit<T>> = sequence {
        val m = word.matcher(low(text))
        while (m.find()) {
            val (from, to) = m.start() to m.end()
            val unless = tongue.unless.matcher(m.group()).find()
            val back = tongue.back.matcher(m.group()).find()
            val once = tongue.next.matcher(m.group()).find()
            val joined = m.has("joined")
            for (end in ends(text.substring(to))) {
                val words = text.substring(to, to + end).trim()
                clause(rules, words, sure)?.let { (made, by) -> yield(Hit(made, from, to + end, words, by.notes, unless, back, once || by.once, by.lasts, joined = joined)) }
            }
        }
    }

    private fun <T> clause(rules: List<Rule<T>>, said: String, sure: Boolean, subjects: Int = 9): Pair<T, Found>? {
        for (words in listOf(trimmed(said, tongue.after), trimmed(said, tongue.ending)).distinct()) {
            if (words.isEmpty()) continue
            for (subject in tongue.subjects.take(if (sure) subjects else 1)) for (rule in fitting(rules, subject + words)) whole(rule, subject + words, sure)?.let { return it }
        }
        return null
    }

    /** The [rules] whose words these are. The same words come up in most ways to read a sentence, and to look through all rules takes long. */
    @Suppress("UNCHECKED_CAST")
    private fun <T> fitting(rules: List<Rule<T>>, text: String): List<Rule<T>> {
        if (tries[0]++ > TRIES) return emptyList()
        return fits.getOrPut(rules) { HashMap() }.getOrPut(text) { low(text).let { small -> rules.filter { it.pattern.matcher(small).matches() } } } as List<Rule<T>>
    }

    private fun <T> whole(rule: Rule<T>, text: String, sure: Boolean): Pair<T, Found>? {
        val m = rule.pattern.matcher(low(text))
        if (!m.matches()) return null
        val found = Found(m, text, this, sure)
        return rule.make(found)?.let { it to found }
    }

    private fun take(hit: Hit<*>, goesOn: Boolean = true) {
        notes += hit.notes
        // “Remind me | every evening at 9 | to take my pills” is one step, but “every day at 9 | open Spotify” is not.
        val next = low(rest.substring(hit.to)).trimStart()
        val one = goesOn && next.isNotEmpty() && hit.from > 0 && !tongue.between.matcher(low(rest.substring(hit.to))).lookingAt() && !tongue.begin.matcher(next).lookingAt()
        rest = rest.replaceRange(hit.from, hit.to, hit.leaves?.let { "\n$it\n" } ?: if (one) " " else "\n").replace(Regex(" {2,}"), " ")
    }

    private fun <T> cut(rules: List<Rule<T>>, sure: Boolean): T? = find(rules, sure).firstOrNull()?.also { take(it) }?.made
    /** “Every night at 10 tell me what I have tomorrow” is no single night, so that “tomorrow” stays in the text. */
    private fun cutDays(): List<Days> = buildList {
        others?.let(::add)
        while (size < 9) add((find(tongue.days, sure = true).firstOrNull { hit -> !hit.made.once || all { it.once || it.without } } ?: break).also { take(it) }.made)
    }

    /** Keeps [text] as it is: nothing in it is taken for a time or a condition. */
    fun quote(text: String): String = shown(text).let { words -> (QUOTE + (quotes.indexOf(words).takeIf { it >= 0 } ?: quotes.size.also { quotes += words })).toString() }

    /** With what stood in quotation marks in its place again. */
    fun shown(text: String): String = text.map { quotes.getOrNull(it - QUOTE) ?: it.toString() }.joinToString("").replace('\n', ' ').trim()

    companion object {
        /** Stands for what someone put in quotation marks, so that no rule looks for a time or a step in it. */
        const val QUOTE = '\uE000'
        const val QUOTES = "\uE000-\uE0FF"

        /** A name that isn't known here costs as much as this many letters that aren't understood, and a sentence without a step as [NOTHING]. */
        private const val GUESS = 6

        /** A long text full of “when” and “if” can be read in more ways than there is time for. The hardest sentences so far took 350. */
        private const val TRIES = 2_000
        private const val NOTHING = 40
        private val space = Regex("[\\s,;:.?!]+")
        private val colon = Regex("\\s*:\\s*(?=[$QUOTES])")
        private fun quote(c: Char) = c in QUOTE..'\uE0FF'
        private fun counts(c: Char) = c.isLetterOrDigit() || quote(c)

        /** Not the mark in a Hebrew abbreviation, which stands between two letters. The letters before it are the Hebrew “to”, “in”, “from” … */
        private val quoted = Regex("(?<!\\p{L})([בלמהוכש]{0,3}-?)\"([^\"]+)\"(?!\\p{L})")

        /** Letter by letter, so that both are equally long. */
        fun low(text: String) = String(CharArray(text.length) { text[it].lowercaseChar() })

        /** One kind of quotation mark and space, and none of the signs that aren't seen. */
        fun tidy(said: String): String = said.replace('\u05BE', '-').replace(Regex("[\\u0591-\\u05C7\\u200B-\\u200F\\u202A-\\u202E\\u2060-\\u2069]"), "")
            .replace(Regex("[’‘׳´`]"), "'").replace(Regex("[“”„«»״]"), "\"").replace(Regex("[–—−]"), "-")
            .replace(Regex("\\s+"), " ").trim().trimEnd('.', '!', '?', ',', ' ')
    }
}

/** “… and then turn it off again”: what was turned on before, or nothing if “for ten minutes” already did it. */
internal fun Found.turnIt(on: Boolean): List<Action>? {
    val mode = if (on) Toggle.ON else Toggle.OFF
    val last = before.lastOrNull { it is Action.Flashlight || it is Action.SetRadio || it is Action.SetDnd || it is Action.SetRinger || it is Action.RotateScreen }
    val next = when (last) {
        is Action.Flashlight -> last.copy(mode = mode)
        is Action.SetRadio -> last.copy(mode = mode)
        is Action.SetDnd -> last.copy(on = on)
        is Action.SetRinger -> if (on) last else last.copy(mode = RingerMode.NORMAL)
        is Action.RotateScreen -> Switch.ROTATION.turn(on)
        else -> return null
    }
    return if (next == last) emptyList() else listOf(next)
}

/** “Turn on Wi-Fi and Bluetooth, otherwise turn them off”: all of them, if there is more than one. */
internal fun Found.turnThem(on: Boolean): List<Action>? {
    val mode = if (on) Toggle.ON else Toggle.OFF
    return before.mapNotNull { when (it) { is Action.Flashlight -> it.copy(mode = mode); is Action.SetRadio -> it.copy(mode = mode); is Action.SetDnd -> it.copy(on = on); else -> null } }.distinct().takeIf { it.size > 1 } ?: turnIt(on)
}

/** Only what is possible, and it says so if that isn't what was [said]. */
internal fun Found.within(range: IntRange, said: Int, show: (Int) -> String = { if (it % 60 == 0) hours(it / 60) else duration(it) }): Int =
    said.coerceIn(range).also { if (it != said) note(t("You said %s, but it can only be %s.", show(said), show(it))) }

/** The step that undoes this one, if there is one. */
private fun Action.back(): Action? = when (this) {
    is Action.Flashlight -> if (mode == Toggle.ON) copy(mode = Toggle.OFF) else null
    is Action.SetRadio -> copy(mode = if (mode == Toggle.ON) Toggle.OFF else Toggle.ON).takeIf { mode != Toggle.TOGGLE }
    is Action.SetDnd -> copy(on = !on)
    is Action.SetRinger -> copy(mode = RingerMode.NORMAL).takeIf { mode != RingerMode.NORMAL }
    is Action.RotateScreen -> copy(way = Turn.WITH_PHONE).takeIf { way != Turn.WITH_PHONE }
    else -> null
}

// ---- What both languages make the same way ----

internal fun capital(name: String) = name.replaceFirstChar(Char::uppercase)

internal fun Found.unknown(app: String) = note(t("There is no app called “%s” here. Choose one.", capital(app)))
internal fun Found.appOr(said: String): AppRef? = known.app(said) ?: unless(sure) { unknown(said); AppRef("", "") }

/** A notification of [app], or of any if it is null. */
internal fun Found.notice(app: String?, text: String): Trigger? {
    if (app == null) return Trigger.Notification(any = true, contains = text)
    val found = known.app(app)
    return if (found != null) Trigger.Notification(listOf(found), contains = text) else unless(sure) { unknown(app); Trigger.Notification(contains = text) }
}

internal fun Found.bluetooth(devices: List<BtDevice>, connected: Boolean): Trigger {
    if (devices.isEmpty()) note(t("Any Bluetooth device starts it. Choose yours, if you like."))
    return Trigger.Bluetooth(devices, connected)
}

internal fun Found.car(connects: Boolean): Trigger = if (known.cars.isNotEmpty()) Trigger.Bluetooth(known.cars, connects) else {
    note(t("It waits for Android Auto. For a car that only has Bluetooth, choose Bluetooth instead."))
    Trigger.AndroidAuto(connects)
}

/** [name]: null if none was said. */
internal fun Found.network(name: String?, joins: Boolean): Trigger {
    // In quotation marks it is spelled as it is.
    val same = name?.let { known.network(it) ?: it.takeIf { plain(whole) != whole.trim() } }
    if (name != null && same == null) note(t("Any Wi-Fi network starts it. Choose yours, if you like."))
    return Trigger.WiFi(listOfNotNull(same), joins)
}

/** Null for what comes less often than twice a day. [allDay]: at night too; otherwise it takes the usual hours, and says so. */
internal fun Found.every(minutes: Int, allDay: Boolean, from: Int? = null): Trigger? {
    if (minutes > 12 * 60) return null
    if (minutes < OFTEN) note(t("It can't start more often than every %s.", hours(OFTEN)))
    val made = Trigger.Every(minutes.coerceAtLeast(OFTEN))
    val usual = made.window!!
    return if (allDay) made.copy(window = null) else if (from == null) made else made.copy(window = TimeWindow(from, if (from < usual.toMinute) usual.toMinute else 23 * 60 + 59))
}
private const val OFTEN = 5

/** “Three times a day” is every six hours, from the first of the usual hours to the last. */
internal fun Found.often(times: Int): Trigger? = if (times in 2..5) every(12 * 60 / (times - 1), allDay = false) else null

/** [callers]: none is anyone. */
internal fun Found.call(event: CallEvent, callers: List<String> = emptyList(), app: Boolean = false): Trigger {
    if (app) note(t("A call in any app starts it."))
    return Trigger.Call(event, callers)
}

/** Whether what started it is a notification, which can then be hidden. */
internal val Found.hasNotice: Boolean get() = when (val it = trigger) {
    is Trigger.Message, is Trigger.Email, is Trigger.Notification, is Trigger.Transaction, is Trigger.SoundRecognition -> true
    is Trigger.Call -> it.event.named
    else -> false
}

/** For good, for some [seconds], or [later] without saying how long. */
internal fun Found.hide(seconds: Int?, later: Boolean = false): Action? = if (!hasNotice) null else Action.HideNotification(
    if (seconds != null) (seconds / 60).coerceIn(1, 24 * 60) else if (later) 60.also { note(t("You didn't say how long, so it is %s.", hours(it))) } else 0,
)

/** [minutes] before the way to work. */
internal fun Found.commute(home: Place, work: Place, minutes: Int?): Trigger {
    val near = listOf(0, 5, 10, 15, 30, 60).minBy { kotlin.math.abs(it - (minutes ?: 15)) }
    return Trigger.BeforeCommute(home, work, 8, 0, if (minutes == null) near else within(near..near, minutes, ::hours))
}

/** An event of the calendar. [word]: what has to be in its title or place. [seconds]: how long before it, or null if nobody said. */
internal fun Found.event(event: CalendarEvent, word: String, seconds: Int? = null, allDay: Boolean = false): Trigger {
    val made = Trigger.Calendar(event, which = EventFilter(word, allDay = allDay))
    if (event != CalendarEvent.BEFORE) return made
    if (seconds == null) return made.also { note(t("You didn't say how long, so it is %s.", hours(it.minutes))) }
    return made.copy(minutes = within(1..DAY, (seconds + 30) / 60, ::hours))
}

/** Whether there is an event. If nobody said on which [day], it is about the whole of it where the day begins with that, and else about right now. */
internal fun Found.planned(day: CalendarDay?, yes: Boolean, word: String): Condition {
    val early = trigger.let { it is Trigger.TimeOfDay || it is Trigger.Alarm || it is Trigger.Sleep && it.phase != SleepPhase.BEDTIME }
    return Condition.InCalendar(day ?: if (early) CalendarDay.TODAY else CalendarDay.NOW, yes, EventFilter(word, allDay = word.isNotEmpty()))
}

/** “After eight”, “before six”. After midnight is only the night, and before midnight is the day until then. */
internal fun side(minute: Int, after: Boolean): Hours = when {
    minute > 0 -> if (after) Hours(TimeWindow(minute, DAY - 1)) else Hours(TimeWindow(0, minute), open = true)
    after -> Hours(TimeWindow(0, DayPart.NIGHT.window.toMinute))
    else -> Hours(TimeWindow(DayPart.NIGHT.window.toMinute, DAY - 1), open = true)
}

/** Which calendar an event is in, no word in its title tells. */
internal fun Found.anyCalendar(): String { note(t("Any event counts. Choose your calendars, if you like.")); return "" }

/** “Tell me how many meetings I have”: what no rule knows can only be said back. */
internal fun Found.unanswered() = note(t("Cuelet can't answer this. It only repeats the words."))

/** A notification without words of its own says what happened: for an event its name, and when and where it is. */
internal fun Found.tell(): Action = if (trigger is Trigger.Calendar) Action.ShowNotification(Detail.TITLE.mark, "${Detail.BEGINS.mark} ${Detail.PLACE.mark}") else Action.ShowNotification(cause)

internal fun battery(percent: Int?, way: LevelCondition): Trigger? = percent?.takeIf { it in 1..100 }?.let { Trigger.BatteryLevel(way, it) }

/** “My phone is at 20 percent” is when it falls that low, and “at 100 percent” when it gets there, unless they say that it is [less]. */
internal fun charge(percent: Int?, less: Boolean): Trigger? = battery(percent, if (less || (percent ?: 0) <= 50) LevelCondition.FALLS_BELOW else LevelCondition.EQUALS)

/** The message or whatever else started it, as a text. */
internal fun Found.whatCame(): String = when (trigger) {
    is Trigger.Message -> "${Detail.SENDER.mark}: ${Detail.MESSAGE.mark}"
    is Trigger.Email -> "${Detail.SENDER.mark}: ${Detail.SUBJECT.mark}"
    is Trigger.Transaction, is Trigger.SoundRecognition -> Detail.NOTICE.mark
    is Trigger.Call -> Detail.CALLER.mark
    is Trigger.Calendar -> "${Detail.TITLE.mark}, ${Detail.BEGINS.mark}"
    else -> "${Detail.TITLE.mark}: ${Detail.TEXT.mark}"
}

internal fun Found.whoCame(): String = when (trigger) {
    is Trigger.Message, is Trigger.Email -> Detail.SENDER.mark
    is Trigger.Call -> Detail.CALLER.mark
    else -> Detail.TITLE.mark
}
internal fun Found.copyWhatCame() = Action.CopyToClipboard(
    when (trigger) { is Trigger.Message -> Detail.MESSAGE; is Trigger.Email -> Detail.SUBJECT; is Trigger.Transaction, is Trigger.SoundRecognition -> Detail.NOTICE; is Trigger.Call -> Detail.CALLER; is Trigger.Calendar -> Detail.TITLE; else -> Detail.TEXT }.mark,
)

/** The number in [said], or null if it is a name. */
internal fun digits(said: String): String? = said.filter { it.isDigit() || it == '+' }.takeIf { it.count(Char::isDigit) >= 3 && said.none(Char::isLetter) }

/** [said], or the one a “him” or “her” means. */
private fun Found.someone(said: String?): String? {
    val sender = ((trigger as? Trigger.Message)?.senders ?: (trigger as? Trigger.Call)?.callers)?.singleOrNull()
    val name = if (said != null && said.lowercase() in pronouns) reader.person ?: sender ?: return null else said
    person = name
    return name
}
private val pronouns = setOf("him", "her", "them", "it", "ו", "ה", "הם", "הן", "לו", "לה", "להם", "להן")

internal fun Found.sms(said: String?, text: String): Action {
    val to = someone(said)
    if (to != null && digits(to) == null) note(t("Choose the number of %s.", capital(to)))
    return Action.SendSms(to?.let(::digits).orEmpty(), text, includeLocation = false)
}

internal fun Found.location(said: String?, via: SendVia): Action {
    val to = someone(said)
    if (to != null && digits(to) == null) note(t("Choose the number of %s.", capital(to)))
    return Action.SendLocation(via, to = to?.let(::digits).orEmpty(), toName = to?.takeIf { digits(it) == null }?.let(::capital).orEmpty())
}

/** Opens it, and presses Play once it is there. */
internal fun playIn(app: AppRef) = listOf(Action.OpenApp(app), Action.Wait(3), Action.Media(MediaCommand.PLAY))

private fun encode(text: String) = java.net.URLEncoder.encode(text, "UTF-8")
internal fun search(text: String) = Action.OpenUrl("https://www.google.com/search?q=" + encode(text))
internal fun searchYouTube(text: String) = Action.OpenUrl("https://www.youtube.com/results?search_query=" + encode(text))
internal fun Found.navigate(to: String, waze: Boolean): Action {
    val place = known.place(to)?.let { "${it.lat},${it.lng}" }
    return Action.OpenUrl(
        if (waze) "https://waze.com/ul?" + (if (place != null) "ll=$place" else "q=${encode(to)}") + "&navigate=yes"
        else "https://www.google.com/maps/dir/?api=1&destination=${place ?: encode(to)}&dir_action=navigate",
    )
}

/** What starts as soon as this is true, for “while”. Null if nothing does. */
private fun Condition.begins(): Trigger? = when (this) {
    is Condition.BatteryBelow -> Trigger.BatteryLevel(LevelCondition.FALLS_BELOW, percent)
    is Condition.BatteryAbove -> Trigger.BatteryLevel(LevelCondition.RISES_ABOVE, percent)
    is Condition.Charging -> Trigger.Charger(yes)
    is Condition.WifiIs -> Trigger.WiFi(listOf(ssid), true)
    is Condition.InternetVia -> if (via == Internet.WIFI) Trigger.WiFi(emptyList(), true) else null
    is Condition.DndOn -> Trigger.Focus(yes)
    is Condition.BatterySaver -> Trigger.LowPowerMode(on)
    is Condition.Airplane -> Trigger.AirplaneMode(on)
    is Condition.BluetoothConnected -> Trigger.Bluetooth(listOfNotNull(device), connected)
    is Condition.Headphones -> Trigger.Headphones(connected)
    is Condition.OnCall -> Trigger.Call(if (yes) CallEvent.BEGINS else CallEvent.ENDS)
    is Condition.AtPlace -> place?.let { if (there) Trigger.Arrive(it) else Trigger.Leave(it) }
    is Condition.AppInFront -> if (yes) Trigger.App(listOf(app)) else null
    is Condition.TimeBetween -> Trigger.TimeOfDay(window.fromMinute / 60, window.fromMinute % 60)
    else -> null
}

/** The opposite, for “unless”. Null if there is none. */
private fun Condition.not(): Condition? = when (this) {
    is Condition.BatteryAbove -> Condition.BatteryBelow(percent)
    is Condition.BatteryBelow -> Condition.BatteryAbove(percent)
    is Condition.Charging -> copy(yes = !yes)
    is Condition.DndOn -> copy(yes = !yes)
    is Condition.Weekday -> copy(days = (1..7).toSet() - days)
    is Condition.BatterySaver -> copy(on = !on)
    is Condition.Airplane -> copy(on = !on)
    is Condition.DarkMode -> copy(on = !on)
    is Condition.BluetoothConnected -> copy(connected = !connected)
    is Condition.Headphones -> copy(connected = !connected)
    is Condition.Volume -> copy(above = !above)
    is Condition.MusicPlaying -> copy(yes = !yes)
    is Condition.OnCall -> copy(yes = !yes)
    is Condition.AtPlace -> copy(there = !there)
    is Condition.Locked -> copy(yes = !yes)
    is Condition.AppInFront -> copy(yes = !yes)
    is Condition.InCalendar -> copy(yes = !yes)
    else -> null
}

/** The step that makes this true, for “turn it off” after it. */
private fun Condition.thing(): Action? = when (this) {
    is Condition.DndOn -> Action.SetDnd(yes)
    is Condition.BatterySaver -> Switch.SAVER.turn(on)
    is Condition.Airplane -> Switch.AIRPLANE.turn(on)
    is Condition.DarkMode -> Switch.DARK.turn(on)
    else -> null
}

/** Where someone only says “louder” or “quieter”. */
internal fun Found.about(percent: Int): Int { note(t("You didn't say how much, so it is %d%%.", percent)); return percent }

/** What can be turned on and off. */
internal enum class Switch { WIFI, BLUETOOTH, DATA, AIRPLANE, DND, FLASHLIGHT, SILENT, SOUND, DARK, SAVER, ROTATION }

/** Whether its step can turn it to the other side. For the rest it would need to know which side that is. */
internal val Switch.toggles: Boolean get() = this != Switch.DND && this != Switch.SILENT && this != Switch.SOUND && this != Switch.ROTATION

internal fun Switch.turn(on: Boolean?): Action {
    val mode = when (on) { true -> Toggle.ON; false -> Toggle.OFF; null -> Toggle.TOGGLE }
    return when (this) {
        Switch.WIFI -> Action.SetRadio(Radio.WIFI, mode)
        Switch.BLUETOOTH -> Action.SetRadio(Radio.BLUETOOTH, mode)
        Switch.DATA -> Action.SetRadio(Radio.MOBILE_DATA, mode)
        Switch.AIRPLANE -> Action.SetRadio(Radio.AIRPLANE, mode)
        Switch.DND -> Action.SetDnd(on != false)
        Switch.FLASHLIGHT -> Action.Flashlight(mode)
        Switch.SILENT -> Action.SetRinger(if (on == false) RingerMode.NORMAL else RingerMode.SILENT)
        Switch.SOUND -> Action.SetRinger(if (on == false) RingerMode.SILENT else RingerMode.NORMAL)
        Switch.DARK -> Action.SetRadio(Radio.DARK_MODE, mode)
        Switch.SAVER -> Action.SetRadio(Radio.BATTERY_SAVER, mode)
        Switch.ROTATION -> Action.RotateScreen(if (on == false) Turn.UPRIGHT else Turn.WITH_PHONE)
    }
}
