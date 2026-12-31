package kr.s25.hanmadi

import org.junit.Assert.*
import org.junit.Test

class DirectActionTest {
    private val app=LauncherApp("시계",Routes.clocks.first(),"ClockPackage")
    private val catalog=AppCatalog(listOf(app))
    private val task=PhoneTask(app,"시계 앱에서 타이머를 열어 줘")
    private val current=PhoneItem("r.1","스톱워치","tab",0,550,90,605,tap=true,selected=true)
    private val target=PhoneItem("r.2","타이머","tab",110,550,200,605,tap=true)
    private val screen=PhoneScreen(app.pkg,7,listOf(current,target))
    private val ready=ControlSetup.READY
    private fun turn(s:PhoneScreen=screen,t:PhoneTask=task,history:List<String> = emptyList()) =
        PhoneTurn(t,s,history,PhoneHistory(),null,false,"",emptySet())

    @Test fun questionsCannotLaunchEvenWithAnAppSelected() {
        for (q in listOf("시계 열어줘?", "시계 앱에서 타이머를 열어 줘？", "시계에서 타이머 여는 법 알려줘",
            "시계 열어 줄 수 있어", "시계 앱을 열어도 돼", "시계는 어떻게 켜", "시계에서 타이머 열 수 있어",
            "Why is the clock slow?", "How do I open the clock", "Can you open Clock?", "Where is 시계")) {
            assertEquals(q,q,SpeechAudio.clean(q))
            assertTrue(q,QuestionIntent.isQuestion(q))
            val plan=Plan.Phone(PhoneTask(app,q),ready)
            assertNull(q,AutoApproval.explicitPlan(q,catalog,app,ready))
            assertFalse(q,AutoApproval.allows(true,q,plan,catalog,app,ready,true))
            assertFalse(q,PhoneTools.canStart(true,true,q,catalog,app,plan,ready))
            assertNull(q,TabNavigation.clock(plan.task,catalog))
        }
        assertNull(SpeechAudio.clean("NONE"))
        assertNull(SpeechAudio.clean("<시계?>"))
    }

    @Test fun aQuestionInsideThePayloadIsNotTheRequest() {
        for (text in listOf("민수에게 '잘 지내?' 보내 줘","유튜브에서 왜 하늘이 파란지 검색해 줘",
            "시계 열어 줘",task.request,"시계에서 알람 보여 줘"))
            assertFalse(text,QuestionIntent.isQuestion(text))
    }

    @Test fun pickerAndFollowUpOnlyAcceptCommands() {
        for (text in listOf("시계에서 타이머가 어디 있어요", "시계는 무슨 앱이야", "지금 몇 시야",
            "Explain how to open Clock", "Tell me how to set a timer", "카메라를 켤 수 있나요", "알람을 열어 줘?"))
            assertFalse(text,PhoneTools.validAction(text))
        for (text in listOf("시계에서 알람을 보여 줘", "유튜브에서 왜 그럴까 검색해 줘",
            "Do a search for cats", "카카오톡에서 민수에게 '잘 지내?' 보내 줘", "하나"))
            assertTrue(text,PhoneTools.validAction(text))
    }

    @Test fun exactClockTaskNeedsTheSameLiveActionAndPermission() {
        val clock=checkNotNull(TabNavigation.clock(task,catalog))
        val plan=checkNotNull(AutoApproval.explicitPlan(task.request,catalog,null,ready))
        assertFalse(AutoApproval.allows(false,task.request,plan,catalog,null,ready,true))
        assertFalse(AutoApproval.allows(true,task.request,plan,catalog,null,ready,false))
        assertTrue(AutoApproval.allows(true,task.request,plan,catalog,null,ready,true))
        assertEquals(PhoneCall.Tap(target),turn().directTab(clock))
        assertNull(turn(t=task.copy(request="시계에서 알람 열어 줘")).directTab(clock))
        assertNull(turn(history=listOf("tap")).directTab(clock))
        val done=screen.copy(items=listOf(current.copy(selected=false),target.copy(selected=true)))
        assertTrue(clock.reached(done))
        assertFalse(clock.reached(done.copy(pkg="other")))
        assertNull(turn(done).directTab(clock))
    }

    @Test fun noShortcutForChangedOrAmbiguousViews() {
        val clock=checkNotNull(TabNavigation.clock(task,catalog))
        for (view in listOf(screen.copy(redacted=true),screen.copy(pkg="other"),
            screen.copy(items=listOf(current,target,target.copy(path="r.3"))),
            screen.copy(items=listOf(target)),screen.copy(items=listOf(current.copy(label="보내기"),target)),
            screen.copy(items=listOf(current,target.copy(top=70,bottom=120))),
            screen.copy(items=listOf(current,target.copy(edit=true))),
            screen.copy(items=listOf(current,target.copy(description="저장"))),
            screen.copy(items=listOf(current,target.copy(resource="pay_confirm")))))
            assertNull(turn(view).directTab(clock))
    }

    @Test fun onlyOneNamedClockAndOneTabAreEligible() {
        for (name in listOf("타이머","스톱워치","알람","세계 시각","세계 시간"))
            assertNotNull(name,TabNavigation.clock(task.copy(request="시계에서 "+name+" 열어 줘"),catalog))
        for (request in listOf("시계에서 타이머를 시작해 줘","시계에서 알람 저장해","시계에서 타이머 열고 알람 열어 줘",
            "시계 앱에서 타이머 보내 줘","시계에서 타이머 열지 마","타이머 열어 줘"))
            assertNull(request,TabNavigation.clock(task.copy(request=request),catalog))
        val other=app.copy(pkg="example.clock")
        assertNull(TabNavigation.clock(task.copy(app=other),AppCatalog(listOf(other))))
        assertNull(TabNavigation.clock(task,AppCatalog(listOf(app,other))))
    }

    @Test fun launchNeedsTwoMatchingSnapshots() {
        val clock=checkNotNull(TabNavigation.clock(task,catalog))
        val pace=PhonePace(1000,1820,true,direct=clock)
        assertFalse(pace.stable(screen,1169))
        assertFalse(pace.stable(screen,1170))
        assertFalse(pace.stable(screen,1259))
        assertTrue(pace.stable(screen,1260))
        val changed=PhonePace(1000,1820,true,direct=clock)
        changed.signal(1020)
        assertFalse(changed.stable(screen,1170))
        assertFalse(changed.stable(screen.copy(window=8),1260))
        assertEquals(1500L,changed.next)
    }

    @Test fun extraPreviewOnlyForEstablishedVoiceAndNeverCommitsOnAPause() {
        val gate=SpeechGate()
        fun feed(power:Short,count:Int) = repeat(count) { gate.accept(ShortArray(320){power},0,320) }
        feed(900,40)
        feed(0,14)
        assertFalse(gate.previewDue(3,true))
        feed(0,1)
        assertTrue(gate.previewDue(3,true))
        assertFalse(gate.previewDue(3))
        assertFalse(gate.previewDue(4,true))
        assertFalse(gate.complete)
        feed(1000,1)
        assertFalse(gate.previewReady)
        feed(0,39)
        assertFalse(gate.complete)
        feed(0,1)
        assertTrue(gate.complete)
    }
}
