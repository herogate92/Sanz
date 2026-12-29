package kr.s25.hanmadi

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.widget.ImageView
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import kotlin.math.roundToInt

internal fun Context.symbol(res: Int, color: String, dp: Int): Drawable =
    checkNotNull(getDrawable(res)).mutate().apply {
        val side = (dp * resources.displayMetrics.density).roundToInt()
        setBounds(0,0,side,side)
        setTint(Color.parseColor(color))
    }

internal object Palette {
    const val ink = "#101A32"
    const val muted = "#475D7E"
    const val brand = "#235DF3"
    const val link = "#1848BD"
    const val midnight = "#080D1B"
    const val ice = "#E9F1FF"
    const val sky = "#BDD9FF"
    const val white = "#FFFFFF"
}

internal fun Context.px(dp: Int) = (dp * resources.displayMetrics.density).roundToInt()

internal fun Context.rounded(color: String, radius: Int, border: String? = null) =
    GradientDrawable().apply {
        setColor(Color.parseColor(color))
        cornerRadius = px(radius).toFloat()
        if (border != null) setStroke(px(1), Color.parseColor(border))
    }

internal fun Context.orb() = ImageView(this).apply {
    setImageResource(R.drawable.sanz_orb)
    scaleType = ImageView.ScaleType.FIT_CENTER
    importantForAccessibility = ImageView.IMPORTANT_FOR_ACCESSIBILITY_NO
}

/** Resolve the halo and ribbon paths only when the window changes size. */
internal class SanzSurface(context: Context, private val kind: Kind, rounded: Boolean = true) : Drawable() {
    enum class Kind { NIGHT, SHELF, CHAT }
    private val radius = if (rounded) context.px(32).toFloat() else 0f
    private val shape = Path()
    private val wave = Path()
    private val sheen = Path()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private lateinit var gradient: Shader
    private lateinit var highlight: Shader

    private var offset = 0
    private var extra = 0

    /** Share a continuous background across a scrolling panel and its fixed input. */
    fun join(above: Int = 0, below: Int = 0) {
        if (above == offset && below == extra) return
        offset = above
        extra = below
        onBoundsChange(bounds)
        invalidateSelf()
    }

    override fun onBoundsChange(bounds: Rect) {
        val w = bounds.width().toFloat().coerceAtLeast(1f)
        val h = (bounds.height() + offset + extra).toFloat().coerceAtLeast(1f)
        val colors = when (kind) {
            Kind.NIGHT -> listOf("#080D1B","#0A132C","#0C1938","#203563")
            Kind.SHELF -> listOf("#E4F6FF","#C8E1FF","#AFBDFF")
            Kind.CHAT -> listOf("#DFEDFF","#F7FAFF","#F2F7FF","#D9E6FF")
        }
        gradient = LinearGradient(0f,0f, if (kind == Kind.NIGHT) 0f else w, h,
            colors.map(Color::parseColor).toIntArray(), null, Shader.TileMode.CLAMP)
        highlight = RadialGradient(w/2,h*.27f, minOf(h*.42f,w*.76f),0xD41A3067.toInt(),0x001A3067, Shader.TileMode.CLAMP)
        shape.reset()
        val r = radius
        shape.addRoundRect(RectF(0f,0f,w,h),floatArrayOf(r,r,r,r,0f,0f,0f,0f),Path.Direction.CW)
        wave.reset()
        val y = if (kind == Kind.CHAT) h*.64f else 0f
        val range = h-y
        wave.moveTo(0f,y+range*.71f)
        wave.cubicTo(w*.35f,y+range*.4f,w*.7f,y+range*.8f,w,y+range*.09f)
        wave.lineTo(w,h)
        wave.lineTo(0f,h)
        wave.close()
        sheen.reset()
        sheen.moveTo(0f,y+range*.92f)
        sheen.cubicTo(w*.4f,y+range*.6f,w*.72f,y+range*.85f,w,y+range*.38f)
        sheen.lineTo(w,y+range*.28f)
        sheen.cubicTo(w*.66f,y+range*.81f,w*.23f,y+range*.50f,0f,y+range*.82f)
        sheen.close()
    }

    override fun draw(canvas: Canvas) {
        if (bounds.isEmpty) return
        val saved = canvas.save()
        canvas.clipRect(bounds)
        canvas.translate(bounds.left.toFloat(),(bounds.top-offset).toFloat())
        paint.color = Color.WHITE
        paint.shader = gradient
        canvas.drawPath(shape,paint)
        if (kind == Kind.NIGHT) {
            paint.shader = highlight
            canvas.drawPath(shape,paint)
        } else {
            canvas.clipPath(shape)
            paint.shader = null
            paint.color = if (kind == Kind.SHELF) 0x38849BFF else 0x18849BFF
            canvas.drawPath(wave,paint)
            paint.color = if (kind == Kind.SHELF) 0x66FFFFFF else 0x44FFFFFF
            canvas.drawPath(sheen,paint)
        }
        canvas.restoreToCount(saved)
    }

    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(filter: android.graphics.ColorFilter?) { paint.colorFilter = filter }
    @Deprecated("Required by Drawable")
    override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
}
