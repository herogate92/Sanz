package kr.s25.hanmadi

import org.junit.Assert.*
import org.junit.Test

class ModelTest {
    @Test fun reuseOnlyCompatibleLoadedModels() {
        val current=LocalModel.RuntimeKey("local-a",false,true,true,true)
        val visual=current.copy(audio=false)
        assertTrue(current.supports(visual))
        assertTrue(current.supports(visual.copy(vision=false)))
        assertFalse(visual.supports(current))
        assertFalse(current.supports(visual.copy(gpu=true)))
        assertFalse(current.supports(visual.copy(parallel=false)))
        assertFalse(current.supports(visual.copy(path="local-b")))
    }
}
