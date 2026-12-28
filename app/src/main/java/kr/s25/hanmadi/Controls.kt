package kr.s25.hanmadi

object Controls {
    private val aliases = mapOf(
        "+" to "ADD", "더하기" to "ADD", "plus" to "ADD", "add" to "ADD",
        "-" to "SUB", "−" to "SUB", "빼기" to "SUB", "minus" to "SUB", "subtract" to "SUB",
        "×" to "MUL", "*" to "MUL", "곱하기" to "MUL", "multiply" to "MUL", "times" to "MUL",
        "=" to "EQ", "계산" to "EQ", "같음" to "EQ", "등호" to "EQ", "equals" to "EQ", "equal" to "EQ",
        "결과" to "EQ", "계산 결과" to "EQ", "더하기 버튼" to "ADD", "빼기 버튼" to "SUB"
    )
    private val tabs = mapOf(
        "timer" to "TIMER", "타이머" to "TIMER", "stopwatch" to "WATCH", "스톱워치" to "WATCH",
        "알람" to "ALARM", "alarm" to "ALARM", "worldclock" to "WORLD", "세계시각" to "WORLD", "세계시간" to "WORLD"
    )
    private fun single(labels: List<String>, lookup: (String) -> String?): String? {
        val mapped = labels.map { it.trim().lowercase() }.filter(String::isNotBlank).map { lookup(it) ?: return null }
        return mapped.distinct().singleOrNull()
    }
    fun calc(labels: List<String>) = single(labels) {
        if (it.length == 1 && it[0] in '0'..'9') "K$it" else aliases[it]
    }
    fun tab(labels: List<String>) = single(labels) { tabs[it.replace(" ", "").removeSuffix("탭").removeSuffix("tab")] }
    fun expression(raw: String): String? {
        val value = raw.trim().replace(" ", "").replace("−", "-").replace("×", "*")
            .replace("=", "").replace(",", "").replace("\u200e", "")
        return value.takeIf { it.length <= 24 && Regex("-?[0-9]*(?:[+*-][0-9]*)?").matches(it) }
    }
}
