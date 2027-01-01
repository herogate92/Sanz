package kr.s25.hanmadi

import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction

/** One synchronous view of an app window. Never retain Android nodes across a model turn. */
internal class PhoneWindow private constructor(val screen: PhoneScreen, private val nodes: Map<String,AccessibilityNodeInfo>) {
    fun perform(item: PhoneItem, call: PhoneCall): Boolean {
        val node = nodes[item.path] ?: return false
        if (screen.locate(item) == null || node.windowId != screen.window || !node.isVisibleToUser ||
            node.packageName?.toString() != screen.pkg || !node.isEnabled || node.isPassword) return false
        return when (call) {
            is PhoneCall.Tap, is PhoneCall.Send, is PhoneCall.Install -> node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            is PhoneCall.Type -> node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,call.text)
            })
            is PhoneCall.Search -> node.performAction(AccessibilityAction.ACTION_IME_ENTER.id)
            is PhoneCall.Scroll -> {
                val directions = when (call.direction) {
                    "DOWN" -> listOf(AccessibilityAction.ACTION_SCROLL_DOWN, AccessibilityAction.ACTION_SCROLL_FORWARD)
                    "UP" -> listOf(AccessibilityAction.ACTION_SCROLL_UP, AccessibilityAction.ACTION_SCROLL_BACKWARD)
                    "LEFT" -> listOf(AccessibilityAction.ACTION_SCROLL_LEFT)
                    "RIGHT" -> listOf(AccessibilityAction.ACTION_SCROLL_RIGHT)
                    else -> emptyList()
                }
                val action = directions.firstOrNull { it in node.actionList } ?: return false
                node.performAction(action.id)
            }
            else -> false
        }
    }

    companion object {
        private val sensitive = Regex("password|passcode|one_time_code|credit_card|pin_entry|인증번호|비밀번호",RegexOption.IGNORE_CASE)
        fun read(root: AccessibilityNodeInfo, pkg: String): PhoneWindow? {
            if (root.packageName?.toString() != pkg) return null
            val nodes = mutableMapOf<String,AccessibilityNodeInfo>()
            val items = mutableListOf<PhoneItem>()
            var remaining = 700
            var denied = false
            val hidden = mutableSetOf<String>()
            fun visit(node: AccessibilityNodeInfo, path: String, depth: Int, parentButton: Boolean,
                      collection: Boolean=false, row: String?=null, fields: MutableList<String>?=null,
                      states: MutableList<Boolean>?=null): String {
                if (--remaining < 0 || depth > 32) { denied = true; return "" }
                if (denied || node.windowId != root.windowId || node.packageName?.toString() != pkg) return ""
                val visible = node.isVisibleToUser
                val resource = node.viewIdResourceName.orEmpty().substringAfterLast('/').take(72)
                val hint = node.hintText?.toString().orEmpty().take(100)
                if (visible && (node.isPassword || sensitive.containsMatchIn("$resource $hint"))) {
                    denied = true
                    return ""
                }
                val edit = visible && node.isEditable
                val value = if (!visible || node.isShowingHintText) "" else node.text?.toString().orEmpty().trim()
                val desc = if (visible) node.contentDescription?.toString()?.trim().orEmpty() else ""
                val tap = visible && node.isEnabled && node.isClickable && !edit
                val scroll = visible && node.isEnabled && node.isScrollable
                val branch = row ?: path.takeIf { collection && tap && !scroll }
                val masked = visible && WatchPolicy.blocked(value.take(380)+" "+desc.take(300))
                if (masked) {
                    // A protected preview removes the entire list entry, including its children.
                    // Still walk the tree to reject any sensitive form or password field.
                    if (branch == null || edit) { denied = true; return "" }
                    hidden.add(branch)
                }
                val own = listOf(value.take(380), desc.take(130)).filter(String::isNotBlank).distinct().joinToString(" ")
                val children = mutableListOf<String>()
                val fragments = if (tap) mutableListOf<String>() else if (edit) null else fields
                // A switch with its own click belongs to itself, not to the row around it.
                val inner = if (tap) mutableListOf<Boolean>() else states
                if (visible && !tap && node.isCheckable) states?.add(node.isChecked)
                for (i in 0 until node.childCount) {
                    if (denied || remaining <= 0 || i > 240) { denied = true; break }
                    val child = node.getChild(i) ?: continue
                    val caption = visit(child,"$path.$i",depth+1, parentButton || tap,
                        collection || scroll || node.collectionInfo!=null,branch,fragments,inner)
                    if (caption.isNotEmpty() && children.size < 4) children.add(caption)
                }
                if (branch in hidden) return ""
                if (!tap && !edit && value.isNotBlank() && fields!=null && fields.size<16)
                    fields.add(value.take(300))
                val caption = if (own.isNotBlank()) own else children.joinToString(" ").take(200)
                val label = if (tap) (listOf(own) + children).filter(String::isNotBlank).distinct().joinToString(" ").take(300) else own
                val box = Rect().also(node::getBoundsInScreen)
                if (visible && !box.isEmpty && (edit || tap || scroll || !parentButton && own.isNotBlank())) {
                    val item = PhoneItem(path,label,resource,box.left,box.top,box.right,box.bottom,
                        tap,edit && node.isEnabled,scroll,node.isSelected || node.isChecked,
                        if (edit) value.take(200) else "",hint,
                        scroll && AccessibilityAction.ACTION_SCROLL_BACKWARD in node.actionList,
                        desc.take(300),if (tap) fragments.orEmpty() else emptyList(),node.isCheckable,
                        if (node.isCheckable) node.isChecked else if (tap) inner?.takeIf { it.isNotEmpty() }?.any { it } else null)
                    nodes[path] = node
                    items.add(item)
                }
                // A nested interactive control owns its caption. Do not let a clickable container
                // inherit a descendant's send/install action through an intermediate wrapper.
                return if (tap || edit) "" else caption
            }
            visit(root,"r",0,false)
            if (denied) return null
            if (hidden.isNotEmpty() && items.any { it.edit && !it.search }) return null
            val ordered = items.filterNot { item -> hidden.any { item.path==it || item.path.startsWith("$it.") } }
                .sortedWith(compareBy<PhoneItem> { it.top }.thenBy { it.left })
            return PhoneWindow(PhoneScreen(pkg,root.windowId,ordered,hidden.isNotEmpty()),nodes)
        }
    }
}
