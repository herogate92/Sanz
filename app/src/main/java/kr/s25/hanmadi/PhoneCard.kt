package kr.s25.hanmadi

import android.accessibilityservice.AccessibilityService
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Not focusable. Reading the target again on approval still returns the app's window. */
internal class PhoneCard(private val host: AccessibilityService) {
    private val wm = host.getSystemService(WindowManager::class.java)
    private var view: View? = null
    private var preview: android.graphics.Bitmap? = null
    private fun dp(v: Int) = (host.resources.displayMetrics.density*v).toInt()
    val visible get() = view != null
    fun close() {
        view?.let { runCatching { wm.removeViewImmediate(it) } }
        view = null
        preview?.recycle()
        preview = null
    }
    fun show(title: String, body: String, action: String, reject: String, no: () -> Unit, yes: () -> Unit,
             target: android.graphics.Bitmap? = null) {
        close()
        preview = target
        val panel = LinearLayout(host).apply {
            orientation=LinearLayout.VERTICAL
            background=GradientDrawable().apply { setColor(Color.WHITE); cornerRadius=dp(19).toFloat() }
            setPadding(dp(16),dp(14),dp(16),dp(12))
            elevation=dp(7).toFloat()
        }
        fun line(value:String,bold:Boolean) = TextView(host).apply {
            text=value
            textSize=if (bold) 17f else 15f
            setTextColor(Color.parseColor(if (bold) "#11285B" else "#243555"))
            if (bold) setTypeface(typeface,android.graphics.Typeface.BOLD)
            setPadding(0,0,0,dp(8))
        }
        panel.addView(line(title,true))
        if (target!=null) panel.addView(ImageView(host).apply {
            setImageBitmap(target)
            scaleType=ImageView.ScaleType.FIT_CENTER
            contentDescription="동작을 표시한 현재 앱 화면"
        },-1,wm.currentWindowMetrics.bounds.height()/3)
        val text = line(body,false)
        val content = ScrollView(host).apply { addView(text) }
        val w = wm.currentWindowMetrics.bounds.width()-dp(26)
        text.measure(View.MeasureSpec.makeMeasureSpec(w-dp(32),View.MeasureSpec.EXACTLY),0)
        panel.addView(content,-1,minOf(text.measuredHeight,wm.currentWindowMetrics.bounds.height()/3))
        val buttons = LinearLayout(host)
        fun button(label:String,primary:Boolean,callback:()->Unit) {
            val b = Button(host,null,0).apply {
                this.text=label
                textSize=15f
                setTextColor(if (primary) Color.WHITE else Color.parseColor("#173C86"))
                background=GradientDrawable().apply {
                    cornerRadius=dp(14).toFloat()
                    setColor(Color.parseColor(if (primary) "#2459E9" else "#E9F1FF"))
                }
                minimumHeight=dp(48)
                filterTouchesWhenObscured=true
                setOnClickListener {
                    if (view === panel) { close(); callback() }
                }
            }
            buttons.addView(b,LinearLayout.LayoutParams(0,-2,1f).apply { if (primary) marginStart=dp(8) })
        }
        button(reject,false,no)
        button(action,true,yes)
        panel.addView(buttons)
        val params = WindowManager.LayoutParams(w,-2,WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_SECURE,PixelFormat.TRANSLUCENT).apply {
            gravity=Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y=dp(14)
        }
        wm.addView(panel,params)
        view=panel
    }
}
