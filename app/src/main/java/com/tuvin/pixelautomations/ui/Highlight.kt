package com.tuvin.pixelautomations.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.focusable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.platform.LocalFocusManager
import kotlinx.coroutines.launch

/**
 * What is touched turns grey at once and fades back, as on the iPhone, instead of Android's circle that spreads. [press] is
 * how strongly: 0 for what shows a touch in another way.
 */
data class Highlight(private val color: Color, private val press: Float = 0.12f) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = HighlightNode(interactionSource, color, press)
}

/** For a row with nothing to tap: a keyboard can walk to it all the same, so that its arrow keys move the page. */
@Composable
fun Modifier.reachable(): Modifier {
    val keys = remember { MutableInteractionSource() }
    return indication(keys, LocalIndication.current).focusable(interactionSource = keys)
}

/** For a text of several lines: Tab leads on from it as from any other field. Compose would write a tab into it, which nobody sees. */
@Composable
fun Modifier.tabLeadsOn(): Modifier {
    val focus = LocalFocusManager.current
    return onPreviewKeyEvent {
        if (it.key == Key.Tab && it.type == KeyEventType.KeyDown) focus.moveFocus(if (it.isShiftPressed) FocusDirection.Previous else FocusDirection.Next)
        it.key == Key.Tab
    }
}

private class HighlightNode(private val touches: InteractionSource, private val color: Color, private val press: Float) :
    Modifier.Node(), DrawModifierNode {
    private val strength = Animatable(0f)

    override fun onAttach() {
        coroutineScope.launch {
            val held = mutableSetOf<Any>()
            touches.interactions.collect { touch ->
                when (touch) {
                    is PressInteraction.Press, is FocusInteraction.Focus, is HoverInteraction.Enter -> held += touch
                    is PressInteraction.Release -> held -= touch.press
                    is PressInteraction.Cancel -> held -= touch.press
                    is FocusInteraction.Unfocus -> held -= touch.focus
                    is HoverInteraction.Exit -> held -= touch.enter
                }
                val pressed = held.any { it is PressInteraction.Press }
                // Moving on with a keyboard, the row in focus has to be easy to see.
                val to = if (pressed) press else if (held.any { it is FocusInteraction.Focus }) 0.16f else if (held.isNotEmpty()) 0.05f else 0f
                launch { if (pressed) strength.snapTo(to) else strength.animateTo(to, tween(280)) }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        if (strength.value > 0f) drawRect(color, alpha = strength.value)
    }
}
