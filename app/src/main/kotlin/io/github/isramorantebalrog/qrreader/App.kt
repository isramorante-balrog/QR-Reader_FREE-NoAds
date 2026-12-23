package io.github.isramorantebalrog.qrreader

import android.app.Application
import android.content.pm.PackageManager
import androidx.camera.camera2.Camera2Config
import androidx.camera.core.CameraSelector
import androidx.camera.core.CameraXConfig

class App : Application(), CameraXConfig.Provider {
    /** Preparar solo la cámara trasera, si la hay, abre más rápido que revisar todas las del teléfono. */
    override fun getCameraXConfig(): CameraXConfig {
        val config = CameraXConfig.Builder.fromConfig(Camera2Config.defaultConfig())
        if (packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA)) {
            config.setAvailableCamerasLimiter(CameraSelector.DEFAULT_BACK_CAMERA)
        }
        return config.build()
    }
}
