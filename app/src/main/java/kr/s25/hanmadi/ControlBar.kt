package kr.s25.hanmadi

import android.accessibilityservice.AccessibilityService
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs

/** Only the visible pill owns touches. The unoccupied strip belongs to the underlying app. */
class ControlBar(private val host: AccessibilityService, toggle: () -> Unit, speak: (() -> Unit)?, stop: () -> Unit) {
    private fun px(n: Int) = host.px(n)
    private val wm = host.getSystemService(WindowManager::class.java)
    private val params = WindowManager.LayoutParams(-2,-2,WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
        PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.START }
    private val row = LinearLayout(host).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(px(4),px(3),px(3),px(3))
        background = host.rounded("#101D39",27,"#344F7B")
        elevation = px(5).toFloat()
    }
    // isAttachedToWindow stays false until the first layout pass, so it cannot tell whether the
    // window exists. A launch that fails right after show() must still remove it.
    private var added = false
    private var expanded = false
    private var card = false
    private var right = true
    private var heightFraction = .08f
    private var userPositioned = false
    private var status = ""
    private var shortStatus = "진행"
    private val handle = object : LinearLayout(host) {
        override fun performClick() = super.performClick()
        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (event.actionMasked==MotionEvent.ACTION_UP && !dragging) return performClick()
            return touch(event)
        }
    }.apply {
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = px(48)
        filterTouchesWhenObscured = true
        addView(host.orb(), LinearLayout.LayoutParams(px(34),px(34)))
        row.addView(this,LinearLayout.LayoutParams(0,-2,1f))
    }
    private val title = TextView(host).apply {
        setTextColor(Color.WHITE)
        setTypeface(typeface,Typeface.BOLD)
        textSize = 13f
        ellipsize = android.text.TextUtils.TruncateAt.END
        handle.addView(this,LinearLayout.LayoutParams(0,-2,1f).apply { marginStart=px(3) })
    }
    private fun button(label: String, bg: String, width: Int, fn: () -> Unit) = Button(host,null,0).apply {
        text=label
        textSize=13f
        setTextColor(Color.WHITE)
        setTypeface(typeface,Typeface.BOLD)
        gravity=Gravity.CENTER
        filterTouchesWhenObscured=true
        background=android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x36FFFFFF),
            host.rounded(bg,24),null)
        minimumHeight=px(48)
        setOnClickListener { if (row.isAttachedToWindow) fn() }
        row.addView(this,LinearLayout.LayoutParams(px(width),-2).apply { marginStart=px(3) })
    }
    private val pause = button("일시정지","#254B85",62,toggle)
    private val mic = speak?.let { button("말하기","#2055D9",56,it) }
    private val slop = ViewConfiguration.get(host).scaledTouchSlop
    private var dragging = false
    private var downX = 0f
    private var downY = 0f
    private var startX = 0
    private var startY = 0
    private val rtl get() = row.layoutDirection == View.LAYOUT_DIRECTION_RTL

    init {
        button("중지","#B92D45",48,stop)
        handle.setOnClickListener { expanded=!expanded; layout() }
    }

    private fun touch(event: MotionEvent): Boolean {
        val dx = (event.rawX-downX).toInt()
        val dy = (event.rawY-downY).toInt()
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX=event.rawX; downY=event.rawY
                startX=params.x; startY=params.y
                dragging=false
            }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging && (abs(dx)>slop || abs(dy)>slop)) dragging=true
                if (dragging) move(startX + if (rtl) -dx else dx, startY+dy)
            }
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_UP -> { dragging=false; layout() }
        }
        return true
    }

    /** Work in the same usable area as the non-fullscreen accessibility window. */
    private fun space(): Pair<Int,Int> {
        val metrics=wm.currentWindowMetrics
        val insets=metrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
        return metrics.bounds.width()-insets.left-insets.right to metrics.bounds.height()-insets.top-insets.bottom
    }

    private fun move(x: Int,y: Int) {
        userPositioned=true
        val (w,h)=space()
        val maxX=(w-row.width).coerceAtLeast(0)
        val maxY=(h-row.height).coerceAtLeast(1)
        params.x=x.coerceIn(0,maxX)
        params.y=if (card) minOf(px(32),maxY) else y.coerceIn(0,maxY)
        right=(params.x>maxX/2) != rtl
        if (!card) heightFraction=params.y.toFloat()/maxY
        if (row.isAttachedToWindow) wm.updateViewLayout(row,params)
    }

    private fun layout() {
        handle.contentDescription=if (expanded) "작업 메뉴 접기" else "작업 메뉴 펼치기"
        pause.visibility=if (expanded) View.VISIBLE else View.GONE
        mic?.visibility=pause.visibility
        title.maxLines=if (expanded) 3 else 1
        paint()
        val (w,h)=space()
        params.width=minOf(w-px(12),px(if (expanded) 374 else 130))
        row.measure(View.MeasureSpec.makeMeasureSpec(params.width,View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.AT_MOST))
        params.x=if (right != rtl) w-params.width-px(6) else px(6)
        val maxY=(h-row.measuredHeight).coerceAtLeast(0)
        params.y=if (card) minOf(px(32),maxY) else (heightFraction*maxY).toInt().coerceIn(0,maxY)
        if (row.isAttachedToWindow) wm.updateViewLayout(row,params)
    }

    internal fun avoid(screen: PhoneScreen) {
        if (userPositioned || dragging || expanded || card || !row.isAttachedToWindow || row.height==0) return
        val (w,h)=space()
        val current=BarDock(right,params.y)
        val dock=current.avoid(screen.items,w,h,row.width,row.height,px(6),px(32))
        if (current==dock) return
        right=dock.right
        heightFraction=dock.y.toFloat()/(h-row.height).coerceAtLeast(1)
        layout()
    }

    internal fun steering() { mic?.text="새 지시" }

    internal fun cardVisible(visible: Boolean) {
        card=visible
        if (visible) expanded=false
        if (row.isAttachedToWindow) layout()
    }

    fun show() {
        expanded=false
        layout()
        wm.addView(row,params)
        added=true
    }

    private fun paint() {
        val line=if (expanded) status else if (card) "대기" else shortStatus
        if (title.text.toString()!=line) title.text=line
        if (handle.stateDescription!=status) handle.stateDescription=status
    }

    fun update(label: String, paused: Boolean, listening: Boolean) {
        status=(if (listening) "듣는 중 · " else "")+label
        shortStatus=when {
            paused -> "멈춤"
            listening -> "듣기"
            else -> "진행"
        }
        val next=if (paused) "계속" else "일시정지"
        if (pause.text!=next) pause.text=next
        paint()
    }

    fun close() {
        if (!added) return
        added=false
        runCatching { wm.removeViewImmediate(row) }
    }
}
