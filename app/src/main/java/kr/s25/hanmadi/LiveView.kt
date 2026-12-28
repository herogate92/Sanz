package kr.s25.hanmadi

import android.accessibilityservice.AccessibilityService
import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.io.File

data class WatchApp(val pkg: String, val label: String) {
    fun launch(c: Context): Intent? {
        if (!WatchPolicy.eligible(pkg,label)) return null
        if (pkg == Routes.SELF) return Intent(c,PracticeActivity::class.java)
        return c.packageManager.getLaunchIntentForPackage(pkg)?.takeIf { it.component?.packageName == pkg }
    }
    companion object {
        @Suppress("DEPRECATION")
        fun apps(c: Context): List<WatchApp> {
            val pm = c.packageManager
            val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val choices = pm.queryIntentActivities(launcher,0).mapNotNull { info ->
                val pkg = info.activityInfo.packageName
                val label = info.loadLabel(pm).toString().filterNot(Char::isISOControl).take(45)
                if (pkg == Routes.SELF || !WatchPolicy.eligible(pkg,label) || !info.activityInfo.exported) null
                else WatchApp(pkg,label)
            }.distinctBy { it.pkg }.sortedWith(compareBy({ it.pkg !in Routes.clocks },{ it.label }))
            return listOf(WatchApp(Routes.SELF,"도시 연습장")) + choices
        }
    }
}

/** Independent read-only path. A caption can never reach the command planner or the executor. */
class LiveView(
    private val host: AccessibilityService, private val app: WatchApp, private val question: String,
    private val gpu: Boolean, private val closed: (String) -> Unit
) {
    private val handler = Handler(Looper.getMainLooper())
    private val wm = host.getSystemService(WindowManager::class.java)
    private val scene = Scene()
    private val start = SystemClock.elapsedRealtime()
    private var ended = false
    private var paused = false
    private var entered = false
    private var windowId = -1
    private var cut = 0L
    private var grab: LocalModel.Job? = null
    private var inference: LocalModel.Job? = null
    private var missingFrames = 0
    private var requestedAt = 0L
    private var failures = 0
    private var answers = 0
    private var last = ""
    private val ticket=AskTicket(start+CompanionPolicy.SESSION)
    private val pointer=Pointer(host)
    private var pending:Inquiry?=null
    private var returning:Reply?=null
    private var resumeAt=0L
    private var markUntil=0L
    private var followup:String?=null
    private var contextAnswer:String?=null
    private fun buttons(root:AccessibilityNodeInfo):List<Marker> {
        val area=wm.currentWindowMetrics.bounds
        return VisibleButtons.collect(root,area.width(),area.height())
    }
    fun inquiry(id:Long)=pending?.takeIf { !ended && it.id==id && ticket.active(id,SystemClock.elapsedRealtime()) }
    fun answer(id:Long,reply:Reply) {
        val now=SystemClock.elapsedRealtime()
        val session=inquiry(id) ?: return
        if(!ticket.take(id,now)) return
        pending=null
        if(reply==Reply.Stop) return finish("화면 동행을 종료했어요.")
        returning=reply
        contextAnswer=if(reply is Reply.Ask && reply.question==CompanionPolicy.COMPARE) session.earlier else session.previous
        resumeAt=now+460
    }
    private fun ask() {
        if(ended || paused || !entered || pending!=null || returning!=null) return
        try {
            val root=host.rootInActiveWindow
            if(!unlocked() || root==null || root.packageName?.toString()!=app.pkg || root.windowId!=windowId || !inspect(root))
                return finish("같은 화면을 확인할 수 없어 종료했어요.")
            val id=ticket.issue(SystemClock.elapsedRealtime()) ?: return
            pending=Inquiry(id,app.label,ButtonMap.choices(buttons(root)),scene.latest,scene.previousScreen(),start+CompanionPolicy.SESSION)
            reset(keepCaptions=true)
            panel.visibility=android.view.View.GONE
            host.startActivity(Intent(host,InquiryActivity::class.java).putExtra("inquiry",id)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS))
        } catch(_:RuntimeException) { finish("질문 화면을 열 수 없어요.") }
    }
    private fun resumeQuestion(root:AccessibilityNodeInfo,now:Long) {
        val reply=returning ?: return
        returning=null
        if (root.windowId!=windowId || !inspect(root)) return finish("화면이 달라져 동행을 마쳤어요.")
        panel.visibility=android.view.View.VISIBLE
        cut=now
        when(reply) {
            is Reply.Point -> {
                val target=ButtonMap.one(reply.label,buttons(root))
                if(target!=null && pointer.show(target)) {
                    val h=wm.currentWindowMetrics.bounds.height()
                    params.gravity=if(target.top+target.bottom<h) Gravity.BOTTOM else Gravity.TOP
                    wm.updateViewLayout(panel,params)
                    summary.text=host.getString(R.string.marker_shown,target.label)
                    markUntil=now+CompanionPolicy.MARK
                } else {
                    summary.text="이름이 일치하는 버튼 하나를 찾지 못했어요."
                    cut=now+2200
                }
            }
            is Reply.Ask -> {
                followup=reply.question.takeIf(CompanionPolicy::valid)
                summary.text="질문에 맞게 화면을 확인하고 있어요."
            }
            Reply.Return -> summary.text="화면을 다시 확인하고 있어요."
            Reply.Stop -> finish("화면 동행을 종료했어요.")
        }
    }
    private fun dp(n: Int) = (host.resources.displayMetrics.density*n).toInt()
    private val params = WindowManager.LayoutParams(-1,-2, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
        PixelFormat.TRANSLUCENT).apply { gravity=Gravity.TOP; y=dp(6) }
    private val panel = LinearLayout(host).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(14),dp(7),dp(10),dp(10))
        background = GradientDrawable().apply { setColor(Color.parseColor("#103E3A")); cornerRadius=dp(19).toFloat() }
    }
    private val heading = TextView(host).apply { textSize=13f; setTextColor(Color.parseColor("#BDEBDD")); maxLines=2 }
    private val summary = TextView(host).apply { textSize=16f; setTextColor(Color.WHITE); maxLines=6; text="첫 화면을 기다리고 있어요." }
    private fun button(label:String, stop:Boolean=false, fn:()->Unit) = Button(host,null,0).apply {
        text=label; textSize=14f; setTextColor(Color.WHITE); minimumHeight=dp(46)
        gravity=Gravity.CENTER
        background=GradientDrawable().apply {
            setColor(Color.parseColor(if(stop) "#A33635" else "#28645A"))
            cornerRadius=dp(12).toFloat()
        }
        setOnClickListener { fn() }
    }
    private val askButton=button("질문") { ask() }
    private val pause = button("일시정지") {
        paused = !paused
        reset()
        renderPause()
    }
    private fun renderPause() {
        askButton.isEnabled=!paused
        askButton.alpha=if(paused) 0.45f else 1f
        pause.text=if(paused) "계속" else "일시정지"
        summary.text=if(paused) "화면 분석을 멈췄어요." else "화면을 다시 확인하고 있어요."
    }
    fun begin(activity: Activity) {
        check(Build.VERSION.SDK_INT >= 34 && (question.isEmpty() || CompanionPolicy.valid(question)))
        val intent = checkNotNull(app.launch(activity))
        panel.addView(LinearLayout(host).apply {
            gravity=Gravity.CENTER_VERTICAL
            addView(heading,LinearLayout.LayoutParams(0,-2,1f))
            fun add(b:Button,w:Int) { addView(b,LinearLayout.LayoutParams(dp(w),-2).apply { marginStart=dp(5) }) }
            add(askButton,48)
            add(button("이동") {
                params.gravity=if(params.gravity==Gravity.TOP) Gravity.BOTTOM else Gravity.TOP
                runCatching { wm.updateViewLayout(panel,params) }
            },46)
            add(pause,66)
            add(button("중지",true) { finish("화면 동행을 종료했어요.") },48)
        })
        panel.addView(summary,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(6) })
        wm.addView(panel,params)
        activity.startActivity(intent)
        handler.postDelayed(tick,300)
    }

    private fun reset(keepCaptions:Boolean=false) {
        pointer.clear()
        followup=null
        contextAnswer=null
        missingFrames=0
        grab?.cancel()
        grab=null
        inference?.cancel()
        inference=null
        scene.reset(keepCaptions)
        last=""
        failures=0
    }
    private fun unlocked() = host.getSystemService(PowerManager::class.java).isInteractive &&
        !host.getSystemService(KeyguardManager::class.java).isKeyguardLocked
    private fun inspect(root: AccessibilityNodeInfo): Boolean {
        val queue=ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var n=0
        while(queue.isNotEmpty()) {
            val node=queue.removeFirst()
            if (++n+node.childCount+queue.size>550 || node.packageName?.toString()!=app.pkg ||
                node.windowId != root.windowId || node.isPassword) return false
            if (node.isVisibleToUser && (WatchPolicy.blocked(node.text?.toString().orEmpty()) ||
                WatchPolicy.blocked(node.contentDescription?.toString().orEmpty()) ||
                (node.isEditable && node.isFocused && app.pkg!=Routes.SELF && app.pkg !in Routes.calculator))) return false
            for(i in 0 until node.childCount) queue.add(node.getChild(i) ?: return false)
        }
        return true
    }
    private val tick = object: Runnable {
        override fun run() {
            if(ended) return
            try { poll() } catch (_:RuntimeException) { finish("대상 화면을 확인할 수 없어 종료했어요.") }
            if (!ended) handler.postDelayed(this,250)
        }
    }
    private fun poll() {
        val now=SystemClock.elapsedRealtime()
        if (!unlocked() || now-start>=CompanionPolicy.SESSION) return finish("화면 동행을 종료했어요.")
        val title="화면 동행 · ${90-(now-start)/1000}초\n${app.label.take(12)} · ${answers}회"
        if(heading.text!=title) heading.text=title
        if(pending!=null || (returning!=null && now<resumeAt)) return
        val root=host.rootInActiveWindow
        if(returning!=null) {
            if(root==null || root.packageName?.toString()!=app.pkg) {
                if(now-resumeAt>1700 || (root!=null && root.packageName?.toString()!=Routes.SELF))
                    finish("동행할 앱으로 돌아오지 못했어요.")
                return
            }
            resumeQuestion(root,now)
            return
        }
        if(root==null || root.packageName?.toString()!=app.pkg) {
            if(entered || now-start>7_000) finish("동행할 앱을 벗어났어요.")
            return
        }
        entered=true
        if(windowId!=root.windowId) { reset(); windowId=root.windowId; cut=now }
        if(paused || now<cut) return
        val target=pointer.marker
        if(target!=null) {
            if(!inspect(root)) return finish("민감하거나 확인하기 어려운 화면이라 종료했어요.")
            if(now<markUntil && ButtonMap.one(target.label,buttons(root))==target) {
                cut=now+350
                return
            }
            pointer.clear()
            summary.text="화면을 다시 확인하고 있어요."
        }
        if(grab!=null) {
            if(now-requestedAt<3500) return
            grab?.cancel()
            grab=null
            if (++missingFrames>=3) return finish("창 이미지가 도착하지 않아 종료했어요.")
        }
        if(!inspect(root)) return finish("민감하거나 확인하기 어려운 화면이라 종료했어요.")
        cut=now+950
        val shot=LocalModel.Job()
        grab=shot
        requestedAt=now
        WindowImage.capture(host,windowId,shot) { bytes ->
            val grid=bytes?.let { runCatching { brightness(it) }.getOrNull() }
            handler.post {
                if(ended || grab!==shot || paused) { bytes?.fill(0); return@post }
                grab=null
                if(bytes==null || grid==null) {
                    bytes?.fill(0)
                    if(++missingFrames>=3) finish("이 창의 이미지를 읽을 수 없어요.")
                    return@post
                }
                missingFrames=0
                val prior=scene.revision
                val ready=scene.observe(grid)
                if (prior!=scene.revision) {
                    summary.text="화면이 바뀌었어요. 잠시 확인할게요."
                } else if (!ready && inference==null && last.isNotEmpty() && summary.text!=last) summary.text=last
                if(ready && inference==null) describe(bytes) else bytes.fill(0)
            }
        }
    }
    private fun brightness(bytes:ByteArray):IntArray {
        val image=checkNotNull(BitmapFactory.decodeByteArray(bytes,0,bytes.size))
        val small=Bitmap.createScaledBitmap(image,20,32,true)
        val pixels=IntArray(640)
        small.getPixels(pixels,0,20,0,0,20,32)
        if (image!==small) image.recycle()
        small.recycle()
        for(i in pixels.indices) {
            val c=pixels[i]
            pixels[i]=(Color.red(c)*3+Color.green(c)*6+Color.blue(c))/10
        }
        return pixels
    }
    private fun describe(bytes:ByteArray) {
        val job=LocalModel.Job()
        val revision=scene.revision
        inference=job
        summary.setText(R.string.watch_reading)
        val prompt=followup?.let { CompanionPolicy.prompt(it,contextAnswer) } ?: WatchPolicy.prompt(question)
        LocalModel.worker.execute {
            val result=runCatching {
                LocalModel.infer(File(host.noBackupFilesDir,LocalModel.FILE),host.cacheDir,
                    prompt,gpu,bytes,job,maxTokens=80)
            }.getOrNull()
            bytes.fill(0)
            handler.post {
                if(ended || inference!==job || paused) return@post
                inference=null
                if(revision!=scene.revision) return@post
                val safe=runCatching {
                    val live=host.rootInActiveWindow
                    unlocked() && live!=null && live.windowId==windowId && live.packageName?.toString()==app.pkg && inspect(live)
                }.getOrDefault(false)
                if(!safe) { finish("창이 달라져 동행을 종료했어요."); return@post }
                val answer=result?.code?.let(CompanionPolicy::answer)
                if(answer==null) {
                    if(++failures>=2) finish("모델이 화면을 설명하지 못했어요.")
                    else summary.text="화면을 다시 확인하고 있어요."
                } else {
                    scene.sent(answer)
                    ++answers
                    followup=null
                    contextAnswer=null
                    last=answer
                    summary.text=answer
                    failures=0
                }
            }
        }
    }
    fun finish(reason:String) {
        if(ended) return
        ended=true
        pending=null
        returning=null
        ticket.clear()
        reset()
        handler.removeCallbacksAndMessages(null)
        runCatching { wm.removeViewImmediate(panel) }
        closed("$reason  ·  설명 ${answers}회")
        Toast.makeText(host,reason,Toast.LENGTH_SHORT).show()
    }
}
