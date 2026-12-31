package kr.s25.hanmadi

import android.accessibilityservice.AccessibilityService
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Not focusable. Reading the target again on approval still returns the app's window. */
internal class PhoneCard(private val host: AccessibilityService, private val onVisibility: (Boolean) -> Unit) {
    private val wm = host.getSystemService(WindowManager::class.java)
    private var view: View? = null
    private var preview: android.graphics.Bitmap? = null
    private fun dp(v: Int) = (host.resources.displayMetrics.density*v).toInt()
    val visible get() = view != null
    fun close() {
        view?.let {
            runCatching { wm.removeViewImmediate(it) }
            onVisibility(false)
        }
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
        val metrics=wm.currentWindowMetrics
        val insets=metrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
        val w=metrics.bounds.width()-insets.left-insets.right-dp(26)
        val h=metrics.bounds.height()-insets.top-insets.bottom
        val heading=line(title,true).apply { setPadding(0,0,dp(4),0) }
        val fold=Button(host,null,0).apply {
            text="접기"
            textSize=14f
            setTextColor(Color.parseColor("#1848BD"))
            minimumHeight=dp(48)
            minimumWidth=dp(58)
            filterTouchesWhenObscured=true
        }
        val header=LinearLayout(host).apply {
            gravity=Gravity.CENTER_VERTICAL
            addView(heading,LinearLayout.LayoutParams(0,-2,1f))
            addView(fold)
        }
        panel.addView(header,-1,-2)
        val details=LinearLayout(host).apply { orientation=LinearLayout.VERTICAL }
        if (target!=null) details.addView(ImageView(host).apply {
            setImageBitmap(target)
            scaleType=ImageView.ScaleType.FIT_CENTER
            contentDescription="동작을 표시한 현재 앱 화면"
        },-1,h/3)
        details.addView(line(body,false),-1,-2)
        val content = ScrollView(host).apply { addView(details) }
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
        val width=View.MeasureSpec.makeMeasureSpec(w-dp(32),View.MeasureSpec.EXACTLY)
        for (v in listOf(header,details,buttons)) v.measure(width,0)
        val available=(h-dp(108)-header.measuredHeight-buttons.measuredHeight).coerceAtLeast(dp(44))
        panel.addView(content,-1,minOf(details.measuredHeight,available,if(target==null) h/3 else h*2/3))
        panel.addView(buttons,-1,-2)
        val params = WindowManager.LayoutParams(w,-2,WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_SECURE,PixelFormat.TRANSLUCENT).apply {
            gravity=Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y=dp(14)
        }
        // Collapsing never dismisses the request, invokes an approval or extends its deadline.
        fold.setOnClickListener {
            if (view!==panel) return@setOnClickListener
            val collapsed = content.visibility==View.VISIBLE
            content.visibility=if (collapsed) View.GONE else View.VISIBLE
            buttons.visibility=content.visibility
            fold.text=if (collapsed) "펼치기" else "접기"
            heading.text=if (!collapsed) title else if (reject=="취소") "확인 대기" else "작업 보기"
            val pad=if (collapsed) dp(3) else dp(12)
            panel.setPadding(dp(16),pad,dp(12),pad)
            params.width=if (collapsed) minOf(w,dp(182)) else w
            params.gravity=Gravity.BOTTOM or (if (collapsed) Gravity.END else Gravity.CENTER_HORIZONTAL)
            params.x=if (collapsed) dp(10) else 0
            wm.updateViewLayout(panel,params)
        }
        wm.addView(panel,params)
        view=panel
        onVisibility(true)
    }
}
