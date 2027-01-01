package kr.s25.hanmadi

import org.junit.Assert.*
import org.junit.Test

class ResponseTimeTest {
    @Test fun startupRustleCannotEndListeningBeforeTheFirstWord() {
        val gate=SpeechGate(adaptToRoom=true)
        repeat(8) { assertFalse(gate.frame(390)) }
        repeat(57) { assertFalse(gate.frame(190)) }
        assertFalse(gate.previewDue(0))
        repeat(42) { assertFalse(gate.frame(1450)) }
        assertFalse(gate.frame(ms=799))
        assertTrue(gate.frame(ms=1))
        val soft=SpeechGate(adaptToRoom=true)
        assertFalse(soft.frame(355,180))
        assertFalse(soft.frame(ms=1319))
        assertTrue(soft.frame(ms=1))
        val clear=SpeechGate(adaptToRoom=true)
        assertFalse(clear.frame(940,200))
        assertTrue(clear.frame(ms=800))
    }

    private fun busyRoom(speech: Short): SpeechGate {
        val gate=SpeechGate(adaptToRoom=true)
        repeat(40) { assertFalse(gate.frame(if (it%3==0) 185 else 505)) }
        repeat(40) { assertFalse(gate.frame(speech)) }
        return gate
    }

    @Test fun loudSpeechCanEndAgainstAnAlreadyFluctuatingBackground() {
        val gate=busyRoom(1650)
        repeat(25) { assertFalse(gate.frame(if (it%3==0) 625 else 360)) }
        assertTrue(gate.previewReady)
        assertTrue(gate.frame(555))

        val fan=busyRoom(1650)
        repeat(13) { assertFalse(fan.frame(210)) }
        repeat(12) { assertFalse(fan.frame(370)) }
        assertTrue(fan.frame(450))
    }

    @Test fun correctionsAfterRoomNoiseInvalidateThePreview() {
        for ((volume,background,correction) in listOf(Triple(1650,510,855),Triple(1650,125,345),
            Triple(820,120,550),Triple(1200,170,565))) {
            val gate=busyRoom(volume.toShort())
            repeat(24) { assertFalse(gate.frame(background.toShort())) }
            assertTrue(gate.previewReady)
            repeat(2) { assertFalse(gate.frame(correction.toShort())) }
            assertFalse(gate.previewReady)
            assertFalse(gate.frame(ms=799))
            assertTrue(gate.frame(ms=1))
        }
    }

    @Test fun strongOnsetOrALonePeakCannotRaiseTheThresholdForSoftSpeech() {
        for (initial in listOf(true,false)) {
            val gate=SpeechGate(adaptToRoom=true)
            if (initial) gate.frame(1800)
            repeat(38) { gate.frame(if (it%2==0) 140 else 560) }
            gate.frame(1850)
            repeat(37) { gate.frame(if(initial) 1600 else 1170) }
            repeat(30) { assertFalse(gate.frame(480)) }
            assertFalse(gate.previewReady)
        }
    }

    @Test fun ongoingRoomNoiseCannotStretchAClearCommandIndefinitely() {
        val gate=SpeechGate(adaptToRoom=true)
        repeat(20) { assertFalse(gate.frame(205)) }
        repeat(35) { assertFalse(gate.frame(1400)) }
        repeat(25) { assertFalse(gate.frame(if(it%3==0) 356 else 191)) }
        assertTrue(gate.frame(386))
    }

    @Test fun roomAdaptationPreservesSoftAndResumedSpeech() {
        for ((noise,speech) in listOf(200 to 540,0 to 1500,80 to 1500)) {
            val gate=SpeechGate(adaptToRoom=true)
            repeat(20) { gate.frame(noise.toShort()) }
            repeat(35) { gate.frame(speech.toShort()) }
            gate.frame(ms=480)
            assertTrue(gate.previewReady)
            repeat(3) { assertFalse(gate.frame(335)) }
            assertFalse(gate.previewReady)
        }
        val loud=SpeechGate(adaptToRoom=true)
        repeat(20) { loud.frame(250) }
        repeat(35) { loud.frame(1500) }
        repeat(24) { loud.frame(340) }
        assertTrue(loud.previewReady)
        repeat(2) { assertFalse(loud.frame(455)) }
        assertFalse(loud.previewReady)
        assertFalse(loud.frame(ms=799))
        assertTrue(loud.frame(ms=1))
    }

    @Test fun captionsCanStartDuringSpeechButNeverEndTheTurn() {
        val captions=CaptionSchedule()
        val gate=SpeechGate()
        val second=SpeechAudio.RATE
        assertFalse(captions.due(second,gate,false))
        assertFalse(gate.frame(900,900))
        assertFalse(gate.previewReady)
        assertFalse(captions.due(second-1,gate,false))
        assertFalse(captions.due(second,gate,true))
        assertTrue(captions.due(second,gate,false))
        assertFalse(captions.due(2*second,gate,false))
        assertFalse(gate.frame(ms=120))
        assertTrue(gate.previewReady)
        assertFalse(captions.due(3*second,gate,false))
        assertFalse(gate.frame(900,200))
        assertFalse(gate.previewReady)
        assertTrue(captions.due(3*second,gate,false))
        assertFalse(gate.complete)
    }

    @Test fun captionsAreBoundedAndNeverRunDuringPlayback() {
        val mic=SpeechGate()
        val playback=SpeechGate(overPlayback=true)
        val captions=CaptionSchedule()
        repeat(48) {
            mic.frame(900,250)
            playback.frame(900,250)
        }
        assertFalse(CaptionSchedule().due(SpeechAudio.SAMPLES,playback,false))
        assertEquals(4,(1..12).count { captions.due(it*SpeechAudio.RATE,mic,false) })
    }

    private fun SpeechGate.frame(level: Short=0, ms: Int=20) =
        accept(ShortArray(16*ms) { level },0,16*ms)

    @Test fun clearForegroundSentenceStartsDecodingAt80msAndEndsAt400ms() {
        val gate=SpeechGate(adaptToRoom=true)
        gate.frame(100,600)
        gate.frame(1800,1000)
        assertFalse(gate.frame(90,79))
        assertFalse(gate.previewReady)
        assertFalse(gate.frame(90,1))
        assertTrue(gate.previewReady)
        assertFalse(gate.frame(90,319))
        assertFalse(gate.canFinish(15,1))
        assertTrue(gate.canFinish(16,1))
        assertTrue(gate.frame(90,1))
        assertTrue(gate.coversSpeech(1400*16,1080*16))
        assertFalse(gate.coversSpeech(1400*16,1079*16))
        assertEquals(1200*16,gate.finalSize(1400*16))
    }

    @Test fun softCorrectionAcrossFastEndpointInvalidatesTheFirstPhrase() {
        val gate=SpeechGate(adaptToRoom=true)
        gate.frame(1600,1100)
        gate.frame(90,380)
        assertTrue(gate.previewReady)
        assertFalse(gate.frame(350))
        assertFalse(gate.previewDue(0))
        assertFalse(gate.frame(350))
        assertFalse(gate.previewReady)
        assertFalse(gate.frame(100,799))
        assertTrue(gate.frame(100,1))
        assertFalse(gate.coversSpeech(2320*16,1200*16))
    }

    @Test fun shortSoftOrNoisySpeechDoesNotUseTheFastEndpoint() {
        for ((level,duration,tail) in listOf(Triple(1600,799,100),Triple(500,1100,100),Triple(1500,950,225))) {
            val gate=SpeechGate(adaptToRoom=true)
            gate.frame(80,500)
            gate.frame(level.toShort(),duration)
            assertFalse(gate.frame(tail.toShort(),519))
            assertTrue(gate.frame(tail.toShort(),1))
        }
        val talking=SpeechGate(overPlayback=true,adaptToRoom=true)
        talking.frame(1850,1200)
        assertFalse(talking.frame(ms=799))
        assertTrue(talking.frame(ms=1))
    }

    @Test fun isolatedWeakNoiseDoesNotKeepRestartingTheEndpoint() {
        val gate=SpeechGate()
        repeat(20){ gate.frame(900) }
        repeat(25){ i ->
            assertFalse(gate.frame(if (i==8 || i==16) 370 else 0))
            if (i>=5) assertTrue(gate.previewReady)
        }
        assertTrue(gate.frame())
    }
    @Test fun softSpeechStraddlingTheDeadlineInvalidatesTheEarlierWords() {
        val gate=SpeechGate()
        gate.frame(900,400)
        gate.frame(ms=500)
        assertTrue(gate.previewDue(0))
        assertFalse(gate.frame(330))
        assertFalse(gate.previewDue(0))
        assertFalse(gate.frame())
        assertFalse(gate.frame(330))
        assertFalse(gate.previewReady)
        assertFalse(gate.frame(ms=799))
        assertTrue(gate.frame(ms=1))
    }
    @Test fun clearSpeechAfterAPauseResetsImmediately() {
        val gate=SpeechGate()
        gate.frame(1000,500)
        gate.frame(ms=480)
        assertTrue(gate.previewReady)
        assertFalse(gate.frame(1400))
        assertFalse(gate.previewReady)
    }
    @Test fun thirdPreviewIsReservedForALongerPauseAndWorkIsBounded() {
        val gate=SpeechGate()
        gate.frame(1000,500)
        gate.frame(ms=120)
        assertTrue(gate.previewDue(1))
        assertFalse(gate.previewDue(2))
        gate.frame(ms=180)
        assertTrue(gate.previewDue(2))
        assertFalse(gate.previewDue(3))
    }
    @Test fun aLongCommandCanStartEarlyWithoutShorteningThePauseForHesitantSpeech() {
        val gate=SpeechGate()
        gate.frame(950,800)
        assertFalse(gate.frame(ms=99))
        assertFalse(gate.previewReady)
        assertFalse(gate.frame(ms=1))
        assertTrue(gate.previewReady)
        assertFalse(gate.frame(ms=320))
        assertFalse(gate.frame(850,400))
        assertFalse(gate.previewReady)
        assertFalse(gate.frame(ms=100))
        assertTrue(gate.previewReady)
        assertFalse(gate.frame(ms=699))
        assertTrue(gate.frame(ms=1))
    }
    @Test fun trimOnlyTheLeadingBufferAndConfirmedTrailingPadding() {
        val gate=SpeechGate()
        assertEquals(0,gate.onsetOffset(8000))
        gate.frame(900,60)
        assertEquals(0,gate.onsetOffset(960))
        assertEquals(3200,gate.onsetOffset(8000))
        gate.frame(900,500)
        gate.frame(ms=519)
        assertEquals(1080*16,gate.finalSize(1080*16))
        assertTrue(gate.frame(ms=1))
        assertEquals(760*16,gate.finalSize(1080*16))
        val interrupt=SpeechGate(overPlayback=true)
        interrupt.frame(850,500)
        assertEquals(0,interrupt.onsetOffset(9600))
        assertTrue(interrupt.frame(ms=800))
        assertEquals(1300*16,interrupt.finalSize(1300*16))
    }
    @Test fun skipClassificationOnlyWhenTheDecoderCannotReturnAnyPlan() {
        for(q in listOf("하늘은 왜 파래?", "공룡 이야기를 해 줘","더 쉽게 설명해 줘","산책을 좋아해"))
            assertFalse(q,Planner.canPropose(q))
        val targets=listOf("알람 말고 타이머", "타이머", "스톱워치", "계산기에서 일 눌러 줘",
            "화면 보여줘","글자 크기","밝기","디스플레이","Wi-Fi","wifi","무선 네트워크","와이파이")
        val codes=listOf("TIMER","WATCH","CALC","DISPLAY","WIFI") + (0..9).map { "D$it" }
        for (q in targets + Planner.samples + (0..9).map { "계산기에서 $it 눌러 줘" }) {
            assertEquals(q,codes.any { Planner.decode(q,it)!=null },Planner.canPropose(q))
        }
    }
    @Test fun fluentSpeechPreviewsAt120msAndNeeds520msOfContiguousSilence() {
        val gate=SpeechGate()
        fun feed(n:Int, level:Short=0) = gate.accept(ShortArray(n){level},0,n)
        assertFalse(feed(4800,900))
        assertFalse(feed(1919))
        assertFalse(gate.previewReady)
        assertFalse(feed(1))
        assertTrue(gate.previewReady)
        assertFalse(gate.canFinish(6399,400))
        assertFalse(gate.canFinish(6400,399))
        assertTrue(gate.canFinish(6400,400))
        assertFalse(feed(6399))
        assertTrue(feed(1))
        assertTrue(gate.complete)
    }
    @Test fun resumingJustBeforeTheEndpointDiscardsThePreviewAndAllowsALongerNextPause() {
        val gate=SpeechGate()
        fun feed(ms:Int, level:Short=0) = gate.accept(ShortArray(ms*16){level},0,ms*16)
        assertFalse(feed(600,900))
        assertFalse(feed(500))
        assertTrue(gate.previewReady)
        assertFalse(feed(220,900))
        assertFalse(gate.previewReady)
        assertFalse(feed(660))
        assertFalse(feed(360,900))
        assertFalse(gate.previewReady)
        assertFalse(feed(799))
        assertTrue(feed(1))
    }
    @Test fun briefWordGapsResetThePreviewWithoutSlowingTheWholeSentence() {
        val gate=SpeechGate()
        fun feed(ms:Int, level:Short=0) = gate.accept(ShortArray(ms*16){level},0,ms*16)
        assertFalse(feed(500,800))
        assertFalse(feed(160))
        assertTrue(gate.previewReady)
        assertFalse(feed(200,1000))
        assertFalse(gate.previewReady)
        assertFalse(feed(519))
        assertTrue(feed(1))
    }
    @Test fun speechOverPlaybackKeepsTheLongWindowEvenForContinuousSpeech() {
        val gate=SpeechGate(overPlayback=true)
        repeat(35) { assertFalse(gate.accept(ShortArray(320){900},0,320)) }
        repeat(39) { assertFalse(gate.accept(ShortArray(320),0,320)) }
        assertTrue(gate.accept(ShortArray(320),0,320))
    }
    @Test fun shortFragmentsKeepTheLongWindowAcrossAPause() {
        val gate=SpeechGate()
        fun feed(samples:Int,level:Int=0) =
            gate.accept(ShortArray(samples) { level.toShort() },0,samples)
        assertFalse(feed(1600,900))
        assertFalse(feed(3199))
        assertFalse(gate.previewReady)
        assertFalse(feed(1))
        assertTrue(gate.previewReady)
        assertFalse(feed(9599))
        assertFalse(gate.complete)
        assertFalse(feed(320,1400))
        assertFalse(gate.previewReady)
        assertFalse(feed(12799))
        assertTrue(feed(1))
        assertTrue(gate.complete)
    }
    private val edit=PhoneItem("editor","","note",12,220,80,280,edit=true,hint="메시지")
    private val title=PhoneItem("heading","나와의 채팅","title",5,20,160,60)
    private val room=PhoneScreen("local.test",22,listOf(title,edit))
    private val request=PhoneTask(LauncherApp("달빛마당",room.pkg,"Entry"),"달빛마당에서 나에게 내일 점심 약속 보내 줘")
    private val body="내일 점심 약속"
    private val proposal=PhoneCall.Type(edit,"")
    private val prep=PhoneTurn.PreparedText(request,body)
    private fun turn(view: PhoneScreen=room, market: Boolean=false) =
        PhoneTurn(request,view,emptyList(),PhoneHistory(),null,market,"",emptySet())

    @Test fun silenceStartsWorkButDoesNotCommitAndSpeechInvalidatesIt() {
        val gate=SpeechGate()
        fun frame(sample:Int=0, count:Int=320) = gate.accept(ShortArray(count){sample.toShort()},0,count)
        repeat(3) { assertFalse(frame(1500)) }
        repeat(9) { assertFalse(frame()) }
        assertFalse(gate.previewReady)
        assertFalse(frame())
        assertTrue(gate.previewReady)
        assertFalse(gate.complete)
        repeat(29) { assertFalse(frame()) }
        assertFalse(frame(1250))
        assertFalse(gate.previewReady)
        repeat(79) { assertFalse(frame(count=160)) }
        assertTrue(gate.previewReady)
        assertTrue(frame(count=160))
        assertTrue(gate.complete)
    }
    @Test fun partialReadsRequireRealSpeechAndEnoughTimeToFinish() {
        val gate=SpeechGate()
        repeat(5) { gate.accept(ShortArray(160){900},0,160) }
        assertFalse(gate.started)
        gate.accept(ShortArray(160){900},0,160)
        assertTrue(gate.started)
        repeat(10) { gate.accept(ShortArray(320),0,320) }
        assertTrue(gate.previewReady)
        assertFalse(gate.canFinish(9599,640))
        assertFalse(gate.canFinish(9600,599))
        assertTrue(gate.canFinish(9600,600))
    }
    @Test fun resultCardDoesNotAdd45SecondsToTheTask() {
        val duration=ActionDuration(1_000)
        duration.pause(3_328)
        assertEquals("2.3초",duration.label(3_328))
        assertEquals("2.3초",duration.label(48_580))
    }
    @Test fun approvalsManualPausesAndFollowUpInputCountOnlyActiveSegments() {
        val duration=ActionDuration(10_000)
        duration.pause(10_650)
        duration.resume(25_000)
        duration.pause(25_290)
        duration.resume(45_000)
        duration.pause(46_000)
        duration.pause(55_000)
        duration.resume(65_000)
        duration.resume(65_100)
        assertEquals("2.5초",duration.label(65_560))
        duration.pause(65_560)
        assertEquals("2.5초",duration.label(105_560))
    }
    @Test fun stoppingWithoutAnOutcomeUsesTheCurrentActiveTime() {
        val duration=ActionDuration(45_000)
        assertEquals("0.7초",duration.label(45_670))
        duration.pause(46_300)
        assertEquals("1.3초",duration.label(48_000))
    }
    @Test fun previewOnlyAppliesToSameTaskApprovedMenuAndConfirmedSelf() {
        val choice=turn()
        assertEquals(choice.argumentPrompt(proposal),PhoneTurn.preparePrompt(request.request))
        assertEquals(proposal.copy(text=body),choice.preparedArgument(proposal,prep))
        assertNull(choice.preparedArgument(PhoneCall.Back,prep))
        assertNull(choice.preparedArgument(proposal,prep.copy(task=request.copy(request="다른 지시"))))
        assertNull(choice.preparedArgument(proposal,prep.copy(raw="임의의 문장")))
        assertNull(choice.preparedArgument(proposal,prep.copy(raw=request.request)))
        assertNull(choice.preparedArgument(proposal.copy(node=edit.copy(left=777)),prep))
        assertNull(turn(room.copy(redacted=true)).preparedArgument(proposal,prep))
        assertNull(turn(room.copy(items=listOf(title.copy(label="누군가"),edit))).preparedArgument(proposal,prep))
        assertNull(turn(market=true).preparedArgument(proposal,prep))
        assertNull(PhoneTurn.preparePrompt("다른 사람에게 내일 점심 약속 보내 줘"))
        assertNull(PhoneTurn.preparePrompt("최신 글을 요약해 줘"))
    }
    @Test fun launchRequiresStablePairAndNeverPushesBackDeadline() {
        val p=PhonePace(1000,1820,launch=true)
        assertEquals(1820L,p.next)
        assertTrue(p.signal(1060))
        assertEquals(1500L,p.next)
        assertFalse(p.stable(room,1499))
        assertFalse(p.stable(room,1500))
        assertFalse(p.signal(1540))
        assertTrue(p.stable(room,1630))
        val moving=PhonePace(1000,1820,launch=true)
        moving.signal(1060)
        assertFalse(moving.stable(room,1500))
        assertFalse(moving.stable(room.copy(items=listOf(title,edit.copy(top=221))),1630))
        assertEquals(1820L,moving.next)
        assertTrue(moving.stable(room,1820))
        val busy=PhonePace(1000,1820,launch=true)
        for(t in 1000L..1819L step 30L) busy.signal(t)
        assertEquals(1820L,busy.next)
    }
    @Test fun lateEventsOrMissingViewsRetainOriginalNavigationProbe() {
        val p=PhonePace(1000,1700,launch=false)
        assertFalse(p.signal(950))
        assertEquals(1370L,p.next)
        assertTrue(p.signal(1100))
        assertEquals(1200L,p.next)
        assertFalse(p.stable(null,1200))
        assertFalse(p.stable(room,1305))
        assertEquals(1400L,p.next)
        assertFalse(p.stable(room,1370))
        assertTrue(p.stable(room,1400))
        val ready=PhonePace(1000,1700,launch=false)
        ready.signal(1100)
        assertFalse(ready.stable(room,1200))
        assertTrue(ready.stable(room,1305))
        val quiet=PhonePace(1000,1700,launch=false)
        assertFalse(quiet.stable(room,1369))
        assertFalse(quiet.stable(room,1370))
        assertTrue(quiet.stable(room,1465))
    }
    @Test fun movingScreenNeedsTwoMatchingReadsAndChangingScreensHaveABound() {
        val p=PhonePace(1000,1700,launch=false)
        assertTrue(p.signal(1020))
        val shifted=room.copy(items=listOf(title,edit.copy(top=245)))
        assertFalse(p.stable(room,1200))
        assertFalse(p.stable(shifted,1305))
        assertFalse(p.stable(shifted,1399))
        assertTrue(p.stable(shifted,1400))
        val moving=PhonePace(1000,1700,launch=false)
        assertFalse(moving.stable(room,1370))
        assertFalse(moving.stable(shifted,1465))
        assertFalse(moving.stable(room,1560))
        assertEquals(1700L,moving.next)
        assertFalse(moving.signal(1600))
        assertTrue(moving.stable(shifted,1700))
    }
}
