package com.tuvin.pixelautomations.ui

import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.tappableElement
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LocalPinnableContainer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.tuvin.pixelautomations.R
import com.tuvin.pixelautomations.setup.apart
import com.tuvin.pixelautomations.setup.t
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Symbols grow with the phone's text size, up to half as big again. */
@Composable
fun Dp.withText(): Dp = this * LocalDensity.current.fontScale.coerceIn(1f, 1.5f)

/** For the bars, where there is no second line to go to: their text grows with the phone's, but not without end. */
@Composable
fun Capped(content: @Composable () -> Unit) {
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.35f)), content = content)
}

/** What is pressed gets a little smaller, as if it gave way. */
fun Modifier.givesWay(touch: InteractionSource): Modifier = composed {
    val pressed by touch.collectIsPressedAsState()
    val size by animateFloatAsState(if (pressed) 0.97f else 1f, label = "press")
    scale(size)
}

/** The second of two quick taps comes too late for what the first one closed. It isn't meant for what is there now. */
object LateTaps {
    private var until = 0L

    /** To be called when something goes away because of a tap, or comes up. [ms]: less where quick taps in a row are normal. */
    fun ignore(ms: Long = 500) {
        until = maxOf(until, SystemClock.uptimeMillis() + ms)
    }

    /** Whether a finger that came down [at] this time was too late. */
    fun ignores(at: Long = SystemClock.uptimeMillis()): Boolean = at < until
}

/** While [on], what is in it takes no touches. For [just] and for [LateTaps] it only takes no tap: a finger that comes to scroll may be early. */
fun Modifier.numb(just: (Long) -> Boolean = { false }, on: () -> Boolean = { false }): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val all = on()
            // It goes by when a finger came down. If the phone was busy, the app hears of it later.
            event.changes.forEach { if (all || it.changedToDownIgnoreConsumed() && (just(it.uptimeMillis) || LateTaps.ignores(it.uptimeMillis))) it.consume() }
        }
    }
}

/**
 * Whether this had come up less than [ms] before a given time. The second of two quick taps on what opened it isn't meant for
 * it: it would answer a question that nobody has read yet, and send the message it asks about.
 */
@Composable
internal fun justOpened(ms: Long): (Long) -> Boolean = remember {
    val until = SystemClock.uptimeMillis() + ms
    fun(at: Long) = at < until
}

/** Keeps clear of the camera and of Android's buttons where those are at the side, as with two apps next to each other. */
@Composable
fun Modifier.besideBars(): Modifier = windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))

/** Keeps clear of the clock and, in a window of its own, of Android's strip on top of it. */
@Composable
fun Modifier.belowBars(): Modifier = windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))

/** For the buttons in a bar, which are only a word or a symbol: what is pressed fades. */
@Composable
fun Modifier.fades(enabled: Boolean = true, onClick: () -> Unit): Modifier {
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    val strength by animateFloatAsState(if (pressed) 0.35f else 1f, tween(if (pressed) 0 else 240), label = "press")
    return clickable(touch, plainTouch(), enabled, role = Role.Button, onClick = onClick).graphicsLayer { alpha = strength }
}

/** Marks what a keyboard has moved to, but not a touch, which these parts show in their own way. */
@Composable
private fun plainTouch() = Highlight(MaterialTheme.colorScheme.onSurface, press = 0f)

/** A soft shadow, as under the cards on the iPhone. In the dark there is none to see. */
@Composable
fun Modifier.softShadow(corner: Dp, blur: Dp = 7.dp, down: Dp = 2.dp, strength: Float = 0.07f): Modifier {
    if (ThemeSettings.isDark(isSystemInDarkTheme())) return this
    return drawWithCache {
        val r = corner.toPx()
        val paint = Paint().apply {
            color = Color.White
            asFrameworkPaint().setShadowLayer(blur.toPx(), 0f, down.toPx(), Color.Black.copy(alpha = strength).toArgb())
        }
        // A little smaller than what casts it, or its white would show around the edge.
        val inset = 1.dp.toPx()
        onDrawBehind { drawIntoCanvas { it.drawRoundRect(inset, inset, size.width - inset, size.height - inset, r - inset, r - inset, paint) } }
    }
}

// ---- Pages ----

/** How much room a page leaves at its sides. On a wide screen its rows don't get wider than in a sheet. */
@Composable
fun margins(): Dp = maxOf(16.dp, (LocalConfiguration.current.screenWidthDp.dp - 640.dp) / 2)

/** The line between two things, as thin as on the iPhone. */
@Composable
fun Hairline(modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.outlineVariant) = HorizontalDivider(modifier, 0.5.dp, color)

/**
 * A page of cards: its buttons on top, then a large title that scrolls away and comes back small between the buttons.
 * [overTabs]: it ends above the tabs. Otherwise it reaches down to the edge of the screen.
 */
@Composable
fun Page(
    title: String,
    modifier: Modifier = Modifier,
    start: @Composable () -> Unit = {},
    end: @Composable RowScope.() -> Unit = {},
    list: LazyListState = rememberLazyListState(),
    overTabs: Boolean = false,
    content: LazyListScope.() -> Unit,
) {
    val gone = with(LocalDensity.current) { 36.dp.toPx() }
    val scrolled by remember(list) { derivedStateOf { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > gone } }
    val color = MaterialTheme.colorScheme.background
    Column(modifier.fillMaxSize().background(color).besideBars().semantics { paneTitle = title }.imePadding()) {
        PageBar(title, scrolled, color, start, end)
        val below = if (overTabs) 24.dp else WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 32.dp
        val beside = margins()
        Box {
            LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(start = beside, end = beside, bottom = below)) {
                item(key = "title") { LargeTitle(title) }
                content()
            }
            // Behind Android's three buttons, if the phone has them, nothing of the page shows.
            if (!overTabs) {
                val buttons = WindowInsets.tappableElement.only(WindowInsetsSides.Bottom)
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(color).windowInsetsPadding(buttons))
            }
        }
    }
}

@Composable
fun LargeTitle(text: String, modifier: Modifier = Modifier, below: Dp = 10.dp) = Text(
    text, modifier.padding(top = 2.dp, bottom = below).semantics { heading() },
    style = MaterialTheme.typography.displaySmall,
)

/** The strip on top of a page. [scrolled]: the large title is out of sight, so the bar shows it and stands out. */
@Composable
fun PageBar(title: String, scrolled: Boolean, color: Color, start: @Composable () -> Unit, end: @Composable RowScope.() -> Unit) = Capped {
    Column(Modifier.background(if (scrolled) MaterialTheme.signals.bar else color).belowBars()) {
        Between(start, { Row(verticalAlignment = Alignment.CenterVertically, content = end) }) {
            AnimatedVisibility(scrolled, enter = fadeIn(tween(150)), exit = fadeOut(tween(150))) { BarTitle(title) }
        }
        Hairline(color = if (scrolled) MaterialTheme.colorScheme.outlineVariant else Color.Transparent)
    }
}

/** A bar with a [title] in the middle. The buttons beside it are never cut: it makes room for them, and gets shorter if it has to. */
@Composable
private fun Between(start: @Composable () -> Unit, end: @Composable () -> Unit, title: @Composable () -> Unit) = Layout(
    { Box { start() }; Box { title() }; Box { end() } }, Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 4.dp),
) { (first, middle, last), limits ->
    val free = limits.copy(minWidth = 0, minHeight = 0)
    val end = last.measure(free)
    val start = first.measure(free.copy(maxWidth = limits.maxWidth - end.width))
    val name = middle.measure(free.copy(maxWidth = limits.maxWidth - end.width - start.width))
    val height = maxOf(limits.minHeight, start.height, name.height, end.height)
    layout(limits.maxWidth, height) {
        start.placeRelative(0, (height - start.height) / 2)
        end.placeRelative(limits.maxWidth - end.width, (height - end.height) / 2)
        name.placeRelative(((limits.maxWidth - name.width) / 2).coerceIn(start.width, limits.maxWidth - end.width - name.width), (height - name.height) / 2)
    }
}

@Composable
fun BarTitle(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)

/** A button in a bar: just its name, in the accent colour or another [color]. [strong]: the one that finishes something. */
@Composable
fun BarButton(
    text: String, modifier: Modifier = Modifier, strong: Boolean = false, enabled: Boolean = true, color: Color = MaterialTheme.colorScheme.primary,
    onClick: () -> Unit,
) {
    Box(
        modifier.clip(MaterialTheme.shapes.small).fades(enabled, onClick).heightIn(min = 48.dp).padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text, maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = if (strong) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge,
            color = if (enabled) color else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** The one thing to do on a page: a filled button. */
@Composable
fun WideButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) = Box(
    modifier.clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.primary).clickable(role = Role.Button, onClick = onClick)
        .heightIn(min = 50.dp).widthIn(min = 172.dp).padding(horizontal = 20.dp, vertical = 8.dp),
    Alignment.Center,
) { Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimary, textAlign = TextAlign.Center) }

/** A symbol in a bar, in a finger-sized area. [label] is what a screen reader says. */
@Composable
fun BarSymbol(
    icon: ImageVector, label: String, modifier: Modifier = Modifier, enabled: Boolean = true, size: Dp = 24.dp, onClick: () -> Unit,
) = Box(
    modifier.size(48.dp).clip(CircleShape).fades(enabled, onClick).semantics { contentDescription = label }, Alignment.Center,
) { Icon(icon, null, Modifier.size(size), tint = if (enabled) MaterialTheme.signals.fill else MaterialTheme.signals.pale) }

/** “‹ Back”, or the name of the page it leads to. */
@Composable
fun BackButton(text: String, onClick: () -> Unit) = Row(
    Modifier.clip(MaterialTheme.shapes.small).fades(onClick = onClick).heightIn(min = 48.dp).padding(end = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, null, Modifier.size(34.dp), tint = MaterialTheme.signals.fill)
    Text(text, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** One of the pages between which the bar at the bottom switches. [note]: what needs a look there; a red dot points to it. */
class Tab(val name: String, val icon: ImageVector, val note: String? = null)

@Composable
fun TabBar(tabs: List<Tab>, chosen: Int, onPick: (Int) -> Unit) = Capped {
    BottomBar(Modifier.selectableGroup()) {
        tabs.forEachIndexed { i, tab ->
            val on = i == chosen
            val touch = remember { MutableInteractionSource() }
            Column(
                Modifier.weight(1f).align(Alignment.Top).selectable(on, touch, plainTouch(), role = Role.Tab) { onPick(i) }.heightIn(min = 54.dp).padding(top = 5.dp, bottom = 3.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box {
                    Icon(tab.icon, null, Modifier.size(30.dp), tint = if (on) MaterialTheme.signals.fill else MaterialTheme.signals.faint)
                    if (tab.note != null) {
                        Box(
                            Modifier.align(Alignment.TopEnd).offset(4.dp, (-2).dp).size(9.dp).background(MaterialTheme.colorScheme.error, CircleShape)
                                .semantics { contentDescription = tab.note },
                        )
                    }
                }
                Text(
                    tab.name, style = MaterialTheme.typography.labelSmall, maxLines = if (' ' in tab.name) 2 else 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                    color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** The strip at the bottom of a page, above Android's own buttons. */
@Composable
fun BottomBar(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) = Column(Modifier.background(MaterialTheme.signals.bar)) {
    Hairline()
    Row(modifier.fillMaxWidth().besideBars().navigationBarsPadding(), verticalAlignment = Alignment.CenterVertically, content = content)
}

// ---- Symbols and switches ----

/** A white symbol on a coloured square; grey while what it stands for is switched off. */
@Composable
fun Tile(icon: ImageVector, color: Color, modifier: Modifier = Modifier, size: Dp = 30.dp, on: Boolean = true) {
    val side = size.withText()
    Box(
        modifier.size(side).background(if (on) color else MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(side * 0.24f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, Modifier.size(side * 0.72f), tint = if (on) Color.White else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** What a card in this colour looks like on this phone. */
val Hue.shades: Shades
    @Composable get() = if (MaterialTheme.signals.strong) strong else usual

/** The way the colour runs over a card: from its upper corner down, a little tilted. */
@Composable
fun Hue.brush(): Brush {
    val shades = shades
    return remember(shades) {
        object : ShaderBrush() {
            override fun createShader(size: Size) =
                LinearGradientShader(Offset.Zero, Offset(size.height * 0.325f, size.height), listOf(shades.top, shades.bottom))
        }
    }
}

/** The icon of an automation: its symbol, white on its colour. */
@Composable
fun Emblem(hue: Hue, icon: ImageVector, size: Dp, modifier: Modifier = Modifier) = Box(
    modifier.size(size).background(hue.brush(), RoundedCornerShape(size * 0.24f)), Alignment.Center,
) { Icon(icon, null, Modifier.size(size * 0.6f), tint = Color.White) }

/**
 * How a switch looks; the row or button around it takes the tap. As on the iPhone with its labels on, a line and a circle
 * in the track say on and off to those who can't tell the colours apart.
 */
@Composable
fun SwitchMark(on: Boolean, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.signals
    val place by animateFloatAsState(if (on) 1f else 0f, label = "switch")
    val track by animateColorAsState(if (on) colors.on else colors.off, label = "switch")
    val mirrored = LocalLayoutDirection.current == LayoutDirection.Rtl
    Canvas(modifier.size(52.dp, 32.dp)) {
        val r = size.height / 2
        val inner = r - 2.dp.toPx()
        fun at(way: Float) = Offset(r + (size.width - 2 * r) * (if (mirrored) 1f - way else way), r)
        drawRoundRect(track, cornerRadius = CornerRadius(r))
        val line = Stroke(1.6.dp.toPx(), cap = StrokeCap.Round)
        val free = 0.08f // the marks stand where the knob is not, a little towards the end
        val half = 4.5.dp.toPx()
        at(-free).let { drawLine(Color.White.copy(alpha = place), it.copy(y = r - half), it.copy(y = r + half), line.width, line.cap) }
        drawCircle(colors.cross.copy(alpha = 1f - place), half, at(1f + free), style = line)
        val knob = at(place)
        drawCircle(Color.Black.copy(alpha = 0.10f), inner + 0.5.dp.toPx(), knob.copy(y = r + 1.dp.toPx()))
        drawCircle(Color.White, inner, knob)
    }
}

/** The light tick of a switch. Whether it is felt is up to the phone's own settings. */
fun View.tickFor(on: Boolean) {
    performHapticFeedback(if (on) HapticFeedbackConstants.TOGGLE_ON else HapticFeedbackConstants.TOGGLE_OFF)
}

/**
 * A field to type in, without any look of its own. When it opens by itself, the cursor stands behind the text, not in front.
 * [onCursor]: its text can hold details, and this hears where the next one goes.
 */
@Composable
fun PlainField(
    text: String, onChange: (String) -> Unit, modifier: Modifier, style: TextStyle, options: KeyboardOptions, actions: KeyboardActions,
    oneLine: Boolean = true, hidden: Boolean = false, onCursor: ((TextRange) -> Unit)? = null, look: @Composable (field: @Composable () -> Unit) -> Unit,
) {
    fun atEnd() = TextFieldValue(text, TextRange(text.length))
    var typed by remember { mutableStateOf(atEnd()) }
    var typing by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    // What was typed may come back changed, and a cursor in the middle of it stays there. After Undo or from the contacts it
    // is another text, and the cursor comes behind that.
    val now = when {
        typed.text == text -> typed
        typing && typed.selection.end < typed.text.length -> typed.copy(text)
        else -> typed.behindInserted(text)?.let { TextFieldValue(text, it) } ?: atEnd()
    }
    SideEffect {
        if (typed.text != text) typed = now
        onCursor?.invoke(now.selection)
        typing = false
    }
    // English typed in Hebrew still reads from left to right, but it stays at the side where all fields begin.
    val begin = if (LocalLayoutDirection.current == LayoutDirection.Rtl) TextAlign.Right else TextAlign.Left
    BasicTextField(
        // Without the focus its cursor is in front. Compose crashes if the focus comes while the cursor is where the text that
        // was there before has no letter: with a keyboard that happens when what had the focus is filtered away.
        if (focused) now else TextFieldValue(text),
        { entered ->
            val it = entered.tidy(now)
            val changed = it.text != typed.text || it.text != text
            typed = it
            if (changed) {
                typing = true
                onChange(it.text)
            }
        },
        (if (oneLine) modifier else modifier.tabLeadsOn()).onFocusChanged { focused = it.isFocused }, singleLine = oneLine, keyboardOptions = options, keyboardActions = actions,
        textStyle = style.copy(textDirection = TextDirection.Content, textAlign = begin),
        visualTransformation = if (hidden) PasswordVisualTransformation() else if (onCursor != null) DetailNames(MaterialTheme.colorScheme.primary) else VisualTransformation.None,
        cursorBrush = SolidColor(MaterialTheme.signals.fill), decorationBox = { look(it) },
    )
}

/**
 * A search field. [label] stands in it until something is typed. [ready]: it opens the keyboard by itself. [onSearch]: the
 * search key of the keyboard was tapped.
 */
@Composable
fun SearchField(
    query: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier,
    fill: Color = MaterialTheme.colorScheme.surfaceVariant, ready: Boolean = false, onSearch: () -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    Capped {
        PlainField(
            query, onChange, modifier.fillMaxWidth().focusRequester(focusWhen(if (ready) true else null)),
            MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface), KeyboardOptions(imeAction = ImeAction.Search),
            KeyboardActions(onSearch = { focus.clearFocus(); onSearch() }),
        ) { field ->
            SearchLook(
                fill = fill,
                end = {
                    if (query.isNotEmpty()) SymbolButton(Icons.Rounded.Cancel, t("Clear"), size = 20.dp) { onChange("") }
                },
            ) {
                if (query.isEmpty()) Text(label, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                field()
            }
        }
    }
}

/** Asks a field once for the keyboard: when its card comes back into sight later, the keyboard stays away. */
open class Wish { var granted = false }

/** For a text field: the keyboard opens for it when [ready] is given, a [Wish] or anything else, and whenever it is another one than before. */
@Composable
fun focusWhen(ready: Any?): FocusRequester {
    val field = remember { FocusRequester() }
    val window = LocalWindowInfo.current
    if (ready != null) LaunchedEffect(ready) {
        // Only the window in front gets the keyboard, and a sheet may still be on its way out.
        snapshotFlow { window.isWindowFocused }.first { it }
        field.requestFocus()
        (ready as? Wish)?.granted = true
    }
    return field
}

/** The grey field with its magnifying glass: 36 high as on the iPhone, in an area that is easier to hit. */
@Composable
fun SearchLook(modifier: Modifier = Modifier, fill: Color, end: @Composable () -> Unit = {}, content: @Composable () -> Unit) =
    Box(modifier.fillMaxWidth().heightIn(min = 48.dp), Alignment.Center) {
        Box(Modifier.matchParentSize().padding(vertical = 6.dp).background(fill, MaterialTheme.shapes.small))
        Row(Modifier.padding(start = 7.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Search, null, Modifier.size(21.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Box(Modifier.weight(1f).padding(horizontal = 6.dp)) { content() }
            end()
        }
    }

// ---- What comes up over a page ----

/** Holds the row from which something was opened in its list, also when the keyboard pushes it out of sight: what is open would go with it. */
@Composable
private fun HoldRow() {
    val row = LocalPinnableContainer.current ?: return
    DisposableEffect(row) {
        val held = row.pin()
        onDispose { held.release() }
    }
}

/** The short bar at the top of something that can be pulled. */
@Composable
fun Grip(modifier: Modifier = Modifier) =
    Box(modifier.padding(top = 6.dp).size(36.dp, 5.dp).background(MaterialTheme.signals.pale, CircleShape))

/** The top of a sheet. In the black theme a thin line shows where it begins, because the page behind it is just as black. */
@Composable
private fun SheetTop(onClose: () -> Unit) {
    val rim = MaterialTheme.signals.rim
    val label = t("Close")
    Box(
        // Material makes it a stop for a screen reader, but one without a name.
        Modifier.fillMaxWidth().semantics { contentDescription = label; role = Role.Button; onClick { onClose(); true } }.drawBehind {
            if (rim == null) return@drawBehind
            val round = 14.dp.toPx()
            clipRect(bottom = round) { drawRoundRect(rim, size = Size(size.width, 3 * round), cornerRadius = CornerRadius(round), style = Stroke(2.dp.toPx())) }
        },
        Alignment.Center,
    ) { Grip() }
}

/** Gives the symbols in Android's bars the colour for the app's theme. For a sheet, whose window goes by the phone's own theme. */
@Composable
fun ThemedBars() {
    val dark = ThemeSettings.isDark(isSystemInDarkTheme())
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window
    SideEffect {
        window?.let {
            val bars = WindowCompat.getInsetsController(it, it.decorView)
            bars.isAppearanceLightStatusBars = !dark
            bars.isAppearanceLightNavigationBars = !dark
            it.isNavigationBarContrastEnforced = false // or Android puts a white strip there
        }
    }
}

/**
 * A page that slides up over the one below: its title between two buttons, [top] (a search field, say) and then the rows.
 * [cancel] and [done] name the buttons. Without a [heading] there are none, and [top] has the button that closes it.
 * `close` slides it away and then calls [onClose].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sheet(
    title: String,
    onClose: () -> Unit,
    cancel: String? = null,
    done: String? = t("Done").takeIf { cancel == null },
    heading: Boolean = true,
    top: @Composable ColumnScope.(close: () -> Unit) -> Unit = {},
    list: LazyListState = rememberLazyListState(),
    content: LazyListScope.(close: () -> Unit) -> Unit,
) = RaisedTheme {
    HoldRow()
    val just = justOpened(400)
    val state = rememberModalBottomSheetState(
        skipPartiallyExpanded = true, confirmValueChange = remember { { it != SheetValue.Hidden || !just(SystemClock.uptimeMillis()) } },
    )
    val scope = rememberCoroutineScope()
    var closing by remember { mutableStateOf(false) }
    val close: () -> Unit = {
        if (!closing) {
            closing = true
            LateTaps.ignore()
            scope.launch { state.hide() }.invokeOnCompletion { onClose() }
        }
    }
    ModalBottomSheet(
        // Material calls this also when a quick swipe up stops the sheet on its way up.
        onDismissRequest = { if (state.isVisible || state.targetValue == SheetValue.Hidden) onClose() },
        modifier = Modifier.belowBars().padding(top = 14.dp), sheetState = state,
        containerColor = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground, dragHandle = { SheetTop(close) },
        contentWindowInsets = { WindowInsets.tappableElement.only(WindowInsetsSides.Bottom) }, // the rows go on behind the strip for gestures
    ) {
        ThemedBars()
        Column(Modifier.numb(just) { closing }.besideBars().semantics { paneTitle = title }.imePadding()) {
            if (heading) Capped {
                Between({ if (cancel != null) BarButton(cancel, onClick = close) }, { if (done != null) BarButton(done, strong = true, onClick = close) }) {
                    BarTitle(title, Modifier.semantics { heading() })
                }
            }
            Column(Modifier.padding(horizontal = 16.dp)) { top(close) }
            // As high as the screen whatever is in it, or the search field would move with every letter.
            val below = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 32.dp
            LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, below)) { content(close) }
        }
    }
}

/** One of the answers to a question. [strong]: the usual one. [danger]: it deletes or throws away something. */
class Answer(val text: String, val strong: Boolean = false, val danger: Boolean = false, val enabled: Boolean = true, val onClick: () -> Unit)

/** A question in the middle of the screen, with its answers below: next to each other if there are two short ones. */
@Composable
fun Alert(
    title: String, text: String? = null, onClose: () -> Unit, answers: List<Answer>, wide: Boolean = false, content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val just = justOpened(500)
    Dialog({ if (!just(SystemClock.uptimeMillis())) onClose() }, DialogProperties(usePlatformDefaultWidth = false)) {
        HoldRow()
        DisposableEffect(Unit) { onDispose { LateTaps.ignore() } }
        // It comes in a little too large and settles, as on the iPhone.
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        val dim = if (ThemeSettings.isDark(isSystemInDarkTheme())) 0.55f else 0.32f
        SideEffect {
            window?.setWindowAnimations(R.style.AlertMotion)
            window?.setDimAmount(dim)
        }
        RaisedTheme { AlertCard(title, text, answers, wide, Modifier.numb(just), content) }
    }
}

@Composable
private fun AlertCard(
    title: String, text: String?, answers: List<Answer>, wide: Boolean, modifier: Modifier, content: (@Composable ColumnScope.() -> Unit)?,
) {
    Column(
        modifier.padding(horizontal = 20.dp, vertical = 24.dp).widthIn(max = if (wide) 360.dp else 300.dp).fillMaxWidth()
            .clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainer).semantics { paneTitle = title },
    ) {
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).fillMaxWidth().padding(horizontal = 16.dp, vertical = 18.dp),
            Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally,
        ) {
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            if (text != null) Text(apart(text), style = MaterialTheme.typography.bodyMedium.copy(lineBreak = LineBreak.Heading), textAlign = TextAlign.Center)
            content?.invoke(this)
        }
        Hairline()
        if (answers.size == 2 && answers.all { it.text.length <= 13 } && LocalDensity.current.fontScale <= 1.3f) {
            Row(Modifier.height(IntrinsicSize.Min)) {
                AnswerButton(answers[0], Modifier.weight(1f))
                VerticalDivider(thickness = 0.5.dp)
                AnswerButton(answers[1], Modifier.weight(1f))
            }
        } else {
            answers.forEachIndexed { i, answer ->
                if (i > 0) Hairline()
                AnswerButton(answer, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun AnswerButton(answer: Answer, modifier: Modifier) = Box(
    modifier.clickable(enabled = answer.enabled, role = Role.Button, onClick = answer.onClick).heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 10.dp),
    Alignment.Center,
) {
    val colors = MaterialTheme.colorScheme
    Text(
        answer.text, textAlign = TextAlign.Center, fontWeight = if (answer.strong) FontWeight.SemiBold else FontWeight.Normal,
        color = if (!answer.enabled) colors.onSurfaceVariant else if (answer.danger) colors.error else colors.primary,
    )
}
