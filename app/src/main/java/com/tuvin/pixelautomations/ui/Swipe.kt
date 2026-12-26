package com.tuvin.pixelautomations.ui

import android.content.Context
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Whether a swipe to the side leads to the next tab, as chosen in Settings. */
object TabSwipes {
    private const val PREFS = "settings"
    private const val KEY = "swipe_tabs"

    var on by mutableStateOf(true)
        private set

    fun load(ctx: Context) {
        on = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, true)
    }

    fun set(ctx: Context, value: Boolean) {
        on = value
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, value).apply()
    }
}

/**
 * Shows number [page] of [count] pages. While it is [on], a finger can pull in the next one from the side, and [onPage] is
 * told which one is in front. Only what can be seen is there: from a page, a keyboard or a screen reader goes on to the
 * tabs and not to the page next door. [glides]: a [page] that is chosen in another way comes in from the side too, instead
 * of being there at once.
 */
@Composable
fun SwipedPages(
    page: Int, count: Int, onPage: (Int) -> Unit, modifier: Modifier = Modifier, on: Boolean = true, glides: Boolean = false, content: @Composable (Int) -> Unit,
) {
    val pages = rememberSaveableStateHolder()
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val tell by rememberUpdatedState(onPage)
    val flick = with(LocalDensity.current) { 400.dp.toPx() }
    // Where the screen is in the row of pages: 0.5 is half way from the first to the second.
    var place by remember { mutableFloatStateOf(page.toFloat()) }
    var width by remember { mutableFloatStateOf(1f) }
    var settling by remember { mutableStateOf<Job?>(null) }
    // The page it is going to or stands at.
    var goal by remember { mutableIntStateOf(page) }
    // Where a finger found it that is on it.
    var begun by remember { mutableStateOf<Float?>(null) }

    fun glide(speed: Float = 0f) {
        val from = place
        val to = goal.toFloat()
        settling?.cancel()
        settling = scope.launch {
            // A quick flick would carry it past the page and back.
            animate(from, to, speed / width, spring(stiffness = 600f, visibilityThreshold = 0.5f / width)) { now, _ -> place = now.coerceIn(minOf(from, to), maxOf(from, to)) }
        }
    }

    // On a busy phone a whole flick can be there before anyone is told that it began.
    fun hold() {
        if (begun != null) return
        begun = place
        settling?.cancel()
        focus.clearFocus() // the keyboard belongs to the page that goes
    }

    fun letGo(speed: Float) {
        val from = begun ?: place
        begun = null
        goal = when {
            abs(speed) < flick -> place.roundToInt()
            // Two fingers in turn can have pulled it further than to the page next door.
            speed > 0 && place > from -> maxOf(goal + 1, ceil(place).toInt())
            speed < 0 && place < from -> minOf(goal - 1, floor(place).toInt())
            else -> goal // it was pulled the other way before
        }.coerceIn(0, count - 1)
        glide(speed)
    }

    LaunchedEffect(Unit) { snapshotFlow { place.roundToInt() }.collect { tell(it) } }
    LaunchedEffect(page) {
        if (page == place.roundToInt()) return@LaunchedEffect
        goal = page
        if (glides) return@LaunchedEffect glide()
        settling?.cancel()
        place = page.toFloat()
    }

    val shown by remember { derivedStateOf { floor(place).toInt()..ceil(place).toInt() } }
    // A touch stops the pages instead of hitting what flies by, but the last few pixels are hardly a movement.
    val moving by remember { derivedStateOf { abs(place - place.roundToInt()) > 0.02f } }
    // A mouse has a wheel and the tabs. If a click that moves a pixel aside pulled the pages, it would hit nothing.
    var mouse by remember { mutableStateOf(false) }
    val seen = shown
    Layout(
        // A second finger that comes down while the first one pulls means a page that may be gone the next moment.
        { seen.forEach { i -> key(i) { Box(Modifier.numb({ moving })) { pages.SaveableStateProvider(i) { content(i) } } } } },
        modifier.clipToBounds().onSizeChanged { width = it.width.coerceAtLeast(1).toFloat() }.pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    mouse = event.type != PointerEventType.Exit && event.changes.any { it.type == PointerType.Mouse }
                }
            }
        }.draggable(
            rememberDraggableState { by ->
                hold()
                place = (place - by / width).coerceIn(0f, count - 1f)
            },
            Orientation.Horizontal, on && !mouse, startDragImmediately = moving, onDragStarted = { hold() }, onDragStopped = { letGo(-it) },
            reverseDirection = LocalLayoutDirection.current == LayoutDirection.Rtl,
        ),
    ) { parts, limits ->
        val placed = parts.map { it.measure(limits) }
        layout(limits.maxWidth, limits.maxHeight) {
            placed.forEachIndexed { i, part -> part.placeRelativeWithLayer(((seen.first + i - place) * limits.maxWidth).roundToInt(), 0) }
        }
    }
}
