package kr.s25.hanmadi

import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.graphics.Color
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.*
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.*
import java.time.LocalDate
import java.time.LocalTime

internal class SpaceEditor(private val host: Activity) {
    private fun column() = LinearLayout(host).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(host.px(21),host.px(6),host.px(21),0)
        importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS
    }

    private fun field(label: String, value: String, length: Int, lines: Int = 1) = EditText(host).apply {
        hint = label
        contentDescription = label
        setText(value)
        setSelection(value.length)
        textSize = 16f
        setTextColor(Color.parseColor(Palette.ink))
        setHintTextColor(Color.parseColor(Palette.muted))
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or
            if (lines > 1) InputType.TYPE_TEXT_FLAG_MULTI_LINE else 0
        imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        maxLines = lines
        minHeight = host.px(50)
        filters = arrayOf(InputFilter.LengthFilter(length))
        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        isSaveEnabled = false
    }
    private fun note(line: String) = TextView(host).apply {
        text = line
        textSize = 14f
        setPadding(0,host.px(12),0,host.px(6))
        setTextColor(Color.parseColor(Palette.muted))
    }
    private fun dialog(title: String, body: View, remove: (() -> Unit)?, save: () -> Boolean) {
        val d = AlertDialog.Builder(host).setTitle(title).setView(ScrollView(host).apply { addView(body) })
            .setNegativeButton("취소", null).setPositiveButton("저장",null)
            .apply { if (remove != null) setNeutralButton("삭제",null) }.create()
        d.setOnShowListener {
            d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { if (save()) d.dismiss() }
            if (remove != null) d.getButton(AlertDialog.BUTTON_NEUTRAL).apply {
                setTextColor(Color.parseColor("#A5333C"))
                setOnClickListener {
                    AlertDialog.Builder(host).setTitle(if (title == "공간 편집") "공간과 안에 있는 할 일을 삭제할까요?" else "이 할 일을 삭제할까요?")
                        .setMessage("삭제한 내용은 복구할 수 없어요.").setNegativeButton("취소",null)
                        .setPositiveButton("삭제") { _, _ -> d.dismiss(); remove() }.show()
                }
            }
        }
        d.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        d.show()
    }

    fun space(all: List<MySpace>, old: MySpace?, draft: String, save: (MySpace) -> Boolean, delete: (() -> Unit)?) {
        val body = column()
        val name = field("공간 이름", old?.name ?: draft, MySpace.NAME_LIMIT)
        body.addView(name)
        body.addView(note("표지 선택"))
        var cover = old?.cover ?: (0 until MySpace.COVERS).firstOrNull { n -> all.none { it.cover == n } } ?: 0
        val tiles = mutableListOf<TextView>()
        fun choose(n: Int) {
            cover = n
            tiles.forEachIndexed { i, tile ->
                tile.isSelected = n == i
                tile.foreground = if (tile.isSelected) host.rounded("#00000000",14).apply {
                    setStroke(host.px(3),Color.parseColor(Palette.brand))
                } else null
            }
        }
        for (row in 0..1) {
            val strip = LinearLayout(host)
            for (i in row*3 until row*3+3) {
                val tile = TextView(host).apply {
                    text = SpaceCover.names[i]
                    textSize = 12f
                    gravity = Gravity.BOTTOM or Gravity.START
                    setPadding(host.px(8),0,0,host.px(9))
                    setTextColor(Color.parseColor(Palette.ink))
                    background = SpaceCover(host,i,14)
                    isFocusable = true
                    setOnClickListener { choose(i) }
                }
                tiles.add(tile)
                strip.addView(tile,LinearLayout.LayoutParams(0,host.px(64),1f).apply { setMargins(3,5,3,5) })
            }
            body.addView(strip)
        }
        choose(cover)
        val tasks = field("한 줄에 하나씩 입력", "", (SpaceTask.TITLE_LIMIT+1)*MySpace.TASK_LIMIT, 4)
        if (old == null) {
            body.addView(note("할 일  ·  선택 사항"))
            body.addView(tasks)
        }
        dialog(if (old == null) "새 공간" else "공간 편집",body,delete) {
            val title = name.text.toString().trim()
            val lines = tasks.text.lines().map(String::trim).filter(String::isNotEmpty)
            when {
                title.isEmpty() -> { name.error = "공간 이름을 입력하세요."; false }
                all.any { it.id != old?.id && MySpace.key(it.name) == MySpace.key(title) } -> {
                    name.error = "같은 이름의 공간이 있어요."; false
                }
                lines.size > MySpace.TASK_LIMIT || lines.any { it.length > SpaceTask.TITLE_LIMIT } -> {
                    tasks.error = "할 일은 50개까지, 각각 80자까지 담을 수 있어요."; false
                }
                else -> save(old?.copy(name=title, cover=cover) ?: MySpace(title,cover,lines.map { SpaceTask(it) }))
            }
        }
    }

    fun task(old: SpaceTask?, draft: String, save: (SpaceTask) -> Boolean, delete: (() -> Unit)?) {
        val body = column()
        val title = field("할 일", old?.title ?: draft, SpaceTask.TITLE_LIMIT)
        body.addView(title)
        body.addView(note("브리핑에 표시할 기한  ·  선택 사항"))
        var date = old?.date
        var time = old?.time
        fun option() = Button(host, null, 0).apply {
            minHeight = host.px(48)
            setTextColor(Color.parseColor(Palette.link))
            textSize = 15f
            background = host.rounded(Palette.ice,14)
        }
        val day = option()
        val hour = option()
        val clear = option().apply { text = "기한 지우기"; background = null }
        fun update() {
            day.text = date?.toString() ?: "날짜 선택"
            hour.text = time?.toString() ?: "시간 선택"
            clear.visibility = if (date == null) View.GONE else View.VISIBLE
        }
        day.setOnClickListener {
            val start = date ?: LocalDate.now()
            DatePickerDialog(host,{ _,y,m,d -> date = LocalDate.of(y,m+1,d); update() },
                start.year,start.monthValue-1,start.dayOfMonth).show()
        }
        hour.setOnClickListener {
            val start = time ?: LocalTime.now()
            TimePickerDialog(host,{ _,h,m ->
                time = LocalTime.of(h,m)
                if (date == null) date = LocalDate.now()
                update()
            },start.hour,start.minute,true).show()
        }
        clear.setOnClickListener { date = null; time = null; update() }
        update()
        body.addView(LinearLayout(host).apply {
            addView(day,LinearLayout.LayoutParams(0,WRAP_CONTENT,1.2f))
            addView(hour,LinearLayout.LayoutParams(0,WRAP_CONTENT,1f).apply { marginStart = host.px(6) })
        })
        body.addView(clear)
        dialog(if (old == null) "할 일 추가" else "할 일 편집",body,delete) {
            val text = title.text.toString().trim()
            if (text.isBlank()) { title.error = "할 일을 입력하세요."; false }
            else save(SpaceTask(text,date,time,old?.done ?: false))
        }
    }
}
