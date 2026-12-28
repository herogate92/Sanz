package kr.s25.hanmadi

import org.junit.Assert.*
import org.junit.Test

class ScreenContextTest {
    private val scene=Scene()
    private fun show(shade:Int,answer:String) {
        val frame=IntArray(640){shade}
        scene.observe(frame)
        scene.observe(frame)
        scene.sent(answer)
    }
    @Test fun noPriorScreenAtStart() {
        assertNull(scene.previousScreen())
        show(0,"시계입니다.")
        assertEquals("시계입니다.",scene.latest)
        assertNull(scene.previousScreen())
    }
    @Test fun distinctScreensCarryTheRightCaption() {
        show(0,"시계입니다.")
        show(50,"타이머입니다.")
        assertEquals("시계입니다.",scene.previousScreen())
        show(200,"스톱워치입니다.")
        assertEquals("타이머입니다.",scene.previousScreen())
        assertEquals("스톱워치입니다.",scene.latest)
    }
    @Test fun anotherQuestionIsNotAScreenChange() {
        show(0,"시계입니다.")
        show(60,"타이머입니다.")
        scene.reset(keepCaptions=true)
        show(60,"숫자 버튼이 있어요.")
        assertEquals("시계입니다.",scene.previousScreen())
        assertEquals("숫자 버튼이 있어요.",scene.latest)
    }
    @Test fun resetForPauseOrAppSwitchForgetsBoth() {
        show(0,"시계입니다.")
        show(70,"타이머입니다.")
        scene.reset()
        assertNull(scene.latest)
        assertNull(scene.previousScreen())
        show(70,"첫 화면입니다.")
        assertNull(scene.previousScreen())
    }
    @Test fun anUnstableFrameCannotBecomeLastAnswer() {
        show(0,"이전 상태")
        scene.observe(IntArray(640){90})
        assertEquals("이전 상태",scene.latest)
        assertEquals("이전 상태",scene.previousScreen())
    }
    @Test fun smallChangesAreStillTheSameScene() {
        show(0,"시계입니다.")
        val clock=IntArray(640){if(it<8) 180 else 0}
        scene.observe(clock)
        assertNull(scene.previousScreen())
    }
    @Test fun sensitiveTextIsNotContext() {
        show(0,"비밀번호를 입력하세요.")
        assertNull(scene.latest)
        show(50,"보안코드 123456")
        assertNull(scene.latest)
    }
    @Test fun noContactDataInPrompt() {
        for(item in listOf("전화 010 1234 5678","휴대폰 010-1234-5678","메일 hello@company.com","제목\u202Eabc")) {
            assertFalse(CompanionPolicy.valid(item))
            assertNull(CompanionPolicy.answer(item))
        }
    }
    @Test fun localizedEnglishButtonName() {
        assertEquals("도시 추가",ButtonMap.displayLabel("Add city"))
        assertEquals("타이머",ButtonMap.location("타이머 버튼은 어디 있지?"))
        assertEquals("세계시각",ButtonMap.displayLabel("World Clock"))
    }
    @Test fun stillImageContextIsSeparateAndValidated() {
        val q=CompanionPolicy.SUMMARY
        assertNotEquals(CompanionPolicy.prompt(q,null),CompanionPolicy.picturePrompt(q,null))
        val p=CompanionPolicy.picturePrompt(q,"버튼 두 개가 있어요.")
        assertTrue(p.contains(q))
        assertTrue(p.contains("버튼 두 개"))
        assertFalse(CompanionPolicy.picturePrompt(q,"아이디 123456").contains("123456"))
        assertTrue(runCatching {CompanionPolicy.picturePrompt("비밀번호",null)}.isFailure)
    }
    @Test fun translationUsesOnlyTheCurrentImage() {
        val summary=CompanionPolicy.picturePrompt(CompanionPolicy.SUMMARY,null)
        val translation=CompanionPolicy.picturePrompt(CompanionPolicy.TRANSLATE,"이전 설명")
        assertNotEquals(summary,translation)
        assertFalse(translation.contains("이전 설명"))
        assertTrue(translation.contains("번역"))
        assertTrue(CompanionPolicy.picturePrompt("이건 어떤 버튼이야?","이전 설명").contains("이전 설명"))
    }
    @Test fun noUnboundedButtonList() {
        val many=('A'..'Z').map { Marker(it.toString(),10,10,100,80) }
        assertEquals(12,ButtonMap.choices(many).size)
        assertEquals(many.last(),ButtonMap.one("Z",many))
    }
}
