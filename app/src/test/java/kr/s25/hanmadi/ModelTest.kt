package kr.s25.hanmadi

import org.junit.Assert.*
import org.junit.Test

class ModelTest {
    @Test fun textUsesAnExtraCpuThreadOnlyWhenAvailableWithoutLoadingOtherEncoders() {
        assertTrue(GemmaStartup.parallelCpu(6,false,false,false,false))
        assertFalse(GemmaStartup.parallelCpu(4,false,false,false,false))
        assertFalse(GemmaStartup.parallelCpu(8,true,false,false,false))
        assertFalse(GemmaStartup.parallelCpu(8,false,false,true,false))
        assertFalse(GemmaStartup.parallelCpu(8,false,true,false,false))
        assertTrue(GemmaStartup.parallelCpu(8,false,true,true,true))
        val audio = LocalModel.RuntimeKey("local-a",false,false,false,true)
        assertTrue(audio.supports(audio.copy(parallel=true,audio=false)))
        assertFalse(audio.supports(audio.copy(parallel=true,vision=true)))
    }

    @Test fun startupResumeAndMicrophoneCanShareOnePreparation() {
        val queue=GemmaStartup.Preparation()
        val gpu=GemmaStartup.Profile(gpu=true,control=true,audio=false)
        val first=checkNotNull(queue.begin(gpu))
        assertNull(queue.begin(gpu.copy()))
        assertNull(queue.begin(gpu))
        assertFalse(first.cancelled)
        // A failed or skipped preload must not suppress a later microphone request.
        first.cancel()
        val retry=checkNotNull(queue.begin(gpu))
        assertFalse(retry.cancelled)
        queue.cancel()
        assertTrue(retry.cancelled)
        assertNotNull(queue.begin(gpu))
    }

    @Test fun changingBackendOrAddingAnEncoderSupersedesOnlyTheOlderPreparation() {
        val queue=GemmaStartup.Preparation()
        val chat=GemmaStartup.Profile(gpu=false,control=false,audio=false)
        val first=checkNotNull(queue.begin(chat))
        val second=checkNotNull(queue.begin(chat.copy(control=true)))
        assertTrue(first.cancelled)
        val speech=checkNotNull(queue.begin(chat.copy(control=true,audio=true)))
        assertTrue(second.cancelled)
        val gpu=checkNotNull(queue.begin(chat.copy(control=true,audio=true,gpu=true)))
        assertTrue(speech.cancelled)
        assertFalse(gpu.cancelled)
    }

    @Test fun armTranslationIsDifferentFromNativeArmOrX86() {
        assertTrue(GemmaStartup.translatedArm("x86_64","aarch64"))
        assertTrue(GemmaStartup.translatedArm("x86_64","arm64"))
        assertFalse(GemmaStartup.translatedArm("x86_64","x86_64"))
        assertFalse(GemmaStartup.translatedArm("arm64-v8a","aarch64"))
        assertFalse(GemmaStartup.translatedArm(null,null))
    }
    @Test fun preloadLeavesRoomForSpeechAndSystem() {
        val model=2_481_831_936L
        val speech=1_479_858_620L
        val critical=512L*1024*1024
        assertTrue(GemmaStartup.enoughMemory(model+speech+critical,critical,model,speech))
        assertFalse(GemmaStartup.enoughMemory(model+speech+critical-1,critical,model,speech))
        assertTrue(GemmaStartup.enoughMemory(model+critical,critical,model,0L))
        assertFalse(GemmaStartup.enoughMemory(model,critical,model,0L))
        assertFalse(GemmaStartup.enoughMemory(model,critical,0L,0L))
    }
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
