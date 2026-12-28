package kr.s25.hanmadi

import android.accessibilityservice.AccessibilityService
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo

/** Read only. Collect only visible short button names. The accessibility nodes never leave the scan. */
object VisibleButtons {
    fun collect(root:AccessibilityNodeInfo, width:Int, height:Int):List<Marker> {
        val found=mutableListOf<Marker>()
        val nodes=ArrayDeque<Pair<AccessibilityNodeInfo,Rect?>>()
        nodes.add(root to null)
        var n=0
        while(nodes.isNotEmpty()) {
            val (node,parent)=nodes.removeFirst()
            if(++n+nodes.size+node.childCount>550 || node.isPassword || node.windowId!=root.windowId ||
                node.packageName?.toString()!=root.packageName?.toString()) return emptyList()
            if(!node.isEnabled || node.isEditable) continue
            val target=if(node.isVisibleToUser && node.isClickable) Rect().also {node.getBoundsInScreen(it)} else parent
            if(target!=null && node.isVisibleToUser) {
                val name=listOf(node.text,node.contentDescription)
                    .firstNotNullOfOrNull {it?.toString()?.let(ButtonMap::displayLabel)}
                if(name!=null) {
                    val mark=Marker(name,target.left,target.top,target.right,target.bottom)
                    if(mark.inside(width,height)) found.add(mark)
                }
            }
            for(i in 0 until node.childCount) nodes.add((node.getChild(i) ?: return emptyList()) to target)
        }
        return found.distinct()
    }
}

/** Draw a border around the latest verified bounds. Never receive input, dispatch gestures or click. */
class Pointer(private val host:AccessibilityService) {
    private val wm=host.getSystemService(WindowManager::class.java)
    private val density=host.resources.displayMetrics.density
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply {style=Paint.Style.STROKE}
    private var layer:View?=null
    var marker:Marker?=null
        private set
    private val origin=IntArray(2)
    private val rect=RectF()
    fun show(target:Marker):Boolean {
        clear()
        val view=object: View(host) {
            override fun onDraw(canvas:Canvas) {
                super.onDraw(canvas)
                getLocationOnScreen(origin)
                rect.set((target.left-origin[0]).toFloat(),(target.top-origin[1]).toFloat(),
                    (target.right-origin[0]).toFloat(),(target.bottom-origin[1]).toFloat())
                rect.inset(density*3,density*3)
                val radius=12*density
                paint.color=Color.parseColor("#17342F")
                paint.strokeWidth=density*5
                canvas.drawRoundRect(rect,radius,radius,paint)
                paint.color=Color.parseColor("#FFD666")
                paint.strokeWidth=density*3
                canvas.drawRoundRect(rect,radius,radius,paint)
            }
        }.apply { importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO }
        val params=WindowManager.LayoutParams(-1,-1,WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,PixelFormat.TRANSLUCENT).apply {
            gravity=Gravity.TOP or Gravity.START
        }
        if(runCatching {wm.addView(view,params)}.isFailure) return false
        layer=view
        marker=target
        return true
    }
    fun clear() {
        layer?.let { runCatching {wm.removeViewImmediate(it)} }
        layer=null
        marker=null
    }
}
