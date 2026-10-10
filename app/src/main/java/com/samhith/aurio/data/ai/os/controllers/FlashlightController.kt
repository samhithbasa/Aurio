package com.samhith.aurio.data.ai.os.controllers

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.util.Log
import com.samhith.aurio.data.ai.os.OsActionResult

/**
 * Robust controller for device Flashlight / Torch using Android's CameraManager API.
 */
class FlashlightController(private val context: Context) {

    private val TAG = "FlashlightController"
    private val cameraManager: CameraManager by lazy {
        context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    }

    private var isTorchOn = false

    init {
        try {
            cameraManager.registerTorchCallback(object : CameraManager.TorchCallback() {
                override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                    super.onTorchModeChanged(cameraId, enabled)
                    isTorchOn = enabled
                }
            }, null)
        } catch (e: Exception) {
            Log.w(TAG, "Could not register torch callback: ${e.message}")
        }
    }

    fun toggleFlashlight(targetState: Boolean?): OsActionResult {
        return try {
            val cameraId = findTorchCameraId()
            if (cameraId == null) {
                return OsActionResult(
                    success = false,
                    spokenFeedback = "Your device doesn't have a flashlight.",
                    bannerFeedback = "No flash hardware detected"
                )
            }

            val desiredState = targetState ?: !isTorchOn
            cameraManager.setTorchMode(cameraId, desiredState)
            isTorchOn = desiredState

            val feedback = if (desiredState) "Flashlight turned on." else "Flashlight turned off."
            OsActionResult(
                success = true,
                spokenFeedback = feedback,
                bannerFeedback = if (desiredState) "🔦 Flashlight ON" else "🔦 Flashlight OFF"
            )
        } catch (e: Exception) {
            Log.e(TAG, "Error toggling flashlight: ${e.message}", e)
            OsActionResult(
                success = false,
                spokenFeedback = "Couldn't control the flashlight: ${e.localizedMessage ?: "camera in use"}",
                bannerFeedback = "Torch error"
            )
        }
    }

    private fun findTorchCameraId(): String? {
        return try {
            for (id in cameraManager.cameraIdList) {
                val chars = cameraManager.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val isBackFacing = chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
                if (hasFlash && isBackFacing) {
                    return id
                }
            }
            // Fallback: any camera with flash
            cameraManager.cameraIdList.firstOrNull { id ->
                cameraManager.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error finding camera id: ${e.message}")
            null
        }
    }
}
