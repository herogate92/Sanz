package kr.s25.hanmadi

object Routines {
    const val LIMIT = 8
    fun list(raw: String, apps: AppCatalog = AppCatalog.EMPTY): List<String> = raw.lineSequence().map(String::trim)
        .filter { Planner.example(it, apps) != null }.distinct().take(LIMIT).toList()
    fun add(old: List<String>, command: String, apps: AppCatalog = AppCatalog.EMPTY): List<String>? {
        if (Planner.example(command, apps) == null) return null
        if (command in old) return old
        if (old.size >= LIMIT) return null
        return listOf(command) + old
    }
}

/** Preserve 1.x command strings. Only validated commands may be given a local nickname. */
class RoutineBook(raw: String, names: String, private val apps: AppCatalog = AppCatalog.EMPTY) {
    val commands = Routines.list(raw, apps)
    private val aliases = linkedMapOf<String, String>()
    private fun key(s: String) = s.lowercase().replace(" ", "")
    private val namePattern = Regex("[가-힣a-zA-Z][가-힣a-zA-Z0-9 ]{0,15}")
    private val invocation = Regex("(.+?)루틴(?:을|를)?(?:(?:실행해|실행|열어|불러)(?:줘|주세요)?)?")

    init {
        for (line in names.lineSequence().take(Routines.LIMIT)) {
            val parts = line.split('\t')
            if (parts.size == 2) rename(parts[0], parts[1])
        }
    }

    fun name(command: String) = aliases[command]
    fun encode() = aliases.entries.joinToString("\n") { (cmd, label) -> "$cmd\t$label" }
    fun rename(command: String, value: String): String? {
        if (command !in commands) return "저장한 루틴을 다시 확인하세요."
        val name = value.trim().replace(Regex(" +"), " ")
        val compact = key(name)
        if (!namePattern.matches(name) || !Planner.allowed(name) || !CompanionPolicy.valid(name) ||
            "루틴" in compact || Planner.example(name, apps) != null) return "한글이나 영문으로 시작하는 짧은 이름을 써 주세요. ‘루틴’은 빼 주세요."
        if (aliases.any { (cmd, label) -> cmd != command && key(label) == compact })
            return "이미 쓰는 이름이에요. 다른 이름으로 구분해 주세요."
        aliases[command] = name
        return null
    }

    fun forget(command: String) { aliases.remove(command) }

    /** Resolve the exact saved alias. The caller rechecks the plan and current approval settings. */
    fun resolve(input: String): String? {
        if (!Planner.allowed(input) || QuestionIntent.isQuestion(input)) return null
        val token = key(input.trim().trimEnd('!', '.', '?'))
        val alias = invocation.matchEntire(token)?.groupValues?.get(1) ?: return null
        return aliases.entries.singleOrNull { key(it.value) == alias }?.key
            ?.takeIf { Planner.example(it, apps) != null }
    }
}
