package kr.s25.hanmadi

import org.junit.Assert.*
import org.junit.Test
import kr.s25.hanmadi.VoiceTurns.Phase

class VoiceTurnsTest {
    @Test fun textReplyCanReopenInputImmediatelyAndIgnoreLateAudioErrors() {
        val turns = VoiceTurns()
        turns.listen()
        assertTrue(turns.accept("첫 질문"))
        val skipped = turns.answer("글로 표시한 답변")
        assertTrue(turns.finished(skipped))
        turns.listen()
        assertFalse(turns.playing(skipped))
        assertFalse(turns.finished(skipped))
        assertTrue(turns.accept("다음 질문"))
        assertEquals(1,turns.answers)
        assertEquals(Phase.THINKING,turns.phase)
    }
    @Test fun answersReopenListeningOnlyAfterPlayback() {
        val session = VoiceTurns()
        session.listen()
        session.transcribe()
        assertTrue(session.accept("안녕"))
        assertFalse(session.accept("겹친 말"))
        val id = session.answer("안녕하세요")
        assertFalse(session.accept("안녕하세요"))
        assertTrue(session.finished(id))
        assertFalse(session.finished(id))
        session.listen()
        assertTrue(session.accept("내일 할 일"))
        assertEquals(Phase.THINKING,session.phase)
        assertEquals(1,session.answers)
    }

    @Test fun voiceInterruptionKeepsOnsetWithoutReplayingTheAnswer() {
        val session = VoiceTurns()
        session.listen()
        session.accept("안녕")
        val id = session.answer("반가워요. 무엇을 도와드릴까요?")
        assertTrue(session.interrupt(true))
        assertEquals(Phase.LISTENING,session.phase)
        assertFalse(session.finished(id))
        assertFalse(session.accept("무엇을 도와드릴까요?"))
        assertTrue(session.accept("다른 질문이야"))
        val next = session.answer("네")
        assertFalse(session.finished(id))
        assertTrue(session.playing(next))
    }

    @Test fun manualInterruptAndStopInvalidateLateCallbacks() {
        val turns = VoiceTurns()
        turns.listen()
        turns.accept("처음")
        val old = turns.answer("첫 답")
        assertTrue(turns.interrupt(false))
        assertEquals(Phase.WAITING,turns.phase)
        turns.stop()
        assertEquals(Phase.OFF,turns.phase)
        assertFalse(turns.accept("앱 열어 줘"))
        turns.listen()
        assertTrue(turns.accept("새 질문"))
        val id = turns.answer("새 답")
        assertFalse(turns.finished(old))
        turns.stop()
        assertFalse(turns.finished(id))
        assertEquals(0,turns.answers)
    }

    @Test fun noAccidentalStopsInLongerRequests() {
        listOf("여기까지.","대화 끝내 줘","그만해","음성 대화 종료!").forEach { assertTrue(VoiceTurns.endRequest(it)) }
        listOf("그만이라는 말 알아?", "타이머 멈춰 줘", "그만하지 마").forEach { assertFalse(VoiceTurns.endRequest(it)) }
    }

    @Test fun overlapWaitsForSustainedVoiceThenReturnsToTheNormalThreshold() {
        val gate=SpeechGate(overPlayback=true)
        fun feed(value:Short) = gate.accept(ShortArray(320) { value },0,320)
        repeat(15) { feed(500) }
        repeat(5) { feed(1200) }
        assertFalse(gate.started)
        repeat(2) { feed(1200) }
        assertTrue(gate.started)
        repeat(41) { feed(400) }
        assertFalse(gate.complete)
        repeat(40) { feed(0) }
        assertTrue(gate.complete)
    }
}
