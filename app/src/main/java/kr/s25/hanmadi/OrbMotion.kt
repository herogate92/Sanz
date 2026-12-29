package kr.s25.hanmadi

import kotlin.math.exp
import kotlin.math.ln

/** Shared by the large orb and the chat header. All state changes happen on the UI thread. */
internal class OrbMotion {
    enum class Mode { IDLE, LISTENING, THINKING }

    var mode = Mode.IDLE
        set(value) {
            field = value
            if (value != Mode.LISTENING) {
                peak = 0f
                level = 0f
            }
        }
    var phase = 0.0
        private set
    var listening = 0f
        private set
    var thinking = 0f
        private set
    var level = 0f
        private set
    private var peak = 0f

    fun sample(value: Float) {
        if (mode == Mode.LISTENING && value.isFinite()) peak = maxOf(peak, value.coerceIn(0f, 1f))
    }

    fun advance(seconds: Float) {
        // Never catch up after being hidden, suspended, or interrupted by a slow frame.
        val dt = seconds.coerceIn(0f, .08f)
        val mix = 1f - exp(-7f * dt)
        listening += ((if (mode == Mode.LISTENING) 1f else 0f) - listening) * mix
        thinking += ((if (mode == Mode.THINKING) 1f else 0f) - thinking) * mix
        level += (peak - level) * (1f - exp(-dt * if (peak > level) 28f else 7f))
        peak *= exp(-dt * 12f)
        phase += dt * (.88f + .35f * listening + .90f * thinking + 1.35f * level)
    }

    companion object {
        // Use the power already computed for speech detection. No additional recording buffer.
        fun pcmLevel(meanSquare: Long): Float =
            (ln(meanSquare.coerceAtLeast(1L) / 22500f) / 7.5f).coerceIn(0f, 1f)

        fun recognizerLevel(db: Float): Float =
            if (db.isFinite()) ((db + 1f) / 11f).coerceIn(0f, 1f) else 0f
    }
}
