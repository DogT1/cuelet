package com.tuvin.pixelautomations.voice

import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.model.AlarmEvent
import com.tuvin.pixelautomations.model.AppRef
import com.tuvin.pixelautomations.model.Apps
import com.tuvin.pixelautomations.model.BtDevice
import com.tuvin.pixelautomations.model.CalendarDay
import com.tuvin.pixelautomations.model.CalendarEvent
import com.tuvin.pixelautomations.model.CallEvent
import com.tuvin.pixelautomations.model.Condition
import com.tuvin.pixelautomations.model.Detail
import com.tuvin.pixelautomations.model.Internet
import com.tuvin.pixelautomations.model.LevelCondition
import com.tuvin.pixelautomations.model.MediaCommand
import com.tuvin.pixelautomations.model.Place
import com.tuvin.pixelautomations.model.RingerMode
import com.tuvin.pixelautomations.model.SendVia
import com.tuvin.pixelautomations.model.SleepPhase
import com.tuvin.pixelautomations.model.SolarEvent
import com.tuvin.pixelautomations.model.TimeWindow
import com.tuvin.pixelautomations.model.Toggle
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.model.Turn
import com.tuvin.pixelautomations.model.VolumeStream
import com.tuvin.pixelautomations.setup.t
import java.util.regex.Pattern
import kotlin.math.roundToInt

/** How to say it in English. */
internal object English : Tongue() {
    override val examples = listOf(
        "When I get home, turn on Wi-Fi and turn the ringer on",
        "Every weekday at 7, tell me the time and how full the battery is",
        "When the battery falls below 20 percent, turn the brightness down to 10 percent",
        "At 11 pm turn on do not disturb and set an alarm for 7",
        "When Dana sends me a message, read it out loud",
        "When a meeting begins, set the phone to vibrate",
        "Turn on the flashlight for five minutes",
    )

    /** The edges of a word. Android and Java don't agree on what a word is, so the letters are named. */
    private const val L = """(?<![\p{L}\p{N}'])"""
    private const val R = """(?![\p{L}\p{N}])"""
    private const val Q = "[${Reader.QUOTES}]"

    // ---- Numbers, times and lengths ----

    private val ones = ("zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen " +
        "eighteen nineteen").split(' ')
    private val tens = "twenty thirty forty fifty sixty seventy eighty ninety".split(' ')
    private val NUM = """(?:\d+|(?:${tens.joinToString("|")})(?:[ -](?:${ones.subList(1, 10).joinToString("|")}))?|${ones.reversed().joinToString("|")}|(?:a |one )?hundred)"""

    private fun number(said: String): Int? = said.trim().toIntOrNull() ?: if ("hundred" in said) 100 else said.trim().split(' ', '-').sumOf { word ->
        ones.indexOf(word).takeIf { it >= 0 } ?: tens.indexOf(word).takeIf { it >= 0 }?.let { (it + 2) * 10 } ?: return null
    }

    private const val AP = """(?:[ap]\.? ?m(?:\.|$R))"""
    private const val UNIT = """(?:seconds?|secs?|minutes?|mins?|hours?|hrs?)"""
    private const val PART = """(?:(?:in the |this |the )?(?:early )?(?:morning|afternoon|evening)|(?:at |in the |late at )?night|tonight|of an? (?:morning|afternoon|evening|night))"""
    private val TIME = """(?:(?:(?:half|(?:a )?quarter|$NUM)(?: minutes?)? (?:past|after|to|before|till|til) $NUM|half $NUM|\d{1,2}[:.]\d{2}|\d{3,4}(?= ?$AP)|(?!\d?00$R)\d{3,4}$R(?! ?(?:%|percent|$UNIT$R))|$NUM(?: (?:oh |o )?$NUM$R)?(?: ?o'?clock)?)(?: ?$AP)?|noon|midday|midnight)$R(?! ?(?:%|percent|per cent|$UNIT$R))(?: $PART$R)?"""
    private val exact = Pattern.compile("""(\d{1,2})(?:[:.](\d{2})|(\d{2}))?""")
    private val about = Pattern.compile("""(half|(?:a )?quarter|$NUM)(?: minutes?)? (past|after|to|before|till|til) ($NUM)|half ($NUM)""")
    private val spoken = Pattern.compile("""($NUM)(?: (?:oh |o )?($NUM))?""")

    /** “7:30 am”, “half past seven”, “ten to nine”, “seven thirty in the evening”. */
    private fun time(said: String): Pair<Moment, DayPart?>? {
        val part = part(said)
        val text = said.replace(Regex("""(?: |^)$PART$R"""), "").trim()
        if (text.startsWith("midnight")) return Moment(0, 0, true) to null
        if (text.startsWith("noon") || text.startsWith("midday")) return Moment(12, 0, true) to null
        val half = Regex(AP).find(text)?.value?.first()
        val clock = text.replace(Regex(""" ?$AP"""), "").replace(Regex(""" ?o'?clock"""), "").trim()
        val (h, m) = exact.matcher(clock).run { if (matches()) group(1)!!.toInt() to (group(2) ?: group(3) ?: "0").toInt() else null }
            ?: about.matcher(clock).run {
                if (!matches()) return@run null
                // “Half seven” is half past seven.
                if (group(4) != null) return@run (number(group(4)!!) ?: return null) to 30
                val off = when { group(1) == "half" -> 30; "quarter" in group(1)!! -> 15; else -> number(group(1)!!) ?: return null }
                val hour = number(group(3)!!) ?: return null
                if (group(2) in listOf("past", "after")) hour to off else (if (hour == 0) 23 else hour - 1) to 60 - off
            }
            ?: spoken.matcher(clock).run { if (matches()) (number(group(1)!!) ?: return null) to (group(2)?.let(::number) ?: 0) else null }
            ?: return null
        if (h > 24 || m > 59) return null
        return when {
            half == 'a' -> Moment(if (h == 12) 0 else h % 24, m, true)
            half == 'p' -> Moment(if (h in 1..11) h + 12 else h % 24, m, true)
            // “07:30” and “19:30” leave no doubt.
            h == 0 || h > 12 || clock.startsWith("0") -> Moment(h % 24, m, true)
            else -> Moment(h, m, false)
        } to part
    }

    private fun part(said: String): DayPart? = when {
        "morning" in said -> DayPart.MORNING
        "afternoon" in said -> DayPart.NOON
        "evening" in said -> DayPart.EVENING
        "night" in said && "midnight" !in said -> DayPart.NIGHT
        else -> null
    }

    private val LONG = """(?:(?:half an?|(?:a )?half|(?:a )?quarter(?: of(?: an)?)?|one and a half|a couple(?: of)?|a few|an?|\d+\.\d+|$NUM)(?: and a half)?[ -]$UNIT(?: and a half)?(?:(?:,? and|,)? $NUM $UNIT)?)$R"""
    private val piece = Pattern.compile("""(?:(half(?: an?)?|(?:a )?quarter(?: of(?: an)?)?|one and a half|(?:a )?couple(?: of)?|(?:a )?few|other|an?|\d+\.\d+|$NUM)( and a half)?[ -])?($UNIT)( and a half)?""")

    /** “ten minutes”, “an hour and a half”, “2 minutes and 30 seconds”. */
    private fun seconds(said: String): Int? {
        val m = piece.matcher(said)
        var sum = 0.0
        while (m.find()) {
            val n = m.group(1) ?: "a"
            val many = when {
                n == "a" || n == "an" -> 1.0
                n == "one and a half" -> 1.5
                "half" in n -> 0.5
                "quarter" in n -> 0.25
                // “Every other hour”
                "couple" in n || n == "other" -> 2.0
                "few" in n -> if (m.group(3)!!.startsWith("h")) 3.0 else 5.0
                else -> n.toDoubleOrNull() ?: number(n)?.toDouble() ?: return null
            } + if (m.group(2) != null || m.group(4) != null) 0.5 else 0.0
            sum += many * when (m.group(3)!!.first()) { 'h' -> 3600; 'm' -> 60; else -> 1 }
        }
        return sum.roundToInt().takeIf { it > 0 }
    }

    // ---- What is in a calendar ----

    private const val DIARY = """(?:(?:(?:google|outlook) )?calendar|schedule|agenda|diary|planner)"""
    private const val MEET = """(?:events?|meetings?|appointments?|appts?)"""
    /** What people have in their calendar and call by its own name; and those that are a place as well: “when I'm at the dentist” is about where one is. */
    private const val HELD = """(?:lessons?|class(?:es)?|lectures?|seminars?|tutorials?|workshops?|webinars?|exams?|interviews?|flights?|rehearsals?|practice|sessions?|choir|mass|weddings?|funerals?|part(?:y|ies)|concerts?|conferences?|stand-?ups?|scrum|retro|presentations?|therapy|physio(?:therapy)?|shifts?|demos?|syncs?|retrospectives?|kick-?offs?|briefings?|huddles?|town ?halls?|midterms?|recitals?|study (?:hall|group|session)s?|catch-?ups?|field trips?|(?:client|customer|site|home) visits?|1:1s?|one[- ]on[- ]ones?|""" +
        """pilates|zumba|ballet|karate|judo|football|soccer|tennis|basketball)"""
    private const val SPOT = """(?:dentist|doctors?|gp|vet|hair ?dressers?|barbers?|chiropodist|optician|hospital|clinic|school|nursery|kindergarten|church|labs?)"""
    /** Those that last a day or more: without the all-day ones none of them would be found. */
    private const val WHOLE = """(?:birthdays?|anniversar(?:y|ies)|holidays?|vacations?|days? off|deadlines?|trips?)"""
    private const val ANY = """(?:an?|the|my|our|any|every|each|all|some|another|one|of|new|next|upcoming|scheduled|planned|single|calendar|google|outlook)"""

    // ---- Days ----

    private const val DAY = """(?:mon|tues?|wed(?:nes)?|thu(?:rs?)?|fri|sat(?:ur)?|sun)(?:days?)?"""
    private const val DAYS = """(?:weekdays?|work ?days?|working days?|business days?|school days?|weekends?|$DAY)"""
    private val dayStarts = listOf("mon", "tue", "wed", "thu", "fri", "sat", "sun")
    private val dayRange = Pattern.compile("""($DAY)(?: (?:to|through|thru|till|until) |-)($DAY)""")

    private fun Found.dayNumbers(said: String): Set<Int> = buildSet {
        fun of(name: String) = dayStarts.indexOfFirst { name.startsWith(it) } + 1
        val text = dayRange.matcher(said).let { m ->
            if (!m.find()) return@let said
            val (from, to) = of(m.group(1)!!) to of(m.group(2)!!)
            addAll(generateSequence(from) { it % 7 + 1 }.takeWhile { size < 7 }.take((to - from + 7) % 7 + 1))
            said.removeRange(m.start(), m.end())
        }
        if (Regex("weekday|work|business|school").containsMatchIn(text)) addAll(known.workdays)
        if ("weekend" in text) addAll((1..7).toSet() - known.workdays)
        Regex(DAY).findAll(text.replace(Regex("week(days?|ends?)"), "")).forEach { add(of(it.value)) }
    }

    private val elsewhen = Regex("\\d|$L(?:$NUM|noon|midnight|when(?:ever)?|if|once|after|before|as|every|each|at|until|while|alarm|wake|text|message|say|tell|remind|reply|notif\\p{L}*|show|copy|ask)$R", RegexOption.IGNORE_CASE)
    override val days = listOf(
        Rule("""$L(?:,? ?(?:but |and )?(?:except(?: for)?|excluding|other than|apart from|never|not|without))(?: on| over| at| during)?(?: the)? (?<days>$DAYS(?:(?:,| and| or|, and|, or) $DAYS)*)$R""") {
            Days(dayNumbers(this["days"]!!.lowercase()), without = true)
        },
        Rule("""$L(?:only |just )?(?:(?:on|every|each|from|at|over)(?: single)? )(?:the )?(?<days>$DAYS(?:(?:(?: to| through| thru| till| until|,| and| or|, and| and on| and every|, every) |-)$DAYS)*)(?: (?<part>morning|afternoon|evening|night)s?)?$R""") {
            Days(dayNumbers(this["days"]!!.lowercase()), this["part"]?.lowercase()?.let(::part))
        },
        // “Turn off Wi-Fi at night”, where nothing else says when
        Rule("""$L(?:in the (?<part>morning|afternoon|evening)|at (?<night>night)) ?(?=$|\n)""") {
            if (elsewhen.containsMatchIn(earlier)) null else Days(emptySet(), part((this["part"] ?: this["night"])!!.lowercase()))
        },
        // “Weekdays at 7”, “Mondays and Wednesdays”, “Sunday through Thursday”
        Rule("""$L(?<days>(?:weekdays|work ?days|weekends|$DAY(?: (?:to|through|thru|till|until) |-)$DAY|(?:mon|tues|wednes|thurs|fri|satur|sun)days)(?:(?:,| and|, and) $DAYS)*)(?: (?<part>morning|afternoon|evening|night)s?)?$R""") {
            Days(dayNumbers(this["days"]!!.lowercase()), this["part"]?.lowercase()?.let(::part))
        },
        Rule("""(?:^|\n|(?<=$L(?:remind|wake|tell|text|call) me )) ?(?<days>$DAY(?:(?:,| and|, and) $DAY)*)(?: (?<part>morning|afternoon|evening|night)s?)?$R""") {
            Days(dayNumbers(this["days"]!!.lowercase()), this["part"]?.lowercase()?.let(::part))
        },
        Rule("""$L(?:(?:every|each) (?:single )?day|every ?day|daily|once (?:a|per|every|each) day|(?:each|every)(?: single)? (?<part>morning|afternoon|evening|night)|(?:in the )(?<parts>mornings|afternoons|evenings)|nightly)$R""") {
            val said = this["part"] ?: this["parts"]
            Days(emptySet(), if (said != null) part(said.lowercase()) else null)
        },
        Rule("""$L(?:(?:just|only)(?: for)? )?(?:today(?!')|the day after (?<after>tomorrow)|(?<next>tomorrow)(?!')(?: (?<part>morning|afternoon|evening|night))?|(?<now>tonight|this (?:morning|afternoon|evening)))$R""") {
            if (inWords.containsMatchIn(earlier) || (goingBack.containsMatchIn(earlier) && elsewhen.containsMatchIn(earlier)) || asked()) return@Rule null
            val ahead = if (has("after")) 2L else if (has("next")) 1L else 0L
            Days(if (ahead > 0) setOf(known.now().plusDays(ahead).dayOfWeek.value) else emptySet(), (this["part"] ?: this["now"])?.lowercase()?.let(::part), once = true)
        },
        Rule("""$L(?:(?:(?:all|the whole|the entire) night(?: long)?|(?:throughout|through|during|for) the night)|overnight)$R""") { Days(emptySet(), DayPart.NIGHT, lasts = true) },
        Rule("""$L(?:(?:just|only)(?: for)? )?(?:on )?(?:this coming|the coming|coming|this|the next|next) (?<day>$DAY|weekend)(?: (?<part>morning|afternoon|evening|night))?$R""") {
            if (inWords.containsMatchIn(earlier)) null else Days(dayNumbers(this["day"]!!.lowercase()), this["part"]?.lowercase()?.let(::part), once = true)
        },
    )
    /** “If I have a meeting | tomorrow”, “if | tomorrow | I have a meeting”, “tell me my first meeting | today”: the day belongs to that. */
    private const val PLAN = "(?:$DIARY|$MEET|$HELD|$WHOLE|planned|scheduled|booked|(?:i|we)(?:'ve| have)(?: got)? (?:$ANY )*$SPOT)"
    private val asking = Regex("$L(?:if|unless|in case|provided|as long as|and(?= (?:i|we|there|nothing|something|no|(?:my|our|the) $DIARY (?:is|has|says|shows))$R)|(?:every|each|daily|weekdays|at $TIME)$R[^\n]*? when(?:ever)?)$R[^,;\n]*$L$PLAN$R[^,;\n]*$|$L(?:(?:on|in|for) (?:my|the) $DIARY|(?:next|first) $MEET|(?:tell|read|give|say)(?: to)?(?: me| us)? (?:(?:my|the|our) (?:$DIARY|meetings|appointments|events)|what i(?: have|'ve got)(?: planned| scheduled)?)(?: for)?)[ ,]*$", RegexOption.IGNORE_CASE)
    private val asks = Regex("$L(?:if|unless|in case|and),? ?$", RegexOption.IGNORE_CASE)
    /** “If I have a meeting with Dana | at 9, wake me up at 7” */
    private val booked = Regex("$L(?:if|unless|in case|when(?:ever)?) [^,;\n]*$L$PLAN(?: (?!(?:$BEGIN|(?:start|begin|end|finish)\\p{L}*|is|at|and|or|then|i|we|you|it)$R)[\\p{L}'-]+){0,4} $", RegexOption.IGNORE_CASE)
    /** “Wake me up at 7 if I have class, otherwise | at 9” */
    private val elseWake = Regex("$L(?:wake|alarm)$R[^;]*$L(?:otherwise|or else|else|if not),? $", RegexOption.IGNORE_CASE)
    private val asked = Regex("^,? (?:i|we|there|my|nothing|something)$R[^,;\n]*$L$PLAN$R", RegexOption.IGNORE_CASE)
    private val having = Regex("$L(?:when(?:ever)?|once) (?:i|we|there)$R[^,;\n]*$L$PLAN(?: planned| scheduled| booked)?[ ,]*$", RegexOption.IGNORE_CASE)
    private fun Found.asked() = asking.containsMatchIn(earlier) || has("next") && having.containsMatchIn(earlier) || asks.containsMatchIn(earlier) && asked.containsMatchIn(later)

    /** “… and turn it off again | tomorrow morning”: that is when it ends. */
    private val goingBack = Regex("$L(?:until|till|back|on|off|again|normal|unmute|(?:it|they) (?:was|were)|(?:show|bring) (?:it|them)(?: to me)?)[ ,]*$", RegexOption.IGNORE_CASE)

    /** “Text Dana that I'll be home at 8”: the time is a part of what is said. */
    private val inWords = Regex("""$L(?:text|sms|message|whatsapp|reply|answer|respond|say|says|saying|announce|tell)$R.*$L(?:i'll|i will|i'm|i am|we'll|we will|we're|you're|see you|meet|let's|he's|she's|it's|dinner|lunch|is|be)$R[^,;\n]*$""", RegexOption.IGNORE_CASE)
    /** “Set the volume at 730”: no time either. */
    private val howMuch = Regex("$L(?:volume|brightness|level)(?: \\S+)? $", RegexOption.IGNORE_CASE)
    override val times = listOf(
        // Not the time in “set an alarm for 7”, which is no start but a part of the step.
        Rule("""(?<!alarm |alarm clock |wake me |me up |timer )$L(?:when(?:ever)? )?(?:(?:at|around|about|by|@|it's|it is|it gets|the clock (?:hits|strikes|reaches)) )(?:exactly |about |around |precisely )?(?<at>$TIME)""") {
            weak = booked.containsMatchIn(earlier.takeLast(200))
            if (inWords.containsMatchIn(earlier) || howMuch.containsMatchIn(earlier) || elseWake.containsMatchIn(earlier)) null else time(this["at"]!!.lowercase())
        },
        Rule("""(?:^|\n) ?(?<at>(?:\d{1,2}[:.]\d{2}|$NUM(?= ?(?:$AP|o'?clock)))(?: ?o'?clock)?(?: ?$AP)?)$R(?: $PART$R)?""") { time(this["at"]!!.lowercase()) },
        // “Close TikTok 11pm”
        Rule("""(?<!for |alarm |up |until |till |before |after |between |and |from |to |than |at |around |about |by |[-:.])$L(?<at>(?:\d{1,2}[:.]\d{2}|\d{1,2}) ?$AP)""") {
            if (inWords.containsMatchIn(earlier)) null else time(this["at"]!!.lowercase())
        },
    )

    private const val SUN = """(?:sunrise|sun rise|dawn|daybreak|sunset|sun set|sundown|dusk|the sun (?:rises|comes up|sets|goes down)|(?:it )?gets (?:dark|light))"""
    override val sun = listOf(
        Rule("""$L(?:(?<off>$LONG) (?<way>before|after) |(?:at|around|by|when(?:ever)?|once|after|before|every|each) (?:every |the )?)(?<sun>$SUN)$R""") {
            val rises = Regex("rise|dawn|break|comes up|light").containsMatchIn(this["sun"]!!.lowercase())
            val minutes = this["off"]?.let { seconds(it.lowercase()) ?: return@Rule null }?.let { said -> ((said / 60.0 / 15).roundToInt() * 15).coerceIn(15, 60).let { within(it * 60..it * 60, said) / 60 } } ?: 0
            Trigger.TimeOfDay(
                0, 0, solar = if (rises) SolarEvent.SUNRISE else SolarEvent.SUNSET,
                offsetMinutes = if (this["way"]?.lowercase() == "before") -minutes else minutes,
            )
        },
    )

    private fun Found.fromTo(): Span? =
        if (howMuch.containsMatchIn(earlier)) null else time(this["from"]!!.lowercase())?.let { from -> time(this["to"]!!.lowercase())?.let { to -> Span(from, to) } }
    /** “… but not at night” */
    private const val ONLY = """(?:$L(?<not>(?:but |and )?(?:not|never|except(?: for)?|excluding|apart from|other than|without) )|$L(?:but )?(?:only )?)"""
    override val windows = listOf(
        Rule("""(?<!it's |it is |time is |time's )$ONLY(?:between|from) (?<from>$TIME) (?:and|to|till|until) (?<to>$TIME)""") { fromTo()?.hours()?.let { if (has("not")) it.others() else it } },
        Rule("""(?<!it's |it is |time is |time's )$ONLY(?<way>after|before) (?<at>$TIME)""") {
            val at = time(this["at"]!!.lowercase())?.let { it.first.on(it.second) } ?: return@Rule null
            val minute = at.hour * 60 + at.minute
            side(minute, (this["way"]!!.lowercase() == "after") != has("not"))
        },
        Rule("""$ONLY(?:(?:in the |during the |this )(?<part>morning|afternoon|evening|day|night)|(?:at |during the |late at )(?<night>night))$R""") {
            (if (this["part"]?.lowercase() == "day") TimeWindow(7 * 60, 20 * 60) else part((this["part"] ?: this["night"])!!.lowercase())?.window)?.let { Hours(it) }?.let { if (has("not")) it.others() else it }
        },
    )
    /** Without a “from” only at the beginning, or if it says “am” or “pm”. */
    override val span = Rule(
        """(?<!it's |it is |time is |time's )(?:$L(?:only )?(?:between|from) |(?:(?:^|\n) ?|$L(?=\d[\d:.]* ?$AP))(?!$TIME and ))(?<from>$TIME)(?: (?:to|till|til|until|through|and) | ?- ?)(?<to>$TIME)""",
    ) { fromTo() }
    // Not in “mute my phone at 10 and at 7 unmute it”
    override val twice = Rule("""$L(?:at|around|about|by|@) (?<from>$TIME) and (?:again )?(?:(?:at|around|about|by|@) )?(?<to>$TIME)(?=(?<then>,? (?:please )?(?:$BEGIN)$R)?)""") {
        if (inWords.containsMatchIn(earlier) || has("then") && doing.containsMatchIn(earlier)) null else fromTo()
    }
    private val doing = Regex("(?<!$L(?:an?|the|my|our|no|any|i|we) )$L(?:$BEGIN)$R", RegexOption.IGNORE_CASE)
    override val long = Rule("""$L(?:and (?:keep|leave) (?:it|them) (?:that way|like that|on|off) )?for (?:(?:like|about|around|just|only|exactly|at least|the next) )*(?<long>$LONG)""") { seconds(this["long"]!!.lowercase()) }
    private const val MONTH = """(?:jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?|sept?(?:ember)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)"""
    private const val OF = """(?: (?:of|in))?(?: (?:the|this|next|every|each|my) (?:month|year)| $MONTH$R)"""
    override val stray = listOf(
        // “Wake me up at 7, but if I'm sick at 9”, as it is turned round below: nobody knows that here, so the first time is the one that counts
        Rule("""${L}if (?<given>[^,;\n]+?) wake me up (?<other>at $TIME[^,;\n]*), otherwise (?<one>at $TIME)(?=[\s.!]*$)""") {
            if (reader.knows(this["given"]!!)) null else { leaves = "wake me up ${this["one"]}"; "if ${this["given"]} ${this["other"]}" }
        },
        // “On the 15th”, “may 5th”, “the first day of every month”
        Rule("""$L(?:(?:on|by|from|every|each) )?(?:the )?(?:\d{1,2}(?:st|nd|rd|th)$R(?: day)?(?:$OF)?|\d{1,2} (?:of )?$MONTH$R|(?:first|last|second|third)(?: day)?$OF|$MONTH (?:the )?\d{1,2}(?:st|nd|rd|th)?$R)(?:,? \d{4})?$R|$L(?:on )the (?:first|last)$R(?= at|$|\n| and| to )""") {
            if (inWords.containsMatchIn(earlier)) null else whole.trim()
        },
        // “Twenty minutes before my first meeting”
        Rule("""$L$ABOUT$LONG (?:before|after) ${occasion(SHORT)}$R""") { if (inWords.containsMatchIn(earlier) || which() != null) null else whole.trim() },
        // “Every other day”, “once a month”
        Rule("""$L(?:(?:every|each) (?:(?:other|second|third|fourth|two|three|four|five|six|ten|\d+) (?:days?|nights?|mornings?|evenings?|weeks?|months?|years?|$DAY)|months?|years?|week(?! on| at| every| days?$R))|(?:once|twice|$NUM times|a few times|several times) (?:an?|per|every|each) (?:week|month|year)|""" +
            """(?:[6-9]|\d\d|six|seven|eight|nine|ten|a few|several|many) times (?:an?|per|every|each) day|(?:every|each) (?:2[4-9]|[3-9]\d|twenty[- ]four|forty[- ]eight) hours|bi-?weekly|monthly|yearly|annually|weekly|fortnightly)$R""") { if (inWords.containsMatchIn(earlier)) null else whole.trim() },
        // “Before and after the lesson”
        Rule("""$L(?:before|after) (?:and|or)(?= (?:before|after) (?:$ANY )*(?:$KIND )??(?:$MEET|$HELD|$SPOT)$R)""") { whole },
        // “I have an exam tomorrow at 9, wake me up at 6”: the exam only says which day that is
        Rule("""(?:^|\n) ?(?<said>(?:(?:today|tomorrow|tonight|(?:on|this) $DAY),? )?(?:$GOT(?: (?!$STEP)[^\s,;]+)*? $EVENT|(?:my|our) (?:$KIND ){0,2}?$EVENT(?:'s| is| starts| begins| leaves))$R(?: (?!$STEP)[^\s,;]+)*?)(?:,? so|,? and|,|;|\.)? (?=(?:please )?(?:$WAKE|remind (?:me|us))$R[^\n]* (?:(?:at|for|by|around) $TIME|tonight|this evening|tomorrow|on $DAY$R))""") {
            // “I have class every Monday, …” is for all of them. For an alarm “tomorrow” is nothing new.
            val often = frequent.find(this["said"]!!)?.value
            val day = (often?.takeUnless { repeated.containsMatchIn(later) } ?: single.find(this["said"]!!)?.value)?.lowercase()?.takeUnless { single.containsMatchIn(later) || it == "tomorrow" && wakes.containsMatchIn(later) }?.replace(Regex("^(?:this|(?:on )?next) (?=$DAY$)"), "on ")
            leaves = day.orEmpty()
            once = often == null && !repeated.containsMatchIn(later)
            this["said"]
        },
    )
    override val later = Rule("""$L(?:(?:in|after) (?:like |about |around |exactly |another )?(?<long>$LONG)(?: from now)?|(?<from>$LONG) from now)$R""") { seconds((this["long"] ?: this["from"])!!.lowercase()) }

    // ---- What starts it ----

    private const val BEGIN = "open|launch|start|run|play|pause|resume|stop|skip|turn|switch|toggle|enable|disable|activate|deactivate|set|put|pop(?! up)|change|mute|unmute|shut|" +
        "silence|raise|lower|increase|decrease|dim|brighten|say|speak|announce|tell|read|remind|notify|alert|warn|show|send|share|text|message|reply|answer|respond|give|hit|press|" +
        "vibrate|buzz|flash|blink|keep|hide|dismiss|snooze|copy|wait|wake|take|snap|capture|record|lock|call|dial|navigate|nav|close|kill|quit|force|make|let me know|go to|visit|search|google(?! (?:wallet|pay|maps|photos|drive|play|chrome|assistant|calendar))|ask|have|pop up|unlock|order|book|move"
    private const val NAMED = "(?:whatsapp|telegram|slack|discord|signal|sms|text|chat|gmail|mail|e-mail|new)"
    override val begin: Pattern = Pattern.compile(
        """(?<!(?<![\p{L}])(?:to|the|a|an|my|your|our|of|not|don't|never|i|you|we|that|is|for|this|voice|it's|(?:i|we|you|he|she|they)'(?:ll|d)|can't|won't|didn't|couldn't|the screen|my screen|will|can|could|would|should|must|may|might|be|you please|$NAMED) )$L(?!(?<=$L(?:phone|mobile|cell|device|it|be|ringer|ringtone|ringing|sound) on )(?:vibrate|ring|mute)$R|(?<=$L(?:rotation|rotate|orientation|portrait|landscape) )lock$R|(?<=$L(?:should|must|to|will|can) only )vibrate$R)""" +
            // “Silence calls”, “a phone call”: there a call isn't something to do
            """(?!(?<=$L(?:silence|mute|block|reject|decline|answer|ignore|incoming|missed|phone|all|any|every|\d) )calls?$R)""" +
            // “Text her call me at eight”, “… please call me”: nor there; and “an hour later show it again” is one
            """(?!(?<=$L(?:please|(?:text|sms|message|tell) \p{L}{2,15}) )(?<!(?:arrives|comes|in|from) )call$R)(?!(?<=$L(?:later|hours?|minutes?) )(?:show|bring|remind|give)(?: me)?(?: of| about)? (?:it|them|that(?! (?!again$R)\p{L}))$R)(?:(?!says?$R)(?:$BEGIN)(?:e?s)?|(?<!(?<![\p{L}])(?:to|not|don't|never|i|you|we|that|which|(?:messages?|texts?|e-?mails?|notifications?|sms)(?: from \p{L}{1,15})?) )says?)$R""" +
            // “Wi-Fi off | Bluetooth off”, “play Spotify | vol 60”
            """|(?<=$L(?:on|off|up|down) )(?<!$L(?:turn|turns|switch|switches|put|puts|shut|shuts|flip|is|goes|kicks) (?:on|off|up|down) )(?:wi-?fi|bluetooth|brightness|volume|vol|data|mobile data|dnd|do not disturb|airplane|ringer|flashlight|torch)$R|(?<!$L(?:the|my|media|ring|alarm|music|notification|ringer|to|max|full|turn|set|put) )${L}vol(?:ume)?(?= (?:\d|up|down|to|max|on|at))""",
    )
    private const val WIFI = """wi-? ?fi"""
    private const val PHONE = "(?:phone|mobile(?: phone)?|cell ?phone|cell|device|smartphone|handset)"
    /** “I'd love it if my phone would”, “I want it to”, “I need” */
    private const val WISH = """(?:i|we)(?:'d| would| should)?(?: really| also| just)? (?:want|like|love|need|prefer|appreciate)(?: it)?(?: (?:(?:you|it|cuelet|(?:my|the) $PHONE) )?to| that| if (?:you|it|cuelet|(?:my|the) $PHONE)(?: (?:would|could|can))?)?"""
    private const val LIKE = "(?:louder|quieter|softer|brighter|darker|dimmer|silent|bright|dark|dim|loud|quiet|vibrate|go|a (?:bit|little|lot))"
    private const val FILL = """(?:(?:and|but|then|please|just|also|automatically|always|every ?time|each time|$WISH|(?:i|we)(?:'d| would) be (?:very |so |really |most )?(?:grateful|happy|glad|pleased)(?: if)?(?: (?:you|it|(?:my|the) $PHONE) (?:would|could))?|""" +
        """(?:can|could|would|will|may) (?:you|it|we|cuelet|(?:my|the) $PHONE)|be so kind as to|be a (?:dear|love|darling|star) and|(?:(?:you|it|cuelet|(?:my|the) $PHONE) )?(?:should|must|will|has to|needs to|can|could|shall|would)|""" +
        """(?:make|have|set|fix) it (?:so|such)(?: that)?|make sure(?: that)?(?: (?:you|to|it))?|(?:make|have|let|get) (?:it|cuelet|(?:my|the) $PHONE)(?: to)?(?! $LIKE)|cuelet|maybe|kindly|""" +
        """immediately|to|hey|okay|ok|hi|hello|yo|so|well|right|now|first|finally|basically|listen|(?:(?:can|could) you )?(?:make|create|build|add|set up|give|i want|i need|i'd like)(?: me)? (?:a |an )?(?:new )?(?:shortcut|automation|routine|rule)""" +
        """(?: (?:that|which|to|so that|for|where|and))?)(?:,|(?= |$)) ?)"""
    override val before: Pattern = Pattern.compile("""[\s,;.:?!-]*(?:$FILL[\s,]*)*""")
    private const val POLITE = "please|for me|to me|automatically|right away|straight away|immediately|at once|as well|too|if you (?:would|could|can|don't mind)|if possible|(?:would|will|could|can) you|there's a (?:dear|love|darling|good \\p{L}+)|or something|for example|for instance|and"
    override val after: Pattern = Pattern.compile("""[\s,;.!?:]*(?:$L(?:$POLITE)[\s,;.!?]*)*$""")
    override val ending: Pattern = Pattern.compile("""[\s,;.!?:]*(?:$L(?:$POLITE|then|but|again|also|now|thanks|thank you|cheers|okay|ok|yeah|so|first|afterwards)[\s,;.!?]*)*$""")
    override val verb: Pattern = Pattern.compile("""(?:(?:turn|switch|put|shut) (?:on|off|up|down)|(?:$BEGIN))$R""")
    override val subjects = listOf("", "i ", "i'm ")
    override val commands: Pattern = Pattern.compile("(?:leave|take|stop|keep|put|turn|switch)$R")
    override val reason: Pattern = Pattern.compile("""[\s,]+(?:because|cause|since|so that|so (?:i|we|he|she|they|it|my|the|no ?one|nobody|everyone)|in order to|to avoid|(?:i|we)(?: really| just|'ve)? (?:need|have|want|got) to|(?:i'm|we're|i am) (?:going|trying|about) to)$R""")
    override val instead: Pattern = Pattern.compile("""sorry|scratch|rather|meant|actually|wait""")
    override val more: Pattern = Pattern.compile("""(?:(?<=$L(?:$MEET|$HELD) )in (?:about |less than |under )?$LONG|(?:says|saying|contains|containing|includes|about|from|which|has|with|of|that (?:says|contains|has|reads|includes)|messages? (?:from|on|in|that|with|about|saying|arrives|comes)|(?<=$L(?:whatsapp|telegram|text|sms|chat|slack|discord|signal) )messages?|(?<=$L(?:in|on|of|from|to) )(?:it|them|there))$R)""")
    override val dangling: Pattern = Pattern.compile("""$L(?:with|from|at|to|the|an?|my|of|and|or|about|by|via|says|saying|contains|containing|that|into|(?:shows|sends|gives|posts)(?: me| us)?|gets?|receives?|have|is|are|should|must|should be|must be|the words?)$""")
    override val goesOn: Pattern = Pattern.compile("""\s*(?:(?:to|that|about|saying|of)$R|for $LONG)""")

    private val third = Regex("^(?:(?:it|cuelet|(?:my|the) $PHONE) )?((?:$BEGIN)(?=e?s )|(?:$BEGIN)(?= ))", RegexOption.IGNORE_CASE)
    override fun order(step: String): String = third.find(step)?.let { it.groupValues[1] + step.substring(step.indexOf(' ', it.range.last)) } ?: should(step) ?: step

    /** “The music should pause” is “pause the music”. Not in “text Mom the music should pause”, which begins with something to do. */
    private val ought = Regex("^(?!(?:$BEGIN|i|you|we|he|she|they|it|this|that|there|who|what)(?:e?s)?$R)(?<what>[\\p{L}\\d'-]+(?: [\\p{L}\\d'-]+){0,3}?) (?:should|must|(?:has|have|needs?|ought|(?:is|are) supposed) to)(?: (?:just|also|then|always|automatically|immediately))* " +
        "(?:(?<rings>ring|sound|go off)|(?:(?:be|go|get|turn|switch)(?: (?:turned|switched))? )?(?<way>on|off)|(?<act>pause|stop|resume|play|start|continue|open|close|lock|vibrate)(?: playing| up)?|(?<on>keep(?: on)? (?:playing|going)|carry on(?: playing)?|go on playing)|(?<state>be|go|get|turn|become|stay|remain)(?: set)?(?: (?:to|at|on))? (?<how>.+))(?<rest> (?:in|after|for) .+)?$", RegexOption.IGNORE_CASE)
    private val settable = Regex("$THING|(?:the |my )?(?:$PHONE|$STREAM|screen|display)", RegexOption.IGNORE_CASE)
    private fun should(step: String): String? = step.takeIf { " should" in it || " must" in it || " to " in it }?.let(ought::find)?.groups?.let { said ->
        val (what, state) = said["what"]!!.value to said["state"]?.value?.lowercase()
        if (state != null && !settable.matches(what)) return null
        when {
            // Only an alarm rings when it goes off.
            said["rings"] != null -> if (what.endsWith("alarm", ignoreCase = true)) "sound the alarm" else if (said["rings"]!!.value.endsWith("off", ignoreCase = true)) "turn off $what" else return null
            said["way"] != null -> "turn ${said["way"]!!.value} $what"
            said["act"] != null -> "${said["act"]!!.value} $what"
            said["on"] != null -> "continue $what"
            // “The screen should stay on” is known as it is.
            state == "stay" || state == "remain" -> "keep $what ${said["how"]!!.value}"
            else -> said["how"]!!.value.let { if (Regex("(?:up|down)(?: .*)?", RegexOption.IGNORE_CASE).matches(it)) "turn $what $it" else "set $what to $it" }
        } + said["rest"]?.value.orEmpty()
    }

    private val sounds = Regex("$L(?:oh(?=,? (?:and|also|but)$R)|u+m+|u+h+|uhm|e+rm?|hm+|you know|i mean(?=,))$R,? ?", RegexOption.IGNORE_CASE)
    /** “I'm always forgetting this so when …”, “I need help with this one” */
    private val chatter = Regex("""^(?:(?:(?:hey|ok|okay|so|well),? )?(?:i|i'm|we|my|this)$R[^,;.\n]{3,60}?,? so (?=(?:when|whenever|every|if|at|once|on)$R)|(?:hey |so |ok )?(?:i need (?:some |your )?help with (?:this|that|something)(?: one)?|quick one|new one|here's (?:one|another))[,.:]? )""", RegexOption.IGNORE_CASE)
    /** “At the gym, like when I get there” */
    private val there = Regex("""${L}at (?<place>(?:the |my )?[\p{L}' ]{2,25}?),? (?:like |and )?(when(?:ever)?|once|as soon as) i(?:'m| get| arrive| am)?(?: there)$R""", RegexOption.IGNORE_CASE)
    /** “At 7, no wait, make it 7:30” */
    private val rather = Regex("""$TIME[\s,.]+(?:(?:oh|uh|no|sorry|wait|actually|i mean|i meant|or rather|scratch that|make that|make it)$R[\s,.]*)+(?=(?:(?:at|to|for|by) )?$TIME)(?:(?:at|to|for|by) )?""", RegexOption.IGNORE_CASE)
    /** “When Dad calls or Mom calls” */
    private val both = Regex(" (?:calls|rings|texts)(?: me)?(?= or (?:my )?\\p{L}+ (?:calls|rings|texts)$R)", RegexOption.IGNORE_CASE)
    /** “Remind me, please, to …” */
    private val please = Regex("""($L(?:$BEGIN)(?: me| us)?),? please$R,?(?= )""", RegexOption.IGNORE_CASE)
    /** What is written: “text my wife when I leave work” doesn't say it. “When will you be home” does. */
    private const val OWN = """(?!(?:when(?:ever)?|if|every|while|once|after|before) (?!(?:will|are|is|do|does|can|could|should|did|was|were)$R))"""

    /** “Remind me when I'm at home to drink water” */
    private val amid = Regex("($L(?:me|us) (?:every (?:$NUM )?(?:hours?|minutes?|day) )?)((?:when|while|if) i(?:'m| am) (?:(?:at |in )?(?:home|work|school|the (?:office|gym|car))|driving|walking|working)) (to .+)$", RegexOption.IGNORE_CASE)
    /** “Before tomorrow's meeting” is before the meeting tomorrow, and “when the meeting tomorrow starts” is tomorrow when it starts. */
    private val whose = Regex("($L(?:before|after|during|when(?:ever)?|once|if|(?:of|about)(?=.* (?:before(?:hand)?|earlier|in advance|ahead)$R)) )(?:(today|tomorrow|tonight)|($DAY))'s ((?:$KIND )??(?:$MEET|$HELD))$R", RegexOption.IGNORE_CASE)
    private val onDay = Regex("($L(?:when(?:ever)?|once|if) (?:(?:the|my|our) )?(?:$KIND )??(?:$MEET|$HELD)) (today|tomorrow|tonight|on $DAY)(?=$BEGUN|$ENDED)", RegexOption.IGNORE_CASE)
    /** “My Tuesday meeting” is the one on Tuesday. */
    private val weekly = Regex("($L(?:before|after|during|when(?:ever)?|once|if|until|till) (?:my|the|our)) ((?:mon|tues|wednes|thurs|fri|satur|sun)day)((?: $KIND){0,2}? (?:$MEET|$HELD))$R", RegexOption.IGNORE_CASE)

    private const val GOT = """(?:i|we)(?:'ve| have)(?: got)?"""
    private const val EVENT = """(?:$MEET|$HELD|$SPOT|$WHOLE)"""
    private const val WAKE = """(?:wake (?:me|us)(?: up)?|(?:set|put|make) (?:(?:an?|the|my) )?alarm(?: clock)?)"""
    /** Where something to do begins: “a call” and “my run” are none. */
    private const val STEP = """(?<!$L(?:an?|the|my|our|no|any|i|we) )(?:$BEGIN)$R"""
    private val single = Regex("$L(?:today|the day after tomorrow|tomorrow|tonight|this evening|this weekend|(?:on|this|(?:on )?next) $DAY)$R", RegexOption.IGNORE_CASE)
    private const val EVERY = """(?:weekdays|work ?days|school days|weekends|(?:mon|tues|wednes|thurs|fri|satur|sun)days)"""
    private val frequent = Regex("$L(?:(?:every|each)(?: single)? (?:day|morning|afternoon|evening|night|$DAYS(?:(?:,| and|, and)(?: every)? $DAYS)*)|daily|(?:(?:on|over|at) )?(?:the )?$EVERY(?:(?:,| and|, and)(?: on)? $EVERY)*)$R", RegexOption.IGNORE_CASE)
    private val repeated = Regex("$L(?:every|each|daily|nightly|weekends?|\\p{L}+days)$R", RegexOption.IGNORE_CASE)
    private val EARLY = """($LONG|(?:an?|one|the) (?:day|week)|$NUM days) (?:before(?:hand)?|earlier|in advance|ahead(?: of time)?|prior)(?: (?:it|that))?"""
    /** “Remind me an hour before if I have a meeting” */
    private val turned = Regex("^((?:please )?(?:$BEGIN)$R[^,;\n]*? $EARLY),? ((?:if|when(?:ever)?) $GOT [^,;\n]*$L$EVENT$R[^,;\n]*)$", RegexOption.IGNORE_CASE)
    /** “I have a dentist appointment at 5, remind me an hour before”: that is an hour before the appointment. */
    private val advance = Regex("^(?:(?:if|when(?:ever)?|(?:every|each) time) )?(?:(today|tomorrow|tonight|(?:on|this) $DAY),? )?$GOT ([^,;\n]*?$L$EVENT$R[^,;\n]*?),? (?:so )?((?:please )?(?:$BEGIN)$R[^\n]*?) $EARLY( (?:to|that|about) [^\n]+|,? (?:and|then) (?=(?:$BEGIN)$R)[^\n]+)?[\\s.!]*$", RegexOption.IGNORE_CASE)
    /** “Wake me up at 7, or at 6 if I have an exam”, “…, but if I have an exam at 6”: first the question, and then both times. */
    private val either = Regex(
        """(?<!$L(?:if|unless) [^\n]{0,80})$L$WAKE((?: (?!(?:at|for|if|when(?:ever)?|or|but|and)$R)\p{L}+)*) (?:at|for) ($TIME)((?: (?!(?:if|when(?:ever)?|or|but|and|otherwise|with|called|saying)$R)\p{L}+)*),? """ +
            """(?:(?:or|but)(?: (?:at|for))? ($TIME) (?:if|when(?:ever)?|on (?:the )?days (?:when|that)) ([^,;\n]+?)|(?:but|and) (?:if|when(?:ever)?) (?!not$R)((?:(?!$L$STEP)[^,;\n])+?),?(?: then)?(?:(?: (?:$WAKE|(?:set|make|change) it))? (?:at|for|to)| make it) ($TIME))(?: (?:on )?(?:that|the same) (?:morning|day))?[\s.!]*$""",
        RegexOption.IGNORE_CASE,
    )
    private val midweek = Regex("$L(?:during|throughout) the (?:work ?)?week(?![- ]?end)$R", RegexOption.IGNORE_CASE)
    /** “Wake me up at 7 on weekdays and 9 on weekends” */
    private val hourly = Regex("($L(?:(?:at|for) $TIME$R[^;\n]*?,? (?:and|but|or)|(?:wake|alarm)$R[^;\n]*? (?:at|for) $TIME$R[^;\n]*?,) )(?=$TIME (?:on|over) (?:the )?$DAYS(?:(?:,| and|, and) $DAYS)*(?:[\\s.!]*$|,? (?:(?:and|but|or) )?(?:(?:at|for) )?$TIME (?:on|over) ))", RegexOption.IGNORE_CASE)
    /** “Set an alarm for 7, but for 9 on weekends” */
    private val again = Regex("$L(?:set|put|make) (?:(?:an?|the|my) )?alarm(?: clock)? (?:for|at|to) ($TIME)([^,;\n]*?,? (?:but|and|or) (?:(?:on|over|every) (?:the )?$DAYS[^,;\n]*? )?)(?:for|at|to|make it) (?=$TIME)(?=[^\n]*$DAYS|(?<=$DAYS (?:for|at|to|make it) ))", RegexOption.IGNORE_CASE)
    private val wakes = Regex("$L$WAKE(?: (?!(?:at|for)$R)\\p{L}+){0,3} (?:at|for|to|by|around) $TIME", RegexOption.IGNORE_CASE)
    /** “When I have a flight wake me up at 4”: it has to ask that at four, and not when the flight begins. */
    private const val WHEN = """(?:on (?:the )?days (?:when|that|where)|when(?:ever)?|(?:every|each) time)(?= $GOT [^,;\n]*?$L$EVENT$R"""
    private val dayFirst = Regex("((?:^|[,;\n]|$L(?:and|but)$R)(?:(?!$L$STEP)[^,;\n]){0,40}?)$L$WHEN(?:(?!$L$STEP|$L(?:and|then|but)$R)[^\n])*?$L$WAKE$R)", RegexOption.IGNORE_CASE)
    private val dayLast = Regex("($L$WAKE(?: (?!(?:at|for)$R)\\p{L}+){0,3} (?:at|for|to|by|around) $TIME(?: (?!(?:and|or|but|on|when(?:ever)?|if|then)$R)[\\p{L}']+){0,3},? )$WHEN)", RegexOption.IGNORE_CASE)
    // ---- A second time for some days ----

    private const val DAYLIST = """$DAYS(?:(?:,|,? (?:and|or)(?: on)?) $DAYS)*"""
    /** “…, but don't wake me on weekends”, “… and on Saturdays don't wake me at all”: as “except” */
    private const val SPARED = """(?:please )?(?:do not|don't|dont|never|not)(?: (?:wake (?:me|us)(?: up)?|do (?:it|that|this)|run(?: (?:it|this))?|ring|remind (?:me|us)|bother (?:me|us)))"""
    private val spared = Regex("(?:,? (?:but|and)|,) $SPARED(?: at all)? (?=(?:on|over|at) (?:the )?$DAYS)", RegexOption.IGNORE_CASE)
    private val sparing = Regex("(?:,? (?:but|and)|,) ((?:on|over|at) (?:the )?$DAYLIST),? (?:$SPARED|not|never)(?: at all)?(?=[\\s.!]*$)", RegexOption.IGNORE_CASE)
    /** “… and on Friday do it at 8”, “… except Wednesday when it should be 7:30”, “… but on Mondays at 9 because I start later” */
    private val moved = Regex("(?:,? (?:(?:and|but|or|only|just|then|except(?: for)?) )+|, )((?:on|over|at|every) )?((?:the )?$DAYLIST),?((?: (?:then|when|where|which|so|it|that|should|be|is|it's|make|do|set|put|change|move|have|start|run|already|only|please|instead))*)(?: (?:at|to|for))? ($TIME)(,? (?:because|'?cause|cuz|since|as i|so i|so that i)$R[^\n]*)?[\\s.!]*$", RegexOption.IGNORE_CASE)
    private const val OTHERS = """(?:(?:(?:on|for|during|over) )?(?:(?:all (?:of )?)?(?:the |my )?(?:other|remaining) (?:week ?|work ?)?days|any other day|the rest(?: of the (?:week|days|time))?)|otherwise)"""
    override val remaining: Pattern = Pattern.compile("""(?:\s*[,\n]\s*|\s+)(?:(?:and|but|or|then) )*(?<said>$OTHERS,? (?:(?:make|do) it |it should be |then )?(?:at |for |to )?$TIME|(?:at|for|to) $TIME,? $OTHERS)[\s.!]*$""")
    override val often: Pattern = Pattern.compile("""$L(?:$EVERY|every|each)$R""")
    override val always: Pattern = Pattern.compile("""$L(?:every ?time|each time|whenever|any ?time|always|(?:text|message|tell|send|write)(?: to)? (?:her|him|them|back)|(?<!$L(?:i|we|you|to|will|i'll|we'll) )(?:reply|respond|answer|say|says|saying|announce))$R""")

    // ---- Other words for the same ----

    /** “I need to get up at 6 on Friday”, if that is all */
    private val rise = Regex("^(?=[^\n]*$L(?:at|for|around) $TIME)(?:(?:i|we)(?:'d like| would like|'ve got| have got| have| need| want| must| should| got)?(?: to)? (?:get up|wake up|be up|be awake)|get (?:me|us) up)$R(?=(?:(?!$L$STEP)[^\n])*$)", RegexOption.IGNORE_CASE)
    /** “Text Dana | Thursday at 5” */
    private val dayAfter = Regex("($L(?:text|message|sms|whatsapp|e-?mail|call) (?:my )?(?!(?:me|us|on|every|each|next|this|last|the|by|until|from)$R)\\p{L}+(?: (?:on|via|by|over) (?:whatsapp|telegram|signal|sms))?) (?=(?:mon|tues|wednes|thurs|fri|satur|sun)day (?:(?:morning|afternoon|evening|night) )?(?:at|around|by) $TIME)", RegexOption.IGNORE_CASE)
    /** “Text Mom | tonight | that I'm late” */
    private val saidWhen = Regex("(^|[,;] ?|$L(?:and|then) )((?:please )?(?:text|message|sms|whatsapp) (?:my )?(?!(?:me|us)$R)\\p{L}+) (tonight|today|tomorrow(?: (?:morning|afternoon|evening|night))?)(?= that$R)", RegexOption.IGNORE_CASE)
    /** “When Mom calls next, …” */
    private val nextTime = Regex("^(?:when(?:ever)?|once) ((?:(?!$L$STEP)[^,;\n]){3,40}?) next(?=,| (?:please )?(?:$BEGIN)$R)", RegexOption.IGNORE_CASE)
    /** “In the morning at 6:45” */
    private val partFirst = Regex("$L(in the (?:morning|afternoon|evening)|at night),? (at $TIME)$R(?! (?:in the|at night|this))", RegexOption.IGNORE_CASE)
    /** “Somebody's birthday” is any. */
    private val whoever = Regex("$L(?:someone|somebody|anyone|anybody|a friend)(?: else)?'s (?=$WHOLE$R)", RegexOption.IGNORE_CASE)
    private fun reworded(said: String): String = said.replace(rise, "wake me up").replace(dayAfter, "$1 on ").replace(saidWhen, "$1$3 $2").replace(nextTime, "the next time $1").replace(partFirst, "$2 $1").replace(whoever, "a ")
        .replace(spared, " except ").replace(sparing, " except $1")
        .replace(moved) { hit -> hit.groupValues.run { if (get(3).isBlank() && get(5).isEmpty()) hit.value else " but ${get(1).ifEmpty { "on " }}${get(2)} at ${get(4)}" } }
    private fun ordered(said: String): String = said.replace(turned, "$3, $1").replace(advance) { it.groupValues.run { "${get(4)} before ${get(2)} ${get(1)}".trim() + ", ${get(3)}${get(5)}" } }
        .replace(either) { it.groupValues.run { "${get(1)}${get(3)} if ${get(5)}${get(6)} wake me up at ${get(4)}${get(7)}, otherwise at ${get(2)}" }.trim() }
        .let { if (wakes.containsMatchIn(it)) it.replace(dayFirst, "$1if").replace(dayLast, "$1if") else it }.replace(midweek, "on weekdays").replace(hourly, "$1at ").replace(hourly, "$1at ").replace(again, "wake me up at $1$2at ")

    /** “Tell me how many meetings I have” */
    private val question = Regex("^(?:tell (?:me|us)|let (?:me|us) know|notify me|announce)(?: about| of)? (?:what|which|who|when|where|how|whether|if)$R", RegexOption.IGNORE_CASE)

    /** “At 7 a.m. open Slack”: no sentence ends there. */
    private val dots = Regex("(?<=\\d ?)([AaPp])\\. ?[Mm](?:\\.(?! \\p{Lu}))?(?!\\p{L})")

    /** “Remind me at 8: call Mom”, “text Dana at 8: I'm on my way” */
    private val noted = Regex("($L(?:remind (?:me|us))(?:$R(?:(?!$L(?:to|that|about|of)$R)[^:\n]|:(?=\\d)){0,50}?)?) ?: +(?!(?:to|that|about)$R)", RegexOption.IGNORE_CASE)
    private val written = Regex("($L(?:text|message|sms|send|write|say|note|reminder|notification|alert)$R(?:(?!$L(?:that|saying|the|i|we|you|he|she|it|they|there)$R)[^:\n]|:(?=\\d)){0,60}? (?:$TIME|$DAYS|tomorrow|today|tonight|daily|morning|afternoon|evening|night)) ?: +", RegexOption.IGNORE_CASE)

    override fun clean(said: String): String = ordered(
        reworded(said.replace(dots, "$1m").replace(sounds, "")).replace(noted, "$1 to ").replace(written, "$1 ").replace(whose) { it.groupValues.let { (_, before, day, name, event) -> "${before}the $event ${day.ifEmpty { "on $name" }}" } }.replace(weekly, "$1$3 on $2").replace(onDay, "$2 $1").replace(amid, "$1$3 $2").replace(sounds, "").replace(both, "").replace(rather, "").replace(please, "$1").replace(chatter, "").replace(there) { "${it.groupValues[2]} I get to ${it.groups["place"]!!.value}" }.trim())

    // “Every Monday at 8 remind me that the trash is picked up on Tuesday”: where a text begins, and what in it says a day
    private val telling = Regex("(?<!$L(?:an?|the|new|any|every|each|my|whatsapp|telegram) )$L(?:(?:remind|tell|notify) (?:my )?\\p{L}+(?:[^,;.\n]{0,60}?) (?:to|that|about|of)|say(?:ing|s)?|announce|(?<writes>(?:text|sms|message) (?:my )?\\p{L}+(?:(?: (?:at|on|every|each|tomorrow|today|tonight|next) [^,;.\n]{0,40}?)? that)?|reply(?: (?:with|that|saying))?)) ", RegexOption.IGNORE_CASE)
    private val oneDay = Regex("$L(?<soon>(?:at|around|by) $TIME )?(?:(?:on|by|from|until|till|before|after|this|next) )*(?:(?:mon|tues|wednes|thurs|fri|satur|sun)day|tomorrow|today|tonight)(?: (?:morning|afternoon|evening|night))?$R(?!')(?<at> (?:at|around|by) $TIME)?", RegexOption.IGNORE_CASE)
    private val dated = Regex("$L(?:$DAYS|tomorrow|today|tonight|daily|(?:every|each) (?:single )?(?:day|morning|afternoon|evening|night))$R", RegexOption.IGNORE_CASE)
    private val starts = Regex("$L(?:when(?:ever)?|once|if|as soon as|every|each|at $TIME)$R", RegexOption.IGNORE_CASE)
    /** “… that the party is | on Friday” */
    private val being = Regex("(?:$L(?:is|are|was|were|be|due|starts?|begins?|ends?|opens?|closes?)|\\p{L}'s) $", RegexOption.IGNORE_CASE)
    private val someone = Regex("$L(?:i|we|you|he|she|they|it|there)(?:'\\p{L}+)?$R", RegexOption.IGNORE_CASE)
    /** “Every day at 4 remind me that | the bank closes at 5, and at 1 on Fridays” */
    private val toldHours = Regex("$L(?:when(?:ever)?|once|every|each|daily|at $TIME|on $DAY)$R[^\n]*?${L}that (?<day>[^\n]*?$L(?:at|until|till|by|from|is) $TIME(?: [\\p{L}']+){0,3}?(?:,? (?:and|but|or)|,) (?:(?:at|until|till|from) $TIME (?:(?:on|over) )?(?:the )?$DAYLIST|(?:on|over) (?:the )?$DAYLIST(?: (?:at|until|till|from))? $TIME))[\\s.!]*$", RegexOption.IGNORE_CASE)
    override fun theirs(said: String): IntRange? {
        toldHours.find(said)?.groups?.get("day")?.let { return it.range }
        val text = telling.find(said) ?: return null
        val (before, from) = said.substring(0, text.range.last + 1) to text.range.last + 1
        return oneDay.findAll(said, from).firstOrNull { day ->
            val words = said.substring(from, day.range.first)
            val that = words.isEmpty() && before.endsWith("that ", ignoreCase = true) || words.endsWith(" that ", ignoreCase = true)
            // “… and on Friday”, “… but only on Friday” and what comes after another step or start are no part of it.
            if (Regex("$L(?:and|or|but|not|only|just|except|every|each|when(?:ever)?|if|alarm|timer|through|to|once)(?: \\p{L}+)? $|[,;\n]", RegexOption.IGNORE_CASE).containsMatchIn(words.takeLast(30)) || dated.containsMatchIn(words) || asking.containsMatchIn(words)) return@firstOrNull false
            when {
                // “Say today is a good day”
                that || words.isBlank() && Regex(" (?:is|was|will|i|we)$R", RegexOption.IGNORE_CASE).matchesAt(said, day.range.last + 1) -> true
                being.containsMatchIn(words) && (dated.containsMatchIn(before) || starts.containsMatchIn(before)) -> true
                words.isBlank() || (day.groups["at"] ?: day.groups["soon"]) != null && !Regex("$L$TIME$R", RegexOption.IGNORE_CASE).containsMatchIn(before) -> false
                dated.containsMatchIn(before) -> true
                else -> starts.containsMatchIn(before) && (Regex("$L(?:for|of|about) $", RegexOption.IGNORE_CASE).containsMatchIn(words) || text.groups["writes"] != null && someone.containsMatchIn(words))
            }
        }?.range
    }

    override val whenever: Pattern = Pattern.compile(
        """(?<!only )$L(?:but )?(?:(?:when(?:ever)?|once|as soon as|every ?time(?: that)?|each time(?: that)?|any ?time(?: that)?|the (?:moment|second|minute)(?: that)?|right after|just after|after(?! (?:that|this|an? (?!(?:missed |new |phone )?(?:call|text|message|e-?mail)$R)|$NUM ))) |(?:up)?on (?=arriv|leav|gett))""" +
            """|$L(?:only |just )?(?:the )?(?:very )?next time(?: that| when)? """,
    )
    override val next: Pattern = Pattern.compile("next time")
    /** Not in “vibrate just once”, nor in “only once I'm home”. */
    override val once: Pattern = Pattern.compile(
        """[\s,]*(?<!(?:vibrate|buzz|ring|rings|flash|blink|beep) )$L(?:(?:but |and )?(?:(?:do|run) (?:it|this) )?(?:only |just )(?:for )?(?:once|(?:this|the|one|a single|that)(?: one)? time|this once)|(?:for )?one time only|(?:and )?(?:then )?never again|""" +
            """a single time|(?:do|run) (?:it|this) once)$R(?! (?:an?|per|every|each|in|i|i'm|the|my|we|it|it's|he|she|they)$R)""",
    )
    override val whether: Pattern = Pattern.compile("""(?<!only )$L(?:if|in case|should(?= (?:an?|the|my|i) )) """)
    override val waking: Pattern = Pattern.compile("""${L}wake (?:me|us)$R""")
    override val besides: Pattern = Pattern.compile("""(?:\s*[,\n]\s*|\s+(?=(?:but|and|or)$R))(?:(?:but|and|or|only|just|then|also)\s+)*""")
    override val given: Pattern = Pattern.compile("""\n *(?:and|with|while|but) |(?<!${L}even )$L(?<joined>but |and )?(?:only (?:if|when|while|on condition that)|if|while|as long as|in case|provided(?: that)?|unless|except (?:if|when)|not (?:if|when)|when(?:ever)?(?= (?:i have|i've got|there's|there is) [^,;\n]*tomorrow)|when i'm not(?= )) """)
    override val unless: Pattern = Pattern.compile("""unless|except|not""")
    override val back: Pattern = Pattern.compile("""only|unless|except|not (?:if|when)|as long as|provided""")

    // ---- How long it lasts ----

    private const val IT = """(?:it(?: all)?|them(?: all)?|that|this|those|these|(?:all )?(?:the |my |those |these )?(?:things|settings?|changes)|stuff|everything|all(?: of (?:it|them|that))?|both(?: of them)?|the (?:rest|screen)|my screen)"""
    private const val THING = """(?:(?:the|my) )?(?:(?:(?:media|music|ring(?:er|tone|ing)?|notifications?|alarm|phone|screen) )?(?:volume|brightness|sound|rotation|orientation|time-? ?out)|ringer|ringtone|$WIFI|blue ?tooth|(?:(?:mobile|cellular) )?data|""" +
        """do not disturb|dnd|(?:airplane|flight|dark|silent|night|vibrate) mode|battery saver|flash ?light|torch|light)"""
    private const val WHAT = """(?:$IT|(?<what>$THING)|(?<phone>(?:the |my )$PHONE))"""
    /** “… to how it was”, “to normal” */
    private const val WAS = """(?:(?:like|as) before|(?:(?:in|on)?to )?(?:exactly )?(?:the way|how|what(?:ever)?|where|as|like) (?:it|they|everything|things|that|i)(?:'d| had)? (?:was|were|been|set|used to be|(?:had )?(?:it|them|everything) set)(?: (?:before(?:hand)?|earlier|originally|at first))?)"""
    private const val NORMAL = """(?:(?:in|on)?to )(?:(?:the|its|their|my) )?(?:normal|usual|old|previous|original|default|earlier|last|regular)(?: (?:state|settings?|values?|level|mode|volume|brightness|self|one|way))?"""
    private const val AGAIN = """(?: again)?(?: (?:afterwards?|after (?:that|this)|later(?: on)?|after(?=[\s,.]*$)|at the end|in the end))?$R"""
    private const val PUT = """(?:put|set|change|turn|switch|bring|move|get|take|make|return|reset|restore|revert|flip|go|goes|going)s?"""
    override val undo: Pattern = Pattern.compile(
        """$L(?:$PUT(?: back)? $WHAT(?: back)? (?:$WAS|$NORMAL)|$PUT $IT back(?! (?:on|off|up|down|in|to|into|onto|upright)$R)|$PUT back(?: (?:$WAS|$NORMAL)| $IT)|(?:restore|undo|reset|revert)(?: $IT| (?:the |my )?(?:old|previous|original|normal|usual|last) (?:settings?|state|volume|brightness|mode))?|""" +
            """(?:(?:then|is|are|be|it|everything) )?back (?:$WAS|$NORMAL)|temporarily)$AGAIN""",
    )
    /** “… and leave it like that until” */
    override val until: Pattern = Pattern.compile(
        """$L(?:(?:and |then )?(?:(?:keep|leave|hold|have) (?:it|them|everything|that|things) (?:that way|like that|like this|so|there|on|off|up|down|silent|quiet)|(?:(?:it|and) )?(?:should )?stays? (?:that way|like that|so|on|off|silent|quiet)) )?(?:(?:only|just) )?(?:up )?(?:until|till|'?til) """,
    )
    override val reverse: Pattern = Pattern.compile(
        """$L(?<what>(?:turn|switch|put|set|bring|take|get|flip)s? (?:(?:$IT|$THING|(?:the |my )?$PHONE) (?:back )?(?:on|off|up|down|upright)(?: (?:loud|silent|vibrate|ring|normal))?(?: mode)?|(?:back )?(?:on|off|up|down) (?:$IT|$THING))|""" +
            """(?:un-?mute|unsilence|enable|disable|activate|deactivate|stop|end)s?(?: (?:$IT|$THING|(?:the |my )?$PHONE))?|$THING (?:back )?(?:on|off|up|down)|(?:turn|switch) (?:back )?(?:on|off)(?=[\s,.]*$)|rotate (?:it )?back)$AGAIN""",
    )
    override val clock = Rule("""(?:(?:at|by|around|about) )?(?<at>$TIME)(?: (?:(?:on )?the (?:next|following) (?:day|morning)|tomorrow(?: morning)?))?""") { time(this["at"]!!.lowercase()) }
    override val morning: Pattern = Pattern.compile(
        """(?:(?:in|by|first thing in) )?(?:the |early )?(?:(?:next|following|tomorrow|early) )?(?:morning|next day|following day)$R|(?:at |by )?sunrise$R|tomorrow$R|(?:when(?:ever)? |once |as soon as |after )?(?:i(?:'m| am)? (?:wake up|get up|up|awake|wake)|my alarm(?: clock)?(?: (?:goes off|rings|stops))?|the sun (?:comes up|rises|is up)|it (?:gets|is) light)$R""",
    )
    override val over: Pattern = Pattern.compile(
        """(?:(?:it|that|this|everything|(?:the|my) (?:call|workout|work ?out|movie|film|show|game|run|walk|ride|drive|trip|video|nap|sleep|training|app|$MEET|$HELD|$SPOT))(?:'s| is| has)? (?:all )?(?:over|done|finished|ended|through|ends?|stops?|finish(?:es)?|gets? (?:over|out)|lets? out|closes|closed|off|gone|disconnects?|disconnected|leaves|unplugged)|""" +
            // “… and back to normal after the call”
            """(?:the|my) (?:call|workout|work ?out|movie|film|show|game|run|walk|ride|drive|trip|training|$MEET|$HELD|$SPOT)|""" +
            """(?:(?:i|we)(?:'m| am|'re| are|'ve| have)? )?(?:all )?(?:done|finished|finish|through|leave|leaving|left|out|gone|off|stop|hang up|hung up|un-?plug|un-?plugged|disconnect|close|closed|exit|quit|go|going|get out|come out|head out|walk out|switch away|no longer (?:there|in it|using it|on it)|not (?:there|in it|using it|on it) any ?more)""" +
            """(?: (?:of )?(?:it|there|that|again|the (?:place|app|building|phone|charger|cable|call|movie)|my phone))?(?: with (?:it|that|the app))?)""",
    )
    override val reminding: Pattern = Pattern.compile("""$L(?:remind|reminders?|don't let me forget|nudge)$R""")
    override val during: Pattern = Pattern.compile("""(?<!${L}even )$L(?:but |and )?(?:only |just )?(?:while|whilst|(?:for )?(?:as|so) long as|(?:for )?the (?:whole|entire) time(?: that)?|all the time(?: that)?|during|throughout|(?<!(?:'m|am|'re|are|is|'s|be|not) )(?:in|for|at)(?= (?:$ANY$R )*(?:$KIND )?(?:events|meetings|appointments|lessons|classes|lectures|interviews|exams)$R| (?:every|each|any)(?: single)? (?:$KIND )?(?:event|meeting|appointment|lesson|class|lecture|interview|exam)$R)) """)
    /** “A call”, “my workout”: what can start is also what goes on. */
    override val meanwhile: List<Rule<Trigger>> = listOf(
        Rule("""(?:i'm |we're |i am )?(?:an? |the |any |every |each |my |all )?$CALL|(?:i'm |i am )?(?:on (?:the|my) phone|(?:talking|speaking)(?: on (?:the|my) phone)?)""") { called(CallEvent.BEGINS) },
        Rule("""(?:(?:i'm |i am |(?:(?:my|the) )?$PHONE is )?(?:connected to|using|on|in)|i use) (?:android auto|car ?play)|(?:android auto|car ?play) (?:is )?(?:connected|on|running|active|open)""") { Trigger.AndroidAuto(true) },
        Rule("""(?:i'm |i am )?(?:asleep|sleeping|in bed)|(?:my |the )?(?:sleep|bed ?time)""") { Trigger.Sleep(SleepPhase.BEDTIME) },
        Rule("""(?:i'm |i am |we're )?(?:driving|(?:in|on) (?:the|my|a) (?:car|truck|van))|(?:my |the |a |every |any )?(?:drives?|car rides?)""") { car(true) },
        Rule("""(?:i'm |i am |we're )?(?:(?:at|in|on|doing) )?(?:an? |the |my |any |every |each )?(?<sport>$SPORT)(?: session)?""") { Trigger.Workout(sports(this["sport"]!!.lowercase()), starts = true) },
        Rule("""(?:(?:i'm|i am|we're|we are)(?: currently| still)* (?:(?<at>in|at)|on|attending|having) |(?:i have|i've got|i've|there's|there is) |(?:in|at) )?${occasion()}(?: (?:is (?:on|in progress|running|going on|happening)|lasts|runs|goes on))?""") { if (has("at") && placed()) null else calendar(CalendarEvent.BEGINS) },
        Rule("""(?:i'm |i am )?(?:watching|playing|reading|browsing|scrolling(?: through)?|listening to) (?<app>.+?)""") { known.app(this["app"]!!)?.let { Trigger.App(listOf(it)) } },
    )

    override val then: Pattern = Pattern.compile("""[\s,.;]+(?:and )?(?:then|after that|afterwards|next(?! (?:week|month|year|time|day|to|door|spring|summer|autumn|fall|winter|$DAY)$R)|finally)\s+|[.;](?=\s)|\n""")
    private const val ME = """(?:(?:i|we|you|(?:my|the) $PHONE|it)(?:'m|'ve|'re|'s)?(?: am| have| has| is| just| finally| first| get| gets| normally| usually)* )"""
    private const val ON = """(?:turns?|is turned|gets turned|goes|is switched|switches|is|comes|is set|are|are turned|has been turned|has been switched)"""
    /** “… kicks in”, “… ends”, for what has no “on” or “off” in it. */
    private const val STARTS = """(?:kicks in|activates|is activated|is enabled|starts|begins)"""
    private const val ENDS = """(?:ends|stops|is over|is deactivated|is disabled|deactivates)"""
    private const val NEW = """(?: ?(?:any|an?|the|some)$R)?(?: new)? ?"""
    /** “My headphones aren't connected” is when they disconnect. */
    private const val GONE = """(?:(?:aren't|isn't|are not|is not|ain't|not|are no longer|is no longer|no longer|(?:are|is) not) (?:connected|plugged in|in|on)(?: any ?more)?)"""
    private val negative = Regex("(?:^|.*[ '])(?:not|no|never|longer|t|nothing|nobody)$", RegexOption.IGNORE_CASE)
    private const val SAYS = """(?:(?: (?:about(?: the| my| a| an)?|containing|contains|with the subject|with subject|(?:(?:that|which) )?(?:says|contains|has|includes|reads)(?: the words?)?|saying|(?:with )?(?:the )?words?|with)(?= )|(?= $Q)) (?<text>.+?)(?: in (?:it|there|the (?:text|subject|title|message)))?)?(?: (?:arrives|comes in|pops up))?"""
    private const val LANDS = """(?:(?:that |which )?(?:arrives?|comes?(?: in| through)?|lands|shows up))"""
    private const val CHATS = "whatsapp|telegram|tele|messages|sms|text"
    private const val PHONES = """(?:headphones?|headset|ear ?buds|ear ?phones|ear ?pods|air ?pods|buds)"""
    private val people = "mom mum mommy mummy mother dad daddy father wife husband girlfriend boyfriend brother sister boss son daughter grandma grandpa".split(' ')

    /** Someone's name, as it stands in the phone. */
    private fun Found.person(group: String): List<String> {
        val said = this[group]?.let(::named) ?: return emptyList()
        if (said.lowercase() in listOf("someone", "somebody", "anyone", "anybody", "people")) return emptyList()
        return said.split(Regex(",? (?:and|or) |, ", RegexOption.IGNORE_CASE)).map(::named).onEach { if (it.lowercase() in people) note(t("“%s” has to be the name in your contacts.", capital(it))) }.map(::capital)
    }

    /** “My daughter Susan” is Susan. */
    private fun named(said: String) = said.replace(Regex("^(?:my|the) ", RegexOption.IGNORE_CASE), "").replace(Regex("^(?:${people.joinToString("|")}|friend|colleague|uncle|aunt|cousin|neighbou?r) (?!(?:or|and) )(?=\\p{L})", RegexOption.IGNORE_CASE), "")

    /** “A text from Dana | feed the cat”: that is no name any more, and only the first of it is one. */
    private val request = Regex("(?<=[^ ])(?<! and| or| from|,) (?:the|an?|her|him|me|my|it|them|call|dial)(?= |$)", RegexOption.IGNORE_CASE)
    private fun Found.long(group: String) = this[group]?.let(request::containsMatchIn) == true
    private fun Found.text(group: String): String = this[group].orEmpty()
    /** For the rules about something that is on or off. */
    private fun Found.isOn(): Boolean = (this["state"] ?: this["how"] ?: this["way"])?.let { it.lowercase() == "on" } ?: (has("in") || has("begin"))
    private fun Found.chats(said: String): List<String> = when {
        "whatsapp" in said -> listOf(Apps.WHATSAPP)
        "tele" in said -> listOf(Apps.TELEGRAM)
        "sms" in said || "text message" in said -> listOf(known.textApp)
        else -> listOf(known.textApp, Apps.WHATSAPP).distinct()
    }

    private fun Found.notice(app: String?): Trigger? {
        val name = app?.trim()?.lowercase()?.replace(Regex("^(?:an?|any|the|new|my) "), "")?.trim()
        return notice(name.takeIf { !it.isNullOrEmpty() && it !in listOf("app", "any app", "an", "a", "any", "new") }, text("text"))
    }

    private fun Found.where(said: String): Place = known.place(said) ?: Place(capital(said.replace(Regex("^(?:the|my) ", RegexOption.IGNORE_CASE), "")), 0.0, 0.0)

    /** “Home feed the cat”, “school clock me in”: the place, and what is to be done there. */
    private val errand = Regex("(?:$BEGIN)|(?:home|work) (?!(?:depot|office|town|site)$).+|for .+|.+ (?:me|my|it|i|i'm|should|must|please|for) .+|.+ at (?:home|work)|(?:the |my )?(?:office|school|gym) .*$L(?:the|a|an|me|on|in|at)$R.*", RegexOption.IGNORE_CASE)
    private fun Found.further(place: String) = errand.matches(place) && known.place(place) == null

    /** The device that was named, or any: then it says so. */
    private fun Found.device(said: String?, connected: Boolean): Trigger? {
        val name = said?.lowercase()?.replace(Regex("^(?:my|the|a|an|any) "), "")?.trim()
        if (name != null && negative.matches(name)) return null
        val same = when {
            // “Any” device, unless it was named by a word nobody knows
            name == null || name in listOf("bluetooth", "device", "bluetooth device", "any device") -> return Trigger.Bluetooth(connected = connected)
            Regex("$PHONES|bluetooth $PHONES").matches(name) -> return Trigger.Headphones(connected)
            name in listOf("car", "vehicle", "car's", "car bluetooth", "car stereo") -> known.cars
            // “My watch” is a kind of device, but a name that nobody knows is not just any. It can also be that of a network.
            name == "watch" -> listOfNotNull(known.device(name))
            else -> listOf(known.device(name) ?: return known.network(name)?.let { Trigger.WiFi(listOf(it), connected) })
        }
        return bluetooth(same, connected)
    }

    private fun Found.net(name: String): String? = known.exact(known.networks, name) { it }
    private fun Found.unheard(name: String) = known.device(name) == null && net(name) == null

    /** “I lose my connection to the Wi-Fi” */
    private val noName = Regex("^(?:(?:my|the|a|an|any|connection|signal|to|from|with|again|here)(?: |$))+", RegexOption.IGNORE_CASE)
    /** Nothing if it was named and nobody knows that name, unless it is in quotation marks. */
    private fun Found.wifi(joins: Boolean): Trigger? {
        val name = listOf("name", "after", "own").firstNotNullOfOrNull { this[it]?.replace(noName, "")?.trim()?.ifEmpty { null } }
        return if (name != null && known.network(name) == null && plain(whole) == whole.trim()) null else network(name, joins)
    }

    private const val SPORT = """(?:runn?(?:ing)?|jog(?:ging)?|walk(?:ing)?|bik(?:e|ing)(?: ride)?|cycling|ride|hik(?:e|ing)|swim(?:ming)?|yoga|work(?:ing)? ?out|exercis(?:e|ing)|training|rowing)"""
    private fun sports(type: String): List<String> = when {
        type.startsWith("run") || type.startsWith("jog") -> listOf("RUNNING")
        type.startsWith("walk") -> listOf("WALKING")
        type.startsWith("bik") || type == "cycling" || type == "ride" -> listOf("BIKING")
        type.startsWith("hik") -> listOf("HIKING")
        type.startsWith("swim") -> listOf("SWIMMING_POOL", "SWIMMING_OPEN_WATER")
        type == "yoga" -> listOf("YOGA")
        type == "rowing" -> listOf("ROWING_MACHINE")
        else -> emptyList()
    }

    private const val CALL = """(?:(?:phone|voice|video|incoming|new|whatsapp|telegram|signal|messenger|zoom|teams) ?)*calls?"""
    private val inApp = Regex("whatsapp|telegram|signal|messenger|zoom|teams")
    /** Numbers without a name can't be told apart from others, and a wish about those is no wish about everyone. */
    private val nobody = Regex("unknown|private|hidden|withheld|blocked|stranger|spam|unsaved|not in my|don't (?:know|have)|^(?:any|some)(?:one|body) .|number|n't$|$L(?:not|never|missed|longer|nobody|calls?|arrives|comes|should|must)$R|" +
        "^(?:no|let|during|after|before|between|until|on|for|at|with|by|in|of|to|from|it|there|there's|every|each|any|all|end|the end)(?: |$)")
    private fun Found.called(event: CallEvent, group: String = "who"): Trigger? =
        if (nobody.containsMatchIn(this[group].orEmpty().lowercase()) || long(group)) null else call(event, person(group), inApp.containsMatchIn(whole.lowercase()))

    // ---- The calendar ----

    private const val LITTLE = "with|in|on|at|to|for|from|about|by|and|or|but|no|not|is|are|it|it's|its|i|i'm|i've|we|you|he|she|they|there|there's|that|this|then|when(?:ever)?|if|unless|until|till|while|before|after|during|only|just|please|also|automatically|otherwise|starts?|begins?|ends?|finishes|have|has|got"
    private const val KIND = """(?!(?:$ANY|$LITTLE)$R)\p{L}[\p{L}\d'.&/-]*"""
    /** A name where nothing says where it ends: only as far as no other thing can begin. */
    private const val SHORT = """(?:$Q|(?!(?:$ANY|$LITTLE|$BEGIN)$R)[\p{L}\d][\p{L}\d'-]*(?:\.? (?!(?:$ANY|$LITTLE|$BEGIN)$R)[\p{L}\d][\p{L}\d'-]*)?)"""

    private const val OCLOCK = """(?:\d{1,2}(?:[:.]\d{2})? ?(?:o'?clock$R|$AP)|\d{1,2}[:.]\d{2}$R|(?:one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve) ?(?:(?:o'?clock|fifteen|thirty|forty[- ]?five)$R(?: ?$AP)?|$AP)|noon|midday)"""
    /** “Every meeting”, “my dentist appointment”, “a meeting with Dana”, “my meeting at 3 pm”, “anything in my calendar with the word flight”. */
    private fun occasion(name: String = ".+?", own: String = "$HELD|$SPOT|$WHOLE") =
        """(?:(?:(?!$OCLOCK)$ANY$R )*(?:(?<hour>$OCLOCK) )?(?:(?<kind>$KIND(?: $KIND)?) )??(?:$MEET|(?<=calendar )(?:entry|entries|items?)|(?:entry|entries|items?|things?)(?= (?:in|on) )|(?<own>$own)(?!(?:'s)? (?:$MEET|$HELD)$R))|(?:something|anything|everything)(?= (?:in|on) ))$R(?:(?: that(?:'s| is))? (?:in|on|from) (?:my|the|our) (?:(?<side>\p{L}+) )?$DIARY)?(?<clock> at $TIME)?""" +
            """(?: (?:called|named|titled|about|with|for(?! (?:$TIME|$LONG))|at(?! $TIME)|containing|(?:that|which) (?:says|contains|has|includes|mentions|is called))(?: (?:the|my|an?))?(?: (?:words?|title|name|text)(?: of)?)? (?<name>$name)(?: in (?:it|(?:the|its) (?:title|name|place)))?(?: (?:in|on|from) (?:my|the|our) $DIARY)?(?<moment> at $TIME)?)?"""
    /** Which of two meetings begins at 3, a shortcut can't tell, so the time counts for nothing. */
    private fun Found.clocked() = has("hour") || has("clock") || has("moment") || has("then")
    /** Not right behind a “remind me”: it may be what somebody wants to be reminded of. */
    private fun Found.amid() = !has("hour") && earlier.any(Char::isLetter) && !reminded.containsMatchIn(earlier)
    private val reminded = Regex("$L(?:remind|notify|alert|warn|tell|ping|nudge) (?:me|us) $", RegexOption.IGNORE_CASE)
    private const val ABOUT = """(?:(?:about|around|roughly|exactly|at least|maybe|like|just|within|in|another) )*"""
    /** “Set a timer for | ten minutes”: that long is what the step does. */
    private val ofStep = Regex("$L(?:for|to|of|by|in|at|with|after|every|timer|wait|pause|delay|hold|hold on|snooze) $", RegexOption.IGNORE_CASE)
    /** Whether it says how long to wait, or nothing about that. */
    private fun Found.waits(): Boolean {
        val said = this["off"] ?: return true
        if (ofStep.containsMatchIn(earlier)) return false
        wait = within(1..HOUR, seconds(said.lowercase()) ?: return false)
        return true
    }
    private val vague = Regex("$L(?:first|second|third|last|important|long|short|big|small|morning|afternoon|evening|late|early|other|same|current|previous|online|virtual|remote|urgent|recurring)$R", RegexOption.IGNORE_CASE)
    private val sides = Regex("(?:work|business|office|job|private|personal|family)(?:'s)?", RegexOption.IGNORE_CASE)
    private val soon = Regex("$L(?:my|the|our) next ", RegexOption.IGNORE_CASE)
    private fun Found.placed() = this["own"]?.let { Regex(SPOT).matches(it.lowercase()) } == true
    /** “Before school”, “after swimming”: without a “the” or a length it may be no event at all. */
    private val loose = Regex("$L(?:before|after|of) (?:$SPOT|$SPORT)$R", RegexOption.IGNORE_CASE)

    /** The word that tells which events are meant: none if it is any of them, and null if a word can't tell, as in “my first meeting”. */
    private fun Found.which(): String? {
        val own = this["own"]?.lowercase()?.let { if (it.endsWith("ies")) it.dropLast(3) + "y" else if (it == "classes") "class" else if (it.endsWith("ss") || it == "tennis" || it == "pilates") it else it.removeSuffix("s") }
        val kind = this["kind"]?.replace(Regex("'s?$|(?<=(?:or|er|ist|an|vet))s$", RegexOption.IGNORE_CASE), "")
        if (own == "shift" && kind != null && Regex("(?:day|night|morning|afternoon|evening|early|late)", RegexOption.IGNORE_CASE).matches(kind)) return "$kind shift"
        if (long("name") || kind != null && vague.containsMatchIn(kind) || own == "session" && (kind == null || Regex(SPORT).matches(kind.lowercase()))) return null
        once = soon.containsMatchIn(whole)
        if (whole()) return listOfNotNull(this["kind"], own).joinToString(" ")
        val word = own?.takeIf { it in listOf("interview", "flight", "wedding", "party", "funeral", "shift") } ?: kind?.takeUnless(sides::matches) ?: this["name"] ?: own
        if (word != null && clocked()) note(t("Any event with “%s” counts, whatever its time.", word))
        return word ?: if (kind != null || has("side") || clocked()) anyCalendar() else ""
    }
    private fun Found.whole() = this["own"]?.let { Regex(WHOLE).matches(it.lowercase()) } == true
    private fun Found.calendar(event: CalendarEvent, long: String? = null): Trigger? = which()?.let { event(event, it, long?.let { said -> seconds(said.lowercase()) }, whole()) }

    private const val BEGUN = """(?:(?: (?:begins?|starts?|started|began|kicks off|gets going|takes place)|(?:'s| is| are| has) (?:starting|beginning|started|begun|on|in progress|under ?way|happening|running|taking place|going on))(?: now)?)"""
    private const val ENDED = """(?: (?:ends?|ended|finish(?:es|ed)?|stops?|wraps? up|concludes?|finishes up|gets? (?:over|out|done)|lets? out)|(?:'s| is| are| has| have)(?: all)? (?:over|done|finished|ended|through|ending|finishing))"""

    /** “My train”, “our demo”: no word for it is known here, but someone who says when it begins has it in the calendar. */
    private const val MINE = """(?:my|our) (?<unheard>(?!(?:alarm|battery|bed ?time|commute|$PHONE|music|songs?|playlist|podcast|timer|screen|car|sleep|nap|day|week|morning|evening|night|$SPORT|$WIFI|internet|app|calls?|video|download)$R)$SHORT)"""
    private fun Found.unheard(event: CalendarEvent): Trigger? {
        val name = this["unheard"]!!
        if (Regex(OCLOCK).matches(name.lowercase())) return event(event, anyCalendar(), this["off"]?.let { seconds(it.lowercase()) })
        if (vague.containsMatchIn(name) || known.app(name) != null || known.device(name) != null || known.place(name) != null) return null
        note(t("“%s” is taken for an event in your calendar.", name))
        return event(event, name, this["off"]?.let { seconds(it.lowercase()) })
    }

    private const val HIDE = """(?:hide|dismiss|remove|clear|block|get rid of|swipe away|(?:don't|do not|never|stop) show(?:ing)?(?: me)?)"""
    private val hiding = Regex("$L(?:$HIDE|delete|snooze)(?: (?:all|any|every|each|the|my|new|of))* ?$", RegexOption.IGNORE_CASE)
    /** “… from Instagram”, “… that come from Instagram” */
    private const val SENT = """(?:(?:(?:that|which) )?(?:comes?|coming|arrives?|arriving|is|are)(?: in)? from|from|of|by|in)"""
    /** The name of an app, as long as it can be before something else begins. */
    private const val APP = """(?:the )?[\p{L}\d]+(?: (?!(?:for|at|in|on|from|when|if|until|and|or|while|but|not|only|app|unless|except|between|after|before|that|which|with|about|every|during)$R)[\p{L}\d]+)?(?: app)?"""
    private fun Found.apps(said: String): List<AppRef>? = said.lowercase().split(Regex(",? (?:and|or) |, ")).map { known.app(it.removePrefix("the ").removeSuffix(" app")) ?: return null }
    /** “every two hours”, “every hour and a half” */
    private val OFTEN = """(?:(?:half(?: an?)?|(?:a )?quarter(?: of an)?|(?:a )?couple(?: of)?|(?:a )?few|other|one and a half|\d+\.\d+|$NUM(?: and a half)?)[ -])?$UNIT(?: and a half)?"""
    private const val ALLDAY = """(?:,? ?(?<all>of the day|all day(?: long)?(?: and (?:all )?night)?|day and night|around the clock|24/7|non-?stop|all the time))?$R"""

    /** What can be done with a message that comes in. */
    private val reading = Regex("$L(?:read|say|speak|announce|copy|hear|hide|dismiss|snooze)(?: (?:me|us|out|loud|aloud|to))* ?$", RegexOption.IGNORE_CASE)
    private val aloud = Regex("$L(?:read|say|speak|announce|hear)(?: (?:me|us|out|loud|aloud|to))* ?$", RegexOption.IGNORE_CASE)
    override val openings: List<Rule<Trigger>> = listOf(
        // “Every hour”, and how often in an hour
        Rule("""$L(?:once )?(?:every|each)(?: single)? (?<long>$OFTEN)$R(?: on the hour)?(?:,? (?:starting|beginning) (?:at|from) (?<from>$TIME))?$ALLDAY""") {
            val from = this["from"]?.let { time(it.lowercase()) }?.let { (moment, part) -> moment.on(part) }?.let { it.hour * 60 + it.minute }
            seconds(this["long"]!!.lowercase())?.let { every((it / 60.0).roundToInt(), has("all"), from) }
        },
        Rule("""$L(?:(?<hourly>hourly|every hour on the hour|on the hour)|(?<times>once|twice|$NUM times) (?:an|every|each|per) hour)$ALLDAY""") {
            val times = this["times"]?.lowercase()?.let { if (it == "once") 1 else if (it == "twice") 2 else number(it.removeSuffix(" times")) } ?: 1
            if (times < 1) null else every(60 / times, has("all"))
        },
        Rule("""$L(?:right |just |straight )?after (?:(?:an?|the|any|every|each|my|all) )?$CALL(?: (?:is over|ends|has ended))?$R|$L(?:at |by )the end of (?:an?|the|any|every|each|my|all) $CALL$R""") { called(CallEvent.ENDS) },
        Rule("""$L(?:on|for|with|at) (?:(?:every|each|any|all)(?: (?:new|incoming))?|(?:an? |the )?(?:new|incoming)) (?:(?:phone|video|voice) )?calls?$R""") { called(CallEvent.RINGS) },
        // “Ten minutes before every meeting”, “the day before my exam”
        Rule("""$L(?:$ABOUT(?:(?<off>$LONG)|(?:an?|one|the|(?<days>$NUM)) (?<day>days?|week)) )?(?:before|prior to|ahead of|in advance of) (?:the (?:start|beginning) of )?${occasion(SHORT, "$HELD|$SPOT|$WHOLE|$SPORT")}(?: (?:starts?|begins?))?$R(?!$ENDED)""") {
            val days = if (has("day")) (this["days"]?.let { number(it.lowercase()) } ?: 1) * if (this["day"]!!.lowercase() == "week") 7 else 1 else null
            val before = days?.times(24 * HOUR) ?: this["off"]?.let { seconds(it.lowercase()) }
            weak = before == null && amid()
            if (inWords.containsMatchIn(earlier) || before == null && sure && loose.containsMatchIn(whole)) null else which()?.let { event(CalendarEvent.BEFORE, it, before, whole()) }
        },
        // “Say the name of the meeting five minutes before it starts”
        Rule("""$L(?:(?<off>$LONG) before (?:it|they|one)|(?:when(?:ever)?|once|as soon as) (?:it|they|one)) (?:starts?|begins?|(?:is|are) (?:starting|beginning|about to (?:start|begin)))$R""") {
            if (!Regex("$L$MEET$R", RegexOption.IGNORE_CASE).containsMatchIn(earlier)) null else if (has("off")) event(CalendarEvent.BEFORE, "", seconds(this["off"]!!.lowercase())) else event(CalendarEvent.BEGINS, "")
        },
        // “Remind me of my meetings ten minutes in advance”
        Rule("""(?<=$L(?:remind|notify|alert|warn|tell|ping|nudge) (?:me|us) )(?:of|about|for) (?=(?<all>(?:all|every|each|any)$R|(?:my )?(?:upcoming )?(?:$KIND )?(?:events|meetings|appointments|lessons|classes|lectures)$R)?)${occasion(SHORT)}(?: (?<off>$LONG) (?:before(?:hand)?|in advance|ahead(?: of time)?|early|earlier|prior)(?: (?:it|they) (?:starts?|begins?))?)?$R""") {
            leaves = ""
            if (has("off") || has("all")) calendar(CalendarEvent.BEFORE, this["off"]) else null
        },
        // “An hour before my train”
        Rule("""$L(?<off>$LONG) before $MINE(?: at $TIME)?$R""") { if (inWords.containsMatchIn(earlier)) null else unheard(CalendarEvent.BEFORE) },
        // “After work” is about the place
        Rule("""$L(?:$ABOUT(?<off>$LONG) |right |just |straight |immediately )?after (?:the |my )?(?<place>\p{L}+)$R""") { if (inWords.containsMatchIn(earlier) || !waits()) null else known.place(this["place"]!!)?.let { Trigger.Leave(it) } },
        // “Vibrate ten minutes after the meeting”
        Rule("""$L$ABOUT(?<off>$LONG) after (?:the end of )?${occasion(SHORT)}(?:$ENDED|(?<begun>$BEGUN))?$R""") {
            if (inWords.containsMatchIn(earlier) || !waits()) null else calendar(if (has("begun")) CalendarEvent.BEGINS else CalendarEvent.ENDS)
        },
        Rule("""$L(?:right |just |straight |immediately )?(?:after|(?:at|by|on|with|in) (?:the )?end of) (?:the end of )?${occasion(SHORT)}(?:$ENDED)?$R(?!$BEGUN)""") { weak = amid(); if (inWords.containsMatchIn(earlier)) null else calendar(CalendarEvent.ENDS) },
        Rule("""$L(?:at|from|with|on|by) (?:the )?(?:start|beginning) of ${occasion(SHORT)}$R""") { if (inWords.containsMatchIn(earlier)) null else calendar(CalendarEvent.BEGINS) },
        // “Tell me who's calling”: the words stay, for what they ask for.
        Rule("""$L(?:say|announce|tell (?:me|us)|show me|let me know|read(?: out)?|hear|know) who(?:'s| is) calling(?: me)?$R""") { leaves = whole; called(CallEvent.RINGS) },
        // “Reply to messages with …”: to each as it comes
        Rule("""$L(?:auto(?:matically)?[- ]?)?(?:(?:reply|answer|respond) to|answer) (?:(?:all|any|every|each|my|the|new|incoming)(?: of)? )*(?<kind>(?:(?:whatsapp|telegram|text|sms) )?messages|texts|whatsapps|(?:(?:whatsapp|telegram|text|sms) )?(?:message|text)(?<=$L(?:any|every|each) (?:new |incoming )?(?:(?:whatsapp|telegram|text|sms) )?(?:message|text)))$R(?: from (?<who>(?:my )?\p{L}+))?(?: (?:with|that|saying|by saying) (?<text>[^\n;]+?)(?= (?:when(?:ever)?|while|if|during|between \d|from \d)|,? (?:and |then )*(?:$BEGIN)$R|[;\n]|$))?""") {
            leaves = "reply " + this["text"]?.let(reader::quote).orEmpty()
            Trigger.Message(person("who"), apps = chats(this["kind"]!!.lowercase()))
        },
        Rule("""$L(?:let|make|have) (?:(?:the )?calls? from (?<who>(?:my )?\p{L}+)|(?<own>(?:my )?\p{L}+?)'s calls?) (?:always )?(?:ring|come through|get through|through)$R(?: (?:through|loud|loudly|even|always))*(?: (?:on|in|if|when|while|though)(?: (?:it's|it is|my|the|$PHONE|is|on|in))* (?:silent|vibrate|muted|do not disturb|dnd)(?: mode)?)?""") {
            leaves = "ring"
            called(CallEvent.RINGS, if (has("who")) "who" else "own")
        },
        Rule("""$L(?:(?<times>twice|two times|three times|four times|five times|[2-5] times) (?:a|per|each|every) day|(?<both>(?:(?:every|each|in the) )?mornings? and (?:(?:every|each|in the) )?(?:evenings?|nights?)))$R""") {
            if (has("both")) Trigger.Every(11 * 60, TimeWindow(8 * 60, 19 * 60)) else often(this["times"]!!.lowercase().let { if (it == "twice") 2 else number(it.removeSuffix(" times")) ?: 0 })
        },
        Rule("""$L(?:at|(?<way>below|under)) (?<n>$NUM) ?(?:%|percent)$R""") {
            if (!Regex("$L(?:battery|power) sav", RegexOption.IGNORE_CASE).containsMatchIn(earlier)) null
            else battery(number(this["n"]!!.lowercase()), if (has("way")) LevelCondition.FALLS_BELOW else LevelCondition.EQUALS)
        },
        Rule("""$L(?:at|by|around) (?:my )?bed ?time$R""") { Trigger.Sleep(SleepPhase.BEDTIME) },
        // “Wake me up at 6:30 | on weekdays”
        Rule("""(?<=$L(?:wake me|me up|alarm|alarm clock) )(?:for |at |by |around |to )?(?<at>$TIME)$R""") {
            if (!reader.repeats) null else time(this["at"]!!.lowercase())?.let { (moment, part) -> moment.early(part) }?.let { Trigger.TimeOfDay(it.hour, it.minute) }
        },
        // “Hide notifications from Instagram and TikTok that say like”
        Rule("""$L(?:notifications?|alerts?) $SENT (?<apps>$APP(?:(?:,? and |,? or |, )$APP)*)(?: (?:that|which) (?:say|says|contain|contains|have|has|mention|mentions)(?: the words?)? (?<text>[^\n,.;]+))?$R""") {
            if (!hiding.containsMatchIn(earlier) || !has("text") && !Regex(",| and | or ").containsMatchIn(this["apps"]!!.lowercase())) null else apps(this["apps"]!!)?.let { Trigger.Notification(it, contains = text("text")) }
        },
        // “Mute notifications from Instagram”: each is hidden as it comes.
        Rule("""$L(?:turn off|switch off|shut off|mute|silence|stop|disable|cancel|kill|no more)(?: (?:all|any|every|the|my|new|of|getting|receiving))* (?:(?:notifications?|alerts?) (?:$SENT|for) (?<apps>$APP(?:(?:,? and |,? or |, )$APP)*)|(?<own>[\p{L}\d]+(?: [\p{L}\d]+)?) (?:notifications?|alerts?))$R""") {
            leaves = "hide it"
            apps((this["apps"] ?: this["own"])!!)?.let { Trigger.Notification(it) }
        },
        // “Hide the notifications from Instagram”
        Rule("""$L(?:(?!(?:hide|dismiss|remove|clear|block|delete|snooze|of|away|show|showing|me|all|any|every|each|the|my|new)$R)(?<own>[\p{L}\d]+) )?(?:notifications?|alerts?)(?: $SENT (?:the )?(?<app>[\p{L}\d]+(?: (?!(?:for|at|in|on|from|when|if|until|and|or|while|but|only|app|unless|except|between|after|before)$R)[\p{L}\d]+)?)(?: app)?)?$R""") {
            if (!hiding.containsMatchIn(earlier)) null
            else (this["app"] ?: this["own"])?.let(known::app)?.let { Trigger.Notification(listOf(it)) }
        },
        Rule("""$L(?:(?<off>$LONG) )?before (?:i (?:normally |usually |generally )?(?:leave|head|go|drive|set off|start)(?: out| off)? (?:for|to) (?:the )?(?:work|office|school)|my (?:morning |daily )?commute)$R""") {
            commute(where("Home"), where("Work"), this["off"]?.let { seconds(it.lowercase()) }?.let { it / 60 })
        },
        // “At 100 percent battery say …”
        Rule("""$L(?:at|on|with|(?<way>below|under|above|over)) (?<n>$NUM) ?(?:%|percent) (?:of )?(?:battery|charge|power)$R""") {
            battery(number(this["n"]!!.lowercase()), when (this["way"]?.lowercase()) { "below", "under" -> LevelCondition.FALLS_BELOW; "above", "over" -> LevelCondition.RISES_ABOVE; else -> LevelCondition.EQUALS })
        },
        // “Read my WhatsApp messages out loud when they come in”
        Rule("""$L(?:(?:all|any|every|each|my|the|new|incoming)(?: of)? )*(?<kind>(?:(?<app>whatsapp|telegram|text|sms) )?messages?|texts|text(?= from$R)|whatsapps|e-?mails?|notifications)(?: from (?<who>(?:my )?\p{L}+))?(?: (?:out loud|aloud|out|to me))*(?: (?:when(?:ever)?|as|once|as soon as|that|the moment) (?:(?:they|it|i|one) )?(?:come in|comes in|arrives?|come|comes|get (?:it|them|one)|get))?$R""") {
            if (!reading.containsMatchIn(earlier) || whole.lowercase() in listOf("the message", "message", "the text message", "the messages", "messages", "the email", "email", "e-mail", "the e-mail", "the notifications")) null
            else if (this["kind"]!!.lowercase() == "notifications") { if (aloud.containsMatchIn(earlier) && !has("who")) notice(null, "") else null }
            else if ("mail" in this["kind"]!!.lowercase()) Trigger.Email(person("who"), "") else Trigger.Message(person("who"), "", chats(this["kind"]!!.lowercase()))
        },
    )
    /** “Mail” alone starts nothing: it takes a word that says one came. */
    private val certain = Regex("$L(?:get|got|receive|have|there|arrives?|comes?|lands|from|new|an?|any)$R", RegexOption.IGNORE_CASE)
    override val events: List<Rule<Trigger>> = buildList {
        fun say(words: String, make: Found.() -> Trigger?) = add(Rule(words, make))

        // Calls
        say("""(?:$ME(?:get|got|receive|have)|there(?:'s| is)|)$NEW(?:$CALL|call)(?: $LANDS)?(?: from (?<who>.+?))?(?: $LANDS)?""") { if (certain.containsMatchIn(whole)) called(CallEvent.RINGS) else null }
        say("""(?!(?:i|we|you|if|when|whenever|once|unless|while|and|$BEGIN|block|reject|decline|ignore|forward|allow)$R|(?:an?|the|all|my|any|some|these|those|incoming|missed|phone|video|voice) calls?$R)(?:(?<who>.+?)(?:'s| is| are)? (?:calls|calling|call|phones|phoning)(?: me| us)?|(?<own>.+?)(?:'s| is)? (?:rings|ringing) (?:me|us))(?: up)?(?: (?:on|in|over|via) (?:whatsapp|telegram|signal|messenger|zoom|teams|(?:my|the) $PHONE))?""") {
            called(CallEvent.RINGS, if (has("who")) "who" else "own")
        }
        say("""(?:my |the )?$PHONE(?: is|'s)? (?:rings|ringing)|$ME(?:being |getting )?(?:called|rung)(?: up)?(?: by (?<who>.+?))?""") { called(CallEvent.RINGS) }
        say("""$ME(?:miss|missed)(?:$NEW$CALL(?: from (?<who>.+?))?| (?<own>.+?)(?:'s|') $CALL)|(?:$ME(?:get|got|receive|have)|there(?:'s| is)|)$NEW ?missed $CALL(?: notification)?(?: from (?<whose>.+?))?""") {
            if (certain.containsMatchIn(whole) || "miss" in whole.lowercase().substringBefore("call").substringBefore("missed")) called(CallEvent.MISSED, listOf("who", "own", "whose").firstOrNull(::has) ?: "who") else null
        }
        say("""$NEW$CALL(?: from (?<who>.+?))? (?:is|was|goes|gets) (?:missed|unanswered|not answered)|(?:(?<own>.+?) (?:calls|rings)(?: me)?(?: and|,? but) |)i (?:don't|didn't|do not|can't|couldn't) (?:answer|pick up)(?: (?:it|in time|(?:the|my) $PHONE|$NEW$CALL(?: from (?<whose>.+?))?))?""") {
            called(CallEvent.MISSED, listOf("who", "own", "whose").firstOrNull(::has) ?: "who")
        }
        say("""$ME(?:answer|accept|take|pick up|start|begin|make|place|join)(?:s|ing|ed)?(?:$NEW$CALL| (?:the|my) $PHONE)|$NEW$CALL (?:starts|begins|started|is answered|connects)|$ME(?:on|in)$NEW ?$CALL|$ME(?:start |begin )?(?:talking |speaking )?on the phone""") {
            // “pick up my phone” is to lift it
            if (Regex("pick up (?:the|my)|take (?:the|my)|start (?:the|my) $PHONE$").containsMatchIn(whole.lowercase()) && "call" !in whole.lowercase()) null else called(CallEvent.BEGINS)
        }
        say("""$ME(?:hang|hung) up(?:(?: on)?$NEW$CALL| (?:the|my) $PHONE)?|$ME(?:end|finish|am done with|done with|get off|stop)(?:s|ing|ed)?(?:$NEW$CALL| (?:the|my) $PHONE| (?:talking|speaking) on the phone)|$NEW$CALL (?:ends|ended|is over|finishes|is finished|stops|is done|drops)""") { called(CallEvent.ENDS) }

        // The calendar
        say("""${occasion()}$BEGUN""") { calendar(CalendarEvent.BEGINS) }
        say("""(?:(?:the )?(?:start|beginning) of|it(?:'s| is)(?: nearly| almost)? time for|there(?:'s| is| are)|(?:i|we)(?:'ve| have)(?: got)?|(?:i|we)(?:'m|'re| am| are)?(?: just| finally| now)* (?:(?<at>(?:go|get|walk|head|step|sit|log|dial)(?:t?ing)?(?: down)? (?:in|into|to))|(?:enter|join|start|begin|attend)(?:n?ing)?)) ${occasion()}(?: (?:now|on|going on))?""") {
            if (has("at") && placed()) null else calendar(CalendarEvent.BEGINS)
        }
        say("""(?:i|we)(?:'m|'re| am| are)(?: currently| already| still| now)* (?:(?<at>in(?: the middle of)?|at)|on|attending|having) ${occasion()}(?: now)?""") {
            if (has("at") && placed()) null else calendar(CalendarEvent.BEGINS)?.also { lasts = true }
        }
        say("""${occasion()}(?:(?: comes up| (?:starts|begins) soon|(?:'s| is| are) (?:about to (?:start|begin)|coming up|approaching|near|imminent|starting soon))(?: in (?<long>$LONG))?|(?: starts?| begins?|(?:'s| is| are)(?: (?:starting|beginning|due))?) in (?:about |less than |under |just )?(?<off>$LONG))""") {
            calendar(CalendarEvent.BEFORE, this["long"] ?: this["off"])
        }
        say("""(?:(?:i|we)(?:'ve| have)(?: got)?|there(?:'s| is)) ${occasion()}(?: (?:coming up|starting|scheduled|planned))? in (?:about |less than |under |just )?(?<off>$LONG)""") { calendar(CalendarEvent.BEFORE, this["off"]) }
        say("""(?:it(?:'s| is)|there (?:is|are)|i have|i've got)(?: only)? (?<off>$LONG) (?:before|until|till|to) ${occasion()}(?: (?:starts?|begins?))?""") { calendar(CalendarEvent.BEFORE, this["off"]) }
        say("""${occasion()}$ENDED""") { calendar(CalendarEvent.ENDS) }
        say("""$MINE(?:$BEGUN|(?<over>$ENDED))""") { if (sure) null else unheard(if (has("over")) CalendarEvent.ENDS else CalendarEvent.BEGINS) }
        say("""(?:(?:the )?end of|(?:i|we)(?:'m|'re| am| are|'ve| have)?(?: just| finally| all)* (?:finish(?:ed)?|end(?:ed)?|exit(?:ed)?|(?<leave>leave|left|(?:(?:get|got|come|came|walk|step|head) )?out of)|(?:done|finished|through) with|no longer in|(?<not>not in))) ${occasion()}(?<more> any ?more| any longer)?""") {
            if (has("leave") && placed() || has("not") && !has("more")) null else calendar(CalendarEvent.ENDS)
        }

        // The kind of message, then who it is from and what it says
        say("""(?:$ME(?:get|got|receive|have)|there(?:'s| is)|)$NEW(?<kind>e-?mails?|gmails?|mails?)(?: $LANDS)?(?: from (?<who>.+?))?(?: $LANDS)?$SAYS""") {
            if (certain.containsMatchIn(whole) && !long("who")) Trigger.Email(person("who"), text("text")) else null
        }
        say("""(?<who>.+?) (?:e-?mails|sends(?: me)? an? (?:e-?mail|mail))(?: me)?$SAYS""") { if (long("who")) null else Trigger.Email(person("who"), text("text")) }
        say("""(?:$ME(?:get|got|receive|have)|there(?:'s| is)|)$NEW(?:(?<app>\p{L}+) )?(?<kind>text messages?|messages?|msgs?|texts?|sms|whatsapps?|telegrams?)(?: $LANDS)?(?: (?:on|in|through|over|via) (?<in>$CHATS))?(?: from (?<who>.+?))?(?: (?:on|in|through|over|via) (?<via>$CHATS))?(?: $LANDS)?$SAYS""") {
            // “a Slack message”: one that this trigger can't read, but the one for notifications can
            if (this["app"] == null && !certain.containsMatchIn(whole) || long("who")) return@say null
            val other = this["app"]?.takeIf { it.lowercase() !in "whatsapp telegram tele new text sms a an any the chat".split(' ') }
            if (other != null) known.app(other)?.let { Trigger.Notification(listOf(it), contains = text("text").ifEmpty { person("who").joinToString() }) }
            else Trigger.Message(person("who"), text("text"), chats(listOfNotNull(this["app"], this["kind"], this["in"], this["via"]).joinToString(" ").lowercase()))
        }
        say("""(?<who>.+?) (?:texts|messages|writes(?: to)?|whatsapps|sends(?: me)? an? (?<what>text(?: message)?|message|sms|whatsapp(?: message)?|telegram(?: message)?))(?: me)?(?: (?:on|in|over|via) (?<in>$CHATS))?$SAYS""") {
            // “Slack sends me a message”
            known.appCalled(this["who"]!!)?.takeIf { it.pkg !in listOf(Apps.WHATSAPP, Apps.TELEGRAM, known.textApp) }?.let { return@say Trigger.Notification(listOf(it), contains = text("text")) }
            if (long("who")) null else Trigger.Message(person("who"), text("text"), chats((this["in"] ?: this["what"]).orEmpty().lowercase()))
        }
        say("""(?:$ME(?:get|got|receive|have)|there(?:'s| is)|)(?: ?(?<named>(?:\S+ ){0,2}\S+?))? ?notifications?(?: (?:arrives|comes(?: in)?|pops up))?(?: (?:from|of|by|in) (?<app>.+?))?$SAYS""") {
            notice(this["app"] ?: this["named"])
        }
        say("""(?:$ME(?:get|got|receive|have)|there(?:'s| is)|)$NEW(?<app>.+?) (?:pings?|dms?|alerts?)(?: from (?<who>.+?))?$SAYS""") {
            known.app(this["app"]!!)?.let { Trigger.Notification(listOf(it), contains = text("text").ifEmpty { this["who"]?.let(::named).orEmpty() }) }
        }
        say("""(?<app>.+?) (?:shows|sends|gives|posts|pops up|notifies|pings)(?: me)?(?:$NEW(?:notifications?|alerts?|messages?|reminders?))?$SAYS""") { known.app(this["app"]!!)?.let { Trigger.Notification(listOf(it), contains = text("text")) } }

        say("""(?:$ME(?:get|got|receive)|)$NEW(?:(?:verification|security|login|log-?in|one[- ]time|sms|confirmation|access) )?(?:code|otp|passcode)(?: (?:arrives|comes in|comes))?(?: (?:by|in|via|from|over) (?:an? )?(?:text(?: message)?|sms|message))?""") {
            Trigger.Message(emptyList(), "code", listOf(known.textApp)).takeIf { certain.containsMatchIn(whole) }
        }

        // Battery and power
        say("""(?:(?:the |my )?(?:phone's |phone )?batt(?:ery)?(?: level| charge| percentage)?|(?:the |my )?$PHONE(?=.* ?(?:%|percent)))(?: (?:is|gets|goes|drops|falls|reaches|hits|rises|climbs|dips|becomes|has|down|up))*(?: (?<way>below|under|less than|lower than|above|over|more than|higher than|to|at|equals|exactly))? (?<n>$NUM) ?(?:%|percent)?(?: charged| full| left| remaining)?""") {
            val (said, n) = whole.lowercase() to number(this["n"]!!.lowercase())
            when (this["way"]?.lowercase()) {
                "below", "under", "less than", "lower than" -> battery(n, LevelCondition.FALLS_BELOW)
                "above", "over", "more than", "higher than" -> battery(n, LevelCondition.RISES_ABOVE)
                // “My phone is at 20 percent”, but “my battery is at 50 percent”
                else -> if ("batt" in said && "left" !in said || Regex("reach|hits|rises|climbs|charged|full").containsMatchIn(said)) battery(n, LevelCondition.EQUALS)
                else charge(n, less = Regex("$L(?:drops|falls|dips|down|left|remaining)$R").containsMatchIn(said))
            }
        }
        say("""(?:there(?:'s| is| are)|$ME(?:have|get to|got to|get down to|am at|at|am down to|down to|drop to|be at)|it(?:'s| is| gets| drops)? (?:down )?(?:at|to)) (?:(?:only|just|less than|under|below|about) )*(?<n>$NUM) ?(?:%|percent)(?: (?:of )?(?:the |my )?(?:battery|charge|power))?(?: (?:left|remaining))?(?: (?:in|on) (?:the |my )?(?:battery|$PHONE))?""") {
            charge(number(this["n"]!!.lowercase()), less = Regex("$L(?:less|under|below|down|drop|left|remaining|only|just)$R").containsMatchIn(whole.lowercase()))
        }
        say("""(?:(?:the |my )?(?:phone's )?battery (?:is |gets |runs |goes )?(?:almost |nearly |very )?(?:low|empty|dead|dying)|(?:i'm|my phone is|the phone is) (?:almost |nearly )?(?:low on|running out of|out of|running low on) (?:battery|charge|power)|(?:i have )?low battery)""") {
            Trigger.BatteryLevel(LevelCondition.FALLS_BELOW, 20)
        }
        say("""(?:the |my )?(?:phone|battery|phone's battery|charging)(?: is| gets)? (?:fully charged|full|done(?: charging)?|finished(?: charging)?|completely charged|charged)""") {
            Trigger.BatteryLevel(LevelCondition.EQUALS, 100)
        }
        say("""(?:(?:the |my )?(?:batt(?:ery)?|power)[ -]?(?:saver|saving)(?: mode)?|low power mode) (?:(?:$ON )?(?<state>on|off)|(?<in>$STARTS)|$ENDS)|$ME(?:turn|switch) (?<how>on|off) (?:the )?(?:battery|power)[ -]?(?:saver|saving)(?: mode)?|$ME(?:turn|switch) (?:the )?(?:battery|power)[ -]?(?:saver|saving)(?: mode)? (?<way>on|off)""") {
            Trigger.LowPowerMode(isOn())
        }
        say("""(?:(?:the |my )?(?:$PHONE |charger |charging |power |usb |cable )*(?:is |gets |has been |been )*(?:un-?plugged|disconnected|removed|pulled out)|(?:the |my )?(?:charger|cable) (?:is )?(?:out|off)|(?:the |my )?(?:charger|$PHONE) (?:stops charging|disconnects)|${ME}(?:un-?plug|disconnect|remove|take off|take out|stop charging)(?:s|ged|ed)?(?: (?:it|the|my|$PHONE|charger|cable|charging cable|from|off|power|off the))*|(?:(?:the|my) $PHONE |it )?stops charging|charging (?:stops|ends)|(?:(?:the |my )?(?:charger|cable|$PHONE)|it|i'm)(?: (?:isn't|is not|is no longer|not|no longer)|n't) (?:connected|plugged in|charging|on (?:the |its )?charger)(?: any ?more)?|$ME(?:take|pull|took) (?:the |my )?(?:$PHONE|it) off (?:the |its |of the )?charg(?:er|ing pad))""") {
            Trigger.Charger(false).takeIf { !Regex("(?:remove|take off|take out)$").containsMatchIn(whole.lowercase()) }
        }
        say("""(?:(?:the |my )?(?:$PHONE |charger |charging |power |usb |cable )*(?:is |gets |has been |been )*(?:plugged in|connected(?: to (?:power|the charger|a charger))?|charging|plugged into .*?)|(?:the |my )?(?:charger|cable) (?:is )?(?:in|on)|(?:the |my )?(?:charger|$PHONE) (?:starts charging|connects)|${ME}?(?:plug|connect|put|start charging|charge)(?:s|ged|ed)?(?: (?:it|in|on|the|a|my|$PHONE|charger|charge|cable|charging|to|into|power|pad))*|(?:(?:the|my) $PHONE |it )?starts charging|charging (?:starts|begins)|${ME}charging(?: (?:my|the) $PHONE)?)""") {
            // “connect my phone to the car” is about something else, and so is “connect” alone
            Trigger.Charger(true).takeIf { Regex("charg|plug|power|cable").containsMatchIn(whole.lowercase()) }
        }

        // The phone
        say("""(?:the |my )?(?:airplane|aeroplane|air plane|flight|plane)(?: mode)? (?:(?:$ON )?(?<state>on|off)|(?<in>$STARTS)|$ENDS)|$ME(?:turn|switch) (?<how>on|off) (?:the )?(?:airplane|aeroplane|flight|plane)(?: mode)?|$ME(?:turn|switch|put) (?:the )?(?:airplane|aeroplane|flight|plane)(?: mode)? (?<way>on|off)|$ME(?<begin>enable|activate|start|enter) (?:airplane|aeroplane|flight|plane)(?: mode)?|$ME(?:disable|deactivate|stop|leave|exit) (?:airplane|aeroplane|flight|plane)(?: mode)?""") {
            Trigger.AirplaneMode(isOn())
        }
        say("""(?:the |my )?(?:do not disturb|don't disturb|dnd|focus|bedtime mode)(?: mode)? (?:(?:$ON )?(?<state>on|off)|(?<in>$STARTS)|$ENDS)|$ME(?:turn|switch) (?<how>on|off) (?:the )?(?:do not disturb|don't disturb|dnd|focus)(?: mode)?|$ME(?:turn|switch|put) (?:the )?(?:do not disturb|don't disturb|dnd|focus)(?: mode)? (?<way>on|off)|$ME(?<begin>enable|activate|start) (?:do not disturb|don't disturb|dnd|focus)(?: mode)?|$ME(?:disable|deactivate|stop) (?:do not disturb|don't disturb|dnd|focus)(?: mode)?""") {
            Trigger.Focus(isOn())
        }
        say("""(?:(?:the|my|an|any|a) )?(?:(?:first|morning|next) )?alarm(?: clock)?(?: of the day)? (?:is |gets |has been |was )?(?<what>goes off|went off|rings|ringing|sounds|starts(?: ringing)?|snoozed|stopped(?: ringing)?|dismissed|turned off|switched off|stops(?: ringing)?|off|ends)|$ME(?<how>snoozed?|stop(?:ped)?|dismiss(?:ed)?|turn(?:ed)? off|switch(?:ed)? off|hit snooze(?: on)?)(?: (?:the|my|an) (?:morning )?alarm(?: clock)?(?: (?:on|in) (?:the|my) phone)?)?""") {
            // “I turn off” what? Only snoozing speaks for itself.
            if ("alarm" !in whole.lowercase() && "snooze" !in whole.lowercase()) return@say null
            val said = (this["what"] ?: this["how"])!!.lowercase()
            Trigger.Alarm(if ("snooze" in said) AlarmEvent.SNOOZED else if ("stop" !in said && Regex("goes off|went off|ring|sounds|start").containsMatchIn(said)) AlarmEvent.GOES_OFF else AlarmEvent.STOPPED)
        }
        say("""(?:$ME(?:go(?:es|ing)? to (?:bed|sleep)|fall(?:ing)? asleep|sleep|asleep|sleeping|in bed)|(?:at )?(?:my )?bed ?time(?: (?:starts|begins|comes|mode starts))?|it's (?:bed ?time|time (?:for bed|to sleep)))""") { Trigger.Sleep(SleepPhase.BEDTIME) }
        say("""$ME(?:wake up|get up|get out of bed|waking up)(?: in the morning)?""") { Trigger.Sleep(SleepPhase.WAKING_UP) }

        // Payments, sounds, tags and workouts
        val CARD = """(?:with|by|using|on) (?:my |the )?(?:$PHONE|google (?:pay|wallet)|wallet|(?:credit |debit )?card)"""
        say("""$ME(?:pay|make a (?:payment|purchase)|buy (?:something|anything)|spend money|use (?:google|my) (?:wallet|pay|card))(?: $CARD)?(?: (?:at|in|from) (?:the )?(?<shop>.+?))?(?: $CARD)?""") {
            Trigger.Transaction(text("shop"))
        }
        say("""(?<hears>(?:(?:(?:my|the) )?$PHONE|i|you|it|we) hears? )?(?:the |my |a |an |some |our )?(?<sound>door ?bell|baby|dog|smoke alarm|fire alarm|smoke detector|siren|sirens|knock(?:ing|s)?|water|cat|glass|alarm)(?<does> (?:rings|goes|cries|cry|barks|bark|crying|barking|goes off|beeps|beeping|ringing|at the door|on the door|running|sounds|breaking|breaks|meows|(?:is|starts?|started|begins?|keeps?) (?:crying|barking|ringing|running|beeping|to cry|to bark|meowing)))?""") {
            val sound = this["sound"]!!.lowercase().replace("door bell", "doorbell").replace(Regex("^knock.*"), "knocking").removeSuffix("s")
            // “the alarm goes off” is the one of the clock
            if ((!has("hears") && !has("does") && sound != "knocking") || (sound == "alarm" && !has("hears"))) null else Trigger.SoundRecognition(listOf(capital(sound)))
        }
        val SOMEONE = """(?:someone|somebody|anyone|anybody|a visitor|a guest|people|they)"""
        say("""$SOMEONE(?:'s| is)? (?:rings?|ringing|presses|pushes)(?: the| my| our| at the)* (?:door ?)?(?:bell|door)|there(?:'s| is) (?:a ring|ringing|someone|somebody)(?: (?:at|on) (?:the|my|our) door)?""") { Trigger.SoundRecognition(listOf("Doorbell")) }
        say("""$SOMEONE(?:'s| is)? (?:knocks?|knocking|bangs?|banging)(?: (?:on|at) (?:the|my|our) (?:front )?door)?|there(?:'s| is)(?: an?| some)? knock(?:ing)?(?: (?:on|at) (?:the|my|our) (?:front )?door)?""") { Trigger.SoundRecognition(listOf("Knocking")) }
        say("""$ME(?:tap|scan|touch|hold (?:my|the) phone (?:to|on|against|near))(?: on)?(?: one of)?(?: an?| the| my| those| these)? ?(?<tag>.*?) ?(?:nfc(?: tag| sticker| card)?|tag|sticker)s?(?: (?:on|in|at|by|next to|near|under|beside|behind|inside) (?:the |my |our |an? )?(?<spot>.+?))?|(?:(?:an?|the|my) )?nfc (?:tag|sticker) (?:is )?(?:tapped|scanned)""") {
            Trigger.Nfc("", capital((this["tag"] ?: this["spot"]).orEmpty()))
        }
        say("""$ME(?<way>start|begin|began|begun|finish|end|stop|complete|done|go(?: out)? for)(?:ing|ed|ped)?(?: with)?(?: an?| my| the)? ?(?<type>$SPORT)(?: session)?(?: on my watch)?|(?:the |my |a )?(?<own>$SPORT) (?:is )?(?<how>starts?|begins?|ends?|finish(?:es|ed)?|over|done|stops?)""") {
            Trigger.Workout(sports((this["type"] ?: this["own"])!!.lowercase()), starts = !Regex("^(?:finish|end|stop|complete|done|over)").containsMatchIn((this["way"] ?: this["how"])!!.lowercase()))
        }

        // The car, Bluetooth and Wi-Fi
        say("""(?:android auto|car ?play) (?:is |gets )?(?<state>connects|connected|starts|on|disconnects|disconnected|stops|off|ends)|$ME(?<way>connect|disconnect)(?:s|ed)?(?: my phone)? (?:to|from) android auto""") {
            Trigger.AndroidAuto(!Regex("disconnect|stops|off|ends").containsMatchIn(((this["state"] ?: "") + (this["way"] ?: "")).lowercase()))
        }
        say("""$ME(?:get|got|sit|hop|step|jump|climb)(?:s|ting)?(?: back)? (?:in|into|inside)(?: to)? (?:the |my )?(?<car>.+?)(?: and it connects)?""") {
            known.device(this["car"]!!)?.takeIf { it in known.cars }?.let { Trigger.Bluetooth(listOf(it)) }
        }
        say("""$ME(?:get|got|sit|hop|step|jump|climb)(?:s|ting|ting down)?(?: down)?(?: back)? (?:in|into|inside)(?: to)? (?:the|my|a) (?:car|vehicle|truck)|$ME(?:in|inside) (?:the|my|a) (?:car|vehicle|truck)|$ME(?:start|begin|am|go)?(?:ing)? ?driv(?:e|ing)|$ME(?:start|turn on) (?:the|my) (?:car|engine)|(?:the |my )?(?:car|engine) starts""") { car(true) }
        say("""$ME(?:get|got|step|hop) ?(?:out of|off|out) (?:the|my|a) (?:car|vehicle|truck)|$ME(?:stop|finish|am done|quit|not|no longer) driving(?: any ?more)?|$ME(?:not|no longer) in (?:the|my) (?:car|vehicle|truck)(?: any ?more)?|$ME(?:park|leave)(?:ed)? (?:the|my) car|$ME(?:turn|switch) off (?:the|my) (?:car|engine)|(?:the |my )?(?:car|engine) stops""") { car(false) }
        say("""(?:$ME(?:joins?|connect|connected|connects|log ?in|am on|get on|hook up)(?: to)?|(?:my |the )?$PHONE (?:joins|connects(?: to)?|is connected to))(?: (?<name>.*?))? ?$WIFI(?: network)?(?: (?<after>.+?))?|(?:the |my )?(?<own>.*?) ?$WIFI(?: network)? (?:connects|is connected|connected)""") {
            wifi(true)
        }
        say("""(?:$ME(?:leaves?|loses?|disconnects?(?: from)?|disconnected from|drops? off|logs? off)|$ME(?:not|no longer) (?:connected to|on)|(?:my |the )?$PHONE(?: (?:leaves|loses|disconnects from|(?:isn't|is not|is no longer) (?:connected to|on))))(?: (?<name>.*?))? ?$WIFI(?: network)?(?: (?<after>.+?))?|(?:the |my )?(?<own>.*?) ?$WIFI(?: network)?(?: connection)? (?:disconnects|is disconnected|is lost|is gone|drops|$GONE)""") {
            wifi(false)
        }
        say("""i (?:don't|do not) have (?:any )?$WIFI|(?:there's|there is|i have|with) no $WIFI|without $WIFI""") { wifi(false) }
        say("""$ME(?:connect|connects|plug in|plug|put on|put in|put|pair|turn on|wear)(?: to)? (?<name>(?:my |the |a )?(?:bluetooth )?$PHONES)(?: in| on)?|(?<own>(?:my |the )?(?:bluetooth )?$PHONES) (?:connects?|(?:(?:are|is|get|gets) )?(?:connected|plugged in|on|in))""") { device(this["name"] ?: this["own"], true) }
        say("""$ME(?:disconnect|unplug|take off|take out|take|remove|turn off)(?: from)? (?<name>(?:my |the |a )?(?:bluetooth )?$PHONES)(?: out| off)?|(?<own>(?:my |the )?(?:bluetooth )?$PHONES) (?:disconnects?|(?:(?:are|is|get|gets) )?(?:disconnected|unplugged|off|out)|$GONE)""") { device(this["name"] ?: this["own"], false) }
        say("""$ME(?<way>joins?|connect(?:s|ed)?(?: to)?|leaves?|disconnect(?:s|ed)?(?: from)?|(?:loses?|lost)(?: the| my)? connection (?:to|with)|(?:loses?|lost)|(?:not|no longer) connected to) (?<name>.+)""") {
            // Only by its full name: “home” is a place before it is the start of “Home-5G”
            net(this["name"]!!)?.let { Trigger.WiFi(listOf(it), Regex("^(?:join|connect)").containsMatchIn(this["way"]!!.lowercase())) }
        }
        say("""(?<own>.+?)(?: bluetooth)? $GONE(?: (?:over|via|by|to|with|through)(?: my phone| the phone)?(?: bluetooth)?)?""") {
            val name = this["own"]!!
            if (Regex("(?:my |the )?car", RegexOption.IGNORE_CASE).matches(name)) car(false) else if ("connected" !in whole.lowercase() || sure && unheard(name)) null else device(name, false)
        }
        say("""(?:$ME|(?:my )?bluetooth )?(?:connect|connects|connected|pair)(?: my phone| it)?(?: over bluetooth)?(?: to| with)? (?<name>.+?)(?:'s)?(?: (?:(?:over|via|by|with|through|on) )?bluetooth)?|(?<own>.+?)(?:'s)?(?: bluetooth)? (?:connects?|(?:is|are|gets?) connected|connected|on)(?: (?:over|via|by|to|with|through)(?: my phone| the phone)?(?: bluetooth)?)?""") {
            val name = (this["name"] ?: this["own"])!!
            if (Regex("(?:my |the )?car", RegexOption.IGNORE_CASE).matches(name) && "bluetooth" !in whole.lowercase()) car(true)
            else if ((sure || !Regex("connect|pair").containsMatchIn(whole.lowercase())) && "bluetooth" !in whole.lowercase() && unheard(name)) null else device(name, true)
        }
        say("""(?:$ME|(?:my )?bluetooth )?(?:disconnect|disconnects|disconnected|unpair)(?: my phone| it)?(?: from)? (?<name>.+?)(?:'s)?(?: (?:(?:over|via|by|with|through|on) )?bluetooth)?|(?<own>.+?)(?:'s)?(?: bluetooth)? (?:disconnects?|(?:is|are|gets?) disconnected|disconnected|loses? (?:the )?connection)(?: (?:over|via|by|from|with|through)(?: my phone| the phone)?(?: bluetooth)?)?""") {
            val name = (this["name"] ?: this["own"])!!
            if (Regex("(?:my |the )?car", RegexOption.IGNORE_CASE).matches(name) && "bluetooth" !in whole.lowercase()) car(false)
            else if (sure && "bluetooth" !in whole.lowercase() && unheard(name)) null else device(name, false)
        }

        // Apps: only those this phone has, so that “open the door” isn't one
        say("""$ME(?:open|launch|start|use|enter|run|switch to|go (?:in)?to|(?:am )?(?:in|on|using))(?:s|ing|ed)? (?:the |my )?(?<app>.+?)(?: app)?|(?:the )?(?<own>.+?)(?: app)? (?:opens|is opened|gets opened|is open|open|opened|starts|is launched|launches)""") {
            val name = (this["app"] ?: this["own"])!!
            (known.app(name) ?: unless(sure || "app" !in whole.lowercase()) { unknown(name); AppRef("", "") })
                ?.let { Trigger.App(listOf(it).filter { app -> app.pkg.isNotEmpty() }) }
        }
        say("""$ME(?:close|exit|leave|quit|stop using|finish with|get out of)(?:s|ing|ed)? (?:the |my )?(?<app>.+?)(?: app)?|(?:the )?(?<own>.+?)(?: app)? (?:closes|is closed|gets closed|closed|quits)""") {
            known.app((this["app"] ?: this["own"])!!)?.let { Trigger.App(listOf(it), opened = false, closed = true) }
        }

        // Places
        say("""$ME(?:not|no longer|away from|out of)(?: (?:at|in|near))?(?: the| my)? (?<place>.+?)(?: any ?more)?""") {
            known.place(this["place"]!!)?.let { Trigger.Leave(it) } ?: if (isPlace(this["place"]!!)) Trigger.Leave(where(this["place"]!!)) else null
        }
        say("""$ME(?:leave|left|exit|depart(?: from)?|go out of|get out of|walk out of|am leaving|am away from|go away from|get away from|move away from)(?:s|ing)? (?:the |my )?(?<place>.+?)|leaving (?:the |my )?(?<own>.+?)|$ME(?<out>go out|leave)""") {
            (this["place"] ?: this["own"] ?: "Home").let { if (further(it)) null else Trigger.Leave(where(it)) }
        }
        say("""(?:$ME(?:get|got|arrive|arrived|come|came|reach|reached|enter|return|returned|go|walk|drive|pass|hit|am|'m)?(?:s|ing)?(?: back)?(?: (?:to|at|in|into|near|close to|by))?|arriving(?: at| in)?|arrival at|getting(?: to)?|(?:i'm|we're)(?: back)?(?: (?:at|in|near))?)(?: the| my)? (?<place>.+?)(?: (?<from>from) .+)?""") {
            val name = this["place"]!!
            if (Regex("^(?:an?|any|some|it|there|that|to|dark|light|not|no|off|out|on|done|never|with|without|about|away) |^(?:it|there|dark|light|up|out|in|on|off)$|message|text|e-?mail|notification|call|%|percent", RegexOption.IGNORE_CASE).containsMatchIn(name)) null
            // “Get rid of it”: one only gets to a place, or home.
            else if (Regex("(?:^| )(?:get|got|gets|getting) ${Regex.escape(name.lowercase())}(?: from .*)?$").containsMatchIn(whole.lowercase()) && known.place(name) == null && !isPlace(name)) null
            else if (further(name)) null
            // “I'm watching a film” is no place either.
            else if (Regex("^(?:i'm|i am|we're|we are) (?!(?:back|at|in|near|just|finally|getting|arriving|coming) )", RegexOption.IGNORE_CASE).containsMatchIn(whole) && known.place(name) == null && !isPlace(name)) null
            else if (has("from") && known.place(name) == null) null
            // Without a word that has to do with places it can be anything
            else if (sure && known.place(name) == null && !isPlace(name) && !Regex("arriv|get|got|come|came|reach|enter|return|back|hit").containsMatchIn(whole.lowercase().substringBefore(name.lowercase()))) null
            else Trigger.Arrive(where(name))
        }
    }

    // ---- What has to be true ----

    private const val BE = """(?:'s|'re|'m| is| are| am| was)?(?:n't| not)?(?: currently| already| still| set)?"""
    private const val STATE = """(?<state>on|off|enabled|disabled|active)"""
    override val tests: List<Rule<Condition>> = buildList {
        fun say(words: String, make: Found.() -> Condition?) = add(Rule(words, make))
        fun Found.yes() = !Regex("n't| not |no longer").containsMatchIn(whole.lowercase())
        fun Found.on() = (this["state"]?.lowercase() !in listOf("off", "disabled")) == yes()

        say("""(?:the |my )?(?:phone's |phone )?batt(?:ery)?(?: level| percentage)?(?:'s| is| has| gets)? (?<way>above|over|more than|higher than|at least|below|under|less than|lower than) (?<n>$NUM) ?(?:%|percent)?""") {
            val n = number(this["n"]!!.lowercase()) ?: return@say null
            if (Regex("above|over|more|higher|least").containsMatchIn(this["way"]!!.lowercase())) Condition.BatteryAbove(n) else Condition.BatteryBelow(n)
        }
        say("""(?:the |my )?(?:battery) is (?:low|almost empty)""") { Condition.BatteryBelow(20) }
        say("""(?:(?:the |my )?$PHONE|it|the battery|i)$BE (?:charging|plugged in|on (?:the |a |its )?charger|being charged|connected to (?:a|the) charger)(?: my phone)?|charging|plugged in""") { Condition.Charging(yes()) }
        say("""(?:i|we|(?:the |my )?$PHONE|it)$BE (?:connected to|on) (?<net>.+)""") { net(this["net"]!!)?.takeIf { yes() }?.let { Condition.WifiIs(it) } }
        say("""(?:i|we|(?:the |my )?$PHONE|it)$BE (?:connected to|on) (?:the |my |a )?(?:(?<name>.+?) )?$WIFI(?: network)?""") {
            val name = this["name"]
            if (name == null || name.lowercase() in listOf("home", "work", "any")) { if (yes()) Condition.InternetVia(Internet.WIFI) else Condition.InternetVia(Internet.MOBILE) }
            else (known.network(name) ?: name.takeIf { plain(whole) != whole.trim() })?.takeIf { yes() }?.let { Condition.WifiIs(it) }
        }
        say("""(?:i|we|(?:the |my )?$PHONE|it)$BE (?:on|using) (?:mobile|cellular) data""") { Condition.InternetVia(if (yes()) Internet.MOBILE else Internet.WIFI) }
        say("""(?:there's|there is|i have|i've got) no (?:internet|connection|signal)(?: connection)?|i(?:'m| am) offline""") { Condition.InternetVia(Internet.NONE) }
        say("""(?:it's|it is|the time is|the time's) (?<range>(?:between|after|before) .+?)""") {
            val text = this["range"]!!
            windows.firstNotNullOfOrNull { rule -> rule.pattern.matcher(text.lowercase()).takeIf { it.matches() }?.let { m -> rule.make(Found(m, text, reader, sure)) } }?.let { Condition.TimeBetween(it.window) }
        }
        say("""(?:it's|it is) (?:at )?(?<night>night(?: ?time)?|dark(?: outside)?|late)|(?:it's|it is) (?:in )?(?:the )?(?<part>morning|afternoon|evening)|(?:it's|it is) (?<day>day ?time|light(?: outside)?)""") {
            Condition.TimeBetween(if (this["night"] != null) DayPart.NIGHT.window else if (this["day"] != null) TimeWindow(7 * 60, 19 * 60) else part(this["part"]!!.lowercase())!!.window)
        }
        say("""(?:it's|it is|today is|today's)(?: not)? (?:an? |on |the )?(?<days>$DAYS(?:(?:(?: to| through| till| until|,| and| or|, or) |-)$DAYS)*)""") {
            val days = dayNumbers(this["days"]!!.lowercase())
            Condition.Weekday(if (yes()) days else (1..7).toSet() - days)
        }
        say("""(?:the )?(?:do not disturb|don't disturb|dnd|focus(?: mode)?)$BE $STATE""") { Condition.DndOn(on()) }
        say("""(?:the )?(?:(?:battery|power)[ -]?(?:saver|saving)(?: mode)?|low power mode)$BE $STATE""") { Condition.BatterySaver(on()) }
        say("""(?:the )?(?:airplane|aeroplane|flight)(?: mode)?$BE $STATE""") { Condition.Airplane(on()) }
        say("""(?:the )?dark (?:mode|theme)$BE $STATE""") { Condition.DarkMode(on()) }
        say("""(?:my |the )?(?:bluetooth )?$PHONES$BE (?:connected|plugged in|on|in)|i$BE (?:wearing|using)(?: my| the)? $PHONES|i(?:'ve| have)(?: got)? (?:my |the )?$PHONES(?: (?:on|in|connected))?|with (?:my |the )?$PHONES|(?:my |the )?(?:bluetooth )?$PHONES connect|i (?:connect|plug in|put on) (?:my |the )?$PHONES""") { Condition.Headphones(yes()) }
        say("""(?:the |my )?(?:$PHONE|ringer|ringtone|sound)$BE (?:on |in )?(?<mode>silent|silenced|muted|mute|vibrate|vibration|normal|loud)(?: mode)?""") {
            Condition.Ringer(ringer(this["mode"]!!.lowercase()) ?: return@say null).takeIf { yes() }
        }
        say("""(?:the )?(?:media )?volume is (?<way>above|over|more than|higher than|below|under|less than|lower than) (?<n>$NUM) ?(?:%|percent)?""") {
            Condition.Volume(Regex("above|over|more|higher").containsMatchIn(this["way"]!!.lowercase()), number(this["n"]!!.lowercase()) ?: return@say null)
        }
        say("""(?:there(?:'s| is) )?(?:the |some |any )?(?:music|media|audio|something|a song|songs|spotify|it|that)$BE playing|i$BE listening to (?:music|something)""") { Condition.MusicPlaying(yes()) }
        say("""i$BE (?:driving|in (?:the|my) car)|i drive""") { known.cars.firstOrNull()?.let { Condition.BluetoothConnected(it, yes()) } }
        say("""i$BE (?:on|in) (?:a|the)(?: phone)? call|i$BE (?:on the phone|talking on the phone)""") { Condition.OnCall(yes()) }

        // The calendar, before all that one can be at
        val TIMES = """(?:right now|now|currently|at the moment|today|tomorrow)"""
        val ON = """(?:,? (?:for )?$TIMES)?"""
        val HAVE = """(?:(?:$TIMES,? )?(?:(?:i|we)(?:'ve| have| haven't| have not| don't have| do not have)(?: got)?|there(?:'s| is| are| isn't| aren't| is not| are not)|(?:i|we)(?:'m|'re| am| are)(?: not)?(?: currently| already| still)* (?:(?<at>in|at)|on|attending|having)))"""
        val PLANNED = """(?:planned|scheduled|booked|coming up|going on|on)"""
        fun Found.none() = !yes() || Regex("$L(?:no|nothing)$R").containsMatchIn(whole.lowercase())
        fun Found.day() = whole.lowercase().let { if (Regex("${L}tomorrow$R").containsMatchIn(it)) CalendarDay.TOMORROW else if (Regex("${L}today$R").containsMatchIn(it)) CalendarDay.TODAY else if (Regex(TIMES).containsMatchIn(it)) CalendarDay.NOW else null }
        /** “My calendar says vacation”, but “… says I'm busy” is any event. */
        fun Found.noted(): Condition? {
            val said = this["word"]!!.replace(Regex("^(?:(?:an?|the|my|any|on|word|words|marked|as) )+", RegexOption.IGNORE_CASE), "")
            return when {
                Regex("(?:busy|booked|$MEET|something|anything|nothing|free|empty)", RegexOption.IGNORE_CASE).matches(said) -> planned(day(), none() == (said.lowercase() in listOf("free", "empty")), "")
                said.count { it == ' ' } > 2 || Regex("(?:i|it|that|this|he|she|we)$R.*", RegexOption.IGNORE_CASE).matches(said) -> null
                else -> planned(day(), !none(), said)
            }
        }
        say("""$HAVE(?: no| any)? ${occasion()}(?: $PLANNED)?$ON(?<then> at $TIME)?""") { if (has("at") && placed()) null else which()?.let { planned(day(), !none(), it) } }
        say("""(?:$HAVE |(?:$TIMES,? )?)(?:anything|something|nothing)(?: else)?(?:'s| is)?(?: $PLANNED)?(?: (?:(?:in|on) )?(?:my|the|our) $DIARY)?$ON""") { if (Regex("$L(?:planned|scheduled|booked|$DIARY)$R").containsMatchIn(whole.lowercase())) planned(day(), !none(), "") else null }
        say("""${occasion()}(?:'s| is| are)(?:n't| not)? $PLANNED(?: for)?$ON""") { which()?.let { planned(day(), !none(), it) } }
        say("""(?:$TIMES,? )?(?:my|the|our) $DIARY(?:'s| is)(?:n't| not)?(?: (?:completely|totally|all|still))* (?:(?<free>empty|free|clear|open)|full|busy|booked(?: up)?|packed)$ON""") { planned(day() ?: CalendarDay.TODAY, has("free") != yes(), "") }
        say("""(?:my|the|our) $DIARY (?:says|shows|has|contains|lists|reads|mentions|(?:doesn't|does not) (?:say|show|have|contain|mention))(?: that)?(?: (?:i'm|i am|it's|it is|there's|today is|tomorrow is))? (?<word>.+?)$ON""") { noted() }
        say("""(?:$TIMES(?:'s| is)? )?(?:(?:there's|there is|i have|i've got|it says|it's) )?(?<word>.+?)(?:(?: is| are| stands)(?:n't| not)?)? (?:in|on) (?:my|the|our) $DIARY$ON""") { noted() }

        say("""(?:the |my )?(?:$PHONE|screen)$BE (?<state>locked|unlocked)""") { Condition.Locked((this["state"]!!.lowercase() == "locked") == yes()) }
        say("""(?:my |the )?(?<device>.+?)$BE connected(?: (?:over|via|by) bluetooth)?|(?:i|the phone|my phone)$BE connected to (?:my |the )?(?<to>.+?)""") {
            val name = (this["device"] ?: this["to"])!!
            val device = known.device(name)
            if (device != null || !sure && Regex("(?:an?y? )?(?:bluetooth|(?:bluetooth )?device|watch)", RegexOption.IGNORE_CASE).matches(name)) Condition.BluetoothConnected(device, yes())
            else net(name)?.takeIf { yes() }?.let { Condition.WifiIs(it) }
        }
        say("""(?:(?:the )?(?<app>.+?)(?: app)?$BE (?:open|in front|on the screen|running)|i$BE (?:using|in) (?<used>.+?))""") {
            known.app((this["app"] ?: this["used"])!!)?.let { Condition.AppInFront(it, yes()) }
        }
        say("""i$BE(?: (?:at|in|near))?(?: the| my)? (?<place>.+?)""") {
            val name = this["place"]!!
            if (known.place(name) == null && (sure || !Regex("^i(?:'m| am| was)?(?:n't| not)?(?: currently| already| still)? (?:at|in|near)$R").containsMatchIn(whole.lowercase())) && name.lowercase() !in listOf("home", "work", "office", "school", "gym")) null else Condition.AtPlace(where(name), yes())
        }
    }

    // ---- Steps ----

    private const val STREAM = """(?:media|music|video|ring(?:er|tone|ing)?|calls?|notifications?|alarms?|system)"""
    private fun stream(said: String?): VolumeStream = when {
        said == null -> VolumeStream.MEDIA
        said.startsWith("ring") || said.startsWith("call") -> VolumeStream.RING
        said.startsWith("notif") -> VolumeStream.NOTIFICATION
        said.startsWith("alarm") -> VolumeStream.ALARM
        else -> VolumeStream.MEDIA
    }

    /** “to 50 percent”, “to the max”, “up”. */
    private fun Found.level(said: String): Int? {
        // “Up by 10 percent” would need the volume it has now.
        if (Regex("^(?:(?:up|down)(?: again)? )?by ").containsMatchIn(said.lowercase())) return null
        val text = said.lowercase().replace(Regex("""^(?:(?:right |all the way |way )?(?:up|down)(?: again)? (?=to|by))?(?:(?:to|at|on|by|the|a|its|it) )*"""), "").replace(Regex(""" ?(?:%|percent|per cent|volume|brightness|level|blast)$"""), "").trim()
        number(text)?.let { return it.takeIf { it in 0..100 } }
        return when {
            Regex("""(?:max(?:imum)?|full|highest|loudest|brightest|all the way up|up all the way|as (?:loud|high|bright) as possible|top)""").matches(text) -> 100
            Regex("""(?:min(?:imum)?|zero|mute|off|lowest|silent|nothing|all the way down|down all the way|as (?:low|quiet|dark) as possible|quietest|darkest)""").matches(text) -> 0
            Regex("""(?:half|half ?way|medium|middle|normal)(?: up)?""").matches(text) -> 50
            text == "a quarter" || text == "quarter" -> 25
            text == "three quarters" -> 75
            Regex("""(?:(?:a )?(?:bit|little|lot) )?(?:up|louder|loud|high|higher|brighter|bright|more|way up)(?: a (?:bit|little|lot))?""").matches(text) -> about(80)
            Regex("""(?:(?:a )?(?:bit|little|lot) )?(?:down|quieter|quiet|low|lower|darker|dark|dimmer|dim|less|way down|soft|softer)(?: a (?:bit|little|lot))?""").matches(text) -> about(20)
            else -> null
        }
    }

    private fun ringer(said: String): RingerMode? = when {
        Regex("silen|mute|quiet").containsMatchIn(said) -> RingerMode.SILENT
        "vibrat" in said -> RingerMode.VIBRATE
        Regex("normal|loud|ring|sound|on|usual").containsMatchIn(said) -> RingerMode.NORMAL
        else -> null
    }

    private val switches = listOf(
        """(?:the )?$WIFI(?: connection)?""" to Switch.WIFI, """blue ?tooth(?: connection)?""" to Switch.BLUETOOTH,
        """(?:mobile|cellular|cell|4g|5g) ?(?:data|internet|network)?|data(?: connection)?""" to Switch.DATA,
        """(?:airplane|aeroplane|air plane|flight|plane)(?: mode)?""" to Switch.AIRPLANE,
        """(?:do not|don't|dont) disturb(?: mode)?|dnd(?: mode)?|focus(?: mode)?""" to Switch.DND,
        """flash ?light|torch|flash|phone light|lantern|led(?: light)?""" to Switch.FLASHLIGHT,
        """silent(?: mode)?|silence|vibrate and silent""" to Switch.SILENT, """(?:phone )?sounds?|ringer|ringtone""" to Switch.SOUND,
        """(?:dark|night) (?:mode|theme)""" to Switch.DARK, """(?:battery|power|energy)[ -]?(?:saver|saving)(?: mode)?|low[ -]power(?: mode)?""" to Switch.SAVER,
        """(?:screen )?auto[ -]?rotat(?:e|ion)(?: screen)?|(?:automatic |auto )?(?:screen )?rotation|automatic rotation of the screen""" to Switch.ROTATION,
    ).map { (words, what) -> Regex(words) to what }
    private fun Found.switches(said: String): List<Switch>? = said.lowercase().split(Regex("""\s*(?:,|\+|&|(?<!\p{L})and(?!\p{L}))\s*""")).filter { it.isNotBlank() }.map { one ->
        val name = one.trim().replace(Regex("^(?:the|my|both|also) "), "")
        switches.firstOrNull { it.first.matches(name) }?.second ?: if (name == "light" && !known.homeAssistant) Switch.FLASHLIGHT else return null
    }.ifEmpty { null }

    override val steps: List<Rule<List<Action>>> = buildList {
        fun say(words: String, make: Found.() -> List<Action>?) = add(Rule(words, make))
        fun one(words: String, make: Found.() -> Action?) = say(words) { make()?.let(::listOf) }

        // Waiting, before “pause” can mean the music
        one("""(?:wait|pause|delay|hold on|hold)(?: for)?(?: like| about| around| maybe)? (?<long>$LONG)|(?:after|in)(?: like| about| around)? (?<then>$LONG)(?: later)?|(?<late>$LONG) later""") { Action.Wait(within(1..HOUR, seconds((this["long"] ?: this["then"] ?: this["late"])!!.lowercase()) ?: return@one null)) }

        // Sound
        one("""(?:mute|silence)(?: the| all| my)* (?:media|music|video|media volume|media sound|volume|sound)|(?:turn|set|put) (?:the )?(?:media |music )?(?:volume|sound) (?:off|to mute)|mute""") { Action.SetVolume(VolumeStream.MEDIA, 0) }
        one("""(?:(?:set|turn|put|change|make|keep|raise|lower|increase|decrease|bring|crank|adjust|get|reduce)(?: (?:up|down))? )?(?:the |my )?(?:(?<stream>$STREAM)(?:'s)? )?(?:vol(?:ume)?|loudness)(?: level)?(?: (?:of|for) (?:the |my )?(?<of>$STREAM))?(?: (?<how>.+))?""") {
            val said = this["how"]
            val verb = Regex("^(?:turn|crank|bring|put) (up|down)|^(raise|increase|lower|decrease|reduce)").find(whole.lowercase())?.value.orEmpty()
            val level = said?.let { level(it) ?: return@one null } ?: level(if (Regex("up|raise|increase").containsMatchIn(verb)) "up" else if (verb.isNotEmpty()) "down" else return@one null)
            Action.SetVolume(stream((this["stream"] ?: this["of"])?.lowercase()), level ?: return@one null)
        }
        one("""(?:(?:set|put|turn) (?:it |the phone )?(?:to |on |at )?)?(?:the )?(?<how>max(?:imum)?|full|highest|half|minimum|lowest) (?:(?<stream>$STREAM) )?volume|turn it (?<way>up|down)(?: (?:a bit|a little))?|(?:make (?:it|the (?:sound|volume|music|phone)) )?(?<loud>(?:a (?:bit|little|lot) )?(?:louder|quieter|softer))|(?:turn|crank) (?:up|down)(?: the| my)? (?<stream2>$STREAM|sound)(?: (?<to>.+))?|(?:turn|crank)(?: the| my)? (?<stream3>$STREAM|sound) (?<to2>(?:up|down).*)|""" +
            // “Put the ringer at full volume”. “Set the alarm to 7” is a time, and “put the ringer on normal” is no volume.
            """(?:set|put|turn|keep|crank|bring|make)(?: the| my| all| all the)? (?<stream4>$STREAM) (?<to3>(?:(?:up |down |all the way up |all the way down )?(?:to|at|on) )?(?:the )?(?:(?:max(?:imum)?|full|half|highest|loudest|min(?:imum)?|lowest|quietest)(?: volume| level| blast)?|$NUM ?(?:%|percent)(?: volume)?)|all the way (?:up|down)|to (?<bare>[2-9]\d|100))""") {
            if (has("bare") && "alarm" in this["stream4"]!!.lowercase()) return@one null
            val to = this["to"] ?: this["to2"] ?: Regex("^(?:turn|crank) (up|down)").find(whole.lowercase())?.groupValues?.get(1)
            Action.SetVolume(stream((this["stream"] ?: this["stream2"] ?: this["stream3"] ?: this["stream4"])?.lowercase()), level(this["how"] ?: this["way"] ?: this["loud"] ?: this["to3"] ?: to ?: return@one null) ?: return@one null)
        }
        one("""(?:mute|silence)(?: the| my)? (?:$PHONE|ringer|ringtone|calls?|ringing)|be quiet|quiet mode|(?:(?:switch|turn|set|put|pop|change|go|be|stay|get|return|bring|keep|leave)(?: it)?(?: the| my)?(?: $PHONE| ringer| ringtone| ringing| sound)?|(?:the |my )?(?:$PHONE|ringer|ringtone|sound)(?: to)?(?: (?:go|goes|went|be|is|switch|switches|stay|stays))?)(?: over| back| completely| totally| fully)*(?: (?:to|on|in|into|onto))? (?<mode>silent|silence|vibrate|vibration|vibrating|normal|loud|ring|mute)(?: mode)?(?: only)?|(?<alone>silent|vibrate|vibration|normal|ring) mode(?: on)?|(?:on )?(?<bare>silent)|turn on (?:the )?(?<turned>silent|vibrate|vibration|normal|ring)(?:er)?(?: mode)?|only (?<only>vibrate)s?|cut(?: off)? (?:the |my )?(?:ringer|ringtone|ringing|sound)(?: (?:of|on) (?:the |my )?$PHONE)?""") {
            Action.SetRinger(ringer((this["mode"] ?: this["alone"] ?: this["turned"] ?: this["only"] ?: "silent").lowercase()) ?: return@one null)
        }
        one("""(?:unmute|unsilence)(?: (?:the|my))?(?: (?:$PHONE|ringer|sound|ringtone))?|(?:turn|switch) off (?:the )?(?:silent|silence|vibrate|vibration)(?: mode)?|(?:(?:take|put|get|turn|switch|bring|be|go|come)(?: it)?(?: the| my)?(?: $PHONE| ringer| ringtone)?|(?:the |my )?$PHONE) (?:off|out of|back from) (?:the )?(?:silent|silence|mute|vibrate|vibration|(?<dnd>do not disturb|dnd))(?: mode)?""") { if (has("dnd")) Action.SetDnd(false) else Action.SetRinger(RingerMode.NORMAL) }
        one("""(?:vibrate|buzz|shake)(?: (?:the |my )?$PHONE| me)?(?: (?:for )?(?:$LONG))?(?: (?:once|twice|briefly|shortly))?|(?:make |give (?:me )?)?(?:a |one )?(?:(?:short|quick|little|brief|small) )?(?:vibration|buzz)""") {
            if (reader.lasting && Regex("vibrate(?: (?:the |my )?$PHONE)?").matches(whole.lowercase())) Action.SetRinger(RingerMode.VIBRATE) else Action.Vibrate()
        }

        say("""(?:flash|blink)(?: the| my)? (?:flash ?light|light|torch|phone)(?: (?:once|twice|briefly))?""") { listOf(Action.Flashlight(Toggle.ON), Action.Wait(1), Action.Flashlight(Toggle.OFF)) }

        // Until someone stops it
        val LOUDLY = """(?: (?:(?:very |really |super |as )?loud(?:ly)?(?: as (?:possible|you can))?|out loud|like crazy|(?:at|on|with) (?:full|max(?:imum)?) volume|non-?stop|continuously|over and over|forever|""" +
            """(?<until>until (?:i|we|someone|somebody|it|the|my) .+?)|even (?:if|when|though) .+?|even on (?:silent|vibrate)(?: mode)?))*"""
        one("""(?:ring|wake me(?: up)?|(?:set|sound|ring|start|raise|trigger|play|set off|blast|give me|make) (?:an? |the |my )?(?:(?:very |really )?loud )?(?:alarm(?! (?:for|at|to) (?!(?:full|max(?:imum)?) volume))(?: clock| sound)?|siren)(?: go off| ring)?)(?: (?:the|my) $PHONE| me| it)?$LOUDLY(?: (?:with (?:the )?(?:text|message|words)|saying|that says)(?: that)? (?<text>.+))?""") {
            if (has("until")) open = true
            Action.Ring(words("text"))
        }
        one("""(?:beep|(?:play|make|start|blast|sound|give me) (?:an? |the |some |lots of )?(?<loud>(?:very |really )?loud |ringing )?(?:sound|noise|ringing|ringtone|alert|tone))$LOUDLY""") { if (has("loud") || Regex("loud|until|full|max|nonstop|non-stop").containsMatchIn(whole.lowercase())) { open = has("until"); Action.Ring() } else null }

        // Music
        // “Play some music at 30 percent volume”
        say("""(?:play|start|put on)(?: some| the| my)? (?:music|songs?)(?: (?:at|on|with))(?: a)? (?:volume (?<to>.+)|(?<how>.+?) volume)""") {
            listOf(Action.SetVolume(VolumeStream.MEDIA, level((this["to"] ?: this["how"])!!) ?: return@say null), Action.Media(MediaCommand.PLAY))
        }
        one("""play|(?:hit|press|tap|push) play(?: on)?(?: the)?(?: music)?|play it|(?:play|start|resume|continue|put on|turn on|start playing|continue playing)(?: the| some| my)? ?(?:music|songs?|media|audio|playback|podcasts?|playlist|tunes?|playing)(?: again)?|(?:carry|go|keep) on (?:with(?: the| my)? (?:music|songs?|podcasts?|playlist|audio ?book)|playing(?: the| my)?(?: music)?)|(?:continue with|keep playing)(?: the| my)? (?:music|songs?|podcasts?|playlist)|keep (?:the|my) music (?:playing|going)|keep playing|(?:start|resume) it(?: again)?|unpause(?: the)?(?: music)?|resume""") { Action.Media(MediaCommand.PLAY) }
        one("""pause|(?:hit|press|tap|push) pause|(?:pause|stop) (?:it|that|everything|whatever(?:'s| is) (?:playing|on))|(?:pause|stop|turn off|end|halt|stop playing)(?: the| my)? ?(?:music|songs?|media|audio|playback|podcast|playing|video|radio)(?: playing)?""") { Action.Media(MediaCommand.PAUSE) }
        one("""play(?:/| or | and )pause(?: the)?(?: music)?""") { Action.Media(MediaCommand.PLAY_PAUSE) }
        one("""(?:skip|play|go to|skip to|jump to)?(?: to)?(?: the| this)? ?(?:next) (?:song|track|one|video|episode)|skip(?: the| this)? ?(?:song|track|one|it)?|next""") { Action.Media(MediaCommand.NEXT) }
        one("""(?:go back(?: to)?|play|back to)?(?: the)? ?(?:previous|last) (?:song|track|one)|go back (?:a|one) (?:song|track)""") { Action.Media(MediaCommand.PREVIOUS) }
        say("""play(?: some| my| the)?(?: (?:music|songs?|media|audio|a playlist|playlist|a song|something))? (?:on|in|from|with|using|through|via) (?<app>.+?)(?: app)?""") { known.app(this["app"]!!)?.let { playIn(it) } }
        say("""open (?:the )?(?<app>.+?)(?: app)? and (?:play|start|hit play|press play)(?: the| some| my)?(?: music| playing)?""") { known.app(this["app"]!!)?.let { playIn(it) } }

        // On and off
        // “Turn the torch on for two minutes and then switch it off again”: the first already did that.
        say("""(?:turn|switch|put|shut) it (?:back )?(?<how>on|off)(?: again)?""") {
            turnIt(this["how"]!!.lowercase() == "on")
        }
        say("""(?:turn|switch|put|flip|shut|take) (?<state>on|off) (?<what>.+)|(?:turn|switch|put|set|shut|keep|leave|take) (?<it>.+?) (?:to |back )?(?<how>on|off)(?: again)?|(?<just>.+?) (?:(?:is|are) )?(?:switched |turned )?(?<so>on|off)|(?<first>on|off) (?:the |my )?(?<thing>.+)""") {
            val on = (this["state"] ?: this["how"] ?: this["so"] ?: this["first"])!!.lowercase() == "on"
            switches((this["what"] ?: this["it"] ?: this["just"] ?: this["thing"])!!)?.map { it.turn(on) }
        }
        say("""(?<verb>enable|activate|start|disable|deactivate|stop|toggle|enter|exit|(?:go|switch|change) (?:in)?to|switch|flip)(?: the| my)? (?<what>.+)|(?<just>(?:do not|don't|dont) disturb|dnd|(?:airplane|flight|dark|night) mode|dark theme|(?:battery|power) saver)""") {
            val on = when (this["verb"]?.lowercase()) { "disable", "deactivate", "stop", "exit" -> false; "toggle", "switch", "flip" -> null; else -> true }
            switches((this["what"] ?: this["just"])!!)?.takeIf { on != null || it.all(Switch::toggles) }?.map { it.turn(on) }
        }
        one("""(?:turn|switch) (?<state>on|off)(?: the| my| all| all the)* (?<what>.*?)(?: ?(?<kind>lights?|lamps?|fan|heater|heating|ac|a\.c\.|air ?con(?:ditioner|ditioning)?|plug|socket|tv|television|boiler|outlet))|(?:turn|switch)(?: the| my| all| all the)* (?<whats>.*?)(?: ?(?<kinds>lights?|lamps?|fan|heater|heating|ac|air ?con(?:ditioner|ditioning)?|plug|socket|tv|television|boiler|outlet)) (?<how>on|off)""") {
            if (!known.homeAssistant) return@one null
            val kind = (this["kind"] ?: this["kinds"])!!.lowercase()
            val domain = when { kind.startsWith("li") || kind.startsWith("la") -> "light"; kind == "fan" -> "fan"; kind.startsWith("t") -> "media_player"; Regex("^(?:ac|a\\.c|air|heat|boil)").containsMatchIn(kind) -> "climate"; else -> "switch" }
            val name = ((this["what"] ?: this["whats"]).orEmpty() + if (domain == "light") "" else " $kind").trim().lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
            note(t("Check the name of the device in Home Assistant."))
            Action.HomeAssistant("$domain.turn_${(this["state"] ?: this["how"])!!.lowercase()}", if (name.isEmpty()) "all" else "$domain.$name")
        }

        // “Put the phone in airplane mode”
        say("""(?:put|set|switch|change|turn)(?: it| (?:the|my) $PHONE)? (?:in|into|to|on) (?:the )?(?<what>.+)""") { switches(this["what"]!!)?.filter { it != Switch.SOUND && it != Switch.SILENT }?.ifEmpty { null }?.map { it.turn(true) } }
        one("""(?:turn|switch) on (?:the )?light (?:mode|theme)|(?:(?:put|set|switch|change|turn|go)(?: it| (?:the|my) $PHONE)? (?:(?:back )?(?:in|into|to|on)) )?(?:the )?light (?:mode|theme)|(?:enable|activate|use) (?:the )?light (?:mode|theme)|(?:set|change|switch|turn)(?: the| my)?(?: $PHONE(?:'s)?| system)? theme to (?<theme>dark|light)""") { Switch.DARK.turn(this["theme"]?.lowercase() == "dark") }
        one("""save (?:the |my |some )?(?:battery|power)(?: mode)?|(?:put|set|switch|turn)(?: it| (?:the|my) $PHONE)? (?:in|into|to|on) (?:battery|power) sav(?:er|ing)(?: mode)?""") { Switch.SAVER.turn(true) }

        // Which way the screen is turned, and how long it stays on
        val SCREEN = """(?:screen|display|$PHONE)"""
        one("""(?:rotate|turn|flip|set|switch|change|put|lock|keep|hold|force|go|make|fix|leave)(?: it)?(?: the| my)?(?: $SCREEN)?(?:'s)?(?: orientation| rotation)?(?: always)?(?: back)?(?: (?:to|in|into|on))?(?: the)? (?<way>landscape|portrait|sideways|upright|horizontal(?:ly)?|vertical(?:ly)?)(?: mode| orientation| position)?(?: only)?|(?<mode>landscape|portrait) (?:mode|orientation)(?: on)?""") {
            Action.RotateScreen(if (Regex("^(?:landscape|sideways|horizontal)").containsMatchIn((this["way"] ?: this["mode"])!!.lowercase())) Turn.SIDEWAYS else Turn.UPRIGHT)
        }
        one("""(?:turn|switch) off (?:the )?(?:(?:screen |auto[ -]?)?(?:rotation|rotate|orientation)|portrait) lock|(?:turn|switch) (?:the )?(?:(?:screen )?(?:rotation|orientation)|portrait) lock off|(?:disable|deactivate|remove|release)(?: the| my)? (?:(?:screen )?(?:rotation|orientation)|portrait) lock""") { Action.RotateScreen(Turn.WITH_PHONE) }
        one("""(?:turn on|switch on|enable|activate)(?: the| my)? (?:(?:screen |auto[ -]?)?(?:rotation|rotate|orientation)|portrait) lock|(?:turn|switch) (?:the )?(?:(?:screen )?(?:rotation|orientation)|portrait) lock on|(?:(?:screen )?(?:rotation|orientation)|portrait) lock(?: on)?""") { Action.RotateScreen(Turn.UPRIGHT) }
        one("""(?:lock|fix|freeze|stop|disable|block)(?: the| my)?(?: $SCREEN(?:'s)?)?(?: from)? ?(?:auto[ -]?)?(?:rotation|orientation|rotating|turning(?! o)|rotate)|(?:don't|do not|never) (?:let the $SCREEN (?:rotate|turn(?! o))|rotate the $SCREEN)|(?:rotate|turn) (?:it|the $SCREEN) back""") { Action.RotateScreen(Turn.UPRIGHT) }
        one("""(?:unlock|allow|free)(?: the| my)?(?: $SCREEN(?:'s)?)? ?(?:to )?(?:auto[ -]?)?(?:rotation|orientation|rotate)|let (?:the|my) $SCREEN (?:rotate|turn)(?: freely| by itself| automatically| with the phone)?""") { Action.RotateScreen(Turn.WITH_PHONE) }
        one("""rotate(?: (?:the|my) $SCREEN| it)?""") { Action.RotateScreen(Turn.SIDEWAYS) }
        val LIT = """(?:on|awake|lit|alight|active)"""
        one("""(?:keep|leave|make|let|have)(?: the| my)? $SCREEN(?: $SCREEN)?(?: always)?(?: to)? (?:stays? |be |turned )?$LIT(?: (?:all the time|always|permanently|constantly))?(?: for (?<long>$LONG))?|(?:(?:the |my )?$SCREEN )?(?:should |must |has to |to )?(?:always )?(?:stays?|remains?|be|always) $LIT(?: for (?<stays>$LONG))?|""" +
            """(?:don't|do not|never) (?:let (?:the|my) $SCREEN (?:turn off|go off|go dark|go to sleep|sleep|time out|lock)|turn off (?:the|my) $SCREEN|turn (?:the|my) $SCREEN off)|(?:stop|prevent|keep) (?:the|my) $SCREEN from (?:turning off|going (?:off|dark|to sleep)|sleeping|timing out|locking)""") {
            Action.ScreenTimeout((this["long"] ?: this["stays"])?.let { seconds(it.lowercase()) ?: return@one null } ?: 0)
        }
        one("""(?:(?:turn|switch|shut)(?: off)? (?:the |my )?(?:screen|display)(?: off)?|(?:make|let|have) (?:the|my) (?:screen|display) (?:turn|go) off) after (?<after>$LONG)(?: of (?:inactivity|no use|doing nothing))?|(?:(?:set|change|make|put|turn|adjust|increase|reduce|extend|lower|raise|shorten) )?(?:the |my )?(?:screen|display)(?:'s)?[ -]?(?:time[ -]?out|off time|sleep time|sleep|timer)(?: time| delay| duration)? ?(?:to |at |of |is )?(?<set>$LONG|never)""") {
            Action.ScreenTimeout((this["after"] ?: this["set"])!!.lowercase().let { if (it == "never") 0 else seconds(it) ?: return@one null })
        }

        // The screen
        one("""(?:(?:set|turn|change|make|put|keep|lower|raise|increase|decrease|dim|adjust|reduce|bring)(?: (?:up|down))? )?(?:the |my )?(?:screen(?:'s)? |display |phone(?:'s)? )?brightness(?: level)?(?: of (?:the |my )?(?:screen|display|phone))?(?: (?<how>.+))?""") {
            val verb = Regex("^(?:turn|bring|put) (up|down)|^(raise|increase|lower|decrease|reduce|dim)").find(whole.lowercase())?.value.orEmpty()
            Action.Brightness((this["how"]?.let { level(it) ?: return@one null } ?: level(if (Regex("up|raise|increase").containsMatchIn(verb)) "up" else if (verb.isNotEmpty()) "down" else return@one null)) ?: return@one null)
        }
        one("""(?:(?:set|put|turn)(?: it)?(?: to| on)? )?(?:the )?(?<how>max(?:imum)?|full|highest|half|minimum|lowest) (?:screen )?brightness|(?:(?:make|turn|set|get) )?(?:the |my )?(?:screen|display) (?:to )?(?:get |go |be |become )?(?<way>(?:a (?:bit|little|lot) )?(?:brighter|darker|dimmer|bright|dark|dim)|(?:to )?(?:max(?:imum)?|full))|(?<dim>dim|brighten)(?: the| my)? (?:screen|display|phone)(?: (?:down|up))?(?: (?<to>to .+))?""") {
            Action.Brightness(level(this["to"] ?: this["how"] ?: this["way"] ?: if (this["dim"]!!.lowercase() == "dim") "down" else "up") ?: return@one null)
        }
        one("""lock(?: (?:the|my))? ?(?:phone|screen|device|it)?|turn(?: off)?(?: the| my)? (?:screen|display)(?: off)?""") { Action.LockScreen.takeIf { whole.lowercase().startsWith("lock") || "off" in whole.lowercase() } }
        one("""(?:(?:take|grab|make|capture|get)(?: me)?(?: an?| the)? ?)?(?:screen ?shot|screen ?grab|picture of (?:the|my) screen)|capture (?:the |my )?screen""") { Action.TakeScreenshot }

        // The notification that started it
        val NOTICE = """(?:it|that|them|(?:the|this|that|any|all)(?: new)? ?(?:notification|alert)s?)"""
        one("""(?:$HIDE|close)(?: $NOTICE| (?:all|any|every|each|my|the|new)(?: (?:the|new|of))?)?(?: (?:right )?away| immediately| again)?(?: (?:until (?:in )?|for )(?<long>$LONG))?(?: later)?|(?:make $NOTICE |(?:be )?)(?:disappear|vanish|go away|hidden|dismissed)|hide (?:the|this|that) (?:message|text|e-?mail)|(?:delete|cancel) (?:the|this|that) (?:notification|alert)""") {
            // “close” what?
            if (whole.lowercase() == "close") null else hide(this["long"]?.let { seconds(it.lowercase()) }).also { open = !has("long") }
        }
        val RETURN = """(?:show|bring|give|send|remind|put|pop)(?: $NOTICE| me| of| about)*(?: (?:back|again|up|to me))*"""
        one("""(?:$HIDE|snooze) $NOTICE,? (?:and then|and|then),? (?:$RETURN (?:(?:in|after) (?<long>$LONG)(?: later)?|(?<later>$LONG) later|later)|(?:(?:in|after) (?<first>$LONG)|(?<second>$LONG) later|later),? $RETURN)""") {
            hide(listOf("long", "later", "first", "second").firstNotNullOfOrNull { this[it] }?.let { seconds(it.lowercase()) }, later = true)
        }
        one("""(?:snooze|show (?:me )?$NOTICE again(?= (?:in|after)))(?: $NOTICE)?(?: (?:for|in|until|after) (?<long>$LONG)| (?:until |for )?later| for a (?:while|bit))?""") { if (before.lastOrNull() is Action.HideNotification) null else hide(this["long"]?.let { seconds(it.lowercase()) }, later = true).also { open = !has("long") } }

        // What came in
        val SAY = """(?:say|speak|announce|read|tell(?: me| us)?|hear|know|give me|let me know)(?: me| to me| us)?(?: out loud| aloud| out)?"""
        val LOUD = """(?:(?: out)? loud(?:ly)?| aloud| out| to me| for me)*"""
        // “Read it to me” at eight: then nothing came
        one("""(?:read|say|speak|announce|tell me)(?: me| to me)?(?: out loud| aloud| out)? (?:it|that|them)$LOUD""") { if (trigger is Trigger.TimeOfDay) Action.Speak("") else null }
        one("""(?:read|say|speak|announce|tell me)(?: me| to me)?(?: out loud| aloud| out)? (?:it|that|them|(?:the|this|that)(?: new| full| whole)? ?(?:text(?: message)?|message|e-?mail|notification|subject|content)s?|what (?:it says|they wrote|it is|it's about))$LOUD""") { Action.Speak(whatCame()) }
        one("""(?:be )?(?:read|announce)(?: out| loud| aloud| to me| me)*""") { if (trigger is Trigger.Message || trigger is Trigger.Email || trigger is Trigger.Notification) Action.Speak(whatCame()) else null }
        one("""$SAY (?:who (?:it is from|it's from|sent it|wrote(?: it| me)?|texted(?: me)?|it is|it was|(?:is |was )?(?:writing|calling|texting)(?: me)?|call(?:ed|s)(?: me)?|rang(?: me)?)|who's (?:writing|calling|texting)(?: me)?|(?:the )?(?:caller|caller's name|name of the caller)|(?:the )?(?:sender|name of the sender|sender's name))$LOUD""") { Action.Speak(whoCame()) }
        one("""$SAY (?:what time it is|what (?:the )?time is it|what the time is|(?:the |what's the |what is the )?(?:current )?time)(?: (?:now|right now))?$LOUD""") { Action.Speak("It is ${Detail.TIME.mark}.") }
        one("""$SAY (?:(?:the |today's |what's the |what is the )?(?:current )?date|what (?:day|date) (?:it is|is it|is today|today is|is it today)|what (?:the |today's )?date (?:it )?is|what day it is|the day)(?: (?:today|now))?$LOUD""") { Action.Speak("Today is ${Detail.DATE.mark}.") }
        one("""$SAY (?:the |my )?(?:battery(?: level| percentage| status| charge)?|how much (?:battery|charge) (?:is left|i have(?: left)?|there is|is there|i've got(?: left)?)|how full the battery is)$LOUD""") { Action.Speak("The battery is at ${Detail.BATTERY.mark}.") }
        // What comes next in the calendar, or what it was that started it
        val ASKED = """(?:(?:what(?: time)?|when|where)(?:'s| is)?(?: my| the| our)? (?:next|first|upcoming) (?:calendar )?(?:$MEET|(?:thing|item|entry)(?= (?:in|on) ))(?: (?:is|starts|begins|today|(?:in|on|from) (?:my|the|our) $DIARY))*|(?:which|what) $MEET (?:is|comes|(?:do )?(?:i|we)(?:'ve| have)(?: got)?) (?:next|coming up)|what(?:'s| is| comes) (?:coming up next|next|coming up|up next) (?:in|on) (?:my|the|our) $DIARY)"""
        val NEXT = """(?:(?:about )?(?:$ASKED|(?:my|the|our) (?:next|first|upcoming) (?:calendar )?(?:$MEET|(?:thing|item|entry)(?= (?:in|on) ))(?: (?:is|starts|begins|today|(?:in|on|from) (?:my|the|our) $DIARY))*|what(?:'s| is| comes) (?:coming up next|next|coming up|up next)(?: (?:today|for me))*))"""
        val LIST = """(?:(?:what(?:'s| is) )?(?:my|the|today's|tomorrow's|our) (?:$DIARY|meetings|appointments|events)|(?:what(?:'s| is) )?(?:tomorrow's first $MEET|my first $MEET(?= tomorrow))|what i(?: have|'ve got)(?= (?:for )?(?:today|tomorrow))|what(?:'s| is) (?:in|on) (?:my|the|our) $DIARY|what i (?:have|'ve got) (?:planned|scheduled|(?:in|on) (?:my|the) $DIARY))(?: (?:for |of )?(?:today|tomorrow|the day))?"""
        val THIS = """(?:(?:the |its )?(?:title|name|details?)(?: of (?:it|(?:the|that|this) (?:$MEET|$HELD)))?|(?:the|which|what|that|this|my|each|every)(?: $KIND)? (?:$MEET|$HELD|$SPOT)(?:'s (?:name|title))?(?: (?:it is|it's|is it|(?:it )?is called|i have|is (?:coming up|starting|next|about to start)))?|what(?:'s| is) (?:starting|it called))"""
        one("""$SAY $NEXT$LOUD|$ASKED""") { Action.Speak(Detail.NEXT_EVENT.mark) }
        one("""$SAY $LIST$LOUD""") { note(t("It is only the next event, not all of them.")); Action.Speak(Detail.NEXT_EVENT.mark) }
        one("""(?:show|notify|alert|remind|send|give)(?: me| us)?(?: an?| the)?(?: notification| reminder| alert)?(?: (?:of|about|with|for))? $NEXT""") { Action.ShowNotification(Detail.NEXT_EVENT.mark) }
        one("""$SAY $THIS$LOUD""") { if (trigger is Trigger.Calendar) Action.Speak(whatCame()) else null }
        one("""(?:remind|notify|alert|warn|inform|ping|nudge|show)(?: me| us)?(?: (?:of|about))? (?:it|that|them|this|what it is|$THIS)""") { if (trigger is Trigger.Calendar) tell() else null }
        one("""(?:notify|alert|remind|show) me (?:about )?(?:who (?:called|calls|is calling|rang)(?: me)?|who's calling(?: me)?)|let me know who (?:called|calls|is calling|rang)(?: me)?|let me know who's calling""") { Action.ShowNotification(whoCame()) }
        one("""copy (?:it|that|(?:the|this)(?: new)? ?(?:(?:text|words|content) of (?:the|this|that) )?(?:text(?: message)?|message|notification|content|code))(?: (?:to|into|in) (?:the |my )?clipboard)?""") {
            copyWhatCame()
        }

        // Where I am
        one("""(?:send|share|text|message|tell)(?: (?!my location|my position|my current|the )(?<one>.+?))?(?: (?:my|the))?(?: (?:current|live))? (?:location|position|whereabouts|where i am)(?: (?:to|with) (?<who>.+?))?(?: (?:on|via|by|with|through|in|over|using) (?<via>whatsapp|telegram|sms|text(?: message)?|message))?(?: (?:to|with) (?<whom>.+?))?""") {
            val via = this["via"]?.lowercase().orEmpty()
            location((this["one"] ?: this["who"] ?: this["whom"])?.let(::named), if ("whatsapp" in via) SendVia.WHATSAPP else if ("telegram" in via) SendVia.TELEGRAM else SendVia.SMS)
        }

        // Alarms and timers
        one("""(?:(?:set|create|add|make|put|give)(?: me)?(?: up)? )?(?:(?:an?|my|the) )?(?:new )?alarm(?: clock)?(?: (?:for|on))?(?: tomorrow| today)?(?: morning)?(?: (?:for|at|to|on))? (?<at>$TIME)(?: tomorrow| today)?(?: morning)?(?: (?:called|named|labell?ed|saying|that says|with the (?:name|label)) (?<label>.+))?|wake me(?: up)?(?: tomorrow)?(?: morning)?(?: at)? (?<up>$TIME)(?: tomorrow)?(?: morning)?""") {
            val at = time((this["at"] ?: this["up"])!!.lowercase())?.let { (moment, part) -> moment.early(part) } ?: return@one null
            Action.SetAlarm(at.hour, at.minute, if (this["label"] != null) words("label") else "")
        }
        // “Set an alarm for 6, otherwise set it for 8”
        one("""(?:(?:set|make|put) (?:it|one) )?(?:for|to|at|on) (?<at>$TIME)""") {
            if (before.lastOrNull() !is Action.SetAlarm) null else time(this["at"]!!.lowercase())?.let { (moment, part) -> moment.early(part) }?.let { Action.SetAlarm(it.hour, it.minute) }
        }
        one("""(?:(?:set|start|create|run|put on|make|give)(?: me)? )?(?:(?:an?|the|my) )?(?:(?:countdown|kitchen|eggs?|\p{L}+) )?timer(?: (?:for|of|to|with|at))? (?<long>$LONG)(?: (?:called|named|for|labell?ed) (?<label>.+))?|(?:(?:set|start|create|run|make|give)(?: me)? )?(?:(?:an?|the) )?(?<first>$LONG)[ -]?(?:countdown |kitchen )?timer""") {
            Action.StartTimer(seconds((this["long"] ?: this["first"])!!.lowercase()) ?: return@one null, if (this["label"] != null) words("label") else "")
        }
        one("""(?:(?:set|start)(?: me)? )?(?:an?|the|my) timer""") { note(t("You didn't say how long, so it is 5 minutes.")); Action.StartTimer() }

        // Camera and microphone
        one("""(?<alone>(?:a )?selfie)|(?:take|snap|shoot|capture|make|grab)(?: me)?(?: an?| the| some)? ?(?:(?<cam>front|back|rear)(?:[ -](?:facing )?camera)? )?(?<what>photo|picture|pic|selfie|image|shot|snapshot)s?(?: of .+?)?(?: (?:with|from|using|on) (?:the |my )?(?<with>front|back|rear|selfie|main|both).*)?""") {
            val said = listOfNotNull(this["alone"], this["cam"], this["what"], this["with"]).joinToString(" ").lowercase()
            val front = "front" in said || "selfie" in said
            val back = "back" in said || "rear" in said || "main" in said
            if ("both" in said || front == back) Action.CapturePhoto() else Action.CapturePhoto(front, back)
        }
        one("""(?:record|start recording|(?:make|do|start|take) (?:an? )?(?:(?:sound|audio|voice) )?recording(?: of)?)(?: the| some| an?| my)?(?: (?:audio|sound|voice(?: memo| note| recording)?|surroundings|recording|what i say))?(?: (?:(?:for|of) )?(?<long>$LONG))?|record (?<first>$LONG) of (?:audio|sound)|""" +
            """(?:record|make|do|start|take|create)(?: me)? (?:an? )?(?:(?<second>$LONG)[ -](?:long )?(?:(?:sound|audio|voice) )?(?:recording|memo)|(?:(?<third>$LONG)[ -](?:long )?)?(?:audio|voice) (?:memo|note|clip)(?: (?:for|of) (?<fourth>$LONG))?)""") {
            Action.RecordAudio(listOf("long", "first", "second", "third", "fourth").firstNotNullOfOrNull { this[it] }?.let { seconds(it.lowercase()) }?.let { within(3..60, it) } ?: 10)
        }

        // The web and the way
        one("""(?:open|go to|visit|browse to|show(?: me)?|load|bring up)(?: the| up)?(?: (?:web ?)?(?:site|page|link|address|url))?(?: of)? (?:(?:the )?(?:[\p{L}\d]+ )?(?:web ?)?(?:site|page) )?(?<url>(?:https?://)?[\p{L}\d-]+(?:\.[\p{L}\d-]+)+(?:[/?#]\S*)?)|(?:the )?(?:[\p{L}\d]+ )?(?:web ?)?(?:site|page) (?<site>(?:https?://)?[\p{L}\d-]+(?:\.[\p{L}\d-]+)+(?:[/?#]\S*)?)(?: opened)?""") { Action.OpenUrl((this["url"] ?: this["site"])!!.let { if ("://" in it) it else "https://$it" }) }
        one("""(?:search|look)(?: (?:on|in))? youtube for (?<tube>.+)|(?:search for|look up|find) (?<tubes>.+) on youtube""") { searchYouTube((this["tube"] ?: this["tubes"])!!) }
        one("""(?:search|google(?! (?:wallet|pay)$R)|look up|look)(?: (?:(?:on|in) )?(?:the )?(?:web|google|online|internet|net))?(?: for me)?(?: for)? (?<q>.+?)(?: (?:on|in) (?:google|the web|the internet))?""") { search(this["q"]!!) }
        one("""(?:navigate|nav|drive|start navigation|take me|get(?: me)? directions|give me directions|directions|show me the way|start navigating|navigate me)(?: to)? (?<to>.+?)(?: (?:with|using|in|on|via) (?<app>waze|google maps|maps))?""") { navigate(this["to"]!!, this["app"]?.lowercase() == "waze") }

        // Messages
        one("""(?:auto-?)?(?:reply|answer|respond|write back|text back|send back)(?: (?:to (?:it|them|him|her|the message|that|(?:(?:all|my|the|new|incoming|any|every|each) )*(?:messages?|texts?|sms|whatsapps?|e-?mails?)|(?:my )?\p{L}+(?= (?:with|that|saying|by saying)$R))|back|automatically|with(?: the (?:text|words|message))?|that|saying|by saying|:))* $OWN(?<text>.+)|(?:send|write)(?: (?:them|him|her))? (?:an? |the )?(?:automatic )?(?:reply|answer|response)(?: (?:saying|that says|with|that))? (?<reply>.+)""") {
            val text = words(if (has("text")) "text" else "reply")
            // “Reply yes to Dana”, who wrote it
            val to = (trigger as? Trigger.Message)?.senders.orEmpty().joinToString("|", transform = Regex::escape)
            if (own(text) || Regex("(?:the |my )?(?:door|$PHONE|phone calls?)|from .+ (?:with|saying|that) .+", RegexOption.IGNORE_CASE).matches(text)) null
            else Action.Reply(if (to.isEmpty()) text else text.replace(Regex("^to (?:$to) | to (?:$to)$", RegexOption.IGNORE_CASE), ""))
        }
        one("""(?:reply|answer|respond)(?: (?:to (?:it|them|him|her|the message)|back|automatically))*|send (?:an? )?(?:automatic )?(?:reply|answer|response)""") { Action.Reply() }
        one("""(?:text|sms|message|send(?: an?)? (?:text(?: message)?|sms|message)(?: to)?) (?!(?:from|about|with)$R)(?<who>.+?),? (?:saying|that says|that|to say|with the text|:) (?<text>.+)""") { text("who", "text") }
        one("""(?:send|write)(?: out)? (?:an? |the )?(?:text(?: message)?|message|sms)(?: to (?:them|him|her))? (?:saying|that says|that|to say|with the text|:) (?<text>.+)""") { sms(null, words("text")) }
        val WHO = """(?!(?:from|to|the|a|an|with|me|it|that|about|back|can|could|would|should|please|i|we|you|$BEGIN)$R)(?:my (?!my$R))?(?!my$R)(?:(?:${people.joinToString("|")}|friend) (?=(?!an? )\p{L}+ (?:an? )?(?:text|sms|message)))?\p{L}+|\+?\d[\d -]{4,}\d"""
        // “… on WhatsApp”: Cuelet can't send there without a tap, so it stays in what isn't understood.
        val TEXT = """(?!(?:on|via|in|over|through|by|using) (?:whatsapp|telegram|signal|messenger|instagram)$R)$OWN(?<text>.+)"""
        one("""send (?<who>$WHO) (?:an? )?(?:text(?: message)?|sms|message)(?: (?:saying|that says|that|with(?: the text)?|to|:))? $TEXT""") { text("who", "text") }
        // “Text Mom to call me back”
        one("""(?:text|sms|message|send(?: an?)? (?:text(?: message)?|sms|message) to) (?!when$R)(?<who>$WHO)(?: to|:)? $TEXT""") { text("who", "text") }
        one("""send (?<text>$Q|.+?) to (?<who>.+?)(?: (?:by|via|with|in|as)(?: an?)? (?:text(?: message)?|sms))""") { text("who", "text") }
        one("""(?:text|sms|send(?: an?)? (?:text(?: message)?|sms) to|send(?: an?)? (?:text(?: message)?|sms)) ?(?<who>(?!(?:.* )?(?:when|if|every|while)$R)(?!.*$L(?:on|via|in|over|through|by|using) (?:whatsapp|telegram|signal|messenger|instagram)$R)(?! |(?:$BEGIN)$R|(?:will|can|could|please|i|we|you|he|she|they|it) ).*)""") { text("who", null) }
        one("""send (?<who>$WHO) an? (?:text(?: message)?|sms|message)""") { text("who", null) }
        one("""send(?: an?)? message to (?!(?:the|my) $PHONE)(?<who>(?:my |the )?\p{L}+)|message (?<whom>my \p{L}+|(?:${people.joinToString("|")}))""") { text(if (has("who")) "who" else "whom", null) }

        // Said and shown
        // “Remind me in ten minutes to …”, “remind me to … in ten minutes”
        say("""remind me in (?<long>$LONG)(?: (?:to|about|that|of))? (?<text>.+)|remind me(?: (?:to|about|that|of))? (?<what>.+) in (?<after>$LONG)""") {
            val seconds = seconds((this["long"] ?: this["after"])!!.lowercase()) ?: return@say null
            val what = words(if (has("text")) "text" else "what")
            if (again(what)) return@say null
            if (seconds <= 3600) listOf(Action.Wait(seconds), Action.ShowNotification(what)) else listOf(Action.StartTimer(seconds, what))
        }
        // Not “at 5 remind me | when I get home to …”, which would be told at 5.
        one("""remind me(?: (?<to>to)| about| that| of)? $OWN(?<text>.+)|(?:(?:set|create|make|add|give|pop up|pop|put up|show|send)(?: me)?(?: up)? )?(?:an? |the )?reminder(?: (?<for>to|for|about|that|saying))? (?<what>.+)""") {
            if (again((this["text"] ?: this["what"])!!)) return@one null
            listing = has("to") || this["for"]?.lowercase() == "to"
            Action.ShowNotification(words(if (has("text")) "text" else "what"))
        }
        one("""(?:(?:show|send|display|give|pop up|post|create|put up|make)(?: me)?(?: up)? )?(?:an? |the )?(?:notification|alert|pop-?up|note|message on (?:the|my) screen|message)(?! from$R| (?:that|which) (?:contains?|includes?|mentions?|has|have|comes?|arrives?)$R)(?:,? (?:saying|that says|that|which says|with the (?:text|words|title)|with|reading|to|about|:))? (?<text>.+)""") { Action.ShowNotification(words("text")) }
        one("""(?:(?:show|send|display|give)(?: me)?(?: an?| the)?|an?) (?:notification|alert|reminder)|(?:notify|alert|warn|inform|tell|ping|nudge|remind)(?: me)?|let me know|give me a (?:heads[- ]?up|nudge|warning)""") { tell() }
        one("""(?:notify|alert|warn|inform|ping) me(?: that| about| of| to| with)? (?<text>.+)|let me know(?: that| about)? (?<know>.+)|(?:show|display) (?<shown>$Q)""") { if (question.containsMatchIn(whole)) unanswered(); Action.ShowNotification(words(if (has("text")) "text" else if (has("know")) "know" else "shown")) }
        one("""(?:say|speak|announce|read(?: out)?|tell me|tell us|shout)(?: out loud| aloud| loudly| me)?(?: that| the words?| the text| the sentence| to)?:? (?<text>.+?)(?: out loud| aloud)?""") { if (own(this["text"]!!) || Regex("^read(?: out)? me (?:the|an?|my|some) ").containsMatchIn(whole.lowercase()) || another(this["text"]!!)) null else Action.Speak(words("text")).also { if (question.containsMatchIn(whole)) unanswered() } }
        one("""copy (?:the (?:text|words?|sentence|phrase):? )?(?<text>.+?)(?: (?:to|into|in) (?:the |my )?clipboard)?""") { Action.CopyToClipboard(words("text")) }

        // Apps and shortcuts, by the names they have here
        one("""(?:run|start|do|execute|trigger|launch|play|use)(?: the| my)?(?: shortcut| automation| routine)? (?<name>.+?)(?: shortcut| automation| routine)?""") { known.shortcut(this["name"]!!)?.let { Action.RunAutomation(it.id, it.title) } }
        one("""(?:close|kill|quit|exit|stop|shut down|force[- ](?:stop|close|quit))(?: the)? (?<app>.+?)(?: app)?""") { known.app(this["app"]!!)?.let { Action.ForceStop(it) } }
        // “… and Spotify”, “Gmail opened”: only what an app here is called
        one("""(?<app>.{2,}?)(?: (?:to )?(?:be )?(?:open|opened))?""") { known.exact(known.apps, this["app"]!!) { it.name }?.let { weak = true; Action.OpenApp(it) } }
        say("""play (?<app>.+?)(?: app)?""") { known.app(this["app"]!!)?.let { playIn(it) } }
        one("""(?:open|launch|start|run|bring up|show(?: me)?|go to|switch to|fire up|load|start up|open up|use|check)(?: up)?(?: the| my)? (?<app>.+?)(?: app(?:lication)?)?""") {
            if (sure || Regex("^(?:open|launch) ").containsMatchIn(whole.lowercase())) appOr(this["app"]!!)?.let { Action.OpenApp(it) } else null
        }
    }

    /** “Read my messages”: the ones that come in, and not these words. */
    private fun own(text: String) = Regex("me|(?:(?:my|the|all|any|new|incoming|every|each|of|unread|latest|last) )*(?:text )?(?:messages?|texts?|e-?mails?|notifications?|calls?|sms|whatsapps?|chats?)(?: from (?:my )?\\p{L}+)?(?: (?:out loud|aloud|out|automatically|to me))*(?: (?:that|when|whenever|while|as|which|if) .*)?", RegexOption.IGNORE_CASE).matches(text)
    /** “Hide it and remind me of it in an hour” is one step, so this is none of its own. */
    private fun Found.again(text: String) = before.lastOrNull() is Action.HideNotification && Regex("(?:(?:of|about) )?(?:it|that|them)(?: again)?(?: .*)?|(?:again|later)(?: (?:in|after) .*)?|(?:in|after) $LONG", RegexOption.IGNORE_CASE).matches(text)
    /** “I'm home and turn off the lights”: after a greeting or how things are, an order is something else to do, and not to be sent. “I'll be late and order a pizza” is all one text. */
    private const val ORDERS = "and (?:then )?(?:open|launch|turn|switch|lock|unlock|order|start|play|close|activate|enable|disable|run|book|call(?! me)) .+"
    private fun another(text: String) = Regex("(?:i'm|i am|i've|we're|we are|we've|it's|good|welcome|hi|hello|goodbye|bye|thanks|thank you|happy) (?:(?!(?:to|will|can|must|should|let|please|don't) )[^ ]+ ){0,8}?$ORDERS", RegexOption.IGNORE_CASE).matches(text)
    private fun Found.text(who: String, text: String?): Action? = if (if (text != null) another(get(text).orEmpty()) else Regex(" $ORDERS", RegexOption.IGNORE_CASE).containsMatchIn(get(who).orEmpty())) null else sms(this[who]?.let(::named), text?.let(::words).orEmpty())

    override val delayed = Rule("""(?<what>.+?) (?:(?:in|after) (?:like |about |around |exactly )?(?<long>$LONG)(?: from now)?|(?<from>$LONG) (?:from now|later))""") {
        this["what"]!! to within(1..HOUR, seconds((this["long"] ?: this["from"])!!.lowercase()) ?: return@Rule null)
    }
    override val lasting = Rule("""(?<what>.+?) for (?:(?:like|about|around|maybe|just|only|exactly|approximately|roughly|at least) )*(?<long>$LONG)""") { this["what"]!! to (seconds(this["long"]!!.lowercase())?.takeIf { it <= 3600 } ?: return@Rule null) }
    override val names = listOf(
        Rule<String>("""[\s,.;]*(?:and )?(?:call|name) (?:it|this|the shortcut|this shortcut|the automation) (?<name>$Q(?![^\s,.])|.+?)(?=$|(?<=$Q)| (?:every (?:day|morning|evening|night|weekday)|when(?:ever)?|at \d|(?:and )?it should)$R)""") { this["name"] },
        Rule<String>("""^(?:(?:can|could) you )?(?:make|create|build|add|set up)(?: me)? (?:an? )?(?:new )?(?:shortcut|automation|routine) (?:called|named) (?<name>.+?)(?:,| (?:that|which|to|and|when)(?= ))""") { this["name"] },
    )
    override val between: Pattern = Pattern.compile("""[\s,.]+(?:(?:oh )?no,? (?:sorry|wait|actually|i mean|i meant|make that|scratch that)|scratch that|i meant|or rather)[\s,.]+(?:(?:and|then) )?|\s*(?:[\n;]|,|(?:[.?!]|(?<!$L(?:text|sms|message) (?:to )?(?:my )?\p{L}{2,15}):)(?=\s|$))\s*(?:(?:and|then|also|after that|afterwards|next(?! (?:song|track|one|video|episode|week|month|year|time|day))|finally|plus) )*|\s+(?:and )?(?:then|after that|afterwards|next(?! (?:song|track|one|video|episode|week|month|year|time|day|(?:in|on) (?:my|the|our)))|finally|followed by)\s+|\s+(?<and>and(?: also)?|plus|also|&)\s+""")
    override val otherwise: Pattern = Pattern.compile("""[\s,;.]*$L(?:otherwise|or else|else|if not|if it isn't|in any other case)$R[\s,:]*""")
}
