package kr.s25.hanmadi.pc

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.*
import kr.s25.hanmadi.LocalModel
import kr.s25.hanmadi.R
import kr.s25.hanmadi.Palette
import kr.s25.hanmadi.px
import kr.s25.hanmadi.rounded
import java.io.File
import java.util.concurrent.Executors

/** An invitation is valid for one attempt. Every proposal requires an explicit, local review. */
class PcActivity:Activity() {
    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private lateinit var body:LinearLayout
    private lateinit var status:TextView
    private lateinit var topAction:Button
    private lateinit var picker:Button
    private lateinit var password:EditText
    private lateinit var preview:DesktopPreview
    private lateinit var field:EditText
    private lateinit var ask:Button
    private lateinit var hint:TextView
    private var pending:Invitation?=null
    private var session:PcLink?=null
    private var job:LocalModel.Job?=null
    private var dialog:AlertDialog?=null
    private var busy=false
    private var digits=false
    private var automatic=false
    private lateinit var clearMarks:Button
    private var generation=0
    private fun text(value:String,size:Int=15,fg:String=Palette.ink,bold:Boolean=false) =
        TextView(this).apply {
            text=value;textSize=size.toFloat();setTextColor(Color.parseColor(fg))
            if(bold)setTypeface(typeface,Typeface.BOLD)
            setLineSpacing(px(3).toFloat(),1f)
        }
    private fun column()=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
    private fun LinearLayout.put(v:View,margin:Int=12,height:Int=-2) {
        addView(v,LinearLayout.LayoutParams(-1,height).apply { topMargin=px(margin) })
    }
    private fun button(value:String,primary:Boolean=false,action:()->Unit)=Button(this).apply {
        text=value;isAllCaps=false;textSize=15f
        setTextColor(Color.parseColor(if(primary)Palette.white else Palette.link))
        background=rounded(if(primary)Palette.brand else Palette.ice,14)
        minHeight=px(48)
        setOnClickListener { action() }
    }
    private fun entry(title:String)=EditText(this).apply {
        hint=title;setTextColor(Color.parseColor(Palette.ink))
        setHintTextColor(Color.parseColor(Palette.muted))
        setSingleLine();textSize=16f
        setPadding(px(14),px(12),px(14),px(12))
        background=rounded(Palette.white,13,"#BED1EC")
        isSaveEnabled=false
        importantForAutofill=View.IMPORTANT_FOR_AUTOFILL_NO
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        window.statusBarColor=Color.parseColor(Palette.midnight)
        window.navigationBarColor=Color.parseColor(Palette.midnight)
        val root=column().apply {
            setBackgroundColor(Color.parseColor(Palette.midnight))
            setPadding(px(16),px(12),px(16),px(12))
        }
        val top=LinearLayout(this).apply { gravity=Gravity.CENTER_VERTICAL }
        top.addView(text("SANZ    /    PC",19,Palette.white,true),LinearLayout.LayoutParams(0,-2,1f))
        topAction=button("닫기"){finish()}
        top.addView(topAction)
        root.put(top,0)
        status=text("",14,Palette.sky)
        root.put(status,10)
        body=column().apply {
            background=rounded("#F6F9FF",22)
            setPadding(px(16),px(8),px(16),px(20))
        }
        val scroll=ScrollView(this).apply { addView(body) }
        root.addView(scroll,LinearLayout.LayoutParams(-1,0,1f).apply { topMargin=px(14) })
        setContentView(root)
        setup()
    }
    private fun setup(reason:String="같은 네트워크에 있는 Windows PC에 연결합니다.") {
        body.removeAllViews()
        status.text=reason
        topAction.text="닫기"
        body.put(text("Windows 원격 지원",22,Palette.ink,true))
        body.put(text("내 PC에서 만든 .sanzpc 초대 파일과 별도로 받은 암호를 준비하세요. 연결하면 PC의 모든 모니터가 휴대폰에 표시됩니다.",15,Palette.muted))
        if (!File(noBackupFilesDir,LocalModel.FILE).isFile) {
            body.put(text("먼저 홈 설정에서 Gemma 모델 파일을 가져오세요.",16,Palette.link,true))
            body.put(button("홈으로 돌아가기",true){finish()})
            return
        }
        picker=button("1    초대 파일 선택") {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply{
                addCategory(Intent.CATEGORY_OPENABLE);type="*/*"
            },71)
        }
        body.put(picker,22)
        password=entry("2    초대 암호").apply {
            inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            filters=arrayOf(InputFilter.LengthFilter(64))
        }
        body.put(password)
        body.put(button("PC에 연결 요청",true){connect()})
        body.put(text("PC에서 SANZ-Gemma의 연결과 제어를 허용하세요. 관리자 권한은 필요하지 않습니다. 앱을 벗어나거나 5분이 지나면 연결을 종료합니다.",14,Palette.muted),18)
        body.put(text("화면 이미지는 기기에서 처리합니다. 계좌·비밀번호·인증 화면과 개인 대화는 미리 닫으세요.",14,Palette.muted))
    }
    @Deprecated("Activity result API for platform Activity")
    override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?) {
        super.onActivityResult(requestCode,resultCode,data)
        val uri=data?.data?:return
        if(requestCode!=71 || resultCode!=RESULT_OK || uri.scheme!="content")return
        pending?.data?.fill(0);pending=null;password.text.clear()
        picker.isEnabled=false
        status.text="초대 파일 확인 중"
        io.execute {
            val result=runCatching {
                checkNotNull(contentResolver.openInputStream(uri)).use { input ->
                    val buffer=ByteArray(100001)
                    var size=0
                    while(size<buffer.size){
                        val n=input.read(buffer,size,buffer.size-size)
                        if(n<0)break
                        check(n>0)
                        size+=n
                    }
                    Invitation.parse(buffer.copyOf(size))
                }
            }.getOrNull()
            main.post {
                if(isDestroyed || isFinishing)return@post
                pending=result
                picker.isEnabled=true
                picker.text=result?.let { "PC  ·  "+it.ip+"     변경" }?:"초대 파일 다시 선택"
                status.text=result?.let { "초대 확인  ·  지문 "+it.pin.take(12)+"…" }?:"올바른 .sanzpc 초대 파일을 선택하세요."
            }
        }
    }
    private fun connect() {
        val invitation=pending?:run{status.setText(R.string.pc_choose_invitation);return}
        val pass=password.text.toString()
        if(!pass.matches(Regex("[a-zA-Z0-9]{6,64}"))){status.text="초대 암호를 확인하세요.";return}
        val revision=++generation
        val pc=PcLink(applicationContext) { msg -> main.post {
            if(generation==revision && !isFinishing) {
                status.text=msg
                if(session?.failure!=null)stop(msg)
            }
        } }
        runCatching { pc.start(invitation,pass) }.onFailure {status.text="이전 연결 종료 후 다시 시도하세요.";return}
        password.text.clear()
        pending=null;session=pc
        topAction.text="연결 종료"
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        controls()
        refresh(pc,revision)
    }
    private fun controls(){
        body.removeAllViews()
        preview=DesktopPreview(this)
        body.put(preview,8,(resources.displayMetrics.heightPixels*.36).toInt())
        body.put(button("자동  ·  메모장에 한글 쓰기"){noteMode()})
        val modes=LinearLayout(this)
        val click=button("버튼 클릭"){mode(false)}
        val type=button("숫자 입력"){mode(true)}
        modes.addView(click,LinearLayout.LayoutParams(0,-2,1f))
        modes.addView(type,LinearLayout.LayoutParams(0,-2,1f).apply { leftMargin=px(10) })
        body.put(modes)
        hint=text("",14,Palette.muted)
        body.put(hint)
        field=entry("")
        body.put(field)
        ask=button("Gemma로 확인",true){if(automatic)reviewNote() else propose()}
        body.put(ask)
        clearMarks=button("표시 지우기"){if(!busy)preview.marks=emptyList()}
        body.put(clearMarks)
        preview.onPick={ x,y ->
            val d=preview.desk
            if(!automatic && !busy && d!=null) {
                val w=if(digits)375 else 250
                val h=116
                val b=Box(x-w/2,y-h/2,w,h)
                when{
                    !b.inside(d.width,d.height) -> status.text="화면 가장자리에서 조금 안쪽을 눌러 주세요."
                    digits -> preview.marks=listOf(b)
                    preview.marks.size>=4 -> status.text="최대 네 곳까지 선택할 수 있어요."
                    preview.marks.any{ kotlin.math.abs(it.x-b.x)<10 && kotlin.math.abs(it.y-b.y)<10 } -> status.text="이미 선택한 위치예요."
                    else -> preview.marks=preview.marks+b
                }
            }
        }
        noteMode()
    }
    private fun noteMode(){
        if(busy || automatic && field.tag=="note")return
        automatic=true
        field.tag="note"
        preview.marks=emptyList()
        clearMarks.visibility=View.GONE
        field.inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        field.filters=arrayOf(InputFilter.LengthFilter(80))
        field.hint="새 문서에 입력할 한글 문장"
        field.setText(NotePolicy.EXAMPLE)
        ask.setText(R.string.pc_note_review)
        hint.setText(R.string.pc_note_instruction)
    }
    private fun reviewNote(){
        val pc=session?:return
        val line=field.text.toString().trim()
        if(busy)return
        if(pc.screen==null){status.setText(R.string.pc_wait_frame);return}
        if(!NotePolicy.valid(line)){
            status.text="한글이 들어간 한 문장을 사용하세요. 영문, 숫자, 공백과 . , ! ? ( ) - 를 함께 쓸 수 있어요."
            return
        }
        val id=generation
        dialog=AlertDialog.Builder(this).setTitle("메모장 자동 입력")
            .setMessage("“"+line+"”\n\n시작 메뉴에서 notepad.exe를 검색하고 메모장을 열어 새 문서에 입력합니다. 저장하지 않습니다.\n\n실행 중에는 PC를 조작하지 마세요. 창을 잘못 인식하면 다른 곳에 입력될 수 있습니다. 중단하려면 연결 종료를 누르세요.")
            .setNegativeButton("취소",null)
            .setPositiveButton("한 번 실행"){_,_->
                if(generation!=id || isFinishing || busy)return@setPositiveButton
                val task=LocalModel.Job()
                job=task;busy=true;ask.isEnabled=false;field.isEnabled=false
                val runner=NoteTask(applicationContext,pc,task,{ msg ->
                    main.post { if(generation==id && !isFinishing)status.text=msg }
                })
                LocalModel.worker.execute {
                    val result=runCatching { runner.run(line) }
                    main.post {
                        if(generation!=id || isFinishing)return@post
                        val error=result.exceptionOrNull()
                        finishAction(when(error){
                            null -> "첫 줄의 변화를 확인했어요. 메모장에서 문장을 확인하세요."
                            is IllegalStateException -> error.message?:"작업을 중단했어요."
                            else -> "화면을 확인할 수 없어 중단했어요."
                        })
                    }
                }
            }.show()
    }
    private fun mode(numeric:Boolean){
        if(busy)return
        automatic=false
        field.tag=null
        clearMarks.visibility=View.VISIBLE
        ask.setText(R.string.pc_ask)
        digits=numeric
        preview.marks=emptyList()
        field.text.clear()
        field.inputType=if(digits)InputType.TYPE_CLASS_NUMBER else InputType.TYPE_CLASS_TEXT
        field.filters=arrayOf(InputFilter.LengthFilter(if(digits)1 else 40))
        field.hint=if(digits)"숫자 자릿수 (1~8)" else "누를 버튼의 이름"
        if(digits)field.setText("4")
        hint.text=if(digits)"원본 숫자의 가운데를 표시하세요. PC에서 입력 칸을 선택한 뒤 결과를 확인하세요. 인증번호에는 사용하지 마세요."
            else "PC 화면에서 후보 버튼 2~4개의 중심을 표시하세요. Gemma가 이름과 맞는 버튼을 고릅니다."
    }
    private fun refresh(pc:PcLink,id:Int) {
        if(id!=generation || isFinishing)return
        io.execute {
            val capture=if(pc.screen!=null)runCatching { pc.preview() }.getOrNull() else null
            main.post {
                if(id!=generation || isFinishing){capture?.second?.recycle();return@post}
                if(capture!=null){
                    val d=capture.first
                    if(preview.desk?.let{it.width!=d.width || it.height!=d.height}!=false){
                        preview.marks=emptyList()
                        status.text=getString(R.string.pc_resolution,d.width,d.height)
                    }
                    preview.show(d,capture.second)
                }
                main.postDelayed({refresh(pc,id)},500)
            }
        }
    }
    private fun propose(){
        val pc=session?:return
        val id=generation
        val boxes=preview.marks.toList()
        val goal=field.text.toString().trim()
        val numeric=digits
        if(busy || pc.screen==null)return
        if(numeric && (boxes.size!=1 || goal.toIntOrNull() !in 1..8) ||
            !numeric && (boxes.size !in 2..4 || goal.isBlank())){
            status.text="표시한 영역과 입력 내용을 확인하세요.";return
        }
        val task=LocalModel.Job()
        job=task;busy=true;ask.isEnabled=false;field.isEnabled=false
        status.setText(R.string.pc_evaluating)
        val app=applicationContext
        LocalModel.worker.execute {
            val result=runCatching {
                val frame=pc.capture(boxes)
                val agent=PcAgent(app)
                if(numeric)agent.readDigits(frame,goal.toInt(),task)else agent.choose(frame,goal,task)
            }.getOrNull()
            main.post {
                if(generation!=id || isFinishing)return@post
                if(result==null){finishAction("결과가 불확실해 입력을 중단했어요.");return@post}
                review(pc,id,result)
            }
        }
    }
    private fun review(pc:PcLink,id:Int,plan:Proposal) {
        val click=plan.action as? Operation.Click
        val message=when(val action=plan.action){
            is Operation.Click -> "표시한 "+(action.index+1)+"번 영역의 가운데를 한 번 클릭할까요?"
            is Operation.Digits -> "PC에서 현재 포커스된 곳에 "+action.value+"을 입력할까요? 입력 칸을 직접 확인하세요. Enter는 누르지 않습니다."
        }
        val image=ImageView(this).apply{
            setImageBitmap(plan.frame.patches[click?.index?:0].bitmap())
            adjustViewBounds=true;setPadding(px(20),px(8),px(20),px(8))
        }
        status.text="선택 결과를 확인하세요."
        dialog=AlertDialog.Builder(this).setTitle("Gemma의 제안").setMessage(message).setView(image)
            .setOnCancelListener { finishAction("취소했어요.") }
            .setNegativeButton("취소"){_,_->finishAction("취소했어요.")}
            .setPositiveButton(if(click==null)"숫자 입력" else "한 번 클릭"){_,_->
                if(generation!=id || isFinishing)return@setPositiveButton
                io.execute{
                    val sent=runCatching{pc.execute(plan)}.getOrDefault(false)
                    main.post {if(generation==id)finishAction(if(sent)"입력을 보냈어요. PC에서 결과를 확인하세요." else "화면 변경, 시간 초과 또는 연결 문제로 중단했어요.")}
                }
            }.show()
    }
    private fun finishAction(msg:String){
        job=null;busy=false;ask.isEnabled=true;field.isEnabled=true
        preview.marks=emptyList()
        status.text=msg
    }
    private fun stop(msg:String){
        generation++
        session?.close();session=null
        dialog?.dismiss();dialog=null
        job?.cancel();job=null;busy=false
        if(::preview.isInitialized)preview.show(null,null)
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setup(msg)
    }
    override fun onPause(){
        if(session!=null)stop("앱을 벗어나 연결을 종료했어요.")
        super.onPause()
    }
    override fun onDestroy(){
        pending?.data?.fill(0)
        generation++
        main.removeCallbacksAndMessages(null)
        io.shutdownNow()
        super.onDestroy()
    }
}
