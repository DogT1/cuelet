package com.tuvin.pixelautomations.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.graphics.vector.toPath
import androidx.compose.ui.unit.dp

/** How much of a symbol's width is empty in front of it. [mirrored]: the app reads from right to left, so its other side comes first. */
fun ImageVector.margin(mirrored: Boolean): Float {
    var left = viewportWidth
    var right = 0f
    fun look(group: VectorGroup): Unit = group.forEach {
        if (it is VectorGroup) look(it)
        if (it is VectorPath) {
            val at = it.pathData.toPath().getBounds()
            val line = if (it.stroke == null) 0f else it.strokeLineWidth / 2
            left = minOf(left, at.left - line)
            right = maxOf(right, at.right + line)
        }
    }
    look(root)
    return (if (mirrored && !autoMirror) viewportWidth - right else left) / viewportWidth
}

/** Symbols drawn for Cuelet, where the Material set has none that fits. */
object Glyphs {
    /** A thin arrow that turns back. */
    val Undo: ImageVector by lazy { glyph("Undo", mirrored = true) { line { turnBack { it } } } }
    val Redo: ImageVector by lazy { glyph("Redo", mirrored = true) { line { turnBack { 24f - it } } } }

    /** Thinner than Material's, as the ones on top of a page are on the iPhone. */
    val Plus: ImageVector by lazy {
        glyph("Plus") { line(1.75f) { moveTo(12f, 3.25f); lineTo(12f, 20.75f); moveTo(3.25f, 12f); lineTo(20.75f, 12f) } }
    }

    /** Three sheets on top of each other: a shortcut without a trigger. */
    val Stack: ImageVector by lazy {
        glyph("Stack") {
            line { moveTo(12f, 3.1f); lineTo(20.8f, 7.5f); lineTo(12f, 11.9f); lineTo(3.2f, 7.5f); close() }
            line { moveTo(3.2f, 12f); lineTo(12f, 16.4f); lineTo(20.8f, 12f) }
            line { moveTo(3.2f, 16.5f); lineTo(12f, 20.9f); lineTo(20.8f, 16.5f) }
        }
    }

    /** Three lines with a knob on each. */
    val Sliders: ImageVector by lazy {
        glyph("Sliders") {
            listOf(6f to 15.5f, 12f to 8.5f, 18f to 15.5f).forEach { (y, knob) ->
                line { moveTo(3.5f, y); lineTo(20.5f, y) }
                path(fill = SolidColor(Color.Black)) {
                    moveTo(knob - 2.7f, y)
                    arcToRelative(2.7f, 2.7f, 0f, isMoreThanHalf = true, isPositiveArc = true, 5.4f, 0f)
                    arcToRelative(2.7f, 2.7f, 0f, isMoreThanHalf = true, isPositiveArc = true, -5.4f, 0f)
                }
            }
        }
    }

    private fun PathBuilder.turnBack(x: (Float) -> Float) {
        moveTo(x(8.6f), 5f); lineTo(x(4.8f), 8.8f); lineTo(x(8.6f), 12.6f)
        moveTo(x(4.8f), 8.8f); lineTo(x(14.4f), 8.8f)
        arcTo(4.9f, 4.9f, 0f, isMoreThanHalf = false, isPositiveArc = x(0f) == 0f, x(14.4f), 18.6f)
        lineTo(x(10f), 18.6f)
    }

    private fun ImageVector.Builder.line(width: Float = 2f, draw: PathBuilder.() -> Unit) = path(
        stroke = SolidColor(Color.Black), strokeLineWidth = width, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round, pathBuilder = draw,
    )

    private fun glyph(name: String, mirrored: Boolean = false, draw: ImageVector.Builder.() -> Unit): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f, autoMirror = mirrored).apply(draw).build()
}
