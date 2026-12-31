package kr.s25.hanmadi

import android.animation.ValueAnimator
import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.view.View
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/** The header and the home control share a phase, but only the visible view needs frames. */
internal class OrbView(context: Context, private val motion: OrbMotion, private val small: Boolean = false) :
    View(context) {
    constructor(context: Context) : this(context, OrbMotion())

    private val art = OrbArt(small)
    // Recolour the complete drawing, including its ribbons and halo, even with motion disabled.
    private val mint = Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = ColorMatrixColorFilter(floatArrayOf(
        .88f, .04f, .08f, 0f, 0f,
        .06f, .14f, .88f, 0f, 0f,
        .08f, .46f, .46f, 0f, 0f,
        0f, 0f, 0f, 1f, 0f
    )) }
    private val violet = Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = ColorMatrixColorFilter(floatArrayOf(
        .38f, .06f, .56f, 0f, 0f,
        .15f, .85f, 0f, 0f, 0f,
        0f, 0f, 1f, 0f, 0f,
        0f, 0f, 0f, 1f, 0f
    )) }
    private val signal = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val blue = Paint(Paint.FILTER_BITMAP_FLAG)
    private val bounds = RectF(-180f,-180f,180f,180f)
    // Rasterize the artwork once. The meter, highlights and arcs remain live
    // without tessellating the mesh and filtering a full-size layer per frame.
    private val core by lazy(LazyThreadSafetyMode.NONE) {
        val side = if (small) 144 else 448
        Bitmap.createBitmap(side,side,Bitmap.Config.ARGB_8888).also { bitmap ->
            val c = Canvas(bitmap)
            c.translate(side*.5f,side*.5f)
            c.scale(side/360f,side/360f)
            art.draw(c,OrbMotion())
        }
    }
    private val power = context.getSystemService(PowerManager::class.java)
    private var nextPowerCheck = 0L
    private var frameDelay = 0L
    private var last = 0L
    private var visible = false
    private val next = Runnable { invalidate() }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        // The emulator's GLES 3.0 SwiftShader driver can exit during additive path draws.
        // Rasterize just this view there. Phones and host-GPU emulators keep HW acceleration.
        if (Build.HARDWARE == "ranchu" &&
            context.getSystemService(ActivityManager::class.java).deviceConfigurationInfo.reqGlEsVersion <= 0x30000) {
            setLayerType(LAYER_TYPE_SOFTWARE, null)
        }
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        visible = isVisible
        restart()
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        restart()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(next)
        last = 0L
        super.onDetachedFromWindow()
    }

    fun restart() {
        removeCallbacks(next)
        last = 0L
        nextPowerCheck = 0L
        if (visible) invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val running = visible && hasWindowFocus() && ValueAnimator.areAnimatorsEnabled() &&
            (!small || motion.mode != OrbMotion.Mode.IDLE || motion.thinking + motion.listening + motion.speaking > .01f)
        val now = drawingTime
        if (running && last != 0L) motion.advance((now - last) * .001f)
        last = if (running) now else 0L
        val saved = canvas.save()
        canvas.translate(width * .5f, height * .5f)
        val scale = minOf(width, height) / 360f
        canvas.scale(scale, scale)
        when (motion.mode) {
            OrbMotion.Mode.LISTENING -> drawActive(canvas,mint)
            OrbMotion.Mode.TRANSCRIBING -> drawActive(canvas,violet)
            OrbMotion.Mode.THINKING -> drawActive(canvas,blue)
            else -> art.draw(canvas,motion)
        }
        canvas.restoreToCount(saved)
        removeCallbacks(next)
        if (running) {
            if (now >= nextPowerCheck) {
                val constrained = power.isPowerSaveMode ||
                    power.currentThermalStatus >= PowerManager.THERMAL_STATUS_MODERATE
                frameDelay = OrbMotion.frameDelayMs(motion.mode, display?.refreshRate ?: 60f, constrained)
                nextPowerCheck = now + 2000L
            }
            // Account for drawing time instead of adding it to each frame period.
            postOnAnimationDelayed(next, (frameDelay - (SystemClock.uptimeMillis()-now)).coerceAtLeast(0L))
        }
    }

    private fun drawActive(canvas: Canvas, tone: Paint) {
        val t = motion.phase.toFloat()
        val zoom = 1f + .025f*sin(1.47f*t) + .05f*motion.listening + .105f*motion.level
        val saved = canvas.save()
        canvas.translate(0f,3.4f*sin(.93f*t))
        canvas.scale(zoom,zoom)
        canvas.rotate(8f*sin(.84f*t))
        canvas.drawBitmap(core,null,bounds,tone)
        signal.color = 0xB2D2FFFF.toInt()
        signal.strokeWidth = if (small) 4f else 1.6f
        canvas.drawArc(-98f,-98f,98f,98f,t*68f,24f,false,signal)
        canvas.restoreToCount(saved)
        if (tone !== blue) drawVoiceSignal(canvas)
    }

    private fun drawVoiceSignal(canvas: Canvas) {
        val t = motion.phase.toFloat()
        if (motion.mode == OrbMotion.Mode.TRANSCRIBING) {
            signal.color = 0xFFD5BAFF.toInt()
            signal.strokeWidth = if (small) 6f else 3f
            for (i in 0..2) canvas.drawArc(-117f,-117f,117f,117f,t*110f+i*120f,65f,false,signal)
            return
        }
        val level = motion.level
        signal.color = 0xFF69FFDB.toInt()
        signal.strokeWidth = if (small) 5f else 1.8f + 1.4f*level
        for (i in 0..1) {
            val p = (.56f*t + i*.5f) % 1f
            signal.alpha = ((1f-p)*(135f+110f*level)).toInt()
            canvas.drawCircle(0f,0f,110f+36f*p+13f*level,signal)
        }
        if (small) return
        // A low, steady trace at rest. Only the actual microphone samples raise the bars.
        for (i in -3..3) {
            val x = i*11f
            val amplitude = 4f + (1f-abs(i)*.17f)*(7f + level*(19f+11f*cos(t*9f-i*1.7f)))
            signal.color = 0x88065355.toInt()
            signal.strokeWidth = 8f
            canvas.drawLine(x,-amplitude,x,amplitude,signal)
            signal.color = Color.WHITE
            signal.strokeWidth = 5f
            canvas.drawLine(x,-amplitude,x,amplitude,signal)
        }
    }
}

/** Procedural version of the original 360-unit SANZ artwork. No bitmap deformation. */
private class OrbArt(private val small: Boolean) {
    private val light = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        blendMode = BlendMode.PLUS
    }
    private val shell = Path()
    private val path = Path()
    private fun glow(a: Long, b: Long, c: Long) = RadialGradient(0f,0f,1f,
        intArrayOf(a.toInt(),b.toInt(),c.toInt()),null,Shader.TileMode.CLAMP)
    private val halo = glow(0xA32B49E0,0x416873FF,0x003A8AFF)
    private val sky = glow(0xDE3A8AFF,0x886873FF,0x00192452)
    private val blue = glow(0xDD40EAFF,0x363A8AFF,0x003F66FC)
    private val lilac = glow(0xFFC18BFF,0x716873FF,0x006873FF)
    private val indigo = glow(0xFC020934,0x90080E44,0x00000339)
    private val deep = glow(0xCB011454,0x9005074B,0x00000036)
    private val ice = glow(0xF040EAFF,0x3040EAFF,0x003A8AFF)
    private val pearl = glow(0xFAD7FFFF,0x5240EAFF,0x003A8AFF)
    private val violet = glow(0xEBC18BFF,0x656873FF,0x006873FF)

    private fun Canvas.flare(shader: Shader, x: Float, y: Float, w: Float, h: Float = w,
                             degrees: Float = 0f, intensity: Float = 1f) {
        val layer = save()
        translate(x,y)
        if (degrees != 0f) rotate(degrees)
        scale(w,h)
        light.shader = shader
        light.alpha = (intensity * 255).toInt().coerceIn(0,255)
        drawRect(-1f,-1f,1f,1f,light)
        restoreToCount(layer)
    }

    // Two cubic segments on each edge. Different phases on opposite rails twist the sheet.
    private class Ribbon(val angle: Float, val density: Float, val rail: FloatArray,
                         val span: FloatArray, vararg colors: Long) {
        val tint = LinearGradient(-100f,0f,100f,0f,IntArray(colors.size) { colors[it].toInt() },
            null,Shader.TileMode.CLAMP)
        val points = FloatArray(14)
        fun move(t: Float, amplitude: Float) {
            for (i in 0..6) {
                val k = i * 2
                val wave = t - i * 1.22f
                points[k] = rail[k] + (if (i == 3) 13f else 6f) * sin(wave * .81f) * amplitude
                points[k+1] = rail[k+1] + (if (i == 3) 12f else 18f) * cos(wave) * amplitude
            }
        }
    }
    private val ribbons = arrayOf(
        Ribbon(-17f, .039f,
            floatArrayOf(-116f,-48f, -73f,76f, -39f,89f, 10f,5f, 48f,-55f, 86f,-54f, 119f,-35f),
            floatArrayOf(46f,-138f,22f,-19f,-12f,106f,70f),
            0xFFC18BFF,0xFF6873FF,0xFFC2F4FF,0xFF40EAFF,0xFF3A8AFF),
        Ribbon(29f, .022f,
            floatArrayOf(-122f,-26f, -53f,-116f, -4f,-18f, 17f,23f, 46f,76f, 103f,10f, 115f,-14f),
            floatArrayOf(137f,71f,35f,-32f,-142f,-40f,2f),
            0xFF3A8AFF,0xFF40EAFF,0xFF3A8AFF,0xFF6873FF,0xFFC18BFF),
        Ribbon(-44f, .014f,
            floatArrayOf(-118f,-8f, -45f,96f, 2f,-43f, 45f,-7f, 67f,9f, 86f,31f, 120f,-42f),
            floatArrayOf(-100f,-91f,37f,39f,60f,104f,55f),
            0xFF6873FF,0xFFC18BFF,0xFF6873FF,0xFF40EAFF,0xFF3A8AFF)
    )

    // One indexed draw per surface. Reuse all geometry buffers across frames.
    private class Grid(val columns: Int, rows: Int) {
        val positions = FloatArray(2 * columns * rows)
        val colors = IntArray(columns * rows)
        private val indices = ShortArray(6 * (columns - 1) * (rows - 1)).apply {
            var i = 0
            for (row in 0 until rows - 1) for (col in 0 until columns - 1) {
                val a = row * columns + col
                val b = a + columns
                this[i++] = a.toShort()
                this[i++] = (a + 1).toShort()
                this[i++] = b.toShort()
                this[i++] = b.toShort()
                this[i++] = (a + 1).toShort()
                this[i++] = (b + 1).toShort()
            }
        }
        fun draw(canvas: Canvas, paint: Paint, tint: Shader? = null) {
            paint.shader = tint
            paint.color = Color.WHITE
            canvas.drawVertices(Canvas.VertexMode.TRIANGLES, positions.size, positions, 0,
                if (tint == null) null else positions, 0, colors, 0, indices, 0, indices.size, paint)
            paint.shader = null
        }
    }

    // Tessellate both cubic curves together. Compressing the folds concentrates their light.
    private class RibbonMesh(small: Boolean) {
        private val steps = if (small) 10 else 28
        private val rows = if (small) 6 else 12
        private val columns = 2 * steps + 1
        private val grid = Grid(columns, rows + 3)
        private val density = FloatArray(rows + 1) {
            val v = 2f * it / rows - 1f
            val rim = v * v * v * v
            (.45f + .70f * rim) * (.48f + 2.2f * rim)
        }

        fun draw(canvas: Canvas, ribbon: Ribbon, paint: Paint) {
            val p = ribbon.points
            val s = ribbon.span
            for (col in 0 until columns) {
                val k = if (col < steps) 0 else 3
                val j = k * 2
                val u = (col - (if (k == 0) 0 else steps)).toFloat() / steps
                val v = 1f - u
                val a = v*v*v
                val b = 3f*v*v*u
                val c = 3f*v*u*u
                val d = u*u*u
                val x = a*p[j] + b*p[j+2] + c*p[j+4] + d*p[j+6]
                val y = a*p[j+1] + b*p[j+3] + c*p[j+5] + d*p[j+7]
                val span = a*s[k] + b*s[k+1] + c*s[k+2] + d*s[k+3]
                val dx = v*v*(p[j+2]-p[j]) + 2*u*v*(p[j+4]-p[j+2]) + u*u*(p[j+6]-p[j+4])
                val dy = v*v*(p[j+3]-p[j+1]) + 2*u*v*(p[j+5]-p[j+3]) + u*u*(p[j+7]-p[j+5])
                val width = abs(span * dx) / hypot(dx,dy).coerceAtLeast(1f)
                val opacity = ribbon.density * 150f * 255 / width.coerceAtLeast(6f)
                val fade = 2.1f / width.coerceAtLeast(13f)
                for (row in -1..rows+1) {
                    val i = col + (row + 1) * columns
                    val fraction = when (row) {
                        -1 -> -fade
                        rows + 1 -> 1f + fade
                        else -> row.toFloat() / rows
                    }
                    grid.positions[2*i] = x
                    grid.positions[2*i+1] = y + span * fraction
                    if (row in 0..rows) {
                        val alpha = (opacity * density[row] + .5f).toInt().coerceAtMost(255)
                        grid.colors[i] = (alpha shl 24) or 0xFFFFFF
                    }
                }
            }
            grid.draw(canvas, paint, ribbon.tint)
        }
    }
    private val mesh = RibbonMesh(small)

    private fun sheet(canvas: Canvas, r: Ribbon, t: Float, amp: Float) {
        val layer = canvas.save()
        canvas.rotate(r.angle + (13f + amp * 6f) * sin(t * .73f))
        r.move(t,amp)
        val p = r.points
        val d = r.span
        mesh.draw(canvas,r,light)
        line.shader = r.tint
        line.strokeWidth = if (small) 3f else 1.1f
        line.alpha = (r.density * 1250f).toInt()
        for (a in 0..1) {
            path.rewind()
            path.moveTo(p[0], p[1]+d[0]*a)
            path.cubicTo(p[2],p[3]+d[1]*a, p[4],p[5]+d[2]*a, p[6],p[7]+d[3]*a)
            path.cubicTo(p[8],p[9]+d[4]*a, p[10],p[11]+d[5]*a, p[12],p[13]+d[6]*a)
            canvas.drawPath(path,line)
        }
        line.shader = null
        if (r === ribbons[0]) {
            canvas.flare(pearl,p[6],p[7]+d[3]*.65f,47f,10f,-44f,.74f)
        }
        canvas.restoreToCount(layer)
    }

    private val stars = FloatArray(if (small) 0 else 2 * 570)
    private val seeds = FloatArray(stars.size).apply {
        val random = Random(24561)
        for (i in indices step 2) {
            this[i] = random.nextFloat() * 6.2832f
            val d = random.nextFloat()
            this[i+1] = (random.nextFloat() - .47f) * d * d * 101f
        }
    }

    // The 570 lights rotate at only seven different rates. Precompute their
    // directions and radial phases, then rotate each group once per frame.
    private val directions = FloatArray(stars.size) { i ->
        if (i%2==0) cos(seeds[i]) else sin(seeds[i-1])
    }
    private val waves = FloatArray(stars.size) { i ->
        val j = i - i%2
        val a = 3f*seeds[j]+seeds[j+1]
        if (i%2==0) cos(a) else sin(a)
    }
    private fun particles(t: Float) {
        for (group in 0..6) {
            val a = t*(.095f + .032f*group)
            val x = cos(a)
            val y = sin(a)
            val u = cos(3f*a-t)
            val v = sin(3f*a-t)
            // The first even index whose remainder modulo seven is group.
            for (i in (if(group%2==0) group else group+7) until stars.size step 14) {
                val r = 97f + seeds[i+1] + 7f*(waves[i+1]*u + waves[i]*v)
                stars[i] = (directions[i]*x-directions[i+1]*y)*r
                stars[i+1] = (directions[i]*y+directions[i+1]*x)*r
            }
        }
    }

    private val steps = if (small) 60 else 144
    private val inset = floatArrayOf(-.95f, 0f, .55f, 1.55f, 3.4f, 7f, 13f, 17f)
    private val rim = Grid(steps + 1, inset.size).apply {
        val alphas = intArrayOf(0, 212, 199, 120, 74, 38, 14, 0)
        for (i in colors.indices) colors[i] = (alphas[i / columns] shl 24) or 0x40EAFF
    }
    // The shell and all five rings use the same radial wave. Only their offsets vary.
    private val angles = FloatArray(steps+1) { it * (2*PI/steps).toFloat() }
    private val unitX = FloatArray(steps+1) { cos(angles[it]) }
    private val unitY = FloatArray(steps+1) { sin(angles[it]) }
    private val doubleX = FloatArray(steps+1) { cos(2f*angles[it]) }
    private val doubleY = FloatArray(steps+1) { sin(2f*angles[it]) }
    private val radii = FloatArray(steps+1)
    private fun contour(t: Float, energy: Float, offset: Float, out: Path) {
        val shift = offset*.12f - t*.67f
        val sinShift = offset*sin(shift)
        val cosShift = offset*cos(shift)
        for (i in 0..steps) {
            if (offset == 0f) {
                val a = angles[i]
                radii[i] = 97f + 4f*sin(2*a+.7f+t) + 3.6f*cos(3*a+1.1f-t*.86f) +
                    (1.7f+2.1f*energy)*cos(5*a-.4f+t*1.27f)
            }
            val r = radii[i] + doubleY[i]*cosShift + doubleX[i]*sinShift
            val x = unitX[i]
            val y = unitY[i]
            if (i == 0) out.moveTo(r*x,r*y) else out.lineTo(r*x,r*y)
            if (offset == 0f) for (row in inset.indices) {
                val n = 2 * (row * rim.columns + i)
                rim.positions[n] = (r - inset[row]) * x
                rim.positions[n+1] = (r - inset[row]) * y
            }
        }
        out.close()
    }

    fun draw(c: Canvas, motion: OrbMotion) {
        val t = motion.phase.toFloat()
        val voice = motion.level
        val speech = motion.speaking
        val energy = voice + .35f * motion.listening + .55f * motion.thinking + .5f * speech
        val pulse = sin(t*1.47f)
        val zoom = 1f + .025f*pulse + .05f*motion.listening + .105f*voice + .03f*speech*sin(t*5f)
        c.translate(0f,3.4f*sin(.93f*t))
        c.scale(zoom,zoom)
        val x = cos(t*.78f)
        val y = sin(t*1.12f)
        light.blendMode = BlendMode.SRC_OVER
        c.flare(halo,0f,0f,171f,intensity=.80f+.12f*pulse+.35f*energy)
        c.flare(violet,-45f,74f,91f,39f,-25f,.43f+.15f*x)
        c.flare(ice,59f,-58f,92f,43f,36f,.47f+.14f*y)
        shell.rewind()
        contour(t,energy,0f,shell)
        val inside = c.save()
        c.clipPath(shell)
        c.drawColor(0xFF060F38.toInt())
        c.flare(sky,-12f+19f*y,-80f,150f)
        c.flare(blue,65f,22f+20f*x,105f)
        c.flare(lilac,-65f,55f+13f*y,96f)
        c.flare(indigo,22f+14f*x,60f,88f)
        c.flare(deep,-42f,-20f+14f*y,68f)
        light.blendMode = BlendMode.PLUS
        c.flare(sky,-26f,88f,87f,29f,24f)
        c.flare(violet,-64f+11f*x,61f-9f*y,80f,20f,43f+12f*x,.83f)
        c.flare(ice,52f,-73f,81f,28f,31f,.78f)
        c.flare(ice,77f,-29f+14f*y,61f,31f,41f,.7f)
        val amp = .92f + .58f*energy
        sheet(c,ribbons[2],-t*.85f+1.4f,amp)
        sheet(c,ribbons[1],t*.71f+3.9f,amp)
        sheet(c,ribbons[0],t*1.15f,amp)
        c.flare(ice,66f+5f*y,14f-17f*x,58f,13f,-29f,.56f+.2f*y)
        c.flare(violet,-65f,24f-15f*y,59f,15f,34f,.41f+.2f*x)
        c.restoreToCount(inside)
        rim.draw(c, light)

        // A traveling reflection picks up speed during inference.
        val angle = t * .72f
        val dx = cos(angle)*95f
        val dy = sin(angle)*95f
        c.flare(pearl,dx,dy,33f,12f,angle*57.296f+90f,.5f+.5f*energy)
        c.flare(violet,-dx,-dy,35f,16f,angle*57.296f+90f,.5f)
        if (speech > .01f) {
            // Outward cyan pulses follow spoken words, even on the compact chat orb.
            line.color = 0xFF80F6FF.toInt()
            line.strokeWidth = if (small) 4.5f else 1.65f
            for (i in 0..1) {
                val p = (t*.86f + i*.5f) % 1f
                line.alpha = ((1f-p)*speech*(105f+90f*voice)).toInt()
                c.drawCircle(0f,0f,104f+32f*p,line)
            }
        }
        if (small) return
        line.strokeWidth = .64f
        path.rewind()
        for (i in 1..5) contour(t,energy,i*(2.65f+.86f*energy),path)
        line.color = 0x216296FF
        c.drawPath(path,line)
        particles(t)
        line.strokeWidth = .61f
        line.color = 0x555CA6FF
        c.drawPoints(stars,line)
        line.color = 0x76ACEDFF
        line.strokeWidth = .94f
        c.drawPoints(stars,0,164,line)
    }
}
