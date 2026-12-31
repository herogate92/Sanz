package kr.s25.hanmadi

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime
import java.time.LocalTime

class SpacesTest {
    private val now = LocalDateTime.parse("2026-12-30T10:00:26")
    private val today = now.toLocalDate()
    private val a = MySpace("처음",0,listOf(SpaceTask("미정"),SpaceTask("오후",today,LocalTime.NOON)))
    private val b = MySpace("두 번째",1,listOf(SpaceTask("내일",today.plusDays(1)),SpaceTask("지난 일",today.minusDays(1))))
    private val all = listOf(a,b)

    @Test fun noInventedSchedule() {
        for (spaces in listOf(emptyList(),listOf(MySpace("빈 공간",0)))) {
            val day = Briefing(spaces,now)
            assertTrue(day.items.isEmpty())
            assertNull(day.next)
            assertFalse(day.headline.contains("완료"))
        }
    }
    @Test fun priorityAndScope() {
        val day = Briefing(all,now)
        assertEquals(listOf("지난 일","오후","미정","내일"),day.pending.map { it.task.title })
        assertEquals("기한 지남 1개  ·  오늘 1개  ·  날짜 없음 1개  ·  예정 1개",day.summary)
        assertEquals("12:00  ·  오후",Briefing(listOf(a),now).headline)
        assertEquals("내일",b.tasks.first().whenLabel(today))
    }
    @Test fun minutesAndMidnight() {
        val t = SpaceTask("약속",today,LocalTime.of(10,0))
        assertFalse(t.overdue(now))
        assertTrue(t.overdue(now.plusMinutes(1)))
        assertFalse(SpaceTask("오늘",today).overdue(now))
        assertTrue(SpaceTask("오늘",today).overdue(now.plusDays(1)))
        assertFalse(t.copy(done=true).overdue(now.plusDays(1)))
        assertEquals("2027-01-01",SpaceTask("새해",today.plusDays(2)).whenLabel(today))
    }
    @Test fun editsRetainTaskIdentityAndProgress() {
        val other = b.toggle(1).copy(cover=5,name="새 이름")
        assertEquals(b.id,other.id)
        assertEquals(1,other.completed)
        assertEquals("오후",Briefing(listOf(a,other),now).next!!.task.title)
        assertEquals("모두 완료",other.toggle(0).status)
        assertNull(Briefing(listOf(other.toggle(0)),now).next)
        assertEquals(b,b.toggle(1).toggle(1))
    }
    @Test fun questionsStayInScope() {
        val day = Briefing(all,now)
        assertTrue(day.answer("뭐부터 할까?")!!.contains("지난 일"))
        assertFalse(day.answer("오늘 할 일 알려 줘")!!.contains("지난 일"))
        assertTrue(day.answer("내일 할 일")!!.contains("두 번째"))
        assertFalse(Briefing(listOf(a),now).answer("남은 일 알려 줘")!!.contains("지난 일"))
        assertNull(day.answer("캘린더에서 내일 할 일 보여 줘"))
        assertNull(day.answer("What should I do next?"))
    }
    @Test fun onlyExplicitSpaceCommands() {
        fun parse(s:String) = SpaceRequest.parse(s,all,b)
        assertEquals(SpaceRequest.ListAll,parse("내 공간 열어 줘"))
        assertEquals(SpaceRequest.Create("새 프로젝트"),parse("새 프로젝트 공간 만들어 줘"))
        assertEquals(SpaceRequest.Brief(null),parse("오늘의 브리핑 보여 줘"))
        assertEquals(SpaceRequest.Brief(a),parse("처음 브리핑"))
        assertEquals(SpaceRequest.Brief(b),parse("공간 브리핑"))
        assertEquals(SpaceRequest.Open(b),parse("두번째 공간 열어줘"))
        assertEquals(SpaceRequest.Add(b,"우산 챙기기"),parse("할 일 우산 챙기기 추가해 줘"))
        for (line in listOf("설정에서 저장 공간 열어 줘","저장 공간 만들어 줘","Why is the sky blue?",
            "오늘의 뉴스 보여줘","메모에 할 일 추가해 줘","처음 루틴 실행해 줘")) assertNull(parse(line))
        assertNull(SpaceRequest.parse("할 일 우산 추가",all,null))
    }
}
