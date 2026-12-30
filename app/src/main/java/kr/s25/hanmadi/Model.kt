package kr.s25.hanmadi

import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.Executors

/** No bundled weights and no downloader. All model IO and native calls share one worker. */
object LocalModel {
    const val FILE = "gemma-4-E2B-it.litertlm"
    const val SHA256 = "3bbd6af6e175fec302cf1a0ebbbf13a0dd15a446215e20abec980042d9f27415"
    val worker = Executors.newSingleThreadExecutor()
    private var engine: Engine? = null
    private var active = ""
    private var loaded: RuntimeKey? = null
    // A model prepared for microphone input and screenshots can also handle text
    // or screenshots alone. Never reuse it for a different file, backend or thread count.
    internal data class RuntimeKey(val path:String, val gpu:Boolean, val parallel:Boolean, val vision:Boolean, val audio:Boolean) {
        fun supports(next:RuntimeKey) = path==next.path && gpu==next.gpu && parallel==next.parallel &&
            (!next.vision || vision) && (!next.audio || audio)
    }
    class Job {
        @Volatile var cancelled = false
            private set
        @Volatile var conversation: Conversation? = null
        fun cancel() {
            cancelled = true
            conversation?.let { turn -> canceller.execute { runCatching { turn.cancelProcess() } } }
        }
    }
    private val canceller = Executors.newSingleThreadExecutor()
    private val times = mutableMapOf<String, Latencies>()
    @Volatile var stats = "추론 기록 없음"
        private set
    data class Output(val code: String, val backend: String, val loadMs: Long, val generationMs: Long)

    data class Result(val plan: Plan?, val backend: String, val loadMs: Long, val generationMs: Long)

    fun install(input: InputStream, target: File, report: (Long) -> Unit) {
        val tmp = File(target.parentFile, FILE + ".part")
        val digest = MessageDigest.getInstance("SHA-256")
        try {
            var total = 0L
            var next = 0L
            tmp.outputStream().buffered(256 * 1024).use { out ->
                val block = ByteArray(256 * 1024)
                while (true) {
                    val n = input.read(block)
                    if (n < 0) break
                    total += n
                    require(total <= 3_000_000_000L) { "잘못된 모델 크기" }
                    digest.update(block, 0, n)
                    out.write(block, 0, n)
                    if (total >= next) {
                        report(total / 1_000_000)
                        next = total + 100_000_000
                    }
                }
            }
            val actual = digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
            require(actual == SHA256) { "모델 확인 실패" }
            release()
            check(tmp.renameTo(target)) { "모델 설치 실패" }
        } finally {
            tmp.delete()
        }
    }

    private fun open(file: File, cache: File, useGpu: Boolean, vision: Boolean, audio: Boolean = false,
                     appControl: Boolean = false): Engine {
        val parallel = appControl && vision && !useGpu && Runtime.getRuntime().availableProcessors() >= 6
        val kind = (if (useGpu) "GPU" else if (parallel) "CPU 4" else "CPU") +
            (if (vision) " + 이미지" else "") + (if (audio) " + 음성" else "")
        val key=RuntimeKey(file.absolutePath,useGpu,parallel,vision,audio)
        engine?.let { if (loaded==key || appControl && loaded?.supports(key)==true) return it }
        release()
        Engine.setNativeMinLogSeverity(com.google.ai.edge.litertlm.LogSeverity.WARNING)
        val instance = Engine(EngineConfig(
            modelPath = file.absolutePath,
            backend = if (useGpu) Backend.GPU() else Backend.CPU(threadCount = if (parallel) 4 else 3),
            visionBackend = if (parallel) Backend.CPU(threadCount = 4) else if (vision) Backend.CPU() else null,
            audioBackend = if (audio) Backend.CPU() else null,
            maxNumImages = if (vision) 1 else null,
            maxNumTokens = 4096,
            cacheDir = cache.absolutePath
        ))
        try {
            instance.initialize()
        } catch (failure: Throwable) {
            runCatching { instance.close() }
            throw failure
        }
        engine = instance
        loaded = key
        active = kind
        return instance
    }

    fun warm(file: File, cache: File, gpu: Boolean, vision: Boolean): String {
        val start = System.nanoTime()
        open(file, cache, gpu, vision)
        return "$active 준비 완료  ·  ${(System.nanoTime() - start) / 1_000_000} ms"
    }

    /** Overlap engine initialization with app launch. Only the inference job may read a screenshot. */
    fun prepareControl(file: File, cache: File, gpu: Boolean, withAudio: Boolean = false) {
        worker.execute { runCatching { open(file,cache,gpu,vision=true,audio=withAudio,appControl=true) } }
    }

    fun classify(file: File, cache: File, input: String, useGpu: Boolean, job: Job): Result {
        val out = infer(file, cache, Planner.prompt(input), useGpu, null, job)
        return Result(Planner.decode(input, out.code), out.backend, out.loadMs, out.generationMs)
    }

    fun infer(file: File, cache: File, prompt: String, useGpu: Boolean, image: ByteArray?, job: Job, audio: ByteArray? = null,
              maxTokens: Int = 12, voiceReady: Boolean = false, visionReady: Boolean = false,
              appControl: Boolean = false): Output {
        require(audio == null || image == null)
        check(!job.cancelled)
        val start = System.nanoTime()
        val runtime = try {
            open(file, cache, useGpu, image != null || visionReady, audio != null || voiceReady, appControl)
        } catch (failure: Exception) {
            // Some runtimes only support one encoder at a time. Retry initialization
            // without the optional vision encoder before processing any audio.
            if (job.cancelled || audio==null || !visionReady || !appControl) throw failure
            open(file,cache,useGpu,vision=false,audio=true)
        }
        check(!job.cancelled)
        val ready = System.nanoTime()
        val config = ConversationConfig(
            samplerConfig = SamplerConfig(topK = 1, topP = 0.95, temperature = 0.1, seed = 1),
            maxOutputToken = maxTokens
        )
        // Never register tools with the native engine. Callers validate action codes. Captions and transcripts cannot execute actions directly.
        val answer = runtime.createConversation(config).use { turn ->
            job.conversation = turn
            try {
                check(!job.cancelled)
                val response = when {
                    audio != null -> turn.sendMessage(Contents.of(Content.AudioBytes(audio), Content.Text(prompt)))
                    image != null -> turn.sendMessage(Contents.of(Content.ImageBytes(image), Content.Text(prompt)))
                    else -> turn.sendMessage(prompt)
                }
                response.contents.contents.filterIsInstance<Content.Text>().joinToString("") { it.text }
            } finally {
                job.conversation = null
            }
        }
        check(!job.cancelled)
        val ms = (System.nanoTime() - ready) / 1_000_000
        val meter = times.getOrPut(active) { Latencies() }
        meter.add(ms)
        stats = "$active  ·  ${meter.summary()}"
        return Output(answer, active, (ready - start) / 1_000_000, ms)
    }

    fun release() {
        val old = engine
        engine = null
        loaded = null
        active = ""
        old?.close()
    }
}
