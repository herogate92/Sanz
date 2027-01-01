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
    // Keep question marks until the request is routed, including ASR previews.
    fun clean(line: String): String? = line.trim().trim('"','“','”','\'',' ').trimEnd('.', '!', '。')
        .takeIf { it.length in 1..Planner.MAX_INPUT && (it.any { c -> c in '가'..'힣' } ||
            it.any { c -> c in 'A'..'Z' || c in 'a'..'z' } && QuestionIntent.isQuestion(it)) &&
            it.none(Char::isISOControl) && '<' !in it && '>' !in it }

    private val hum = Regex("(?:[으어아]?[음흠]+|엄|험)+")
    /** A hum or room noise written as one. "응", "어" and "네" can be answers, so they are kept. */
    internal fun hesitation(line: String) = hum.matches(line.filter(Char::isLetterOrDigit))

    // Measured with noisy copies of recorded and synthetic speech. Clear recordings stay above
    // -0.25, and most wrong transcripts fall below this value. It cannot catch every mistake.
    private const val DOUBT = -0.3f
    internal fun doubtful(confidence: Float?) = confidence != null && confidence < DOUBT

    /** The recognizer writes a rustle or a tap as a short word such as "하" or "맞아요", with low
     * confidence. Words that stop or pause something always count as speech. */
    internal fun nothingSaid(line: String, confidence: Float?): Boolean {
        val words = clean(line) ?: return true
        return hesitation(words) || doubtful(confidence) && !VoiceTurns.endRequest(words) &&
            Speech.interpret(words).let { it != Interjection.STOP && it != Interjection.PAUSE }
    }
}

/** What to do when [SpeechGate] reports the end of an utterance. */
internal enum class Ending {
    DONE, WAIT, RESTART;
    companion object {
        const val RESTARTS = 2
        /** [decided] is null without an early transcript, or tells whether it has finished. A short
         * sound waits for it, since the final result would wait for the same transcript anyway.
         * The startup guard can end together with the utterance, before any early transcript.
         * [canCheck] tells that one is about to start. */
        fun of(brief: Boolean, decided: Boolean?, nothingSaid: Boolean, restarts: Int, canCheck: Boolean) = when {
            !brief || restarts>=RESTARTS -> DONE
            decided==null -> if (canCheck) WAIT else DONE
            !decided -> WAIT
            nothingSaid -> RESTART
            else -> DONE
        }
    }
}

/** 20 ms mono frames. Require a short run of speech and finish on trailing silence. */
class SpeechGate(private val overPlayback: Boolean = false, adaptToRoom: Boolean = false) {
    private val room=if (adaptToRoom && !overPlayback) RoomFloor() else null
    private var voicedSamples = 0
    private var silentSamples = 0
    private var resumedAfterPause = false
    private var pendingVoice = 0
    private var pendingGap = 0
    // Keep the longer window for fragments, hesitant speakers and barge-in over TTS.
    private val established get() = !overPlayback && voicedSamples >= SpeechAudio.RATE * 300 / 1000
    private val continuous get() = established && !resumedAfterPause
    // Only the room-adapted foreground microphone can take the shorter path.
    // A short word, a correction or a noisy tail keeps its usual guard.
    private val fluent get() = continuous && voicedSamples >= SpeechAudio.RATE * 800 / 1000 &&
        room?.clearVoice == true
    // A speaker who paused earlier still benefits from an early preview. Only
    // the endpoint (never the speculative result) can release a command.
    private val previewSamples get() = SpeechAudio.RATE * when {
        !established -> 200
        room?.highContrast==true -> 160
        fluent -> 80
        voicedSamples >= SpeechAudio.RATE * 3 / 4 -> 100
        else -> 120
    } / 1000
    // Keep a preview private until the entire trailing pause is confirmed.
    private val waitingForSpeech get() = room?.let {
        it.startupNoise && voicedSamples < SpeechAudio.RATE/2 || !established && it.faintStart
    } == true
    internal val previewReady get() = started && !waitingForSpeech && silentSamples >= previewSamples
    internal val brief get() = voicedSamples < SpeechAudio.RATE * 600 / 1000
    internal val speaking get() = established && silentSamples==0 && pendingVoice==0
    private val endSamples get() = SpeechAudio.RATE * when {
        !continuous -> 800
        fluent && room?.quietTail==true -> 400
        else -> 520
    } / 1000
    // Allow speculative recognition as usual. If a mixed sound is already
    // present at mic startup, leave room for the user's first words before
    // releasing the result. Never drop or rewrite the preceding speech.
    internal val complete get() = started && !waitingForSpeech && room?.earlyNoise!=true &&
        pendingVoice == 0 && silentSamples >= endSamples
    // A display decode can only be reused if the snapshot covers every voiced
    // frame, including the end of the last syllable and a short trailing pad.
    // Use post-onset buffer offsets, since the leading buffer can move before onset.
    private val padding get() = SpeechAudio.RATE * (if (room?.highContrast==true) 140 else 80) / 1000
    internal fun coversSpeech(size: Int, snapshot: Int) = started && !waitingForSpeech &&
        pendingVoice==0 && snapshot<=size && snapshot>=size-silentSamples+padding
    internal val captionAtPause get() = established && !waitingForSpeech && pendingVoice==0 &&
        silentSamples>=padding && silentSamples<previewSamples
    // Only a cancelled preview can lead to another attempt. Keep a final
    // opportunity for noisy phrases without delaying a clean first pause.
    internal fun previewDue(attempt: Int, reserve: Boolean = false) = previewReady && pendingVoice == 0 &&
        (attempt < 2 || (attempt == 2 || attempt == 3 && reserve && established &&
            voicedSamples >= SpeechAudio.RATE * 3 / 4) && silentSamples >= SpeechAudio.RATE * 300 / 1000)
    // Leave a consonant buffer before onset and padding after the last syllable.
    // Never trim an unfinished clip or the echo-cancelled barge-in path.
    internal fun onsetOffset(size: Int): Int =
        if (started && !overPlayback) (size - SpeechAudio.RATE * 300 / 1000).coerceAtLeast(0) else 0
    internal fun finalSize(size: Int): Int = if (!complete || overPlayback) size else
        (size - silentSamples + SpeechAudio.RATE / 5).coerceIn(SpeechAudio.RATE / 5, size)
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
        val threshold = if (overPlayback && !started) 580L*580
            else room?.threshold(meanSquare,end-start) ?: 270L*270
        val voiced = power > threshold * (end - start)
        if (!started) {
            voicedSamples = if (voiced) voicedSamples + end - start else 0
            val onsetMs = if (overPlayback) 140 else 60
            if (voicedSamples >= SpeechAudio.RATE * onsetMs / 1000) started = true
        } else if (voiced) {
            // A single weak 20 ms tick after a pause is often background noise.
            // Hold the endpoint for a second frame. A strong syllable, or 40 ms
            // of soft speech, immediately invalidates the pending transcription.
            if (!overPlayback && silentSamples >= SpeechAudio.RATE * 80 / 1000 &&
                meanSquare < 580L * 580 && pendingVoice + end - start < SpeechAudio.RATE * 40 / 1000) {
                pendingVoice += end - start
                pendingGap = 0
                return false
            }
            if (silentSamples >= SpeechAudio.RATE * 280 / 1000) resumedAfterPause = true
            voicedSamples += pendingVoice + end - start
            pendingVoice = 0
            pendingGap = 0
            silentSamples = 0
        } else {
            if (pendingVoice > 0) {
                pendingGap += end - start
                if (pendingGap < SpeechAudio.RATE * 40 / 1000) return false
                silentSamples += pendingVoice + pendingGap
                pendingVoice = 0
                pendingGap = 0
            } else silentSamples += end - start
        }
        return complete
    }
}

// Measure the room before the first loud frame, for at most 800 ms. In
// fluctuating noise the quiet frames alone underestimate the room level.
// Never use the wider estimate without a distinct, sustained louder speaker.
private class RoomFloor {
    private var samples=0
    private var quiet=0
    private var sum=0L
    private var background=0
    private var energy=0L
    private var strong=0
    private var loud=0
    private var quietRun=0
    private var settled=false
    private var peak=0L
    private var ambient=0L
    private var ambientSamples=0
    private var firstSound=Int.MAX_VALUE
    private var distinct=0
    private var accents=0
    private var accentPower=0L
    // A few peaks or a loud background alone must not shorten a recording.
    val clearVoice get() = strong>=SpeechAudio.RATE*240/1000 &&
        ambientSamples<SpeechAudio.RATE*80/1000 && !startupNoise && !earlyNoise
    val quietTail get() = quietRun>=SpeechAudio.RATE*200/1000
    // A loud voice may briefly mask a changing background. Measure its
    // prominent frames separately so one clipped sample cannot set the floor.
    val highContrast get() = !settled && background>=SpeechAudio.RATE*4/10 &&
        ambientSamples>=SpeechAudio.RATE*60/1000 && strong>=SpeechAudio.RATE/2 &&
        loud>=SpeechAudio.RATE/4 && distinct>=SpeechAudio.RATE*16/100 &&
        accents>=SpeechAudio.RATE*80/1000
    // Short room sounds can satisfy onset but must not close the microphone
    // before a user has time to start. Keep the quiet/soft path independent.
    val startupNoise get() = samples<SpeechAudio.RATE*18/10 && strong<SpeechAudio.RATE/10 &&
        ambientSamples>=SpeechAudio.RATE/5 && quiet>=SpeechAudio.RATE/10
    val earlyNoise get() = samples<SpeechAudio.RATE*18/10 && firstSound<=SpeechAudio.RATE*4/10 &&
        peak>=500L*500 && loud<SpeechAudio.RATE*12/100 &&
        (quiet>=SpeechAudio.RATE*40/1000 || strong>0)
    // A short rustle immediately after opening the mic can satisfy the onset
    // test. Give the speaker time to start without dropping a quiet first word.
    val faintStart get() = samples<SpeechAudio.RATE*3/2 && peak<500L*500
    fun threshold(power: Long, length: Int): Long {
        val normal=270L*270
        peak=maxOf(peak,power)
        samples+=length
        if (power>normal && firstSound==Int.MAX_VALUE) firstSound=samples
        if (samples<=SpeechAudio.RATE*8/10 && strong==0 && power in 1 until 1000L*1000) {
            energy+=power*length
            background+=length
            if (power<=normal) {
                sum+=power*length
                quiet+=length
            } else {
                ambient+=power*length
                ambientSamples+=length
            }
        }
        if (power>=1000L*1000) strong+=length
        if (power>=1500L*1500) loud+=length
        if (power>=1800L*1800) distinct+=length
        if (power>=2600L*2600) {
            accents+=length
            accentPower+=power*length
        }
        if (strong<SpeechAudio.RATE*240/1000) return normal
        // A quiet gap after the loud phrase restores sensitivity for a soft
        // correction, even if the room was noisy when listening started.
        quietRun=if (power<=150L*150) quietRun+length else 0
        if (quietTail) settled=true
        if (settled) return normal
        // A quiet first second can substantially understate the sound after
        // a phrase. Use at most a quarter of the loud frames' RMS, capped well
        // below the speech band. Extra padding retains softer final consonants.
        if (highContrast) {
            val relative=accentPower/accents/16
            val initial=(ambient*4/ambientSamples).coerceAtMost(1000L*1000)
            return maxOf(relative,initial).coerceIn(normal,1150L*1150)
        }
        // When a sustained, much louder speaker emerges, estimate audible
        // background separately from quiet gaps. A single clatter or a soft
        // speaker cannot enable this branch. Never learn from trailing speech.
        if (ambientSamples>=SpeechAudio.RATE*12/100 && background>=SpeechAudio.RATE*4/10 &&
            strong>=SpeechAudio.RATE/2 && loud>=SpeechAudio.RATE/5 && distinct>=SpeechAudio.RATE*12/100) {
            return (ambient*4/ambientSamples).coerceIn(normal,1000L*1000)
        }
        val floor=if (quiet>=SpeechAudio.RATE*160/1000)
            (sum*4/quiet).coerceIn(normal,420L*420) else normal
        if (quiet<SpeechAudio.RATE*80/1000 ||
            background<SpeechAudio.RATE*400/1000 || background-quiet<SpeechAudio.RATE*120/1000 ||
            strong<SpeechAudio.RATE*400/1000 || loud<SpeechAudio.RATE*120/1000) return floor
        // Power is squared amplitude. Limit the threshold to about 2.24x
        // room RMS, always below the observed strong speech band.
        return (energy*5/background).coerceIn(floor,760L*760)
    }
}

/** Overlapping display prefixes. The endpoint gate alone can reuse a complete
 * one. Do not queue more work if the device is slower than the speaker. */
internal class CaptionSchedule {
    private var count=0
    private var next=SpeechAudio.RATE
    fun due(samples: Int, gate: SpeechGate, busy: Boolean): Boolean {
        if (busy || !(gate.speaking || gate.captionAtPause) || samples<next || count>=4) return false
        count++
        next=samples+SpeechAudio.RATE*(2+count)/2
        return true
    }
}
