package com.tuvin.pixelautomations.ui

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.tuvin.pixelautomations.model.Detail
import com.tuvin.pixelautomations.setup.apart
import com.tuvin.pixelautomations.setup.dayLetter
import com.tuvin.pixelautomations.setup.dayName
import com.tuvin.pixelautomations.setup.t
import com.tuvin.pixelautomations.setup.weekOrder
import kotlin.math.abs
import kotlin.math.roundToInt

private val corner = 12.dp
private val side = 16.dp

/** The white card behind rows. A card in a long list is drawn row by row: only its [first] and [last] rows are rounded. */
@Composable
fun Modifier.card(first: Boolean = true, last: Boolean = true): Modifier {
    val above = if (first) corner else 0.dp
    val below = if (last) corner else 0.dp
    val base = clip(RoundedCornerShape(above, above, below, below)).background(MaterialTheme.colorScheme.surfaceContainer)
    val rim = MaterialTheme.signals.rim ?: return base
    return base.drawWithContent {
        drawContent()
        // The edge of the whole card; what lies outside this row is cut off.
        val r = corner.toPx()
        val up = if (first) 0f else 2 * r
        val down = if (last) 0f else 2 * r
        drawRoundRect(rim, Offset(0f, -up), Size(size.width, size.height + up + down), CornerRadius(r), Stroke(2.dp.toPx()))
    }
}

private fun DrawScope.separator(color: Color, inset: Dp, y: Float) {
    val from = inset.toPx()
    val whole = size.width
    if (layoutDirection == LayoutDirection.Ltr) drawLine(color, Offset(from, y), Offset(whole, y), 0.5.dp.toPx())
    else drawLine(color, Offset(0f, y), Offset(whole - from, y), 0.5.dp.toPx())
}

/** One row of a card in a long list, with the line that separates it from the next. */
@Composable
fun CardRow(first: Boolean, last: Boolean, modifier: Modifier = Modifier, inset: Dp = side, content: @Composable () -> Unit) {
    val line = MaterialTheme.colorScheme.outlineVariant
    Box(
        modifier.fillMaxWidth().card(first, last).drawWithContent {
            drawContent()
            if (!last) separator(line, inset, size.height - 0.25.dp.toPx())
        },
    ) { content() }
}

/** Rows in one card, with a line between each two. [title] stands above, [note] explains below. */
@Composable
fun Group(modifier: Modifier = Modifier, title: String? = null, note: String? = null, inset: Dp = side, rows: @Composable () -> Unit) {
    Column(modifier.fillMaxWidth()) {
        if (title != null) GroupTitle(title)
        Lined(Modifier.card(), inset, rows)
        if (note != null) Note(note, Modifier.padding(top = 8.dp))
    }
}

/** Puts [rows] below each other with a line between each two that show something. */
@Composable
fun Lined(modifier: Modifier = Modifier, inset: Dp = side, rows: @Composable () -> Unit) {
    val line = MaterialTheme.colorScheme.outlineVariant
    var edges by remember { mutableStateOf(emptyList<Int>()) }
    Layout(rows, modifier.fillMaxWidth().drawWithContent { drawContent(); edges.forEach { separator(line, inset, it.toFloat()) } }) { parts, limits ->
        val placed = parts.map { it.measure(limits.copy(minHeight = 0)) }
        val tops = placed.runningFold(0) { y, p -> y + p.height }
        val found = placed.indices.filter { placed[it].height > 0 }.map { tops[it] }.drop(1)
        if (found != edges) edges = found
        layout(limits.maxWidth, tops.last()) { placed.forEachIndexed { i, p -> p.placeRelative(0, tops[i]) } }
    }
}

@Composable
fun GroupTitle(text: String, modifier: Modifier = Modifier) = Text(
    text, modifier.padding(start = side, end = side, top = 22.dp, bottom = 7.dp).semantics { heading() },
    style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
)

/** An explanation in small grey print. */
@Composable
fun Note(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) =
    Text(text, modifier.padding(horizontal = side), style = MaterialTheme.typography.bodySmall.copy(lineBreak = LineBreak.Heading), color = color)

/** The same inside a card, as a row of its own. */
@Composable
fun NoteRow(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) = Note(text, modifier.padding(vertical = 11.dp), color)

/** What all rows share: at least 48 high, more with large text. */
@Composable
private fun Line(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) = Row(
    modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = side, vertical = 9.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically, content = content,
)

/**
 * [label] at the start and [value] at the end; below each other when they don't fit next to each other. In a step that is
 * unfolded the labels are a little bolder, but never the values.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RowScope.LabelAndValue(label: String, value: String, valueColor: Color = MaterialTheme.colorScheme.onSurfaceVariant) =
    FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(apart(label), Modifier.padding(end = 16.dp))
        Text(apart(value), color = valueColor, fontWeight = FontWeight.Normal)
    }

@Composable
private fun RowScope.LabelAndNote(label: String, note: String?, color: Color = Color.Unspecified) = Column(Modifier.weight(1f)) {
    Text(apart(label), color = color, fontWeight = if (color == Color.Unspecified) null else FontWeight.Normal)
    if (note != null) Text(apart(note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun EndSymbol(icon: ImageVector, tint: Color, modifier: Modifier = Modifier) = Icon(icon, null, modifier.size(22.dp.withText()), tint = tint)

/**
 * [label] and [value], blue because a tap changes it. [blank]: nothing is chosen yet, [value] says what to do.
 * [problem]: what is missing, in red below.
 */
@Composable
fun ValueRow(label: String, value: String, blank: Boolean = false, problem: String? = null, onClick: () -> Unit) =
    Column(Modifier.clickable(role = Role.Button, onClick = onClick)) {
        Line { LabelAndValue(label, value, if (blank && problem != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary) }
        if (problem != null) Note(problem, Modifier.padding(bottom = 9.dp), MaterialTheme.colorScheme.error)
    }

/** Leads to another page: a grey arrow at the end, and [value] in front of it. */
@Composable
fun LinkRow(label: String, value: String = "", note: String? = null, icon: @Composable (() -> Unit)? = null, onClick: () -> Unit) =
    Line(Modifier.clickable(role = Role.Button, onClick = onClick)) {
        icon?.invoke()
        if (value.isEmpty()) LabelAndNote(label, note) else LabelAndValue(label, value)
        // The symbol has room around it: this way it ends where the values and ticks of other rows do.
        EndSymbol(Icons.AutoMirrored.Rounded.KeyboardArrowRight, MaterialTheme.signals.pale, Modifier.offset(x = 7.5.dp.withText()))
    }

/** Two texts, nothing to tap. */
@Composable
fun InfoRow(label: String, value: String) = Line(Modifier.semantics(mergeDescendants = true) {}) { LabelAndValue(label, value) }

/** [label] with the chosen one of [options] at the end; a tap shows them all, the chosen one ticked. */
@Composable
fun <T> MenuRow(label: String, options: List<Pair<String, T>>, chosen: T, other: String = "", problem: String? = null, onPick: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column(Modifier.clickable(role = Role.DropdownList) { open = true }) {
        Line {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.Bottom) {
                LabelAndValue(label, options.firstOrNull { it.second == chosen }?.first ?: other, MaterialTheme.colorScheme.primary)
                Box { Choices(open, options, chosen, onClose = { open = false }, onPick = onPick) }
            }
        }
        if (problem != null) Note(problem, Modifier.padding(bottom = 9.dp), MaterialTheme.colorScheme.error)
    }
}

/** The short list that opens at a row or at a value in a sentence. */
@Composable
fun <T> Choices(open: Boolean, options: List<Pair<String, T>>, chosen: T, onClose: () -> Unit, onPick: (T) -> Unit) {
    val view = LocalView.current
    Menu(
        open, onClose,
        listOf(
            options.map { (text, option) ->
                MenuItem(text, chosen = option == chosen) {
                    view.performHapticFeedback(HapticFeedbackConstants.SEGMENT_TICK)
                    if (option != chosen) onPick(option)
                }
            },
        ),
    )
}

@Composable
fun SwitchRow(label: String, on: Boolean, note: String? = null, icon: @Composable (() -> Unit)? = null, onChange: (Boolean) -> Unit) {
    val view = LocalView.current
    Line(Modifier.toggleable(on, role = Role.Switch) { view.tickFor(it); onChange(it) }) {
        icon?.invoke()
        LabelAndNote(label, note)
        SwitchMark(on)
    }
}

/** One of several, only one of which can be chosen. */
@Composable
fun ChoiceRow(label: String, chosen: Boolean, note: String? = null, icon: @Composable (() -> Unit)? = null, onClick: () -> Unit) =
    Line(Modifier.selectable(chosen, role = Role.RadioButton, onClick = onClick)) {
        icon?.invoke()
        LabelAndNote(label, note)
        Tick(chosen)
    }

/** One of several, any number of which can be chosen. */
@Composable
fun TickRow(label: String, chosen: Boolean, note: String? = null, icon: @Composable (() -> Unit)? = null, onChange: (Boolean) -> Unit) =
    Line(Modifier.toggleable(chosen, role = Role.Checkbox, onValueChange = onChange)) {
        icon?.invoke()
        LabelAndNote(label, note)
        Tick(chosen)
    }

@Composable
private fun Tick(on: Boolean) = Box(Modifier.offset(x = 3.5.dp.withText()).size(24.dp.withText())) {
    if (on) Icon(Icons.Rounded.Check, null, Modifier.size(24.dp.withText()), tint = MaterialTheme.signals.fill)
}

/** A row that does something. [danger]: it deletes. */
@Composable
fun ActionRow(label: String, icon: ImageVector? = null, note: String? = null, danger: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val color = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant
        danger -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.primary
    }
    Line(Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick)) {
        if (icon != null) EndSymbol(icon, color)
        LabelAndNote(label, note, color)
    }
}

/** An entry of a list with a button that takes it out. */
@Composable
fun EntryRow(text: String, removeLabel: String, icon: @Composable (() -> Unit)? = null, onRemove: () -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = side, end = 2.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
) {
    icon?.invoke()
    Text(apart(text), Modifier.weight(1f).padding(vertical = 9.dp))
    SmallX(removeLabel, onClick = onRemove)
}

/** The small grey circle with an x, on a step or an entry, in a finger-sized area. The next one often moves up to the same place. */
@Composable
fun SmallX(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) = Box(
    modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button) { LateTaps.ignore(300); onClick() }.semantics { contentDescription = label },
    contentAlignment = Alignment.Center,
) {
    Box(Modifier.size(21.dp).background(MaterialTheme.signals.knob, CircleShape), Alignment.Center) {
        Icon(Icons.Rounded.Close, null, Modifier.size(14.dp), tint = MaterialTheme.signals.cross)
    }
}

/** A symbol to tap, in a finger-sized area. [label] is what a screen reader says. */
@Composable
fun SymbolButton(
    icon: ImageVector, label: String, modifier: Modifier = Modifier, enabled: Boolean = true,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant, size: Dp = 22.dp, onClick: () -> Unit,
) = Box(
    modifier.size(48.dp).clip(CircleShape).clickable(enabled = enabled, role = Role.Button, onClick = onClick).semantics { contentDescription = label },
    contentAlignment = Alignment.Center,
) { Icon(icon, null, Modifier.size(size), tint = tint) }

/**
 * A field for text with its name above it. [hint] stands in it while it is empty. [problem]: what is wrong or missing.
 * [ready]: when it is given, and whenever it is another one than before, the keyboard opens for this field. [insert]: details of
 * what started the run can be inserted.
 */
@Composable
fun InputRow(
    label: String, value: String, modifier: Modifier = Modifier, hint: String = "", oneLine: Boolean = true,
    keyboard: KeyboardType = KeyboardType.Text, secret: Boolean = false, problem: String? = null, ready: Any? = null,
    insert: Boolean = false, onChange: (String) -> Unit,
) {
    val cursor = remember { arrayOf(TextRange(value.length)) }
    val colors = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    // Addresses and codes are typed as they are, without a capital letter or a correction.
    val prose = keyboard == KeyboardType.Text && !secret
    PlainField(
        value, onChange, modifier.fillMaxWidth().focusRequester(focusWhen(ready)).semantics { problem?.let { error(it) } },
        MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
        KeyboardOptions(
            keyboardType = if (secret) KeyboardType.Password else keyboard, autoCorrectEnabled = prose,
            capitalization = if (prose) KeyboardCapitalization.Sentences else KeyboardCapitalization.None,
            imeAction = if (oneLine) ImeAction.Done else ImeAction.Default,
        ),
        KeyboardActions(onDone = { focus.clearFocus() }), oneLine, hidden = secret, onCursor = if (insert) { it -> cursor[0] = it } else null,
    ) { text ->
        Column(Modifier.heightIn(min = 58.dp).padding(horizontal = side, vertical = 8.dp), Arrangement.spacedBy(1.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = if (problem == null) colors.onSurfaceVariant else colors.error)
                if (insert) InsertButton(label) { onChange(value.with(it, cursor[0])) }
            }
            Box {
                if (value.isEmpty()) Text(hint, color = colors.onSurfaceVariant)
                text()
            }
            if (problem != null) Text(problem, style = MaterialTheme.typography.bodySmall, color = colors.error)
        }
    }
}

/** Offers the details that can be inserted into the field [into]. */
@Composable
private fun InsertButton(into: String, onPick: (Detail) -> Unit) = Box {
    var open by remember { mutableStateOf(false) }
    Text(
        t("Insert"),
        Modifier.clip(MaterialTheme.shapes.small).clickable(role = Role.Button) { open = true }.semantics { contentDescription = t("Insert into %s", into) }
            .padding(horizontal = 8.dp, vertical = 2.dp),
        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
    )
    Menu(open, onClose = { open = false }, LocalDetails.current.map { group -> group.map { MenuItem(t(it.label)) { onPick(it) } } })
}

/** Several short texts in one field, separated by commas. */
@Composable
fun ListInputRow(label: String, value: List<String>, hint: String, ready: Any? = null, onChange: (List<String>) -> Unit) {
    fun read(text: String) = text.split(',').map(String::trim).filter(String::isNotEmpty)
    // What is typed stays as it is, a last comma too, unless the list itself was changed, by Undo for example.
    var typed by remember { mutableStateOf(value.joinToString()) }
    val shown = if (read(typed) == value) typed else value.joinToString()
    InputRow(label, shown, hint = hint, keyboard = KeyboardType.Email, ready = ready) { typed = it; onChange(read(it)) }
}

/** A number: drag it, or go from one of the [stops] to the next with − and +. [say] writes it out, on the screen and aloud. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SliderRow(label: String, value: Int, stops: List<Int>, say: (Int) -> String, onChange: (Int) -> Unit) {
    val view = LocalView.current
    val at = stops.indices.minBy { abs(stops[it] - value) }
    fun go(to: Int?) {
        if (to != null && to != value) {
            view.performHapticFeedback(HapticFeedbackConstants.SEGMENT_FREQUENT_TICK)
            onChange(to)
        }
    }
    val fill = MaterialTheme.signals.fill
    val gone = MaterialTheme.colorScheme.outlineVariant
    Column(Modifier.padding(top = 11.dp)) {
        Row(Modifier.padding(horizontal = side).clearAndSetSemantics {}) { LabelAndValue(label, say(value)) }
        Row(Modifier.padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            val less = value > stops.first()
            SymbolButton(Icons.Rounded.Remove, t("Less"), enabled = less, tint = if (less) fill else gone) { go(stops.lastOrNull { it < value }) }
            val touch = remember { MutableInteractionSource() }
            Slider(
                at.toFloat(), { go(stops[it.roundToInt()]) },
                // A keyboard has the buttons beside it.
                Modifier.weight(1f).focusProperties { canFocus = false }.semantics { contentDescription = label; stateDescription = say(value) },
                valueRange = 0f..stops.lastIndex.toFloat(), interactionSource = touch,
                thumb = {
                    Box(Modifier.size(28.dp).shadow(3.dp, CircleShape).background(Color.White, CircleShape))
                },
                track = {
                    SliderDefaults.Track(
                        it, Modifier.height(4.dp), drawStopIndicator = null, drawTick = { _, _ -> }, thumbTrackGapSize = 0.dp, trackInsideCornerSize = 0.dp,
                        colors = SliderDefaults.colors(activeTrackColor = fill, inactiveTrackColor = MaterialTheme.signals.off),
                    )
                },
            )
            val more = value < stops.last()
            SymbolButton(Icons.Rounded.Add, t("More"), enabled = more, tint = if (more) fill else gone) { go(stops.firstOrNull { it > value }) }
        }
    }
}

/**
 * The seven days in a row, small enough that all of them fit on a narrow phone too. [every] is how “every day” is stored.
 * The last chosen day can't be taken away: no day at all would mean never.
 */
@Composable
fun DayRow(days: Set<Int>, every: Set<Int>, onChange: (Set<Int>) -> Unit) {
    val whole = (1..7).toSet()
    val chosen = if (days == every) whole else days
    val view = LocalView.current
    Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, bottom = 6.dp)) {
        weekOrder().forEach { day ->
            val on = day in chosen
            Box(
                Modifier.weight(1f).height(48.dp).clip(CircleShape)
                    .toggleable(on, role = Role.Checkbox) {
                        val next = if (on) chosen - day else chosen + day
                        if (next.isNotEmpty()) {
                            view.performHapticFeedback(HapticFeedbackConstants.SEGMENT_TICK)
                            onChange(if (next == whole) every else next)
                        }
                    }
                    .semantics { contentDescription = dayName(day) },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.padding(horizontal = 2.dp).size(40.dp).background(if (on) MaterialTheme.signals.fill else MaterialTheme.colorScheme.surfaceVariant, CircleShape),
                    Alignment.Center,
                ) {
                    Text(
                        dayLetter(day), Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, maxLines = 1,
                        color = if (on) Color.White else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}
