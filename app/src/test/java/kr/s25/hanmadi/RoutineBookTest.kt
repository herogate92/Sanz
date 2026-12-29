package kr.s25.hanmadi

import org.junit.Assert.*
import org.junit.Test

class RoutineBookTest {
    private val a=Planner.samples[1]
    private val b=Planner.samples[6]
    private fun book() = RoutineBook("$a\n$b","")
    @Test fun preservesLegacyCommands() {
        val book=book()
        assertEquals(listOf(a,b), book.commands)
        assertNull(book.resolve("아침 루틴"))
        assertEquals("", book.encode())
    }
    @Test fun voiceAndKeyboardResolveTheSamePreview() {
        val book=book()
        assertNull(book.rename(b,"아침 준비"))
        for (value in listOf("아침 준비 루틴", "아침준비 루틴을 실행해 줘!", "아침 준비 루틴 불러 주세요.")) {
            assertEquals(b, book.resolve(value))
        }
        val review=Review()
        assertNull(review.consume(10))
        val saved=book.resolve("아침 준비 루틴")
        review.present(review.invalidate(), Planner.example(checkNotNull(saved)), 123)
        assertEquals(3, review.consume(124)?.steps()?.size)
        assertNull(review.consume(125))
    }
    @Test fun aliasIsMatchedAsAWhole() {
        val book=book()
        book.rename(a,"아침")
        for (input in listOf("아침","아침 루틴 말고","아침 루틴 실행하지 마","아침 루틴 그리고 시계","아침 루틴\n","아침 루틴 결제"))
            assertNull(book.resolve(input))
    }
    @Test fun rejectCollisionsAndInvalidNames() {
        val book=book()
        assertNull(book.rename(a,"샌즈 One"))
        assertNotNull(book.rename(b,"샌즈one"))
        for (input in listOf("", "이름\n침입","아침 루틴","계산기 열어 줘","로그인","1234","메일@email.com","A".repeat(17)))
            assertNotNull(book.rename(b,input))
        assertNull(book.name(b))
    }
    @Test fun persistenceUsesOriginalCommandAsKey() {
        val before=book()
        before.rename(a,"실습")
        val loaded=RoutineBook("$b\n$a",before.encode())
        assertEquals(a, loaded.resolve("실습 루틴"))
        assertNull(loaded.rename(a,"계산 연습"))
        assertNull(loaded.resolve("실습 루틴"))
        loaded.forget(a)
        assertEquals("", loaded.encode())
        assertEquals(listOf(b,a), loaded.commands)
    }
    @Test fun orphanedOrManipulatedEntriesIgnored() {
        val book=RoutineBook("$b\n결제해 줘","결제해 줘\t아침\n$a\t점심\n$b\t저녁\t외부")
        assertEquals(listOf(b),book.commands)
        assertEquals("",book.encode())
    }
    @Test fun aliasReviewHasNormalTimeout() {
        val book=book()
        book.rename(b,"저녁")
        val review=Review()
        review.present(review.invalidate(),Planner.example(book.resolve("저녁 루틴")!!),0)
        assertNull(review.consume(30_000))
    }
}
