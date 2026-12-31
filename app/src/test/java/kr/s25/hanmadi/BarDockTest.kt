package kr.s25.hanmadi

import org.junit.Assert.assertEquals
import org.junit.Test

class BarDockTest {
    private fun item(x: Int, y: Int, w: Int, h: Int) =
        PhoneItem("p","화면 항목","",x,y,x+w,y+h,tap=true)
    private fun BarDock.avoid(vararg items: PhoneItem) = avoid(items.toList(),360,732,130,54,6,32)

    @Test fun clearPositionStaysPut() {
        val current=BarDock(true,110)
        assertEquals(current,current.avoid(item(12,104,150,72),item(0,0,360,730).copy(scroll=true,tap=false)))
    }
    @Test fun avoidsStackedControlsAndDoesNotOscillate() {
        val items=arrayOf(item(1,134,348,78),item(12,111,337,45))
        val moved=BarDock(true,109).avoid(*items)
        assertEquals(BarDock(true,51),moved)
        assertEquals(moved,moved.avoid(*items))
    }
    @Test fun crossesOnlyWhenNoSpaceOnCurrentSide() {
        val current=BarDock(true,156)
        val full=item(213,0,147,731)
        assertEquals(BarDock(false,156),current.avoid(full))
        assertEquals(current,current.avoid(full,item(0,0,180,731)))
    }
    @Test fun respectsBoundsAndIgnoresTheScrollContainer() {
        val full=item(0,0,360,732)
        assertEquals(BarDock(false,32),BarDock(false,0).avoid())
        assertEquals(BarDock(true,672),BarDock(true,711).avoid())
        assertEquals(BarDock(true,214),BarDock(true,214).avoid(full.copy(tap=false,scroll=true)))
        assertEquals(BarDock(true,646),BarDock(true,650).avoid(full.copy(top=706,tap=false,edit=true)))
    }
}
