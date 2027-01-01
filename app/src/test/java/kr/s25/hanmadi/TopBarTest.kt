package kr.s25.hanmadi

import org.junit.Assert.*
import org.junit.Test

/** Which caption may name the recipient, and what a draft stays bound to after typing. */
class TopBarTest {
    private val chat=LauncherApp("카카오톡","com.kakao.talk","Chat")
    private val apps=AppCatalog(listOf(chat))
    private val ask="카톡에서 민수에게 안녕 보내 줘"
    private val back=PhoneItem("r.0.0","뒤로","",0,0,90,96,tap=true)
    private val name=PhoneItem("r.0.1","민수","",110,18,300,78,written=true)
    private val sender=PhoneItem("r.1.0","민수","nickname",40,230,200,280,written=true)
    private val text=PhoneItem("r.1.1","저녁 먹었어","bubble",40,290,400,350,written=true)
    private val edit=PhoneItem("r.2.0","","editor",110,900,700,1000,edit=true)
    private val send=PhoneItem("r.2.1","보내기","send",820,900,980,1000,tap=true)
    private fun page(vararg items:PhoneItem)=PhoneScreen(chat.pkg,3,items.toList()+edit+send)
    private fun typed(s:PhoneScreen)=s.copy(items=s.items.map { if(it.edit) it.copy(value="안녕") else it })
    private fun automatic(s:PhoneScreen,goal:String=ask,button:PhoneItem=send):Boolean {
        val task=PhoneTask(chat,goal); val after=typed(s); val all=TaskPermissions(true,setOf(TaskGrant.INPUT,TaskGrant.SEND))
        val input=EffectApproval.allows(all,task,s,PhoneCall.Type(edit,"안녕"),PhoneEvidence(goal,s),null,apps)
        val delivery=EffectApproval.allows(all,task,after.copy(items=after.items.map { if(it==send) button else it }),PhoneCall.Send(button),
            PhoneEvidence(goal,after.copy(items=after.items.map { if(it==send) button else it })),PhoneDraft(s,edit,"안녕"),apps)
        assertEquals("typing and sending agree",input || button!=send,delivery || button!=send)
        return delivery
    }

    @Test fun ordinaryTopBars() {
        val search=PhoneItem("r.0.2","검색","action_search",800,0,890,96,tap=true)
        val more=PhoneItem("r.0.3","더보기","",900,0,990,96,tap=true)
        for (bar in listOf(listOf(back,name),listOf(back,name,search,more),listOf(back,name.copy(tap=true),more),
            listOf(back.copy(resource="btn_back"),name.copy(resource="tv_title")),listOf(back.copy(label="",resource="iv_back"),name),
            listOf(back,name.copy(path="r.0.1.0")),listOf(back,name.copy(top=120,bottom=158))))
            assertTrue(bar.toString(),automatic(page(*bar.toTypedArray(),sender.copy(top=260,bottom=300),text)))
        assertTrue(automatic(page(back,name.copy(label="김민수 팀장"),text),"카톡에서 김 민수팀장에게 안녕 보내 줘"))
    }
    @Test fun aSenderNeverBecomesTheTitle() {
        for (id in listOf("title","heading","nickname","")) {
            assertFalse(id,automatic(page(back,sender.copy(resource=id),text)))
            assertFalse(id,automatic(page(sender.copy(resource=id),text)))
            // The list slides behind a bar that has no readable title.
            assertFalse(id,automatic(page(back,sender.copy(resource=id,top=64,bottom=108),text)))
        }
    }
    @Test fun barsThatAndroidFlattens() {
        // Read on a virtual phone: a plain layout group around the bar is not in the accessibility tree.
        fun flat(vararg bar:PhoneItem,rows:List<PhoneItem> =listOf(sender.copy(path="r.5.0"),text.copy(path="r.5.1")),low:PhoneItem=edit.copy(path="r.6")):Boolean {
            val s=PhoneScreen(chat.pkg,3,bar.toList()+rows+low+send.copy(path="r.7"))
            val task=PhoneTask(chat,ask); val all=TaskPermissions(true,setOf(TaskGrant.INPUT,TaskGrant.SEND))
            return EffectApproval.allows(all,task,s,PhoneCall.Type(low,"안녕"),PhoneEvidence(ask,s),null,apps)
        }
        val b=back.copy(path="r.0"); val n=name.copy(path="r.1")
        assertTrue(flat(b,n)); assertTrue(flat(b,n.copy(tap=true)))
        assertFalse("no readable title",flat(b)); assertFalse("no bar at all",flat())
        assertFalse("another room",flat(b,n.copy(label="가족방")))
        assertFalse("two names",flat(b,n,n.copy(path="r.2",label="3",left=420,right=450)))
        assertFalse("a row under the bar",flat(b,rows=listOf(sender.copy(path="r.5.0",left=110,top=64,bottom=108))))
        // A page that scrolls as a whole can slide its rows behind the bar.
        val page=PhoneItem("r.9","","",0,0,1080,2000,scroll=true)
        assertFalse(flat(page,b.copy(path="r.9.0"),n.copy(path="r.9.4.0"),low=edit.copy(path="r.9.6")))
    }
    @Test fun anotherNameInTheBarAsks() {
        for (other in listOf("가족방","메뉴","통화","4")) for (tap in listOf(true,false)) {
            val room=name.copy(path="r.0.5",label=other,tap=tap,resource="",left=420,right=520)
            assertFalse(other,automatic(page(back,name,room)))
            assertFalse(other,automatic(page(back,room,sender,text)))
        }
    }
    @Test fun aSeparateSwitchNeverGetsAutomaticDelivery() {
        assertFalse(automatic(page(back,name),button=send.copy(innerSwitch=true)))
        // Opening a row beside its own star is still plain navigation.
        val row=PhoneItem("r.1","오늘의 소식","row",0,200,900,300,tap=true,innerSwitch=true)
        assertFalse(PhoneEvidence("소식 열어 줘",PhoneScreen(chat.pkg,3,listOf(row))).review(row))
    }

    private fun kept(a:PhoneScreen,b:PhoneScreen)=PhoneDraft(a,edit,"안녕").matches(typed(b))
    @Test fun typingMayChangeOtherButtons() {
        val undo=PhoneItem("r.0.4","실행취소","undo",700,0,790,96,tap=true)
        val note=name.copy(label="새 메모",resource="note_header")
        assertTrue(kept(page(back,note),page(back,note,undo)))
        assertTrue(kept(page(note),page(note,undo)))
        assertTrue(kept(page(back,name),PhoneScreen(chat.pkg,3,listOf(back.copy(path="r.1.0"),name.copy(path="r.1.1"),edit.copy(path="r.5.0"),send))))
        // No id, so only the same place can prove that it is the same editor.
        val plain=edit.copy(resource="")
        assertFalse(PhoneDraft(PhoneScreen(chat.pkg,3,listOf(back,name,plain)),plain,"안녕")
            .matches(PhoneScreen(chat.pkg,3,listOf(back,name,plain.copy(path="r.5.0",value="안녕")))))
    }
    @Test fun anotherRoomNeverKeepsTheDraft() {
        for (title in listOf(name,name.copy(tap=true),name.copy(resource="room_title"))) {
            val a=page(back,title,sender,text)
            assertTrue(kept(a,a))
            assertFalse(kept(a,page(back,title.copy(label="가족방"),sender,text)))
            assertFalse(kept(a,page(back,sender,text)))
        }
        val room=name.copy(tap=true)
        assertTrue(kept(page(room,sender,text),page(room,sender,text)))
        assertFalse(kept(page(room,sender,text),page(room.copy(label="가족방"),sender,text)))
    }
    @Test fun aLikelyOwnChatIsNeitherLeftNorAutomatic() {
        val goal="카톡에서 나에게 안녕 보내 줘"
        val s=page(back,name.copy(label="나와의 채팅"),name.copy(path="r.0.6",label="1",left=420,right=450))
        val proof=PhoneEvidence(goal,s)
        assertFalse(proof.destinationKnown); assertTrue(proof.ownChat); assertTrue(proof.permit(PhoneCall.Type(edit,"안녕")))
        assertFalse(automatic(s,goal)); assertTrue(automatic(page(back,name.copy(label="나와의 채팅")),goal))
        assertFalse("Go back to the list" in PhoneTurn(PhoneTask(chat,goal),s,emptyList(),PhoneHistory(),null,false,"",emptySet(),proof).prompt())
    }
}
