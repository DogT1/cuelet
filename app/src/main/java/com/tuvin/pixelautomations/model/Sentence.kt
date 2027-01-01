package com.tuvin.pixelautomations.model

import com.tuvin.pixelautomations.setup.apart
import com.tuvin.pixelautomations.setup.t
import com.tuvin.pixelautomations.setup.tie

/** The values an automation's sentences can hold. [label] stands in the sentence while nothing is chosen yet. */
enum class Slot(val label: String) {
    // Triggers
    EVENT("Event"), TIME("Time"), DAYS("Repeat"), BEFORE("When"), PLACE("Place"), DESTINATION("Destination"),
    HOURS("Time Range"), LEVEL("Level"), DEVICE("Device"), NETWORK("Network"), SENDER("Sender"), WORDS("Words"),
    APPS("App"), TAG("NFC tag"), WORKOUT("Workout type"), CALENDARS("Calendars"),

    // Actions and conditions
    TEXT("Text"), URL("Web address"), METHOD("Method"), SERVICE("Service"), ENTITY("Entity"), STREAM("Sound"), MODE("Mode"),
    LENGTH("Length"), COMMAND("Command"), AUTOMATION("Shortcut"), CONTACT("Contact"), PHONE("Phone number"), CAMERA("Camera"),
    RADIO("Switch"), CHOICES("Choices"), CONDITION("Condition"),
}

/** Part of a sentence: plain words, or with a [slot] a value that can be tapped. [blank]: nothing is chosen yet. */
data class Piece(val text: String, val slot: Slot? = null, val blank: Boolean = false)

typealias Sentence = List<Piece>

fun Sentence.text(): String =
    if (all { it.slot != null || it.text.isBlank() }) apart(joinToString("") { it.text }) // “GET example.com” reads as one
    else joinToString("") { if (it.slot == null) it.text else apart(it.text) }

/** A value in a sentence. An empty one shows what belongs there instead. */
fun value(slot: Slot, text: String, blank: Boolean = text.isBlank()): Piece = Piece(if (blank) t(slot.label) else text, slot, blank)

/** Where the varying words of [vary] go, inside a template. */
private const val HOLE = "\u0001"
private val holder = Regex("%02d:%02d|%(?:\\.\\d+)?[sdf](?:%%)?|%%|$HOLE")

/** [template] with [values] in its placeholders, cut at each of them. A percent sign belongs to its number. */
private fun fill(template: String, values: List<Any?>): Sentence = buildList {
    var at = 0
    var next = 0
    for (m in holder.findAll(template)) {
        val percent = if (m.value.endsWith("%%")) "%" else ""
        val pieces = if (m.value == "%%") listOf(Piece("%")) else when (val v = values[next++]) {
            is Piece -> listOf(v.copy(text = v.text + percent))
            is List<*> -> v.filterIsInstance<Piece>()
            else -> listOf(Piece("$v$percent"))
        }
        val words = tie(template.substring(at, m.range.first), pieces.text())
        if (words.isNotEmpty()) add(Piece(words))
        addAll(pieces)
        at = m.range.last + 1
    }
    if (at < template.length) add(Piece(template.substring(at)))
}

/** The sentence [english] in the app's language with [values] in it: pieces, whole sentences or plain text. */
fun say(english: String, vararg values: Any?): Sentence = fill(t(english), values.toList())

private val wordOrValue = Regex("%02d:%02d|%(?:\\.\\d+)?[sdf](?:%%)?|(?:[^\\s%]|%%)+|\\s+")

/**
 * A sentence that comes in [variants], such as “When Battery Saver is turned on” and “… turned off”. The words in which
 * they differ are the value of [slot], in every language, so a tap on “on” offers the others. [chosen] is the variant shown.
 */
fun vary(slot: Slot, chosen: Int, variants: List<String>, vararg values: Any?): Sentence {
    val all = variants.map { v -> wordOrValue.findAll(t(v)).map { it.value }.toList() }
    val shortest = all.minOf { it.size }
    var head = 0
    while (head < shortest && all.all { it[head] == all[0][head] }) head++
    var tail = 0
    while (tail < shortest - head && all.all { it[it.size - 1 - tail] == all[0][all[0].size - 1 - tail] }) tail++
    // Every variant needs a word of its own to tap: “I'm on a call” and “I'm not on a call” differ in “on” and “not on”.
    fun own(words: List<String>) = words.subList(head, words.size - tail)
    while (all.any { own(it).all(String::isBlank) } && (tail > 0 || head > 0)) if (tail > 0) tail-- else head--

    val words = all[chosen]
    var mine = own(words)
    if (mine.any { it.startsWith("%") && it != "%%" }) return fill(t(variants[chosen]), values.toList())
    // Spaces, and a prefix that belongs to the next value (Hebrew “ל-20%”), stay outside.
    val before = mine.takeWhile(String::isBlank)
    mine = mine.drop(before.size)
    val after = mine.takeLastWhile(String::isBlank).ifEmpty { mine.takeLast(1).filter { it.endsWith("-") && mine.size > 1 } }
    mine = mine.dropLast(after.size)
    val gap = mine.takeLastWhile(String::isBlank)
    mine = mine.dropLast(gap.size)
    val template = (words.take(head) + before + HOLE + gap + after + words.takeLast(tail)).joinToString("")
    val count = holder.findAll(template.substringBefore(HOLE)).count { it.value != "%%" }
    val filled = values.toMutableList<Any?>().apply { add(count, Piece(mine.joinToString(""), slot)) }
    return fill(template, filled)
}
