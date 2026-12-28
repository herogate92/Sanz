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

class ControlBar(private val host: AccessibilityService, toggle: () -> Unit, speak: () -> Unit, stop: () -> Unit) {
    private fun px(n: Int) = (n * host.resources.displayMetrics.density).toInt()
    private val wm = host.getSystemService(WindowManager::class.java)
    private val row = LinearLayout(host).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(px(12), px(4), px(4), px(4))
        background = shape("#143733")
        elevation = px(6).toFloat()
    }
    private fun shape(hex: String) = GradientDrawable().apply {
        cornerRadius = px(14).toFloat()
        setColor(Color.parseColor(hex))
    }
    private val title = TextView(host).apply {
        setTextColor(Color.WHITE)
        setTypeface(typeface, Typeface.BOLD)
        textSize = 13f
        maxLines = 2
        ellipsize = android.text.TextUtils.TruncateAt.END
        row.addView(this, LinearLayout.LayoutParams(0, -2, 1f))
    }
    private fun button(label: String, bg: String, fn: () -> Unit) = Button(host, null, 0).apply {
        text = label
        textSize = 13f
        setTextColor(Color.WHITE)
        setTypeface(typeface, Typeface.BOLD)
        gravity = Gravity.CENTER
        background = shape(bg)
        minimumHeight = px(48)
        setOnClickListener { fn() }
        row.addView(this, LinearLayout.LayoutParams(px(62), -2).apply { marginStart = px(4) })
    }
    private val pause = button("일시정지", "#28534D", toggle)
    private val mic = button("말하기", "#286058", speak)
    private val cancel = button("중지", "#A33635", stop)

    fun show() {
        val params = WindowManager.LayoutParams(-1, -2, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP
            y = px(4)
        }
        wm.addView(row, params)
    }

    fun update(label: String, paused: Boolean, listening: Boolean) {
        val line = (if (listening) "듣는 중 · " else "") + label
        if (title.text != line) title.text = line
        val next = if (paused) "계속" else "일시정지"
        if (pause.text != next) pause.text = next
    }

    fun close() { if (row.isAttachedToWindow) runCatching { wm.removeViewImmediate(row) } }
}
