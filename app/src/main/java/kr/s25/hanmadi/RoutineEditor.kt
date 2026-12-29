package kr.s25.hanmadi

import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class RoutineEditor(private val host:Activity, initial:String, private val apps: AppCatalog, private val review:(String)->Unit) {
    private val draft=RoutineDraft(initial, apps)
    private val ui=Panel(host)
    private val sheet=Dialog(host,R.style.AppTheme)
    private lateinit var rows:LinearLayout
    private lateinit var note:TextView
    private lateinit var count:TextView
    private lateinit var test:Button
    private lateinit var add:Button

    fun show():Unit=with(ui) {
        body.put(text("원하는 순서로 작업을 담으세요. 검토 후에 저장하거나 실행할 수 있어요."),8)
        count=text("",15,dark,true)
        body.put(count,20)
        rows=stack()
        body.put(rows)
        add=button("＋  단계 추가",mint){choose()}
        body.put(add,10)
        note=text("",14)
        body.put(note,12)
        test=button("루틴 검토",Palette.brand,white) {
            draft.command?.let { command ->
                sheet.dismiss()
                review(command)
            }
        }

        body.put(text("편집한 루틴은 새 항목으로 저장할 수 있어요. 기존 루틴은 그대로 남아요.",13),12)
        refresh()
        val footer=stack().apply {
            setBackgroundColor(android.graphics.Color.parseColor(Palette.ice))
            setPadding(dp(18),dp(10),dp(18),dp(16))
            put(test)
        }
        sheet.setContentView(page("루틴 만들기","닫기",footer) { sheet.dismiss() })
        sheet.show()
    }

    private fun refresh():Unit=with(ui) {
        val list=draft.steps
        count.text=host.getString(R.string.step_count,list.size)
        rows.removeAllViews()
        list.forEachIndexed {i,goal ->
            rows.put(stack(true).apply {
                put(text("${i+1}    ${goal.title}",17,Palette.ink,true))
                put(row().apply {
                    fun control(line:String,can:Boolean,change:()->Boolean) {
                        val b=button(line,if(line=="빼기") "#F9E9E6" else Palette.ice,if(line=="빼기") "#8A342B" else dark) {
                            if(change()) refresh() else note.text="순서를 바꿀 수 없어요."
                        }
                        b.contentDescription="${i+1}단계 $line"
                        b.isEnabled=can
                        b.alpha=if(can) 1f else 0.4f
                        put(b,weight=1f,gap=if(childCount>0) 7 else 0)
                    }
                    control("위로",i>0) { draft.move(i,-1) }
                    control("아래로",i<list.lastIndex) { draft.move(i,1) }
                    control("빼기",true) { draft.remove(i) }
                },7)
            },9)
        }
        add.isEnabled=list.size<5
        add.alpha=if(add.isEnabled) 1f else 0.45f
        test.isEnabled=draft.command!=null
        test.alpha=if(test.isEnabled) 1f else 0.45f
        note.text=when {
            list.isEmpty() -> "단계 추가를 눌러 시계, 계산기, 설정 등에서 골라 보세요."
            draft.command==null -> "단계를 줄여 주세요. 명령은 96자까지 사용할 수 있어요."
            else -> draft.command
        }
    }

    private fun choose() {
        val kinds=arrayOf("시계 탭","계산기","설정 열기","설치된 앱 열기","디스플레이 스크롤","도시 연습장","직접 입력","기본 앱 열기")
        AlertDialog.Builder(host).setTitle("추가할 작업").setItems(kinds) { _,which->
            when(which) {
                0 -> pick(TabName.entries.map(Goal::Tab))
                1 -> custom("계산기에서 12 더하기 7 계산해 줘")
                2 -> pick(Destination.entries.filter { it.settings }.map(Goal::Open))
                7 -> pick(Destination.entries.filterNot { it.settings }.map(Goal::Open))
                4 -> pick(listOf(Goal.Scroll(1),Goal.Scroll(2)))
                5 -> pick(Routes.cities.map(Goal::Find))
                3 -> AppPicker.show(host, apps) { app ->
                    val line = RoutineDraft.sentence(Goal.Open(app))
                    val target = (RoutineDraft.goals(line, apps).singleOrNull() as? Goal.Open)?.target
                    if (target == app || (target == Destination.CALCULATOR &&
                        Launchers.calculator(host).component?.packageName == app.pkg)) append(line)
                    else note.text = "이 이름으로 앱을 구분할 수 없어요. 홈의 ‘전체 보기’에서 직접 선택하세요."
                }
                else -> custom("")
            }
        }.setNegativeButton("취소",null).show()
    }
    private fun pick(goals:List<Goal>) {
        val labels=goals.map { if(it is Goal.Scroll) "아래로 ${it.times}번" else it.title }.toTypedArray()
        AlertDialog.Builder(host).setTitle("단계 선택").setItems(labels) { _,i ->
            append(RoutineDraft.sentence(goals[i]))
        }.setNegativeButton("취소",null).show()
    }
    private fun custom(example:String) {
        val field=ui.entry("한 단계만 입력하세요",Planner.MAX_INPUT).apply {
            setText(example)
            setSelection(length())
        }
        val dialog=AlertDialog.Builder(host).setTitle("한 단계 입력")
            .setView(field).setNegativeButton("취소",null).setPositiveButton("추가",null).show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            if(append(field.text.toString().trim())) dialog.dismiss()
            else field.error=note.text
        }
    }
    private fun append(command:String):Boolean {
        if(!draft.append(command)) {
            note.setText(R.string.invalid_step)
            return false
        }
        refresh()
        return true
    }
}
