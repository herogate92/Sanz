package kr.s25.hanmadi

/** What an exact clock request may do next. A screenshot is never sent to the model for a tab
 * whose name is already known. That turn took over six seconds on a phone. */
internal enum class ClockStep {
    TAP, RECHECK, ASK_MODEL, ASK_USER;
    companion object {
        /** From the first clock window. Slow launches stay inside it, and it bounds every retry. */
        const val LIMIT=4_000L
        /** Android reports a window capture that never answered only after five seconds. */
        const val CAPTURE=1_200L
        /** [named] tells that the short text menu has a control with the requested name. */
        fun of(tab: Boolean, named: Boolean, asked: Boolean, checks: Int, inTime: Boolean) = when {
            tab -> TAP
            named && !asked && (checks>=2 || !inTime) -> ASK_MODEL
            inTime -> RECHECK
            else -> ASK_USER
        }
    }
}

/**
 * Evidence for a single named tab. Only the four explicit tabs in a known
 * clock can skip inference. All callers still use live, permitted menu items.
 */
internal class TabNavigation private constructor(private val name: String,
    private val clock: TabName? = null, private val source: PhoneTask? = null) {
    fun boundTo(task: PhoneTask) = source==task
    val knownClock get() = clock!=null
    private fun clockName(item: PhoneItem) = Controls.tab(listOf(item.label,item.description))
    private fun matches(item: PhoneItem) = if (clock!=null) clockName(item)==clock.name
        else Planner.compact(item.label) == name
    // An enabled alarm switch is checked, not a second selected tab. Other apps keep the
    // stricter rule, where any additional selection makes the screen ambiguous.
    private fun selections(screen: PhoneScreen) =
        screen.items.filter { it.selected && (clock==null || !it.checkable) }
    /** The selected tab. Null when the screen shows none, or more than one selection. */
    fun current(screen: PhoneScreen) = selections(screen).singleOrNull()

    fun target(screen: PhoneScreen): PhoneItem? {
        if (source!=null && screen.pkg!=source.app.pkg || screen.redacted) return null
        // The timer page has three number fields above the tab bar. An editor in an unknown app
        // can be a form, which must not be left by a shortcut.
        if (clock==null && screen.items.any { it.edit }) return null
        val node = screen.items.singleOrNull { it.tap && matches(it) } ?: return null
        if (node.edit || node.selected || node.scroll || node.isToggle || PhoneTools.review(node) ||
            PhoneTools.blocked(node) || PhoneTools.isSend(node) || PhoneTools.isInstall(node) ||
            MissionPolicy.dangerousResource(node.resource) ||
            clock==null && node.description.isNotBlank() && Planner.compact(node.description) != name) return null
        val selected = current(screen) ?: return null
        if (clock!=null && (clockName(selected)==null || selected.edit || selected.path==node.path)) return null
        return node.takeIf {
            !selected.checkable && !selected.scroll && selected.label.isNotBlank() && !matches(selected) &&
                selected.centerY in it.top..it.bottom && (selected.left >= it.right || selected.right <= it.left)
        }
    }

    fun reached(screen: PhoneScreen) = (source==null || screen.pkg==source.app.pkg) && !screen.redacted &&
        current(screen)?.let { !it.edit && !it.checkable && matches(it) } == true

    fun directTarget(screen: PhoneScreen): PhoneItem? = if (clock!=null) target(screen) else null

    fun reflowed(before: PhoneScreen, after: PhoneScreen): Boolean {
        if (!before.sameWindow(after)) return false
        val old=target(before) ?: return false
        val next=target(after) ?: return false
        val selected=current(before) ?: return false
        val now=current(after) ?: return false
        return (old!=next || selected!=now) && old.at(next)==next && selected.at(now)==now
    }
    private fun PhoneItem.at(other: PhoneItem) =
        copy(left=other.left,top=other.top,right=other.right,bottom=other.bottom)

    /** The same clock tab on a newer read of the same window, or null. Only positions may differ.
     * A changed selection, switch, label or window needs a new decision. The caller must use the
     * returned node, never the old one. */
    fun rebind(before: PhoneScreen, after: PhoneScreen): PhoneItem? {
        if (!before.sameWindow(after) || before.redacted!=after.redacted) return null
        val old=directTarget(before) ?: return null
        val next=directTarget(after) ?: return null
        val was=before.items.filter { it.selected }
        val now=after.items.filter { it.selected }
        return next.takeIf { old.at(next)==next && was.size==now.size &&
            was.zip(now).all { (a,b) -> a.at(b)==b } }
    }

    companion object {
        fun clock(task: PhoneTask, apps: AppCatalog): TabNavigation? {
            if (task.app.pkg !in Routes.clocks || !AutoApproval.targets(task.request,task.app,apps,null)) return null
            // The approval above already ignores a polite opening such as "지금" or "샌즈야".
            val goal=Routes.parse(AutoApproval.command(task.request),apps)?.goals?.singleOrNull() as? Goal.Tab ?: return null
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
