package kr.s25.hanmadi

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.os.Build
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt

object WindowImage {
    private val screens = java.util.concurrent.Executors.newSingleThreadExecutor()
    /** Never fall back to a display capture. Do not include other apps, keyboards or notifications. */
    fun capture(service: AccessibilityService, window: Int, job: LocalModel.Job, result: (ByteArray?) -> Unit) {
        if (Build.VERSION.SDK_INT < 34 || job.cancelled) { result(null); return }
        service.takeScreenshotOfWindow(window, screens, object : AccessibilityService.TakeScreenshotCallback {
            override fun onFailure(errorCode: Int) { result(null) }
            override fun onSuccess(shot: AccessibilityService.ScreenshotResult) {
                val bytes = runCatching {
                    shot.hardwareBuffer.use { buffer ->
                        check(!job.cancelled)
                        val hw = checkNotNull(Bitmap.wrapHardwareBuffer(buffer, shot.colorSpace))
                        val bitmap = try { checkNotNull(hw.copy(Bitmap.Config.ARGB_8888, false)) } finally { hw.recycle() }
                        try {
                            val ratio = minOf(1.0, 672.0 / maxOf(bitmap.width, bitmap.height))
                            val scaled = Bitmap.createScaledBitmap(bitmap, (bitmap.width * ratio).roundToInt(),
                                (bitmap.height * ratio).roundToInt(), true)
                            try {
                                ByteArrayOutputStream().use { out ->
                                    check(!job.cancelled && scaled.compress(Bitmap.CompressFormat.JPEG, 82, out))
                                    out.toByteArray()
                                }
                            } finally { if (scaled !== bitmap) scaled.recycle() }
                        } finally { bitmap.recycle() }
                    }
                }.getOrNull()
                result(bytes)
            }
        })
    }
}
