package kr.s25.hanmadi

/** One vocabulary for controls whose effect is hard to undo. Free phone control and the narrower
 * search missions both read it, so a word added here protects both paths. */
internal object ControlRisk {
    /** CONFIRM asks the user about this exact button. BLOCK is never offered to the model. */
    enum class Level { NONE, CONFIRM, BLOCK }

    // A caption longer than this describes content. Bare nouns are judged only on short controls,
    // so a headline or a message preview that mentions an order does not become an order button.
    private const val SHORT = 18

    // Explicit actions, wherever they appear. Matching stays inside one word:
    // "공통 화면" is not "통화", "초기 화면" is not "초기화" and "활동의 기록" is not "동의".
    private val action = Regex("삭제|지우기|제거|결제|구매|(?<!아)이체(?![험크])|송금|허용|권한|가입(?!자)|인증|로그 ?인|로그 ?아웃|" +
        "비밀 ?번호|차단|통화|신고|신청|설치|녹음|녹화|촬영|초기화|동기화|구독|카드 ?등록|" +
        "(?:주문|탈퇴|해지|충전|전화) ?하기|전화 ?걸기|" +
        "(?:(?<![가-힣])|(?<=재)|(?<=[가-힣]{2})(?<![활운행감노이]))동의(?!어|보감)|" +
        "\\blog ?out\\b|\\bwithdraw|\\bdeactivate")
    private val actionId = Regex("delete|remove|purchase|checkout|buynow|placeorder|install|record|signout|login|signin|" +
        "allow|approve|password|payment|permission|subscribe|addcard|billing")

    private val blockedControl = Regex("(?:탈퇴|해지|비우기|입금|출금)(?: ?버튼)?$|" +
        "^(?:(?:음성|영상|무료|긴급|바로|문의|매장) ?)?전화(?: ?(?:연결|문의|주문|버튼))?$|" +
        "^(?:보이스톡|페이스톡|그룹콜|라이브톡)(?: ?(?:하기|걸기|시작|버튼))?$|^(?:(?:모두|전체) ?)?승인(?: ?하기)?$|" +
        "^(?:(?:voice|video|phone|audio|group) )?call(?: (?:now|back|again|us))?$|^(?:pay|order) (?:now|[0-9].*)$|" +
        "^(?:dial|buy|erase|reset|block|report|agree|accept)(?: (?:now|all|user|contact|data|everything))?$|" +
        "^clear (?:all|data|history)$|^empty (?:trash|bin)$")
    private val confirmedControl = Regex("(?:주문|충전|환불|나가기)(?: ?버튼)?$|" +
        "^(?:확인|완료|예|네|계속|적용|종료|수락|(?:모두 ?)?업데이트)(?: ?하기)?(?: ?버튼)?$|(?:입력|선택|설정|주문) ?완료$|주문 ?확인$|" +
        "(?:주문|예약|예매|신청|접수|거래|팔로우|좋아요|일정) ?취소(?: ?하기)?$|" +
        "^(?:ok|okay|yes|done|continue|proceed|apply|finish|pay|order|leave|exit|update(?: all)?)$|" +
        "^(?:buy|call|pay|order|block|report|reset|erase|leave|cancel|accept|agree|transfer)(?: [^ ]+){1,2}$")
    // "Order history" and "Call log" open a list. They do not place an order or a call.
    private val listing = Regex("\\b(?:history|logs?|lists?|details?|status|cent(?:er|re)|settings?|number|summary)$")
    private val resourceVerb = Regex("^(?:pay|buy|order|call|dial|leave|erase)(?: now)?$")
    private val layoutWord = Regex("\\b(?:btn|button|icon|ic|img|image|iv|tv|view|layout|container|action|fab|menu|item|text|txt|cta)\\b")

    private val camel = Regex("([a-z0-9])([A-Z])")
    private val separator = Regex("[^\\p{L}\\p{N}]+")
    private val loneSyllable = Regex("(?<![가-힣])([가-힣]) (?=[가-힣](?![가-힣]))")
    /** Some buttons and transcripts put a space between all syllables, such as "확 인". */
    fun joinSyllables(text: String) = loneSyllable.replace(text,"$1")
    private fun words(text: String) =
        joinSyllables(separator.replace(camel.replace(text,"$1 $2").lowercase()," ").trim())

    /** [control] is false for an editor, whose hint names a field and not an action. */
    fun of(label: String, resource: String = "", hint: String = "", description: String = "",
           control: Boolean = true): Level {
        val captions = listOf(label,hint,description).map(::words).filter(String::isNotEmpty).distinct()
        val id = words(resource)
        if (actionId.containsMatchIn("$label $resource $hint".lowercase().filter(Char::isLetterOrDigit)) ||
            (captions + id).any(action::containsMatchIn)) return Level.BLOCK
        if (!control) return Level.NONE
        val short = captions.filter { it.length <= SHORT && !listing.containsMatchIn(it) }
        return when {
            short.any(blockedControl::containsMatchIn) -> Level.BLOCK
            short.any(confirmedControl::containsMatchIn) ||
                resourceVerb.matches(layoutWord.replace(id," ").trim()) -> Level.CONFIRM
            else -> Level.NONE
        }
    }
}
