package kr.s25.hanmadi

import org.junit.Assert.*
import org.junit.Test

class OrbMotionTest {
    @Test fun transcribingIgnoresLateMicSamplesAndReturnsToIdleOnCancel() {
        val orb=OrbMotion()
        orb.mode=OrbMotion.Mode.LISTENING
        orb.sample(1f)
        orb.advance(.05f)
        assertTrue(orb.level>.7f)
        orb.mode=OrbMotion.Mode.TRANSCRIBING
        repeat(20) { orb.sample(1f); orb.advance(.05f) }
        assertTrue(orb.thinking>.99f && orb.listening<.01f)
        assertEquals(0f,orb.level,0f)
        orb.mode=OrbMotion.Mode.IDLE
        repeat(20) { orb.advance(.05f) }
        assertTrue(orb.thinking<.01f)
    }

    @Test fun outputPulsesIgnoreMicEchoAndStopWhenListeningResumes() {
        val motion=OrbMotion()
        motion.mode=OrbMotion.Mode.SPEAKING
        motion.sample(1f)
        repeat(15){motion.advance(.05f)}
        assertEquals(0f,motion.level,0f)
        assertTrue(motion.speaking>.99f)
        motion.word()
        motion.advance(.05f)
        assertTrue(motion.level>.7f)
        motion.mode=OrbMotion.Mode.LISTENING
        motion.word()
        repeat(15){motion.advance(.05f)}
        assertEquals(0f,motion.level,0f)
        assertTrue(motion.speaking<.01f && motion.listening>.99f)
    }

    @Test fun frameBudgetTracksDisplayAndPowerWithoutChangingMotionSpeed() {
        fun frames(hz: Int, mode: OrbMotion.Mode, limited: Boolean): Int {
            val delay = OrbMotion.frameDelayMs(mode, hz.toFloat(), limited)
            return (delay * hz / 1000).toInt() + 1
        }
        for (hz in listOf(60,90,120)) {
            assertEquals(hz/30,frames(hz,OrbMotion.Mode.IDLE,false))
            assertEquals(hz/15,frames(hz,OrbMotion.Mode.IDLE,true))
            assertEquals(hz/15,frames(hz,OrbMotion.Mode.LISTENING,true))
            assertEquals(hz/30,frames(hz,OrbMotion.Mode.LISTENING,false))
            for (mode in listOf(OrbMotion.Mode.TRANSCRIBING, OrbMotion.Mode.THINKING)) {
                assertEquals(hz/15,frames(hz,mode,false))
                assertEquals(hz/10,frames(hz,mode,true))
            }
        }
        assertEquals(25L, OrbMotion.frameDelayMs(OrbMotion.Mode.IDLE,Float.NaN,false))
    }

    @Test fun amplitudeComesFromTheSameSamplesAsSpeechDetection() {
        val gate = SpeechGate()
        val values = shortArrayOf(32767, -450, 450, 32767)
        assertFalse(gate.accept(values, 1, 3))
        assertEquals(450L * 450L, gate.meanSquare)
        assertTrue(OrbMotion.pcmLevel(gate.meanSquare) in 0.2f..0.4f)
        assertEquals(0f, OrbMotion.pcmLevel(0), 0f)
        assertEquals(1f, OrbMotion.pcmLevel(32768L * 32768L), 0f)
    }

    @Test fun recognizerSamplesAreBounded() {
        assertEquals(0f, OrbMotion.recognizerLevel(Float.NaN), 0f)
        assertEquals(0f, OrbMotion.recognizerLevel(-20f), 0f)
        assertTrue(OrbMotion.recognizerLevel(7f) > OrbMotion.recognizerLevel(3f))
        assertEquals(1f, OrbMotion.recognizerLevel(60f), 0f)
    }

    @Test fun motionBreathesWithoutAudioAndNeverCatchesUpAfterSleep() {
        val a = OrbMotion()
        val b = OrbMotion()
        repeat(60) { a.advance(1f/60) }
        repeat(30) { b.advance(1f/30) }
        assertTrue(a.phase > .8)
        assertEquals(a.phase,b.phase,.0001)
        val before = a.phase
        a.advance(10000f)
        assertTrue(a.phase - before < .1)
        assertEquals(0f, a.level, 0f)
    }

    @Test fun listeningHasFastAttackThenDecaysAndIgnoresLateAudio() {
        val motion = OrbMotion()
        motion.mode = OrbMotion.Mode.LISTENING
        motion.sample(.99f)
        motion.advance(.05f)
        assertTrue(motion.level > .7f)
        repeat(25) { motion.advance(.04f) }
        assertTrue(motion.level < .01f)
        motion.sample(.9f)
        motion.mode = OrbMotion.Mode.THINKING
        motion.sample(1f)
        repeat(20) { motion.advance(.05f) }
        assertEquals(0f,motion.level,0f)
        assertTrue(motion.thinking > .99f && motion.listening < .01f)
        motion.mode = OrbMotion.Mode.IDLE
        repeat(20) { motion.advance(.05f) }
        assertTrue(motion.thinking < .01f)
    }
}
