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

/** One foreground, user-approved task. Only the main thread can issue a phone tool. */
internal class PhoneSession(
    private val host: AccessibilityService, initial: PhoneTask, private val apps: AppCatalog,
    private val gpu: Boolean,
    private val closed: (String)->Unit
) {
    var task = initial
        private set
    private var directClock = TabNavigation.clock(initial,apps)
    private val handler = Handler(Looper.getMainLooper())
    private fun now() = SystemClock.elapsedRealtime()
    private val start = now()
    private val duration = ActionDuration(start)
    private val bar = ControlBar(host,::toggle,::input) { finish("작업을 중지했어요.") }
    private val card = PhoneCard(host,bar::cardVisible)
    private val model = File(host.noBackupFilesDir,LocalModel.FILE)
    private var job: LocalModel.Job? = null
    private class Preparation(val request: PhoneTask, val work: LocalModel.Job = LocalModel.Job()) {
        // Both writes and reads occur on the serial model executor.
        var text: PhoneTurn.PreparedText? = null
    }
    private var preparation: Preparation? = null
    private var ended = false
    private var paused = false
    private var inputId: Long? = null
    private var actions = 0
    private var attempts = 0
    private var listReadyBy = 0L
    private var due = start
    private var transition: PhoneTransition? = null
    private var pace: PhonePace? = null
    private var originalPackages: Array<String>? = null
    private var sawLaunch = false

    // Narrow notifications to the user-approved package while this session is
    // active. Polling remains available when the system rejects a filter update.
    private fun watchTarget() {
        sawLaunch=false
        runCatching {
            val info=host.serviceInfo ?: return
            if (originalPackages==null) originalPackages=info.packageNames?.copyOf() ?: return
            info.packageNames=arrayOf(task.app.pkg)
            host.serviceInfo=info
        }
    }
    private fun stopWatching() {
        val previous=originalPackages ?: return
        runCatching {
            val info=host.serviceInfo ?: return
            info.packageNames=previous
            host.serviceInfo=info
            originalPackages=null
        }
    }
    fun windowChanged(pkg: String?) {
        if (ended || pkg!=task.app.pkg || paused || inputId!=null || job!=null || card.visible) return
        if (launchUntil!=0L) {
            if (sawLaunch) return
            sawLaunch=true
            handler.removeCallbacks(tick)
            handler.post(tick)
        } else if (pace?.signal(now())==true) {
            handler.removeCallbacks(tick)
            handler.postDelayed(tick,nextTick())
        }
    }
    private fun settle(delay: Long, before: PhoneScreen, action: PhoneCall) {
        val time=now()
        due=time+delay
        transition=if (draft==null && !market && (action is PhoneCall.Tap || action==PhoneCall.Back))
            PhoneTransition(before,action) else null
        pace=transition?.let {
            val tab=if (action is PhoneCall.Tap)
                (directClock ?: TabNavigation.from(task))?.takeIf { it.target(before)==action.node } else null
            PhonePace(time,due,launch=false,tab=tab,tappedWindow=before.window)
        }
        // Dispatch can finish between polls while the model's 250 ms tick is pending.
        if (pace!=null) {
            handler.removeCallbacks(tick)
            handler.postDelayed(tick,nextTick())
        }
    }
    private fun nextTick(): Long {
        if (job!=null || paused || card.visible || inputId!=null) return 250L
        val time=now()
        if (launchUntil>time) return 100L
        val next=pace?.next ?: due
        // A slow accessibility read can already have consumed the next check's
        // budget. Avoid sleeping another 200 ms before confirming the tab.
        return if (next>time || pace?.confirmingClock==true) (next-time).coerceIn(25L,250L) else 200L
    }
    private var launchUntil = start+10_000L
    private val launchRetry = LaunchRetry()
    private var awaitingRetry = false
    private var missingSince = 0L
    private var confirmationUntil = 0L
    private var outcome: String? = null
    private var correction = ""
    private val history = mutableListOf<String>()
    private var draft: PhoneDraft? = null
    private val rejected = mutableSetOf<PhoneCall>()
    private val earlier = ArrayDeque<String>()
    private var installingUntil = 0L
    private var priorPackages = emptySet<String>()
    private var lastTarget = ""
    private var selection: PhoneEvidence.Selection? = null
    private fun evidence(screen: PhoneScreen) = PhoneEvidence(task.request,screen,selection)
    private var market = false
    private var lastMove: Pair<PhoneScreen,PhoneCall>? = null
    private var state = "앱을 여는 중"
    private var stateSince = start
    private fun status(s: String) {
        state=s
        stateSince=now()
        paint()
    }
    private fun paint() {
        val clock = if (job == null) "" else " · ${(now()-stateSince)/1000}초"
        bar.update("${task.app.title.take(11)} · $actions/24\n$state$clock",paused,false)
    }
    fun begin(activity: Activity, intent: Intent) {
        check(intent.component?.packageName == task.app.pkg)
        market = handlesMarket()
        bar.steering()
        bar.show()
        status("앱을 여는 중")
        watchTarget()
        try { activity.startActivity(intent) }
        catch (failure: RuntimeException) {
            if (!launchRetry.offer(host.rootInActiveWindow?.packageName?.toString(),host.packageName,actions))
                throw failure
            offerRelaunch()
        }
        if (directClock==null) LocalModel.prepareControl(model,host.cacheDir,gpu)
        if (!awaitingRetry) prepareMessage()
        handler.postDelayed(tick,nextTick())
    }
    private fun prepareMessage() {
        if (market || !gpu) return
        val prompt=PhoneTurn.preparePrompt(task.request) ?: return
        val pending=Preparation(task)
        preparation=pending
        // Overlap a request-only model call with Android launching the app.
        // No window data, UI action or target is available to this job.
        LocalModel.worker.execute {
            if (pending.work.cancelled) return@execute
            val raw=runCatching {
                LocalModel.infer(model,host.cacheDir,prompt,gpu,null,pending.work,
                    maxTokens=120,visionReady=true,appControl=true).code
            }.getOrNull() ?: return@execute
            if (!pending.work.cancelled) pending.text=PhoneTurn.PreparedText(pending.request,raw)
        }
    }
    private fun clearPreparation() {
        preparation?.work?.cancel()
        preparation=null
    }
    private val tick = object : Runnable {
        override fun run() {
            if (ended) return
            guarded { poll() }
            if (!ended && !handler.hasCallbacks(this)) handler.postDelayed(this,nextTick())
        }
    }
    private fun guarded(block: () -> Unit) {
        if (ended) return
        try { block() } catch (_: RuntimeException) { finish("현재 화면을 확인할 수 없어 멈췄어요.") }
    }
    private fun active() = !ended && now()-start < 300_000L &&
        host.getSystemService(PowerManager::class.java).isInteractive &&
        !host.getSystemService(KeyguardManager::class.java).isKeyguardLocked
    private fun live(): PhoneWindow? {
        if (!active() || paused || inputId != null) return null
        val root = host.rootInActiveWindow ?: return null
        return PhoneWindow.read(root,task.app.pkg)
    }
    private fun offerRelaunch() {
        awaitingRetry=true
        cancelJob()
        confirm("앱을 열지 못했어요","${task.app.title} 앱을 다시 열까요? 아직 실행한 동작은 없어요.","다시 열기") {
            if (!awaitingRetry || host.rootInActiveWindow?.packageName?.toString()!=host.packageName)
                return@confirm finish("화면이 바뀌어 앱을 다시 열지 않았어요.")
            val intent=Launchers.intent(host,task.app) ?: return@confirm finish("앱을 다시 선택하세요.")
            awaitingRetry=false
            missingSince=0
            sawLaunch=false
            launchUntil=now()+10_000
            status("앱을 다시 여는 중")
            host.startActivity(intent)
            prepareMessage()
        }
    }

    private fun poll() {
        if (!active()) return finish("시간이 지났거나 화면이 잠겼어요.")
        if (inputId != null) return
        val root = host.rootInActiveWindow
        if (awaitingRetry) {
            if (now()>=confirmationUntil || root?.packageName?.toString()!=host.packageName)
                finish("앱을 다시 열지 않고 멈췄어요.")
            return
        }
        if (root?.packageName?.toString() != task.app.pkg) {
            if (now() < launchUntil) return
            if (launchUntil!=0L && !paused && launchRetry.offer(root?.packageName?.toString(),host.packageName,actions))
                return offerRelaunch()
            // A transient system window must never receive an action.
            if (missingSince == 0L) {
                missingSince=now()
                cancelJob()
                transition=null
                if (card.visible) return finish(outcome ?: "확인 중 창이 바뀌어 실행하지 않았어요.")
            }
            if (now()-missingSince > 1_600) finish(outcome ?: if (launchUntil!=0L)
                "요청한 앱을 확인하지 못했어요. 앱을 직접 연 뒤 다시 요청하세요." else "대상 앱이 바뀌어 멈췄어요.")
            return
        }
        if (missingSince != 0L) {
            missingSince=0
            due=now()+400L
        }
        if (launchUntil != 0L) {
            launchRetry.close()
            launchUntil=0L
            // The first window can still be moving after Android reports it active.
            // A changing signature would discard even a correct model decision.
            transition=null
            val time=now()
            clockUntil=time+ClockStep.LIMIT
            due=time+820L
            if (!market && draft==null) {
                pace=PhonePace(time,due,launch=true,direct=directClock)
                if (sawLaunch) pace?.signal(time)
            }
        }
        if (card.visible) {
            if (now() > confirmationUntil) finish(outcome ?: "확인 시간이 지나 실행하지 않았어요.")
            return
        }
        if (paused) return
        if (job != null) {
            if (now()-stateSince > 65_000) return finish("모델 응답 시간이 지났어요.")
            paint()
            return
        }
        val observedAt=now()
        val early=observedAt<due
        if (early && observedAt<(pace?.next ?: due)) return
        if (installingUntil != 0L) {
            val installed = Launchers.catalog(host).entries.filter { it.pkg !in priorPackages }.distinctBy { it.pkg }
            if (installed.isNotEmpty()) {
                installingUntil = 0
                return complete("새 앱을 확인했어요. " + installed.take(2).joinToString { it.title })
            }
            if (now() >= installingUntil) return finish("설치를 한 번 요청했어요. Play 스토어에서 상태를 확인해 주세요.")
            due=now()+1000
            return
        }
        if (actions >= 24) return finish("24회 조작 후 멈췄어요.")
        // Only stable screens can start early. An event never skips the live
        // window checks before a tool call or a user confirmation.
        val pending=transition
        val screen=PhoneWindow.read(root,task.app.pkg)?.screen
        if (early && pace?.stable(screen,observedAt)!=true) return
        pace=null
        transition=null
        if (screen==null) {
            if (early) return
            return retry("화면을 읽을 수 없거나 보호된 내용이 있어요. 로그인 화면이라면 직접 로그인한 뒤 다시 요청하세요.")
        }
        bar.avoid(screen)
        val clock=directClock
        if (clock!=null && clock.reached(screen)) {
            val tab=clock.current(screen) ?: return
            return complete("‘${tab.label.ifBlank { tab.description }.take(54)}’ 화면을 확인했어요.")
        }
        val proof=evidence(screen)
        val page=proof.summaryPage()
        if (early && pending!=null && !pending.ready(proof,page)) return
        if (early && pending==null && (screen.redacted ||
            screen.items.none { it.tap || it.edit || it.scroll } && !proof.structuredNavigation)) return
        // Sorted lists often attach the heading before the rows. Give the content a
        // short chance to appear before asking the planner to scroll or wait.
        if (proof.chronological && proof.candidates.isEmpty()) {
            if (listReadyBy==0L) listReadyBy=now()+900
            if (now()<listReadyBy) return
        } else listReadyBy=0L
        val previous = lastMove
        // A confirmed tab tap must never produce an extra tap on a timer control.
        if (clock!=null && previous!=null) {
            val tapped=(previous.second as? PhoneCall.Tap)?.node
            if (tapped!=null && clock.directTarget(previous.first)==tapped) {
                if (early) return
                return finish("탭이 전환됐는지 확인하지 못해 멈췄어요.")
            }
        }
        // A matching caption alone can be an alarm name, not a selected clock tab.
        if (draft==null && !proof.latest && clock==null) {
            PhoneTools.destination(task.request,screen)?.let { return complete("‘${it.take(54)}’ 화면을 확인했어요.") }
        }
        if (previous != null) {
            lastMove=null
            val (before,call) = previous
            if (call is PhoneCall.Type) {
                val created = PhoneDraft(before,call.node,call.text)
                if (!created.matches(screen)) return finish("입력된 글을 확인하지 못해 더 입력하지 않았어요.")
                draft=created
                history.add("TYPE verified")
            } else {
                val changed = before.signature != screen.signature || before.window != screen.window
                history.add(if (changed) "screen changed" else "no visible change")
                if (!changed) correction = "No visible change. Do not repeat that action."
            }
        }
        // A verified detail page for a summary request already identifies the content.
        // Ask the model to select the key sentences in one turn, with the same live recheck.
        infer(screen,page!=null,proof,page)
    }

    private fun handlesMarket() = runCatching {
        val intent=marketSearch("app")
        intent.resolveActivity(host.packageManager)?.packageName == task.app.pkg &&
            host.packageManager.getApplicationInfo(task.app.pkg,0).flags and
                android.content.pm.ApplicationInfo.FLAG_SYSTEM != 0
    }.getOrDefault(false)
    private fun marketSearch(term:String) = Intent(Intent.ACTION_VIEW,
        android.net.Uri.Builder().scheme("market").authority("search").appendQueryParameter("q",term)
            .appendQueryParameter("c","apps").build()).setPackage(task.app.pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    // A window that is still attaching isn't an incorrect model choice. Keep
    // the exact clock request eligible for a fresh, verified menu on retry.
    // Never resubmit an issued tap, or carry an old node across this delay.
    private var clockUntil = 0L
    // Actions count for the whole session. A new goal may recheck until its own first action.
    private var goalStart = 0
    private fun clockElapsed() = now()-clockUntil+ClockStep.LIMIT
    private fun canRecheckClock() = directClock!=null && actions==goalStart && history.isEmpty() &&
        rejected.isEmpty() && correction.isEmpty() && draft==null && ClockStep.of(false,clockElapsed())==ClockStep.RECHECK
    private fun waitForClockWindow(): Boolean {
        if (!canRecheckClock()) return false
        attempts++
        val time=now()
        due=time+ClockStep.PAUSE
        pace=PhonePace(time,due,launch=true,direct=directClock)
        status("탭 위치 다시 확인 중")
        handler.removeCallbacks(tick)
        handler.postDelayed(tick,nextTick())
        return true
    }
    private fun retry(note: String, bad: PhoneCall? = null) {
        // A moving clock window isn't a wrong model choice. Read it again within the same short
        // limit, then ask the user. Marking it as a correction would start the image planner.
        // A tap which the clock refused is never sent again.
        if (directClock!=null) {
            // An unreadable frame right after the tap only delays its confirmation. The pending
            // move makes poll confirm or stop, so this cannot tap again.
            if (bad==null && lastMove!=null && ++attempts<=3) {
                status("결과 확인 중")
                due=now()+460L
            } else if (bad!=null || !waitForClockWindow()) assist(note)
            return
        }
        if (++attempts > 3) return assist(note)
        bad?.let(rejected::add)
        correction="The previous choice failed or was unsafe. Observe again and try another option. Respond with one number."
        status("화면 다시 확인 중")
        due=now()+650L
    }
    private fun waitForUser(message: String, timeout: Long = 45_000L) {
        val time = now()
        duration.pause(time)
        confirmationUntil = time + timeout
        status(message)
    }
    private fun assist(note: String) {
        waitForUser("새 지시 가능",60_000L)
        card.show("진행 방법 확인",note+"\n원하는 화면으로 직접 이동한 뒤 지시를 이어갈 수도 있어요.",
            "이어서 요청","마치기",{finish(note)},::input)
    }
    private fun infer(screen: PhoneScreen, reading: Boolean, proof: PhoneEvidence=evidence(screen),
                      page: DetailPage?=if (reading) proof.summaryPage() else null, fullOnly: Boolean=false) {
        val pending=preparation
        status(if (reading) "내용 정리 중" else "다음 동작 판단 중")
        // Reading has no action menu. Avoid building one on the accessibility thread.
        val turn=if (reading) null else PhoneTurn(task,screen,history.toList(),issued,draft,market,correction,rejected.toSet(),proof)
        val textOnly=screen.redacted || proof.self || page!=null || (!reading && proof.structuredNavigation)
        val direct=if (!fullOnly && !textOnly) turn?.directTab(directClock) else null
        val brief=!fullOnly && turn?.canQuickPlan==true
        val deferImage=!textOnly && (direct!=null || brief)
        // A clock goal ends here unless this screen shows its verified tab. It never reaches the model.
        if (directClock!=null && ClockStep.of(direct!=null,clockElapsed())!=ClockStep.TAP) return retry(
            if (actions>goalStart) "탭을 한 번 눌렀지만 열렸는지 확인하지 못했어요." else CLOCK_MISSING)
        val work=LocalModel.Job()
        job=work
        val prompt=page?.prompt() ?: if (reading) ScreenReading.prompt(task,screen,history,earlier.toList()) else null
        val capture=if (direct!=null) ClockCheck(clockUntil,now()) else null
        if (capture!=null && !capture.valid(capture.started)) {
            job=null
            return retry(CLOCK_MISSING)
        }
        var answered=false
        if (directClock!=null) handler.postDelayed({
            // Drop a stalled check and start over with a fresh screen and a new check. Its late
            // answer is ignored, so the tab is never tapped without a successful one.
            if (!answered && work===job && !work.cancelled) {
                work.cancel()
                job=null
                guarded { retry("창 이미지를 확인하지 못했어요.") }
            }
        },ClockStep.CAPTURE)
        WindowImage.captureOnce(host,screen.window,work,encode=!textOnly && !deferImage) { image, error ->
            handler.post {
                if (work !== job || work.cancelled) { image?.fill(0); return@post }
                answered=true
                if (capture!=null && !capture.valid(now())) {
                    image?.fill(0)
                    job=null
                    return@post guarded { retry(CLOCK_MISSING) }
                }
                if (image == null) {
                    job=null
                    // A protected window stays protected. Only a passing error is worth another read.
                    if (directClock!=null && !WindowImage.temporaryError(error) &&
                        error!=AccessibilityService.ERROR_TAKE_SCREENSHOT_INVALID_WINDOW)
                        return@post assist("창 이미지를 확인하지 못했어요.")
                    return@post retry("창 이미지를 확인하지 못했어요.")
                }
                // Require a capturable window even in text-only mode. Private previews never
                // reach the model, including through screenshot pixels.
                if (direct!=null) {
                    job=null
                    image.fill(0)
                    return@post guarded {
                        // The tab bar can still be sliding. Use the node from this read. Anything
                        // other than a new position starts over.
                        val current=live()?.screen
                        val tab=current?.let { directClock?.rebind(screen,it) }
                            ?: return@guarded retry("탭이 계속 바뀌어 누르지 않았어요.")
                        decideCall(current,current,PhoneCall.Tap(tab),directClock,capture)
                    }
                }
                if (textOnly) image.fill(0)
                LocalModel.worker.execute {
                    if (work.cancelled) { image.fill(0); return@execute }
                    // A short text-only decision cannot switch apps, tap pixels or change
                    // the action list. Ambiguous results go through the full planner.
                    val namedTab=turn?.takeIf { brief }?.tabPrompt()?.let { question ->
                        runCatching {
                            val reply=LocalModel.infer(model,host.cacheDir,question,gpu,null,work,
                                maxTokens=6,visionReady=true,appControl=true).code
                            turn.tabChoice(reply)
                        }.getOrNull()
                    }
                    val quick=namedTab ?: if (turn!=null && brief) runCatching {
                        val code=LocalModel.infer(model,host.cacheDir,turn.quickPrompt(),gpu,null,work,
                            maxTokens=6,visionReady=true,appControl=true).code
                        turn.quickChoice(code)
                    }.getOrNull() else null
                    if (quick==null && deferImage) {
                        // The access check succeeded but no pixels were copied. Only
                        // request an image for the same live screen, once, on fallback.
                        image.fill(0)
                        handler.post fallback@{
                            if (work!==job || work.cancelled) return@fallback
                            job=null
                            guarded {
                                if (live()?.screen!=screen) retry("창이 바뀌어 다시 확인할게요.")
                                else infer(screen,false,proof,null,fullOnly=true)
                            }
                        }
                        return@execute
                    }
                    val answer=if (quick!=null) null else runCatching {
                        val code=LocalModel.infer(model,host.cacheDir,prompt ?: checkNotNull(turn).prompt(),gpu,if(textOnly) null else image,work,
                            maxTokens=if (reading && page==null) 190 else 22,visionReady=true,appControl=true).code
                        if (page==null) code else ScreenReading.excerpts(page,code).orEmpty()
                    }.getOrNull()
                    val proposal=quick ?: answer?.let { turn?.choose(it) }
                    if (proposal is PhoneCall.Gesture && !textOnly) {
                        handler.post {
                            try {
                                if (work===job && !work.cancelled) {
                                    job=null
                                    guarded { offerGesture(screen,proposal,image) }
                                }
                            } finally { image.fill(0) }
                        }
                        return@execute
                    }
                    image.fill(0)
                    val action=if (turn!=null && (proposal is PhoneCall.Type || proposal is PhoneCall.Find)) {
                        turn.preparedArgument(proposal,pending?.text) ?: runCatching {
                            val raw=LocalModel.infer(model,host.cacheDir,turn.argumentPrompt(proposal),gpu,null,work,
                                maxTokens=120,visionReady=true,appControl=true).code
                            turn.argument(proposal,raw)
                        }.getOrNull()
                    } else proposal
                    handler.post result@{
                        if (work !== job || work.cancelled) return@result
                        job=null
                        guarded {
                            if (answer==null && quick==null) return@guarded finish("모델 응답을 받지 못했어요.")
                            val current=live()?.screen
                            // A launch animation can move the tab strip while the model
                            // answers. Discard the old choice. A geometry-only change gets
                            // one fresh constrained turn, never a tap at the old location.
                            if (namedTab!=null && current!=null && attempts==0 &&
                                TabNavigation.from(task)?.reflowed(screen,current)==true) {
                                attempts++
                                due=now()+160
                                status("탭 위치 다시 확인 중")
                                return@guarded
                            }
                            if (current==null || !screen.sameSelection(current))
                                return@guarded retry("창이 바뀌어 새 지시가 필요해요.")
                            if (namedTab!=null && TabNavigation.from(task)?.target(current)!=namedTab.node)
                                return@guarded retry("탭이 바뀌어 목록을 다시 볼게요.")
                            if (reading) {
                                val text=answer.orEmpty().trim()
                                val updated=evidence(current)
                                if (!updated.permit(PhoneCall.Read) || ScreenReading.text(screen)!=ScreenReading.text(current) ||
                                    (page!=null && page!=updated.summaryPage()))
                                    return@guarded retry("읽던 내용이 바뀌어 결과를 보류했어요.")
                                if (text.isBlank() || text.length>760 || WatchPolicy.blocked(text) ||
                                    !CompanionPolicy.safeText(text) || "<|" in text || "|>" in text)
                                    return@guarded finish("화면 내용을 정리하지 못했어요.")
                                return@guarded complete(text)
                            }
                            if (proposal!=null && action==null)
                                return@guarded assist("입력할 문구를 요청에서 정확히 찾지 못했어요. 내용을 알려 주세요.")
                            if (action is PhoneCall.Tap) {
                                val tap=evidence(current).currentTap(action)
                                    ?: return@guarded retry("선택한 항목이 바뀌어 목록을 다시 볼게요.")
                                decideCall(current,current,tap)
                            } else decideCall(screen,current,action)
                        }
                    }
                }
            }
        }
    }
    private fun offerGesture(before: PhoneScreen, action: PhoneCall.Gesture, image: ByteArray) {
        if (live()?.screen!=before) return retry("화면이 바뀌었어요.")
        val (gesture,preview)=PhoneGesture.prepare(host,before,action,image)
            ?: return retry("가려진 위치나 일반 버튼은 좌표로 누르지 않아요.",action)
        waitForUser("위치 확인 중")
        val explanation=if (action.swipe) "빨간 원에서 작은 점으로 밀어요." else "빨간 원의 중심을 한 번 눌러요."
        card.show("${task.app.title} · 위치 확인",explanation+" 위치와 결과가 분명할 때만 승인하세요.",
            if (action.swipe) "밀기" else "누르기","취소",{ finish("화면 조작을 취소했어요.") },{
                guarded {
                    if (!active() || now()>=confirmationUntil || live()?.screen!=before)
                        return@guarded finish("창이 바뀌었거나 확인 시간이 지났어요.")
                    duration.resume(now())
                    val check=LocalModel.Job()
                    job=check
                    status("화면 일치 확인 중")
                    WindowImage.capture(host,before.window,check) { bytes ->
                        handler.post {
                            try {
                                if (check!==job || check.cancelled) return@post
                                job=null
                                guarded confirm@{
                                    if (bytes==null || live()?.screen!=before || !issued.fresh(before,action) ||
                                        !gesture.dispatch(host,before,bytes))
                                        return@confirm finish("승인한 화면과 위치가 일치하지 않아 멈췄어요.")
                                    actions++
                                    attempts=0
                                    rejected.clear()
                                    earlier.clear()
                                    history.add(if (action.swipe) "SWIPE approved" else "POINT approved")
                                    lastMove=before to action
                                    due=now()+1100
                                    status("결과 확인 중")
                                }
                            } finally { bytes?.fill(0) }
                        }
                    }
                }
            },preview)
    }

    private fun decideCall(before: PhoneScreen, current: PhoneScreen, call: PhoneCall?,
                           direct: TabNavigation? = null, capture: ClockCheck? = null) {
        correction=""
        if (call!=null && !evidence(current).permit(call)) return retry("항목이나 대상이 바뀌어 다시 확인할게요.")
        when (call) {
            is PhoneCall.Gesture -> finish("위치를 확인하지 못했어요.")
            PhoneCall.Ask -> assist("원하는 대상이나 다음에 할 일을 조금 더 알려 주세요.")
            is PhoneCall.Find -> {
                if (!market || call.term !in task.request || task.app !in apps.entries)
                    return retry("검색할 앱을 확인할 수 없어요.")
                if (!issued.fresh(current,call)) return retry("같은 검색을 반복하지 않았어요.",PhoneCall.Find(""))
                val intent=marketSearch(call.term)
                if (intent.resolveActivity(host.packageManager)?.packageName!=task.app.pkg)
                    return finish("열린 앱에서 이 검색을 지원하지 않아요.")
                history.add("Search store for ${PhoneTools.data(call.term,50)}")
                actions++
                due=now()+1400
                host.startActivity(intent)
                status("검색 결과 확인 중")
            }
            is PhoneCall.Install -> {
                if (!market || !PhoneTools.installRequested(task.request) || !PhoneTools.isInstall(call.node) ||
                    before.locate(call.node)==null || current.locate(call.node)==null)
                    return retry("이 앱에서 설치를 진행할 수 없어요.")
                checkEffect(current,call,TaskGrant.INSTALL,"이 기기에 설치할 앱 확인",context(current)+"\nPlay 스토어의 앱 이름, 개발자, 가격을 직접 확인해 주세요.","설치 진행") {
                    dispatch(current,call,call.node,verified=true)
                }
            }
            null -> retry("화면에 맞는 안전한 동작을 정하지 못했어요.")
            PhoneCall.Wait -> retry("화면 로딩이 길어져 멈췄어요.")
            PhoneCall.Done -> {
                if (PhoneTools.sendRequested(task.request)) {
                    if (draft != null) finish("입력까지만 했어요. 전송은 하지 않았어요.")
                    else finish("메시지를 보내지 못했어요. 받는 사람과 내용을 확인해 주세요.")
                } else infer(current,true)
            }
            PhoneCall.Read -> infer(current,true)
            PhoneCall.Stop -> assist("이 화면에서 요청을 완료할 방법을 찾지 못했어요.")
            is PhoneCall.Open -> {
                val app = apps.named(call.name).singleOrNull()?.takeIf { it != task.app && AppMission.eligible(it) }
                    ?: return retry("전환할 앱을 정확히 찾지 못했어요.",call)
                checkEffect(current,call,TaskGrant.SWITCH,"${app.title} 열기","${app.pkg}\n이 앱에서도 화면을 읽고 계속 진행할까요?","열고 계속") {
                    if (live()?.screen!=before) return@checkEffect finish("승인한 화면이 바뀌었어요.")
                    val intent = Launchers.intent(host,app) ?: return@checkEffect finish("이 앱을 열 수 없어요.")
                    clearPreparation()
                    task=task.copy(app=app)
                    directClock=null
                    selection=null
                    market=handlesMarket()
                    earlier.clear()
                    rejected.clear()
                    lastTarget=""
                    draft=null
                    actions++
                    history.add("OPEN ${app.title}")
                    launchUntil=now()+10_000
                    watchTarget()
                    attempts=0
                    status("다른 앱을 여는 중")
                    host.startActivity(intent)
                }
            }
            is PhoneCall.Type -> {
                if (call.node.search) dispatch(before,call,call.node)
                else if (before!=current && !current.sameEditor(before)) assist("입력할 곳이 바뀌었어요. 받을 사람과 입력칸을 확인해 주세요.")
                else checkEffect(current,call,TaskGrant.INPUT,"입력할 곳과 내용 확인",context(current)+"\n입력칸  ${call.node.hint.ifBlank { call.node.resource }}\n입력할 글\n${call.text}","입력") { automatic ->
                    dispatch(current,call,call.node,verified=true,automaticInput=automatic)
                }
            }
            is PhoneCall.Send -> {
                val entry = draft
                if (entry == null || !entry.canSend(current,task.request,call.node))
                    return finish("직접 입력한 메시지와 전송 버튼을 확인할 수 없어 보내지 않았어요.")
                checkEffect(current,call,TaskGrant.SEND,"받는 사람을 확인하세요",context(current)+"\n전송할 글\n${entry.text}","전송") {
                    dispatch(current,call,call.node,verified=true)
                }
            }
            is PhoneCall.Tap -> {
                if (draft?.input?.search == false && PhoneTools.sendRequested(task.request))
                    return finish("작성한 글은 그대로 뒀어요. 화면에서 직접 확인해 주세요.")
                // Automatic approval never covers a switch. Opening a screen must not change a setting.
                if (call.node.isToggle) return confirm("켜고 끄는 항목 확인",
                    "${task.app.title}\n요청  ${task.request}\n\n"+PhoneTools.toggleNotice(call.node),"누르기") {
                    dispatch(current,call,call.node,verified=true)
                }
                if (evidence(current).review(call.node) || draft?.input?.search == false)
                    checkEffect(current,call,EffectApproval.kind(task.request),"버튼 확인",context(current)+"\n${call.node.meta.take(120)}","누르기") {
                        dispatch(before,call,call.node,verified=true)
                    }
                else dispatch(before,call,call.node,direct=direct,capture=capture)
            }
            is PhoneCall.Scroll -> dispatch(before,call,call.node)
            is PhoneCall.Search -> dispatch(before,call,call.node)
            PhoneCall.Back -> dispatch(before,call,null)
        }
    }

    private fun context(screen: PhoneScreen): String {
        val top = screen.items.filter { !it.edit && !it.scroll && it.label.isNotBlank() }
            .take(3).joinToString(" · ") { it.label.take(28) }
        return "${task.app.title}  ·  $top\n직전 선택  ${lastTarget.take(56)}\n요청  ${task.request}"
    }
    private val issued = PhoneHistory()
    private val effectPrefs=host.getSharedPreferences("options",android.content.Context.MODE_PRIVATE)
    private val usedGrants=mutableSetOf<TaskGrant>()
    private fun checkEffect(screen: PhoneScreen, call: PhoneCall, grant: TaskGrant?, title: String,
                            body: String, label: String, action: (Boolean) -> Unit) {
        // A control can be named "보내기" and still be a switch. Show its state and always ask.
        call.pressed?.takeIf { it.isToggle }?.let {
            return confirm(title,body+"\n\n"+PhoneTools.toggleNotice(it),label) { action(false) }
        }
        // Authorize only the exact action on this live screen, at most once per request.
        // The ordinary dispatch checks still re-read and validate the window and target.
        if (grant!=null && grant !in usedGrants &&
            EffectApproval.allows(TaskPermissions.read(effectPrefs),task,screen,call,evidence(screen),draft,apps)) {
            if (live()?.screen!=screen) return finish("화면이 바뀌어 자동 승인을 중단했어요.")
            usedGrants.add(grant)
            action(true)
        } else confirm(title,body,label) { action(false) }
    }
    private fun dispatch(before: PhoneScreen, chosen: PhoneCall, selected: PhoneItem?, verified: Boolean=false,
                         direct: TabNavigation?=null, capture: ClockCheck?=null, automaticInput:Boolean=false) {
        val window = live() ?: return finish("승인한 앱을 확인할 수 없어요.")
        val screen = window.screen
        if (automaticInput && before!=screen) return finish("화면이 바뀌어 자동 입력을 중단했어요.")
        // Only a position can differ from the verified tab. The click goes to the node just read.
        val tab = if (direct==null) null else direct.takeIf { it===directClock && chosen is PhoneCall.Tap &&
            selected==chosen.node && it.directTarget(before)==chosen.node }?.rebind(before,screen)
            ?: return retry("탭이 계속 바뀌어 누르지 않았어요.")
        val proposed = if (tab!=null) PhoneCall.Tap(tab) else chosen
        val target = tab ?: selected
        if (tab==null && !before.sameSelection(screen)) return if (verified) finish("승인한 화면이 바뀌어 실행하지 않았어요.")
            else retry("앱 창이나 선택한 항목이 바뀌었어요.")
        val proof = evidence(screen)
        if (!proof.permit(proposed)) return finish("승인한 대상이나 목록이 바뀌어 중지했어요.")
        val call = if (verified && proposed is PhoneCall.Type && before!=screen) {
            if (!before.sameEditor(screen)) return finish("입력할 대상이 바뀌어 실행하지 않았어요.")
            proposed.copy(node=screen.items.single { it.edit })
        } else proposed
        val item = (call as? PhoneCall.Type)?.node ?: target
        if (item?.search==true && (call is PhoneCall.Type || call is PhoneCall.Search) &&
            !EffectApproval.recipientSearch(task,apps,screen,(call as? PhoneCall.Type)?.text ?: item.value))
            return finish("받는 사람을 검색하는 입력칸인지 확인할 수 없어 중단했어요.")
        if (!verified && call.pressed?.isToggle==true) return finish("켜고 끄는 항목이라 확인 없이 누르지 않았어요.")
        if (item!=null && screen.locate(item)==null ||
            verified && call !is PhoneCall.Type && before!=screen ||
            call is PhoneCall.Back && before.signature!=screen.signature)
            return if (verified) finish("확인 중 화면이 바뀌어 실행하지 않았어요.") else retry("목표가 바뀌어 멈췄어요.")
        if (!issued.fresh(screen,call)) return retry("같은 동작이 반복돼 멈췄어요.",call)
        if (call is PhoneCall.Install && (!verified || !market || !PhoneTools.isInstall(call.node) ||
                !PhoneTools.installRequested(task.request))) return finish("승인된 설치 요청이 없어요.")
        if (call is PhoneCall.Install) priorPackages = Launchers.catalog(host).entries.map { it.pkg }.toSet()
        if (call is PhoneCall.Send && (!verified || draft?.canSend(screen,task.request,call.node)!=true))
            return finish("내용이나 대상이 달라져 전송하지 않았어요.")
        if (call is PhoneCall.Search && draft?.let { it.input.search && it.matches(screen) } != true)
            return finish("승인한 검색어를 확인하지 못했어요.")
        if (call is PhoneCall.Type && !call.node.search && !verified) return finish("입력 승인이 필요해요.")
        val result = if (item != null) window.perform(item,call) {
            // Recheck after both accessibility reads, immediately before ACTION_CLICK.
            directClock==null || (direct===directClock && capture?.until==clockUntil && capture.valid(now()))
        } else call == PhoneCall.Back && host.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        if (!result) return retry("앱이 동작을 받지 않았어요. 다른 방법이 필요해요.",call)
        when (call) {
            is PhoneCall.Tap -> selection=proof.selection(call.node)
            PhoneCall.Back, is PhoneCall.Search -> selection=null
            else -> Unit
        }
        actions++
        rejected.clear()
        if (call is PhoneCall.Type) clearPreparation()
        if (call is PhoneCall.Tap) lastTarget = if (selection?.subject!=null) "본인" else PhoneTools.data(call.node.label,80)
        if (call is PhoneCall.Scroll) {
            earlier.addLast(ScreenReading.text(screen).takeLast(1500))
            if (earlier.size>4) earlier.removeFirst()
        } else earlier.clear()
        if (call is PhoneCall.Install) {
            installingUntil = now()+100_000L
            status("설치 확인 중")
            return
        }
        attempts=0
        if (call is PhoneCall.Send) {
            draft=null
            return complete("전송 버튼을 한 번 눌렀어요. 앱에서 전송 결과를 확인하세요.")
        }
        if (call !is PhoneCall.Type) draft=null
        history.add(when(call) {
            is PhoneCall.Tap -> "TAP ${lastTarget.take(28)}"
            is PhoneCall.Scroll -> "SCROLL ${call.direction}"
            is PhoneCall.Type -> "TYPE into ${if (call.node.search) "search" else "editor"}"
            is PhoneCall.Search -> "SEARCH submitted"
            else -> "BACK"
        })
        lastMove=screen to call
        val delay=if (call is PhoneCall.Tap && (proof.latest || proof.self)) 700L
            else if (call is PhoneCall.Tap) 1200L else 800L
        settle(delay,screen,call)
        status("결과 확인 중")
    }

    private fun confirm(title:String, body:String, label:String, ok:()->Unit) {
        waitForUser("확인 대기 중")
        card.show(title,body,label,"취소",{finish("취소했어요. 이후 동작은 하지 않았어요.")},{
            guarded {
                if (!active() || now() >= confirmationUntil) finish("확인 시간이 지났어요.")
                else {
                    duration.resume(now())
                    ok()
                }
            }
        })
    }
    private fun complete(message:String) {
        outcome=message
        waitForUser("새 지시 가능")
        card.show("샌즈 · ${task.app.title}",message,"이어서 요청","마치기",{finish(message)},::input)
    }
    private fun cancelJob() {
        pace=null
        clearPreparation()
        job?.cancel()
        job=null
    }
    private fun toggle() {
        if (ended || inputId != null) return
        if (awaitingRetry) return finish("앱을 다시 열지 않고 멈췄어요.")
        if (outcome != null) return finish(outcome!!)
        cancelJob()
        card.close()
        paused=!paused
        if (paused) duration.pause(now()) else duration.resume(now())
        // Pausing must not give an old clock request a new launch deadline.
        transition=null
        due=now()+400
        status(if (paused) "일시정지" else "화면 확인 중")
    }
    private fun input() {
        if (ended || inputId != null) return
        if (awaitingRetry) return finish("앱을 다시 열지 않고 멈췄어요.")
        guarded {
            cancelJob()
            card.close()
            bar.close()
            paused=true
            duration.pause(now())
            val token=SystemClock.elapsedRealtimeNanos()
            inputId=token
            host.startActivity(Intent(host,PhoneInputActivity::class.java)
                .putExtra("session",token).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        }
    }
    fun awaiting(token: Long) = inputId == token && !ended
    fun canContinueByVoice(token: Long, request: String) = awaiting(token) && active() &&
        TaskPermissions.read(effectPrefs).let { permissions ->
            permissions.enabled && AutoApproval.explicitPlan(request,apps,task.app,ControlSetup.READY,permissions)
                ?.let { it is Plan.Phone && it.task.app==task.app }==true
        }
    fun cancelInput() {
        if (inputId != null) finish(outcome ?: "새 지시를 취소했어요.")
    }
    fun steer(request:String) {
        guarded {
            if (inputId==null || !active() || !PhoneTools.validAction(request)) return@guarded finish("새 지시를 받지 못했어요.")
            cancelJob()
            launchRetry.close()
            sawLaunch=false
            missingSince=0L
            confirmationUntil=0L
            priorPackages=emptySet()
            inputId=null
            outcome=null
            paused=false
            duration.resume(now())
            task=task.copy(request=request)
            usedGrants.clear()
            // The same exact command gets the same verified shortcut as a first request.
            directClock=TabNavigation.followUp(task,apps)
            clockUntil=0L
            goalStart=actions
            selection=null
            earlier.clear()
            rejected.clear()
            lastTarget=""
            installingUntil=0
            attempts=0
            correction=""
            lastMove=null
            transition=null
            listReadyBy=0L
            issued.clear()
            draft=null
            history.clear()
            // This note is for the model only. A clock goal does not use it.
            if (directClock==null) history.add("user changed the goal on this screen")
            launchUntil=now()+5_000
            bar.show()
            status("새 요청 확인 중")
            prepareMessage()
        }
    }
    fun finish(message: String) {
        if (ended) return
        val elapsed=duration.label(now())
        ended=true
        cancelJob()
        stopWatching()
        handler.removeCallbacksAndMessages(null)
        card.close()
        bar.close()
        draft=null
        if (outcome == null) Toast.makeText(host,message,Toast.LENGTH_SHORT).show()
        closed("${outcome ?: message}  ·  ${actions}회 조작  ·  $elapsed")
    }
    private companion object {
        const val CLOCK_MISSING="시계 화면에서 요청한 탭을 찾지 못했어요."
    }
}
