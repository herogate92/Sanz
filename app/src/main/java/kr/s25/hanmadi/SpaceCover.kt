package kr.s25.hanmadi

import android.content.Context
import android.graphics.*
import android.graphics.drawable.Drawable

/** Resolution-independent, non-location-specific covers. The left edge stays clear for titles. */
internal class SpaceCover(context: Context, private val index: Int, radius: Int = 18,
                          private val thumb: Boolean = false, private val horizon: Boolean = false) : Drawable() {
    companion object {
        val names = listOf("푸른 물결", "일출", "달빛", "숲", "노을", "궤도")
        private val palettes = listOf(
            "F1F9FF B9E8FF 81CDF5 4789EC 2652C9",
            "FFF6E4 FFE1AD FFB579 ED8266 AC516C",
            "F1EFFF D7CEFF AEA4F8 7973E5 5048B9",
            "E7FCF6 B4F3DF 79DABD 36AC9D 167571",
            "FFF2F5 FFCADB FF9AC0 DD71A2 954F93",
            "F3F2FF CEDCFF 9AABFF 667CF2 3942BD"
        ).map { line -> line.split(" ").map { Color.parseColor("#$it") } }
    }
    private val c = palettes[index]
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val scene = Path()
    private val clip = Path()
    private val round = context.px(radius).toFloat()
    private val height = context.px(115).toFloat()
    private val twilight = LinearGradient(0f,-height,0f,0f,
        intArrayOf(c[3] and 0xffffff, c[3], c[1]),floatArrayOf(0f,.63f,1f),Shader.TileMode.CLAMP)
    private val sky = LinearGradient(0f, 20f, 180f, 90f, c[0], c[1], Shader.TileMode.CLAMP)
    private val veil = LinearGradient(0f, 0f, 145f, 0f,
        intArrayOf(c[0], c[0], c[0] and 0xffffff), floatArrayOf(0f, .35f, 1f), Shader.TileMode.CLAMP)

    override fun onBoundsChange(bounds: Rect) {
        clip.reset()
        clip.addRoundRect(RectF(bounds), round, round, Path.Direction.CW)
    }
    private fun disk(canvas: Canvas, x: Float, y: Float, size: Float, color: Int) {
        paint.color = color
        canvas.drawCircle(x,y,size,paint)
    }
    private fun hill(canvas: Canvas, color: Int, x: Float, y: Float, end: Float) {
        scene.reset()
        scene.moveTo(-1f,101f)
        scene.cubicTo(95f,101f,x,y,181f,end)
        scene.lineTo(181f,101f)
        scene.close()
        paint.color = color
        canvas.drawPath(scene,paint)
    }
    private fun peak(canvas: Canvas, x: Float, y: Float, color: Int) {
        paint.color = color
        scene.reset()
        scene.moveTo(x-68f,101f)
        scene.lineTo(x,y)
        scene.lineTo(x+72f,101f)
        scene.close()
        canvas.drawPath(scene,paint)
    }
    private fun sparkle(canvas: Canvas, x: Float, y: Float, r: Float) {
        paint.color = Color.WHITE
        scene.reset()
        scene.moveTo(x,y-r)
        scene.quadTo(x,y,x+r*.8f,y)
        scene.quadTo(x,y,x,y+r)
        scene.quadTo(x,y,x-r*.8f,y)
        scene.quadTo(x,y,x,y-r)
        canvas.drawPath(scene,paint)
    }
    private fun landscape(canvas: Canvas) {
        val w = bounds.width().toFloat()
        canvas.translate(0f,bounds.height().toFloat())
        paint.shader = twilight
        canvas.drawRect(0f,-height,w,0f,paint)
        paint.shader = null
        val scale = height/115f
        canvas.scale(scale,scale)
        val width = w/scale
        val x = width*.26f
        disk(canvas,x,-38f,24f,0x33fff8dd)
        disk(canvas,x,-38f,18f,0xfffff7e5.toInt())
        if (index == 2) disk(canvas,x-6f,-44f,16f,c[3])
        if (index == 5) {
            canvas.rotate(-23f,x,-38f)
            paint.color = Color.WHITE
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 2f
            canvas.drawArc(x-31f,-46f,x+31f,-30f,-50f,280f,false,paint)
            paint.style = Paint.Style.FILL
            canvas.rotate(23f,x,-38f)
        }
        sparkle(canvas,width*.13f,-68f,3.5f)
        sparkle(canvas,width*.51f,-54f,5f)
        sparkle(canvas,width*.85f,-74f,3f)
        canvas.scale(width/400f,1f)
        for (i in 0..2) {
            val y = -37f+i*12
            scene.reset()
            scene.moveTo(0f,y)
            if (index == 1 || index == 3) {
                scene.lineTo(75f,y-10f+i*8)
                scene.lineTo(135f,y+9f)
                scene.lineTo(245f,y-10f+i*7)
                scene.lineTo(284f,y-3f)
                scene.lineTo(358f,y-28f+i*10)
                scene.lineTo(400f,y-10f)
            } else {
                scene.cubicTo(160f,y+35f-i*26,220f,y-38f+i*32,400f,y-12f+i*4)
            }
            scene.lineTo(400f,0f)
            scene.lineTo(0f,0f)
            scene.close()
            paint.color = c[i+2]
            canvas.drawPath(scene,paint)
        }
    }
    override fun draw(canvas: Canvas) {
        if (bounds.isEmpty) return
        val save = canvas.save()
        canvas.clipPath(clip)
        canvas.translate(bounds.left.toFloat(),bounds.top.toFloat())
        if (horizon) {
            landscape(canvas)
            canvas.restoreToCount(save)
            return
        }
        val h = bounds.height().toFloat()
        val w = bounds.width().toFloat()
        val unit = if (thumb) h/100f else minOf(w/180f,h/100f)
        canvas.scale(unit,unit)
        canvas.translate(w/unit - 180f,h/unit - 100f)
        paint.shader = sky
        canvas.drawRect(180f-w/unit,100f-h/unit,181f,101f,paint)
        paint.shader = null
        val ivory = 0xfffffbe6.toInt()
        when(index) {
            0 -> {
                disk(canvas,145f,41f,28f,0x55ffffff)
                disk(canvas,145f,41f,20f,Color.WHITE)
                hill(canvas,c[2],92f,15f,64f)
                hill(canvas,c[3],151f,28f,84f)
                hill(canvas,c[4],172f,100f,46f)
                sparkle(canvas,114f,28f,6f)
            }
            1 -> {
                disk(canvas,141f,42f,32f,0x66fff8cf)
                disk(canvas,141f,42f,22f,ivory)
                peak(canvas,111f,49f,c[2])
                peak(canvas,175f,39f,c[3])
                hill(canvas,c[4],148f,100f,64f)
            }
            2 -> {
                disk(canvas,142f,40f,25f,ivory)
                disk(canvas,133f,32f,22f,c[1])
                sparkle(canvas,165f,20f,7f)
                sparkle(canvas,114f,53f,4f)
                hill(canvas,c[2],163f,93f,47f)
                hill(canvas,c[3],101f,41f,97f)
                hill(canvas,c[4],170f,86f,64f)
            }
            3 -> {
                disk(canvas,128f,38f,20f,Color.WHITE)
                hill(canvas,c[2],135f,10f,62f)
                hill(canvas,c[3],134f,86f,45f)
                for ((x,y) in listOf(135f to 55f,155f to 32f,173f to 48f)) {
                    paint.color = c[4]
                    for (step in 0..2) {
                        val base = y+step*12
                        scene.reset()
                        scene.moveTo(x,base)
                        scene.lineTo(x+10f+step*2,base+25f)
                        scene.lineTo(x-10f-step*2,base+25f)
                        scene.close()
                        canvas.drawPath(scene,paint)
                    }
                }
                hill(canvas,c[4],165f,77f,70f)
            }
            4 -> {
                disk(canvas,142f,52f,30f,ivory)
                for (i in 0..2) {
                    val y = 54f+16*i
                    paint.color = c[2+i]
                    canvas.drawRect(0f,y,181f,103f,paint)
                    paint.color = 0xbbfff6cd.toInt()
                    canvas.drawRoundRect(124f+5*i,y+3f,158f-5*i,y+5f,1f,1f,paint)
                }
                hill(canvas,c[4],109f,36f,107f)
            }
            else -> {
                disk(canvas,141f,51f,31f,c[2])
                disk(canvas,144f,55f,26f,c[3])
                disk(canvas,148f,60f,20f,c[4])
                canvas.rotate(-25f,140f,50f)
                paint.color = Color.WHITE
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 2.5f
                canvas.drawArc(93f,38f,189f,62f,-47f,277f,false,paint)
                paint.style = Paint.Style.FILL
                disk(canvas,107f,38f,5f,ivory)
                canvas.rotate(25f,140f,50f)
                sparkle(canvas,167f,17f,7f)
                sparkle(canvas,110f,78f,5f)
            }
        }
        if (!thumb) {
            paint.shader = veil
            canvas.drawRect(180f-w/unit,100f-h/unit,181f,101f,paint)
            paint.shader = null
        }
        canvas.restoreToCount(save)
    }
    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(filter: ColorFilter?) { paint.colorFilter = filter }
    @Deprecated("Required by Drawable")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}
