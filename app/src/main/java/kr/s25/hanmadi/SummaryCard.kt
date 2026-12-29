package kr.s25.hanmadi

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

data class ArticleSummary(val app: String, val title: String, val excerpts: List<String>, val window: Int,
                          val wholeArticle: Boolean, val partial: Boolean, val highlights: List<String> = excerpts,
                          val paragraph: String? = null)

/** Shared by the temporary result overlay and the one-time return to SANZ. */
internal fun Context.summaryCard(item: ArticleSummary, overlay: Boolean, dismiss: () -> Unit): View {
    fun dp(n: Int) = (resources.displayMetrics.density*n+0.5f).toInt()
    fun shape(color: String, radius: Int) = GradientDrawable().apply {
        cornerRadius = dp(radius).toFloat()
        setColor(Color.parseColor(color))
    }
    fun line(content: String, size: Float, tint: String, bold: Boolean = false) = TextView(this).apply {
        text = content
        textSize = size
        setTextColor(Color.parseColor(tint))
        if (bold) setTypeface(typeface,Typeface.BOLD)
        setLineSpacing(dp(3).toFloat(),1f)
        isSaveEnabled = false
    }
    val card = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(18),dp(12),dp(14),dp(18))
        background = shape("#0B2044",20)
        elevation = dp(5).toFloat()
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        isSaveEnabled = false
        importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS
    }
    val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
    val heading = when {
        item.partial -> "부분 요약"
        item.wholeArticle -> "전체 요약"
        else -> "화면 요약"
    }
    header.addView(line("Gemma  ·  $heading",14f,if (item.partial) "#FFDC96" else "#75F4E9",true).apply {
        setCompoundDrawablesRelative(symbol(R.drawable.ic_sanz_scan,"#75F4E9",20),null,null,null)
        compoundDrawablePadding = dp(8)
    },LinearLayout.LayoutParams(0,-2,1f))
    header.addView(Button(this,null,0).apply {
        text = "닫기"
        textSize = 14f
        contentDescription = "요약 닫기"
        setTextColor(Color.WHITE)
        setTypeface(typeface,Typeface.BOLD)
        gravity = Gravity.CENTER
        minHeight = dp(48)
        background = shape("#243E62",14)
        setOnClickListener { dismiss() }
    },dp(60),-2)
    card.addView(header,-1,-2)
    val content = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0,dp(8),dp(4),0)
    }
    content.addView(line(item.title,20f,"#FFFFFF",true))
    val scope = when {
        item.paragraph == null -> "요약문 대신 원문 발췌"
        item.partial -> "읽은 부분만 요약"
        else -> "한 문단 요약"
    }
    val source = if (item.wholeArticle) "본문 ${item.excerpts.size}개 화면" else "현재 화면"
    content.addView(line("$source  ·  $scope",13f,if (item.partial || item.paragraph == null) "#FFDC96" else "#75F4E9")
        .apply { setPadding(0,dp(5),0,dp(4)) })
    item.paragraph?.let {
        content.addView(line(it,17f,"#F3F8FF").apply {
            setPadding(0,dp(8),0,dp(10))
            setLineSpacing(dp(5).toFloat(),1f)
        })
    }
    val rows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    fun showRows(expanded: Boolean) {
        rows.removeAllViews()
        val texts = if (expanded) item.excerpts else item.highlights
        texts.forEachIndexed { i, excerpt ->
            val row = LinearLayout(this).apply {
                setPadding(0,dp(7),0,dp(9))
                isBaselineAligned = false
            }
            if (texts.size > 1) {
                row.addView(line((i+1).toString(),13f,"#92F4E9",true).apply {
                    gravity = Gravity.CENTER
                    background = shape("#183E55",12)
                    minWidth = dp(24)
                    minHeight = dp(24)
                    contentDescription = if (expanded) "${i+1}번째 화면" else "핵심 ${i+1}"
                },LinearLayout.LayoutParams(-2,-2).apply { marginEnd = dp(10) })
            }
            row.addView(line(excerpt,16f,"#E8F1FF"),LinearLayout.LayoutParams(0,-2,1f))
            rows.addView(row,-1,-2)
        }
    }
    if (item.paragraph == null) showRows(false)
    if (!overlay && (item.paragraph != null || item.excerpts != item.highlights)) {
        content.addView(Button(this,null,0).apply {
            val expand = if (item.wholeArticle) "화면별 발췌 ${item.excerpts.size}개 보기" else "원문 발췌 보기"
            var expanded = false
            text = expand
            textSize = 14f
            gravity = Gravity.CENTER
            minHeight = dp(48)
            setTypeface(typeface,Typeface.BOLD)
            setTextColor(Color.parseColor("#92F4E9"))
            background = shape("#183E55",14)
            setOnClickListener {
                expanded = !expanded
                text = if (!expanded) expand else if (item.paragraph == null) "핵심만 보기" else "발췌 접기"
                if (expanded || item.paragraph == null) showRows(expanded) else rows.removeAllViews()
            }
        },LinearLayout.LayoutParams(-1,-2).apply { topMargin = dp(6); bottomMargin = dp(6) })
    }
    content.addView(rows,-1,-2)
    val note = when {
        item.paragraph == null -> "원문 순서로 표시"
        overlay -> "샌즈에서 원문 발췌를 확인할 수 있어요"
        else -> "AI 요약은 원문과 다를 수 있어요"
    }
    content.addView(line("${item.app}  ·  $note",12f,"#B0C9DD").apply { setPadding(0,dp(4),0,0) })
    // The home screen already scrolls. Give it the full card so every paragraph
    // can be reached in one gesture, even with a large system font.
    if (!overlay) {
        card.addView(content,-1,-2)
        return card
    }
    card.addView(object : ScrollView(this) {
        override fun onMeasure(widthMeasureSpec: Int,heightMeasureSpec: Int) {
            val cap = (resources.displayMetrics.heightPixels * 0.42f).toInt()
            val limit = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) cap
                else minOf(cap,MeasureSpec.getSize(heightMeasureSpec))
            super.onMeasure(widthMeasureSpec,MeasureSpec.makeMeasureSpec(limit,MeasureSpec.AT_MOST))
        }
    }.apply {
        isScrollbarFadingEnabled = false
        addView(content)
    },-1,-2)
    return card
}
