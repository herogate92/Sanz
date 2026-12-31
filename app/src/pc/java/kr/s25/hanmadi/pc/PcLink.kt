package kr.s25.hanmadi.pc

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import android.system.Os
import android.util.Base64
import java.io.File
import java.io.Closeable
import java.util.concurrent.FutureTask
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import org.json.JSONObject

/** Windows invitations are accepted only for an explicit LAN address and a pinned certificate. */
internal class Invitation(val ip: String, val pin: String, val data: ByteArray) {
    init {
        require(PcPolicy.localAddress(ip))
        require(pin.matches(Regex("[0-9a-f]{64}")))
        require(data.size in 128..65536)
    }
    companion object {
        fun parse(bytes: ByteArray): Invitation {
            require(bytes.size in 1..100_000)
            val obj = JSONObject(bytes.toString(Charsets.UTF_8))
            require(obj.getInt("version") == 1)
            return Invitation(obj.getString("ip"), obj.getString("sha256"),
                Base64.decode(obj.getString("invitation"), Base64.DEFAULT))
        }
    }
}

private object PcNative {
    private var loaded = false
    @Synchronized
    fun init(app: Context) {
        if (loaded) return
        val home = File(app.cacheDir, "msra").apply { mkdirs() }
        for (key in listOf("HOME","TMPDIR","XDG_CONFIG_HOME","XDG_CACHE_HOME"))
            Os.setenv(key,home.absolutePath,true)
        Os.setenv("WLOG_LEVEL","ERROR",true)
        app.assets.open("sanzpc-libs.txt").bufferedReader().useLines { lines ->
            lines.filter(String::isNotBlank).forEach {
                require(it.startsWith("lib") && it.endsWith(".so") && '/' !in it)
                System.loadLibrary(it.removePrefix("lib").removeSuffix(".so"))
            }
        }
        loaded = true
    }
    external fun open(file: String, ip: String, password: String, pin: String): Int
    external fun pump(): Long
    external fun pixels(x: Int, y: Int, w: Int, h: Int, stride: Int): IntArray?
    external fun click(x: Int, y: Int): Boolean
    external fun typeDigits(text: String): Boolean
    external fun noteKey(verb: Int): Boolean
    external fun noteLine(text: String): Boolean
    external fun close()
}

internal data class Desktop(val width: Int, val height: Int, val revision: Long)
internal data class Patch(val rect: Box, val colors: IntArray) {
    fun bitmap(): Bitmap = Bitmap.createBitmap(colors,rect.w,rect.h,Bitmap.Config.ARGB_8888)
}
internal class Frame(val desktop: Desktop, val patches: List<Patch>, val time: Long)

/** The network loop keeps consuming updates while LocalModel runs. Only this loop touches FreeRDP. */
internal class PcLink(val app: Context, private val status: (String)->Unit = {}): Closeable {
    private val tasks = LinkedBlockingQueue<FutureTask<*>>(4)
    private val stopped = AtomicBoolean()
    @Volatile var screen: Desktop? = null
        private set
    @Volatile var failure: String? = null
        private set
    private var deadline = 0L
    private val ended = java.util.concurrent.CountDownLatch(1)

    fun start(invite: Invitation, password: String) {
        require(password.matches(Regex("[a-zA-Z0-9]{6,64}")))
        check(running.compareAndSet(false,true)) { "다른 연결이 종료될 때까지 기다려 주세요." }
        Thread({
            var active = false
            try {
                status("라이브러리 준비 중")
                PcNative.init(app)
                if(stopped.get()) return@Thread
                val path = File(app.cacheDir,"active.msrcIncident")
                val rc = try {
                    path.writeBytes(invite.data)
                    invite.data.fill(0)
                    status("PC에서 SANZ-Gemma의 연결과 제어 요청을 확인하세요.")
                    PcNative.open(path.absolutePath,invite.ip,password,invite.pin)
                } finally { path.delete() }
                check(rc == 0) { "연결 실패 ($rc) · 초대, 암호, 네트워크를 확인하세요." }
                active = true
                deadline = SystemClock.elapsedRealtime()+300_000
                status("연결됨 · 화면 수신 대기 중")
                while (!stopped.get() && SystemClock.elapsedRealtime() < deadline) {
                    val event = PcNative.pump()
                    check(event >= 0) { "PC 연결이 종료됐어요." }
                    if (event != 0L) screen = Desktop((event shr 16).toInt() and 65535,event.toInt() and 65535,event ushr 32)
                    tasks.poll()?.run()
                }
                if (!stopped.get()) failure = "5분이 지나 연결을 종료했어요."
            } catch (e: Throwable) {
                failure = if (e is IllegalStateException) e.message else "연결 모듈 오류 (" + e.javaClass.simpleName + ")"
                if (kr.s25.hanmadi.BuildConfig.DEBUG) android.util.Log.e("SanzPC","Connection failed",e)
            } finally {
                invite.data.fill(0)
                close()
                if (active) runCatching { PcNative.close() }
                screen = null
                running.set(false)
                ended.countDown()
                status(failure ?: "연결 종료")
            }
        },"sanz-msra").start()
    }

    private fun <T> withFrame(f: (Desktop)->T): T {
        val task = FutureTask {
            check(!stopped.get() && SystemClock.elapsedRealtime() < deadline)
            f(checkNotNull(screen))
        }
        check(!stopped.get() && tasks.offer(task))
        try { return task.get(3, TimeUnit.SECONDS) }
        finally { task.cancel(false) }
    }

    private fun sample(d: Desktop, box: Box, scale: Int = 1): IntArray {
        require(box.inside(d.width,d.height))
        return checkNotNull(PcNative.pixels(box.x,box.y,box.w,box.h,scale))
    }
    fun preview(): Pair<Desktop,Bitmap> = withFrame { d ->
        val s = maxOf(1, (maxOf(d.width,d.height)+1099)/1100)
        val raw = sample(d,Box(0,0,d.width,d.height),s)
        d to Bitmap.createBitmap(raw,d.width/s,d.height/s,Bitmap.Config.ARGB_8888)
    }
    fun capture(rects: List<Box>): Frame = withFrame { d ->
        require(rects.size in 1..6)
        Frame(d,rects.map { Patch(it,sample(d,it)) }, SystemClock.elapsedRealtime())
    }
    fun scene(): PcScene = withFrame { d ->
        var factor=1
        while ((d.width/factor).toLong()*(d.height/factor)>2_200_000) factor++
        PcScene(d.width,d.height,factor,sample(d,Box(0,0,d.width,d.height),factor))
    }
    /** Verify the same pixels used by the model on the receive thread, after pumping updates. */
    fun noteAction(verb: NoteVerb, frame: Frame?, job: kr.s25.hanmadi.LocalModel.Job,
                   line: String = "", point: Pair<Int,Int>? = null): Boolean = withFrame { d ->
        if (frame==null && verb!=NoteVerb.START) return@withFrame false
        if (frame!=null && (!PcPolicy.fresh(frame.time,SystemClock.elapsedRealtime()) ||
                frame.desktop.width!=d.width || frame.desktop.height!=d.height ||
                frame.patches.isEmpty() || !frame.patches.all {
                    PcPolicy.matches(it.colors,sample(d,it.rect))
                })) return@withFrame false
        if (stopped.get() || job.cancelled) return@withFrame false
        when(verb) {
            NoteVerb.FOCUS -> {
                val (x,y)=point?:return@withFrame false
                val r=frame!!.patches.first().rect
                x in r.x until r.x+r.w && y in r.y until r.y+r.h && PcNative.click(x,y)
            }
            NoteVerb.WRITE -> NotePolicy.valid(line) && PcNative.noteLine(line)
            else -> PcNative.noteKey(verb.id)
        }
    }
    /** A proposal is single use. Revalidate all displayed choices on a fresh pump before input. */
    fun execute(plan: Proposal): Boolean = withFrame { d ->
        if (!plan.consume() || !PcPolicy.fresh(plan.frame.time,SystemClock.elapsedRealtime()) ||
            plan.frame.desktop.width!=d.width || plan.frame.desktop.height!=d.height) return@withFrame false
        if (!plan.frame.patches.all { PcPolicy.matches(it.colors,sample(d,it.rect)) }) return@withFrame false
        if (stopped.get()) return@withFrame false
        when (val op = plan.action) {
            is Operation.Click -> {
                val rect = plan.frame.patches[op.index].rect
                PcNative.click(rect.x+rect.w/2,rect.y+rect.h/2)
            }
            is Operation.Digits -> PcNative.typeDigits(op.value)
        }
    }
    fun awaitClosed() = ended.await(8,TimeUnit.SECONDS)
    override fun close() {
        stopped.set(true)
        while(true) (tasks.poll() ?: break).cancel(false)
    }
    companion object {
        private val running = AtomicBoolean()
        internal fun prepare(context: Context) = PcNative.init(context)
    }
}
