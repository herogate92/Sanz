package kr.s25.hanmadi

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.view.View
import kotlin.math.roundToInt

internal fun Context.symbol(res: Int, color: String, dp: Int): Drawable =
    checkNotNull(getDrawable(res)).mutate().apply {
        val side = (dp * resources.displayMetrics.density).roundToInt()
        setBounds(0,0,side,side)
        setTint(Color.parseColor(color))
    }

/** A static version of the waveform and star on the launcher badge. */
internal class SanzWave(context: Context) : View(context) {
    private val bars = floatArrayOf(4f,9f,5f,18f,26f,13f,7f,17f,38f,52f,29f,15f,7f,12f,6f,4f)
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 3.5f
        strokeCap = Paint.Cap.ROUND
        shader = LinearGradient(0f,0f,106f,0f, intArrayOf(0xFF457CF3.toInt(),0xFF28FCF4.toInt(),
            0xFF82F9FF.toInt()),null,Shader.TileMode.CLAMP)
    }
    private val star = Path().apply {
        moveTo(88f,1f)
        quadTo(89f,12f,99f,13f)
        quadTo(89f,14f,88f,25f)
        quadTo(87f,14f,77f,13f)
        quadTo(87f,12f,88f,1f)
    }
    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
    override fun onDraw(canvas: Canvas) {
        canvas.save()
        canvas.scale(width / 104f, height / 64f)
        bars.forEachIndexed { i,length ->
            val x = 3f + 6.45f * i
            canvas.drawLine(x,35f - length / 2,x,35f + length / 2,ink)
        }
        canvas.drawPath(star,ink)
        canvas.restore()
    }
}
