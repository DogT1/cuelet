package com.tuvin.pixelautomations.actions

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibratorManager
import com.tuvin.pixelautomations.engine.Notifications
import com.tuvin.pixelautomations.setup.t
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/** For the Ring step: the phone's alarm sound at full volume, so that nobody misses it and a lost phone is found, until someone taps Stop or unlocks it. */
object Ringing {
    /** The clock of most phones gives up after that time, too. */
    private const val MOST = 10 * 60_000L

    private val one = Mutex()
    @Volatile private var stopped = CompletableDeferred<Unit>()

    /** What it has to say, for the page with the button. Null while it doesn't ring. */
    internal val says = MutableStateFlow<String?>(null)

    /** Returns when it is over. Another run that wants to ring meanwhile waits for the same tap. */
    suspend fun ring(ctx: Context, text: String) {
        if (!one.tryLock()) {
            if (text.isNotBlank()) says.updateAndGet { it?.plus("\n" + text) }?.let { Notifications.ringing(ctx, it) }
            return one.withLock { }
        }
        val audio = ctx.getSystemService(AudioManager::class.java)
        val vibrator = ctx.getSystemService(VibratorManager::class.java).defaultVibrator
        val volume = audio.getStreamVolume(AudioManager.STREAM_ALARM).takeUnless { audio.isStreamMute(AudioManager.STREAM_ALARM) } // muted, it reads 0
        val loudest = audio.getStreamMaxVolume(AudioManager.STREAM_ALARM)
        var sound: Ringtone? = null
        val unlocked = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) = stop()
        }
        try {
            stopped = CompletableDeferred()
            says.value = text.ifBlank { t("Your phone is ringing") }
            // Whoever unlocks the phone has found it. Without a PIN or the like, Android may report that each time the screen turns on, which the ringing makes it do.
            if (ctx.getSystemService(KeyguardManager::class.java).isDeviceSecure) ctx.registerReceiver(unlocked, IntentFilter(Intent.ACTION_USER_PRESENT))
            Notifications.ringing(ctx, says.value.orEmpty()) // before the sound: if it can't be shown, nobody could stop that
            volume?.let { kept(ctx).edit().putInt(VOLUME, it).commit() } // the battery may run out before someone finds the phone
            audio.setStreamVolume(AudioManager.STREAM_ALARM, loudest, 0)
            sound = sound(ctx).apply {
                audioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
                isLooping = true
                play()
            }
            vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 600, 600), 0), VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
            withTimeoutOrNull(MOST) { stopped.await() }
        } finally {
            sound?.stop()
            vibrator.cancel()
            quieter(ctx)
            Notifications.cancelRinging(ctx)
            says.value = null
            runCatching { ctx.unregisterReceiver(unlocked) }
            one.unlock()
        }
    }

    fun stop() {
        stopped.complete(Unit)
    }

    /** How loud alarms are, apart from its own ringing, which is as loud as it gets. */
    fun alarms(ctx: Context): Int = ctx.getSystemService(AudioManager::class.java).run {
        getStreamVolume(AudioManager.STREAM_ALARM).let { if (it == getStreamMaxVolume(AudioManager.STREAM_ALARM)) kept(ctx).getInt(VOLUME, it) else it }
    }

    /** Makes alarms as loud as [volume]. While it rings, that is what they will be after that. */
    fun alarms(ctx: Context, volume: Int) = ctx.getSystemService(AudioManager::class.java).run {
        if (kept(ctx).contains(VOLUME) && getStreamVolume(AudioManager.STREAM_ALARM) == getStreamMaxVolume(AudioManager.STREAM_ALARM)) kept(ctx).edit().putInt(VOLUME, volume).apply()
        else setStreamVolume(AudioManager.STREAM_ALARM, volume, 0)
    }

    /** The alarm volume goes back to how it was, unless someone has changed it meanwhile. Also when Cuelet starts, if it ended in the middle of the ringing. */
    fun quieter(ctx: Context) {
        val before = kept(ctx).getInt(VOLUME, -1).takeIf { it >= 0 } ?: return
        val audio = ctx.getSystemService(AudioManager::class.java)
        if (audio.getStreamVolume(AudioManager.STREAM_ALARM) == audio.getStreamMaxVolume(AudioManager.STREAM_ALARM)) audio.setStreamVolume(AudioManager.STREAM_ALARM, before, 0)
        kept(ctx).edit().remove(VOLUME).apply()
    }

    private fun kept(ctx: Context) = ctx.getSharedPreferences("ringing", Context.MODE_PRIVATE)
    private const val VOLUME = "volume"

    /** Someone may have set no sound for alarms. Then it is the one for calls, or any the phone has. */
    private fun sound(ctx: Context): Ringtone = sequence {
        yield(RingtoneManager.getActualDefaultRingtoneUri(ctx, RingtoneManager.TYPE_ALARM))
        yield(RingtoneManager.getActualDefaultRingtoneUri(ctx, RingtoneManager.TYPE_RINGTONE))
        yield(RingtoneManager.getValidRingtoneUri(ctx))
    }.firstNotNullOfOrNull { it?.let { uri -> RingtoneManager.getRingtone(ctx, uri) } } ?: error(t("This phone has no sound to ring with"))
}
