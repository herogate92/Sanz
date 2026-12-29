package kr.s25.hanmadi

/** One clickable row can expose a title, a summary and several other text nodes. */
internal class ResultTitle(private val target: String) {
    private var priority = 0
    private var matched: String? = null
    private var other = false
    var fingerprint: Int? = null
        private set

    // A conflicting title must prevent both opening this row and scrolling past it.
    val possible get() = matched != null
    val exact get() = matched?.takeUnless { other }

    fun observe(id: String, text: CharSequence?, description: CharSequence?) {
        val visibleText = !text.isNullOrBlank()
        val raw = (if (visibleText) text else description)?.toString()?.trim().orEmpty()
        if (raw.isEmpty()) return
        val field = id.replace(camelCase,"$1_$2").lowercase()
        val rank = when {
            secondary.containsMatchIn(field) -> return
            primary.containsMatchIn(field) -> if (visibleText) 4 else 3
            visibleText -> 2
            else -> 1
        }
        if (rank < priority) return
        val key = Planner.compact(raw)
        if (key.isBlank() || rank < 3 && clock.matches(raw)) return
        if (rank > priority) {
            priority = rank
            matched = null
            other = false
            fingerprint = key.hashCode()
        }
        if (key == target) matched = raw else other = true
    }

    companion object {
        private val clock = Regex("""\d{1,2}:\d{2}(?::\d{2})?\s*(?:AM|PM)?""", RegexOption.IGNORE_CASE)
        private val camelCase = Regex("([a-z0-9])([A-Z])")
        private val primary = Regex("(?:^|_)(?:title|headline|text1|file_name|display_name|item_name|book_name)(?:_view)?$")
        private val secondary = Regex("(?:^|_)(?:sub_?title|author|publisher|artist|channel|summary|description|caption|text2|date|duration|price|rating)(?:_|$)")
        private val ad = Regex("""(?:광고|스폰서|sponsored|advertisement|ad)(?:\s*[·|:-].*)?""",RegexOption.IGNORE_CASE)
        fun sponsored(label: String) = label.lineSequence().any { ad.matches(it.trim()) }
    }
}
