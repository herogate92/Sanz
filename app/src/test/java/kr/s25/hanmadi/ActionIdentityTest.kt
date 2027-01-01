package kr.s25.hanmadi

import org.junit.Assert.*
import org.junit.Test

class ActionIdentityTest {
    private val chat=LauncherApp("카카오톡","com.kakao.talk","Chat")
    private val store=LauncherApp("Play 스토어","com.android.vending","Store")
    private val apps=AppCatalog(listOf(chat,store))
    private val ask="카톡에서 민수에게 안녕 보내 줘"
    private val name=PhoneItem("r.0.1","민수","room_title",80,0,270,60)
    private val back=PhoneItem("r.0.0","뒤로","back",0,0,70,60,tap=true)
    private val sender=PhoneItem("r.1.0","민수","sender",100,150,220,184)
    private val edit=PhoneItem("r.2","","message",0,540,320,610,edit=true)
    private val send=PhoneItem("r.3","보내기","send",320,540,440,610,tap=true)
    private fun page(vararg captions:PhoneItem) = PhoneScreen(chat.pkg,9,listOf(back)+captions+edit+send)
    private fun delivered(after:PhoneScreen)=after.copy(items=after.items.map { if (it.edit) it.copy(value="안녕") else it })
    private fun approvals(before:PhoneScreen,after:PhoneScreen=before,goal:String=ask):Pair<Boolean,Boolean>{
        val task=PhoneTask(chat,goal)
        val filled=delivered(after)
        val type=EffectApproval.allows(TaskPermissions(true,setOf(TaskGrant.INPUT)),task,before,PhoneCall.Type(edit,"안녕"),
            PhoneEvidence(goal,before),null,apps)
        val delivery=EffectApproval.allows(TaskPermissions(true,setOf(TaskGrant.SEND)),task,filled,PhoneCall.Send(send),
            PhoneEvidence(goal,filled),PhoneDraft(before,edit,"안녕"),apps)
        return type to delivery
    }
    @Test fun noHeaderAndOverlappingLabelsStayManual(){
        for(title in listOf("가족방","메뉴","통화")){
            val other=name.copy(label=title,tap=true)
            for (top in listOf(0,45,150)) {
                val msg=sender.copy(top=top,bottom=top+35)
                assertEquals(false to false,approvals(page(other,msg)))
                assertEquals(false to false,approvals(page(msg,other)))
            }
        }
        assertEquals(false to false,approvals(page(sender)))
        assertEquals(false to false,approvals(page(sender.copy(resource="title",inContent=true))))
        val fake=page(sender.copy(label="나와의 채팅"))
        assertEquals(false to false,approvals(fake,goal="카톡에서 나에게 안녕 보내 줘"))
        assertFalse(PhoneEvidence("카톡에서 나에게 안녕 보내 줘",fake).destinationKnown)
    }
    @Test fun sameWindowAndSameHeadingDoNotBindAnotherRoom(){
        val before=page(name)
        val after=page(name.copy(label="메뉴",tap=true),sender)
        assertEquals(before.heading,after.heading)
        assertFalse(before.sameEditor(after))
        assertFalse(PhoneDraft(before,edit,"안녕").matches(delivered(after)))
        assertEquals(true to false,approvals(before,after))
        assertEquals(false to false,approvals(page(sender),before))
    }
    @Test fun wellIdentifiedHeadersWorkWithAliasesAndFollowUps(){
        for (prefix in listOf("카카오톡에서 ","카톡 앱에서 ","지금 카톡에서 ","샌즈야, 카톡에서 ","카톡 채팅방에서 ","")) {
            for (t in listOf(name,name.copy(tap=true),name.copy(resource=""))) {
                assertEquals(prefix,true to true,approvals(page(t,sender),goal=prefix+"민수에게 안녕 보내 줘"))
            }
        }
        assertEquals(false to false,approvals(page(name.copy(label="민수!"))))
        assertEquals(false to false,approvals(page(name),goal="다른톡 채팅방에서 민수에게 안녕 보내 줘"))
    }
    @Test fun searchEchoCannotAuthorizeAStoreInstall(){
        val action=PhoneItem("r.2","설치","install",400,310,600,360,tap=true)
        val requested="Play 스토어에서 연습장 설치해 줘"
        fun allowed(vararg items:PhoneItem):Boolean{
            val s=PhoneScreen(store.pkg,4,items.toList()+action)
            return EffectApproval.allows(TaskPermissions(true,setOf(TaskGrant.INSTALL)),PhoneTask(store,requested),
                s,PhoneCall.Install(action),PhoneEvidence(requested,s),null,apps)
        }
        val title=name.copy(label="연습장",path="r.1",resource="app_title")
        val row=PhoneItem("r.3","다른 앱","row",0,290,380,390,tap=true)
        assertTrue(allowed(title))
        assertFalse(allowed(title.copy(resource="query"),row))
        assertFalse(allowed(title,row))
        assertFalse(allowed(title.copy(inContent=true)))
        assertFalse(allowed(title.copy(path="r.1.1")))
    }
    @Test fun finishOnlyCompleteNavigationRequests(){
        for (suffix in listOf("좀 열어 줘","한 번 보여 줘","을 빨리 열어 줘"))
            assertTrue(MissionPolicy.finalTarget(Planner.compact("앨범"+suffix),"앨범"))
        for (suffix in listOf("을빨리삭제해줘","을좀열고저장해줘","좀","열지마"))
            assertFalse(MissionPolicy.finalTarget("앨범"+suffix,"앨범"))
    }
    @Test fun lateCallbacksLosePermissionToClick(){
        assertFalse(ClockCheck(0,0).valid(0))
        assertFalse(ClockCheck(4000,4000).valid(4000))
        assertTrue(ClockCheck(4000,3999).valid(5199))
        assertFalse(ClockCheck(4000,3999).valid(5200))
        assertFalse(ClockCheck(4000,820).valid(2021))
    }
    @Test fun implicitTabOnlyForAnExistingClockGoal(){
        val clock=LauncherApp("시계",Routes.clocks.first(),"Clock")
        val catalog=AppCatalog(listOf(clock,chat))
        val next=PhoneTask(clock,"알람 좀 열어 줘")
        assertNull(TabNavigation.clock(next,catalog))
        assertTrue(TabNavigation.followUp(next,catalog)?.boundTo(next)==true)
        assertNull(TabNavigation.followUp(next.copy(app=chat),catalog))
        for(text in listOf("알람 열어 줘?","카톡에서 알람 열어 줘","알람 켜 줘","알람 삭제해 줘","알람 열고 타이머 시작해 줘"))
            assertNull(TabNavigation.followUp(next.copy(request=text),catalog))
    }
}
