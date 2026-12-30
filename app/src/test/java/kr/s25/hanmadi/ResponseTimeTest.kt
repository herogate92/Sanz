package kr.s25.hanmadi

import org.junit.Assert.*
import org.junit.Test

class ResponseTimeTest {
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
        repeat(17) { assertFalse(frame()) }
        assertFalse(gate.previewReady)
        assertFalse(frame())
        assertTrue(gate.previewReady)
        assertFalse(gate.complete)
        repeat(20) { assertFalse(frame()) }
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
        repeat(18) { gate.accept(ShortArray(320),0,320) }
        assertTrue(gate.previewReady)
        assertFalse(gate.canFinish(7039,500))
        assertFalse(gate.canFinish(7040,439))
        assertTrue(gate.canFinish(7040,440))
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
