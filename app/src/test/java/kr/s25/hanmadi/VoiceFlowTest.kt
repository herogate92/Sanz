package kr.s25.hanmadi

import org.junit.Assert.*
import org.junit.Test

class VoiceFlowTest {
    private val clock=LauncherApp("시계",Routes.clocks.first(),"Clock")
    private val apps=AppCatalog(listOf(clock,LauncherApp("동영상","example.video","Main")))
    private fun SpeechGate.push(value: Int,frames: Int=1): Boolean {
        val buf=ShortArray(320){ value.toShort() }
        repeat(frames) { if (accept(buf,0,buf.size)) return true }
        return false
    }

    @Test fun weakStartsCannotCloseTheMicWhileTheUserIsGettingReady() {
        val g=SpeechGate(adaptToRoom=true)
        repeat(13) { g.push(490);g.push(160) }
        assertFalse(g.push(560,4))
        assertFalse(g.push(140,40))
        assertFalse(g.complete)
        assertFalse(g.push(1860,40))
        assertTrue(g.push(100,40))
    }

    @Test fun startupSoundFollowedBySilenceCannotConsumeTheFirstCommand() {
        for (noise in listOf(630,1250)) {
            val g=SpeechGate(adaptToRoom=true)
            g.push(110,5)
            g.push(noise,30)
            assertFalse(g.push(130,39))
            assertFalse(g.complete)
            assertFalse(g.push(1950,45))
            assertFalse(g.previewReady)
            assertFalse(g.push(130,39))
            assertTrue(g.push(130))
        }
    }

    @Test fun startupGuardIsBoundedAndDoesNotSlowDownClearSpeech() {
        val uncertain=SpeechGate(adaptToRoom=true)
        uncertain.push(145,4)
        uncertain.push(840,13)
        assertFalse(uncertain.push(125,72))
        assertTrue(uncertain.push(125))
        val clear=SpeechGate(adaptToRoom=true)
        clear.push(145,4)
        clear.push(1650,23)
        assertFalse(clear.push(125,25))
        assertTrue(clear.push(125))
    }

    @Test fun changingRoomSoundAfterLoudSpeechCanEnd() {
        val gate=SpeechGate(adaptToRoom=true)
        repeat(20){ gate.push(230);gate.push(570) }
        assertFalse(gate.push(2050,50))
        repeat(25){assertFalse(gate.push(if(it%3==1) 820 else 440))}
        assertTrue(gate.push(815))
    }

    @Test fun quietRoomAgainMakesSoftCorrectionsAudible() {
        val gate=SpeechGate(adaptToRoom=true)
        repeat(20){ gate.push(230);gate.push(570) }
        gate.push(2300,40)
        gate.push(90,20)
        assertTrue(gate.previewReady)
        gate.push(350,3)
        assertFalse(gate.previewReady)
        assertFalse(gate.push(110,39))
        assertTrue(gate.push(110))
    }

    private fun changingBackground(accentFrames: Int=5, paused: Boolean=true): SpeechGate {
        val gate=SpeechGate(adaptToRoom=true)
        gate.push(115,14)
        if (paused) {
            gate.push(310,4)
            gate.push(135,22) // 440 ms gap selects the 800 ms endpoint
        } else {
            repeat(13) { gate.push(310);gate.push(135) }
        }
        gate.push(4800,accentFrames)
        gate.push(1900,12)
        gate.push(1400,22)
        return gate
    }

    @Test fun fluctuatingNoiseReturningAfterLoudSpeechDoesNotRestartTheTurn() {
        for ((paused,frames) in listOf(false to 26,true to 40)) {
            val gate=changingBackground(paused=paused)
            repeat(5) { assertFalse(gate.push(720)) }
            assertFalse(gate.previewReady)
            repeat(frames-6) { assertFalse(gate.push(if(it%3==0) 1040 else 350)) }
            assertTrue(gate.previewReady)
            assertTrue(gate.push(980))
        }
    }

    @Test fun aShortClickCannotMakeTheGateDropTheRestOfTheSentence() {
        val g=changingBackground(accentFrames=1)
        repeat(40) { assertFalse(g.push(580)) }
        assertFalse(g.previewReady)
    }

    @Test fun aCorrectionAfterStrongSpeechOverridesTheProvisionalTranscript() {
        for ((gap,voice) in listOf(600 to 1460,100 to 345)) {
            val g=changingBackground()
            g.push(gap,20)
            assertTrue(g.previewReady)
            assertFalse(g.push(voice,4))
            assertFalse(g.previewReady)
            assertFalse(g.push(100,39))
            assertTrue(g.push(100))
        }
    }

    @Test fun prefixCannotBeUsedUntilItIncludesPaddingAfterTheLastWord() {
        val gate=SpeechGate()
        gate.push(900,50)
        val end=16000
        assertFalse(gate.coversSpeech(end,end))
        gate.push(0,4)
        assertTrue(gate.captionAtPause)
        assertTrue(CaptionSchedule().due(end+1280,gate,false))
        gate.push(0,22)
        val total=end+26*320
        assertTrue(gate.complete)
        assertFalse(gate.coversSpeech(total,end+3*320))
        assertTrue(gate.coversSpeech(total,end+4*320))
        assertFalse(gate.coversSpeech(total,total+1))
    }

    @Test fun aQuietCorrectionInvalidatesTheEarlierSnapshot() {
        val gate=SpeechGate()
        gate.push(960,50)
        gate.push(0,20)
        val candidate=70*320
        assertTrue(gate.coversSpeech(candidate,candidate))
        gate.push(360)
        assertFalse(gate.coversSpeech(candidate+320,candidate))
        gate.push(360)
        assertTrue(gate.push(0,40))
        assertFalse(gate.coversSpeech(candidate+42*320,candidate))
    }

    @Test fun aHumIsNotARequestButShortAnswersAre() {
        for (s in listOf("음","음.","음...","음, 음","으음","어음","흠","흠흠","엄")) assertTrue(s,SpeechAudio.hesitation(s))
        for (s in listOf("응","어","아","네","예","음악","음악 틀어 줘","음량 줄여 줘","마음","멈춰","그만","음식은 어때","")) assertFalse(s,SpeechAudio.hesitation(s))
    }

    @Test fun roomSoundsWrittenAsWordsAreNotSpeechButStopWordsAlwaysAre() {
        // Text and confidence measured on the phone for noise, a tap and an empty room.
        for ((s,c) in listOf("음" to -.05f,"하" to -.59f,"좋아요" to -1.35f,"맞아요" to -.5f,"예" to -1.57f,"" to -.1f))
            assertTrue(s,SpeechAudio.nothingSaid(s,c))
        for ((s,c) in listOf("고마워요" to -.04f,"네" to -.1f,"좋아요" to null,"물은 왜 얼어?" to -.01f))
            assertFalse(s,SpeechAudio.nothingSaid(s,c))
        for (s in listOf("그만","멈춰","잠깐","취소","대화 종료","중지")) assertFalse(s,SpeechAudio.nothingSaid(s,-1.2f))
    }

    @Test fun onlyAShortHumRestartsListeningAndOnlyTwice() {
        assertEquals(Ending.RESTART,Ending.of(true,true,true,0,false))
        assertEquals(Ending.RESTART,Ending.of(true,true,true,1,false))
        assertEquals(Ending.DONE,Ending.of(true,true,true,Ending.RESTARTS,false))
        assertEquals(Ending.WAIT,Ending.of(true,false,false,0,false))
        assertEquals(Ending.DONE,Ending.of(true,true,false,0,false))
        assertEquals(Ending.DONE,Ending.of(true,null,false,0,false))
        assertEquals(Ending.DONE,Ending.of(false,false,false,0,false))
        assertEquals(Ending.DONE,Ending.of(false,null,false,0,true))
        val short=SpeechGate(); short.push(900,15); assertTrue(short.brief)
        val sentence=SpeechGate(); sentence.push(900,40); assertFalse(sentence.brief)
    }

    @Test fun aSoundHeardWhileTheMicOpensIsCheckedBeforeListeningEnds() {
        // Found on the phone. The startup guard hides the pause until the utterance is already
        // complete, so no early transcript exists yet when listening would end.
        for ((sound,length) in listOf(420 to 8,700 to 12)) {
            val g=SpeechGate(adaptToRoom=true)
            g.push(110,5)
            g.push(sound,length)
            var early=false
            var frames=0
            while (!g.push(110)) { early=early || g.previewReady; assertTrue(++frames<150) }
            assertFalse("$sound",early)
            assertTrue(g.brief)
            assertTrue(g.previewDue(0,reserve=true))
            assertEquals(Ending.WAIT,Ending.of(g.brief,null,false,0,g.previewDue(0,reserve=true)))
        }
    }

    @Test fun unclearTranscriptsAreHeldAndUnknownConfidenceIsNot() {
        for (c in listOf(-.31f,-.5f,-1.4f)) assertTrue(SpeechAudio.doubtful(c))
        for (c in listOf(0f,-.05f,-.22f,-.3f,null)) assertFalse(SpeechAudio.doubtful(c))
    }

    @Test fun aFragmentIsNeverRoutedToAnAppEvenWithAMentionedPackage() {
        for (s in listOf("두 달 전","정체불명의 여자라","시계 앱에서","동영상에서 어제 본","어","아까 그거를","10분 전","시계 앱"))
            assertEquals(s,SpokenRequest.Kind.INCOMPLETE,SpokenRequest.classify(s,apps))
    }

    @Test fun preserveCommandsPayloadsAndQuestions() {
        for (s in listOf("시계 열어 줘","시계 앱에서 타이머를 열어 줘","동영상에서 하늘은 왜 파란지 검색해 줘",
            "계산기에서 7 더하기 5 계산해 줘","아래로 한 번 내려 줘","나에게 '안녕?' 보내 줘"))
            assertEquals(s,SpokenRequest.Kind.TASK,SpokenRequest.classify(s,apps))
        for (s in listOf("How do I open the clock app?","타이머가 어디 있어","시계 앱에서 타이머는 어떻게 열어",
            "Why is the sky blue?","하늘은 왜 파랗게 보여","중력에 대해 설명해 줘"))
            assertEquals(s,SpokenRequest.Kind.CHAT,SpokenRequest.classify(s,apps))
    }

    @Test fun unrelatedQuestionsAreIndependentAndFollowupsKeepContext() {
        val c=Conversation()
        c.remember("스톱워치 위치","시계에서 탭을 찾아보세요.")
        assertFalse(c.prompt("Why is the sky blue?").contains("스톱워치"))
        assertFalse(c.prompt("하늘은 왜 파랗게 보여?").contains("스톱워치"))
        assertTrue(c.prompt("더 쉽게 설명해 줘").contains("스톱워치"))
        assertFalse(c.retryPrompt("무지개는 어떻게 생겨?").contains("스톱워치"))
    }

    @Test fun fillerIsNotAReplyAndCannotContaminateHistory() {
        val c=Conversation()
        for (s in listOf("대기 중입니다.","준비 중이에요.","WAIT","잠시만 기다려 주세요.","  ")) {
            assertTrue(c.needsRetry(s))
            assertNull(c.response(s))
            c.remember("오류 예시",s)
        }
        assertFalse(c.prompt("다시").contains("오류 예시"))
        assertNotNull(c.response("대기 중의 작은 입자들이 빛을 산란시켜요."))
        assertFalse(c.needsRetry("곧 비가 올 수 있어요."))
    }
}
