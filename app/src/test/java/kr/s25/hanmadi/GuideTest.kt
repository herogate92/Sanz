package kr.s25.hanmadi

import org.junit.Assert.*
import org.junit.Test

class GuideTest {
    private val calc = Page(Routes.calculator.first(), 10, listOf("K1","K2","ADD","K7","EQ"),"")
    private val find = Goal.Find("제주")
    private val form = Page(Routes.SELF, 3, listOf("TYPE","SEARCH"), "", "FORM")
    private val typed = form.copy(value = find.city)
    private val list = typed.copy(stage="LIST", keys=listOf("DOWN"), anchor=1)
    private val visible = list.copy(anchor=2, keys=listOf("DOWN", "OPEN"))
    private val detail = typed.copy(stage="DETAIL", keys=emptyList())

    @Test fun speechNumbersAndArithmetic() {
        val goal = Goal.Math(12, '+', 7)
        listOf("계산기에서 십이 더하기 칠 계산해 주세요.", "12+7 계산해", "계산기로 12 더하기 7 계산해 줘")
            .forEach { assertEquals(it, goal, Routes.parse(it)?.goals?.single()) }
        assertEquals("-18", (Routes.parse("일 빼기 십구 계산해줘")!!.goals.first() as Goal.Math).answer)
        assertEquals("198", (Routes.parse("구십구 곱하기 이 계산해")!!.goals.first() as Goal.Math).answer)
    }
    @Test fun denyUnsafeAndMalformed() {
        listOf("공 더하기 이 계산해", "십십 더하기 7 계산해", "삼삼 더하기 일 계산해",
            "1000-1 계산해", "7/0 계산해", "1+2+3 계산해", "연습장에서 은행 찾아 줘",
            "시계에서 알람 설정해", "시계에서 타이머 시작해", "디스플레이 설정 세 번 내려",
            "시계에서 타이머 열어 주고 송금해", "계산기에서 1+2 계산하지 마").forEach { assertNull(it, Routes.parse(it)) }
    }
    @Test fun explicitChainsOnly() {
        val a = "연습장에서 제주 찾아 줘"
        val b = "화면 밝기 설정 두 번 내려 줘"
        val c = "시계에서 타이머 열어 줘"
        assertEquals(listOf(find, Goal.Scroll(2),Goal.Tab(TabName.TIMER)), Routes.parse("$a 그리고 $b 그 다음에 $c")?.goals)
        listOf("$a $b", "$a 그리고 $a", "$a 그리고", "$a 그리고 $b 그리고 $c 그리고 1+1 계산해 그리고 소리 설정 열어 그리고 캘린더 열어",
            "$a 그리고 결제").forEach { assertNull(it, Routes.parse(it)) }
    }
    @Test fun verifiedPracticeLoop() {
        listOf(form, typed, list, visible, detail).zipWithNext().forEachIndexed { i, (p, next) ->
            val code = (Guide.decide(find,p,i) as Step.Act).code
            assertEquals(listOf("TYPE","SEARCH","DOWN","OPEN")[i],code)
            assertTrue(Guide.verified(find,p,next,code,i))
            assertFalse(Guide.verified(find,p,p,code,i))
        }
        assertEquals(Step.Complete, Guide.decide(find, detail, 4))
    }
    @Test fun resultMustBeCorrect() {
        assertFalse(Guide.verified(find, visible, detail.copy(value="서울"),"OPEN",3))
        assertTrue(Guide.decide(find, detail.copy(value="서울"),4) is Step.Halt)
        assertTrue(Guide.decide(find, typed.copy(value="서울"),1) is Step.Halt)
        assertTrue(Guide.decide(find, visible.copy(keys=listOf("OPEN","OPEN")),3) is Step.Halt)
    }
    @Test fun calculationEachIntermediateReadout() {
        val math = Goal.Math(12,'+',7)
        var page = calc
        listOf("1","12","12+","12+7","19").forEachIndexed { i,v ->
            val act = Guide.decide(math,page,i) as Step.Act
            assertEquals(listOf("K1","K2","ADD","K7","EQ")[i],act.code)
            val after = page.copy(value=v)
            assertTrue(Guide.verified(math,page,after,act.code,i))
            assertFalse(Guide.verified(math,page,after.copy(value="91"),act.code,i))
            page = after
        }
        assertEquals(Step.Complete, Guide.decide(math,page,5))
    }
    @Test fun preservePreviousExpressionAndRejectMissingDisplay() {
        val math = Goal.Math(12,'+',7)
        assertTrue(Guide.decide(math,calc.copy(value="5"),0) is Step.Halt)
        assertTrue(Guide.decide(math,calc.copy(value="11"),2) is Step.Halt)
        assertEquals(Step.Wait,Guide.decide(math,calc.copy(value=null),0))
        assertEquals(Step.Wait,Guide.decide(math,calc.copy(value="91"),5))
    }
    @Test fun labelsAndLocale() {
        assertEquals("MUL", Controls.calc(listOf("×","곱하기")))
        assertEquals("SUB", Controls.calc(listOf("−","minus")))
        assertNull(Controls.calc(listOf("−","초기화")))
        assertEquals("1234*5", Controls.expression("1,234 × 5"))
        assertNull(Controls.expression("문장"))
        assertEquals("TIMER", Controls.tab(listOf("Timer", "타이머 탭")))
        assertNull(Controls.tab(listOf("Timer", "시작")))
    }
    @Test fun appAndWindowMayNotChange() {
        assertFalse(Guide.verified(find,form,typed.copy(window=4),"TYPE",0))
        assertFalse(Guide.verified(find,form,typed.copy(pkg=Routes.SETTINGS),"TYPE",0))
        assertTrue(Guide.decide(find,form.copy(pkg="untrusted"),0) is Step.Halt)
    }
    @Test fun settingsOnlyScroll() {
        val scroll = Goal.Scroll(1)
        val p = Page(Routes.SETTINGS,9,listOf("DOWN"),stage="DISPLAY",anchor=3)
        assertEquals(Step.Act("DOWN"), Guide.decide(scroll,p,0))
        assertFalse(Guide.verified(scroll,p,p,"DOWN",0))
        assertTrue(Guide.verified(scroll,p,p.copy(anchor=9),"DOWN",0))
        assertEquals(Step.Complete,Guide.decide(scroll,p,1))
    }
    @Test fun clockOnlyOpensTab() {
        val timer=Goal.Tab(TabName.TIMER)
        val p=Page(Routes.clocks.first(),1,listOf("TIMER","WATCH"),selected="ALARM")
        val selected=p.copy(selected="TIMER")
        assertEquals(Step.Act("TIMER"),Guide.decide(timer,p,0))
        assertFalse(Guide.verified(timer,p,p,"TIMER",0))
        assertTrue(Guide.verified(timer,p,selected,"TIMER",0))
        assertEquals(Step.Complete,Guide.decide(timer,selected,0))
        assertEquals(Step.Wait,Guide.decide(timer,p,1))
    }
    @Test fun modelCannotChangeTarget() {
        val step = Step.Act("TYPE")
        assertTrue(Guide.accepts(" TYPE\n",step,form,form))
        listOf("STOP","type","SEARCH","TYPE\nSEARCH","TYPE()", "TYPE     .").forEach {
            assertFalse(Guide.accepts(it,step,form,form))
        }
        assertFalse(Guide.accepts("TYPE",step,form,typed))
        assertFalse(Guide.accepts("TYPE",step,form,form.copy(window=8)))
    }
    @Test fun singleDigitChecksVisibleChange() {
        val g = Goal.Key('7')
        assertTrue(Guide.verified(g,calc,calc.copy(value="7"),"K7",0))
        assertFalse(Guide.verified(g,calc,calc.copy(value="8"),"K7",0))
        assertFalse(Guide.verified(g,calc,calc,"K7",0))
    }
    @Test fun pauseInvalidatesInference() {
        val lease = Lease(0)
        val old = lease.ticket()
        lease.pause()
        assertFalse(lease.consume(old,10))
        assertFalse(lease.consume(lease.ticket(),10))
        lease.resume()
        assertFalse(lease.consume(old,10))
        assertTrue(lease.consume(lease.ticket(),100))
    }
    @Test fun stopIsPermanent() {
        val l = Lease(0)
        l.end()
        l.resume()
        assertFalse(l.consume(l.ticket(),1))
    }
    @Test fun elapsedTimeBounds() {
        val l = Lease(1)
        assertFalse(l.live(0))
        assertTrue(l.live(120000))
        assertFalse(l.consume(l.ticket(),120001))
    }
    @Test fun cappedActions() {
        val l = Lease(1)
        repeat(20) { assertTrue(l.consume(l.ticket(),2)) }
        assertFalse(l.consume(l.ticket(),3))
        assertTrue(Guide.decide(find,list,11) is Step.Halt)
    }
    @Test fun stopVoiceTakesPriority() {
        listOf("멈춰", "잠깐 그만", "그 만 해 주세요", "정지", "아니 취소", "중단해", "계속 말고 스톱")
            .forEach { assertEquals(it,Interjection.STOP,Speech.interpret(it)) }
        assertEquals(Interjection.PAUSE,Speech.interpret("잠시 기다려"))
        assertEquals(Interjection.RESUME,Speech.interpret("다시 계속해 줘"))
        assertEquals(Interjection.REPLACE,Speech.interpret("시계에서 스톱워치 열어줘"))
        assertEquals(Interjection.UNKNOWN,Speech.interpret("송금"))
        // A stop must survive any spacing and any following word.
        listOf("멈 춰", "그 만", "정지 용산역", "집중해서 중지", "그만큼 했으면 멈춰", "하지 마")
            .forEach { assertEquals(it,Interjection.STOP,Speech.interpret(it)) }
        listOf("그만큼 내려 줘", "집중 지원 찾아 줘", "정지용 찾아 줘")
            .forEach { assertEquals(it,Interjection.REPLACE,Speech.interpret(it)) }
    }
    @Test fun medianAndWindow() {
        val l = Latencies()
        listOf(2L,10L,12L,1L).forEach(l::add)
        assertEquals("최근 4회 중앙값 6 ms",l.summary())
        repeat(9) { l.add(99) }
        assertEquals("최근 9회 중앙값 99 ms",l.summary())
    }
    @Test fun settingsEndIsNotASecondScroll() {
        val end = Page(Routes.SETTINGS,9,emptyList(),stage="DISPLAY",anchor=30,atEnd=true)
        val previous = end.copy(keys=listOf("DOWN"),anchor=5,atEnd=false)
        assertTrue(Guide.verified(Goal.Scroll(1),previous,end,"DOWN",0))
        assertEquals(Step.Complete, Guide.decide(Goal.Scroll(1),end,1))
        assertTrue(Guide.decide(Goal.Scroll(2),end,1) is Step.Halt)
        assertTrue(Guide.decide(Goal.Scroll(1),end,0) is Step.Halt)
    }
    @Test fun modelMustRespectCurrentArithmeticPrefix() {
        val goal = Goal.Math(12,'+',7)
        val page = calc.copy(value="12+")
        val step = Guide.decide(goal,page,3) as Step.Act
        assertEquals("K7",step.code)
        assertTrue(Guide.prompt(goal,page,3).contains("Available codes: K7 STOP"))
        assertFalse(Guide.accepts("EQ",step,page,page))
        assertFalse(Guide.accepts("19",step,page,page))
        assertTrue(Guide.accepts("K7",step,page,page))
    }
    @Test fun onlyDescribeCurrentScreen() {
        val filled = Guide.prompt(find, typed.copy(keys=listOf("SEARCH")), 1)
        assertFalse(filled.contains("DOWN"))
        assertFalse(filled.contains("OPEN"))
        val shown = Guide.prompt(find, visible.copy(keys=listOf("OPEN")), 3)
        assertTrue(shown.contains("OPEN"))
        assertFalse(shown.contains("DOWN"))
    }

    @Test fun speechPauseAndStop() {
        assertEquals(Interjection.PAUSE, Speech.interpret("일시 정지해 줘"))
        assertEquals(Interjection.STOP, Speech.interpret("일시정지 말고 멈춰"))
    }

    @Test fun rejectMismatchedModelOutputs() {
        assertNull(Planner.decode("아무거나", "WIFI"))
        assertNull(Planner.decode("시계 탭","CALC"))
        assertNull(Planner.decode("와이파이 꺼 줘","WIFI"))
        assertNull(Planner.decode("화면 밝기 낮춰 줘","DISPLAY"))
        assertNull(Planner.decode("계산기 그리고 설정","CALC"))
    }

    @Test fun taskReferenceRequired() {
        assertNull(Planner.decode("알람 열어줘","TIMER"))
        assertEquals(Goal.Tab(TabName.WATCH),Planner.decode("스톱워치로 가고 싶어","WATCH")?.steps()?.single())
    }
}
