package kr.s25.hanmadi

import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** PCM capture, file import and the engine use the same little-endian representation. */
object SpeechAudio {
    const val RATE = 16000
    const val SAMPLES = RATE * 12
    const val LIMIT = 2 * SAMPLES + 44
    const val FORMAT = "16 kHz 모노 PCM 16비트 WAV 파일을 선택하세요. 최대 12초까지 가능합니다."
    const val PROMPT = "Transcribe this Korean speech exactly in Hangul. Return only the spoken Korean command without any translation, explanation, quotes or speaker labels. If there is no speech return NONE."
    fun wav(data: ShortArray, count: Int): ByteArray {
        require(count in RATE/5..minOf(data.size,SAMPLES))
        val n = count * 2
        val b = ByteBuffer.allocate(44 + n).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36+n).put("WAVEfmt ".toByteArray()).putInt(16)
            .putShort(1).putShort(1).putInt(RATE).putInt(RATE*2).putShort(2).putShort(16)
            .put("data".toByteArray()).putInt(n)
        b.asShortBuffer().put(data,0,count)
        return b.array()
    }
    fun read(source: InputStream): ByteArray {
        val data = ByteArray(LIMIT + 1)
        var len = 0
        while (len < data.size) {
            val n = source.read(data, len, data.size - len)
            if (n <= 0) break
            len += n
        }
        require(len in 44..LIMIT)
        val b = ByteBuffer.wrap(data,0,len).order(ByteOrder.LITTLE_ENDIAN)
        fun tag() = String(ByteArray(4).also { b.get(it) }, Charsets.US_ASCII)
        require(tag()=="RIFF" && b.int == len - 8 && tag()=="WAVE")
        var fmt = false
        while(b.remaining() >= 8) {
            val type = tag()
            val n = b.int
            require(n in 0..b.remaining())
            val start = b.position()
            when (type) {
                "fmt " -> {
                    require(!fmt && n >= 16 && b.short.toInt()==1 && b.short.toInt()==1 && b.int==RATE &&
                        b.int==RATE*2 && b.short.toInt()==2 && b.short.toInt()==16)
                    fmt = true
                }
                "data" -> {
                    require(fmt && n%2==0 && n in RATE*2/5..SAMPLES*2)
                    val samples = ShortArray(n/2)
                    b.asShortBuffer().get(samples)
                    return wav(samples,samples.size).also { samples.fill(0); data.fill(0) }
                }
            }
            b.position(start+n+n%2)
        }
        error("missing wave data")
    }
    fun clean(line: String): String? = line.trim().trim('"','“','”','\'',' ').trimEnd('.', '!', '?', '。')
        .takeIf { it.length in 1..Planner.MAX_INPUT && it.any { c -> c in '가'..'힣' } &&
            it.none(Char::isISOControl) && '<' !in it && '>' !in it }
}

/** 20 ms mono frames. Require a short run of speech and finish on trailing silence. */
class SpeechGate(private val overPlayback: Boolean = false) {
    private var voicedSamples = 0
    private var silentSamples = 0
    // Start work during the pause, but never publish a partial utterance.
    internal val previewReady get() = started && silentSamples >= SpeechAudio.RATE * 360 / 1000
    private val endSamples = SpeechAudio.RATE * 800 / 1000
    internal val complete get() = started && silentSamples >= endSamples
    internal fun canFinish(space: Int, millis: Long): Boolean {
        val remaining = endSamples - silentSamples
        return space >= remaining && millis * SpeechAudio.RATE >= remaining * 1000L
    }
    var started = false
        private set
    var meanSquare = 0L
        private set
    fun accept(samples: ShortArray, start: Int, end: Int): Boolean {
        var power = 0L
        for (i in start until end) power += samples[i].toLong() * samples[i]
        meanSquare = power / (end - start).coerceAtLeast(1)
        val threshold = if (overPlayback && !started) 580L else 270L
        val voiced = power > threshold * threshold * (end - start)
        if (!started) {
            voicedSamples = if (voiced) voicedSamples + end - start else 0
            val onsetMs = if (overPlayback) 140 else 60
            if (voicedSamples >= SpeechAudio.RATE * onsetMs / 1000) started = true
        } else silentSamples = if (voiced) 0 else silentSamples + end - start
        return complete
    }
}
