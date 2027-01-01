package kr.s25.hanmadi

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.PowerManager

internal object GemmaStartup {
    // The home can be created, resumed and tapped while the same engine is still
    // opening. Keep one owner for those requests, never for a real inference.
    data class Profile(val gpu: Boolean, val control: Boolean, val audio: Boolean)
    class Preparation {
        private var current: Pair<Profile, LocalModel.Job>? = null

        fun begin(profile: Profile): LocalModel.Job? {
            current?.let { (active,owner) ->
                if (active == profile && !owner.cancelled) return null
            }
            cancel()
            return LocalModel.Job().also { current = profile to it }
        }

        fun cancel() {
            current?.second?.cancel()
            current = null
        }
    }

    // On the ARM translation bridge os.arch describes the guest, while Android
    // still lists x86_64 as the preferred ABI. Check before touching LiteRT JNI.
    fun translatedArm(host: String?, process: String?) =
        host == "x86_64" && process in setOf("aarch64", "arm64", "arm64-v8a")

    val unsupported by lazy {
        translatedArm(Build.SUPPORTED_64_BIT_ABIS.firstOrNull(), System.getProperty("os.arch"))
    }

    // Leave CPU capacity for the UI and microphone. Do not increase the
    // thread budget for standalone audio or image processing.
    fun parallelCpu(cores: Int, gpu: Boolean, vision: Boolean, audio: Boolean, control: Boolean) =
        !gpu && cores >= 6 && ((!vision && !audio) || (vision && control))

    const val ABI_HINT = "이 기기에서 Gemma를 쓰려면 x86_64가 포함된 샌즈 APK로 업데이트해 주세요. 기존 모델은 그대로 쓸 수 있어요."

    fun enoughMemory(available: Long, threshold: Long, model: Long, speech: Long) =
        model > 0 && available - threshold - speech >= model

    fun allowPreload(context: Context, modelBytes: Long, speech: Boolean): Boolean {
        if (unsupported || context.getSystemService(PowerManager::class.java).isPowerSaveMode) return false
        val manager = context.getSystemService(ActivityManager::class.java)
        if (manager.isLowRamDevice) return false
        val info = ActivityManager.MemoryInfo().also { manager.getMemoryInfo(it) }
        return !info.lowMemory && enoughMemory(info.availMem, info.threshold, modelBytes,
            if (speech) SpeechPack.size else 0L)
    }
}
