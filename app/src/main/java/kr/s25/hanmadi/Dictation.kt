package kr.s25.hanmadi

import android.app.ActivityManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.Executors

/** Keep live dictation independent of Gemma startup. Imports and live requests
 * share one native recognizer, protected by the same lock as cleanup. */
internal object Dictation {
    const val KANANA = "Kanana"
    val preferred get() = if (BuildConfig.KANANA) KANANA else "Gemma"
    val micWorker = if (BuildConfig.KANANA) Executors.newSingleThreadExecutor() else LocalModel.worker
    @Volatile private var ready = false
    private var retryAt = 0L
    private val main by lazy { Handler(Looper.getMainLooper()) }
    private var lastUse = 0L
    private const val IDLE = 90_000L
    private val expire = Runnable {
        micWorker.execute {
            synchronized(this) {
                if (ready && SystemClock.elapsedRealtime() - lastUse >= IDLE) release()
            }
        }
    }
    // Warm only an existing local installation. Never extract a pack, request a
    // permission or start a recording just because the home screen appeared.
    fun warmIfInstalled(context: Context) {
        if (!BuildConfig.KANANA || ready) return
        val app = context.applicationContext
        micWorker.execute {
            if (ready || !VoiceCapture.enabled(app)) return@execute
            val am = app.getSystemService(ActivityManager::class.java)
            val memory = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
            if (am.isLowRamDevice || memory.lowMemory ||
                memory.availMem - memory.threshold < SpeechPack.size ||
                app.getSystemService(PowerManager::class.java).isPowerSaveMode) return@execute
            prepare(app, cachedOnly = true)
        }
    }
    private fun touch() {
        lastUse = SystemClock.elapsedRealtime()
        main.removeCallbacks(expire)
        main.postDelayed(expire, IDLE)
    }
    @Synchronized fun release() {
        if (!ready) return
        main.removeCallbacks(expire)
        KananaNative.close()
        ready = false
    }
    @Synchronized fun prepareMic(context: Context, job: LocalModel.Job) {
        if (prepare(context, job) && !job.cancelled) KananaNative.prime()
    }
    @Synchronized fun prepare(context: Context, job: LocalModel.Job? = null, cachedOnly: Boolean = false): Boolean {
        if (!BuildConfig.KANANA || job?.cancelled == true || SystemClock.elapsedRealtime() < retryAt) return false
        if (!ready) {
            val ok = runCatching {
                val folder = if (cachedOnly) SpeechPack.cached(context.noBackupFilesDir) ?: return false
                    else SpeechPack.ensure(context.noBackupFilesDir) { context.assets.open("kanana/$it") }
                if (job?.cancelled == true) return false
                KananaNative.prepare(folder.absolutePath, context.applicationInfo.nativeLibraryDir)
            }.getOrDefault(false)
            if (!ok) {
                if (!cachedOnly) retryAt = SystemClock.elapsedRealtime() + IDLE
                return false
            }
            ready = true
        }
        touch()
        return true
    }

    @Synchronized private fun nativeResult(context: Context, wave: ByteArray, job: LocalModel.Job,
                                            features: FloatArray? = null): LocalModel.Output? {
        check(!job.cancelled)
        val start = SystemClock.elapsedRealtime()
        if (prepare(context,job)) {
            check(!job.cancelled)
            val loaded = SystemClock.elapsedRealtime()
            val result = runCatching {
                if (features == null) KananaNative.transcribe(wave,job)
                else try { KananaNative.transcribePrefix(wave,job,features) }
                catch (_: UnsatisfiedLinkError) { KananaNative.transcribe(wave,job) } // Existing offline packs.
            }.getOrNull()
            touch()
            if (result != null) {
                try {
                    check(!job.cancelled)
                    val sure = try { KananaNative.confidence().takeIf(Float::isFinite) }
                        catch (_: UnsatisfiedLinkError) { null } // Existing offline packs.
                    return LocalModel.Output(result.toString(Charsets.UTF_8),KANANA,loaded-start,SystemClock.elapsedRealtime()-loaded,sure)
                } finally { result.fill(0) }
            }
            check(!job.cancelled)
            release()
            retryAt = SystemClock.elapsedRealtime() + IDLE
        }
        return null
    }

    // A disposable prefix must not initialize an engine or compete with Gemma.
    @Synchronized fun caption(context: Context, wave: ByteArray, job: LocalModel.Job, features: FloatArray): LocalModel.Output? {
        if (!ready || job.cancelled) return null
        return nativeResult(context,wave,job,features)
    }

    /** Called on micWorker. Never wait for Gemma while holding the native lock. */
    fun recognizeMic(context: Context, wave: ByteArray, gpu: Boolean, job: LocalModel.Job,
                     features: FloatArray? = null): LocalModel.Output {
        if (!BuildConfig.KANANA) return gemma(context,wave,gpu,job)
        return nativeResult(context,wave,job,features) ?: LocalModel.worker.submit<LocalModel.Output> {
            gemma(context,wave,gpu,job)
        }.get()
    }

    /** WAV import already runs on LocalModel.worker. */
    fun recognize(context: Context, wave: ByteArray, gpu: Boolean, job: LocalModel.Job): LocalModel.Output =
        nativeResult(context,wave,job) ?: gemma(context,wave,gpu,job)

    private fun gemma(context: Context, wave: ByteArray, gpu: Boolean, job: LocalModel.Job): LocalModel.Output {
        check(!job.cancelled)
        return LocalModel.infer(File(context.noBackupFilesDir,LocalModel.FILE),context.cacheDir,
            SpeechAudio.PROMPT,gpu,null,job,wave,64,visionReady=true,appControl=true)
    }

    fun status(output: LocalModel.Output): String {
        val name = when {
            output.backend == KANANA -> KANANA
            BuildConfig.KANANA -> "Gemma (대체)"
            else -> "Gemma"
        }
        return "${name}로 받아썼어요  ·  ${output.generationMs} ms\n문장을 확인하고 위쪽 화살표를 누르세요."
    }
}

internal object KananaNative {
    init { System.loadLibrary("sanz_kanana") }
    external fun prepare(directory: String, libraries: String): Boolean
    external fun prime()
    external fun transcribe(wave: ByteArray, job: LocalModel.Job): ByteArray?
    external fun transcribePrefix(wave: ByteArray, job: LocalModel.Job, features: FloatArray): ByteArray?
    external fun confidence(): Float
    external fun close()
}

/** Assets come from the signed APK. Only publish a complete verified copy in app-private storage. */
internal object SpeechPack {
    private val files = listOf(
        Entry("K.gguf",946011552,"09c3fa869b01edb3942f301d57bdd02d011210ff89389ffcc87b40e63235539d"),
        Entry("audio.onnx",533007156,"4dcbb6c6a82e22dc12cbf859e45ba23079d67425ab170d5f25ccbd3678232755"),
        Entry("filters.f32",102912,"7b5d7251fbad8a593a6564d92c6069e282812404adfcf8505161108c4aa159d8")
    )
    private const val SUBDIR = "kanana-asr-v1"
    val size = files.sumOf { it.bytes }
    fun cached(root: File): File? = File(root,SUBDIR).takeIf { dir ->
        files.all { entry -> File(dir,entry.name).let { it.isFile && it.length()==entry.bytes } }
    }
    fun ensure(root: File, source: (String) -> java.io.InputStream): File {
        val folder = File(root,SUBDIR)
        check(folder.isDirectory || folder.mkdirs())
        for (entry in files) {
            val file = File(folder,entry.name)
            if (!file.isFile || file.length()!=entry.bytes) source(entry.name).use { entry.install(file,it) }
        }
        return folder
    }
    fun remove(root: File) {
        val folder = File(root,SUBDIR)
        files.forEach { File(folder,it.name).delete() }
        folder.delete()
    }
    data class Entry(val name: String, val bytes: Long, val sha: String) {
        fun install(file: File, input: java.io.InputStream) {
            val tmp = File(file.parentFile,"$name.part")
            try {
                val digest = MessageDigest.getInstance("SHA-256")
                val block = ByteArray(256*1024)
                var total = 0L
                tmp.outputStream().buffered(block.size).use { output ->
                    while (true) {
                        val n = input.read(block)
                        if (n<0) break
                        total += n
                        require(total<=bytes)
                        digest.update(block,0,n)
                        output.write(block,0,n)
                    }
                }
                require(total==bytes && digest.digest().joinToString("") { "%02x".format(it) }==sha)
                check(tmp.renameTo(file))
            } finally { tmp.delete() }
        }
    }
}
