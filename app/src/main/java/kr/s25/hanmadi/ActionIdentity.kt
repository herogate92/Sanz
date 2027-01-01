package kr.s25.hanmadi

private val storeRoles=setOf("title","apptitle","appname","producttitle","detailstitle")
private val nameRole=Regex("(?:tv|txt|text|label)?(?:toolbar|header|room|chat|chatroom|conversation)?(?:title|name|heading)(?:text|view|button)?")
private val roomRole=Regex("(?:tv)?(?:toolbar|room|chat|chatroom|conversation)(?:title|name)")
private val recipientRole=Regex("(?:tv)?(?:recipient|receiver|addressee)(?:name|chip)?")
private val backRoles=setOf("뒤로","뒤로가기","이전","위로이동","상위메뉴로이동","back","navigateup")
private val titleId=Regex("title|heading|name")
private val controlId=Regex("back|navigat|menu|more|overflow|option|call|video|voice|search|close|drawer")
private val backId=Regex("(?:btn|button|iv|ib|img|image|icon|toolbar|header|nav|action|arrow)*(?:back|navigateup)(?:btn|button|icon|arrow|image)*")

/** A room can be called "메뉴". Only an icon, or a control with a matching id, is not a name. */
private fun PhoneItem.control() = PhoneTools.topControl(this) && !isToggle && PhoneTools.clean(resource).let { id ->
    !titleId.containsMatchIn(id) && (!written || controlId.containsMatchIn(id)) }
private fun PhoneItem.back() = tap && !isToggle && (control() && PhoneTools.clean(label) in backRoles ||
    label.isBlank() && backId.matches(PhoneTools.clean(resource)))
private val PhoneItem.parentPath get()=path.substringBeforeLast('.',"")

private fun PhoneItem.undo() = tap && !isToggle && PhoneTools.clean(resource)=="undo" &&
    PhoneTools.clean(label) in setOf("실행취소","undo")

private fun PhoneScreen.outsideList(n:PhoneItem) = !n.inContent &&
    items.none { it.scroll && n.path.startsWith(it.path+".") }

internal val PhoneScreen.roomTitle:PhoneItem?
    get() {
        if (redacted) return null
        val input=items.singleOrNull { it.edit }?.takeUnless { it.search || !outsideList(it) } ?: return null
        val above=items.filter { !it.edit && !it.scroll && it.bottom<=input.top }
        val back=above.singleOrNull { it.back() && outsideList(it) } ?: return null
        // 화면 아래 답장 막대나 본문 내 탐색 버튼은 상단 바의 근거가 아니다.
        if (back.top-windowTop>=input.top-back.bottom) return null
        val captions=above.filter { it.label.isNotBlank() && !it.control() && !it.undo() }
        val title=captions.minByOrNull { it.top } ?: return null
        val role=PhoneTools.clean(title.resource)
        if (title.isToggle || title.innerSwitch || title.obscured || !outsideList(title) ||
            title.right<=input.left || title.left>=input.right ||
            title.resource.isNotBlank() && !nameRole.matches(role)) return null
        if (items.any { recipientRole.matches(PhoneTools.clean(it.resource)) && it.label!=title.label })
            return null
        val bar=back.toolbar
        if (bar!=title.toolbar || bar!=null && input.path.startsWith(bar+".")) return null
        // 이름만 한 번 더 감싼 경우에는 버튼의 묶음에 본문이나 편집기가 없어야 한다.
        if (bar==null && back.parentPath!=title.parentPath) {
            val group=back.parentPath+"."
            if (!title.parentPath.startsWith(group) || input.path.startsWith(group) ||
                captions.any { it!==title && it.path.startsWith(group) })
                return null
        }
        if (captions.any { it!==title && (it.top<maxOf(title.bottom,back.bottom) ||
                bar!=null && it.toolbar==bar || roomRole.matches(PhoneTools.clean(it.resource)) && outsideList(it)) })
            return null
        // 트리가 평평해진 경우에는 버튼 옆 줄만 허용한다. 아래쪽 제목은 별도 툴바 근거가 필요하다.
        val beside=(title.left>=back.right || title.right<=back.left) &&
            title.top<back.centerY && title.bottom>back.centerY &&
            (bar!=null && title.centerY in back.top..back.bottom ||
                title.top>=back.top-1 && title.bottom<=back.bottom+1)
        return title.takeIf { beside || bar!=null && title.top>=back.bottom && roomRole.matches(role) }
    }

internal fun PhoneScreen.sameConversation(other:PhoneScreen):Boolean {
    val a=roomTitle
    val b=other.roomTitle
    if (a!=null || b!=null) return a!=null && b!=null && a.label==b.label && a.resource==b.resource &&
        a.tap==b.tap && a.description==b.description && (a.toolbar==null)==(b.toolbar==null)
    // 수동 확인에서는 입력칸 위의 이름을 양방향으로 비교한다. 경로가 바뀐 이름도 누락하지 않는다.
    return heading==other.heading && namesAbove()==other.namesAbove()
}

private fun PhoneScreen.namesAbove():List<Triple<String,String,Boolean>> {
    val input=items.singleOrNull { it.edit } ?: return emptyList()
    return items.filter { !it.edit && !it.scroll && it.label.isNotBlank() && !it.control() && !it.undo() &&
        it.bottom<=input.top && outsideList(it) }.map { Triple(it.resource,it.label,it.tap) }
}

internal fun PhoneScreen.storeTitleFor(button:PhoneItem):String? {
    if (redacted || !outsideList(button) || items.any { it.edit || it.isToggle ||
            PhoneTools.clean(it.resource).let { id -> "query" in id || "search" in id } }) return null
    val title=items.singleOrNull { !it.tap && !it.scroll && it.label.isNotBlank() &&
        PhoneTools.clean(it.resource) in storeRoles && outsideList(it) } ?: return null
    if (title.parentPath!=button.parentPath || title.bottom>button.top ||
        items.any { it!=button && it!=title && (it.tap || it.label.isNotBlank()) &&
            it.bottom>title.bottom && it.top<button.bottom }) return null
    return Planner.compact(title.label)
}
