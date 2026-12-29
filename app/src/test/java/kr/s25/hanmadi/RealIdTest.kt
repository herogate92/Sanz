package kr.s25.hanmadi
import org.junit.Assert.*
import org.junit.Test
class RealIdTest {
    @Test fun neutralContainerDoesNotMeanEdit() {
        assertFalse(MissionPolicy.dangerousResource("intent_based_item"))
        assertTrue(MissionPolicy.dangerous("intent_based_item"))
        for (word in listOf("edit","delete","send","record","pay","share","editor","remove","login","subscribe")) {
            assertTrue(MissionPolicy.dangerousResource(word+"_based_item"))
            assertTrue(MissionPolicy.dangerousResource("intent_based_item_"+word))
        }
        assertTrue(MissionPolicy.dangerousResource("e_d_i_t"))
        assertTrue(MissionPolicy.dangerous("공유 가능한 나만의 스티커 만들기"))
    }
}