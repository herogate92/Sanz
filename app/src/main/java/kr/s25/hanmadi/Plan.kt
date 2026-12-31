package kr.s25.hanmadi

/** The only actions understood by the executor. No URI, key sequence or package comes from a model. */
sealed class Plan(val title: String, val detail: String) {
    data class Phone(val task: PhoneTask, val setup: ControlSetup) :
        Plan("폰 조작 · ${task.app.title}", task.detail)
    data class Control(val mission: AppMission, val setup: ControlSetup = ControlSetup.READY) :
        Plan("Gemma · ${mission.app.title} 조작", mission.detail) {
        fun mayStart(current: ControlSetup) = setup == ControlSetup.READY && current == ControlSetup.READY
    }
    data class Direct(val target: OpenTarget) : Plan("${target.title} 열기", target.description)
    data class Route(val goals: List<Goal>) : Plan(
        goals.joinToString(" → ") { it.title },
        goals.mapIndexed { i, goal -> "${i + 1}. ${goal.detail}" }.joinToString("\n")
    ) {
        init { require(goals.size in 1..5 && goals.distinct().size == goals.size) }
    }
    data object Calculator : Plan("계산기 열기", "계산기 화면만 엽니다.")
    data object Display : Plan("디스플레이 설정 열기", "화면 밝기와 글자 크기를 볼 수 있어요. 설정값은 바꾸지 않습니다.")
    data object Wifi : Plan("Wi-Fi 설정 열기", "연결 목록만 엽니다. 네트워크에 연결하거나 설정을 바꾸지 않습니다.")
    data class Digit(val digit: Char) : Plan("계산기에서 $digit 한 번 누르기",
        "계산기를 열고 숫자 $digit 버튼을 한 번 누릅니다. 현재 수식 뒤에 숫자가 붙을 수 있어요.") {
        init { require(digit in '0'..'9') }
    }
}

object Planner {
    const val MAX_INPUT = 96
    val samples = listOf("연습장에서 제주 찾아 줘", "계산기에서 12 더하기 7 계산해 줘",
        "시계에서 타이머 열어 줘", "화면 밝기 설정 한 번 내려 줘",
        "연습장에서 서울 찾아 줘 그리고 화면 밝기 설정 한 번 내려 줘",
        "시계에서 타이머 열고 저장 공간 설정 열어 줘",
        "계산기에서 12 더하기 7 계산한 뒤 시계에서 스톱워치 열고 저장 공간 설정 열어 줘",
        "시계에서 알람 열어 줘", "시계에서 스톱워치 열어 줘",
        "저장 공간 설정 열어 줘", "날짜와 시간 설정 열어 줘", "갤러리 열어 줘", "지도 열어 줘",
        "소리 설정 열어 줘", "블루투스 설정 열어 줘", "캘린더 열어 줘", "내 파일 열어 줘",
        "계산기 열어 줘", "계산기에서 7 눌러 줘", "화면 밝기 설정 열어 줘", "와이파이 설정 열어 줘")
    private const val digitWords = "영일이삼사오육칠팔구"
    private val digitRule = Regex("계산기(?:에서|열고)(?:숫자)?([0-9공$digitWords])(?:을|를)?(?:한번)?(?:눌러|입력해)(?:줘|주세요)?")
    internal fun singleKey(compact: String) = spokenDigit(compact)
    private fun spokenDigit(value: String): Char? {
        val key = digitRule.matchEntire(value)?.groupValues?.get(1)?.single() ?: return null
        return when (key) {
            '공' -> '0'
            in '0'..'9' -> key
            else -> digitWords.indexOf(key).digitToChar()
        }
    }
    private val openRule = Regex("(계산기|디스플레이|화면밝기|와이파이|wi-?fi)(?:설정)?(?:화면)?(?:을|를)?(?:열어|켜|실행해|보여)(?:줘|주세요)?")
    // Matched on words with their spaces. "지마켓", "불안해", "집중 지원" and "정말 고마워" only
    // contain the letters of a refusal and must stay ordinary requests.
    private val excluded = Regex("취소(?!선)|정지(?!용|원)|잠깐|그만(?!큼|한)|중단|멈춰|(?<!정)말고|말아|마세요|하지 ?마|" +
        "지 ?마(?:라고?|요|시오|십시오)?(?![가-힣])|싫어|(?<![미불편평위동보제방대초답])안 ?해|말자|말라고|말구|아니(?!메)|멈추|(?<!집)중지|" +
        "결제|송금|비밀 ?번호|인증 ?번호|전송|삭제|보내|구매|초기화|설치(?!된)|계좌")
    private val spaces = Regex("\\s+")
    internal fun compact(input: String) = input.lowercase().filterNot(Char::isWhitespace).trimEnd('.', '?', '!')
    fun allowed(input: String): Boolean {
        if (input.length !in 1..MAX_INPUT || input.isBlank() || input.any { it.isISOControl() }) return false
        val words = ControlRisk.joinSyllables(spaces.replace(input.lowercase()," ").trim())
        return compact(input).isNotEmpty() && !excluded.containsMatchIn(words)
    }

    fun example(input: String, apps: AppCatalog = AppCatalog.EMPTY): Plan? {
        if (!allowed(input)) return null
        val value = compact(input)
        Routes.parse(input, apps)?.let { return it }
        spokenDigit(value)?.let { return Plan.Digit(it) }
        return when (openRule.matchEntire(value)?.groupValues?.get(1)) {
            "계산기" -> Plan.Calculator
            "디스플레이", "화면밝기" -> Plan.Display
            "와이파이", "wifi", "wi-fi" -> Plan.Wifi
            else -> apps.resolve(value)?.let { Plan.Direct(it) }
        }
    }

    fun prompt(input: String): String {
        require(allowed(input))
        return """
            Classify ONE Korean phone command. Reply with exactly ONE ASCII code, nothing else.
            CALC = open calculator only. DISPLAY = open display settings only.
            WIFI = open Wi-Fi settings only. D0 through D9 = press that single digit in calculator.
            TIMER = open Clock timer tab only. WATCH = open stopwatch tab only. Never start either.
            NO = any other intent, including multiple requests, changing settings or negative commands.
            화면 밝기 메뉴 보여 줘 -> DISPLAY
            계산기에서 7 눌러 줘 -> D7
            와이파이를 꺼 줘 -> NO
            Command: $input
            Code:
        """.trimIndent()
    }

    // Use the decoder's own checks. Any eligible digit also requires a calculator
    // reference, so CALC covers those inputs without guessing a digit.
    private val targets = listOf("TIMER","WATCH","CALC","DISPLAY","WIFI")
    internal fun canPropose(input: String) = targets.any { decode(input,it) != null }

    /** Do not extract a valid substring from prose, JSON, a prompt echo, or multiple actions. */
    fun decode(input: String, answer: String): Plan? {
        if (!allowed(input) || answer.length > 32) return null
        val code = answer.trim()
        val request = compact(input)
        if (Regex("그리고|그다음|끄기|꺼줘|끄세요|해제|연결해|바꿔|시작해|저장해|올려|낮춰").containsMatchIn(request)) return null
        return when (code) {
            "TIMER" -> if ("타이머" in compact(input)) Plan.Route(listOf(Goal.Tab(TabName.TIMER))) else null
            "WATCH" -> if ("스톱워치" in compact(input)) Plan.Route(listOf(Goal.Tab(TabName.WATCH))) else null
            "CALC" -> if ("계산기" in request) Plan.Calculator else null
            "DISPLAY" -> if (Regex("화면|밝기|디스플레이|글자크기").containsMatchIn(request)) Plan.Display else null
            "WIFI" -> if (Regex("와이파이|wi-?fi|무선네트워크").containsMatchIn(request)) Plan.Wifi else null
            else -> {
                if (!Regex("D[0-9]").matches(code)) return null
                val digit = code.last()
                val text = compact(input)
                // Never invent a key. Require exactly one digit and an explicit calculator reference.
                if ("계산기" !in text || (spokenDigit(text) != digit && text.filter { it.isDigit() } != digit.toString())) null
                else Plan.Digit(digit)
            }
        }
    }
}

/** Volatile UI state belongs to the main thread. A proposal cannot execute twice or survive an edit. */
class Review {
    private var revision = 0L
    var plan: Plan? = null
        private set
    private var expires = 0L
    fun isCurrent(ticket: Long) = revision == ticket && plan != null
    fun invalidate(): Long {
        plan = null
        return ++revision
    }
    fun present(ticket: Long, proposed: Plan?, now: Long): Boolean {
        if (ticket != revision) return false
        plan = proposed
        expires = now + 30_000
        return true
    }
    fun consume(now: Long): Plan? {
        val snapshot = plan.takeIf { now < expires }
        invalidate()
        return snapshot
    }
}
