package com.glasspanel.app

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Handler
import android.os.Looper

object TorchState {
    @Volatile var on = false
    private var registered = false
    private var camId: String? = null

    private fun mgr(c: Context) = c.applicationContext.getSystemService(Context.CAMERA_SERVICE) as CameraManager

    fun init(c: Context) {
        if (registered) return
        try {
            val m = mgr(c)
            camId = m.cameraIdList.firstOrNull {
                val ch = m.getCameraCharacteristics(it)
                ch.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                    ch.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            }
            m.registerTorchCallback(object : CameraManager.TorchCallback() {
                override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                    if (cameraId == camId) on = enabled
                }
            }, Handler(Looper.getMainLooper()))
            registered = true
        } catch (_: Exception) { }
    }

    fun set(c: Context, v: Boolean): Boolean {
        init(c)
        val id = camId ?: return false
        return try { mgr(c).setTorchMode(id, v); on = v; true } catch (_: Exception) { false }
    }
}
