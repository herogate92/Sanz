package kr.s25.hanmadi

import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.view.WindowManager

class RoutineLibrary(
    private val host: Activity,
    private val book: RoutineBook,
    private val automatic: Boolean,
    private val review: (String, Boolean) -> Unit,
    private val change: (List<String>, String) -> Unit
) {
    private val panel = Panel(host)
    private val sheet = Dialog(host, R.style.AppTheme)
    fun show() = with(panel) {
        body.put(text(if (automatic) "‘아침 준비 루틴’처럼 부르거나 실행을 누르면 저장한 순서대로 바로 시작해요."
            else "이름을 붙이면 ‘아침 준비 루틴’처럼 말해서 불러올 수 있어요. 실행 전에 내용을 확인해요.", 14), 10)
        for (command in book.commands) {
            val label = book.name(command)
            body.put(stack(true).apply {
                put(text(label ?: "이름 없는 루틴", 17, dark, true))
                put(text(command, 15, Palette.ink), 6)
                put(row().apply {
                    put(button(if (automatic) "실행" else "검토", Palette.brand, white) {
                        val focused=sheet.window?.decorView?.hasWindowFocus()==true
                        sheet.dismiss()
                        review(command,focused)
                    }.apply { filterTouchesWhenObscured=true }, weight = 1f)
                    put(button(if (label == null) "이름 짓기" else "이름 변경") {
                        rename(command)
                    }, weight = 1.3f, gap = 6)
                    put(button("삭제", "#FCEAE5", "#91302C") {
                        AlertDialog.Builder(host).setTitle("저장한 루틴을 지울까요?")
                            .setMessage(command).setNegativeButton("취소", null)
                            .setPositiveButton("삭제") { _, _ ->
                                book.forget(command)
                                change(book.commands - command, book.encode())
                                sheet.dismiss()
                            }.show()
                    }, weight = 0.85f, gap = 6)
                }, 12)
            }, 12)
        }
        sheet.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        sheet.setContentView(page("내 루틴   ${book.commands.size}/${Routines.LIMIT}","닫기") { sheet.dismiss() })
        sheet.show()
    }
    private fun rename(command: String) {
        val old = book.name(command)
        val field = panel.entry("예) 아침 준비", 16).apply {
            setText(old.orEmpty())
            setSelection(length())
        }
        val builder = AlertDialog.Builder(host).setTitle("루틴 이름")
            .setMessage("16자 이내로 입력하세요. 개인 정보는 넣지 마세요.")
            .setView(field).setNegativeButton("취소", null).setPositiveButton("저장", null)
        if (old != null) builder.setNeutralButton("이름 지우기") { _, _ ->
            book.forget(command)
            change(book.commands, book.encode())
            sheet.dismiss()
        }
        val dialog = builder.create()
        dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        dialog.show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val error = book.rename(command, field.text.toString())
            if (error != null) field.error = error else {
                change(book.commands, book.encode())
                dialog.dismiss()
                sheet.dismiss()
            }
        }
    }
}
