package kr.s25.hanmadi

import org.junit.Assert.*
import org.junit.Test

class ArticleReadingTest {
    private val app = LauncherApp("책마루","example.bookcase","Library")
    private val title = "등대 이야기"
    private val whole = AppMission.create(app,"등대 검색하고 등대 이야기 열고 전체 요약해 줘")!!
    private val short = AppMission.create(app,"등대 검색하고 등대 이야기 열고 요약해 줘")!!
    private val entry = Move(MoveKind.SUBMIT,"검색","editor")
    private val open = Move(MoveKind.TAP,title,"row")
    private val down = Move(MoveKind.DOWN,"본문","pane")
    private val one = "비바람이 몰아치며 등대의 불빛이 사라졌습니다."
    private val two = "사람들이 폐교에 있는 태양광 전지판을 가져왔습니다."
    private val three = "마지막 배까지 모두 무사히 항구에 돌아왔습니다."

    private fun page(n: Int, vararg texts: String, last: Boolean = false): AppFrame {
        val pane = ArticlePane("pane",if (last) null else down,n > 0)
        return AppFrame(app.pkg,2,10+n,listOfNotNull(pane.forward),false,emptyList(),
            detail=DetailPage(title,texts.toList(),pane,"title"))
    }

    private fun opened(mission: AppMission = whole): MissionProgress {
        val typed = AppFrame(app.pkg,1,1,listOf(entry),true,emptyList())
        val list = typed.copy(stamp=2,results=true,choices=listOf(open))
        return MissionProgress(mission).also {
            assertTrue(it.issue(typed,typed,entry))
            assertTrue(it.observed(list))
            assertTrue(it.issue(list,list,open))
        }
    }

    @Test fun narrativeHistoryExcludesSearchAndUnverifiedPassages() {
        val p = opened()
        assertTrue(p.articlePassages.isEmpty())
        val first = page(0,one,two)
        assertTrue(p.observed(first))
        assertTrue(p.articlePassages.isEmpty())
        assertTrue(p.issue(first,first,down))
        val next = page(1,two,three,last=true)
        assertTrue(p.observed(next))
        assertEquals(listOf(listOf(one,two)),p.articlePassages)
        assertNull(p.nextArticleScroll(next))
    }

    @Test fun onlyAnExplicitFullRequestApprovesBodyScrolling() {
        for (suffix in listOf("전체 요약해 줘","본문 전체를 읽고 요약해 줘","끝까지 읽고 요약해줘",
            "글 전체를 요약해 줘","끝까지 내려서 요약해 줘","끝까지 읽고 전체 내용을 요약해 줘",
            "내용 전부 요약해 주세요","마지막까지 읽고 전체 요약해 줘","스크롤하면서 요약해 줘")) {
            val mission = AppMission.create(app,"등대 검색하고 등대 이야기 열고 $suffix")!!
            assertEquals(title,mission.resultTitle)
            assertTrue(suffix,mission.summarize && mission.wholeArticle)
            assertTrue(mission.detail.contains("본문 읽기 최대 10분"))
            assertTrue(mission.detail.contains("검색·열기 최대 2분 · 8회"))
        }
        assertFalse(short.wholeArticle)
        assertFalse(AppMission.create(app,"전체 검색하고 전체 이야기 열고 요약해 줘")!!.wholeArticle)
        assertFalse(AppMission.create(app,"등대 검색하고 등대 이야기 열어 줘")!!.wholeArticle)
        assertNull(AppMission.create(app,"등대 검색하고 전체 요약해 줘"))
        assertNull(AppMission.create(app,"등대 검색하고 등대 이야기 열고 전체 요약한 뒤 공유해 줘"))
    }

    @Test fun shortSummaryCannotUseAScrollBinding() {
        val p = opened(short)
        val first = page(0,one)
        assertTrue(p.observed(first))
        assertNull(p.nextArticleScroll(first))
        assertFalse(p.issue(first,first,down))
    }

    @Test fun subsequentSelectionsUseNewSentencesInSourceOrder() {
        val p = opened()
        val first = page(0,one,two)
        assertNull(p.nextArticleScroll(first))
        assertTrue(p.observed(first))
        assertEquals(down,p.nextArticleScroll(first))
        assertTrue(p.issue(first,first,down))
        assertTrue(p.readingDetail)
        assertEquals(0,p.resultScrolls)
        assertEquals(1,p.articleScrolls)
        assertEquals("title",p.articleAnchor)
        assertFalse(p.observed(first))
        val end = page(1,two,three,last=true)
        assertTrue(p.observed(end))
        val fresh = p.nextParagraphs(end)!!
        assertEquals(listOf(three),fresh.sentences)
        assertEquals(three,fresh.extract("1"))
        assertNull(fresh.extract("2"))
        assertNull(p.nextArticleScroll(end))
        assertFalse(p.issue(end,end,down))
    }

    @Test fun aChangedWindowTitleOrContainerCannotContributeToTheSameStory() {
        val p = opened()
        val first = page(0,one)
        assertTrue(p.observed(first))
        assertTrue(p.issue(first,first,down))
        val second = page(1,two)
        assertTrue(p.observed(second))
        val detail = second.detail!!
        for (other in listOf(second.copy(window=3),second.copy(pkg="other"),second.copy(results=true),
            second.copy(detail=detail.copy(title="다른 글")),second.copy(detail=detail.copy(anchor="other")),
            second.copy(detail=detail.copy(pane=ArticlePane("other",down,true))),
            second.copy(detail=detail.copy(pane=ArticlePane("pane",down,false))),second.copy(detail=null))) {
            assertNull(p.nextParagraphs(other))
            assertFalse(p.issue(other,other,down))
        }
    }

    @Test fun noReplayAndNoOtherActionsInTheArticle() {
        val p = opened()
        val first = page(0,one)
        assertTrue(p.observed(first))
        for (move in listOf(open,entry,down.copy(identity="other"),down.copy(kind=MoveKind.UP))) {
            val changed = first.copy(choices=listOf(move))
            assertFalse(p.issue(changed,changed,move))
        }
        assertTrue(p.issue(first,first,down))
        val repeat = page(1,one)
        assertTrue(p.observed(repeat))
        assertNull(p.nextParagraphs(repeat))
        assertNull(p.nextArticleScroll(repeat))
        assertFalse(p.issue(repeat,repeat,down))
    }

    @Test fun keepsReadingPastTheOldCapAndStopsAtTheEnd() {
        val p = opened()
        for (i in 0..30) {
            val frame = page(i,"$i $one",last=i == 30)
            assertTrue(p.observed(frame))
            assertNotNull(p.nextParagraphs(frame))
            assertEquals(i < 30,p.issue(frame,frame,down))
        }
        assertEquals(30,p.articleScrolls)
    }

    @Test fun finalPaddingMayRepeatThePreviousScreenOnlyAtAConfirmedEnd() {
        val p = opened()
        val first = page(0,one,two)
        assertTrue(p.observed(first))
        assertTrue(p.issue(first,first,down))
        val last = page(1,one,two,last=true)
        assertFalse(p.overlapsEnd(last))
        assertTrue(p.observed(last))
        assertTrue(p.overlapsEnd(last))
        assertEquals(listOf(one,two),p.nextParagraphs(last)!!.sentences)
        assertNull(p.nextArticleScroll(last))
        assertFalse(p.overlapsEnd(page(1,one,two)))
        assertFalse(p.overlapsEnd(page(1,two,one,last=true)))
        assertFalse(p.overlapsEnd(last.copy(window=99)))
    }

    @Test fun repeatedGrowthStopsOnlyWhileTheFeedContinues() {
        for (growingNode in listOf(false,true)) {
            val p = opened()
            for (i in 0..3) {
                val raw = page(i,"$i $one")
                val pane = ArticlePane("pane",down,i > 0,if (growingNode) 4 else 4+i,
                    if (growingNode) 350+i*60 else 350)
                val current = raw.copy(detail=raw.detail!!.copy(pane=pane))
                assertTrue(p.observed(current))
                assertEquals(i == 3,p.keepsGrowing(current))
                assertFalse(p.keepsGrowing(page(i,three,last=true)))
                assertEquals(i < 3,p.issue(current,current,down))
            }
        }
    }

    @Test fun oneLazyLoadDoesNotStopTheArticle() {
        val p = opened()
        for ((i,n) in listOf(10,10,14,14,14,14,20).withIndex()) {
            val raw = page(i,"$i $one")
            val current = raw.copy(detail=raw.detail!!.copy(pane=ArticlePane("pane",down,i>0,n)))
            assertTrue(p.observed(current))
            assertTrue(p.issue(current,current,down))
        }
    }

    @Test fun aFeedAddingTwoScreensAtATimeStopsAfterThreeBatches() {
        val p = opened()
        for ((i,n) in listOf(8,16,16,24,24,32).withIndex()) {
            val raw = page(i,"$i $one")
            val current = raw.copy(detail=raw.detail!!.copy(pane=ArticlePane("pane",down,i>0,n)))
            assertTrue(p.observed(current))
            assertEquals(i == 5,p.keepsGrowing(current))
            assertEquals(i < 5,p.issue(current,current,down))
        }
    }

    @Test fun recycledTextFluctuationsAreNotAnEverGrowingFeed() {
        val p = opened()
        for ((i,n) in listOf(100,125,125,96,98,105,90,100).withIndex()) {
            val raw = page(i,"$i $one")
            val current = raw.copy(detail=raw.detail!!.copy(pane=ArticlePane("pane",down,i>0,4,n)))
            assertTrue(p.observed(current))
            assertTrue(p.issue(current,current,down))
        }
    }

    @Test fun repeatedWordsAcrossViewportEdgesAreDeduplicatedWithoutLosingNumbers() {
        val p = opened()
        val first = page(0,one,"배가 총 17척 돌아왔습니다.")
        assertTrue(p.observed(first))
        assertTrue(p.issue(first,first,down))
        val last = page(1,one.replace(" ","\n"),"배가 총 17척 돌아왔습니다","배가 총 18척 돌아왔습니다.",last=true)
        assertTrue(p.observed(last))
        assertEquals(listOf("배가 총 18척 돌아왔습니다."),p.nextParagraphs(last)!!.sentences)
    }

    @Test fun theArticleTimerDoesNotResetOnPauseOrScroll() {
        val lease = Lease.forArticle(50L)
        repeat(40) {
            val old = lease.ticket()
            assertTrue(lease.consume(old,it*5_000L+50))
            assertFalse(lease.consume(old,it*5_000L+51))
        }
        val pending = lease.ticket()
        lease.pause()
        assertFalse(lease.canAct(pending,240_000L))
        lease.resume()
        assertFalse(lease.canAct(pending,245_000L))
        assertTrue(lease.canAct(lease.ticket(),600_049L))
        assertFalse(lease.live(600_050L))
        lease.end()
        assertFalse(lease.live(50L))
        assertFalse(Lease(50L).live(120_050L))
    }

    @Test fun searchScrollingDoesNotShortenTheArticle() {
        val p = MissionProgress(whole)
        val typed = AppFrame(app.pkg,1,1,listOf(entry),true,emptyList())
        assertTrue(p.issue(typed,typed,entry))
        val listDown = Move(MoveKind.DOWN,"아래","list")
        for (i in 0..4) {
            val move = if (i == 4) open else listDown
            val list = typed.copy(stamp=2+i,results=true,choices=listOf(move),
                page=ResultPage("list",listOf(i),if (i == 4) null else listDown))
            assertTrue(p.observed(list))
            assertTrue(p.issue(list,list,move))
        }
        for (i in 0..12) {
            val current = page(i,"$i $one",last=i == 12)
            assertTrue(p.observed(current))
            assertNotNull(p.nextParagraphs(current))
            assertEquals(i < 12,p.issue(current,current,down))
        }
        assertEquals(4,p.resultScrolls)
        assertEquals(12,p.articleScrolls)
        assertEquals(18,p.history.size)
    }

    @Test fun modelAnswersCannotTriggerAScrollOrSelectUnseenText() {
        val frame = page(0,one,two)
        for (answer in listOf("1","DOWN","TAP","2","DONE"))
            assertNull(MissionPolicy.pick(whole,answer,frame))
        val p = opened()
        assertTrue(p.observed(frame))
        assertFalse(p.sameArticle(page(1,one)))
        val fake = frame.copy(detail=frame.detail!!.copy(pane=ArticlePane("other",down,false)))
        assertFalse(p.issue(fake,fake,down))
        assertNull(frame.detail.extract("DOWN"))
        assertNull(frame.detail.extract("3"))
    }

    @Test fun unrelatedTextIsExcludedAndANewHeadingEndsTheBody() {
        val pane = ArticlePane("pane",down,false)
        val detail = DetailReader(title).apply {
            add(1,1,title,"title",true,path="heading")
            add(10,1,one,"",false,"pane")
            add(12,1,two,"",false,"footer")
            add(16,1,"다음 글","title",true,"pane")
            add(20,1,three,"",false,"pane")
        }.build(pane)!!
        assertEquals("heading",detail.anchor)
        assertEquals(listOf(one),detail.sentences)
        assertNull(detail.pane?.forward)
    }

    @Test fun aBoundarySentenceIsOfferedOnceBothHalvesHaveBeenRead() {
        val raw = "$one $two $three"
        val cut = raw.indexOf("전지판")
        val a = ArticleText(null)
        assertEquals(one,a.read("p",raw,0 until cut))
        assertFalse(a.edge!!.visible.contains("전지판"))
        val b = ArticleText(a.edge)
        assertEquals("$two\n$three",b.read("p",raw,cut..raw.lastIndex))
        assertFalse(b.changed || b.limited)
        assertNull(b.edge)
    }

    @Test fun overlappingCharactersNeverRepeatAPreviouslyReadSentence() {
        val raw = "$one\n\n$two $three"
        val start = ArticleText(null)
        val cut = raw.indexOf(three)
        assertEquals("$one\n$two",start.read("p",raw,0 until cut))
        val end = ArticleText(start.edge)
        assertEquals(three,end.read("p",raw,raw.indexOf(two)..raw.lastIndex))
    }

    @Test fun neverFillGapsOrCombineDifferentParagraphs() {
        val raw = "$one $two $three"
        val cut = raw.indexOf("태양광")
        val a = ArticleText(null)
        a.read("p",raw,0 until cut)
        for (path in listOf("p","other")) {
            val end = ArticleText(a.edge)
            assertEquals(three,end.read(path,raw,cut+4..raw.lastIndex))
            assertTrue(end.limited)
        }
        val different = ArticleText(a.edge)
        assertEquals("",different.read("p",raw.replace("등대","항구"),cut..raw.lastIndex))
        assertTrue(different.changed)
        val unknown = ArticleText(null)
        assertEquals("",unknown.read("p",raw,null))
        assertTrue(unknown.limited)
    }
}
