package kr.s25.hanmadi

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import java.io.File

/** Non-exported. Either a local file picked by the user, or a single, time-limited companion question. */
class InquiryActivity: Activity() {
    private val id by lazy { intent.getLongExtra("inquiry",0L) }
    private val live get()=id>0L
    private var returned=false
    private lateinit var voice:KoreanVoice
    private lateinit var edit:EditText
    private lateinit var mic:Button
    private lateinit var send:Button
    private lateinit var line:TextView
    private lateinit var result:TextView
    private lateinit var time:TextView
    private lateinit var picture:ImageView
    private lateinit var ui:Panel
    private var original:Bitmap?=null
    private var encoded:ByteArray?=null
    private var job:LocalModel.Job?=null
    private val conversation = QuestionLog()
    private lateinit var history: Button
    private lateinit var records: android.widget.LinearLayout
    private var compare: Button? = null
    private val actions=mutableListOf<View>()
    private val expiry=object:Runnable {
        override fun run() {
            if(isFinishing || isDestroyed || returned) return
            val session=GuideService.inquiry(id)
            if(session==null) exit(Reply.Stop) else {
                val left=(session.deadline-android.os.SystemClock.elapsedRealtime()+999)/1000
                time.text=getString(R.string.qa_remaining,session.app.take(12),left.coerceAtLeast(0L))
                line.postDelayed(this,500L)
            }
        }
    }

    override fun onCreate(state:Bundle?) {
        super.onCreate(state)
        val session=if(live) GuideService.inquiry(id) else null
        if ((live && session==null) || (!live && intent.data?.scheme!="content")) { finish(); return }
        ui=Panel(this)
        voice=KoreanVoice(this,::heard)
        with(ui) {
            privateScreen()
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            time=text(if(live) "" else "Gemma 4 E2B  ·  선택한 이미지 한 장만 기기에서 분석",14,dark,true)
            body.put(time,8)
            if(!live) {
                picture=ImageView(this@InquiryActivity).apply {
                    adjustViewBounds=true
                    maxHeight=dp(224)
                    scaleType=ImageView.ScaleType.FIT_CENTER
                    background=bg("#D0E2FF")
                    contentDescription="선택한 이미지"
                    isSaveEnabled=false
                }
                body.put(picture,14)
            }
            result=text(session?.previous ?: "",16,Palette.ink,true).apply {
                setPadding(dp(15),dp(13),dp(15),dp(13))
                background=bg(white)
                accessibilityLiveRegion=View.ACCESSIBILITY_LIVE_REGION_POLITE
                visibility=if(text.isEmpty()) View.GONE else View.VISIBLE
            }
            body.put(result,12)
            history = button("대화 기록",white) {
                val open = records.visibility != View.VISIBLE
                records.visibility = if (open) View.VISIBLE else View.GONE
                updateHistory()
            }
            history.visibility = View.GONE
            actions.add(history)
            body.put(history,8)
            records = stack(true).apply { visibility = View.GONE }
            body.put(records,6)
            session?.history?.forEach { conversation.add(it.question, it.answer) }
            val composer=stack().apply {
                setBackgroundColor(android.graphics.Color.parseColor(Palette.ice))
                setPadding(dp(14),dp(6),dp(14),dp(12))
                if(live) put(text("같은 앱으로 돌아가 새로 확인할게요.",13,dark,true))
                edit=entry(if(live) "타이머 버튼이 어디 있어?" else "어떤 화면인지 알려 줘",80)
                edit.setOnEditorActionListener { _,_,_ -> ask(edit.text.toString()); true }
                edit.background=bg(white,24)
                put(edit,6)
                mic=button("말하기",white){listen()}
                send=button("질문하기",Palette.brand,white){ask(edit.text.toString())}
                put(row().apply { put(mic,weight=1f);put(send,weight=1.5f,gap=8) },10)
                line=text(if(live) "버튼 이름으로 위치를 물어볼 수도 있어요." else "사진을 준비하고 있어요.",13)
                put(line,9)
            }
            val examples=if(live) listOf("핵심 요약" to "현재 열린 화면의 제목과 핵심 내용을 알려 줘",
                "버튼 설명" to "이 화면에 있는 주요 버튼은 어떤 기능이야?",
                "달라진 점" to CompanionPolicy.COMPARE)
                else listOf("핵심 요약" to CompanionPolicy.SUMMARY,
                    "버튼 설명" to "주요 버튼의 기능을 알려 줘",
                    "한국어 번역" to CompanionPolicy.TRANSLATE)
            body.put(row().apply {
                examples.forEachIndexed {i,(name,q) ->
                    val action=button(name,white) { ask(q) }
                    if(live && i==2) {
                        compare = action
                        if (session?.earlier==null) action.visibility=View.GONE
                    }
                    actions.add(action)
                    put(action,weight=1f,gap=if(i>0) 6 else 0)
                }
            },10)
            if(session!=null) {
                if(session.buttons.isNotEmpty()) {
                    body.put(text("버튼 위치 표시",18,Palette.ink,true),18)
                    body.put(text("이름을 고르면 위치만 표시해요. 누르는 건 직접 해 주세요.",14),4)
                    session.buttons.chunked(3).forEach { group ->
                        body.put(row().apply {
                            group.forEachIndexed {i,name ->
                                val b=button(name) { exit(Reply.Point(name)) }
                                actions.add(b)
                                put(b,weight=1f,gap=if(i>0) 6 else 0)
                            }
                        },8)
                    }
                }
                body.put(button("동행 중지","#FCEAE5","#91302C"){exit(Reply.Stop)},18)
            } else {
                body.put(text("모델이 화면을 잘못 읽을 수 있어요. 민감한 정보가 있는 이미지는 사용하지 마세요. 닫으면 대화가 사라져요.",13),12)
            }
            setContentView(page(if(live) "화면에 질문" else "이미지 질문", if(live) "돌아가기" else "닫기", composer) { exit(Reply.Return) })
        }
        updateHistory()
        if(live) line.post(expiry) else loadFile()
    }

    private fun updateHistory(): Unit = with(ui) {
        val entries = conversation.entries
        val open = records.visibility == View.VISIBLE && entries.isNotEmpty()
        records.removeAllViews()
        history.visibility = if (entries.isEmpty()) View.GONE else View.VISIBLE
        records.visibility = if (open) View.VISIBLE else View.GONE
        history.text = if (open) "대화 기록 접기" else "대화 기록   ·   ${entries.size}개"
        if (open) {
            records.put(text("최근 6개까지 이 화면에서만 보관해요.", 13))
            entries.asReversed().forEach { turn ->
                records.put(row().apply {
                    gravity=android.view.Gravity.END
                    put(text(turn.question,15,white,true).apply {
                        background=bg(Palette.brand,18)
                        setPadding(dp(13),dp(9),dp(13),dp(9))
                    },wrap=true)
                },14)
                records.put(row().apply {
                    addView(this@InquiryActivity.orb(),android.widget.LinearLayout.LayoutParams(dp(40),dp(40)))
                    put(text("샌즈",14,Palette.ink,true),weight=1f)
                },5)
                records.put(text(turn.answer,15,Palette.ink))
            }
            records.put(button("대화 지우기", "#FCEAE5", "#91302C") {
                if (job == null && !voice.active) {
                    if (live) GuideService.forget(id)
                    conversation.clear()
                    compare?.visibility = View.GONE
                    result.text = ""
                    result.visibility = View.GONE
                    line.text = "대화를 지웠어요. 새로 질문해 주세요."
                    updateHistory()
                }
            }, 14)
        }
    }

    private fun loadFile() {
        lock()
        val uri=checkNotNull(intent.data)
        Picture.loader.execute {
            val pair=runCatching {
                val bitmap=requireNotNull(contentResolver.openInputStream(uri)).use(Picture::load)
                bitmap to Picture.compress(bitmap)
            }.getOrNull()
            runOnUiThread {
                if(isDestroyed || isFinishing) { pair?.first?.recycle(); pair?.second?.fill(0); return@runOnUiThread }
                if(pair==null) line.setText(R.string.photo_unreadable)
                else {
                    original=pair.first
                    encoded=pair.second
                    picture.setImageBitmap(pair.first)
                    line.text="아래 예시를 누르거나 질문을 입력하세요."
                }
                lock()
            }
        }
    }

    private fun lock() {
        if ((voice.active || job != null) && records.visibility == View.VISIBLE) {
            records.visibility = View.GONE
            updateHistory()
        }
        val active=voice.active
        val ready=live || encoded!=null
        val allow=ready && job==null && !active
        for (v in actions+listOf(edit,send,mic)) {
            v.isEnabled=allow || (v===mic && active) || (v===send && job!=null)
            v.alpha=if(v.isEnabled) 1f else 0.48f
        }
        mic.text=if(active) "듣기 중단" else "말하기"
        send.text=if(job!=null) "답변 중지" else "질문하기"
    }

    private fun ask(value:String) {
        if (job!=null) { cancel(); return }
        if(voice.active || isFinishing) return
        val q=value.trim()
        if (!CompanionPolicy.valid(q)) {line.text="민감한 정보 없이 짧게 질문해 주세요.";return}
        if (live) {
            val target=ButtonMap.location(q)
            exit(if(target!=null) Reply.Point(target) else Reply.Ask(q))
            return
        }
        val bytes=encoded?.copyOf() ?: return
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(edit.windowToken,0)
        edit.setText(q)
        edit.clearFocus()
        val request=LocalModel.Job()
        job=request
        lock()
        line.text="이미지를 확인하고 있어요…"
        val gpu=getSharedPreferences("options",MODE_PRIVATE).getBoolean("gpu",false)
        val prompt=conversation.picturePrompt(q)
        LocalModel.worker.execute {
            val answer=runCatching {
                LocalModel.infer(File(noBackupFilesDir,LocalModel.FILE),cacheDir,prompt,gpu,bytes,request,maxTokens=96)
            }.getOrNull()
            bytes.fill(0)
            runOnUiThread {
                if(isDestroyed || isFinishing || request!==job) return@runOnUiThread
                job=null
                lock()
                val reply=answer?.code?.let(CompanionPolicy::answer)
                if(reply==null) line.text="확인하기 어렵습니다. 질문을 다르게 해 보세요."
                else {
                    conversation.add(q, reply)
                    updateHistory()
                    result.text=getString(R.string.qa_result,q,reply)
                    result.visibility=View.VISIBLE
                    edit.setText("")
                    line.text=getString(R.string.qa_elapsed,answer.generationMs)
                    ui.scroll.scrollTo(0,0)
                }
            }
        }
    }
    private fun listen() {
        if(voice.active){voice.stop();line.text="듣기를 중단했어요.";lock();return}
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO),18)
            return
        }
        line.setText(R.string.qa_speak)
        voice.start()
        lock()
    }
    override fun onRequestPermissionsResult(code:Int,p:Array<out String>,r:IntArray) {
        super.onRequestPermissionsResult(code,p,r)
        if(code==18) line.text=if(r.firstOrNull()==PackageManager.PERMISSION_GRANTED)
            "말하기를 눌러 질문하세요." else "마이크 권한이 없어 글자로만 질문할 수 있어요."
    }
    private fun heard(words:String?,message:String) {
        if(isFinishing || isDestroyed) return
        if(words!=null && CompanionPolicy.valid(words)) {
            edit.setText(words)
            edit.setSelection(edit.length())
            line.text="받아쓴 질문을 확인하고 질문하기를 누르세요."
        } else line.text=if(words==null) message else "민감한 정보 없이 짧게 질문해 주세요."
        lock()
    }
    private fun cancel() {
        job?.cancel()
        job=null
        if(::voice.isInitialized) voice.stop()
        if(::line.isInitialized) { line.text="중단했어요. 다시 질문할 수 있어요.";lock() }
    }
    private fun exit(reply:Reply) {
        if(returned) return
        returned=true
        cancel()
        if(live) { GuideService.reply(id,reply);finishAndRemoveTask() } else finish()
    }
    @Deprecated("Dismiss the question without saving")
    override fun onBackPressed() { exit(Reply.Return) }
    override fun onPause(){
        if(job!=null || (::voice.isInitialized && voice.active)) cancel()
        super.onPause()
    }
    override fun onStop(){
        if (live && !returned && !isChangingConfigurations) exit(Reply.Stop)
        super.onStop()
    }
    override fun onDestroy(){
        conversation.clear()
        if(::line.isInitialized) line.removeCallbacks(expiry)
        cancel()
        if(::picture.isInitialized) picture.setImageDrawable(null)
        original?.recycle()
        encoded?.fill(0)
        super.onDestroy()
    }
}
