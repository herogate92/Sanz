package kr.s25.hanmadi

import org.junit.Assert.*
import org.junit.Test

class CoachTest {
    private val math = Goal.Math(12, '+', 7)
    private fun pad(value: String?, keys: String = "12+7=") =
        Page(Routes.SELF, 14, keys.map(Guide::key), value, "CALCULATOR")
    private fun show(hint: Hint) = (hint as Hint.Show).code

    @Test fun waitsForRealInputWithoutConsumingAStep() {
        val guide = Coach(math)
        repeat(30) { assertEquals("K1", show(guide.observe(pad("0"), it * 220L))) }
    }
    @Test fun walksTheWholeExpression() {
        val guide = Coach(math)
        val codes = listOf("K1","K2","ADD","K7","EQ")
        for (i in codes.indices) assertEquals(codes[i], show(guide.observe(pad(math.keys.take(i)), 0)))
        assertEquals(Hint.Done, guide.observe(pad("19"), 0))
    }
    @Test fun answerAloneCannotComplete() {
        val guide = Coach(math)
        assertNull(show(guide.observe(pad("19"), 0)))
        assertNull(show(guide.observe(pad("93"), 0)))
        assertEquals("K1", show(guide.observe(pad(""), 0)))
    }
    @Test fun duplicateOrMissingControlNeverMarked() {
        val guide = Coach(math)
        assertNull(show(guide.observe(pad("0","11"), 0)))
        assertEquals(Hint.Wait, guide.observe(pad("", "7"), 0))
    }
    @Test fun windowAndPackageArePinned() {
        val guide = Coach(math)
        guide.observe(pad("0"), 0)
        assertEquals(Hint.Leave, guide.observe(pad("1").copy(window=15), 0))
        assertEquals(Hint.Leave, guide.observe(pad("1").copy(pkg=Routes.calculator.first()), 0))
        assertEquals(Hint.Leave, Coach(math).observe(pad("1").copy(pkg="wrong"), 0))
    }
    @Test fun guideDoesNotMatchWrongAdapter() {
        assertEquals(Hint.Leave, Coach(math).observe(pad("0").copy(stage="FORM"),0))
    }
    @Test fun singleDigitRequiresExactChange() {
        val guide = Coach(Goal.Key('7'))
        assertEquals("K7", show(guide.observe(pad("3"), 0)))
        assertNull(show(guide.observe(pad("31"), 0)))
        assertEquals(Hint.Done, guide.observe(pad("37"), 0))
    }
    @Test fun tabNeedsSelection() {
        val page = Page(Routes.clocks.first(), 2, listOf("TIMER"), stage="CLOCK")
        val guide = Coach(Goal.Tab(TabName.TIMER))
        assertEquals("TIMER", show(guide.observe(page, 0)))
        assertEquals(Hint.Done, guide.observe(page.copy(selected="TIMER"), 0))
    }
    @Test fun cityHandlesPartialInputAndScroll() {
        val guide = Coach(Goal.Find("제주"))
        fun step(stage:String, value:String, code:String) =
            guide.observe(Page(Routes.SELF, 8, listOf(code), value, stage), 0)
        assertEquals("TYPE", show(step("FORM", "", "TYPE")))
        assertNull(show(step("FORM", "제", "")))
        assertEquals("SEARCH", show(step("FORM", "제주", "SEARCH")))
        assertNull(show(step("LIST", "제주", "DOWN")))
        assertEquals("OPEN", show(step("LIST", "제주", "OPEN")))
        assertNotEquals(Hint.Done, step("DETAIL", "서울", ""))
        assertEquals(Hint.Done, step("DETAIL", "제주", ""))
    }
    @Test fun oneContinuousScrollDoesNotCountTwice() {
        val guide = Coach(Goal.Scroll(2))
        fun check(anchor:Int, ms:Long) = guide.observe(
            Page(Routes.SETTINGS, 2, listOf("DOWN"), stage="DISPLAY", anchor=anchor), ms)
        assertEquals(Hint.Wait, check(1, 0))
        assertTrue(check(1, 600) is Hint.Show)
        check(2, 750)
        check(3, 900)
        assertTrue(check(3, 1600) is Hint.Show)
        assertTrue(check(3, 3000) is Hint.Show)
        check(4, 3100)
        assertEquals(Hint.Done, check(4, 3900))
    }
    @Test fun initialLayoutChangesAreNotUserScrolling() {
        val guide = Coach(Goal.Scroll(1))
        val page = Page(Routes.SETTINGS, 2, listOf("DOWN"), stage="DISPLAY", anchor=1)
        assertEquals(Hint.Wait, guide.observe(page, 0))
        assertEquals(Hint.Wait, guide.observe(page.copy(anchor=2), 200))
        assertTrue(guide.observe(page.copy(anchor=2), 800) is Hint.Show)
    }
    @Test fun launchStageMustBeObserved() {
        val goal=Goal.Open(Destination.DISPLAY)
        val guide=Coach(goal)
        val page=Page(Routes.SETTINGS, 3, emptyList())
        assertEquals(Hint.Wait, guide.observe(page, 0))
        assertEquals(Hint.Done, guide.observe(page.copy(stage="LAUNCHED"), 0))
    }
}
