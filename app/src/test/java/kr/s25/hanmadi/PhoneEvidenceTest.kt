package kr.s25.hanmadi

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime

class PhoneEvidenceTest {
    private val goal = "가장 최근 글 요약해 줘"
    private val own = "나에게 연습 문구 보내 줘"
    private val heading = item("안내",5).copy(tap=false)
    private val editor = item("",300).copy(edit=true,tap=false,hint="메시지")
    private val send = item("전송",420)
    private val me = item("나, 별빛, 미리보기, 11시",85)
    private val peer = item("일반 대화, 나, 미리보기",190)
    private val sort = item("전체 · 최신순",120)
    private val report = "기록 보관소, 야간 관람 시간 연장"
    private fun item(label:String,y:Int) =
        PhoneItem("r.$y",label,"entry_$y",10,y,380,y+48,tap=true,description=label)
    private fun entry(time:String,y:Int,title:String=report,views:String="24",source:String="아침방송") =
        item("$source, $time, $title, $views",y).copy(fields=listOf(source,time,title,views))
    private fun screen(vararg rows:PhoneItem) = PhoneScreen("org.example.anything",10,rows.toList())
    private fun proof(vararg items:PhoneItem) = PhoneEvidence(goal,screen(*items))
    private fun detail(title:String) = screen(heading,heading.copy(label=title,top=100),editor)
    private fun turn(request:String,view:PhoneScreen) = PhoneTurn(
        PhoneTask(LauncherApp("도구",view.pkg,"Home"),request),view,emptyList(),PhoneHistory(),null,false,"",emptySet())

    @Test fun noCompletionWithoutSelectingMatchingContent() {
        val old = detail(report)
        val prev = turn(goal,old)
        assertNull(prev.choose("READ"))
        assertNull(prev.choose("DONE"))
        assertNotNull(prev.choose("BACK"))
        val fresh=entry("방금",170)
        val from=proof(sort,fresh).selection(fresh)
        assertTrue(PhoneEvidence(goal,old,from).permit(PhoneCall.Read))
        assertFalse(PhoneEvidence(goal,detail("오늘 관람권 안내"),from).permit(PhoneCall.Done))
        assertTrue(PhoneEvidence("현재 글을 요약해 줘",old).permit(PhoneCall.Read))
    }

    @Test fun timestampColumnIsNotPartOfTheHeadlineAndMissingDetailsCannotBackOut() {
        for (date in listOf("오늘 10시  ","오늘 오전 9시 30분 · ","어제 23:05, ")) {
            val row=item(date+"산책로 개방",170)
            val origin=proof(sort,row).selection(row)
            assertEquals("산책로 개방",origin.title)
            val opened=PhoneEvidence(goal,detail("산책로 개방"),origin)
            assertTrue(opened.permit(PhoneCall.Read))
            assertFalse(opened.permit(PhoneCall.Back))
            val changed=PhoneEvidence(goal,detail("다른 소식"),origin)
            assertFalse(changed.permit(PhoneCall.Back))
            assertFalse(changed.permit(PhoneCall.Read))
            assertFalse(changed.permit(PhoneCall.Tap(row)))
            assertTrue(changed.permit(PhoneCall.Wait))
        }
        val title=item("오늘 10시 공연 안내",170)
        assertEquals("10시 공연 안내",proof(sort,title).selection(title).title)
    }
    @Test fun timestampAndBodyDoNotProveThatAnOpenPageIsNewest() {
        val page=screen(heading.copy(label="2026. 12. 30. 02:48:27"),
            item("도서관 체험 교실 예약 기간을 안내합니다.",120).copy(tap=false),
            item("다음 주부터 예약할 수 있습니다.",180).copy(tap=false))
        val proof=PhoneEvidence(goal,page)
        assertTrue(proof.datedDetail)
        assertTrue(proof.structuredNavigation)
        assertFalse(proof.permit(PhoneCall.Read))
        assertFalse(proof.permit(PhoneCall.Gesture(250,350)))
        assertTrue(proof.permit(PhoneCall.Back))
        assertFalse(PhoneEvidence("현재 글 요약해 줘",page).structuredNavigation)
    }

    @Test fun newestIsResolvedInTheRequestedListNotFromPromotedContent() {
        val promo=entry("방금",10,"이번 주 인기 소식")
        val older=entry("1시간 전",190,"지난 행사 안내")
        val newest=entry("3분 전",285)
        val list=proof(promo,sort,older,newest)
        assertEquals(listOf(newest),list.candidates)
        assertFalse(list.permit(PhoneCall.Tap(older)))
        assertEquals(report,list.selection(newest).title)
        assertEquals(listOf(newest),proof(newest,older).candidates)
        assertEquals(listOf(newest),proof(sort,newest,entry("3분 전",365)).candidates)
        assertEquals(listOf(newest),proof(sort,entry("3분 전",365),newest).candidates)
        assertTrue(proof(promo,sort).candidates.isEmpty())
        assertFalse(PhoneEvidence("최신 버전을 설치해 줘",screen(promo)).latest)
    }

    @Test fun shortMenuKeepsRecipientAndRecencyChecks() {
        val prompt=turn(own,screen(heading,peer,me))
        assertEquals(PhoneCall.Tap(me),prompt.quickChoice("1"))
        for (text in listOf("미리보기","일반 대화","별빛")) assertFalse(prompt.quickPrompt().contains(text))
        val stranger=turn(own,screen(heading,editor,send))
        assertEquals(PhoneCall.Back,stranger.quickChoice("1"))
        assertNull(stranger.quickChoice("2"))
        val newest=entry("3분 전",285)
        val list=turn(goal,screen(sort,entry("1시간 전",170,"어제 행사 안내"),newest))
        assertEquals(PhoneCall.Tap(newest),list.quickChoice("1"))
        assertNull(list.quickChoice("2"))
        assertNull(list.quickChoice("READ"))
    }

    @Test fun changingCarouselDoesNotHideARequestedSectionOrDisplaceASortedList() {
        val command="가장 최근 전시 요약해 줘"
        val banner=item("이번 주 미술관 추천 작품",80)
        val active=item("일정",500).copy(selected=true,right=105)
        val section=item("전시",500).copy(left=110)
        val hub=screen(banner,active,section)
        val state=PhoneEvidence(command,hub)
        assertEquals(listOf(section),state.sections)
        assertFalse(state.permit(PhoneCall.Back))
        assertFalse(state.permit(PhoneCall.Tap(banner)))
        assertEquals(PhoneCall.Tap(section),turn(command,hub).quickChoice("1"))
        assertTrue(PhoneEvidence(command,screen(section,banner)).sections.isEmpty())
        val loading=PhoneEvidence(command,screen(entry("방금",30),sort,active,section))
        assertTrue(loading.chronological)
        assertFalse(loading.permit(PhoneCall.Back))
        assertFalse(loading.permit(PhoneCall.Tap(section)))
        assertTrue(loading.permit(PhoneCall.Wait))
    }

    @Test fun timeSignalsAcrossLanguages() {
        val now=LocalDateTime.of(2025,11,12,12,0)
        assertEquals(60L,PhoneEvidence.age("자료, 1분 전, 산책 계획"))
        assertEquals(7200L,PhoneEvidence.age("2 hours ago"))
        assertEquals(86400L,PhoneEvidence.age("어제 행사 안내"))
        assertEquals(0L,PhoneEvidence.age("오늘 도서관 소식"))
        assertEquals(0L,PhoneEvidence.age("방금 전"))
        assertEquals(300L,PhoneEvidence.age("2025. 11. 12. 11:55:00",now))
        assertNull(PhoneEvidence.age("2025. 13. 01.",now))
        assertNull(PhoneEvidence.age("최근 업데이트"))
    }

    @Test fun countersCanChangeButNotTheSubjectLocationOrRanking() {
        val proposed=PhoneCall.Tap(entry("1분 전",170))
        val next=entry("2분 전",170,views="2.4K")
        assertEquals(PhoneCall.Tap(next),proof(sort,next).currentTap(proposed))
        assertNull(proof(sort,next.copy(resource="reused")).currentTap(proposed))
        assertNull(proof(sort,next.copy(top=200)).currentTap(proposed))
        assertNull(proof(sort,entry("1분 전",170,"다른 지역으로 여행하는 방법")).currentTap(proposed))
        assertNull(proof(sort,next,entry("5초 전",230,"방금 공개된 새 글")).currentTap(proposed))
        assertNull(proof(sort,next.copy(resource="share_action")).currentTap(proposed))
    }

    @Test fun distinguishStructuredContentFromAnAction() {
        val post=entry("2분 전",140,source="Share Daily")
        assertTrue(PhoneTools.review(post))
        assertFalse(proof(sort,post).review(post))
        assertTrue(proof(sort,post).review(item("저장",300)))
        val command=post.copy(resource="share_button")
        assertTrue(proof(sort,command).review(command))
        val ambiguous=post.copy(fields=emptyList())
        assertTrue(proof(sort,ambiguous).review(ambiguous))
    }
    @Test fun selfIdentityIsBoundToRoleAndDestinationNotPreview() {
        val container=screen(heading,peer,me)
        val target=PhoneEvidence(own,container)
        assertTrue(target.permit(PhoneCall.Tap(me)))
        assertFalse(target.permit(PhoneCall.Tap(peer)))
        val selected=target.selection(me)
        val chat=screen(heading.copy(label="별빛"),editor,send)
        val action=PhoneCall.Type(editor,"연습 문구")
        assertTrue(PhoneEvidence(own,chat,selected).permit(action))
        assertFalse(PhoneEvidence(own,chat).permit(action))
        assertFalse(PhoneEvidence(own,screen(heading,editor,send),selected).permit(action))
        assertFalse(PhoneEvidence(own,screen(heading,editor,send),selected).permit(PhoneCall.Send(send)))
        assertFalse(PhoneEvidence("누나에게 안부 보내 줘",chat).self)
        val shortcut = item("나와의 채팅",42)
        val source=PhoneEvidence(own,screen(shortcut)).selection(shortcut)
        assertFalse(PhoneEvidence(own,chat,source).permit(action))
        assertTrue(PhoneEvidence(own,screen(heading.copy(label="나와의 채팅"),editor,send),source).permit(action))
    }

    @Test fun summariesKeepSeparateSourceFactsAndRejectFabricatedSelections() {
        val fresh = entry("방금 전",170)
        val origin = proof(sort,fresh).selection(fresh)
        val facts = listOf("첫 번째 실습에는 학생 30명이 참여했다.",
            "다음 주에는 성인 대상 행사를 열 계획이다.", "신청 마감일은 이번 주 금요일이다.")
        val rows = facts.mapIndexed { i,text -> item(text,180+i*45).copy(tap=false) }
        val view=detail(report).copy(items=detail(report).items+rows+item("이 버튼은 원문 자료가 아닙니다",440))
        val page=PhoneEvidence(goal,view,origin).summaryPage()!!
        assertEquals(facts,page.sentences)
        val answer=ScreenReading.excerpts(page,"3, 1")!!
        assertTrue(answer.endsWith("• "+facts[0]+"\n• "+facts[2]))
        assertFalse(answer.contains(facts[1]))
        assertNull(ScreenReading.excerpts(page,"1, 8"))
        assertNull(ScreenReading.excerpts(page,"따라서 50명이다."))
        assertNull(PhoneEvidence(goal,view.copy(redacted=true),origin).summaryPage())
        assertNull(PhoneEvidence(goal,detail(report),origin).summaryPage())
    }

    @Test fun shortRestrictionsRemainVerbatimEvenWhenTheRankerOmitsThem() {
        val fresh=entry("방금 전",170)
        val origin=proof(sort,fresh).selection(fresh)
        val lead="마을 강변 산책로가 토요일 오전 열 시부터 개방된다."
        for (limit in listOf("자전거는 출입할 수 없다.","월요일 휴관","주차 불가","사진 촬영 금지")) {
            val article=item("$lead 새로 만든 산책로는 2km다. $limit",180).copy(tap=false)
            val view=detail(report).copy(items=detail(report).items+article)
            val page=PhoneEvidence(goal,view,origin).summaryPage()!!
            assertEquals("$lead $limit",page.extract("1"))
            assertEquals("$lead 새로 만든 산책로는 2km다. $limit",page.extract("2"))
            assertTrue(ScreenReading.excerpts(page,"1")!!.endsWith(limit))
            assertNull(ScreenReading.excerpts(page,"0"))
        }
    }

    @Test fun restrictionOutsideRankingWindowSurvivesWithoutTrustingModelText() {
        val note="일요일에는 차량 통행 금지."
        val lines=(1..18).map { "안내문 $it 번에 소개된 장소입니다." } + note
        assertEquals(note,ArticleDigest.bounded(lines,12).last())
        val kept=ArticleDigest.highlights(report,lines+listOf("아침 아홉 시에 문을 엽니다.")) { "1,2" }
        assertTrue(note in kept)
        val narrative=ArticleNarrative.from(report,listOf(lines),kept,kept,false)!!
        assertNull(narrative.accept("여러 장소를 소개한 안내문입니다."))
    }

    @Test fun summarySkipsAReorderedHeadlineButKeepsDifferentQuantities() {
        val title="여름 방학 도서관 특집, 도서관 체험 교실 3회 진행"
        val post=entry("1분 전",150,title)
        val origin=proof(sort,post).selection(post)
        val repeat="도서관, 여름 방학 특집 체험 교실 3회 진행"
        val changed="도서관, 여름 방학 특집 체험 교실 4회 진행"
        val other="예약은 이달 마지막 주 목요일부터 가능하다."
        val lines=listOf(repeat,changed,other).mapIndexed { i,s -> item(s,180+i*45).copy(tap=false) }
        val page=detail(title)
        val view=page.copy(items=page.items+lines)
        assertEquals(listOf(changed,other),PhoneEvidence(goal,view,origin).summaryPage()?.sentences)
    }

    @Test fun privateListsExcludeContentAndUnsafeTools() {
        val list=screen(heading,peer,me).copy(redacted=true)
        val prompt=turn(own,list)
        assertEquals(PhoneCall.Tap(me),prompt.choose("1"))
        for (text in listOf("미리보기","일반 대화","별빛")) assertFalse(prompt.prompt().contains(text))
        assertNull(prompt.choose("READ"))
        assertNull(prompt.choose("SWIPE 120 450 180 600"))
        assertNull(turn("목록 읽어 줘",list).choose("READ"))
        assertNull(turn(own,list.copy(items=listOf(peer))).choose("TAP 1"))
    }
}
