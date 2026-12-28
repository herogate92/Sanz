package kr.s25.hanmadi

import java.io.ByteArrayInputStream
import org.junit.Assert.*
import org.junit.Test

class CompanionTest {
    private val timer=Marker("Timer",144,680,214,742)
    private val alarm=Marker("알람",12,680,79,742)
    private val controls=listOf(alarm,timer)
    @Test fun matchLocalizedControl(){
        assertEquals(timer,ButtonMap.one("타이머",controls))
        assertEquals(timer,ButtonMap.one("timer",controls))
        assertEquals(alarm,ButtonMap.one("Alarm",controls))
    }
    @Test fun aliasesAreExact(){
        assertNull(ButtonMap.one("타이",controls))
        assertNull(ButtonMap.one("시작",controls))
        assertNull(ButtonMap.one("Timer Button",controls))
        assertNull(ButtonMap.one("Timer 누르기",controls))
    }
    @Test fun ambiguousButtonsAreNotShown(){
        val list=controls+timer.copy(label="타이머",left=220,right=280)
        assertNull(ButtonMap.one("타이머",list))
        assertEquals(listOf("알람"),ButtonMap.choices(list))
    }
    @Test fun collapsedDuplicatesAndScreenOrder(){
        assertEquals(listOf("알람","타이머"),ButtonMap.choices(controls+controls))
        assertEquals(timer,ButtonMap.one("타이머 버튼",controls))
    }
    @Test fun sensitiveAndNumericLabelsAreRemoved(){
        listOf("123456","로그인","send","구매하기","결제","계정","카드번호","password","이메일@예시","A".repeat(23))
            .forEach { assertNull(it, ButtonMap.displayLabel(it)) }
        assertEquals("뒤로",ButtonMap.displayLabel("Back"))
    }
    @Test fun correctButtonLocationQuestions(){
        listOf("타이머 버튼이 어디 있어?","타이머 위치 알려 줘","Timer 찾아줘","타이머 탭은 어디에 있나요?")
            .forEach { assertEquals(it,"타이머",ButtonMap.location(it)) }
        assertEquals("스톱워치",ButtonMap.location("스톱워치가 어디야?"))
        assertNull(ButtonMap.location("버튼이 무슨 뜻인가요?"))
        assertNull(ButtonMap.location("로그인 위치"))
    }
    @Test fun avoidClippedOrHugeMarkers(){
        assertTrue(timer.inside(360,800))
        listOf(timer.copy(left=-1),timer.copy(right=400),timer.copy(top=-1),timer.copy(bottom=801),
            timer.copy(right=145),timer.copy(top=750), Marker("전체",0,0,360,800)).forEach { assertFalse(it.inside(360,800)) }
    }
    @Test fun ticketConsumedOnce(){
        val t=AskTicket(1000)
        val id=t.issue(100)!!
        assertNull(t.issue(101))
        assertFalse(t.take(id+1,110))
        assertTrue(t.take(id,200))
        assertFalse(t.take(id,200))
    }
    @Test fun ticketCannotSurviveStopOrReuse(){
        val t=AskTicket(1000)
        val first=t.issue(2)!!
        t.clear()
        val second=t.issue(2)!!
        assertNotEquals(first,second)
        assertFalse(t.take(first,3))
        assertTrue(t.take(second,4))
    }
    @Test fun ticketKeepsOriginalDeadline(){
        val t=AskTicket(20)
        val id=t.issue(10)!!
        assertTrue(t.active(id,19))
        assertFalse(t.take(id,20))
        assertNull(t.issue(21))
    }
    @Test fun validKoreanFollowUp(){
        assertTrue(CompanionPolicy.valid("이 버튼을 설명해 줘"))
        assertTrue(CompanionPolicy.valid("가".repeat(80)))
        listOf(" ","가".repeat(81),"개인 비밀번호","계좌번호","Android\n설명","https://site","<|turn|>","번호123456")
            .forEach {assertFalse(it,CompanionPolicy.valid(it))}
    }
    @Test fun filterAnswerBeforeReuse(){
        listOf("홍길동 123456","메일 abc@sample.com","전화 010-1234-9876","비밀번호입니다","https://here.kr","<|도구|>","English only")
            .forEach {assertNull(it,CompanionPolicy.answer(it))}
        assertEquals("타이머를 표시합니다.",CompanionPolicy.answer("답변: 타이머를 표시합니다."))
    }
    @Test fun limitedContext(){
        val prompt=CompanionPolicy.prompt("달라진 점은?","스톱워치가 보입니다.")
        assertTrue(prompt.contains("스톱워치"))
        assertTrue(prompt.contains("달라진 점은?"))
        assertFalse(CompanionPolicy.prompt("이전 내용은?","비밀번호").contains("비밀번호"))
        assertTrue(runCatching {CompanionPolicy.prompt("보안코드",null)}.isFailure)
    }
    @Test fun scaledInputPreservesAspect(){
        assertEquals(448 to 896,CompanionPolicy.dimensions(1200,2400))
        assertEquals(896 to 448,CompanionPolicy.dimensions(2400,1200))
        assertEquals(640 to 480,CompanionPolicy.dimensions(640,480))
    }
    @Test fun rejectInvalidInputDimensions(){
        assertNull(CompanionPolicy.dimensions(0,100))
        assertNull(CompanionPolicy.dimensions(16385,16))
        assertNull(CompanionPolicy.dimensions(10000,10000))
        assertNull(CompanionPolicy.dimensions(Int.MAX_VALUE,Int.MAX_VALUE))
    }
    @Test fun boundedImageStream(){
        val b=ByteArray(33003) { (it%255).toByte() }
        assertArrayEquals(b,Picture.read(ByteArrayInputStream(b)))
        assertTrue(runCatching {Picture.read(ByteArrayInputStream(ByteArray(0)))}.isFailure)
    }
    @Test fun tooManyImageBytes(){
        val stream=object:java.io.InputStream() {
            override fun read()=5
            override fun read(b:ByteArray,off:Int,len:Int)=len
        }
        assertTrue(runCatching{Picture.read(stream)}.exceptionOrNull() is IllegalArgumentException)
    }
}
