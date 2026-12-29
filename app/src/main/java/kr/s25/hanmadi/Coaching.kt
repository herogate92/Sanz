package kr.s25.hanmadi

/** A read-only instruction. A hint can never carry an Android node or an operation. */
sealed interface Hint {
    data class Show(val text: String, val code: String? = null) : Hint
    data object Done : Hint
    data object Wait : Hint
    data object Leave : Hint
}

/** Each target gets a fresh coach. Only the user can change the observed page. */
class Coach(private val goal: Goal) {
    private var window: Int? = null
    private var source: Page? = null
    private var equationSeen = false
    private var scrolls = 0
    private var anchor = 0
    private var settled: Page? = null
    private var stableSince = 0L

    fun observe(page: Page, now: Long): Hint {
        if (page.pkg !in Routes.packages(goal) || window?.let { it != page.window } == true ||
            source?.pkg?.let { it != page.pkg } == true) return Hint.Leave
        window = page.window
        if (source == null) source = page
        val count = when (goal) {
            is Goal.Open -> 0
            is Goal.Math -> {
                if (page.stage != "CALCULATOR") return Hint.Leave
                val value = page.value ?: return Hint.Wait
                if (equationSeen && value == goal.answer) return Hint.Done
                val expression = goal.keys.dropLast(1)
                equationSeen = value == expression
                when {
                    value.isEmpty() || value == "0" -> 0
                    expression.startsWith(value) -> value.length
                    else -> return Hint.Show("수식을 확인하세요. 빈칸부터 ${goal.title}을 따라 해요.")
                }
            }
            is Goal.Key -> {
                if (page.stage != "CALCULATOR") return Hint.Leave
                if (source?.value == null) source = page
                val before = checkNotNull(source)
                if (before.value == null) return Hint.Wait
                if (Guide.verified(goal, before, page, Guide.key(goal.digit), 0)) return Hint.Done
                if (before.value != page.value) return Hint.Show("숫자가 달라졌어요. 원래 표시로 돌아가세요.")
                if (page.value == "0" && goal.digit == '0') return Hint.Show("이미 0이에요. 변화를 확인할 수 없어요.")
                0
            }
            is Goal.Tab -> if (page.stage == "CLOCK") 0 else return Hint.Leave
            is Goal.Find -> {
                if (page.stage == "FORM" && !page.value.isNullOrEmpty() && page.value != goal.city)
                    return Hint.Show("입력란에 ‘${goal.city}’를 완성해 주세요.")
                0
            }
            is Goal.Scroll -> {
                if (page.stage != "DISPLAY" || page.anchor == 0) return Hint.Wait
                // Wait for the list to settle. A continuous fling is one movement.
                if (anchor != page.anchor) {
                    anchor = page.anchor
                    stableSince = now
                    return Hint.Wait
                }
                if (now - stableSince < 500L) return Hint.Wait
                if (settled?.let { Guide.verified(goal, it, page, "DOWN", scrolls) } == true) ++scrolls
                settled = page
                scrolls
            }
        }
        return when (val next = Guide.decide(goal, page, count)) {
            Step.Complete -> Hint.Done
            Step.Wait -> Hint.Wait
            is Step.Halt -> Hint.Show(next.reason)
            is Step.Act -> {
                val instruction = when (goal) {
                    is Goal.Math -> "‘${goal.keys[count].toString().replace('*','×').replace('-','−')}’ 누르기   ·   ${count+1}/${goal.keys.length}"
                    is Goal.Key -> "숫자 ${goal.digit} 누르기"
                    is Goal.Tab -> "‘${goal.tab.label}’ 탭 누르기"
                    is Goal.Scroll -> "목록을 위로 밀어 내리세요   ·   ${count+1}/${goal.times}"
                    is Goal.Find -> when (next.code) {
                        "TYPE" -> "도시 이름에 ‘${goal.city}’ 입력"
                        "SEARCH" -> "‘목록에서 찾기’ 누르기"
                        "OPEN" -> "‘${goal.city}’ 카드 누르기"
                        else -> "목록에서 ‘${goal.city}’까지 스크롤"
                    }
                    is Goal.Open -> return Hint.Leave
                }
                Hint.Show(instruction, next.code.takeUnless { it == "DOWN" })
            }
        }
    }
}
