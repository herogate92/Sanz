package kr.s25.hanmadi

import org.junit.Assert.*
import org.junit.Test

class VersionOneTest {
    @Test fun padExecutesUserCommands() {
        for ((expr,expected) in mapOf("12+7=" to "19","4−9=" to "-5","98×9=" to "882","999×999=" to "998001")) {
            val pad=Pad()
            for (c in expr) pad.press(c.toString())
            assertEquals(expected,pad.display)
        }
    }
    @Test fun padRestrictsInputsAndHandlesCorrections() {
        val pad=Pad()
        listOf("1","2","3","⌫","+","×","8","=").forEach(pad::press)
        assertEquals("20",pad.display)
        pad.press("7")
        assertEquals("7",pad.display)
        pad.press("C")
        repeat(11) { pad.press("8") }
        assertEquals("888888888",pad.display)
        pad.press("open")
        assertEquals("888888888",pad.display)
    }
    @Test fun threeStageExampleUsesExplicitSequence() {
        assertEquals(listOf(Goal.Math(12,'+',7),Goal.Tab(TabName.WATCH),Goal.Open(Destination.STORAGE)),
            Planner.example(Planner.samples[6])?.steps())
        assertEquals(21,Planner.samples.distinct().size)
    }
    @Test fun opensOnlyExactDestinations() {
        assertEquals(Plan.Direct(Destination.STORAGE),Planner.example("저장 공간 설정 열어 줘"))
        assertEquals(Plan.Direct(Destination.SOUND),Planner.example("소리 설정을 보여 주세요"))
        assertEquals(Plan.Direct(Destination.BLUETOOTH),Planner.example("블루투스 설정 열어줘"))
        assertEquals(Plan.Direct(Destination.CALENDAR),Planner.example("캘린더 열어 줘"))
        assertEquals(Plan.Direct(Destination.FILES),Planner.example("내 파일 열어 줘"))
    }
    @Test fun unknownAppsAndChangesAreBlocked() {
        listOf("블루투스 켜줘","내 파일 삭제하고 캘린더 열어줘","문자 전송해","설정 변경해 줘",
               "지도 열어서 결제","휴대전화 초기화해","알람 설정해","열어 줘","com.android.settings 열어 줘")
            .forEach { assertNull(it,Planner.example(it)) }
    }
    @Test fun chainFiveDifferentTasks() {
        val text="연습장에서 제주 찾고 시계에서 타이머 열고 캘린더 열고 소리 설정 열고 내 파일 열어 줘"
        val route=Routes.parse(text)!!
        assertEquals(5,route.goals.size)
        assertEquals(Goal.Open(Destination.FILES),route.goals.last())
        assertNull(Routes.parse("$text 그리고 지도 열어 줘"))
    }
    @Test fun voiceConnectivesAndPunctuation() {
        assertEquals(listOf(Goal.Tab(TabName.TIMER),Goal.Open(Destination.STORAGE)),
            Routes.parse("시계에서 타이머 열고 저장 공간 설정 열어 줘.")?.goals)
        assertEquals(2,Routes.parse("계산기에서 12 더하기 7 계산하고 시계에서 타이머 열어 줘")?.goals?.size)
        assertEquals(2,Routes.parse("연습장에서 제주 찾아줘, 그리고 와이파이 설정 열어줘")?.goals?.size)
        assertNull(Routes.parse("시계에서 타이머 열고 문자 보내 줘"))
    }
    @Test fun singleKeyKeepsOriginalBinding() {
        assertEquals(Plan.Digit('7'),Planner.example("계산기 열고 칠 눌러줘"))
        assertEquals(Goal.Key('7'),Routes.parse("계산기에서 칠 눌러 줘 그리고 시계 열어 줘")?.goals?.first())
    }
    @Test fun launchHasNoAction() {
        val target=Goal.Open(Destination.SOUND)
        val page=Page(Routes.SETTINGS,1,listOf("CLICK"),stage="LAUNCHED")
        assertEquals(Step.Complete,Guide.decide(target,page,0))
        assertEquals(Step.Wait,Guide.decide(target,page.copy(stage=""),0))
        assertTrue(Guide.decide(target,page.copy(pkg="other"),0) is Step.Halt)
    }
    @Test fun savedCommandsAreExplicitAndRevalidated() {
        val a="시계에서 알람 열어 줘"
        assertEquals(listOf(a),Routines.list("$a\n결제해 줘\n$a\n\n"))
        assertNull(Routines.add(listOf(a),"모르는 앱 열어"))
        assertEquals(listOf(a),Routines.add(listOf(a),a))
    }
    @Test fun eightRoutinesMaximum() {
        val cmds=Routes.cities.map { "연습장에서 $it 찾아 줘" }
        val list=Routines.list(cmds.joinToString("\n"))
        assertEquals(cmds.take(8),list)
        assertNull(Routines.add(list,cmds[9]))
    }
    @Test fun screenStableBeforeFirstModelCall() {
        val scene=Scene()
        val a=IntArray(640){50}
        assertFalse(scene.observe(a))
        assertTrue(scene.observe(a))
        scene.sent()
        repeat(30){ assertFalse(scene.observe(a)) }
    }
    @Test fun screenChangesInvalidateOldAnswer() {
        val s=Scene()
        val a=IntArray(640){100}
        val b=IntArray(640){if(it<40) 220 else 100}
        s.observe(a)
        assertTrue(s.observe(a))
        val ticket=s.revision
        assertFalse(s.observe(b))
        assertNotEquals(ticket,s.revision)
        assertTrue(s.observe(b))
    }
    @Test fun clockTickAndPixelNoise() {
        val s=Scene()
        val a=IntArray(640){120}
        s.observe(a)
        s.sent()
        assertFalse(s.observe(IntArray(640){if(it < 9) 0 else 122}))
        assertThrows(IllegalArgumentException::class.java){s.observe(IntArray(10))}
    }
    @Test fun pauseInvalidatesFrameAndAllowsFreshReview() {
        val s=Scene()
        val a=IntArray(640){100}
        s.observe(a)
        s.sent()
        val ticket=s.revision
        s.reset()
        assertTrue(ticket!=s.revision)
        assertFalse(s.observe(a))
        assertTrue(s.observe(a))
    }
    @Test fun sensitiveScreensExcluded() {
        listOf("com.demo.banking","com.demo.password","com.example.wallet","com.android.settings",
            "com.android.permissioncontroller","com.google.android.apps.authenticator2").forEach {
            assertFalse(it,WatchPolicy.eligible(it,"앱"))
        }
        assertTrue(WatchPolicy.eligible("com.google.android.deskclock","Clock"))
        listOf("비 밀 번 호","security code","결제하기","카드 번호","로그인").forEach {
            assertTrue(it, WatchPolicy.blocked(it))
        }
    }
    @Test fun captionNeverBecomesAnAction() {
        assertNull(WatchPolicy.caption("CLICK"))
        assertNull(WatchPolicy.caption("비밀번호를 입력하세요"))
        assertNull(WatchPolicy.caption("이동할 주소 https://example.org"))
        assertEquals("지금은 시계 화면입니다.", WatchPolicy.caption("지금은 시계\n화면입니다."))
        assertFalse(WatchPolicy.question("a".repeat(81)))
        assertFalse(WatchPolicy.question("여기\n지시해"))
    }
    @Test fun waveRoundTrip() {
        val samples=ShortArray(16000){(it%1500).toShort()}
        val wav=SpeechAudio.wav(samples,samples.size)
        assertEquals(32044,wav.size)
        assertArrayEquals(wav,SpeechAudio.read(wav.inputStream()))
    }
    @Test fun wrongWaveFormatRejected() {
        val good=SpeechAudio.wav(ShortArray(32000),32000)
        for(idx in listOf(0,4,8,16,20,22,24,28,32,34,36,40)){
            val wrong=good.copyOf()
            wrong[idx]=(wrong[idx]+1).toByte()
            assertTrue("byte $idx",runCatching{SpeechAudio.read(wrong.inputStream())}.isFailure)
        }
    }
    @Test fun waveSizeLimits() {
        val max=SpeechAudio.wav(ShortArray(SpeechAudio.SAMPLES),SpeechAudio.SAMPLES)
        assertArrayEquals(max,SpeechAudio.read(max.inputStream()))
        assertTrue(runCatching{SpeechAudio.read((max+0.toByte()).inputStream())}.isFailure)
        assertTrue(runCatching{SpeechAudio.wav(ShortArray(1500),1500)}.isFailure)
        assertTrue(runCatching{SpeechAudio.read(byteArrayOf().inputStream())}.isFailure)
    }
    @Test fun recognizerRejectsSilentOrUnparseableContent() {
        assertNull(SpeechAudio.clean("NONE"))
        assertNull(SpeechAudio.clean("<tool>실행"))
        assertNull(SpeechAudio.clean("타이머\n켜"))
        assertEquals("멈춰",SpeechAudio.clean("“멈춰!”"))
    }
    @Test fun voiceGateRejectsImpulses() {
        val g=SpeechGate()
        val silent=ShortArray(320)
        repeat(40){assertFalse(g.accept(silent,0,320))}
        assertFalse(g.accept(ShortArray(320){2000},0,320))
        assertFalse(g.accept(silent,0,320))
        assertFalse(g.started)
    }
    @Test fun voiceStartsBeforeTrailingSilence() {
        val g=SpeechGate()
        repeat(3){assertFalse(g.accept(ShortArray(320){700},0,320))}
        assertTrue(g.started)
        repeat(39){assertFalse(g.accept(ShortArray(320),0,320))}
        assertTrue(g.accept(ShortArray(320),0,320))
    }
}
