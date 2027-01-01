package kr.s25.hanmadi

import org.junit.Assert.*
import org.junit.Test

/** A control that holds an on/off state is never changed without the user's approval. */
class SwitchApprovalTest {
    private val app=LauncherApp("시계",Routes.clocks.first(),"ClockPackage")
    private val apps=AppCatalog(listOf(app))
    private val title=PhoneItem("r.0","알람","title",0,0,300,60)
    private val alarm=PhoneItem("r.1","오전 8:30 알람","switch",800,400,1000,480,tap=true,selected=true,checkable=true)
    private val button=PhoneItem("r.2","기록","button",0,600,300,680,tap=true)
    private fun screen(vararg items:PhoneItem) = PhoneScreen(app.pkg,7,listOf(title)+items)

    @Test fun everySwitchNeedsApprovalWhateverItsStateOrName() {
        for (request in listOf("시계 앱에서 알람 좀 열어 줘","시계 앱에서 오전 8:30 알람 꺼 줘")) for (node in listOf(alarm,
            alarm.copy(selected=false),alarm.copy(label="기록"),alarm.copy(label="Wi-Fi"))) {
            val page=screen(node,button)
            val proof=PhoneEvidence(request,page)
            assertTrue("$request $node",proof.review(node))
            // The user can still ask for it. Approval replaces the silent tap, not the option.
            assertTrue(proof.permit(PhoneCall.Tap(node)))
            assertFalse(proof.review(button))
        }
    }

    @Test fun aRowThatOnlyContainsASwitchCountsAsOne() {
        for (on in listOf(true,false)) {
            val row=button.copy(label="Wi-Fi",toggle=on)
            assertTrue(PhoneEvidence("설정에서 와이파이 켜 줘",screen(row)).review(row))
            assertTrue(PhoneTools.toggleNotice(row).contains(if (on) "켜짐" else "꺼짐"))
            // Its new state is a visible result, so the same row isn't reported as unchanged.
            assertNotEquals(screen(row).signature,screen(row.copy(toggle=!on)).signature)
        }
        assertEquals(screen(button).signature,screen(button.copy()).signature)
    }

    @Test fun automaticApprovalNeverCoversASwitch() {
        val all=TaskPermissions(true,TaskGrant.entries.toSet())
        for ((word,request) in listOf("저장" to "시계 앱에서 저장해 줘","다운로드" to "시계 앱에서 다운로드해 줘")) {
            fun allowed(node:PhoneItem):Boolean {
                val page=screen(node)
                return EffectApproval.allows(all,PhoneTask(app,request),page,PhoneCall.Tap(node),PhoneEvidence(request,page),null,apps)
            }
            assertTrue(word,allowed(button.copy(label=word)))
            for (node in listOf(alarm.copy(label=word),button.copy(label=word,toggle=false),button.copy(label=word,toggle=true)))
                assertFalse("$node",allowed(node))
        }
    }

    @Test fun aListEntryWithASwitchIsNotPlainContent() {
        // A dated list entry may skip review for words in its headline, but not when it holds a switch.
        val request="뉴스 앱에서 최신 기사 열어 줘"
        fun entry(i:Int) = PhoneItem("r.$i","확인된 새 소식을 전하는 기사 $i ${i}분 전","row",0,i*200,900,i*200+180,tap=true,
            description="확인된 새 소식을 전하는 기사 $i, ${i}분 전",fields=listOf("확인된 새 소식을 전하는 기사 $i","${i}분 전"))
        val rows=(1..3).map(::entry)
        val page=PhoneScreen("example.news",1,rows)
        assertFalse(PhoneEvidence(request,page).candidates.isEmpty())
        for (row in PhoneEvidence(request,page).candidates) assertFalse(PhoneEvidence(request,page).review(row))
        val marked=page.copy(items=rows.map { it.copy(toggle=false) })
        for (row in marked.items) assertTrue(PhoneEvidence(request,marked).review(row))
    }

    @Test fun aFolderRowWithACheckBoxIsOfferedWithApproval() {
        val request="왼쪽 탐색 메뉴를 열고 Images 폴더로 이동해 줘"
        val row=button.copy(label="Images",toggle=false)
        val proof=PhoneEvidence(request,screen(row))
        assertTrue(proof.permit(PhoneCall.Tap(row)))
        assertTrue(proof.review(row))
    }

    @Test fun tabShortcutsSkipRowsWithASwitch() {
        val gallery=PhoneTask(LauncherApp("전시관","org.test.gallery","A"),"전시관 앱에서 작품 목록을 열어 줘")
        val tab=checkNotNull(TabNavigation.from(gallery))
        val active=PhoneItem("r.1","추천","a",0,550,90,605,tap=true,selected=true)
        val item=PhoneItem("r.3","작품 목록","c",200,550,290,605,tap=true)
        assertEquals(item,tab.target(PhoneScreen(gallery.app.pkg,3,listOf(active,item))))
        for (on in listOf(true,false))
            assertNull(tab.target(PhoneScreen(gallery.app.pkg,3,listOf(active,item.copy(toggle=on)))))
    }

    @Test fun theNoticeNamesTheControlAndItsState() {
        val notice=PhoneTools.toggleNotice(alarm)
        assertTrue(notice.contains("오전 8:30 알람"))
        assertTrue(notice.contains("켜짐"))
        assertTrue(PhoneTools.toggleNotice(alarm.copy(selected=false)).contains("꺼짐"))
        assertTrue(PhoneTools.toggleNotice(alarm.copy(label="",hint="",description="")).startsWith("이름을 확인할 수 없는"))
    }
}
