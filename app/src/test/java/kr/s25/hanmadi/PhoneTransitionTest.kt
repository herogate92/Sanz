package kr.s25.hanmadi

import org.junit.Assert.*
import org.junit.Test

class PhoneTransitionTest {
    private val news="가장 최근 소식 요약해 줘"
    private val message="나에게 산책 가기 보내 줘"
    private fun row(label:String,id:Int,x:Int=0,y:Int=id*80) =
        PhoneItem("r.$id",label,"row",x,y,x+180,y+72,tap=true,description=label)
    private fun view(vararg nodes:PhoneItem)=PhoneScreen("local.example",71,nodes.toList())
    private val home=row("친구 탭",1).copy(selected=true)
    private val tab=row("채팅 탭 3개의 새로운 업데이트",2,220,80)
    private val sorted=row("전체 · 최신순",3)
    private val item=row("3분 전, 목공 수업 시작 시간 변경",4)
    private val returning=PhoneTransition(view(row("상세 보기",8)), PhoneCall.Back)

    @Test fun tabBadgeRequiresARealSiblingAndNeverConfirmsARecipient() {
        for (label in listOf("채팅 탭 3개의 새로운 업데이트","대화 탭 1개 알림","Chats tab, 5 new notifications")) {
            val target=tab.copy(label=label,description=label)
            val screen=view(home,target)
            val e=PhoneEvidence(message,screen)
            assertEquals(listOf(target),e.conversationTabs)
            assertTrue(e.permit(PhoneCall.Tap(target)))
            assertFalse(e.permit(PhoneCall.Tap(home)))
            assertFalse(e.destinationKnown)
            assertNull(e.selection(target).subject)
            assertTrue(returning.ready(e,null))
            val menu=PhoneTurn(PhoneTask(LauncherApp("대화",screen.pkg,"A"),message),screen,emptyList(),PhoneHistory(),null,false,"",emptySet())
            assertEquals(PhoneCall.Tap(target),menu.quickChoice("1"))
        }
        val orphan=PhoneEvidence(message,view(tab))
        assertFalse(orphan.permit(PhoneCall.Tap(tab)))
        for (label in listOf("채팅 탭 2개의 새로운 업데이트, 지수","채팅 탭 2개 송금","채팅 탭에서 봐","친구, 채팅 탭 1개 알림")){
            val fake=tab.copy(label=label,description=label)
            assertFalse(PhoneEvidence(message,view(home,fake)).permit(PhoneCall.Tap(fake)))
        }
        assertFalse(PhoneEvidence(message,view(home,tab).copy(redacted=true)).permit(PhoneCall.Tap(tab)))
    }
    @Test fun selectedTabMayLoseClickabilityButAPassiveCaptionIsNotATab() {
        val selected=home.copy(tap=false)
        val proof=PhoneEvidence(message,view(selected,tab))
        assertEquals(listOf(tab),proof.conversationTabs)
        assertTrue(proof.permit(PhoneCall.Tap(tab)))
        val caption=selected.copy(label="읽은 글",description="읽은 글")
        assertTrue(PhoneEvidence(message,view(caption,tab)).conversationTabs.isEmpty())
        assertTrue(PhoneEvidence(message,view(selected.copy(selected=false),tab)).conversationTabs.isEmpty())
        assertTrue(PhoneEvidence(message,view(selected,tab.copy(top=510,bottom=550))).conversationTabs.isEmpty())
    }
    @Test fun noShortcutsOnPartialOrUnchangedWindows() {
        val original=view(sorted,item)
        val follow=PhoneTransition(original,PhoneCall.Tap(item))
        assertTrue(returning.ready(PhoneEvidence(news,original),null))
        assertFalse(returning.ready(PhoneEvidence(news,view(sorted)),null))
        assertFalse(follow.ready(PhoneEvidence(news,original),null))
        val refresh=view(sorted,row("4분 전, 목공 수업 시작 시간 변경",4))
        assertFalse(follow.ready(PhoneEvidence(news,refresh),null))
        val proof=PhoneEvidence(news,original)
        val label=row("목공 수업 시작 시간 변경",1).copy(tap=false)
        val detail=PhoneEvidence(news,view(label),proof.selection(item))
        assertTrue(detail.article)
        assertFalse(follow.ready(detail,null))
        assertTrue(follow.ready(detail,DetailPage(label.label,listOf("내용"))))
        assertFalse(PhoneTransition(original,PhoneCall.Send(item)).ready(detail,DetailPage(label.label,listOf("내용"))))
    }
    @Test fun earlyNavigationNeverEnablesWritesOrMarketActions() {
        val view=view(row("앨범",1))
        assertTrue(returning.ready(PhoneEvidence("앨범 열어 줘",view),null))
        assertFalse(returning.ready(PhoneEvidence("앨범 설치해 줘",view),null))
        assertFalse(returning.ready(PhoneEvidence("앨범을 친구에게 보내 줘",view),null))
        assertFalse(returning.ready(PhoneEvidence("앨범 열어 줘",view.copy(redacted=true)),null))
        assertFalse(returning.ready(PhoneEvidence("다른 메뉴",view),null))
    }
}
