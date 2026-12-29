package kr.s25.hanmadi

/** SAVE may expose the header, body and inset cards as one list of siblings. */
internal data class NewsColumn(val left: Int, val right: Int) {
    companion object {
        fun paragraphs(width: Int, columns: List<NewsColumn?>): IntRange? {
            if (width <= 0) return null
            val date = columns.indexOfFirst { it != null && it.right-it.left >= width*3/4 }
            // A row of source actions precedes the date and headline. Stop at
            // the first different margin or control, including recommendation cards.
            if (date < 1 || columns[date-1] != null) return null
            val column = columns[date] ?: return null
            val start = date + 2
            if (columns.getOrNull(date+1) != column || columns.getOrNull(start) != column) return null
            var end = start
            while (columns.getOrNull(end+1) == column) end++
            return start..end
        }
    }
}

/** A position can authorize one forward movement in a previously opened document.
 * On a feed the next viewport must overlap the old one. In a book the reported
 * page counter must advance by exactly one, even when the next button persists.
 */
data class ReadingPosition(
    val container: String, val number: Int = 0, val total: Int = 0,
    val visible: Set<Long> = emptySet(), val nextControl: String? = null, val revealHeight: Int = 0
) {
    fun follows(pkg: String, previous: ReadingPosition?, pane: ArticlePane?): Boolean {
        if (pane == null || pane.id != container || pane.backward != (previous != null) ||
            previous != null && previous.container != container) return false
        if (pane.forward != null && !allows(pkg,pane.forward)) return false
        return when (pkg) {
            READEST -> number in 1..total && (pane.forward != null) == (number < total) &&
                if (previous == null) number == 1
                else previous.total == total && number == previous.number + 1
            SAVE -> number == 0 && total == 0 && container.isNotBlank()
            FEEDER -> number == 0 && total == 0 && visible.isNotEmpty() &&
                (previous == null || visible.any(previous.visible::contains))
            else -> false
        }
    }

    fun confirmsReveal(id: String, height: Int) =
        revealHeight > 0 && nextControl == id && height > revealHeight

    fun allows(pkg: String, move: Move) = when (pkg) {
        SAVE -> move.kind == MoveKind.DOWN && move.identity == (nextControl ?: container)
        FEEDER -> move.kind == MoveKind.DOWN && move.identity == container
        READEST -> number in 1 until total && move.kind == MoveKind.NEXT_PAGE && move.identity == nextControl
        else -> false
    }

    companion object {
        const val FEEDER = "com.nononsenseapps.feeder"
        const val READEST = "com.bilingify.readest"
        const val SAVE = "com.savenews.app"
        fun supported(pkg: String) = pkg == FEEDER || pkg == READEST || pkg == SAVE
        fun ignoreComment(pkg: String, field: String, focused: Boolean, hint: Boolean, empty: Boolean,
                          belowBody: Boolean) = pkg == SAVE && field.substringAfterLast('/') == "comment-input" &&
            belowBody && !focused && (empty || hint)
        val request = Regex("(?:지금|현재|열린|열어둔|지금열린|지금열어둔)(?:이)?(?:글|기사|뉴스|책|전자책|본문)(?:을|를)?(?:전체|전부|끝까지)(?:를|을)?(?:읽고)?요약(?:해|하기)?(?:줘|주세요|줄래)?")
        private val counter = Regex("""^(?:On\s+)?(\d{1,5})\s*(?:of|/)\s*(\d{1,5})(?:\s*pages?|\s*쪽)?(?:,.*)?$""",RegexOption.IGNORE_CASE)
        private val korean = Regex("""^(?:전체\s*)?(\d{1,5})\s*(?:페이지|쪽)\s*중\s*(\d{1,5})(?:\s*페이지|\s*쪽)?(?:,.*)?$""")
        fun pages(text: String): Pair<Int,Int>? {
            val en = counter.matchEntire(text.trim())
            val m = en ?: korean.matchEntire(text.trim()) ?: return null
            val page = m.groupValues[if (en == null) 2 else 1].toInt()
            val total = m.groupValues[if (en == null) 1 else 2].toInt()
            return (page to total).takeIf { page in 1..total }
        }
        fun nextLabel(text: String) = Regex("""(?:Next Page|다음 페이지|다음 쪽)(?:,\s*(?:Page\s*\d+|\d+\s*(?:페이지|쪽)))?""",RegexOption.IGNORE_CASE)
            .matches(text.trim())
    }
}
