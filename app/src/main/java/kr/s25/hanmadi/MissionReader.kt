package kr.s25.hanmadi

import android.graphics.Rect
import android.graphics.RectF
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo as Node
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction as Action

sealed interface WindowScan {
    data object Incomplete : WindowScan
    data object Blocked : WindowScan
}

/** Read one window. Nodes stay on the service thread and are discarded before model inference. */
class MissionReader private constructor(val frame: AppFrame, private val bindings: Map<Move, Node>) : WindowScan {
    fun dispatch(mission: AppMission, move: Move): Boolean {
        val n = bindings[move] ?: return false
        if (move !in frame.choices || frame.pkg != mission.app.pkg || n.windowId != frame.window ||
            n.packageName?.toString() != frame.pkg || !n.isEnabled || !n.isVisibleToUser || n.isPassword) return false
        return when (move.kind) {
            MoveKind.TAP -> !n.isEditable && n.isClickable && n.plainClickTree() && n.performAction(Node.ACTION_CLICK)
            MoveKind.NEXT_PAGE -> mission.openDocument && mission.app.pkg == ReadingPosition.READEST &&
                frame.detail?.position?.allows(mission.app.pkg,move) == true &&
                ReadingWindow.nextButton(n) && n.plainClickTree() && n.performAction(Node.ACTION_CLICK)
            MoveKind.DOWN -> {
                val position = frame.detail?.position
                if (mission.openDocument && mission.app.pkg == ReadingPosition.SAVE && position?.nextControl != null) {
                    position.allows(mission.app.pkg,move) && !n.isEditable && !n.isClickable && !n.isCheckable &&
                        n.className == "android.widget.TextView" && position.nextControl == "${n.className}/${n.hashCode()}" &&
                        n.actionList.any { it.id == Action.ACTION_SHOW_ON_SCREEN.id } &&
                        n.performAction(Action.ACTION_SHOW_ON_SCREEN.id)
                } else n.isScrollable && n.performAction(Node.ACTION_SCROLL_FORWARD)
            }
            MoveKind.UP -> n.isScrollable && n.performAction(Node.ACTION_SCROLL_BACKWARD)
            MoveKind.FILL -> {
                val query = mission.query ?: return false
                n.isEditable && (n.text.isNullOrEmpty() || n.isShowingHintText) &&
                    n.performAction(Node.ACTION_SET_TEXT, Bundle().apply {
                        putCharSequence(Node.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, query)
                    })
            }
            MoveKind.SUBMIT -> mission.query != null && n.isEditable && n.isFocused && !n.isShowingHintText &&
                n.text?.toString() == mission.query && n.performAction(Action.ACTION_IME_ENTER.id)
        }
    }

    companion object {
        private class ResultList(val id: String, val forward: Move?) {
            val rowKeys = mutableListOf<Int>()
            var containsQuery = false
            var containsTitle = false
        }
        private class Tap(val node: Node, val id: String, val list: ResultList?, val title: ResultTitle?) {
            val labels = linkedMapOf<String,String>()
            var excluded = false
            var containsQuery = false
        }
        private data class Item(val node: Node, val path: String, val owner: Tap?, val list: ResultList? = null,
                                val pane: ArticlePane? = null)
        private val sensitive = Regex("비밀번호|인증번호|패스워드|신용카드|결제하기|계좌번호|송금|보안코드|password|passcode|verificationcode|onetimecode|creditcard|cvv|securitycode")
        private val tick = Regex("[0-9:., ]+(?:AM|PM)?", RegexOption.IGNORE_CASE)
        private fun Node.supports(action: Action) = actionList.any { it.id == action.id }
        private fun Node.verticalList() = !supports(Action.ACTION_SCROLL_RIGHT) &&
            !supports(Action.ACTION_SCROLL_LEFT) && className != "android.widget.HorizontalScrollView" &&
            (collectionInfo != null || supports(Action.ACTION_SCROLL_DOWN) ||
                className in listOf("android.widget.GridView","android.widget.ListView","android.widget.ScrollView"))

        // A single TextView may contain several screens. Node.text alone does not prove
        // that any particular sentence has appeared inside the scrolling viewport.
        @Suppress("DEPRECATION")
        internal fun visibleCharacters(node: Node, text: String, bounds: Rect, previous: ArticleEdge?): IntRange? {
            val key = Node.EXTRA_DATA_TEXT_CHARACTER_LOCATION_KEY
            if (key !in node.availableExtraData || text.length !in 1..DetailReader.BODY_LIMIT) return null
            // Keep each IPC request bounded even when one TextView contains the whole article.
            val offset = if (previous == null || text.length <= 2048) 0
                else (previous.start + previous.visible.length - 512).coerceAtLeast(0)
            val count = minOf(2048,text.length - offset)
            if (count <= 0) return null
            val ok = node.refreshWithExtraData(key,Bundle().apply {
                putInt(Node.EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_START_INDEX,offset)
                putInt(Node.EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_LENGTH,count)
            })
            if (!ok || node.text?.toString() != text) return null
            val rects = node.extras.getParcelableArray(key) ?: return null
            if (rects.size != count) return null
            val area = RectF(bounds)
            var start = -1
            var end = -1
            for (index in rects.indices) {
                val r = rects[index] as? RectF ?: continue
                val i = offset+index
                if (text[i].isWhitespace() || !area.contains(r.centerX(),r.centerY())) continue
                if (start < 0) start = i
                else if ((end+1 until i).any { !text[it].isWhitespace() }) return null
                end = i
            }
            return if (start < 0) IntRange.EMPTY else start..end
        }

        fun read(root: Node, mission: AppMission, submitted: Boolean, readingDetail: Boolean = false,
                 articleAnchor: String? = null, articleEdge: ArticleEdge? = null, firstTitle: String? = null,
                 previous: ReadingPosition? = null): WindowScan {
            val pkg = mission.app.pkg
            if (root.packageName?.toString() != pkg) return WindowScan.Blocked
            val window = root.windowId
            val area = Rect().also(root::getBoundsInScreen)
            if (area.isEmpty) return WindowScan.Incomplete
            if (mission.openDocument) {
                val reading = ReadingWindow.read(root,pkg,area,firstTitle,articleEdge,previous) ?: return WindowScan.Incomplete
                return MissionReader(reading.frame,reading.bindings)
            }
            fun box(path: String, rect: Rect): TargetBox? {
                if (rect.isEmpty || !area.contains(rect)) return null
                return TargetBox(path,rect.left-area.left,rect.top-area.top,
                    rect.right-area.left,rect.bottom-area.top)
            }
            val textBoxes = mutableMapOf<String,TargetBox>()
            val taps = mutableListOf<Tap>()
            val lists = mutableListOf<ResultList>()
            val queryKey = mission.query?.let(Planner::compact)
            val titleKey = mission.resultTitle?.let(Planner::compact)
            val article = if (readingDetail && mission.summarize) mission.resultTitle?.let(::DetailReader) else null
            var collection = false
            var body: ArticlePane? = null
            var bodyNodes = 0
            var bodyCharacters = 0
            var bodyRect: Rect? = null
            val portions = ArticleText(articleEdge)
            val moves = linkedMapOf<Move, Node>()
            val selected = linkedSetOf<String>()
            val queue = ArrayDeque<Item>()
            queue.add(Item(root, "0", null))
            var stamp = 1
            var seen = 0
            var filled = false
            var queryVisible = false
            var results = false
            var serverError = false
            var searchFields = 0
            var hasList = false
            var focused = false
            while (queue.isNotEmpty()) {
                val (node, path, parent, list, pane) = queue.removeFirst()
                if (pane != null) {
                    // Measure the entire pane, including offscreen children. Never feed hidden text to the model.
                    bodyNodes++
                    bodyCharacters += node.text?.length ?: 0
                }
                if (++seen + queue.size + node.childCount > 600 || node.windowId != window ||
                    node.packageName?.toString() != pkg || node.isPassword) return WindowScan.Blocked
                val id = node.viewIdResourceName.orEmpty().substringAfterLast('/')
                val labels = listOfNotNull(node.text, node.contentDescription, node.hintText)
                    .map { it.toString().trim() }.filter(String::isNotBlank).distinct()
                val metadata = listOfNotNull(id,node.hintText,node.contentDescription).joinToString(" ")
                val longBody = article != null && mission.wholeArticle && pane != null && parent == null &&
                    node.className == "android.widget.TextView" && !node.isClickable && !node.isCheckable &&
                    !node.isHeading && !node.isEditable && node.contentDescription.isNullOrBlank() && node.hintText.isNullOrBlank()
                val labelLimit = if (longBody) DetailReader.BODY_LIMIT else 2048
                if (node.isVisibleToUser && (labels.any { it.length > labelLimit || sensitive.containsMatchIn(Planner.compact(it)) } ||
                        sensitive.containsMatchIn(Planner.compact(metadata)))) return WindowScan.Blocked
                val rect = Rect().also(node::getBoundsInScreen)
                val visible = node.isVisibleToUser && !rect.isEmpty && Rect.intersects(area,rect)
                val usable = visible && node.isEnabled
                val identity = "$path/$id/${node.className}/${rect.flattenToString()}"
                var childPane = pane
                val anchor = "$path/$id"
                // A heading may scroll offscreen. Only the same previously verified title
                // at the same path can still identify the page. Never collect a hidden body.
                if (article != null && !visible && articleAnchor == anchor && pane != null &&
                    Planner.compact(node.text?.toString().orEmpty()) == titleKey)
                    article.add(Int.MIN_VALUE,0,mission.resultTitle.orEmpty(),id,true,pane.id,anchor)
                if (visible) {
                    if (article != null) {
                        if (node.isEditable || labels.any { !DetailReader.safe(it,longBody) }) return WindowScan.Blocked
                        if (node.collectionInfo != null || node.className == "android.widget.ListView" ||
                            node.className == "android.widget.GridView") collection = true
                        if (mission.wholeArticle && node.isScrollable) {
                            if (body != null || !usable || parent != null || node.isClickable || node.isCheckable ||
                                !node.verticalList() || !area.contains(rect)) return WindowScan.Blocked
                            val next = if (node.supports(Action.ACTION_SCROLL_FORWARD))
                                Move(MoveKind.DOWN,"본문",identity) else null
                            body = ArticlePane(identity,next,node.supports(Action.ACTION_SCROLL_BACKWARD))
                            childPane = body
                            bodyRect = rect
                            if (next != null) moves[next] = node
                        } else if (node.isScrollable && node.verticalList()) {
                            // The one-screen request also needs a clip, but never a scroll binding.
                            childPane = ArticlePane(identity,null,false)
                            bodyRect = rect
                        }
                        if (parent == null && !node.isClickable && !node.isCheckable && !node.text.isNullOrBlank()) {
                            val bounds = if (pane != null) bodyRect ?: area else area
                            val raw = node.text.toString()
                            // Android can return bounds already intersected with the viewport:
                            // a very long node then has the exact same rectangle after a scroll.
                            val atEdge = pane != null && (rect.top <= bounds.top || rect.bottom >= bounds.bottom)
                            val text = if (atEdge && !node.isHeading && Rect.intersects(bounds,rect)) {
                                val span = visibleCharacters(node,raw,bounds,articleEdge?.takeIf { it.path == anchor })
                                stamp = 31 * stamp + span.hashCode()
                                if (span != null && span.isEmpty()) "" else portions.read(anchor,raw,span)
                            } else when {
                                !bounds.contains(rect) -> ""
                                articleEdge?.path == anchor -> portions.read(anchor,raw,raw.indices)
                                else -> raw
                            }
                            if (portions.changed) return WindowScan.Blocked
                            if (text.isNotBlank()) {
                                val clipped = Rect(rect)
                                if (clipped.intersect(bounds)) box(anchor,clipped)?.let { textBoxes[anchor] = it }
                            }
                            article.add(rect.top,rect.left,text,id,node.isHeading,pane?.id,anchor)
                        }
                    }
                    if (!hasList && !submitted && mission.query != null && !node.isEditable && node.childCount > 0 &&
                        (node.collectionInfo != null || node.isScrollable || node.className == "android.widget.GridView" ||
                            node.className == "android.widget.ListView")) hasList = true
                    if (mission.query != null && !node.isEditable) {
                        for (text in labels) {
                            val key = Planner.compact(text)
                            if (queryKey != null && queryKey in key) queryVisible = true
                            if ("검색결과" in key || "results" in key) results = true
                            if (MissionPolicy.isServerError(text)) serverError = true
                        }
                    }
                    stamp = 31 * stamp + identity.hashCode()
                    stamp = 31 * stamp + labels.filterNot(tick::matches).hashCode()
                    stamp = 31 * stamp + node.isSelected.hashCode()
                }
                var owner = parent
                if (node.isEditable || node.isCheckable || !node.isEnabled) {
                    parent?.excluded = true
                    owner = null
                }
                if (usable && node.isEditable) {
                    val search = MissionPolicy.searchField(metadata)
                    if (!search && (node.isFocused || (!node.isShowingHintText && !node.text.isNullOrBlank()))) return WindowScan.Blocked
                    if (search) {
                        ++searchFields
                        focused = node.isFocused
                        stamp = 31 * stamp + focused.hashCode()
                        val empty = node.text.isNullOrEmpty() || node.isShowingHintText
                        if (!empty && mission.query != null && node.text?.toString() != mission.query) return WindowScan.Blocked
                        if (mission.query != null && empty && node.supports(Action.ACTION_SET_TEXT)) {
                            moves[Move(MoveKind.FILL,"검색어",identity)] = node
                        } else if (mission.query != null && !empty && node.text?.toString() == mission.query) {
                            filled = true
                            if (node.isFocused && node.supports(Action.ACTION_IME_ENTER))
                                moves[Move(MoveKind.SUBMIT,"검색",identity)] = node
                        }
                    }
                } else if (usable && node.isClickable && !node.isCheckable && node.supports(Action.ACTION_CLICK)) {
                    val title = if (submitted && titleKey != null) ResultTitle(titleKey) else null
                    owner = Tap(node,identity,list,title).also(taps::add)
                    if (!area.contains(rect) || rect.width() < 12 || rect.height() < 12 ||
                        rect.width().toLong()*rect.height() > area.width().toLong()*area.height()/2) owner.excluded = true
                }
                if (visible) {
                    if (MissionPolicy.dangerousResource(id) || labels.any(MissionPolicy::dangerous)) owner?.excluded = true
                    if (mission.resultTitle != null && labels.any(ResultTitle::sponsored)) owner?.excluded = true
                    owner?.title?.observe(id,node.text,node.contentDescription)
                    for (raw in labels) {
                        if (owner?.title != null) {
                            if (queryKey != null && queryKey in Planner.compact(raw)) owner.containsQuery = true
                            continue
                        }
                        val name = MissionPolicy.label(mission,raw) ?: continue
                        owner?.labels?.putIfAbsent(name,raw)
                        if (node.isSelected) selected.add(name)
                    }
                    if (node.isSelected) {
                        owner?.excluded = true
                    }
                }
                var forward: Move? = null
                if (usable && node.isScrollable && !node.isEditable && !node.isCheckable) {
                    if (node.supports(Action.ACTION_SCROLL_FORWARD)) {
                        forward = Move(MoveKind.DOWN,"아래",identity)
                        moves[forward] = node
                    }
                    if (node.supports(Action.ACTION_SCROLL_BACKWARD)) moves[Move(MoveKind.UP,"위",identity)] = node
                }
                val insideList = if (titleKey != null && submitted && usable && !node.isEditable &&
                    !node.isCheckable && node.childCount > 0 && node.verticalList()) {
                    ResultList("$path/$id/"+node.className, forward).also(lists::add)
                } else list
                for (i in 0 until node.childCount) {
                    // A splash screen can disappear between childCount and getChild. Discard the whole tree.
                    val child = node.getChild(i) ?: return WindowScan.Incomplete
                    queue.add(Item(child,"$path.$i",owner,insideList,childPane))
                }
            }
            if (searchFields > 1) return WindowScan.Blocked
            if (article != null) {
                val page = if (collection || results || serverError) null else
                    article.build(body?.copy(nodes=bodyNodes,characters=bodyCharacters),portions.limited)?.copy(edge=portions.edge)
                val next = page?.pane?.forward
                val binding = next?.let { move -> moves[move]?.let { mapOf(move to it) } }.orEmpty()
                val boxes = article.visibleSources.mapNotNull(textBoxes::get)
                val focus = if (page != null && boxes.isNotEmpty() && boxes.size == article.visibleSources.size)
                    FrameFocus(area.width(),area.height(),boxes) else null
                return MissionReader(AppFrame(pkg,window,stamp,listOfNotNull(next),false,emptyList(),
                    results,serverError,detail=page,focus=focus),binding)
            }
            val rows = mutableListOf<Move>()
            for (tap in taps) {
                if (tap.excluded || tap.node.isSelected) continue
                if (tap.list != null && tap.title != null) {
                    tap.title.fingerprint?.let(tap.list.rowKeys::add)
                    if (tap.containsQuery) tap.list.containsQuery = true
                    if (tap.title.possible) tap.list.containsTitle = true
                }
                val (name,raw) = if (tap.title != null) {
                    val title = tap.title.exact ?: continue
                    (MissionPolicy.label(mission,title) ?: continue) to title
                } else tap.labels.entries.singleOrNull()?.toPair() ?: continue
                val move = Move(MoveKind.TAP,name,tap.id,raw)
                moves[move] = tap.node
                if (tap.list != null) rows.add(move)
            }
            val heading = results && (queryVisible || filled) && (titleKey == null || !focused)
            val eligibleList = lists.singleOrNull {
                it.rowKeys.isNotEmpty() && (heading || it.containsQuery || it.containsTitle)
            }
            val found = heading || MissionPolicy.namedList(mission,submitted,filled,focused,rows) ||
                (submitted && filled && !focused && eligibleList != null)
            val titleCount = taps.count { it.title?.possible == true }
            val ambiguous = found && titleCount > 1
            val page = eligibleList?.takeIf { found && !focused && !serverError }?.let {
                val verified = rows.any { row -> MissionPolicy.matchesResult(mission,row) }
                ResultPage(it.id,it.rowKeys.toList(),if (titleCount == 0) it.forward else null,
                    uncertainTitle = titleCount == 1 && !verified)
            }
            // A toolbar or a second panel can contain the same word as a search result.
            // Once a list is identified, only its rows can be opened.
            val candidates = when {
                ambiguous || serverError -> emptyList()
                titleKey != null && found && lists.isNotEmpty() -> {
                    val rowIds = taps.filter { eligibleList != null && it.list === eligibleList }.map { it.id }.toSet()
                    moves.keys.filter { it.kind != MoveKind.TAP || it.identity in rowIds }
                }
                else -> moves.keys.toList()
            }
            val choices = MissionPolicy.relevant(mission,candidates,found,page).sortedBy { when(it.kind) {
                MoveKind.FILL, MoveKind.SUBMIT -> 0
                MoveKind.TAP, MoveKind.NEXT_PAGE -> 1
                MoveKind.DOWN, MoveKind.UP -> 2
            } }.take(24)
            val focus = MissionPolicy.fixedControl(mission,choices,found)?.let { move ->
                val node = moves[move] ?: return@let null
                val rect = Rect().also(node::getBoundsInScreen)
                box(move.identity,rect)?.let { FrameFocus(area.width(),area.height(),listOf(it)) }
            }
            return MissionReader(AppFrame(pkg,window,stamp,choices,filled,selected.toList(),found,serverError,
                page,ambiguous,searchList=hasList && searchFields == 1,focus=focus),moves)
        }
    }
}
