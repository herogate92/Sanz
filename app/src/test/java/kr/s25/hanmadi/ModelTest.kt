package kr.s25.hanmadi

import org.junit.Assert.*
import org.junit.Test

class ModelTest {
    @Test fun plainChatCanKeepTheCurrentEncodersAndThreadCount() {
        val warm=LocalModel.RuntimeKey("weights-one",false,true,true,true)
        assertSame(warm,warm.forText("weights-one",false))
        assertNull(warm.forText("weights-two",false))
        assertNull(warm.forText("weights-one",true))
        val audioOnly=warm.copy(vision=false,parallel=false)
        assertSame(audioOnly,audioOnly.forText("weights-one",false))
        assertNull(audioOnly.forText("weights-two",false))
    }
    @Test fun reuseOnlyCompatibleLoadedModels() {
        val current=LocalModel.RuntimeKey("local-a",false,true,true,true)
        val visual=current.copy(audio=false)
        assertTrue(current.supports(visual))
        assertTrue(current.supports(visual.copy(vision=false)))
        assertFalse(visual.supports(current))
        assertFalse(current.supports(visual.copy(gpu=true)))
        assertFalse(current.supports(visual.copy(path="local-b")))
    }
    @Test fun screenAnswersReuseTheEngineLoadedForPhoneControl() {
        val control=LocalModel.RuntimeKey("local-a",false,true,true,true)
        // Live view, picture questions and command classification do not ask for extra threads.
        assertTrue(control.supports(LocalModel.RuntimeKey("local-a",false,false,true,false)))
        assertTrue(control.supports(LocalModel.RuntimeKey("local-a",false,false,false,false)))
        // A slower engine is still replaced once when phone control needs the threads.
        assertFalse(control.copy(parallel=false).supports(control))
    }
    @Test fun anUnusedModelIsDroppedAfterTheGracePeriod() {
        val lease=IdleLease(limit=180,urgentLimit=20)
        lease.used(1_000)
        assertFalse(lease.expired(1_179,false))
        assertTrue(lease.expired(1_180,false))
        lease.used(1_180)
        assertFalse(lease.expired(1_181,false))
    }
    @Test fun aTaskOrTheVisibleHomeKeepsTheModelAndRestartsTheGracePeriod() {
        val lease=IdleLease(limit=180,urgentLimit=20)
        lease.used(0)
        assertFalse(lease.expired(5_000,true))
        assertFalse(lease.expired(5_179,false))
        assertTrue(lease.expired(5_180,false))
    }
    @Test fun memoryPressureShortensOnlyTheCurrentWait() {
        val lease=IdleLease(limit=180,urgentLimit=20)
        lease.used(0)
        lease.press()
        assertFalse(lease.expired(19,false))
        assertFalse(lease.expired(20,true))
        assertTrue(lease.expired(40,false))
        lease.used(40)
        assertFalse(lease.expired(100,false))
        assertTrue(LocalModel.urgent(15))
        assertTrue(LocalModel.urgent(80))
        assertFalse(LocalModel.urgent(10))
        assertFalse(LocalModel.urgent(20))
    }
}
