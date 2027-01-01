package com.tuvin.pixelautomations.outside

import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.service.quicksettings.TileService
import android.util.Log
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import com.tuvin.pixelautomations.app
import com.tuvin.pixelautomations.car.forTheCar
import com.tuvin.pixelautomations.editor.currentNames
import com.tuvin.pixelautomations.editor.look
import com.tuvin.pixelautomations.editor.picture
import com.tuvin.pixelautomations.editor.signature
import com.tuvin.pixelautomations.editor.symbol
import com.tuvin.pixelautomations.editor.withCurrentNames
import com.tuvin.pixelautomations.editor.withNames
import com.tuvin.pixelautomations.engine.Engine
import com.tuvin.pixelautomations.engine.TAG
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.Trigger
import com.tuvin.pixelautomations.model.sends
import com.tuvin.pixelautomations.setup.bare
import com.tuvin.pixelautomations.setup.t
import kotlin.math.roundToInt
import kotlinx.coroutines.runBlocking

/**
 * What runs a shortcut without opening the app: icons on the home screen, the list that comes with a long press on Cuelet's own icon,
 * and one tile in Quick Settings. Android keeps all of these by itself, so [sync] has to tell it what has changed.
 */
object Outside {
    private const val PREFS = "settings"
    private const val KEY = "tile"
    private const val THERE = "tileThere"

    /** Home screens show about this many over an app's icon. */
    private const val LISTED = 4

    /** The number of the shortcut that the tile runs, or 0. A deleted one stays, because Undo brings it back under the same number. */
    var tile by mutableLongStateOf(0)
        private set

    /** What [sync] has told Android last. */
    private var told: List<Any>? = null

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(ctx: Context) {
        tile = prefs(ctx).getLong(KEY, 0)
        told = null
    }

    // ---- A tap ----

    /**
     * What a tap on an icon or on the tile does: the same as one on the card, so one that sends a message asks first. Only an unfinished
     * one can't open the editor from here. It runs as far as it gets, and a notification says what went wrong. Returns what there is to
     * say at once.
     */
    suspend fun run(ctx: Context, id: Long, why: String): String? {
        val all = ctx.app.repo.all().withCurrentNames()
        val a = all.firstOrNull { it.id == id } ?: return t("This one isn't in the list any more.")
        if (id !in Engine.runs) {
            if (a.sends(all)) return Engine.ask(ctx, a, why, says = t("It sends a message without asking again."), hand = true)
            Engine.launchRun(ctx, id) { Engine.run(ctx, a, why, notify = false, tapped = true) }
        }
        return t("Running “%s”…", name(a.clean(all)))
    }

    // ---- Icons ----

    /** The first ones on the page with the shortcuts, if they wait for a tap. [most]: as many as Android takes. */
    fun listed(all: List<Automation>, most: Int): List<Automation> = all.asReversed().filter { it.trigger == Trigger.Manual }.take(minOf(LISTED, most))

    /** Whether the home screen takes icons from apps. */
    fun canPin(ctx: Context): Boolean = manager(ctx).isRequestPinShortcutSupported

    /** The home screen asks whether it may put the icon there, and where. */
    fun pin(ctx: Context, a: Automation) {
        manager(ctx).enableShortcuts(listOf("${a.id}")) // it may have been deleted and brought back just now
        manager(ctx).requestPinShortcut(icon(ctx, a.clean(runBlocking { ctx.app.repo.all() })), null)
    }

    private fun manager(ctx: Context) = ctx.getSystemService(ShortcutManager::class.java)

    private fun icon(ctx: Context, a: Automation, place: Int = 0): ShortcutInfo {
        val side = (108 * ctx.resources.displayMetrics.density).roundToInt()
        return ShortcutInfo.Builder(ctx, "${a.id}").setShortLabel(name(a)).setRank(place).setIntent(RunActivity.of(ctx, a.id))
            // Whatever shape the home screen cuts out of it, two thirds of the width are left.
            .setIcon(Icon.createWithAdaptiveBitmap(a.look.picture(ctx, side, shown = 2f / 3))).build()
    }

    /** As in the car, others may read along here, and the home screen keeps the name for itself. */
    private fun name(a: Automation) = a.forTheCar().title.bare()

    /** The shortcut that it runs is called by a name that others may read, too. The app's own pages call it by its calendars as well. */
    private fun Automation.clean(all: List<Automation>) = withNames(all.currentNames { it.forTheCar().title })

    // ---- The tile ----

    /** What the tile shows, and the number of the shortcut that it runs. */
    class Face(val id: Long, val name: String, val icon: Icon)

    private fun face(a: Automation) = Face(a.id, name(a), Icon.createWithBitmap(a.look.symbol(96)))

    /** Null: none was chosen, or it was deleted. */
    suspend fun onTile(ctx: Context): Face? =
        tile.takeIf { it != 0L }?.let { id -> ctx.app.repo.all().withCurrentNames { it.forTheCar().title }.firstOrNull { it.id == id } }?.let(::face)

    private fun service(ctx: Context) = ComponentName(ctx, RunTile::class.java)

    /** From now on the tile runs number [id], or nothing. */
    fun choose(ctx: Context, id: Long) {
        tile = id
        prefs(ctx).edit().putLong(KEY, id).apply()
        TileService.requestListeningState(ctx, service(ctx))
    }

    /** The tile was put into Quick Settings, or taken out, and its shortcut with it. */
    fun placed(ctx: Context, there: Boolean) {
        prefs(ctx).edit().putBoolean(THERE, there).apply()
        if (!there) choose(ctx, 0)
    }

    /** The tile runs [a] from now on. Android asks whether it may put the tile into Quick Settings, unless it is there. */
    fun addTile(ctx: Context, a: Automation) {
        val before = tile
        choose(ctx, a.id)
        val face = face(a.clean(runBlocking { ctx.app.repo.all() }))
        ctx.getSystemService(StatusBarManager::class.java).requestAddTileService(service(ctx), face.name, face.icon, ctx.mainExecutor) { answer ->
            when {
                answer == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> {}
                answer == StatusBarManager.TILE_ADD_REQUEST_ERROR_REQUEST_IN_PROGRESS -> {} // the question is still there
                // After three refusals Android says no without asking, even if somebody has put the tile there by hand since then.
                answer == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED || prefs(ctx).getBoolean(THERE, false) ->
                    say(ctx, t("The tile in Quick Settings now runs “%s”.", face.name))
                else -> {
                    if (tile == a.id) choose(ctx, before)
                    say(ctx, t("Not added. To do it by hand, edit the tiles in Quick Settings."))
                }
            }
        }
    }

    /** No app can take its tile away by itself. */
    fun clearTile(ctx: Context) {
        choose(ctx, 0)
        say(ctx, t("The tile is empty now. To take it away, edit Quick Settings."))
    }

    private fun say(ctx: Context, text: String) = Toast.makeText(ctx, text, Toast.LENGTH_LONG).show()

    // ---- Both ----

    /** Brings the icons and the tile in line with [all] the saved automations. Not on the main thread: Android may take its time. */
    fun sync(ctx: Context, all: List<Automation>) {
        try {
            val here = all.withCurrentNames { it.forTheCar().title }
            val listed = listed(here, manager(ctx).maxShortcutCountPerActivity)
            val icons = manager(ctx).pinnedShortcuts.map { it.id }.sorted()
            val kept = here.filter { "${it.id}" in icons }
            val gone = icons - kept.map { "${it.id}" }.toSet()
            val deleted = t("This shortcut was deleted in Cuelet.")
            fun faces(of: List<Automation>) = of.map { Triple(it.id, name(it), it.look.signature(ctx)) }
            // With the text, which changes with the language, as does what the tile says without a shortcut.
            val now = listOf(deleted, gone, faces(kept), faces(listed), faces(here.filter { it.id == tile }))
            if (now == told) return
            told = null // if Android breaks off halfway, all of it has to be told again
            manager(ctx).disableShortcuts(gone, deleted)
            manager(ctx).enableShortcuts(kept.map { "${it.id}" })
            // False: Android has heard enough from an app that isn't open. The next time it is all told again.
            val done = manager(ctx).updateShortcuts(kept.map { icon(ctx, it) }) && manager(ctx).setDynamicShortcuts(listed.mapIndexed { i, a -> icon(ctx, a, i) })
            TileService.requestListeningState(ctx, service(ctx))
            if (done) told = now
        } catch (e: Exception) {
            Log.w(TAG, "icons and tile not brought in line", e)
        }
    }
}
