package kr.s25.hanmadi

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo as Node

class Observed(val page: Page, private val controls: Map<String, List<Node>>) {
    fun marker(code: String, width: Int, height: Int): Marker? {
        val node = controls[code]?.singleOrNull() ?: return null
        if (node.windowId != page.window || node.packageName?.toString() != page.pkg ||
            !node.isVisibleToUser || !node.isEnabled || node.isPassword || node.isCheckable) return null
        val bounds = Rect().also(node::getBoundsInScreen)
        return Marker(code, bounds.left, bounds.top, bounds.right, bounds.bottom)
            .takeIf { it.inside(width, height) }
    }

    fun dispatch(code: String, goal: Goal): Boolean {
        val node = controls[code]?.singleOrNull() ?: return false
        if (!node.refresh() || node.windowId != page.window || node.packageName?.toString() != page.pkg ||
            !node.isVisibleToUser || !node.isEnabled || node.isPassword) return false
        return when (code) {
            "TYPE" -> goal is Goal.Find && node.isEditable && node.viewIdResourceName == "${Routes.SELF}:id/practice_query" &&
                node.performAction(Node.ACTION_SET_TEXT, android.os.Bundle().apply {
                    putCharSequence(Node.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, goal.city)
                })
            "DOWN" -> node.isScrollable && node.performAction(Node.ACTION_SCROLL_FORWARD)
            else -> node.isClickable && !node.isEditable && node.plainClickTree() && node.performAction(Node.ACTION_CLICK)
        }
    }
}

object Reader {
    private val blocked = Regex("비밀번호|암호입력|인증번호|결제|송금|password|passcode|verificationcode|payment")
    private val formulaIds = setOf("formula", "formula_input", "input", "input_field", "display", "calc_edt_formula", "edt_formula")
    private val resultIds = setOf("result", "result_final", "result_field", "calc_edt_result", "edt_result")
    private val displayLabels = setOf("display", "display & touch", "디스플레이", "디스플레이 및 터치", "밝기 수준", "brightness level")
    private fun Node.idName() = viewIdResourceName.orEmpty().substringAfterLast('/')
    private fun Node.labels() = listOfNotNull(text?.toString(), contentDescription?.toString()).filter(String::isNotBlank)
    private fun Node.supports(action: Int) = actionList.any { it.id == action }

    /** Read only after package matching. Incomplete or sensitive trees cannot authorize an action. */
    fun scan(root: Node, pkg: String, goal: Goal): Observed? {
        if (goal is Goal.Open) return null
        if (pkg !in Routes.packages(goal) || root.packageName?.toString() != pkg) return null
        val window = root.windowId
        val nodes = mutableListOf<Node>()
        val queue = ArrayDeque<Node>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty()) {
            val n = queue.removeFirst()
            if (++visited + n.childCount + queue.size > 420) error("complex")
            if (n.windowId != window || n.packageName?.toString() != pkg || n.isPassword) error("private")
            if (n.isVisibleToUser) {
                if (n.labels().any { it.length > 1024 || blocked.containsMatchIn(it.lowercase().replace(" ", "")) }) error("private")
                nodes += n
            }
            for (i in 0 until n.childCount) queue.add(n.getChild(i) ?: return null)
        }
        val controls = linkedMapOf<String, MutableList<Node>>()
        fun add(code: String, n: Node) {
            val choices = controls.getOrPut(code) { mutableListOf() }
            if (n !in choices) choices.add(n)
        }
        fun button(n: Node) = n.isEnabled && n.isClickable && !n.isCheckable && !n.isEditable && n.supports(Node.ACTION_CLICK)
        var stage = ""
        var value: String? = null
        var selected = ""
        var anchor = 0
        var atEnd = false
        fun attachScroll(n: Node) {
            if (n.isScrollable && n.isEnabled && n.supports(Node.ACTION_SCROLL_FORWARD)) add("DOWN", n)
        }
        when (goal) {
            is Goal.Open -> return null
            is Goal.Find -> {
                fun id(name: String) = nodes.filter { it.idName() == "practice_$name" }.singleOrNull()
                val detail = id("detail")
                val results = id("results")
                val query = id("query")
                when {
                    detail != null -> { stage = "DETAIL"; value = detail.text?.toString() }
                    results != null -> {
                        stage = "LIST"
                        value = results.text?.toString()
                        nodes.filter { it.idName() == "practice_card" && it.text?.toString() == goal.city && button(it) }
                            .forEach { add("OPEN", it) }
                        if ("OPEN" !in controls) id("list")?.let(::attachScroll)
                    }
                    query != null && id("form") != null -> {
                        stage = "FORM"
                        value = if (query.isShowingHintText) "" else query.text?.toString().orEmpty()
                        if (value.isEmpty() && query.isEditable && query.isEnabled && query.supports(Node.ACTION_SET_TEXT))
                            add("TYPE", query)
                        if (value == goal.city) id("search")?.takeIf(::button)?.let { add("SEARCH", it) }
                    }
                    else -> return null
                }
            }
            is Goal.Key, is Goal.Math -> {
                stage = "CALCULATOR"
                val formulas = nodes.filter { it.idName() in formulaIds && !it.className.toString().endsWith("Button") }
                val results = nodes.filter { it.idName() in resultIds }
                if (formulas.size > 1 || results.size > 1) error("ambiguous")
                val formula = formulas.singleOrNull()
                val raw = formula?.takeUnless { it.isShowingHintText }?.text?.toString().orEmpty()
                value = when {
                    raw.isNotBlank() -> Controls.expression(raw)
                    results.isNotEmpty() -> Controls.expression(results.single().text?.toString().orEmpty())
                    formula != null -> ""
                    else -> null
                }
                nodes.filter { button(it) && (it.className.toString().endsWith("Button") ||
                    it.idName().startsWith("calc_btn_") || it.idName().startsWith("digit_")) }
                    .forEach { n -> Controls.calc(n.labels())?.let { add(it, n) } }
            }
            is Goal.Tab -> {
                stage = "CLOCK"
                for (label in nodes) {
                    val key = Controls.tab(label.labels()) ?: continue
                    var ptr: Node? = label
                    var active = false
                    for (i in 0..2) {
                        val n = ptr ?: break
                        if (n.windowId != window || n.packageName?.toString() != pkg ||
                            n.isCheckable || n.isEditable || !n.isVisibleToUser || n.isPassword) break
                        active = active || n.isSelected
                        val tab = n.idName().contains("tab") || n.className.toString().contains("Tab") ||
                            n.viewIdResourceName.orEmpty().contains("navigation_bar_item")
                        if (tab && active) {
                            if (selected.isNotEmpty() && selected != key) error("ambiguous")
                            selected = key
                            break
                        }
                        if (button(n)) {
                            if (!tab) break
                            if (n.labels().isNotEmpty() && Controls.tab(n.labels()) != key) break
                            add(key, n)
                            break
                        }
                        ptr = n.parent
                    }
                }
            }
            is Goal.Scroll -> {
                if (nodes.none { n -> n.labels().any { it.trim().lowercase() in displayLabels } }) return null
                stage = "DISPLAY"
                val lists = nodes.filter { it.className.toString().substringAfterLast('.') in setOf("RecyclerView", "ScrollView",
                    "NestedScrollView", "ListView") }
                // Android Settings exposes the outer collapsing header and the preference list as scrollable.
                val preferences = lists.filter { it.idName() in setOf("recycler_view", "list", "settings_list") }
                val visibleLists = preferences.ifEmpty { lists }
                visibleLists.forEach(::attachScroll)
                val only = visibleLists.singleOrNull()
                atEnd = only != null && only.isEnabled && only.isScrollable &&
                    only.supports(Node.ACTION_SCROLL_BACKWARD) && !only.supports(Node.ACTION_SCROLL_FORWARD)
            }
        }
        if (stage in listOf("DISPLAY", "LIST")) {
            anchor = 1
            val rect = Rect()
            nodes.filter { it.text != null }.forEach { n ->
                n.getBoundsInScreen(rect)
                anchor = 31 * anchor + rect.top + n.text.toString().hashCode()
            }
        }
        return Observed(Page(pkg, window, controls.flatMap { (k, v) -> List(v.size) { k } }.sorted(),
            value, stage, anchor, selected, atEnd), controls)
    }
}
