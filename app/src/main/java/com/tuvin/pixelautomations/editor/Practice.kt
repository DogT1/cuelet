package com.tuvin.pixelautomations.editor

import android.animation.ValueAnimator
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.dp
import com.tuvin.pixelautomations.model.Action
import com.tuvin.pixelautomations.model.duration
import com.tuvin.pixelautomations.setup.t
import com.tuvin.pixelautomations.ui.SmallX
import com.tuvin.pixelautomations.ui.signals
import com.tuvin.pixelautomations.ui.withText

/** A shortcut that is made with a hint for each step, at the end of the tutorial. [steps]: the ones it began with. */
@Stable
class Practice(val steps: List<Action>) {
    var changed by mutableStateOf(false)
    var ran by mutableStateOf(false)

    /** Its number, once it is saved. */
    var id by mutableStateOf<Long?>(null)

    val next: Int get() = if (id != null) 4 else if (!changed) 1 else if (!ran) 2 else 3
}

/** What to do next in the [practice]. [running]: what it says to try is being tried. */
@Composable
fun Hint(practice: Practice, running: Boolean, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier.fillMaxWidth().background(colors.primaryContainer, MaterialTheme.shapes.medium)
            .border(1.dp, MaterialTheme.signals.fill.copy(alpha = 0.5f), MaterialTheme.shapes.medium).pointerInput(Unit) {} // or the card behind it gets the tap
            .padding(start = 14.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Box(Modifier.size(26.dp.withText()).background(MaterialTheme.signals.fill, CircleShape).clearAndSetSemantics {}, Alignment.Center) {
            Text("${practice.next}", color = Color.White, style = MaterialTheme.typography.titleSmall)
        }
        Text(
            when (practice.next) {
                1 -> t("Blue words can be changed. Tap “%s” and choose how long to wait.", duration(1))
                2 -> if (running) t("It's running. The square stops it.") else t("Now try it: tap the play button at the bottom.")
                3 -> t("Tap the x at the top. That saves it.")
                else -> t("There it is. Tap the card to run it, or hold it to see what else there is.")
            },
            Modifier.weight(1f).padding(vertical = 13.dp).semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodyMedium.copy(lineBreak = LineBreak.Heading), color = colors.onSurface,
        )
        SmallX(t("Hide This Hint"), onClick = onClose)
    }
}

/** A ring that spreads from a button again and again, while it is the one to tap. */
@Composable
fun Modifier.beckons(on: Boolean): Modifier {
    if (!on) return this
    val color = MaterialTheme.signals.fill
    val spread by rememberInfiniteTransition("beckon").animateFloat(0f, 1f, infiniteRepeatable(tween(1_400)), label = "beckon")
    return drawBehind {
        val way = if (ValueAnimator.areAnimatorsEnabled()) spread else 0.3f // it stands still where animations are off
        drawCircle(color.copy(alpha = 0.7f * (1 - way)), 17.dp.toPx() + 9.dp.toPx() * way, style = Stroke(2.5.dp.toPx()))
    }
}
