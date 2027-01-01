package kr.s25.hanmadi

import android.view.accessibility.AccessibilityNodeInfo

/** Fixed routes and search actions have no switch prompt. Check their full click target. */
internal fun AccessibilityNodeInfo.plainClickTree(): Boolean {
    val rootWindow=windowId
    val pkg=packageName?.toString() ?: return false
    val todo=ArrayDeque<AccessibilityNodeInfo>()
    todo.add(this)
    var remaining=96
    while(todo.isNotEmpty()) {
        val node=todo.removeFirst()
        val children=node.childCount
        if (--remaining<children+todo.size || node.windowId!=rootWindow ||
            node.packageName?.toString()!=pkg || node.isCheckable || node.isPassword) return false
        for(i in 0 until children) todo.add(node.getChild(i) ?: return false)
    }
    return true
}
