package kr.s25.hanmadi

/** One explicit foreground conversation. Playback callbacks are tied to one answer. */
internal class VoiceTurns {
    enum class Phase { OFF, LISTENING, TRANSCRIBING, THINKING, SPEAKING, WAITING }
    var phase = Phase.OFF
        private set
    var answers = 0
        private set
    private var playback = ""
    private var interrupted = ""
    private var generation = 0

    fun listen() {
        check(phase == Phase.OFF || phase == Phase.WAITING)
        interrupted = ""
        phase = Phase.LISTENING
    }

    fun transcribe() {
        if (phase == Phase.LISTENING) phase = Phase.TRANSCRIBING
    }

    fun accept(text: String): Boolean {
        if (phase != Phase.LISTENING && phase != Phase.TRANSCRIBING) return false
        val input = Planner.compact(text)
        if (input.isBlank() || (interrupted.isNotEmpty() && input in interrupted)) return false
        phase = Phase.THINKING
        return true
    }

    fun answer(text: String): String {
        check(phase == Phase.THINKING)
        phase = Phase.SPEAKING
        playback = Planner.compact(text)
        answers++
        return (++generation).toString()
    }

    fun playing(id: String) = phase == Phase.SPEAKING && generation.toString() == id

    fun finished(id: String): Boolean {
        if (!playing(id)) return false
        phase = Phase.WAITING
        return true
    }

    fun interrupt(keepAudio: Boolean): Boolean {
        if (phase != Phase.SPEAKING) return false
        interrupted = playback
        phase = if (keepAudio) Phase.LISTENING else Phase.WAITING
        return true
    }

    fun stop() {
        playback = ""
        interrupted = ""
        phase = Phase.OFF
        answers = 0
    }

    companion object {
        fun endRequest(text: String) = Planner.compact(text) in setOf(
            "그만","그만해","그만하자","그만해줘","멈춰","멈춰줘","여기까지","중지","대화종료","대화끝",
            "음성대화종료","대화종료해줘","대화끝내줘","대화그만","듣기중단")
    }
}
