package kr.s25.hanmadi

import org.junit.Assert.*
import org.junit.Test

class AppMissionTest {
    private val app = LauncherApp("책마루","example.bookcase","Library")
    private val video = LauncherApp("YouTube","com.google.android.youtube","Player")
    private val apps = AppCatalog(listOf(app,video))
    private val search = AppMission.create(app,"고양이 검색해 줘")!!
    private val tap = Move(MoveKind.TAP,"검색","search button")
    private val enter = Move(MoveKind.FILL,"검색어","search field")
    private val submit = Move(MoveKind.SUBMIT,"검색","search field")
    private val first = AppFrame(app.pkg,1,1,listOf(tap),false,emptyList())
    private val field = first.copy(stamp=2,choices=listOf(enter))
    private val typed = field.copy(stamp=3,filled=true,choices=listOf(submit))
    private val results = first.copy(stamp=4,choices=emptyList(),results=true)
    private val book = AppMission.create(app,"고양이 검색하고 고양이 이야기 열어 줘")!!
    private val exact = Move(MoveKind.TAP,"고양이 이야기","row 3")
    private val similar = Move(MoveKind.TAP,"고양이 이야기 모음","row 1")

    @Test fun reviewedSearchAndTitleAreSeparate() {
        assertEquals("고양이",book.query)
        assertEquals("고양이 이야기",book.resultTitle)
        assertTrue(book.detail.contains("‘고양이 이야기’"))
        assertNull(search.resultTitle)
        assertEquals("서울의 밤",AppMission.create(app,"야경 검색한 뒤 ‘서울의 밤’을 열어 줘")?.resultTitle)
        assertEquals("노을",AppMission.create(app,"야경 찾고 노을 눌러 줘")?.resultTitle)
        assertNull(AppMission.create(app,"야경 검색하고 결제 버튼 열어 줘"))
    }

    @Test fun exactTitleWinsIndependentOfOrderingAndStopsOnDuplicates() {
        val shorter = exact.copy(label="고양이",screenLabel="고양이",identity="row 2")
        for (rows in listOf(listOf(similar,shorter,exact),listOf(exact,shorter,similar))) {
            assertEquals(listOf(exact),MissionPolicy.relevant(book,rows,true))
            assertTrue(MissionPolicy.relevant(book,rows+exact.copy(identity="row 4"),true).isEmpty())
        }
        assertTrue(MissionPolicy.relevant(book,listOf(shorter,similar,tap),true).isEmpty())
    }

    @Test fun noResultClicksOnAutocompleteOrOtherWindows() {
        val session = MissionProgress(book)
        for (frame in listOf(first.copy(choices=listOf(exact)),results.copy(choices=listOf(similar)),
            results.copy(choices=listOf(exact,similar)),results.copy(pkg="wrong",choices=listOf(exact)))) {
            assertFalse(session.issue(frame,frame,frame.choices.first()))
        }
        assertEquals(listOf(submit),MissionPolicy.relevant(book,listOf(exact,submit),false))
        assertTrue(MissionPolicy.relevant(book,listOf(exact),false).isEmpty())
    }

    @Test fun askForVisualApprovalOfTheExactResult() {
        val page = results.copy(choices=listOf(exact))
        assertTrue(MissionPolicy.prompt(book,page,listOf(tap,enter,submit)).contains(exact.label))
        assertEquals(exact,MissionPolicy.pick(book,"TAP",page))
        assertNull(MissionPolicy.pick(book,"1",page))
        assertNull(MissionPolicy.pick(book,"TAP",page.copy(choices=listOf(similar))))
        assertNull(MissionPolicy.pick(book,"STOP",page))
    }

    @Test fun oneSearchStepKeepsTheQueryButOmitsFutureActionsAndHistory() {
        for (frame in listOf(first,field,typed)) {
            val prompt = MissionPolicy.prompt(book,frame,listOf(similar))
            assertTrue(prompt.contains("고양이"))
            assertFalse(prompt.contains(exact.label))
            assertFalse(prompt.contains("Already performed"))
            assertTrue(prompt.contains("STOP"))
            assertEquals(frame.choices.single(),MissionPolicy.pick(book,"1",frame))
            assertNull(MissionPolicy.pick(book,"검색어 입력",frame))
            assertNull(MissionPolicy.pick(book,"1 2",frame))
        }
    }

    @Test fun multipleOptionsRetainTheirSeparateNumbersAndTheGoal() {
        val options = first.copy(choices=listOf(tap,enter))
        val prompt = MissionPolicy.prompt(book,options,listOf(tap))
        assertTrue(prompt.contains(book.goal))
        assertTrue(prompt.contains("2 type"))
        assertEquals(enter,MissionPolicy.pick(book,"2",options))
        assertNull(MissionPolicy.pick(book,"3",options))
    }

    @Test fun onlyLiveSearchListsRequireAnExtraSettlingInterval() {
        assertEquals(0L,field.settleMs)
        assertEquals(0L,typed.settleMs)
        assertEquals(400L,field.copy(searchList=true).settleMs)
        assertEquals(800L,typed.copy(searchList=true).settleMs)
        assertEquals(0L,typed.copy(searchList=true,serverError=true).settleMs)
        assertEquals(0L,results.copy(searchList=true).settleMs)
    }

    @Test fun namedSearchCompletesOnlyAfterTheLastVisibleTransition() {
        val session = MissionProgress(book)
        val list = results.copy(choices=listOf(exact))
        assertTrue(session.issue(typed,typed,submit))
        assertTrue(session.observed(list))
        assertNull(session.completion(list))
        assertTrue(session.issue(list,list,exact))
        assertFalse(session.observed(list))
        assertNull(session.completion(list))
        val detail = first.copy(stamp=5,choices=emptyList())
        assertTrue(session.observed(detail))
        assertTrue(session.completion(detail)!!.contains(exact.label))
    }

    @Test fun stopAtMissingResultWithoutSearchingAgain() {
        val session = MissionProgress(book)
        assertTrue(session.issue(typed,typed,submit))
        assertTrue(session.observed(results))
        assertTrue(session.completion(results)!!.contains("멈췄어요"))
        assertFalse(session.issue(typed,typed,submit))
    }

    @Test fun untitledGridNeedsSubmissionMatchingFieldAndAnExactResultOutsideTheEditor() {
        val rows = listOf(similar,exact)
        assertTrue(MissionPolicy.namedList(book,true,true,false,rows))
        assertFalse(MissionPolicy.namedList(book,false,true,false,rows))
        assertFalse(MissionPolicy.namedList(book,true,true,true,rows))
        assertFalse(MissionPolicy.namedList(book,true,false,false,rows))
        assertFalse(MissionPolicy.namedList(book,true,true,false,listOf(similar)))
        assertFalse(MissionPolicy.namedList(search,true,true,false,rows))
    }

    @Test fun aSubmissionAloneCannotTurnAnUnchangedPageIntoResults() {
        val session = MissionProgress(book)
        assertFalse(session.submitted)
        assertTrue(session.issue(typed,typed,submit))
        assertTrue(session.submitted)
        assertFalse(session.observed(typed.copy(choices=listOf(exact),results=true)))
        assertTrue(session.waiting)
        assertTrue(session.observed(results.copy(choices=listOf(exact))))
    }

    @Test fun localLauncherNameAndSpokenAlias() {
        for (text in listOf("유튜브에서 고양이 검색해 줘","유튜브 앱 열고 고양이 검색해 줘","YouTube 켜고 고양이 검색해 줘")) {
            val (targets,goal) = AppMission.split(text,apps)!!
            assertEquals(listOf(video),targets)
            assertEquals("고양이",AppMission.create(targets.single(),goal)?.query)
        }
        assertNull(AppMission.split("없는 앱에서 검색",apps))
        assertNull(AppMission.split("com.google.android.youtube에서 검색",apps))
        assertEquals(Plan.Direct(video),Planner.example("유튜브 열어 줘",apps))
        assertNull(Planner.example("유튜브에서 고양이 검색해 줘",apps))
    }

    @Test fun ambiguousLaunchersRequireChoice() {
        val other = video.copy(pkg="other.video")
        val same = AppCatalog(listOf(video,other))
        assertEquals(2,AppMission.split("YouTube에서 홈 열어 줘",same)!!.first.size)
    }

    @Test fun aSearchCanOnlyEnterTheReviewedPhrase() {
        val goal = AppMission.create(video,"‘서울 야경’ 검색해 줘")!!
        assertEquals("서울 야경",goal.query)
        assertTrue(goal.searchOnly)
        assertTrue(goal.detail.contains("서울 야경"))
        assertNull(AppMission.create(app,"인기 탭 열어 줘")!!.query)
        assertNull(AppMission.create(app,"검색창 열어 줘")!!.query)
        assertNull(AppMission.create(app,"https://example.com 검색해 줘"))
        assertNull(AppMission.create(app,"user@example.com 검색해 줘"))
        assertNull(AppMission.create(app,"010-1234-5678 검색해 줘"))
        assertNull(AppMission.create(app,"고양이\n검색해 줘"))
    }

    @Test fun sensitivePackagesAndIntentAreExcluded() {
        for (pkg in listOf(Routes.SELF,Routes.SETTINGS,"com.android.permissioncontroller","org.my.bank","my.wallet",
            "com.android.contacts","example.authenticator","sample.passwordmanager")) {
            assertNull(pkg,AppMission.create(app.copy(pkg=pkg),"홈으로 이동해 줘"))
        }
        for (goal in listOf("주문해 줘","삭제해 줘","돈 보내 줘","권한 허용","로그인해 줘","결제해 줘",
                "주소 수정해 줘","비밀번호 검색해 줘","인증번호 입력해","초기화","계정 열기","설치해 줘","열지 마")) {
            assertNull(goal,AppMission.create(app,goal))
        }
    }

    @Test fun onlyRelevantControlsEnterTheMenu() {
        assertEquals("검색",MissionPolicy.label(search,"Search"))
        assertNull(MissionPolicy.label(search,"홈"))
        assertNull(MissionPolicy.label(search,"고양이 이야기"))
        val open = AppMission.create(app,"고양이 검색하고 첫 번째 이야기 열어 줘")!!
        assertEquals("고양이 이야기",MissionPolicy.label(open,"고양이 이야기"))
        val tab = AppMission.create(app,"동물도감 탭 열어 줘")!!
        assertEquals("동물도감",MissionPolicy.label(tab,"동물도감"))
        for (text in listOf("송 금","보내기","로그인","검색 후 삭제","Pay","ALLOW","Delete","확인","Subscribe",
            "Share","결제하기","Search and send","Tap 2 now","<secret>","https://example.com")) {
            assertNull(text,MissionPolicy.label(tab,text))
        }
    }

    @Test fun modelCannotSupplyToolsCoordinatesKeysOrOutOfRangeChoices() {
        assertEquals(tap,MissionPolicy.pick(search," 1\n",first))
        for (code in listOf("0","2","01","1 2","tap 1","1.","1\nSTOP","1,1","-1","<action>1","TYPE foo",
            "ADB","[2,3]","DONE","STOP","999999","tap(100,20)")) assertNull(code,MissionPolicy.pick(search,code,first))
        val prompt = MissionPolicy.prompt(search,first,emptyList())
        assertTrue(prompt.contains("고양이"))
        assertTrue(prompt.contains("1 tap 검색"))
        assertFalse(prompt.contains(tap.identity))
        assertFalse(prompt.contains(app.pkg))
    }

    @Test fun oneNamedTabRequiresAnExplicitVisualDecision() {
        val nav = AppMission.create(app,"스톱워치 탭 열어 줘")!!
        val watch = Move(MoveKind.TAP,MissionPolicy.label(nav,"Stopwatch")!!,"tab-id","Stopwatch")
        val timer = first.copy(choices=listOf(watch),selected=listOf("타이머"))
        val prompt = MissionPolicy.prompt(nav,timer,emptyList())
        assertTrue(prompt.contains("Stopwatch (스톱워치)"))
        assertTrue(prompt.contains("타이머"))
        assertFalse(prompt.contains(watch.identity))
        assertEquals(watch,MissionPolicy.pick(nav," TAP\n",timer))
        for (code in listOf("1","3","tap","TAP 1","TAP\nSTOP","DONE","STOP",""))
            assertNull(code,MissionPolicy.pick(nav,code,timer))
    }

    @Test fun singleTapCodeCannotSelectOtherControls() {
        val nav = AppMission.create(app,"메뉴 열고 인기 탭 열어 줘")!!
        val menu = Move(MoveKind.TAP,"메뉴","menu")
        val popular = Move(MoveKind.TAP,"인기","popular")
        for (options in listOf(listOf(menu),listOf(menu,popular))) {
            val page = first.copy(choices=options)
            assertNull(MissionPolicy.pick(nav,"TAP",page))
            assertEquals(menu,MissionPolicy.pick(nav,"1",page))
        }
        for (page in listOf(first,field,typed)) {
            assertNull(MissionPolicy.pick(search,"TAP",page))
            assertEquals(page.choices.single(),MissionPolicy.pick(search,"1",page))
        }
    }

    @Test fun changingTheOnScreenNameInvalidatesTheDecisionAndCannotPermitARepeat() {
        val session = MissionProgress(search)
        val localized = tap.copy(screenLabel="Search")
        val changed = first.copy(choices=listOf(localized))
        assertFalse(session.issue(first,changed,tap))
        assertTrue(session.issue(first,first,tap))
        assertTrue(session.observed(changed))
        assertFalse(session.issue(changed,changed,localized))
    }

    @Test fun onlyStandaloneServerMessagesAreRecognized() {
        assertTrue(MissionPolicy.isServerError("There was a problem with the server [400]"))
        assertTrue(MissionPolicy.isServerError("서버에 문제가 발생했습니다. [503]"))
        assertFalse(MissionPolicy.isServerError("There was a problem with the server [200]"))
        assertFalse(MissionPolicy.isServerError("How to fix There was a problem with the server [400]"))
    }

    @Test fun aServerErrorAfterSubmittingStopsTheMissionWithoutClaimingResults() {
        val session = MissionProgress(search)
        assertNull(session.completion(first.copy(serverError=true)))
        assertTrue(session.issue(typed,typed,submit))
        val failed = results.copy(serverError=true)
        assertNull(session.completion(failed))
        assertTrue(session.observed(failed))
        assertTrue(session.completion(failed)!!.contains("서버 오류"))
        assertFalse(session.issue(typed,typed,submit))
    }

    @Test fun incompleteLaunchWaitsWithoutIssuingOrRetryingAnyAction() {
        val session = MissionProgress(search)
        val splash = first.copy(choices=emptyList())
        assertTrue(session.awaitingLaunch(null))
        assertTrue(session.awaitingLaunch(splash))
        assertFalse(session.awaitingLaunch(splash.copy(pkg="other")))
        assertFalse(session.awaitingLaunch(results))
        assertFalse(session.awaitingLaunch(first))
        assertTrue(session.history.isEmpty())
        assertTrue(session.issue(first,first,tap))
        assertFalse(session.awaitingLaunch(null))
        assertFalse(session.awaitingLaunch(splash))
        assertFalse(session.issue(first,first,tap))
    }

    @Test fun aSelectedTabWithNoOtherButtonsCanCompleteAtLaunch() {
        val session = MissionProgress(AppMission.create(app,"타이머 탭 열어 줘")!!)
        val page = first.copy(choices=emptyList(),selected=listOf("타이머"))
        assertFalse(session.awaitingLaunch(page))
        assertNotNull(session.completion(page))
        assertTrue(session.history.isEmpty())
    }

    @Test fun noStaleMoveAfterScreenWindowOrAppChanges() {
        val session = MissionProgress(search)
        for (other in listOf(first.copy(pkg="elsewhere"),first.copy(window=5),first.copy(stamp=7),
            first.copy(choices=listOf(tap.copy(identity="moved"))),first.copy(selected=listOf("홈")))) {
            assertFalse(session.issue(first,other,tap))
        }
        assertFalse(session.issue(first,first,enter))
        assertTrue(session.history.isEmpty())
    }

    @Test fun waitsForChangesAndNeverRepeatsAnUncertainAction() {
        val session = MissionProgress(search)
        assertTrue(session.issue(first,first,tap))
        assertFalse(session.observed(first))
        assertFalse(session.observed(field.copy(pkg="other")))
        assertFalse(session.issue(first,first,tap))
        assertTrue(session.observed(field))
        assertFalse(session.issue(first,first,tap))
        assertTrue(session.issue(field,field,enter))
        assertFalse(session.observed(field.copy(stamp=4)))
        assertTrue(session.observed(typed))
        assertFalse(session.issue(field,field,enter))
        assertTrue(session.issue(typed,typed,submit))
        assertTrue(session.observed(results))
        assertNotNull(session.completion(results))
        assertFalse(session.issue(typed,typed,submit))
    }

    @Test fun directSearchStopsAtResultsAndDoesNotGoHome() {
        assertNotNull(MissionProgress(search).completion(results))
        val more = AppMission.create(app,"고양이 검색하고 고양이 이야기 열어 줘")!!
        assertNull(MissionProgress(more).completion(results))
        val nav = AppMission.create(app,"취침 시간 탭 열어 줘")!!
        assertNull(MissionProgress(nav).completion(first.copy(selected=listOf("시계"))))
        assertNotNull(MissionProgress(nav).completion(first.copy(selected=listOf("취침시간"))))
    }

    @Test fun noTypingOutsideExplicitSearch() {
        val session = MissionProgress(AppMission.create(app,"인기 탭 열어 줘")!!)
        assertFalse(session.issue(field,field,enter))
        assertFalse(session.issue(typed,typed,submit))
        assertFalse(MissionProgress(search).issue(typed.copy(filled=false),typed.copy(filled=false),submit))
    }

    @Test fun searchInputAndActionLabelsHaveDifferentRoles() {
        assertTrue(MissionPolicy.searchField("search_edit_text Search downloads"))
        assertTrue(MissionPolicy.searchField("search_src_text 오프라인 저장 동영상 검색"))
        assertTrue(MissionPolicy.dangerous("Download"))
        assertTrue(MissionPolicy.dangerous("voice_search"))
        for (s in listOf("url_bar search", "comment search", "인증 번호 검색", "메시지 검색", "음성 검색", "검색 전송"))
            assertFalse(s,MissionPolicy.searchField(s))
    }

    @Test fun visibleTargetsExcludeUnrelatedShortcutsAndStopAtFinalTap() {
        val nav = AppMission.create(app,"둘러보기 열고 인기 눌러 줘")!!
        val browse = Move(MoveKind.TAP,"둘러보기","browse")
        val popular = Move(MoveKind.TAP,"인기","trending")
        val other = Move(MoveKind.TAP,"추천","recommended")
        val home = first.copy(choices=MissionPolicy.relevant(nav,listOf(tap,other,browse),false))
        val menu = field.copy(choices=MissionPolicy.relevant(nav,listOf(tap,other,popular),false))
        assertEquals(listOf(browse),home.choices)
        assertEquals(listOf(popular),menu.choices)
        assertTrue(MissionPolicy.relevant(nav,listOf(other,popular,popular.copy(identity="second")),false).isEmpty())
        val progress = MissionProgress(nav)
        assertTrue(progress.issue(home,home,browse))
        assertTrue(progress.observed(menu))
        assertNull(progress.completion(menu))
        assertTrue(progress.issue(menu,menu,popular))
        assertNull(progress.completion(menu))
        assertTrue(progress.observed(results))
        assertNotNull(progress.completion(results))
    }

    @Test fun searchStagesDoNotEndAtSearchButtonOrResubmit() {
        val short = AppMission.create(app,"고양이 검색")!!
        val progress = MissionProgress(short)
        assertTrue(progress.issue(first,first,tap))
        assertTrue(progress.observed(field))
        assertNull(progress.completion(field.copy(selected=listOf("검색"))))
        assertEquals(listOf(enter),MissionPolicy.relevant(short,listOf(tap,enter),false))
        assertEquals(listOf(submit),MissionPolicy.relevant(short,listOf(tap,submit),false))
        val more = AppMission.create(app,"고양이 검색하고 고양이 이야기 열어 줘")!!
        val story = Move(MoveKind.TAP,"고양이 이야기","item")
        assertEquals(listOf(story),MissionPolicy.relevant(more,listOf(tap,enter,submit,story),true))
    }

    @Test fun spokenSearchParticlesAndLiteralPhrases() {
        for ((phrase,expected) in listOf("서울을" to "서울","고양이를" to "고양이","노을" to "노을",
                "‘샤를’을" to "샤를","\"서울을\"" to "서울을","수요일" to "수요일")) {
            val (_,goal) = AppMission.split("유튜브 켜서 $phrase 검색해 줘",apps)!!
            assertEquals(expected,AppMission.create(video,goal)?.query)
        }
    }

    @Test fun scrollDirectionAndLocalizedTabs() {
        val down = Move(MoveKind.DOWN,"아래","list")
        val up = Move(MoveKind.UP,"위","list")
        val scroll = AppMission.create(app,"화면을 아래로 한 번 내려 줘")!!
        assertEquals(listOf(down),MissionPolicy.relevant(scroll,listOf(tap,up,down),false))
        assertTrue(MissionPolicy.relevant(scroll,listOf(tap,up),false).isEmpty())
        val nav = AppMission.create(video,"쇼츠 탭 열어 줘")!!
        val shorts = Move(MoveKind.TAP,"Shorts","shorts")
        assertEquals(listOf(shorts),MissionPolicy.relevant(nav,listOf(tap,shorts,down),false))
        assertNotNull(MissionProgress(nav).completion(first.copy(pkg=video.pkg,selected=listOf("Shorts"))))
    }

    @Test fun setupIdentifiesOneMissingRequirementAtATime() {
        assertEquals(ControlSetup.UNSUPPORTED,ControlSetup.next(33,true,true,true))
        assertEquals(ControlSetup.IMPORT,ControlSetup.next(34,false,false,false))
        assertEquals(ControlSetup.IMPORT,ControlSetup.next(37,false,true,true))
        assertEquals(ControlSetup.ENABLE,ControlSetup.next(37,true,false,false))
        assertEquals(ControlSetup.ACCESS,ControlSetup.next(37,true,true,false))
        assertEquals(ControlSetup.READY,ControlSetup.next(34,true,true,true))
    }

    @Test fun permissionScreenNeverBecomesAnExecutionApproval() {
        for (shown in ControlSetup.entries) for (actual in ControlSetup.entries) {
            assertEquals(shown == ControlSetup.READY && actual == ControlSetup.READY,
                Plan.Control(search,shown).mayStart(actual))
        }
    }

    @Test fun convertingAnOpenRequestRequiresANewApproval() {
        val review = Review()
        val first = review.invalidate()
        val launch = Plan.Direct(app)
        assertTrue(review.present(first,launch,0))
        assertEquals(launch,review.consume(1))
        assertNull(review.consume(2))
        assertFalse(review.present(first,Plan.Control(search),3))
        val next = review.invalidate()
        assertTrue(review.present(next,Plan.Control(search),4))
        assertTrue(review.consume(5) is Plan.Control)
        assertNull(review.consume(6))
    }

    @Test fun operationLimitAndApprovalExpiry() {
        val move = Move(MoveKind.DOWN,"아래","left list")
        val session = MissionProgress(AppMission.create(app,"인기 글이 나올 때까지 스크롤해 줘")!!)
        repeat(AppMission.LIMIT) { index ->
            val page = first.copy(stamp=index,choices=listOf(move))
            assertTrue(session.observed(page))
            assertTrue(session.issue(page,page,move))
        }
        val last = first.copy(stamp=40,choices=listOf(move))
        assertTrue(session.observed(last))
        assertFalse(session.issue(last,last,move))
        val review = Review()
        review.present(review.invalidate(),Plan.Control(search),0)
        assertNull(review.consume(30_000))
        review.present(review.invalidate(),Plan.Control(search),0)
        review.invalidate()
        assertNull(review.consume(1))
    }
}
