package com.tuvin.pixelautomations.classic

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.tuvin.pixelautomations.model.Detail
import com.tuvin.pixelautomations.setup.I18n
import com.tuvin.pixelautomations.setup.apart
import com.tuvin.pixelautomations.setup.dayLetter
import com.tuvin.pixelautomations.setup.dayName
import com.tuvin.pixelautomations.setup.t
import com.tuvin.pixelautomations.setup.weekOrder
import com.tuvin.pixelautomations.ui.Capped
import com.tuvin.pixelautomations.ui.DetailNames
import com.tuvin.pixelautomations.ui.LateTaps
import com.tuvin.pixelautomations.ui.LocalDetails
import com.tuvin.pixelautomations.ui.behindInserted
import com.tuvin.pixelautomations.ui.justOpened
import com.tuvin.pixelautomations.ui.numb
import com.tuvin.pixelautomations.ui.tabLeadsOn
import com.tuvin.pixelautomations.ui.tidy
import com.tuvin.pixelautomations.ui.with
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A page with a bar on top: the [title] between the buttons [start] and [end]. The padding for its [content] keeps clear of
 * that bar, of Android's own and of the keyboard. [messages]: what comes up at the bottom for a while.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BarPage(
    title: String, start: @Composable () -> Unit, end: @Composable RowScope.() -> Unit = {}, messages: SnackbarHostState? = null,
    content: @Composable (PaddingValues) -> Unit,
) = Scaffold(
    Modifier.semantics { paneTitle = title },
    topBar = {
        Capped {
            TopAppBar(
                { Text(title, Modifier.semantics { heading() }, maxLines = 1, overflow = TextOverflow.Ellipsis) }, navigationIcon = start, actions = end,
                windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
            )
        }
    },
    bottomBar = { messages?.let { MessageBar(it) } },
    contentWindowInsets = WindowInsets.safeDrawing,
    content = content,
)

/** The same for a page of cards that scrolls as a whole. */
@Composable
fun CardPage(
    title: String, start: @Composable () -> Unit, end: @Composable RowScope.() -> Unit = {}, messages: SnackbarHostState? = null,
    content: @Composable ColumnScope.() -> Unit,
) = BarPage(title, start, end, messages) { padding ->
    Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(16.dp), content = content)
}

/** What comes up at the bottom for a while. It stands below the page and not over it, where it would lie on the last button. */
@Composable
fun MessageBar(messages: SnackbarHostState) = Box(
    Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)), Alignment.Center,
) { SnackbarHost(messages) }

/** A heading in small capitals, over a card or a group of rows. */
@Composable
fun Caption(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary) = Text(
    text.uppercase(I18n.locale), modifier.semantics { heading() }, color, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
)

@Composable
fun Section(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Card(modifier.fillMaxWidth(), colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(10.dp)) {
            Caption(title)
            content()
        }
    }

/** An explanation. */
@Composable
fun Small(text: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified) = Text(text, modifier, color, style = MaterialTheme.typography.bodySmall)

/** What is still missing, or wrong. */
@Composable
fun Wrong(text: String) = Small(text, color = MaterialTheme.colorScheme.error)

/** The name of what can be chosen below it. */
@Composable
fun Label(text: String) = Text(text, style = MaterialTheme.typography.labelLarge)

/** A white symbol on a coloured square. */
@Composable
fun Tile(icon: ImageVector, color: Color, size: Dp = 40.dp, tint: Color = Color.White) = Box(
    Modifier.size(size).background(color, RoundedCornerShape(size / 3)), Alignment.Center,
) { Icon(icon, null, Modifier.size(size * 0.55f), tint) }

/** A [text] with [buttons] at its end, or below it where there is less [room] than both need at the usual text size. */
@Composable
fun Beside(room: Dp, modifier: Modifier = Modifier, text: @Composable () -> Unit, buttons: @Composable RowScope.() -> Unit) {
    val least = room * LocalDensity.current.fontScale
    BoxWithConstraints(modifier) {
        if (maxWidth < least) Column(Modifier.fillMaxWidth()) {
            text()
            Row(Modifier.align(Alignment.End), content = buttons)
        } else Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { text() }
            buttons()
        }
    }
}

// ---- Choosing ----

/** Rows of which one is chosen. */
@Composable
fun <T> Choices(options: List<Pair<String, T>>, chosen: T, onPick: (T) -> Unit) = Column(Modifier.selectableGroup()) {
    options.forEach { (label, value) -> Choice(label, value == chosen) { onPick(value) } }
}

/** One of several rows of which one is chosen. */
@Composable
fun Choice(label: String, on: Boolean, onPick: () -> Unit) = Row(
    Modifier.fillMaxWidth().selectable(on, role = Role.RadioButton, onClick = onPick).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
) {
    RadioButton(on, onClick = null)
    Text(apart(label), Modifier.padding(start = 8.dp))
}

/** A row with a box to tick. */
@Composable
fun Check(label: String, on: Boolean, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(on, role = Role.Checkbox, onValueChange = onChange).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Checkbox(on, onCheckedChange = null)
    Text(apart(label), Modifier.padding(start = 8.dp))
}

/** A row with a switch. */
@Composable
fun OnOff(label: String, on: Boolean, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = onChange).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Text(label, Modifier.weight(1f))
    Switch(on, onCheckedChange = null)
}

/** Chips of which one is chosen. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> Chips(options: List<Pair<String, T>>, chosen: T, onPick: (T) -> Unit) = FlowRow(Modifier.selectableGroup(), Arrangement.spacedBy(8.dp)) {
    options.forEach { (label, value) ->
        FilterChip(value == chosen, { onPick(value) }, { Text(apart(label)) }, Modifier.semantics { role = Role.RadioButton })
    }
}

/** Chips of which any number can be picked. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> Picks(options: List<Pair<String, T>>, picked: List<T>, onChange: (List<T>) -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    options.forEach { (label, value) ->
        val on = value in picked
        FilterChip(on, { onChange(if (on) picked - value else picked + value) }, { Text(apart(label)) })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Days(days: Set<Int>, onChange: (Set<Int>) -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
    weekOrder().forEach { day ->
        val on = day in days
        FilterChip(on, { onChange(if (on) days - day else days + day) }, { Text(dayLetter(day)) }, Modifier.semantics { contentDescription = dayName(day) })
    }
}

/**
 * A number that a slider takes from one of the [stops] to the next, and so do the arrow keys of a keyboard and the actions of a screen
 * reader. [say] writes it out, on the screen and aloud.
 */
@Composable
fun Amount(label: String, value: Int, stops: List<Int>, say: (Int) -> String, style: TextStyle = LocalTextStyle.current, onChange: (Int) -> Unit) = Column {
    fun to(next: Int?): Boolean {
        if (next != null && next != value) onChange(next)
        return next != null
    }
    fun less() = to(stops.lastOrNull { it < value })
    fun more() = to(stops.firstOrNull { it > value })
    val mirrored = LocalLayoutDirection.current == LayoutDirection.Rtl
    val touch = remember { MutableInteractionSource() }
    val focused by touch.collectIsFocusedAsState() // a slider doesn't show that by itself
    Text(say(value), Modifier.clearAndSetSemantics {}, style = style)
    Slider(
        stops.indices.minBy { abs(stops[it] - value) }.toFloat(), { to(stops[it.roundToInt()]) },
        Modifier.background(if (focused) MaterialTheme.colorScheme.primary.copy(alpha = 0.1f) else Color.Transparent, RoundedCornerShape(8.dp)).onKeyEvent {
            when {
                it.type != KeyEventType.KeyDown -> false
                it.key == (if (mirrored) Key.DirectionRight else Key.DirectionLeft) -> less()
                it.key == (if (mirrored) Key.DirectionLeft else Key.DirectionRight) -> more()
                else -> false
            }
        }.semantics {
            contentDescription = label
            stateDescription = say(value)
            customActions = listOf(CustomAccessibilityAction(t("Less"), ::less), CustomAccessibilityAction(t("More"), ::more))
        },
        valueRange = 0f..stops.lastIndex.toFloat(), interactionSource = touch,
    )
}

// ---- Typing and asking ----

/** A field for text. [hint] stands in it while it is empty and typed in. [insert]: details of what started the run can be inserted. [enter]: how the keyboard's last key looks. [onEnter]: what it does besides closing it. */
@Composable
fun Field(
    label: String, value: String, modifier: Modifier = Modifier.fillMaxWidth(), hint: String = "", oneLine: Boolean = true, keyboard: KeyboardType = KeyboardType.Text,
    enter: ImeAction = if (oneLine) ImeAction.Done else ImeAction.Default, onEnter: () -> Unit = {}, insert: Boolean = false, onChange: (String) -> Unit,
) {
    // Addresses and codes are typed as they are, without a capital letter or a correction.
    val prose = keyboard == KeyboardType.Text
    var typed by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    val now = if (typed.text == value) typed else typed.copy(value, typed.behindInserted(value) ?: typed.selection)
    SideEffect { typed = now }
    OutlinedTextField(
        now, { entered -> typed = entered.tidy(now); if (typed.text != value) onChange(typed.text) }, if (oneLine) modifier else modifier.tabLeadsOn(), label = { Text(label) }, placeholder = { Text(hint) }, singleLine = oneLine,
        trailingIcon = if (insert) { -> InsertButton(label) { onChange(value.with(it, now.selection)) } } else null,
        // English typed in Hebrew still reads from left to right, and a phone number begins with its plus sign.
        textStyle = LocalTextStyle.current.copy(
            textDirection = if (keyboard == KeyboardType.Phone) TextDirection.Ltr else TextDirection.Content,
            textAlign = if (LocalLayoutDirection.current == LayoutDirection.Rtl) TextAlign.Right else TextAlign.Left,
        ),
        visualTransformation = when {
            keyboard == KeyboardType.Password -> PasswordVisualTransformation()
            insert -> DetailNames(MaterialTheme.colorScheme.primary)
            else -> VisualTransformation.None
        },
        keyboardOptions = KeyboardOptions(
            if (prose) KeyboardCapitalization.Sentences else KeyboardCapitalization.None, autoCorrectEnabled = prose, keyboardType = keyboard, imeAction = enter,
        ),
        keyboardActions = KeyboardActions { onEnter(); defaultKeyboardAction(ImeAction.Done) },
    )
}

/** Offers the details that can be inserted into the field [into]. */
@Composable
private fun InsertButton(into: String, onPick: (Detail) -> Unit) = Box {
    var open by remember { mutableStateOf(false) }
    TextButton({ open = true }, Modifier.semantics { contentDescription = t("Insert into %s", into) }) { Text(t("Insert")) }
    DropdownMenu(open, { open = false }) {
        LocalDetails.current.flatten().forEach { DropdownMenuItem({ Text(t(it.label)) }, { open = false; onPick(it) }) }
    }
}

/** Asks something, or without a [no] only says it. [content]: what stands there instead of a [text]. */
@Composable
fun Question(
    title: String?, text: String? = null, yes: String, onYes: () -> Unit, no: String? = null, onNo: () -> Unit = {}, onClose: () -> Unit,
    content: @Composable (() -> Unit)? = text?.let { { Text(it, Modifier.verticalScroll(rememberScrollState())) } },
) {
    fun answer(what: () -> Unit) {
        LateTaps.ignore()
        onClose()
        what()
    }
    val just = justOpened(500)
    AlertDialog(
        { if (!just(SystemClock.uptimeMillis())) answer {} }, modifier = Modifier.numb(just), title = title?.let { { Text(it) } }, text = content,
        confirmButton = { TextButton({ answer(onYes) }) { Text(yes) } },
        dismissButton = no?.let { { TextButton({ answer(onNo) }) { Text(it) } } },
    )
}
