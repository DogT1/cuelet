package com.tuvin.pixelautomations.car

import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import com.tuvin.pixelautomations.engine.Engine
import com.tuvin.pixelautomations.engine.RunResult
import com.tuvin.pixelautomations.engine.launchCatching
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.short
import com.tuvin.pixelautomations.setup.bare
import com.tuvin.pixelautomations.setup.t
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay

/**
 * Runs what was asked for in the car, and shows there how it goes the way a player does: the [session] plays while a run goes on, says
 * for a moment how it ended, and then plays nothing.
 */
class CarRuns(private val ctx: Context, private val scope: CoroutineScope, private val session: MediaSession) {
    /** What was asked for in the car and still runs. The car shows the last one. */
    private val running = mutableListOf<Automation>()

    /** Active for the moment in which the car says something else. */
    private var saying: Job? = null

    /** What the car says as long as there is nothing else to say. */
    var idle: String? = null
        set(value) {
            field = value
            settle()
        }

    fun run(a: Automation) {
        // A second tap, or one that goes back to a run from before, starts nothing.
        val again = running.removeAll { it.id == a.id }
        running += a
        rest()
        if (again) return
        var result: RunResult? = null
        // It isn't run twice at the same time if its trigger was faster.
        if (a.id !in Engine.runs) Engine.launchRun(ctx, a.id) { result = Engine.run(ctx, a, t("Android Auto"), notify = false, tapped = true) }
        scope.launchCatching {
            // At least for a moment: the second of two quick taps would run a short one again.
            do delay(500) while (a.id in Engine.runs)
            running.removeAll { it.id == a.id }
            val end = result
            when {
                end == null -> settle() // it was stopped, or something else had started it
                end.failure != null -> say(PlaybackState.STATE_ERROR, t("Failed: %s", brief(end.failure.substringBefore(" · "))), a)
                else -> say(PlaybackState.STATE_STOPPED, brief(end.notes.ifEmpty { listOf(t("Done")) }.joinToString(" · ")), a)
            }
        }
    }

    fun stop() {
        running.lastOrNull()?.let { Engine.stop(ctx, it.id) }
    }

    /** Says why nothing runs. */
    fun refuse(why: String) = say(PlaybackState.STATE_ERROR, why)

    private fun say(state: Int, text: String, a: Automation? = null) {
        saying?.cancel()
        show(state, text, a)
        saying = scope.launchCatching { delay(MOMENT); rest() }
    }

    /** The same as [rest], but what the car says just now may be read to the end. */
    private fun settle() {
        if (saying?.isActive != true) rest()
    }

    /** Shows what still runs, or else nothing. */
    private fun rest() {
        saying?.cancel()
        val a = running.lastOrNull()
        if (a != null) show(PlaybackState.STATE_PLAYING, t("Running…"), a)
        else show(if (idle == null) PlaybackState.STATE_NONE else PlaybackState.STATE_ERROR, idle)
    }

    private fun show(state: Int, text: String?, a: Automation? = null) {
        session.setMetadata(a?.let {
            // A car may also show these behind the wheel, on a display that doesn't know the marks for the reading direction.
            MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE, it.forTheCar().title.bare())
                .putString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE, text?.bare())
                .putString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI, "${CarPictures.of(ctx, it)}").build()
        })
        // Not “play”: a car sends that to the last player by itself when the phone is connected.
        val asked = PlaybackState.ACTION_PLAY_FROM_MEDIA_ID or PlaybackState.ACTION_PLAY_FROM_SEARCH
        val ends = PlaybackState.ACTION_STOP or PlaybackState.ACTION_PAUSE
        session.setPlaybackState(
            PlaybackState.Builder().setActions(if (running.isEmpty()) asked else asked or ends)
                .setState(state, PlaybackState.PLAYBACK_POSITION_UNKNOWN, 1f)
                .setErrorMessage(text.takeIf { state == PlaybackState.STATE_ERROR }).build(),
        )
        session.isActive = a != null || running.isNotEmpty()
    }

    private companion object {
        /** Long enough to read a line at a glance or two, in milliseconds. */
        const val MOMENT = 8_000L

        /** A line or two. Of a web address only whose it is: the rest is long, and may be a key. */
        fun brief(text: String) = short(sites(text), 80)
    }
}
