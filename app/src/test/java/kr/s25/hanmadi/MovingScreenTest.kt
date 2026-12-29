package kr.s25.hanmadi

import org.junit.Assert.*
import org.junit.Test

class MovingScreenTest {
    private val app = LauncherApp("영상","example.video","Video")
    private val mission = AppMission.create(app,"고양이 검색해 줘")!!
    private val tap = Move(MoveKind.TAP,"검색","bar")
    private val searchBox = TargetBox("bar",75,0,100,20)
    private val bodyBox = TargetBox("line",0,75,100,90)
    private val focus = FrameFocus(100,100,listOf(searchBox))
    private val first = AppFrame(app.pkg,3,7,listOf(tap),false,emptyList(),focus=focus)
    private val scene = Scene()

    @Test fun changingFeedAllowsOnlyOneVerifiedSearchTap() {
        val next = first.copy(stamp=44)
        val progress = MissionProgress(mission)
        assertTrue(first.sameTarget(next))
        assertTrue(progress.issue(first,next,tap))
        assertFalse(progress.observed(next.copy(stamp=56)))
        assertFalse(progress.issue(first,next,tap))
        assertTrue(progress.observed(next.copy(choices=listOf(Move(MoveKind.FILL,"검색어","editor")))))
        assertFalse(progress.issue(first,next,tap))
    }

    @Test fun imageToleranceCannotAuthorizeChangedActionsOrWindows() {
        for (changed in listOf(first.copy(pkg="other"),first.copy(window=8),
            first.copy(choices=listOf(tap.copy(label="공유"))),first.copy(choices=listOf(tap,tap)),
            first.copy(choices=listOf(tap.copy(identity="different"))),
            first.copy(ambiguous=true),first.copy(serverError=true),first.copy(results=true),
            first.copy(selected=listOf("검색")),first.copy(filled=true),first.copy(focus=null),
            first.copy(focus=focus.copy(boxes=listOf(searchBox.copy(left=74)))))) {
            assertFalse(first.sameTarget(changed))
            assertFalse(MissionProgress(mission).issue(first,changed,tap))
        }
        assertFalse(first.sameTarget(null))
        assertFalse(first.copy(focus=null).sameTarget(first.copy(focus=null,stamp=8)))
    }

    @Test fun scopeRequiresExactlyOneRelevantControl() {
        assertEquals(tap,MissionPolicy.fixedControl(mission,listOf(tap),false))
        for (kind in listOf(MoveKind.FILL,MoveKind.SUBMIT)) {
            val m = tap.copy(kind=kind)
            assertEquals(m,MissionPolicy.fixedControl(mission,listOf(m),false))
            assertNull(MissionPolicy.fixedControl(mission,listOf(m),true))
        }
        assertNull(MissionPolicy.fixedControl(mission,listOf(tap,tap),false))
        assertNull(MissionPolicy.fixedControl(mission,listOf(tap.copy(label="홈")),false))
        assertNull(MissionPolicy.fixedControl(mission,listOf(tap.copy(kind=MoveKind.DOWN)),false))
        assertNull(MissionPolicy.fixedControl(mission,listOf(tap),true))
    }

    private fun sample(frame: FrameFocus, vararg colored: TargetBox): WindowSample {
        val pixels = IntArray(200*200)
        for (box in colored) for (y in box.top*2 until box.bottom*2)
            for (x in box.left*2 until box.right*2) pixels[y*200+x] = 0xffffff
        return WindowSample.sample(pixels,200,200,frame)
    }

    @Test fun motionOutsideSearchIconDoesNotHideAChangedIcon() {
        val feed = TargetBox("feed",0,20,100,100)
        assertTrue(sample(focus).matches(sample(focus,feed),scene))
        assertFalse(sample(focus).matches(sample(focus,feed,searchBox),scene))
    }

    @Test fun aVideoBetweenTheTitleAndBodyCanMoveButEachTextBoxMustMatch() {
        val video = TargetBox("movie",0,21,100,74)
        val title = TargetBox("headline",5,0,95,20)
        val article = focus.copy(boxes=listOf(title,bodyBox))
        val reference = sample(article)
        assertTrue(reference.matches(sample(article,video),scene))
        assertFalse(reference.matches(sample(article,video,title),scene))
        assertFalse(reference.matches(sample(article,video,bodyBox),scene))
        assertFalse(reference.matches(sample(focus),scene))
        assertFalse(reference.matches(WindowSample(201,200,reference.regions),scene))
    }

    @Test fun accessibilityTextAndAnchorRemainMandatoryEvenWithMatchingPixels() {
        val article = DetailPage("등대 이야기",listOf("해가 저물 때 항구의 불빛이 하나둘 켜졌습니다."),anchor="title")
        val before = first.copy(choices=emptyList(),detail=article)
        assertTrue(before.sameTarget(before.copy(stamp=58)))
        assertFalse(before.sameTarget(before.copy(detail=article.copy(title="새로운 글"))))
        assertFalse(before.sameTarget(before.copy(detail=article.copy(anchor="moved"))))
        assertFalse(before.sameTarget(before.copy(detail=article.copy(sentences=listOf("다른 문장입니다.")))))
        assertFalse(before.sameTarget(before.copy(detail=article.copy(limited=true))))
    }

    @Test fun theReaderCollectsOnlyTheHeadingAndTextUsedInTheArticle() {
        val article = DetailReader("항해 이야기")
        article.add(10,0,"항해 이야기","title",true,path="title")
        article.add(15,0,"영상 재생 시간 00:03","duration",false,path="video")
        article.add(30,0,"선장은 섬과 배가 얼마나 멀리 떨어져 있는지 확인했습니다.","body",false,path="text")
        article.add(40,0,"다른 글","headline",true,path="next")
        article.add(50,0,"첫 번째 기사에 속하지 않는 새로운 내용입니다.","body",false,path="extra")
        assertNotNull(article.build())
        assertEquals(listOf("title","text"),article.visibleSources.toList())
    }

    @Test fun invalidGeometryIsNeverAcceptedAsAStableTarget() {
        for (box in listOf(searchBox.copy(left=-1),searchBox.copy(right=101),searchBox.copy(bottom=0))) {
            assertThrows(IllegalArgumentException::class.java) { focus.copy(boxes=listOf(box)) }
        }
    }
}
