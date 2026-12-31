package kr.s25.hanmadi

import org.junit.Assert.*
import org.junit.Test

class AutoApprovalTest {
    private val demo = LauncherApp("나래톡","kr.s25.phonefixture","Fixture")
    private val video = LauncherApp("YouTube","com.google.android.youtube","Watch")
    private val apps = AppCatalog(listOf(demo,video))
    private val request = "나래톡에서 가장 최근 뉴스 요약해 줘"
    private val ready = ControlSetup.READY
    private fun approve(text: String=request, target: LauncherApp=demo, enabled: Boolean=true,
                        setup: ControlSetup=ready, live: ControlSetup=ready, picked: LauncherApp?=null,
                        catalog: AppCatalog=apps, connected: Boolean=true,
                        plan: Plan=Plan.Phone(PhoneTask(target,text),setup)) =
        AutoApproval.allows(enabled,text,plan,catalog,picked,live,connected)

    @Test fun optInRequiresFreshReadinessAndExactRequest() {
        assertTrue(approve())
        assertFalse(approve(enabled=false))
        assertFalse(approve(connected=false))
        assertFalse(approve(plan=Plan.Phone(PhoneTask(demo,"나래톡에서 피드 보여 줘"),ready)))
        for (state in ControlSetup.entries - ready) {
            assertFalse(approve(setup=state))
            assertFalse(approve(live=state))
        }
    }

    @Test fun namedLaunchAndSearchCanStartWithoutAnotherTap() {
        assertTrue(approve("나래톡 열어 줘",plan=Plan.Direct(demo)))
        assertTrue(approve("유튜브에서 고양이 검색해 줘",video))
        assertTrue(approve("나래톡 실행해서 내 피드 보여 줘"))
        assertTrue(approve("나래톡에서 나에게 안녕 보내 줘"))
        assertFalse(approve("나래톡 열어 줘",plan=Plan.Direct(video)))
        assertFalse(approve("나래톡에서 피드 보여 줘",plan=Plan.Direct(demo)))
    }

    @Test fun explicitRouteRequiresNoModelGuessAndDoesNotUpgradeOpenToControl() {
        assertEquals(Plan.Direct(demo),AutoApproval.explicitPlan("나래톡 열어 줘",apps,null,ControlSetup.ACCESS))
        assertEquals(Plan.Phone(PhoneTask(demo,request),ready),AutoApproval.explicitPlan(request,apps,null,ready))
        assertNull(AutoApproval.explicitPlan(request,apps,null,ControlSetup.ACCESS))
        assertNull(AutoApproval.explicitPlan("내 피드 보여 줘",apps,null,ready))
        assertNull(AutoApproval.explicitPlan("나래톡에서 유튜브 열어 줘",apps,demo,ready))
        assertNull(AutoApproval.explicitPlan("친구가 나래톡에서 말한 걸 보여 줘",apps,null,ready))
    }

    @Test fun pickerBindsAnUnqualifiedRequestOnlyToThatApp() {
        val goal = "가장 최근 뉴스 요약해 줘"
        assertFalse(approve(goal))
        assertTrue(approve(goal,picked=demo))
        assertFalse(approve(goal,picked=video))
        assertFalse(approve("유튜브에서 고양이 검색해 줘",picked=demo))
        assertFalse(AutoApproval.targets("나래톡에서 뉴스 찾아 줘",demo,AppCatalog.EMPTY,demo))
    }

    @Test fun ambiguousOrIncidentalNamesAreNotConsent() {
        assertFalse(approve(catalog=AppCatalog(listOf(demo,demo.copy(pkg="clone.app")))))
        assertFalse(approve("나래톡에서 유튜브 보여 줘"))
        assertFalse(approve("새나래톡에서 뉴스 찾아 줘"))
        assertFalse(approve("나래톡방에서 뉴스 찾아 줘"))
        assertFalse(approve("친구한테 나래톡에서 뉴스 찾아 줘"))
        assertFalse(approve("나래톡에서 뉴스 찾아 줘?"))
        assertFalse(approve("나래톡에서 무슨 일이야"))
    }

    @Test fun dangerousOrNegativeRequestsStayManual() {
        for (goal in listOf("결제해 줘","권한 허용 눌러 줘","로그인 화면 열어 줘","앱 설치해 줘","삭제 버튼 눌러 줘",
            "다운로드 눌러 줘","요약하지 말아 줘","뉴스 말고 다른 것 찾아 줘","비밀번호 보여 줘","공유 눌러 줘"))
            assertFalse(goal,approve("나래톡에서 $goal"))
        val bank = LauncherApp("은행","mobile.bank","Launcher")
        assertFalse(approve("은행 열어 줘",bank,catalog=AppCatalog(listOf(bank)),plan=Plan.Direct(bank)))
    }

    @Test fun aModelGuessCannotStartALegacyCommandOrChangeASetting() {
        val timer = "시계에서 타이머 열어 줘"
        val route = requireNotNull(Planner.example(timer,apps))
        assertTrue(approve(timer,plan=route))
        assertFalse(approve(timer,plan=route,connected=false))
        assertFalse(approve("타이머 쓰는 법 알려 줘",plan=route))
        assertFalse(approve("와이파이 설정 열어 줘",plan=Plan.Wifi))
        assertFalse(approve("계산기에서 7 눌러 줘",plan=Plan.Digit('7')))
        val multi = Planner.samples[5]
        assertFalse(approve(multi,plan=requireNotNull(Planner.example(multi,apps))))
    }

    @Test fun scriptedSearchBindsTheTextAndRequiresSetup() {
        val query = "고양이 검색해 줘"
        val mission = requireNotNull(AppMission.create(video,query))
        val plan = Plan.Control(mission)
        assertTrue(approve("유튜브에서 $query",plan=plan))
        assertTrue(approve(query,picked=video,plan=plan))
        assertFalse(approve("유튜브에서 강아지 검색해 줘",plan=plan))
        assertFalse(approve(query,picked=video,plan=plan.copy(setup=ControlSetup.ACCESS)))
    }
}
