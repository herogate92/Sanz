package kr.s25.hanmadi

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.UUID

internal data class SpaceTask(val title: String, val date: LocalDate? = null, val time: LocalTime? = null,
                              val done: Boolean = false) {
    init {
        require(title.isNotBlank() && title.length <= TITLE_LIMIT)
        require(time == null || date != null)
    }

    fun whenLabel(today: LocalDate): String {
        val day = when (date) {
            null -> return "날짜 없음"
            today -> if (time != null) "" else "오늘"
            today.plusDays(1) -> "내일"
            else -> if (date.year == today.year) "${date.monthValue}/${date.dayOfMonth}" else date.toString()
        }
        return listOfNotNull(day.takeIf { it.isNotEmpty() }, time?.toString()).joinToString(" ")
    }

    fun overdue(now: LocalDateTime) = !done && date != null &&
        date.atTime(time ?: LocalTime.MAX) < now.withSecond(0).withNano(0)

    companion object { const val TITLE_LIMIT = 80 }
}

internal data class MySpace(val name: String, val cover: Int, val tasks: List<SpaceTask> = emptyList(),
                            val id: String = UUID.randomUUID().toString()) {
    init {
        require(name.isNotBlank() && name.length <= NAME_LIMIT && id.isNotBlank())
        require(cover in 0 until COVERS && tasks.size <= TASK_LIMIT)
    }
    val completed get() = tasks.count { it.done }
    val status get() = when {
        tasks.isEmpty() -> "할 일 추가"
        completed == tasks.size -> "모두 완료"
        else -> "남은 일 ${tasks.size - completed}개"
    }
    fun toggle(index: Int) = copy(tasks = tasks.toMutableList().apply {
        this[index] = this[index].copy(done = !this[index].done)
    })
    companion object {
        const val NAME_LIMIT = 24
        const val COVERS = 6
        const val LIMIT = 8
        const val TASK_LIMIT = 50
        fun key(value: String) = value.lowercase().filterNot(Char::isWhitespace)
    }
}

internal data class AgendaItem(val space: MySpace, val index: Int) {
    val task get() = space.tasks[index]
}

/** Dates are local wall time, never recurring alarms. Only explicitly saved tasks enter this list. */
internal class Briefing(val spaces: List<MySpace>, val now: LocalDateTime) {
    val today = now.toLocalDate()
    val items = spaces.flatMap { space -> space.tasks.indices.map { AgendaItem(space, it) } }
    val pending = items.filterNot { it.task.done }.sortedWith(compareBy<AgendaItem> {
        val date = it.task.date
        when {
            date == null -> 2
            date > today -> 3
            it.task.overdue(now) -> 0
            else -> 1
        }
    }.thenBy { it.task.date }.thenBy { it.task.time ?: LocalTime.MAX })
    val next = pending.firstOrNull()
    fun answer(input: String): String? {
        val line = MySpace.key(input.trim().trimEnd('.', '!', '?'))
            .removeSuffix("주세요").removeSuffix("줘").removeSuffix("요")
        val (label, matches) = when (line) {
            "뭐부터할까", "다음할일", "다음할일알려", "다음은뭐야" -> "다음 할 일" to pending.take(1)
            "오늘뭐해", "오늘할일", "오늘할일알려", "오늘할일보여", "오늘뭐남았어" ->
                "오늘 남은 일" to pending.filter { it.task.date == today }
            "내일할일", "내일할일알려", "내일할일보여" ->
                "내일 할 일" to pending.filter { it.task.date == today.plusDays(1) }
            "뭐남았어", "남은일", "남은일알려", "남은할일", "남은할일알려", "할일알려" -> "남은 일" to pending
            "기한지난일", "기한지난일알려" -> "기한 지난 일" to pending.filter { it.task.overdue(now) }
            "완료한일", "완료한일알려", "완료한일보여" -> "완료한 일" to items.filter { it.task.done }
            else -> return null
        }
        val scope = spaces.singleOrNull()?.name ?: "내 공간"
        if (matches.isEmpty()) return "$scope · ${label}이 없어요."
        val lines = matches.take(5).map {
            val source = if (spaces.size > 1) "${it.space.name} · " else ""
            val date = if (it.task.date == null) "" else "${it.task.whenLabel(today)} · "
            "• $source$date${it.task.title}"
        }
        return "$scope · $label ${matches.size}개\n" + lines.joinToString("\n") +
            if (matches.size > 5) "\n외 ${matches.size - 5}개" else ""
    }
    val headline: String get() = when {
        next != null -> with(next.task) {
            if (date == null) title else "${whenLabel(today)}  ·  $title"
        }
        items.isEmpty() -> "무엇부터 챙겨 볼까요?"
        else -> "모두 마쳤어요"
    }
    val summary: String get() {
        if (items.isEmpty()) return if (spaces.isEmpty()) "공간을 만들고 할 일을 담아 보세요." else "할 일을 추가하면 여기에 모아 드려요."
        if (pending.isEmpty()) return "할 일 ${items.size}개를 모두 완료했어요."
        val late = pending.count { it.task.overdue(now) }
        val due = pending.count { it.task.date == today && !it.task.overdue(now) }
        val undated = pending.count { it.task.date == null }
        if (undated == pending.size) {
            val complete = items.size - pending.size
            return if (complete > 0) "${items.size}개 중 ${complete}개를 마쳤고, ${undated}개가 남았어요."
                else "기한을 정하지 않은 할 일이 ${undated}개 있어요."
        }
        return listOfNotNull(
            if (late > 0) "기한 지남 ${late}개" else null,
            if (due > 0) "오늘 ${due}개" else null,
            if (undated > 0) "날짜 없음 ${undated}개" else null,
            (pending.size - late - due - undated).takeIf { it > 0 }?.let { "예정 ${it}개" }
        ).joinToString("  ·  ")
    }
}

internal sealed interface SpaceRequest {
    data object ListAll : SpaceRequest
    data class Create(val name: String) : SpaceRequest
    data class Open(val space: MySpace) : SpaceRequest
    data class Brief(val space: MySpace?) : SpaceRequest
    data class Add(val space: MySpace, val title: String) : SpaceRequest

    companion object {
        private const val suffix = "(?:(?:을|를)?(?:열어|보여|알려)(?:줘|주세요|줄래요?)?)?"
        private val daily = Regex("(?:오늘의?|내공간)?브리핑$suffix")
        private val list = Regex("내공간(?:목록)?$suffix")
        private val create = Regex("""(?:(.+?)\s+)?공간(?:을)?\s*(?:만들어|생성해)(?:\s*(?:줘|주세요))?""")
        private val add = Regex("""할\s*일(?:에|로)?\s+(.+?)\s+추가(?:해(?:\s*(?:줘|주세요))?)?""")
        fun parse(input: String, spaces: List<MySpace>, current: MySpace?): SpaceRequest? {
            val raw = input.trim().trimEnd('!', '?', '.')
            val line = MySpace.key(raw)
            if (list.matches(line)) return ListAll
            if (daily.matches(line)) return Brief(if (line.startsWith("오늘") || line.startsWith("내공간")) null else current)
            create.matchEntire(raw)?.let {
                val name = it.groupValues[1].trim().takeUnless { it == "새" }.orEmpty()
                if (name != "저장" && name.length <= MySpace.NAME_LIMIT) return Create(name)
            }
            for (space in spaces) {
                val name = Regex.escape(MySpace.key(space.name))
                if (Regex("$name(?:공간)?브리핑$suffix").matches(line)) return Brief(space)
                if (Regex("${name}공간$suffix").matches(line)) return Open(space)
            }
            if (current != null) {
                if (Regex("(?:이)?공간브리핑$suffix").matches(line)) return Brief(current)
                add.matchEntire(raw)?.let { return Add(current, it.groupValues[1].trim()) }
            }
            return null
        }
    }
}
