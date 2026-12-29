package kr.s25.hanmadi

import org.junit.Assert.*
import org.junit.Test

class ArticleDigestTest {
    private val source = (1..12).map { "바다에 나간 ${it}번째 배가 돌아왔습니다." }

    @Test fun preservesTheOpeningAndEndingAndSortsTheModelChoices() {
        val result = ArticleDigest.highlights("항해",source) { prompt ->
            assertTrue(source.all { it in prompt })
            "8, 3"
        }
        assertEquals(listOf(source.first(),source[3],source[8],source.last()),result)
    }

    @Test fun unsafeOrOutOfRangeRankingCannotGenerateTextOrCommands() {
        for (code in listOf("TAP","2,3\nDOWN","1,1","0","4","-1","1,11","1,2,3","")) {
            val result = ArticleDigest.highlights("항해",source) { code }
            assertEquals(listOf(source[0],source[4],source[7],source[11]),result)
        }
    }

    @Test fun twoChoicesAtTheEndCannotCrowdOutTheFirstHalfOfTheArticle() {
        val result = ArticleDigest.highlights("항해",source) { "10,8" }
        assertEquals(listOf(source[0],source[4],source[8],source[11]),result)
        val five = ArticleDigest.highlights("항해",source.take(5)) { "2,3" }
        assertEquals(listOf(source[0],source[1],source[2],source[4]),five)
    }

    @Test fun shortAndDuplicatePassagesUseTheOriginalWordingWithoutAnotherInference() {
        val first = source.take(4)
        val result = ArticleDigest.highlights("항해",first + first.map { it.replace(" ","   ").trimEnd('.') }) {
            error("unnecessary inference")
        }
        assertEquals(first,result)
    }

    @Test fun longArticlesAreReducedInBoundedBatchesAcrossTheEntireStory() {
        val all = (1..108).map { "항해 기록 제${it}장에 적힌 내용입니다." }
        val reviewed = mutableSetOf<String>()
        val result = ArticleDigest.highlights("항해",all) { prompt ->
            val included = all.filter { it in prompt }
            assertTrue(included.size <= 14)
            reviewed.addAll(included)
            "2,1"
        }
        assertEquals(all.toSet(),reviewed)
        assertEquals(4,result.size)
        assertEquals(all.first(),result.first())
        assertEquals(all.last(),result.last())
        assertEquals(all.filter { it in result },result)
    }

    @Test fun repeatedSerialHeadingsDoNotOccupyMultipleHighlights() {
        val day = "항해 1일째, 항구를 떠난 배 12척이 섬에 도착했습니다."
        val repeat = day.replace("1일째","13일째")
        val changed = day.replace("12척","14척")
        val journal = "기록 3일차에 어선들이 새로운 항로를 발견했습니다."
        val all = listOf(day,repeat,changed,journal,journal.replace("3일","9일"))
        assertEquals(listOf(day,changed,journal),ArticleDigest.highlights("섬",all) { error("short") })
        assertNotEquals(ArticleDigest.key(day),ArticleDigest.key(repeat))
    }

    @Test fun aPlainPassageAndItsDatedReprintShareOneHighlight() {
        val original = "주민들이 태양광 전지와 축전지를 연결하자 작은 시험등이 켜졌습니다."
        val tagged = "바다 기록 19일째, $original"
        val changed = "바다 기록 20일째, "+original.replace("켜졌습니다","꺼졌습니다")
        assertEquals(listOf(original,changed),
            ArticleDigest.highlights("물결",listOf(original,tagged,changed)) { error("short") })
    }

    @Test fun longerTextIsOnlyAllowedForBodyNodesAndKeepsSensitiveContentChecks() {
        val long = source.joinToString(" ").repeat(14)
        assertFalse(DetailReader.safe(long))
        assertTrue(DetailReader.safe(long,body=true))
        for (extra in listOf(" 인증번호"," 로그인"," https://"," 010-0000-0000","<|","|>","\u202e"))
            assertFalse(DetailReader.safe(long+extra,body=true))
        assertFalse(DetailReader.safe("글".repeat(16_385),body=true))
    }
}
