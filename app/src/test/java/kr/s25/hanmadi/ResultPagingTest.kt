package kr.s25.hanmadi

import android.accessibilityservice.AccessibilityService
import org.junit.Assert.*
import org.junit.Test

class ResultPagingTest {
    private val app = LauncherApp("책마루","example.bookcase","Library")
    private val book = AppMission.create(app,"고양이 검색하고 고양이 이야기 열어 줘")!!
    private val down = Move(MoveKind.DOWN,"아래","books")
    private val exact = Move(MoveKind.TAP,"고양이 이야기","row")
    private val similar = Move(MoveKind.TAP,"고양이 이야기 모음","other")
    private val submit = Move(MoveKind.SUBMIT,"검색","field")
    private val typed = AppFrame(app.pkg,1,-1,listOf(submit),true,emptyList())

    private fun page(index: Int, vararg choices: Move) = typed.copy(
        stamp=index, results=true, filled=false, choices=choices.toList(),
        page=ResultPage("books",listOf(index,index+1),down.takeIf { it in choices }))

    private fun submitted() = MissionProgress(book).apply { assertTrue(issue(typed,typed,submit)) }

    private fun MissionProgress.scroll(index: Int) {
        val current = page(index,down)
        assertTrue(observed(current))
        assertNull(completion(current))
        assertTrue(issue(current,current,down))
        assertTrue(submitted)
    }

    @Test fun reviewSpecifiesTheSearchTitleAndBound() {
        val spoken = AppMission.create(app,"고양이를 검색해서 고양이 이야기를 찾아서 열어 줘")!!
        assertEquals(book.query,spoken.query)
        assertEquals(book.resultTitle,spoken.resultTitle)
        assertTrue(spoken.detail.contains("최대 " + AppMission.RESULT_SCROLLS + "번"))
    }

    @Test fun onlyTheVerifiedForwardActionCanBeOffered() {
        val list = page(1,down).page!!
        val actions = listOf(similar,down,down.copy(identity="other list"))
        assertEquals(listOf(down),MissionPolicy.relevant(book,actions,true,list))
        assertTrue(MissionPolicy.relevant(book,actions,true).isEmpty())
        assertTrue(MissionPolicy.relevant(book,actions,true,list.copy(rowKeys=emptyList())).isEmpty())
        assertTrue(MissionPolicy.relevant(book,actions,true,list.copy(forward=null)).isEmpty())
        assertTrue(MissionPolicy.relevant(book,actions-down,true,list).isEmpty())
        assertTrue(MissionPolicy.relevant(book,actions,false,list).isEmpty())
    }

    @Test fun aMatchOrDuplicateNeverLeadsToScrolling() {
        val list = page(1,down).page
        val actions = listOf(similar,down,exact)
        assertEquals(listOf(exact),MissionPolicy.relevant(book,actions,true,list))
        assertTrue(MissionPolicy.relevant(book,actions+exact.copy(identity="copy"),true,list).isEmpty())
    }

    @Test fun scrollingRequiresAnExplicitVisualDecision() {
        val frame = page(1,down)
        assertTrue(MissionPolicy.prompt(book,frame,listOf(submit)).contains("DOWN"))
        assertEquals(down,MissionPolicy.pick(book,"DOWN",frame))
        for (answer in listOf("1","TAP","DONE","STOP","UP","DOWN then TAP"))
            assertNull(MissionPolicy.pick(book,answer,frame))
        for (unsafe in listOf(frame.copy(serverError=true),frame.copy(ambiguous=true),
            frame.copy(page=null),frame.copy(choices=listOf(down,exact)),frame.copy(pkg="other")))
            assertNull(MissionPolicy.pick(book,"DOWN",unsafe))
        assertNull(MissionPolicy.pick(book,"DOWN",page(1,exact)))
    }

    @Test fun neverPageBeforeSubmissionOrForASearchOnlyRequest() {
        val frame = page(1,down)
        assertFalse(MissionProgress(book).issue(frame,frame,down))
        val search = AppMission.create(app,"고양이 검색해 줘")!!
        val session = MissionProgress(search)
        assertTrue(session.issue(typed,typed,submit))
        assertTrue(session.observed(frame))
        assertNotNull(session.completion(frame))
        assertFalse(session.issue(frame,frame,down))
    }

    @Test fun conflictingRowCannotBeScrolledPastOrOpenedByTheModel() {
        val frame = page(1,down)
        val uncertain = frame.page!!.copy(uncertainTitle=true)
        val session = submitted()
        val blocked = frame.copy(page=uncertain)
        assertTrue(session.observed(blocked))
        assertTrue(session.completion(blocked)!!.contains("확인하기 어려워"))
        assertTrue(MissionPolicy.relevant(book,listOf(down),true,uncertain).isEmpty())
        assertTrue(MissionPolicy.relevant(book,listOf(exact),true,uncertain).isEmpty())
        for (move in listOf(down,exact)) {
            val attempt = blocked.copy(choices=listOf(move))
            assertNull(MissionPolicy.pick(book,move.kind.name,attempt))
            assertFalse(session.issue(attempt,attempt,move))
        }
    }

    @Test fun changedHeadersDoNotCountAsMovementOrCauseRetries() {
        val session = submitted()
        session.scroll(1)
        val unchanged = page(1,down).copy(stamp=99,selected=listOf("추천"))
        assertFalse(session.observed(unchanged))
        assertTrue(session.waiting)
        assertFalse(session.issue(unchanged,unchanged,down))
        assertTrue(session.observed(page(2,down)))
        assertEquals(1,session.resultScrolls)
    }

    @Test fun rejectStaleOrUnrelatedScrollTargets() {
        val session = submitted()
        val current = page(1,down)
        assertTrue(session.observed(current))
        assertFalse(session.issue(current,page(2,down),down))
        val list = current.page!!
        for (invalid in listOf(current.copy(page=null),current.copy(page=list.copy(rowKeys=emptyList())),
            current.copy(page=list.copy(forward=down.copy(identity="other"))),
            current.copy(results=false),current.copy(choices=listOf(down,exact)),
            current.copy(serverError=true),current.copy(ambiguous=true)))
            assertFalse(session.issue(invalid,invalid,down))
    }

    @Test fun neverFollowAReplacementListOrWindow() {
        val current = page(2,exact)
        for (foreign in listOf(current.copy(window=7),current.copy(page=null),
            current.copy(page=current.page!!.copy(listId="other")))) {
            val session = submitted()
            session.scroll(1)
            assertTrue(session.observed(foreign))
            assertNotNull(session.completion(foreign))
            assertFalse(session.issue(foreign,foreign,exact))
        }
    }

    @Test fun revisitingAnyEarlierPageStopsTheSearch() {
        val session = submitted()
        session.scroll(1)
        session.scroll(2)
        val repeat = page(1,down).copy(stamp=42)
        assertTrue(session.observed(repeat))
        assertTrue(session.completion(repeat)!!.contains("반복"))
        assertFalse(session.issue(repeat,repeat,down))
    }

    @Test fun listEndDuplicatesAndServerErrorsStopWithoutOpening() {
        for ((frame,reason) in listOf(page(2) to "찾지 못",
            page(2,exact).copy(ambiguous=true) to "여러 개",
            page(2,exact).copy(serverError=true) to "서버 오류")) {
            val session = submitted()
            session.scroll(1)
            assertTrue(session.observed(frame))
            assertTrue(session.completion(frame)!!.contains(reason))
            assertFalse(session.issue(frame,frame,exact))
        }
    }

    @Test fun neverScrollPastTheReviewedLimit() {
        val session = submitted()
        repeat(AppMission.RESULT_SCROLLS) { session.scroll(it) }
        val next = page(100,down)
        assertTrue(session.observed(next))
        assertTrue(session.completion(next)!!.contains("4번"))
        assertFalse(session.issue(next,next,down))
    }

    @Test fun theLastAllowedPageCanStillBeOpenedExactlyOnce() {
        val session = submitted()
        repeat(AppMission.RESULT_SCROLLS) { session.scroll(it) }
        val target = page(5,exact)
        assertTrue(session.observed(target))
        assertNull(session.completion(target))
        assertTrue(session.issue(target,target,exact))
        assertFalse(session.observed(target.copy(page=null,choices=emptyList())))
        val detail = typed.copy(stamp=6,choices=emptyList())
        assertTrue(session.observed(detail))
        assertTrue(session.completion(detail)!!.contains(exact.label))
        assertFalse(session.issue(typed,typed,submit))
    }

    @Test fun reserveAnActionForOpeningEvenWhenSearchTakesExtraSteps() {
        val session = MissionProgress(book)
        val open = Move(MoveKind.TAP,"검색","icon")
        val field = Move(MoveKind.FILL,"검색어","field")
        val steps = listOf(open,open.copy(identity="dialog"),field,submit)
        for ((index,move) in steps.withIndex()) {
            val frame = typed.copy(stamp=-10+index,filled=move == submit,choices=listOf(move))
            assertTrue(session.observed(frame))
            assertTrue(session.issue(frame,frame,move))
        }
        repeat(3) { session.scroll(it) }
        val next = page(4,down)
        assertTrue(session.observed(next))
        assertEquals(AppMission.LIMIT-1,session.history.size)
        assertNotNull(session.completion(next))
        assertFalse(session.issue(next,next,down))
    }

    @Test fun imageReadRecoveryExcludesSecureInvalidOrInaccessibleWindows() {
        assertTrue(WindowImage.temporaryError(AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT))
        assertTrue(WindowImage.temporaryError(AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERNAL_ERROR))
        for (code in listOf(AccessibilityService.ERROR_TAKE_SCREENSHOT_INVALID_DISPLAY,
            AccessibilityService.ERROR_TAKE_SCREENSHOT_INVALID_WINDOW,
            AccessibilityService.ERROR_TAKE_SCREENSHOT_NO_ACCESSIBILITY_ACCESS,
            AccessibilityService.ERROR_TAKE_SCREENSHOT_SECURE_WINDOW, null, -1))
            assertFalse(WindowImage.temporaryError(code))
    }
}
