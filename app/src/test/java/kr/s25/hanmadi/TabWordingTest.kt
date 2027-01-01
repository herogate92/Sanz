package kr.s25.hanmadi

import org.junit.Assert.*
import org.junit.Test

/** Everyday wording for the four clock tabs. On a phone "알람 좀 열어 줘" went to the model,
 * which pressed a button that creates an alarm group. */
class TabWordingTest {
    private val app=LauncherApp("시계",Routes.clocks.first(),"ClockPackage")
    private val catalog=AppCatalog(listOf(app,LauncherApp("전시관","org.test.gallery","A")))
    private val ready=ControlSetup.READY

    private fun tab(label:String,left:Int,selected:Boolean=false) =
        PhoneItem("r.$left",label,"tab",left,2715,left+180,2895,tap=true,selected=selected)
    // The alarm page of the phone, with the button and the switch which must stay untouched.
    private fun screen(open:String) = PhoneScreen(app.pkg,7,listOf(
        PhoneItem("r.1","그룹 만들기","button",37,1455,1403,1530,tap=true),
        PhoneItem("r.2","오전 06:00, 월요일","switch",1215,1027,1403,1455,tap=true,checkable=true,toggle=false),
        tab("알람",315,open=="알람"),tab("세계시각",525,open=="세계시각"),
        tab("스톱워치",735,open=="스톱워치"),tab("타이머",945,open=="타이머")))

    /** The tab pressed for a typed or spoken request, through the same checks as the app. */
    private fun pressed(request:String, open:String): String? {
        val plan=AutoApproval.explicitPlan(request,catalog,null,ready) as? Plan.Phone ?: return null
        if (!AutoApproval.allows(true,request,plan,catalog,null,ready,true)) return null
        val clock=TabNavigation.clock(plan.task,catalog) ?: return null
        return PhoneTurn(plan.task,screen(open),emptyList(),PhoneHistory(),null,false,"",emptySet())
            .directTab(clock)?.node?.label
    }

    @Test fun softWordsOpenTheNamedTabWithoutTheModel() {
        for (request in listOf("시계 앱에서 알람 좀 열어 줘","시계에서 알람을 좀 열어 줘","시계 앱에서 좀 알람 열어 줘",
            "시계에서 알람 탭 좀 보여 줘","시계 앱에서 알람 한번 열어 봐","시계 앱에서 알람 한 번 보여 주세요",
            "시계에서 지금 바로 알람 열어 줘","시계 앱에서 알람 빨리 좀 열어 줄래요","시계에서 알람 화면 열어 줘",
            "시계 앱에서 알람 탭으로 이동해 줘","시계에서 알람으로 들어가 줘","시계에서 알람 좀 열어 봐 줘!",
            "지금 시계 앱에서 알람 열어 줘","샌즈야, 시계 앱에서 알람 좀 열어 줘","시계 열고 알람 좀 보여 줘"))
            assertEquals(request,"알람",pressed(request,"스톱워치"))
    }

    @Test fun everyTabAcceptsTheSameWording() {
        for ((name,label) in listOf("알람" to "알람","타이머" to "타이머","스톱워치" to "스톱워치",
            "세계 시각" to "세계시각","세계 시간" to "세계시각","세계 시계" to "세계시각"))
            for (request in listOf("시계 앱에서 $name 열어 줘","시계 앱에서 $name 좀 열어 줘","시계에서 $name 화면 좀 보여 줘")) {
                val open=if (label=="스톱워치") "타이머" else "스톱워치"
                assertEquals(request,label,pressed(request,open))
            }
    }

    @Test fun theWordingShownInTheGuideWorks() {
        assertEquals("알람",pressed("시계에서 알람 좀 열어 줘","타이머"))
        assertEquals("타이머",pressed("시계 앱에서 타이머 화면 한번 보여 줘","알람"))
        assertEquals("스톱워치",pressed("시계에서 스톱워치 탭으로 이동해 줘","알람"))
        assertEquals("타이머",pressed("시계에서 타이머 좀 열어 줘","알람"))
    }

    @Test fun softWordsDoNotChangeThePlan() {
        val plain=Planner.example("시계 앱에서 알람 열어 줘",catalog)
        assertEquals(Plan.Route(listOf(Goal.Tab(TabName.ALARM))),plain)
        assertEquals(plain,Planner.example("시계 앱에서 알람 좀 열어 줘",catalog))
    }

    @Test fun anythingBeyondOpeningATabIsStillNotAShortcut() {
        for (request in listOf("시계 앱에서 알람 좀 켜 줘","시계 앱에서 알람 좀 꺼 줘","시계에서 알람 좀 추가해 줘",
            "시계에서 타이머 좀 시작해 줘","시계에서 스톱워치 좀 눌러서 시작해 줘","시계에서 알람 좀 저장해 줘",
            "시계에서 알람 좀 삭제해 줘","시계에서 알람 그룹 좀 열어 줘","시계에서 알람 소리 좀 보여 줘",
            "시계에서 6시 알람 좀 열어 줘","시계에서 알람 좀 열지 마","시계에서 알람 좀 열어 줘?",
            "시계에서 알람 좀 열어 줄 수 있어","시계에서 알람 여는 법 좀 알려 줘","시계에서 알람 좀 열고 타이머 좀 열어 줘",
            "시계에서 알람 말고 타이머 좀 열어 줘","시계에서 좀 열어 줘","알람 좀 열어 줘",
            "전시관에서 알람 좀 열어 줘","시계에서 알람 좀 좀 좀 좀 열어 줘")) {
            assertNull(request,pressed(request,"스톱워치"))
            assertNull(request,TabNavigation.clock(PhoneTask(app,request),catalog))
        }
    }

    @Test fun theOpenTabIsNotPressedAgain() {
        val request="시계 앱에서 알람 좀 열어 줘"
        assertNull(pressed(request,"알람"))
        assertTrue(TabNavigation.clock(PhoneTask(app,request),catalog)!!.reached(screen("알람")))
    }
}
