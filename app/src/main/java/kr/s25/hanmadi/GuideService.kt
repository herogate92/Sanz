package kr.s25.hanmadi

import android.accessibilityservice.AccessibilityService
import android.app.Activity
import android.app.KeyguardManager
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import java.io.File
import java.lang.ref.WeakReference

data class Options(val ai: Boolean, val gpu: Boolean, val vision: Boolean, val listen: Boolean)

/** One explicit approval owns one session. All state transitions (including callbacks) run on main. */
class GuideService : AccessibilityService() {
    companion object {
        // Android owns the service and its overlays. The activity only looks up a live connection.
        private var connection: WeakReference<GuideService>? = null
        private val bound get() = connection?.get()
        private var feedback: String? = null
        private fun now() = SystemClock.elapsedRealtime()
        fun available() = bound != null
        /** A task on screen may ask the model at any moment, even while it waits for the user. */
        fun working() = bound?.occupied() == true
        fun takeFeedback() = feedback.also { feedback = null }
        fun takeSummary() = bound?.let { service ->
            service.pendingSummary?.takeIf { now() < service.summaryExpiresAt }.also { service.clearSummary() }
        }
        fun cancel() {
            bound?.hideSummary()
            bound?.run?.finish("작업을 중지했어요.")
            bound?.companionView?.finish("화면 동행을 종료했어요.")
            bound?.walk?.finish("따라하기를 마쳤어요.")
            bound?.operator?.finish("앱 조작을 중지했어요.")
            bound?.agent?.finish("폰 조작을 중지했어요.")
        }
        internal fun phone(host: Activity, task: PhoneTask, catalog: AppCatalog, gpu: Boolean): String? {
            val service = bound ?: return "화면 도우미 연결이 필요해요."
            if (service.occupied()) return "먼저 진행 중인 작업을 중지하세요."
            if (android.os.Build.VERSION.SDK_INT < 34 || !File(host.noBackupFilesDir,LocalModel.FILE).isFile ||
                !AppMission.eligible(task.app) || task.app !in catalog.entries || !PhoneTools.validAction(task.request))
                return "이 요청은 폰 조작으로 실행할 수 없어요."
            val intent = Launchers.intent(host,task.app) ?: return "앱을 다시 선택하세요."
            service.clearSummary()
            feedback = null
            val session = PhoneSession(service,task,catalog,gpu) { result ->
                feedback = result
                service.agent = null
            }
            service.agent = session
            return try { session.begin(host,intent); null } catch (_: RuntimeException) {
                session.finish("앱이나 작업 막대를 열지 못했어요.")
                takeFeedback()
            }
        }
        internal fun phoneInput(id: Long) = bound?.agent?.takeIf { it.awaiting(id) }
        fun control(host: Activity, mission: AppMission, gpu: Boolean): String? {
            val service = bound ?: return "화면 도우미 연결이 필요해요."
            if (service.occupied()) return "진행 중인 작업을 먼저 중지하세요."
            if (android.os.Build.VERSION.SDK_INT < 34 || !File(host.noBackupFilesDir,LocalModel.FILE).isFile ||
                !AppMission.eligible(mission.app)) return "Gemma로 이 앱을 조작할 수 없어요."
            val intent = Launchers.intent(host,mission.app) ?: return "앱을 다시 선택하세요."
            service.clearSummary()
            val session = AppOperator(service,mission,gpu) { message,summary ->
                feedback = message
                service.operator = null
                if (summary != null) service.showSummary(mission.app.pkg,summary)
            }
            feedback = null
            service.operator = session
            return try { session.begin(host,intent); null } catch (_: RuntimeException) {
                session.finish("앱이나 작업 막대를 열지 못했어요.")
                takeFeedback()
            }
        }
        fun teach(host: Activity, goals: List<Goal>): String? {
            val service = bound ?: return "화면 도우미 연결이 필요해요."
            if (service.occupied() || goals.size !in 1..5 || goals.all { it is Goal.Open })
                return "따라하기를 시작할 수 없어요."
            val targets = goals.map { service.target(it) ?: return "${it.title} 화면을 찾지 못했어요." }
            val guide = Walkthrough(service, goals, targets) { message ->
                feedback = message
                service.walk = null
            }
            feedback = null
            service.walk = guide
            return try { guide.begin(host); null } catch (_: RuntimeException) {
                guide.finish("따라하기 화면을 열 수 없어요.")
                takeFeedback()
            }
        }
        fun watch(host: Activity, app: WatchApp, question: String, gpu: Boolean): String? {
            val service = bound ?: return "화면 도우미 연결이 필요해요."
            if (service.occupied()) return "실행 중인 작업을 먼저 종료하세요."
            val view = LiveView(service, app, question, gpu) { message ->
                feedback = message
                service.companionView = null
            }
            service.companionView = view
            return try { view.begin(host); null } catch (_: RuntimeException) {
                view.finish("동행 화면을 열 수 없어요.")
                takeFeedback()
            }
        }
        fun begin(host: Activity, goals: List<Goal>, options: Options): String? {
            val service = bound ?: return "접근성 연결을 확인하세요."
            return service.beginRun(host, goals, options)
        }
        fun inquiry(id:Long):Inquiry? = bound?.companionView?.inquiry(id)
        fun forget(id: Long) { bound?.companionView?.forget(id) }
        fun reply(id:Long,reply:Reply) { bound?.companionView?.answer(id,reply) }
        private fun listening(id: Long) = bound?.run?.takeIf { it.id == id && it.listening }
        fun expectsVoice(id: Long) = listening(id) != null
        fun voiceStop(id: Long) { listening(id)?.finish("음성으로 중지했어요.") }
        fun speechStarted(id: Long) { listening(id)?.pause("음성 확인 중") }
        fun heard(id: Long, words: String?, message: String, again: Boolean) { listening(id)?.interject(words, message, again) }
    }

    private var run: Session? = null
    private var companionView: LiveView? = null
    private var walk: Walkthrough? = null
    private var operator: AppOperator? = null
    private var agent: PhoneSession? = null
    private fun occupied() = run != null || companionView != null || walk != null || operator != null || agent != null
    private val main = Handler(Looper.getMainLooper())
    private var pendingSummary: ArticleSummary? = null
    private var summaryExpiresAt = 0L
    private var summaryView: View? = null
    private val forgetSummary = Runnable { clearSummary() }

    private fun hideSummary() {
        summaryView?.let { view ->
            summaryView = null
            runCatching { getSystemService(WindowManager::class.java).removeViewImmediate(view) }
        }
    }

    private fun clearSummary() {
        main.removeCallbacks(forgetSummary)
        pendingSummary = null
        hideSummary()
    }

    private fun showSummary(pkg: String, item: ArticleSummary) {
        pendingSummary = item
        summaryExpiresAt = now()+120_000
        main.postDelayed(forgetSummary,120_000)
        try {
            val wm = getSystemService(WindowManager::class.java)
            val metrics = wm.currentWindowMetrics
            val insets = metrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.navigationBars() or WindowInsets.Type.displayCutout())
            val gap = (resources.displayMetrics.density*12).toInt()
            val view = summaryCard(item,overlay=true,dismiss=::hideSummary)
            val width = metrics.bounds.width()-2*(gap+maxOf(insets.left,insets.right))
            val params = WindowManager.LayoutParams(width,-2,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT).apply {
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                y = gap+insets.bottom
            }
            wm.addView(view,params)
            summaryView = view
            val until = now() + if (item.excerpts.size > 1) 40_000 else 20_000
            main.postDelayed(object : Runnable {
                override fun run() {
                    if (summaryView !== view) return
                    if (!getSystemService(PowerManager::class.java).isInteractive ||
                        getSystemService(KeyguardManager::class.java).isKeyguardLocked) return clearSummary()
                    val current = runCatching { rootInActiveWindow }.getOrNull()
                    if (now() >= until || current?.windowId != item.window || current.packageName?.toString() != pkg)
                        return hideSummary()
                    main.postDelayed(this,250)
                }
            },250)
        } catch (_: RuntimeException) {
            Toast.makeText(this,"샌즈로 돌아가서 요약을 확인하세요.",Toast.LENGTH_LONG).show()
        }
    }

    override fun onServiceConnected() { connection = WeakReference(this) }
    override fun onInterrupt() { cancel() }
    override fun onTrimMemory(level: Int) { super.onTrimMemory(level); LocalModel.trim(level) }
    override fun onUnbind(intent: Intent): Boolean {
        clearSummary()
        operator?.finish("접근성 연결이 해제됐어요.")
        agent?.finish("접근성 연결이 해제됐어요.")
        walk?.finish("접근성 연결이 해제됐어요.")
        companionView?.finish("접근성 연결이 해제됐어요.")
        run?.finish("접근성 연결이 해제됐어요.")
        if (bound === this) connection = null
        main.removeCallbacksAndMessages(null)
        return super.onUnbind(intent)
    }
    override fun onDestroy() {
        clearSummary()
        operator?.finish("서비스를 종료했어요.")
        agent?.finish("서비스를 종료했어요.")
        walk?.finish("서비스를 종료했어요.")
        companionView?.finish("서비스를 종료했어요.")
        run?.finish("서비스를 종료했어요.")
        if (bound === this) connection = null
        super.onDestroy()
    }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event!=null && (event.eventType==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
                event.eventType==AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED ||
                event.eventType==AccessibilityEvent.TYPE_VIEW_SCROLLED)) {
            agent?.windowChanged(event.packageName?.toString())
        }
        val s = run ?: return
        if (event?.packageName?.toString() == s.pkg && event.eventType != AccessibilityEvent.TYPE_VIEW_CLICKED)
            s.wake()
    }

    private fun target(goal: Goal): Pair<String, Intent>? {
        val launch = when (goal) {
            is Goal.Open -> Launchers.intent(this,goal.target)
            is Goal.Find -> Intent(this, PracticeActivity::class.java)
            is Goal.Scroll -> Intent(Settings.ACTION_DISPLAY_SETTINGS).setPackage(Routes.SETTINGS)
            is Goal.Math, is Goal.Key -> Launchers.calculator(this)
            is Goal.Tab -> Routes.packages(goal).firstNotNullOfOrNull { packageManager.getLaunchIntentForPackage(it) }
        } ?: return null
        val component = launch.resolveActivity(packageManager) ?: return null
        if (component.packageName !in Routes.packages(goal)) return null
        return component.packageName to launch.setComponent(component)
    }

    private fun beginRun(host: Activity, goals: List<Goal>, opts: Options): String? {
        if (occupied() || goals.size !in 1..5) return "진행 중인 작업을 먼저 중지하세요."
        val destinations = goals.map { target(it) ?: return "${it.title}에 필요한 앱을 찾지 못했어요." }
        val s = Session(goals, destinations, opts)
        feedback = null
        run = s
        try {
            s.bar.show()
            if (opts.listen) VoiceWindow.start(host, s.id)
            s.launch(host)
        } catch (_: RuntimeException) {
            s.finish("작업 막대나 대상 앱을 열지 못했어요.")
            return takeFeedback()
        }
        return null
    }

    private inner class Session(
        val tasks: List<Goal>, val targets: List<Pair<String, Intent>>, val opts: Options
    ) {
        val id = SystemClock.elapsedRealtimeNanos()
        private val lease = Lease(now())
        private var index = 0
        private val task get() = tasks[index]
        private val barTask get() = when (task) {
            is Goal.Key, is Goal.Math -> "계산기"
            is Goal.Find -> "도시 연습장"
            else -> task.title
        }
        val pkg get() = targets[index].first
        var listening = opts.listen
        private var count = 0
        private var window: Int? = null
        private var due = 0L
        private var deadline = 0L
        private var pending: Pair<Page, Step.Act>? = null
        private var thinking: LocalModel.Job? = null
        private var frozen: Page? = null
        private var status = "화면 대기"
        private val history = mutableListOf<String>()
        val bar = ControlBar(this@GuideService, { if (lease.paused) resume() else pause("일시정지") },
            { replace(null) }, { finish("중지했어요. 이미 반영된 동작은 유지돼요.") })
        private val tick = Runnable {
            if (run === this) try { poll() } catch (_: RuntimeException) { finish("확인할 수 없는 화면이라 멈췄어요.") }
        }
        private fun post(delay: Long) {
            main.removeCallbacks(tick)
            if (run === this) main.postDelayed(tick, delay)
        }
        fun wake() { if (now() >= due && thinking == null && !lease.paused) post(45) }
        private fun update(line: String = status) {
            status = line
            val stage = if (tasks.size > 1) "${index + 1}/${tasks.size} · " else ""
            bar.update("$stage$line", lease.paused, listening)
        }
        fun launch(host: Activity? = null) {
            count = 0
            window = null
            pending = null
            frozen = null
            due = now() + 950
            deadline = now() + 7_000
            update(barTask)
            val intent = targets[index].second
            if (host != null) host.startActivity(intent)
            else startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            post(200)
        }
        private fun unlocked() = getSystemService(PowerManager::class.java).isInteractive &&
            !getSystemService(KeyguardManager::class.java).isKeyguardLocked

        private fun poll() {
            if (!lease.live(now()) || !unlocked()) return finish("시간이 지났거나 화면이 잠겼어요.")
            val root = rootInActiveWindow
            val current = root?.packageName?.toString()
            if (window != null && (current != pkg || root.windowId != window)) return finish("화면이 바뀌어 중지했어요.")
            if (lease.paused) return post(250)
            if (now() >= deadline) return finish(when {
                thinking != null -> "AI 응답 시간이 지났어요."
                pending != null -> "동작 결과를 확인하지 못했어요. 다시 누르지 않았어요."
                else -> "대상 화면이나 버튼을 확인하지 못했어요."
            })
            if (now() < due || thinking != null || current != pkg) return post(160)
            // Launch-only destinations never enter the screen reader, image or action paths.
            val observed = if (task is Goal.Open) Observed(Page(pkg,root.windowId,emptyList(),stage="LAUNCHED"),emptyMap())
                else Reader.scan(root, pkg, task) ?: return post(180)
            val page = observed.page
            if (window == null) window = page.window
            pending?.let { (before, action) ->
                if (!Guide.verified(task, before, page, action.code, count)) return post(170)
                pending = null
                ++count
                deadline = now() + 4_500
            }
            when (val step = Guide.decide(task, page, count)) {
                is Step.Halt -> finish(step.reason)
                Step.Wait -> post(180)
                Step.Complete -> {
                    history += if (task is Goal.Math) "${task.title} = ${(task as Goal.Math).answer}" else task.title
                    if (index == tasks.lastIndex) return finish("완료 · ${history.joinToString(" → ")}")
                    ++index
                    launch()
                }
                is Step.Act -> {
                    if (!lease.canAct(lease.ticket(), now())) return finish("작업 한도에 도달했어요.")
                    update("${count + 1}단계 · " + when (step.code) {
                        "TYPE" -> "입력"; "SEARCH" -> "목록 검색"; "DOWN" -> "스크롤"; "OPEN" -> "카드 열기"
                        else -> barTask
                    })
                    if (opts.ai) infer(page, step) else act(page, step, step.code, lease.ticket())
                }
            }
        }

        private fun infer(page: Page, step: Step.Act) {
            val job = LocalModel.Job()
            val token = lease.ticket()
            val prompt = Guide.prompt(task, page, count)
            val vision = opts.vision && (task is Goal.Key || task is Goal.Math || task is Goal.Find)
            thinking = job
            deadline = now() + 45_000
            update("${count + 1}단계 · " + if (vision) "이미지 판단" else "Gemma 판단")
            fun send(bytes: ByteArray?) {
                LocalModel.worker.execute {
                    val out = runCatching {
                        check(!job.cancelled && (!vision || bytes != null))
                        LocalModel.infer(File(noBackupFilesDir, LocalModel.FILE), cacheDir, prompt, opts.gpu, bytes, job)
                    }.getOrNull()
                    bytes?.fill(0)
                    main.post {
                        if (run !== this || thinking !== job || job.cancelled) return@post
                        thinking = null
                        if (out == null) finish("로컬 AI가 화면을 판단하지 못했어요.")
                        else try { act(page, step, out.code, token) }
                        catch (_: RuntimeException) { finish("화면을 다시 확인할 수 없어요.") }
                    }
                }
            }
            if (vision) WindowImage.capture(this@GuideService, page.window, job, ::send) else send(null)
            post(150)
        }

        private fun act(page: Page, step: Step.Act, answer: String, token: Long) {
            if (run !== this || !lease.canAct(token, now()) || now() >= deadline || !unlocked())
                return finish("동작 승인이 만료됐어요.")
            val fresh = rootInActiveWindow?.let { Reader.scan(it, pkg, task) } ?: return finish("화면이 사라졌어요.")
            if (!Guide.accepts(answer, step, page, fresh.page) || Guide.decide(task, fresh.page, count) != step)
                return finish("화면 또는 AI 판단이 예상과 달라 멈췄어요.")
            if (!lease.consume(token, now())) return finish("동작 승인이 만료됐어요.")
            pending = page to step
            if (!fresh.dispatch(step.code, task)) return finish("동작이 거절됐어요.")
            update("${count + 1}단계 · 결과 확인")
            due = now() + 875
            deadline = now() + 4_500
            post(180)
        }

        fun pause(message: String) {
            if (run !== this) return
            if (!lease.paused) {
                lease.pause()
                thinking?.cancel()
                thinking = null
                frozen = runCatching { rootInActiveWindow?.let { Reader.scan(it, pkg, task)?.page } }.getOrNull()
            }
            update(message)
            post(150)
        }
        fun resume() {
            if (run !== this || !lease.paused) return
            val current = runCatching { rootInActiveWindow?.let { Reader.scan(it, pkg, task)?.page } }.getOrNull()
            if (current == null || current != frozen || !lease.live(now())) return finish("화면이 달라졌어요. 새로 요청하세요.")
            lease.resume()
            due = now() + 600
            deadline = now() + 5_000
            update("작업 재개")
            post(150)
        }

        fun interject(words: String?, message: String, again: Boolean) {
            listening = again
            if (words == null) {
                if (lease.paused) update("음성 확인 실패")
                else { update(); Toast.makeText(this@GuideService, message, Toast.LENGTH_SHORT).show() }
                return
            }
            when (Speech.interpret(words)) {
                Interjection.STOP -> finish("음성으로 중지했어요.")
                Interjection.PAUSE -> pause("일시정지")
                Interjection.RESUME -> { if (lease.paused) resume() else update() }
                Interjection.REPLACE -> replace(words)
                Interjection.UNKNOWN -> pause("명령 확인 필요")
            }
        }
        private fun replace(words: String?) {
            if (run !== this) return
            finish("이전 작업을 중지했어요.", quiet = true)
            try {
                startActivity(Intent(this@GuideService, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra("handoff", MainActivity.offer(words)))
            } catch (_: RuntimeException) { Toast.makeText(this@GuideService, "샌즈를 다시 열어 주세요.", Toast.LENGTH_SHORT).show() }
        }

        fun finish(reason: String, quiet: Boolean = false) {
            if (run !== this) return
            run = null
            main.removeCallbacks(tick)
            lease.end()
            thinking?.cancel()
            listening = false
            if (opts.listen) VoiceWindow.stop(this@GuideService)
            bar.close()
            feedback = "$reason  ·  ${lease.sent}회 조작"
            if (!quiet) Toast.makeText(this@GuideService, reason, Toast.LENGTH_SHORT).show()
        }
    }
}
