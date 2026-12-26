package com.tuvin.pixelautomations.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.tuvin.pixelautomations.setup.apart
import com.tuvin.pixelautomations.setup.t

/**
 * One line of a [Menu]: its text, with a symbol at the end. When the lines are choices, [chosen] says whether it is the
 * present one, which has a tick in front of it. [danger]: it deletes.
 */
class MenuItem(val text: String, val icon: ImageVector? = null, val danger: Boolean = false, val chosen: Boolean? = null, val onClick: () -> Unit)

/**
 * Below its anchor, or above it when there is more room, and never beyond the edge of the screen. With no room on either
 * side it covers the anchor, unless that can move: [makeRoom] is told how far up. Its side is in line with the anchor's,
 * apart from the [shade] around it. [top]: how high the status bar is, which is not part of the window's size here.
 */
private class NextTo(
    private val gap: Int, private val edge: Int, private val shade: Int, private val top: Int,
    private val makeRoom: ((Int) -> Unit)?, private val placed: (origin: TransformOrigin, covers: Boolean) -> Unit,
) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val leading = if (anchorBounds.center.x < windowSize.width / 2) anchorBounds.left - shade else anchorBounds.right + shade - popupContentSize.width
        val x = leading.coerceIn(edge, maxOf(edge, windowSize.width - popupContentSize.width - edge))
        val highest = top + edge
        val end = top + windowSize.height - edge
        val lowest = (end - popupContentSize.height).coerceAtLeast(highest)
        // What can move also comes wholly into sight.
        val anchor = if (makeRoom == null) anchorBounds.top else anchorBounds.top.coerceIn(highest, maxOf(highest, end - anchorBounds.height))
        val below = anchor + anchorBounds.height + gap
        val above = anchor - gap - popupContentSize.height
        val y = if (below <= lowest) below else if (above >= highest) above else lowest
        val beside = y == below || y == above
        makeRoom?.invoke(anchorBounds.top - if (beside) anchor else maxOf(highest, lowest - gap - anchorBounds.height))
        // It grows out of what was tapped.
        fun from(point: Int, start: Int, size: Int) = ((point - start).toFloat() / size.coerceAtLeast(1)).coerceIn(0f, 1f)
        val origin = TransformOrigin(from(anchorBounds.center.x, x, popupContentSize.width), from(anchorBounds.center.y, y, popupContentSize.height))
        placed(origin, !beside && makeRoom == null)
        return IntOffset(x, y)
    }
}

private val SHADE = 4.dp
private val EDGE = 12.dp

/** How high a menu can be in a window of [height] pixels if it shall not cover what it belongs to, which is [beside] pixels high. */
@Composable
internal fun roomBeside(beside: Float, height: Int, gap: Dp): Dp = with(LocalDensity.current) {
    val bars = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    (height - bars.getTop(this) - bars.getBottom(this) - beside).toDp() - gap - EDGE * 2 - SHADE * 2
}.coerceAtLeast(150.dp)

/**
 * A list of things to choose from or to do, [gap] away from what was tapped. A thicker line separates the [groups]. It
 * scrolls if it is higher than [most]. [makeRoom]: what was tapped can move up this many pixels if the menu needs it.
 */
@Composable
fun Menu(
    open: Boolean, onClose: () -> Unit, groups: List<List<MenuItem>>, gap: Dp = 8.dp, most: Dp = LocalConfiguration.current.screenHeightDp.dp * 0.7f,
    makeRoom: ((Int) -> Unit)? = null,
) {
    val shown = remember { MutableTransitionState(false) }
    shown.targetState = open
    if (!shown.currentState && !shown.targetState) return
    val density = LocalDensity.current
    var origin by remember { mutableStateOf(TransformOrigin.Center) }
    var covers by remember { mutableStateOf(false) }
    // While it goes away it still shows what it had.
    var kept by remember { mutableStateOf(groups) }
    if (open) kept = groups
    val top = WindowInsets.systemBars.union(WindowInsets.displayCutout).getTop(density)
    val place = remember(density, top) {
        with(density) { NextTo(gap.roundToPx(), EDGE.roundToPx(), SHADE.roundToPx(), top, makeRoom) { from, over -> origin = from; covers = over } }
    }
    // The second of two quick taps on what opened it doesn't close it, nor does it choose something that came to the same
    // place. One next to it doesn't go through to the page.
    val just = justOpened(500)
    val beside = {
        if (!LateTaps.ignored) {
            LateTaps.ignore()
            onClose()
        }
    }
    Popup(place, beside, PopupProperties(focusable = true)) {
        LaunchedEffect(Unit) { LateTaps.ignore(300) }
        AnimatedVisibility(
            shown, enter = scaleIn(spring(0.8f, 420f), 0.35f, origin) + fadeIn(tween(90)),
            exit = scaleOut(tween(160), 0.7f, origin) + fadeOut(tween(160)),
        ) {
            val shape = MaterialTheme.shapes.medium
            val rim = MaterialTheme.signals.rim
            // In the dark the page's black would cut the menu into pieces.
            val gapColor = if (ThemeSettings.isDark(isSystemInDarkTheme())) Color.Black.copy(alpha = 0.3f) else MaterialTheme.colorScheme.background
            Column(
                // The window around it ends 20 dp from the menu, and the shadow has to be gone by then.
                Modifier.numb({ covers && just() }).padding(SHADE).width(252.dp).heightIn(max = most).softShadow(14.dp, blur = 13.dp, down = 4.dp, strength = 0.2f)
                    .clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .then(if (rim != null) Modifier.border(1.dp, rim, shape) else Modifier).verticalScroll(rememberScrollState()),
            ) {
                kept.forEachIndexed { g, items ->
                    if (g > 0) Box(Modifier.fillMaxWidth().height(7.dp).background(gapColor))
                    items.forEachIndexed { i, item ->
                        if (i > 0) Hairline()
                        MenuLine(item) {
                            if (shown.targetState) { // not a second time while it goes away
                                shown.targetState = false
                                LateTaps.ignore()
                                onClose()
                                item.onClick()
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuLine(item: MenuItem, onClick: () -> Unit) {
    val color = if (item.danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    val on = item.chosen == true
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).semantics { if (on) stateDescription = t("Chosen") }
            .heightIn(min = 48.dp).padding(start = if (item.chosen == null) 16.dp else 10.dp, end = 16.dp, top = 9.dp, bottom = 9.dp),
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) {
        if (item.chosen != null) {
            Box(Modifier.size(20.dp.withText())) { if (on) Icon(Icons.Rounded.Check, null, Modifier.size(20.dp.withText()), tint = color) }
        }
        Text(apart(item.text), Modifier.weight(1f), color = color, style = MaterialTheme.typography.bodyLarge)
        if (item.icon != null) Icon(item.icon, null, Modifier.size(22.dp.withText()), tint = color)
    }
}
