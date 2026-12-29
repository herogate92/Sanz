package kr.s25.hanmadi

/** Keep saved routines in the original human-readable format and reparse after every edit. */
class RoutineDraft(initial:String="", private val apps: AppCatalog = AppCatalog.EMPTY) {
    private val items=goals(initial, apps).toMutableList()
    val steps:List<Goal> get()=items.toList()
    val command:String? get()=encode(items, apps)
    fun append(input:String):Boolean {
        val added=goals(input, apps)
        if (added.size!=1 || encode(items+added, apps)==null) return false
        items.add(added.single())
        return true
    }
    fun move(from:Int,by:Int):Boolean {
        if (by !in listOf(-1,1) || from !in items.indices || from+by !in items.indices) return false
        val next=items.toMutableList()
        next.add(from+by,next.removeAt(from))
        if (encode(next, apps)==null) return false
        items.clear()
        items.addAll(next)
        return true
    }
    fun remove(index:Int):Boolean {
        if (index !in items.indices) return false
        items.removeAt(index)
        return true
    }
    companion object {
        fun goals(line:String, apps: AppCatalog = AppCatalog.EMPTY):List<Goal> = when(val p=Planner.example(line, apps)) {
            null -> emptyList()
            Plan.Calculator -> listOf(Goal.Open(Destination.CALCULATOR))
            Plan.Display -> listOf(Goal.Open(Destination.DISPLAY))
            Plan.Wifi -> listOf(Goal.Open(Destination.WIFI))
            is Plan.Direct -> listOf(Goal.Open(p.target))
            else -> p.steps()
        }
        fun sentence(goal:Goal):String = when(goal) {
            is Goal.Find -> "연습장에서 ${goal.city} 찾아 줘"
            is Goal.Open -> "${goal.target.title} 열어 줘"
            is Goal.Tab -> "시계에서 ${goal.tab.label} 열어 줘"
            is Goal.Scroll -> "화면 밝기 설정 ${goal.times}번 내려 줘"
            is Goal.Math -> "계산기에서 ${goal.a}${goal.op}${goal.b} 계산해 줘"
            is Goal.Key -> "계산기에서 ${goal.digit} 눌러 줘"
        }
        fun encode(goals:List<Goal>, apps: AppCatalog = AppCatalog.EMPTY):String? {
            if(goals.size !in 1..5 || goals.distinct().size!=goals.size) return null
            val line=goals.joinToString(" 그리고 ",transform=::sentence)
            val compact=if(line.length<=Planner.MAX_INPUT) line else line.replace(" ","")
            return compact.takeIf { it.length<=Planner.MAX_INPUT && RoutineDraft.goals(it, apps)==goals }
        }
    }
}
