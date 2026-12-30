package com.tuvin.pixelautomations.voice

import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.model.AlarmEvent
import com.tuvin.pixelautomations.model.AppRef
import com.tuvin.pixelautomations.model.Apps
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
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.model.Turn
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
    private fun final(words: String) =
        words.replace(Regex("""(\p{L}+)([כמנפצ])([תה])\?""")) { val (stem, last, she) = it.destructured; "(?:$stem$last$she|$stem${FINAL[FINAL.indexOf(last) + 1]})" }
    private fun compile(words: String): Pattern = Pattern.compile(final(words))
    private fun <T> rule(words: String, make: Found.() -> T?) = Rule(final(words), make)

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
    private val lower = any(verb("תקצר תקצרי", "לקצר"), causing("נמיך"), causing("וריד"), causing("חליש"))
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
    private val steer = any(plain("נווט"), verb("קח קחי תיקח תקח תיקחי תקחי סע סעי תיסע תיסעי", "לקחת"))
    private val look = any(plain("חפש"), plain("גגל"))
    private val wake = any(causing("עיר", "ער"))
    private val skip = any(plain("דלג"))
    private val release = any(causing("וציא", "וצא"))
    private val keep = any(causing("שאיר"))
    private val spin = any(verb("תסובב תסובבי יסובב סובב סובבי", "לסובב"))
    private val ring = any(verb("תצלצל תצלצלי יצלצל צלצל צלצלי", "לצלצל"), verb("תצפצף תצפצפי יצפצף", "לצפצף"))
    private val hide = any(causing("סתיר"), causing("עלים"), causing("סיר"), causing("עיף"), weak("נק"), verb("תתעלם תתעלמי התעלם התעלמי", "להתעלם"), verb("תחסום תחסמי חסום חסמי", "לחסום"))
    private val defer = any(weak("דח"))
    private val save = any(verb("תחסוך תחסכי חסוך חסכי", "לחסוך"))
    private val free = any(verb("תשחרר תשחררי שחרר שחררי", "לשחרר"))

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
            val many = (when (val n = m.group(1)) { null -> 1.0; "רבע" -> 0.25; "חצי" -> 0.5; "כמה" -> if (unit.startsWith("שע")) 3.0 else 5.0; else -> number(n)?.toDouble() ?: return null }) * (if (unit.endsWith("יים")) 2 else 1) +
                when (m.group(3)) { "חצי" -> 0.5; "רבע" -> 0.25; else -> 0.0 }
            sum += many * if (unit.startsWith("שע")) 3600 else if (unit.startsWith("ד")) 60 else 1
        }
        return sum.roundToInt().takeIf { it > 0 }
    }

    // ---- Days ----

    private const val DAY = """(?:ראשון|שני|שלישי|רביעי|חמישי|שישי|ששי|שבתות|שבת|[א-ו]'(?!\p{L}))"""
    private const val WORKDAY = """(?:(?:ימי |יום )?ה?חול|(?:ימי|יום) ה?עבודה|אמצע ה?שבוע)"""
    private const val WEEKEND = """(?:סו(?:ף|פי) ?ה?שבוע(?:ות)?|סופשבוע|סופ"?שי?ם?|סופי שבוע)"""
    private const val SOME = """(?:(?:יום |ימי |ימים )?ה?$DAY|$WORKDAY|$WEEKEND)"""
    private val dayNames = listOf("שני", "שלישי", "רביעי", "חמישי", "שישי", "שבת", "ראשון")
    private const val AND = """(?:, ?| ו-?ב?| ו?גם ב| או ב?| )(?:ימי |יום )?"""
    private val dayRange = Pattern.compile("""($DAY) ?(?:עד|-|ל)(?: יום)? ?-?($DAY)""")

    private fun Found.dayNumbers(said: String): Set<Int> = buildSet {
        fun of(name: String): Int = if (name.endsWith("'")) "בגדהושא".indexOf(name[0]) + 1 else if (name == "ששי") 5 else if (name == "שבתות") 6 else dayNames.indexOf(name) + 1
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
    private val elsewhen = Regex("""\d|$L(?:כש|כאשר|אם|ברגע|אחרי|לאחר|לפני|עד|בזמן|ב?כל|מדי|$NUM|$wake|$say|$read|$remind|$send|$notify|$show|$copy|שעון|הודעה|תזכורת|מי|מחר|היום)""")
    override val days = listOf(
        rule("""$L(?:,? ?(?:ו?לא |חוץ מ-?|למעט |מלבד |פרט ל-?|אבל לא ))(?:ב-?)?(?<days>$LIST)$R""") { Days(dayNumbers(this["days"]!!), without = true) },
        rule("""$L(?:ש?ב?כל |ש?ב-?|מ-?|בין |ש?מדי )(?<days>$LIST)$R(?! ה(?:קרובה?|באה?|זה|זאת|זו)$R)$PARTS$R""") { Days(dayNumbers(this["days"]!!), this["part"]?.let(::part)) },
        // “שבת בשמונה”, “ראשון עד חמישי בשש וחצי”
        rule("""(?:^|\n) ?(?<days>$LIST)$R(?= ב)$PARTS$R""") { Days(dayNumbers(this["days"]!!), this["part"]?.let(::part)) },
        rule("""$L(?:ש?(?:ב?כל|מדי) (?:יום(?: ויום)?|(?<part>בוקר(?! ו(?:ב?כל )?ערב)|ערב|לילה|$NOON))|פעם (?:אחת )?(?:ביום|ב?כל יום)|יום יום|(?<parts>בבקרים|בערבים|בלילות)|באופן יומי)$R(?! ה)""") {
            Days(emptySet(), (this["part"] ?: this["parts"])?.let(::part))
        },
        rule("""$L(?:כל הלילה|לכל הלילה|במ(?:הלך|שך) (?:כל )?הלילה|לאורך (?:כל )?הלילה)$R""") { Days(emptySet(), DayPart.NIGHT, lasts = true) },
        // “מחר בעשר”, “הערב”, “ביום שישי הקרוב”
        rule("""$L(?:רק )?(?:(?<after>מחרתיים)|(?<next>מחר)|(?<!(?:חצי|אמצע|על|של|את) )(?<now>הערב|הלילה)|(?<=^|\n)היום|היום(?= (?:$PART|ב-? ?(?:שעה )?$HOUR$R)))(?: (?<part>בבוקר|בערב|בלילה|ב$NOON|אחרי ה$NOON|אחר ה$NOON))?(?= ב| ל| $order|,|$|\n)""") {
            if (inWords.containsMatchIn(earlier) || (goingBack.containsMatchIn(earlier) && elsewhen.containsMatchIn(earlier))) return@rule null
            val ahead = if (has("after")) 2L else if (has("next")) 1L else 0L
            Days(if (ahead > 0) setOf(known.now().plusDays(ahead).dayOfWeek.value) else emptySet(), (this["part"] ?: this["now"])?.let(::part), once = true)
        },
        rule("""$L(?:רק )?ב?-?(?:יום )?(?<days>$DAY|$WEEKEND) ה(?:קרובה?|באה?|זה|זאת|זו)$R$PARTS$R""") {
            if (inWords.containsMatchIn(earlier)) null else Days(dayNumbers(this["days"]!!), this["part"]?.let(::part), once = true)
        },
        // “תכבה וויי פיי בלילה”, where nothing else says when
        rule("""(?<!$L(?:לא |חוץ מ|למעט |מלבד |פרט ל))(?<![\p{L}\p{N}'"-])(?<part>בבוקר|בערב|בלילה|אחרי ה$NOON|אחר ה$NOON) ?(?=$|\n)""") { if (elsewhen.containsMatchIn(earlier)) null else Days(emptySet(), part(this["part"]!!)) },
        // “בבוקר תגיד לי מה השעה” is every morning
        rule("""(?:^|\n) ?(?<part>בבוקר|בערב|בלילה|אחרי ה$NOON|אחר ה$NOON)(?= $order)""") { Days(emptySet(), part(this["part"]!!)) },
    )

    /** “ותכבה אותו שוב | מחר בבוקר”: that is when it ends. */
    private val goingBack = Regex("""$L(?:עד|חזרה|בחזרה|שוב|אותו|אותה|אותם|זה|הכו?ל|קודם|רגיל|לקדמותו|שהיה)[ ,]*$""")

    /** “תשלח לדנה שאני מגיע ב-8”: the time is a part of what is said. */
    private val inWords = Regex("""$L(?:$send|$answer|$say)$R[^,;\n]*$L(?:ש?אני|ש?אנחנו|ניפגש|נפגש|נתראה|אהיה|אגיע|אחזור|אסיים|אצא|אבוא|אדבר|אתקשר|נדבר|נהיה|נגיע|הפגישה|הארוחה|ארוחת)$R(?:[^,;\n]|(?<=\d), ?(?=ו?ב|$))*$""")
    /** The same for hours: “כשדנה מתקשרת תענה לה אני עסוק אחרי שש”, but not in “… שאני בדרך כשאני יוצא אחרי שש”, “… אני בעבודה רק עד חמש” and “תענה להודעות שאני עסוק בין 9 ל-17”. */
    private val starting = Regex("$L(?:כש|כאשר |ברגע |אם )")
    private val telling = Regex("""$L(?:$say)$R[^,;\n]*$L(?:יש לך)$R[^,;\n]*$""")
    private fun Found.inText() = (inWords.find(earlier) ?: telling.find(earlier))?.let { !starting.containsMatchIn(it.value) && starting.containsMatchIn(earlier) } == true && !Regex("^ ?(?:ו?רק|ו?אבל|ו?לא|חוץ|למעט|מלבד|פרט) ").containsMatchIn(whole)
    private val howMuch = Regex("$L(?:ווליום|ווליו?ם|בהירות|עוצמה) $")
    override val times = listOf(
        // Not the hour in “תעיר אותי בשבע”, which is a part of the step
        rule("""(?<!אותי |מעורר |שעון |טיימר )$L(?:כשהשעה (?:היא |מגיעה ל)?|(?:בדיוק |בערך )?ו?ב-? ?(?:סביבות |ערך )?(?:ה?שעה )?-?)(?<at>$TIME)""") {
            if (inWords.containsMatchIn(earlier) || howMuch.containsMatchIn(earlier)) null else time(this["at"]!!)
        },
        rule("""(?:^|\n) ?(?:ה?שעה )?(?<at>\d{1,2}[:.]\d{2})$R(?: $PART$R)?""") { time(this["at"]!!) },
    )

    override val sun = listOf(
        rule("""$L(?:(?:(?<off>$LONG) (?<way>לפני|אחרי|לאחר)|עם|לפני|אחרי|לאחר|מתי ש)(?: ה-?)?|ב-?|(?:ב?כל )|מ-?ה?)ה?(?<sun>שקיעת ה?שמש|שקיעה|זריחת ה?שמש|זריחה|עלות ה?שחר)$R|""" +
            """$L(?:כש-?|ברגע ש|כאשר |אחרי ש)ה?(?:שמש (?<verb>שוקעת|יורדת|זורחת|עולה)|(?<light>מחשיך(?: בחוץ)?|נהיה חושך|מתחיל להחשיך|יורד הערב|נהיה אור|עולה השחר|עולה הבוקר|מאיר))$R""") {
            val rises = Regex("זריח|שחר|זורחת|עולה|אור|מאיר").containsMatchIn(whole)
            val minutes = this["off"]?.let { seconds(it) ?: return@rule null }?.let { said -> ((said / 60.0 / 15).roundToInt() * 15).coerceIn(15, 60).let { within(it * 60..it * 60, said) / 60 } } ?: 0
            Trigger.TimeOfDay(0, 0, solar = if (rises) SolarEvent.SUNRISE else SolarEvent.SUNSET, offsetMinutes = if (this["way"] == "לפני") -minutes else minutes)
        },
    )

    private fun Found.fromTo(): Span? = if (howMuch.containsMatchIn(earlier)) null else time(this["from"]!!)?.let { from -> time(this["to"]!!)?.let { to -> Span(from, to) } }
    private const val BETWEEN = """(?:בין(?: השעות| השעה)? ?|מ-? ?(?:השעה |שעה )?|החל מ-? ?)"""
    /** “… אבל לא בלילה” */
    private const val ONLY = """(?:$L(?<not>(?:ו?אבל |ו)?(?:אף פעם )?(?:לא |חוץ מ-?|למעט |מלבד |פרט ל-?))|(?<!השעה )(?<!השעה היא )$L(?:ו?אבל )?(?:ו?רק )?)"""
    private val TO = """(?: ?- ?| (?:ל|ו?עד)(?: ה?שעה)?-? ?)(?<to>$TIME)"""
    override val windows = listOf(
        rule("""$ONLY$BETWEEN(?<from>$TIME)$TO""") { fromTo()?.takeIf { !inText() }?.hours()?.let { if (has("not")) it.others() else it } },
        rule("""$ONLY(?:מ-?ה?בוקר(?: ו?עד| ל) ?-?ה?(?<till>ערב|לילה)|(?:בין ה?בוקר ל-?ה?(?<to>ערב|לילה)))$R""") {
            Hours(TimeWindow(8 * 60, if ((this["till"] ?: this["to"]) == "ערב") 20 * 60 else 22 * 60)).let { if (has("not")) it.others() else it }
        },
        rule("""(?<!זה )$ONLY(?<way>אחרי|לאחר|לפני)(?: ה?שעה)? ?-?(?<at>$TIME)""") {
            val at = time(this["at"]!!)?.takeIf { !inText() }?.let { it.first.on(it.second) } ?: return@rule null
            val minute = at.hour * 60 + at.minute
            if ((this["way"] != "לפני") != has("not")) Hours(TimeWindow(minute, 23 * 60 + 59)) else Hours(TimeWindow(0, minute), open = true)
        },
        rule("""(?<!פעמיים )(?<!פעמים )$ONLY(?:(?<part>בבוקר(?! ובערב)|בערב|בלילה|בלילות|ב$NOON|אחרי ה$NOON|אחר ה$NOON|בשעות ה(?:בוקר|ערב|לילה|$NOON)|במ(?:הלך|שך) הלילה|(?<=(?:חוץ מ|למעט |מלבד |פרט ל))(?:שעות )?ה?לילה)|(?<day>ביום|במ(?:הלך|שך) היום|בשעות היום))$R""") {
            // Not in “אחרי שש בערב”
            if (inText() || Regex("(?:$TIME) ?$").containsMatchIn(earlier)) null else (if (this["day"] != null) TimeWindow(7 * 60, 20 * 60) else part(this["part"]!!)?.window)?.let { Hours(it) }?.let { if (has("not")) it.others() else it }
        },
    )
    override val twice = rule("""(?<!אותי |מעורר |שעון |טיימר )$L(?:בשעות |ב-? ?(?:ה?שעה )?-?)(?<from>$TIME) ו(?:גם )?(?:ב-? ?(?:ה?שעה )?-?|-)(?<to>$TIME)""") { if (inWords.containsMatchIn(earlier)) null else fromTo() }
    override val long = rule("""$L(?:ל?משך |במשך |לזמן של |ל-?)(?:בערך |כ-? ?|לפחות )?(?<long>$LONG)""") { seconds(this["long"]!!) }
    private const val MONTH = """(?:ינואר|פברואר|מרץ|מרס|אפריל|מאי|יוני|יולי|אוגוסט|ספטמבר|אוקטובר|נובמבר|דצמבר)"""
    private const val OF = """(?: ?(?:ל|ב|של |בכל |כל |מכל )-?(?:ה?חודש(?: הבא| הזה| הקרוב)?|$MONTH))"""
    private val AT = """ב-? ?(?:ה?שעה )?-?$TIME"""
    private val oneTime = Regex("$L$AT$")
    override val stray = listOf(
        // “ב-15 לחודש”, “ב-5 במאי”, “בראשון לחודש”, “בתחילת כל חודש”
        rule("""$L(?:ב-?|ל-?|מ-?|עד |ב?כל )?ה?-?(?:\d{1,2}|$NUM|(?:יום )?ה?(?:ראשון|אחרון))$OF(?: \d{4})?$R|$L(?:ב?כל |ב)(?:תחילת|סוף|אמצע) (?:כל )?(?:ה?חודש|$MONTH)(?: הבא| הזה| הקרוב)?$R|$L(?:ב-?)?\d{1,2}[./]\d{1,2}[./]\d{2,4}$R""") {
            if (inWords.containsMatchIn(earlier)) null else whole.trim()
        },
        // “ב-10, ב-12 וב-2”: only the first can start it
        rule("""(?:(?:, ?ו?| ו-?)$AT){2,}""") { if (inWords.containsMatchIn(earlier) || !oneTime.containsMatchIn(earlier.takeLast(60))) null else whole.trim(' ', ',') },
        // “כל יומיים”, “פעם בשבוע”
        rule("""$L(?:(?:ש?ב?כל|מדי) (?:יומיים|$NUM (?:ימים|לילות|שבועות|חודשים|שנים)|שבועיים|חודש(?:יים)?|שנה|שנתיים|שבוע(?! ב| ה))|(?:פעם|פעמיים|$NUM פעמים|כמה פעמים) (?:אחת )?(?:ב|ל|ב?כל )-?(?:שבוע(?:יים)?|חודש(?:יים)?|שנה|יומיים)|""" +
            """(?:[6-9]|\d\d|שש|שבע|שמונה|תשע|עשר|כמה|הרבה) פעמים (?:ב|ב?כל )-?יום|יום כן,? ו?יום לא)$R""") { if (inWords.containsMatchIn(earlier)) null else whole.trim() },
    )
    override val span = rule("""(?<!השעה )(?<!השעה היא )(?:$L(?:רק )?$BETWEEN|(?:^|\n) ?(?:ב-? ?)?)(?<from>$TIME)$TO""") { if (inWords.containsMatchIn(earlier)) null else fromTo() }
    override val later = rule("""$L(?:ב?עוד|כעבור|תוך) (?:בערך |כ-? ?)?(?<long>$LONG)$R""") { seconds(this["long"]!!) }

    // ---- How a sentence hangs together ----

    /** “את ה-Wi-Fi”: the hyphen between the article and a word in Latin letters. */
    private const val THE = """(?:(?<=ה)-)?"""
    private const val WIFI = """$THE(?:וו?ו?יי?[- ]?פיי?|וואי[- ]?פיי|wi-? ?fi)"""
    private const val BLUE = """$THE(?:בלוטוסים|בלוטו?ת'?|בלוטוס|בלוטוט'?|בלו ?טו[סת]'?|bluetooth)"""
    private const val DND = """(?:(?:מצב )?ה?(?:נא )?(?:לא|אל) ל?ה?(?:פריע|תפריעו?)|(?:ה?מצב )?ה?דו[- ]?נוט[- ]?ד[יי]?סטרב|(?:ה?מצב )?ה?(?:פוקוס|ריכוז|מיקוד)|(?:ה-?)?dnd|do not disturb|don't disturb)"""
    private const val SAVER = """(?:ה?מצב )?ה?חיס?כון (?:ב?ה?סוללה|ב?ה?חשמל|ב?ה?אנרגיה|ב?ה?בטרי?יה)"""
    private const val PLANE = """(?:(?:ה?מצב )?ה?טיסה|(?:airplane|flight) mode)"""
    private const val PHONE = """(?:טלפון|מכשיר|פלאפון|פלא-?פון|סלולרי|נייד|סמארטפון|פיקסל|גלקסי)(?: ה?נייד| שלי)?"""
    /** What does something by itself: “שהמסך יכבה”, “שהמוזיקה תפסיק” */
    private const val SELF = """(?:$PHONE|מסך|תצוגה|מוזיקה|מוסיקה|פנס|צלצול|בהירות|עוצמה)"""
    private const val STAYS = """(?:יהיה|תהיה|יי?שאר|תישאר)$R"""
    private const val WILL = """(?:$STAYS|(?:יעבור|תעבור|יי?כבה|תי?כבה|יי?דלק|תי?דלק|יופעל|תופעל|יושבת|תושבת|יבוטל|תבוטל|יפסיק|תפסיק|יי?פסק|תי?פסק|יי?עצר|תי?עצר|יתחיל|תתחיל|תתנגן|יי?נעל|תי?נעל|יעלה|תעלה|ירד|תרד)$R)"""
    override val begin: Pattern = Pattern.compile("""(?<!$L(?:לא|אל|שלא|לי ש|אם|של|מי) )(?<!$L(?:ו?ש)-?ה$SELF )$L$order""")
    private const val WISH = """(?:(?:אני |אנחנו |הייתי |היינו )?(?:רוצה|רוצים|צריכה?|צריכים|מעוניינת?|מבקשת?|אשמח|נשמח|מעדיפה?|שמח)(?: (?:ממך|מאוד|מאד|גם|אם))*|בא לי|תדאגי?|דאגי?|תגרמי?|תגרום|תוודאי?|וודאי?|אפשר|כדאי|חשוב(?: לי)?|(?:ת|י)?עשה|תעשי|ככה)"""
    private val FILL = """(?:(?:(?:בבקשה|אנא|נא(?! ל[אה])|ו?אז|ו?גם|רק|פשוט|תמיד|אוטומטית|באופן אוטומטי|מיד|מייד|ישר|יאללה|היי|הי|הלו|שלום|אוקיי?|או ?קיי?|טוב|בסדר|תודה|ת?שמעי?|ת?קשיבי?|תקשיב|הקשב|הקשיבי|אחי|אחותי|נשמה|מותק|מאמי|תעזרי? לי|תעזור לי|עכשיו|קודם(?: כל)?|ראשית|ו?בנוסף|ו?לבסוף|ו?בסוף|אבל|""" +
        """ב?כל פעם|(?:אני )?(?:רוצה|צריכה?) (?:ליצור |לעשות |להכין )?(?:קיצור|אוטומציה)|(?:תכיני?|תכין|הכן|הכיני|ליצור|להכין|צור|צרי|תיצור|תצרי|תבנה|תבני|בנה|תוסיפי?|הוסף|הוסיפי|תעשה|תעשי|עשה)(?: לי)? (?:קיצור(?: דרך)?|אוטומציה|שגרה|פקודה)(?: חדשה?)?(?: כזה)?|""" +
        """(?:אתה |את )?(?:תוכלי?|יכול|יכולה)|ניתן|יש(?= $infinitive)|צריך(?= $infinitive)|אפשר(?=(?: בבקשה| אולי)? $infinitive)|(?:$run)(?= $infinitive)|(?:ו?ש-?)?ה$PHONE(?= (?!תצלצל|תרטיט)[\p{L}\p{N}])|הוא|היא|(?:ל?כש?|ש)?ככה|$WISH(?= $infinitive| ה$PHONE|$))(?:,|(?= |$)) ?)|$WISH ש-?|(?:תכווני?|תכוון|תגדירי?|תסדרי?) ש-?(?=ה)|ו?ש-?(?=(?:ה?$PHONE |הוא |היא |גם )?$order|ה(?:$SELF|$WIFI|$BLUE|נתונים|$VOLUME) $WILL|(?:$SAVER|$DND|$PLANE) $WILL)|ו(?=$order|$infinitive|(?:כעבור|בעוד|תוך|אחרי|לאחר) ))"""
    override val before: Pattern = compile("""[\s,;.:?!]*(?:$FILL[\s,]*)*""")
    private const val POLITE = """בבקשה|תודה(?: רבה)?|אם אפשר|אם (?:אתה יכול|את יכולה)|מיד|מייד|אוטומטית|באופן אוטומטי|גם כן|או משהו(?: כזה)?|בשבילי|עבורי|ישר|למשל|לדוגמה|לדוגמא"""
    override val after: Pattern = Pattern.compile("""[\s,;.!?:]*(?:$L(?:$POLITE)[\s,;.!?]*)*$""")
    override val ending: Pattern = Pattern.compile("""[\s,;.!?:]*(?:$L(?:$POLITE|לי|אז|ואז|גם|שוב|עכשיו|חזרה|בחזרה|יאללה|אוקיי?|קודם|כבר|ו)[\s,;.!?]*)*$""")
    override val verb: Pattern = Pattern.compile("""(?:$order|$infinitive)(?: לי| לנו)?""")
    override val subjects = listOf("")
    /** There is no subject to leave out. */
    override val commands: Pattern get() = verb
    override val reason: Pattern = Pattern.compile("""[\s,]+(?:כי |בגלל |מפני ש|מכיוון ש|כדי (?:ש|ל)|על מנת |בשביל ש|ש(?=נוכל|אוכל|נצליח|אצליח|לא נ|לא א))""")
    override val instead: Pattern = Pattern.compile("""סליחה|בעצם|התכוונתי|רגע|טעות""")
    override val more: Pattern = Pattern.compile("""(?:עם (?:ה?מילה|ה?מילים|ה?טקסט|ה?נושא|ה?מטען|ה?טלפון|גוגל|ה?ארנק|ה?אשראי|ה?כרטיס)|ש(?:כתוב|נכתב|רשום|מכיל|אומר|יש ב|לא (?:נענ|עני|ענו)|פי?ספסתי|פוספס|הוחמצ|החמצתי)|(?:בנושא|מאת|של|(?:ל-?ה?(?:רשת|נתונים) )?ה?סלולרי(?:ת|ים))$R|את ה?(?:מיל|(?:מטען|כבל)$R)|(?<=(?:שולחת|שולח|שלחה|שלח)(?: לי)? )(?:התראות|התראה|נוטיפיקציה|נוטיפיקציות|תזכורת)$R)""")
    override val dangling: Pattern = Pattern.compile("""$L(?:עם|של|את|אל|על|מאת|שכתוב|שכתוב בו|שכתוב בה|ה?מילה|ה?מילים|ש|ה|אני|הוא|היא|לא|יש|אין|כל|עד|בין|מתחת|מעל|דרך|בשם|בתוך|מישהו|נא|מצב)$""")
    override val goesOn: Pattern = Pattern.compile("""\s*(?:ל-?(?=[\p{L}\p{N}])|ש(?=\p{L})|על |את )""")

    private val sounds = Regex("$L(?:א+ממ*|אה+|ממ+|כאילו|יעני)$R,? ?")
    /** “בלוטות וויי פיי ונתונים”: speech comes without commas. */
    private val row = "(?:ה?$WIFI|ה?$BLUE|ה?נתונים)"
    private val rows = Regex("$L($row) (?=$row$R)")
    /** “ב whatsapp”, “ל 2 דקות”: that is how speech writes them. */
    private val alone = Regex("$L(ו?[בלמהוכש]|(?:כ?ש|ו)ה)-? (?=[\\dA-Za-z])")
    /** “בשבע, אה לא רגע, בשמונה” */
    private val rather = Regex("ב-? ?(?:שעה )?$TIME[\\s,.]+(?:(?:אה+|לא|סליחה|רגע|בעצם|התכוונתי|יותר נכון|תעשה|תעשי)$R[\\s,.]*)+(?=(?:ל|ב)-? ?(?:שעה )?$TIME)")
    /** “הזכר לי בבקשה ל…” */
    private val please = Regex("($L(?:$order|$infinitive)(?: לי| לנו)?),? (?:בבקשה|נא(?! ל[אה]))$R,?(?= )")
    /** “ימים א-ה” */
    private val letters = Regex("(?<=ימים |ימי )([א-ו])'? ?(?:-|עד) ?([א-ו])'?(?![\\p{L}'])")
    /** “ביום א”, “בימים א, ג ו-ה”. “כל יום ב 7” is every day at seven. */
    private val single = Regex("(?:(?<=ימים |ימי )[א-ו]|(?<=ביום )(?:[אג-ו]|ב(?= ב)))'?(?:(?:, ?| ו-?)[א-ו]'?)*(?![\\p{L}'\"])")
    private val each = Regex("(^|, ?| ו-?)([א-ו])'?")
    override fun clean(said: String): String =
        said.replace(alone, "$1-").replace(letters, "$1'-$2'").replace(single) { it.value.replace(each, "$1$2'") }.replace(rather, "").replace(sounds, "").replace(please, "$1").replace(rows, "$1, ").trim()

    /** After “אחרי ש” these are the numbers “שש”, “שבע”, “שתי”, “שלושים” … and no “after”. */
    private const val NOHOUR = """(?!ש$R|בע(?:ים)?$R|מונ(?:ה|ים)$R|לוש(?:ים)?$R|ישים$R|תי$R|תיי?ם|קיעה|בת$R|עה$R|עתיים$R|ני(?:יה|ה|ות)$R|יח(?:ה|ת|ות)$R)"""
    override val whenever: Pattern = Pattern.compile(
        """(?<!רק )$L(?:ו?(?:ב?כל (?:פעם|אימת)|ברגע|מהרגע|מתי|(?:מיי?ד |ישר )?(?:אחרי|לאחר)|איך)(?: ש-?$NOHOUR| כש-?)|ש?ל?כש-?(?!ר(?:ות|ה|ים)?$R)|ש?כאשר |עם ה?(?=חיבור|ניתוק|הגעה|הגעתי|יציאה|כניסה|סיום|תחילת|פתיחת|סגירת|הפעלת|כיבוי)|""" +
            """ב-?(?=סיום|(?:סוף|תחילת) (?:כל )?ה?(?:אימון|ריצה|הליכה|רכיבה|שחייה|יוגה)|הגעה|הגיעי|יציאה|חיבור|ניתוק|כניסה|פתיחת|סגירת|תחילת|התחלת|קבלת|הפעלת|כיבוי))|$L(?:רק )?ב?פעם ה(?:באה|קרובה)(?: ש-?$NOHOUR| כש-?)""",
    )
    override val andWhen: Pattern = Pattern.compile("""$whenever|${L}וכש-?""")
    override val next: Pattern = Pattern.compile("""פעם ה(?:באה|קרובה)""")
    /** Not in “תרטיט פעם אחת”, nor in “פעם אחת ביום”. */
    override val once: Pattern = Pattern.compile(
        """[\s,]*(?<!$buzz(?: (?:לי|את הטלפון))? )(?<!$ring )$L(?:(?:ו?אבל )?(?:ו?רק |ו?אך ורק )?(?:ל|ב)?פעם (?:אחת|יחידה)(?: (?:בלבד|וזהו|ודי|ולא יותר))?$R(?! (?:ב-?(?:יום|שעה|שבוע|כל|\d)|כל|ל-?(?:יום|שעה|שעתיים))$R)|(?:ו?אבל )?ו?רק ה?פעם(?: ה(?:זאת|זו))?$R|חד[- ]?פעמית?$R)""",
    )
    override val whether: Pattern = Pattern.compile("""(?<!רק )(?<!אלא )(?<!חוץ מ)$L(?:אם |במידה ו-?|במקרה ש-?|היה ו)""")
    override val waking: Pattern = Pattern.compile("$L$wake (?:אותי|אותנו)$R")
    override val given: Pattern = Pattern.compile("""\n *(?:אבל |וגם )?(?:ו-?(?=\p{L})|כש-?)|(?<!$L(?:גם|אפילו) )$L(?:ו?אבל |ו)?(?:ו?רק (?:אם |כש-?|כאשר |במידה ו-?|בתנאי ש-?|בזמן ש-?)|אם |במידה ו-?|בתנאי ש-?|כל עוד |בזמן ש-?|(?:בזמן|תוך כדי|בעת) (?=ה?(?:נהיגה|נסיעה))|אלא אם(?: כן)? |חוץ מ(?:אם |כש-?)|לא (?:אם |כש-?)|כשאני לא(?= ))""")
    override val unless: Pattern = Pattern.compile("""אלא|חוץ|לא""")
    override val back: Pattern = Pattern.compile("""רק|אלא|חוץ|לא (?:אם|כש)|בתנאי|כל עוד""")

    // ---- How long it lasts ----

    private const val IT_ALL = """(?:את )?(?:הכו?ל|זה|אותו|אותה|אותם|אותן|ה?הגדרות|ההגדרה|כל ההגדרות|המצב|המסך|כל זה|השינויים|מה ש(?:שינית|השתנה))"""
    private const val THING = """(?:את )?ה?(?:$WIFI|$BLUE|נתונים(?: ה?סלולריים| ה?ניידים)?|$DND|$PLANE|$SAVER|פנס|(?:עוצמת ה?)?צלצול|וו?ליו?ם(?: של ה?\p{L}+)?|עוצמה|עוצמת ה?(?:קול|שמע|מדיה)|בהירות(?: ה?מסך)?|רינגטון|סאונד|קול|רטט|(?:מצב )?(?:כהה|שקט)|סיבוב(?: ה?מסך| ה?אוטומטי)?|זמן ה?כיבוי)"""
    private const val WHAT = """(?:$IT_ALL|(?<what>$THING)|(?<phone>(?:את )?ה$PHONE))"""
    private const val WAS = """(?:ל?כמו ש(?:זה |הוא |היא |הם |הכו?ל )?הי(?:ה|ו|תה)(?: קודם| לפני(?: כן)?)?|ל(?:איך|מה|מצב|ערך|רמה) ש(?:זה |הוא |היא |הם )?הי(?:ה|ו|תה)(?: בו| קודם| לפני(?: כן)?)*|כפי שהיה)"""
    private const val NORMAL = """(?:ל-?(?:ה?מצב(?:ו|ם|ה)? )?ה?(?:קודמת?|קודמים|רגילה?|מקורית?|נורמליי?)|ל(?:הגדרות|ערך|רמה|בהירות|עוצמה|מצב) ה?(?:קודמות|קודמת?|רגילות|רגילה?|מקוריות|מקורית?)|לקדמות(?:ו|ם|ה)|לשגרה|לנורמלי?)"""
    private const val AGAIN = """(?: (?:שוב|חזרה|בחזרה))?(?: (?:אחר כך|אחרי זה|אחרי כן|לאחר מכן|אחרי(?=[\s,.]*$)|בסוף|בסיום|כשמסיימים|כשנגמר))?$R"""
    override val undo: Pattern by lazy {
        compile(
            """$L(?:ו?ש?(?:$bring|$set|$free)(?: (?:לי|בחזרה|חזרה))?(?: $WHAT)?(?: (?:בחזרה|חזרה))? (?:$WAS|$NORMAL)(?: $IT_ALL)?|ו?ש?$bring(?: (?:בחזרה|חזרה))?(?: $IT_ALL|(?=$AGAIN(?:[\s,.]*$| $L(?:כש|ב)))(?=[\s,.]|$))(?: (?:בחזרה|חזרה))?(?! ?(?:ל|על )-?[\p{L}\d])|""" +
                """ו?ש?(?:$set|$off) $IT_ALL (?:חזרה|בחזרה)|(?:$off|לבטל) (?:את )?(?:ה?שינויים|ה?שינוי|הכו?ל)|(?:ו?ש?(?:הכו?ל|זה|הוא|היא|הטלפון|המסך) )?ו?ש?(?:יחזור|תחזור|יחזרו|חוזר|לחזור|חזרה|בחזרה)(?: (?:הכו?ל|זה|הטלפון))? (?:$WAS|$NORMAL)|באופן זמני|זמנית)$AGAIN""",
        )
    }
    private const val KEPT = """(?:ת?שאירי?|תשאיר|השאר|ש?י?ישאר|ש?ת?ישאר|תישאר|שיהיה|יהיה)"""
    override val until: Pattern = Pattern.compile(
        // “… ותשאיר על שקט עד 7” says again what a step before it did, “תשאיר על שקט עד 7” is that step.
        """$L(?:ו?$KEPT(?: (?:אותו|אותה|את זה|זה|הכו?ל|את ה$PHONE))?(?: (?:ככה|כך|כזה|במצב הזה))? |ו$KEPT(?: (?:אותו|אותה|את זה|זה|הכו?ל))? (?:דלוק|דלוקה|פועל|כבוי|כבויה|שקט|על שקט) )?ו?(?:רק )?עד(?: ש-?$NOHOUR| אשר | לזמן ש-?| ל?ה?רגע ש-?| ל-? ?| ?-| )""",
    )
    override val reverse: Pattern by lazy {
        Pattern.compile(
            """$L(?<what>ו?ש?(?:$off|$on|$raise|$lower|$mute|$free|$spin)(?: (?:לי|שוב))?(?: (?:$IT_ALL|$THING|את ה$PHONE)|(?=[\s,.]*$))|ו?ש?(?:$bring|$set)(?: (?:$IT_ALL|$THING|את ה$PHONE))?(?: (?:בחזרה|חזרה))? (?:ל|על )-?(?:מצב )?ה?(?:רגיל|צלצול|רעש|קול|רטט|שקט|עמידה|אורך|בהיר)|ו?ש?$bring $THING)$AGAIN""",
        )
    }
    override val clock = rule("""(?:(?:ב|ל|ה)-? ?)?(?:ה?שעה )?-?(?<at>$TIME)(?: (?:למחרת|מחר|ביום (?:למחרת|הבא|שאחרי))(?: בבוקר)?)?""") { time(this["at"]!!) }
    override val morning: Pattern = compile(
        """(?:(?:ב|ל|ה|עם ה)?בוקר(?: (?:למחרת|הבא|שאחרי))?|למחרת(?: בבוקר)?|מחר(?: בבוקר)?|(?:אחרי ש|ל?כש|ברגע ש|ש)?-?(?:אני )?(?:קמה?|מתעוררת?|אקום|אתעורר)(?: בבוקר)?|ב?-?ה?זריחה|(?:ל?כש|ש)?ה?שעון(?: ה?מעורר)?(?: שלי)?(?: (?:מצלצל|יצלצל))?)$R""",
    )
    override val over: Pattern = compile(
        """(?:(?:אני |אנחנו )?(?:(?:כבר )?לא (?:שם|בו|בה)|יוצאת?|יוצאים|עוזבת?|עוזבים|הולכת?|מסיימת?|מסיימים|גומרת?|סיימתי|גמרתי|אצא|אעזוב|אסיים|אלך|אגמור|יצאתי|עזבתי|סוגרת?|סגרתי|אסגור|מנתקת?|ניתקתי|אנתק|מתנתקת?|אתנתק|מפסיקה?|הפסקתי|אפסיק|מורידה?|הורדתי|מסירה?|מוציאה?|הוצאתי)""" +
            """(?: (?:משם|אותו|אותה|אותם|אותן|את זה|מזה|ממנה|ממנו|(?:את|מ)-?ה?(?:אפליקציה|מקום|שיחה|מטען|אימון|סרט)))?|(?:(?:זה|הוא|היא|הם|הן|הכו?ל|ה?(?:שיחה|אימון|פגישה|סרט|משחק|שיעור|נסיעה|ריצה|הליכה|נהיגה|שינה)) )?(?:נגמרת?|נגמרה|מסתיימת?|נסגרת?|הסתיימה?|י?יגמר|תיגמר|יסתיים|תסתיים|מתנתק(?:ת|ות|ים)?|התנתק(?:ה|ו)?|נפסקת?|נכבית|נכבה)|ה?(?:יציאה|סוף|סיום))""",
    )
    /** “כשאני מתנתק” is no end of an app, nor “כשהשיחה נגמרת” one of a workout. */
    override fun isOver(said: String, end: Trigger): Boolean {
        fun has(words: String) = Regex(words).containsMatchIn(said)
        val car = end is Trigger.AndroidAuto || end is Trigger.Bluetooth && end.devices.isNotEmpty()
        val gear = car || end is Trigger.Bluetooth || end is Trigger.Headphones
        return super.isOver(said, end) && when {
            has("שיחה") -> end is Trigger.Call
            has("מטען") -> end is Trigger.Charger
            has("אימון|ריצה|הליכה") -> end is Trigger.Workout
            has("נסיעה|נהיגה") -> car
            has("סרט|משחק|אפליקציה") -> end is Trigger.App
            has("שינה") -> end is Trigger.Sleep
            has("נתק") -> gear || end is Trigger.WiFi || end is Trigger.Charger || end is Trigger.Call
            has("נכב") -> end is Trigger.AirplaneMode || end is Trigger.LowPowerMode || end is Trigger.Focus
            has("סוגר|סגר|אסגור") -> end is Trigger.App || end is Trigger.Call
            has("מוריד|הורד|מסיר") -> gear
            has("מוציא|הוצא") -> gear || end is Trigger.Charger
            has("יוצא|אצא|עוזב|עזב|אעזוב|הולכ|הולך|אלך") -> end is Trigger.Leave || end is Trigger.App || car
            else -> true
        }
    }
    override val reminding: Pattern = Pattern.compile("$L(?:$remind|תזכורת$R|שלא אשכח)")
    override val during: Pattern = Pattern.compile("""(?<!$L(?:גם|אפילו) )$L(?:ו?אבל |ו)?(?:ו?רק )?(?:(?:בזמן|(?:ב|לאורך |במשך )?כל הזמן|ב?כל זמן|כל עוד|תוך כדי|בעוד)(?: ש-?(?!יח(?:ה|ות|ת)$R|ינה$R|יעור)| כש-?)|כל עוד |(?:בזמן|בשעת|במהלך|במשך|באמצע|תוך כדי) (?:כל )?)""")
    override val meanwhile: List<Rule<Trigger>> = listOf(
        rule("""(?:ה|איזו )?$CALL(?: שלי)?|אני מדברת?(?: ב(?:טלפון|שיחה))?""") { called(CallEvent.BEGINS) },
        rule("""(?:אני )?(?:ישנה?|במיטה)|ה?שינה(?: שלי)?|(?:שעות )?ה?שינה""") { Trigger.Sleep(SleepPhase.BEDTIME) },
        rule("""(?:אני )?(?:נוהגת?|בנהיגה|נוסעת?|בנסיעה|ב$CAR)|ה?(?:נהיגה|נסיעה)(?: שלי| באוטו| ברכב)?""") { car(true) },
        rule("""(?:אני )?(?:ב|עושה |באמצע )?$SPORT""") { sport(true) },
        rule("""אני (?:מתאמנת?|רצה?|רוכבת?|הולכת?|שוחה)(?<type>)""") { Trigger.Workout(if ("רצ" in whole || " רץ" in whole) listOf("RUNNING") else if ("רוכב" in whole) listOf("BIKING") else if ("הולכ" in whole || "הולך" in whole) listOf("WALKING") else if ("שוחה" in whole) listOf("SWIMMING_POOL", "SWIMMING_OPEN_WATER") else emptyList(), true) },
        rule("""(?:אני )?(?:צופה|רואה|משחקת?|קוראת?|גולשת?|מקשיבה?|מאזינה?|מנווטת?) (?:ב|ל|עם )?-?(?<app>.+?)""") { app(this["app"]!!)?.let { Trigger.App(listOf(it)) } },
    )

    override val then: Pattern = Pattern.compile("""[\s,.;]+ו?(?:אז|אחר כך|אחרי זה|אחרי כן|לאחר מכן|בסוף|לבסוף)\s+|[.;](?=\s)|\n""")
    override val otherwise: Pattern = Pattern.compile("""[\s,;.]*$L(?:ו?אחרת|ו?אם לא(?=[\s,]+(?:אז$R|$order)|,)(?:,? אז)?|ו?אם זה לא,|בכל מקרה אחר)$R[\s,:]*""")

    // ---- What starts it ----

    private const val ME = """(?:(?:(?:אני|אנחנו|הוא|היא|את|אתה|ה$PHONE) )?(?:(?:כבר|רק|סוף סוף|שוב|תמיד|עכשיו|בדיוק|בדרך כלל) )*)"""
    private const val WA = """(?:וו?א?ו?(?:ט?ס|צ|טצ)א?פ|whatsapp)"""
    private const val TG = """(?:טלגרם|טלגראם|telegram)"""
    private const val SMS = """(?:סמסים|סמס|ס\.?מ\.?ס|אס אם אס|מסרון|מסרונים|sms|(?:הודעות|הודעת) טקסט)"""
    private const val CHAT = """(?:$WA|$TG|$SMS|הודעות)"""
    private const val MAIL = """(?:אי?-?מיילים|אי?-?מייל|מיילים|מייל|דוא"?ל|דואר(?: אלקטרוני)?|ג'?י?מייל|e-?mail|gmail)"""
    private const val EARS = """(?:אוזניות|אוזניה|אוזנייה|איירפודס|אירפודס|airpods|באדס|earbuds)"""
    private const val CAR = """(?:אוטו|רכב|מכונית)(?: שלי)?"""
    private const val AUTO = """(?:אנדרואיד[- ]?אוטו|android auto)"""
    /** Not “הסלולרי”, which is the phone. */
    private const val MOBILE = """(?:ה?(?:נתונים|אינטרנט|רשת|גלישה|חבילת ה?גלישה) ה?(?:סלולריים|סלולרים|סלולרית|סלולרי|ניידים|נייד)|ה?(?:נתונים|סלולר|דאטה)|(?:ה-?)?[45]g)$R"""
    private const val ALARM = """(?:ה?שעון(?: ה?מעורר)?|ה?אלרם|ה?מעורר)"""
    private const val BATTERY = """(?:ה?סוללה|ה?בטרי?יה|(?:רמת|אחוז|אחוזי|מצב) ה?(?:סוללה|בטרי?יה))"""
    private const val CONNECTS = """(?:מתחברות|מתחברים|מתחברת|מתחבר|התחברתי|התחברה|התחברו|התחבר|מחוברת|מחוברות|מחובר|אתחבר|יתחבר|מחברת?|חיברתי)"""
    private const val PARTS_FROM = """(?:מתנתקות|מתנתקים|מתנתקת|מתנתק|התנתקתי|התנתקה|התנתקו|התנתק|מנותקת|מנותקות|מנותק|אתנתק|מנתקת?|ניתקתי)"""
    /** “האוזניות לא מחוברות” is when they disconnect. */
    private const val LOST = """(?:(?:(?:כבר|עדיין|עוד) )?(?:לא|אינו|אינה|אינם|אינן) (?:(?:כבר|יותר|עוד) )?(?:מחוברת|מחוברות|מחוברים|מחובר)(?: יותר)?)"""
    private val negative = Regex("(?:^|.* )(?:לא|אין|אינו|אינה|אינם|אינן|בלי|כלום)(?: (?:כבר|יותר|עוד))?$|^(?:שום|אף)(?: .*)?$")
    private const val COMES = """(?:מגיעות|מגיעה|מגיע|הגיעה|הגיע|נכנסת|נכנסה|נכנס|מתקבלת|מתקבל|התקבלה|התקבל|(?:אני )?מקבלת?|קי?בלתי|אקבל|מופיעה|מופיע|הופיעה|קופצת|קופץ|קפצה|קפץ|באה?|יש(?: לי)?|שולחים לי|שלחו לי|קבלת)(?: לי| אליי?)?"""
    /** What stands in quotation marks needs no “with the words”, but “מקבוצת "משפחה"” is a name. */
    private const val SAYS = """(?: (?:(?<!(?:קבוצת|קבוצה|אפליקציית|אפליקציה|בשם) )(?=[${Reader.QUOTES}]$)|(?:עם ה?(?:מילה|מילים|טקסט|נושא)|עם|ש(?:כתוב|נכתב|רשום)(?: (?:בה|בו|שם|בנושא|בהודעה))?(?: ה?מילה| ה?מילים)?|שמכילה?(?: את)?(?: ה?מילה| ה?מילים)?|שאומרת?|שיש (?:בה|בו)(?: את)?(?: ה?מילה| ה?מילים)?|בנושא|על|את ה?(?:מילה|מילים)) )(?<text>.+?))?"""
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
    /** “אינסטגרם, טיקטוק ומפייסבוק” */
    private fun Found.apps(said: String): List<AppRef>? = said.split(Regex(",? ו-?(?=[\\p{L}\\d]{2})|, ?| או ")).map { name -> app(name) ?: app(name.replace(Regex("^מ-?"), "")) ?: return null }
    private fun Found.where(said: String): Place = bare(said, known::place) ?: Place(said, 0.0, 0.0)
    /** A name goes no further than the next step. */
    private val step = Regex(" ו?ש?(?:$order|$infinitive)")
    /** A step is no part of a place, and work is only one: “בעבודה | תשאיר את הטלפון על שקט”, “בעבודה | שהטלפון יהיה על שקט”. */
    private val noPlace = Regex(" (?!פתח תקו)(?:$order|$infinitive)| ש-?ה(?:$SELF|$WIFI|$BLUE|$VOLUME)$R|^ה?עבודה (?!של |ב|ה|ליד |אצל )|^הביתה |^לי ")
    private fun Found.spot(said: String): Place? = where(said).takeIf { it.isSet || !noPlace.containsMatchIn(said.lowercase()) }

    private fun Found.device(said: String?, connected: Boolean): Trigger? {
        val name = said?.replace(Regex("^(?:ה-? ?|-)(?=\\p{L}{2})"), "")
        if (name != null && negative.matches(name)) return null
        if (name.isNullOrEmpty() || Regex("(?:מכשיר )?(?:ה?$BLUE)?|מכשיר").matches(name.lowercase())) return Trigger.Bluetooth(connected = connected)
        if (Regex("(?:$EARS|$BLUE $EARS|$EARS ה?$BLUE)(?: שלי)?").matches(name.lowercase())) return Trigger.Headphones(connected)
        return bluetooth(if (Regex(CAR).matches(name)) known.cars
            // “הבלוטוס של המאזדה”
            else listOfNotNull(known.device(name) ?: bare(name.replace(Regex("^(?:ה?(?:$BLUE|מכשיר|רמקול) )+(?:של )?"), ""), known::device)), connected)
    }

    private const val TURNS_ON = """(?:נדלקת?|נדלקה|מופעלת?|הופעלה?|פועלת?|עולה|נכנסת? לפעולה|מתחילה?|דולקת?|דלוקה?|פעילה?)"""
    private const val TURNS_OFF = """(?:נכבית|נכבה|כבה|כבתה|כבויה?|מתבטלת?|בוטלה?|מבוטלת?|נגמרת?|נגמר|מסתיימת?|הסתיימה?|יורדת?|מפסיקה?)"""
    /** “[what] נדלק”, “נדלק [what]”, “אני מפעיל [what]”, and the same for off: see [isOn]. */
    private fun state(what: String) = """(?:(?<on>$TURNS_ON) $what|$what (?<goes>$TURNS_ON)|$ME(?<by>מפעילה?|הפעלתי|מדליקה?|הדלקתי|נכנסת? ל|נכנסתי ל|עוברת? ל|שמה?|הפעלת) ?(?:את )?$what|(?:$TURNS_OFF) $what|$what (?:$TURNS_OFF)|$ME(?:מכבה|כיביתי|מבטלת?|ביטלתי|יוצאת? מ|יצאתי מ|כיבוי) ?(?:את )?$what)"""
    private fun Found.isOn() = has("on") || has("goes") || has("by")

    private const val CALL = """(?:שיחות|שיחה|שיחת (?:טלפון|וידאו|וידיאו|קול|$WA|$TG))(?: (?:טלפון|טלפונית|קולית|נכנסת|נכנסות|חדשה))*"""
    /** Numbers without a name can't be told apart from others, and a wish about those is no wish about everyone. */
    private val nobody = Regex("^(?:כש)?(?:אני|אנחנו)$|^(?:אף|שום|כל|בזמן|במהלך|אחרי|לפני|בסוף|עד|תן|תני) |מספר|חסוי|חסום|אלמוני| $order|לא (?:מוכר|מזוהה|ידוע|שמור)|ספאם|(?:^| )(?:לא|אין)$")
    private fun Found.called(event: CallEvent, vararg groups: String): Trigger? {
        val who = groups.firstOrNull { has(it) }
        return if (who != null && nobody.containsMatchIn(this[who]!!)) null else call(event, who?.let { person(it) }.orEmpty(), Regex("$WA|$TG").containsMatchIn(whole.lowercase()))
    }

    /** “שעתיים”, “חצי שעה”, “כמה שעות” */
    private val OFTEN = """(?:שעתיים(?: וחצי)?|(?:(?:חצי|רבע|כמה|$NUM) )?$UNIT(?: ו(?:חצי|רבע))?)"""
    private const val ALLDAY = """(?:,? ?(?<all>(?:לאורך |במשך )?כל (?:ה?יום|ה?יממה)(?: ו(?:כל )?ה?לילה)?|יום ולילה|ביום ובלילה|מסביב לשעון|24/7|בלי הפסקה|ללא הפסקה|כל הזמן))?$R"""
    private const val HIDE = """(?:אל|לא|שלא) (?:תראה|תראי|תציג|תציגי|תקפיץ|תקפיצי|להראות|להציג|להקפיץ|יראה|יציג)"""
    private const val WORD = """[\p{L}\d]+"""
    /** Rules with the names of apps: words that belong together, and if there is no such app, each word as one. */
    private fun named(make: (String) -> Rule<Trigger>) =
        listOf("""$WORD(?: (?!ו|ש|ב|כש|כאשר|אם|עד|אבל|לא|רק|כל|גם|עם|על|את)$WORD)?""", WORD).map { make("""(?<apps>$it(?:(?:,? ו-?|, ?| או )(?:מ-?)?$it)*)""") }
    private val hiding = Regex("$L(?:$hide|$defer|$HIDE|תמחקי?|למחוק)(?: (?:לי|לנו|את|כל|מ))* ?$")

    private val reading = Regex("$L(?:$read|$say|$copy|$play|$hide)(?: (?:לי|לנו|בקול|רם))* ?$")
    private const val SPORT = """(?:אימון ?)?ה?(?<type>ריצה|לרוץ|ג'וגינג|הליכה|ללכת|רכיבה|לרכוב|אופניים|טיול|שחייה|שחיה|לשחות|יוגה|חתירה|אימון|אימונים|להתאמן|פעילות|ספורט)(?: על אופניים| כושר| גופנית)?(?: שלי)?"""
    private fun Found.sport(starts: Boolean): Trigger = Trigger.Workout(when (this["type"]) {
        "ריצה", "לרוץ", "ג'וגינג" -> listOf("RUNNING"); "הליכה", "ללכת" -> listOf("WALKING"); "רכיבה", "לרכוב", "אופניים" -> listOf("BIKING"); "טיול" -> listOf("HIKING")
        "שחייה", "שחיה", "לשחות" -> listOf("SWIMMING_POOL", "SWIMMING_OPEN_WATER"); "יוגה" -> listOf("YOGA"); "חתירה" -> listOf("ROWING_MACHINE"); else -> emptyList()
    }, starts)

    override val openings: List<Rule<Trigger>> = named { apps ->
        // “תסתיר התראות מאינסטגרם ומטיקטוק שכתוב בהן לייק”
        rule("""$L(?:את )?(?:כל )?מ?ה?(?:התראות|התראה|נוטיפיקציות|נוטיפיקציה)(?: ש$COMES)? (?:מ|של |ב)-?$apps(?: ש(?:כתוב|רשום|יש|מכילות|מכילה|אומרות|אומרת)(?: (?:בהן|בהם|בה|בו))?(?: (?:ה?מילה|ה?מילים|את))* (?<text>[^\n,.;]+))?$R""") {
            if (hiding.containsMatchIn(earlier)) apps(this["apps"]!!)?.let { Trigger.Notification(it, contains = text("text")) } else null
        }
    } + named { apps ->
        // “תשתיק התראות מאינסטגרם”: each is hidden as it comes.
        rule("""$L(?:$off|$mute|$stop)(?: (?:לי|לנו|את|כל|להראות|להציג|לקבל|לשלוח|להקפיץ))* ה?(?:התראות|התראה|נוטיפיקציות|נוטיפיקציה) (?:מ|של |ב)-?$apps$R""") {
            leaves = "תסתיר אותה"
            apps(this["apps"]!!)?.let { Trigger.Notification(it) }
        }
    } + listOf(
        // “כל שעה”, “מדי חצי שעה”, “פעם בשעתיים”, and how often in an hour
        rule("""$L(?:ש?ב?כל |מדי |(?:פעם|אחת) (?:אחת )?(?:ל|ב|ב?כל )-?)(?<long>$OFTEN)$R(?: (?:עגולה|שלמה|בדיוק))*(?:,? (?:החל|מתחילה?|שמתחילה?) (?:מ|ב)-?(?:ה?שעה )?(?<from>$TIME)(?! ?(?:-|ו?עד)))?$ALLDAY""") {
            val from = this["from"]?.let { time(it) }?.let { (moment, part) -> moment.on(part) }?.let { it.hour * 60 + it.minute }
            seconds(this["long"]!!)?.let { every((it / 60.0).roundToInt(), has("all"), from) }
        },
        rule("""$L(?:(?<twice>פעמיים)|(?<times>$NUM) פעמים) (?:ב|ב?כל )-?ה?שעה$ALLDAY""") {
            val times = if (has("twice")) 2 else number(this["times"]!!) ?: 0
            if (times < 1) null else every(60 / times, has("all"))
        },
        rule("""$L(?:(?<ends>(?:(?:מיד|מייד|ישר) )?(?:אחרי|לאחר)|בסוף|בסיום|בתום|עם סיום)) (?:כל |איזו |ה)?$CALL(?: שלי)?(?: ש?(?:נגמרת|מסתיימת|הסתיימה|נגמרה))?$R""") { called(CallEvent.ENDS) },
        // “תגיד לי מי מתקשר”: the words stay, for what they ask for.
        rule("""$L(?:$say|$read|$show|$notify|$remind)(?: (?:לי|לנו|בקול|רם))* מי (?:זה )?(?:מתקשרת?|מצלצלת?|מטלפנת?)(?: (?:אליי?|לי|עכשיו))*$R""") { leaves = whole; called(CallEvent.RINGS) },
        // “תענה להודעות ש…”: to each as it comes
        rule("""$L$answer (?:(?:אוטומטית|תמיד) )?(?:ל|על )-?(?:כל )?(?:ה-?)?(?<kind>הודעות(?: (?:ב-?)?$CHAT)?|מסרונים|סמסים)(?: (?:אוטומטית|תמיד))?$R(?: (?:ש-?(?!ל)|עם )(?<text>[^\n,;]+?)(?= (?:ל?כש|כאשר|אם |בזמן|כל עוד|בין \d|מ-?\d)|[,;\n]|$))?""") {
            leaves = "תענה " + this["text"]?.let(reader::quote).orEmpty()
            Trigger.Message(apps = chats(this["kind"]!!.lowercase()))
        },
        rule("""$L(?:(?:תן|תני|תיתן|תתני|תאפשרי?) ל-?ה?|שה?)שיחות (?:של|מ)-? ?(?<who>\p{L}+) (?:תמיד )?(?:לצלצל|יצלצלו)(?: (?:תמיד|חזק|בקול))*(?: (?:גם|אפילו) (?:ב|על |כש).*?(?:שקט|השתקה|רטט|להפריע))?$R""") {
            leaves = "תצלצל"
            called(CallEvent.RINGS, "who")
        },
        rule("""$L(?:(?:(?<twice>פעמיים)|(?<times>$NUM) פעמים) (?:ב|ב?כל )-?יום|(?<both>ב?כל בוקר ו(?:ב?כל )?ערב|בבוקר ובערב|בבקרים ובערבים|בוקר וערב))$R""") {
            if (has("both")) Trigger.Every(11 * 60, TimeWindow(8 * 60, 19 * 60)) else often(if (has("twice")) 2 else number(this["times"]!!) ?: 0)
        },
        rule("""$L(?:(?<way>מתחת ל|פחות מ)-? ?|(?:ב|על |ל)-? ?)(?<n>$NUM) ?(?:%|אחוזים|אחוז)(?: סוללה| בטרי?יה)?$R""") {
            if (!Regex("""$SAVER|חיס?כון""").containsMatchIn(earlier)) null else battery(number(this["n"]!!), if (has("way")) LevelCondition.FALLS_BELOW else LevelCondition.EQUALS)
        },
        // “תתקשר” is also “call …”
        rule("""$L(?:ל?כש-?|כאשר |ברגע ש|מתי ש)(?<who>(?:\p{L}+ )?\p{L}+(?: שלי)?) תתקשר$R(?! ל)""") { called(CallEvent.RINGS, "who") },
        // “תעיר אותי בשבע | כל יום”
        rule("""(?<=$L(?:אותי|מעורר|שעון|אלרם) )(?:ב|ל)-? ?(?:ה?שעה )?-?(?<at>$TIME)$R""") {
            if (!reader.repeats) null else time(this["at"]!!)?.let { (moment, part) -> moment.early(part) }?.let { Trigger.TimeOfDay(it.hour, it.minute) }
        },
        rule("""$L(?:(?<off>$LONG) )?לפני (?:ש(?:אני )?|ה?זמן ש(?:אני )?|ה)?(?:יוצאת?|נוסעת?|אצא|הולכת?|יציאה|נסיעה)(?: ה?רגילה| שלי| בדרך כלל| בבוקר| תמיד)* ל(?:עבודה|משרד)$R""") {
            commute(where("עבודה").let { where("בית") }, where("עבודה"), this["off"]?.let { seconds(it) }?.let { it / 60 })
        },
        // “הקרא לי כל הודעה שמגיעה מדינה”, “תקריא לי הודעות מדנה”
        rule("""$L(?:את )?(?<all>כל )?ה?(?<kind>(?:הודעה|הודעות|הודעת) $CHAT|הודעה|הודעות|$CHAT|$MAIL|התראות)(?: (?:ה?חדשה?|ה?חדשות|ה?נכנסות|שלי))*(?<comes> ש(?:אני )?$COMES)?(?: ב-?ה?(?<in>$CHAT))?(?: מ-?(?<who>\p{L}+))?(?: (?:עם ה?(?:מילה|מילים)|שמכילה?(?: את)?(?: ה?מילה)?|שכתוב בה?) (?<text>[\p{L}\p{N}${Reader.QUOTES}]+))?$R""") {
            // “תקריא את ההודעות שלי” is about every one that comes, “תקריא את ההודעה” about the one that is there.
            val many = Regex("הודעות|מיילים|סמסים|מסרונים|התראות").containsMatchIn(this["kind"]!!) && reading.containsMatchIn(earlier)
            if (this["kind"] == "התראות") return@rule if (Regex("$L(?:$read|$say)(?: (?:לי|לנו|בקול|רם|את|כל))* ?$").containsMatchIn(earlier)) notice(null, "") else null
            if ((!many && !has("comes") && !has("who") && !has("text")) || (!has("all") && !reading.containsMatchIn(earlier))) null
            else if (Regex(MAIL).containsMatchIn(this["kind"]!!.lowercase())) Trigger.Email(person("who"), text("text")) else Trigger.Message(person("who"), text("text"), chats((this["kind"] + " " + this["in"]).lowercase()))
        },
    )

    override val events: List<Rule<Trigger>> = buildList {
        fun say(words: String, make: Found.() -> Trigger?) = add(rule(words, make))

        // Calls: missed ones first, because they are told with the same words
        val UNANSWERED = """ש(?:לא (?:נענתה|נענו|נענית|עניתי(?: ל?(?:ה|הן|אליה))?|ענו(?: לה)?)|פי?ספסתי|פוספסה|הוחמצה|החמצתי)"""
        say("""(?:$COMES )?(?:ה|איזו )?$CALL(?: מ(?:את )?-?(?<who>.+?))? $UNANSWERED(?: מ(?:את )?-?(?<too>.+?))?""") { called(CallEvent.MISSED, "who", "too") }
        say("""$ME(?:מפספסת?|פי?ספסתי|מחמיצה?|החמצתי) (?:את |איזו )?ה?(?:$CALL|טלפון)(?: (?:מ|של |מאת )-?(?<who>.+?))?""") { called(CallEvent.MISSED, "who") }
        say("""$ME(?:לא (?:עונה|עונים|עניתי|אענה)|לא (?:מספיקה?|הספקתי) לענות)(?: ל-?ה?(?:$CALL|טלפון|צלצול)(?: (?:מ|של )-?(?<who>.+?))?| ל-?(?<too>.+?))?""") { called(CallEvent.MISSED, "who", "too") }
        say("""$ME(?:עונה|עונים|עניתי|אענה)(?: ל-?ה?(?:$CALL|טלפון|צלצול))?|$ME(?:מרימה?|הרמתי) (?:את )?ה?(?:טלפון|שפופרת)|$ME(?:מדברת?|מדברים|משוחחת?) (?:ב|עם מישהו ב)(?:ה?טלפון|שיחה|פלאפון)|$ME(?:נמצאת? )?(?:ב|באמצע |בתוך |תוך כדי )(?:$CALL|ה?טלפון)|""" +
            """ה?$CALL (?:מתחילה|התחילה|נענית|נענתה|מתחברת)|(?:מתחילה|התחילה|תחילת) ה?$CALL|$ME(?:מתחילה?|התחלתי|פותחת?) (?:$CALL|לדבר בטלפון)""") { called(CallEvent.BEGINS) }
        say("""ה?$CALL (?:נגמרת|נגמרה|מסתיימת|הסתיימה|מתנתקת|התנתקה|נותקה|מנותקת|תסתיים|תיגמר)|(?:נגמרת|נגמרה|מסתיימת|הסתיימה|סיום|סוף|ניתוק) (?:לי )?ה?$CALL|$ME(?:מנתקת?|מנתקים|ניתקתי|אנתק)(?: (?:את )?ה?(?:$CALL|טלפון))?|""" +
            """$ME(?:מסיימת?|מסיימים|סיימתי|גומרת?|גמרתי|אסיים)(?: עם| את)? ?(?:ה?$CALL|לדבר(?: בטלפון)?)""") { called(CallEvent.ENDS) }
        val RINGS = """(?:מתקשרת|מתקשרים|מתקשר|התקשרה|התקשרו|התקשר|יתקשרו|יתקשר|תתקשר(?= (?:אליי?|לי|אלינו)$R)|מטלפנת|מטלפנים|מטלפן|מחייגת|מחייגים|מחייג|(?:מצלצלת|מצלצלים|מצלצל|צלצלה|צלצל)(?= (?:אליי?|לי|אלינו)$R))"""
        say("""(?:(?<who>.+?) )?$RINGS(?: (?:אליי?|לי|אלינו|לטלפון|לנייד))*(?: (?:ב|דרך )-?ה?(?:$WA|$TG|טלפון))?""") { called(CallEvent.RINGS, "who") }
        say("""ה?$PHONE (?:מצלצל|צלצל|יצלצל)""") { called(CallEvent.RINGS) }
        say("""(?<comes>$COMES )?(?:ה|איזו )?$CALL(?<too> $COMES)?(?: מ(?:את )?-?(?<who>.+?))?(?: ב-?ה?(?:$WA|$TG))?(?<last> $COMES)?|(?:$ME(?:מקבלת?|קי?בלתי)|(?:מגיע|יש)(?: לי)?) טלפון(?: מ(?:את )?-?(?<from>.+?))?""") {
            if (has("comes") || has("too") || has("last") || has("who") || "נכנס" in whole || "טלפון" in whole) called(CallEvent.RINGS, "who", "from") else null
        }

        // The kind of message, then who it is from and what it says
        say("""(?<comes>$COMES )?(?:ה|איזה )?$MAIL(?: חדש(?:ים)?)?(?<too> ש?$COMES)?(?: מ(?:את |את ה)?-?(?<who>.+?))?$SAYS""") {
            if (has("comes") || has("too") || has("who") || has("text")) Trigger.Email(person("who"), text("text")) else null
        }
        say("""(?<who>.+?) (?:שולחת|שולח|שלחה|שלח|כותבת|כותב|כתבה|כתב)(?: לי| אליי?)? $MAIL$SAYS""") { Trigger.Email(person("who"), text("text")) }
        say("""(?<comes>$COMES )?(?:ה|איזה |איזו )?(?<kind>(?:הודעה|הודעות|הודעת) $CHAT|$WA|$TG|$SMS|הודעות|הודעה)(?: חדשה?| חדשות)?(?<too> ש?$COMES)?(?: ב-?ה?(?<in>$CHAT))?(?: מ(?:את |את ה)?-?(?<who>.+?))?(?: ב-?ה?(?<via>$CHAT))?$SAYS""") {
            if (has("comes") || has("too") || has("who") || has("text")) Trigger.Message(person("who"), text("text"), chats(listOfNotNull(this["kind"], this["in"], this["via"]).joinToString(" ").lowercase())) else null
        }
        say("""(?<app>.+?) (?:שולחת|שולח|מקפיצה|מקפיץ|מציגה|מציג|שלחה|שלח)(?: לי)? (?:התראות|התראה|נוטיפיקציה|נוטיפיקציות|תזכורת)$SAYS""") { app(this["app"]!!)?.let { Trigger.Notification(listOf(it), contains = text("text")) } }
        say("""(?<who>.+?) (?:שולחת|שולח|שלחה|שלח|כותבת|כותב|כתבה|כתב|מסמסת|מסמס|סימסה|סימס)(?<me> לי| אליי?)?(?<what> (?:הודעה|הודעות|הודעת $CHAT|$CHAT))?(?: ב-?ה?(?<in>$CHAT))?$SAYS""") {
            // “וולט שולח לי הודעה”
            bare(this["who"]!!, known::appCalled)?.takeIf { it.pkg !in listOf(Apps.WHATSAPP, Apps.TELEGRAM, known.textApp) }?.let { return@say Trigger.Notification(listOf(it), contains = text("text")) }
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
        say("""(?:(?:נשארו|נשארה|נשאר|נותרו|נותרה|נותר|יש)(?: (?:לי|לו|לנו|בסוללה|בטלפון))* (?:רק )?|$ME(?:מגיעה? ל|יורדת? ל|נמצאת? ב|ב|על |מתחת ל|פחות מ))(?:-? ?)(?:פחות מ-?|מתחת ל-?)?(?<n>$NUM) ?(?:%|אחוזים|אחוז)(?: (?:של )?ה?(?:סוללה|בטרי?יה))?""") { battery(number(this["n"]!!), LevelCondition.FALLS_BELOW) }
        say("""$BATTERY (?:כבר |כמעט |מאוד )?(?:חלשה|נמוכה|נגמרת|גמורה|ריקה|עומדת להיגמר)(?: לי)?|נגמרת (?:לי )?$BATTERY""") { Trigger.BatteryLevel(LevelCondition.FALLS_BELOW, 20) }
        say("""(?:$BATTERY|ה?$PHONE)(?: כבר| סוף סוף)? (?:מלאה|מלא|מתמלאת?|התמלאה?|טעונה?(?: לגמרי| במלואה?)?|נטענה?(?: לגמרי| במלואה?| עד הסוף))|ה?טעינה (?:הושלמה|הסתיימה|נגמרה|מסתיימת)""") { Trigger.BatteryLevel(LevelCondition.EQUALS, 100) }
        say(state(SAVER)) { Trigger.LowPowerMode(isOn()) }
        val PLUG = """(?:מטען|טעינה|חשמל|שקע|משטח ה?טעינה)"""
        say("""$ME(?:מנתקים|מנתקת?|ניתקתי|מוציאה?|הוצאתי|שולפת?|שלפתי|מורידה?|$PARTS_FROM)(?: (?:את )?ה?(?:$PHONE|מטען|כבל))?(?: מ-?ה?$PLUG)?|$ME(?:$LOST ל-?ה?$PLUG|(?:כבר )?לא (?:בטעינה|במטען|נטענת?|טוענת?))|ה?(?:מטען|כבל) (?:$PARTS_FROM|$LOST)|ה?טעינה (?:מופסקת|נפסקת|הופסקה)|ניתוק ה?מטען""") { if (Regex("$PLUG|כבל|נטע|טוע").containsMatchIn(whole)) Trigger.Charger(false) else null }
        say("""$ME(?:מחברים|מחברת?|חיברתי|שמים|שמה?|שמתי|מכניסה?|הכנסתי|תוקעת?|מניחה?|$CONNECTS)(?: (?:את )?ה?(?:$PHONE|מטען|כבל))?(?: (?:ל|ב|על |אל )-?ה?$PLUG)?|(?:$ME|)(?:מתחילה? (?:להיטען|לטעון)|נכנסת? לטעינה|נטענת?|בטעינה|במטען|מטעינה?(?: את ה$PHONE)?|מטעינים(?: את ה$PHONE)?)|ה?(?:מטען|כבל) $CONNECTS|חיבור ה?מטען|ה?טעינה (?:מתחילה|התחילה)""") {
            if (Regex("$PLUG|כבל|להיטען|לטעון|נטען|מטעינ").containsMatchIn(whole)) Trigger.Charger(true) else null
        }

        // The phone
        say(state(PLANE)) { Trigger.AirplaneMode(isOn()) }
        say(state(DND)) { Trigger.Focus(isOn()) }
        say("""$ME(?:עושה|עשיתי|לוחצת? על|לחצתי על) ?(?:נודניק|סנוז|snooze)(?: (?:ל|ב|על |של )-?$ALARM)?|$ME(?:דוחה|דחיתי) (?:את )?$ALARM""") { Trigger.Alarm(AlarmEvent.SNOOZED) }
        say("""$ME(?:מכבה|כיביתי|מבטלת?|ביטלתי|סוגרת?|עוצרת?|עצרתי|מפסיקה?) (?:את )?$ALARM(?: בבוקר)?|$ALARM (?:נכבה|כבה|מפסיק(?: לצלצל)?|נעצר)""") { Trigger.Alarm(AlarmEvent.STOPPED) }
        say("""$ALARM (?:מצלצל|צלצל|פועל|מתחיל(?: לצלצל)?|נשמע|דופק|עובד)|(?:מצלצל|נשמע) $ALARM""") { Trigger.Alarm(AlarmEvent.GOES_OFF) }
        say("""$ME(?:הולכים|הולכת?|הלכתי|נכנסת?|נכנסתי|אלך|עולה) (?:לישון|לשינה|למיטה)|(?:מגיע ה?)?(?:ה?זמן|ה?שעת) ה?(?:שינה|לישון)(?: (?:מתחילה?|מגיעה?))?|$ME(?:נרדמת?|נרדמתי|ישנה?|ישנים|במיטה)""") { Trigger.Sleep(SleepPhase.BEDTIME) }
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
        say("""$ME(?:מצמידה?|הצמדתי|סורקת?|סרקתי|נוגעת?|נגעתי|מקרבת?|מעבירה?)(?: (?:את )?ה?$PHONE)?(?: (?:ל|ב|על |את |מעל |אל )-?ה?| )(?:תגית|תג|מדבקת|מדבקה|כרטיס|nfc)(?: ה?-?nfc)?(?: (?:של )?(?<tag>.+?))?""") { this["tag"].orEmpty().takeIf { !step.containsMatchIn(it) }?.let { Trigger.Nfc("", it) } }
        say("""(?:$ME(?:מתחילה?|מתחילים|התחלתי|יוצאת? ל|יצאתי ל|יוצאים ל)|(?:ה?תחילת|התחלת))(?: את| עם| כל)? ?(?:ב|ל)?ה?$SPORT""") { sport(true) }
        say("""(?:$ME(?:מסיימת?|מסיימים|סיימתי|גומרת?|גמרתי|מפסיקה?)|נגמרה?|הסתיימה?|מסתיימת?|סיום|סוף)(?: לי)?(?: את| עם| כל)? ?ל?ה?$SPORT""") { sport(false) }
        say("""ה?$SPORT (?:נגמרה?|נגמרת|הסתיימה?|מסתיימת?)""") { sport(false) }

        // The car, Wi-Fi and Bluetooth
        say("""ה?$AUTO (?:(?<on>$CONNECTS|$TURNS_ON|נפתח)|$PARTS_FROM|$TURNS_OFF|נסגר)|$ME(?<by>$CONNECTS) ל-?$AUTO|$ME$PARTS_FROM מ-?$AUTO""") { Trigger.AndroidAuto(isOn()) }
        say("""$ME(?:נכנסים|נכנסת?|נכנסתי|מתיישבת?|יושבת?|עולה|עליתי) (?:ל|ב|על |אל )-?ה?(?<car>.+?)""") { bare(this["car"]!!, known::device)?.takeIf { it in known.cars }?.let { Trigger.Bluetooth(listOf(it)) } }
        say("""$ME(?:נכנסים|נכנסת?|נכנסתי|מתיישבת?|יושבת?|עולה|עליתי) (?:ל|ב|על |אל )-?ה?$CAR|$ME(?:(?:מתחילה?|התחלתי) (?:לנהוג|לנסוע|נסיעה)|נוהגת?|נוסעת? ב(?:רכב|אוטו)|מניעה? (?:את )?ה?$CAR|(?:נמצאת? )?(?:ב$CAR|בנהיגה|בנסיעה))|ה?$CAR (?:מתניע|נדלק|מופעל)""") { car(true) }
        say("""$ME(?:יוצאים|יוצאת?|יצאתי|יורדת?|ירדתי) מ-?ה?$CAR|$ME(?:חונה|חניתי|מחנה (?:את )?ה?$CAR|מכבה (?:את )?ה?$CAR|(?:מסיימת?|סיימתי|מפסיקה?) (?:לנהוג|את הנסיעה|נסיעה)|(?:כבר )?לא (?:נמצאת? )?(?:נוהגת?|ב$CAR|בנהיגה|בנסיעה)(?: יותר)?)|ה?$CAR (?:נכבה|כבה)""") { car(false) }
        val NET = """(?:ה?רשת(?: ה?(?:$WIFI|אלחוטית))?|ה?$WIFI)(?: (?:של )?ה?-?(?<name>.+?))?"""
        fun Found.wifi(joins: Boolean): Trigger? = if (this["name"].orEmpty().startsWith("סלולר")) null else network(this["name"]?.takeIf { it != "אלחוטית" || known.network(it) != null }, joins)
        say("""(?:$ME(?:$CONNECTS|עולה|נכנסת?) (?:ל|אל |על )-?$NET|חיבור ל-?$NET""".substringBefore("|חיבור") + """|ה?$WIFI (?:$CONNECTS|נדלק|חוזר))""") { wifi(true) }
        say("""(?:$ME(?:(?:$PARTS_FROM|יוצאת?) מ|$LOST ל)-?$NET|$ME(?:מאבדת?|אין(?: לי)?|בלי) (?:את )?ה?$WIFI|ה?$WIFI (?:$PARTS_FROM|$LOST|נופל|נעלם))""") { wifi(false) }
        say("""$ME$CONNECTS ל-?(?<net>.+?)""") { known.exact(known.networks, this["net"]!!) { it }?.let { Trigger.WiFi(listOf(it), true) } }
        say("""$ME(?:$PARTS_FROM מ|$LOST ל)-?(?<net>.+?)""") { known.exact(known.networks, this["net"]!!) { it }?.let { Trigger.WiFi(listOf(it), false) } }
        say("""$ME(?:שמה?|שמים|שמתי|מרכיבה?|מחברת?|מחברים|חיברתי|עונדת?|לובשת?|$CONNECTS)(?: לי)?(?: את)? ?ה?(?<name>$EARS)""") { device(this["name"], true) }
        say("""$ME(?:מורידה?|מורידים|הורדתי|מסירה?|מנתקת?|מנתקים|ניתקתי|מוציאה?|$PARTS_FROM)(?: לי)?(?: את)? ?ה?(?<name>$EARS)""") { device(this["name"], false) }
        fun Found.joined(on: Boolean): Trigger? {
            val name = (this["name"] ?: this["own"])?.takeIf { it != "אני" && it != "אנחנו" }
            val same = name?.trim()?.replace(Regex("^ה-? ?"), "").orEmpty()
            if (Regex(MOBILE).matches(name.orEmpty().lowercase())) return null
            // “כשאני מחבר אותן”: whatever that is
            if (name == null && !Regex(BLUE).containsMatchIn(whole.lowercase()) && Regex("(?:מחברת?|חיברתי|מנתקת?|ניתקתי)$").containsMatchIn(whole)) return null
            if (name != null && step.containsMatchIn(name)) return null
            val sureOfIt = Regex("$BLUE|$EARS|רמקול|מכשיר").containsMatchIn(whole.lowercase()) || Regex(CAR).matches(same) || name?.let { bare(it, known::device) } != null
            return if (sureOfIt) device(name, on) else unless(sure) { if (name != null && known.place(name) == null) device(name, on) else null }
        }
        say("""(?:$ME|ה?$BLUE )$LOST(?: (?:ל|עם )-?(?:ה?$BLUE(?: של)? ?)?(?<name>.+?)??)?(?: (?:ב|דרך ה?)-?$BLUE)?""") { joined(false) }
        say("""(?<own>.+?) $LOST(?: (?:ל|ב|דרך )-?ה?(?:$PHONE|$BLUE))?""") { joined(false) }
        say("""(?:$ME|ה?$BLUE )$CONNECTS(?: (?:ל|אל |עם |את )-?(?:ה?$BLUE(?: של)? ?)?(?<name>.+?)??)?(?: (?:ב-?|דרך ה?-?)?$BLUE)?|חיבור ל-?(?<own>.+?)""") { joined(true) }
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
        say("""$ME(?:כבר |יותר )?לא (?:(?:נמצאת?|נמצאים) )?ב-?(?<place>.+?)(?: יותר)?""") {
            bare(this["place"]!!, known::place)?.let { Trigger.Leave(it) } ?: if (isPlace(plain(this["place"]!!))) Trigger.Leave(where(this["place"]!!)) else null
        }
        say("""$ME$GONE(?: החוצה)?(?: ל(?:עבודה|יום עבודה|לימודים|בית הספר))?""") { Trigger.Leave(where("בית")) }

        // Apps: only those this phone has
        say("""$ME(?:(?:פותחים|פותחת?|פתחתי|מפעילה?|הפעלתי|מריצה?|אפתח) (?:את )?|(?:נכנסת?|נכנסתי|עוברת?) ל-?|(?:משתמשת?|גולשת?) ב-?)(?<app>.+?)|(?<own>.+?) (?:נפתחת|נפתחה|נפתח|פתוחה|פתוח|עולה)|פתיחת (?<name>.+?)""") {
            app((this["app"] ?: this["own"] ?: this["name"])!!)?.let { Trigger.App(listOf(it)) }
        }
        say("""$ME(?:(?:סוגרים|סוגרת?|סגרתי|אסגור|עוזבת?) (?:את )?|(?:יוצאת?|יצאתי) מ-?|(?:מסיימת?|סיימתי) (?:עם |להשתמש ב-?))(?<app>.+?)|(?<own>.+?) (?:נסגרת|נסגרה|נסגר)|סגירת (?<name>.+?)""") {
            app((this["app"] ?: this["own"] ?: this["name"])!!)?.let { Trigger.App(listOf(it), opened = false, closed = true) }
        }

        // Other places
        say("""$ME$HERE(?: שוב| חזרה| בחזרה)? (?:ל|אל )-?(?<place>.+?)|(?:אני|אנחנו) (?:(?:כבר|שוב) )?(?:(?:נמצאת?|נמצאים|עוברת?) )?(?:ב-?|ליד |אצל |קרוב ל-?|קרובה ל-?)(?<at>.+?)""") {
            val name = (this["place"] ?: this["at"])!!
            if (Regex("^(?:י|נו|לי|ישון|שינה|מיטה|לא|אין)$R|%|אחוז|הודע|שיח|$MOBILE").containsMatchIn(name)) null else if (this["at"] != null) unless(sure) { spot(name)?.let { Trigger.Arrive(it) } } else spot(name)?.let { Trigger.Arrive(it) }
        }
        say("""$ME$GONE (?:מ-?|את )(?<place>.+?)""") { spot(this["place"]!!)?.let { Trigger.Leave(it) } }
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
        say("""$I?$NOT ?(?:מחוברת?|מחוברים|על|ב) ?(?:ל|ה)?-?(?:ה?רשת(?: ה?$WIFI)?|ה?$WIFI)(?: (?:של )?ה?-?(?<name>.+?))?|(?:(?:יש|אין)(?: לי)?|$I$NOT בלי) $WIFI""") {
            // Which network that is, only a name can say: “הוויי פיי של הבית”
            val name = this["name"]?.also { if (known.network(it) == null && (noPlace.containsMatchIn(it) || it.substringBefore(' ').let { one -> one == "ביתי" || known.place(one) != null || isPlace(one) })) return@say null }
            if (name == null) Condition.InternetVia(if (yes()) Internet.WIFI else Internet.MOBILE) else if (yes()) Condition.WifiIs(known.network(name) ?: name) else null
        }
        say("""$I$NOT (?:(?:מחוברת?|גולשת?|משתמשת?) )?(?:ל|ב|על |עם |דרך )-?$MOBILE""") { Condition.InternetVia(if (yes()) Internet.MOBILE else Internet.WIFI) }
        say("""(?:אין(?: לי)?|$I בלי) (?:אינטרנט|קליטה|חיבור(?: לאינטרנט)?|רשת)""") { Condition.InternetVia(Internet.NONE) }
        say("""(?:השעה(?: היא| עכשיו)?|זה|עכשיו|כבר) (?<range>(?:בין|אחרי|לאחר|לפני|עד|מ) ?.+?)|(?<bare>(?:אחרי|לפני) .+?)""") {
            val text = this["range"] ?: this["bare"]!!
            windows.firstNotNullOfOrNull { rule -> rule.pattern.matcher(text).takeIf { it.matches() }?.let { m -> rule.make(Found(m, text, reader, sure)) } }?.let { Condition.TimeBetween(it.window) }
        }
        say("""(?:זה|עכשיו|כבר|היום|השעה)?$NOT ?(?:ב?ה?(?<part>בוקר|ערב|לילה|$NOON|אחרי ה$NOON)|(?<dark>חשוך|חושך)(?: בחוץ)?|(?<light>אור(?: בחוץ)?|יום))""") {
            val window = if (this["light"] != null) TimeWindow(7 * 60, 19 * 60) else if (this["dark"] != null) DayPart.NIGHT.window else part(this["part"]!!)!!.window
            Condition.TimeBetween(if (yes()) window else TimeWindow(window.toMinute, window.fromMinute))
        }
        say("""(?:היום|זה|עכשיו|היום זה)?$NOT ?(?:ב|ה)?-?(?<days>$LIST)""") { val days = dayNumbers(this["days"]!!); Condition.Weekday(if (yes()) days else (1..7).toSet() - days) }
        say("""$DND$NOT $ON""") { Condition.DndOn(on()) }
        say("""$I$NOT (?:על |ב)-?$DND""") { Condition.DndOn(yes()) }
        say("""$SAVER$NOT $ON""") { Condition.BatterySaver(on()) }
        say("""$PLANE$NOT $ON""") { Condition.Airplane(on()) }
        say("""(?:ה?מצב )?ה?(?:כהה|לילה|חשוך)$NOT $ON""") { Condition.DarkMode(on()) }
        say("""ה?$EARS(?: שלי)?$NOT (?:מחוברות|מחוברת|מחובר|באוזניים|עליי?)|$I$NOT (?:עם|בלי) ה?$EARS|(?:יש|אין)(?: לי)? (?:ה?$EARS)(?: (?:מחוברות|באוזניים))?|$I$NOT (?:מחוברת? ל|שמה? )ה?$EARS|(?:עם|בלי) ה?$EARS|ה?$EARS (?:מתחברות|מתחברת)|אני (?:מחברת?|שמה?) (?:את )?ה?$EARS""") { Condition.Headphones(yes()) }
        say("""ה?(?:$PHONE|צלצול)$NOT (?:על |ב)?(?:ה?מצב )?ה?(?<mode>שקטה?|השתקה|מושתק|סיילנט|רטט|ויברציה|צלצול|רגיל)""") { ringer(this["mode"]!!)?.takeIf { yes() }?.let { Condition.Ringer(it) } }
        say("""(?:ה?$VOLUME|ה?עוצמה|עוצמת ה?(?:קול|מדיה))(?: היא| הוא)? (?<way>מעל ל|מעל|יותר מ|גבוהה? מ|מתחת ל|מתחת|פחות מ|נמוכה? מ) ?-?(?<n>$NUM)(?: ?(?:%|אחוזים|אחוז))?""") {
            Condition.Volume(Regex("מעל|יותר|גבוה").containsMatchIn(this["way"]!!), number(this["n"]!!) ?: return@say null)
        }
        say("""$NOT ?(?:מתנגנת|מתנגן|מנגנת|יש|אין|מושמעת)(?: עכשיו| עדיין| ברקע)? $MUSIC(?: (?:מתנגנת|ברקע))?|$MUSIC$NOT (?:מתנגנת|מתנגן|פועלת|מנגנת|דולקת)|אני$NOT (?:שומעת?|מאזינה? ל) ?$MUSIC""") { Condition.MusicPlaying(yes()) }
        say("""אני$NOT (?:בשיחה|בטלפון|מדברת? בטלפון|באמצע שיחה)(?: טלפון| בטלפון)?""") { Condition.OnCall(yes()) }
        say("""ה?(?:$PHONE|מסך)$NOT (?<state>נעול|פתוח|כבוי)""") { Condition.Locked((this["state"] != "פתוח") == yes()) }
        say("""$I$NOT מחוברת? ל-?(?:ה?$BLUE(?: של)? ?)?(?<to>.+?)|(?<own>.+?)$NOT (?:מחוברת?|מחוברות)""") {
            if (Regex("^ה?(?:$WIFI|וו?יי?|רשת)$R|^(?:אני|אנחנו)$").containsMatchIn((this["to"] ?: this["own"])!!.lowercase())) return@say null
            val device = bare((this["to"] ?: this["own"])!!, known::device)
            if (device == null && sure) null else Condition.BluetoothConnected(device, yes())
        }
        say("""$I$NOT (?:נוהגת?|(?:נמצאת? )?(?:ב$CAR|בנהיגה|בנסיעה))|ה?(?:נהיגה|נסיעה)""") { known.cars.firstOrNull()?.let { Condition.BluetoothConnected(it, yes()) } }
        say("""$I$NOT (?:נמצאת? )?(?:ב|ליד |קרוב ל|על יד )-?(?<place>.+?)""") { bare(this["place"]!!, known::place)?.let { Condition.AtPlace(it, yes()) } ?: unless(sure && !isPlace(plain(this["place"]!!))) { spot(this["place"]!!)?.let { Condition.AtPlace(it, yes()) } } }
        say("""$I מחוץ ל-?(?<place>.+?)""") { bare(this["place"]!!, known::place)?.let { Condition.AtPlace(it, false) } }
        say("""(?<app>.+?)$NOT (?:פתוחה?|פועלת?|על המסך|מוצגת?)|$I$NOT (?:ב|משתמשת? ב)-?(?<used>.+?)""") { app((this["app"] ?: this["used"])!!)?.let { Condition.AppInFront(it, yes()) } }
    }

    // ---- Steps ----

    private const val VOLUME = """$THE(?:וו?ליו?ם|volume)"""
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
        """ה?(?:מצב|עיצוב|מראה|תצוגה|ערכת ה?נושא|ערכת ה?צבעים|נושא) ה?(?:כהה|חשוכה?|לילה|אפלה?)|ה?דארק(?: ?מוד)?|ה?${THE}dark ?(?:mode|theme)""" to Switch.DARK, """$SAVER|ה?מצב חיס?כון""" to Switch.SAVER,
        """ה?(?:סיבוב|רוטציה|רוטציית)(?: (?:של )?ה?(?:מסך|תצוגה))?(?: ה?(?:אוטומטית?|אוטו))?(?: של ה?(?:מסך|תצוגה|$PHONE))?""" to Switch.ROTATION,
        PLANE to Switch.AIRPLANE, DND to Switch.DND, """ה?פנס(?: של ה?$PHONE)?|ה?פלאש|ה?אור של ה?$PHONE""" to Switch.FLASHLIGHT,
        """ה?צלילים|ה?צליל|ה?צלצולים|ה?צלצול|ה?קול""" to Switch.SOUND,
    ).map { (words, what) -> Regex(words) to what }
    private fun Found.switch(said: String): Switch? = switches.firstOrNull { it.first.matches(said.lowercase()) }?.second ?: Switch.FLASHLIGHT.takeIf { Regex("ה?אור").matches(said) && !known.homeAssistant }

    override val steps: List<Rule<List<Action>>> = buildList {
        fun say(words: String, make: Found.() -> List<Action>?) = add(rule(words, make))
        fun one(words: String, make: Found.() -> Action?) = say(words) { make()?.let(::listOf) }
        val IT_SELF = listOf("אותו", "אותה", "אותם")
        val MODE = """(?<mode>שקטה?|השתקה|סיי?לנט|סיי?לנס|רטט|ויברציה|רטיטה|צלצול רגיל|רגיל|נורמלי|צלצול|silent|vibrate)"""

        one("""$wait(?: עוד| ל?משך| ל-?)? ?(?<long>$LONG)|(?:אחרי|לאחר|בעוד|תוך|כעבור) (?<then>$LONG)""") { Action.Wait(within(1..3600, seconds((this["long"] ?: this["then"])!!) ?: return@one null)) }

        // Sound
        one("""$mute$ME2 $IT(?:$MUSIC|מדיה|$VOLUME|סאונד|שמע|סרטון)|$off$ME2 $IT(?:$VOLUME|סאונד)""") { Action.SetVolume(VolumeStream.MEDIA, 0) }
        // “תגביר ב-10 אחוז” would need the volume it has now.
        fun Found.byHowMuch(how: String?) = how != null && Regex("^ב(?:עוד )?-? ?$NUM").containsMatchIn(how) && Regex("^(?:$raise|$lower|$dim|תבהירי?|הבהר|להבהיר)").containsMatchIn(whole)
        fun Found.much(how: String?): Int? = if (byHowMuch(how)) null else how?.let { level(it) } ?: if (how != null && !Regex("(?:קצת|טיפה|מעט|עוד|הרבה|ממש|עוד קצת|קצת יותר|יותר)").matches(how)) null
            else if (Regex("^(?:$raise)$R|חזק|גבוה").containsMatchIn(whole)) about(80) else if (Regex("^(?:$lower|$dim)$R|חלש|נמוך").containsMatchIn(whole)) about(20) else null
        one("""(?:(?:$raise|$lower|$set|$bring|$on|$keep)$ME2 )?$IT(?:$VOLUME|עוצמת ה?(?<of>$STREAM)|עוצמה)(?: (?:של )?ה?(?<stream>$STREAM))?(?: (?:יעלה|תעלה|ירד|תרד|יהיה|תהיה))?(?: (?<how>.+))?""") {
            Action.SetVolume(stream(this["of"] ?: this["stream"]), much(this["how"]) ?: return@one null)
        }
        one("""(?:$raise|$lower|$set$ME2(?! (?:את )?$ALARM))$ME2 $IT(?<stream>$STREAM)(?: (?<how>.+))?""") { Action.SetVolume(stream(this["stream"]), much(this["how"]) ?: return@one null) }
        one("""(?:$raise|${any(causing("נמיך"), causing("חליש"))})$ME2(?: (?<how>קצת|טיפה|מעט|עוד|עוד קצת|הרבה))?""") { Action.SetVolume(VolumeStream.MEDIA, much(this["how"]) ?: return@one null) }
        one("""(?:$off|$release)$ME2(?: את ה?$PHONE)? (?:את |מ-?(?=ה|מצב))?(?:ה?מצב )?ה?-?(?:שקטה?|השתקה|סיי?לנט|רטט|ויברציה)|(?:$set|$bring|$keep|$STAYS)$ME2(?: אותו)?(?: את)?(?: ה?(?:$PHONE|צלצול))? ?(?:ל|על |את |ה)?-?ה?(?:מצב )?ה?(?:צלצול רגיל|צלצול|רגיל|מצב רגיל|קול)|(?:$bring|$on)$ME2 (?:את )?ה?(?:צלצול|קול)(?: ה?רגיל)?""") { Action.SetRinger(RingerMode.NORMAL) }
        one("""(?:$set|$bring|$on|$keep|$STAYS)$ME2(?: אותו)?(?: את)?(?: ה?(?:$PHONE|צלצול))? ?(?:ל|על |ב|את )?-?ה?(?:מצב )?ה?$MODE(?: בלבד)?""") { Action.SetRinger(ringer(this["mode"]!!) ?: return@one null) }
        one("""$mute$ME2(?: $IT(?:$PHONE|צלצול|צלצולים|שיחות|הכל))?|(?:ה?$PHONE )?(?:על |ל|ב)?-?(?:מצב )?(?:שקט|סיי?לנט|silent)""") { Action.SetRinger(RingerMode.SILENT) }
        one("""(?:ה?$PHONE )?(?:על |ל|ב)?-?(?:מצב )?(?:רטט|ויברציה|vibrate)""") { Action.SetRinger(RingerMode.VIBRATE) }
        one("""$buzz$ME2(?: $IT$PHONE)?(?: (?:פעם אחת|פעם|פעמיים|קצת|לרגע|חזק))?(?: ל-?$LONG)?""") { Action.Vibrate() }

        // Until someone stops it
        val LOUDLY = """(?: (?:חזק(?: חזק)?|בקול(?: רם| גדול)?|הכי חזק(?: שאפשר| שיש)?|בפול (?:ווליום|עוצמה)|במלוא ה?עוצמה|בעוצמה (?:מלאה|מקסימלית|מרבית|גבוהה)|בלי הפסקה|ללא הפסקה|בלי סוף|כל הזמן|שוב ושוב|(?<until>עד ש.+?)|""" +
            """(?:גם|אפילו) (?:אם|כש).+?|(?:גם|אפילו) (?:ב|על )(?:מצב )?(?:שקט|השתקה|סיי?לנט|רטט)))*"""
        val HORN = """(?:אזעקה|סירנה|צפירה|אלרם(?! ל)|שעון ה?מעורר(?! ל)|מעורר(?! ל))"""
        one("""(?:$ring|ה?$PHONE (?:יצלצל|יצפצף)|$wake|(?:$run|$on|$play|$set)$ME2 (?:את )?(?:איזו |איזה )?ה?$HORN)$ME2(?: (?:את |ב)?ה?$PHONE)?$LOUDLY(?: (?:עם ה?(?:טקסט|מילים|הודעה|כיתוב)|ו?שכתוב|ו?שאומר) (?<text>.+))?""") {
            if (has("until")) open = true
            Action.Ring(words("text"))
        }
        one("""(?:$run|$on|$play|$set)$ME2 (?:איזה )?(?:צליל|רעש|סאונד|צלצול|ביפ) (?:מאוד |ממש |הכי )?(?:חזק|רועש|גבוה)$LOUDLY""") { open = has("until"); Action.Ring() }

        // Music
        say("""(?:$play|$on|$set)$ME2 (?:את )?(?:קצת )?$MUSIC (?:ב|על |עם )-?ה?(?:$VOLUME|עוצמה)(?: של)? (?<how>.+)""") { listOf(Action.SetVolume(VolumeStream.MEDIA, level(this["how"]!!) ?: return@say null), Action.Media(MediaCommand.PLAY)) }
        val PLAYS = """(?:$play|$on|$set|$goOn|$open)"""
        say("""(?:$play|$on|$set|$goOn)$ME2(?: (?:את )?$MUSIC)? ?(?:ב|דרך |עם |מ)-?(?<app>.+?)|$goOn$ME2 (?:לנגן|להשמיע) ?(?:$MUSIC )?ב-?(?<too>.+?)""") {
            if (!Regex("$MUSIC|$play|לנגן|להשמיע").containsMatchIn(whole.substringBefore((this["app"] ?: this["too"])!!))) null else app((this["app"] ?: this["too"])!!)?.let { playIn(it) }
        }
        // Before the rule for “play”, which also knows “תעביר”.
        one("""(?:(?:$skip|$set|$play)$ME2 ?(?:ל|את |אל )?)?ה?(?:שיר|רצועה|פרק|סרטון) ה?בא[ה]?|$skip(?: (?:על )?(?:$IT|ה)?(?:שיר|רצועה))?|תעבירי? שיר""") { Action.Media(MediaCommand.NEXT) }
        one("""(?:$PLAYS|$bring)$ME2 (?:את )?(?:קצת |איזה )?$MUSIC(?: מחדש| שוב| הלאה)?|$goOn$ME2 (?:לנגן|להשמיע|לשיר)(?: (?:את )?$MUSIC)?|$play$ME2|(?:פליי|play)""") { Action.Media(MediaCommand.PLAY) }
        one("""$MUSIC (?:תתחיל|יתחילו?|תתנגן|יתנגנו?)""") { Action.Media(MediaCommand.PLAY) }
        one("""(?:$stop|$off|$close)$ME2 (?:את )?(?:$MUSIC|ניגון|סרטון|סרט)|$MUSIC (?:[תי]פסיקו?|תי?פסק|יי?פסקו?|תי?עצר|יי?עצרו?|תי?כבה)|$stop(?: (?:אותה|אותו|אותם|הכל|את הכל|לנגן|את זה))?""") { Action.Media(MediaCommand.PAUSE) }
        one("""(?:(?:$bring|$skip|$set|$play|תחזרי?|תחזור|חזור|חזרי)$ME2 ?(?:ל|את |אל )?)?ה?(?:שיר|רצועה|פרק) ה?(?:קודם|קודמת|אחרון)""") { Action.Media(MediaCommand.PREVIOUS) }

        // On and off
        say("""$on$ME2 (?:(?:את|ל-?(?!א )|על) ?)?(?<what>.+)|(?:$set|$bring|$keep|$STAYS)$ME2(?: את ה?$PHONE)? ?(?:(?:ל(?!א )|על |ב|את )-?)?(?<mode>.+)""") {
            // “אחרת תדליק אותו”
            if (this["what"] in IT_SELF) return@say (if (this["what"] == "אותם") turnThem(true) else turnIt(true))?.ifEmpty { null }
            val what = switch((this["what"] ?: this["mode"])!!)
            if (this["mode"] != null && what !in listOf(Switch.AIRPLANE, Switch.DND, Switch.FLASHLIGHT, Switch.DARK, Switch.SAVER)) null else what?.let { listOf(it.turn(true)) }
        }
        say("""(?:$off|$close|$stop|$release)$ME2(?: את ה?$PHONE)? (?:את |מ-?(?=ה|מצב))?(?<what>.+)""") {
            // “תדליק את הפנס לשתי דקות ואז תכבה אותו”: the first already did that.
            if (this["what"] == "אותם") turnThem(false) else if (this["what"] in IT_SELF) turnIt(false) else switch(this["what"]!!)?.let { listOf(it.turn(false)) }
        }
        say(off) { turnIt(false) }
        val LIT = """(?:דלוק(?:ה|ים)?|דולק(?:ת|ים)?|פועל(?:ת|ים)?|פעיל(?:ה|ים)?|מופעלת?|ערה?)"""
        // “הפנס יידלק”, “יופעל וויי פיי”, “תשאיר את הפנס דלוק”
        say("""(?<own>.+?) (?:יופעלו?|תופעל|יי?דלק|תי?דלק|$STAYS $LIT)|(?:יופעל|תופעל) (?<what>.+)|$keep$ME2 (?:את )?(?<kept>.+?) $LIT""") { switch((this["own"] ?: this["what"] ?: this["kept"])!!)?.let { listOf(it.turn(true)) } }
        val DARK = """(?:כבוי(?:ה|ים)?|מכובה|מבוטלת?)"""
        say("""(?<own>.+?) (?:יי?כבה|תי?כבה|יושבת|תושבת|יבוטל|תבוטל|$STAYS $DARK)|(?:יבוטל|תבוטל|יושבת|תושבת) (?<what>.+)|$keep$ME2 (?:את )?(?<kept>.+?) $DARK""") { switch((this["own"] ?: this["what"] ?: this["kept"])!!)?.let { listOf(it.turn(false)) } }

        one("""(?:על |ל-?|ב)?(?:$DND|$PLANE|$SAVER|(?:מצב|עיצוב) (?:כהה|לילה|חשוך))""") { switch(whole.replace(Regex("^(?:על |ל-?(?!א)|ב)"), ""))?.turn(true) }

        one("""(?:(?:$on|$set|$bring)$ME2(?: את ה?$PHONE| אותו)? ?(?:את |על |ל-?|ב-?)?)?ה?(?:מצב|עיצוב|מראה|תצוגה|ערכת ה?נושא|ערכת ה?צבעים) ה?(?:בהירה?|יום)""") { Switch.DARK.turn(false) }
        one("""$save$ME2 ?(?:ב-?|את )?ה?(?:סוללה|חשמל|בטרי?יה|אנרגיה)""") { Switch.SAVER.turn(true) }

        // Which way the screen is turned, and how long it stays on
        val SCREEN = """(?:מסך|תצוגה|$PHONE)"""
        val WIDE = """(?:רוחב|אופקית?|שכיבה|מאוזנת?|לאנדסקייפ|landscape)"""
        one("""(?:$spin|$set|$bring|$lock|$keep|$on)$ME2(?: (?:את |על )?ה?$SCREEN| אותו)?(?: ל?היות)? ?(?:ל-?|ב-?|על |כש?)?(?:ה?מצב |ה?תצוגה )?(?:ל-?|ב-?)?(?<way>$WIDE|אורך|אנכית?|עומדת?|עמידה|מאונכת?|פורטרט|portrait)(?: בלבד)?|(?<mode>(?:מצב |תצוגה )ל?(?:רוחב|אורך|אופקית?|אנכית?))""") {
            Action.RotateScreen(if (Regex(WIDE).containsMatchIn((this["way"] ?: this["mode"])!!)) Turn.SIDEWAYS else Turn.UPRIGHT)
        }
        val SPINNING = """(?:סיבוב|רוטציה|רוטציית|כיוון)(?: (?:של )?ה?$SCREEN)?(?: ה?אוטומטי)?"""
        one("""(?:$lock|$stop)$ME2 (?:את )?ה?$SPINNING|(?:$run|$on)$ME2 (?:את )?נעילת ה?$SPINNING|(?:ש?ה)?מסך (?:לא|שלא) (?:יסתובב|מסתובב)|(?:אל|לא) (?:תסובבי? (?:את )?ה?מסך|(?:תן|תני|תיתן|תתני) למסך להסתובב)""") { Action.RotateScreen(Turn.UPRIGHT) }
        one("""(?:$free|$bring)$ME2 (?:את )?(?:נעילת )?ה?$SPINNING|(?:$off|$open)$ME2 (?:את )?נעילת ה?$SPINNING|(?:$bring|$set)$ME2 (?:את )?ה?$SCREEN (?:ל|על |ב)-?(?:מצב )?ה?(?:סיבוב|רוטציה) ה?אוטומטית?|(?:תן|תני|תיתן|תתני|לתת) למסך להסתובב|(?:ש?ה)?מסך יסתובב(?: (?:לבד|אוטומטית|חופשי|עם ה$PHONE))?""") { Action.RotateScreen(Turn.WITH_PHONE) }
        one("""$spin$ME2(?: (?:את )?ה?$SCREEN| אותו)?""") { Action.RotateScreen(Turn.SIDEWAYS) }
        val FOR = """(?: (?:ל-?|למשך |במשך |עוד )"""
        one("""(?:$keep|$set|$on)$ME2 (?:את )?ה?$SCREEN(?: תמיד)? $LIT(?: (?:כל הזמן|תמיד))?$FOR(?<long>$LONG))?|(?:ש-?)?ה?$SCREEN (?:(?:תמיד )?(?:יישאר|ישאר|נשאר|יהיה|תישאר|תהיה)|תמיד)(?: תמיד)? $LIT(?: (?:כל הזמן|תמיד))?$FOR(?<stays>$LONG))?|""" +
            """(?:ש-?)?ה?$SCREEN (?:לא|שלא|אף פעם לא|לעולם לא) (?:יי?כבה|נכבה|יי?נעל|ננעל|ילך לישון)|(?:אל|לא|שלא|אף פעם אל|לעולם אל) (?:תכבה|תכבי|לכבות|תנעל|תנעלי) (?:את |לי את )?ה?מסך|(?:אל|לא|שלא) (?:תיתן|תתן|תתני|תן|תני|לתת) למסך (?:להיכבות|לכבות|להינעל)""") {
            Action.ScreenTimeout((this["long"] ?: this["stays"])?.let { seconds(it) ?: return@one null } ?: 0)
        }
        one("""(?:$off$ME2 (?:את )?ה?(?:מסך|תצוגה)|ה?(?:מסך|תצוגה) (?:יי?כבה|תי?כבה|יי?נעל|תי?נעל)) (?:אחרי|לאחר|כעבור|תוך) (?<after>$LONG)(?: (?:של |בלי |ללא )?(?:חוסר )?(?:פעילות|שימוש))?|""" +
            """(?:(?:$set|$raise|$lower)$ME2 )?(?:את )?(?:ה?זמן (?:עד )?(?:כיבוי|נעילת|ה)? ?ה?מסך|ה?כיבוי ה?אוטומטי של ה?מסך|כיבוי (?:אוטומטי של )?ה?מסך(?: ה?אוטומטי)?|ה?טיים ?אאוט(?: של ה?מסך)?|פסק ה?זמן של ה?מסך) ?(?:ל-?|אחרי |על |ב-?)?(?<set>$LONG|אף פעם(?: לא)?|לעולם לא)""") {
            Action.ScreenTimeout((this["after"] ?: this["set"])!!.let { if ("אף פעם" in it || "לעולם" in it) 0 else seconds(it) ?: return@one null })
        }

        // The screen
        val BRIGHT = """(?:בהירות(?: ה?מסך| של ה?מסך)?|תאורת ה?מסך)"""
        one("""(?:(?:$raise|$lower|$dim|$set|$bring|$keep)$ME2 )?$IT$BRIGHT(?: (?:יעלה|תעלה|ירד|תרד|יהיה|תהיה))?(?: (?<how>.+))?""") { Action.Brightness(much(this["how"]) ?: return@one null) }
        one("""(?:$dim|$lower)$ME2 ${IT}מסך(?: (?<how>.+))?""") { if (byHowMuch(this["how"])) null else Action.Brightness(this["how"]?.let { level(it) ?: return@one null } ?: about(20)) }
        one("""(?:תבהירי?|הבהר|להבהיר)$ME2 ${IT}מסך(?: (?<how>.+))?""") { if (byHowMuch(this["how"])) null else Action.Brightness(this["how"]?.let { level(it) ?: return@one null } ?: about(80)) }
        one("""$lock$ME2(?: $IT(?:$PHONE|מסך))?|$off$ME2 ${IT}מסך""") { Action.LockScreen }
        one("""(?:(?:$set|$shoot|קחי?|תיקחי?)$ME2 )?(?:צילום|צילומי|תצלום|תמונת) ?(?:של )?ה?מסך|$shoot$ME2 ${IT}מסך|(?:(?:$set|$shoot|קחי?)$ME2 )?(?:סקרי[ין]?ן? ?שוט|screen ?shot)""") { Action.TakeScreenshot }

        // The notification that started it
        val NOTICE = """(?:אותה|אותו|אותן|(?:את )?זה|מ?(?:את )?(?:כל )?ה?(?:התראות|התראה|נוטיפיקציות|נוטיפיקציה)(?: ה?(?:זאת|זו|הזאת|הזו|חדשה))?|(?:את )?ההודעה(?: ה?(?:זאת|זו))?)"""
        val AT_ONCE = """(?: (?:מה?מסך|מיד|מייד|ישר|עכשיו|שוב))*"""
        one("""(?:$hide|$HIDE)$ME2(?: $NOTICE)?$AT_ONCE(?: (?:ל-?|למשך |במשך |לעוד |עד עוד )(?<long>$LONG))?|(?:תמחקי?|מחקי?|למחוק|תבטלי?|בטלי?|$close)$ME2 (?:את )?ה?(?:התראה|נוטיפיקציה)$AT_ONCE""") { hide(this["long"]?.let { seconds(it) }) }
        one("""$defer$ME2(?: $NOTICE)?(?: (?:ל-?|ב-?|בעוד |לעוד |למשך )(?<long>$LONG)| (?:לאחר כך|אחר כך|למאוחר יותר|למועד מאוחר יותר|לאחר מכן))?|(?:(?:$set|$run)$ME2 )?(?:נודניק|סנוז|snooze)(?: (?:ל-?|של |ב-?|למשך )(?<nap>$LONG))?|(?:$show|$remind|$bring)$ME2 (?:אותה|אותו|אותן|את ה(?:התראה|הודעה))(?: (?:שוב|אליי?|לי|חזרה|בחזרה))* (?:ב?עוד|אחרי|לאחר|כעבור|תוך) (?<again>$LONG)(?: שוב)?""") {
            hide((this["long"] ?: this["nap"] ?: this["again"])?.let { seconds(it) }, later = true)
        }

        // “תעלים אותה ושתחזור אחרי שעה”
        one("""(?:ש-?)?(?:תחזור|תופיע|תקפוץ)(?: (?:שוב|אליי?|לי))* (?:ב?עוד|אחרי|לאחר|כעבור) (?<again>$LONG)""") { if (before.lastOrNull() is Action.HideNotification) hide(seconds(this["again"]!!)) else null }

        // What came in
        val TELL = """(?:$say|$read|$notify|$show|$set)(?: לי| לנו)?(?: בקול(?: רם)?)?(?: את)?"""
        val THAT = """(?:אותו|אותה|אותם|אותן|את זה|זה|(?:את )?ה?(?:תוכן )?(?:של )?ה?(?:הודעה|הודעות|מייל|אימייל|מסרון|סמס|וואטסאפ|התראה|תוכן|טקסט|נושא)(?: ה?(?:זאת|הזאת|הזו|חדשה|המלאה))?|מה (?:שכתוב|כתוב|כתבו|כתבה|כתב|נכתב|נאמר)(?: (?:שם|בה|בו|לי|בהודעה|במייל))?)"""
        one("""$play(?: לי| לנו)? $THAT(?: לי| לנו)?""") { if (trigger is Trigger.Message || trigger is Trigger.Email || trigger is Trigger.Notification) Action.Speak(whatCame()) else null }
        one("""(?:$say|$read)(?: לי| לנו)?(?: בקול(?: רם)?)? $THAT(?: לי| לנו)?(?: בקול(?: רם)?)?|$read(?: לי| לנו)?(?: בקול(?: רם)?)?""") { if (trigger is Trigger.Message || trigger is Trigger.Email || trigger is Trigger.Notification) Action.Speak(whatCame()) else null }
        val CALLS = """מי (?:(?:זה )?(?:מתקשרת?|התקשרה?|מצלצלת?|צלצלה?|מטלפנת?|חיפשה?|חייגה?))(?: (?:אליי?|לי|אותי|עכשיו))*"""
        one("""(?:$show|$remind|$notify|$send)(?: לי| לנו)?(?: (?:התראה|הודעה|תזכורת)(?: עם| על)?)? $CALLS""") { Action.ShowNotification(whoCame()) }
        one("""$TELL (?:$CALLS|(?:את )?(?:ה?שם (?:של )?)ה?(?:מתקשרת?|מצלצלת?)|ממי ה?שיחה|מי (?:זה|השולחת?|שולחת?|שלחה?|כתבה?|כותבת?|כתב|סימסה?)(?: (?:אותה|אותו|לי|את זה|את ה?הודעה|ה?הודעה))*|ממי (?:זה|זו|היא|הוא|ה?הודעה|ה?מייל|קיבלתי(?: הודעה)?)(?: הגיעה?| נשלחה?| באה?)?|(?:את )?שם ה?שולחת?)""") { Action.Speak(whoCame()) }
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
        one("""(?:$record|(?:$set|$run)$ME2 הקלטה)$ME2(?: (?:את )?ה?(?:קול|אודיו|סאונד|שמע|הקלטת קול|הקלטה|מה שאני אומרת?|סביבה))?(?: ?(?:במשך |למשך |של |ל-?)?(?<long>$LONG))?""") { Action.RecordAudio(this["long"]?.let { seconds(it) }?.let { within(3..60, it) } ?: 10) }

        // The web and the way
        val URL = """(?:https?://)?[\p{L}\d-]+(?:\.[\p{L}\d-]+)+(?:[/?#]\S*)?"""
        one("""(?:$open|$show|$set|$on|כנסי?|תיכנסי?|תכנסי?)$ME2 ?(?:את |ל)?(?:ה?(?:אתר|דף|כתובת|קישור|לינק) )?(?:של )?(?:\p{L}+ )?(?<url>$URL)""") { Action.OpenUrl(this["url"]!!.let { if ("://" in it) it else "https://$it" }) }
        one("""$look$ME2(?: את)? ?(?:ב-?(?:יוטיוב|youtube) (?<tube>.+)|(?<tubes>.+) ב-?(?:יוטיוב|youtube))""") { searchYouTube((this["tube"] ?: this["tubes"])!!) }
        one("""$look$ME2(?: ב-?(?:אינטרנט|גוגל|רשת|google|נט))?(?: את)? (?<q>.+?)(?: ב-?(?:אינטרנט|גוגל|google))?""") { search(this["q"]!!) }
        val GUIDE = """(?:וו?יי?ז|waze|ה?גוגל מפות|מפות גוגל|מפות|google maps|גוגל מאפס)"""
        val WITH = """(?:ב|עם |דרך |באמצעות |בעזרת )-?"""
        // “תנווט עם ווייז לתל אביב”, “תנווט לתל אביב עם ווייז”
        one("""$steer$ME2 (?:$WITH(?<first>$GUIDE) (?:(?:ל|אל )-?|(?=הביתה))|(?:ל|אל )-?|(?!עם |דרך |באמצעות |בעזרת |$WITH$GUIDE))(?<to>.+?)(?: $WITH(?<app>$GUIDE))?""") {
            val place = this["to"]!!
            if (Regex("^(?:את|לי)$R|^$GUIDE$").containsMatchIn(place.lowercase())) null else navigate(place, (this["first"] ?: this["app"])?.lowercase()?.let { Regex("וו?יי?ז|waze").matches(it) } == true)
        }

        // Messages
        val SPEECH = """(?:ש-?(?=(?:אני|אנחנו|אתה|את|הוא|היא|הם|יש|אין|צריכה?|זה|זאת|לא|כבר|עוד|מחר|היום|הגיע|הגעתי|אפשר|נגמרה?|הכל|ה\p{L}+)$R))?"""
        val NAME = """(?!(?:י|נו|ך)$R)[\p{L}'-]+(?: שלי)?|\+?\d[\d -]{4,}\d"""
        val TEXTS = """(?:הודעת (?:טקסט|$SMS)|$SMS|הודעה)"""
        // “… בוואטסאפ”: Cuelet can't send there without a tap, so it stays in what isn't understood.
        val HERE = """(?! ?(?:ב|דרך )-?ה?(?:$WA|$TG))"""
        one("""$answer(?: (?:לו|לה|להם|לי|אוטומטית|בחזרה|חזרה|על ה?הודעה|להודעה|להודעות|למסרון|לסמס|לוואטסאפ|לשולח|בהודעה|עם|ל-?\p{L}+(?= (?:ש(?!ל)|עם ))|:))*:? $SPEECH(?<text>.+)|(?:$send|$bring)(?: לו| לה| להם)? (?:תשובה|הודעה חזרה|הודעה בחזרה)(?: (?:אוטומטית|עם|שאומרת))*:? $SPEECH(?<reply>.+)""") {
            val text = words(if (has("text")) "text" else "reply")
            // “תענה לדנה כן”, where Dana wrote it
            val to = (trigger as? Trigger.Message)?.senders.orEmpty().joinToString("|", transform = Regex::escape)
            if (own(text.removePrefix("ל")) || Regex("ל-?ה?(?:$PHONE|$CALL|דלת)(?: .*)?").matches(text)) null
            else Action.Reply(if (to.isEmpty()) text else text.replace(Regex("^ל-?(?:$to) | ל-?(?:$to)$"), ""))
        }
        one("""$answer(?: (?:לו|לה|להם|אוטומטית|להודעה))*""") { open = true; Action.Reply() }
        one("""$send $TEXTS$HERE(?! ל-?$NAME)(?: (?:שאומרת|שכתוב בה|עם ה?טקסט|עם))?:? $SPEECH(?<text>.+)""") { sms(null, words("text")) }
        one("""$send ל-?(?<who>$NAME) $TEXTS$HERE(?: (?:שאומרת|שכתוב בה|עם ה?טקסט|עם))?:? $SPEECH(?<text>.+)|$send $TEXTS ל-?(?<whom>$NAME)$HERE(?: (?:שאומרת|שכתוב בה|עם ה?טקסט|עם))?:? $SPEECH(?<words>.+)|$send ל-?(?<one>$NAME):? (?=ש|[${Reader.QUOTES}])$SPEECH(?<said>.+)|(?:תסמסי?|סמסי?|לסמס) ל-?(?<to>$NAME):? $SPEECH(?<sms>.+)""") {
            sms((this["who"] ?: this["whom"] ?: this["one"] ?: this["to"])!!, words(listOf("text", "words", "said", "sms").first { has(it) }))
        }
        one("""$send(?: ל-?(?<who>$NAME))? $TEXTS(?: ל-?(?<whom>$NAME))?|(?:תסמסי?|סמסי?|לסמס) ל-?(?<to>$NAME)""") { open = true; sms(this["who"] ?: this["whom"] ?: this["to"], "") }

        // Said and shown
        // “תודיע לי אם …”: that is what has to happen first, and no text
        val asks = Regex("^\\S+ (?:לי|לנו|אותי) (?:אם |(?:אחרי|לאחר) $LONG$)")
        // “תזכיר לי בעוד עשר דקות ל…”
        say("""$remind(?: לי| לנו)? (?:בעוד|עוד|תוך|כעבור|אחרי) (?<long>$LONG) (?:על |$SPEECH)?(?<text>.+)|$remind(?: לי| לנו)? (?:על |$SPEECH)?(?<what>.+) (?:בעוד|עוד|תוך|כעבור) (?<after>$LONG)""") {
            val seconds = seconds((this["long"] ?: this["after"])!!) ?: return@say null
            val what = words(if (has("text")) "text" else "what")
            if (seconds <= 3600) listOf(Action.Wait(seconds), Action.ShowNotification(what)) else listOf(Action.StartTimer(seconds, what))
        }
        one("""$remind(?: לי| לנו)? (?:על |$SPEECH)?(?!(?:לי|לנו)$)(?<text>.+)|(?:(?:$set|$show|$send|תוסיפי?|הוסף)$ME2 )?ה?תזכורת(?: (?:על |ש-?))?:? ?(?<what>.+)""") {
            if (asks.containsMatchIn(whole)) null else Action.ShowNotification(words(if (has("text")) "text" else "what")).also { listing = it.title.startsWith("ל") }
        }
        one("""(?:(?:$show|$set)$ME2|$send(?: (?:לי|לנו)|(?! (?:את )?ה?הודעה))) (?:את )?ה?(?:התראה|הודעה|פופ-?אפ|פתק|נוטיפיקציה)(?: (?:על ה?מסך|למסך))?(?: (?:שאומרת|שכתוב בה|עם ה?(?:טקסט|מילים)|עם|על))?:? $SPEECH(?<text>.+)|ה?התראה(?: (?:שאומרת|עם|על))?:? (?<note>.+)""") { Action.ShowNotification(words(if (has("text")) "text" else "note")) }
        one("""(?:$show|$send|$set)$ME2 (?:התראה|הודעה|תזכורת|נוטיפיקציה)|(?:$notify|$remind|$say)(?: לי| אותי| לנו)?""") { open = true; Action.ShowNotification(cause) }
        one("""$notify(?: לי| אותי| לנו)?(?: (?:על|כי|בהתראה))?:? $SPEECH(?<text>.+)""") { if (asks.containsMatchIn(whole)) null else Action.ShowNotification(words("text")) }
        one("""(?:$say|$read)(?: לי| לנו| להם)?(?: בקול(?: רם)?)?(?: את ה(?:מילים|משפט|טקסט))?:? $SPEECH(?<text>.+?)(?: בקול(?: רם)?)?""") { if (own(this["text"]!!) || asks.containsMatchIn(whole)) null else Action.Speak(words("text")) }
        one("""$copy(?: לי)?(?: ללוח)?(?: את ה(?:מילים|משפט|טקסט|מספר(?= [\d+*]))(?! של |$)| את)?:? (?<text>.+?)(?: ללוח)?""") { Action.CopyToClipboard(words("text")) }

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

    /** “תקריא את ההודעות שלי”: the ones that come in, and not these words. */
    private fun own(text: String) = Regex("(?:את )?(?:כל )?ה?(?:הודעות(?: ה?$CHAT)?|הודעה|$CHAT|$MAIL|$CALL|התראות|התראה|נוטיפיקציות|טקסטים)(?: (?:שלי|ה?חדשות|ה?חדשה|ה?נכנסות|ה?אחרונות|ה?אחרונה|ש.*))*").matches(text)
    override val delayed = rule("""(?<what>.+?) (?:ב?עוד|תוך|כעבור|אחרי|לאחר) (?:בערך |כ-? ?)?(?<long>$LONG)""") { this["what"]!! to within(1..3600, seconds(this["long"]!!) ?: return@rule null) }
    override val lasting = rule("""(?<what>.+?) (?:למשך |במשך |לזמן של |ל-?)(?<long>$LONG)""") { this["what"]!! to (seconds(this["long"]!!)?.takeIf { it <= 3600 } ?: return@rule null) }
    override val names = listOf(
        rule<String>("""[\s,.;]*ו?(?:תקראי?|קראי?|תקרא|קרא) (?:לו|לזה|לקיצור(?: ה?זה)?|לאוטומציה(?: ה?זאת)?) (?<name>[${Reader.QUOTES}](?![^\s,.])|.+?)(?=$|(?<=[${Reader.QUOTES}])|[,.\n]| (?:ב?כל (?:יום|בוקר|ערב|לילה|פעם)|בכל|כש|כאשר|ברגע ש|אם|בשעה|ב-?\d))""") { this["name"] },
        rule<String>("""^(?:$FILL)?קיצור (?:בשם|שנקרא) (?<name>.+?)(?:,| (?=ש|כש|ו))""") { this["name"] },
    )

    private val THEN = """(?:ו?אז|ו?אחר כך|ו?אחרי זה|ו?אחרי כן|ו?לאחר מכן|ו?גם(?! (?:אם |כש|(?:ב|על )(?:מצב )?(?:שקט|השתקה|רטט)))|ו?בסוף|ו?לבסוף|ו?בנוסף|ואחרי(?! $LONG))"""
    /** Words that begin with the letter that is also the “and” */
    private const val WHOLE = """ו|ידאו|יטמי|יברצי|יזה|ילון|ילה|עד |עדה|תיק|רוד|רד$R|דאי|תודה|דוי"""
    override val between: Pattern = Pattern.compile(
        """[\s,.]+(?:(?:אה )?לא,? (?:סליחה|רגע|בעצם|התכוונתי)|בעצם|סליחה|התכוונתי|טעות)[\s,.]+(?:ל(?=$order))?|\s*(?:[\n;]|,|[.?!:](?=\s|$))\s*(?:$THEN\s+)*(?:ו-?(?=$order|$infinitive))?|\s+$THEN\s+(?:ו(?=$order))?|\s+(?:(?<and>ו)(?=ל(?!א ))|ו-?(?!$WHOLE|רבע$R|חצי$R|$NUM)(?=[\p{L}\p{N}]))""",
    )
}
