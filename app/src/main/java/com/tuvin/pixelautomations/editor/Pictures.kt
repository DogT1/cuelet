package com.tuvin.pixelautomations.editor

import android.app.UiModeManager
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PaintingStyle
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.toPath
import com.tuvin.pixelautomations.setup.I18n

// Pictures of a shortcut for what isn't drawn by the app itself: the car, the home screen and Quick Settings.

/** Whether the phone is set to stronger colours, as for the cards. */
private fun strong(ctx: Context) = ctx.getSystemService(UiModeManager::class.java).contrast >= 0.5f

/** Says what the pictures look like. Whoever has kept one needs a new one once this has changed. */
fun Look.signature(ctx: Context): String = "$hue-${icon.name}-${strong(ctx)}-${I18n.hebrew}"

/**
 * The symbol, white on its colour as on the card, in a square with [side] pixels. [shown]: how much of the width can be seen, in the
 * middle. A home screen cuts off the rest.
 */
fun Look.picture(ctx: Context, side: Int, shown: Float = 1f): Bitmap = draw(side, 0.6f * shown) { canvas ->
    val shades = if (strong(ctx)) hue.strong else hue.usual
    val edge = side * (1 - shown) / 2
    val colour = LinearGradientShader(Offset(edge, edge), Offset(edge + side * shown * 0.325f, side - edge), listOf(shades.top, shades.bottom))
    canvas.drawRect(Rect(0f, 0f, side.toFloat(), side.toFloat()), Paint().apply { shader = colour })
}

/** The symbol alone, for where Android gives it its colour. */
fun Look.symbol(side: Int): Bitmap = draw(side, 1f) {}

/** The symbol takes up [share] of the width in the middle, over what [ground] draws. */
private fun Look.draw(side: Int, share: Float, ground: (Canvas) -> Unit): Bitmap {
    val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap.asImageBitmap())
    ground(canvas)
    val scale = side * share / icon.viewportWidth
    val edge = side * (1 - share) / 2
    val mirrored = icon.autoMirror && I18n.hebrew
    canvas.translate(if (mirrored) side - edge else edge, edge)
    canvas.scale(if (mirrored) -scale else scale, scale)
    icon.root.filterIsInstance<VectorPath>().forEach { path ->
        canvas.drawPath(path.pathData.toPath(), Paint().apply {
            color = Color.White
            if (path.stroke != null) {
                style = PaintingStyle.Stroke
                strokeWidth = path.strokeLineWidth
                strokeCap = path.strokeLineCap
                strokeJoin = path.strokeLineJoin
            }
        })
    }
    return bitmap
}
