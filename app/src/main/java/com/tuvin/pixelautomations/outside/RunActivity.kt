package com.tuvin.pixelautomations.outside

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.widget.Toast
import com.tuvin.pixelautomations.app
import com.tuvin.pixelautomations.setup.t
import kotlinx.coroutines.runBlocking

/**
 * Runs a shortcut for its icon or for the tile, and closes before anything of it can be seen. No other app can open it, or it could run
 * whatever it likes: Android itself does that for the home screen and for Quick Settings, in this app's name.
 */
class RunActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getLongExtra(ID, 0)
        val now = SystemClock.uptimeMillis()
        val (last, at) = app.tapped
        app.tapped = id to now
        // The second of two quick taps would run a short one again.
        if (id != last || now - at >= 500) {
            val why = if (intent.getBooleanExtra(TILE, false)) t("Quick Settings") else t("Home screen")
            // This waits for the list, because Android shows a text of an app without permission for notifications only while it is in front.
            val text = runBlocking { Outside.run(app, id, why) }
            if (text != null) Toast.makeText(app, text, Toast.LENGTH_SHORT).show()
        }
        finish()
    }

    companion object {
        private const val ID = "id"
        private const val TILE = "tile"

        fun of(ctx: Context, id: Long): Intent = Intent(Intent.ACTION_RUN, null, ctx, RunActivity::class.java).putExtra(ID, id)

        fun byTile(ctx: Context, id: Long): PendingIntent =
            PendingIntent.getActivity(ctx, 0, of(ctx, id).putExtra(TILE, true), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }
}
