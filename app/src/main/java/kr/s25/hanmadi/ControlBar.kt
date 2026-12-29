package kr.s25.hanmadi

import android.accessibilityservice.AccessibilityService
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class ControlBar(private val host: AccessibilityService, toggle: () -> Unit, speak: (() -> Unit)?, stop: () -> Unit) {
    private fun px(n: Int) = (n * host.resources.displayMetrics.density).toInt()
    private val wm = host.getSystemService(WindowManager::class.java)
    private val row = LinearLayout(host).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(px(10), px(5), px(5), px(5))
        background = shape("#0B1530")
        elevation = px(6).toFloat()
        if (resources.configuration.screenWidthDp >= 380 && speak == null)
            addView(host.orb(), LinearLayout.LayoutParams(px(38),px(38)).apply { marginEnd = px(8) })
    }
    private fun shape(hex: String) = GradientDrawable().apply {
        cornerRadius = px(13).toFloat()
        setColor(Color.parseColor(hex))
    }
    private val title = TextView(host).apply {
        setTextColor(Color.WHITE)
        setTypeface(typeface, Typeface.BOLD)
        textSize = 13f
        maxLines = if (resources.configuration.fontScale > 1.15f) 3 else 2
        ellipsize = android.text.TextUtils.TruncateAt.END
        row.addView(this, LinearLayout.LayoutParams(0, -2, 1f))
    }
    private fun button(label: String, bg: String, fn: () -> Unit) = Button(host, null, 0).apply {
        text = label
        textSize = 13f
        setTextColor(Color.WHITE)
        setTypeface(typeface, Typeface.BOLD)
        gravity = Gravity.CENTER
        background = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x36FFFFFF),shape(bg),null)
        minimumHeight = px(48)
        setOnClickListener { fn() }
        row.addView(this, LinearLayout.LayoutParams(px(if(label=="중지") 54 else 67), -2).apply { marginStart = px(5) })
    }
    private val pause = button("일시정지", "#254B85", toggle)
    private val mic = speak?.let { button("말하기", "#2055D9", it) }
    private val cancel = button("중지", "#B63243", stop)

    internal fun steering() { mic?.text = "새 지시" }

    fun show() {
        val params = WindowManager.LayoutParams(wm.currentWindowMetrics.bounds.width() - px(12), -2, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = px(5)
        }
        wm.addView(row, params)
    }

    fun update(label: String, paused: Boolean, listening: Boolean) {
        val line = (if (listening) "듣는 중 · " else "") + label
        if (title.text.toString() != line) {
            val split = line.indexOf('\n')
            title.text = if (split <= 0) line else android.text.SpannableString(line).apply {
                setSpan(android.text.style.ForegroundColorSpan(Color.parseColor("#A6DFFF")),0,split,0)
            }
        }
        val next = if (paused) "계속" else "일시정지"
        if (pause.text != next) pause.text = next
    }

    fun close() { if (row.isAttachedToWindow) runCatching { wm.removeViewImmediate(row) } }
}
