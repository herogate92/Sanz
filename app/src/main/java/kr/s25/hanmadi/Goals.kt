package kr.s25.hanmadi

enum class TabName(val label: String) { TIMER("타이머"), WATCH("스톱워치"), ALARM("알람"), WORLD("세계 시각") }

sealed class Goal(val title: String, val detail: String) {
    data class Open(val target: OpenTarget) : Goal("${target.title} 열기", target.description)
    data class Key(val digit: Char) : Goal("숫자 $digit", "계산기에서 $digit 한 번 누르기") {
        init { require(digit in '0'..'9') }
    }
    data class Math(val a: Int, val op: Char, val b: Int) : Goal(
        "$a $op $b 계산", "빈 계산기에서 $a $op $b 입력 후 결과 확인. 기존 수식은 지우지 않아요."
    ) {
        init { require(a in 1..999 && b in 1..999 && op in "+-*") }
        val keys = "$a$op$b="
        val answer = when (op) { '+' -> a + b; '-' -> a - b; else -> a * b }.toString()
    }
    data class Tab(val tab: TabName) : Goal("시계 · ${tab.label}", "시계에서 ${tab.label} 탭만 열기. 시작이나 저장은 하지 않아요.")
    data class Scroll(val times: Int) : Goal("밝기 설정 살펴보기", "디스플레이 설정을 열고 아래로 ${times}회 스크롤. 값은 그대로 둬요.") {
        init { require(times in 1..2) }
    }
    data class Find(val city: String) : Goal("연습장 · $city 찾기", "연습장에 $city 입력 → 목록 검색 → $city 카드 열기") {
        init { require(city in Routes.cities) }
    }
}

object Routes {
    val cities = listOf("서울", "부산", "강릉", "경주", "여수", "전주", "제주", "속초", "인천", "대전", "광주", "울산")
    val calculator = listOf("com.sec.android.app.popupcalculator", "com.google.android.calculator", "com.android.calculator2")
    val clocks = listOf("com.sec.android.app.clockpackage", "com.google.android.deskclock", "com.android.deskclock")
    const val SETTINGS = "com.android.settings"
    const val SELF = "kr.s25.hanmadi"
    fun packages(goal: Goal) = when (goal) {
        is Goal.Open -> goal.target.apps
        is Goal.Find -> listOf(SELF)
        is Goal.Key, is Goal.Math -> calculator + SELF
        is Goal.Tab -> clocks
        is Goal.Scroll -> listOf(SETTINGS)
    }
    private const val end = "(?:줘|주세요|줄래)?"
    private val calculation = Regex("(?:계산기(?:에서|로|열고))?([1-9][0-9]{0,2}|[일이삼사오육칠팔구십]{1,3})(더하기|빼기|곱하기|[+×*−-])([1-9][0-9]{0,2}|[일이삼사오육칠팔구십]{1,3})(?:을|를)?(?:계산해|계산|구해|해)$end")
    private val find = Regex("연습장(?:에서|에)([가-힣]{2})(?:을|를)?(?:찾아|검색해|열어)$end")
    // Words that only soften a request. Opening stays the only accepted verb, so turning an alarm
    // on, adding one or starting a timer never becomes a tab request.
    private const val soft = "(?:좀|한번|지금|빨리|얼른|바로){0,2}"
    private val tabs = Regex("시계(?:앱)?(?:에서|열고)$soft(타이머|스톱워치|알람|세계시[각간계])(?:탭|화면)?" +
        "(?:(?:을|를)?$soft(?:열어|보여|눌러)|(?:으로|로)$soft(?:이동해|들어가))(?:줘|주세요|줄래요?|봐|봐줘)?")
    private val scroll = Regex("(?:화면밝기|디스플레이)설정(?:을|에서|열고)?(?:아래로)?(한|두|1|2)?(?:번|회)?(?:내려|스크롤해)$end")
    private val sep = Regex("[,.]?(?:그리고|그다음(?:에)?|이어서|한다음에?)")
    private val joint = Regex("(열고|켜고|실행하고|찾고|계산하고|보여주고|내리고|열어준뒤|찾아준뒤|계산한뒤),?")
    private val insideGoal = Regex("^(?:타이머|스톱워치|알람|세계시[각간계]|(?:숫자)?[0-9공영일이삼사오육칠팔구십]+(?:을|를|한번|눌러|입력|더하기|빼기|곱하기|[+×*−-])|아래로|(?:한|두|1|2)(?:번|회)|내려|스크롤)")
    private fun segments(input: String): List<String> {
        val normalized = Planner.compact(input)
        return joint.replace(normalized) { match ->
            // In "계산기 열고 7 눌러 줘" the verb belongs to the same step.
            if (match.value == "열고" && insideGoal.containsMatchIn(normalized.substring(match.range.last + 1)))
                return@replace match.value
            when(match.groupValues[1]) {
                "열고","켜고","실행하고","열어준뒤" -> "열어그리고"
                "찾고","찾아준뒤" -> "찾아그리고"
                "계산하고","계산한뒤" -> "계산해그리고"
                "보여주고" -> "보여그리고"
                else -> "내려그리고"
            }
        }.split(sep)
    }
    private fun number(value: String): Int? {
        value.toIntOrNull()?.let { return it }
        if (!Regex("(?:[이삼사오육칠팔구]?십)?[일이삼사오육칠팔구]?").matches(value)) return null
        fun digit(c: Char) = "영일이삼사오육칠팔구".indexOf(c)
        val tens = value.indexOf('십')
        return if (tens < 0) digit(value.single())
        else (if (tens == 0) 10 else digit(value.first()) * 10) + if (value.last() == '십') 0 else digit(value.last())
    }
    private fun one(text: String): Goal? {
        calculation.matchEntire(text)?.groupValues?.let { m ->
            val op = when (m[2]) { "+", "더하기" -> '+'; "-", "−", "빼기" -> '-'; else -> '*' }
            return Goal.Math(number(m[1]) ?: return null, op, number(m[3]) ?: return null)
        }
        find.matchEntire(text)?.groupValues?.get(1)?.let { return if (it in cities) Goal.Find(it) else null }
        tabs.matchEntire(text)?.groupValues?.get(1)?.let { name ->
            return Goal.Tab(if (name.startsWith("세계")) TabName.WORLD else TabName.entries.first { it.label == name })
        }
        scroll.matchEntire(text)?.groupValues?.get(1)?.let { return Goal.Scroll(if (it == "2" || it == "두") 2 else 1) }
        return null
    }
    fun parse(input: String, apps: AppCatalog = AppCatalog.EMPTY): Plan.Route? {
        if (!Planner.allowed(input)) return null
        val parts = segments(input)
        if (parts.size !in 1..5) return null
        val goals = parts.map { text ->
            one(text) ?: if (parts.size > 1) {
                apps.resolve(text)?.let { Goal.Open(it) } ?: Planner.singleKey(text)?.let { Goal.Key(it) } ?: return null
            } else return null
        }
        return if (goals.distinct().size == goals.size) Plan.Route(goals) else null
    }
}

enum class Interjection { STOP, PAUSE, RESUME, REPLACE, UNKNOWN }
object Speech {
    // Drop only these whole words. Any other phrase that resembles a stop still stops the task.
    private val ordinary = Regex("그만큼|그만한|정지용|취소선|집중 ?지원")
    fun interpret(words: String): Interjection {
        val s = ordinary.replace(words," ").replace(Regex("\\s+"), "").trimEnd('.', '!', '?')
        return when {
            Regex("일시정지(?:해)?(?:줘|주세요)?").matches(s) -> Interjection.PAUSE
            Regex("멈춰|멈추|중단|그만|정지|취소|중지|스톱(?!워치)|하지마").containsMatchIn(s) -> Interjection.STOP
            Regex("잠깐|잠시|기다려|일시멈춤").containsMatchIn(s) -> Interjection.PAUSE
            Regex("(?:다시)?(?:계속|재개)(?:해)?(?:줘|주세요)?").matches(s) -> Interjection.RESUME
            Planner.allowed(words) -> Interjection.REPLACE
            else -> Interjection.UNKNOWN
        }
    }
}

fun Plan.steps(): List<Goal> = when (this) {
    is Plan.Route -> goals
    is Plan.Digit -> listOf(Goal.Key(digit))
    else -> emptyList()
}
