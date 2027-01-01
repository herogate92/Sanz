package kr.s25.hanmadi

import org.junit.Assert.*
import org.junit.Test

/** Automatic approval needs the window's own title, the whole text and an ordinary button. */
class ApprovalEvidenceTest {
    private val demo=LauncherApp("나래톡","kr.s25.phonefixture","Fixture")
    private val kakao=LauncherApp("카카오톡","com.kakao.talk","Talk")
    private val apps=AppCatalog(listOf(demo,kakao))
    private val title=PhoneItem("r.0.1","민수","title",140,20,600,110)
    private val back=PhoneItem("r.0.0","뒤로","back",0,20,120,110,tap=true,description="뒤로")
    private val list=PhoneItem("r.1","","list",0,160,1080,2000,scroll=true)
    private val body=PhoneItem("r.1.0","응","body",40,350,600,420)
    private val field=PhoneItem("r.2","","message",0,2010,900,2130,edit=true)
    private val send=PhoneItem("r.3","보내기","send",910,2010,1080,2130,tap=true)
    private fun only(grant:TaskGrant) = TaskPermissions(true,setOf(grant))

    private fun screen(top:List<PhoneItem>,button:PhoneItem=send,app:LauncherApp=demo) =
        PhoneScreen(app.pkg,1,(top+list+body+field+button).sortedWith(compareBy<PhoneItem> { it.top }.thenBy { it.left }))
    private fun input(request:String,text:String,top:List<PhoneItem> = listOf(back,title),app:LauncherApp=demo):Boolean {
        val page=screen(top,app=app)
        return EffectApproval.allows(only(TaskGrant.INPUT),PhoneTask(app,request),page,PhoneCall.Type(field,text),PhoneEvidence(request,page),null,apps)
    }
    private fun delivery(request:String,text:String,top:List<PhoneItem> = listOf(back,title),button:PhoneItem=send,app:LauncherApp=demo):Boolean {
        val before=screen(top,button,app)
        val page=before.copy(items=before.items.map { if (it==field) it.copy(value=text) else it })
        val draft=PhoneDraft(before,field,text)
        check(draft.canSend(page,request,button))
        return EffectApproval.allows(only(TaskGrant.SEND),PhoneTask(app,request),page,PhoneCall.Send(button),PhoneEvidence(request,page),draft,apps)
    }
    private val ask="나래톡에서 민수에게 안녕 보내 줘"
    private val other=title.copy(label="영희",tap=true)
    private val sender=PhoneItem("r.1.1","민수","sender",40,300,300,340)

    private val rooms=mapOf(
        "a message that is only a name" to listOf(back,other,PhoneItem("r.0.2","민수","message_body",40,128,300,156)),
        "a sender in a group room" to listOf(back,title.copy(label="가족방",tap=true),sender),
        // A room name can contain a word that also names a risky button.
        "a room named like an action" to listOf(back,title.copy(label="구독 모임",tap=true),sender),
        "a sender below a plain title" to listOf(back,title.copy(label="가족방"),sender),
        "no title at all" to listOf(back,sender))
    @Test fun inputNeedsTheRoomTitle() {
        assertTrue(input(ask,"안녕"))
        for ((why,top) in rooms) assertFalse(why,input(ask,"안녕",top))
    }
    @Test fun sendingNeedsTheRoomTitle() {
        assertTrue(delivery(ask,"안녕"))
        for ((why,top) in rooms) assertFalse(why,delivery(ask,"안녕",top))
    }

    private val whole="학교에서 영희에게 전화해"
    private val nested=listOf("나래톡에서 민수에게 “$whole”라고 보내 줘","나래톡에서 민수에게 $whole 라고 보내 줘",
        "나래톡에서 민수에게 '$whole' 보내 줘","민수에게 $whole 라고 보내 줘")
    @Test fun inputKeepsTheWholeText() {
        for (request in nested) {
            assertTrue(request,input(request,whole))
            for (top in listOf(listOf(back,title),listOf(back,title.copy(label="영희")))) assertFalse(request,input(request,"전화해",top))
            assertFalse(request,input(request,whole,listOf(back,title.copy(label="영희"))))
        }
    }
    @Test fun sendingKeepsTheWholeText() {
        for (request in nested) {
            assertTrue(request,delivery(request,whole))
            for (top in listOf(listOf(back,title),listOf(back,title.copy(label="영희")))) assertFalse(request,delivery(request,"전화해",top))
            assertFalse(request,delivery(request,whole,listOf(back,title.copy(label="영희"))))
        }
        assertFalse(delivery("나래톡에서 민수에게 “안녕”이라고 보내 줘","안녕”"))
    }

    /** What already worked must keep working without a card. */
    @Test fun ordinaryRequestsStayAutomatic() {
        for (request in listOf(ask,"나래톡 앱에서 민수에게 안녕 보내 줘","지금 나래톡에서 민수한테 안녕 보내 줘","나래톡에서 민수에게 “안녕”이라고 전송해 줘",
            "민수에게 안녕 보내 줘")) {
            assertTrue(request,input(request,"안녕"))
            assertTrue(request,delivery(request,"안녕"))
        }
        assertTrue(delivery("카톡에서 민수에게 안녕 보내 줘","안녕",app=kakao))
        // A tall app bar can keep its controls above the title.
        val bar=listOf(back,back.copy(path="r.0.3",label="옵션 더보기",left=960,right=1080))
        assertTrue(delivery(ask,"안녕",bar+title.copy(top=120,bottom=158)))
    }

    @Test fun aMemoKeepsTheStartOfItsText() {
        val memo=listOf(back,title.copy(label="메모"))
        assertTrue(input("나래톡에서 메모에 집에 가기 적어 줘","집에 가기",memo))
        assertTrue(input("나래톡에서 새 메모에 장보기 적어 줘","장보기",memo))
        assertTrue(input("나래톡에서 안녕 입력해 줘","안녕",memo))
        assertFalse(input("나래톡에서 메모에 집에 가기 적어 줘","가기",memo))
    }

    private val switches=listOf(send.copy(checkable=true,toggle=false),send.copy(checkable=true,toggle=true),send.copy(toggle=true),send.copy(toggle=false))
    @Test fun noPermissionCoversASwitch() {
        for (button in switches) {
            assertFalse(delivery(ask,"안녕",button=button))
            assertTrue(PhoneTools.toggleNotice(button).startsWith("보내기\n현재 상태  "))
        }
        for (call in listOf(PhoneCall.Tap(send),PhoneCall.Send(send),PhoneCall.Install(send))) assertEquals(send,call.pressed)
        for (call in listOf(PhoneCall.Type(field,"안녕"),PhoneCall.Search(field),PhoneCall.Scroll("DOWN",list),PhoneCall.Back)) assertNull(call.pressed)
    }
}
