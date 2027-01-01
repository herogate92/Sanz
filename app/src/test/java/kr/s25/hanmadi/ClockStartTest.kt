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

    /** A pretend clock. [answer] is how long a capture takes, or null when it never answers. */
    private fun replay(first:Long, tabAt:Long?, answer:Long?):Pair<ClockStep,Long> {
        var time=first
        var checks=0
        while (true) {
            assertTrue(++checks<20)
            when (ClockStep.of(tabAt!=null && time>=tabAt,time)) {
                ClockStep.TAP -> {
                    if (answer!=null && answer<=ClockStep.CAPTURE) return ClockStep.TAP to time+answer
                    time+=ClockStep.CAPTURE
                    if (ClockStep.of(false,time)!=ClockStep.RECHECK) return ClockStep.ASK_USER to time
                    time+=ClockStep.PAUSE
                }
                ClockStep.RECHECK -> time+=ClockStep.PAUSE
                ClockStep.ASK_USER -> return ClockStep.ASK_USER to time
            }
        }
    }
    @Test fun oneDeadlineCoversEveryCheckAndTheTap() {
        val last=ClockStep.LIMIT+ClockStep.CAPTURE
        for (first in listOf(170L,820L,3_000L,3_999L,4_000L,9_000L)) for (tabAt in listOf(null,0L,2_500L,3_990L,4_001L,60_000L))
            for (answer in listOf(40L,1_200L,1_201L,5_000L,null)) {
                val (step,at)=replay(first,tabAt,answer)
                val label="$first/$tabAt/$answer -> $step $at"
                assertNotEquals(label,ClockStep.RECHECK,step)
                assertTrue(label,at<=maxOf(last,first))
                if (step==ClockStep.TAP) assertTrue(label,at<=last && answer!! <=ClockStep.CAPTURE)
                if (tabAt==null || tabAt>ClockStep.LIMIT || answer==null || answer>ClockStep.CAPTURE || first>=ClockStep.LIMIT)
                    assertEquals(label,ClockStep.ASK_USER,step)
            }
        assertEquals(ClockStep.TAP to 860L,replay(820,0,40))
        // One unanswered capture still leaves time for another.
        assertTrue(820L+2*(ClockStep.CAPTURE+ClockStep.PAUSE)<=last)
    }

    @Test fun anUnknownSelectedTabNeedsABarOfKnownTabs() {
        val labels=listOf("알람","시계","타이머","스톱워치","취침")
        fun bar(from:String) = labels.mapIndexed { i,name ->
            PhoneItem("r.1.$i",name,"tab",i*200,2100,i*200+190,2250,tap=true,selected=name==from) }
        for (from in labels-"타이머") assertEquals(from,"타이머",turn("타이머",screen(bar(from))).directTab(clock("타이머"))?.node?.label)
        val asleep=bar("취침")
        for (bad in listOf(
            asleep.filter { it.label!="스톱워치" },                                    // one sibling can be a coincidence
            asleep.map { if (it.label=="스톱워치") it.copy(top=300,bottom=450) else it },  // not in the same row
            asleep.map { if (it.label=="스톱워치") it.copy(checkable=true,toggle=false) else it },
            asleep.map { if (it.label=="취침") it.copy(edit=true) else it },
            asleep.map { it.copy(selected=false) },
            asleep+asleep.single { it.label=="타이머" }.copy(path="r.9",top=300,bottom=450)))
            assertNull(turn("타이머",screen(bad)).directTab(clock("타이머")))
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
