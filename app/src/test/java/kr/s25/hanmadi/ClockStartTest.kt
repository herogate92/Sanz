package kr.s25.hanmadi

import org.junit.Assert.*
import org.junit.Test

/** The clock reopens on whichever tab was used last. Every start must reach the tab without a model. */
class ClockStartTest {
    private val app=LauncherApp("시계",Routes.clocks.first(),"ClockPackage")
    private val catalog=AppCatalog(listOf(app))
    private val names=listOf("알람","세계 시각","스톱워치","타이머")

    private fun task(name:String) = PhoneTask(app,"시계 앱에서 $name 열어 줘")
    private fun clock(name:String) = checkNotNull(TabNavigation.clock(task(name),catalog))
    private fun tabs(selected:String,dy:Int=0) = names.mapIndexed { i,name ->
        PhoneItem("r.1.$i",name,"tab",i*270,2100+dy,(i+1)*270,2250+dy,tap=name!=selected,selected=name==selected) }
    private fun alarm(on:Boolean,row:Int=0,dy:Int=0) = PhoneItem("r.0.$row.1","오전 ${7+row}:00","switch",
        850,400+row*200+dy,1000,480+row*200+dy,tap=true,selected=on,checkable=true)
    private val fields=listOf("시","분","초").mapIndexed { i,name ->
        PhoneItem("r.0.$i","00","field",200+i*250,700,400+i*250,900,edit=true,value="00",hint=name) }
    private fun screen(items:List<PhoneItem>) = PhoneScreen(app.pkg,7,items)
    private fun turn(name:String,s:PhoneScreen) =
        PhoneTurn(task(name),s,emptyList(),PhoneHistory(),null,false,"",emptySet())

    private val starts=mapOf(
        "알람" to listOf(emptyList(),listOf(alarm(false)),listOf(alarm(true)),listOf(alarm(true),alarm(false,1),alarm(true,2))),
        "세계 시각" to listOf(emptyList()),
        "스톱워치" to listOf(emptyList()),
        "타이머" to listOf(emptyList(),fields))

    @Test fun everyStartingTabOpensEveryOtherTab() {
        for ((from,contents) in starts) for (content in contents) for (to in names) {
            val view=screen(content+tabs(from))
            val label="$from(${content.size}) -> $to"
            if (from==to) {
                assertTrue(label,clock(to).reached(view))
                assertNull(label,turn(to,view).directTab(clock(to)))
            } else {
                assertFalse(label,clock(to).reached(view))
                assertEquals(label,to,turn(to,view).directTab(clock(to))?.node?.label)
            }
        }
    }

    @Test fun enabledAlarmsDoNotHideTheOpenedAlarmTab() {
        val target=clock("알람")
        val pace=PhonePace(0,1200,false,tab=target,tappedWindow=7)
        // The list can still be sliding in. Only the selected tab identifies the result.
        assertFalse(pace.stable(screen(tabs("알람")),60))
        assertTrue(pace.stable(screen(listOf(alarm(true,dy=40))+tabs("알람")),120))
    }

    @Test fun aMovedTabUsesTheNodeFromTheNewestRead() {
        for (content in listOf(emptyList(),listOf(alarm(true)))) {
            val before=screen(content+tabs("알람"))
            val moved=screen(content.map { it.copy(top=it.top+9,bottom=it.bottom+9) }+tabs("알람",dy=1))
            assertFalse(before.sameSelection(moved))
            val node=checkNotNull(clock("타이머").rebind(before,moved))
            assertEquals(moved.items.single { it.label=="타이머" },node)
            assertNotNull(moved.locate(node))
            assertNull(before.locate(node))
            assertEquals(before.items.single { it.label=="타이머" },clock("타이머").rebind(before,before))
        }
    }

    @Test fun onlyAPositionMayChangeBeforeTheTap() {
        val target=clock("타이머")
        val before=screen(listOf(alarm(true),alarm(false,1))+tabs("알람"))
        val after=tabs("알람",dy=4)
        fun tab(name:String,change:(PhoneItem)->PhoneItem) =
            screen(listOf(alarm(true),alarm(false,1))+after.map { if (it.label==name) change(it) else it })
        assertNotNull(target.rebind(before,tab("타이머") { it }))
        for (bad in listOf(
            tab("타이머") { it }.copy(window=8),tab("타이머") { it }.copy(pkg="other"),tab("타이머") { it }.copy(redacted=true),
            tab("타이머") { it.copy(path="r.9") },tab("타이머") { it.copy(resource="start") },tab("타이머") { it.copy(tap=false) },
            tab("타이머") { it.copy(edit=true) },tab("알람") { it.copy(path="r.9") },
            // The user can open another tab, or switch an alarm, while the window is checked.
            screen(listOf(alarm(true),alarm(false,1))+tabs("스톱워치")),screen(tabs("타이머")),
            screen(listOf(alarm(false),alarm(false,1))+after),screen(listOf(alarm(true),alarm(true,1))+after),
            screen(after+after.last().copy(path="r.2"))))
            assertNull(target.rebind(before,bad))
        assertNull(clock("알람").rebind(before,before))
    }

    @Test fun aKnownTabAsksTheUserInsteadOfReadingAnImage() {
        // Replay a clock whose requested tab never appears, or never becomes unambiguous.
        for (named in listOf(false,true)) {
            var asked=false
            var checks=0
            var time=820L
            val steps=mutableListOf<ClockStep>()
            while (true) {
                val step=ClockStep.of(false,named,asked,checks,time<ClockStep.LIMIT)
                steps.add(step)
                when (step) {
                    ClockStep.RECHECK -> { checks++; time+=460 }
                    ClockStep.ASK_MODEL -> { asked=true; time+=900 }
                    else -> break
                }
                assertTrue(steps.size<20)
            }
            assertEquals(ClockStep.ASK_USER,steps.last())
            assertEquals(if (named) 1 else 0,steps.count { it==ClockStep.ASK_MODEL })
            assertTrue(time<=ClockStep.LIMIT+900)
        }
        assertEquals(ClockStep.TAP,ClockStep.of(true,true,false,0,true))
        // Two checks that never answer still leave time for a third. Each needs a new stable pair.
        assertTrue(820L+2*(ClockStep.CAPTURE+460L)<=ClockStep.LIMIT+200L)
        // A late but valid tab is still opened. An unanswered menu is not asked about twice.
        assertEquals(ClockStep.TAP,ClockStep.of(true,true,true,9,false))
        assertEquals(ClockStep.ASK_MODEL,ClockStep.of(false,true,false,0,false))
        assertEquals(ClockStep.ASK_USER,ClockStep.of(false,true,true,2,false))
    }

    @Test fun otherSelectionsAndEditableTabsStillStopTheShortcut() {
        val target=clock("타이머")
        val base=tabs("알람")
        val row=alarm(false).copy(selected=true,checkable=false)
        for (bad in listOf(base+row,base.map { if (it.label=="타이머") it.copy(edit=true) else it },
            base.map { if (it.label=="타이머") it.copy(checkable=true) else it },
            base.map { if (it.selected) it.copy(checkable=true) else it },
            base.map { if (it.selected) it.copy(edit=true) else it },fields)) {
            assertNull(target.directTarget(screen(bad)))
            assertFalse(target.reached(screen(bad)))
        }
        // An unknown app keeps the stricter rule.
        val other=PhoneTask(LauncherApp("전시관","org.test.gallery","A"),"전시관 앱에서 타이머 열어 줘")
        val generic=checkNotNull(TabNavigation.from(other))
        for (content in listOf(fields,listOf(alarm(true))))
            assertNull(generic.target(PhoneScreen(other.app.pkg,7,content+base)))
    }
}
