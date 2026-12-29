package kr.s25.hanmadi

import org.junit.Assert.*
import org.junit.Test

class OpenDocumentTest {
    private val reader = LauncherApp("Readest", ReadingPosition.READEST, "Reader")
    private val feeder = LauncherApp("Feeder", ReadingPosition.FEEDER, "Articles")
    private val next = Move(MoveKind.NEXT_PAGE,"다음 쪽","button")
    private val down = Move(MoveKind.DOWN,"본문","scroll")
    private fun progress(app: LauncherApp = reader) =
        MissionProgress(AppMission.create(app,"현재 글 전체 요약해 줘")!!)

    private fun frame(p: Int, total: Int = 3, title: String = "바람과 언덕",
                      button: Move? = next.takeIf { p < total }): AppFrame {
        val where = ReadingPosition("book",p,total,nextControl=next.identity)
        val body = ArticlePane("book",button,p > 1)
        return AppFrame(reader.pkg,1,p,listOfNotNull(button),false,emptyList(),
            detail=DetailPage(title,listOf("본문에 표시되는 ${p}번째 장면입니다."),body,position=where))
    }

    @Test fun explicitOpenRequestIsBoundToTheChosenReader() {
        val apps = AppCatalog(listOf(reader,feeder))
        val result = AppMission.split("리디스트에서 현재 책 전체 요약해 줘",apps)!!
        assertEquals(listOf(reader),result.first)
        val reading = AppMission.create(reader,result.second)!!
        assertTrue(reading.openDocument)
        assertTrue(reading.wholeArticle)
        assertNull(reading.query)
        assertNull(reading.resultTitle)
        assertTrue(reading.detail.contains("첫 쪽"))
        assertTrue(AppMission.create(feeder,"지금 열린 기사 끝까지 읽고 요약해 줘")!!.openDocument)
        assertNull(AppMission.create(reader.copy(pkg="example.reader"),"현재 책 전체 요약해 줘"))
        assertNull(AppMission.create(feeder,"현재 글 전체 요약하고 공유해 줘"))
        assertNull(AppMission.create(reader,"동백꽃 검색하고 전체 요약해 줘"))
    }

    @Test fun navigationAndOpenedBooksHaveDifferentPermissions() {
        val p = progress()
        val first = frame(1)
        assertTrue(p.readingDetail)
        assertFalse(p.awaitingLaunch(first))
        assertFalse(p.awaitingLaunch(frame(1,1)))
        assertTrue(p.awaitingLaunch(first.copy(detail=null,choices=emptyList())))
        assertFalse(p.issue(first,first,down))
        val spoof = next.copy(kind=MoveKind.TAP)
        assertFalse(p.issue(frame(1,button=spoof),frame(1,button=spoof),spoof))
        val generic = MissionProgress(AppMission.create(reader,"아래로 내려 줘")!!)
        val raw = first.copy(detail=null)
        assertFalse(generic.issue(raw,raw,next))
    }

    @Test fun counterAndNextControlAreStrictlyRecognized() {
        assertEquals(2 to 13,ReadingPosition.pages("On 2 of 13 page, 10m left in chapter"))
        assertEquals(2 to 13,ReadingPosition.pages("2 / 13"))
        assertEquals(2 to 13,ReadingPosition.pages("13페이지 중 2페이지"))
        for (bad in listOf("0 / 3","4 / 3","다음 1 / 2","3 / 1","On sale 1/3"))
            assertNull(ReadingPosition.pages(bad))
        assertTrue(ReadingPosition.nextLabel("Next Page, Page 1"))
        assertTrue(ReadingPosition.nextLabel("다음 페이지"))
        for (bad in listOf("Next Section","Next Book","다음 장 구매","다음 페이지 결제","Previous Page, Page 1"))
            assertFalse(ReadingPosition.nextLabel(bad))
    }

    @Test fun firstPageAndStableBookAreMandatory() {
        val p = progress()
        assertFalse(p.sameArticle(frame(2)))
        val start = frame(1)
        assertTrue(p.issue(start,start,next))
        assertTrue(p.observed(frame(2)))
        assertFalse(p.sameArticle(frame(3)))
        assertFalse(p.sameArticle(frame(2,4)))
        assertFalse(p.sameArticle(frame(2,title="옆 책")))
        assertFalse(p.sameArticle(frame(2).copy(window=77)))
        assertFalse(p.sameArticle(frame(2,button=null)))
        assertFalse(p.sameArticle(frame(2,button=next.copy(identity="wrong"))))
    }

    @Test fun neverAdvanceBeyondLastPageOrWhenPreviousTurnIsPending() {
        val p = progress()
        val start = frame(1)
        assertTrue(p.issue(start,start,next))
        assertFalse(p.observed(start))
        assertNull(p.nextArticleScroll(start))
        assertTrue(p.observed(frame(2)))
        assertTrue(p.issue(frame(2),frame(2),next))
        assertTrue(p.observed(frame(3)))
        assertTrue(p.sameArticle(frame(3)))
        assertNotNull(p.nextParagraphs(frame(3)))
        assertFalse(p.sameArticle(frame(3,button=next)))
        assertNull(p.nextArticleScroll(frame(3)))
        assertEquals(2,p.articleScrolls)
    }

    private fun article(index: Int, vararg keys: Long): AppFrame {
        val location = ReadingPosition("scroll",visible=keys.toSet())
        val pane = ArticlePane("scroll",down,index != 0)
        return AppFrame(feeder.pkg,1,index,listOf(down),false,emptyList(),
            detail=DetailPage("도시의 봄",listOf("도시의 봄 $index 장면입니다."),pane,position=location))
    }

    @Test fun articleMustStartAtTopAndShareAnElementAfterEveryScroll() {
        val p = progress(feeder)
        val first = article(0,1,2)
        assertFalse(p.sameArticle(article(1,1,2)))
        assertTrue(p.issue(first,first,down))
        val second = article(1,2,3)
        assertTrue(p.observed(second))
        assertTrue(p.sameArticle(second))
        assertFalse(p.sameArticle(article(1,4,5)))
        assertTrue(p.issue(second,second,down))
        assertTrue(p.observed(article(2,3,4)))
        assertFalse(p.sameArticle(article(2,1,4)))
        assertTrue(p.sameArticle(article(2,3,4)))
    }

    @Test fun detailAndControlsCannotCrossBetweenReaderTypes() {
        assertFalse(progress().sameArticle(article(0,1,2).copy(pkg=reader.pkg)))
        assertFalse(progress(feeder).sameArticle(frame(1).copy(pkg=feeder.pkg)))
        assertFalse(progress(feeder).sameArticle(article(0)))
        assertFalse(progress().sameArticle(frame(1).copy(serverError=true)))
        assertFalse(progress().sameArticle(frame(1).copy(ambiguous=true)))
    }

    @Test fun reflowRequiresAFreshDecisionAndMayNotChangeTheArticle() {
        val region = FrameFocus(100,100,listOf(TargetBox("p",0,10,100,50)))
        val original = article(1,1,2).copy(focus=region)
        val moved = article(1,2,3).copy(focus=FrameFocus(100,100,listOf(TargetBox("p",0,12,100,52))))
        assertFalse(original.sameTarget(moved))
        assertTrue(original.canRereadNews(moved))
        assertFalse(original.canRereadNews(moved.copy(window=2)))
        assertFalse(original.canRereadNews(moved.copy(choices=emptyList())))
        assertFalse(original.canRereadNews(article(2,2,3).copy(focus=region)))
        assertFalse(original.canRereadNews(article(1,3,4).copy(focus=region)))
        assertFalse(original.canRereadNews(moved.copy(detail=moved.detail!!.copy(title="다른 글"))))
    }

    @Test fun missingBoundaryGlyphsOnlyPermitRescanningAnUnchangedViewport() {
        val base = article(1,1,2).copy(focus=FrameFocus(100,100,listOf(TargetBox("p",0,0,100,50))))
        val detail = base.detail!!.copy(sentences=listOf("first","second","third","last"))
        val full = base.copy(detail=detail)
        val clipped = full.copy(detail=detail.copy(sentences=detail.sentences.drop(2),limited=true))
        assertFalse(full.sameTarget(clipped))
        assertTrue(full.canRereadNews(clipped))
        assertTrue(clipped.canRereadNews(full))
        assertTrue(full.canRereadNews(base.copy(detail=detail.copy(sentences=detail.sentences.take(3),limited=true))))
        for (bad in listOf(listOf("last"),listOf("first","last"),listOf("second","third"),listOf("other","last")))
            assertFalse(full.canRereadNews(base.copy(detail=detail.copy(sentences=bad,limited=true))))
        val partial = clipped.detail!!
        assertFalse(full.canRereadNews(clipped.copy(detail=partial.copy(limited=false))))
        assertFalse(full.canRereadNews(clipped.copy(detail=partial.copy(title="different"))))
        assertFalse(full.canRereadNews(clipped.copy(detail=partial.copy(position=ReadingPosition("scroll",visible=setOf(2,3))))))
    }

    @Test fun saveRetryRequiresEveryVisibleBodyNodeAndTheSameClippedHeight() {
        val focus = FrameFocus(100,100,listOf(TargetBox("p",0,10,100,50)))
        val base = article(1,2,3).copy(pkg=ReadingPosition.SAVE,focus=focus)
        val detail = base.detail!!
        val position = detail.position!!.copy(nextControl="end",revealHeight=117)
        val reveal = Move(MoveKind.DOWN,"마지막 문단","end")
        val page = detail.copy(position=position,pane=ArticlePane("scroll",reveal,true))
        val current = base.copy(detail=page,choices=listOf(reveal))
        assertTrue(current.canRereadNews(current))
        assertFalse(current.canRereadNews(current.copy(detail=page.copy(position=position.copy(revealHeight=180)))))
        assertFalse(current.canRereadNews(current.copy(detail=page.copy(position=position.copy(visible=setOf(2,4))))))
        assertFalse(current.canRereadNews(current.copy(detail=page.copy(sentences=listOf("새 기사")))))
        assertFalse(current.canRereadNews(current.copy(window=9)))
        assertFalse(current.canRereadNews(current.copy(choices=emptyList())))
    }

    @Test fun staleTextOrStaleBookCounterDoesNotAuthorizeASecondTurn() {
        val p = progress()
        val first = frame(1)
        val second = frame(2)
        assertTrue(p.issue(first,first,next))
        val staleText = second.copy(detail=second.detail!!.copy(sentences=first.detail!!.sentences))
        val staleCounter = second.copy(detail=second.detail.copy(position=first.detail.position))
        assertFalse(p.observed(staleText))
        assertFalse(p.observed(staleCounter))
        assertTrue(p.waiting)
        assertFalse(p.issue(second,second,next))
        assertTrue(p.observed(second))
        assertTrue(p.sameArticle(second))
    }

    @Test fun onlyTheUnfocusedEmptyCommentPromptBelowTheArticleCanBeIgnored() {
        fun ignore(pkg: String = ReadingPosition.SAVE, id: String = "comment-input",
                   focused: Boolean = false, hint: Boolean = true, empty: Boolean = false, below: Boolean = true) =
            ReadingPosition.ignoreComment(pkg,id,focused,hint,empty,below)
        assertTrue(ignore())
        assertTrue(ignore(hint=false,empty=true))
        assertFalse(ignore(hint=false))
        assertFalse(ignore(focused=true))
        assertFalse(ignore(below=false))
        assertFalse(ignore(id="search-input"))
        assertFalse(ignore(pkg=ReadingPosition.READEST))
    }

    @Test fun flattenedNewsLayoutExcludesMetadataAndInsetCards() {
        val full = NewsColumn(60,1380)
        val card = NewsColumn(124,1318)
        val layout = listOf(NewsColumn(78,301),null,null,null,full,full) + List(23) { full } + List(7) { card }
        assertEquals(6..28,NewsColumn.paragraphs(1440,layout))
        assertEquals(3..3,NewsColumn.paragraphs(1440,listOf(null,full,full,full,null,full)))
        assertNull(NewsColumn.paragraphs(1440,listOf(full,full,full)))
        assertNull(NewsColumn.paragraphs(1440,listOf(null,full,full,card)))
        assertNull(NewsColumn.paragraphs(1440,listOf(null,full)))
    }

    @Test fun clippedLastParagraphRequiresAConfirmedIncreaseInHeight() {
        val pos = ReadingPosition("body",nextControl="last",revealHeight=117)
        assertTrue(pos.allows(ReadingPosition.SAVE,Move(MoveKind.DOWN,"마지막 문단","last")))
        assertFalse(pos.allows(ReadingPosition.SAVE,Move(MoveKind.TAP,"열기","last")))
        assertFalse(pos.allows(ReadingPosition.SAVE,Move(MoveKind.DOWN,"본문","body")))
        assertFalse(pos.confirmsReveal("last",117))
        assertFalse(pos.confirmsReveal("card",180))
        assertTrue(pos.confirmsReveal("last",180))
    }

    @Test fun savedNewsStopsAtTheLastBodyParagraphEvenWhenThereAreMoreCards() {
        val save = LauncherApp("SAVE", ReadingPosition.SAVE, "News")
        val title = "새 소식을 전합니다"
        val path = "view/title/23/first/last"
        val move = Move(MoveKind.DOWN,"본문",path)
        fun news(index: Int, id: String, more: Move?) = AppFrame(save.pkg,8,index,listOfNotNull(more),false,
            emptyList(),detail=DetailPage(title,listOf("본문 $index 번째 문단입니다."),ArticlePane(id,more,index>1),
                position=ReadingPosition(id)))
        val p = progress(save)
        val top = news(1,path,move)
        val end = news(2,path,null)
        assertTrue(p.issue(top,top,move))
        assertTrue(p.observed(end))
        assertFalse(p.sameArticle(news(2,"other/title/23/first/last",null)))
        assertFalse(p.sameArticle(end.copy(detail=end.detail!!.copy(title="다른 기사입니다"))))
        assertTrue(p.sameArticle(end))
        assertNull(p.nextArticleScroll(end))
        assertFalse(p.issue(end,end,move))
    }
}
