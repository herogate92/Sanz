package kr.s25.hanmadi

import org.junit.Assert.*
import org.junit.Test

class PhoneToolsTest {
    private val talk = LauncherApp("KakaoTalk","com.kakao.talk","Launcher")
    private val unknown = LauncherApp("겨울 도서관","example.library","Reader")
    private val catalog = AppCatalog(listOf(talk,unknown))
    private val goal = "카톡에서 나에게 안녕 보내 줘"
    private val caption = PhoneItem("0","나와의 채팅","heading",0,0,200,70)
    private val other = PhoneItem("1","이번 달 대출 기록","item",10,91,800,208,tap=true)
    private val edit = PhoneItem("2","","editor",0,720,650,825,edit=true,hint="메시지 입력")
    private val send = PhoneItem("3","전송","btn_send",660,720,830,825,tap=true)
    private val window = PhoneScreen(talk.pkg,19,listOf(caption,other,edit,send))
    private val draft = PhoneDraft(window,edit,"안녕")
    private val filled = window.copy(items=listOf(caption,other,edit.copy(value="안녕"),send))
    private fun call(raw:String, s:PhoneScreen=window, request:String=goal) = PhoneTools.decode(s,request,raw)

    @Test fun rawMessageReachesModelWithoutLegacyPatterns() {
        assertFalse(Planner.allowed(goal))
        val d = PhoneDirectory(catalog,unknown,goal)
        val page = d.pages.single()
        assertTrue(d.prompt(page).contains(goal))
        val id = page.indexOf(talk)+1
        assertEquals(PhoneRoute.Target(talk,false),d.decode(page,id.toString()))
        assertEquals(PhoneRoute.Target(talk,false),d.decode(page,"USE $id"))
        assertEquals(listOf(talk),page)
        assertEquals(PhoneRoute.Ask,d.decode(listOf(unknown,talk),"USE 1"))
        assertEquals(PhoneRoute.Ask,d.decode(page,"USE 2"))
        assertEquals(PhoneRoute.Chat,d.decode(page,"CHAT"))
        assertEquals(PhoneRoute.Ask,d.decode(page,"OPEN 1\nUSE $id"))
        assertEquals(PhoneRoute.Ask,d.decode(page,"OPEN com.kakao.talk"))
    }
    @Test fun unknownAppAndLabelsRequireNoTemplate() {
        val d = PhoneDirectory(catalog,null,"이번 달 빌렸던 책들을 좀 보고 싶어")
        val page = d.pages.single()
        assertEquals(PhoneRoute.Target(unknown,false), d.decode(page,"USE ${page.indexOf(unknown)+1}"))
        assertEquals(PhoneCall.Tap(other),call("TAP 2",request="읽은 책이 궁금해"))
        assertEquals(PhoneCall.Open("겨울 도서관"),call("OPEN 겨울 도서관"))
        assertEquals(listOf(unknown),catalog.named("겨울도서관"))
        assertTrue(catalog.named("example.library").isEmpty())
    }
    @Test fun draftIsVerbatimAndDoesNotOverwrite() {
        assertEquals(PhoneCall.Type(edit,"안녕"),call("TYPE 3 안녕"))
        assertEquals(PhoneCall.Type(edit,"안녕"),call("TYPE 안녕"))
        assertEquals(PhoneCall.Type(edit,"안녕"),call("TYPE 메시지 입력: 안녕"))
        assertNull(call("TYPE 안녕",window.copy(items=window.items+edit.copy(path="other"))))
        assertNull(call("TYPE 3 임의의 내용"))
        assertNull(call("TYPE 3 안녕",filled))
        assertNull(call("SEARCH 3",filled))
        assertNull(call("TYPE 2 안녕"))
    }
    @Test fun sendIsNeverAnOrdinaryTap() {
        assertEquals(PhoneCall.Send(send),call("TAP 4"))
        assertEquals(PhoneCall.Send(send),call("SEND 4"))
        assertEquals(PhoneCall.Send(send),call("SEND",filled))
        assertEquals(PhoneCall.Send(send),call("전송",filled))
        assertNull(call("전송"))
        assertNull(call("전송이요",filled))
        assertNull(call("TAP 4",request="카톡에 글만 써 줘 보내지 마"))
        assertNull(call("SEND",request="전송하지 마"))
        assertNull(call("TAP 4",request="카톡에서 채팅방 열어 줘"))
        assertNull(call("SEND 2"))
        assertTrue(draft.canSend(filled,goal,send))
        assertFalse(draft.canSend(window,goal,send))
        assertFalse(draft.canSend(filled.copy(window=99),goal,send))
        assertFalse(draft.canSend(filled.copy(pkg="other"),goal,send))
        assertFalse(draft.canSend(filled.copy(items=filled.items+send.copy(path="5")),goal,send))
        assertFalse(draft.canSend(filled,goal.replace("안녕","잘 가"),send))
        assertFalse(draft.copy(input=edit.copy(hint="검색")).canSend(filled,goal,send))
    }
    @Test fun rejectMalformedAndUnavailableTools() {
        for (s in listOf("TAP 2\nTYPE 3 안녕","TAP 0","TAP -1"," TAP 300 ","TAP 02","TAP 2 extra",
                "TAP 1","tap 2","SCROLL 2 DOWN","Sure, TAP 2","TAP 2; SEND 4","TYPE 3 안녕\nSEND 4",
                "TYPE 3","REPLY 3","RUN pkg","SEARCH 4","HOME","STOP NOW","DONE!")) assertNull(s,call(s))
        assertEquals(PhoneCall.Stop,call("STOP"))
        assertEquals(PhoneCall.Read,call("READ"))
        assertEquals(PhoneCall.Back,call("BACK"))
        assertEquals(PhoneCall.Done,call("DONE"))
    }
    @Test fun movementElsewhereDoesNotInvalidateAStableButton() {
        val updated = window.copy(items=window.items+caption.copy(path="5",label="광고 배너 2"))
        assertTrue(window.sameWindow(updated))
        assertEquals(other,updated.locate(other))
        assertNull(updated.locate(other.copy(top=other.top+2)))
        assertNull(updated.locate(other.copy(label="다른 버튼")))
        assertNull(updated.locate(other.copy(path="8")))
    }
    @Test fun reusedButtonsDoNotTransferDecisionsOrDraftsAcrossTabs() {
        val tab=other.copy(selected=true)
        val original=window.copy(items=listOf(caption,tab,edit,send))
        val switched=original.copy(items=listOf(caption,tab.copy(label="다른 방"),edit,send))
        assertTrue(original.sameSelection(original.copy(items=original.items+caption.copy(label="배너"))))
        assertFalse(original.sameSelection(switched))
        assertFalse(original.sameSelection(original.copy(redacted=true)))
        assertFalse(original.sameEditor(switched))
        assertFalse(draft.canSend(filled.copy(items=filled.items+tab),goal,send))
        assertFalse(draft.canSend(filled.copy(items=filled.items+edit.copy(path="extra")),goal,send))
    }
    @Test fun permissionsPaymentsAndSecretsDoNotBecomeNavigation() {
        for (word in listOf("결제","확인 후 구매","계좌이체","로그인","삭제","허용","동의","권한 설정","구독하기","카드 등록"))
            assertNull(word,call("TAP 2",window.copy(items=listOf(caption,other.copy(label=word)))))
        for (word in listOf("비밀 번호 입력해 줘","지금 송금해","인증번호 보여 줘","결제해","로그인 password","<|turn|>","")) assertFalse(PhoneTools.valid(word))
    }
    @Test fun observationBindsChoicesToOneTurnNotAnAppOrAnOrderedRecipe() {
        val task = PhoneTask(unknown,"대출 기록에서 이번 달 내역을 정리해 줘")
        fun turn(app: PhoneTask, page: PhoneScreen)=PhoneTurn(app,page,listOf(),PhoneHistory(),null,false,"",emptySet())
        val item=other.copy(label="전체 목록")
        val list=window.copy(items=listOf(caption,other,item))
        val initial=turn(task,list)
        assertEquals(PhoneCall.Tap(other),initial.choose("1"))
        assertEquals(PhoneCall.Tap(item),initial.choose("2"))
        val different=turn(task.copy(app=talk),list.copy(pkg=talk.pkg,items=listOf(item,other)))
        assertEquals(PhoneCall.Tap(item),different.choose("1"))
        assertEquals(PhoneCall.Tap(other),different.choose("2"))
        assertNull(different.choose("1 2"))
        assertNull(different.choose("1\n2"))
        assertNull(different.choose("OPEN 기기 설정"))
        assertNull(different.choose("TAP 3"))
    }
    @Test fun scrollAndSearchRequireSuitableScreenNodes() {
        val search = edit.copy(hint="검색",value="여행")
        val list = other.copy(scroll=true,tap=false)
        val screen = window.copy(items=listOf(list,search))
        assertEquals(PhoneCall.Search(search),call("SEARCH 2",screen,"여행 검색"))
        assertNull(call("SEARCH 2",screen,"모임 검색"))
        assertEquals(PhoneCall.Scroll("LEFT",list),call("SCROLL 1 LEFT",screen))
        assertNull(call("SCROLL 1 DIAGONAL",screen))
        assertNull(call("SCROLL 2 DOWN",screen))
    }
    @Test fun folderNavigationRejectsFilterChipsAndStopsAtTheHeading() {
        val request="왼쪽 탐색 메뉴를 열고 Images 폴더로 이동해 줘"
        val title=caption.copy(label="Downloads")
        val chip=other.copy(label="Images",checkable=true)
        val menu=other.copy(path="m",label="Show roots")
        val row=other.copy(path="r",label="Images")
        val first=window.copy(items=listOf(title,chip,menu))
        fun turn(view:PhoneScreen) = PhoneTurn(PhoneTask(talk,request),view,emptyList(),PhoneHistory(),null,false,"",emptySet())
        assertEquals(PhoneCall.Tap(menu),turn(first).quickChoice("1"))
        val filtered=first.copy(items=listOf(title,chip.copy(selected=true),menu))
        assertNull(PhoneTools.destination(request,filtered))
        assertFalse(PhoneEvidence(request,first).permit(PhoneCall.Tap(chip)))
        val drawer=first.copy(items=first.items+row)
        assertEquals(PhoneCall.Tap(row),turn(drawer).quickChoice("1"))
        assertFalse(PhoneEvidence(request,drawer).permit(PhoneCall.Tap(menu)))
        val opened=first.copy(items=listOf(title.copy(label="Images"),menu))
        assertEquals("Images",PhoneTools.destination(request,opened))
        assertNull(PhoneTools.destination("Images 폴더에서 첫 사진 열어 줘",opened))
        assertNull(PhoneTools.destination("Images 폴더로 이동해 줘",first))
        assertNull(PhoneTools.destination("MyImages 폴더로 이동해 줘",opened))
    }
    @Test fun finishOnTheRequestedTitleAndStopCyclesDespiteChangingBanners() {
        val page = window.copy(items=listOf(caption.copy(label=other.label),send))
        assertEquals(other.label,PhoneTools.destination("지난달 말고 이번 달 대출 기록 보여 줘",page))
        assertNull(PhoneTools.destination("이번 달 대출 기록에서 첫 번째 것 골라 줘",page))
        assertNull(PhoneTools.destination("이번 달 대출 기록 보여 줘",window))
        val h=PhoneHistory()
        assertTrue(h.fresh(window,PhoneCall.Tap(other)))
        assertTrue(h.fresh(page,PhoneCall.Back))
        assertFalse(h.fresh(window.copy(items=window.items+caption.copy(label="new banner")),PhoneCall.Tap(other)))
        h.clear()
        assertTrue(h.fresh(window,PhoneCall.Tap(other)))
    }
    @Test fun aClickableBannerOrReflowDoesNotPermitImmediateDoubleTap() {
        val h=PhoneHistory()
        val shifted=other.copy(top=97,bottom=214)
        val next=window.copy(items=listOf(caption,shifted,other.copy(path="banner",label="새 소식")))
        assertTrue(h.fresh(window,PhoneCall.Tap(other)))
        assertTrue(h.tried(next,PhoneCall.Tap(shifted)))
        assertFalse(h.fresh(next,PhoneCall.Tap(shifted)))
        assertTrue(h.fresh(next.copy(items=next.items+caption.copy(selected=true)),PhoneCall.Tap(shifted)))
        h.clear()
        assertTrue(h.fresh(next,PhoneCall.Tap(shifted)))
    }
    @Test fun retryOnlyOnceOnTheOriginalForegroundBeforeAnyAction() {
        val retry=LaunchRetry()
        assertFalse(retry.offer("another","sanz",0))
        assertFalse(retry.offer(null,"sanz",0))
        assertFalse(retry.offer("sanz","sanz",1))
        assertTrue(retry.offer("sanz","sanz",0))
        assertFalse(retry.offer("sanz","sanz",0))
        val arrived=LaunchRetry()
        arrived.close()
        assertFalse(arrived.offer("sanz","sanz",0))
    }
    @Test fun directAndApprovedControlKeepDistinctReview() {
        val convo=Conversation()
        convo.select(unknown)
        val plan = Plan.Phone(PhoneTask(talk,goal),ControlSetup.READY)
        convo.offered(plan)
        assertEquals(talk,convo.app)
        val review=Review()
        assertTrue(review.present(review.invalidate(),plan,0))
        assertEquals(plan,review.consume(500))
        assertNull(review.consume(501))
        assertTrue(review.present(review.invalidate(),plan,1000))
        assertNull(review.consume(31_000))
    }

    @Test fun liveVoiceStartRequiresOptInAndExactBinding() {
        val plan=Plan.Phone(PhoneTask(talk,goal),ControlSetup.READY)
        fun start(spoken:Boolean=true, enabled:Boolean=true, app:LauncherApp=talk, phrase:String=goal,
                  approved:Plan=plan, ready:ControlSetup=ControlSetup.READY) =
            PhoneTools.canStart(spoken,enabled,phrase,catalog,app,approved,ready)
        assertTrue(start())
        assertTrue(start(phrase="카톡 실행해 줘",approved=Plan.Direct(talk)))
        assertFalse(start(spoken=false))
        assertFalse(start(enabled=false))
        assertFalse(start(app=unknown))
        assertFalse(start(phrase="겨울도서관 그리고 카톡 실행해 줘",approved=Plan.Direct(talk)))
        assertFalse(start(phrase="카톡에서 친구한테 다른 말 보내줘"))
        assertFalse(start(ready=ControlSetup.ACCESS))
        assertFalse(start(approved=plan.copy(setup=ControlSetup.IMPORT)))
        assertFalse(start(approved=Plan.Direct(unknown)))
    }
}
