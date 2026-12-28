package kr.s25.hanmadi

object Routines {
    fun list(raw: String): List<String> = raw.lineSequence().map(String::trim)
        .filter { Planner.example(it) != null }.distinct().take(8).toList()
    fun add(old: List<String>, command: String): List<String>? {
        if (Planner.example(command) == null) return null
        if (command in old) return old
        if (old.size >= 8) return null
        return listOf(command) + old
    }
}
