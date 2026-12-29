package kr.s25.hanmadi

import org.junit.Assert.*
import org.junit.Test

class QuestionLogTest {
    private val log = QuestionLog()
    @Test fun recentSixOnly() {
        repeat(9){ log.add("질문 $it","답변 내용 $it") }
        assertEquals(6, log.entries.size)
        assertEquals("질문 3",log.entries.first().question)
        assertEquals("질문 8",log.entries.last().question)
    }
    @Test fun duplicateCaptionStoredOnce() {
        repeat(4){log.add("화면 설명","같은 화면이에요.")}
        assertEquals(1,log.entries.size)
    }
    @Test fun noSensitiveQuestionsOrAnswers() {
        for (s in listOf("인증번호 1234","보안코드","https://example.org","메일 user@example.org","연락처 010-1234-5678","둘\u202E하나")) {
            log.add(s,"화면이에요")
            log.add("설명",s)
        }
        assertTrue(log.entries.isEmpty())
    }
    @Test fun clearRemovesContextAndHistory() {
        log.add("문구","커피입니다")
        log.clear()
        assertTrue(log.entries.isEmpty())
        assertFalse(log.picturePrompt("어느 쪽?").contains("커피"))
    }
    @Test fun newImageHasItsOwnConversation() {
        log.add("그림","산입니다")
        assertTrue(QuestionLog().entries.isEmpty())
        assertEquals(1, log.entries.size)
    }
    @Test fun contextIncludesOnlyTwoPreviousTurns() {
        log.add("첫 질문","산입니다")
        log.add("두 번째","창문입니다")
        log.add("세 번째","시계입니다")
        val q = log.picturePrompt("어떤 색이야?")
        assertFalse(q.contains("산입니다"))
        for (s in listOf("두 번째","창문입니다","세 번째","시계입니다","어떤 색이야?")) assertTrue(q.contains(s))
    }
    @Test fun translationAndSummaryIndependent() {
        log.add("번역","가짜 내용입니다")
        for (q in listOf(CompanionPolicy.TRANSLATE,CompanionPolicy.SUMMARY))
            assertFalse(log.picturePrompt(q).contains("가짜 내용"))
    }
}
