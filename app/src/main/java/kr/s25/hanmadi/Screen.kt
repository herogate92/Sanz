package kr.s25.hanmadi

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.*
import android.view.inputmethod.EditorInfo
import android.widget.*
import android.content.ComponentName
import android.view.WindowManager
import android.app.Dialog
import android.text.TextUtils
import android.view.inputmethod.InputMethodManager

/** Native views only. All controls wrap or scroll on small displays and at larger font scales. */
class Screen(private val host: Activity) {

    private val ink = Palette.ink
    private val muted = Palette.muted
    private val blue = Palette.brand
    private val link = Palette.link
    private val pale = Palette.ice
    private val white = Palette.white
    private val navy = Palette.midnight
    private val compact = host.resources.configuration.run { screenWidthDp < 360 || fontScale > 1.15f }
    private fun px(value: Int) = host.px(value)
    private fun box(color: String, radius: Int, stroke: String? = null) = host.rounded(color,radius,stroke)
    private fun label(value: String, size: Int, color: String = ink, bold: Boolean = false) = TextView(host).apply {
        text = value
        textSize = size.toFloat()
        setTextColor(Color.parseColor(color))
        if (bold) setTypeface(typeface, Typeface.BOLD)
        setLineSpacing(px(2).toFloat(), 1f)
        includeFontPadding = false
        isSaveEnabled = false
        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
    }
    private fun button(title: String, bg: String = white, fg: String = link, size: Int = 15) =
        Button(host, null, 0).apply {
            text = title
            isAllCaps = false
            setTypeface(typeface, Typeface.BOLD)
            textSize = size.toFloat()
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor(fg))
            minHeight = px(48)
            minimumHeight = px(48)
            setPadding(px(10), px(8), px(10), px(8))
            background = RippleDrawable(ColorStateList.valueOf(0x252E91C6), box(bg, 14), null)
            isClickable = true
            isFocusable = true
        }
    private fun col(padding: Int = 0, color: String? = null) = LinearLayout(host).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(px(padding), px(padding), px(padding), px(padding))
        if (color != null) background = box(color, 23)
    }
    private fun row() = LinearLayout(host).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private fun LinearLayout.put(child: View, margin: Int = 0, width: Int = MATCH_PARENT, weight: Float = 0f, gap: Int = 0) {
        addView(child, LinearLayout.LayoutParams(width, WRAP_CONTENT, weight).apply {
            topMargin = px(margin)
            marginStart = px(gap)
        })
    }


    private fun LinearLayout.grow(view: View) = addView(view,LinearLayout.LayoutParams(MATCH_PARENT,0,1f))
    private fun Button.icon(res: Int, end: Boolean = false, size:Int=19) {
        val d = host.symbol(res,white,size).apply { setTint(currentTextColor) }
        setCompoundDrawablesRelative(if (end) null else d,null,if (end) d else null,null)
        compoundDrawablePadding = px(7)
    }
    private fun circle(description:String, res:Int, fg:String=white, bg:String="#00000000") =
        ImageButton(host,null,0).apply {
            contentDescription=description
            setImageDrawable(host.symbol(res,fg,23))
            scaleType=ImageView.ScaleType.CENTER
            background=RippleDrawable(ColorStateList.valueOf(0x366185E8),box(bg,30),null)
            minimumWidth=px(48)
            minimumHeight=px(48)
        }
    private fun tool(title:String,res:Int) = button(title,white,ink).apply {
        gravity=Gravity.CENTER_VERTICAL
        setPadding(px(15),px(11),px(15),px(11))
        val icon=host.symbol(res,blue,21)
        setCompoundDrawablesRelative(icon,null,host.symbol(R.drawable.ic_sanz_next,muted,16),null)
        compoundDrawablePadding=px(12)
    }
    private fun choice(line:String)=CheckBox(host).apply {
        text=line
        textSize=15f
        setTextColor(Color.parseColor(ink))
        minimumHeight=px(48)
        isSaveEnabled=false
    }
    private fun viewport(child:View) = ScrollView(host).apply {
        isFillViewport=true
        isVerticalScrollBarEnabled=false
        addView(child,FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    }

    val command = EditText(host).apply {
        hint="메시지 입력"
        textSize=16f
        setTextColor(Color.parseColor(ink))
        setHintTextColor(Color.parseColor("#607697"))
        gravity=Gravity.CENTER_VERTICAL
        inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        setHorizontallyScrolling(false)
        maxLines=3
        minHeight=px(48)
        setPadding(px(6),px(8),px(6),px(8))
        background=null
        imeOptions=EditorInfo.IME_ACTION_SEND or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        filters=arrayOf(InputFilter.LengthFilter(Planner.MAX_INPUT))
        isSaveEnabled=false
        importantForAutofill=View.IMPORTANT_FOR_AUTOFILL_NO
        importantForContentCapture=View.IMPORTANT_FOR_CONTENT_CAPTURE_NO
    }
    val check=circle("명령 확인",R.drawable.ic_sanz_send,white,blue)
    val voice=circle("말하기",R.drawable.ic_sanz_mic,white,blue)
    val settings=circle("설정",R.drawable.ic_sanz_settings)
    val back=circle("설정 닫기",R.drawable.ic_sanz_back)
    val menu=circle("메뉴",R.drawable.ic_sanz_menu)
    val goBack=circle("뒤로",R.drawable.ic_sanz_back)
    val newChat=circle("새 대화",R.drawable.ic_sanz_write)
    private val homeKey=circle("홈",R.drawable.ic_sanz_home)
    val plus=circle("도구 더 보기",R.drawable.ic_sanz_plus,ink)
    val apps=tool("설치된 앱",R.drawable.ic_sanz_apps)
    val wave=tool("음성 파일",R.drawable.ic_sanz_mic)
    val picture=tool("이미지 질문",R.drawable.ic_sanz_image)
    val control=tool("폰 조작 · 앱 직접 선택",R.drawable.ic_sanz_touch)
    val routines=tool("내 루틴",R.drawable.ic_sanz_routine)
    val compose=tool("루틴 만들기",R.drawable.ic_sanz_plus)
    val observe=heroButton("화면 동행",R.drawable.ic_sanz_scan)
    val read=heroButton("글 요약",R.drawable.ic_sanz_book)
    val startTalk=heroButton("음성 대화",R.drawable.ic_sanz_mic)
    private fun heroButton(title:String,res:Int) = button(title,"#203052",white,14).apply {
        background=RippleDrawable(ColorStateList.valueOf(0x333978FF),box("#A8222F50",26,"#425778"),null)
        if (!compact) icon(res,size=16)
        compoundDrawablePadding=px(5)
        setPadding(px(8),px(8),px(8),px(8))
    }

    val result=col(16).apply { background=box(white,22,"#D8E5FF"); visibility=View.GONE }
    val resultTitle=label("",18,ink,true)
    val resultBody=label("",15,muted)
    val execute=button("실행",blue,white)
    val reject=button("취소",pale,ink)
    val pin=button("내 루틴에 저장",pale,link,14)
    val revise=button("순서 편집",pale,link,14)
    val controlPicked=button("Gemma로 이 앱 조작",pale,link)
    val teach=button("직접 따라하기",pale,link)
    val teachNote=label("노란 표시를 따라 직접 조작하세요. 샌즈가 단계별로 확인해요.",13,muted)
    val status=label("",14,muted).apply {
        visibility=View.GONE
        accessibilityLiveRegion=View.ACCESSIBILITY_LIVE_REGION_POLITE
    }
    val options=col(17)
    val mode=label("",13,link,true)
    val controlHint=label("",13,muted)
    val info=label("",14,muted)
    val accessStatus=label("",14,link,true)
    val measure=label("",13,muted)
    val warm=button("모델 미리 준비",pale,link)
    val getModel=button("모델 파일 가져오기",blue,white)
    val switchMode=button("Gemma 사용",pale,link)
    val remove=button("저장된 모델 삭제","#FFECEB","#A5333C",14)
    val gpu=choice(host.getString(R.string.use_gpu))
    val vision=choice("창 이미지로 판단하기")
    val listen=choice("작업 중 음성 개입 허용")
    val modelVoice=choice("${Dictation.preferred}로 한국어 받아쓰기")
    val voiceAction=choice("말한 앱에서 바로 시작")
    val autoApprove=choice("작업 자동 승인").apply { filterTouchesWhenObscured=true }
    internal val approvalOptions=button("추가 권한 설정",pale,link,14).apply {
        filterTouchesWhenObscured=true
    }
    internal val approvalDetails=col(14,pale).apply { visibility=View.GONE }
    internal val approvalChoices=TaskGrant.entries.associateWith { grant ->
        choice(grant.title).apply { filterTouchesWhenObscured=true }
    }
    val pad=choice("내장 계산기 우선 사용")
    val accessibility=button("접근성 설정 열기",pale,link)
    val examples=mutableListOf<View>()
    private val filters=mutableListOf<Button>()
    private val sampleArea=col()
    private val shortcuts=col()
    private val toolList=col()
    private val resume=tool("이전 대화 이어가기",R.drawable.ic_sanz_arrow)
    private val dictate=tool("말하기",R.drawable.ic_sanz_mic)
    private var dialog:Dialog?=null
    private val motion = OrbMotion()
    private val brandOrb = OrbView(host, motion, small = true)
    private val mast=label("SANZ",16,white,true).apply { letterSpacing=.18f; gravity=Gravity.CENTER }
    private val chrome=row()
    private val title=row().apply {
        gravity=Gravity.CENTER
        addView(brandOrb,LinearLayout.LayoutParams(px(54),px(54)))
        put(mast,width=WRAP_CONTENT)
    }
    private val hero=col().apply { gravity=Gravity.CENTER }
    private val bigOrb=OrbButton(host,motion,false,::activateOrb)
    private val spaceOrb=OrbButton(host,motion,true,::activateOrb)
    private fun activateOrb() {
        if (talking) stopTalk.performClick()
        else if (!locked || listening) voice.performClick()
    }
    private val headline=label("",if(compact) 22 else 25,white,true).apply { gravity=Gravity.CENTER }
    private val suggestion=button("","#00000000","#B9C8E7",14)
    private val quick=row().apply {
        gravity=Gravity.CENTER
        put(startTalk,width=WRAP_CONTENT)
        put(observe,width=WRAP_CONTENT,gap=6)
        put(read,width=WRAP_CONTENT,gap=6)
    }
    private val shelf=col().apply { background=SanzSurface(host,SanzSurface.Kind.SHELF,false) }
    private val spaceTop=col().apply { clipChildren=false; clipToPadding=false }
    private val home=col().apply {
        clipChildren=false
        addView(hero,LinearLayout.LayoutParams(MATCH_PARENT,WRAP_CONTENT,1f))
        addView(spaceTop,LinearLayout.LayoutParams(MATCH_PARENT,WRAP_CONTENT,1f))
        put(shelf)
    }
    private val homeScroll=viewport(home)
    private val transcript=col()
    private val summary=col()
    private val log=col(16).apply {
        put(transcript)
        put(summary)
        put(status,8)
        put(result,10)
    }
    private val chatScroll=viewport(log)
    private val follow=row().apply { gravity=Gravity.END or Gravity.CENTER_VERTICAL }
    val appChip=button("앱 선택","#00000000",ink,14)
    private val contextBar=row().apply {
        setPadding(px(9),px(4),px(10),px(2))
        appChip.gravity=Gravity.CENTER_VERTICAL
        put(appChip,width=0,weight=1f)
        put(button("기기 내 처리","#00000000",muted,12).apply {
            icon(R.drawable.ic_sanz_lock,size=15)
            setOnClickListener { settings.performClick() }
        },width=WRAP_CONTENT)
    }
    private val chat=col().apply {
        background=SanzSurface(host,SanzSurface.Kind.CHAT)
        put(contextBar)
        addView(View(host).apply { setBackgroundColor(0x1218315B) },MATCH_PARENT,px(1))
        grow(chatScroll)
        put(follow)
    }
    private val settingsScroll=viewport(options).apply { background=SanzSurface(host,SanzSurface.Kind.CHAT) }
    private val pages=FrameLayout(host).apply {
        listOf(homeScroll,chat,settingsScroll).forEach { addView(it,MATCH_PARENT,MATCH_PARENT) }
    }
    private val inputBar=row().apply {
        setPadding(px(6),px(7),px(7),px(7))
        background=box(white,34,"#E0EAFF")
        elevation=px(3).toFloat()
        put(plus,width=px(48))
        put(command,width=0,weight=1f)
        put(check,width=px(48))
        put(voice,width=px(48))
    }
    private var talkPhase=VoiceTurns.Phase.OFF
    private val talking get() = talkPhase!=VoiceTurns.Phase.OFF
    private val talkLabel=label("",15,ink,true).apply {
        accessibilityLiveRegion=View.ACCESSIBILITY_LIVE_REGION_POLITE
    }
    val interruptTalk=button("끼어들기",pale,link,14)
    val stopTalk=button("끝내기",blue,white,14)
    private val cancelVoice=button("취소","#A82C4A",white,15).apply {
        icon(R.drawable.ic_sanz_stop,size=16)
        setOnClickListener { activateOrb() }
    }
    private val talkBar=row().apply {
        visibility=View.GONE
        setPadding(px(16),px(7),px(7),px(7))
        background=box(white,28,"#CCDFFF")
        put(talkLabel,width=0,weight=1f)
        put(interruptTalk,width=WRAP_CONTENT,gap=6)
        put(stopTalk,width=WRAP_CONTENT,gap=6)
        put(cancelVoice,width=WRAP_CONTENT,gap=6)
    }
    private val homeFooter=SanzSurface(host,SanzSurface.Kind.SHELF,false)
    private val chatFooter=SanzSurface(host,SanzSurface.Kind.CHAT)
    private val footer=col().apply {
        clipToPadding=false
        clipChildren=false
        setPadding(px(15),px(12),px(15),px(13))
        put(inputBar)
        put(talkBar)
    }
    private val root=col().apply {
        background=SanzSurface(host,SanzSurface.Kind.NIGHT,false)
        importantForContentCapture=View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS
        put(chrome)
        grow(pages)
        put(footer)
    }
    private var selected:LauncherApp?=null
    private var homeApps=emptyList<LauncherApp>()
    private var appShelf=false
    private val spaces=SpacePanel(host,spaceOrb) { reset ->
        appShelf=false
        paintHome(homeApps,selected)
        if (reset) homeScroll.scrollTo(0,0)
    }
    private val spacePage get() = spaces.inside && selected==null
    fun resetHome() { appShelf=false; spaces.reset() }
    fun backWithinHome():Boolean {
        if (appShelf && selected==null) {
            appShelf=false
            paintHome(homeApps,null)
            return true
        }
        return spaces.back()
    }
    internal fun spaceRequest(input:String) = spaces.parse(input)
    internal fun spaceAnswer(input:String) = spaces.answer(input)
    internal fun openSpace(request:SpaceRequest) = spaces.open(request)
    fun refreshHome() {
        if (!locked && !chatting && selected==null && !appShelf && options.visibility!=View.VISIBLE) paintHome(homeApps,null)
    }
    var chatting=false
        private set
    val hasHistory get()=transcript.childCount>0 || summary.childCount>0
    var onApp:(LauncherApp?)->Unit={}
    var onText:(String)->Unit={}
    var onAppAction:(LauncherApp,Action)->Unit={_,_->}
    var onAll:()->Unit={}
    var onResume:()->Unit={}
    enum class Action { OPEN, SEARCH, GUIDE, STOPWATCH, READ, WATCH, IMAGE, CONTROL, MATH, STORAGE, BATTERY }
    private var listening=false
    private var locked=false
    private var keyboard=false
    private var currentExample=""
    private val appIcons=mutableMapOf<LauncherApp,android.graphics.drawable.Drawable.ConstantState>()

    init {
        if (android.os.Build.VERSION.SDK_INT>=33) host.setRecentsScreenshotEnabled(false)
        listOf(title,chrome,root).forEach { it.clipChildren=false;it.clipToPadding=false }
        chrome.elevation=px(2).toFloat()
        homeScroll.clipChildren=false
        homeScroll.setOnScrollChangeListener { _,_,y,_,_ ->
            if (!chatting && options.visibility!=View.VISIBLE) pages.clipChildren=y>0
        }
        chrome.setPadding(px(10),px(2),px(10),px(2))
        chrome.put(menu,width=px(48))
        chrome.put(goBack,width=px(48))
        chrome.put(back,width=px(48))
        chrome.put(title,width=0,weight=1f)
        chrome.put(settings,width=px(48))
        chrome.put(newChat,width=px(48))
        chrome.put(homeKey,width=px(48))
        homeKey.setOnClickListener { onApp(null) }
        mast.maxLines=1
        mast.ellipsize=TextUtils.TruncateAt.END
        mast.setOnClickListener { if (!locked && spacePage && !chatting) spaces.listSpaces() }
        chrome.addView(android.widget.Space(host),px(48),px(48))
        hero.clipChildren=false
        hero.clipToPadding=false
        hero.setPadding(px(13),px(12),px(13),px(23))
        hero.addView(bigOrb,LinearLayout.LayoutParams(px(200),px(200)))
        hero.put(headline,24)
        hero.put(suggestion)
        hero.put(quick,8)
        if (BuildConfig.APPLICATION_ID == "kr.s25.hanmadi.pc") {
            hero.put(heroButton("PC 연결", R.drawable.ic_sanz_watch).apply {
                setOnClickListener {
                    host.startActivity(android.content.Intent().setClassName(host, "kr.s25.hanmadi.pc.PcActivity"))
                }
            }, 8, width = WRAP_CONTENT)
        }
        result.put(label("작업 검토",13,link,true))
        result.put(resultTitle,5)
        result.put(resultBody,8)
        result.put(controlPicked,10)
        result.put(teach,12)
        result.put(teachNote,5)
        result.put(row().apply {
            put(reject,width=0,weight=1f)
            put(execute,width=0,weight=1.6f,gap=8)
        },14)
        result.put(row().apply {
            put(revise,width=0,weight=1f)
            put(pin,width=0,weight=1.6f,gap=8)
        },8)
        setupTools()
        setupExamples()
        setupOptions()
        options.visibility=View.GONE
        // With adjustResize, decor may consume IME insets before the content sees them.
        // Read the window at layout time, including changes from floating/docked keyboards.
        root.viewTreeObserver.addOnGlobalLayoutListener {
            val ime = root.rootWindowInsets?.isVisible(android.view.WindowInsets.Type.ime()) == true ||
                (command.hasFocus() && root.rootView.height-root.height > px(135))
            if (ime != keyboard) updateKeyboard(ime)
        }
        listOf(pages,footer,shelf,chat).forEach { view ->
            view.addOnLayoutChangeListener { _,_,_,_,_,_,_,_,_-> fitHero(); joinPanels() }
        }
        plus.setOnClickListener { tools() }
        menu.setOnClickListener { tools() }
        suggestion.maxLines=1
        suggestion.ellipsize=TextUtils.TruncateAt.END
        suggestion.setOnClickListener {
            if (selected==null) spaces.today() else if(currentExample.isNotEmpty()) onText(currentExample)
        }
        paintHome(emptyList(),null)
        render()
        host.setContentView(root)
    }

    private fun setupOptions() {
        mode.setCompoundDrawablesRelative(host.getDrawable(R.drawable.ic_sanz_badge)?.apply { setBounds(0,0,px(25),px(25)) },null,null,null)
        mode.compoundDrawablePadding=px(7)
        options.put(mode)
        options.put(controlHint,6)
        options.put(col(18, white).apply {
            put(label("화면 도우미", 19, ink, true))
            put(accessStatus, 6)
            put(label("Gemma가 요청한 앱 화면을 기기에서 읽고 탭, 입력, 스크롤을 해요. 파란 구체를 눌러 작업 메뉴를 열거나 끌어서 옮기세요. 중지는 항상 바로 누를 수 있어요.", 14, muted), 6)
            put(label("화면 동행은 선택한 창만 읽고 질문에 답해요. 버튼 위치 표시 중에는 직접 눌러 주세요.",14,muted),6)
            put(accessibility, 12)
            put(autoApprove, 10)
            put(label("일반 명령과 저장한 루틴을 바로 실행해요. 검색어는 앱에 전달돼요. 대상이 불분명하면 다시 확인해요.",13,muted))
            put(approvalOptions,8)
            put(approvalDetails.apply {
                put(label("확인을 생략할 작업",16,ink,true))
                put(label("체크한 항목만 허용해요. 음성으로 잘못 인식한 요청에도 적용될 수 있어요.",13,muted),4)
                approvalChoices.forEach { (grant,box) ->
                    put(box,6)
                    put(label(grant.detail,13,muted))
                }
                put(label("결제·송금·삭제는 지원하지 않아요. 화면 좌표 조작과 권한 요청은 직접 확인하세요.",13,muted),12)
            },8)
            put(pad, 10)
            put(label("삼성 계산기 등 외부 앱이 없을 때는 내장 계산기를 자동으로 사용해요.", 13, muted))
            put(listen, 8)
            put(label("‘멈춰’, ‘잠깐’, ‘계속’ 또는 새 명령을 말하세요. ${Dictation.preferred} 받아쓰기는 최대 60초에 6번, 시스템 인식기는 12초에 한 번 들어요.", 14, muted))
        }, 16)
        options.put(col(18, white).apply {
            put(label("Gemma 4 E2B", 20, ink, true))
            put(info, 8)
            put(getModel, 12)
            put(switchMode, 10)
            put(modelVoice, 6)
            put(voiceAction, 6)
            put(label("작업 자동 승인을 껐을 때 마이크로 한 번 말한 요청만 바로 시작해요. 앱 하나를 지정하면 화면을 읽고 조작하며 검색어가 앱에 전달될 수 있어요.", 13, muted))
            put(gpu, 5)
            put(label("처음에는 CPU를 권장합니다. 가속이 불안정하면 이 옵션을 끄세요.", 13, muted))
            put(vision, 6)
            put(label("Android 14 이상에서 켜면 연습장과 계산기 창 이미지를 단계마다 기기에서 분석해요. 화면은 파일로 저장하지 않아요.", 13, muted))
            put(warm, 12)
            put(measure, 8)
            put(remove, 10)
        }, 16)
        options.put(col(18, white).apply {
            put(label("한국어 음성", 18, ink, true))
            if (BuildConfig.KANANA) {
                put(label("Powered by Kanana  ·  한국어 음성 인식\n대화와 앱 조작은 Gemma가 맡아요. Kanana를 불러올 수 없으면 Gemma로 받아써요.", 14, muted), 6)
            }
            put(label("모델 받아쓰기를 끄면 기기의 한국어 인식기를 사용해요. 음성 파일은 16 kHz 모노 PCM 16비트 WAV, 최대 12초입니다. 앱에 인터넷 권한은 없어요.", 14, muted), 6)
        }, 14)
        options.put(label("SANZ  ${BuildConfig.VERSION_NAME}   ·   기기 내 실행", 13, muted), 16)
    }

    private fun setupExamples() {
        val tags = listOf("연습", "계산", "시계", "이동", "연속", "연속", "연속", "시계", "시계",
            "설정", "설정", "사진", "지도", "설정", "설정", "일정", "파일", "앱", "숫자", "설정", "연결")
        val groups = listOf(listOf(0,1,2,3,5), listOf(4,5,6), listOf(2,7,8,11,12,15,16,17,18),
            listOf(3,9,10,13,14,19,20))
        fun filter(which: Int) {
            examples.forEachIndexed { i, v -> v.visibility=if (i in groups[which]) View.VISIBLE else View.GONE }
            filters.forEachIndexed { i,b ->
                b.background = box(if (i==which) navy else "#E7EDF6",12)
                b.setTextColor(Color.parseColor(if (i==which) white else "#38516D"))
                b.isSelected = i==which
            }
        }
        sampleArea.put(row().apply {
            setPadding(px(4),px(4),px(4),px(4))
            background=box("#E7EDF6",15)
            listOf("추천","연속","앱","설정 예시").forEachIndexed { i,name ->
                val tab=button(name,size=14).apply {
                    setPadding(px(4),px(7),px(4),px(7))
                    minimumHeight=px(48)
                    minHeight=px(48)
                    setOnClickListener { filter(i) }
                }
                filters.add(tab)
                put(tab,width=0,weight=if(i==3) 1.35f else 1f,gap=if (i==0) 0 else 6)
            }
        },3)
        Planner.samples.forEachIndexed { i, s ->
            val item = row().apply {
                background = RippleDrawable(ColorStateList.valueOf(0x18007868), box(white, 16), null)
                setPadding(px(14), px(12), px(14), px(12))
                minimumHeight = px(56)
                isFocusable = true
                isClickable = true
                contentDescription = s
                put(label(tags[i], 12, link, true).apply {
                    background = box(pale, 9)
                    gravity = Gravity.CENTER
                    setPadding(px(5), px(5), px(5), px(5))
                }, width = px(54))
                put(label(s, 15), width = 0, weight = 1f, gap = 11)
                put(ImageView(host).apply { setImageDrawable(host.symbol(R.drawable.ic_sanz_next,"#8296AC",16)) },width=px(16),gap=6)
            }
            examples += item
            sampleArea.put(item, 9)
        }
        filter(0)
        sampleArea.put(label("‘그리고’로 다섯 작업까지 이어 보세요. 연속 조작에는 화면 도우미 연결이 필요해요.", 13, muted), 12)
    }

    fun names(book: RoutineBook, pick: (String, Boolean) -> Unit) {
        shortcuts.removeAllViews()
        val names = book.commands.mapNotNull(book::name).take(3)
        if (names.isEmpty()) return
        shortcuts.put(label("이름으로 부르기", 16, ink, true), 15)
        shortcuts.put(row().apply {
            names.forEachIndexed { i, name ->
                put(button(name, pale, link, 14).apply {
                    setPadding(px(6), px(8), px(6), px(8))
                    filterTouchesWhenObscured=true
                    setOnClickListener {
                        val focused=hasWindowFocus()
                        closeTools()
                        pick("$name 루틴",focused)
                    }
                }, width = 0, weight = 1f, gap = if (i == 0) 0 else 7)
            }
        }, 8)
        shortcuts.put(label("‘${names.first()} 루틴’이라고 말해도 돼요.", 13, muted), 5)
    }


    private fun setupTools() {
        val buttons=listOf(apps,control,picture,dictate,wave,routines,compose)
        resume.setOnClickListener { closeTools(); onResume() }
        dictate.setOnClickListener { closeTools(); voice.performClick() }
        toolList.put(resume)
        toolList.put(tool("음성 대화",R.drawable.ic_sanz_mic).apply {
            setOnClickListener { closeTools(); startTalk.postDelayed({ startTalk.performClick() },180) }
        },6)
        toolList.put(tool("화면 동행",R.drawable.ic_sanz_scan).apply {
            setOnClickListener { closeTools(); observe.performClick() }
        })
        toolList.put(tool("글 요약",R.drawable.ic_sanz_book).apply {
            setOnClickListener { closeTools(); read.performClick() }
        },6)
        buttons.forEach { toolList.put(it,6) }
        toolList.put(tool("명령 예시",R.drawable.ic_sanz_status).apply {
            setOnClickListener { sheet("바로 해 보기",sampleArea) }
        },6)
        toolList.put(tool("설정",R.drawable.ic_sanz_settings).apply {
            setOnClickListener { closeTools(); settings.performClick() }
        },6)
        toolList.put(shortcuts)
    }

    private fun sheet(heading:String, child:View) {
        closeTools()
        (child.parent as? android.view.ViewGroup)?.removeView(child)
        val d=Dialog(host,R.style.AppTheme)
        dialog=d
        val content=col(17).apply {
            background=SanzSurface(host,SanzSurface.Kind.CHAT)
            put(row().apply {
                put(label(heading,21,ink,true),width=0,weight=1f)
                put(circle("닫기",R.drawable.ic_sanz_close,ink).apply {
                    setOnClickListener { d.dismiss() }
                },width=px(48))
            })
            grow(viewport(child))
        }
        val height=host.windowManager.currentWindowMetrics.bounds.height()
        d.setContentView(content)
        d.setOnDismissListener { if(dialog===d) dialog=null }
        d.window?.apply {
            setGravity(Gravity.BOTTOM)
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            setDimAmount(.5f)
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setLayout(MATCH_PARENT,minOf((height*.86f).toInt(),px(730)))
        }
        d.setCanceledOnTouchOutside(true)
        d.show()
    }
    fun closeTools() { dialog?.dismiss();dialog=null }
    fun tools() {
        if(locked) return
        resume.visibility=if(!chatting && hasHistory) View.VISIBLE else View.GONE
        dictate.visibility=if(command.text.isNotBlank()) View.VISIBLE else View.GONE
        sheet("도구와 루틴",toolList)
    }

    private fun appIcon(app:LauncherApp,size:Int):android.graphics.drawable.Drawable {
        val saved=appIcons[app]
        val icon=saved?.newDrawable(host.resources) ?: runCatching {
            host.packageManager.getActivityIcon(ComponentName(app.pkg,app.activity))
        }.getOrNull()?.also { loaded ->
            if(appIcons.size>20) appIcons.clear()
            loaded.constantState?.let { appIcons[app]=it }
        } ?: host.symbol(R.drawable.ic_sanz_apps,link,size)
        icon.setBounds(0,0,px(size),px(size))
        return icon
    }

    fun paintHome(apps:List<LauncherApp>,picked:LauncherApp?) {
        if (selected!=picked && homeScroll.isShown && !chatting && !keyboard && homeScroll.isLaidOut) {
            val slide=android.transition.ChangeBounds().apply {
                duration=260L
                addTarget(shelf)
                addTarget(hero)
                addTarget(bigOrb)
                addTarget(headline)
            }
            android.transition.TransitionManager.beginDelayedTransition(home,slide)
        }
        selected=picked
        homeApps=apps
        if (picked!=null) resetHome()
        currentExample=if(picked==null && apps.none { it.pkg==HomeApps.YOUTUBE }) Planner.samples[1]
            else HomeApps.example(picked)
        appChip.text=picked?.title ?: "앱 선택"
        appChip.maxLines=1
        appChip.ellipsize=TextUtils.TruncateAt.END
        appChip.setCompoundDrawablesRelative(picked?.let { appIcon(it,29) }
            ?: host.symbol(R.drawable.ic_sanz_apps,blue,20),null,host.symbol(R.drawable.ic_sanz_next,muted,15),null)
        appChip.compoundDrawablePadding=px(7)
        headline.maxLines=2
        headline.ellipsize=TextUtils.TruncateAt.END
        quick.visibility=if(picked==null && !keyboard) View.VISIBLE else View.GONE
        shelf.removeAllViews()
        shelf.setPadding(px(if(compact) 10 else 16),0,px(if(compact) 10 else 16),px(9))
        hero.visibility=if(spacePage) View.GONE else View.VISIBLE
        spaceTop.visibility=if(spacePage) View.VISIBLE else View.GONE
        if (picked==null && !appShelf) {
            spaceTop.gravity=Gravity.BOTTOM
            spaces.draw(spaceTop,shelf) {
                appShelf=true
                paintHome(homeApps,null)
            }
            render()
            fitHero()
            return
        }
        shelf.put(row().apply {
            if(picked==null) {
                put(button("내 공간","#00000000",ink,16).apply {
                    icon(R.drawable.ic_sanz_back,size=16)
                    gravity=Gravity.CENTER_VERTICAL
                    setOnClickListener { backWithinHome() }
                },width=0,weight=1f)
                put(button("전체 보기","#00000000","#344D76",14).apply {
                    icon(R.drawable.ic_sanz_next,true,15)
                    setOnClickListener { onAll() }
                },width=WRAP_CONTENT)
            } else {
                put(button(picked.title,"#00000000",ink,17).apply {
                    maxLines=1
                    ellipsize=TextUtils.TruncateAt.END
                    gravity=Gravity.CENTER_VERTICAL
                    icon(R.drawable.ic_sanz_next,true,15)
                    setOnClickListener { onAll() }
                },width=0,weight=1f)
                put(button("열기 ↗","#BFFFFFFF",link,14).apply {
                    setOnClickListener { onAppAction(picked,Action.OPEN) }
                },width=WRAP_CONTENT)
                put(circle("앱 선택 해제",R.drawable.ic_sanz_close,ink).apply {
                    setOnClickListener { onApp(null) }
                },width=px(48))
            }
        })
        val size=if(compact) 46 else 55
        shelf.put(row().apply {
            apps.forEach { entry ->
                val tile=col().apply {
                    gravity=Gravity.CENTER_HORIZONTAL
                    contentDescription=entry.title
                    isFocusable=true
                    isSelected=entry==picked
                    setOnClickListener { onApp(entry) }
                    val frame=FrameLayout(host).apply {
                        if(entry==picked) background=host.rounded("#CCFFFFFF",19,blue).also {
                            it.setStroke(px(2),Color.parseColor(blue))
                        }
                        addView(ImageView(host).apply {
                            setImageDrawable(appIcon(entry,size))
                        },FrameLayout.LayoutParams(px(size),px(size),Gravity.CENTER))
                    }
                    addView(frame,px(size+8),px(size+8))
                    put(label(entry.title,if(compact) 12 else 13,if(isSelected) link else ink,isSelected).apply {
                        gravity=Gravity.CENTER;maxLines=1;ellipsize=TextUtils.TruncateAt.END
                    },4)
                }
                put(tile,width=0,weight=1f)
            }
            if(apps.isEmpty()) put(button("설치된 앱 보기",white,link).apply { setOnClickListener { onAll() } })
        },2)
        if(picked!=null) appChoices(picked)
        updatePrompt()
        render()
        fitHero()
        if (!chatting) homeScroll.post { fitHero() }
    }

    private fun appChoices(app:LauncherApp) {
        val group=col(4,white)
        fun item(label:String,res:Int,action:Action) {
            if (group.childCount>0) group.addView(View(host).apply { setBackgroundColor(0x14204A88) },
                LinearLayout.LayoutParams(MATCH_PARENT,px(1)).apply { marginStart=px(13); marginEnd=px(13) })
            group.put(tool(label,res).apply {
                minimumHeight=px(53)
                setOnClickListener { onAppAction(app,action) }
            })
        }
        when(app.pkg) {
            in Routes.clocks -> {
                item("타이머 버튼 위치",R.drawable.ic_sanz_timer,Action.GUIDE)
                item("스톱워치 탭 열기",R.drawable.ic_sanz_watch,Action.STOPWATCH)
            }
            Routes.SETTINGS -> {
                item("저장 공간 열기",R.drawable.ic_sanz_apps,Action.STORAGE)
                item("절전 모드 설정 열기",R.drawable.ic_sanz_settings,Action.BATTERY)
            }
            else -> {
                when {
                    ReadingPosition.supported(app.pkg) -> item(
                        if(app.pkg==ReadingPosition.READEST) "열어 둔 책 전체 요약" else "열어 둔 글 전체 요약",
                        R.drawable.ic_sanz_book,Action.READ)
                    app.pkg in Routes.calculator -> item("계산 예시 · 12 + 7",R.drawable.ic_sanz_plus,Action.MATH)
                    app.pkg in Destination.GALLERY.apps -> item("이미지 질문",R.drawable.ic_sanz_image,Action.IMAGE)
                    app.pkg==HomeApps.YOUTUBE -> item("영상 검색",R.drawable.ic_sanz_search,Action.SEARCH)
                    AppMission.eligible(app) -> item("앱에서 할 일 입력",R.drawable.ic_sanz_touch,Action.CONTROL)
                }
                if(WatchPolicy.eligible(app.pkg,app.title)) item("화면 동행",R.drawable.ic_sanz_scan,Action.WATCH)
            }
        }
        if(group.childCount>0) shelf.put(group,12)
    }

    private fun updatePrompt() {
        headline.text = when {
            talkPhase==VoiceTurns.Phase.LISTENING -> "편하게 말씀하세요"
            talkPhase==VoiceTurns.Phase.TRANSCRIBING -> "받아쓰고 있어요"
            talkPhase==VoiceTurns.Phase.THINKING -> "생각 중이에요"
            listening && motion.mode == OrbMotion.Mode.TRANSCRIBING -> "받아쓰고 있어요"
            listening -> "듣고 있어요"
            else -> selected?.let { "${it.title}에서 뭘 해 볼까요?" } ?: spaces.greeting
        }
        suggestion.setTextColor(Color.parseColor(if (selected==null) "#A2DCFF" else "#B9C8E7"))
        suggestion.text = when {
            talking -> "답변 후 다시 들어요  ·  “그만”으로 종료"
            listening -> "구체를 다시 누르면 취소돼요"
            selected == null -> spaces.prompt
            else -> "“$currentExample” ↗"
        }
        command.hint=when {
            chatting -> "이어서 물어보세요"
            selected!=null -> "직접 요청하기"
            spacePage -> spaces.hint
            else -> "메시지 입력"
        }
    }

    private fun updateKeyboard(ime:Boolean) {
        keyboard=ime
        shelf.visibility=if(ime) View.GONE else View.VISIBLE
        quick.visibility=if(ime || selected!=null || talking) View.GONE else View.VISIBLE
        suggestion.visibility=if(ime) View.GONE else View.VISIBLE
        val compactHeight=host.resources.configuration.screenHeightDp<520
        chrome.visibility=if(ime && compactHeight) View.GONE else View.VISIBLE
        follow.visibility=if(ime || talking || follow.childCount==0) View.GONE else View.VISIBLE
        contextBar.visibility=if(ime && compactHeight) View.GONE else View.VISIBLE
        if(ime && chatting) revealPreview()
        if(ime) homeScroll.scrollTo(0,0)
        pages.post { fitHero(); joinPanels() }
    }

    private fun fitHero() {
        if(pages.height<=0 || chatting || spacePage) return
        val desired=if(keyboard) (pages.height-px(122)).coerceIn(px(66),px(181))
            else minOf(px(if(selected==null) 234 else 184),(pages.width*.60f).toInt(),
            (pages.height-shelf.height-px(if(selected==null) 214 else 159)).coerceAtLeast(px(117)))
        if(desired!=bigOrb.layoutParams.height) bigOrb.layoutParams=LinearLayout.LayoutParams(desired,desired)
    }
    private fun joinPanels() {
        val page=if(chatting) chat else shelf
        (page.background as SanzSurface).join(below=footer.height)
        (if(chatting) chatFooter else homeFooter).join(above=if(!chatting && keyboard) 0 else page.height)
    }
    private fun render() {
        val prefs=options.visibility==View.VISIBLE
        val homePage=!prefs && !chatting
        val chatPage=!prefs && chatting
        fun View.display(show:Boolean) { visibility=if(show) View.VISIBLE else View.GONE }
        pages.clipChildren=!homePage || homeScroll.scrollY>0
        homeScroll.display(homePage)
        settingsScroll.display(prefs)
        chat.display(chatPage)
        menu.display(homePage && selected==null && !spacePage)
        goBack.display(chatPage || homePage && (selected!=null || spacePage))
        back.display(prefs)
        settings.display(homePage && !spacePage)
        homeKey.display(homePage && spacePage)
        newChat.display(chatPage)
        chrome.getChildAt(chrome.childCount-1).display(prefs)
        brandOrb.display(!homePage)
        mast.letterSpacing=if(prefs || homePage && spacePage) 0f else .18f
        mast.text=when {
            prefs -> "설정"
            homePage && spacePage -> spaces.heading + "  ⌄"
            else -> "SANZ"
        }
        mast.isClickable=homePage && spacePage
        mast.isFocusable=mast.isClickable
        footer.display(!prefs)
        footer.background=if(homePage) homeFooter else chatFooter
        joinPanels()
        host.window.navigationBarColor=Color.parseColor(if(homePage) "#B8CFFF" else "#DFEBFF")
        updatePrompt()
        inputChanged()
    }

    fun inputChanged() {
        val sending=command.text.isNotBlank() && !listening
        check.visibility=if(sending) View.VISIBLE else View.GONE
        voice.visibility=if(sending) View.GONE else View.VISIBLE
    }

    fun showOptions(show:Boolean) {
        closeTools()
        options.visibility=if(show) View.VISIBLE else View.GONE
        render()
        if(show) settingsScroll.scrollTo(0,0)
    }

    fun showHome() {
        chatting=false
        options.visibility=View.GONE
        render()
        homeScroll.scrollTo(0,0)
        homeScroll.post { fitHero() }
    }

    fun showChat() {
        closeTools()
        val animate=!chatting && bigOrb.isShown && !keyboard
        val origin=IntArray(2)
        if(animate) bigOrb.getLocationInWindow(origin)
        chatting=true
        options.visibility=View.GONE
        render()
        if(animate) {
            chat.translationY=px(56).toFloat()
            chat.animate().translationY(0f).setDuration(295).start()
            brandOrb.post {
                if(!brandOrb.isShown || !chatting) return@post
                val end=IntArray(2)
                brandOrb.getLocationInWindow(end)
                val scale=(bigOrb.width.toFloat()*1.75f/brandOrb.width.coerceAtLeast(1)).coerceIn(1f,7f)
                brandOrb.scaleX=scale
                brandOrb.scaleY=scale
                brandOrb.translationY=origin[1]-end[1]+(bigOrb.height-brandOrb.height)/2f
                brandOrb.translationX=origin[0]-end[0]+(bigOrb.width-brandOrb.width)/2f
                brandOrb.animate().translationX(0f).translationY(0f).scaleX(1f).scaleY(1f).setDuration(330).start()
            }
        }
        revealPreview()
    }

    private fun append(view:View) {
        if(transcript.childCount>=12) transcript.removeViewAt(0)
        transcript.put(view,if(transcript.childCount==0) 0 else 14)
        updatePrompt()
    }
    fun asked(value:String) {
        showChat()
        followUp(emptyList())
        val bubble=label(value,16,white,true).apply {
            background=box(blue,21).also {
                val r=px(21).toFloat()
                val c=px(5).toFloat()
                it.cornerRadii=floatArrayOf(r,r,r,r,c,c,r,r)
            }
            setPadding(px(16),px(12),px(16),px(12))
            maxWidth=(host.resources.displayMetrics.widthPixels*.81).toInt()
            setOnClickListener { if(!locked) draft(value) }
        }
        append(row().apply {
            gravity=Gravity.END
            put(bubble,width=WRAP_CONTENT)
        })
    }
    fun draft(value:String) {
        command.setText(value)
        command.setSelection(command.length())
        command.requestFocus()
        command.post { host.getSystemService(InputMethodManager::class.java).showSoftInput(command,0) }
    }
    fun answer(text:String,diagram:TabName?=null) {
        showChat()
        append(col().apply {
            put(row().apply {
                addView(host.orb().apply { background=box(navy,16); scaleType=ImageView.ScaleType.CENTER_CROP },
                    LinearLayout.LayoutParams(px(28),px(28)))
                put(label("샌즈",14,ink,true),width=WRAP_CONTENT,gap=7)
            })
            put(label(text,16).apply {
                setLineSpacing(px(5).toFloat(),1f)
                accessibilityLiveRegion=View.ACCESSIBILITY_LIVE_REGION_POLITE
            },6)
            if(diagram!=null) put(clockDiagram(diagram),9)
        })
        revealPreview()
    }
    private fun clockDiagram(active:TabName) = row().apply {
        background=box(white,18,"#D7E4F7")
        setPadding(px(6),px(7),px(6),px(7))
        val icons=listOf(TabName.ALARM to R.drawable.ic_sanz_alarm,TabName.WORLD to R.drawable.ic_sanz_clock,
            TabName.TIMER to R.drawable.ic_sanz_timer,TabName.WATCH to R.drawable.ic_sanz_watch)
        icons.forEach { (tab,res) ->
            val here=active==tab
            put(label(tab.label,12,if(here) ink else muted,here).apply {
                setCompoundDrawablesRelative(null,host.symbol(res,if(here) ink else muted,21),null,null)
                compoundDrawablePadding=px(4)
                setPadding(0,px(6),0,px(6))
                if(here) background=box("#FFFBEC",15,"#E5A000").apply { setStroke(px(2),Color.parseColor("#E5A000")) }
                gravity=Gravity.CENTER
                isSelected=here
            },width=0,weight=1f)
        }
    }
    fun followUp(labels:List<String>, choose:(String)->Unit=onText) {
        follow.removeAllViews()
        follow.setPadding(px(10),0,px(14),0)
        labels.forEach { name ->
            follow.put(button(name,white,link,13).apply {
                background=RippleDrawable(ColorStateList.valueOf(0x18002ACC),box(white,22,"#C1D6FF"),null)
                setOnClickListener { if(!locked) choose(name) }
            },width=if(compact || name.length>12) 0 else WRAP_CONTENT,
                weight=if(compact || name.length>12) 1f else 0f,gap=5)
        }
        follow.visibility=if(labels.isEmpty() || keyboard || talking) View.GONE else View.VISIBLE
    }
    fun clearHistory() {
        transcript.removeAllViews()
        showSummary(null)
        followUp(emptyList())
        updatePrompt()
    }
    fun showSummary(item:ArticleSummary?) {
        if (summary.childCount>0) followUp(emptyList())
        summary.removeAllViews()
        if (item == null) return
        showChat()
        // Keep excerpts in the temporary summary only. Dismissing it also drops these shortcuts.
        val focus=label("",16,ink).apply {
            visibility=View.GONE
            background=box(white,20,"#D7E4F7")
            setPadding(px(16),px(12),px(16),px(12))
            accessibilityLiveRegion=View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        summary.put(focus,10)
        summary.put(host.summaryCard(item,false) { showSummary(null) },12)
        val lines=linkedMapOf<String,String>()
        val lead=item.paragraph?.let { DetailReader.split.split(it,2).firstOrNull() }
            ?: item.highlights.firstOrNull()
        if (!lead.isNullOrBlank()) lines["핵심 한 문장"]=lead
        item.excerpts.lastOrNull()?.takeIf { it!=lead }?.let { lines["마지막 발췌"]=it }
        followUp(lines.keys.toList()) { name ->
            focus.text=lines[name]
            focus.visibility=View.VISIBLE
            revealPreview()
        }
        revealPreview()
    }
    fun revealPreview() {
        chatScroll.post {
            if(!chatting || !chatScroll.isAttachedToWindow) return@post
            val target=when {
                result.isShown -> result
                summary.childCount>0 -> summary
                else -> null
            }
            val end=(log.height-chatScroll.height).coerceAtLeast(0)
            chatScroll.scrollTo(0,if(target==null) end else minOf(end,(target.top-px(8)).coerceAtLeast(0)))
        }
    }
    fun voiceLevel(value: Float) = motion.sample(value)
    fun voiceWord() = motion.word()

    internal fun talkState(phase: VoiceTurns.Phase, textOnly: Boolean = false) {
        talkPhase=phase
        talkLabel.text=when (phase) {
            VoiceTurns.Phase.LISTENING -> if (textOnly) "듣고 있어요 · 글로 답했어요" else "듣고 있어요"
            VoiceTurns.Phase.TRANSCRIBING -> "받아쓰고 있어요"
            VoiceTurns.Phase.THINKING -> "생각 중이에요"
            VoiceTurns.Phase.SPEAKING -> "답변을 읽고 있어요"
            VoiceTurns.Phase.WAITING -> if (textOnly) "한국어 음성을 쓸 수 없어 글로 답했어요" else "다시 들을게요"
            VoiceTurns.Phase.OFF -> ""
        }
        quick.visibility=if(talking || keyboard || selected!=null) View.GONE else View.VISIBLE
        follow.visibility=if(talking || keyboard || follow.childCount==0) View.GONE else View.VISIBLE
        lock(false)
    }

    fun liveCaption(words: String) {
        if ((!listening && talkPhase!=VoiceTurns.Phase.LISTENING) ||
            motion.mode!=OrbMotion.Mode.LISTENING) return
        if (words.isBlank() || WatchPolicy.blocked(words) || !CompanionPolicy.safeText(words)) return
        val phrase=if (words.length>26) "…"+words.takeLast(25) else words
        talkLabel.text=host.getString(R.string.voice_caption,phrase)
    }

    fun transcribing() {
        if (!listening) return
        motion.mode = OrbMotion.Mode.TRANSCRIBING
        if (chatting) status.text = "받아쓰고 있어요."
        showVoiceState()
        updatePrompt()
    }

    private fun showVoiceState() {
        val active=listening || talking
        inputBar.visibility=if(active) View.GONE else View.VISIBLE
        talkBar.visibility=if(active) View.VISIBLE else View.GONE
        cancelVoice.visibility=if(listening) View.VISIBLE else View.GONE
        interruptTalk.visibility=if(talkPhase==VoiceTurns.Phase.SPEAKING) View.VISIBLE else View.GONE
        stopTalk.visibility=if(talking) View.VISIBLE else View.GONE
        if(listening) {
            talkLabel.text=if(motion.mode==OrbMotion.Mode.TRANSCRIBING) "받아쓰는 중" else "듣는 중  ·  말씀해 주세요"
            talkLabel.setTextColor(Color.parseColor(if(motion.mode==OrbMotion.Mode.TRANSCRIBING) "#58389F" else "#026558"))
        } else {
            if (!talking) talkLabel.text=""
            talkLabel.setTextColor(Color.parseColor(ink))
        }
        bigOrb.display(motion.mode,talking)
        spaceOrb.display(motion.mode,talking)
        brandOrb.restart()
        val contrast=if(active) .42f else 1f
        listOf(menu,goBack,settings,newChat,homeKey,quick,contextBar,follow).forEach { it.alpha=contrast }
        for (i in 0 until shelf.childCount) shelf.getChildAt(i).alpha=if(active) .48f else 1f
    }

    fun lock(value:Boolean,listening:Boolean=false) {
        locked=value || talking
        this.listening=listening
        motion.mode = when {
            listening || talkPhase==VoiceTurns.Phase.LISTENING -> OrbMotion.Mode.LISTENING
            talkPhase==VoiceTurns.Phase.TRANSCRIBING -> OrbMotion.Mode.TRANSCRIBING
            talkPhase==VoiceTurns.Phase.SPEAKING -> OrbMotion.Mode.SPEAKING
            talking -> OrbMotion.Mode.THINKING
            value -> OrbMotion.Mode.THINKING
            else -> OrbMotion.Mode.IDLE
        }
        showVoiceState()
        updatePrompt()
        fun walk(view:View) {
            if(view is android.view.ViewGroup) {
                for(n in 0 until view.childCount) walk(view.getChildAt(n))
            }
            if(view.isClickable || view is EditText) {
                view.isEnabled=!locked || ((listening || talking) && view is OrbButton) ||
                    (listening && (view===voice || view===cancelVoice)) ||
                    (talking && (view===stopTalk || view===interruptTalk))
            }
        }
        walk(root)
        if(dialog!=null) closeTools()
        voice.contentDescription=if(listening) "듣기 중단" else "말하기"
        voice.setImageDrawable(host.symbol(if(listening) R.drawable.ic_sanz_stop else R.drawable.ic_sanz_mic,white,23))
        voice.alpha=if(value && !listening) .55f else 1f
        plus.alpha=if(value) .5f else 1f
        inputChanged()
    }
}
