package kr.s25.hanmadi

import org.junit.Assert.*
import org.junit.Test

class TabNavigationTest {
    private val app=LauncherApp("전시관","org.test.gallery","A")
    private val task=PhoneTask(app,"전시관 앱에서 작품 목록을 열어 줘")
    private val active=PhoneItem("r.1","추천","a",0,550,90,605,tap=true,selected=true)
    private val other=PhoneItem("r.2","작품","b",100,550,190,605,tap=true)
    private val item=PhoneItem("r.3","작품 목록","c",200,550,290,605,tap=true)
    private val screen=PhoneScreen(app.pkg,3,listOf(active,other,item))
    private val done=screen.copy(items=listOf(active.copy(selected=false),other,item.copy(selected=true)))
    private val tab=checkNotNull(TabNavigation.from(task))

    private fun turn(current:PhoneScreen=screen,market:Boolean=false,history:PhoneHistory=PhoneHistory(),
                     correction:String="",rejected:Set<PhoneCall> = emptySet()) =
        PhoneTurn(task,current,emptyList(),history,null,market,correction,rejected)

    @Test fun tabDecisionCannotBeReinterpretedAsAnIndexInAnotherMenu() {
        val menu=turn()
        val prompt=checkNotNull(menu.tabPrompt())
        assertTrue(prompt.contains("1. Tap tab 작품 목록"))
        assertTrue(prompt.contains("2. Wait"))
        assertFalse(prompt.contains("추천"))
        assertEquals(PhoneCall.Tap(item),menu.tabChoice("1"))
        assertEquals(PhoneCall.Tap(item),menu.quickChoice("3"))
        for (guess in listOf("2","3","0","1.","01","1 2","TAP 1","4")) assertNull(menu.tabChoice(guess))
        val reordered=turn(screen.copy(items=screen.items.reversed()))
        assertEquals(PhoneCall.Tap(item),reordered.tabChoice("1"))
        assertNull(reordered.quickChoice("3"))
        assertEquals(PhoneCall.Tap(other),menu.choose("2"))
    }

    @Test fun noSpecialMenuForRetriesStoreOrPreviouslyIssuedAction() {
        val past=PhoneHistory()
        assertTrue(past.fresh(screen,PhoneCall.Tap(item)))
        for (menu in listOf(turn(market=true), turn(history=past), turn(correction="retry"),
                turn(rejected=setOf(PhoneCall.Tap(item))),turn(done))) {
            assertNull(menu.tabPrompt())
            assertNull(menu.tabChoice("1"))
            assertNull(menu.quickChoice("3"))
        }
    }

    @Test fun noSpeedupForAmbiguousOrUnsafeControls() {
        val duplicate=item.copy(path="r.9",left=350,right=440)
        for (bad in listOf(screen.copy(redacted=true),screen.copy(items=screen.items+duplicate),
                screen.copy(items=listOf(item)),screen.copy(items=listOf(active.copy(top=30,bottom=70),item)),
                screen.copy(items=listOf(active,other.copy(selected=true),item)),
                screen.copy(items=screen.items+other.copy(edit=true)))) assertNull(tab.target(bad))
        for (bad in listOf(item.copy(checkable=true),item.copy(selected=true),item.copy(scroll=true),
                item.copy(description="저장"),item.copy(resource="pay_confirm"),item.copy(label="작품 목록 저장"),
                item.copy(resource="permission"),item.copy(tap=false)))
            assertNull(tab.target(screen.copy(items=listOf(active,bad))))
        for (text in listOf("작품 목록을 보내 줘","작품 목록을 설치해 줘","결제를 열어 줘","삭제를 열어 줘",
            "권한을 열어줘","공유를 열어줘","작품 목록 폴더 열어 줘","작품 목록 열지 마","작품 목록을 열어 줘?"))
            assertNull(text,TabNavigation.from(task.copy(request=text)))
    }

    @Test fun evenMatchingEarlyFramesMustWaitForLaunchAnimation() {
        val p=PhonePace(1000,1820,true,tab)
        p.signal(1020)
        assertFalse(p.stable(screen,1149))
        assertFalse(p.stable(screen,1150))
        assertFalse(p.stable(screen,1239))
        assertFalse(p.stable(screen,1240))
        assertEquals(1500L,p.next)
        for (changed in listOf(null,screen.copy(window=5),screen.copy(redacted=true),done,
            screen.copy(items=listOf(active,other,item.copy(top=540))))) {
            val fallback=PhonePace(1000,1820,true,tab)
            fallback.signal(1050)
            assertFalse(fallback.stable(screen,1150))
            assertFalse(fallback.stable(changed,1240))
            assertEquals(1500L,fallback.next)
            assertFalse(fallback.stable(screen,1500))
            assertTrue(fallback.stable(screen,1630))
        }
    }

    @Test fun geometryMayTriggerANewDecisionButNotChangeTabIdentity() {
        val moved=screen.copy(items=listOf(active.copy(top=570),other,item.copy(top=570)))
        assertTrue(tab.reflowed(screen,moved))
        assertFalse(tab.reflowed(screen,screen))
        assertFalse(tab.reflowed(screen,moved.copy(window=100)))
        assertFalse(tab.reflowed(screen,moved.copy(redacted=true)))
        assertFalse(tab.reflowed(screen,moved.copy(items=listOf(active,other,item.copy(top=570,path="r.d")))))
        assertFalse(tab.reflowed(screen,moved.copy(items=listOf(active.copy(label="다른 곳"),other,item.copy(top=570)))))
        assertFalse(tab.reflowed(screen,done))
    }

    @Test fun earlyCompletionNeedsTheNewSelectionAndTwoMatchingReads() {
        val p=PhonePace(1000,2200,false,tab)
        p.signal(1010)
        assertFalse(p.stable(done,1090))
        assertFalse(p.stable(done,1179))
        assertTrue(p.stable(done,1180))
        assertTrue(PhoneTransition(screen,PhoneCall.Tap(item)).ready(PhoneEvidence(task.request,done),null))
        for (otherScreen in listOf(screen,done.copy(redacted=true),done.copy(items=listOf(item.copy(checkable=true,selected=true))))) {
            val pending=PhonePace(1000,2200,false,tab)
            assertFalse(pending.stable(otherScreen,1090))
            assertEquals(1370L,pending.next)
        }
    }
}
