package kr.s25.hanmadi

/**
 * Evidence for a single named tab. Only the four explicit tabs in a known
 * clock can skip inference. All callers still use live, permitted menu items.
 */
internal class TabNavigation private constructor(private val name: String,
    private val clock: TabName? = null, private val source: PhoneTask? = null) {
    fun boundTo(task: PhoneTask) = source==task
    private fun clockName(item: PhoneItem) = Controls.tab(listOf(item.label,item.description))
    private fun matches(item: PhoneItem) = if (clock!=null) clockName(item)==clock.name
        else Planner.compact(item.label) == name

    fun target(screen: PhoneScreen): PhoneItem? {
        if (source!=null && screen.pkg!=source.app.pkg || screen.redacted || screen.items.any { it.edit }) return null
        val node = screen.items.singleOrNull { it.tap && matches(it) } ?: return null
        if (node.selected || node.scroll || node.checkable || PhoneTools.review(node) ||
            PhoneTools.blocked(node) || PhoneTools.isSend(node) || PhoneTools.isInstall(node) ||
            MissionPolicy.dangerousResource(node.resource) ||
            clock==null && node.description.isNotBlank() && Planner.compact(node.description) != name) return null
        val selected = screen.items.singleOrNull { it.selected } ?: return null
        if (clock!=null && (clockName(selected)==null || selected.edit || selected.path==node.path)) return null
        return node.takeIf {
            !selected.checkable && !selected.scroll && selected.label.isNotBlank() && !matches(selected) &&
                selected.centerY in it.top..it.bottom && (selected.left >= it.right || selected.right <= it.left)
        }
    }

    fun reached(screen: PhoneScreen) = (source==null || screen.pkg==source.app.pkg) && !screen.redacted &&
        screen.items.singleOrNull { it.selected }?.let { !it.edit && !it.checkable && matches(it) } == true

    fun directTarget(screen: PhoneScreen): PhoneItem? = if (clock!=null) target(screen) else null

    fun reflowed(before: PhoneScreen, after: PhoneScreen): Boolean {
        if (!before.sameWindow(after)) return false
        val old=target(before) ?: return false
        val next=target(after) ?: return false
        fun PhoneItem.at(other: PhoneItem) =
            copy(left=other.left,top=other.top,right=other.right,bottom=other.bottom)
        val selected=before.items.single { it.selected }
        val now=after.items.single { it.selected }
        return (old!=next || selected!=now) && old.at(next)==next && selected.at(now)==now
    }

    companion object {
        fun clock(task: PhoneTask, apps: AppCatalog): TabNavigation? {
            if (task.app.pkg !in Routes.clocks || !AutoApproval.targets(task.request,task.app,apps,null)) return null
            val goal=Routes.parse(task.request,apps)?.goals?.singleOrNull() as? Goal.Tab ?: return null
            return TabNavigation(Planner.compact(goal.tab.label),goal.tab,task)
        }
        private val navigation = Regex(
            """([가-힣a-z0-9]{2,24}?)(?:탭|화면|메뉴)?(?:을|를|으로|로|에)?(?:열어|보여|이동해|들어가)(?:줘|주세요|줄래)?"""
        )
        fun from(task: PhoneTask): TabNavigation? {
            val goal = Planner.compact(task.request)
            val app = Planner.compact(task.app.title)
            val command = if (goal.startsWith(app+"앱에서")) goal.removePrefix(app+"앱에서")
                else goal.removePrefix(app+"에서")
            val name = navigation.matchEntire(command)?.groupValues?.get(1) ?: return null
            if (QuestionIntent.isQuestion(task.request) || !Planner.allowed(task.request) ||
                !PhoneTools.valid(task.request) || PhoneTools.sendRequested(goal) ||
                PhoneTools.installRequested(goal) || PhoneTools.folderGoal(goal) ||
                MissionPolicy.dangerous(name) || PhoneTools.actionLabel(name)) return null
            return TabNavigation(name)
        }
    }
}
