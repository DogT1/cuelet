package com.tuvin.pixelautomations.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.toSize

/** Which one of the things on a page was pressed for long: a [LiftArea] shows it lifted off the page, with its menu. */
@Stable
class Lift {
    internal val places = mutableMapOf<Long, LayoutCoordinates>()
    internal var held by mutableStateOf<Held?>(null)
    internal var open by mutableStateOf(false)

    fun take(id: Long) {
        val place = places[id]?.takeIf { it.isAttached } ?: return
        held = Held(id, Rect(place.positionInRoot(), place.size.toSize()), place.findRootCoordinates().size)
        open = true
    }
}

/** [at]: where it was on the [screen] when it was pressed. */
internal class Held(val id: Long, val at: Rect, val screen: IntSize)

/** For what can be lifted off the page. Meanwhile it is out of sight there. */
fun Modifier.liftedBy(lift: Lift, id: Long): Modifier =
    onGloballyPositioned { lift.places[id] = it }.graphicsLayer { alpha = if (lift.held?.id == id) 0f else 1f }

/**
 * A [page] that goes dark and out of focus while something is lifted off it. That is drawn once more in front of it by
 * [face], with a [menu] of what can be done to it. [cards]: they are cards, not rows.
 */
@Composable
fun LiftArea(lift: Lift, cards: Boolean, menu: @Composable (Long) -> List<List<MenuItem>>, face: @Composable (Long) -> Unit, page: @Composable () -> Unit) {
    val up = animateFloatAsState(if (lift.open) 1f else 0f, spring(0.8f, 420f), label = "lift") { if (!lift.open) lift.held = null }
    // Another page has come before it was back in its place.
    DisposableEffect(lift) { onDispose { lift.open = false; lift.held = null } }
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().behind(up)) { page() }
        lift.held?.let { held ->
            val density = LocalDensity.current
            val size = with(density) { held.at.size.toDpSize() }
            // A card grows more than what is as wide as the page, and away from the side where its menu begins.
            val small = cards && held.at.width < held.screen.width * 0.6f
            val growth = if (small) 0.12f else 0.06f
            val origin = TransformOrigin(if (!small) 0.5f else if (held.at.center.x < held.screen.width / 2f) 0f else 1f, 0.5f)
            // The menu goes by where it was; only what is drawn moves out of its way.
            Box(Modifier.align(AbsoluteAlignment.TopLeft).absoluteOffset { held.at.topLeft.round() }.size(size)) {
                key(held) {
                    var room by remember { mutableIntStateOf(0) }
                    val moved by animateIntAsState(if (lift.open) room else 0, spring(0.8f, 420f), label = "room")
                    Box(
                        Modifier.fillMaxSize().clearAndSetSemantics {}.graphicsLayer {
                            translationY = -moved.toFloat()
                            scaleX = 1f + growth * up.value
                            scaleY = scaleX
                            transformOrigin = origin
                        },
                    ) {
                        Shade(up, corner = if (cards) 18.dp else 12.dp)
                        face(held.id)
                    }
                    Menu(
                        lift.open, onClose = { lift.open = false }, menu(held.id), gap = 24.dp,
                        most = roomBeside(held.at.height, held.screen.height, 24.dp), makeRoom = { room = it },
                    )
                }
            }
        }
    }
}

private fun Modifier.behind(up: State<Float>) = graphicsLayer {
    val blur = 10.dp.toPx() * up.value
    renderEffect = if (blur > 0.5f) BlurEffect(blur, blur, TileMode.Clamp) else null
}.drawWithContent {
    drawContent()
    if (up.value > 0f) drawRect(Color.Black, alpha = 0.2f * up.value.coerceAtMost(1f))
}

/** The shadow grows with the height. */
@Composable
private fun Shade(up: State<Float>, corner: Dp) =
    Box(Modifier.fillMaxSize().softShadow(corner, blur = 22.dp, down = 8.dp, strength = 0.22f * up.value.coerceIn(0f, 1f)))
