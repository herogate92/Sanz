package kr.s25.hanmadi

import android.accessibilityservice.AccessibilityService
import android.app.Activity
import android.app.KeyguardManager
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/** Open approved destinations, but never dispatch a control, microphone or image request. */
class Walkthrough(
    private val host: AccessibilityService, private val goals: List<Goal>,
    private val targets: List<Pair<String, Intent>>, private val closed: (String) -> Unit
) {
    private val main = Handler(Looper.getMainLooper())
    private val wm = host.getSystemService(WindowManager::class.java)
    private val pointer = Pointer(host)
    private val lease = Lease(SystemClock.elapsedRealtime())
    private var index = 0
    private var coach = Coach(goals.first())
    private var entered: Int? = null
    private var since = 0L
    private var ready = false
    private var ended = false
    private fun dp(n: Int) = (n * host.resources.displayMetrics.density).toInt()
    private fun surface(hex: String) = GradientDrawable().apply {
        setColor(Color.parseColor(hex))
        cornerRadius = dp(14).toFloat()
    }
    private val layout = WindowManager.LayoutParams(-1, -2, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
        PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP; y = dp(4) }
    private val panel = LinearLayout(host).apply {
        gravity = Gravity.CENTER_VERTICAL
        background = surface("#071D38")
        setPadding(dp(12), dp(5), dp(5), dp(5))
    }
    private val caption = TextView(host).apply {
        setTextColor(Color.WHITE)
        textSize = 14f
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        panel.addView(this, LinearLayout.LayoutParams(0, -2, 1f))
    }
    private fun control(label: String, color: String, action: () -> Unit) = Button(host, null, 0).apply {
        text = label
        textSize = 14f
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        minimumHeight = dp(48)
        background = surface(color)
        setOnClickListener { if (!ended) action() }
        panel.addView(this, LinearLayout.LayoutParams(dp(62), -2).apply { marginStart = dp(5) })
    }
    private val toggle = control("잠시 멈춤", "#225072") {
        if (lease.paused) lease.resume() else lease.pause()
        pointer.clear()
        render(if (lease.paused) "잠시 멈췄어요" else "다시 확인 중")
    }
    private val advance = control("다음 앱", "#12665F") {
        try {
            // Check again at the actual tap. A stale completion must not launch the next app.
            if (ready && !lease.paused && observe() == Hint.Done && !ended) {
                if (index == goals.lastIndex) finish("따라하기를 완료했어요.")
                else {
                    ++index
                    coach = Coach(goals[index])
                    launch(null)
                }
            }
        } catch (_: RuntimeException) { finish("다음 화면을 확인하지 못했어요.") }
    }
    private val tick = object : Runnable {
        override fun run() {
            if (ended) return
            try { observe() } catch (_: RuntimeException) { finish("화면을 확인할 수 없어 안내를 마쳤어요.") }
            if (!ended) main.postDelayed(this, 220)
        }
    }

    fun begin(activity: Activity) {
        control("중지", "#A33635") { finish("따라하기를 멈췄어요.") }
        wm.addView(panel, layout)
        launch(activity)
        main.postDelayed(tick, 300)
    }

    private fun launch(activity: Activity?) {
        entered = null
        since = SystemClock.elapsedRealtime()
        pointer.clear()
        render("화면을 여는 중")
        val intent = targets[index].second
        if (activity != null) activity.startActivity(intent)
        else host.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun render(message: String, done: Boolean = false) {
        ready = done
        val step = if (goals.size == 1) "" else "  ${index + 1}/${goals.size}"
        val text = "따라하기$step   ·   ${goals[index].title}\n$message"
        if (caption.text != text) caption.text = text
        toggle.visibility = if (done) View.GONE else View.VISIBLE
        toggle.text = if (lease.paused) "계속" else "잠시 멈춤"
        advance.visibility = if (done) View.VISIBLE else View.GONE
        advance.text = if (index == goals.lastIndex) "마치기" else "다음 앱"
    }

    private fun observe(): Hint {
        val now = SystemClock.elapsedRealtime()
        val pkg = targets[index].first
        if (!lease.live(now) || !host.getSystemService(PowerManager::class.java).isInteractive ||
            host.getSystemService(KeyguardManager::class.java).isKeyguardLocked) {
            finish("안내 시간이 지났거나 화면이 잠겼어요.")
            return Hint.Leave
        }
        val root = host.rootInActiveWindow
        if (root == null || root.packageName?.toString() != pkg || (entered != null && entered != root.windowId)) {
            if (entered != null || now - since > 7_000) finish("대상 화면을 벗어나 안내를 마쳤어요.")
            return Hint.Wait
        }
        if (lease.paused || now - since < 550) return Hint.Wait
        val goal = goals[index]
        val observed = if (goal is Goal.Open) Observed(Page(pkg, root.windowId, emptyList(), stage = "LAUNCHED"), emptyMap())
            else Reader.scan(root, pkg, goal)
        if (observed == null && entered == null && now - since > 7_000) {
            finish("안내할 화면을 찾지 못했어요.")
            return Hint.Leave
        }
        if (observed != null) entered = root.windowId
        val hint = observed?.let { coach.observe(it.page, now) } ?: Hint.Wait
        val area = wm.currentWindowMetrics.bounds
        val mark = (hint as? Hint.Show)?.code?.let { observed?.marker(it, area.width(), area.height()) }
        if (mark != pointer.marker) {
            pointer.clear()
            if (mark != null) {
                layout.gravity = if (mark.top < area.height() / 4) Gravity.BOTTOM else Gravity.TOP
                wm.updateViewLayout(panel, layout)
                pointer.show(mark)
            }
        }
        when (hint) {
            Hint.Done -> render(if (goal is Goal.Math) "계산 결과 ${goal.answer} 확인" else "단계 완료", true)
            Hint.Leave -> finish("화면이 바뀌어 안내를 종료했어요.")
            Hint.Wait -> render("대상 확인 중")
            is Hint.Show -> render(hint.text)
        }
        return hint
    }

    fun finish(reason: String) {
        if (ended) return
        ended = true
        lease.end()
        main.removeCallbacks(tick)
        pointer.clear()
        runCatching { wm.removeViewImmediate(panel) }
        closed(reason)
        Toast.makeText(host, reason, Toast.LENGTH_SHORT).show()
    }
}
