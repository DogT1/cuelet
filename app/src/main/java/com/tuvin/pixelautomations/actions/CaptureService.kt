package com.tuvin.pixelautomations.actions

import com.tuvin.pixelautomations.setup.t

import android.app.AppOpsManager
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaRecorder
import android.net.Uri
import android.os.IBinder
import android.os.Process
import android.provider.MediaStore
import android.util.Log
import com.tuvin.pixelautomations.engine.Notifications
import com.tuvin.pixelautomations.engine.TAG
import com.tuvin.pixelautomations.setup.Permissions
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.completeWith
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Holds Android's camera and microphone foreground-service types while a run needs them, which is what lets [Capture]
 * use them from the background and the lock screen.
 */
class CaptureService : Service() {

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val asking = synchronized(claims) { claims.toList() }
        if (asking.isEmpty()) { // restarted by Android; the run that asked is gone
            stopSelf(startId)
            return START_NOT_STICKY
        }
        val types = asking.fold(0) { all, claim -> all or claim.types }
        // Android 14+ refuses a background camera or microphone by throwing right here, on the main thread, where an
        // uncaught exception takes the whole app down. Hand it to the runs that asked instead.
        val allowed = runCatching {
            if ((foregroundServiceType and types) != types) startForeground(Notifications.CAPTURE_ID, Notifications.capture(this), types)
        }
        asking.forEach { it.allowed.completeWith(allowed) }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    /** What one run needs of the service, which stays up as long as there is a claim. */
    private class Claim(val types: Int) {
        val allowed = CompletableDeferred<Unit>()
    }

    companion object {
        private val claims = mutableListOf<Claim>()

        /** One user of the camera, and one of the microphone, at a time: two would shut each other out. */
        private val turns = mapOf(Permissions.CAMERA to Mutex(), Permissions.RECORD_AUDIO to Mutex())

        /**
         * Keeps the camera and/or microphone ([permissions]) open to the app while [work] runs. A tap on Run opens them
         * for only 10 seconds, so a tapped run claims them at its start and keeps them until its end.
         */
        suspend fun hold(ctx: Context, permissions: Set<String>, work: suspend (allowed: Deferred<Unit>) -> Unit) {
            if (permissions.isEmpty()) return work(CompletableDeferred(Unit))
            val claim = Claim(permissions.fold(0) { all, permission ->
                all or if (permission == Permissions.CAMERA) ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
                else ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            })
            val service = Intent(ctx, CaptureService::class.java)
            try {
                synchronized(claims) {
                    claims += claim
                    // Not startForegroundService: Android ends the app if that one isn't followed by startForeground.
                    runCatching { ctx.startService(service) }.onFailure { claim.allowed.completeExceptionally(it) }
                }
                work(claim.allowed)
            } finally {
                // In one go, or it could stop the service under a run that has just claimed it.
                synchronized(claims) {
                    claims -= claim
                    if (claims.isEmpty()) ctx.stopService(service)
                }
            }
        }

        /**
         * The phone-wide camera and microphone switches refuse nothing: an app just gets black pictures and silence.
         * The permission's app op does tell. It can take a moment to follow startForeground.
         */
        private suspend fun switchedOn(ctx: Context, permission: String): Boolean {
            val ops = ctx.getSystemService(AppOpsManager::class.java)
            val op = AppOpsManager.permissionToOp(permission) ?: return true
            return withTimeoutOrNull(1_000) {
                while (ops.checkOpNoThrow(op, Process.myUid(), ctx.packageName) != AppOpsManager.MODE_ALLOWED) delay(50)
                true
            } ?: false
        }

        /** Runs [capture] with the camera or microphone ([permission]) allowed; throws with the reason if Android refuses. */
        suspend fun use(ctx: Context, permission: String, capture: suspend () -> Unit) {
            check(Permissions.granted(ctx, permission)) { t("%s permission is off", Permissions.describe(permission)) }
            hold(ctx, setOf(permission)) { allowed ->
                try {
                    withTimeoutOrNull(10_000) { allowed.await() } ?: error("no answer from the service")
                } catch (e: Exception) {
                    currentCoroutineContext().ensureActive()
                    Log.w(TAG, "capture refused", e)
                    error(t(
                        if (Permissions.granted(ctx, Permissions.ACCESSIBILITY)) "%s: Android didn't allow it in the background"
                        else "%s: Android only allows it in the background while “Cuelet: App trigger” is on in Accessibility",
                        Permissions.describe(permission),
                    ))
                }
                check(switchedOn(ctx, permission)) {
                    t(
                        "%s: Android is blocking it. Check the camera and microphone switches in Quick Settings, and that Cuelet's battery settings allow background usage",
                        Permissions.describe(permission),
                    )
                }
                turns.getValue(permission).withLock { capture() }
            }
        }
    }
}

/** The Capture Photo and Record Audio actions. Both return once the files are saved, for the run log to say so. */
object Capture {
    /** Takes a photo with each chosen camera. One that fails doesn't cost the other. */
    suspend fun photos(ctx: Context, front: Boolean, back: Boolean, report: RunReport) =
        CaptureService.use(ctx, Permissions.CAMERA) {
            for (isFront in listOf(true, false).filter { if (it) front else back }) {
                try {
                    val jpeg = CameraCapture.capture(ctx, isFront)
                    val name = "${if (isFront) "front" else "back"}-${stamp()}.jpg"
                    save(ctx, jpeg, name, "image/jpeg", IMAGES, "Pictures/Automations")
                    report.notes += t(if (isFront) "Front photo saved" else "Back photo saved")
                } catch (e: Exception) {
                    currentCoroutineContext().ensureActive()
                    Log.w(TAG, "photo failed, front=$isFront", e)
                    report.failures += "${t(if (isFront) "Front camera" else "Back camera")}: ${e.reason}"
                }
            }
        }

    suspend fun audio(ctx: Context, seconds: Int, report: RunReport) =
        CaptureService.use(ctx, Permissions.RECORD_AUDIO) {
            val file = File(ctx.cacheDir, "audio-${stamp()}.m4a")
            try {
                val muted = record(ctx, file, seconds)
                save(ctx, file.readBytes(), file.name, "audio/mp4", AUDIO, "Music/Automations")
                if (muted) report.failures += t("The recording may be silent: Android muted the microphone for a call or another app")
                else report.notes += t("Recording saved")
            } finally {
                file.delete()
            }
        }

    /** Returns whether Android was muting the microphone at the end, as it does during a call: that raises no error. */
    private suspend fun record(ctx: Context, file: File, seconds: Int): Boolean {
        val recorder = MediaRecorder(ctx)
        try {
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC)
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            recorder.setOutputFile(file.absolutePath)
            recorder.prepare()
            recorder.start()
            delay(seconds.coerceIn(1, 60) * 1000L)
            val muted = recorder.activeRecordingConfiguration?.isClientSilenced == true
            recorder.stop()
            return muted
        } catch (e: RuntimeException) { // "start failed: -38", "stop failed: -1007"
            currentCoroutineContext().ensureActive()
            throw IllegalStateException("${t("Microphone")}: ${t("it didn't work (%s)", e.message)}", e)
        } finally {
            recorder.release()
        }
    }

    /** Writes [bytes] into the shared media store under [relativePath] (visible in Gallery / Files, no permission). */
    private fun save(ctx: Context, bytes: ByteArray, name: String, mime: String, collection: Uri, relativePath: String) {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val resolver = ctx.contentResolver
        val uri = resolver.insert(collection, values) ?: error(t("Couldn't save it to the phone"))
        resolver.openOutputStream(uri)?.use { it.write(bytes) } ?: error(t("Couldn't save it to the phone"))
        values.clear()
        values.put(MediaStore.MediaColumns.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
    }

    private fun stamp() = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())

    private val IMAGES: Uri = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    private val AUDIO: Uri = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
}
