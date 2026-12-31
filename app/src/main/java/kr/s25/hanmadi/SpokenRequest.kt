package kr.s25.hanmadi

/** Speech may get cut off or include background voices. The directory must
 * never be asked to supply a missing verb. This grants no execution rights. */
internal object SpokenRequest {
    enum class Kind { TASK, CHAT, INCOMPLETE }
    private val instruction = Regex(
        """(?:켜|꺼|닫아|확인해|돌아가|들어가|가져와|추가해|전환해|옮겨|맞춰|입력해|적어|정렬해|골라|바꿔|만들어|선택해|실행시켜|재생시켜|멈춰|캡처해|시작해|써|저장해|계산해)(?:줘|주세요|줄래요?|봐)?$""")
    private val directive = Regex("""(?:해줘|해주세요|해줄래|해줄래요|하자|으로가|로가|요약|스크롤|검색|찾기|열기|계산|누르기|읽기|이동|재생|실행|보내기|입력|정리|루틴)$""")
    private val english = Regex("""^(?:please\s+)?(?:open|launch|run|start|show|send|search|find|look up|play|tap|click|scroll|read|set|do a search)\s+\S""",RegexOption.IGNORE_CASE)
    private val fragment = Regex("""(?:에서|에게|하고|그리고|인데|이라|라서|부터|까지|할때|개월전|달전|주전|년전|시간전|분전|초전|이랑|라|라는|을|를|하고나서)$""")
    private val dialogue = Regex("""(?:설명해|말해|이야기해|추천해|얘기해|가르쳐|비교해)(?:줘|주세요|줄래요?)?$""")

    fun classify(text: String, apps: AppCatalog): Kind {
        if (QuestionIntent.isQuestion(text)) return Kind.CHAT
        val s=Planner.compact(text)
        if (s.isEmpty()) return Kind.INCOMPLETE
        if (Planner.example(text,apps)!=null || english.containsMatchIn(text.trim())) return Kind.TASK
        if (dialogue.containsMatchIn(s) && apps.mentioned(text).isEmpty()) return Kind.CHAT
        if (AutoApproval.hasActionEnding(s) || directive.containsMatchIn(s) ||
            instruction.containsMatchIn(s)) return Kind.TASK
        if (s.length<=4 || fragment.containsMatchIn(s) || apps.mentioned(text).isNotEmpty())
            return Kind.INCOMPLETE
        return Kind.CHAT
    }
}
