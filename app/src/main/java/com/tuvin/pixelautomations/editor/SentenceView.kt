package com.tuvin.pixelautomations.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tuvin.pixelautomations.model.Piece
import com.tuvin.pixelautomations.model.Sentence
import com.tuvin.pixelautomations.model.Slot
import com.tuvin.pixelautomations.setup.apart
import com.tuvin.pixelautomations.setup.t
import com.tuvin.pixelautomations.ui.Choices
import com.tuvin.pixelautomations.ui.signals

private const val QUOTES = "“”„«»\"״"
private val quoteBefore = Regex("[$QUOTES]\\s*$")
private val quoteAfter = Regex("^\\s*[$QUOTES]")
private val space = Regex("\\s+")

/**
 * A sentence cut where a line may end: at its spaces. Whatever touches a value, such as a comma or the Hebrew “ל-”, stays
 * with it. The quotes around a value are left out, because its background already sets it apart.
 */
fun clusters(sentence: Sentence): List<List<Piece>> {
    val done = mutableListOf<List<Piece>>()
    var open = mutableListOf<Piece>()
    fun close() {
        if (open.isNotEmpty()) done += open
        open = mutableListOf()
    }
    // A quote on one side only belongs to the words there, such as “Do Not Disturb” in Hebrew.
    fun quoted(i: Int) = sentence.getOrNull(i)?.slot != null &&
        sentence.getOrNull(i - 1)?.text?.contains(quoteBefore) == true && sentence.getOrNull(i + 1)?.text?.contains(quoteAfter) == true
    sentence.forEachIndexed { i, piece ->
        if (piece.slot != null) {
            open += piece
            return@forEachIndexed
        }
        var words = piece.text
        if (quoted(i + 1)) words = words.replace(quoteBefore, "")
        if (quoted(i - 1)) words = words.replace(quoteAfter, "")
        words.split(space).forEachIndexed { n, word ->
            if (n > 0) close()
            if (word.isNotEmpty()) open += Piece(word)
        }
    }
    close()
    return done
}

/**
 * A sentence whose values can be tapped. A value with a few [options] shows them right there, the others call [onOpen].
 * [missing]: the values without which it can't work, marked in red. [start], a symbol, stands in front of the first word like
 * a word of its own, and [end] behind the last one, never alone on a line. A screen reader only meets the values here; the
 * sentence as a whole is up to the card around it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> SentenceView(
    sentence: Sentence, current: T, options: (Slot) -> Options<T>?, onPick: (T) -> Unit, onOpen: (Slot) -> Unit,
    modifier: Modifier = Modifier, missing: Set<Slot> = emptySet(), start: (@Composable () -> Unit)? = null, end: (@Composable () -> Unit)? = null,
) = CompositionLocalProvider(LocalTextStyle provides MaterialTheme.typography.titleLarge) {
    // By the size of the letters: Android enlarges big text less than small text, so a line in sp would come out too low.
    val letters = with(LocalDensity.current) { 20.sp.toDp() }
    val parts = clusters(sentence)
    FlowRow(modifier, Arrangement.spacedBy(letters / 4), Arrangement.spacedBy(5.dp)) {
        parts.forEachIndexed { i, cluster ->
            // Next to a value there is a little more room. It stands behind a word, or a line that begins with a value would be indented.
            val byValue = i < parts.lastIndex && (cluster.last().slot != null || parts[i + 1].first().slot != null)
            Row(
                Modifier.align(Alignment.CenterVertically).heightIn(min = letters * 1.3f).padding(end = if (byValue) 3.dp else 0.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (i == 0) start?.invoke()
                // A comma or a short word next to a value leaves the rest of the line to it.
                val byItself = cluster.none { it.slot != null }
                cluster.forEach { piece ->
                    if (piece.slot == null) Text(piece.text, (if (byItself) Modifier.weight(1f, fill = false) else Modifier).clearAndSetSemantics {})
                    else Box(Modifier.weight(1f, fill = false)) {
                        Value(piece, piece.slot in missing, current, options(piece.slot), onPick) { onOpen(piece.slot) }
                    }
                }
                if (i == parts.lastIndex) end?.invoke()
            }
        }
    }
}

@Composable
private fun <T> Value(piece: Piece, missing: Boolean, current: T, options: Options<T>?, onPick: (T) -> Unit, onOpen: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.extraSmall
    val label = t(piece.slot!!.label)
    val spoken = if (piece.blank) "$label, ${t("Not set")}" else "${piece.text}, $label"
    var open by remember { mutableStateOf(false) }
    Box {
        Text(
            apart(piece.text), color = if (missing) colors.error else if (piece.blank) MaterialTheme.signals.blank else colors.onPrimaryContainer,
            maxLines = 4, overflow = TextOverflow.Ellipsis,
            // Whatever its script, a value is as high as its line.
            style = LocalTextStyle.current.copy(lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)),
            modifier = Modifier.clip(shape).background(colors.primaryContainer)
                .then(if (missing) Modifier.border(1.5.dp, colors.error, shape) else Modifier)
                .clickable(role = if (options == null) Role.Button else Role.DropdownList) { if (options == null) onOpen() else open = true }
                .semantics { contentDescription = spoken }
                .padding(horizontal = 7.dp),
        )
        if (options != null) Choices(open, options, current, onClose = { open = false }, onPick = onPick)
    }
}
