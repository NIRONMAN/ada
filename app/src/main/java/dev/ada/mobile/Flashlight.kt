package dev.ada.mobile

import android.content.Context
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

internal class AndroidFlashlight(context: Context) {
    private val cameras = context.getSystemService(CameraManager::class.java)

    suspend fun execute(enabled: Boolean?): PhoneToolResult = try {
        val manager = cameras
        val cameraId = manager?.cameraIdList?.firstOrNull {
            manager.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        }
        if (manager == null || cameraId == null) {
            PhoneToolResult("unavailable", "No flashlight is available on this device.")
        } else {
            val initial = CompletableDeferred<Boolean?>()
            val confirmed = CompletableDeferred<Boolean>()
            var target: Boolean? = null
            val callback = object : CameraManager.TorchCallback() {
                override fun onTorchModeChanged(id: String, isEnabled: Boolean) {
                    if (id != cameraId) return
                    if (!initial.complete(isEnabled) && isEnabled == target) confirmed.complete(true)
                }

                override fun onTorchModeUnavailable(id: String) {
                    if (id == cameraId && !initial.complete(null)) confirmed.complete(false)
                }
            }
            manager.registerTorchCallback(callback, Handler(Looper.getMainLooper()))
            try {
                withTimeoutOrNull(3_000) {
                    val current = initial.await() ?: return@withTimeoutOrNull busyMessage
                    val requested = enabled ?: !current
                    if (current != requested) {
                        target = requested
                        manager.setTorchMode(cameraId, requested)
                        if (!confirmed.await()) return@withTimeoutOrNull busyMessage
                    }
                    PhoneToolResult("confirmed", if (requested) "The flashlight is on." else "The flashlight is off.", requested)
                } ?: PhoneToolResult("unconfirmed", "Android didn’t confirm the flashlight state. Check the flashlight and try again.")
            } finally {
                manager.unregisterTorchCallback(callback)
            }
        }
    } catch (_: CameraAccessException) {
        busyMessage
    } catch (_: SecurityException) {
        PhoneToolResult("denied", "Android blocked flashlight access. Check your device’s camera restrictions and try again.")
    } catch (_: IllegalArgumentException) {
        PhoneToolResult("unavailable", "No flashlight is available on this device.")
    }

    private val busyMessage = PhoneToolResult("unavailable", "The flashlight is unavailable. Close any apps using the camera and try again.")
}
