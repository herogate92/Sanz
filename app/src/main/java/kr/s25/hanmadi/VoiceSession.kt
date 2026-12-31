package kr.s25.hanmadi

import android.content.Context
import android.media.AudioAttributes
import android.media.audiofx.AcousticEchoCanceler
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kr.s25.hanmadi.VoiceTurns.Phase
import java.util.Locale

/** Owned by the visible activity. No automatic restart on focus regain or after a review. */
internal class VoiceSession(
    private val context: Context, private val ui: Screen,
    private val ready: () -> Boolean, private val request: (String) -> Unit,
    private val ended: (String) -> Unit
) {
    private val main = Handler(Looper.getMainLooper())
    private val turns = VoiceTurns()
    val active get() = turns.phase != Phase.OFF
    val thinking get() = turns.phase == Phase.THINKING
    private var speaker: TextToSpeech? = null
    private var canSpeak = false
    private val mic = KoreanVoice(context, ::heard, beginning = { interrupt(true) },
        caption = { if (turns.phase == Phase.LISTENING) ui.liveCaption(it) },
        level = ui::voiceLevel, transcribing = {
            if (turns.phase == Phase.LISTENING) {
                turns.transcribe()
                ui.talkState(turns.phase)
            }
        })

    fun start() {
        if (active || !ready()) return
        // Initialisation and word callbacks can arrive on a binder thread after shutdown.
        val progress = object : UtteranceProgressListener() {
            override fun onStart(id: String) {
                main.post {
                    if (turns.playing(id) && ready()) {
                        ui.voiceWord()
                        if (VoiceCapture.enabled(context) && runCatching { AcousticEchoCanceler.isAvailable() }.getOrDefault(false))
                            mic.start(30_000L, overPlayback = true)
                    }
                }
            }
            override fun onRangeStart(id: String, start: Int, end: Int, frame: Int) {
                main.post { if (turns.playing(id)) ui.voiceWord() }
            }
            override fun onDone(id: String) { main.post { finishAnswer(id) } }
            @Deprecated("Required by Android")
            override fun onError(id: String) { main.post { finishAnswer(id, true) } }
            override fun onStop(id: String, interrupted: Boolean) {
                main.post { if (turns.playing(id)) stop("음성 출력이 중단되어 대화를 마쳤어요.") }
            }
        }
        var engine: TextToSpeech? = null
        engine = runCatching {
            TextToSpeech(context.applicationContext) { result ->
                main.post {
                    val tts = engine ?: return@post
                    if (speaker !== tts || result != TextToSpeech.SUCCESS) return@post
                    canSpeak = configure(tts,progress)
                    // Some engines expose a newly installed voice shortly after initialization.
                    // Retry once while listening. Never delay the first microphone read.
                    if (!canSpeak) main.postDelayed({
                        if (active && speaker === tts && !canSpeak) canSpeak = configure(tts,progress)
                    },900L)
                }
            }
        }.getOrNull()
        speaker = engine
        main.postDelayed({ stop("음성 대화 시간이 끝났어요.") }, 180_000L)
        listen()
    }

    private fun configure(tts: TextToSpeech, progress: UtteranceProgressListener) = runCatching {
        val voice = tts.voices.orEmpty().filter {
            it.locale.language == Locale.KOREAN.language && !it.isNetworkConnectionRequired &&
                TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty()
        }.maxByOrNull { it.quality } ?: return@runCatching false
        tts.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        tts.setOnUtteranceProgressListener(progress) == TextToSpeech.SUCCESS &&
            tts.setVoice(voice) == TextToSpeech.SUCCESS && tts.voice?.name == voice.name
    }.getOrDefault(false)

    private fun listen(textOnly: Boolean = false) {
        if (!ready()) return stop()
        if (turns.answers >= 8) return stop("여덟 번 답해 음성 대화를 마쳤어요.")
        turns.listen()
        ui.talkState(turns.phase, textOnly)
        mic.start()
    }

    private fun heard(text: String?, reason: String) {
        if (!active || turns.phase == Phase.SPEAKING) return // No echo cancellation or no onset.
        if (!ready()) return stop()
        if (text.isNullOrBlank()) return stop(reason)
        if (VoiceTurns.endRequest(text)) return stop("음성 대화를 마쳤어요.")
        if (!turns.accept(text)) return stop("소리가 겹쳤어요. 다시 말씀해 주세요.")
        ui.talkState(turns.phase)
        if (mic.doubtful) {
            val message = "잘 듣지 못했어요. 조금 더 가까이에서 다시 말해 주세요."
            ui.answer(message)
            return reply(message)
        }
        request(text)
    }

    fun reply(answer: String) {
        if (!thinking) return
        if (!ready()) return stop()
        val id = turns.answer(answer)
        val accepted = canSpeak && runCatching {
            speaker?.speak(answer,TextToSpeech.QUEUE_FLUSH,null,id) == TextToSpeech.SUCCESS
        }.getOrDefault(false)
        // No audio was queued. Keep the text-only notice visible while the user
        // speaks instead of blocking microphone input for the notice's duration.
        if (!accepted) {
            if (turns.finished(id)) listen(textOnly = true)
            return
        }
        ui.talkState(turns.phase)
        main.postDelayed({ if (turns.playing(id)) stop("읽기 시간이 끝나 음성 대화를 마쳤어요.") }, 45_000L)
    }

    private fun finishAnswer(id: String, failed: Boolean = false) {
        if (!turns.finished(id)) return
        mic.stop()
        if (failed) runCatching { speaker?.stop() }
        waitForQuiet(failed)
    }

    fun interrupt(keepAudio: Boolean = false) {
        if (!turns.interrupt(keepAudio)) return
        runCatching { speaker?.stop() }
        if (keepAudio) ui.talkState(turns.phase)
        else {
            mic.stop()
            waitForQuiet(false)
        }
    }

    private fun waitForQuiet(textOnly: Boolean) {
        ui.talkState(turns.phase, textOnly)
        main.postDelayed({ if (turns.phase == Phase.WAITING) listen(textOnly) }, 280L)
    }

    fun stop(message: String = "") {
        if (!active) return
        turns.stop()
        main.removeCallbacksAndMessages(null)
        mic.stop()
        canSpeak = false
        val previous = speaker
        speaker = null
        runCatching { previous?.stop() }
        runCatching { previous?.shutdown() }
        ui.talkState(Phase.OFF)
        ended(message)
    }
}
