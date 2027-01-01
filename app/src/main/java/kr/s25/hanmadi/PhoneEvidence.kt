package kr.s25.hanmadi

import java.time.LocalDate
import java.time.LocalTime
import java.time.DateTimeException
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/** Evidence for a goal comes from the current UI and a successful selection, never a package. */
internal class PhoneEvidence(val goal: String, val screen: PhoneScreen, private val origin: Selection? = null) {
    data class Selection(val subject: String? = null, val title: String? = null)

    private val request = PhoneTools.clean(goal)
    val self = toSelf(goal)
    val latest = !PhoneTools.sendRequested(goal) && !PhoneTools.installRequested(goal) &&
        newest.containsMatchIn(request) &&
        !current.containsMatchIn(request)
    private val editor = screen.items.singleOrNull { it.edit && !it.search }
    private val now = LocalDateTime.now()
    private val sortedAt = if (latest) screen.items.filter { sorted.containsMatchIn(it.label) &&
        it.label.length<35 }.maxOfOrNull { it.top } else null
    val chronological get() = sortedAt != null
    private val entries = if (latest) rankedEntries() else emptyList()
    val candidates = entries.takeWhile { it.second == entries.first().second }.map { it.first }
    private val labels = screen.items.filter { !it.edit && !it.scroll && it.label.isNotBlank() }
    private val headline = if (latest && candidates.isEmpty()) origin?.title?.let { title ->
        labels.firstOrNull { !it.tap && matchesTitle(title,it.label) }
    } else null
    val article get() = headline!=null
    private fun tabSibling(node:PhoneItem) = labels.any { other ->
        // An active tab may lose its click action while retaining its tab label.
        other.selected && (other.tap || tabPattern.matches(other.description.ifBlank { other.label }.trim())) &&
            other.centerY in node.top..node.bottom &&
            (other.left>=node.right || other.right<=node.left)
    }

    // Strip only a recognized badge on a real tab. A text preview, another
    // person's name or an arbitrary suffix cannot turn a row into navigation.
    private fun tabName(node:PhoneItem):String? {
        if (!node.tap || node.selected || !tabSibling(node) ||
            PhoneTools.blocked(node) || PhoneTools.review(node)) return null
        val role=node.description.ifBlank { node.label }.trim()
        return tabPattern.matchEntire(role)?.groupValues?.get(1)?.let(PhoneTools::clean)
    }
    // A live carousel and a selected tab can share the screen. A sibling of the
    // selected tab with its own label in the request is stable navigation evidence.
    val sections = if (!latest || article || chronological || candidates.isNotEmpty() || screen.redacted)
        emptyList() else labels.filter { node ->
            val name=tabName(node) ?: PhoneTools.clean(node.description.ifBlank { node.label })
            node.tap && !node.selected && name.length in 2..28 && name in request &&
                !PhoneTools.blocked(node) && !PhoneTools.review(node) && tabSibling(node)
        }

    // On a dated detail page with body paragraphs, the picture cannot establish
    // recency. Only a verified selection from the list can do that.
    val datedDetail = latest && !article && !chronological && sections.isEmpty() && candidates.isEmpty() &&
        labels.any { !it.tap && stamp.matches(it.label.trim()) } &&
        labels.count { !it.tap && it.label.length>=16 }>=2
    // A filter chip and a folder can have the very same accessible label.
    // Scope a drawer request to a unique non-toggle row or an actual drawer button.
    private val folder = !self && !latest && !screen.redacted && PhoneTools.folderGoal(goal) &&
        !PhoneTools.sendRequested(goal) && !PhoneTools.installRequested(goal)
    val folderControl: PhoneItem? = if (!folder) null else run {
        val controls = labels.filter { it.tap && !it.checkable && !it.selected &&
            !PhoneTools.blocked(it) && !PhoneTools.review(it) }
        val rows = controls.filter { PhoneTools.folderMatches(goal,it.label) }
        if (rows.isNotEmpty()) rows.singleOrNull()
        else if (drawerRequest.containsMatchIn(request)) controls.singleOrNull {
            PhoneTools.clean(it.description.ifBlank { it.label }) in drawerLabels
        } else null
    }
    val structuredNavigation get() = folderControl!=null ||
        latest && (datedDetail || candidates.isNotEmpty() || sections.isNotEmpty() || article)

    // Select evidence verbatim for multi-point summaries. Joining unrelated clauses
    // into one generated sentence can change who did what, or imply a new cause.
    fun summaryPage(): DetailPage? {
        val header=headline ?: return null
        if (!summary.containsMatchIn(request) || screen.redacted ||
            !DetailReader.safe(header.label) || DetailReader.excluded(header.label)) return null
        val lines=labels.asSequence().filter { !it.tap && it.top>header.top }
            .flatMap { DetailReader.split.splitToSequence(it.label) }
            .map { it.trim().trimStart('•','-','▪').trim() }
            .filter { it.length in 4..210 &&
                ((it.length>=14 && it.count { c -> c in '가'..'힣' } >= 6) || ArticleDigest.restriction(it)) &&
                !it.endsWith('…') && !it.endsWith("...") && !it.endsWith(',') &&
                DetailReader.safe(it) && !DetailReader.excluded(it) && !matchesTitle(header.label,it) }
            .distinctBy(ArticleDigest::key).take(48).toList().let { ArticleDigest.bounded(it,12) }
        if (lines.size<2 || (lines.size<3 && lines.none(ArticleDigest::restriction))) return null
        // Publishers sometimes move the subject of the headline to the start of
        // the first bullet and drop a repeated noun. Preserve new words and all
        // quantities, including the order and multiplicity of numeric values.
        fun words(text:String) = text.trimEnd('.','。','!','?').split(delimiters).filter(String::isNotEmpty)
        val titleWords=words(header.label)
        val vocabulary=titleWords.toSet()
        val quantities=titleWords.filter { it.any(Char::isDigit) }
        val facts=if (vocabulary.size>=5) lines.filterNot { line ->
            val tokens=words(line)
            tokens.toSet()==vocabulary && tokens.filter { it.any(Char::isDigit) }==quantities
        } else lines
        return DetailPage(header.label,facts.ifEmpty { lines })
    }

    // Only a control's own leading role can identify its owner. A message preview mentioning
    // the user or an embedded button caption in another person's row is not a recipient.
    private fun owner(node: PhoneItem): String? {
        val parts = node.description.ifBlank { node.label }.split(separator,limit=3)
        val role = PhoneTools.clean(parts.first())
        if (role in direct) return parts.first().trim()
        if (role !in personal) return null
        return parts.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() && it.length <= 60 }
    }

    private val selfLinks = if (self) labels.filter { it.tap && owner(it)!=null } else emptyList()
    private fun personalName(value: String) = value.lowercase().filterNot(Char::isWhitespace) in direct ||
        origin?.subject?.let { it.isNotBlank() && it == value.trim() } == true
    val destinationKnown = self && editor != null && screen.roomTitle?.let { personalName(it.label) }==true
    // A weak match can only offer a manual review. It cannot authorize writing, but the model must
    // not be told to leave the right chat either.
    val ownChat = destinationKnown || self && editor != null && screen.roomTitle==null &&
        (personalName(screen.heading) || labels.firstOrNull {
            !it.inContent && !PhoneTools.topControl(it) && it.bottom<=editor.top
        }?.let { personalName(it.label) }==true)
    val hasPersonalLink = selfLinks.isNotEmpty()
    val hasEditor = editor != null
    val conversationTabs=if (self && !hasEditor && !hasPersonalLink && !screen.redacted)
        labels.filter { tabName(it) in conversations } else emptyList()
    fun selection(node: PhoneItem) = Selection(
        subject=if (self) owner(node) else null,
        title=if (latest && node in candidates) titleOf(node) else null
    )

    // A source, timestamp and headline inside one list entry are content, not separate commands.
    // Keep review for an action on the control itself, including a control wrapping another row.
    fun review(node: PhoneItem): Boolean {
        // No wording or list evidence makes changing an on/off state a plain navigation tap.
        if (node.isToggle) return true
        if (!PhoneTools.review(node)) return false
        if (node !in candidates || node.description.isBlank() || node.edit ||
            PhoneTools.actionLabel(node.resource+" "+node.hint) ||
            node.fields.none { timeField(it) } || node.fields.none { it.length>=10 && it==titleOf(node) })
            return true
        if (node.fields.none { it.isNotBlank() && node.description.startsWith(it) }) return true
        return node.fields.any { it.length < 25 && PhoneTools.actionLabel(it) && !node.description.startsWith(it+",") }
    }

    /** Rebind only an inert, still-newest entry. Changing counters cannot change the headline. */
    fun currentTap(proposal: PhoneCall.Tap): PhoneCall.Tap? {
        val old=proposal.node
        if (screen.locate(old)!=null) return proposal.takeIf { permit(it) }
        if (!latest || screen.redacted || old.resource.isBlank()) return null
        val headline=titleOf(old)
        val live=candidates.singleOrNull { it.path==old.path && it.resource==old.resource &&
            it.top==old.top && it.bottom==old.bottom && it.left==old.left && it.right==old.right &&
            it.hint==old.hint && !review(it) && !PhoneTools.blocked(it) &&
            headline.length>=10 && headline==titleOf(it) && headline in it.fields && headline in old.fields }
        return live?.let { PhoneCall.Tap(it) }
    }

    /** Only narrow the tool menu. The model still has to propose an eligible tool. */
    fun permit(call: PhoneCall): Boolean {
        if (folderControl!=null) return when (call) {
            is PhoneCall.Tap -> call.node==folderControl
            PhoneCall.Ask, PhoneCall.Wait, PhoneCall.Stop -> true
            else -> false
        }
        if (folder && call is PhoneCall.Tap && call.node.checkable) return false
        // While a selected row is opening, an unrelated detail view must not
        // turn into a back action (which can leave the approved app).
        if (latest && origin?.title!=null && !article && !chronological && candidates.isEmpty())
            return call==PhoneCall.Wait || call==PhoneCall.Ask || call==PhoneCall.Stop
        if (screen.redacted) return when (call) {
            is PhoneCall.Tap -> (self && call.node in selfLinks || latest && call.node in candidates) &&
                !review(call.node) && !PhoneTools.blocked(call.node)
            PhoneCall.Ask, PhoneCall.Stop, PhoneCall.Wait -> true
            else -> false
        }
        if (self) return when (call) {
            is PhoneCall.Tap -> when {
                hasEditor -> false
                hasPersonalLink -> call.node in selfLinks
                conversationTabs.isNotEmpty() -> call.node in conversationTabs
                else -> !call.node.selected && navigation.matches(PhoneTools.clean(call.node.label))
            }
            is PhoneCall.Type, is PhoneCall.Send -> ownChat
            PhoneCall.Back -> !ownChat
            is PhoneCall.Scroll -> !hasEditor && !hasPersonalLink && conversationTabs.isEmpty()
            PhoneCall.Read, PhoneCall.Done, is PhoneCall.Search -> false
            else -> true
        }
        if (!latest) return true
        return when (call) {
            PhoneCall.Read, PhoneCall.Done -> article
            is PhoneCall.Tap -> when {
                article -> false
                candidates.isNotEmpty() -> call.node in candidates
                sections.isNotEmpty() -> call.node in sections
                chronological -> false
                else -> !PhoneTools.review(call.node) && !call.node.selected && age(call.node.label,now)==null
            }
            is PhoneCall.Type -> call.node.search && !article && candidates.isEmpty() && sections.isEmpty() && !chronological
            is PhoneCall.Gesture -> !structuredNavigation && !chronological
            is PhoneCall.Scroll -> !article && candidates.isEmpty() && sections.isEmpty()
            PhoneCall.Back -> !chronological && sections.isEmpty() && candidates.isEmpty() && !article
            else -> true
        }
    }

    private fun rankedEntries(): List<Pair<PhoneItem,Long>> {
        val rows = screen.items.mapNotNull { node ->
            if (!node.tap || node.edit || node.selected || PhoneTools.blocked(node) ||
                exclude.containsMatchIn(node.label) || titleOf(node).length<3) return@mapNotNull null
            val seconds = node.fields.firstOrNull { timeField(it) }?.let { age(it,now) }
                ?: age(node.description,now) ?: age(node.label,now) ?: return@mapNotNull null
            node to seconds
        }
        val relevant = if (sortedAt!=null) rows.filter { it.first.top>=sortedAt } else rows
        if (relevant.size<2 && sortedAt==null) return emptyList()
        val ordered = relevant.sortedWith(compareBy({ it.second }, { it.first.top }, { it.first.left }))
        // The visual order resolves ties when the UI reports only whole minutes.
        return if (sortedAt!=null) ordered.take(1) else ordered
    }

    private fun titleOf(node: PhoneItem): String {
        val raw = node.description.ifBlank { node.label }
        node.fields.filter { it.length>=4 && it in raw && !timeField(it) && it.any(Char::isLetter) }
            .maxByOrNull { it.length }?.let { return it }
        val caption = datedPrefix.replaceFirst(raw,"")
        val text = stamp.replace(relative.replace(day.replace(caption," ")," ")," ")
        return text.split(Regex("[,，\\n·]")).map { it.trim() }.maxByOrNull { it.length }.orEmpty()
    }
    private fun matchesTitle(title:String, label:String): Boolean {
        val key=PhoneTools.clean(title)
        val text=PhoneTools.clean(label)
        return key.length>=3 && (key==text || key.length>=8 && key in text ||
            title.endsWith('…') && key.length>=16 && text.startsWith(key))
    }

    companion object {
        private val drawerRequest = Regex("탐색메뉴|사이드메뉴|왼쪽메뉴|탐색창|navigationdrawer")
        private val drawerLabels = setOf("showroots","opennavigationdrawer","opendrawer",
            "탐색메뉴열기","탐색창열기","루트표시","탐색메뉴")
        fun toSelf(goal: String) = PhoneTools.sendRequested(goal) && selfIntent.containsMatchIn(goal.lowercase())
        private val conversations=setOf("대화","채팅","채팅목록","메시지","chat","chats","messages","inbox")
        private val tabPattern=Regex(
            """([^,\n]{1,28}?)\s*(?:탭|\btab)(?:[,\s]+(?:\d{1,5}\+?\s*(?:개의?\s*)?(?:새로운\s*|새\s*)?(?:업데이트|알림|메시지)|\d{1,5}\+?\s+(?:new\s+)?(?:updates?|notifications?|messages?)))?""",
            RegexOption.IGNORE_CASE)
        private val delimiters = Regex("""[\s,，·]+""")
        private fun timeField(value: String) = relative.matches(value) || stamp.matches(value) || day.matches(value)
        private val selfIntent = Regex("""(?:^|[\s,]|에서|으로)(?:나에게|나한테|내게|내\s*자신|나와의\s*채팅|본인에게|to\s+myself|note\s+to\s+self)""")
        private val direct = setOf("나와의채팅","나와의대화","나에게보내기","나에게쓰기","나에게보낸메시지","savedmessages","notetoself","messagemyself","selfchat")
        private val personal = setOf("나","본인","me","myself","you")
        private val separator = Regex("[,，·\\n]")
        private val navigation = Regex("(?:내|나의|마이|my)?(?:프로필|계정|홈|채팅|대화|친구|메시지|더보기|목록|chats?|friends?|profile|account|messages?|home|more)(?:탭|목록|tab)?")
        private val newest = Regex("최신|가장최근|제일최근|최근에올라온|latest|newest|mostrecent")
        private val summary = Regex("요약|정리|핵심|summari[sz]e|summary")
        private val current = Regex("지금열린|지금열어둔|현재열린|읽고있는|이글을|이기사를")
        private val sorted = Regex("최신순|최근순|newest first|most recent",RegexOption.IGNORE_CASE)
        private val exclude = Regex("""^(?:광고|고정|공지|스폰서|ad|pinned|sponsored)(?:\b|[ ,·])""",RegexOption.IGNORE_CASE)
        private val relative = Regex("""(?<!\d)(\d{1,4})\s*(초|분|시간|일|seconds?|secs?|minutes?|mins?|hours?|hrs?|days?)\s*(?:전|ago)""",RegexOption.IGNORE_CASE)
        private val day = Regex("""(?:^|[,·\s])(방금(?:\s*전)?|오늘|어제|today|yesterday|just now)(?=[,·\s]|$)""",RegexOption.IGNORE_CASE)
        // A row may expose its date, time and headline as one caption. Require a
        // column separator so a time in the headline itself stays part of the title.
        private val datedPrefix = Regex("""^(?:오늘|어제)\s+(?:(?:오전|오후)\s*)?(?:[01]?\d|2[0-3])(?:시(?:\s*[0-5]?\d분)?|:[0-5]\d)(?:\s{2,}|\s*[,·]\s*)""")
        private val stamp = Regex("""\b(\d{4})[./-]\s*(\d{1,2})[./-]\s*(\d{1,2})\.?(?:\s+(\d{1,2}):(\d{2})(?::(\d{2}))?)?""")

        fun age(text:String, now:LocalDateTime=LocalDateTime.now()):Long? {
            val offset=relative.find(text.lowercase())
            if(offset!=null) return offset.groupValues[1].toLong()*when(offset.groupValues[2].first()) {
                '초','s' -> 1L
                '분','m' -> 60L
                '시','h' -> 3600L
                else -> 86400L
            }
            day.find(text.lowercase())?.let { return when(it.groupValues[1]) {
                "어제","yesterday" -> 86400L
                else -> 0L
            } }
            val d=stamp.find(text)?.groupValues ?: return null
            return try {
                val value=LocalDateTime.of(LocalDate.of(d[1].toInt(),d[2].toInt(),d[3].toInt()),
                    LocalTime.of(d[4].toIntOrNull()?:0,d[5].toIntOrNull()?:0,d[6].toIntOrNull()?:0))
                ChronoUnit.SECONDS.between(value,now).takeIf { it>=0 }
            } catch (_:DateTimeException) { null }
        }
    }
}
