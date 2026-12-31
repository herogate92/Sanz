package kr.s25.hanmadi.pc

import org.junit.Assert.*
import org.junit.Test

class PcPolicyTest {
    @Test fun onlyCanonicalPrivateV4Addresses() {
        for (ok in listOf("10.0.0.8","172.16.1.2","172.31.1.1","192.168.0.9"))
            assertTrue(ok,PcPolicy.localAddress(ok))
        for (bad in listOf("x","1.2.3.4","0.0.0.0","127.0.0.1","10.0.0.255",
                "10.00.0.2","10.1.1","172.15.5.1","172.32.0.1","192.168.256.1","10.0.0.5:88"))
            assertFalse(bad,PcPolicy.localAddress(bad))
    }
    @Test fun onlyOneDisplayedChoice() {
        assertEquals(Operation.Click(2),PcPolicy.click(" 3\n",3))
        for (bad in listOf("2 and 3","0","4","click 1","-1","01","1\n3"))
            assertNull(PcPolicy.click(bad,3))
        assertNull(PcPolicy.click("1",1))
    }
    @Test fun digitsPreserveZerosAndForbidKeys() {
        assertEquals(Operation.Digits("0012"),PcPolicy.digits("0012",4))
        for (bad in listOf("12345","1\n23","+123","０１２３","abcd","1234 enter"))
            assertNull(PcPolicy.digits(bad,4))
        assertNull(PcPolicy.digits("123456789",9))
    }
    @Test fun staleAndShiftedControlsAreRejected() {
        assertFalse(PcPolicy.fresh(0,45_001))
        assertFalse(PcPolicy.fresh(40,30))
        val a=IntArray(512)
        assertTrue(PcPolicy.matches(a,IntArray(512){0x09080a}))
        assertFalse(PcPolicy.matches(a,IntArray(512){if(it<8)0xffffff else 0}))
        assertFalse(PcPolicy.matches(a,IntArray(511)))
    }
    @Test fun selectionsMustFitInsideDesktop(){
        assertTrue(Box(2,2,3,3).inside(5,5))
        assertFalse(Box(-1,0,2,2).inside(5,5))
        assertFalse(Box(3,0,3,3).inside(5,5))
        assertFalse(Box(Int.MAX_VALUE,0,20,20).inside(1024,768))
    }
}
