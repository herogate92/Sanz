package kr.s25.hanmadi.pc

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import kr.s25.hanmadi.px
import kotlin.math.roundToInt

/** Phone taps select regions only. The desktop never receives touch events directly. */
internal class DesktopPreview(context: Context):View(context) {
    private var frame: Bitmap?=null
    var desk:Desktop?=null
        private set
    var marks:List<Box> = emptyList()
        set(value) { field=value; invalidate() }
    var onPick: (Int,Int)->Unit={_,_->}
    private val dst=RectF()
    private val brush=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    init {
        setBackgroundColor(Color.rgb(6,13,29))
        contentDescription="PC 화면 · 누른 지점을 후보로 표시합니다"
    }
    fun show(next: Desktop?, bitmap:Bitmap?) {
        frame?.recycle()
        frame=bitmap;desk=next
        invalidate()
    }
    override fun onDraw(canvas:Canvas) {
        val d=desk?:return
        val bitmap=frame?:return
        val scale=minOf(width/d.width.toFloat(),height/d.height.toFloat())
        val x=(width-d.width*scale)/2
        val y=(height-d.height*scale)/2
        dst.set(x,y,width-x,height-y)
        canvas.drawBitmap(bitmap,null,dst,brush)
        marks.forEachIndexed { i,b ->
            val l=x+b.x*scale
            val t=y+b.y*scale
            brush.style=Paint.Style.STROKE
            brush.strokeWidth=context.px(2).toFloat()
            brush.color=Color.rgb(255,201,70)
            canvas.drawRect(l,t,l+b.w*scale,t+b.h*scale,brush)
            brush.style=Paint.Style.FILL
            val r=context.px(10).toFloat()
            canvas.drawCircle(l,t,r,brush)
            brush.color=Color.BLACK
            brush.textAlign=Paint.Align.CENTER
            brush.textSize=r*1.3f
            canvas.drawText((i+1).toString(),l,t+r*.45f,brush)
        }
    }
    private var downX=0f
    private var downY=0f
    override fun onTouchEvent(e: MotionEvent):Boolean {
        val d=desk?:return false
        if(e.action==MotionEvent.ACTION_DOWN){downX=e.x;downY=e.y;return true}
        if(e.action==MotionEvent.ACTION_UP && dst.contains(e.x,e.y) &&
            kotlin.math.abs(e.x-downX)<context.px(8) && kotlin.math.abs(e.y-downY)<context.px(8)) {
            onPick(((e.x-dst.left)*d.width/dst.width()).roundToInt(),((e.y-dst.top)*d.height/dst.height()).roundToInt())
            performClick()
        }
        return true
    }
    override fun performClick(): Boolean { super.performClick();return true }
}
