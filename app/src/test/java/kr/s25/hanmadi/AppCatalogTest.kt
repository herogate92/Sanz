package kr.s25.hanmadi

import org.junit.Assert.*
import org.junit.Test

class AppCatalogTest {
    private val video = LauncherApp("YouTube", "com.google.android.youtube", "Home")
    private val web = LauncherApp("Chrome", "com.android.chrome", "Main")
    private val notes = LauncherApp("봄 노트", "example.notes", "Launcher")
    private val talk = LauncherApp("KakaoTalk", "com.kakao.talk", "Chat")
    private val apps = AppCatalog(listOf(video, web, notes, talk))

    @Test fun aTranslationCanOnlyMatchTheSameInstalledLauncherAndResource() {
        val label = LauncherApp.LabelSource(10200,"/data/app/example/base.apk",123)
        val original = LauncherApp("시계","com.google.android.deskclock","ClockActivity",label)
        val translated = original.copy(title="Clock")
        assertTrue(original.matchesForLaunch(translated))
        assertTrue(translated.matchesForLaunch(original))
        assertFalse(original.matchesForLaunch(translated.copy(activity="OtherAlias")))
        assertFalse(original.matchesForLaunch(translated.copy(pkg="different.clock")))
        assertFalse(original.matchesForLaunch(translated.copy(source=label.copy(uid=10201))))
        assertFalse(original.matchesForLaunch(translated.copy(source=label.copy(resource=124))))
        assertFalse(original.matchesForLaunch(original.copy(source=label.copy(apk="/data/app/update/base.apk"))))
        assertFalse(original.matchesForLaunch(translated.copy(title="은행")))
        assertFalse(notes.matchesForLaunch(notes.copy(title="Notes")))
        val literal = original.copy(source=label.copy(resource=0))
        assertFalse(literal.matchesForLaunch(literal.copy(title="Clock")))
        assertTrue(literal.matchesForLaunch(literal))
    }

    @Test fun clockVoiceAliasesRequireOneInstalledLauncher() {
        val clock = LauncherApp("Clock","com.google.android.deskclock","Main")
        val catalog = AppCatalog(listOf(clock))
        assertEquals(listOf(clock),catalog.mentioned("시계 앱에서 타이머를 열어줘"))
        assertTrue(catalog.addressed("시계 앱에서 타이머를 열어줘",clock))
        assertEquals(listOf(clock),catalog.named("시계"))
        val second = clock.copy(pkg="com.sec.android.app.clockpackage")
        assertNull(AppCatalog(listOf(clock,second)).resolve("시계열어줘"))
    }

    @Test fun installedLabelWorksWithoutAnAlias() {
        for (line in listOf("봄노트 열어 줘", "봄 노트 앱을 좀 켜 주세요!", "봄 노트 실행",
            "봄노트를 띄워줘", "봄 노트 어플 실행시켜 줘", "봄 노트 보여 줄래?")) {
            val plan = Planner.example(line, apps)
            assertEquals(line, Plan.Direct(notes), plan)
            assertTrue(plan!!.steps().isEmpty())
            assertTrue(plan.detail.contains(notes.pkg))
        }
    }

    @Test fun spokenAndEnglishNamesFindOnlyInstalledComponents() {
        assertEquals(Plan.Direct(video), Planner.example("유튜브 켜 줘", apps))
        assertEquals(Plan.Direct(video), Planner.example("YOU tube 앱 실행해줘.", apps))
        assertEquals(Plan.Direct(web), Planner.example("크롬 좀 열어줘", apps))
        assertEquals(Plan.Direct(talk), Planner.example("카톡을 실행해 주세요", apps))
        assertNull(Planner.example("유튜브 켜 줘", AppCatalog(listOf(web))))
        assertNull(Planner.decode("유튜브 켜 줘", video.pkg))
    }

    @Test fun partialNamesAreSearchOnly() {
        assertEquals(listOf(notes), apps.search("노트"))
        assertEquals(listOf(video), apps.search("유 튜"))
        assertNull(Planner.example("노트 열어 줘", apps))
        assertNull(Planner.example("유튜 열어 줘", apps))
    }

    @Test fun duplicatesNeedAnExplicitChoiceAndSelfIsHidden() {
        val other = notes.copy(pkg = "other.notes")
        val alternate = notes.copy(activity = "Second")
        val catalog = AppCatalog(listOf(notes, notes, other, alternate, notes.copy(pkg = Routes.SELF)))
        assertEquals(listOf(notes, other, alternate), catalog.matches("봄노트열어줘"))
        assertNull(Planner.example("봄 노트 열어 줘", catalog))
        val conflict = AppCatalog(listOf(video, notes.copy(title = "유튜브")))
        assertNull(Planner.example("유튜브 켜 줘", conflict))
    }

    @Test fun arbitraryPackagesAndEmbeddedActionsCannotBeOpened() {
        val unusual = AppCatalog(apps.entries + notes.copy(title = "com.example.internal", activity = "Other"))
        listOf("com.google.android.youtube 열어 줘", "com.example.internal 열어줘",
            "https://example.org 열어줘", "유튜브 말고 크롬 켜줘", "카톡에서 문자 보내줘", "봄 노트 삭제해 줘",
            "유튜브 켜지 마", "크롬 열고 결제해", "봄노트 열고 아무거나 열어 줘",
            "카톡 켜 줘 그리고 메시지 입력해 줘").forEach { assertNull(it, Planner.example(it, unusual)) }
    }

    @Test fun chainIncludesOnlyOpenStepsForInstalledApps() {
        val route = Planner.example("봄노트 열고 크롬 켜고 유튜브 실행해 줘", apps)!!
        assertEquals(listOf(Goal.Open(notes), Goal.Open(web), Goal.Open(video)), route.steps())
        val step = route.steps().first()
        assertEquals(listOf(notes.pkg), Routes.packages(step))
        val page = Page(notes.pkg, 4, listOf("CLICK"), stage = "LAUNCHED")
        assertEquals(Step.Complete, Guide.decide(step, page, 0))
        assertTrue(Guide.decide(step, page.copy(pkg = web.pkg), 0) is Step.Halt)
        assertNull(Planner.example("크롬 열고 Chrome 실행해 줘", apps))
    }

    @Test fun installedAppsRoundTripThroughEditorAndStorage() {
        val draft = RoutineDraft("봄 노트 열어 줘", apps)
        assertTrue(draft.append("카톡 켜 줘"))
        assertTrue(draft.append("시계에서 타이머 열어 줘"))
        assertTrue(draft.move(2, -1))
        val line = draft.command!!
        val saved = Routines.add(emptyList(), line, apps)!!
        assertEquals(listOf(line), Routines.list(saved.single(), apps))
        assertEquals(draft.steps, RoutineDraft(line, apps).steps)
        assertNull(Planner.example(line, AppCatalog(listOf(talk))))
        assertNull(Routines.add(emptyList(), line, AppCatalog.EMPTY))
    }

    @Test fun legacyActionsAndTheirBoundariesSurvive() {
        for (sample in Planner.samples) assertEquals(sample, Planner.example(sample), Planner.example(sample, apps))
        assertEquals(Plan.Digit('7'), Planner.example("계산기 열고 칠 눌러 줘", apps))
        assertEquals(listOf(Goal.Tab(TabName.TIMER)), Planner.example("시계 열고 타이머 열어줘", apps)?.steps())
        assertEquals(listOf(Goal.Math(12,'+',7)), Planner.example("계산기 열고 12+7 계산해줘", apps)?.steps())
        val samsung = LauncherApp("삼성 노트", "com.samsung.android.app.notes", "Main")
        assertEquals(listOf(Goal.Open(web), Goal.Open(samsung)),
            Planner.example("크롬 열고 삼성 노트 열어 줘", AppCatalog(listOf(web,samsung)))?.steps())
    }

    @Test fun editingOrExpiryRevokesTheChosenLauncher() {
        val review = Review()
        review.present(review.invalidate(), Plan.Direct(web), 0)
        review.invalidate()
        assertNull(review.consume(1))
        review.present(review.invalidate(), Plan.Direct(video), 2)
        assertNull(review.consume(30002))
    }
}
