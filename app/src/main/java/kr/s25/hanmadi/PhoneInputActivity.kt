package kr.s25.hanmadi

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.WindowManager
import android.widget.EditText
import android.widget.TextView

/** An explicit foreground microphone and text entry point that does not replace the target app. */
class PhoneInputActivity : Activity() {
    private val id by lazy { intent.getLongExtra("session",-1L) }
    private lateinit var voice: KoreanVoice
    private lateinit var input: EditText
    private lateinit var status: TextView
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val session = GuideService.phoneInput(id) ?: return finish()
        with(Panel(this)) {
            status = text("화면을 그대로 두고 이어서 요청하세요.")
            input = entry("다음 지시를 입력하세요",Planner.MAX_INPUT)
            body.put(text("${session.task.app.title} · 새 지시",18,dark,true))
            body.put(status,10)
            body.put(input,10)
            body.put(row().apply {
                put(button("말하기",mint,dark) { listen() },weight=1f)
                put(button("계속하기","#2055D9",white) {
                    val request = input.text.toString().trim()
                    if (!PhoneTools.valid(request)) input.error = "짧고 구체적으로 입력해 주세요."
                    else {
                        GuideService.phoneInput(this@PhoneInputActivity.id)?.steer(request)
                        finish()
                    }
                },weight=1f,gap=8)
            },10)
            body.put(button("작업 종료",mint,dark) {
                GuideService.phoneInput(id)?.finish("작업을 마쳤어요.")
                finish()
            },6)
            setContentView(scroll)
        }
        voice = KoreanVoice(this,{ text, message ->
            if (text != null) {
                input.setText(text)
                input.setSelection(text.length)
                status.text = "받아쓴 내용을 확인하고 계속하기를 누르세요."
            } else status.text = message
        })
        window.setLayout((resources.displayMetrics.widthPixels * .94).toInt(),-2)
    }
    private fun listen() {
        if (voice.active) { voice.stop(); status.text="듣기를 멈췄어요."; return }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO),1)
            return
        }
        status.text = "듣고 있어요."
        voice.start()
    }
    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code,permissions,results)
        if (code == 1 && results.firstOrNull() == PackageManager.PERMISSION_GRANTED) listen()
    }
    override fun onPause() {
        if (::voice.isInitialized) voice.stop()
        super.onPause()
    }
    override fun onDestroy() {
        if (isFinishing) GuideService.phoneInput(id)?.cancelInput()
        super.onDestroy()
    }
}
