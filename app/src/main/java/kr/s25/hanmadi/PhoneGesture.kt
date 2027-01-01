package kr.s25.hanmadi

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.view.Display
import android.view.accessibility.AccessibilityWindowInfo
import java.security.MessageDigest
import kotlin.math.abs

/** Last resort for custom views. The approved screenshot, target window and touch path must all agree. */
internal class PhoneGesture private constructor(
    val call: PhoneCall.Gesture, private val area: Rect, private val fingerprint: ByteArray
) {
    private fun x(v:Int) = area.left + v*area.width()/1000f
    private fun y(v:Int) = area.top + v*area.height()/1000f

    fun dispatch(host: AccessibilityService, screen: PhoneScreen, bytes: ByteArray): Boolean {
        if (!fingerprint.contentEquals(digest(bytes)) || bounds(host,screen,call)!=area) return false
        val path=Path().apply {
            moveTo(x(call.x),y(call.y))
            if (call.swipe) lineTo(x(call.endX),y(call.endY))
        }
        val stroke=GestureDescription.StrokeDescription(path,0,if (call.swipe) 430L else 65L)
        val gesture=GestureDescription.Builder().addStroke(stroke).build()
        return host.dispatchGesture(gesture,null,null)
    }

    companion object {
        private fun digest(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)
        private fun bounds(host: AccessibilityService, screen: PhoneScreen, action: PhoneCall.Gesture): Rect? {
            val windows=host.windows
            val target=windows.singleOrNull { it.id==screen.window && it.isActive && it.isFocused &&
                it.displayId==Display.DEFAULT_DISPLAY && it.type==AccessibilityWindowInfo.TYPE_APPLICATION } ?: return null
            val rect=Rect().also(target::getBoundsInScreen)
            if (rect.isEmpty || target.root?.packageName?.toString()!=screen.pkg) return null
            fun x(v:Int) = rect.left + v*rect.width()/1000
            fun y(v:Int) = rect.top + v*rect.height()/1000
            val startX=x(action.x)
            val startY=y(action.y)
            val endX=x(action.endX)
            val endY=y(action.endY)
            val path=Rect(minOf(startX,endX)-2,minOf(startY,endY)-2,maxOf(startX,endX)+3,maxOf(startY,endY)+3)
            for (window in windows) {
                if (window.layer>target.layer && Rect.intersects(path,Rect().also(window::getBoundsInScreen))) return null
            }
            // Never substitute coordinates for a structured button, an editor or a restricted action.
            if (screen.items.any { item ->
                val box=Rect(item.left,item.top,item.right,item.bottom)
                Rect.intersects(path,box) && (item.edit || item.isToggle || PhoneTools.blocked(item) || PhoneTools.isSend(item) ||
                    item.tap && box.contains(startX,startY))
            }) return null
            return rect
        }
        fun prepare(host: AccessibilityService, screen: PhoneScreen, call: PhoneCall.Gesture,
                    bytes: ByteArray): Pair<PhoneGesture,Bitmap>? {
            val area=bounds(host,screen,call) ?: return null
            val bitmap=BitmapFactory.decodeByteArray(bytes,0,bytes.size,BitmapFactory.Options().apply { inMutable=true })
                ?: return null
            val w=bitmap.width
            val h=bitmap.height
            if (abs(w.toDouble()*area.height()-h.toDouble()*area.width()) > maxOf(area.width(),area.height())*2) {
                bitmap.recycle()
                return null
            }
            val canvas=Canvas(bitmap)
            val x=call.x*w/1000f
            val y=call.y*h/1000f
            val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply { style=Paint.Style.STROKE }
            for (outer in listOf(true,false)) {
                paint.color=if (outer) Color.WHITE else Color.RED
                paint.strokeWidth=if (outer) 6f else 3f
                canvas.drawCircle(x,y,14f,paint)
                if (call.swipe) {
                    val ex=call.endX*w/1000f
                    val ey=call.endY*h/1000f
                    canvas.drawLine(x,y,ex,ey,paint)
                    canvas.drawCircle(ex,ey,4f,paint)
                }
            }
            return PhoneGesture(call,area,digest(bytes)) to bitmap
        }
    }
}
