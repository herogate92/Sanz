package kr.s25.hanmadi

import org.junit.Assert.*
import org.junit.Test

class TaskPermissionsTest {
    private val demo=LauncherApp("나래톡","kr.s25.phonefixture","Fixture")
    private val video=LauncherApp("YouTube","com.google.android.youtube","Watch")
    private val store=LauncherApp("Play 스토어","com.android.vending","Store")
    private val apps=AppCatalog(listOf(demo,video,store))
    private val ready=ControlSetup.READY
    private val all=TaskPermissions(true,TaskGrant.entries.toSet())
    private val heading=PhoneItem("0","민수","title",0,0,220,44)
    private val field=PhoneItem("1","","message",0,300,220,340,edit=true)
    private val send=PhoneItem("2","보내기","send",221,300,300,340,tap=true)
    private val screen=PhoneScreen(demo.pkg,1,listOf(heading,field,send))
    private fun grant(g: TaskGrant) = TaskPermissions(true,setOf(g))
    private fun approved(text: String, action: PhoneCall, page: PhoneScreen=screen,
                         policy: TaskPermissions=all, draft: PhoneDraft?=null, app: LauncherApp=demo) =
        EffectApproval.allows(policy,PhoneTask(app,text),page,action,PhoneEvidence(text,page),draft,apps)

    @Test fun freshRoutingIsRequiredForAnImplicitTarget() {
        fun routed(text:String, enabled:Boolean=true, fresh:Boolean=true, connected:Boolean=true) =
            AutoApproval.allows(enabled,text,Plan.Phone(PhoneTask(video,text),ready),apps,null,ready,connected,routed=fresh)
        val goal="서울 날씨 검색해 줘"
        assertTrue(routed(goal))
        assertFalse(routed(goal,fresh=false))
        assertFalse(routed(goal,connected=false))
        assertFalse(routed(goal,enabled=false))
        assertTrue(routed("고양이를 유튜브에서 검색해 줘"))
        assertTrue(routed("혹시 유튜브에서 고양이 찾아 줘"))
        for (text in listOf("서울 날씨 검색해 줘?", "서울 날씨 검색하지 마", "친구가 말한 걸 찾아 줘",
            "나래톡 열어 줘","유튜브에서 나래톡 보여 줘","비밀번호 보여 줘","설치 방법이 뭐야",
            "유튜브에서 계좌 이체해 줘","다른 사람에게 보내 줘","고양이 저장해 줘")) assertFalse(text,routed(text))
    }

    @Test fun nicknameUsesTheExactCurrentLocalPlan() {
        val command=Planner.samples[5]
        val book=RoutineBook(command,"",apps)
        assertNull(book.rename(command,"아침 준비"))
        val saved=RoutineBook(command,book.encode(),apps)
        assertEquals(command,saved.resolve("아침 준비 루틴 실행해 줘"))
        assertNull(saved.resolve("아침 준비 루틴 실행해 줘?"))
        assertNull(saved.resolve("아침 준비 루틴 실행하지 마"))
        val plan=requireNotNull(Planner.example(command,apps))
        assertTrue(AutoApproval.localPlan(command,plan,apps,true))
        assertFalse(AutoApproval.localPlan(command,plan,apps,false))
        assertFalse(AutoApproval.localPlan(Planner.samples[6],plan,apps,true))
        assertFalse(AutoApproval.localPlan(command,Plan.Direct(demo),apps,true))
        assertTrue(AutoApproval.localPlan("와이파이 설정 열어 줘",Plan.Wifi,apps,false))
        assertFalse(AutoApproval.localPlan("와이파이 꺼 줘",Plan.Wifi,apps,true))
    }

    @Test fun textAndDeliveryAreIndependentAndBoundToRecipientAndDraft() {
        val text="나래톡에서 민수에게 안녕 보내 줘"
        val input=PhoneCall.Type(field,"안녕")
        assertTrue(approved(text,input,policy=grant(TaskGrant.INPUT)))
        assertFalse(approved(text,input,policy=grant(TaskGrant.SEND)))
        assertFalse(approved(text,input.copy(text="안")))
        assertFalse(approved(text,input,screen.copy(redacted=true)))
        assertFalse(approved(text,input,screen.copy(items=screen.items+field.copy(path="5"))))
        val draft=PhoneDraft(screen,field,"안녕")
        val filled=screen.copy(items=listOf(heading,field.copy(value="안녕"),send))
        val deliver=PhoneCall.Send(send)
        assertTrue(approved(text,deliver,filled,grant(TaskGrant.SEND),draft))
        assertFalse(approved(text,deliver,filled,grant(TaskGrant.INPUT),draft))
        assertFalse(approved(text,deliver,filled,all.copy(enabled=false),draft))
        assertFalse(approved(text,deliver,filled))
        assertFalse(approved(text,deliver,filled.copy(window=2),draft=draft))
        assertFalse(approved(text.replace("민수","영희"),deliver,filled,draft=draft))
        assertFalse(approved(text.replace("민수에게 ",""),deliver,filled,draft=draft))
        assertFalse(approved(text.replace("보내","보내지 말아"),deliver,filled,draft=draft))
        assertTrue(approved("나래톡에서 안녕 입력해 줘",input))
        assertFalse(approved("나래톡에서 비밀번호 입력해 줘",input.copy(text="비밀번호")))
    }

    @Test fun controlsRequireOwnGrantAndUnambiguousLiveEvidence() {
        for ((grant,name) in listOf(TaskGrant.SAVE to "저장",TaskGrant.DOWNLOAD to "다운로드")) {
            val request="나래톡에서 $name" + "해 줘"
            val button=send.copy(label=name,resource="button")
            val page=screen.copy(items=listOf(heading,button))
            val tap=PhoneCall.Tap(button)
            assertTrue(name,approved(request,tap,page,grant(grant)))
            assertFalse(approved(request,tap,page,TaskPermissions(true)))
            assertFalse(approved(request,tap,page.copy(items=page.items+button.copy(path="3"))))
            assertFalse(approved(request,tap,page.copy(redacted=true)))
            assertFalse(approved(request+"?",tap,page))
            assertFalse(approved("결제 후 $name"+"해 줘",tap,page))
            assertFalse(approved("삭제해 줘",tap,page))
        }
    }

    @Test fun switchingAndInstallingCannotRelyOnAModelSuppliedName() {
        val open=PhoneCall.Open(video.title)
        val request="나래톡에서 유튜브 열어 줘"
        assertTrue(approved(request,open,policy=grant(TaskGrant.SWITCH)))
        assertFalse(approved("나래톡에서 다른 앱 열어 줘",open))
        assertFalse(approved(request,open,policy=grant(TaskGrant.INSTALL)))
        val app="연습장"
        val button=send.copy(label="설치",resource="install")
        val page=PhoneScreen(store.pkg,7,listOf(heading.copy(label=app),button))
        val install=PhoneCall.Install(button)
        val text="Play 스토어에서 연습장 설치해 줘"
        assertTrue(approved(text,install,page,grant(TaskGrant.INSTALL),app=store))
        assertFalse(approved(text,install,page,grant(TaskGrant.SWITCH),app=store))
        assertFalse(approved(text.replace(app,"지도"),install,page,app=store))
        assertFalse(approved(text,install,page.copy(items=page.items+heading.copy(label="₩900")),app=store))
        val paid=button.copy(description="구매 후 설치")
        assertFalse(approved(text,PhoneCall.Install(paid),page.copy(items=listOf(heading.copy(label=app),paid)),app=store))
        assertFalse(approved(text,install,page.copy(pkg=demo.pkg)))
    }
}
