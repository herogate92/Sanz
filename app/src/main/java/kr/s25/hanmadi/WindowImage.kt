package kr.s25.hanmadi

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.Build
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt

object WindowImage {
    private val screens = java.util.concurrent.Executors.newSingleThreadExecutor()
    internal fun sample(bytes: ByteArray, focus: FrameFocus?): WindowSample {
        if (focus == null) return WindowSample(20,32,listOf(brightness(bytes)))
        val image = checkNotNull(BitmapFactory.decodeByteArray(bytes,0,bytes.size))
        try {
            val w = image.width
            val h = image.height
            // Do not project accessibility rectangles onto a different viewport.
            if (kotlin.math.abs(w.toDouble()*focus.height - h.toDouble()*focus.width) >
                maxOf(focus.width,focus.height)) return WindowSample(w,h,listOf(brightness(bytes)))
            val pixels = IntArray(w*h)
            return try {
                image.getPixels(pixels,0,w,0,0,w,h)
                WindowSample.sample(pixels,w,h,focus)
            } finally { pixels.fill(0) }
        } finally { image.recycle() }
    }

    fun brightness(bytes:ByteArray):IntArray {
        val image=checkNotNull(BitmapFactory.decodeByteArray(bytes,0,bytes.size))
        val small=Bitmap.createScaledBitmap(image,20,32,true)
        val pixels=IntArray(640)
        small.getPixels(pixels,0,20,0,0,20,32)
        if (image!==small) image.recycle()
        small.recycle()
        for(i in pixels.indices) {
            val c=pixels[i]
            pixels[i]=(Color.red(c)*3+Color.green(c)*6+Color.blue(c))/10
        }
        return pixels
    }

    /** Never fall back to a display capture. Do not include other apps, keyboards or notifications. */
    fun capture(service: AccessibilityService, window: Int, job: LocalModel.Job, result: (ByteArray?) -> Unit) {
        captureOnce(service,window,job) { bytes,_ -> result(bytes) }
    }

    internal fun temporaryError(code: Int?) =
        code == AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT ||
            code == AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERNAL_ERROR

    // For text-only planning the OS still has to allow capture of this specific window.
    // A successful check returns an empty buffer without copying or encoding any pixels.
    internal fun captureOnce(service: AccessibilityService, window: Int, job: LocalModel.Job, encode: Boolean = true,
                             result: (ByteArray?, Int?) -> Unit) {
        if (Build.VERSION.SDK_INT < 34 || job.cancelled) { result(null,null); return }
        service.takeScreenshotOfWindow(window, screens, object : AccessibilityService.TakeScreenshotCallback {
            override fun onFailure(errorCode: Int) { result(null,errorCode) }
            override fun onSuccess(shot: AccessibilityService.ScreenshotResult) {
                val bytes = runCatching {
                    shot.hardwareBuffer.use { buffer ->
                        check(!job.cancelled)
                        if (!encode) return@use ByteArray(0)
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
                result(bytes,null)
            }
        })
    }
}
