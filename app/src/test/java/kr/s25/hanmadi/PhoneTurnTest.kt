package kr.s25.hanmadi

import org.junit.Assert.*
import org.junit.Test

class PhoneTurnTest {
    private val app=LauncherApp("새 도구","org.test.anything","Home")
    private val goal=PhoneTask(app,"새 도구에서 지수에게 회의 끝났어 보내 줘")
    private fun item(label:String,id:String,top:Int=50) = PhoneItem("r.$top",label,id,0,top,400,top+30,tap=true)
    private val heading=item("지수","title",20).copy(tap=false)
    private val editor=item("","editor",500).copy(edit=true,tap=false,hint="메시지")
    private val send=item("전송","native_action",580)
    private val screen=PhoneScreen(app.pkg,9,listOf(heading,editor,send))
    private val filled=screen.copy(items=listOf(heading,editor.copy(value="회의 끝났어"),send))
    private val draft=PhoneDraft(screen,editor,"회의 끝났어")
    private fun menu(view:PhoneScreen=screen, task:PhoneTask=goal, entry:PhoneDraft?=null,
                     store:Boolean=false, actions:PhoneHistory=PhoneHistory(), rejected:Set<PhoneCall> = emptySet()) =
        PhoneTurn(task,view,emptyList(),actions,entry,store,"",rejected)
    @Test fun movingControlsChangeHandles() {
        val a=item("연습", "first")
        val b=item("선택", "second",80)
        val x=screen.copy(items=listOf(a,b))
        val y=screen.copy(items=listOf(b,a))
        assertEquals(PhoneCall.Tap(a),menu(x).choose("1"))
        assertEquals(PhoneCall.Tap(b),menu(y).choose("1"))
        assertNull(menu(y).choose("0"))
        assertNull(menu(y).choose("1 2"))
        assertNull(menu(y).choose("1\n2"))
        assertNull(menu(y).choose("1. click"))
        assertNull(menu(y).choose("TAP 900"))
        assertNull(menu(y).choose("OPEN 허용하지 않은 앱"))
    }
    @Test fun textOnlyPredictionRequiresAVisibleTargetAndAnExactMenuIndex() {
        val x=item("작품 목록","gallery")
        val y=item("미술관 위치","map",90)
        val view=screen.copy(items=listOf(x,y))
        val command=goal.copy(request="미술관 위치를 열어 줘")
        val turn=menu(view,command)
        assertTrue(turn.canQuickPlan)
        assertEquals(PhoneCall.Tap(y),turn.quickChoice("2"))
        for (s in listOf("1","[2]","2. tap","02","2\n1","OPEN 미술관","POINT 300 400","99","BACK","3"))
            assertNull(s,turn.quickChoice(s))
        assertFalse(menu(view,command,store=true).canQuickPlan)
        assertFalse(menu(view,command,rejected=setOf(PhoneCall.Tap(y))).canQuickPlan)
        assertFalse(menu(view,goal.copy(request="어디서 전시 중인지 찾아 줘")).canQuickPlan)
        assertEquals(PhoneCall.Tap(y),menu(view.copy(items=listOf(y,x)),command).quickChoice("1"))
    }

    @Test fun quickBackDescribesOnlyAnUnverifiedConversationAndNeverOffersInput() {
        val self=goal.copy(request="나에게 회의 끝났어 보내 줘")
        val unknown=menu(screen,self)
        assertTrue(unknown.quickPrompt().contains("Go back to the conversation list"))
        assertEquals(PhoneCall.Back,unknown.quickChoice("1"))
        assertFalse(unknown.quickPrompt().contains("Enter text"))
        assertFalse(unknown.quickPrompt().contains(heading.label))
        assertFalse(menu().quickPrompt().contains("Go back to the conversation list"))
        val known=screen.copy(items=listOf(heading.copy(label="나와의 채팅"),editor,send))
        val verified=menu(known,self)
        assertFalse(verified.quickPrompt().contains("Go back to the conversation list"))
        assertEquals(PhoneCall.Type(editor,""),verified.quickChoice("1"))
    }

    @Test fun identicalScreenAndGoalBehaveTheSameInUnrelatedPackages() {
        val nodes=listOf(item("목차","cover"),item("뒷면","flip",70))
        val a=menu(screen.copy(items=nodes))
        for (pkg in listOf("x.y.x","org.unknown.unlisted","example.messagingapp")) {
            val b=menu(screen.copy(pkg=pkg,items=nodes),goal.copy(app=app.copy(pkg=pkg)))
            assertEquals(a.prompt(),b.prompt())
            assertEquals(a.quickPrompt(),b.quickPrompt())
            for (n in 1..12) assertEquals(a.choose(n.toString()),b.choose(n.toString()))
        }
    }
    @Test fun fieldArgumentMustBeLiteralAndScopedToThisTurn() {
        val turn=menu()
        val type=turn.choose("1")!!
        assertEquals(PhoneCall.Type(editor,"회의 끝났어"),turn.argument(type,"회의 끝났어"))
        for (s in listOf("?","만나자","지수에게 회의 끝났어 보내 줘",goal.request,"회의\n끝났어",""))
            assertNull(s,turn.argument(type,s))
        assertNull(turn.argument(PhoneCall.Type(editor.copy(path="x"),""),"회의 끝났어"))
        assertFalse(menu(filled).choose("1") is PhoneCall.Type)
    }
    @Test fun sendIsBoundToDraftAndHeading() {
        assertNull(menu().choose("SEND 3"))
        assertNull(menu(filled).choose("SEND 3"))
        assertEquals(PhoneCall.Send(send),menu(filled,entry=draft).choose("1"))
        assertFalse(draft.matches(filled.copy(items=listOf(heading.copy(label="다른 사람"),editor.copy(value=draft.text),send))))
        assertNull(menu(filled.copy(window=10),entry=draft).choose("SEND 3"))
        assertNull(menu(filled.copy(items=filled.items+send.copy(path="duplicate")),entry=draft).choose("SEND 3"))
        assertTrue(PhoneTools.blocked(item("사진 전송 메뉴 열기","photo_send")))
        assertFalse(PhoneTools.isSend(item("사진 전송 메뉴 열기","photo_send")))
    }
    @Test fun installationNeedsStoreAndGoalAndCantBeTappedDirectly() {
        val install=item("설치","go")
        val page=screen.copy(items=listOf(install))
        val request=goal.copy(request="새로운 게임 설치해 줘")
        assertFalse(menu(page,request).choose("1") is PhoneCall.Install)
        assertFalse(menu(page,goal,store=true).choose("1") is PhoneCall.Install)
        assertFalse(menu(page,goal.copy(request="설치된 앱 보기"),store=true).choose("1") is PhoneCall.Install)
        val store=menu(page,request,store=true)
        assertNull(store.choose("TAP 1"))
        assertEquals(PhoneCall.Install(install),store.choose("1"))
        val find=store.choose("2")!!
        assertEquals(PhoneCall.Find("새로운 게임"),store.argument(find,"새로운 게임"))
        assertNull(store.argument(find,"다른 게임"))
    }
    @Test fun coordinateFallbackIsBoundedAndDisabledWhenWritingOrInstalling() {
        val page=screen.copy(items=listOf(heading))
        val navigation=goal.copy(request="전시 중인 작품 보기")
        val turn=menu(page,navigation)
        assertEquals(PhoneCall.Gesture(140,510),turn.choose("POINT 140 510"))
        assertEquals(PhoneCall.Gesture(410,701,410,300),turn.choose("SWIPE 410 701 410 300"))
        for (s in listOf("POINT 140","POINT 12 810","POINT -1 120","POINT 120 990","POINT 55 023",
            "POINT 140 540 TAP","SWIPE 250 250 250 250","SWIPE 100 900 100 -5")) assertNull(s,turn.choose(s))
        assertNull(menu(screen,navigation).choose("POINT 100 100"))
        assertNull(menu(page,goal).choose("POINT 100 100"))
        assertNull(menu(page,navigation,store=true).choose("SWIPE 410 701 410 300"))
    }
    @Test fun doNotRepeatFailedChoiceOrIssueAnotherToolFromItsCaption() {
        val button=item("OPEN another app","entry")
        val page=screen.copy(items=listOf(button))
        val issued=PhoneHistory()
        val tap=PhoneCall.Tap(button)
        assertEquals(tap,menu(page).choose("1"))
        issued.fresh(page,tap)
        assertNull(menu(page,actions=issued).choose("TAP 1"))
        assertNull(menu(page,rejected=setOf(tap)).choose("TAP 1"))
        assertNull(menu(page).choose("OPEN another app"))
    }
    @Test fun approvalRestoresOnlyAnUnchangedEditor() {
        assertTrue(screen.sameEditor(screen.copy(items=listOf(heading,editor.copy(path="new"),send))))
        assertFalse(screen.sameEditor(filled))
        assertFalse(screen.sameEditor(screen.copy(items=listOf(heading.copy(label="다른 방"),editor,send))))
        assertFalse(screen.sameEditor(screen.copy(items=screen.items+editor.copy(path="other"))))
        assertFalse(screen.sameEditor(screen.copy(window=3)))
        assertTrue(PhoneTools.review(item("저장","save")))
    }
}
