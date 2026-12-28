package kr.s25.hanmadi

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files

class PlannerTest {
    @Test fun examplesAreRunnable() {
        assertEquals(listOf(Plan.Calculator, Plan.Digit('7'), Plan.Display, Plan.Wifi),
            Planner.samples.takeLast(4).map(Planner::example))
        Planner.samples.forEach { assertNotNull(it, Planner.example(it)) }
    }

    @Test fun localKoreanVariants() {
        assertEquals(Plan.Display, Planner.example("디스플레이 설정 보여 주세요."))
        assertEquals(Plan.Wifi, Planner.example("Wi-Fi 설정 열어줘!"))
        assertEquals(Plan.Digit('0'), Planner.example("계산기에서 숫자 0 한 번 눌러 줘"))
    }

    @Test fun spokenKoreanDigitsAreBoundToRequestedKey() {
        "영일이삼사오육칠팔구".forEachIndexed { index, word ->
            val request = "계산기에서 숫자 $word 한 번 눌러 줘"
            assertEquals(Plan.Digit(index.digitToChar()), Planner.example(request))
            assertEquals(Plan.Digit(index.digitToChar()), Planner.decode(request, "D$index"))
            assertNull(Planner.decode(request, "D${(index+1)%10}"))
        }
        assertEquals(Plan.Digit('0'), Planner.example("계산기에서 공 눌러줘"))
        assertNull(Planner.example("계산기에서 칠팔 눌러 줘"))
    }

    @Test fun noSubstringOrMultiCommand() {
        listOf("계산기 열어 줘 그리고 종료", "계산기에서 42 눌러줘", "계산기", "계산기에서 ７ 눌러줘",
            "메시지 보내", "계산기 열지 마", "와이파이를 꺼 줘").forEach { assertNull(it, Planner.example(it)) }
    }

    @Test fun refusesSensitiveAndInvalidInputs() {
        listOf("", "   ", "123\nCALC", "취소", "인 증 번 호", "송금해", "삭제", "지금 그만", "가".repeat(97))
            .forEach { assertFalse(it, Planner.allowed(it)) }
    }

    @Test fun acceptsOnlyOneModelCode() {
        val s = "계산기에서 7 눌러줘"
        listOf("D8", "D７", "D7 D8", "D7\nCALC", "NO", "CALC()", "{\"action\":\"WIFI\"}", "open:bank", "D70", "D7.")
            .forEach { assertNull(it, Planner.decode(s, it)) }
        assertEquals(Plan.Digit('7'), Planner.decode(s, " D7\n"))
        assertEquals(Plan.Display, Planner.decode("밝기를 조절하는 메뉴 열어줘", "DISPLAY"))
        assertEquals(Plan.Wifi, Planner.decode("무선 네트워크 설정", "WIFI"))
        assertEquals(Plan.Calculator, Planner.decode("계산기 좀", "CALC"))
        assertNull(Planner.decode("전화기에서 7 눌러", "D7"))
        assertNull(Planner.decode("계산기에서 77 눌러", "D7"))
        assertNull(Planner.decode("비밀번호", "CALC"))
    }

    @Test fun confirmOnceAndExpire() {
        val state = Review()
        val first = state.invalidate()
        assertTrue(state.present(first, Plan.Wifi, 100))
        assertEquals(Plan.Wifi, state.consume(101))
        assertNull(state.consume(102))
        assertFalse(state.present(first, Plan.Display, 103))
        state.present(state.invalidate(), Plan.Calculator, 500)
        assertNull(state.consume(30_500))
    }

    @Test fun newEditInvalidatesOldInference() {
        val state = Review()
        val old = state.invalidate()
        state.invalidate()
        assertFalse(state.present(old, Plan.Calculator, 0))
        assertNull(state.consume(0))
    }

    @Test fun allowlistedForeground() {
        val p = Page(Routes.calculator.first(), 1, listOf("K7"), "")
        val goal = Goal.Key('7')
        assertEquals(Step.Act("K7"), Guide.decide(goal, p, 0))
        assertTrue(Guide.decide(goal, p.copy(pkg="another.app"), 0) is Step.Halt)
        assertTrue(Guide.decide(goal, p.copy(keys=listOf("K7","K7")), 0) is Step.Halt)
        assertEquals(Step.Wait, Guide.decide(goal, p.copy(keys=emptyList()), 0))
    }

    @Test fun ambiguousStaleAndCancelledBlocked() {
        val guard = Lease(0)
        val ticket = guard.ticket()
        assertTrue(guard.consume(ticket, 10))
        assertFalse(guard.consume(ticket, 10))
        val later = guard.ticket()
        guard.end()
        assertFalse(guard.consume(later, 11))
        assertFalse(guard.live(12))
    }

    @Test fun exactDigitLabels() {
        assertEquals("K7", Controls.calc(listOf("7")))
        assertEquals("K7", Controls.calc(listOf("7", "7")))
        assertNull(Controls.calc(listOf("17")))
        assertNull(Controls.calc(listOf("7", "결제")))
        assertNull(Controls.calc(listOf("", "")))
    }

    @Test fun incorrectFileNeverReplacesExistingModel() {
        val dir = Files.createTempDirectory("sanz-model-test").toFile()
        val target = File(dir, LocalModel.FILE)
        try {
            target.writeText("previous")
            val result = runCatching { LocalModel.install("wrong".byteInputStream(), target) {} }
            assertTrue(result.exceptionOrNull() is IllegalArgumentException)
            assertEquals("previous", target.readText())
            assertFalse(File(dir, LocalModel.FILE + ".part").exists())
        } finally {
            target.delete()
            dir.delete()
        }
    }
}
