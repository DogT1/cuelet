package com.tuvin.pixelautomations.car

import android.app.UiModeManager
import android.content.ContentProvider
import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.graphics.Bitmap
import android.net.Uri
import android.os.ParcelFileDescriptor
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
import com.tuvin.pixelautomations.app
import com.tuvin.pixelautomations.editor.Look
import com.tuvin.pixelautomations.editor.look
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.setup.I18n
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.FileNotFoundException

/**
 * The pictures in the car: a shortcut's symbol, white on its colour as on its card. The list only holds their addresses, and Android Auto
 * asks for each one when it shows it: the pictures of many shortcuts are too much for one message from app to app.
 */
class CarPictures : ContentProvider() {
    override fun onCreate() = true

    override fun getType(uri: Uri) = "image/png"

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val ctx = requireContext()
        val a = uri.pathSegments.firstOrNull()?.toLongOrNull()?.let { runBlocking { ctx.app.repo.get(it) } } ?: throw FileNotFoundException("$uri")
        val file = File.createTempFile("car", null, ctx.cacheDir)
        try {
            file.outputStream().use { draw(a.look, strong(ctx)).compress(Bitmap.CompressFormat.PNG, 100, it) }
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        } finally {
            file.delete() // what is open can still be read
        }
    }

    override fun query(uri: Uri, projection: Array<String>?, selection: String?, selectionArgs: Array<String>?, sortOrder: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<String>?) = 0
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?) = 0

    companion object {
        private const val SIZE = 480

        private fun home(ctx: Context) = Uri.Builder().scheme(ContentResolver.SCHEME_CONTENT).authority("${ctx.packageName}.car").build()

        /** Lets the app [pkg] read them all. */
        fun show(ctx: Context, pkg: String) =
            ctx.grantUriPermission(pkg, home(ctx), Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION)

        /** Where the picture of [a] is. The address says what it looks like, or the car would keep the old one after a change. */
        fun of(ctx: Context, a: Automation): Uri =
            home(ctx).buildUpon().appendPath("${a.id}").appendPath("${a.look.hue}-${a.look.icon.name}-${strong(ctx)}-${I18n.hebrew}").build()

        /** Whether the phone is set to stronger colours, as for the cards. */
        private fun strong(ctx: Context) = ctx.getSystemService(UiModeManager::class.java).contrast >= 0.5f

        private fun draw(look: Look, strong: Boolean): Bitmap {
            val bitmap = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap.asImageBitmap())
            val side = SIZE.toFloat()
            val shades = if (strong) look.hue.strong else look.hue.usual
            val colour = LinearGradientShader(Offset.Zero, Offset(side * 0.325f, side), listOf(shades.top, shades.bottom))
            canvas.drawRect(Rect(0f, 0f, side, side), Paint().apply { shader = colour })
            // The symbol takes up 60 % in the middle.
            val scale = side * 0.6f / look.icon.viewportWidth
            val mirrored = look.icon.autoMirror && I18n.hebrew
            canvas.translate(side * if (mirrored) 0.8f else 0.2f, side * 0.2f)
            canvas.scale(if (mirrored) -scale else scale, scale)
            look.icon.root.filterIsInstance<VectorPath>().forEach { path ->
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
    }
}
