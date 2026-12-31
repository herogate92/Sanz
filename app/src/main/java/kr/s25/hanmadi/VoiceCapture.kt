package kr.s25.hanmadi

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.io.File
import java.util.concurrent.Executors

/** Raw sound is held only in memory. A speech onset freezes the action before inference is queued. */
class VoiceCapture(
    private val context: Context, private val beginning: () -> Unit,
    private val level: ((Float) -> Unit)? = null, private val transcribing: (() -> Unit)? = null,
    private val caption: ((String) -> Unit)? = null,
    private val report: (String?, String) -> Unit
) {
    private val main = Handler(Looper.getMainLooper())
    private val job = LocalModel.Job()
    // Results transfer on micWorker in FIFO order. The recording thread only
    // sees a snapshot boundary, never a partial command or its model output.
    private class Preview(val samples: Int, val brief: Boolean) {
        val job = LocalModel.Job()
        var output: LocalModel.Output? = null
        // Set before [finished]. The recording thread learns only that nothing was said yet.
        var nothingSaid=false
        @Volatile var finished=false
    }
    /** The last reported words may be wrong. Ask the user before acting on them. */
    var doubtful = false
        private set
    @Volatile private var preview: Preview? = null
    @Volatile private var captionJob: Preview? = null
    @Volatile private var recorder: AudioRecord? = null
    private var done = false
    // The capture has one append-only sample buffer after speech onset.
    // Only micWorker reads the feature cache. Never share it across recordings.
    private var features: FloatArray? = null
    private fun prefixFeatures(): FloatArray {
        return features ?: FloatArray(2 + 128 * (SpeechAudio.SAMPLES / 160)).also { features=it }
    }

    fun start(duration: Long, overPlayback: Boolean = false) {
        val gpu = context.getSharedPreferences("options",Context.MODE_PRIVATE).getBoolean("gpu",false)
        val until = SystemClock.elapsedRealtime() + duration
        main.postDelayed({ runCatching { recorder?.stop() } }, duration)
        main.postDelayed({ finish(null,"음성 처리 시간이 끝났어요.") }, duration + 25_000)
        inputWorker.execute {
            try {
                val wave = runCatching { record(until,gpu,overPlayback) }.getOrNull()
                if (wave == null || job.cancelled) {
                    discardPreview()
                    wave?.fill(0)
                    main.post { finish(null,"음성이 없거나 마이크를 사용할 수 없어요.") }
                } else {
                    if (transcribing != null) main.post { if (!done) transcribing.invoke() }
                    transcribe(wave, gpu)
                }
            } finally {
                if (BuildConfig.KANANA) Dictation.micWorker.execute {
                    features?.fill(0f)
                    features=null
                }
            }
        }
    }

    private fun recognize(wave: ByteArray, gpu: Boolean, work: LocalModel.Job): LocalModel.Output? =
        runCatching {
            check(!job.cancelled && !work.cancelled)
            val cache=if (BuildConfig.KANANA && work!==job) prefixFeatures() else features
            Dictation.recognizeMic(context,wave,gpu,work,cache)
        }.getOrNull()

    private fun discardPreview() {
        preview?.job?.cancel()
        preview=null
    }

    // Display is independent of committing a command. A prefix that predates
    // the last voiced frame will never be promoted, even if its text looks complete.
    private fun captionPrefix(data: ShortArray, size: Int, brief: Boolean) {
        if (caption==null) return
        val work=Preview(size,brief)
        captionJob=work
        val wave=SpeechAudio.wav(data,size)
        Dictation.micWorker.execute {
            work.output=try {
                runCatching {
                    if (job.cancelled || work.job.cancelled) null else Dictation.caption(context,wave,work.job,prefixFeatures())
                }.getOrNull()
            } finally { wave.fill(0) }
            settle(work)
        }
    }

    private fun settle(work: Preview) {
        work.nothingSaid=work.output?.let { SpeechAudio.nothingSaid(it.code,it.confidence) }==true
        val hum=work.output?.code?.let(SpeechAudio::hesitation)==true
        if (!hum && !(work.brief && work.nothingSaid)) display(work)
        work.finished=true
    }

    private fun display(work: Preview) {
        val deliver=caption ?: return
        val words=work.output?.code?.let(SpeechAudio::clean) ?: return
        main.post {
            if (!done && !job.cancelled && !work.job.cancelled &&
                (captionJob===work || preview===work)) deliver(words)
        }
    }

    private fun cancelCaption() {
        captionJob?.job?.cancel()
        captionJob=null
    }

    private fun reuseCaption(gate: SpeechGate,size: Int): Boolean {
        val candidate=captionJob ?: return false
        if (!gate.coversSpeech(size,candidate.samples) || candidate.job.cancelled) return false
        preview=candidate
        captionJob=null
        return true
    }

    private fun transcribe(wave: ByteArray, gpu: Boolean) {
        val pending=preview
        Dictation.micWorker.execute {
            val heard = try {
                pending?.output?.takeIf { !pending.job.cancelled && SpeechAudio.clean(it.code)!=null }
                    ?: recognize(wave,gpu,job)
            } finally { wave.fill(0) }
            if (job.cancelled) return@execute
            val words = heard?.code?.let(SpeechAudio::clean)?.takeUnless(SpeechAudio::hesitation)
            val unsure = words != null && SpeechAudio.doubtful(heard.confidence)
            main.post {
                if (!done) doubtful = unsure
                finish(words, when {
                    words == null -> "음성을 확인하지 못했어요. 다시 말해 주세요."
                    unsure -> "잘못 들었을 수 있어요. 문장을 확인하고 위쪽 화살표를 누르세요."
                    else -> Dictation.status(heard)
                })
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun record(until: Long, gpu: Boolean, overPlayback: Boolean): ByteArray? {
        val rate = SpeechAudio.RATE
        fun newGate() = SpeechGate(overPlayback,adaptToRoom=BuildConfig.KANANA && caption!=null)
        var gate = newGate()
        val frame = ShortArray(rate / 50)
        val data = ShortArray(SpeechAudio.SAMPLES)
        val min = AudioRecord.getMinBufferSize(rate,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT)
        if (min < 0 || job.cancelled) return null
        val source = if (overPlayback) MediaRecorder.AudioSource.VOICE_COMMUNICATION
            else MediaRecorder.AudioSource.VOICE_RECOGNITION
        val input = AudioRecord(source,rate,AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,maxOf(min * 2,6400))
        recorder = input
        var echo: AcousticEchoCanceler? = null
        var noise: NoiseSuppressor? = null
        try {
            check(!job.cancelled && input.state == AudioRecord.STATE_INITIALIZED)
            if (BuildConfig.KANANA && caption!=null && !overPlayback) {
                // Only this foreground recording. A vendor without a suppressor
                // continues to use the unmodified recognition source.
                noise=runCatching { NoiseSuppressor.create(input.audioSessionId) }.getOrNull()
                runCatching { noise?.enabled=true }
            }
            if (overPlayback) {
                echo = AcousticEchoCanceler.create(input.audioSessionId) ?: return null
                echo.enabled = true
                if (!echo.enabled || job.cancelled) return null
            }
            input.startRecording()
            // Load the local encoders while the user takes a breath. Speech may
            // begin immediately, but only a confirmed onset can start inference.
            if (BuildConfig.KANANA) Dictation.micWorker.execute { Dictation.prepareMic(context,job) }
            else LocalModel.prepareControl(File(context.noBackupFilesDir,LocalModel.FILE),
                context.cacheDir,gpu,withAudio=true,owner=job)
            var size = 0
            var previews = 0
            var restarts = 0
            fun newCaptions() = if (BuildConfig.KANANA && caption!=null && !overPlayback) CaptionSchedule() else null
            var captions = newCaptions()
            while (!job.cancelled && SystemClock.elapsedRealtime() < until && size < data.size) {
                val n = input.read(frame,0,minOf(frame.size,data.size-size),AudioRecord.READ_BLOCKING)
                if (n <= 0) break
                if (!gate.started && size > rate/2) {
                    data.copyInto(data,0,size-rate/3,size)
                    size = rate/3
                }
                frame.copyInto(data,size,0,n)
                size += n
                val initial = gate.started
                if (gate.accept(frame,0,n)) {
                    // Without captions this is a running task's stop listener. Never delay that.
                    val early = preview?.takeIf { captions!=null }
                    val canCheck = captions!=null && preview==null && gate.previewDue(previews,reserve=true) &&
                        gate.canFinish(data.size-size,until-SystemClock.elapsedRealtime())
                    when (Ending.of(gate.brief,early?.finished,early?.nothingSaid==true,restarts,canCheck)) {
                        Ending.DONE -> break
                        Ending.WAIT -> {}
                        Ending.RESTART -> {
                            // Only a hum or room noise so far. Listen again within the same time limit.
                            restarts++
                            discardPreview()
                            cancelCaption()
                            Dictation.micWorker.execute { features?.fill(0f) }
                            data.fill(0,0,size)
                            size = 0
                            previews = 0
                            gate = newGate()
                            captions = newCaptions()
                            continue
                        }
                    }
                }
                if (!initial && gate.started) {
                    val offset = gate.onsetOffset(size)
                    if (offset > 0) {
                        data.copyInto(data,0,offset,size)
                        size -= offset
                    }
                }
                if (!gate.previewReady && preview!=null) discardPreview()
                if (!gate.previewReady && !job.cancelled && captions?.due(size,gate,captionJob?.finished==false)==true)
                    captionPrefix(data,size,gate.brief)
                // Only a complete pause can use a preview. Skip work near the recording limit.
                if (preview==null && gate.previewDue(previews,reserve=captions!=null) && !job.cancelled &&
                    gate.canFinish(data.size-size, until-SystemClock.elapsedRealtime())) {
                    previews++
                    if (!reuseCaption(gate,size)) {
                        cancelCaption()
                        val candidate=Preview(size,gate.brief)
                        val sample=SpeechAudio.wav(data,size)
                        preview=candidate
                        Dictation.micWorker.execute {
                            try { candidate.output=recognize(sample,gpu,candidate.job) }
                            finally { sample.fill(0) }
                            settle(candidate)
                        }
                    }
                }
                if (gate.previewReady && preview==null) cancelCaption()
                if (level != null) {
                    val strength = OrbMotion.pcmLevel(gate.meanSquare)
                    main.post { if (!done) level.invoke(strength) }
                }
                if (!initial && gate.started && !job.cancelled) {
                    main.post { if (!done) beginning() }
                }
            }
            if (!gate.complete || preview?.let { !gate.coversSpeech(size,it.samples) }==true) discardPreview()
            return if (gate.started && !job.cancelled && size >= rate/5) SpeechAudio.wav(data,gate.finalSize(size)) else null
        } finally {
            cancelCaption()
            recorder = null
            runCatching { input.stop() }
            runCatching { echo?.release() }
            runCatching { noise?.release() }
            input.release()
            data.fill(0)
            frame.fill(0)
        }
    }
    private fun finish(words: String?, status: String) {
        if (done) return
        stop()
        report(words,status)
    }
    fun stop() {
        done = true
        main.removeCallbacksAndMessages(null)
        job.cancel()
        cancelCaption()
        discardPreview()
        runCatching { recorder?.stop() }
    }

    companion object {
        private val inputWorker = Executors.newSingleThreadExecutor()
        fun enabled(c: Context): Boolean {
            val p = c.getSharedPreferences("options",Context.MODE_PRIVATE)
            return p.getBoolean("gemma",false) && p.getBoolean("modelVoice",true) &&
                File(c.noBackupFilesDir,LocalModel.FILE).isFile
        }
    }
}
