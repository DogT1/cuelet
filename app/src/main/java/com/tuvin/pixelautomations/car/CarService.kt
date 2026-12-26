package com.tuvin.pixelautomations.car

import android.content.ComponentName
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.media.browse.MediaBrowser.MediaItem
import android.media.session.MediaSession
import android.os.Bundle
import android.os.Process
import android.os.SystemClock
import android.provider.MediaStore
import android.service.media.MediaBrowserService
import androidx.car.app.connection.CarConnection
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.asFlow
import com.tuvin.pixelautomations.actions.ShizukuShell
import com.tuvin.pixelautomations.app
import com.tuvin.pixelautomations.editor.withCurrentNames
import com.tuvin.pixelautomations.engine.launchCatching
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.short
import com.tuvin.pixelautomations.setup.Clock
import com.tuvin.pixelautomations.setup.I18n
import com.tuvin.pixelautomations.setup.t
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine

/**
 * The shortcuts on the car's screen. An app that draws pages of its own there has to come from the Play Store, but a player doesn't.
 * So this is one: its library is the list of shortcuts, and to play one is to run it.
 */
class CarService : MediaBrowserService() {
    private val scope = MainScope()
    private lateinit var session: MediaSession
    private lateinit var runs: CarRuns
    private var list = CarList(this, emptyList())
    private var inCar = false

    /** The pages that were asked for, and when. */
    private val opened = mutableMapOf<String, Long>()

    /** All other commands, “play” among them, do nothing: see [CarRuns]. */
    private val commands = object : MediaSession.Callback() {
        override fun onPlayFromMediaId(mediaId: String?, extras: Bundle?) = ifWelcome {
            val a = list.tapped(mediaId)
            when {
                a == null -> runs.refuse(t("This one isn't in the list any more."))
                // The second of two quick taps isn't an answer: nobody has read the question yet.
                justAsked(a) -> runs.refuse(t("Too quick: nothing was sent. Tap again."))
                else -> runs.run(a)
            }
        }

        @Suppress("DEPRECATION") // for the playlist: Android has none any more, but the assistant does
        override fun onPlayFromSearch(query: String?, extras: Bundle?) = ifWelcome {
            // If the assistant takes the name for that of a song, the query may hold the artist as well.
            val song = listOf(MediaStore.EXTRA_MEDIA_TITLE, MediaStore.EXTRA_MEDIA_ALBUM, MediaStore.EXTRA_MEDIA_PLAYLIST).mapNotNull { extras?.getString(it) }
            val found = list.called(query.orEmpty(), song)
            when {
                found.size == 1 -> runs.run(found.single())
                query.isNullOrBlank() -> runs.refuse(t("Say which shortcut to run."))
                found.isEmpty() -> runs.refuse(t("“%s” isn't in the list.", short(query)))
                else -> runs.refuse(t("More than one is called “%s”.", short(query)))
            }
        }

        override fun onPause() = ifWelcome(runs::stop)
        override fun onStop() = ifWelcome(runs::stop)
    }

    private fun justAsked(a: Automation) = opened[CarList.ASK + a.id]?.let { SystemClock.uptimeMillis() - it < 1_000 } == true

    /** Any app that may read notifications can send commands to all players. */
    private fun ifWelcome(act: () -> Unit) {
        val from = session.currentControllerInfo
        if (!isWelcome(this, from.packageName, from.uid)) return
        // Whoever is near the phone can talk to the assistant, even while the phone is locked.
        if (from.packageName == ASSISTANT && !inCar) runs.refuse(t("Voice only works in Android Auto.")) else act()
    }

    override fun onCreate() {
        super.onCreate()
        session = MediaSession(this, "Cuelet")
        session.setCallback(commands)
        runs = CarRuns(app, scope, session) // not this service, which a run may outlive
        scope.launchCatching {
            combine(
                app.repo.automations, snapshotFlow { I18n.locale to Clock.is24Hour }, CarConnection(app).type.asFlow(), ShizukuShell.comes,
            ) { all, _, connection, _ -> all to connection }.collect { (all, connection) ->
                list = CarList(this, all.withCurrentNames { it.forTheCar().title })
                inCar = connection != CarConnection.CONNECTION_TYPE_NOT_CONNECTED
                runs.idle = if (list.isEmpty) t("No shortcuts for the car yet.") else null
                // The car connects once it has this, and what it opens with depends on what the session says by then.
                if (sessionToken == null) sessionToken = session.sessionToken
                // Not the questions: they would count as just asked.
                opened.keys.filterNot { it.startsWith(CarList.ASK) }.forEach(::notifyChildrenChanged)
            }
        }
    }

    override fun onGetRoot(clientPackageName: String, clientUid: Int, rootHints: Bundle?): BrowserRoot? {
        if (!isWelcome(this, clientPackageName, clientUid)) return null
        CarPictures.show(this, clientPackageName)
        return BrowserRoot(CarList.HOME, null)
    }

    override fun onLoadChildren(parentId: String, result: Result<List<MediaItem>>) {
        opened[parentId] = SystemClock.uptimeMillis()
        result.sendResult(list.on(parentId))
    }

    override fun onDestroy() {
        scope.cancel()
        session.release()
        super.onDestroy()
    }

    companion object {
        const val ANDROID_AUTO = "com.google.android.projection.gearhead"
        private const val ASSISTANT = "com.google.android.googlequicksearchbox"

        /**
         * Whether the app [pkg] with this [uid] may see the shortcuts and run them. They can send messages and open doors, and any app can
         * reach this service: only Android Auto and Google's assistant may, as they came with the phone, and Cuelet itself.
         */
        fun isWelcome(ctx: Context, pkg: String, uid: Int): Boolean =
            uid == Process.myUid() || pkg in setOf(ANDROID_AUTO, ASSISTANT) && cameWithThePhone(ctx, pkg)?.uid == uid

        /** Whether there is an Android Auto that is let in. */
        fun hasAndroidAuto(ctx: Context): Boolean = cameWithThePhone(ctx, ANDROID_AUTO) != null

        private fun cameWithThePhone(ctx: Context, pkg: String): ApplicationInfo? =
            runCatching { ctx.packageManager.getApplicationInfo(pkg, 0) }.getOrNull()?.takeIf { it.flags and ApplicationInfo.FLAG_SYSTEM != 0 }

        private fun name(ctx: Context) = ComponentName(ctx, CarService::class.java)

        fun isOn(ctx: Context): Boolean = ctx.packageManager.getComponentEnabledSetting(name(ctx)) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED

        /** While it is off, no app finds a player here. */
        fun turn(ctx: Context, on: Boolean) = ctx.packageManager.setComponentEnabledSetting(
            name(ctx), if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP,
        )
    }
}
