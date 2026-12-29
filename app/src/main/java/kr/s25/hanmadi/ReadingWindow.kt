package kr.s25.hanmadi

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo as Node

/** Strict read-only entry points for an already opened article or book.
 * An adapter binds exactly one Android control. It never falls back to a screen tap.
 */
internal class ReadingWindow private constructor(val frame: AppFrame, val bindings: Map<Move,Node>) {
    private class Row(val node: Node, val rect: Rect, val parent: Row?) {
        val text = node.text?.toString().orEmpty().trim()
        val kind = node.className?.toString().orEmpty()
        val id = "$kind/${node.hashCode()}"
        fun fingerprint(content: String) = (node.hashCode().toLong() shl 32) or
            (content.hashCode().toLong() and 0xffffffffL)
        fun visibleRange(raw: String, bounds: Rect, previous: ArticleEdge?): IntRange? {
            val prior = previous?.takeIf { it.path == id }
            // A clipped paragraph may lack glyph bounds on the first refresh after scrolling.
            return MissionReader.visibleCharacters(node,raw,bounds,prior)
                ?: MissionReader.visibleCharacters(node,raw,bounds,prior)
        }
        fun under(ancestor: Row): Boolean = parent != null && (parent === ancestor || parent.under(ancestor))
        fun action(id: Int) = node.actionList.any { it.id == id }
        val plain get() = kind == "android.widget.TextView" && !node.isClickable && !node.isCheckable
    }

    companion object {
        fun nextButton(n: Node) = n.isEnabled && n.isVisibleToUser && n.isClickable && !n.isEditable &&
            !n.isCheckable && n.className == "android.widget.Button" &&
            ReadingPosition.nextLabel(n.text?.toString().orEmpty())

        fun read(root: Node, pkg: String, area: Rect, title: String?, edge: ArticleEdge?,
                 previous: ReadingPosition?): ReadingWindow? {
            if (!ReadingPosition.supported(pkg)) return null
            val rows = ArrayList<Row>()
            val window = root.windowId
            var visited = 0
            fun collect(n: Node, parent: Row?, depth: Int): Boolean {
                if (++visited > 1000 || depth > 52 || n.windowId != window ||
                    n.packageName?.toString() != pkg || n.isPassword) return false
                val rect = Rect().also(n::getBoundsInScreen)
                val visible = n.isVisibleToUser && rect.intersect(area) && !rect.isEmpty
                var owner = parent
                if (visible) {
                    // WebView can advertise a whole chapter with zero-width boxes for other pages.
                    if (n.isEditable) {
                        // SAVE pins an empty comment prompt below the article. Never
                        // collect field contents or admit focused fields and drafts.
                        val bottom = rows.singleOrNull { it.node.isScrollable }?.rect?.bottom ?: return false
                        return ReadingPosition.ignoreComment(pkg,n.viewIdResourceName.orEmpty(),
                            n.isFocused,n.isShowingHintText,n.text.isNullOrEmpty(),rect.top >= bottom)
                    }
                    if (n.collectionInfo != null || WatchPolicy.blocked(n.contentDescription?.toString().orEmpty()) ||
                        WatchPolicy.blocked(n.text?.toString().orEmpty())) return false
                    owner = Row(n,rect,parent)
                    rows.add(owner)
                }
                for (i in 0 until n.childCount)
                    if (!collect(n.getChild(i) ?: return false,owner,depth+1)) return false
                return true
            }
            if (!collect(root,null,0)) return null
            return Scan(pkg,window,area,rows).run {
                when (pkg) {
                    ReadingPosition.READEST -> book()
                    ReadingPosition.SAVE -> savedNews(title,edge,previous)
                    else -> news(title,edge)
                }
            }
        }
    }

    private class Scan(val pkg: String, val window: Int, val area: Rect, val rows: List<Row>) {
        val boxes = mutableListOf<TargetBox>()
        val passages = linkedSetOf<String>()
        private fun include(row: Row) {
            val r = row.rect
            boxes.add(TargetBox(row.id,r.left-area.left,r.top-area.top,r.right-area.left,r.bottom-area.top))
        }

        private fun add(row: Row, text: String, title: String) {
            if (!DetailReader.safe(text) || text == title || ResultTitle.sponsored(text)) return
            val size = passages.size
            for (part in DetailReader.split.split(text)) {
                val sentence = part.trim().replace(Regex("\\s+")," ")
                if (sentence.length in 12..190 && sentence.count(Char::isLetter) >= 7 &&
                    !DetailReader.excluded(sentence)) passages.add(sentence)
            }
            if (passages.size > size) include(row)
        }

        /** SAVE puts recommendations and actions in the same scroll view. Only
         * the consecutive paragraph siblings between header and divider belong
         * to this article. Inspect the shape of later nodes, never their text. */
        fun savedNews(firstTitle: String?, previous: ArticleEdge?, prior: ReadingPosition?): ReadingWindow? {
            if (rows.none { it.node.viewIdResourceName?.substringAfterLast('/') == "news-detail-close" })
                return null
            val scroll = rows.singleOrNull { it.node.isScrollable } ?: return null
            if (scroll.kind != "android.widget.ScrollView" || !scroll.node.isEnabled || scroll.node.isClickable) return null
            val flattened = scroll.node.childCount > 1
            val content = if (flattened) scroll.node else scroll.node.getChild(0) ?: return null
            if (content.childCount !in 3..500) return null
            val range = if (flattened) {
                val columns = (0 until content.childCount).map { i ->
                    val child = content.getChild(i) ?: return null
                    if (child.className != "android.widget.TextView" || child.isClickable) null else {
                        val rect = Rect().also(child::getBoundsInScreen)
                        NewsColumn(rect.left,rect.right)
                    }
                }
                NewsColumn.paragraphs(scroll.rect.width(),columns) ?: return null
            } else 1 until content.childCount
            val header = content.getChild(range.first-1) ?: return null
            val back = scroll.action(Node.ACTION_SCROLL_BACKWARD)
            val named = mutableListOf<Node>()
            fun inspectHeader(n: Node, depth: Int) {
                if (depth > 6 || n.isPassword || n.isEditable || n.isClickable ||
                    n.windowId != window || n.packageName?.toString() != pkg) return
                if (n.className == "android.widget.TextView" && !n.text.isNullOrBlank()) {
                    if (if (back) n.text.toString().trim() == firstTitle else n.isVisibleToUser) named.add(n)
                }
                for (i in 0 until n.childCount) n.getChild(i)?.let { inspectHeader(it,depth+1) }
            }
            inspectHeader(header,0)
            val source = if (back) named.singleOrNull() else named.lastOrNull()
            val title = source?.text?.toString()?.trim() ?: return null
            if (title.length !in 4..180 || !DetailReader.safe(title)) return null
            if (!back) include(rows.singleOrNull { it.node == source } ?: return null)

            val body = ArrayList<Node>()
            for (i in range) {
                val node = content.getChild(i) ?: return null
                if (node.className != "android.widget.TextView") break
                if (node.isEditable || node.isCheckable || node.isClickable || node.isPassword || node.collectionInfo != null ||
                    node.windowId != window || node.packageName?.toString() != pkg) return null
                body.add(node)
            }
            if (body.isEmpty()) return null
            val parts = ArticleText(previous)
            val visible = linkedSetOf<Long>()
            var lastVisible = -1
            var reveal: Row? = null
            for ((index,node) in body.withIndex()) {
                val row = rows.firstOrNull { it.node == node } ?: continue
                if (!Rect.intersects(scroll.rect,row.rect)) continue
                lastVisible = index
                val raw = node.text?.toString() ?: continue
                visible.add(row.fingerprint(raw))
                // The final row can be clipped even when Android reports positions
                // for every character. Only the verified row may be brought into
                // view. Wait for its bounds to grow before offering its sentences.
                if (index == body.lastIndex && prior?.nextControl != null) {
                    if (!prior.confirmsReveal(row.id,row.rect.height()) || row.rect.top <= scroll.rect.top)
                        return null
                    add(row,raw,title)
                    continue
                }
                if (index == body.lastIndex && row.rect.top > scroll.rect.top &&
                    row.rect.bottom >= scroll.rect.bottom && scroll.action(Node.ACTION_SCROLL_FORWARD)) {
                    if (!row.action(Node.AccessibilityAction.ACTION_SHOW_ON_SCREEN.id)) return null
                    reveal = row
                    include(row)
                    continue
                }
                val text = if (row.rect.top <= scroll.rect.top || row.rect.bottom >= scroll.rect.bottom ||
                    row.id == previous?.path) {
                    val range = row.visibleRange(raw,scroll.rect,previous)
                    if (range != null && range.isEmpty()) {
                        if (row.rect.top > scroll.rect.top) lastVisible--
                        continue
                    }
                    parts.read(row.id,raw,range)
                } else raw
                if (parts.changed) return null
                add(row,text,title)
            }
            val key = "${scroll.id}/${source.hashCode()}/${body.size}/${body.first().hashCode()}/${body.last().hashCode()}"
            if (prior?.nextControl != null && lastVisible != body.lastIndex) return null
            if (reveal != null) {
                val position = ReadingPosition(key,visible=visible,nextControl=reveal.id,revealHeight=reveal.rect.height())
                return finish(title,position,Move(MoveKind.DOWN,"마지막 문단",reveal.id),reveal,back,parts)
            }
            val needsScroll = lastVisible < body.lastIndex || parts.edge != null
            if (needsScroll && !scroll.action(Node.ACTION_SCROLL_FORWARD)) return null
            val move = if (needsScroll) Move(MoveKind.DOWN,"본문",key) else null
            return finish(title,ReadingPosition(key,visible=visible),move,scroll,back,parts)
        }

        fun news(firstTitle: String?, previous: ArticleEdge?): ReadingWindow? {
            val scroll = rows.singleOrNull { it.node.isScrollable } ?: return null
            if (scroll.kind != "android.widget.ScrollView" || !scroll.node.isEnabled ||
                scroll.node.isClickable || scroll.rect.height() < area.height()/2) return null
            val children = rows.filter { it.under(scroll) }
            val back = scroll.action(Node.ACTION_SCROLL_BACKWARD)
            val top = children.firstOrNull { it.plain && it.text.isNotBlank() } ?: return null
            val title = if (back) firstTitle ?: return null else {
                if (top.rect.top != scroll.rect.top || top.text.length !in 4..180 ||
                    top.parent === scroll || !DetailReader.safe(top.text)) return null
                include(top)
                top.text
            }
            val visible = linkedSetOf<Long>()
            val parts = ArticleText(previous)
            for (row in children) {
                if (!back && (row === top || top.parent?.let(row::under) == true)) continue
                if (row.text.isNotEmpty() || row.node.isClickable || !row.node.contentDescription.isNullOrBlank()) {
                    val content = row.text.ifEmpty { row.node.contentDescription?.toString().orEmpty() }
                    visible.add(row.fingerprint(content))
                }
                // Feeder renders paragraphs and media captions as siblings of the header.
                if (!row.plain || row.parent !== scroll || row.text.isEmpty() ||
                    row.text.startsWith("동영상 설명") || row.text.startsWith("사진 설명")) continue
                val raw = row.node.text.toString()
                val boundary = row.rect.bottom >= scroll.rect.bottom || row.rect.top <= scroll.rect.top
                val text = if (boundary || previous?.path == row.id) {
                    val range = row.visibleRange(raw,scroll.rect,previous)
                    if (range != null && range.isEmpty()) continue
                    parts.read(row.id,raw,range)
                } else raw
                if (parts.changed) return null
                add(row,text,title)
            }
            val position = ReadingPosition(scroll.id,visible=visible)
            val move = if (scroll.action(Node.ACTION_SCROLL_FORWARD)) Move(MoveKind.DOWN,"본문",scroll.id) else null
            return finish(title,position,move,scroll,back,parts)
        }

        fun book(): ReadingWindow? {
            // Android can wrap the accessible document in a second, unnamed WebView.
            val web = rows.singleOrNull { it.kind == "android.webkit.WebView" && it.text.isNotBlank() } ?: return null
            val title = web.text
            if (title.isBlank() || title.length > 180 || !DetailReader.safe(title)) return null
            val section = rows.singleOrNull { it.kind == "android.view.View" && it.text == title &&
                it.under(web) && it.rect.height() > area.height()/2 && !it.node.isClickable } ?: return null
            val footer = rows.filter { it.plain && !it.under(section) && it.rect.top > area.top+area.height()*3/4 }
                .mapNotNull { row -> ReadingPosition.pages(row.text)?.let { row to it } }.singleOrNull() ?: return null
            val (page,total) = footer.second
            val button = if (page < total) rows.singleOrNull { it.under(web) && !it.under(section) &&
                it.rect.top >= footer.first.rect.top && nextButton(it.node) } ?: return null else null
            val pos = ReadingPosition(web.id+"/"+section.id,page,total,nextControl=button?.id)
            val move = button?.let { Move(MoveKind.NEXT_PAGE,"다음 쪽",it.id) }
            if (button != null) include(button)
            for (row in rows) {
                if (!row.plain || !row.under(section) || row.rect.width() <= 1 || row.text.isEmpty()) continue
                // Readest clips the last paragraph to this column, but exposes its full
                // text. Pick only complete blocks above the footer for this page's excerpt.
                if (row.rect.bottom > footer.first.rect.top || row.rect.top <= area.top) continue
                add(row,row.text,title)
            }
            return finish(title,pos,move,button,page > 1)
        }

        private fun finish(title: String, position: ReadingPosition, move: Move?, binding: Row?,
                           backward: Boolean, parts: ArticleText? = null): ReadingWindow? {
            if (passages.isEmpty() || boxes.isEmpty()) return null
            val pane = ArticlePane(position.container,move,backward)
            val page = DetailPage(title,passages.take(16),pane,position.container,
                passages.size > 16 || parts?.limited == true,parts?.edge,position)
            val frame = AppFrame(pkg,window,page.hashCode(),listOfNotNull(move),false,emptyList(),
                detail=page,focus=FrameFocus(area.width(),area.height(),boxes.toList()))
            return ReadingWindow(frame,if (move != null && binding != null) mapOf(move to binding.node) else emptyMap())
        }
    }
}
