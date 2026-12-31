package kr.s25.hanmadi

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/** Fail closed. Never fall back to the default network-capable speech recognizer. */
class KoreanVoice(private val context: Context, private val report: (String?, String) -> Unit,
    private val beginning: () -> Unit = {}, private val partial: (String) -> Unit = {},
    private val level: ((Float) -> Unit)? = null, private val transcribing: (() -> Unit)? = null,
    private val caption: ((String) -> Unit)? = null) {
    private var recognizer: SpeechRecognizer? = null
    private val handler = Handler(Looper.getMainLooper())
    private var capture: VoiceCapture? = null
    val active get() = recognizer != null || capture != null
    /** Valid while [report] runs. The words may be wrong, so do not act on them unasked. */
    var doubtful = false
        private set

    fun start(duration: Long = 12_000L, overPlayback: Boolean = false) {
        stop()
        doubtful = false
        if (VoiceCapture.enabled(context)) {
            val session = VoiceCapture(context, beginning, level, transcribing, caption) { text, message ->
                doubtful = capture?.doubtful == true
                capture = null
                report(text, message)
            }
            capture = session
            session.start(duration.coerceIn(100L,60_000L), overPlayback)
            return
        }
        if (overPlayback) return // Never run the system recognizer against our own playback.
        val noKorean = "기기 내 한국어 인식을 사용할 수 없어요. 한국어 언어팩을 확인하거나 글자로 입력하세요."
        try {
            if (!SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
                report(null, noKorean)
                return
            }
            val current = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            recognizer = current
            fun finish(text: String?, message: String) {
                if (recognizer !== current) return
                stop()
                report(text, message)
            }
            current.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() { if (recognizer === current) beginning() }
                override fun onRmsChanged(rmsdB: Float) {
                    if (recognizer === current) level?.invoke(OrbMotion.recognizerLevel(rmsdB))
                }
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {
                    if (recognizer === current) transcribing?.invoke()
                }
                override fun onPartialResults(partialResults: Bundle?) {
                    if (recognizer === current) partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()?.let { partial(it); caption?.invoke(it) }
                }
                override fun onEvent(eventType: Int, params: Bundle?) {}
                override fun onError(error: Int) {
                    val reason = when (error) {
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT, SpeechRecognizer.ERROR_NO_MATCH -> "잘 듣지 못했어요. 다시 말해 주세요."
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "마이크 권한이 필요합니다. 글자로도 입력할 수 있어요."
                        else -> noKorean
                    }
                    finish(null, reason)
                }
                override fun onResults(results: Bundle?) {
                    val words = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    if (words.isNullOrBlank() || words.length > Planner.MAX_INPUT) finish(null, "짧은 명령을 다시 말해 주세요.")
                    else finish(words, "받아쓴 내용을 검토한 뒤 위쪽 화살표를 눌러 주세요.")
                }
            })
            handler.postDelayed({ finish(null, "듣기 시간이 끝났어요. 다시 말해 주세요.") }, 12_000L)
            current.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ko-KR")
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            })
        } catch (_: RuntimeException) {
            stop()
            report(null, noKorean)
        }
    }

    fun stop() {
        handler.removeCallbacksAndMessages(null)
        capture?.stop()
        capture = null
        val previous = recognizer
        recognizer = null
        runCatching { previous?.cancel() }
        runCatching { previous?.destroy() }
    }
}
