package com.tuvin.pixelautomations.voice

import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.model.AlarmEvent
import com.tuvin.pixelautomations.model.AppRef
import com.tuvin.pixelautomations.model.Apps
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
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.model.VolumeStream
import com.tuvin.pixelautomations.setup.t
import java.util.regex.Pattern
import kotlin.math.roundToInt

/** How to say it in Hebrew. “And”, “the”, “to”, “in” and “from” are letters at the beginning of the next word, with or without a hyphen. */
internal object Hebrew : Tongue() {
    override val examples = listOf(
        "כשאגיע הביתה תדליק וויי פיי ותפעיל את הצלצול",
        "בכל יום חול ב-7 תגיד לי מה השעה וכמה סוללה יש",
        "כשהסוללה יורדת מתחת ל-20 אחוז תוריד את הבהירות ל-10 אחוז",
        "ב-11 בלילה תפעיל נא לא להפריע ותכוון שעון מעורר ל-7",
        "כשדנה שולחת לי הודעה תקריא אותה בקול",
        "תדליק את הפנס לחמש דקות",
    )

    /** The edges of a word. */
    private const val L = """(?<![\p{L}\p{N}'"])"""
    private const val R = """(?![\p{L}\p{N}])"""

    private const val FINAL = "כךמםנןפףצץ"
    /** With both ways to write the last letter: “שולפת?” is also “שולף”. */
    private fun <T> rule(words: String, make: Found.() -> T?) =
        Rule(words.replace(Regex("""(\p{L}+)([כמנפצ])([תה])\?""")) { val (stem, last, she) = it.destructured; "(?:$stem$last$she|$stem${FINAL[FINAL.indexOf(last) + 1]})" }, make)

    // ---- What to tell the phone ----

    private val orders = mutableListOf<String>()
    private val infinitives = mutableListOf<String>()

    /** Every way to tell the phone to do it. “To do it” is kept apart, because after “remind me” it is no step of its own. */
    private fun verb(orders: String, to: String): String {
        this.orders += orders.split(' ')
        infinitives += to.split(' ')
        return (orders.split(' ') + to.split(' ')).joinToString("|")
    }
    private fun medial(stem: String) = stem.dropLast(1) + FINAL.indexOf(stem.last()).let { if (it % 2 == 1) FINAL[it - 1] else stem.last() }
    /** “נגן”, “תנגן”, “תנגני”, “ינגן”, “לנגן”. [her]: the stem before an ending. */
    private fun plain(stem: String, her: String = medial(stem), to: String = "ל$stem") = verb("ת$stem י$stem ת${her}י ת${her}ו $stem ${her}י", to)
    /** “הדלק”, “תדליק”, “תדליקי”, “ידליק”, “להדליק” */
    private fun causing(stem: String, short: String = stem.replace("י", "")) =
        verb("ת$stem י$stem ת${medial(stem)}י ת${medial(stem)}ו ה$short ה${medial(stem)}י", "לה$stem")
    /** “כבה”, “תכבה”, “תכבי”, “לכבות” */
    private fun weak(stem: String) = verb("ת${stem}ה י${stem}ה ת${stem}י ${stem}ה ${stem}י", "ל${stem}ות")
    private fun any(vararg verbs: String) = verbs.joinToString("|", "(?:", ")$R")

    private val open = any(plain("פתח", to = "לפתוח"))
    private val run = any(causing("פעיל"), causing("ריץ"), causing("תחיל"))
    private val on = any(run, causing("דליק"))
    private val off = any(weak("כב"), plain("בטל"), causing("שבית"), plain("נתק"))
    private val close = any(plain("סגור", "סגר"))
    private val say = any(causing("גיד", "גד"), verb("תאמר תאמרי יאמר אמור אמרי", "לומר"), causing("כריז"))
    private val read = any(causing("קריא", "קרא"))
    private val remind = any(causing("זכיר"))
    private val send = any(plain("שלח", to = "לשלוח"), verb("תישלח תשליח תשליחי", "להישלח"))
    private val play = any(plain("נגן"), causing("שמיע"))
    private val goOn = any(causing("משיך"))
    private val stop = any(plain("עצור", "עצר"), causing("פסיק"), verb("תשהה תשהי השהה", "להשהות"))
    private val raise = any(causing("גביר"), causing("רים"), verb("תעלה תעלי יעלה העלה העלי", "להעלות"))
    private val lower = any(causing("נמיך"), causing("וריד"), causing("חליש"))
    private val dim = any(causing("חשיך"), plain("עמעם"))
    private val set = any(
        plain("שים"), plain("קבע", to = "לקבוע"), causing("גדיר"), plain("כוון"), verb("תשנה תשני ישנה", "לשנות"), causing("עביר"), verb("תעבור תעברי יעבור", "לעבור"), causing("כניס"),
        verb("תעשה תעשי יעשה עשה עשי", "לעשות"), verb("תן תני תיתן תתני ייתן", "לתת"),
    )
    private val bring = any(causing("חזיר"))
    private val mute = any(causing("שתיק"))
    private val buzz = any(causing("רטיט"), causing("רעיד"), verb("תרטוט ירטוט תרטטי תרעד ירעד תזמזם", "לרטוט"))
    private val lock = any(plain("נעל", to = "לנעול"))
    private val shoot = any(plain("צלם"))
    private val record = any(causing("קליט"))
    private val copy = any(causing("עתיק"))
    private val wait = any(weak("חכ"), causing("מתין"))
    private val answer = any(weak("ענ"), causing("שיב", "שב"), causing("גיב", "גב"))
    private val show = any(causing("ציג", "צג"), verb("תראה תראי יראה הראה הראי", "להראות"), causing("קפיץ"))
    private val notify = any(causing("ודיע"), causing("תריע"), plain("עדכן"))
    private val steer = any(plain("נווט"), verb("קח קחי תיקח תקח תיקחי תקחי סע סעי", "לקחת"))
    private val look = any(plain("חפש"), plain("גגל"))
    private val wake = any(causing("עיר", "ער"))
    private val skip = any(plain("דלג"))
    private val release = any(causing("וציא", "וצא"))

    // What it can't do is still the beginning of a step, so that it doesn't end up in the text before it.
    init { listOf("תקשר", "זמן").size; plain("חייג"); verb("תתקשר תתקשרי יתקשר התקשר התקשרי", "להתקשר"); causing("זמין"); causing("זיז"); plain("מחק", to = "למחוק"); plain("תרגם"); verb("תקנה תקני קנה קני", "לקנות") }
    private val order = orders.distinct().joinToString("|", "(?:", ")$R")
    private val infinitive = infinitives.distinct().joinToString("|", "(?:", ")$R")

    // ---- Numbers, times and lengths ----

    private val ones = mapOf(
        "אפס" to 0, "אחת" to 1, "אחד" to 1, "שתיים" to 2, "שתים" to 2, "שניים" to 2, "שתי" to 2, "שלוש" to 3, "שלושה" to 3, "ארבע" to 4, "ארבעה" to 4, "חמש" to 5, "חמישה" to 5,
        "שש" to 6, "שישה" to 6, "ששה" to 6, "שבע" to 7, "שבעה" to 7, "שמונה" to 8, "תשע" to 9, "תשעה" to 9, "עשר" to 10, "עשרה" to 10,
    )
    private val tens = "עשרים שלושים ארבעים חמישים שישים שבעים שמונים תשעים".split(' ')
    private val ONE = ones.keys.sortedByDescending { it.length }.joinToString("|", "(?:", ")")
    private val TEEN = """(?:אחת|אחד|שתי?ים|שתים|שניים|שנים|שלושה?|ארבעה?|חמש|חמישה|שש|שי?שה|שבעה?|שמונה|תשעה?)[ -]עשרה?"""
    private val TEN = "(?:${tens.joinToString("|")})(?: ו-?$ONE)?"
    private val NUM = "(?:\\d+|מאה|$TEEN|$TEN|$ONE)$R"

    private fun number(said: String): Int? {
        val text = said.trim().trimStart('-')
        text.toIntOrNull()?.let { return it }
        if (text == "מאה") return 100
        val words = text.split(' ', '-').filter { it.isNotEmpty() }
        if (words.size == 2 && words[1].startsWith("עשר") && words[1].length <= 4) return (ones[words[0]] ?: if (words[0] == "שנים") 2 else return null) + 10
        return words.sumOf { word -> val one = word.removePrefix("ו"); ones[one] ?: tens.indexOf(one).takeIf { it >= 0 }?.let { (it + 2) * 10 } ?: return null }
    }

    private const val UNITS = """(?:שניות|שנייה|שניה|שנ'|דקות|דקה|דק'|שעות|שעה|ימים|שבועות|פעמים)"""
    private const val NOON = """צהרי?ים"""
    private const val PART = """(?:בבוקר|לפנות בוקר|ב$NOON|אחרי ה$NOON|אחר ה$NOON|אחה"?צ|לפנות ערב|בערב|בלילה)"""
    private val HOUR = """(?:\d{1,2}|$TEEN|(?:אחת|שתיים|שתים|שלוש|ארבע|חמש|שש|שבע|שמונה|תשע|עשר|אפס))"""
    private val TIME = """(?:(?:(?!\d?00$R)\d{3,4}|(?:רבע|$NUM)(?: דקות)? ל-? ?$HOUR|$HOUR(?:[:.]\d{2}| ו-?(?:חצי|רבע|$NUM)(?: דקות)?| (?:$TEN|$TEEN|[0-5]\d))?)$R(?! ?(?:%|אחוז|$UNITS))|חצות|$NOON)$R(?: $PART$R)?"""
    private val exact = Pattern.compile("""(\d{1,2})[:.](\d{2})""")
    private val before8 = Pattern.compile("""(רבע|$NUM)(?: דקות)? ל-? ?($HOUR)""")
    private val past = Pattern.compile("""($HOUR)(?: ו-?(חצי|רבע|$NUM)(?: דקות)?| ($NUM))?""")

    /** “7:30”, “שבע וחצי בבוקר”, “רבע לשמונה”, “עשרה לשבע”, “שבע ועשרים” */
    private fun time(said: String): Pair<Moment, DayPart?>? {
        val part = part(said)
        val text = said.replace(Regex("""(?: |^)$PART$R"""), "").trim()
        if (text.startsWith("חצות")) return Moment(0, 0, true) to null
        if (text.startsWith("צהר") || text.isEmpty() && part == DayPart.NOON) return Moment(12, 0, true) to null
        if (text.length in 3..4 && text.all(Char::isDigit)) return text.toInt().let { Moment(it / 100, it % 100, it / 100 !in 1..12 || text[0] == '0') to part }.takeIf { (at, _) -> at.hour < 24 && at.minute < 60 }
        fun minutes(word: String) = when (word) { "חצי" -> 30; "רבע" -> 15; else -> number(word) }
        val (h, m) = exact.matcher(text).run { if (matches()) group(1)!!.toInt() to group(2)!!.toInt() else null }
            ?: before8.matcher(text).run {
                if (!matches()) return@run null
                val hour = number(group(2)!!) ?: return null
                (if (hour == 0) 23 else hour - 1) to 60 - (minutes(group(1)!!) ?: return null)
            }
            ?: past.matcher(text).run { if (matches()) (number(group(1)!!) ?: return null) to ((group(2) ?: group(3))?.let { minutes(it) ?: return null } ?: 0) else null }
            ?: return null
        if (h > 24 || m > 59) return null
        return Moment(h % 24, m, h == 0 || h > 12 || text.startsWith("0")) to part
    }

    private fun part(said: String): DayPart? = when {
        "בוקר" in said || "בקרים" in said -> DayPart.MORNING
        Regex("""צהרי?ים|אחה"?צ""").containsMatchIn(said) -> DayPart.NOON
        "ערב" in said -> DayPart.EVENING
        "ליל" in said -> DayPart.NIGHT
        else -> null
    }

    private const val UNIT = """(?:שניות|שנייה|שניה|שנ'|דקות|דקה|דק'|שעות|שעה)"""
    private val LONG = """(?:שלושת רבעי ה?שעה|(?:רבע|חצי) ה?(?:שעה|דקה)|שעתיים(?: וחצי)?|דקותיים|(?:(?:$NUM|כמה) )?$UNIT(?: ו(?:חצי|רבע))?)(?: ו-?(?:$NUM $UNIT|חצי דקה))?$R"""
    private val piece = Pattern.compile("""שלושת רבעי ה?שעה|(?:(רבע|חצי|$NUM|כמה) )?ה?(שעתיים|דקותיים|$UNIT)(?: ו(חצי|רבע)$R(?! ))?""")

    /** “עשר דקות”, “שעה וחצי”, “שתי דקות ו-30 שניות” */
    private fun seconds(said: String): Int? {
        val m = piece.matcher(said)
        var sum = 0.0
        while (m.find()) {
            if (m.group(2) == null) { sum += 45 * 60; continue }
            val unit = m.group(2)!!
            val many = (when (val n = m.group(1)) { null -> 1.0; "רבע" -> 0.25; "חצי" -> 0.5; "כמה" -> 5.0; else -> number(n)?.toDouble() ?: return null }) * (if (unit.endsWith("יים")) 2 else 1) +
                when (m.group(3)) { "חצי" -> 0.5; "רבע" -> 0.25; else -> 0.0 }
            sum += many * if (unit.startsWith("שע")) 3600 else if (unit.startsWith("ד")) 60 else 1
        }
        return sum.roundToInt().takeIf { it > 0 }
    }

    // ---- Days ----

    private const val DAY = """(?:ראשון|שני|שלישי|רביעי|חמישי|שישי|ששי|שבתות|שבת|[א-ו]'(?!\p{L}))"""
    private const val WORKDAY = """(?:(?:ימי |יום )?ה?חול|(?:ימי|יום) ה?עבודה|אמצע ה?שבוע)"""
    private const val WEEKEND = """(?:סופי? ?ה?שבוע(?:ות)?|סופשבוע|סופ"?שי?ם?|סופי שבוע)"""
    private const val SOME = """(?:(?:יום |ימי |ימים )?ה?$DAY|$WORKDAY|$WEEKEND)"""
    private val dayNames = listOf("שני", "שלישי", "רביעי", "חמישי", "שישי", "שבת", "ראשון")
    private const val AND = """(?:, ?| ו-?ב?| ו?גם ב| או ב?| )(?:ימי |יום )?"""
    private val dayRange = Pattern.compile("""($DAY) ?(?:עד|-|ל)(?: יום)? ?-?($DAY)""")

    private fun Found.dayNumbers(said: String): Set<Int> = buildSet {
        fun of(name: String): Int = if (name.endsWith("'")) "בגדהוא".indexOf(name[0]) + 1 else if (name == "ששי") 5 else if (name == "שבתות") 6 else dayNames.indexOf(name) + 1
        val text = dayRange.matcher(said).let { m ->
            if (!m.find()) return@let said
            val (from, to) = of(m.group(1)!!) to of(m.group(2)!!).let { if (it == 7 && m.group(2)!!.startsWith("ו")) 6 else it }
            addAll(generateSequence(from) { it % 7 + 1 }.take((to - from + 7) % 7 + 1))
            said.removeRange(m.start(), m.end())
        }
        if (Regex(WORKDAY).containsMatchIn(text)) addAll(known.workdays)
        if (Regex(WEEKEND).containsMatchIn(text)) addAll((1..7).toSet() - known.workdays)
        Regex("$DAY$R").findAll(text.replace(Regex(WEEKEND), "")).forEach { add(of(it.value)) }
    }

    private const val PARTS = """(?: ?(?<part>בבוקר|בערב|בלילה|ב$NOON|אחרי ה$NOON|אחר ה$NOON))?"""
    private const val LIST = """$SOME(?:(?:$AND| ?(?:עד|-) ?(?:יום )?)$DAY$R)*"""
    override val days = listOf(
        rule("""$L(?:,? ?(?:ו?לא |חוץ מ-?|למעט |מלבד |פרט ל-?|אבל לא ))(?:ב-?)?(?<days>$LIST)$R""") { Days(dayNumbers(this["days"]!!), without = true) },
        rule("""$L(?:ש?ב?כל |ש?ב-?|מ-?|בין |ש?מדי )(?<days>$LIST)$R$PARTS$R""") { Days(dayNumbers(this["days"]!!), this["part"]?.let(::part)) },
        // “שבת בשמונה”, “ראשון עד חמישי בשש וחצי”
        rule("""(?:^|\n) ?(?<days>$LIST)$R(?= ב)$PARTS$R""") { Days(dayNumbers(this["days"]!!), this["part"]?.let(::part)) },
        rule("""$L(?:ש?(?:ב?כל|מדי) (?:יום(?: ויום)?|(?<part>בוקר|ערב|לילה|$NOON))|יום יום|(?<parts>בבקרים|בערבים|בלילות)|באופן יומי)$R(?! ה)""") {
            Days(emptySet(), (this["part"] ?: this["parts"])?.let(::part))
        },
        rule("""$L(?:מחר(?:תיים)?(?: (?<part>בבוקר|בערב|בלילה|ב$NOON|אחרי ה$NOON))?|(?<now>הערב|הלילה)|(?<=^|\n)היום)(?= ב| ל|$|\n)""") {
            Days(emptySet(), (this["part"] ?: this["now"])?.let(::part), once = true)
        },
        // “בבוקר תגיד לי מה השעה” is every morning
        rule("""(?:^|\n) ?(?<part>בבוקר|בערב|בלילה|אחרי ה$NOON|אחר ה$NOON)(?= $order)""") { Days(emptySet(), part(this["part"]!!)) },
    )

    /** “תשלח לדנה שאני מגיע ב-8”: the time is a part of what is said. */
    private val inWords = Regex("""$L(?:$send|$answer|$say)$R[^,;\n]*$L(?:ש?אני|ש?אנחנו|ניפגש|נפגש|נתראה|אהיה|אגיע|אחזור|נהיה|נגיע|הפגישה|הארוחה|ארוחת)$R[^,;\n]*$""")
    private val howMuch = Regex("$L(?:ווליום|ווליו?ם|בהירות|עוצמה) $")
    override val times = listOf(
        // Not the hour in “תעיר אותי בשבע”, which is a part of the step
        rule("""(?<!אותי |מעורר |שעון |טיימר )$L(?:כשהשעה (?:היא |מגיעה ל)?|(?:בדיוק |בערך )?ב-? ?(?:סביבות |ערך )?(?:ה?שעה )?-?)(?<at>$TIME)""") {
            if (inWords.containsMatchIn(earlier) || howMuch.containsMatchIn(earlier)) null else time(this["at"]!!)
        },
        rule("""(?:^|\n) ?(?:ה?שעה )?(?<at>\d{1,2}[:.]\d{2})$R(?: $PART$R)?""") { time(this["at"]!!) },
    )

    override val sun = listOf(
        rule("""$L(?:(?:(?<off>$LONG) (?<way>לפני|אחרי|לאחר)|עם|לפני|אחרי|לאחר|מתי ש)(?: ה-?)?|ב-?|(?:ב?כל )|מ-?ה?)ה?(?<sun>שקיעת ה?שמש|שקיעה|זריחת ה?שמש|זריחה|עלות ה?שחר)$R|""" +
            """$L(?:כש-?|ברגע ש|כאשר |אחרי ש)ה?(?:שמש (?<verb>שוקעת|יורדת|זורחת|עולה)|(?<light>מחשיך(?: בחוץ)?|נהיה חושך|מתחיל להחשיך|יורד הערב|נהיה אור|עולה השחר|עולה הבוקר|מאיר))$R""") {
            val rises = Regex("זריח|שחר|זורחת|עולה|אור|מאיר").containsMatchIn(whole)
            val minutes = this["off"]?.let { seconds(it) ?: return@rule null }?.let { (it / 60.0 / 15).roundToInt() * 15 } ?: 0
            Trigger.TimeOfDay(0, 0, solar = if (rises) SolarEvent.SUNRISE else SolarEvent.SUNSET, offsetMinutes = (if (this["way"] == "לפני") -minutes else minutes).coerceIn(-60, 60))
        },
    )

    override val windows = listOf(
        rule("""(?<!השעה )(?<!השעה היא )$L(?:רק )?(?:בין(?: השעות| השעה)? ?|מ-? ?(?:השעה |שעה )?|החל מ-? ?)(?<from>$TIME)(?: ?- ?| (?:ל|ו?עד)(?: ה?שעה)?-? ?)(?<to>$TIME)""") {
            val from = time(this["from"]!!) ?: return@rule null
            val to = time(this["to"]!!) ?: return@rule null
            val a = from.first.on(from.second ?: to.second.takeIf { it != DayPart.MORNING })
            val b = to.first.on(to.second)
            TimeWindow(a.hour * 60 + a.minute, b.hour * 60 + b.minute)
        },
        rule("""(?<!השעה )(?<!השעה היא )(?<!זה )$L(?:רק )?(?<way>אחרי|לאחר|לפני|עד)(?: ה?שעה)? ?-?(?<at>$TIME)""") {
            val at = time(this["at"]!!)?.let { it.first.on(it.second) } ?: return@rule null
            val minute = at.hour * 60 + at.minute
            if (this["way"]!! in listOf("אחרי", "לאחר")) TimeWindow(minute, 23 * 60 + 59) else TimeWindow(0, minute)
        },
        rule("""$L(?:רק )?(?:(?<part>בבוקר|בערב|בלילה|ב$NOON|אחרי ה$NOON|אחר ה$NOON|בשעות ה(?:בוקר|ערב|לילה|$NOON)|במ(?:הלך|שך) הלילה)|(?<day>ביום|במ(?:הלך|שך) היום|בשעות היום))$R""") {
            // Not in “אחרי שש בערב”
            if (Regex("(?:$TIME) ?$").containsMatchIn(earlier)) null else if (this["day"] != null) TimeWindow(7 * 60, 20 * 60) else part(this["part"]!!)?.window
        },
    )

    // ---- How a sentence hangs together ----

    private const val PHONE = """(?:טלפון|מכשיר|פלאפון|פלא-?פון|סלולרי|נייד|סמארטפון|פיקסל|גלקסי)(?: ה?נייד| שלי)?"""
    override val begin: Pattern = Pattern.compile("""(?<!$L(?:לא|אל|שלא|לי ש|אם|של|מי) )$L$order""")
    private const val WISH = """(?:(?:אני |אנחנו |הייתי |היינו )?(?:רוצה|רוצים|צריכה?|צריכים|מעוניינת?|מבקשת?|אשמח|נשמח|מעדיפה?|שמח)(?: (?:ממך|מאוד|מאד|גם|אם))*|בא לי|תדאגי?|דאגי?|תגרמי?|תגרום|תוודאי?|וודאי?|אפשר|כדאי|חשוב(?: לי)?|(?:ת|י)?עשה|תעשי|ככה)"""
    private val FILL = """(?:(?:(?:בבקשה|אנא|נא(?! ל[אה])|ו?אז|ו?גם|רק|פשוט|תמיד|אוטומטית|באופן אוטומטי|מיד|מייד|ישר|יאללה|היי|הי|הלו|שלום|אוקיי?|או ?קיי?|טוב|בסדר|תודה|ת?שמעי?|ת?קשיבי?|תקשיב|הקשב|הקשיבי|אחי|אחותי|נשמה|מותק|מאמי|תעזרי? לי|תעזור לי|עכשיו|קודם(?: כל)?|ראשית|ו?בנוסף|ו?לבסוף|ו?בסוף|אבל|""" +
        """ב?כל פעם|(?:אני )?(?:רוצה|צריכה?) (?:ליצור |לעשות |להכין )?(?:קיצור|אוטומציה)|(?:תכיני?|תכין|הכן|הכיני|ליצור|להכין|צור|צרי|תיצור|תצרי|תבנה|תבני|בנה|תוסיפי?|הוסף|הוסיפי|תעשה|תעשי|עשה)(?: לי)? (?:קיצור(?: דרך)?|אוטומציה|שגרה|פקודה)(?: חדשה?)?(?: כזה)?|""" +
        """(?:אתה |את )?(?:תוכלי?|יכול|יכולה)|ניתן|יש(?= $infinitive)|צריך(?= $infinitive)|אפשר(?= $infinitive)|(?:$run)(?= $infinitive)|(?:ו?ש-?)?ה$PHONE(?= )|הוא|היא|(?:ל?כש?|ש)?ככה|$WISH(?= $infinitive| ה$PHONE|$))(?:,|(?= |$)) ?)|$WISH ש-?|ש-?(?=(?:ה?$PHONE |הוא |היא |גם )?$order)|ו(?=$order|$infinitive|(?:כעבור|בעוד|תוך|אחרי|לאחר) ))"""
    override val before: Pattern = Pattern.compile("""[\s,;.:?!]*(?:$FILL[\s,]*)*""")
    private const val POLITE = """בבקשה|תודה(?: רבה)?|אם אפשר|אם (?:אתה יכול|את יכולה)|מיד|מייד|אוטומטית|באופן אוטומטי|גם כן|או משהו(?: כזה)?|בשבילי|עבורי|ישר|למשל|לדוגמה|לדוגמא"""
    override val after: Pattern = Pattern.compile("""[\s,;.!?:]*(?:$L(?:$POLITE)[\s,;.!?]*)*$""")
    override val ending: Pattern = Pattern.compile("""[\s,;.!?:]*(?:$L(?:$POLITE|לי|אז|ואז|גם|שוב|עכשיו|חזרה|בחזרה|יאללה|אוקיי?|קודם|כבר|ו)[\s,;.!?]*)*$""")
    override val verb: Pattern = Pattern.compile("""(?:$order|$infinitive)(?: לי| לנו)?""")
    override val subjects = listOf("")
    override val reason: Pattern = Pattern.compile("""[\s,]+(?:כי |בגלל |מפני ש|מכיוון ש|כדי (?:ש|ל)|על מנת |בשביל ש|ש(?=נוכל|אוכל|נצליח|אצליח|לא נ|לא א))""")
    override val instead: Pattern = Pattern.compile("""סליחה|בעצם|התכוונתי|רגע|טעות""")
    override val more: Pattern = Pattern.compile("""(?:עם (?:ה?מילה|ה?מילים|ה?טקסט|ה?נושא|ה?מטען|ה?טלפון|גוגל|ה?ארנק|ה?אשראי|ה?כרטיס)|ש(?:כתוב|נכתב|רשום|מכיל|אומר|יש ב)|(?:בנושא|מאת|של)$R|את ה?מיל)""")
    override val dangling: Pattern = Pattern.compile("""$L(?:עם|של|את|אל|על|מאת|שכתוב|שכתוב בו|שכתוב בה|ה?מילה|ה?מילים|ש|ה|אני|הוא|היא|לא|יש|אין|כל|עד|בין|מתחת|מעל|דרך|בשם|בתוך|מישהו|נא|מצב)$""")
    override val goesOn: Pattern = Pattern.compile("""\s*(?:ל-?(?=[\p{L}\p{N}])|ש(?=\p{L})|על |את )""")

    private val sounds = Regex("$L(?:א+ממ*|אה+|ממ+|כאילו|יעני)$R,? ?")
    /** “בלוטות וויי פיי ונתונים”: speech comes without commas. */
    private val row = "(?:ה?$WIFI|ה?$BLUE|ה?נתונים)"
    private val rows = Regex("$L($row) (?=$row$R)")
    /** “ב whatsapp”, “ל 2 דקות”: that is how speech writes them. */
    private val alone = Regex("$L([בלמהוכש])-? (?=[\\dA-Za-z])")
    /** “בשבע, אה לא רגע, בשמונה” */
    private val rather = Regex("ב-? ?(?:שעה )?$TIME[\\s,.]+(?:(?:אה+|לא|סליחה|רגע|בעצם|התכוונתי|יותר נכון|תעשה|תעשי)$R[\\s,.]*)+(?=(?:ל|ב)-? ?(?:שעה )?$TIME)")
    /** “הזכר לי בבקשה ל…” */
    private val please = Regex("($L(?:$order|$infinitive)(?: לי| לנו)?),? (?:בבקשה|נא(?! ל[אה]))$R,?(?= )")
    override fun clean(said: String): String =
        said.replace(alone, "$1-").replace(rather, "").replace(sounds, "").replace(please, "$1").replace(rows, "$1, ").trim()

    /** After “אחרי ש” these are the hours “שש”, “שבע”, “שמונה” … and no “after”. */
    private const val NOHOUR = """(?!ש$R|בע$R|מונה$R|לוש$R|תיי?ם|קיעה|בת$R|עה )"""
    override val whenever: Pattern = Pattern.compile(
        """(?<!רק )$L(?:ו?(?:ב?כל (?:פעם|זמן|אימת)|ברגע|מהרגע|מתי|בזמן|(?:מיי?ד |ישר )?(?:אחרי|לאחר)|איך)(?: ש-?$NOHOUR| כש-?)|ש?ל?כש-?(?!ר(?:ות|ה|ים)?$R)|ש?כאשר |עם ה?(?=חיבור|ניתוק|הגעה|הגעתי|יציאה|כניסה|סיום|תחילת|פתיחת|סגירת|הפעלת|כיבוי)|""" +
            """ב-?(?=סיום|(?:סוף|תחילת) (?:כל )?ה?(?:אימון|ריצה|הליכה|רכיבה|שחייה|יוגה)|הגעה|הגיעי|יציאה|חיבור|ניתוק|כניסה|פתיחת|סגירת|תחילת|התחלת|קבלת|הפעלת|כיבוי))""",
    )
    override val whether: Pattern = Pattern.compile("""(?<!רק )(?<!אלא )(?<!חוץ מ)$L(?:אם |במידה ו-?|במקרה ש-?|היה ו)""")
    override val given: Pattern = Pattern.compile("""\n *(?:אבל |וגם )?(?:ו-?(?=\p{L})|כש-?)|$L(?:ו?אבל |ו)?(?:ו?רק (?:אם |כש-?|כאשר |במידה ו-?|בתנאי ש-?|בזמן ש-?)|אם |במידה ו-?|בתנאי ש-?|כל עוד |אלא אם(?: כן)? |חוץ מ(?:אם |כש-?)|לא (?:אם |כש-?)|כשאני לא(?= ))""")
    override val unless: Pattern = Pattern.compile("""אלא|חוץ|לא""")
    override val back: Pattern = Pattern.compile("""רק|אלא|חוץ|לא (?:אם|כש)|בתנאי|כל עוד""")
    override val then: Pattern = Pattern.compile("""[\s,.;]+ו?(?:אז|אחר כך|אחרי זה|אחרי כן|לאחר מכן|בסוף|לבסוף)\s+|[.;](?=\s)|\n""")
    override val otherwise: Pattern = Pattern.compile("""[\s,;.]*$L(?:ו?אחרת|ו?אם לא(?=[\s,]+(?:אז$R|$order)|,)(?:,? אז)?|ו?אם זה לא,|בכל מקרה אחר)$R[\s,:]*""")

    // ---- What starts it ----

    private const val ME = """(?:(?:(?:אני|אנחנו|הוא|היא|את|אתה|ה$PHONE) )?(?:(?:כבר|רק|סוף סוף|שוב|תמיד|עכשיו|בדיוק|בדרך כלל) )*)"""
    private const val WA = """(?:וו?א?ו?(?:ט?ס|צ|טצ)א?פ|whatsapp)"""
    private const val TG = """(?:טלגרם|טלגראם|telegram)"""
    private const val SMS = """(?:סמסים|סמס|ס\.?מ\.?ס|אס אם אס|מסרון|מסרונים|sms|(?:הודעות|הודעת) טקסט)"""
    private const val CHAT = """(?:$WA|$TG|$SMS|הודעות)"""
    private const val MAIL = """(?:אי?-?מיילים|אי?-?מייל|מיילים|מייל|דוא"?ל|דואר(?: אלקטרוני)?|ג'?י?מייל|e-?mail|gmail)"""
    private const val WIFI = """(?:וו?ו?יי?[- ]?פיי?|וואי[- ]?פיי|wi-? ?fi)"""
    private const val BLUE = """(?:בלוטוסים|בלוטו?ת'?|בלוטוס|בלוטוט'?|בלו ?טו[סת]'?|bluetooth)"""
    private const val EARS = """(?:אוזניות|אוזניה|אוזנייה|איירפודס|אירפודס|airpods|באדס|earbuds)"""
    private const val CAR = """(?:אוטו|רכב|מכונית)(?: שלי)?"""
    private const val AUTO = """(?:אנדרואיד[- ]?אוטו|android auto)"""
    private const val DND = """(?:(?:מצב )?ה?(?:נא )?(?:לא|אל) ל?ה?(?:פריע|תפריעו?)|(?:ה?מצב )?ה?דו[- ]?נוט[- ]?ד[יי]?סטרב|(?:ה?מצב )?ה?(?:פוקוס|ריכוז|מיקוד)|dnd|do not disturb|don't disturb)"""
    private const val SAVER = """(?:ה?מצב )?ה?חיס?כון (?:ב?ה?סוללה|ב?ה?חשמל|ב?ה?אנרגיה|ב?ה?בטרי?יה)"""
    private const val PLANE = """(?:(?:ה?מצב )?ה?טיסה|(?:airplane|flight) mode)"""
    private const val ALARM = """(?:ה?שעון(?: ה?מעורר)?|ה?אלרם|ה?מעורר)"""
    private const val BATTERY = """(?:ה?סוללה|ה?בטרי?יה|(?:רמת|אחוז|אחוזי|מצב) ה?(?:סוללה|בטרי?יה))"""
    private const val CONNECTS = """(?:מתחברות|מתחברים|מתחברת|מתחבר|התחברתי|התחברה|התחברו|התחבר|מחוברת|מחוברות|מחובר|אתחבר|יתחבר|מחברת?|חיברתי)"""
    private const val PARTS_FROM = """(?:מתנתקות|מתנתקים|מתנתקת|מתנתק|התנתקתי|התנתקה|התנתקו|התנתק|מנותקת|מנותקות|מנותק|אתנתק|מנתקת?|ניתקתי)"""
    private const val COMES = """(?:מגיעות|מגיעה|מגיע|הגיעה|הגיע|נכנסת|נכנסה|נכנס|מתקבלת|מתקבל|התקבלה|התקבל|(?:אני )?מקבלת?|קי?בלתי|אקבל|מופיעה|מופיע|הופיעה|קופצת|קופץ|קפצה|קפץ|באה?|יש(?: לי)?|שולחים לי|שלחו לי|קבלת)(?: לי| אליי?)?"""
    private const val SAYS = """(?: (?:עם ה?(?:מילה|מילים|טקסט|נושא)|עם|ש(?:כתוב|נכתב|רשום)(?: (?:בה|בו|שם|בנושא|בהודעה))?(?: ה?מילה| ה?מילים)?|שמכילה?(?: את)?(?: ה?מילה| ה?מילים)?|שאומרת?|שיש (?:בה|בו)(?: את)?(?: ה?מילה| ה?מילים)?|בנושא|על|את ה?(?:מילה|מילים)) (?<text>.+?))?"""
    private val people = "אמא אבא אשתי בעלי אחי אחותי סבא סבתא הבן הבת הבוס בוס הבוסית אמי אבי חבר חברה בני בתי".split(' ')

    private fun Found.person(group: String): List<String> {
        val said = this[group]?.replace(Regex(" שלי$"), "") ?: return emptyList()
        if (said in listOf("מישהו", "מישהי", "משהו", "כל אחד", "אנשים", "אדם", "כולם")) return emptyList()
        return said.split(Regex(", ?| ו-?(?=\\p{L}{2})| או ")).onEach { if (it in people) note(t("“%s” has to be the name in your contacts.", it)) }
    }

    private fun Found.text(group: String): String = this[group].orEmpty()
    private fun Found.chats(said: String): List<String> = when {
        Regex(WA).containsMatchIn(said) -> listOf(Apps.WHATSAPP)
        Regex(TG).containsMatchIn(said) -> listOf(Apps.TELEGRAM)
        Regex(SMS).containsMatchIn(said) -> listOf(known.textApp)
        else -> listOf(known.textApp, Apps.WHATSAPP).distinct()
    }

    /** With or without the “the” that stands before it. */
    private fun <T> bare(name: String, find: (String) -> T?): T? = name.let { said ->
        find(said) ?: Regex("^(?:ה-? ?|-)(?=[\\p{L}\\p{N}]{2})").find(said)?.let { find(said.substring(it.value.length)) }
    }
    private fun Found.app(said: String): AppRef? = bare(said.replace(Regex("^(?:ה?אפליקציי?ת |ה?אפליקציה (?:של )?|ה?תוכנה )"), ""), known::app)
    private fun Found.where(said: String): Place = bare(said, known::place) ?: Place(said, 0.0, 0.0)

    private fun Found.device(said: String?, connected: Boolean): Trigger? {
        val name = said?.replace(Regex("^(?:ה-? ?|-)(?=\\p{L}{2})"), "")
        if (name.isNullOrEmpty() || Regex("(?:מכשיר )?(?:ה?$BLUE)?|מכשיר").matches(name.lowercase())) return Trigger.Bluetooth(connected = connected)
        return bluetooth(if (Regex("(?:$EARS|$BLUE $EARS|$EARS ה?$BLUE)(?: שלי)?").matches(name.lowercase())) known.headphones else if (Regex(CAR).matches(name)) known.cars
            // “הבלוטוס של המאזדה”
            else listOfNotNull(known.device(name) ?: bare(name.replace(Regex("^(?:ה?(?:$BLUE|מכשיר|רמקול) )+(?:של )?"), ""), known::device)), connected)
    }

    private const val TURNS_ON = """(?:נדלקת?|נדלקה|מופעלת?|הופעלה?|פועלת?|עולה|נכנסת? לפעולה|מתחילה?|דולקת?|דלוקה?|פעילה?)"""
    private const val TURNS_OFF = """(?:נכבית|נכבה|כבה|כבתה|כבויה?|מתבטלת?|בוטלה?|מבוטלת?|נגמרת?|נגמר|מסתיימת?|הסתיימה?|יורדת?|מפסיקה?)"""
    /** “[what] נדלק”, “נדלק [what]”, “אני מפעיל [what]”, and the same for off: see [isOn]. */
    private fun state(what: String) = """(?:(?<on>$TURNS_ON) $what|$what (?<goes>$TURNS_ON)|$ME(?<by>מפעילה?|הפעלתי|מדליקה?|הדלקתי|נכנסת? ל|נכנסתי ל|עוברת? ל|שמה?|הפעלת) ?(?:את )?$what|(?:$TURNS_OFF) $what|$what (?:$TURNS_OFF)|$ME(?:מכבה|כיביתי|מבטלת?|ביטלתי|יוצאת? מ|יצאתי מ|כיבוי) ?(?:את )?$what)"""
    private fun Found.isOn() = has("on") || has("goes") || has("by")

    private val reading = Regex("$L(?:$read|$say|$copy|$play)(?: (?:לי|לנו|בקול|רם))* ?$")
    override val openings = listOf(
        rule<Trigger>("""$L(?:(?<off>$LONG) )?לפני (?:ש(?:אני )?|ה?זמן ש(?:אני )?|ה)?(?:יוצאת?|נוסעת?|אצא|הולכת?|יציאה|נסיעה)(?: ה?רגילה| שלי| בדרך כלל| בבוקר| תמיד)* ל(?:עבודה|משרד)$R""") {
            commute(where("עבודה").let { where("בית") }, where("עבודה"), this["off"]?.let { seconds(it) }?.let { it / 60 })
        },
        // “הקרא לי כל הודעה שמגיעה מדינה”, “תקריא לי הודעות מדנה”
        rule("""$L(?:את )?(?<all>כל )?ה?(?<kind>(?:הודעה|הודעות|הודעת) $CHAT|הודעה|הודעות|$CHAT|$MAIL)(?: חדשה?| חדשות)?(?<comes> ש(?:אני )?$COMES)?(?: ב-?ה?(?<in>$CHAT))?(?: מ-?(?<who>\p{L}+))?(?: (?:עם ה?(?:מילה|מילים)|שמכילה?(?: את)?(?: ה?מילה)?|שכתוב בה?) (?<text>[\p{L}\p{N}${Reader.QUOTES}]+))?$R""") {
            if ((!has("comes") && !has("who") && !has("text")) || (!has("all") && !reading.containsMatchIn(earlier))) null
            else if (Regex(MAIL).containsMatchIn(this["kind"]!!.lowercase())) Trigger.Email(person("who"), text("text")) else Trigger.Message(person("who"), text("text"), chats((this["kind"] + " " + this["in"]).lowercase()))
        },
    )

    override val events: List<Rule<Trigger>> = buildList {
        fun say(words: String, make: Found.() -> Trigger?) = add(rule(words, make))

        // The kind of message, then who it is from and what it says
        say("""(?<comes>$COMES )?(?:ה|איזה )?$MAIL(?: חדש(?:ים)?)?(?<too> ש?$COMES)?(?: מ(?:את |את ה)?-?(?<who>.+?))?$SAYS""") {
            if (has("comes") || has("too") || has("who") || has("text")) Trigger.Email(person("who"), text("text")) else null
        }
        say("""(?<who>.+?) (?:שולחת|שולח|שלחה|שלח|כותבת|כותב|כתבה|כתב)(?: לי| אליי?)? $MAIL$SAYS""") { Trigger.Email(person("who"), text("text")) }
        say("""(?<comes>$COMES )?(?:ה|איזה |איזו )?(?<kind>(?:הודעה|הודעות|הודעת) $CHAT|$WA|$TG|$SMS|הודעות|הודעה)(?: חדשה?| חדשות)?(?<too> ש?$COMES)?(?: ב-?ה?(?<in>$CHAT))?(?: מ(?:את |את ה)?-?(?<who>.+?))?(?: ב-?ה?(?<via>$CHAT))?$SAYS""") {
            if (has("comes") || has("too") || has("who") || has("text")) Trigger.Message(person("who"), text("text"), chats(listOfNotNull(this["kind"], this["in"], this["via"]).joinToString(" ").lowercase())) else null
        }
        say("""(?<app>.+?) (?:שולחת|שולח|מקפיצה|מקפיץ|מציגה|מציג|שלחה|שלח)(?: לי)? (?:התראות|התראה|נוטיפיקציה)$SAYS""") { app(this["app"]!!)?.let { Trigger.Notification(listOf(it), contains = text("text")) } }
        say("""(?<who>.+?) (?:שולחת|שולח|שלחה|שלח|כותבת|כותב|כתבה|כתב|מסמסת|מסמס|סימסה|סימס)(?<me> לי| אליי?)?(?<what> (?:הודעה|הודעות|הודעת $CHAT|$CHAT))?(?: ב-?ה?(?<in>$CHAT))?$SAYS""") {
            if (has("me") || has("what") || has("in")) Trigger.Message(person("who"), text("text"), chats((this["what"] + " " + this["in"]).lowercase())) else null
        }
        say("""(?:$COMES )?(?:ה|איזו )?(?:התראות|התראה|נוטיפיקציה|נוטיפיקיישן)(?: חדשה?)?(?: $COMES)?(?: (?:מ|של |ב|מאת )-?(?<app>.+?))?$SAYS""") {
            val name = this["app"]?.takeIf { it !in listOf("כל אפליקציה", "אפליקציה", "אפליקציה כלשהי") }
            if (name == null) notice(null, text("text")) else app(name)?.let { Trigger.Notification(listOf(it), contains = text("text")) } ?: notice(name, text("text"))
        }

        say("""$COMES (?:ה|איזה )?קוד(?: (?:אימות|אבטחה|כניסה|חד פעמי))?(?: (?:ב-?ה?(?:הודעה|$SMS)))?""") { Trigger.Message(emptyList(), "קוד", listOf(known.textApp)) }

        // Battery and power
        say("""$BATTERY(?: של ה?$PHONE)?(?: (?:יורדת|ירדה|תרד|עולה|עלתה|מגיעה|הגיעה|עוברת|עברה|צונחת|נופלת|נמצאת|היא|על|בדיוק|כבר|אל))*(?: ?(?<way>מתחת ל|מתחת|פחות מ|נמוכה מ|מעל ל|מעל|יותר מ|גבוהה מ|את ה|ל|על|ב))? ?-?(?<n>$NUM)(?: ?(?:%|אחוזים|אחוז))?(?: סוללה)?""") {
            battery(number(this["n"]!!), when (this["way"]) {
                "מתחת ל", "מתחת", "פחות מ", "נמוכה מ" -> LevelCondition.FALLS_BELOW
                "מעל ל", "מעל", "יותר מ", "גבוהה מ", "את ה" -> LevelCondition.RISES_ABOVE
                // “עוברת 80”
                null -> if ("עובר" in whole || "עברה" in whole) LevelCondition.RISES_ABOVE else LevelCondition.EQUALS
                else -> LevelCondition.EQUALS
            })
        }
        say("""$BATTERY (?:כבר |כמעט |מאוד )?(?:חלשה|נמוכה|נגמרת|גמורה|ריקה|עומדת להיגמר)(?: לי)?|נגמרת (?:לי )?$BATTERY""") { Trigger.BatteryLevel(LevelCondition.FALLS_BELOW, 20) }
        say("""(?:$BATTERY|ה?$PHONE)(?: כבר| סוף סוף)? (?:מלאה|מלא|טעונה?(?: לגמרי| במלואה?)?|נטענה?(?: לגמרי| במלואה?| עד הסוף))|ה?טעינה (?:הושלמה|הסתיימה|נגמרה|מסתיימת)""") { Trigger.BatteryLevel(LevelCondition.EQUALS, 100) }
        say(state(SAVER)) { Trigger.LowPowerMode(isOn()) }
        val PLUG = """(?:מטען|טעינה|חשמל|שקע|משטח ה?טעינה)"""
        say("""$ME(?:מנתקים|מנתקת?|ניתקתי|מוציאה?|הוצאתי|שולפת?|שלפתי|מורידה?|$PARTS_FROM)(?: (?:את )?ה?(?:$PHONE|מטען|כבל))?(?: מ-?ה?$PLUG)?|ה?(?:מטען|כבל) $PARTS_FROM|ה?טעינה (?:מופסקת|נפסקת|הופסקה)|ניתוק ה?מטען""") { if (Regex("$PLUG|כבל").containsMatchIn(whole)) Trigger.Charger(false) else null }
        say("""$ME(?:מחברים|מחברת?|חיברתי|שמים|שמה?|שמתי|מכניסה?|הכנסתי|תוקעת?|מניחה?|$CONNECTS)(?: (?:את )?ה?(?:$PHONE|מטען|כבל))?(?: (?:ל|ב|על |אל )-?ה?$PLUG)?|(?:$ME|)(?:מתחילה? להיטען|נכנסת? לטעינה|נטענת?|בטעינה|במטען|מטעינה?(?: את ה$PHONE)?|מטעינים(?: את ה$PHONE)?)|ה?(?:מטען|כבל) $CONNECTS|חיבור ה?מטען|ה?טעינה (?:מתחילה|התחילה)""") {
            if (Regex("$PLUG|כבל|להיטען|נטען|מטעינ").containsMatchIn(whole)) Trigger.Charger(true) else null
        }

        // The phone
        say(state(PLANE)) { Trigger.AirplaneMode(isOn()) }
        say(state(DND)) { Trigger.Focus(isOn()) }
        say("""$ME(?:עושה|עשיתי|לוחצת? על|לחצתי על) ?(?:נודניק|סנוז|snooze)(?: (?:ל|ב|על |של )-?$ALARM)?|$ME(?:דוחה|דחיתי) (?:את )?$ALARM""") { Trigger.Alarm(AlarmEvent.SNOOZED) }
        say("""$ME(?:מכבה|כיביתי|מבטלת?|ביטלתי|סוגרת?|עוצרת?|עצרתי|מפסיקה?) (?:את )?$ALARM(?: בבוקר)?|$ALARM (?:נכבה|כבה|מפסיק(?: לצלצל)?|נעצר)""") { Trigger.Alarm(AlarmEvent.STOPPED) }
        say("""$ALARM (?:מצלצל|צלצל|פועל|מתחיל(?: לצלצל)?|נשמע|דופק|עובד)|(?:מצלצל|נשמע) $ALARM""") { Trigger.Alarm(AlarmEvent.GOES_OFF) }
        say("""$ME(?:הולכים|הולכת?|הלכתי|נכנסת?|נכנסתי|אלך|עולה) (?:לישון|לשינה|למיטה)|(?:מגיע ה?)?(?:ה?זמן|ה?שעת) ה?(?:שינה|לישון)(?: (?:מתחילה?|מגיעה?))?|$ME(?:נרדמת?|נרדמתי)""") { Trigger.Sleep(SleepPhase.BEDTIME) }
        say("""$ME(?:מתעוררת|מתעוררים|מתעורר|התעוררתי|קמתי|קמה|קם|אתעורר|אקום)(?: (?:מהמיטה|משינה|מהשינה|בבוקר))*""") { Trigger.Sleep(SleepPhase.WAKING_UP) }

        // Payments, sounds, tags and workouts
        val CARD = """(?:(?:עם|דרך|באמצעות) ?ה?-?|ב-?ה?)(?:גוגל ?(?:וולט|פיי|ווליט)|ארנק(?: של)?(?: ה?(?:גוגל|דיגיטלי))?|google (?:pay|wallet)|$PHONE|(?:כרטיס )?ה?אשראי|כרטיס)"""
        say("""$ME(?:משלמים|משלמת|משלם|שילמתי|אשלם|קונה|קניתי)(?: משהו| כסף)?(?: $CARD)?(?: (?:ב|אצל |ל)-?(?<shop>.+?))?(?: $CARD)?""") { Trigger.Transaction(text("shop")) }
        val HEAR = """(?:(?:ה?$PHONE |אני |הוא )?(?:שומעת?|שומעים|מזהה|שמע)|נשמעת|נשמע|נשמעים|יש) """
        // In the language of the phone or in English: both are looked for.
        fun sound(name: String, own: String, words: String, does: String) =
            say("""(?<hears>$HEAR)?(?:את )?ה?(?:$words)(?<does> ?(?:$does))?""") { if (has("hears") || has("does")) Trigger.SoundRecognition(listOf(name, own)) else null }
        sound("Baby", "תינוק", "תינוקת|תינוק|בכי(?: של תינוק)?|ילד", "בוכה|בוכים|מתחילה? לבכות|צורחת?")
        sound("Doorbell", "פעמון", "פעמון(?: של)?(?: [הב]?דלת)?|צלצול ב?ה?דלת|מישהו|אורח|דלת|אינטרקום", "מצלצלת?(?: ב(?:פעמון|דלת)(?: של ה?דלת| בדלת)?)?")
        say("""מצלצלים ב(?:דלת|פעמון(?: של ה?דלת)?)""") { Trigger.SoundRecognition(listOf("Doorbell", "פעמון")) }
        sound("Knocking", "דפיק", "דפיקה(?: (?:ב|על )ה?דלת)?|דפיקות(?: (?:ב|על )ה?דלת)?|מישהו", "(?:דופקת?|נוקשת?) (?:ב|על )ה?דלת")
        say("""(?:דופקים|נוקשים|דפקו)(?: לי)? (?:ב|על )ה?דלת|יש דפיק(?:ה|ות) (?:ב|על )ה?דלת""") { Trigger.SoundRecognition(listOf("Knocking", "דפיק")) }
        sound("Smoke alarm", "עשן", "גלאי ה?עשן|אזעקת ה?עשן|גלאי ה?אש", "מצפצפת?|צופרת?|מופעלת?|פועלת?|מצלצלת?")
        sound("Siren", "סירנה", "סירנות|סירנה|אזעקות|אזעקה|צבע אדום", "עולה|מופעלת|צופרת|מתחילה|נשמעת")
        sound("Dog", "כלב", "כלבה|כלב|נביחות|נביחה", "(?:שלי )?(?:נובחת|נובח)")
        sound("Cat", "חתול", "חתולה|חתול", "(?:שלי )?(?:מייללת|מיילל)")
        sound("Water", "מים", "מים(?: זורמים)?|ברז", "זורמים|פתוח|דולף")
        say("""$ME(?:מצמידה?|הצמדתי|סורקת?|סרקתי|נוגעת?|נגעתי|מקרבת?|מעבירה?)(?: (?:את )?ה?$PHONE)?(?: (?:ל|ב|על |את |מעל |אל )-?ה?| )(?:תגית|תג|מדבקת|מדבקה|כרטיס|nfc)(?: ה?-?nfc)?(?: (?:של )?(?<tag>.+?))?""") { Trigger.Nfc("", this["tag"].orEmpty()) }
        val SPORT = """(?:אימון ?)?ה?(?<type>ריצה|לרוץ|ג'וגינג|הליכה|ללכת|רכיבה|לרכוב|אופניים|טיול|שחייה|שחיה|לשחות|יוגה|חתירה|אימון|אימונים|להתאמן|פעילות|ספורט)(?: על אופניים| כושר| גופנית)?(?: שלי)?"""
        fun Found.sport(starts: Boolean): Trigger = Trigger.Workout(when (this["type"]) {
            "ריצה", "לרוץ", "ג'וגינג" -> listOf("RUNNING"); "הליכה", "ללכת" -> listOf("WALKING"); "רכיבה", "לרכוב", "אופניים" -> listOf("BIKING"); "טיול" -> listOf("HIKING")
            "שחייה", "שחיה", "לשחות" -> listOf("SWIMMING_POOL", "SWIMMING_OPEN_WATER"); "יוגה" -> listOf("YOGA"); "חתירה" -> listOf("ROWING_MACHINE"); else -> emptyList()
        }, starts)
        say("""(?:$ME(?:מתחילה?|מתחילים|התחלתי|יוצאת? ל|יצאתי ל|יוצאים ל)|(?:ה?תחילת|התחלת))(?: את| עם| כל)? ?(?:ב|ל)?ה?$SPORT""") { sport(true) }
        say("""(?:$ME(?:מסיימת?|מסיימים|סיימתי|גומרת?|גמרתי|מפסיקה?)|נגמרה?|הסתיימה?|מסתיימת?|סיום|סוף)(?: לי)?(?: את| עם| כל)? ?ל?ה?$SPORT""") { sport(false) }
        say("""ה?$SPORT (?:נגמרה?|נגמרת|הסתיימה?|מסתיימת?)""") { sport(false) }

        // The car, Wi-Fi and Bluetooth
        say("""ה?$AUTO (?:(?<on>$CONNECTS|$TURNS_ON|נפתח)|$PARTS_FROM|$TURNS_OFF|נסגר)|$ME(?<by>$CONNECTS) ל-?$AUTO|$ME$PARTS_FROM מ-?$AUTO""") { Trigger.AndroidAuto(isOn()) }
        say("""$ME(?:נכנסים|נכנסת?|נכנסתי|מתיישבת?|יושבת?|עולה|עליתי) (?:ל|ב|על |אל )-?ה?(?<car>.+?)""") { bare(this["car"]!!, known::device)?.takeIf { it in known.cars }?.let { Trigger.Bluetooth(listOf(it)) } }
        say("""$ME(?:נכנסים|נכנסת?|נכנסתי|מתיישבת?|יושבת?|עולה|עליתי) (?:ל|ב|על |אל )-?ה?$CAR|$ME(?:(?:מתחילה?|התחלתי) (?:לנהוג|לנסוע|נסיעה)|נוהגת?|נוסעת? ב(?:רכב|אוטו)|מניעה? (?:את )?ה?$CAR)|ה?$CAR (?:מתניע|נדלק|מופעל)""") { car(true) }
        say("""$ME(?:יוצאים|יוצאת?|יצאתי|יורדת?|ירדתי) מ-?ה?$CAR|$ME(?:חונה|חניתי|מחנה (?:את )?ה?$CAR|מכבה (?:את )?ה?$CAR|(?:מסיימת?|סיימתי|מפסיקה?) (?:לנהוג|את הנסיעה|נסיעה))|ה?$CAR (?:נכבה|כבה)""") { car(false) }
        val NET = """(?:ה?רשת(?: ה?(?:$WIFI|אלחוטית))?|ה?$WIFI)(?: (?:של )?ה?-?(?<name>.+?))?"""
        fun Found.wifi(joins: Boolean): Trigger = network(this["name"]?.takeIf { it !in listOf("בית", "ביתי", "אלחוטית") || known.network(it) != null }, joins)
        say("""(?:$ME(?:$CONNECTS|עולה|נכנסת?) (?:ל|אל |על )-?$NET|חיבור ל-?$NET""".substringBefore("|חיבור") + """|ה?$WIFI (?:$CONNECTS|נדלק|חוזר))""") { wifi(true) }
        say("""(?:$ME(?:$PARTS_FROM|יוצאת?) מ-?$NET|$ME(?:מאבדת?|אין(?: לי)?) (?:את )?ה?$WIFI|ה?$WIFI (?:$PARTS_FROM|נופל|נעלם))""") { wifi(false) }
        say("""$ME$CONNECTS ל-?(?<net>.+?)""") { known.exact(known.networks, this["net"]!!) { it }?.let { Trigger.WiFi(listOf(it), true) } }
        say("""$ME$PARTS_FROM מ-?(?<net>.+?)""") { known.exact(known.networks, this["net"]!!) { it }?.let { Trigger.WiFi(listOf(it), false) } }
        say("""$ME(?:שמה?|שמים|שמתי|מרכיבה?|מחברת?|מחברים|חיברתי|עונדת?|לובשת?|$CONNECTS)(?: לי)?(?: את)? ?ה?(?<name>$EARS)""") { device(this["name"], true) }
        say("""$ME(?:מורידה?|מורידים|הורדתי|מסירה?|מנתקת?|מנתקים|ניתקתי|מוציאה?|$PARTS_FROM)(?: לי)?(?: את)? ?ה?(?<name>$EARS)""") { device(this["name"], false) }
        fun Found.joined(on: Boolean): Trigger? {
            val name = this["name"] ?: this["own"]
            val same = name?.trim()?.replace(Regex("^ה-? ?"), "").orEmpty()
            val sureOfIt = Regex("$BLUE|$EARS|רמקול|מכשיר").containsMatchIn(whole.lowercase()) || Regex(CAR).matches(same) || name?.let { bare(it, known::device) } != null
            return if (sureOfIt) device(name, on) else unless(sure) { if (name != null && known.place(name) == null) device(name, on) else null }
        }
        say("""(?:$ME|ה?$BLUE )$CONNECTS(?: (?:ל|אל |עם |את )-?(?:ה?$BLUE(?: של)? ?)?(?<name>.+?)??)?(?: (?:ב|דרך ה?)-?$BLUE)?|חיבור ל-?(?<own>.+?)""") { joined(true) }
        say("""(?:$ME|ה?$BLUE )$PARTS_FROM(?: (?:מ|את )-?(?:ה?$BLUE(?: של)? ?)?(?<name>.+?)??)?(?: (?:ב|דרך ה?)-?$BLUE)?|ניתוק מ-?(?<own>.+?)""") { joined(false) }
        say("""(?<own>.+?) $CONNECTS(?: (?:ל|ב|דרך )-?ה?(?:$PHONE|$BLUE))?""") { joined(true) }
        say("""(?<own>.+?) $PARTS_FROM(?: (?:מ|ב)-?ה?(?:$PHONE|$BLUE))?""") { joined(false) }

        // Places this phone knows, before apps: “בית” sounds like “ביט”
        val HERE = """(?:מגיעים|מגיעה|מגיע|הגעתי|הגענו|אגיע|חוזרים|חוזרת|חוזר|חזרתי|אחזור|נכנסים|נכנסת|נכנס|נכנסתי|באה?|באתי|הגעה|חזרה|כניסה)"""
        val GONE = """(?:יוצאים|יוצאת|יוצא|יצאתי|יצאנו|אצא|עוזבים|עוזבת|עוזב|עזבתי|מתרחקת?|יציאה)"""
        say("""$ME$HERE(?: שוב| חזרה| בחזרה)?(?: (?:ל|אל |ב)-?| )(?<place>.+?)|$ME(?:(?:נמצאת?|נמצאים) )?ב-?(?<at>.+?)""") {
            val name = (this["place"] ?: this["at"])!!
            (bare(name, known::place) ?: where(name).takeIf { isPlace(it.name) })?.let { Trigger.Arrive(it) }
        }
        say("""$ME$GONE(?: שוב| החוצה)? (?:מ-?|את )(?<place>.+?)""") { bare(this["place"]!!, known::place)?.let { Trigger.Leave(it) } }
        say("""$ME$GONE(?: החוצה)?(?: ל(?:עבודה|יום עבודה|לימודים|בית הספר))?""") { Trigger.Leave(where("בית")) }

        // Apps: only those this phone has
        say("""$ME(?:(?:פותחים|פותחת?|פתחתי|מפעילה?|הפעלתי|מריצה?|אפתח) (?:את )?|(?:נכנסת?|נכנסתי|עוברת?) ל-?|(?:משתמשת?|גולשת?) ב-?)(?<app>.+?)|(?<own>.+?) (?:נפתחת|נפתחה|נפתח|פתוחה|פתוח|עולה)|פתיחת (?<name>.+?)""") {
            app((this["app"] ?: this["own"] ?: this["name"])!!)?.let { Trigger.App(listOf(it)) }
        }
        say("""$ME(?:(?:סוגרים|סוגרת?|סגרתי|אסגור|עוזבת?) (?:את )?|(?:יוצאת?|יצאתי) מ-?|(?:מסיימת?|סיימתי) (?:עם |להשתמש ב-?))(?<app>.+?)|(?<own>.+?) (?:נסגרת|נסגרה|נסגר)|סגירת (?<name>.+?)""") {
            app((this["app"] ?: this["own"] ?: this["name"])!!)?.let { Trigger.App(listOf(it), opened = false, closed = true) }
        }

        // Other places
        say("""$ME$HERE(?: שוב| חזרה| בחזרה)? (?:ל|אל )-?(?<place>.+?)|(?:אני|אנחנו) (?:(?:כבר|שוב) )?(?:(?:נמצאת?|נמצאים) )?(?:ב-?|ליד |אצל )(?<at>.+?)""") {
            val name = (this["place"] ?: this["at"])!!
            if (Regex("^(?:י|נו|ישון|שינה|מיטה)$R").containsMatchIn(name)) null else if (this["at"] != null) unless(sure) { Trigger.Arrive(where(name)) } else Trigger.Arrive(where(name))
        }
        say("""$ME$GONE (?:מ-?|את )(?<place>.+?)""") { Trigger.Leave(where(this["place"]!!)) }
    }

    // ---- What has to be true ----

    override val tests: List<Rule<Condition>> = buildList {
        fun say(words: String, make: Found.() -> Condition?) = add(rule("(?:(?:עדיין|כבר|עכשיו|כרגע|במקרה) )*(?:$words)", make))
        val NOT = """(?: (?:עדיין|כבר|עכשיו|כרגע|היום))*(?: (?:לא|אינו|אינה|אינם|אינן|אינני|איני))?(?: (?:עדיין|כבר|עכשיו|כרגע|נמצאת?))*"""
        fun Found.yes() = !Regex("(?<!נא )$L(?:לא|אינו|אינה|אינם|אינן|אינני|איני|אין|בלי)$R(?! להפריע)").containsMatchIn(whole)
        val ON = """(?<state>דלוקה?|פעילה?|מופעלת?|פועלת?|דולקת?|כבויה?|מכובה|מבוטלת?)"""
        fun Found.on() = !Regex("כבוי|מכובה|מבוטל").containsMatchIn(this["state"]!!) == yes()
        val I = """(?:אני|אנחנו|ה?$PHONE|הוא)"""

        say("""$BATTERY(?: (?:היא|עדיין|כבר|עכשיו))* (?<way>מתחת ל|מתחת|פחות מ|נמוכה מ|מעל ל|מעל|יותר מ|גבוהה מ|לפחות) ?-?(?<n>$NUM)(?: ?(?:%|אחוזים|אחוז))?""") {
            val n = number(this["n"]!!) ?: return@say null
            if (Regex("מעל|יותר|גבוה|לפחות").containsMatchIn(this["way"]!!)) Condition.BatteryAbove(n) else Condition.BatteryBelow(n)
        }
        say("""$BATTERY (?:חלשה|נמוכה|כמעט ריקה|כמעט נגמרת)""") { Condition.BatteryBelow(20) }
        say("""(?:$I)?$NOT ?(?:בטעינה|נטענת?|במטען|בהטענה|מטעינה?|מחוברת? ל(?:מטען|חשמל|טעינה))""") { Condition.Charging(yes()) }
        say("""$I?$NOT ?(?:מחוברת?|מחוברים|על|ב) ?(?:ל|ה)?-?(?:ה?רשת(?: ה?$WIFI)?|ה?$WIFI)(?: (?:של )?ה?-?(?<name>.+?))?|(?:יש|אין)(?: לי)? $WIFI""") {
            val name = this["name"]?.takeIf { it !in listOf("בית", "הבית") }
            if (name == null) Condition.InternetVia(if (yes()) Internet.WIFI else Internet.MOBILE) else if (yes()) Condition.WifiIs(known.network(name) ?: name) else null
        }
        say("""(?:אין(?: לי)?|$I בלי) (?:אינטרנט|קליטה|חיבור(?: לאינטרנט)?|רשת)""") { Condition.InternetVia(Internet.NONE) }
        say("""(?:השעה(?: היא| עכשיו)?|זה|עכשיו|כבר) (?<range>(?:בין|אחרי|לאחר|לפני|עד|מ) ?.+?)|(?<bare>(?:אחרי|לפני) .+?)""") {
            val text = this["range"] ?: this["bare"]!!
            windows.firstNotNullOfOrNull { rule -> rule.pattern.matcher(text).takeIf { it.matches() }?.let { m -> rule.make(Found(m, text, reader, sure)) } }?.let { Condition.TimeBetween(it) }
        }
        say("""(?:זה|עכשיו|כבר|היום|השעה)?$NOT ?(?:ב?ה?(?<part>בוקר|ערב|לילה|$NOON|אחרי ה$NOON)|(?<dark>חשוך|חושך)(?: בחוץ)?|(?<light>אור(?: בחוץ)?|יום))""") {
            val window = if (this["light"] != null) TimeWindow(7 * 60, 19 * 60) else if (this["dark"] != null) DayPart.NIGHT.window else part(this["part"]!!)!!.window
            Condition.TimeBetween(if (yes()) window else TimeWindow(window.toMinute, window.fromMinute))
        }
        say("""(?:היום|זה|עכשיו|היום זה)?$NOT ?(?:ב|ה)?-?(?<days>$LIST)""") { val days = dayNumbers(this["days"]!!); Condition.Weekday(if (yes()) days else (1..7).toSet() - days) }
        say("""$DND$NOT $ON""") { Condition.DndOn(on()) }
        say("""$SAVER$NOT $ON""") { Condition.BatterySaver(on()) }
        say("""$PLANE$NOT $ON""") { Condition.Airplane(on()) }
        say("""(?:ה?מצב )?ה?(?:כהה|לילה|חשוך)$NOT $ON""") { Condition.DarkMode(on()) }
        say("""ה?$EARS(?: שלי)?$NOT (?:מחוברות|מחוברת|מחובר|באוזניים|עליי?)|$I$NOT (?:עם|בלי) ה?$EARS|(?:יש|אין)(?: לי)? (?:ה?$EARS)(?: (?:מחוברות|באוזניים))?|$I$NOT (?:מחוברת? ל|שמה? )ה?$EARS|(?:עם|בלי) ה?$EARS""") { Condition.Headphones(yes()) }
        say("""ה?(?:$PHONE|צלצול)$NOT (?:על |ב)?(?:ה?מצב )?ה?(?<mode>שקטה?|השתקה|מושתק|סיילנט|רטט|ויברציה|צלצול|רגיל)""") { ringer(this["mode"]!!)?.takeIf { yes() }?.let { Condition.Ringer(it) } }
        say("""(?:ה?$VOLUME|ה?עוצמה|עוצמת ה?(?:קול|מדיה))(?: היא| הוא)? (?<way>מעל ל|מעל|יותר מ|גבוהה? מ|מתחת ל|מתחת|פחות מ|נמוכה? מ) ?-?(?<n>$NUM)(?: ?(?:%|אחוזים|אחוז))?""") {
            Condition.Volume(Regex("מעל|יותר|גבוה").containsMatchIn(this["way"]!!), number(this["n"]!!) ?: return@say null)
        }
        say("""$NOT ?(?:מתנגנת|מתנגן|מנגנת|יש|אין|מושמעת)(?: עכשיו| עדיין| ברקע)? $MUSIC(?: (?:מתנגנת|ברקע))?|$MUSIC$NOT (?:מתנגנת|מתנגן|פועלת|מנגנת|דולקת)|אני$NOT (?:שומעת?|מאזינה? ל) ?$MUSIC""") { Condition.MusicPlaying(yes()) }
        say("""אני$NOT (?:בשיחה|בטלפון|מדברת? בטלפון|באמצע שיחה)(?: טלפון| בטלפון)?""") { Condition.OnCall(yes()) }
        say("""ה?(?:$PHONE|מסך)$NOT (?<state>נעול|פתוח|כבוי)""") { Condition.Locked((this["state"] != "פתוח") == yes()) }
        say("""$I$NOT מחוברת? ל-?(?:ה?$BLUE(?: של)? ?)?(?<to>.+?)|(?<own>.+?)$NOT (?:מחוברת?|מחוברות)""") {
            val device = bare((this["to"] ?: this["own"])!!, known::device)
            if (device == null && sure) null else Condition.BluetoothConnected(device, yes())
        }
        say("""$I$NOT (?:נמצאת? )?(?:ב|ליד |קרוב ל|על יד )-?(?<place>.+?)""") { bare(this["place"]!!, known::place)?.let { Condition.AtPlace(it, yes()) } ?: unless(sure && !isPlace(plain(this["place"]!!))) { Condition.AtPlace(where(this["place"]!!), yes()) } }
        say("""(?<app>.+?)$NOT (?:פתוחה?|פועלת?|על המסך|מוצגת?)|$I$NOT (?:ב|משתמשת? ב)-?(?<used>.+?)""") { app((this["app"] ?: this["used"])!!)?.let { Condition.AppInFront(it, yes()) } }
    }

    // ---- Steps ----

    private const val VOLUME = """(?:וו?ליו?ם|volume)"""
    private const val MUSIC = """ה?(?:מוזיקה|מוסיקה|מוזיקת רקע|שירים|שיר|פודקאסטים|פודקאסט|פלייליסט|מדיה|נגינה|רדיו)"""
    private const val STREAM = """(?:מדיה|מוזיקה|מוסיקה|קול|סאונד|שמע|סרטונים|צלצולים|צלצול|רינגטון|שיחות|התראות|הודעות|שעון(?: ה?מעורר)?|מעורר|מערכת|טלפון)"""
    /** “for me”, “me”, “us” after the word that says what to do */
    private const val ME2 = """(?: (?:לי|לנו|אותי|אותנו))?"""
    private const val IT = """(?:את )?ה?"""

    private fun stream(said: String?): VolumeStream = when {
        said == null -> VolumeStream.MEDIA
        Regex("צלצול|רינגטון|שיחות").containsMatchIn(said) -> VolumeStream.RING
        Regex("התראות|הודעות").containsMatchIn(said) -> VolumeStream.NOTIFICATION
        Regex("שעון|מעורר").containsMatchIn(said) -> VolumeStream.ALARM
        else -> VolumeStream.MEDIA
    }

    /** “ל-50 אחוז”, “למקסימום”, “על 30”, “קצת” */
    private fun Found.level(said: String): Int? {
        val text = said.lowercase().replace(Regex(""" ?(?:%|אחוזים|אחוז)$"""), "").replace(Regex("""^(?:על |עד |ב-|ל-|ל |ב |-)*"""), "").trim()
        for (word in listOf(text, text.removePrefix("ל"), text.removePrefix("ב"))) {
            number(word)?.let { return it.takeIf { it in 0..100 } }
            when {
                Regex("(?:ה?מקסימום|מקס|(?:הכי )?(?:חזק|גבוה|בהיר|חזקה|גבוהה)(?: שאפשר)?|פול|מלא|מלאה|ה?סוף)").matches(word) -> return 100
                Regex("(?:ה?מינימום|אפס|(?:הכי )?(?:נמוך|חלש|חשוך|נמוכה|חלשה)(?: שאפשר)?)").matches(word) -> return 0
                Regex("(?:חצי|אמצע|ה?בינוני(?:ת)?|50-50)").matches(word) -> return 50
                word == "רבע" -> return 25
                word == "שלושה רבעים" -> return 75
            }
        }
        return null
    }

    private fun ringer(said: String): RingerMode? = when {
        Regex("שקט|השתק|מושתק|סיי?לנ|silent").containsMatchIn(said.lowercase()) -> RingerMode.SILENT
        Regex("רטט|ויברצי|רטיט|vibrat").containsMatchIn(said.lowercase()) -> RingerMode.VIBRATE
        Regex("רגיל|נורמלי|צלצול|קול").containsMatchIn(said) -> RingerMode.NORMAL
        else -> null
    }

    private val switches = listOf(
        """ה?$WIFI|ה?אינטרנט ה?אלחוטי""" to Switch.WIFI, """ה?$BLUE""" to Switch.BLUETOOTH,
        """ה?נתונים(?: ה?(?:סלולריים|סלולרים|ניידים))?|ה?אינטרנט(?: ה?(?:סלולרי|נייד))?|ה?דאטה|ה?גלישה(?: ה?סלולרית)?|ה?רשת ה?סלולרית""" to Switch.DATA,
        PLANE to Switch.AIRPLANE, DND to Switch.DND, """ה?פנס(?: של ה?$PHONE)?|ה?פלאש|ה?אור של ה?$PHONE""" to Switch.FLASHLIGHT,
        """ה?צלילים|ה?צליל|ה?צלצולים|ה?צלצול|ה?קול""" to Switch.SOUND,
    ).map { (words, what) -> Regex(words) to what }
    private fun Found.switch(said: String): Switch? = switches.firstOrNull { it.first.matches(said.lowercase()) }?.second ?: Switch.FLASHLIGHT.takeIf { Regex("ה?אור").matches(said) && !known.homeAssistant }

    override val steps: List<Rule<List<Action>>> = buildList {
        fun say(words: String, make: Found.() -> List<Action>?) = add(rule(words, make))
        fun one(words: String, make: Found.() -> Action?) = say(words) { make()?.let(::listOf) }
        val MODE = """(?<mode>שקטה?|השתקה|סיי?לנט|סיי?לנס|רטט|ויברציה|רטיטה|צלצול רגיל|רגיל|נורמלי|צלצול|silent|vibrate)"""

        one("""$wait(?: עוד| ל?משך| ל-?)? ?(?<long>$LONG)|(?:אחרי|לאחר|בעוד|תוך|כעבור) (?<then>$LONG)""") { Action.Wait((seconds((this["long"] ?: this["then"])!!) ?: return@one null).coerceAtMost(3600)) }

        // Sound
        one("""$mute$ME2 $IT(?:$MUSIC|מדיה|$VOLUME|סאונד|שמע|סרטון)|$off$ME2 $IT(?:$VOLUME|סאונד)""") { Action.SetVolume(VolumeStream.MEDIA, 0) }
        fun Found.much(how: String?): Int? = how?.let { level(it) } ?: if (how != null && !Regex("(?:קצת|טיפה|מעט|עוד|הרבה|ממש|עוד קצת|קצת יותר|יותר)").matches(how)) null
            else if (Regex("^(?:$raise)$R|חזק|גבוה").containsMatchIn(whole)) about(80) else if (Regex("^(?:$lower|$dim)$R|חלש|נמוך").containsMatchIn(whole)) about(20) else null
        one("""(?:(?:$raise|$lower|$set|$bring|$on)$ME2 )?$IT(?:$VOLUME|עוצמת ה?(?<of>$STREAM)|עוצמה)(?: (?:של )?ה?(?<stream>$STREAM))?(?: (?:יעלה|תעלה|ירד|תרד|יהיה|תהיה))?(?: (?<how>.+))?""") {
            Action.SetVolume(stream(this["of"] ?: this["stream"]), much(this["how"]) ?: return@one null)
        }
        one("""(?:$raise|$lower|$set$ME2(?! (?:את )?$ALARM))$ME2 $IT(?<stream>$STREAM)(?: (?<how>.+))?""") { Action.SetVolume(stream(this["stream"]), much(this["how"]) ?: return@one null) }
        one("""(?:$raise|${any(causing("נמיך"), causing("חליש"))})$ME2(?: (?<how>קצת|טיפה|מעט|עוד|עוד קצת|הרבה))?""") { Action.SetVolume(VolumeStream.MEDIA, much(this["how"]) ?: return@one null) }
        one("""(?:$off|$release)$ME2(?: את ה?$PHONE)? (?:את |מ-?(?=ה|מצב))?(?:ה?מצב )?ה?-?(?:שקטה?|השתקה|סיי?לנט|רטט|ויברציה)|(?:$set|$bring)$ME2(?: אותו)?(?: את)?(?: ה?(?:$PHONE|צלצול))? ?(?:ל|על |את |ה)?-?ה?(?:מצב )?ה?(?:צלצול רגיל|צלצול|רגיל|מצב רגיל|קול)|(?:$bring|$on)$ME2 (?:את )?ה?(?:צלצול|קול)(?: ה?רגיל)?""") { Action.SetRinger(RingerMode.NORMAL) }
        one("""(?:$set|$bring|$on)$ME2(?: אותו)?(?: את)?(?: ה?(?:$PHONE|צלצול))? ?(?:ל|על |ב|את )?-?ה?(?:מצב )?ה?$MODE(?: בלבד)?""") { Action.SetRinger(ringer(this["mode"]!!) ?: return@one null) }
        one("""$mute$ME2(?: $IT(?:$PHONE|צלצול|צלצולים|שיחות|הכל))?|(?:ה?$PHONE )?(?:על |ל|ב)?-?(?:מצב )?(?:שקט|סיי?לנט|silent)""") { Action.SetRinger(RingerMode.SILENT) }
        one("""(?:ה?$PHONE )?(?:על |ל|ב)?-?(?:מצב )?(?:רטט|ויברציה|vibrate)""") { Action.SetRinger(RingerMode.VIBRATE) }
        one("""$buzz$ME2(?: $IT$PHONE)?(?: (?:פעם אחת|פעם|פעמיים|קצת|לרגע|חזק))?(?: ל-?$LONG)?""") { Action.Vibrate() }

        // Music
        say("""(?:$play|$on|$set)$ME2 (?:את )?(?:קצת )?$MUSIC (?:ב|על |עם )-?ה?(?:$VOLUME|עוצמה)(?: של)? (?<how>.+)""") { listOf(Action.SetVolume(VolumeStream.MEDIA, level(this["how"]!!) ?: return@say null), Action.Media(MediaCommand.PLAY)) }
        val PLAYS = """(?:$play|$on|$set|$goOn|$open)"""
        say("""(?:$play|$on|$set|$goOn)$ME2(?: (?:את )?$MUSIC)? ?(?:ב|דרך |עם |מ)-?(?<app>.+?)|$goOn$ME2 (?:לנגן|להשמיע) ?(?:$MUSIC )?ב-?(?<too>.+?)""") {
            if (!Regex("$MUSIC|$play|לנגן|להשמיע").containsMatchIn(whole.substringBefore((this["app"] ?: this["too"])!!))) null else app((this["app"] ?: this["too"])!!)?.let { playIn(it) }
        }
        one("""$PLAYS$ME2 (?:את )?(?:קצת |איזה )?$MUSIC(?: מחדש| שוב| הלאה)?|$goOn$ME2 (?:לנגן|להשמיע|לשיר)(?: (?:את )?$MUSIC)?|$play$ME2|(?:פליי|play)""") { Action.Media(MediaCommand.PLAY) }
        one("""(?:$stop|$off|$close)$ME2 (?:את )?(?:$MUSIC|ניגון|סרטון|סרט)|$stop(?: (?:אותה|אותו|אותם|הכל|את הכל|לנגן|את זה))?""") { Action.Media(MediaCommand.PAUSE) }
        one("""(?:(?:$skip|$set|$play)$ME2 ?(?:ל|את |אל )?)?ה?(?:שיר|רצועה|פרק|סרטון) ה?בא[ה]?|$skip(?: $IT(?:שיר|רצועה))?|תעבירי? שיר""") { Action.Media(MediaCommand.NEXT) }
        one("""(?:(?:$bring|$skip|$set|$play|תחזרי?|תחזור|חזור|חזרי)$ME2 ?(?:ל|את |אל )?)?ה?(?:שיר|רצועה|פרק) ה?(?:קודם|קודמת|אחרון)""") { Action.Media(MediaCommand.PREVIOUS) }

        // On and off
        say("""$on$ME2 (?:(?:את|ל-?(?!א )|על) ?)?(?<what>.+)|(?:$set|$bring)$ME2(?: את ה?$PHONE)? ?(?:(?:ל(?!א )|על |ב|את )-?)?(?<mode>.+)""") {
            val what = switch((this["what"] ?: this["mode"])!!)
            if (this["mode"] != null && what !in listOf(Switch.AIRPLANE, Switch.DND, Switch.FLASHLIGHT)) null else what?.let { listOf(it.turn(true)) }
        }
        say("""(?:$off|$close|$stop|$release)$ME2(?: את ה?$PHONE)? (?:את |מ-?(?=ה|מצב))?(?<what>.+)""") {
            // “תדליק את הפנס לשתי דקות ואז תכבה אותו”: the first already did that.
            if (this["what"] in listOf("אותו", "אותה", "אותם")) turnIt(false) else switch(this["what"]!!)?.let { listOf(it.turn(false)) }
        }
        say(off) { turnIt(false) }
        // “הפנס יידלק”, “יופעל וויי פיי”
        say("""(?<own>.+?) (?:יופעלו?|תופעל|יי?דלק|תי?דלק)|(?:יופעל|תופעל) (?<what>.+)""") { switch((this["own"] ?: this["what"])!!)?.let { listOf(it.turn(true)) } }
        say("""(?<own>.+?) (?:יי?כבה|תי?כבה|יושבת|תושבת|יבוטל|תבוטל)|(?:יבוטל|תבוטל|יושבת|תושבת) (?<what>.+)""") { switch((this["own"] ?: this["what"])!!)?.let { listOf(it.turn(false)) } }

        one("""(?:על |ל-?|ב)?(?:$DND|$PLANE)""") { switch(whole.replace(Regex("^(?:על |ל-?(?!א)|ב)"), ""))?.turn(true) }

        // The screen
        val BRIGHT = """(?:בהירות(?: ה?מסך| של ה?מסך)?|תאורת ה?מסך)"""
        one("""(?:(?:$raise|$lower|$dim|$set|$bring)$ME2 )?$IT$BRIGHT(?: (?:יעלה|תעלה|ירד|תרד|יהיה|תהיה))?(?: (?<how>.+))?""") { Action.Brightness(much(this["how"]) ?: return@one null) }
        one("""(?:$dim|$lower)$ME2 ${IT}מסך(?: (?<how>.+))?""") { Action.Brightness(this["how"]?.let { level(it) ?: return@one null } ?: about(20)) }
        one("""(?:תבהירי?|הבהר|להבהיר)$ME2 ${IT}מסך(?: (?<how>.+))?""") { Action.Brightness(this["how"]?.let { level(it) ?: return@one null } ?: about(80)) }
        one("""$lock$ME2(?: $IT(?:$PHONE|מסך))?|$off$ME2 ${IT}מסך""") { Action.LockScreen }
        one("""(?:(?:$set|$shoot|קחי?|תיקחי?)$ME2 )?(?:צילום|צילומי|תצלום|תמונת) ?(?:של )?ה?מסך|$shoot$ME2 ${IT}מסך|(?:(?:$set|$shoot|קחי?)$ME2 )?(?:סקרי[ין]?ן? ?שוט|screen ?shot)""") { Action.TakeScreenshot }

        // What came in
        val TELL = """(?:$say|$read|$notify|$show|$set)(?: לי| לנו)?(?: בקול(?: רם)?)?(?: את)?"""
        val THAT = """(?:אותו|אותה|אותם|אותן|את זה|זה|(?:את )?ה?(?:תוכן )?(?:של )?ה?(?:הודעה|הודעות|מייל|אימייל|מסרון|סמס|וואטסאפ|התראה|תוכן|טקסט|נושא)(?: ה?(?:זאת|הזאת|הזו|חדשה|המלאה))?|מה (?:שכתוב|כתוב|כתבו|כתבה|כתב|נכתב|נאמר)(?: (?:שם|בה|בו|לי|בהודעה|במייל))?)"""
        one("""$play(?: לי| לנו)? $THAT(?: לי| לנו)?""") { if (trigger is Trigger.Message || trigger is Trigger.Email || trigger is Trigger.Notification) Action.Speak(whatCame()) else null }
        one("""(?:$say|$read)(?: לי| לנו)?(?: בקול(?: רם)?)? $THAT(?: לי| לנו)?(?: בקול(?: רם)?)?|$read(?: לי| לנו)?(?: בקול(?: רם)?)?""") { Action.Speak(whatCame()) }
        one("""$TELL (?:מי (?:זה|השולחת?|שולחת?|שלחה?|כתבה?|כותבת?|כתב|סימסה?)(?: (?:אותה|אותו|לי|את זה|את ה?הודעה|ה?הודעה))*|ממי (?:זה|זו|היא|הוא|ה?הודעה|ה?מייל|קיבלתי(?: הודעה)?)(?: הגיעה?| נשלחה?| באה?)?|(?:את )?שם ה?שולחת?)""") { Action.Speak(whoCame()) }
        one("""$TELL (?:מה )?ה?שעה(?: עכשיו| כרגע)?""") { Action.Speak("השעה ${Detail.TIME.mark}.") }
        one("""$TELL (?:(?:מה )?ה?תאריך(?: של)?(?: ה?יום)?|איזה (?:יום|תאריך)(?: ה?יום)?|מה ה?יום)""") { Action.Speak("היום ${Detail.DATE.mark}.") }
        one("""$TELL (?:כמה (?:אחוזי ?)?(?:אחוזים|אחוז|סוללה|בטרי?יה)(?: (?:יש|נשארה?|נותרה?|נשארו|נותרו|לי|בסוללה|לטלפון|סוללה))*|(?:מה )?$BATTERY)""") { Action.Speak("הסוללה ב-${Detail.BATTERY.mark}.") }
        one("""$copy(?: לי)? (?:אותה|אותו|(?:את )?ה?(?:הודעה|קוד|מסרון|סמס|תוכן|טקסט|מייל|התראה|וואטסאפ)(?: ה?(?:זאת|הזאת|אימות))?)(?: ללוח)?""") { copyWhatCame() }

        // Where I am
        val VIA = """(?: (?:ב|דרך |באמצעות )-?ה?(?<via>$CHAT|הודעה))?"""
        one("""$send(?: ל-?(?<one>[\p{L}\d+-]+(?: שלי)?))? (?:את )?ה?מיקום(?: ה?נוכחי| ה?מדויק)?(?: שלי)?$VIA(?: ל-?(?<who>[\p{L}\d+-]+(?: שלי)?))?(?: (?:ב|דרך |באמצעות )-?ה?(?<how>$CHAT|הודעה))?""") {
            val via = (this["via"] ?: this["how"]).orEmpty().lowercase()
            location((this["one"] ?: this["who"])?.takeIf { it != "י" }, if (Regex(WA).containsMatchIn(via)) SendVia.WHATSAPP else if (Regex(TG).containsMatchIn(via)) SendVia.TELEGRAM else SendVia.SMS)
        }

        // Alarms and timers
        one("""(?:(?:$set|$on|תוסיפי?|הוסף)$ME2 )?(?:את )?$ALARM(?: ל?מחר)?(?: בבוקר)?(?: (?:ל|ב|על )-? ?(?:ה?שעה )?-?| )(?<at>$TIME)(?: מחר)?|$wake$ME2(?: מחר)?(?: בבוקר)? (?:ב|ל)-? ?(?:שעה )?-?(?<up>$TIME)(?: מחר)?""") {
            val at = time((this["at"] ?: this["up"])!!)?.let { (moment, part) -> moment.early(part) } ?: return@one null
            Action.SetAlarm(at.hour, at.minute)
        }
        one("""(?:(?:$set|$on|תוסיפי?|הוסף)$ME2 )?(?:את )?ה?(?:טיימר|קוצב זמן|ספירה לאחור)(?: ?(?:של |ל-?|על |למשך |ב-?))? ?(?<long>$LONG)|(?:תספרי?|תספור|ספור)$ME2 (?<count>$LONG)""") { Action.StartTimer(seconds((this["long"] ?: this["count"])!!) ?: return@one null) }
        one("""(?:(?:$set|$on)$ME2 )?ה?טיימר""") { note(t("You didn't say how long, so it is 5 minutes.")); Action.StartTimer() }

        // Camera and microphone
        one("""(?:(?:$shoot|$set|קחי?|תיקחי?)$ME2 )?(?:סלפי|תמונת סלפי)|$shoot$ME2(?: (?:את )?ה?(?:תמונות|תמונה|צילום|זה))?(?: (?:ב|עם |מ)-?ה?(?<cam>(?:מצלמה|מצלמת) ה?(?:קדמית|אחורית|ראשית|סלפי)|שתי ה?מצלמות|קדמית|אחורית))?|(?:$set|קחי?|תיקחי?)$ME2 תמונה(?: ב-?ה?(?<with>מצלמה ה?(?:קדמית|אחורית|ראשית)))?""") {
            val said = whole
            val front = "קדמית" in said || "סלפי" in said
            val back = "אחורית" in said || "ראשית" in said
            if ("שתי" in said || front == back) Action.CapturePhoto() else Action.CapturePhoto(front, back)
        }
        one("""(?:$record|(?:$set|$run)$ME2 הקלטה)$ME2(?: (?:את )?ה?(?:קול|אודיו|סאונד|שמע|הקלטת קול|הקלטה|מה שאני אומרת?|סביבה))?(?: ?(?:במשך |למשך |של |ל-?)?(?<long>$LONG))?""") { Action.RecordAudio(this["long"]?.let { seconds(it) }?.coerceIn(3, 60) ?: 10) }

        // The web and the way
        val URL = """(?:https?://)?[\p{L}\d-]+(?:\.[\p{L}\d-]+)+(?:[/?#]\S*)?"""
        one("""(?:$open|$show|$set|$on|כנסי?|תיכנסי?|תכנסי?)$ME2 ?(?:את |ל)?(?:ה?(?:אתר|דף|כתובת|קישור|לינק) )?(?:של )?(?:\p{L}+ )?(?<url>$URL)""") { Action.OpenUrl(this["url"]!!.let { if ("://" in it) it else "https://$it" }) }
        one("""$look$ME2(?: את)? ?(?:ב-?(?:יוטיוב|youtube) (?<tube>.+)|(?<tubes>.+) ב-?(?:יוטיוב|youtube))""") { searchYouTube((this["tube"] ?: this["tubes"])!!) }
        one("""$look$ME2(?: ב-?(?:אינטרנט|גוגל|רשת|google|נט))?(?: את)? (?<q>.+?)(?: ב-?(?:אינטרנט|גוגל|google))?""") { search(this["q"]!!) }
        one("""$steer$ME2 (?:(?:ל|אל )-?)?(?<to>.+?)(?: (?:ב|עם |דרך |באמצעות )-?(?<app>וו?יי?ז|waze|ה?גוגל מפות|מפות גוגל|מפות|google maps|גוגל מאפס))?""") {
            val place = this["to"]!!
            if (Regex("^(?:את|לי)$R").containsMatchIn(place)) null else navigate(place, this["app"]?.lowercase()?.let { Regex("וו?יי?ז|waze").matches(it) } == true)
        }

        // Messages
        val SPEECH = """(?:ש-?(?=(?:אני|אנחנו|אתה|את|הוא|היא|הם|יש|אין|צריכה?|זה|זאת|לא|כבר|עוד|מחר|היום|הגיע|הגעתי|אפשר|נגמרה?|הכל|ה\p{L}+)$R))?"""
        val NAME = """(?!(?:י|נו|ך)$R)[\p{L}'-]+(?: שלי)?|\+?\d[\d -]{4,}\d"""
        val TEXTS = """(?:הודעת (?:טקסט|$SMS)|$SMS|הודעה)"""
        one("""$answer(?: (?:לו|לה|להם|לי|אוטומטית|בחזרה|חזרה|על ה?הודעה|להודעה|למסרון|לסמס|לוואטסאפ|לשולח|בהודעה|עם|:))*:? $SPEECH(?<text>.+)|(?:$send|$bring)(?: לו| לה| להם)? (?:תשובה|הודעה חזרה|הודעה בחזרה)(?: (?:אוטומטית|עם|שאומרת))*:? $SPEECH(?<reply>.+)""") {
            Action.Reply(words(if (has("text")) "text" else "reply"))
        }
        one("""$answer(?: (?:לו|לה|להם|אוטומטית|להודעה))*""") { open = true; Action.Reply() }
        one("""$send ל-?(?<who>$NAME) $TEXTS(?: (?:שאומרת|שכתוב בה|עם ה?טקסט|עם))?:? $SPEECH(?<text>.+)|$send $TEXTS ל-?(?<whom>$NAME)(?: (?:שאומרת|שכתוב בה|עם ה?טקסט|עם))?:? $SPEECH(?<words>.+)|$send ל-?(?<one>$NAME):? (?=ש|[${Reader.QUOTES}])$SPEECH(?<said>.+)|(?:תסמסי?|סמסי?|לסמס) ל-?(?<to>$NAME):? $SPEECH(?<sms>.+)""") {
            sms((this["who"] ?: this["whom"] ?: this["one"] ?: this["to"])!!, words(listOf("text", "words", "said", "sms").first { has(it) }))
        }
        one("""$send(?: ל-?(?<who>$NAME))? $TEXTS(?: ל-?(?<whom>$NAME))?|(?:תסמסי?|סמסי?|לסמס) ל-?(?<to>$NAME)""") { open = true; sms(this["who"] ?: this["whom"] ?: this["to"], "") }

        // Said and shown
        one("""$remind(?: לי| לנו)? (?:על |$SPEECH)?(?<text>.+)|(?:(?:$set|$show|$send|תוסיפי?|הוסף)$ME2 )?ה?תזכורת(?: (?:על |ש-?))?:? ?(?<what>.+)""") {
            Action.ShowNotification(words(if (has("text")) "text" else "what")).also { listing = it.title.startsWith("ל") }
        }
        one("""(?:$show|$send|$set)$ME2 (?:את )?ה?(?:התראה|הודעה|פופ-?אפ|פתק|נוטיפיקציה)(?: (?:על ה?מסך|למסך))?(?: (?:שאומרת|שכתוב בה|עם ה?(?:טקסט|מילים)|עם|על))?:? $SPEECH(?<text>.+)|ה?התראה(?: (?:שאומרת|עם|על))?:? (?<note>.+)""") { Action.ShowNotification(words(if (has("text")) "text" else "note")) }
        one("""(?:$show|$send|$set)$ME2 (?:התראה|הודעה|תזכורת|נוטיפיקציה)|(?:$notify|$remind|$say)(?: לי| אותי| לנו)?""") { open = true; Action.ShowNotification(cause) }
        one("""$notify(?: לי| אותי| לנו)?(?: (?:על|כי|בהתראה))?:? $SPEECH(?<text>.+)""") { Action.ShowNotification(words("text")) }
        one("""(?:$say|$read)(?: לי| לנו| להם)?(?: בקול(?: רם)?)?(?: את ה(?:מילים|משפט|טקסט))?:? $SPEECH(?<text>.+?)(?: בקול(?: רם)?)?""") { Action.Speak(words("text")) }
        one("""$copy(?: לי)?(?: את)? (?<text>.+?)(?: ללוח)?""") { Action.CopyToClipboard(words("text")) }

        // Apps and shortcuts, by the names they have here
        one("""(?:$run|$open|$on|$set|יופעל|תופעל)$ME2 (?:את )?ה?(?:קיצור(?: ה?דרך)?|אוטומציה|אוטומציית|שגרה|שגרת)(?: של| ה?נקראת?| בשם)? (?<name>.+?)|(?:$run$ME2|יופעל) (?:את )?(?<own>.+?)""") {
            val name = (this["name"] ?: this["own"])!!
            (if (this["name"] != null) bare(name, known::shortcut) else known.exact(known.shortcuts, name) { it.title })?.let { Action.RunAutomation(it.id, it.title) }
        }
        one("""$close(?: לי)? (?:את )?(?<app>.+?)|(?:צאי?|תצאי?) מ-?(?<from>.+?)|(?<own>.+?) (?:ייסגר|תיסגר|יסגר|תסגר)""") {
            val name = (this["app"] ?: this["from"] ?: this["own"])!!
            val app = if (name in listOf("אותו", "אותה", "את זה")) (trigger as? Trigger.App)?.apps?.singleOrNull() else app(name)
            app?.let { Action.ForceStop(it) }
        }
        one("""(?<app>.{2,}?)(?: (?:ייפתח|תיפתח|יפתח))?""") { known.exact(known.apps, this["app"]!!) { it.name }?.let { weak = true; Action.OpenApp(it) } }
        val opens = Regex("^$open")
        one("""(?:$open|$on|$show|כנסי?|תיכנסי?|תכנסי?|להיכנס|עברי?|תעברי?)$ME2 (?:את |ל-?)?(?<app>.+?)|(?<own>.+?) (?:ייפתח|תיפתח|יפתח)""") {
            val name = (this["app"] ?: this["own"])!!
            app(name)?.let { Action.OpenApp(it) } ?: if (opens.containsMatchIn(whole)) appOr(name)?.let { Action.OpenApp(it) } else null
        }
    }

    override val lasting = rule("""(?<what>.+?) (?:למשך |במשך |לזמן של |ל-?)(?<long>$LONG)""") { this["what"]!! to (seconds(this["long"]!!)?.takeIf { it <= 3600 } ?: return@rule null) }
    override val names = listOf(
        rule<String>("""[\s,.;]*ו?(?:תקראי?|קראי?|תקרא|קרא) (?:לו|לזה|לקיצור(?: ה?זה)?|לאוטומציה(?: ה?זאת)?) (?<name>[${Reader.QUOTES}](?![^\s,.])|.+?)(?=$|(?<=[${Reader.QUOTES}])|[,.\n]| (?:ב?כל (?:יום|בוקר|ערב|לילה|פעם)|בכל|כש|כאשר|ברגע ש|אם|בשעה|ב-?\d))""") { this["name"] },
        rule<String>("""^(?:$FILL)?קיצור (?:בשם|שנקרא) (?<name>.+?)(?:,| (?=ש|כש|ו))""") { this["name"] },
    )

    private val THEN = """(?:ו?אז|ו?אחר כך|ו?אחרי זה|ו?אחרי כן|ו?לאחר מכן|ו?גם|ו?בסוף|ו?לבסוף|ו?בנוסף|ואחרי(?! $LONG))"""
    /** Words that begin with the letter that is also the “and” */
    private const val WHOLE = """ו|ידאו|יטמי|יברצי|יזה|ילון|ילה|עד |עדה|תיק|רוד|רד$R|דאי|תודה|דוי"""
    override val between: Pattern = Pattern.compile(
        """[\s,.]+(?:(?:אה )?לא,? (?:סליחה|רגע|בעצם|התכוונתי)|בעצם|סליחה|התכוונתי|טעות)[\s,.]+(?:ל(?=$order))?|\s*(?:[\n;]|,|[.?!:](?=\s|$))\s*(?:$THEN\s+)*(?:ו-?(?=$order|$infinitive))?|\s+$THEN\s+(?:ו(?=$order))?|\s+(?:(?<and>ו)(?=ל(?!א ))|ו-?(?!$WHOLE|רבע$R|חצי$R|$NUM)(?=[\p{L}\p{N}]))""",
    )
}
