package kr.s25.hanmadi

import org.junit.Assert.*
import org.junit.Test

class ResultTitleTest {
    private val wanted = "달빛 이야기"
    private fun row() = ResultTitle(Planner.compact(wanted))

    @Test fun titleWinsEvenIfThePublisherAlsoMentionsTheQuery() {
        for (titleId in listOf("title","book_title","bookTitle","text1","itemName","headline","file_name")) {
            val book = row()
            book.observe("",null,"달빛 이야기, 달빛 출판사")
            book.observe(titleId,wanted,null)
            book.observe("text2","달빛 출판사",null)
            book.observe("","초판",null)
            assertEquals(wanted,book.exact)
            assertTrue(book.possible)
        }
    }

    @Test fun subtitleIsNeverAnExactTitle() {
        for (field in listOf("text2","subTitle","subtitle","author_name","item_publisher","artist",
                "channel_title","summary","description","release_date","itemPrice","rating")) {
            val book = row()
            book.observe(field,wanted,null)
            assertFalse(book.possible)
            book.observe("title","시집 모음",null)
            assertNull(book.exact)
        }
    }

    @Test fun anExactDescriptionCannotOverrideADifferentVisibleTitle() {
        val book = row()
        book.observe("",null,wanted)
        book.observe("title","시집 모음",wanted)
        book.observe("",null,wanted)
        assertNull(book.exact)
        assertFalse(book.possible)
    }

    @Test fun conflictingFieldsWithTheSameRoleStopSelection() {
        for (name in listOf("title","")) {
            for (texts in listOf(listOf(wanted,"달빛 이야기 모음"),listOf("달빛 이야기 모음",wanted))) {
                val book = row()
                texts.forEach { book.observe(name,it,null) }
                assertNull(book.exact)
                assertTrue(book.possible)
            }
        }
    }

    @Test fun aSummaryCanAppearBeforeOrAfterTheTitle() {
        val a = row()
        val b = row()
        a.observe("","달빛 문고",null)
        a.observe("title",wanted,null)
        b.observe("title",wanted,null)
        b.observe("","달빛 문고",null)
        assertEquals(wanted,a.exact)
        assertEquals(wanted,b.exact)
        assertEquals(a.fingerprint,b.fingerprint)
    }

    @Test fun progressFollowsTheTitleWhenMetadataChanges() {
        val first = row()
        val second = row()
        first.observe("author","달빛 출판사",null)
        second.observe("author","달빛 출판사",null)
        first.observe("title","달빛 이야기 1권",null)
        second.observe("title","달빛 이야기 2권",null)
        assertNotEquals(first.fingerprint,second.fingerprint)
        val previous = first.fingerprint
        first.observe("date","방금 전",null)
        assertEquals(previous,first.fingerprint)
    }

    @Test fun aSingleAccessibleNameStillWorksAndPartialTitlesCannotMatch() {
        val exact = row()
        exact.observe("",null," 달빛  이야기 ")
        assertEquals("달빛  이야기",exact.exact)
        val other = row()
        other.observe("title",wanted+" 모음",null)
        assertNull(other.exact)
        assertFalse(other.possible)
    }

    @Test fun timerTextDoesNotChangeTheRowFingerprint() {
        val book = row()
        book.observe("","12:01",null)
        assertNull(book.fingerprint)
        book.observe("",wanted,null)
        book.observe("","12:02",null)
        assertEquals(wanted,book.exact)
        assertEquals(Planner.compact(wanted).hashCode(),book.fingerprint)
    }

    @Test fun repeatedCopiesOfTheSameTitleInsideOneControlAgree() {
        val book = row()
        book.observe("title","달빛이야기",null)
        book.observe("title",wanted,null)
        assertEquals(wanted,book.exact)
    }

    @Test fun rejectAdBadgesIncludingSeparateLines() {
        for (text in listOf("스폰서","광고 · 더보기","오늘의 책\n광고","Sponsored: Demo","AD"))
            assertTrue(ResultTitle.sponsored(text))
        assertFalse(ResultTitle.sponsored("광고의 역사"))
        assertFalse(ResultTitle.sponsored("Adventure"))
    }
}
