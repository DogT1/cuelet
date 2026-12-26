package com.tuvin.pixelautomations.setup

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

/** The app's language setting. SYSTEM follows the phone's language. */
enum class AppLanguage { SYSTEM, ENGLISH, HEBREW, RUSSIAN, GERMAN, FRENCH, SPANISH, ITALIAN }

/**
 * Small in-app translation layer: UI text is written in English and wrapped in [t]; other languages come from
 * their own string maps. Any string without a translation falls back to English, so a partially translated
 * language still works. Switching language is instant: Compose reads [active], which is snapshot state.
 */
object I18n {
    private const val PREFS = "settings"
    private const val KEY = "language"

    var setting by mutableStateOf(AppLanguage.SYSTEM)
        private set

    /** True while the app shows Hebrew (right-to-left). */
    var hebrew by mutableStateOf(false)
        private set

    /** For dates and the names of days: the app's language, whatever the phone's own is. */
    var locale: Locale by mutableStateOf(Locale.ENGLISH)
        private set

    /** The active language's map, or null for English. Snapshot state so `t()` recomposes on change. */
    private var active by mutableStateOf<Map<String, String>?>(null)

    private fun stringsFor(language: AppLanguage): Map<String, String>? = when (language) {
        AppLanguage.HEBREW -> HebrewStrings.map
        AppLanguage.RUSSIAN -> RussianStrings.map
        AppLanguage.GERMAN -> GermanStrings.map
        AppLanguage.FRENCH -> FrenchStrings.map
        AppLanguage.SPANISH -> SpanishStrings.map
        AppLanguage.ITALIAN -> ItalianStrings.map
        else -> null // English, or SYSTEM that resolved to English
    }

    /** The phone's language → one of ours (Android reports Hebrew as "he", older code "iw"). */
    private fun forLocale(): AppLanguage = when (Locale.getDefault().language) {
        "he", "iw" -> AppLanguage.HEBREW
        "ru" -> AppLanguage.RUSSIAN
        "de" -> AppLanguage.GERMAN
        "fr" -> AppLanguage.FRENCH
        "es" -> AppLanguage.SPANISH
        "it" -> AppLanguage.ITALIAN
        else -> AppLanguage.ENGLISH
    }

    fun load(ctx: Context) {
        val saved = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
        apply(saved?.let { runCatching { AppLanguage.valueOf(it) }.getOrNull() } ?: AppLanguage.SYSTEM)
    }

    fun set(ctx: Context, language: AppLanguage) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, language.name).apply()
        apply(language)
    }

    private fun apply(language: AppLanguage) {
        setting = language
        val effective = if (language == AppLanguage.SYSTEM) forLocale() else language
        hebrew = effective == AppLanguage.HEBREW
        locale = Locale.forLanguageTag(
            when (effective) {
                AppLanguage.HEBREW -> "he"
                AppLanguage.RUSSIAN -> "ru"
                AppLanguage.GERMAN -> "de"
                AppLanguage.FRENCH -> "fr"
                AppLanguage.SPANISH -> "es"
                AppLanguage.ITALIAN -> "it"
                else -> "en"
            },
        )
        active = stringsFor(effective)
    }

    /** Whether every text is there. The other languages show English where they have none. */
    val complete: Boolean get() = active == null || hebrew

    /** [english] as it is in every language: to know it again in the log. */
    fun inAllLanguages(english: String): List<String> = (listOf(english) + AppLanguage.entries.mapNotNull { stringsFor(it)?.get(english) }).distinct()

    /** The start of the text made from [english], up to its first value, in every language. */
    fun startsOf(english: String): List<String> =
        inAllLanguages(english).map { it.substringBefore('%').trim().removeSuffix("-") }.filter { it.isNotEmpty() }.distinct()

    /** For tests: force Hebrew (true) or English (false) without Android. */
    fun useForTest(hebrewOn: Boolean) {
        hebrew = hebrewOn
        locale = Locale.forLanguageTag(if (hebrewOn) "he" else "en")
        active = if (hebrewOn) HebrewStrings.map else null
    }

    fun t(english: String, vararg args: Any?): String {
        val pattern = active?.get(english) ?: english
        return if (args.isEmpty()) pattern else tied(pattern, args).format(*args.map { if (it is String) apart(it) else it }.toTypedArray())
    }

    private val holder = Regex("%(?:0\\d)?(?:\\.\\d+)?[a-z]|%%")
    private fun tied(pattern: String, args: Array<out Any?>): String {
        if (!hebrew) return pattern
        var at = 0
        var next = 0
        return buildString {
            for (m in holder.findAll(pattern)) {
                val words = pattern.substring(at, m.range.first)
                append(if (m.value == "%%") words else tie(words, args.getOrNull(next++)?.toString().orEmpty())).append(m.value)
                at = m.range.last + 1
            }
            append(pattern, at, pattern.length)
        }
    }

    /** What goes in front of [text] to keep it together, see [apart]. Empty if it needs nothing. */
    internal fun mark(text: String): String {
        val toLeft = text.codePoints().toArray().map(Character::getDirectionality).mapNotNull {
            when (it) {
                Character.DIRECTIONALITY_RIGHT_TO_LEFT, Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> true
                Character.DIRECTIONALITY_LEFT_TO_RIGHT -> false
                else -> null
            }
        }
        return when {
            // The first letter decides how Android measures a line, and the last one how it reads the figures that follow.
            true in toLeft && false in toLeft -> if (toLeft.first() == hebrew && toLeft.last() == hebrew) "" else if (hebrew) "\u2067" else "\u2066"
            true in toLeft -> if (hebrew) "" else "\u2068"
            // Figures alone would be turned round, too.
            else -> if (hebrew && (toLeft.isNotEmpty() || text.any { it in "+(, " })) "\u2068" else ""
        }
    }
}

/** Shorthand used across the UI and labels. */
fun t(english: String, vararg args: Any?): String = I18n.t(english, *args)

/**
 * [text], a name or a value, for a place where the words run the other way. Two marks that can't be seen keep it together: without
 * them an English name in Hebrew had its question mark on the wrong side, and a phone number its plus sign. One with words of
 * both kinds runs like the app's language: without the marks a line broke too early, and the hours after the name changed places.
 */
fun apart(text: String): String = I18n.mark(text).let { if (it.isEmpty()) text else "$it$text\u2069" }

private val prefix = Regex("[בכלמש]-$")

/**
 * The [words] before [value]. A Hebrew prefix has a hyphen before figures and foreign words (“ל-20%”, “מ-Waze”), but not before a
 * Hebrew one (“מהעבודה”). It also has one where the two would melt into one (“ב-הבית”), because a name stays as it is.
 */
fun tie(words: String, value: String): String {
    val first = value.bare().firstOrNull()
    val melts = first == 'ה' && words.dropLast(1).lastOrNull() in "בכל".toList()
    return if (I18n.hebrew && first in 'א'..'ת' && !melts && prefix.containsMatchIn(words)) words.dropLast(1) else words
}

/** Figures that are read from left to right in every language, such as a place's coordinates with their minus signs. */
fun numbers(text: String): String = "\u2066$text\u2069"

/** The same without the marks of [apart], to keep it as a name or to search in it. */
fun String.bare(): String = filterNot { it in '\u2066'..'\u2069' }

/** Days in display order: Sunday first in Hebrew (Israeli week), Monday first in English. ISO numbers (1 = Monday). */
fun weekOrder(): List<Int> = if (I18n.hebrew) listOf(7, 1, 2, 3, 4, 5, 6) else (1..7).toList()

/** The full name of an ISO day number, for screen readers. */
fun dayName(isoDay: Int): String = DayOfWeek.of(isoDay).getDisplayName(TextStyle.FULL_STANDALONE, I18n.locale)

/** One-letter day name for an ISO day number. */
fun dayLetter(isoDay: Int): String =
    (if (I18n.hebrew) listOf("ב", "ג", "ד", "ה", "ו", "ש", "א") else listOf("M", "T", "W", "T", "F", "S", "S"))[isoDay - 1]
