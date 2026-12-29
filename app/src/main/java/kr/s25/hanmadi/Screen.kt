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

/** Native views only. All controls wrap or scroll on small displays and at larger font scales. */
class Screen(private val host: Activity) {
    private val ink = "#101F3D"
    private val muted = "#53647C"
    private val teal = "#095E69"
    private val mint = "#DEF6F5"
    private val navy = "#0B2044"
    private val pale = "#EBF0F8"
    private val compact = host.resources.configuration.run { screenWidthDp < 360 || fontScale > 1.15f }
    private val white = "#FFFFFF"
    private fun px(value: Int) = (value * host.resources.displayMetrics.density + 0.5f).toInt()
    private fun box(color: String, radius: Int, stroke: String? = null) = GradientDrawable().apply {
        setColor(Color.parseColor(color))
        cornerRadius = px(radius).toFloat()
        if (stroke != null) setStroke(px(1), Color.parseColor(stroke))
    }
    private fun label(value: String, size: Int, color: String = ink, bold: Boolean = false) = TextView(host).apply {
        text = value
        textSize = size.toFloat()
        setTextColor(Color.parseColor(color))
        if (bold) setTypeface(typeface, Typeface.BOLD)
        setLineSpacing(px(2).toFloat(), 1f)
        includeFontPadding = true
        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
    }
    private fun button(title: String, bg: String = white, fg: String = teal, size: Int = 15) =
        Button(host, null, 0).apply {
            text = title
            isAllCaps = false
            setTypeface(typeface, Typeface.BOLD)
            textSize = size.toFloat()
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor(fg))
            minHeight = px(50)
            minimumHeight = px(50)
            setPadding(px(15), px(10), px(15), px(10))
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

    private val scroll = ScrollView(host).apply { isFillViewport = true; isVerticalScrollBarEnabled = false }
    private val frame = col(if (compact) 14 else 19)
    val home = col()
    val options = col()
    private fun Button.icon(res: Int, end: Boolean = false) {
        val d = host.symbol(res,"#FFFFFF",18).apply { setTint(currentTextColor) }
        setCompoundDrawablesRelative(if (end) null else d,null,if (end) d else null,null)
        compoundDrawablePadding = px(6)
    }

    private fun toolsButton(line:String, res:Int, color:String) = button(line,white,ink,if (compact) 13 else 14).apply {
        setCompoundDrawablesRelative(null,host.symbol(res,color,24),null,null)
        compoundDrawablePadding = px(7)
        setPadding(px(3),px(13),px(3),px(12))
        minimumHeight = px(80)
        background = RippleDrawable(ColorStateList.valueOf(0x182069A4),box(white,17,"#E0E8F2"),null)
    }

    private fun headerButton(line:String, res:Int) = button(line,white,navy,14).apply {
        setPadding(px(11),px(7),px(11),px(7))
        if (!compact) icon(res)
        minHeight=px(48)
        minimumHeight=px(48)
    }
    val settings = headerButton("설정",R.drawable.ic_sanz_settings)
    val back = button("돌아가기", white, navy)
    val mode = label("규칙 모드", 13, "#A4F6F7", true)
    val command = EditText(host).apply {
        hint = if (compact) "예) 유튜브 열어 줘" else "예) 유튜브에서 고양이 검색해 줘"
        setHintTextColor(Color.parseColor("#667891"))
        setTextColor(Color.parseColor(ink))
        textSize = 16f
        gravity = Gravity.CENTER_VERTICAL
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        setHorizontallyScrolling(false)
        maxLines = 3
        minLines = 1
        breakStrategy = android.graphics.text.LineBreaker.BREAK_STRATEGY_BALANCED
        imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        filters = arrayOf(InputFilter.LengthFilter(Planner.MAX_INPUT))
        setPadding(px(14), px(12), px(14), px(12))
        minHeight = px(56)
        background = box(white, 14)
        isSaveEnabled = false
        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO
    }
    val voice = button("말하기", "#213C64", white,14).apply {
        setPadding(px(9),px(8),px(9),px(8))
        if (!compact) icon(R.drawable.ic_sanz_mic)
    }
    val apps = toolsButton("설치된 앱",R.drawable.ic_sanz_apps,"#245CC9")
    val wave = button("음성 파일", "#213C64", white,14).apply {
        setPadding(px(5),px(8),px(5),px(8))
    }
    val pad = choice("내장 계산기 우선 사용")
    val modelVoice = choice("Gemma로 한국어 받아쓰기")
    val observe = toolsButton("화면 동행",R.drawable.ic_sanz_scan,"#007C80")
    val controlHint = label("", 13, muted)
    val control = row().apply {
        isFocusable = true
        isClickable = true
        background = RippleDrawable(ColorStateList.valueOf(0x192D71BD),box(white,19,"#DCE5F1"),null)
        setPadding(px(14),px(15),px(14),px(15))
        put(ImageView(host).apply {
            setImageDrawable(host.symbol(R.drawable.ic_sanz_touch,"#00666C",24))
            setPadding(px(10),px(10),px(10),px(10))
            background=box("#D3F9F4",14)
            minimumHeight=px(44)
        },width=px(44))
        put(col().apply {
            put(label("Gemma로 앱 조작",17,navy,true))
            put(controlHint,3)
        },width=0,weight=1f,gap=12)
        put(ImageView(host).apply {
            setImageDrawable(host.symbol(R.drawable.ic_sanz_next,"#375478",18))
        },width=px(18),gap=4)
    }
    val controlPicked = button("Gemma로 이 앱 조작", "#0C2947", white)
    val picture = toolsButton("이미지 질문",R.drawable.ic_sanz_image,"#6952BC")
    val compose = button("루틴 만들기","#F4F6F9","#2455A5",14).apply {
        setPadding(px(4),px(8),px(4),px(8))
        if (!compact) icon(R.drawable.ic_sanz_plus)
    }
    val revise = button("순서 편집",white,teal,14)
    val pin = button("내 루틴에 저장", white, teal, 14)
    val routines = headerButton("내 루틴",R.drawable.ic_sanz_routine)
    val check = button("명령 확인", "#55F2DF", "#05283F", 15).apply {
        setPadding(px(10),px(8),px(10),px(8))
        if (!compact) icon(R.drawable.ic_sanz_arrow,true)
    }
    val result = col(17, white).apply { background=box(white,19,"#D7E3EF") }
    private val summary = col().apply { visibility = View.GONE }
    fun showSummary(item: ArticleSummary?) {
        summary.removeAllViews()
        summary.visibility = if (item == null) View.GONE else View.VISIBLE
        if (item != null) {
            summary.put(host.summaryCard(item,overlay=false) { showSummary(null) })
            reveal(summary)
        }
    }
    val resultTitle = label("", 20, ink, true)
    val resultBody = label("", 15, muted)
    val execute = button("실행", navy, white)
    val teach = button("직접 따라하기", "#0C2947", white)
    val teachNote = label("노란 표시를 따라 직접 조작하세요. 샌즈가 단계별로 확인해요.", 13, muted)
    private val shortcuts = col()
    val reject = button("취소",pale,navy)
    val sampleArea = col()
    val status = label("", 14, "#234664").apply {
        background=box("#E4EFFA",14)
        setPadding(px(13),px(11),px(13),px(11))
    }
    val info = label("", 14, muted)
    val getModel = button("모델 파일 가져오기", teal, white)
    val switchMode = button("Gemma 사용", mint)
    val remove = button("저장된 모델 삭제", "#F8EBE8", "#903F35", 14)
    val gpu = CheckBox(host).apply {
        setText(R.string.use_gpu)
        textSize = 15f
        setTextColor(Color.parseColor(ink))
        minimumHeight = px(48)
    }
    val accessibility = button("접근성 설정 열기", mint)
    val accessStatus = label("", 14, muted)
    val measure = label("", 13, muted)
    val warm = button("모델 미리 준비", mint)
    private fun choice(line: String) = CheckBox(host).apply {
        text = line
        textSize = 15f
        setTextColor(Color.parseColor(ink))
        minimumHeight = px(48)
    }
    val vision = choice("창 이미지로 판단하기")
    val listen = choice("작업 중 음성 개입 허용")
    val examples = mutableListOf<View>()
    private val filters = mutableListOf<Button>()

    init {
        scroll.addView(frame, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        frame.put(home)
        frame.put(options)
        options.visibility = View.GONE
        home.put(row().apply {
            put(ImageView(host).apply {
                setImageResource(R.drawable.ic_sanz_badge)
                adjustViewBounds = true
            }, width = px(40))
            put(label("샌즈", 21, navy, true),width=0,weight=1f,gap=10)
            put(routines, width = WRAP_CONTENT)
            put(settings, width = WRAP_CONTENT, gap = 7)
        })
        home.put(col(if (compact) 13 else 17).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.parseColor("#061638"),Color.parseColor("#102A50"),Color.parseColor("#103F58")))
                .apply { cornerRadius = px(24).toFloat() }
            put(row().apply {
                put(col().apply {
                    put(label("무엇을 할까요?",if (compact) 22 else 25,white,true))
                    put(mode,4)
                },width=0,weight=1f)
                if (!compact) addView(SanzWave(host),LinearLayout.LayoutParams(px(94),px(58)))
            })
            put(command, 15)
            put(row().apply {
                put(voice, width = 0, weight = 1f)
                if (!compact) put(wave,width=0,weight=0.94f,gap=8)
                put(check, width = 0, weight = 1.37f, gap = 8)
            }, 10)
            if (compact) {
                wave.background = RippleDrawable(ColorStateList.valueOf(0x20FFFFFF),box("#213C64",14),null)
                put(wave,8)
            }
        }, 16)
        status.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        home.put(status, 10)
        home.put(summary,10)
        result.put(label("작업 미리보기", 13, teal, true))
        result.put(resultTitle, 3)
        result.put(resultBody, 6)
        result.put(controlPicked, 10)
        result.put(teach, 12)
        result.put(teachNote, 5)
        result.put(row().apply {
            put(reject, width = 0, weight = 1f)
            put(execute, width = 0, weight = 1.6f, gap = 10)
        }, 14)
        result.put(row().apply {
            put(revise, width = 0, weight = 1f)
            put(pin, width = 0, weight = 1.6f, gap = 8)
        }, 10)
        result.visibility = View.GONE
        home.put(result, 10)
        sampleArea.put(control, 14)
        sampleArea.put(row().apply {
            put(apps,width=0,weight=1f)
            put(observe,width=0,weight=1f,gap=9)
            put(picture,width=0,weight=1f,gap=9)
        }, 10)
        sampleArea.put(shortcuts)
        sampleArea.put(row().apply {
            put(label("바로 해 보기", 19, ink, true),width=0,weight=1f)
            put(compose,width=WRAP_CONTENT,gap=6)
        }, 14)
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
                put(label(tags[i], 12, teal, true).apply {
                    background = box(mint, 9)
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
        home.put(sampleArea)

        options.put(row().apply {
            put(label("설정", 24, ink, true), width = 0, weight = 1f)
            put(back, width = WRAP_CONTENT)
        })
        options.put(col(18, white).apply {
            put(label("화면 도우미", 19, ink, true))
            put(accessStatus, 6)
            put(label("승인한 작업에서 버튼 누르기, 입력, 스크롤을 수행해요. ‘Gemma로 앱 조작’은 선택한 앱 창을 이미지로 읽고 검색과 화면 이동을 직접 실행해요. 작업 막대의 중지로 끝낼 수 있어요.", 14, muted), 6)
            put(label("화면 동행은 선택한 창만 읽고 질문에 답해요. 버튼 위치 표시 중에는 직접 눌러 주세요.",14,muted),6)
            put(accessibility, 12)
            put(pad, 10)
            put(label("삼성 계산기 등 외부 앱이 없을 때는 내장 계산기를 자동으로 사용해요.", 13, muted))
            put(listen, 8)
            put(label("‘멈춰’, ‘잠깐’, ‘계속’ 또는 새 명령을 말하세요. Gemma 받아쓰기는 최대 60초에 6번, 시스템 인식기는 12초에 한 번 들어요.", 14, muted))
        }, 16)
        options.put(col(18, white).apply {
            put(label("Gemma 4 E2B", 20, ink, true))
            put(info, 8)
            put(getModel, 12)
            put(switchMode, 10)
            put(modelVoice, 6)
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
            put(label("Gemma 모드에서 모델로 받아쓰거나 기기의 한국어 인식기를 사용할 수 있어요. 음성 파일은 16 kHz 모노 PCM 16비트 WAV, 최대 12초입니다. 앱에 인터넷 권한은 없어요.", 14, muted), 6)
        }, 14)
        options.put(label("SANZ  ${BuildConfig.VERSION_NAME}   ·   기기 내 실행", 13, muted), 16)
        host.setContentView(scroll)
    }

    fun revealPreview() = reveal(result)

    private fun reveal(section: View) {
        // Wait until the new review text has been measured, including large type and wrapped titles.
        scroll.viewTreeObserver.addOnPreDrawListener(object : android.view.ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                scroll.viewTreeObserver.removeOnPreDrawListener(this)
                if (section.isShown) {
                    val needed = section.bottom + frame.paddingTop + px(12) - scroll.height
                    val top = section.top + frame.paddingTop - px(6)
                    scroll.scrollTo(0, needed.coerceIn(0,top.coerceAtLeast(0)))
                }
                return true
            }
        })
    }

    fun names(book: RoutineBook, pick: (String) -> Unit) {
        shortcuts.removeAllViews()
        val names = book.commands.mapNotNull(book::name).take(3)
        if (names.isEmpty()) return
        shortcuts.put(label("이름으로 부르기", 16, ink, true), 15)
        shortcuts.put(row().apply {
            names.forEachIndexed { i, name ->
                put(button(name, mint, teal, 14).apply {
                    setPadding(px(6), px(8), px(6), px(8))
                    setOnClickListener { pick("$name 루틴") }
                }, width = 0, weight = 1f, gap = if (i == 0) 0 else 7)
            }
        }, 8)
        shortcuts.put(label("‘${names.first()} 루틴’이라고 말해도 돼요.", 13, muted), 5)
    }

    fun showOptions(show: Boolean) {
        options.visibility = if (show) View.VISIBLE else View.GONE
        home.visibility = if (show) View.GONE else View.VISIBLE
        scroll.post { scroll.scrollTo(0, 0) }
    }

    fun lock(value: Boolean, listening: Boolean = false) {
        shortcuts.visibility = if (value) View.GONE else View.VISIBLE
        listOf(command, settings, check, voice, apps, getModel, switchMode, remove, gpu, vision, listen, warm, wave, modelVoice, pad, control, observe, picture, compose, revise, routines, back, accessibility)
            .plus(controlPicked).plus(examples).plus(filters).forEach { control ->
                control.isEnabled = !value || (listening && control === voice)
                control.alpha = if (control.isEnabled) 1f else 0.5f
            }
        voice.text = if (listening) "듣기 중단" else "말하기"
    }
}
