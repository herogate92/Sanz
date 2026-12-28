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
    private val ink = "#152C2B"
    private val muted = "#506563"
    private val teal = "#11584E"
    private val mint = "#DDF3EB"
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
            background = RippleDrawable(ColorStateList.valueOf(0x26007868), box(bg, 16), null)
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
    private val frame = col(20)
    val home = col()
    val options = col()
    val settings = button("설정", "#E3ECEB")
    val back = button("돌아가기", "#E3ECEB")
    val mode = label("규칙 모드", 14, teal, true)
    val command = EditText(host).apply {
        hint = "명령을 입력하세요"
        setHintTextColor(Color.parseColor("#61726F"))
        setTextColor(Color.parseColor(ink))
        textSize = 18f
        gravity = Gravity.CENTER_VERTICAL
        setSingleLine(true)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        filters = arrayOf(InputFilter.LengthFilter(Planner.MAX_INPUT))
        setPadding(px(14), px(12), px(14), px(12))
        minHeight = px(60)
        background = box("#F7F9FA", 14, "#CAD9D6")
        isSaveEnabled = false
        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO
    }
    val voice = button("말하기", mint)
    val wave = button("음성 파일", "#EEF4F3", teal, 13)
    val pad = choice("내장 계산기 우선 사용")
    val modelVoice = choice("Gemma로 한국어 받아쓰기")
    val observe = button("화면 동행", "#D7EDE7", teal, 15)
    val picture = button("이미지 질문", "#E2EBF9", "#244978", 15)
    val compose = button("루틴 만들기",white,teal,14)
    val revise = button("순서 편집",white,teal,14)
    val pin = button("내 루틴에 저장", white, teal, 14)
    val routines = button("내 루틴", "#E3ECEB", teal, 14)
    val check = button("명령 확인", teal, white, 16)
    val result = col(18, "#E1F2EC")
    val resultTitle = label("", 20, ink, true)
    val resultBody = label("", 15, muted)
    val execute = button("실행", teal, white)
    val reject = button("취소")
    val sampleArea = col()
    val status = label("", 14, muted)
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
            put(label("샌즈  1.5", 18, ink, true), width = 0, weight = 1f, gap = 10)
            put(routines, width = WRAP_CONTENT)
            put(settings, width = WRAP_CONTENT, gap = 7)
        })
        home.put(label("무엇을 할까요?", 28, ink, true), 15)
        home.put(label("화면에 대해 묻거나 여러 작업을 맡겨 보세요.", 15, muted), 4)
        home.put(col(16, white).apply {
            put(row().apply {
                put(mode, width = 0, weight = 1f)
                put(wave, width = WRAP_CONTENT, gap = 6)
            })
            put(command, 12)
            put(row().apply {
                put(voice, width = 0, weight = 1f)
                put(check, width = 0, weight = 1.4f, gap = 10)
            }, 12)
        }, 20)
        status.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        home.put(status, 10)
        result.put(label("실행할 작업", 13, teal, true))
        result.put(resultTitle, 3)
        result.put(resultBody, 6)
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
        sampleArea.put(row().apply {
            put(observe,width=0,weight=1f)
            put(picture,width=0,weight=1f,gap=9)
        }, 11)
        sampleArea.put(label("앱을 보며 질문하거나 저장한 이미지를 읽을 수 있어요.", 13, muted), 6)
        sampleArea.put(row().apply {
            put(label("바로 해 보기", 18, ink, true),width=0,weight=1f)
            put(compose,width=WRAP_CONTENT,gap=6)
        }, 14)
        val tags = listOf("연습", "계산", "시계", "이동", "연속", "연속", "연속", "시계", "시계",
            "설정", "설정", "사진", "지도", "설정", "설정", "일정", "파일", "앱", "숫자", "설정", "연결")
        val groups = listOf(listOf(0,1,2,3,5), listOf(4,5,6), listOf(2,7,8,11,12,15,16,17,18),
            listOf(3,9,10,13,14,19,20))
        fun filter(which: Int) {
            examples.forEachIndexed { i, v -> v.visibility=if (i in groups[which]) View.VISIBLE else View.GONE }
            filters.forEachIndexed { i,b ->
                b.background = box(if (i==which) teal else white,13)
                b.setTextColor(Color.parseColor(if (i==which) white else teal))
                b.isSelected = i==which
            }
        }
        sampleArea.put(row().apply {
            listOf("추천","연속","앱","설정 예시").forEachIndexed { i,name ->
                val tab=button(name,size=14).apply {
                    setPadding(px(4),px(7),px(4),px(7))
                    setOnClickListener { filter(i) }
                }
                filters.add(tab)
                put(tab,width=0,weight=if(i==3) 1.35f else 1f,gap=if (i==0) 0 else 6)
            }
        },10)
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
                put(label("›", 21, teal, true), width = WRAP_CONTENT, gap = 4)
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
            put(label("승인한 작업 동안 연습장, 계산기, 시계, 밝기 설정에서 화면을 읽고 버튼 누르기, 입력, 스크롤을 수행해요. 작업 막대의 중지로 끝낼 수 있어요.", 14, muted), 6)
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
        options.put(label("SANZ  1.5   ·   Galaxy S25 개인용", 13, muted), 16)
        host.setContentView(scroll)
    }

    fun revealPreview() { scroll.post { scroll.scrollTo(0, 0) } }

    fun showOptions(show: Boolean) {
        options.visibility = if (show) View.VISIBLE else View.GONE
        home.visibility = if (show) View.GONE else View.VISIBLE
        scroll.post { scroll.scrollTo(0, 0) }
    }

    fun lock(value: Boolean, listening: Boolean = false) {
        listOf(command, settings, check, voice, getModel, switchMode, remove, gpu, vision, listen, warm, wave, modelVoice, pad, observe, picture, compose, revise, routines, back, accessibility)
            .plus(examples).plus(filters).forEach { control ->
                control.isEnabled = !value || (listening && control === voice)
                control.alpha = if (control.isEnabled) 1f else 0.5f
            }
        voice.text = if (listening) "듣기 중단" else "말하기"
    }
}
