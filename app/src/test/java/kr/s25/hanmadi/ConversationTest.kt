package kr.s25.hanmadi

import org.junit.Assert.*
import org.junit.Test

class ConversationTest {
    private val clock = LauncherApp("시계",Routes.clocks.first(),"Clock")
    private val tube = LauncherApp("YouTube",HomeApps.YOUTUBE,"Video")
    private val gallery = LauncherApp("갤러리",Destination.GALLERY.apps.first(),"Gallery")
    private val book = LauncherApp("Readest",ReadingPosition.READEST,"Read")
    private val notes = LauncherApp("메모","test.notes","Main")
    private val catalog = AppCatalog(listOf(notes,book,clock,gallery,tube))

    @Test fun dockIsBuiltFromInstalledComponentsOnly() {
        assertEquals(listOf(tube,clock,gallery,book),HomeApps.shelf(catalog,null))
        assertEquals(listOf(tube,clock,gallery,notes),HomeApps.shelf(catalog,notes))
        assertEquals(listOf(clock),HomeApps.shelf(AppCatalog(listOf(clock)),book))
        assertTrue(HomeApps.shelf(AppCatalog.EMPTY,null).isEmpty())
    }
    @Test fun selectionPreservesTheActualAlias() {
        val other=clock.copy(activity="ClockWork")
        assertEquals(listOf(other),HomeApps.shelf(AppCatalog(listOf(clock,other)),other))
    }
    @Test fun clockExplanationsAndCommandsAreDifferent() {
        val chat=Conversation()
        chat.select(clock)
        val timer=chat.basic(HomeApps.example(clock))!!
        assertEquals(TabName.TIMER,timer.diagram)
        val watch=chat.basic(timer.next.first())!!
        assertEquals(TabName.WATCH,watch.diagram)
        assertNull(chat.basic(watch.next.first()))
        assertEquals(Plan.Route(listOf(Goal.Tab(TabName.WATCH))),Planner.example(chat.contextual(watch.next.first())!!))
        assertNull(chat.contextual("타이머 열지마"))
        chat.select(tube)
        assertNull(chat.contextual("열어 줘"))
        assertNull(chat.contextual("스톱워치 열어 줘"))
    }
    @Test fun firstQuestionRetainsTabAcrossAppSelectionAndResume() {
        val chat=Conversation()
        chat.select(tube)
        val first=chat.basic("타이머가 어디 있어?",catalog)!!
        chat.remember("타이머가 어디 있어?",first.text,keepTopic=true)
        assertEquals(clock,chat.app)
        assertEquals("시계에서 타이머 열어 줘",chat.contextual("그러면 그거 열어 줘"))
        val saved=chat.target()
        chat.select(null)
        chat.resume(saved,catalog)
        assertEquals(Planner.example(Planner.samples[2]),Planner.example(chat.contextual("그 탭을 열어 주세요")!!))
        assertNull(chat.contextual("그거 열어 줘 그리고 시작해"))
        assertNull(chat.contextual("그거 열지 마"))
        chat.remember("안녕","안녕하세요")
        assertNull(chat.contextual("그거 열어 줘"))
        chat.select(null)
        chat.offered(Planner.example(Planner.samples[8])!!,catalog)
        assertEquals("시계에서 스톱워치 열어 줘",chat.contextual("열어 줘"))
    }
    @Test fun chatFollowUpsRequireTextAndCannotIncludeAnAction() {
        val chat=Conversation()
        assertFalse(chat.isChatFollowUp("한 줄로 요약해 줘"))
        chat.remember("산책하고 싶어","가까운 공원을 걸어 보세요.")
        for (q in listOf("한 줄로 요약해 줘","더 쉽게 설명해 줘","그럼 다른 예시도 들어 줄래?","방금 답변을 짧게 정리해 줘"))
            assertTrue(q,chat.isChatFollowUp(q))
        for (q in listOf("메일을 한 줄로 요약해 줘","더 자세히 설명해 줘 그리고 보내","화면을 보여 줘","예시도 삭제해"))
            assertFalse(q,chat.isChatFollowUp(q))
        chat.offered(Plan.Direct(tube),catalog)
        assertFalse(chat.isChatFollowUp("더 자세히 설명해 줘"))
    }
    @Test fun phoneSearchCanChangeQueryOnlyForTheSameUnambiguousTarget() {
        val chat=Conversation()
        val phone=Plan.Phone(PhoneTask(tube,"유튜브에서 고양이 검색해 줘"),ControlSetup.READY)
        chat.offered(phone,catalog)
        assertEquals("강아지",chat.changeSearch("그럼 강아지로 바꿔 줘")?.query)
        assertEquals(tube,chat.changeSearch("이번에는 바다로 바꿔 줘")?.app)
        assertNull(chat.changeSearch("계좌번호로 바꿔 줘"))
        chat.offered(phone.copy(task=phone.task.copy(app=notes)),catalog)
        assertNull(chat.changeSearch("바다로 바꿔 줘"))
        chat.offered(phone,AppCatalog(listOf(tube,tube.copy(activity="AlsoTube"))))
        assertNull(chat.changeSearch("바다로 바꿔 줘"))
        chat.offered(phone.copy(task=phone.task.copy(request="유튜브에서 고양이 검색하고 첫 영상 열어 줘")),catalog)
        assertNull(chat.changeSearch("바다로 바꿔 줘"))
    }
    @Test fun suggestionsNeverInterceptExistingExamples() {
        val chat=Conversation()
        for (input in Planner.samples) {
            assertNull(input,chat.basic(input))
            assertNull(input,chat.changeSearch(input))
            assertNotNull(input,Planner.example(input,catalog))
        }
    }
    @Test fun replacementRequiresAnEarlierSearchOnlyPlan() {
        val chat=Conversation()
        chat.select(tube)
        assertNull(chat.changeSearch("강아지로 바꿔 줘"))
        val first=Plan.Control(AppMission.create(tube,"고양이 검색해 줘")!!)
        chat.offered(first)
        val revised=chat.changeSearch("강아지로 바꿔 줘")!!
        assertEquals("강아지",revised.query)
        assertEquals(tube,revised.app)
        assertTrue(revised.searchOnly)
        assertNull(chat.changeSearch("비밀번호로 바꿔 줘"))
        assertNull(chat.changeSearch("강아지로 바꿔 줘 그리고 열어 줘"))
        chat.offered(Plan.Control(AppMission.create(tube,"바다 검색하고 뉴스 열어 줘")!!))
        assertNull(chat.changeSearch("강아지로 바꿔 줘"))
        chat.offered(first)
        chat.select(notes)
        assertNull(chat.changeSearch("강아지로 바꿔 줘"))
    }
    @Test fun returningHomeRestoresOnlyAVisibleTargetAndTopic() {
        val chat=Conversation()
        chat.offered(Plan.Control(AppMission.create(tube,"고양이 검색해 줘")!!))
        val saved=chat.target()
        chat.select(null)
        assertNull(chat.changeSearch("강아지로 바꿔 줘"))
        chat.resume(saved,catalog)
        assertEquals(tube,chat.changeSearch("강아지로 바꿔 줘")?.app)
        chat.resume(saved,AppCatalog.EMPTY)
        assertNull(chat.app)
        assertNull(chat.changeSearch("강아지로 바꿔 줘"))
    }
    @Test fun repeatedConversationRequiresFreshApproval() {
        val r=Review()
        val chat=Conversation()
        val old=Plan.Control(AppMission.create(tube,"고양이 검색해 줘")!!)
        chat.offered(old)
        val first=r.invalidate()
        r.present(first,old,100)
        val next=r.invalidate()
        val revised=Plan.Control(chat.changeSearch("강아지로 바꿔 줘")!!)
        assertFalse(r.present(first,old,101))
        assertTrue(r.present(next,revised,102))
        assertEquals(revised,r.consume(103))
        assertNull(r.consume(104))
    }
    @Test fun summaryAndSearchStillUseTheExistingMissionParser() {
        val mission=AppMission.create(book,HomeApps.example(book))!!
        assertTrue(mission.openDocument && mission.wholeArticle)
        val (targets,goal)=AppMission.split(HomeApps.example(tube),catalog)!!
        assertEquals(tube,targets.single())
        assertEquals("고양이",AppMission.create(tube,goal)?.query)
    }
    @Test fun dialogueContextIsBoundedAndClearedInMemory() {
        val chat=Conversation()
        chat.remember("첫 질문","첫 답")
        chat.remember("둘째 질문","둘째 답")
        chat.remember("셋째 질문","셋째 답")
        assertTrue(chat.prompt("그 다음은?").contains("첫 답"))
        for (i in 4..7) chat.remember("질문 $i","답 $i")
        assertFalse(chat.prompt("그 다음은?").contains("첫 답"))
        assertTrue(chat.prompt("그 다음은?").contains("둘째 답"))
        chat.clear()
        assertFalse(chat.prompt("다시").contains("둘째 답"))
        assertNull(chat.response("인증번호 012345"))
        assertNull(chat.response("abc<|action|>"))
        assertNotNull(chat.response("오늘도 좋은 하루 보내세요."))
    }

    @Test fun newsTopicIsSingleUseAndNeverAcceptsCommands() {
        val chat=Conversation()
        assertNull(chat.newsSearch("경제 쪽으로"))
        val answer=chat.basic("오늘 뉴스 좀 알려줘")!!
        chat.remember("오늘 뉴스 좀 알려줘",answer.text)
        assertEquals("오늘 경제 뉴스 검색해 줘",chat.newsSearch(answer.next.first()))
        assertNull(chat.newsSearch("정치"))
        chat.basic("뉴스 보여 줘")
        assertNull(chat.newsSearch("경제 쪽으로 보내 줘"))
        assertNull(chat.newsSearch("경제"))
        chat.basic("뉴스 알려줘")
        chat.select(tube)
        assertNull(chat.newsSearch("스포츠 뉴스"))
    }

    @Test fun recallIsTextOnlyAndBounded() {
        val chat=Conversation()
        assertFalse(chat.isChatFollowUp("처음에 뭐라고 했지?"))
        repeat(6) { chat.remember("문장 $it","가".repeat(300)) }
        assertTrue(chat.isChatFollowUp("아까 내가 뭘 물어봤지?"))
        assertFalse(chat.isChatFollowUp("아까 한 말 전송해 줘"))
        chat.remember("숨겨진 내용","<|system|>")
        val prompt=chat.prompt("다시")
        assertFalse(prompt.contains("문장 0"))
        assertFalse(prompt.contains("숨겨진 내용"))
        assertTrue(prompt.contains("문장 5"))
        chat.offered(Plan.Direct(tube))
        assertFalse(chat.isChatFollowUp("아까 한 말"))
    }
}
