package kr.s25.hanmadi

import org.junit.Assert.*
import org.junit.Test

class RoutineDraftTest {
    @Test fun emptyHasNoReview(){
        assertNull(RoutineDraft().command)
        assertTrue(RoutineDraft("계좌번호 알려 줘").steps.isEmpty())
    }
    @Test fun allExistingExamplesRoundTrip(){
        for(line in Planner.samples) {
            val draft=RoutineDraft(line)
            assertNotNull(line,draft.command)
            assertEquals(line,draft.steps,RoutineDraft(draft.command!!).steps)
        }
    }
    @Test fun allGoalsRoundTrip(){
        val list=Destination.entries.map {Goal.Open(it)}+TabName.entries.map {Goal.Tab(it)}+
            (1..2).map {Goal.Scroll(it)}+Routes.cities.map {Goal.Find(it)}+
            ('0'..'9').map {Goal.Key(it)}+"+-*".map { Goal.Math(999,it,1) }
        for(g in list) {
            val line=RoutineDraft.sentence(g)
            assertEquals(line,listOf(g),RoutineDraft(line).steps)
        }
    }
    @Test fun fiveAllowedSixthRejected(){
        val draft=RoutineDraft()
        val all=Destination.entries.take(6)
        all.take(5).forEach { assertTrue(draft.append(RoutineDraft.sentence(Goal.Open(it)))) }
        val before=draft.command
        assertFalse(draft.append(RoutineDraft.sentence(Goal.Open(all.last()))))
        assertEquals(before,draft.command)
        assertEquals(5,RoutineDraft(before!!).steps.size)
    }
    @Test fun nestedStepsRejected(){
        val draft=RoutineDraft("저장 공간 설정 열어 줘")
        assertFalse(draft.append("시계 열어 줘 그리고 이미지 삭제해 줘"))
        assertFalse(draft.append("시계 열어 줘 그리고 지도 열어 줘"))
        assertEquals(1,draft.steps.size)
    }
    @Test fun unsupportedInputCannotReplaceDraft(){
        val draft=RoutineDraft("갤러리 열어 줘")
        listOf("삭제해 줘","문자 보내줘","와이파이 꺼 줘","앱 설치해 줘","", "X".repeat(99)).forEach {
            assertFalse(draft.append(it))
        }
        assertEquals(listOf(Goal.Open(Destination.GALLERY)),draft.steps)
    }
    @Test fun rejectSemanticDuplicates(){
        val draft=RoutineDraft("계산기에서 12 더하기 7 계산해 줘")
        assertFalse(draft.append("계산기에서 12+7 계산해 줘"))
        assertTrue(draft.append("계산기에서 12-7 계산해 줘"))
    }
    @Test fun moveThenRemove(){
        val draft=RoutineDraft(Planner.samples[6])
        val original=draft.steps
        assertTrue(draft.move(0,1))
        assertEquals(listOf(original[1],original[0],original[2]),draft.steps)
        assertTrue(draft.move(2,-1))
        assertTrue(draft.remove(1))
        assertEquals(listOf(original[1],original[0]),RoutineDraft(draft.command!!).steps)
    }
    @Test fun invalidIndicesRejected(){
        val draft=RoutineDraft(Planner.samples[6])
        val copy=draft.steps
        assertFalse(draft.remove(-1))
        assertFalse(draft.remove(3))
        assertFalse(draft.move(0,-1))
        assertFalse(draft.move(0,2))
        assertFalse(draft.move(2,1))
        assertFalse(draft.move(4,-1))
        assertEquals(copy,draft.steps)
    }
    @Test fun entireDraftCanBeCleared(){
        val draft=RoutineDraft("연습장에서 부산 찾아 줘")
        assertTrue(draft.remove(0))
        assertNull(draft.command)
        assertTrue(draft.append("지도 열어 줘"))
    }
    @Test fun legacyStorageAndNewDraftCoexist(){
        val old="시계에서 타이머 열고 저장 공간 설정 열어 줘"
        val draft=RoutineDraft(old)
        assertTrue(draft.move(0,1))
        val list=Routines.add(listOf(old),draft.command!!)!!
        assertEquals(2,list.size)
        assertEquals(list,Routines.list(list.joinToString("\n")))
        assertEquals(old,list.last())
    }
    @Test fun commandBoundedAndParseable(){
        val steps=(1..5).map { Goal.Math(999,'*',900+it) }
        val line=RoutineDraft.encode(steps)!!
        assertTrue(line.length<=Planner.MAX_INPUT)
        assertEquals(steps,RoutineDraft(line).steps)
    }
    @Test fun expiryAfterEditing(){
        val r=Review()
        val draft=RoutineDraft(Planner.samples[6])
        val n=r.invalidate()
        r.present(n,Planner.example(draft.command!!),100)
        r.invalidate()
        draft.remove(0)
        assertNull(r.consume(101))
        assertFalse(r.present(n,Planner.example(draft.command!!),200))
    }
}
