package kr.s25.hanmadi

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.io.File
import java.util.concurrent.Executors

/** Raw sound is held only in memory. A speech onset freezes the action before inference is queued. */
class VoiceCapture(
    private val context: Context, private val beginning: () -> Unit,
    private val level: ((Float) -> Unit)? = null, private val transcribing: (() -> Unit)? = null,
    private val report: (String?, String) -> Unit
) {
    private val main = Handler(Looper.getMainLooper())
    private val job = LocalModel.Job()
    // Written and consumed on LocalModel.worker in FIFO order. No speculative
    // result is ever posted to the UI, even if it finishes before recording.
    private class Preview {
        val job = LocalModel.Job()
        var output: LocalModel.Output? = null
    }
    @Volatile private var preview: Preview? = null
    @Volatile private var recorder: AudioRecord? = null
    private var done = false

    fun start(duration: Long, overPlayback: Boolean = false) {
        val gpu = context.getSharedPreferences("options",Context.MODE_PRIVATE).getBoolean("gpu",false)
        val until = SystemClock.elapsedRealtime() + duration
        main.postDelayed({ runCatching { recorder?.stop() } }, duration)
        main.postDelayed({ finish(null,"음성 처리 시간이 끝났어요.") }, duration + 25_000)
        inputWorker.execute {
            val wave = runCatching { record(until,gpu,overPlayback) }.getOrNull()
            if (wave == null || job.cancelled) {
                discardPreview()
                wave?.fill(0)
                main.post { finish(null,"음성이 없거나 마이크를 사용할 수 없어요.") }
            } else {
                if (transcribing != null) main.post { if (!done) transcribing.invoke() }
                transcribe(wave, gpu)
            }
        }
    }

    private fun recognize(wave: ByteArray, gpu: Boolean, work: LocalModel.Job): LocalModel.Output? =
        runCatching {
            check(!job.cancelled && !work.cancelled)
            LocalModel.infer(File(context.noBackupFilesDir,LocalModel.FILE), context.cacheDir,
                SpeechAudio.PROMPT, gpu, null, work, wave, 64, visionReady=true, appControl=true)
        }.getOrNull()

    private fun discardPreview() {
        preview?.job?.cancel()
        preview=null
    }

    private fun transcribe(wave: ByteArray, gpu: Boolean) {
        val pending=preview
        LocalModel.worker.execute {
            val heard = try {
                pending?.output?.takeIf { !pending.job.cancelled && SpeechAudio.clean(it.code)!=null }
                    ?: recognize(wave,gpu,job)
            } finally { wave.fill(0) }
            if (job.cancelled) return@execute
            val words = heard?.code?.let(SpeechAudio::clean)
            main.post { finish(words, if (words == null) "음성을 확인하지 못했어요. 다시 말해 주세요."
                else "Gemma로 받아썼어요  ·  ${heard.generationMs} ms\n내용을 확인하고 위쪽 화살표를 누르세요.") }
        }
    }

    @SuppressLint("MissingPermission")
    private fun record(until: Long, gpu: Boolean, overPlayback: Boolean): ByteArray? {
        val rate = SpeechAudio.RATE
        val gate = SpeechGate(overPlayback)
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
        try {
            check(!job.cancelled && input.state == AudioRecord.STATE_INITIALIZED)
            if (overPlayback) {
                echo = AcousticEchoCanceler.create(input.audioSessionId) ?: return null
                echo.enabled = true
                if (!echo.enabled || job.cancelled) return null
            }
            input.startRecording()
            var size = 0
            var previews = 0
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
                if (gate.accept(frame,0,n)) break
                if (!gate.previewReady && preview!=null) discardPreview()
                // Only a complete pause can use a preview. Skip work near the recording limit.
                if (gate.previewReady && preview==null && previews<2 && !job.cancelled &&
                    gate.canFinish(data.size-size, until-SystemClock.elapsedRealtime())) {
                    previews++
                    val candidate=Preview()
                    val sample=SpeechAudio.wav(data,size)
                    preview=candidate
                    LocalModel.worker.execute {
                        try { candidate.output=recognize(sample,gpu,candidate.job) }
                        finally { sample.fill(0) }
                    }
                }
                if (level != null) {
                    val strength = OrbMotion.pcmLevel(gate.meanSquare)
                    main.post { if (!done) level.invoke(strength) }
                }
                if (!initial && gate.started && !job.cancelled) {
                    main.post { if (!done) beginning() }
                    // A permission grant or an intervening text-only task can
                    // leave the audio encoder cold. Load it while speech continues.
                    LocalModel.prepareControl(File(context.noBackupFilesDir,LocalModel.FILE),
                        context.cacheDir,gpu,withAudio=true)
                }
            }
            if (!gate.complete) discardPreview()
            return if (gate.started && !job.cancelled && size >= rate/5) SpeechAudio.wav(data,size) else null
        } finally {
            recorder = null
            runCatching { input.stop() }
            runCatching { echo?.release() }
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
