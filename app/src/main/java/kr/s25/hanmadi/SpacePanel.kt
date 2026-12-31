package kr.s25.hanmadi

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.*
import android.widget.*
import java.time.LocalDateTime

/** Home, detail and briefing all read from the same snapshot and share the main composer. */
internal class SpacePanel(private val host: Activity, private val orb: OrbButton,
                          private val redraw: (Boolean) -> Unit) {
    private data class Page(val id: String?, val digest: Boolean)
    private val history = mutableListOf<Page>()
    private val store = SpaceStore(host)
    private val editor = SpaceEditor(host)
    private val spaces get() = store.all
    private val active get() = spaces.find { it.id == history.lastOrNull()?.id }
    private val digest get() = history.lastOrNull()?.digest == true
    val inside get() = history.isNotEmpty()
    val heading get() = when {
        !digest -> "내 공간"
        active != null -> "${active?.name} 브리핑"
        else -> "오늘의 브리핑"
    }
    val hint get() = if (digest) "뭐부터 할까?" else "남은 일 알려 줘"
    var greeting = ""
        private set
    var prompt = ""
        private set
    private val ink = Palette.ink
    private val blue = Palette.link
    private val muted = Palette.muted
    private val white = Palette.white
    private fun px(n: Int) = host.px(n)
    private val small = host.resources.configuration.run { screenWidthDp < 360 || fontScale > 1.15f }

    private fun go(page: Page, replace: Boolean = false) {
        if (replace && history.isNotEmpty()) history.removeAt(history.lastIndex)
        if (history.size > 1 && history[history.lastIndex - 1] == page) history.removeAt(history.lastIndex)
        if (history.lastOrNull() != page) history.add(page)
        if (history.size > 8) history.removeAt(0)
        redraw(true)
    }
    fun reset() { history.clear() }
    fun back(): Boolean {
        if (!inside) return false
        history.removeAt(history.lastIndex)
        redraw(true)
        return true
    }
    fun today() = go(Page(null,true))
    private fun detail(space: MySpace, replace: Boolean = false) = go(Page(space.id,false),replace)
    fun parse(line: String) = SpaceRequest.parse(line,spaces,active)
    fun answer(line: String): String? {
        if (!inside) return null
        return Briefing(active?.let { listOf(it) } ?: spaces,LocalDateTime.now()).answer(line)
    }
    fun open(request: SpaceRequest) {
        when (request) {
            SpaceRequest.ListAll -> listSpaces()
            is SpaceRequest.Create -> editSpace(draft=request.name)
            is SpaceRequest.Brief -> go(Page(request.space?.id,true),digest)
            is SpaceRequest.Open -> detail(request.space)
            is SpaceRequest.Add -> editTask(request.space,draft=request.title)
        }
    }

    private fun message(text: String) = Toast.makeText(host,text,Toast.LENGTH_SHORT).show()
    private fun save(next: List<MySpace>): Boolean {
        if (store.save(next)) return true
        message("공간을 저장하지 못했어요. 앱을 다시 열어 주세요.")
        return false
    }
    private fun change(space: MySpace): Boolean {
        if (!save(spaces.map { if (it.id == space.id) space else it })) return false
        redraw(false)
        return true
    }

    private fun editSpace(old: MySpace? = null, draft: String = "") {
        if (old == null && spaces.size >= MySpace.LIMIT) return message("공간은 8개까지 만들 수 있어요.")
        editor.space(spaces,old,draft,{ space ->
            if (old != null) change(space)
            else if (save(listOf(space)+spaces)) { detail(space); true } else false
        }, old?.let { item -> {
            if (save(spaces - item)) { reset(); redraw(true) }
        } })
    }

    private fun editTask(space: MySpace, index: Int? = null, draft: String = "") {
        if (index == null && space.tasks.size >= MySpace.TASK_LIMIT) return message("한 공간에 할 일을 50개까지 담을 수 있어요.")
        if (draft.length > SpaceTask.TITLE_LIMIT) return message("할 일은 80자까지 입력할 수 있어요.")
        editor.task(index?.let { space.tasks[it] },draft,{ item ->
            val updated = space.tasks.toMutableList()
            if (index == null) updated.add(item) else updated[index] = item
            change(space.copy(tasks=updated))
        },index?.let { i -> {
            change(space.copy(tasks=space.tasks.toMutableList().apply { removeAt(i) }))
        } })
    }

    fun listSpaces() {
        if (spaces.isEmpty()) return editSpace()
        AlertDialog.Builder(host).setTitle("내 공간").setItems(spaces.map { it.name }.toTypedArray()) { _,i ->
            detail(spaces[i],inside && !digest)
        }.setPositiveButton("새 공간") { _,_ -> editSpace() }.setNegativeButton("닫기",null).show()
    }

    private fun stack(pad: Int = 0) = LinearLayout(host).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(px(pad),0,px(pad),0)
    }
    private fun line() = LinearLayout(host).apply { gravity = Gravity.CENTER_VERTICAL }
    private fun LinearLayout.put(v: View, weight: Float = 0f, top: Int = 0, gap: Int = 0,
                                 width: Int = MATCH_PARENT, height: Int = WRAP_CONTENT) {
        addView(v,LinearLayout.LayoutParams(if (weight > 0f) 0 else width,height,weight).apply {
            topMargin = px(top)
            marginStart = px(gap)
        })
    }
    private fun text(value: String, size: Int, color: String = ink, bold: Boolean = false) = TextView(host).apply {
        text = value
        textSize = size.toFloat()
        setTextColor(Color.parseColor(color))
        if (bold) setTypeface(typeface,Typeface.BOLD)
        includeFontPadding = false
        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
    }
    private fun TextView.limit(n: Int = 1) { maxLines = n; ellipsize = TextUtils.TruncateAt.END }
    private fun View.click(action: () -> Unit) {
        isFocusable = true
        setOnClickListener { action() }
        foreground = host.getDrawable(android.R.drawable.list_selector_background)
    }
    private fun action(title: String, icon: Int, onClick: () -> Unit) = text(title,14,blue,true).apply {
        gravity = Gravity.CENTER
        minHeight = px(48)
        minWidth = px(48)
        compoundDrawablePadding = px(4)
        setCompoundDrawablesRelative(host.symbol(icon,blue,16),null,null,null)
        click(onClick)
    }
    private fun LinearLayout.divider() {
        put(View(host).apply { setBackgroundColor(0x182959AB) },height=px(1))
    }

    fun draw(top: LinearLayout, shelf: LinearLayout, apps: () -> Unit) {
        val now = LocalDateTime.now()
        greeting = when (now.hour) {
            in 5..11 -> "좋은 아침이에요"
            in 12..17 -> "좋은 오후예요"
            in 18..21 -> "좋은 저녁이에요"
            else -> "무엇을 도와드릴까요?"
        }
        val current = active
        val brief = Briefing(current?.let { listOf(it) } ?: spaces,now)
        prompt = if (brief.items.isEmpty()) "✦  오늘의 브리핑   ›" else "✦  오늘의 브리핑   ·   ${brief.headline}   ›"
        (orb.parent as? android.view.ViewGroup)?.removeView(orb)
        top.removeAllViews()
        top.background = null
        when {
            digest -> briefing(top,shelf,current,brief)
            current != null -> detailPage(top,shelf,current,brief)
            else -> home(shelf,apps)
        }
    }

    private fun home(shelf: LinearLayout, apps: () -> Unit) {
        shelf.put(line().apply {
            put(text("내 공간",18,ink,true).apply {
                minHeight = px(48)
                gravity = Gravity.CENTER_VERTICAL
                if (spaces.isNotEmpty()) {
                    text = "내 공간  ›"
                    contentDescription = "공간 목록"
                    click { listSpaces() }
                }
            },width=WRAP_CONTENT)
            put(Space(host),1f,height=1)
            put(action("앱으로 시작",R.drawable.ic_sanz_apps,apps),width=WRAP_CONTENT)
            if (spaces.isNotEmpty()) put(action("새 공간",R.drawable.ic_sanz_plus) { editSpace() },gap=16,width=WRAP_CONTENT)
        })
        if (store.unreadable) {
            shelf.put(text("저장된 공간을 읽을 수 없어요. 원본은 유지됩니다.",15))
        } else if (spaces.isEmpty()) {
            shelf.put(stack(18).apply {
                background = SpaceCover(host,0)
                minimumHeight = px(132)
                gravity = Gravity.CENTER_VERTICAL
                setPadding(px(18),px(16),px(90),px(16))
                put(text("할 일을 한곳에 모아 보세요",16,ink,true))
                put(text("기한에 맞춰 브리핑해 드려요.",13,muted),top=5)
                put(text("＋  첫 공간 만들기",14,white,true).apply {
                    background = host.rounded(Palette.brand,24)
                    gravity = Gravity.CENTER
                    minHeight = px(40)
                    setPadding(px(16),px(6),px(16),px(6))
                },top=13,width=WRAP_CONTENT)
                contentDescription = "첫 공간 만들기"
                click { editSpace() }
            },top=3)
        } else {
            spaces.take(4).chunked(2).forEachIndexed { index, items ->
                shelf.put(line().apply {
                    items.forEachIndexed { i, space ->
                        put(stack().apply {
                            background = SpaceCover(host,space.cover)
                            minimumHeight = px(if (spaces.size == 1) 109 else 86)
                            gravity = Gravity.CENTER_VERTICAL
                            setPadding(px(13),px(12),px(if (small) 36 else 50),px(12))
                            put(text(space.name,16,ink,true).apply { limit(2) })
                            put(text(space.status,13,muted),top=6)
                            contentDescription = "${space.name}, ${space.status}"
                            click { detail(space) }
                        },1f,gap=if (i == 0) 0 else 10)
                    }
                },top=if (index == 0) 4 else 10)
            }
        }
    }

    private fun selectors(current: MySpace?, forBrief: Boolean): View {
        val bar = line()
        bar.gravity = Gravity.CENTER
        var focus: View? = null
        fun add(s: MySpace?) {
            val selected = s == current
            val name = s?.name ?: "전체"
            val tab = stack(4).apply {
                isSelected = selected
                contentDescription = if (forBrief) "$name 브리핑" else "$name 공간"
                gravity = Gravity.CENTER
                if (forBrief) {
                    val cover = text(if (s == null) "✦" else "",25,white,true).apply {
                        gravity = Gravity.CENTER
                        background = if (s == null) host.rounded(Palette.brand,15) else SpaceCover(host,s.cover,15,thumb=true)
                    }
                    val ring = FrameLayout(host).apply {
                        if (selected) background = host.rounded("#EFFFFFFF",20,Palette.brand).apply {
                            setStroke(px(2),Color.parseColor(Palette.brand))
                        }
                        addView(cover,FrameLayout.LayoutParams(px(47),px(47),Gravity.CENTER))
                    }
                    put(ring,width=px(56),height=px(56))
                }
                put(text(name,if (forBrief) 12 else 14,
                    if (forBrief) { if (selected) blue else ink } else if (selected) white else "#BBD8FF",selected).apply {
                    limit()
                    gravity = Gravity.CENTER
                    minHeight = px(if (forBrief) 24 else 44)
                })
                if (!forBrief) put(View(host).apply {
                    if (selected) background = host.rounded("#81DEFF",2)
                },width=px(45),height=px(3))
                click {
                    if (forBrief) go(Page(s?.id,true),true)
                    else if (s != null) detail(s,true)
                }
            }
            bar.put(tab,width=px(if (forBrief) 70 else 90))
            if (selected) focus = tab
        }
        if (forBrief) add(null)
        spaces.forEach { add(it) }
        return HorizontalScrollView(host).apply {
            isHorizontalScrollBarEnabled = false
            isFillViewport = true
            addView(bar,FrameLayout.LayoutParams(WRAP_CONTENT,WRAP_CONTENT))
            post { focus?.let { scrollTo(it.left - (width-it.width)/2,0) } }
        }
    }

    private fun detailPage(top: LinearLayout, shelf: LinearLayout, space: MySpace, brief: Briefing) {
        top.background = SpaceCover(host,space.cover,0,horizon=true)
        if (spaces.size > 1) top.put(selectors(space,false))
        top.addView(line().apply {
            clipChildren = false
            clipToPadding = false
            setPadding(px(22),px(12),px(16),px(18))
            put(stack().apply {
                put(text("내 공간",13,"#A3D3FF",true))
                put(text(space.name,24,white,true).apply { limit(3) },top=6)
                put(text(space.status,14,"#DFEFFF"),top=9)
            },1f)
            put(orb,width=px(120),height=px(120))
        },LinearLayout.LayoutParams(MATCH_PARENT,WRAP_CONTENT,1f))
        top.put(Space(host),height=px(92))
        shelf.put(line().apply {
            put(text("할 일   ${space.completed} / ${space.tasks.size}",17,ink,true),1f)
            put(action("공간 편집",R.drawable.ic_sanz_write) { editSpace(space) },width=WRAP_CONTENT)
        })
        if (space.tasks.isNotEmpty()) {
            shelf.put(ProgressBar(host,null,android.R.attr.progressBarStyleHorizontal).apply {
                max = space.tasks.size
                progress = space.completed
                progressTintList = android.content.res.ColorStateList.valueOf(Color.parseColor(Palette.brand))
            },height=px(7))
        }
        val group = stack(10).apply { background = host.rounded("#F7FFFFFF",20) }
        space.tasks.forEachIndexed { i,t ->
            if (i > 0) group.divider()
            group.put(line().apply {
                val check = CheckBox(host).apply {
                    isChecked = t.done
                    minHeight = px(52)
                    gravity = Gravity.CENTER_VERTICAL
                    text = t.title
                    textSize = 15f
                    setTextColor(Color.parseColor(if (t.done) muted else ink))
                    if (t.done) paintFlags = paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
                    setPadding(px(6),px(10),0,px(10))
                    setOnClickListener { if (!change(space.toggle(i))) isChecked = t.done }
                }
                put(check,1f)
                put(text(if (t.date == null) "" else t.whenLabel(brief.today),12,
                    if (t.overdue(brief.now)) "#AA3542" else muted).apply {
                    minHeight = px(48)
                    minWidth = px(48)
                    maxWidth = px(105)
                    gravity = Gravity.CENTER
                    contentDescription = "${t.title} 편집" + if (t.date == null) "" else ", $text"
                    compoundDrawablePadding = px(4)
                    setCompoundDrawablesRelative(null,null,host.symbol(R.drawable.ic_sanz_write,muted,16),null)
                    click { editTask(space,i) }
                },gap=4,width=WRAP_CONTENT)
            })
        }
        if (space.tasks.isNotEmpty()) group.divider()
        group.put(action("할 일 추가",R.drawable.ic_sanz_plus) { editTask(space) }.apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(px(10),0,0,0)
        })
        shelf.put(group,top=10)
        shelf.put(text("✦  공간 브리핑   ·   " + (brief.next?.let { brief.headline } ?: space.status),14,blue,true).apply {
            minHeight = px(50)
            gravity = Gravity.CENTER_VERTICAL
            limit(2)
            setCompoundDrawablesRelative(null,null,host.symbol(R.drawable.ic_sanz_next,blue,16),null)
            click { go(Page(space.id,true)) }
        },top=4)
    }

    private fun briefing(top: LinearLayout, shelf: LinearLayout, space: MySpace?, brief: Briefing) {
        top.gravity = Gravity.CENTER
        top.put(orb,width=px(132),height=px(132))
        top.put(text(brief.headline,21,white,true).apply { gravity = Gravity.CENTER; limit(2) },top=16)
        top.put(text(brief.summary,14,"#DFEFFF").apply {
            gravity = Gravity.CENTER
            setPadding(px(14),0,px(14),px(22))
        },top=8)
        shelf.put(line().apply {
            put(text("내 공간",17,ink,true),1f)
            put(action("새 공간",R.drawable.ic_sanz_plus) { editSpace() },width=WRAP_CONTENT)
        })
        if (spaces.isNotEmpty()) shelf.put(selectors(space,true),top=4)
        val card = stack(14).apply { background = host.rounded("#F7FFFFFF",20) }
        val rows = if (space == null) brief.pending.take(3) else brief.pending + brief.items.filter { it.task.done }
        card.put(line().apply {
            val title = when {
                space != null -> space.name
                brief.items.isEmpty() -> "오늘의 브리핑"
                rows.isEmpty() -> "모두 완료"
                else -> "먼저 챙길 일"
            }
            put(text(title,16,ink,true).apply { limit(2); minHeight = px(48); gravity = Gravity.CENTER_VERTICAL },1f)
            if (spaces.isNotEmpty()) put(action(if (space == null) "공간 목록" else "공간 열기",R.drawable.ic_sanz_apps) {
                if (space == null) listSpaces() else detail(space)
            },width=WRAP_CONTENT)
        })
        if (rows.isEmpty()) {
            card.divider()
            card.put(text(when {
                spaces.isEmpty() -> "내가 만든 공간의 할 일만 기한순으로 정리해요."
                brief.items.isEmpty() -> "할 일을 추가하면 남은 일과 기한을 확인할 수 있어요."
                else -> "공간별로 완료한 일을 확인할 수 있어요."
            },14,muted).apply { setPadding(0,px(14),0,px(16)) })
            if (brief.items.isEmpty() && spaces.isNotEmpty()) card.put(action("할 일 추가",R.drawable.ic_sanz_plus) {
                if (space != null || spaces.size == 1) editTask(space ?: spaces.first()) else listSpaces()
            })
        }
        rows.forEach { item ->
            val t = item.task
            card.divider()
            card.put(line().apply {
                minimumHeight = px(52)
                setPadding(0,px(8),0,px(8))
                val late = t.overdue(brief.now)
                val date = if (t.done) "완료" else t.whenLabel(brief.today)
                put(text(if (late) "기한 지남\n$date" else date,12,if (late) "#AA3542" else muted),width=px(70))
                put(text(t.title,14,if (t.done) muted else ink,true).apply {
                    if (t.done) paintFlags = paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
                    limit(3)
                },1f,gap=4)
                put(text(if (space == null) item.space.name else "",12,blue).apply {
                    maxWidth = px(82)
                    limit(2)
                    setCompoundDrawablesRelative(null,null,host.symbol(R.drawable.ic_sanz_next,blue,14),null)
                },gap=6,width=WRAP_CONTENT)
                click { detail(item.space) }
            })
        }
        shelf.put(card,top=12)
    }
}
