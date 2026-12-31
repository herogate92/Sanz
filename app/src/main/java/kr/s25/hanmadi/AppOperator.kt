package kr.s25.hanmadi

import android.accessibilityservice.AccessibilityService
import android.app.Activity
import android.app.KeyguardManager
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.widget.Toast
import java.io.File

/** One approved task, one launcher, no global gestures. Only the main thread can dispatch a move. */
class AppOperator(
    private val host: AccessibilityService, private val mission: AppMission,
    private val gpu: Boolean, private val closed: (String, ArticleSummary?) -> Unit
) {
    private val handler = Handler(Looper.getMainLooper())
    private fun now() = SystemClock.elapsedRealtime()
    private val started = now()
    private val duration = ActionDuration(started)
    private var lease = Lease(started)
    private var navigationActions: Int? = null
    private var ranking = false
    private var writing = false
    private val progress = MissionProgress(mission)
    private val excerpts = mutableListOf<String>()
    private var incomplete = false
    private val scene = Scene()
    private var entered = false
    private var ended = false
    private var due = now() + 400
    private var waitForResultsUntil = 0L
    private var deadline = now() + 10_000
    private var stable: AppFrame? = null
    private var recheck: AppFrame? = null
    private var stableSince = 0L
    private var frozen: AppFrame? = null
    private var job: LocalModel.Job? = null
    private var thinkingSince: Long? = null
    private var discarded = 0
    // A cold window capture can take several seconds. The overall lease and live checks still apply.
    private val captureTimeoutMs = 10_000L
    private val bar = ControlBar(host, ::toggle, null) { finish("앱 조작을 중지했어요.") }
    private fun update(status: String) {
        val stage = if (navigationActions == null) "${lease.sent}/${AppMission.LIMIT}" else "자동 읽기"
        bar.update("Gemma · ${mission.app.title.take(12)} · $stage\n$status", lease.paused, false)
    }

    private fun analyzing(seconds: Long) {
        val step = when {
            writing -> "요약문 작성 중"
            ranking -> "전체 핵심 문장 정리 중"
            progress.readingDetail && stable?.let(progress::overlapsEnd) == true -> "마지막 문단 확인 중"
            progress.readingDetail && mission.wholeArticle -> "본문 ${excerpts.size+1}번째 화면 읽는 중"
            progress.readingDetail -> "핵심 문장 고르는 중"
            mission.resultTitle != null && stable?.results == true -> "결과 ${progress.resultScrolls + 1}번째 화면 확인 중"
            else -> "화면 판단 중"
        }
        update("$step · ${seconds}초")
    }

    fun begin(activity: Activity, intent: Intent) {
        check(intent.component?.packageName == mission.app.pkg && AppMission.eligible(mission.app))
        bar.show()
        update("앱 여는 중")
        activity.startActivity(intent)
        LocalModel.prepareControl(File(host.noBackupFilesDir,LocalModel.FILE),host.cacheDir,gpu)
        handler.postDelayed(tick, 200)
    }

    private fun unlocked() = host.getSystemService(PowerManager::class.java).isInteractive &&
        !host.getSystemService(KeyguardManager::class.java).isKeyguardLocked

    private fun read() = host.rootInActiveWindow?.let {
        scanWindow(it) as? MissionReader
    }

    private fun scanWindow(root: android.view.accessibility.AccessibilityNodeInfo) =
        MissionReader.read(root,mission,progress.submitted,progress.readingDetail,progress.articleAnchor,progress.articleEdge,
            progress.firstTitle,progress.previousPosition)

    private val tick = object : Runnable {
        override fun run() {
            if (ended) return
            try { poll() } catch (_: RuntimeException) { finish("대상 화면을 확인할 수 없어 중지했어요.") }
            if (!ended) handler.postDelayed(this,if (job != null || lease.paused) 250 else 200)
        }
    }

    private fun poll() {
        val time = now()
        if (!lease.live(time) || !unlocked()) return finish("시간이 지났거나 기기가 잠겼어요.")
        // Some WebViews update the footer before invalidating the previous text nodes.
        // Request fresh bounds after a page turn without disabling the service cache.
        if (progress.waiting && mission.openDocument && mission.app.pkg == ReadingPosition.READEST &&
            android.os.Build.VERSION.SDK_INT >= 33)
            host.clearCache()
        val root = host.rootInActiveWindow
        if (root != null && root.packageName?.toString() != mission.app.pkg) {
            if (entered || time >= deadline) finish("선택한 앱을 벗어나 중지했어요.")
            return
        }
        if (lease.paused) return
        if (time >= deadline) return finish(when {
            job != null -> "화면 분석 시간이 지났어요."
            progress.articleScrolls > 0 -> "같은 글의 다음 내용을 확인하지 못해 요약을 중단했어요."
            mission.openDocument -> "원하는 글의 맨 위나 책의 첫 쪽을 열고 다시 요청해 주세요."
            progress.readingDetail -> "열린 화면에서 요청한 제목과 본문을 함께 확인하지 못해 요약하지 않았어요."
            progress.waiting && progress.resultScrolls > 0 && progress.history.lastOrNull()?.kind == MoveKind.DOWN ->
                "목록이 더 움직이지 않아 멈췄어요."
            progress.waiting -> "조작 결과를 확인하지 못해 다시 누르지 않았어요."
            else -> "안정된 앱 화면을 찾지 못했어요."
        })
        if (root == null) {
            if (job == null) stable = null
            return
        }
        entered = true
        if (time < due) return
        if (job != null) {
            if (root.windowId != stable?.window) return finish("판단 중 창이 바뀌어 중지했어요.")
            thinkingSince?.let { analyzing((time-it)/1000) }
            return
        }
        val frame = when (val scan = scanWindow(root)) {
            WindowScan.Blocked -> return finish("민감하거나 확인할 수 없는 화면이라 중지했어요.")
            WindowScan.Incomplete -> null
            is MissionReader -> scan.frame
        }
        if (progress.awaitingLaunch(frame)) {
            // Keep the original launch deadline. Require two fresh matching reads before capture.
            if (stable != null) update("앱 화면 기다리는 중")
            stable = null
            return
        }
        if (frame == null && progress.readingDetail) { stable = null; return }
        if (frame == null) return finish("조작 후 화면이 바뀌어 추가 조작을 멈췄어요.")
        if (!frame.sameTarget(stable)) {
            stable = frame
            stableSince = time
            if (progress.articleScrolls > 0) update("본문 ${excerpts.size+1}번째 화면 확인 중")
            else if (progress.readingDetail) update("제목과 본문 확인 중")
            else if (frame.settleMs > 0) update("검색 목록 확인 중")
            return
        }
        if (time - stableSince < frame.settleMs) return
        // An empty page while a search is loading is not a completed search.
        if (time < waitForResultsUntil && !frame.results && !frame.serverError) return
        if (!progress.observed(frame)) return
        if (progress.readingDetail) {
            if (frame.detail == null) return
            if (recheck?.canRereadNews(frame) == false)
                return finish("기사 내용이 바뀌어 요약을 중지했어요.")
            if (recheck?.detail?.limited == false && frame.detail.limited) return
            if (!progress.sameArticle(frame)) return finish("같은 글과 본문 영역을 확인할 수 없어 멈췄어요.")
            val fresh = progress.nextParagraphs(frame) ?: return finish("같은 본문이 반복되어 더 내리지 않았어요.")
            // This transition can happen only once, on the approved title. After it,
            // MissionProgress can issue only a downward scroll in this article.
            if (mission.wholeArticle && navigationActions == null) {
                navigationActions = lease.sent
                lease.end()
                lease = Lease.forArticle(now())
            }
            return decide(frame,fresh)
        }
        progress.completion(frame)?.let { return finish(it) }
        if (lease.sent >= AppMission.LIMIT) return finish("조작 한도에 도달했어요. 현재 화면을 확인하세요.")
        if (frame.choices.isEmpty()) return finish("이 화면에서 사용할 수 있는 버튼이나 스크롤 영역을 찾지 못했어요.")
        decide(frame)
    }

    private fun active(task: LocalModel.Job, token: Long): Boolean {
        if (ended || task !== job || task.cancelled) return false
        if (!lease.canAct(token,now()) || !unlocked() || now() >= deadline) {
            finish("잠금 또는 시간 제한으로 중지했어요.")
            return false
        }
        return true
    }

    // Only the very first image gets a second time slot if Android never replies.
    // Serialize both paths on the main thread. A late first image must never trigger a second decision.
    private fun capture(task: LocalModel.Job, token: Long, frame: AppFrame, initial: Boolean = false,
                        result: (ByteArray?) -> Unit) {
        var pending = true
        val retry = Runnable {
            if (!active(task,token)) return@Runnable
            if (!frame.sameTarget(runCatching { read()?.frame }.getOrNull()))
                return@Runnable finish("화면이 달라져 이미지 확인을 멈췄어요.")
            update("창 이미지 다시 확인 중")
            try { WindowImage.capture(host,frame.window,task,result) }
            catch (_: RuntimeException) { finish("이 앱의 창 이미지를 읽을 수 없어요.") }
        }
        val timeout = Runnable {
            if (pending) {
                pending = false
                retry.run()
            }
        }
        if (initial) handler.postDelayed(timeout,captureTimeoutMs)
        WindowImage.captureOnce(host,frame.window,task) { bytes,error ->
            handler.post {
                if (!pending) { bytes?.fill(0); return@post }
                pending = false
                handler.removeCallbacks(timeout)
                if (WindowImage.temporaryError(error)) handler.postDelayed(retry,650)
                else result(bytes)
            }
        }
    }

    private fun decide(frame: AppFrame, paragraphs: DetailPage? = null) {
        val task = LocalModel.Job()
        job = task
        val token = lease.ticket()
        ranking = false
        writing = false
        val ending = paragraphs != null && progress.nextArticleScroll(frame) == null
        val previous = if (!ending) emptyList() else if (progress.overlapsEnd(frame)) excerpts.dropLast(1)
            else excerpts.toList()
        val prompt = paragraphs?.prompt(single=paragraphs.pane != null) ?:
            MissionPolicy.prompt(mission,frame,progress.history)
        val initial = (navigationActions == null || mission.openDocument) && lease.sent == 0
        deadline = now() + if (initial) 2 * captureTimeoutMs else captureTimeoutMs
        update("창 이미지 확인 중")
        capture(task,token,frame,initial) { bytes ->
            handler.post {
                if (!active(task,token)) { bytes?.fill(0); return@post }
                if (bytes == null) return@post finish("이 앱의 창 이미지를 읽을 수 없어요.")
                val captured = runCatching { read()?.frame }.getOrNull()
                if (!frame.sameTarget(captured)) {
                    bytes.fill(0)
                    return@post discard(frame,captured)
                }
                deadline = now()+55_000
                thinkingSince = now()
                analyzing(0)
                LocalModel.worker.execute {
                    val output = runCatching {
                        val grid = WindowImage.sample(bytes,frame.focus)
                        val answer = LocalModel.infer(File(host.noBackupFilesDir,LocalModel.FILE),
                            host.cacheDir,prompt,gpu,bytes,task,maxTokens=if (frame.detail == null) 8 else 14,appControl=true).code
                        val last = paragraphs?.extract(answer)
                        val highlights = if (ending && last != null) {
                            ArticleDigest.highlights(paragraphs.title,previous + last) { request ->
                                handler.post { if (job === task && !ended) ranking = true }
                                LocalModel.infer(File(host.noBackupFilesDir,LocalModel.FILE),host.cacheDir,
                                    request,gpu,null,task,maxTokens=16,visionReady=true,appControl=true).code
                            }
                        } else null
                        Triple(answer,grid,highlights)
                    }.getOrNull()
                    bytes.fill(0)
                    handler.post answer@{
                        if (!active(task,token)) return@answer
                        thinkingSince = null
                        if (output == null) return@answer finish("Gemma 화면 분석에 실패했어요. 모델과 가속 설정을 확인하세요.")
                        fun review(paragraph: String?) {
                            try { verify(task,token,frame,paragraphs,output.first,output.second,output.third,paragraph) }
                            catch (_: RuntimeException) { finish("화면을 다시 확인할 수 없어요.") }
                        }
                        val last = paragraphs?.extract(output.first)
                        val highlights = output.third
                        if (!ending || last == null || highlights == null) return@answer review(null)
                        val pages = progress.articlePassages + listOf(paragraphs.sentences)
                        val partial = !mission.wholeArticle || incomplete || paragraphs.limited ||
                            paragraphs.pane?.forward != null || paragraphs.edge != null
                        writeSummary(task,token,paragraphs.title,pages,previous + last,highlights,partial,::review)
                    }
                }
            }
        }
    }

    // Only the final reading step can start this separate, text-only turn. Its answer
    // never goes through MissionPolicy. Even a fallback must pass the final window checks.
    private fun writeSummary(selection: LocalModel.Job, token: Long, title: String, pages: List<List<String>>,
                             selected: List<String>, highlights: List<String>, partial: Boolean,
                             review: (String?) -> Unit) {
        val writer = LocalModel.Job()
        job = writer
        writing = true
        thinkingSince = now()
        deadline = now()+50_000
        analyzing(0)
        fun deliver(paragraph: String?) {
            if (!active(writer,token)) return
            writing = false
            thinkingSince = null
            job = selection
            review(paragraph)
        }
        val timeout = Runnable {
            if (job === writer) {
                deliver(null)
                writer.cancel()
            }
        }
        handler.postDelayed(timeout,45_000)
        LocalModel.worker.execute {
            val paragraph = runCatching {
                val source = ArticleNarrative.from(title,pages,selected,highlights,partial) ?: return@runCatching null
                val response = LocalModel.infer(File(host.noBackupFilesDir,LocalModel.FILE),host.cacheDir,
                    source.prompt(),gpu,null,writer,maxTokens=ArticleNarrative.OUTPUT_TOKENS,
                    visionReady=true,appControl=true)
                source.accept(response.code)
            }.getOrNull()
            handler.post {
                handler.removeCallbacks(timeout)
                deliver(paragraph)
            }
        }
    }

    private fun verify(task: LocalModel.Job, token: Long, frame: AppFrame, detail: DetailPage?, code: String,
                       grid: WindowSample, highlights: List<String>?, paragraph: String?) {
        val excerpt = detail?.extract(code)
        if (detail != null && excerpt == null) return finish("핵심 문장을 고르지 못해 요약을 표시하지 않았어요.")
        // The model can only select text on an article. A verified selection allows
        // one reviewed body scroll, never an action decoded from the model response.
        val move = if (detail == null) MissionPolicy.pick(mission,code,frame) else progress.nextArticleScroll(frame)
        if (detail == null && move == null && mission.resultTitle != null && frame.results)
            return finish("Gemma가 다음 동작을 확정하지 못해 항목을 열지 않았어요.")
        if (detail == null && move == null && code.trim() != "DONE") return finish("Gemma가 안전한 다음 동작을 찾지 못했어요.")
        val current = read()?.frame ?: return finish("대상 화면을 확인할 수 없어 중지했어요.")
        if (!frame.sameTarget(current)) return discard(frame,current)
        deadline = now() + captureTimeoutMs
        update(move?.let { it.instruction + " 확인 중" } ?: "결과 확인 중")
        capture(task,token,frame) { bytes ->
            val latest = bytes?.let { runCatching { WindowImage.sample(it,frame.focus) }.getOrNull() }
            bytes?.fill(0)
            handler.post {
                if (!active(task,token)) return@post
                try {
                    val reader = read() ?: return@post finish("대상 화면이 달라졌어요.")
                    if (latest == null) return@post finish("창 이미지를 다시 확인할 수 없어 멈췄어요.")
                    if (!grid.matches(latest,scene) || !frame.sameTarget(reader.frame))
                        return@post discard(frame,reader.frame)
                    if (detail != null && excerpt != null) {
                        if (progress.waiting || progress.nextParagraphs(reader.frame) != detail ||
                            progress.articleScrolls != excerpts.size)
                            return@post finish("열린 항목을 다시 확인할 수 없어 요약하지 않았어요.")
                        incomplete = incomplete || detail.limited
                        if (progress.overlapsEnd(frame)) excerpts[excerpts.lastIndex] = excerpt
                        else excerpts.add(excerpt)
                        if (move == null) {
                            val partial = mission.wholeArticle && (incomplete || detail.pane?.forward != null || detail.edge != null)
                            val message = when {
                                progress.keepsGrowing(frame) -> "내용이 계속 추가되어 읽은 부분만 요약했어요."
                                partial -> "읽은 ${excerpts.size}개 화면만 요약했어요."
                                mission.wholeArticle -> "본문 ${excerpts.size}개 화면을 끝까지 읽었어요."
                                paragraph != null -> "상세 화면을 한 문단으로 요약했어요."
                                else -> "상세 화면에서 핵심 문장을 골랐어요."
                            }
                            return@post finish(message,ArticleSummary(mission.app.title,detail.title,
                                excerpts.toList(),frame.window,mission.wholeArticle,partial,highlights ?: excerpts.toList(),paragraph))
                        }
                    }
                    if (move == null) {
                        val message = when {
                            mission.query != null && !frame.results ->
                                "검색 결과를 확인할 수 없어요. 화면을 확인하세요."
                            else -> "Gemma가 목표에 도달했다고 판단했어요. 화면을 확인하세요."
                        }
                        return@post finish(message)
                    }
                    if (!unlocked() || !progress.issue(frame,reader.frame,move) || !lease.consume(token,now()))
                        return@post finish("반복되거나 확인할 수 없는 동작이라 중지했어요.")
                    if (!reader.dispatch(mission,move)) return@post finish("앱이 조작을 받지 않았어요. 다시 시도하지 않았어요.")
                    job = null
                    discarded = 0
                    recheck = null
                    stable = null
                    // Start observing local changes early. Still require two identical fresh
                    // reads, an actual transition and a new image check before any action.
                    val at = now()
                    val submitting = progress.submitted && !progress.readingDetail && move.kind != MoveKind.DOWN
                    waitForResultsUntil = if (submitting) at + 2_500 else 0L
                    due = at + when {
                        // Let the body scroll finish before polling character positions at its edges.
                        progress.articleScrolls > 0 -> 900L
                        submitting || move.kind == MoveKind.DOWN || move.kind == MoveKind.UP -> 400L
                        move.kind == MoveKind.FILL || mission.query != null -> 200L
                        else -> 600L
                    }
                    deadline = at + 7_000
                    if (progress.articleScrolls > 0) update("${excerpts.size}개 화면 읽음 · 다음 본문으로")
                    else if (progress.readingDetail) update("제목과 본문 확인 중")
                    else if (move.kind == MoveKind.DOWN && mission.resultTitle != null)
                        update("목록 내리기 · ${progress.resultScrolls}/${AppMission.RESULT_SCROLLS}")
                    else update(move.instruction + " · 결과 확인 중")
                } catch (_: RuntimeException) { finish("조작을 확인할 수 없어 중지했어요.") }
            }
        }
    }

    private fun discard(before: AppFrame, after: AppFrame?) {
        if (progress.readingDetail) {
            if (!mission.openDocument || !before.canRereadNews(after))
                return finish("요약하는 동안 화면이 바뀌어 결과를 표시하지 않았어요.")
            recheck = before
        }
        thinkingSince = null
        job = null
        stable = null
        if (++discarded > 2) return finish("화면이 계속 달라져 추가 조작을 멈췄어요.")
        update("화면이 바뀌어 다시 확인 중")
        due = now()+600
        deadline = now()+6_000
    }

    private fun toggle() {
        if (ended) return
        val current = runCatching { read()?.frame }.getOrNull()
        if (lease.paused) {
            if (current == null || !current.sameTarget(frozen) || !unlocked() || !lease.live(now()))
                return finish("멈춘 동안 화면이 달라졌어요. 다시 요청하세요.")
            lease.resume()
            duration.resume(now())
            stable = null
            due = now()+550
            deadline = now()+6_000
            update("화면 다시 확인 중")
        } else {
            lease.pause()
            duration.pause(now())
            thinkingSince = null
            job?.cancel()
            job = null
            frozen = current
            update("일시정지")
        }
    }

    fun finish(reason: String, summary: ArticleSummary? = null) {
        if (ended) return
        val elapsed = duration.label(now())
        ended = true
        lease.end()
        handler.removeCallbacks(tick)
        job?.cancel()
        job = null
        bar.close()
        val actions = (navigationActions ?: 0) + lease.sent
        closed("$reason  ·  ${actions}회 조작  ·  $elapsed",summary)
        if (summary == null) Toast.makeText(host,reason,Toast.LENGTH_LONG).show()
    }
}
