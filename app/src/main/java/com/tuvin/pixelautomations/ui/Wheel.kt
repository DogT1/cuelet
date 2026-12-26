package com.tuvin.pixelautomations.ui

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.tuvin.pixelautomations.setup.Clock
import com.tuvin.pixelautomations.setup.I18n
import com.tuvin.pixelautomations.setup.t
import java.text.DateFormatSymbols
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/** How many rows of a wheel can be seen. */
private const val SEEN = 5

/**
 * Values on a wheel that turns under the finger; the one in the middle is chosen. A [round] wheel has no end. A screen
 * reader changes it like a slider, a keyboard with its arrow keys.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Wheel(label: String, values: List<String>, chosen: Int, width: Dp, round: Boolean, onChange: (Int) -> Unit) {
    val height = 38.dp.withText()
    val count = values.size
    val margin = SEEN / 2
    // A round wheel starts far from either end of a very long list.
    val first = if (round) 1000 * count + chosen - margin else chosen
    val list = remember { LazyListState(first) } // not kept with the page: it always opens at the time as it is
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val changed by rememberUpdatedState(onChange)
    val keys = remember { MutableInteractionSource() }
    val focused by keys.collectIsFocusedAsState()
    fun turn(rows: Int) { scope.launch { list.scrollToItem((list.firstVisibleItemIndex + rows).coerceAtLeast(0)) } }
    val middle by remember {
        derivedStateOf {
            val info = list.layoutInfo
            val centre = (info.viewportStartOffset + info.viewportEndOffset) / 2
            info.visibleItemsInfo.minByOrNull { abs(it.offset + it.size / 2 - centre) }?.index ?: (first + margin)
        }
    }
    fun valueAt(index: Int) = if (round) index.mod(count) else (index - margin).coerceIn(0, count - 1)
    LaunchedEffect(list) {
        snapshotFlow { valueAt(middle) }.drop(1).collect {
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            changed(it)
        }
    }
    // The wheel takes the focus itself. Otherwise an arrow key sends Android looking for a place for it in every row, and
    // there are so many that the app would stand still.
    val byKeys = Modifier.onKeyEvent {
        val rows = when (it.key) { Key.DirectionUp -> -1; Key.DirectionDown -> 1; else -> 0 }
        if (rows != 0 && it.type == KeyEventType.KeyDown) turn(rows)
        rows != 0
    }.focusable(interactionSource = keys)
    val frame = if (focused) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.extraSmall) else Modifier
    LazyColumn(
        Modifier.width(width).height(height * SEEN).then(byKeys).then(frame).clearAndSetSemantics {
            contentDescription = label
            stateDescription = values[valueAt(middle)]
            progressBarRangeInfo = ProgressBarRangeInfo(valueAt(middle).toFloat(), 0f..(count - 1).toFloat(), (count - 2).coerceAtLeast(0))
            setProgress { to ->
                // A wheel of only two is asked for a twentieth of a row.
                val by = to - valueAt(middle)
                turn(if (abs(by) < 0.5f) by.sign.toInt() else by.roundToInt())
                true
            }
        },
        list, flingBehavior = rememberSnapFlingBehavior(list),
    ) {
        items(if (round) 2000 * count else count + 2 * margin) { index ->
            Box(
                Modifier.fillMaxWidth().height(height).graphicsLayer {
                    // The rows lean back towards the edges, as on a drum.
                    val info = list.layoutInfo
                    val row = info.visibleItemsInfo.firstOrNull { it.index == index } ?: return@graphicsLayer
                    val away = (row.offset + row.size / 2f - (info.viewportStartOffset + info.viewportEndOffset) / 2f) / row.size
                    rotationX = (-away * 20f).coerceIn(-70f, 70f)
                    alpha = (1.05f - abs(away) * 0.36f).coerceIn(0f, 1f)
                    translationY = -away * abs(away) * 2.4f * density
                },
                Alignment.Center,
            ) {
                val text = if (round) values[index.mod(count)] else values.getOrNull(index - margin).orEmpty()
                Text(text, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = null), maxLines = 1, softWrap = false)
            }
        }
    }
}

/** A time on wheels, in the format the phone uses and, like any time, from left to right. Times are minutes since midnight. */
@Composable
fun TimeWheels(minuteOfDay: Int, onChange: (Int) -> Unit) = CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
    // 24:00 is midnight here.
    val start = minuteOfDay % (24 * 60)
    // Two wheels can turn at once: what one of them changes, the other has to know right away.
    var now by remember { mutableIntStateOf(start) }
    val changed by rememberUpdatedState(onChange)
    fun set(hour: Int = now / 60, minute: Int = now % 60) {
        now = hour * 60 + minute
        changed(now)
    }
    Box(contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxWidth().height(36.dp.withText()).background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.extraSmall))
        Row(Modifier.fillMaxWidth(), Arrangement.Center) {
            val wide = 62.dp.withText()
            if (Clock.is24Hour) {
                Wheel(t("Hour"), (0..23).map { "%02d".format(it) }, start / 60, wide, round = true) { set(hour = it) }
            } else {
                Wheel(t("Hour"), (0..11).map { "${if (it == 0) 12 else it}" }, start / 60 % 12, wide, round = true) { set(hour = now / 720 * 12 + it) }
            }
            Wheel(t("Minute"), (0..59).map { "%02d".format(it) }, start % 60, wide, round = true) { set(minute = it) }
            if (!Clock.is24Hour) {
                val halves = DateFormatSymbols.getInstance(I18n.locale).amPmStrings.toList()
                Wheel(t("AM or PM"), halves, start / 720, wide * 1.3f, round = false) { set(hour = now / 60 % 12 + it * 12) }
            }
        }
    }
}
