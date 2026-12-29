package com.tuvin.pixelautomations.ui

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.withStyle
import com.tuvin.pixelautomations.model.Detail

/** What can be inserted into the texts of the automation that is being edited: first what its trigger tells, then what is always known. */
val LocalDetails = staticCompositionLocalOf<List<List<Detail>>> { emptyList() }

/** Shows the marks of details in a text as their names, in [color]. The cursor stands before or behind one, never in it. */
data class DetailNames(private val color: Color) : VisualTransformation {
    private class Shown(val from: Int, val to: Int, val start: Int, val end: Int)

    override fun filter(text: AnnotatedString): TransformedText {
        val names = mutableListOf<Shown>()
        val out = buildAnnotatedString {
            var at = 0
            for (m in Detail.marks.findAll(text.text)) {
                append(text.text, at, m.range.first)
                val start = length
                withStyle(SpanStyle(color)) { append("\u2068${Detail.of(m.value).shown}\u2069") } // the marks keep a Hebrew name from mixing up the text around it
                at = m.range.last + 1
                names += Shown(m.range.first, at, start, length)
            }
            append(text.text, at, text.length)
        }
        // A place inside of one becomes a place inside of the other. Where the cursor goes from there, [tidy] decides.
        return TransformedText(out, object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int {
                val name = names.lastOrNull { it.from < offset } ?: return offset
                return if (offset < name.to) name.start + 1 else offset - name.to + name.end
            }

            override fun transformedToOriginal(offset: Int): Int {
                val name = names.lastOrNull { it.start < offset } ?: return offset
                return if (offset < name.end) name.from + 1 else offset - name.end + name.to
            }
        })
    }
}

/**
 * What was typed into a field that had [old] in it, with every detail whole or gone: when a letter of one is deleted, all of it
 * goes. The cursor passes over one in one step.
 */
fun TextFieldValue.tidy(old: TextFieldValue): TextFieldValue {
    if (Detail.marks.replace(text, "").any { it in "⟦⟧" }) {
        val from = old.text.commonPrefixWith(text).length
        val same = old.text.drop(from).commonSuffixWith(text.drop(from)).length
        val to = old.text.length - same
        val cut = Detail.marks.findAll(old.text).filter { it.range.first < to && it.range.last >= from && (it.range.first < from || it.range.last >= to) }.toList()
        if (cut.isNotEmpty()) {
            val start = minOf(from, cut.first().range.first)
            val typed = text.substring(from, text.length - same)
            return TextFieldValue(old.text.take(start) + typed + old.text.drop(maxOf(to, cut.last().range.last + 1)), TextRange(start + typed.length))
        }
    }
    val marks = Detail.marks.findAll(text).toList()
    fun around(at: Int) = marks.firstOrNull { at > it.range.first && at <= it.range.last }?.range
    val (start, end) = around(selection.start) to around(selection.end)
    return when {
        start == null && end == null -> this
        selection.collapsed -> copy(selection = TextRange(if (selection.end < old.selection.end) end!!.first else end!!.last + 1))
        // A selection takes in the whole of what it touches.
        else -> copy(
            selection = if (selection.reversed) TextRange(start?.let { it.last + 1 } ?: selection.start, end?.first ?: selection.end)
            else TextRange(start?.first ?: selection.start, end?.let { it.last + 1 } ?: selection.end),
        )
    }
}

/** Where the cursor belongs if [text] is this one with a detail inserted at the cursor: behind that. Null if it is another text. */
fun TextFieldValue.behindInserted(text: String): TextRange? {
    val end = text.length - (this.text.length - selection.max)
    if (end <= selection.min || !Detail.marks.matches(text.substring(selection.min, end))) return null
    return TextRange(end).takeIf { text == this.text.replaceRange(selection.min, selection.max, text.substring(selection.min, end)) }
}

/** The text with [detail] in place of what is [selected], or where the cursor stands. */
fun String.with(detail: Detail, selected: TextRange): String =
    replaceRange(selected.min.coerceAtMost(length), selected.max.coerceAtMost(length), detail.mark)
