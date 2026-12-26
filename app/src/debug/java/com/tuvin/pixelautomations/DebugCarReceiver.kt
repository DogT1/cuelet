package com.tuvin.pixelautomations

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.MediaMetadata
import android.media.browse.MediaBrowser
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.util.Log
import com.tuvin.pixelautomations.car.CarService
import com.tuvin.pixelautomations.engine.TAG

/**
 * Debug builds only: do what Android Auto does, without a car. Logs all pages of the list, and then what the car is told about a run.
 * Needs: Settings > Android Auto > Show Shortcuts in Android Auto
 *   adb shell am broadcast -n com.tuvin.pixelautomations/.DebugCarReceiver
 *   adb shell am broadcast -n com.tuvin.pixelautomations/.DebugCarReceiver --es tap run/3        (an entry's id, from the log)
 *   adb shell "am broadcast -n com.tuvin.pixelautomations/.DebugCarReceiver --es say 'good night'"
 *   adb shell am broadcast -n com.tuvin.pixelautomations/.DebugCarReceiver --ez stop true
 */
class DebugCarReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        // Connected all the time, like a car: with its last connection the service ends, and then nobody there knows what is running.
        if (browser?.isConnected == true) return command(intent)
        browser = MediaBrowser(ctx.applicationContext, ComponentName(ctx, CarService::class.java), object : MediaBrowser.ConnectionCallback() {
            override fun onConnected() {
                controller = MediaController(ctx.applicationContext, browser!!.sessionToken).also { it.registerCallback(told) }
                command(intent)
            }

            override fun onConnectionFailed() = log("not connected: is it switched on in Settings > Android Auto?")
        }, null).also { it.connect() }
    }

    private fun command(intent: Intent) {
        val car = controller!!.transportControls
        val (tap, say) = intent.getStringExtra("tap") to intent.getStringExtra("say")
        when {
            tap != null -> car.playFromMediaId(tap, null)
            say != null -> car.playFromSearch(say, null)
            intent.getBooleanExtra("stop", false) -> car.stop()
            else -> open(browser!!.root)
        }
    }

    private fun open(page: String): Unit = browser!!.subscribe(page, object : MediaBrowser.SubscriptionCallback() {
        override fun onChildrenLoaded(page: String, entries: List<MediaBrowser.MediaItem>) {
            log("page $page: ${entries.size} entries")
            entries.forEach {
                log("  ${it.mediaId}: ${it.description.title} | ${it.description.subtitle} | ${it.description.iconUri}")
                if (it.isBrowsable) open(it.mediaId!!)
            }
        }
    })

    private companion object {
        // Kept, or they would be gone before anything arrives.
        var browser: MediaBrowser? = null
        var controller: MediaController? = null

        val told = object : MediaController.Callback() {
            override fun onPlaybackStateChanged(state: PlaybackState?) = log("state ${state?.state}, error ${state?.errorMessage}")
            override fun onMetadataChanged(shown: MediaMetadata?) = log("shows ${shown?.description}")
        }

        fun log(what: String) { Log.i(TAG, "car: $what") }
    }
}
