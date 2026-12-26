package com.tuvin.pixelautomations.actions

import com.tuvin.pixelautomations.setup.t
import android.content.Context
import android.graphics.ImageFormat
import android.hardware.SensorManager
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.view.OrientationEventListener
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Takes a single JPEG from a camera with no preview, for the Capture Photo action. */
object CameraCapture {
    /** [front] = true picks the front (selfie) camera, false the back. Returns JPEG bytes, or throws with the reason. */
    @Suppress("MissingPermission")
    suspend fun capture(ctx: Context, front: Boolean): ByteArray {
        val manager = ctx.getSystemService(CameraManager::class.java)
        val facing = if (front) CameraMetadata.LENS_FACING_FRONT else CameraMetadata.LENS_FACING_BACK
        val cameraId = manager.cameraIdList.firstOrNull {
            manager.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == facing
        } ?: error(t("this phone doesn't have one"))

        val chip = manager.getCameraCharacteristics(cameraId).get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 0

        val thread = HandlerThread("capture").apply { start() }
        val handler = Handler(thread.looper)
        val reader = ImageReader.newInstance(1280, 960, ImageFormat.JPEG, 1)
        val phone = PhoneTurn(ctx).apply { enable() }
        val opened = AtomicReference<CameraDevice>() // a run that is stopped at that very moment never gets it, but it is open
        try {
            return withTimeoutOrNull(15_000) {
                val device = openCamera(manager, cameraId, handler, opened)
                // The front camera looks the other way, so for it the phone turns the other way too.
                captureStill(device, reader, handler) { (chip + (if (front) 360 - phone.degrees else phone.degrees)) % 360 }
            } ?: error(t("no answer from the camera"))
        } catch (e: CameraAccessException) {
            throw IllegalStateException(
                when (e.reason) {
                    CameraAccessException.CAMERA_IN_USE, CameraAccessException.MAX_CAMERAS_IN_USE,
                    CameraAccessException.CAMERA_DISCONNECTED -> t("another app is using it")
                    CameraAccessException.CAMERA_DISABLED -> t("it's blocked on this phone right now")
                    else -> t("it didn't work (%s)", e.message)
                },
                e,
            )
        } finally {
            opened.get()?.close()
            phone.disable()
            reader.close()
            thread.quitSafely()
        }
    }

    /** How far the phone is turned clockwise from upright, by gravity. Lying flat, or without a sensor, counts as upright. */
    private class PhoneTurn(ctx: Context) : OrientationEventListener(ctx, SensorManager.SENSOR_DELAY_UI) {
        @Volatile var degrees = 0

        override fun onOrientationChanged(orientation: Int) {
            if (orientation != ORIENTATION_UNKNOWN) degrees = (orientation + 45) / 90 * 90 % 360
        }
    }

    @Suppress("MissingPermission")
    private suspend fun openCamera(manager: CameraManager, id: String, handler: Handler, opened: AtomicReference<CameraDevice>): CameraDevice =
        suspendCancellableCoroutine { cont ->
            manager.openCamera(id, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    opened.set(camera)
                    if (cont.isActive) cont.resume(camera) else camera.close()
                }
                override fun onDisconnected(camera: CameraDevice) = fail(camera, CameraAccessException.CAMERA_DISCONNECTED)
                override fun onError(camera: CameraDevice, error: Int) = fail(
                    camera,
                    when (error) {
                        ERROR_CAMERA_IN_USE, ERROR_MAX_CAMERAS_IN_USE -> CameraAccessException.CAMERA_IN_USE
                        ERROR_CAMERA_DISABLED -> CameraAccessException.CAMERA_DISABLED
                        else -> CameraAccessException.CAMERA_ERROR
                    },
                )
                private fun fail(camera: CameraDevice, reason: Int) {
                    camera.close()
                    if (cont.isActive) cont.resumeWithException(CameraAccessException(reason))
                }
            }, handler)
        }

    /** [turn] says how many degrees clockwise the picture has to be turned to be upright, at the moment it is taken. */
    private suspend fun captureStill(device: CameraDevice, reader: ImageReader, handler: Handler, turn: () -> Int): ByteArray =
        suspendCancellableCoroutine { cont ->
            // The callbacks below run on the camera's thread, where an uncaught exception takes the whole app down.
            fun orFail(step: () -> Unit) {
                try {
                    step()
                } catch (e: IllegalStateException) { // closed meanwhile, because another app took the camera
                    if (cont.isActive) cont.resumeWithException(CameraAccessException(CameraAccessException.CAMERA_DISCONNECTED, e))
                } catch (e: Exception) {
                    if (cont.isActive) cont.resumeWithException(e)
                }
            }

            reader.setOnImageAvailableListener({ r ->
                val image = r.acquireLatestImage() ?: return@setOnImageAvailableListener
                try {
                    val buffer = image.planes[0].buffer
                    val bytes = ByteArray(buffer.remaining()).also { buffer.get(it) }
                    if (cont.isActive) cont.resume(bytes)
                } finally {
                    image.close()
                }
            }, handler)

            val whenReady = object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(session: CameraCaptureSession) = orFail {
                    val request = device.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                        addTarget(reader.surface)
                    }
                    // A couple of frames of auto-exposure settle time, then capture.
                    handler.postDelayed({
                        orFail {
                            request.set(CaptureRequest.JPEG_ORIENTATION, turn())
                            session.capture(request.build(), null, handler)
                        }
                    }, 350)
                }

                override fun onConfigureFailed(session: CameraCaptureSession) = orFail {
                    throw CameraAccessException(CameraAccessException.CAMERA_ERROR, "capture session failed")
                }
            }
            @Suppress("DEPRECATION")
            orFail { device.createCaptureSession(listOf(reader.surface), whenReady, handler) }
        }
}
