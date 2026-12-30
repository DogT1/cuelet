package com.tuvin.pixelautomations.voice

import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.model.AlarmEvent
import com.tuvin.pixelautomations.model.AppRef
import com.tuvin.pixelautomations.model.Apps
import com.tuvin.pixelautomations.model.BtDevice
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

    private val LONG = """(?:(?:half an?|a quarter of an|quarter of an|one and a half|a couple of|a few|an?|\d+\.\d+|$NUM)(?: and a half)?[ -]$UNIT(?: and a half)?(?:(?:,? and|,)? $NUM $UNIT)?)$R"""
    private val piece = Pattern.compile("""(half an?|(?:a )?quarter of an|one and a half|a couple of|a few|an?|\d+\.\d+|$NUM)( and a half)?[ -]($UNIT)( and a half)?""")

    /** “ten minutes”, “an hour and a half”, “2 minutes and 30 seconds”. */
    private fun seconds(said: String): Int? {
        val m = piece.matcher(said)
        var sum = 0.0
        while (m.find()) {
            val many = when (val n = m.group(1)!!) {
                "a", "an" -> 1.0
                "half a", "half an" -> 0.5
                "a quarter of an", "quarter of an" -> 0.25
                "one and a half" -> 1.5
                "a couple of" -> 2.0
                "a few" -> 5.0
                else -> n.toDoubleOrNull() ?: number(n)?.toDouble() ?: return null
            } + if (m.group(2) != null || m.group(4) != null) 0.5 else 0.0
            sum += many * when (m.group(3)!!.first()) { 'h' -> 3600; 'm' -> 60; else -> 1 }
        }
        return sum.roundToInt().takeIf { it > 0 }
    }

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

    override val days = listOf(
        Rule("""$L(?:,? ?(?:but |and )?(?:except(?: for)?|excluding|other than|not|without))(?: on| the)? (?<days>$DAYS(?:(?:,| and| or|, and|, or) $DAYS)*)$R""") {
            Days(dayNumbers(this["days"]!!.lowercase()), without = true)
        },
        Rule("""$L(?:(?:on|every|each|from|at|over)(?: single)? )(?:the )?(?<days>$DAYS(?:(?:(?: to| through| thru| till| until|,| and| or|, and| and on| and every|, every) |-)$DAYS)*)(?: (?<part>morning|afternoon|evening|night)s?)?$R""") {
            Days(dayNumbers(this["days"]!!.lowercase()), this["part"]?.lowercase()?.let(::part))
        },
        // “Weekdays at 7”, “Mondays and Wednesdays”, “Sunday through Thursday”
        Rule("""$L(?<days>(?:weekdays|work ?days|weekends|$DAY(?: (?:to|through|thru|till|until) |-)$DAY|(?:mon|tues|wednes|thurs|fri|satur|sun)days)(?:(?:,| and|, and) $DAYS)*)(?: (?<part>morning|afternoon|evening|night)s?)?$R""") {
            Days(dayNumbers(this["days"]!!.lowercase()), this["part"]?.lowercase()?.let(::part))
        },
        Rule("""(?:^|\n) ?(?<days>$DAY(?:(?:,| and|, and) $DAY)*)(?: (?<part>morning|afternoon|evening|night)s?)?$R""") {
            Days(dayNumbers(this["days"]!!.lowercase()), this["part"]?.lowercase()?.let(::part))
        },
        Rule("""$L(?:(?:every|each) (?:single )?day|every ?day|daily|(?:each|every)(?: single)? (?<part>morning|afternoon|evening|night)|(?:in the )(?<parts>mornings|afternoons|evenings)|nightly)$R""") {
            val said = this["part"] ?: this["parts"]
            Days(emptySet(), if (said != null) part(said.lowercase()) else null)
        },
        Rule("""$L(?:today(?!')|tomorrow(?!')(?: (?<part>morning|afternoon|evening|night))?|(?<now>tonight|this (?:morning|afternoon|evening)))$R""") {
            Days(emptySet(), (this["part"] ?: this["now"])?.lowercase()?.let(::part), once = true)
        },
    )

    /** “Text Dana that I'll be home at 8”: the time is a part of what is said. */
    private val inWords = Regex("""$L(?:text|sms|message|whatsapp|reply|answer|respond|say|says|saying|announce|tell)$R.*$L(?:i'll|i will|i'm|i am|we'll|we will|we're|you're|see you|meet|let's|he's|she's|it's|dinner|lunch|is|be)$R[^,;\n]*$""", RegexOption.IGNORE_CASE)
    /** “Set the volume at 730”: no time either. */
    private val howMuch = Regex("$L(?:volume|brightness|level)(?: \\S+)? $", RegexOption.IGNORE_CASE)
    override val times = listOf(
        // Not the time in “set an alarm for 7”, which is no start but a part of the step.
        Rule("""(?<!alarm |alarm clock |wake me |me up |timer )$L(?:when(?:ever)? )?(?:(?:at|around|about|by|@|it's|it is|it gets|the clock (?:hits|strikes|reaches)) )(?:exactly |about |around |precisely )?(?<at>$TIME)""") {
            if (inWords.containsMatchIn(earlier) || howMuch.containsMatchIn(earlier)) null else time(this["at"]!!.lowercase())
        },
        Rule("""(?:^|\n) ?(?<at>(?:\d{1,2}[:.]\d{2}|$NUM(?= ?(?:$AP|o'?clock)))(?: ?o'?clock)?(?: ?$AP)?)$R(?: $PART$R)?""") { time(this["at"]!!.lowercase()) },
        // “Close TikTok 11pm”
        Rule("""(?<!for |alarm |up |until |till |before |after |between |and |from |to |than |-)$L(?<at>(?:\d{1,2}[:.]\d{2}|\d{1,2}) ?$AP)""") {
            if (inWords.containsMatchIn(earlier)) null else time(this["at"]!!.lowercase())
        },
    )

    private const val SUN = """(?:sunrise|sun rise|dawn|daybreak|sunset|sun set|sundown|dusk|the sun (?:rises|comes up|sets|goes down)|(?:it )?gets (?:dark|light))"""
    override val sun = listOf(
        Rule("""$L(?:(?<off>$LONG) (?<way>before|after) |(?:at|around|by|when(?:ever)?|once|after|before|every|each) (?:every |the )?)(?<sun>$SUN)$R""") {
            val rises = Regex("rise|dawn|break|comes up|light").containsMatchIn(this["sun"]!!.lowercase())
            val minutes = this["off"]?.let { seconds(it.lowercase()) ?: return@Rule null }?.let { (it / 60.0 / 15).roundToInt() * 15 } ?: 0
            Trigger.TimeOfDay(
                0, 0, solar = if (rises) SolarEvent.SUNRISE else SolarEvent.SUNSET,
                offsetMinutes = (if (this["way"]?.lowercase() == "before") -minutes else minutes).coerceIn(-60, 60),
            )
        },
    )

    override val windows = listOf(
        Rule("""(?<!it's |it is |time is |time's )$L(?:only )?(?:between|from) (?<from>$TIME) (?:and|to|till|until) (?<to>$TIME)""") {
            val from = time(this["from"]!!.lowercase()) ?: return@Rule null
            val to = time(this["to"]!!.lowercase()) ?: return@Rule null
            val a = from.first.on(from.second ?: to.second.takeIf { it != DayPart.MORNING })
            val b = to.first.on(to.second)
            TimeWindow(a.hour * 60 + a.minute, b.hour * 60 + b.minute)
        },
        Rule("""(?<!it's |it is |time is |time's )$L(?:only )?(?<way>after|before|until) (?<at>$TIME)""") {
            val at = time(this["at"]!!.lowercase())?.let { it.first.on(it.second) } ?: return@Rule null
            val minute = at.hour * 60 + at.minute
            if (this["way"]!!.lowercase() == "after") TimeWindow(minute, 23 * 60 + 59) else TimeWindow(0, minute)
        },
        Rule("""$L(?:only )?(?:(?:in the |during the |this )(?<part>morning|afternoon|evening|day|night)|(?:at |during the |late at )(?<night>night))$R""") {
            if (this["part"]?.lowercase() == "day") TimeWindow(7 * 60, 20 * 60) else part((this["part"] ?: this["night"])!!.lowercase())?.window
        },
    )

    // ---- What starts it ----

    private const val BEGIN = "open|launch|start|run|play|pause|resume|stop|skip|turn|switch|toggle|enable|disable|activate|deactivate|set|put|change|mute|unmute|shut|" +
        "silence|raise|lower|increase|decrease|dim|brighten|say|speak|announce|tell|read|remind|notify|alert|warn|show|send|share|text|message|reply|answer|respond|give|hit|press|" +
        "vibrate|buzz|flash|blink|copy|wait|wake|take|snap|capture|record|lock|call|dial|navigate|nav|close|kill|quit|force|make|let me know|go to|visit|search|google(?! (?:wallet|pay|maps|photos|drive|play|chrome|assistant|calendar))|ask|have|pop up|unlock|order|book|move"
    private const val NAMED = "(?:whatsapp|telegram|slack|discord|signal|sms|text|chat|gmail|mail|e-mail|new)"
    override val begin: Pattern = Pattern.compile(
        """(?<!(?<![\p{L}])(?:to|the|a|an|my|your|our|of|not|don't|never|i|you|we|that|is|for|this|voice|it's|$NAMED) )$L""" +
            """(?:(?!says?$R)(?:$BEGIN)(?:e?s)?|(?<!(?<![\p{L}])(?:to|not|don't|never|i|you|we|that|which|(?:messages?|texts?|e-?mails?|notifications?|sms)(?: from \p{L}{1,15})?) )says?)$R""" +
            // “Wi-Fi off | Bluetooth off”, “play Spotify | vol 60”
            """|(?<=$L(?:on|off|up|down) )(?<!$L(?:turn|turns|switch|switches|put|puts|shut|shuts|flip|is|goes|kicks) (?:on|off|up|down) )(?:wi-?fi|bluetooth|brightness|volume|vol|data|mobile data|dnd|do not disturb|airplane|ringer|flashlight|torch)$R|(?<!$L(?:the|my|media|ring|alarm|music|notification|ringer|to|max|full|turn|set|put) )${L}vol(?:ume)?(?= (?:\d|up|down|to|max|on|at))""",
    )
    private const val PHONE = "(?:phone|mobile(?: phone)?|cell ?phone|cell|device|smartphone|handset)"
    /** “I'd love it if my phone would”, “I want it to”, “I need” */
    private const val WISH = """(?:i|we)(?:'d| would| should)?(?: really| also| just)? (?:want|like|love|need|prefer|appreciate)(?: it)?(?: (?:(?:you|it|cuelet|(?:my|the) $PHONE) )?to| if (?:you|it|cuelet|(?:my|the) $PHONE)(?: (?:would|could|can))?)?"""
    private const val LIKE = "(?:louder|quieter|softer|brighter|darker|dimmer|silent|bright|dark|dim|loud|quiet|vibrate|go|a (?:bit|little|lot))"
    private const val FILL = """(?:(?:and|but|then|please|just|also|automatically|always|every ?time|each time|$WISH|(?:i|we)(?:'d| would) be (?:very |so |really |most )?(?:grateful|happy|glad|pleased)(?: if)?(?: (?:you|it|(?:my|the) $PHONE) (?:would|could))?|""" +
        """(?:can|could|would|will|may) (?:you|it|we|cuelet|(?:my|the) $PHONE)|be so kind as to|be a (?:dear|love|darling|star) and|(?:(?:you|it|cuelet|(?:my|the) $PHONE) )?(?:should|must|will|has to|needs to|can|could|shall|would)|""" +
        """(?:make|have|set|fix) it (?:so|such)(?: that)?|make sure(?: that)?(?: (?:you|to|it))?|(?:make|have|let|get) (?:it|cuelet|(?:my|the) $PHONE)(?: to)?(?! $LIKE)|cuelet|maybe|kindly|""" +
        """immediately|to|hey|okay|ok|hi|hello|yo|so|well|right|now|first|finally|basically|listen|(?:(?:can|could) you )?(?:make|create|build|add|set up|give|i want|i need|i'd like)(?: me)? (?:a |an )?(?:new )?(?:shortcut|automation|routine|rule)""" +
        """(?: (?:that|which|to|so that|for|where|and))?)(?:,|(?= |$)) ?)"""
    override val before: Pattern = Pattern.compile("""[\s,;.:?!]*(?:$FILL[\s,]*)*""")
    private const val POLITE = "please|for me|to me|automatically|right away|straight away|immediately|at once|as well|too|if you (?:would|could|can|don't mind)|if possible|(?:would|will|could|can) you|there's a (?:dear|love|darling|good \\p{L}+)|or something|for example|for instance|and"
    override val after: Pattern = Pattern.compile("""[\s,;.!?:]*(?:$L(?:$POLITE)[\s,;.!?]*)*$""")
    override val ending: Pattern = Pattern.compile("""[\s,;.!?:]*(?:$L(?:$POLITE|then|but|again|also|now|thanks|thank you|cheers|okay|ok|yeah|so|first|afterwards)[\s,;.!?]*)*$""")
    override val verb: Pattern = Pattern.compile("""(?:(?:turn|switch|put|shut) (?:on|off|up|down)|(?:$BEGIN))$R""")
    override val subjects = listOf("", "i ", "i'm ")
    override val reason: Pattern = Pattern.compile("""[\s,]+(?:because|cause|since|so that|so (?:i|we|he|she|they|it|my|the|no ?one|nobody|everyone)|in order to|to avoid|(?:i|we)(?: really| just|'ve)? (?:need|have|want|got) to|(?:i'm|we're|i am) (?:going|trying|about) to)$R""")
    override val instead: Pattern = Pattern.compile("""sorry|scratch|rather|meant|actually|wait""")
    override val more: Pattern = Pattern.compile("""(?:says|saying|contains|containing|includes|about|from|which|has|with|of|that (?:says|contains|has|reads|includes)|messages? (?:from|on|in|that|with|about|saying|arrives|comes)|(?<=$L(?:whatsapp|telegram|text|sms|chat|slack|discord|signal) )messages?|(?<=$L(?:in|on|of|from|to) )(?:it|them|there))$R""")
    override val dangling: Pattern = Pattern.compile("""$L(?:with|from|at|to|the|an?|my|of|and|or|about|by|via|says|saying|contains|containing|that|into|shows|sends|gives|gets?|receives?|have|is|are|the words?)$""")
    override val goesOn: Pattern = Pattern.compile("""\s*(?:to|that|about|saying|of)$R""")

    private val third = Regex("^(?:(?:it|cuelet|(?:my|the) $PHONE) )?((?:$BEGIN)(?=e?s )|(?:$BEGIN)(?= ))", RegexOption.IGNORE_CASE)
    override fun order(step: String): String = third.find(step)?.let { it.groupValues[1] + step.substring(step.indexOf(' ', it.range.last)) } ?: step

    private val sounds = Regex("$L(?:u+m+|u+h+|uhm|e+rm?|hm+|you know|i mean(?=,))$R,? ?", RegexOption.IGNORE_CASE)
    /** “I'm always forgetting this so when …”, “I need help with this one” */
    private val chatter = Regex("""^(?:(?:(?:hey|ok|okay|so|well),? )?(?:i|i'm|we|my|this)$R[^,;.\n]{3,60}?,? so (?=(?:when|whenever|every|if|at|once|on)$R)|(?:hey |so |ok )?(?:i need (?:some |your )?help with (?:this|that|something)(?: one)?|quick one|new one|here's (?:one|another))[,.:]? )""", RegexOption.IGNORE_CASE)
    /** “At the gym, like when I get there” */
    private val there = Regex("""${L}at (?<place>(?:the |my )?[\p{L}' ]{2,25}?),? (?:like |and )?(when(?:ever)?|once|as soon as) i(?:'m| get| arrive| am)?(?: there)$R""", RegexOption.IGNORE_CASE)
    /** “At 7, no wait, make it 7:30” */
    private val rather = Regex("""$TIME[\s,.]+(?:(?:oh|uh|no|sorry|wait|actually|i mean|i meant|or rather|scratch that|make that|make it)$R[\s,.]*)+(?=(?:(?:at|to|for|by) )?$TIME)(?:(?:at|to|for|by) )?""", RegexOption.IGNORE_CASE)
    /** “Remind me, please, to …” */
    private val please = Regex("""($L(?:$BEGIN)(?: me| us)?),? please$R,?(?= )""", RegexOption.IGNORE_CASE)
    override fun clean(said: String): String =
        said.replace(sounds, "").replace(rather, "").replace(please, "$1").replace(chatter, "").replace(there) { "${it.groupValues[2]} I get to ${it.groups["place"]!!.value}" }.trim()

    override val whenever: Pattern = Pattern.compile(
        """(?<!only )$L(?:but )?(?:(?:when(?:ever)?|once|as soon as|every ?time(?: that)?|each time(?: that)?|any ?time(?: that)?|the (?:moment|second|minute)(?: that)?|right after|just after|after(?! (?:that|this|an? |$NUM ))) |(?:up)?on (?=arriv|leav|gett))""",
    )
    override val whether: Pattern = Pattern.compile("""(?<!only )$L(?:if|in case|should(?= (?:an?|the|my|i) )) """)
    override val given: Pattern = Pattern.compile("""\n *(?:and|with|while|but) |$L(?:but |and )?(?:only (?:if|when|while|on condition that)|if|while|as long as|in case|provided(?: that)?|unless|except (?:if|when)|not (?:if|when)|when i'm not(?= )) """)
    override val unless: Pattern = Pattern.compile("""unless|except|not""")
    override val back: Pattern = Pattern.compile("""only|unless|except|not (?:if|when)|as long as|provided""")
    override val then: Pattern = Pattern.compile("""[\s,.;]+(?:and )?(?:then|after that|afterwards|next|finally)\s+|[.;](?=\s)|\n""")
    private const val ME = """(?:(?:i|we|you|(?:my|the) $PHONE|it)(?:'m|'ve|'re|'s)?(?: am| have| has| is| just| finally| first| get| gets| normally| usually)* )"""
    private const val ON = """(?:turns?|is turned|gets turned|goes|is switched|switches|is|comes|is set|are|are turned|has been turned|has been switched)"""
    /** “… kicks in”, “… ends”, for what has no “on” or “off” in it. */
    private const val STARTS = """(?:kicks in|activates|is activated|is enabled|starts|begins)"""
    private const val ENDS = """(?:ends|stops|is over|is deactivated|is disabled|deactivates)"""
    private const val NEW = """(?: ?(?:any|an?|the|some)$R)?(?: new)? ?"""
    private const val SAYS = """(?: (?:about(?: the| my| a| an)?|containing|contains|with the subject|with subject|(?:(?:that|which) )?(?:says|contains|has|includes|reads)(?: the words?)?|saying|with(?: the)? words?|with) (?<text>.+?)(?: in (?:it|there|the (?:text|subject|title|message)))?)?(?: (?:arrives|comes in|pops up))?"""
    private const val LANDS = """(?:(?:that |which )?(?:arrives?|comes?(?: in| through)?|lands|shows up))"""
    private const val CHATS = "whatsapp|telegram|tele|messages|sms|text"
    private const val PHONES = """(?:headphones?|headset|ear ?buds|ear ?phones|ear ?pods|air ?pods|buds)"""
    private const val WIFI = """wi-? ?fi"""
    private val people = "mom mum mommy mummy mother dad daddy father wife husband girlfriend boyfriend brother sister boss son daughter grandma grandpa".split(' ')

    /** Someone's name, as it stands in the phone. */
    private fun Found.person(group: String): List<String> {
        val said = this[group]?.let(::named) ?: return emptyList()
        if (said.lowercase() in listOf("someone", "somebody", "anyone", "anybody", "people")) return emptyList()
        return said.split(Regex(",? (?:and|or) |, ", RegexOption.IGNORE_CASE)).map(::named).onEach { if (it.lowercase() in people) note(t("“%s” has to be the name in your contacts.", capital(it))) }.map(::capital)
    }

    /** “My daughter Susan” is Susan. */
    private fun named(said: String) = said.replace(Regex("^(?:my|the) ", RegexOption.IGNORE_CASE), "").replace(Regex("^(?:${people.joinToString("|")}|friend|colleague|uncle|aunt|cousin|neighbou?r) (?=\\p{L})", RegexOption.IGNORE_CASE), "")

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

    /** The device that was named, or any: then it says so. */
    private fun Found.device(said: String?, connected: Boolean): Trigger? {
        val name = said?.lowercase()?.replace(Regex("^(?:my|the|a|an|any) "), "")?.trim()
        val same = when {
            // “Any” device, unless it was named by a word nobody knows
            name == null || name in listOf("bluetooth", "device", "bluetooth device", "any device") -> return Trigger.Bluetooth(connected = connected)
            Regex("$PHONES|bluetooth $PHONES").matches(name) -> known.headphones
            name in listOf("car", "vehicle", "car's", "car bluetooth", "car stereo") -> known.cars
            else -> listOfNotNull(known.device(name))
        }
        return bluetooth(same, connected)
    }

    private fun Found.net(name: String): String? = known.exact(known.networks, name) { it }

    private fun Found.wifi(joins: Boolean): Trigger =
        network(listOf("name", "after", "own").firstNotNullOfOrNull { this[it]?.replace(Regex("^(?:my|the|a|an|any)(?: |$)", RegexOption.IGNORE_CASE), "")?.ifEmpty { null } }, joins)

    /** What can be done with a message that comes in. */
    private val reading = Regex("$L(?:read|say|speak|announce|copy|hear)(?: (?:me|us|out|loud|aloud|to))* ?$", RegexOption.IGNORE_CASE)
    override val openings = listOf(
        Rule<Trigger>("""$L(?:(?<off>$LONG) )?before (?:i (?:normally |usually |generally )?(?:leave|head|go|drive|set off|start)(?: out| off)? (?:for|to) (?:the )?(?:work|office|school)|my (?:morning |daily )?commute)$R""") {
            commute(where("Home"), where("Work"), this["off"]?.let { seconds(it.lowercase()) }?.let { it / 60 })
        },
        // “At 100 percent battery say …”
        Rule("""$L(?:at|on|with|(?<way>below|under|above|over)) (?<n>$NUM) ?(?:%|percent) (?:of )?(?:battery|charge|power)$R""") {
            battery(number(this["n"]!!.lowercase()), when (this["way"]?.lowercase()) { "below", "under" -> LevelCondition.FALLS_BELOW; "above", "over" -> LevelCondition.RISES_ABOVE; else -> LevelCondition.EQUALS })
        },
        // “Read my WhatsApp messages out loud when they come in”
        Rule("""$L(?:(?:all|any|every|each|my|the|new|incoming)(?: of)? )*(?<kind>(?:(?<app>whatsapp|telegram|text|sms) )?messages?|texts|whatsapps|e-?mails?)(?: from (?<who>(?:my )?\p{L}+))?(?: (?:out loud|aloud|out|to me))*(?: (?:when(?:ever)?|as|once|as soon as|that|the moment) (?:(?:they|it|i|one) )?(?:come in|comes in|arrives?|come|comes|get (?:it|them|one)|get))?$R""") {
            if (!reading.containsMatchIn(earlier) || whole.lowercase() in listOf("the message", "message", "the text message", "the messages", "messages", "the email", "email", "e-mail", "the e-mail")) null
            else if ("mail" in this["kind"]!!.lowercase()) Trigger.Email(person("who"), "") else Trigger.Message(person("who"), "", chats(this["kind"]!!.lowercase()))
        },
    )
    /** “Mail” alone starts nothing: it takes a word that says one came. */
    private val certain = Regex("$L(?:get|got|receive|have|there|arrives?|comes?|lands|from|new|an?|any)$R", RegexOption.IGNORE_CASE)
    override val events: List<Rule<Trigger>> = buildList {
        fun say(words: String, make: Found.() -> Trigger?) = add(Rule(words, make))

        // The kind of message, then who it is from and what it says
        say("""(?:$ME(?:get|got|receive|have)|there(?:'s| is)|)$NEW(?<kind>e-?mails?|gmails?|mails?)(?: $LANDS)?(?: from (?<who>.+?))?(?: $LANDS)?$SAYS""") {
            if (certain.containsMatchIn(whole)) Trigger.Email(person("who"), text("text")) else null
        }
        say("""(?<who>.+?) (?:e-?mails|sends(?: me)? an? (?:e-?mail|mail))(?: me)?$SAYS""") { Trigger.Email(person("who"), text("text")) }
        say("""(?:$ME(?:get|got|receive|have)|there(?:'s| is)|)$NEW(?:(?<app>\p{L}+) )?(?<kind>text messages?|messages?|msgs?|texts?|sms|whatsapps?|telegrams?)(?: $LANDS)?(?: (?:on|in|through|over|via) (?<in>$CHATS))?(?: from (?<who>.+?))?(?: (?:on|in|through|over|via) (?<via>$CHATS))?(?: $LANDS)?$SAYS""") {
            // “a Slack message”: one that this trigger can't read, but the one for notifications can
            if (this["app"] == null && !certain.containsMatchIn(whole)) return@say null
            val other = this["app"]?.takeIf { it.lowercase() !in "whatsapp telegram tele new text sms a an any the chat".split(' ') }
            if (other != null) known.app(other)?.let { Trigger.Notification(listOf(it), contains = text("text").ifEmpty { person("who").joinToString() }) }
            else Trigger.Message(person("who"), text("text"), chats(listOfNotNull(this["app"], this["kind"], this["in"], this["via"]).joinToString(" ").lowercase()))
        }
        say("""(?<who>.+?) (?:texts|messages|writes(?: to)?|whatsapps|sends(?: me)? an? (?<what>text(?: message)?|message|sms|whatsapp(?: message)?|telegram(?: message)?))(?: me)?(?: (?:on|in|over|via) (?<in>$CHATS))?$SAYS""") {
            Trigger.Message(person("who"), text("text"), chats((this["in"] ?: this["what"]).orEmpty().lowercase()))
        }
        say("""(?:$ME(?:get|got|receive|have)|there(?:'s| is)|)(?: ?(?<named>(?:\S+ ){0,2}\S+?))? ?notifications?(?: (?:arrives|comes(?: in)?|pops up))?(?: (?:from|of|by|in) (?<app>.+?))?$SAYS""") {
            notice(this["app"] ?: this["named"])
        }
        say("""(?:$ME(?:get|got|receive|have)|there(?:'s| is)|)$NEW(?<app>.+?) (?:pings?|dms?|alerts?)(?: from (?<who>.+?))?$SAYS""") {
            known.app(this["app"]!!)?.let { Trigger.Notification(listOf(it), contains = text("text").ifEmpty { this["who"]?.let(::named).orEmpty() }) }
        }
        say("""(?<app>.+?) (?:shows|sends|gives|posts|pops up|notifies|pings)(?: me)?(?:$NEW(?:notifications?|alerts?|messages?))?$SAYS""") { known.app(this["app"]!!)?.let { Trigger.Notification(listOf(it), contains = text("text")) } }

        say("""(?:$ME(?:get|got|receive)|)$NEW(?:(?:verification|security|login|log-?in|one[- ]time|sms|confirmation|access) )?(?:code|otp|passcode)(?: (?:arrives|comes in|comes))?(?: (?:by|in|via|from|over) (?:an? )?(?:text(?: message)?|sms|message))?""") {
            Trigger.Message(emptyList(), "code", listOf(known.textApp)).takeIf { certain.containsMatchIn(whole) }
        }

        // Battery and power
        say("""(?:the |my )?(?:phone's |phone )?batt(?:ery)?(?: level| charge| percentage)?(?: (?:is|gets|goes|drops|falls|reaches|hits|rises|climbs|dips|becomes|has|down|up))*(?: (?<way>below|under|less than|lower than|above|over|more than|higher than|to|at|equals|exactly))? (?<n>$NUM) ?(?:%|percent)?(?: charged| full)?""") {
            battery(number(this["n"]!!.lowercase()), when (this["way"]?.lowercase()) {
                "below", "under", "less than", "lower than" -> LevelCondition.FALLS_BELOW
                "above", "over", "more than", "higher than" -> LevelCondition.RISES_ABOVE
                else -> LevelCondition.EQUALS
            })
        }
        say("""(?:(?:the |my )?(?:phone's )?battery (?:is |gets |runs |goes )?(?:almost |nearly |very )?(?:low|empty|dead|dying)|(?:i'm|my phone is|the phone is) (?:low on|running out of) battery|(?:i have )?low battery)""") {
            Trigger.BatteryLevel(LevelCondition.FALLS_BELOW, 20)
        }
        say("""(?:the |my )?(?:phone|battery|phone's battery|charging)(?: is| gets)? (?:fully charged|full|done(?: charging)?|finished(?: charging)?|completely charged|charged)""") {
            Trigger.BatteryLevel(LevelCondition.EQUALS, 100)
        }
        say("""(?:(?:the |my )?(?:batt(?:ery)?|power)[ -]?(?:saver|saving)(?: mode)?|low power mode) (?:(?:$ON )?(?<state>on|off)|(?<in>$STARTS)|$ENDS)|$ME(?:turn|switch) (?<how>on|off) (?:the )?(?:battery|power)[ -]?(?:saver|saving)(?: mode)?|$ME(?:turn|switch) (?:the )?(?:battery|power)[ -]?(?:saver|saving)(?: mode)? (?<way>on|off)""") {
            Trigger.LowPowerMode(isOn())
        }
        say("""(?:(?:the |my )?(?:$PHONE |charger |charging |power |usb |cable )*(?:is |gets |has been |been )*(?:un-?plugged|disconnected|removed)|(?:the |my )?(?:charger|cable) (?:is )?(?:out|off)|(?:the |my )?(?:charger|$PHONE) (?:stops charging|disconnects)|${ME}(?:un-?plug|disconnect|remove|take off|take out|stop charging)(?:s|ged|ed)?(?: (?:it|the|my|$PHONE|charger|cable|charging cable|from|off|power|off the))*|(?:(?:the|my) $PHONE |it )?stops charging|charging (?:stops|ends)|$ME(?:take|pull|took) (?:the |my )?(?:$PHONE|it) off (?:the |its |of the )?charg(?:er|ing pad))""") {
            Trigger.Charger(false)
        }
        say("""(?:(?:the |my )?(?:$PHONE |charger |charging |power |usb |cable )*(?:is |gets |has been |been )*(?:plugged in|connected(?: to (?:power|the charger|a charger))?|charging|plugged into .*?)|(?:the |my )?(?:charger|cable) (?:is )?(?:in|on)|(?:the |my )?(?:charger|$PHONE) (?:starts charging|connects)|${ME}?(?:plug|connect|put|start charging|charge)(?:s|ged|ed)?(?: (?:it|in|on|the|a|my|$PHONE|charger|cable|charging|to|into|power|pad))*|(?:(?:the|my) $PHONE |it )?starts charging|charging (?:starts|begins))""") {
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
        say("""(?:(?:the|my|an|any|a) )?(?:(?:first|morning|next) )?alarm(?: clock)?(?: of the day)? (?:is |gets |has been |was )?(?<what>goes off|went off|rings|ringing|sounds|starts|snoozed|stopped|dismissed|turned off|switched off|stops|off|ends)|$ME(?<how>snoozed?|stop(?:ped)?|dismiss(?:ed)?|turn(?:ed)? off|switch(?:ed)? off|hit snooze(?: on)?)(?: (?:the|my|an) (?:morning )?alarm(?: clock)?(?: (?:on|in) (?:the|my) phone)?)?""") {
            // “I turn off” what? Only snoozing speaks for itself.
            if ("alarm" !in whole.lowercase() && "snooze" !in whole.lowercase()) return@say null
            val said = (this["what"] ?: this["how"])!!.lowercase()
            Trigger.Alarm(if ("snooze" in said) AlarmEvent.SNOOZED else if (Regex("goes off|went off|ring|sounds|start").containsMatchIn(said)) AlarmEvent.GOES_OFF else AlarmEvent.STOPPED)
        }
        say("""(?:$ME(?:go(?:es|ing)? to (?:bed|sleep)|fall asleep|sleep)|(?:at )?(?:my )?bed ?time(?: (?:starts|begins|comes|mode starts))?|it's (?:bed ?time|time (?:for bed|to sleep)))""") { Trigger.Sleep(SleepPhase.BEDTIME) }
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
        val SPORT = """(?:runn?(?:ing)?|jog(?:ging)?|walk(?:ing)?|bik(?:e|ing)(?: ride)?|cycling|ride|hik(?:e|ing)|swim(?:ming)?|yoga|work ?out|exercis(?:e|ing)|training|rowing)"""
        say("""$ME(?<way>start|begin|began|begun|finish|end|stop|complete|done|go(?: out)? for)(?:ing|ed|ped)?(?: with)?(?: an?| my| the)? ?(?<type>$SPORT)(?: session)?(?: on my watch)?|(?:the |my |a )?(?<own>$SPORT) (?:is )?(?<how>starts?|begins?|ends?|finish(?:es|ed)?|over|done|stops?)""") {
            val type = (this["type"] ?: this["own"])!!.lowercase()
            val types = when {
                type.startsWith("run") || type.startsWith("jog") -> listOf("RUNNING")
                type.startsWith("walk") -> listOf("WALKING")
                type.startsWith("bik") || type == "cycling" || type == "ride" -> listOf("BIKING")
                type.startsWith("hik") -> listOf("HIKING")
                type.startsWith("swim") -> listOf("SWIMMING_POOL", "SWIMMING_OPEN_WATER")
                type == "yoga" -> listOf("YOGA")
                type == "rowing" -> listOf("ROWING_MACHINE")
                else -> emptyList()
            }
            Trigger.Workout(types, starts = !Regex("^(?:finish|end|stop|complete|done|over)").containsMatchIn((this["way"] ?: this["how"])!!.lowercase()))
        }

        // The car, Bluetooth and Wi-Fi
        say("""(?:android auto|car ?play) (?:is |gets )?(?<state>connects|connected|starts|on|disconnects|disconnected|stops|off|ends)|$ME(?<way>connect|disconnect)(?:s|ed)?(?: my phone)? (?:to|from) android auto""") {
            Trigger.AndroidAuto(!Regex("disconnect|stops|off|ends").containsMatchIn(((this["state"] ?: "") + (this["way"] ?: "")).lowercase()))
        }
        say("""$ME(?:get|got|sit|hop|step|jump|climb)(?:s|ting)?(?: back)? (?:in|into|inside)(?: to)? (?:the |my )?(?<car>.+?)(?: and it connects)?""") {
            known.device(this["car"]!!)?.takeIf { it in known.cars }?.let { Trigger.Bluetooth(listOf(it)) }
        }
        say("""$ME(?:get|got|sit|hop|step|jump|climb)(?:s|ting|ting down)?(?: down)?(?: back)? (?:in|into|inside)(?: to)? (?:the|my|a) (?:car|vehicle|truck)|$ME(?:start|begin|am|go)?(?:ing)? ?driv(?:e|ing)|$ME(?:start|turn on) (?:the|my) (?:car|engine)|(?:the |my )?(?:car|engine) starts""") { car(true) }
        say("""$ME(?:get|got|step|hop) ?(?:out of|off|out) (?:the|my|a) (?:car|vehicle|truck)|$ME(?:stop|finish|am done|quit) driving|$ME(?:park|leave)(?:ed)? (?:the|my) car|$ME(?:turn|switch) off (?:the|my) (?:car|engine)|(?:the |my )?(?:car|engine) stops""") { car(false) }
        say("""(?:$ME(?:join|connect|connected|connects|log ?in|am on|get on|hook up)(?: to)?|(?:my |the )?$PHONE (?:joins|connects(?: to)?|is connected to))(?: (?<name>.*?))? ?$WIFI(?: network)?(?: (?<after>.+?))?|(?:the |my )?(?<own>.*?) ?$WIFI(?: network)? (?:connects|is connected|connected)""") {
            wifi(true)
        }
        say("""(?:$ME(?:leave|lose|disconnect(?: from)?|disconnected from|drop off|log off)|(?:my |the )?$PHONE (?:leaves|loses|disconnects from))(?: (?<name>.*?))? ?$WIFI(?: network)?(?: (?<after>.+?))?|(?:the |my )?(?<own>.*?) ?$WIFI(?: network)?(?: connection)? (?:disconnects|is disconnected|is lost|is gone|drops)""") {
            wifi(false)
        }
        say("""$ME(?:connect|connects|plug in|put on|put in|pair|turn on|wear)(?: to)? (?<name>(?:my |the |a )?(?:bluetooth )?$PHONES)(?: in| on)?|(?<own>(?:my |the )?(?:bluetooth )?$PHONES) (?:connects?|(?:(?:are|is|get|gets) )?(?:connected|plugged in|on|in))""") { device(this["name"] ?: this["own"], true) }
        say("""$ME(?:disconnect|unplug|take off|take out|remove|turn off)(?: from)? (?<name>(?:my |the |a )?(?:bluetooth )?$PHONES)(?: out| off)?|(?<own>(?:my |the )?(?:bluetooth )?$PHONES) (?:disconnects?|(?:(?:are|is|get|gets) )?(?:disconnected|unplugged|off|out))""") { device(this["name"] ?: this["own"], false) }
        say("""$ME(?<way>join|connect(?:ed)?(?: to)?|leave|disconnect(?:ed)?(?: from)?|(?:lose|lost)(?: the| my)? connection (?:to|with)|(?:lose|lost)) (?<name>.+)""") {
            // Only by its full name: “home” is a place before it is the start of “Home-5G”
            net(this["name"]!!)?.let { Trigger.WiFi(listOf(it), Regex("^(?:join|connect)").containsMatchIn(this["way"]!!.lowercase())) }
        }
        say("""(?:$ME|(?:my )?bluetooth )?(?:connect|connects|connected|pair)(?: my phone| it)?(?: over bluetooth)?(?: to| with)? (?<name>.+?)(?:'s)?(?: (?:(?:over|via|by|with|through|on) )?bluetooth)?|(?<own>.+?)(?:'s)?(?: bluetooth)? (?:connects?|(?:is|are|gets?) connected|connected|on)(?: (?:over|via|by|to|with|through)(?: my phone| the phone)?(?: bluetooth)?)?""") {
            val name = (this["name"] ?: this["own"])!!
            if (Regex("(?:my |the )?car", RegexOption.IGNORE_CASE).matches(name) && "bluetooth" !in whole.lowercase()) car(true)
            else if ((sure || !Regex("connect|pair").containsMatchIn(whole.lowercase())) && "bluetooth" !in whole.lowercase() && known.device(name) == null) null else device(name, true)
        }
        say("""(?:$ME|(?:my )?bluetooth )?(?:disconnect|disconnects|disconnected|unpair)(?: my phone| it)?(?: from)? (?<name>.+?)(?:'s)?(?: (?:(?:over|via|by|with|through|on) )?bluetooth)?|(?<own>.+?)(?:'s)?(?: bluetooth)? (?:disconnects?|(?:is|are|gets?) disconnected|disconnected|loses? (?:the )?connection)(?: (?:over|via|by|from|with|through)(?: my phone| the phone)?(?: bluetooth)?)?""") {
            val name = (this["name"] ?: this["own"])!!
            if (Regex("(?:my |the )?car", RegexOption.IGNORE_CASE).matches(name) && "bluetooth" !in whole.lowercase()) car(false)
            else if (sure && "bluetooth" !in whole.lowercase() && known.device(name) == null) null else device(name, false)
        }

        // Apps: only those this phone has, so that “open the door” isn't one
        say("""$ME(?:open|launch|start|use|enter|run|switch to|go (?:in)?to|am (?:in|on|using))(?:s|ing|ed)? (?:the |my )?(?<app>.+?)(?: app)?|(?:the )?(?<own>.+?)(?: app)? (?:opens|is opened|gets opened|is open|open|opened|starts|is launched|launches)""") {
            val name = (this["app"] ?: this["own"])!!
            (known.app(name) ?: unless(sure || "app" !in whole.lowercase()) { unknown(name); AppRef("", "") })
                ?.let { Trigger.App(listOf(it).filter { app -> app.pkg.isNotEmpty() }) }
        }
        say("""$ME(?:close|exit|leave|quit|stop using|finish with|get out of)(?:s|ing|ed)? (?:the |my )?(?<app>.+?)(?: app)?|(?:the )?(?<own>.+?)(?: app)? (?:closes|is closed|gets closed|closed|quits)""") {
            known.app((this["app"] ?: this["own"])!!)?.let { Trigger.App(listOf(it), opened = false, closed = true) }
        }

        // Places
        say("""$ME(?:leave|left|exit|depart(?: from)?|go out of|get out of|walk out of|am leaving|am away from|go away from|get away from|move away from)(?:s|ing)? (?:the |my )?(?<place>.+?)|leaving (?:the |my )?(?<own>.+?)|$ME(?<out>go out|leave)""") {
            Trigger.Leave(where(this["place"] ?: this["own"] ?: "Home"))
        }
        say("""(?:$ME(?:get|got|arrive|arrived|come|came|reach|reached|enter|return|returned|go|walk|drive|hit|am|'m)?(?:s|ing)?(?: back)?(?: (?:to|at|in|into|near|close to))?|arriving(?: at| in)?|arrival at|getting(?: to)?|(?:i'm|we're)(?: back)?(?: (?:at|in|near))?)(?: the| my)? (?<place>.+?)(?: (?<from>from) .+)?""") {
            val name = this["place"]!!
            if (Regex("^(?:an?|any|some|it|there|that|to|dark|light) |^(?:it|there|dark|light|up|out|in|on|off)$|message|text|e-?mail|notification|call", RegexOption.IGNORE_CASE).containsMatchIn(name)) null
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
            else if (yes()) Condition.WifiIs(known.network(name) ?: name) else null
        }
        say("""(?:i|we|(?:the |my )?$PHONE|it)$BE (?:on|using) (?:mobile|cellular) data""") { Condition.InternetVia(if (yes()) Internet.MOBILE else Internet.WIFI) }
        say("""(?:there's|there is|i have|i've got) no (?:internet|connection|signal)(?: connection)?|i(?:'m| am) offline""") { Condition.InternetVia(Internet.NONE) }
        say("""(?:it's|it is|the time is|the time's) (?<range>(?:between|after|before) .+?)""") {
            val text = this["range"]!!
            windows.firstNotNullOfOrNull { rule -> rule.pattern.matcher(text.lowercase()).takeIf { it.matches() }?.let { m -> rule.make(Found(m, text, reader, sure)) } }?.let { Condition.TimeBetween(it) }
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
        say("""(?:my |the )?(?:bluetooth )?$PHONES$BE (?:connected|plugged in|on|in)|i$BE (?:wearing|using)(?: my| the)? $PHONES|i(?:'ve| have)(?: got)? (?:my |the )?$PHONES(?: (?:on|in|connected))?|with (?:my |the )?$PHONES""") { Condition.Headphones(yes()) }
        say("""(?:the |my )?(?:$PHONE|ringer|ringtone|sound)$BE (?:on |in )?(?<mode>silent|silenced|muted|mute|vibrate|vibration|normal|loud)(?: mode)?""") {
            Condition.Ringer(ringer(this["mode"]!!.lowercase()) ?: return@say null).takeIf { yes() }
        }
        say("""(?:the )?(?:media )?volume is (?<way>above|over|more than|higher than|below|under|less than|lower than) (?<n>$NUM) ?(?:%|percent)?""") {
            Condition.Volume(Regex("above|over|more|higher").containsMatchIn(this["way"]!!.lowercase()), number(this["n"]!!.lowercase()) ?: return@say null)
        }
        say("""(?:there(?:'s| is) )?(?:the |some |any )?(?:music|media|audio|something|a song|songs|spotify|it|that)$BE playing|i$BE listening to (?:music|something)""") { Condition.MusicPlaying(yes()) }
        say("""i$BE (?:on|in) (?:a|the)(?: phone)? call|i$BE (?:on the phone|talking on the phone)""") { Condition.OnCall(yes()) }
        say("""(?:the |my )?(?:$PHONE|screen)$BE (?<state>locked|unlocked)""") { Condition.Locked((this["state"]!!.lowercase() == "locked") == yes()) }
        say("""(?:my |the )?(?<device>.+?)$BE connected(?: (?:over|via|by) bluetooth)?|(?:i|the phone|my phone)$BE connected to (?:my |the )?(?<to>.+?)""") {
            val device = known.device((this["device"] ?: this["to"])!!)
            if (device == null && sure) null else Condition.BluetoothConnected(device, yes())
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
        val text = said.lowercase().replace(Regex("""^(?:(?:right |all the way |way )?(?:up|down)(?: again)? (?=to|by))?(?:(?:to|at|on|by|the|a|its|it) )*"""), "").replace(Regex(""" ?(?:%|percent|per cent|volume|brightness|level)$"""), "").trim()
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
    ).map { (words, what) -> Regex(words) to what }
    private fun Found.switches(said: String): List<Switch>? = said.lowercase().split(Regex("""\s*(?:,|\+|&|(?<!\p{L})and(?!\p{L}))\s*""")).filter { it.isNotBlank() }.map { one ->
        val name = one.trim().replace(Regex("^(?:the|my|both|also) "), "")
        switches.firstOrNull { it.first.matches(name) }?.second ?: if (name == "light" && !known.homeAssistant) Switch.FLASHLIGHT else return null
    }.ifEmpty { null }

    override val steps: List<Rule<List<Action>>> = buildList {
        fun say(words: String, make: Found.() -> List<Action>?) = add(Rule(words, make))
        fun one(words: String, make: Found.() -> Action?) = say(words) { make()?.let(::listOf) }

        // Waiting, before “pause” can mean the music
        one("""(?:wait|pause|delay|hold on|hold)(?: for)?(?: like| about| around| maybe)? (?<long>$LONG)|(?:after|in)(?: like| about| around)? (?<then>$LONG)(?: later)?|(?<late>$LONG) later""") { Action.Wait((seconds((this["long"] ?: this["then"] ?: this["late"])!!.lowercase()) ?: return@one null).coerceAtMost(3600)) }

        // Sound
        one("""(?:mute|silence)(?: the| all| my)* (?:media|music|video|media volume|media sound|volume|sound)|(?:turn|set|put) (?:the )?(?:media |music )?(?:volume|sound) (?:off|to mute)|mute""") { Action.SetVolume(VolumeStream.MEDIA, 0) }
        one("""(?:(?:set|turn|put|change|make|raise|lower|increase|decrease|bring|crank|adjust|get|reduce)(?: (?:up|down))? )?(?:the |my )?(?:(?<stream>$STREAM)(?:'s)? )?(?:vol(?:ume)?|loudness)(?: level)?(?: (?:of|for) (?:the |my )?(?<of>$STREAM))?(?: (?<how>.+))?""") {
            val said = this["how"]
            val verb = Regex("^(?:turn|crank|bring|put) (up|down)|^(raise|increase|lower|decrease|reduce)").find(whole.lowercase())?.value.orEmpty()
            val level = said?.let { level(it) ?: return@one null } ?: level(if (Regex("up|raise|increase").containsMatchIn(verb)) "up" else if (verb.isNotEmpty()) "down" else return@one null)
            Action.SetVolume(stream((this["stream"] ?: this["of"])?.lowercase()), level ?: return@one null)
        }
        one("""(?:(?:set|put|turn) (?:it |the phone )?(?:to |on |at )?)?(?:the )?(?<how>max(?:imum)?|full|highest|half|minimum|lowest) (?:(?<stream>$STREAM) )?volume|turn it (?<way>up|down)(?: (?:a bit|a little))?|(?:make (?:it|the (?:sound|volume|music|phone)) )?(?<loud>(?:a (?:bit|little|lot) )?(?:louder|quieter|softer))|(?:turn|crank) (?:up|down)(?: the| my)? (?<stream2>$STREAM|sound)(?: (?<to>.+))?|(?:turn|crank)(?: the| my)? (?<stream3>$STREAM|sound) (?<to2>(?:up|down).*)""") {
            val to = this["to"] ?: this["to2"] ?: Regex("^(?:turn|crank) (up|down)").find(whole.lowercase())?.groupValues?.get(1)
            Action.SetVolume(stream((this["stream"] ?: this["stream2"] ?: this["stream3"])?.lowercase()), level(this["how"] ?: this["way"] ?: this["loud"] ?: to ?: return@one null) ?: return@one null)
        }
        one("""(?:mute|silence)(?: the| my)? (?:$PHONE|ringer|ringtone|calls?|ringing)|be quiet|quiet mode|(?:(?:switch|turn|set|put|change|go|be|stay|get|return|bring)(?: it)?(?: the| my)?(?: $PHONE| ringer| ringtone| ringing| sound)?|(?:the |my )?(?:$PHONE|ringer|ringtone|sound)(?: to)?(?: (?:go|goes|went|be|is|switch|switches|stay|stays))?)(?: over| back| completely| totally| fully)*(?: (?:to|on|in|into|onto))? (?<mode>silent|silence|vibrate|vibration|vibrating|normal|loud|ring|mute)(?: mode)?(?: only)?|(?<alone>silent|vibrate|vibration|normal|ring) mode(?: on)?|(?:on )?(?<bare>silent)|turn on (?:the )?(?<turned>silent|vibrate|vibration|normal|ring)(?:er)?(?: mode)?""") {
            Action.SetRinger(ringer((this["mode"] ?: this["alone"] ?: this["turned"] ?: "silent").lowercase()) ?: return@one null)
        }
        one("""(?:unmute|unsilence)(?: (?:the|my))?(?: (?:$PHONE|ringer|sound|ringtone))?|(?:turn|switch) off (?:the )?(?:silent|silence|vibrate|vibration)(?: mode)?|(?:(?:take|put|get|turn|switch|bring|be|go|come)(?: it)?(?: the| my)?(?: $PHONE| ringer| ringtone)?|(?:the |my )?$PHONE) (?:off|out of|back from) (?:the )?(?:silent|silence|mute|vibrate|vibration)(?: mode)?""") { Action.SetRinger(RingerMode.NORMAL) }
        one("""(?:vibrate|buzz|shake)(?: (?:the |my )?$PHONE| me)?(?: (?:for )?(?:$LONG))?(?: (?:once|twice|briefly|shortly))?|(?:make )?(?:a |one )?(?:short )?vibration""") { Action.Vibrate() }

        say("""(?:flash|blink)(?: the| my)? (?:flash ?light|light|torch|phone)(?: (?:once|twice|briefly))?""") { listOf(Action.Flashlight(Toggle.ON), Action.Wait(1), Action.Flashlight(Toggle.OFF)) }

        // Music
        // “Play some music at 30 percent volume”
        say("""(?:play|start|put on)(?: some| the| my)? (?:music|songs?)(?: (?:at|on|with))(?: a)? (?:volume (?<to>.+)|(?<how>.+?) volume)""") {
            listOf(Action.SetVolume(VolumeStream.MEDIA, level((this["to"] ?: this["how"])!!) ?: return@say null), Action.Media(MediaCommand.PLAY))
        }
        one("""play|(?:hit|press|tap|push) play(?: on)?(?: the)?(?: music)?|play it|(?:play|start|resume|continue|put on|turn on|start playing|continue playing)(?: the| some| my)? ?(?:music|songs?|media|audio|playback|podcasts?|playlist|tunes?|playing)(?: again)?|(?:start|resume) it(?: again)?|unpause(?: the)?(?: music)?|resume""") { Action.Media(MediaCommand.PLAY) }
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
        say("""(?:turn|switch|put|flip|shut) (?<state>on|off) (?<what>.+)|(?:turn|switch|put|set|shut) (?<it>.+?) (?:to |back )?(?<how>on|off)(?: again)?|(?<just>.+?) (?:switched |turned )?(?<so>on|off)|(?<first>on|off) (?:the |my )?(?<thing>.+)""") {
            val on = (this["state"] ?: this["how"] ?: this["so"] ?: this["first"])!!.lowercase() == "on"
            switches((this["what"] ?: this["it"] ?: this["just"] ?: this["thing"])!!)?.map { it.turn(on) }
        }
        say("""(?<verb>enable|activate|start|disable|deactivate|stop|toggle|enter|exit|(?:go|switch|change) (?:in)?to|switch|flip)(?: the| my)? (?<what>.+)|(?<just>(?:do not|don't|dont) disturb|dnd|(?:airplane|flight) mode)""") {
            switches((this["what"] ?: this["just"])!!)?.map { it.turn(when (this["verb"]?.lowercase()) { "disable", "deactivate", "stop", "exit" -> false; "toggle", "switch", "flip" -> null; else -> true }) }
        }
        one("""(?:turn|switch) (?<state>on|off)(?: the| my| all| all the)* (?<what>.*?)(?: ?(?<kind>lights?|lamps?|fan|heater|heating|ac|a\.c\.|air ?con(?:ditioner|ditioning)?|plug|socket|tv|television|boiler|outlet))|(?:turn|switch)(?: the| my| all| all the)* (?<whats>.*?)(?: ?(?<kinds>lights?|lamps?|fan|heater|heating|ac|air ?con(?:ditioner|ditioning)?|plug|socket|tv|television|boiler|outlet)) (?<how>on|off)""") {
            if (!known.homeAssistant) return@one null
            val kind = (this["kind"] ?: this["kinds"])!!.lowercase()
            val domain = when { kind.startsWith("li") || kind.startsWith("la") -> "light"; kind == "fan" -> "fan"; kind.startsWith("t") -> "media_player"; Regex("^(?:ac|a\\.c|air|heat|boil)").containsMatchIn(kind) -> "climate"; else -> "switch" }
            val name = ((this["what"] ?: this["whats"]).orEmpty() + if (domain == "light") "" else " $kind").trim().lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
            note(t("Check the name of the device in Home Assistant."))
            Action.HomeAssistant("$domain.turn_${(this["state"] ?: this["how"])!!.lowercase()}", if (name.isEmpty()) "all" else "$domain.$name")
        }

        // The screen
        one("""(?:(?:set|turn|change|make|put|lower|raise|increase|decrease|dim|adjust|reduce|bring)(?: (?:up|down))? )?(?:the |my )?(?:screen(?:'s)? |display |phone(?:'s)? )?brightness(?: level)?(?: of (?:the |my )?(?:screen|display|phone))?(?: (?<how>.+))?""") {
            val verb = Regex("^(?:turn|bring|put) (up|down)|^(raise|increase|lower|decrease|reduce|dim)").find(whole.lowercase())?.value.orEmpty()
            Action.Brightness((this["how"]?.let { level(it) ?: return@one null } ?: level(if (Regex("up|raise|increase").containsMatchIn(verb)) "up" else if (verb.isNotEmpty()) "down" else return@one null)) ?: return@one null)
        }
        one("""(?:(?:set|put|turn)(?: it)?(?: to| on)? )?(?:the )?(?<how>max(?:imum)?|full|highest|half|minimum|lowest) (?:screen )?brightness|(?:(?:make|turn|set|get) )?(?:the |my )?(?:screen|display) (?:to )?(?:get |go |be |become )?(?<way>(?:a (?:bit|little|lot) )?(?:brighter|darker|dimmer|bright|dark|dim)|(?:to )?(?:max(?:imum)?|full))|(?<dim>dim|brighten)(?: the| my)? (?:screen|display|phone)(?: (?:down|up))?(?: (?<to>to .+))?""") {
            Action.Brightness(level(this["to"] ?: this["how"] ?: this["way"] ?: if (this["dim"]!!.lowercase() == "dim") "down" else "up") ?: return@one null)
        }
        one("""lock(?: (?:the|my))? ?(?:phone|screen|device|it)?|turn(?: off)?(?: the| my)? (?:screen|display)(?: off)?""") { Action.LockScreen.takeIf { whole.lowercase().startsWith("lock") || "off" in whole.lowercase() } }
        one("""(?:(?:take|grab|make|capture|get)(?: me)?(?: an?| the)? ?)?(?:screen ?shot|screen ?grab|picture of (?:the|my) screen)|capture (?:the |my )?screen""") { Action.TakeScreenshot }

        // What came in
        val SAY = """(?:say|speak|announce|read|tell(?: me| us)?|hear|know|give me|let me know)(?: me| to me| us)?(?: out loud| aloud| out)?"""
        val LOUD = """(?:(?: out)? loud(?:ly)?| aloud| out| to me| for me)*"""
        one("""(?:read|say|speak|announce|tell me)(?: me| to me)?(?: out loud| aloud| out)? (?:it|that|them|(?:the|this|that)(?: new| full| whole)? ?(?:text(?: message)?|message|e-?mail|notification|subject|content)s?|what (?:it says|they wrote|it is|it's about))$LOUD""") { Action.Speak(whatCame()) }
        one("""(?:read|announce)(?: out| loud| aloud| to me)*""") { if (trigger is Trigger.Message || trigger is Trigger.Email || trigger is Trigger.Notification) Action.Speak(whatCame()) else null }
        one("""$SAY (?:who (?:it is from|it's from|sent it|wrote(?: it| me)?|texted(?: me)?|it is|it was|is (?:writing|calling|texting))|(?:the )?(?:sender|name of the sender|sender's name))$LOUD""") { Action.Speak(whoCame()) }
        one("""$SAY (?:what time it is|what (?:the )?time is it|what the time is|(?:the |what's the |what is the )?(?:current )?time)(?: (?:now|right now))?$LOUD""") { Action.Speak("It is ${Detail.TIME.mark}.") }
        one("""$SAY (?:(?:the |today's |what's the |what is the )?(?:current )?date|what (?:day|date) (?:it is|is it|is today|today is|is it today)|what (?:the |today's )?date (?:it )?is|what day it is|the day)(?: (?:today|now))?$LOUD""") { Action.Speak("Today is ${Detail.DATE.mark}.") }
        one("""$SAY (?:the |my )?(?:battery(?: level| percentage| status| charge)?|how much (?:battery|charge) (?:is left|i have(?: left)?|there is|is there|i've got(?: left)?)|how full the battery is)$LOUD""") { Action.Speak("The battery is at ${Detail.BATTERY.mark}.") }
        one("""copy (?:it|that|(?:the|this)(?: new)? ?(?:text(?: message)?|message|notification|content|code))(?: (?:to|into|in) (?:the |my )?clipboard)?""") {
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
        one("""(?:(?:set|start|create|run|put on|make|give)(?: me)? )?(?:(?:an?|the|my) )?(?:(?:countdown|kitchen|eggs?|\p{L}+) )?timer(?: (?:for|of|to|with|at))? (?<long>$LONG)(?: (?:called|named|for|labell?ed) (?<label>.+))?|(?:(?:set|start|create|run|give)(?: me)? )?(?:(?:an?|the) )?(?<first>$LONG)[ -]?(?:countdown |kitchen )?timer""") {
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
        one("""(?:record|start recording|(?:make|do|start|take) (?:an? )?(?:(?:sound|audio|voice) )?recording(?: of)?)(?: the| some| an?| my)?(?: (?:audio|sound|voice(?: memo| recording)?|surroundings|recording|what i say))?(?: (?:(?:for|of) )?(?<long>$LONG))?|record (?<first>$LONG) of (?:audio|sound)""") {
            Action.RecordAudio((this["long"] ?: this["first"])?.let { seconds(it.lowercase()) }?.coerceIn(3, 60) ?: 10)
        }

        // The web and the way
        one("""(?:open|go to|visit|browse to|show(?: me)?|load|bring up)(?: the| up)?(?: (?:web ?)?(?:site|page|link|address|url))?(?: of)? (?:(?:the )?(?:[\p{L}\d]+ )?(?:web ?)?(?:site|page) )?(?<url>(?:https?://)?[\p{L}\d-]+(?:\.[\p{L}\d-]+)+(?:[/?#]\S*)?)|(?:the )?(?:[\p{L}\d]+ )?(?:web ?)?(?:site|page) (?<site>(?:https?://)?[\p{L}\d-]+(?:\.[\p{L}\d-]+)+(?:[/?#]\S*)?)(?: opened)?""") { Action.OpenUrl((this["url"] ?: this["site"])!!.let { if ("://" in it) it else "https://$it" }) }
        one("""(?:search|look)(?: (?:on|in))? youtube for (?<tube>.+)|(?:search for|look up|find) (?<tubes>.+) on youtube""") { searchYouTube((this["tube"] ?: this["tubes"])!!) }
        one("""(?:search|google(?! (?:wallet|pay)$R)|look up|look)(?: (?:(?:on|in) )?(?:the )?(?:web|google|online|internet|net))?(?: for me)?(?: for)? (?<q>.+?)(?: (?:on|in) (?:google|the web|the internet))?""") { search(this["q"]!!) }
        one("""(?:navigate|nav|drive|start navigation|take me|get(?: me)? directions|give me directions|directions|show me the way|start navigating|navigate me)(?: to)? (?<to>.+?)(?: (?:with|using|in|on|via) (?<app>waze|google maps|maps))?""") { navigate(this["to"]!!, this["app"]?.lowercase() == "waze") }

        // Messages
        one("""(?:auto-?)?(?:reply|answer|respond|write back|text back|send back)(?: (?:to (?:it|them|him|her|the message|that)|back|automatically|with(?: the (?:text|words|message))?|that|saying|by saying|:))* (?<text>.+)|(?:send|write)(?: (?:them|him|her))? (?:an? |the )?(?:automatic )?(?:reply|answer|response)(?: (?:saying|that says|with|that))? (?<reply>.+)""") { Action.Reply(words(if (has("text")) "text" else "reply")) }
        one("""(?:reply|answer|respond)(?: (?:to (?:it|them|him|her|the message)|back|automatically))*|send (?:an? )?(?:automatic )?(?:reply|answer|response)""") { Action.Reply() }
        one("""(?:text|sms|message|send(?: an?)? (?:text(?: message)?|sms|message)(?: to)?) (?!(?:from|about|with)$R)(?<who>.+?),? (?:saying|that says|that|to say|with the text|:) (?<text>.+)""") { text("who", "text") }
        val WHO = """(?!(?:from|to|the|a|an|with|me|it|that|about|back|$BEGIN)$R)(?:my )?(?:(?:${people.joinToString("|")}|friend) (?=(?!an? )\p{L}+ (?:an? )?(?:text|sms|message)))?\p{L}+|\+?\d[\d -]{4,}\d"""
        one("""send (?<who>$WHO) (?:an? )?(?:text(?: message)?|sms|message)(?: (?:saying|that says|that|with(?: the text)?|:))? (?<text>.+)""") { text("who", "text") }
        one("""(?:text|sms|message|send(?: an?)? (?:text(?: message)?|sms|message) to) (?<who>$WHO) (?<text>.+)""") { text("who", "text") }
        one("""send (?<text>$Q|.+?) to (?<who>.+?)(?: (?:by|via|with|in|as)(?: an?)? (?:text(?: message)?|sms))""") { text("who", "text") }
        one("""(?:text|sms|send(?: an?)? (?:text(?: message)?|sms) to|send(?: an?)? (?:text(?: message)?|sms)) ?(?<who>.*)""") { text("who", null) }

        // Said and shown
        one("""remind me(?: (?<to>to)| about| that| of)? (?<text>.+)|(?:(?:set|create|make|add|give|pop up|pop|put up|show|send)(?: me)?(?: up)? )?(?:an? |the )?reminder(?: (?<for>to|for|about|that|saying))? (?<what>.+)""") {
            listing = has("to") || this["for"]?.lowercase() == "to"
            Action.ShowNotification(words(if (has("text")) "text" else "what"))
        }
        one("""(?:(?:show|send|display|give|pop up|post|create|put up|make)(?: me)?(?: up)? )?(?:an? |the )?(?:notification|alert|pop-?up|note|message on (?:the|my) screen|message)(?:,? (?:saying|that says|that|which says|with the (?:text|words|title)|with|reading|to|about|:))? (?<text>.+)""") { Action.ShowNotification(words("text")) }
        one("""(?:show|send|display|give)(?: me)?(?: an?| the)? (?:notification|alert|reminder)|(?:notify|alert|warn|inform|tell|ping|remind)(?: me)?|let me know""") { Action.ShowNotification(cause) }
        one("""(?:notify|alert|warn|inform|ping) me(?: that| about| of| to| with)? (?<text>.+)|let me know(?: that| about)? (?<know>.+)|(?:show|display) (?<shown>$Q)""") { Action.ShowNotification(words(if (has("text")) "text" else if (has("know")) "know" else "shown")) }
        one("""(?:say|speak|announce|read(?: out)?|tell me|tell us|shout)(?: out loud| aloud| loudly| me)?(?: that| the words?| the text| the sentence| to)?:? (?<text>.+?)(?: out loud| aloud)?""") { Action.Speak(words("text")) }
        one("""copy (?<text>.+?)(?: (?:to|into|in) (?:the |my )?clipboard)?""") { Action.CopyToClipboard(words("text")) }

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

    private fun Found.text(who: String, text: String?): Action = sms(this[who]?.let(::named), text?.let(::words).orEmpty())

    override val lasting = Rule("""(?<what>.+?) for (?:(?:like|about|around|maybe|just|only|exactly|approximately|roughly|at least) )*(?<long>$LONG)""") { this["what"]!! to (seconds(this["long"]!!.lowercase())?.takeIf { it <= 3600 } ?: return@Rule null) }
    override val names = listOf(
        Rule<String>("""[\s,.;]*(?:and )?(?:call|name) (?:it|this|the shortcut|this shortcut|the automation) (?<name>$Q(?![^\s,.])|.+?)(?=$|(?<=$Q)| (?:every (?:day|morning|evening|night|weekday)|when(?:ever)?|at \d|(?:and )?it should)$R)""") { this["name"] },
        Rule<String>("""^(?:(?:can|could) you )?(?:make|create|build|add|set up)(?: me)? (?:an? )?(?:new )?(?:shortcut|automation|routine) (?:called|named) (?<name>.+?)(?:,| (?:that|which|to|and|when)(?= ))""") { this["name"] },
    )
    override val between: Pattern = Pattern.compile("""[\s,.]+(?:(?:oh )?no,? (?:sorry|wait|actually|i mean|i meant|make that|scratch that)|scratch that|i meant|or rather)[\s,.]+(?:(?:and|then) )?|\s*(?:[\n;]|,|[.?!:](?=\s|$))\s*(?:(?:and|then|also|after that|afterwards|next(?! (?:song|track|one|video|episode))|finally|plus) )*|\s+(?:and )?(?:then|after that|afterwards|next(?! (?:song|track|one|video|episode))|finally|followed by)\s+|\s+(?<and>and(?: also)?|plus|also|&)\s+""")
    override val otherwise: Pattern = Pattern.compile("""[\s,;.]*$L(?:otherwise|or else|else|if not|if it isn't|in any other case)$R[\s,:]*""")
}
