package kr.s25.hanmadi

import android.content.ComponentCallbacks2
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.MessageCallback
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors

/** Decides when an unused engine may be dropped. Holds no engine, so the timing can be tested. */
internal class IdleLease(private val limit: Long, private val urgentLimit: Long) {
    private var last = 0L
    private var urgent = false
    @Synchronized fun used(now: Long) { last=now; urgent=false }
    /** The system is short of memory. Skip the usual grace period until the next use. */
    @Synchronized fun press() { urgent=true }
    /** [held] means that a task or the visible home screen may need the engine at any moment. */
    @Synchronized fun expired(now: Long, held: Boolean): Boolean {
        if (held) last=now
        return now-last >= if (urgent) urgentLimit else limit
    }
}

/** Gemma initialization, inference and fallback dictation stay on one worker. */
object LocalModel {
    const val FILE = "gemma-4-E2B-it.litertlm"
    const val SHA256 = "3bbd6af6e175fec302cf1a0ebbbf13a0dd15a446215e20abec980042d9f27415"
    val worker = Executors.newSingleThreadExecutor()
    private var engine: Engine? = null
    private var active = ""
    @Volatile private var loaded: RuntimeKey? = null
    private var firstTurnReady = false
    // A model prepared for microphone input and screenshots can also handle text
    // or screenshots alone, and app control's extra threads suit every other caller.
    // Text can use the current thread count. A control task needs its full budget.
    internal data class RuntimeKey(val path:String, val gpu:Boolean, val parallel:Boolean, val vision:Boolean, val audio:Boolean) {
        fun forText(modelPath: String, useGpu: Boolean) = takeIf { path==modelPath && gpu==useGpu }
        fun supports(next:RuntimeKey) = path==next.path && gpu==next.gpu &&
            (parallel || !next.parallel || (!next.vision && !next.audio)) &&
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
    private val lease = IdleLease(limit=180_000L,urgentLimit=20_000L)
    private const val IDLE_CHECK = 15_000L
    private val main by lazy { Handler(Looper.getMainLooper()) }
    // The accessibility connection keeps this process alive after the user leaves, so nothing
    // else would return the weights to the system. Runs only while an engine is loaded.
    private val expire = object : Runnable {
        override fun run() {
            if (loaded==null) return
            if (lease.expired(SystemClock.elapsedRealtime(),MainActivity.visible || GuideService.working()))
                // A request queued ahead of this one renews the lease. Check again on the worker.
                worker.execute { if (lease.expired(SystemClock.elapsedRealtime(),false)) release() }
            main.postDelayed(this,IDLE_CHECK)
        }
    }

    /** Forward onTrimMemory. A running task and the visible home screen still keep the engine. */
    fun trim(level: Int) { if (urgent(level)) lease.press() }
    @Suppress("DEPRECATION")
    internal fun urgent(level: Int) = level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
        level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND
    private val times = mutableMapOf<String, Latencies>()
    @Volatile var stats = "추론 기록 없음"
        private set
    /** [confidence] is the mean log probability of a transcript, when the recognizer reports one. */
    data class Output(val code: String, val backend: String, val loadMs: Long, val generationMs: Long,
                      val confidence: Float? = null)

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
        // LiteRtCreateCompiledModel crashes inside native code under ARM-on-x86
        // translation. This also covers manual warm-up, dictation and screen tasks.
        check(!GemmaStartup.unsupported) { GemmaStartup.ABI_HINT }
        val parallel = GemmaStartup.parallelCpu(Runtime.getRuntime().availableProcessors(),useGpu,vision,audio,appControl)
        val kind = (if (useGpu) "GPU" else if (parallel) "CPU 4" else "CPU") +
            (if (vision) " + 이미지" else "") + (if (audio) " + 음성" else "")
        val key=RuntimeKey(file.absolutePath,useGpu,parallel,vision,audio)
        lease.used(SystemClock.elapsedRealtime())
        engine?.let { if (loaded?.supports(key)==true) return it }
        release()
        Engine.setNativeMinLogSeverity(com.google.ai.edge.litertlm.LogSeverity.WARNING)
        val instance = Engine(EngineConfig(
            modelPath = file.absolutePath,
            backend = if (useGpu) Backend.GPU() else Backend.CPU(threadCount = if (parallel) 4 else 3),
            visionBackend = if (!vision) null else if (parallel) Backend.CPU(threadCount = 4) else Backend.CPU(),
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
        lease.used(SystemClock.elapsedRealtime())
        main.removeCallbacks(expire)
        main.postDelayed(expire,IDLE_CHECK)
        return instance
    }

    fun warm(file: File, cache: File, gpu: Boolean, vision: Boolean): String {
        val start = System.nanoTime()
        open(file, cache, gpu, vision)
        return "$active 준비 완료  ·  ${(System.nanoTime() - start) / 1_000_000} ms"
    }

    /** Prime a single shared engine. A chat-only home never loads the screen or audio encoders. */
    internal fun prepareHome(context: Context, file: File, cache: File, profile: GemmaStartup.Profile,
                             owner: Job, reserveSpeech: Boolean) {
        worker.execute {
            if (owner.cancelled) return@execute
            val runtime = runCatching {
                if (!file.isFile || !GemmaStartup.allowPreload(context,file.length(),reserveSpeech) ||
                    owner.cancelled) return@runCatching null
                open(file,cache,profile.gpu,vision=profile.control,audio=profile.audio,appControl=profile.control)
            }.getOrNull()
            if (runtime==null) owner.cancel() else primeLater(runtime,owner)
        }
    }

    // Queue behind real requests which arrived while the engine was opening.
    private fun primeLater(runtime: Engine, owner: Job?) {
        if (firstTurnReady || owner?.cancelled==true) return
        worker.execute {
            if (owner?.cancelled==true || engine !== runtime || firstTurnReady) return@execute
            runCatching {
                runtime.createConversation(ConversationConfig(maxOutputToken=1)).use { it.sendMessage("1") }
                firstTurnReady=true
            }
        }
    }

    /** Overlap engine initialization with app launch. Only the inference job may read a screenshot. */
    fun prepareControl(file: File, cache: File, gpu: Boolean, withAudio: Boolean = false,
                       owner: Job? = null, prime: Boolean = false) {
        worker.execute {
            if (owner?.cancelled == true) return@execute
            // A voice capture can own this job. Failure to warm an optional
            // encoder must not cancel the actual recording or its fallback.
            runCatching {
                val runtime=open(file,cache,gpu,vision=true,audio=withAudio,appControl=true)
                // The first GPU decode has a one-off setup cost. Use no microphone,
                // screen or user text and keep this out of user inference metrics.
                if (prime && gpu) primeLater(runtime,owner)
            }
        }
    }

    fun classify(file: File, cache: File, input: String, useGpu: Boolean, job: Job): Result {
        val out = infer(file, cache, Planner.prompt(input), useGpu, null, job)
        return Result(Planner.decode(input, out.code), out.backend, out.loadMs, out.generationMs)
    }

    /** A fresh, text-only conversation can use the exact runtime just used for
     * transcription or routing. Never retain a conversation or its messages. */
    internal fun chat(file: File, cache: File, prompt: String, useGpu: Boolean, job: Job,
                      preview: ((String) -> Boolean)? = null): Output {
        val warm = loaded?.forText(file.absolutePath,useGpu)
        return infer(file,cache,prompt,useGpu,null,job,maxTokens=180,
            visionReady=warm?.vision==true, voiceReady=warm?.audio==true, appControl=warm?.parallel==true,
            preview=preview)
    }

    // Keep the turn on the same serialized worker until the final callback, including cancellation.
    // Only chat can request a preview. Model actions, dictation and images stay synchronous.
    private fun chatText(turn: Conversation, prompt: String, job: Job, preview: (String) -> Boolean): String {
        val done = CountDownLatch(1)
        val answer = StringBuilder()
        var failure: Throwable? = null
        var shown = false
        turn.sendMessageStream(prompt, object : MessageCallback {
            override fun onMessage(message: Message) {
                if (job.cancelled) return
                message.contents.contents.filterIsInstance<Content.Text>().forEach { answer.append(it.text) }
                if (!shown && answer.length in 10..96) shown = preview(answer.toString())
            }
            override fun onDone() = done.countDown()
            override fun onError(throwable: Throwable) {
                failure = throwable
                done.countDown()
            }
        })
        done.await()
        failure?.let { throw it }
        return answer.toString()
    }

    fun infer(file: File, cache: File, prompt: String, useGpu: Boolean, image: ByteArray?, job: Job, audio: ByteArray? = null,
              maxTokens: Int = 12, voiceReady: Boolean = false, visionReady: Boolean = false,
              appControl: Boolean = false, preview: ((String) -> Boolean)? = null): Output {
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
                if (preview != null && audio == null && image == null) {
                    return@use chatText(turn,prompt,job,preview)
                }
                val response = when {
                    audio != null -> turn.sendMessage(Contents.of(Content.AudioBytes(audio), Content.Text(prompt)))
                    image != null -> turn.sendMessage(Contents.of(Content.ImageBytes(image), Content.Text(prompt)))
                    else -> turn.sendMessage(prompt)
                }
                response.contents.contents.filterIsInstance<Content.Text>().joinToString("") { it.text }
            } finally {
                job.conversation = null
                lease.used(SystemClock.elapsedRealtime())
            }
        }
        check(!job.cancelled)
        val ms = (System.nanoTime() - ready) / 1_000_000
        firstTurnReady=true
        val meter = times.getOrPut(active) { Latencies() }
        meter.add(ms)
        stats = "$active  ·  ${meter.summary()}"
        return Output(answer, active, (ready - start) / 1_000_000, ms)
    }

    fun release() {
        val old = engine ?: return
        main.removeCallbacks(expire)
        engine = null
        loaded = null
        firstTurnReady = false
        active = ""
        old.close()
    }
}
