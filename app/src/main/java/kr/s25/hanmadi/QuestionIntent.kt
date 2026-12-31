package kr.s25.hanmadi

/** Run before command normalization, including when a previous app is selected.
 * A question quoted inside an explicit search or message is its payload. */
internal object QuestionIntent {
    private val ending = Regex("""[?？‽][?？‽!！.。\s"'”’)]*$""")
    private val english = Regex(
        """^(?:why|how|what|where|when|who|whose|which|is|are|was|were|do(?!\s+(?:a\s+)?search\b)|does|did|has|have|can|could|will|would|should|explain|tell\s+me)\b""",
        RegexOption.IGNORE_CASE)
    private val korean = Regex(
        """(?:어디(?:에)?(?:야|있어|있지|있나)?|몇시(?:야|지|인가)|무슨앱(?:이야|이지|인가)|뭔가|맞아|한가|인가|되나|하나요|있나|할까|아니야)(?:요)?$""")
    private val method = Regex("""는(?:방법|법)(?:이뭐야|좀)?(?:알려(?:줘|주세요))?$""")
    private val ability = Regex("""(?:줄|열|갈|쓸|켤|볼|할|보낼|있을)수있(?:어|지|나|을까)(?:요)?$|(?:해|워|어|아|켜|여)도(?:돼|되나|될까)(?:요)?$""")
    private val explanation = Regex("""왜|어째서|어떻게|무슨뜻|뭐지|뭔지|뭐야|뭐예요|무엇인가""")
    private val payload = Regex("""(?:검색해|찾아|보내|전송해|입력해|적어|써)(?:줘|주세요|줄래)?$""")

    fun englishQuestion(line: String) = english.containsMatchIn(line)

    fun isQuestion(input: String): Boolean {
        val line=input.trim()
        if (ending.containsMatchIn(line)) return true
        val compact=Planner.compact(line)
        if (payload.containsMatchIn(compact)) return false
        return englishQuestion(line) || korean.containsMatchIn(compact) || method.containsMatchIn(compact) ||
            ability.containsMatchIn(compact) || explanation.containsMatchIn(compact)
    }
}
