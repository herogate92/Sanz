package kr.s25.hanmadi

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.inputmethod.InputMethodManager
import java.io.File
import android.widget.Toast

class MainActivity : Activity() {
    private lateinit var ui: Screen
    private lateinit var voice: KoreanVoice
    private lateinit var talk: VoiceSession
    private val review = Review()
    private var catalog: Lazy<AppCatalog> = lazyOf(AppCatalog.EMPTY)
    private val apps get() = catalog.value
    private val prefs by lazy { getSharedPreferences("options", MODE_PRIVATE) }
    private val model by lazy { File(noBackupFilesDir, LocalModel.FILE) }
    private var gemma = false
    private var busy = false
    private var foreground = false
    private var notice: String? = null
    private var currentJob: LocalModel.Job? = null
    private val chatStartup = GemmaStartup.Preparation()
    private fun micAllowed() = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    private fun imageMode() = android.os.Build.VERSION.SDK_INT >= 34 && ui.vision.isChecked

    private val conversation = Conversation()
    private var pickedApp: LauncherApp? = null
    private var resumeTarget: Conversation.Target? = null
    private var submitted = ""
    private var watchDialog: AlertDialog? = null

    private fun available() = foreground && !busy && !voice.active && !isDestroyed

    private val briefingClock = object : Runnable {
        override fun run() {
            if (!foreground) return
            if (hasWindowFocus()) ui.refreshHome()
            ui.command.postDelayed(this,60_000L - System.currentTimeMillis() % 60_000L)
        }
    }

    private fun bindNavigation() {
        ui.onAll = { chooseApp() }
        ui.onResume = {
            if (available()) {
                resetPreview()
                conversation.resume(resumeTarget,apps)
                renderApps()
                ui.showChat()
            }
        }
        ui.onText = { if (available()) { fill(it); preview(shortcut = it in Planner.samples) } }
        ui.onApp = { if (available()) selectApp(it) }
        ui.onAppAction = { app, action -> if (available() && app == conversation.app) appAction(app,action) }
        ui.appChip.setOnClickListener { chooseApp() }
        ui.goBack.setOnClickListener {
            if (available()) {
                hideKeyboard()
                if (ui.chatting || !ui.backWithinHome()) home()
            }
        }
        ui.newChat.setOnClickListener {
            if (!available()) return@setOnClickListener
            resetPreview()
            AlertDialog.Builder(this).setTitle("새 대화")
                .setMessage("지금 대화를 지우고 처음 화면으로 돌아갈까요? 저장한 루틴과 설정은 유지돼요.")
                .setNegativeButton("취소",null).setPositiveButton("새로 시작") { _,_ ->
                    conversation.clear()
                    ui.clearHistory()
                    submitted = ""
                    resumeTarget = null
                    home()
                }.show()
        }
        ui.read.setOnClickListener { chooseReading() }
    }

    private fun renderApps() {
        if (!catalog.isInitialized()) return
        val selected = conversation.app
        if (selected != null && selected !in apps.entries) {
            conversation.select(null)
            resetPreview()
        }
        ui.paintHome(HomeApps.shelf(apps, conversation.app),conversation.app)
    }

    private fun selectApp(app: LauncherApp?) {
        pickedApp = app
        ui.resetHome()
        hideKeyboard()
        fill("")
        resetPreview()
        conversation.select(app)
        ui.followUp(emptyList())
        renderApps()
        if (ui.chatting && app != null) {
            resumeTarget = conversation.target()
            ui.answer("${app.title}에서 뭘 해 볼까요?")
            ui.followUp(listOf(HomeApps.example(app),"열어 줘").distinct())
        } else ui.showHome()
    }

    private fun home() {
        if (!available()) return
        if (ui.chatting && ui.hasHistory) {
            resumeTarget = conversation.target()
            if (review.plan!=null) ui.answer("홈으로 돌아가 검토를 취소했어요. 파란 말풍선을 누르면 다시 요청할 수 있어요.")
        }
        ui.showHome()
        selectApp(null)
    }

    private fun appAction(app: LauncherApp, action: Screen.Action) {
        fun runShortcut(text: String) {
            if (!available()) return
            fill(text)
            preview(shortcut=true, requested=true)
        }
        when (action) {
            Screen.Action.OPEN -> direct(app)
            Screen.Action.GUIDE -> ui.onText("타이머 버튼이 어디 있어?")
            Screen.Action.STOPWATCH -> runShortcut(Planner.samples[8])
            Screen.Action.MATH -> runShortcut(Planner.samples[1])
            Screen.Action.STORAGE -> runShortcut(Planner.samples[9])
            Screen.Action.BATTERY -> runShortcut("절전 모드 설정 열어 줘")
            Screen.Action.WATCH -> chooseView(app)
            Screen.Action.IMAGE -> choosePicture()
            Screen.Action.CONTROL, Screen.Action.SEARCH -> askGoal(app)
            Screen.Action.READ -> readOpen(app)
        }
    }

    private fun readOpen(app: LauncherApp) {
        val goal=if(app.pkg==ReadingPosition.READEST) "현재 책 전체 요약해 줘" else "현재 글 전체 요약해 줘"
        val mission=AppMission.create(app,goal) ?: return resetPreview("이 앱에서는 열어 둔 글을 읽을 수 없어요.")
        reviewControl(mission,true,requested=true)
    }

    private fun chooseReading() {
        if (!available()) return
        ui.closeTools()
        hideKeyboard()
        resetPreview()
        val documents = apps.entries.filter { ReadingPosition.supported(it.pkg) && AppMission.eligible(it) }
        val choices = documents.map { it.title + if(it.pkg==ReadingPosition.READEST) " · 책 첫 쪽부터" else " · 기사 맨 위부터" }
        AlertDialog.Builder(this).setTitle("글 요약")
            .setItems((choices+"다른 앱에서 검색 후 요약").toTypedArray()) { _,index ->
                if (index == documents.size) chooseControl() else readOpen(documents[index])
            }.setNegativeButton("취소",null).show()
    }

    private fun direct(app: LauncherApp) {
        if (!available()) return
        hideKeyboard()
        resetPreview()
        sent("${app.title} 열어 줘")
        present(review.invalidate(),Plan.Direct(app),"선택한 앱을 확인하고 30초 안에 실행하세요.",requested=true)
    }

    private fun sent(text: String) {
        fill("")
        submitted = text
        ui.asked(text)
    }
    private fun reply(input:String, answer: ChatReply) {
        conversation.remember(input,answer.text,answer.diagram != null || conversation.isChatFollowUp(input))
        ui.answer(answer.text,answer.diagram)
        ui.followUp(answer.next)
        resumeTarget=conversation.target()
        talk.reply(answer.text)
    }

    private fun startTalk() {
        if (!available() || talk.active || !hasWindowFocus()) return
        if (!micAllowed()) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), TALK_MIC)
            return
        }
        if (ui.command.text.isNotBlank()) {
            Toast.makeText(this,"작성 중인 메시지를 보내거나 지운 후 시작하세요.",Toast.LENGTH_SHORT).show()
            return
        }
        hideKeyboard()
        resetPreview()
        ui.followUp(emptyList())
        talk.start()
    }

    // Reviews, errors and app pickers end the hands-free loop. Only a chat answer can resume it.
    private fun finishTalkRequest() {
        if (talk.thinking && !busy) talk.stop()
    }

    private fun bindTalk() {
        talk = VoiceSession(this,ui,ready = { available() && hasWindowFocus() && micAllowed() },
            request = { words ->
                fill(words)
                preview(requested=true) // The separate one-shot microphone preference never applies here.
                finishTalkRequest()
            }, ended = { message ->
                if (busy) {
                    currentJob?.cancel()
                    currentJob = null
                    busy = false
                    resetPreview()
                }
                if (message.isNotBlank() && foreground) {
                    if (ui.chatting) resetPreview(message)
                    else Toast.makeText(this,message,Toast.LENGTH_SHORT).show()
                }
            })
        ui.startTalk.setOnClickListener { startTalk() }
        ui.stopTalk.setOnClickListener { talk.stop("음성 대화를 마쳤어요.") }
        ui.interruptTalk.setOnClickListener { talk.interrupt() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        gemma = prefs.getBoolean("gemma", false) && model.isFile
        // Start loading local weights in parallel with building the home screen.
        // No recording, screen capture or permission request during startup.
        if (gemma && !isFinishing && !GuideService.working()) prepareHomeModel(creating=true)
        ui = Screen(this)
        voice = KoreanVoice(this, ::heard, level = ui::voiceLevel, transcribing = ui::transcribing,
            caption = ui::liveCaption)
        bindNavigation()
        bindTalk()
        ui.observe.setOnClickListener { chooseView(conversation.app) }
        ui.apps.setOnClickListener { chooseApp() }
        ui.control.setOnClickListener { chooseControl() }
        ui.controlPicked.setOnClickListener {
            if (!foreground || busy || voice.active) return@setOnClickListener
            val selected = (review.consume(SystemClock.elapsedRealtime()) as? Plan.Direct)?.target as? LauncherApp
            resetPreview()
            if (selected == null || !AppMission.eligible(selected)) resetPreview("조작할 앱을 다시 선택하세요.")
            else askGoal(selected)
        }
        ui.picture.setOnClickListener { choosePicture() }
        ui.compose.setOnClickListener { editRoutine("") }
        ui.revise.setOnClickListener { editRoutine(submitted) }
        ui.pin.setOnClickListener { saveRoutine() }
        ui.routines.setOnClickListener { showRoutines() }
        ui.settings.setOnClickListener { options(true) }
        ui.back.setOnClickListener { options(false) }
        ui.accessibility.setOnClickListener {
            openAccessibility()
        }
        ui.switchMode.setOnClickListener {
            gemma = !gemma && model.isFile
            prepareHomeModel()
            if (!gemma) LocalModel.worker.execute { Dictation.release(); LocalModel.release() }
            prefs.edit().putBoolean("gemma", gemma).apply()
            options(false)
        }
        ui.wave.setOnClickListener {
            ui.closeTools()
            try {
                startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    type = "audio/*"
                    addCategory(Intent.CATEGORY_OPENABLE)
                    putExtra(Intent.EXTRA_LOCAL_ONLY, true)
                }, PICK_WAVE)
            } catch (_: ActivityNotFoundException) {
                resetPreview("파일 선택기를 열 수 없어요.")
            }
        }
        ui.modelVoice.isChecked = prefs.getBoolean("modelVoice", true)
        ui.modelVoice.setOnCheckedChangeListener { _, enabled ->
            prefs.edit().putBoolean("modelVoice", enabled).apply()
            if (!enabled) LocalModel.worker.execute { Dictation.release() }
            prepareHomeModel()
        }
        ui.voiceAction.isChecked = prefs.getBoolean("voiceAction", false)
        ui.voiceAction.setOnCheckedChangeListener { _, enabled -> prefs.edit().putBoolean("voiceAction",enabled).apply() }
        ui.autoApprove.isChecked = prefs.getBoolean(AutoApproval.KEY,false)
        bindApprovalSettings()
        ui.autoApprove.setOnCheckedChangeListener { _, enabled ->
            prefs.edit().putBoolean(AutoApproval.KEY,enabled).apply()
            if (!enabled) ui.approvalDetails.visibility=View.GONE
            updateApprovalSettings()
        }
        ui.pad.isChecked = prefs.getBoolean("pad",false)
        ui.pad.setOnCheckedChangeListener { _, enabled -> prefs.edit().putBoolean("pad", enabled).apply() }
        ui.gpu.isChecked = prefs.getBoolean("gpu", false)
        ui.gpu.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean("gpu", checked).apply()
            refresh()
            prepareHomeModel()
        }
        ui.vision.isChecked = android.os.Build.VERSION.SDK_INT >= 34 && prefs.getBoolean("vision", false)
        ui.vision.setOnCheckedChangeListener { _, enabled ->
            prefs.edit().putBoolean("vision", enabled).apply()
        }
        ui.listen.setOnCheckedChangeListener { _, enabled ->
            if (enabled && !micAllowed()) {
                ui.listen.isChecked = false
                requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), LIVE_MIC)
            }
        }
        ui.warm.setOnClickListener {
            if (!busy && model.isFile) {
                if (GemmaStartup.unsupported) {
                    ui.measure.text = GemmaStartup.ABI_HINT
                    return@setOnClickListener
                }
                busy = true
                ui.lock(true)
                ui.measure.text = "모델을 준비하고 있어요…"
                val gpu = ui.gpu.isChecked
                val images = imageMode()
                LocalModel.worker.execute {
                    val result = runCatching { LocalModel.warm(model, cacheDir, gpu, images) }
                    runOnUiThread {
                        if (isDestroyed) return@runOnUiThread
                        busy = false
                        ui.lock(false)
                        ui.measure.text = result.getOrDefault("준비할 수 없어요. 가속과 이미지 옵션을 확인하세요.")
                    }
                }
            }
        }
        ui.getModel.setOnClickListener {
            try {
                startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    type = "*/*"
                    addCategory(Intent.CATEGORY_OPENABLE)
                    putExtra(Intent.EXTRA_LOCAL_ONLY, true)
                }, PICK_MODEL)
            } catch (_: ActivityNotFoundException) {
                ui.info.text = "이 기기에서 파일 선택기를 찾을 수 없습니다."
            }
        }
        ui.remove.setOnClickListener {
            AlertDialog.Builder(this).setTitle("모델을 지울까요?")
                .setMessage("앱 안에 복사한 파일만 지워요. 다운로드 폴더의 원본은 유지됩니다.")
                .setNegativeButton("취소", null)
                .setPositiveButton("지우기") { _, _ ->
                    if (model.delete()) {
                        gemma = false
                        chatStartup.cancel()
                        prefs.edit().putBoolean("gemma", false).apply()
                        LocalModel.worker.execute {
                            Dictation.release()
                            LocalModel.release()
                            SpeechPack.remove(noBackupFilesDir)
                        }
                        refresh()
                    } else ui.info.text = "파일을 삭제하지 못했습니다."
                }.show()
        }
        ui.command.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                resetPreview()
                ui.inputChanged()
                if (count>0) ui.followUp(emptyList())
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        ui.command.setOnEditorActionListener { _, _, _ -> preview(requested=true); true }
        ui.check.setOnClickListener { preview(requested=true) }
        ui.voice.setOnClickListener { microphone() }
        ui.examples.forEachIndexed { i, item ->
            item.setOnClickListener { ui.closeTools(); fill(Planner.samples[i]); preview(shortcut = true) }
        }
        ui.reject.setOnClickListener { resetPreview(); ui.answer("취소했어요. 실행한 작업은 없어요.") }
        ui.execute.setOnClickListener { execute() }
        ui.teach.setOnClickListener { teach() }
        refresh()
        resetPreview()
    }

    private fun updateApprovalSettings() {
        val permissions=TaskPermissions.read(prefs)
        ui.voiceAction.isEnabled=!permissions.enabled
        ui.approvalOptions.isEnabled=permissions.enabled
        val title=if (ui.approvalDetails.visibility==View.VISIBLE) "추가 권한 접기" else "추가 권한 설정"
        ui.approvalOptions.text=if (permissions.enabled) "$title  ·  " + permissions.grants.size + "개 허용"
            else "추가 권한 설정  ·  자동 승인 꺼짐"
        ui.approvalChoices.forEach { (grant,box) ->
            box.isEnabled=permissions.enabled
            box.isChecked=grant in permissions
        }
    }

    private fun bindApprovalSettings() {
        ui.approvalOptions.setOnClickListener {
            ui.approvalDetails.visibility=if (ui.approvalDetails.visibility==View.VISIBLE) View.GONE else View.VISIBLE
            updateApprovalSettings()
        }
        ui.approvalChoices.forEach { (grant,box) ->
            box.setOnClickListener {
                val enable=box.isChecked
                box.isChecked=false
                if (!enable) {
                    prefs.edit().remove(grant.key).apply()
                    updateApprovalSettings()
                } else if (available() && ui.autoApprove.isChecked) {
                    val dialog=AlertDialog.Builder(this).setTitle(grant.title+" 자동 승인")
                        .setMessage(grant.detail+"\n\n지원하는 모든 앱에 적용돼요. 작업 자동 승인을 껐다 켜도 선택은 유지돼요.")
                        .setNegativeButton("취소",null).setPositiveButton("허용") { _,_ ->
                            if (available() && ui.autoApprove.isChecked) {
                                prefs.edit().putBoolean(grant.key,true).apply()
                                updateApprovalSettings()
                            }
                        }.show()
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).filterTouchesWhenObscured=true
                }
            }
        }
        updateApprovalSettings()
    }

    private fun prepareHomeModel(creating: Boolean = false) {
        if ((!foreground && !creating) || busy || !gemma || GemmaStartup.unsupported) {
            chatStartup.cancel()
            return
        }
        val speech = prefs.getBoolean("modelVoice",true) && micAllowed()
        val control = GuideService.available()
        val profile = GemmaStartup.Profile(prefs.getBoolean("gpu",false),control,
            control && !BuildConfig.KANANA && speech)
        val owner = chatStartup.begin(profile) ?: return
        LocalModel.prepareHome(applicationContext,model,cacheDir,profile,owner,BuildConfig.KANANA && speech)
    }

    private fun preparePhoneModel(prime: Boolean = false) {
        if (gemma && GuideService.available() && !busy && !GemmaStartup.unsupported) {
            val profile = GemmaStartup.Profile(ui.gpu.isChecked,true,
                !BuildConfig.KANANA && ui.modelVoice.isChecked && micAllowed())
            val owner = chatStartup.begin(profile) ?: return
            LocalModel.prepareControl(model,cacheDir,profile.gpu,profile.audio,owner,prime)
        }
    }

    private fun chooseApp(candidates: List<LauncherApp>? = null) {
        ui.closeTools()
        if (!foreground || busy || voice.active) return
        hideKeyboard()
        resetPreview()
        if (apps.entries.isEmpty()) {
            resetPreview("열 수 있는 앱을 찾지 못했어요. 잠시 후 다시 시도하세요.")
            return
        }
        AppPicker.show(this, candidates?.let(::AppCatalog) ?: apps, candidates != null) { app ->
            if (foreground && !isDestroyed && !busy && !voice.active) {
                if (candidates!=null) direct(app) else selectApp(app)
            }
        }
    }

    private fun readiness() = ControlSetup.next(android.os.Build.VERSION.SDK_INT,model.isFile,gemma,GuideService.available())

    private fun openAccessibility() {
        try { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        catch (_: ActivityNotFoundException) {
            Toast.makeText(this,"휴대폰 설정에서 접근성 → 설치된 앱을 여세요.",Toast.LENGTH_LONG).show()
        }
    }

    private fun setup(step: ControlSetup) {
        if (!foreground || busy || voice.active || isDestroyed) return
        if (readiness() != step) {
            refresh()
            return resetPreview("준비 상태가 바뀌었어요. 다시 확인해 주세요.")
        }
        when (step) {
            ControlSetup.IMPORT -> { options(true); ui.getModel.performClick() }
            ControlSetup.ENABLE -> { ui.switchMode.performClick(); resetPreview(readiness().hint) }
            ControlSetup.ACCESS -> openAccessibility()
            ControlSetup.UNSUPPORTED -> resetPreview(step.hint)
            ControlSetup.READY -> refresh()
        }
    }

    private fun chooseControl() {
        ui.closeTools()
        if (!foreground || busy || voice.active) return
        hideKeyboard()
        resetPreview()
        val step = readiness()
        if (step == ControlSetup.UNSUPPORTED) return resetPreview(step.hint)
        if (step != ControlSetup.READY) {
            AlertDialog.Builder(this).setTitle("Gemma 앱 조작 준비")
                .setMessage(step.hint + "\n\n조작을 승인하면 선택한 앱 창을 기기에서 분석해 버튼을 누르고 검색해요. 설정을 마친 뒤 다시 요청하세요.")
                .setNegativeButton("취소",null).setPositiveButton(step.action) { _,_ -> setup(step) }.show()
            return
        }
        val targets = AppCatalog(apps.entries.filter(AppMission::eligible))
        if (targets.entries.isEmpty()) return resetPreview("조작할 수 있는 앱을 찾지 못했어요.")
        AppPicker.show(this,targets,control=true) { askGoal(it) }
    }

    private fun askGoal(app: LauncherApp, initial: String = "") {
        if (!foreground || isDestroyed || busy || voice.active) return
        val field = Panel(this).entry("원하는 결과를 말하듯 입력하세요",Planner.MAX_INPUT)
        field.setText(initial)
        field.setSelection(field.length())
        val dialog = AlertDialog.Builder(this).setTitle("${app.title}에서 무엇을 할까요?")
            .setMessage(if (ReadingPosition.supported(app.pkg))
                "기사나 책을 첫 화면에 열어 둔 뒤 ‘현재 글 전체 요약해 줘’라고 요청하세요. 같은 글을 읽고 한 문단으로 정리해 드려요."
            else "Gemma가 실제 화면에서 다음 동작을 정해요. 메시지는 받는 사람과 내용을 함께 적어 주세요. 전송 직전에 다시 확인해요.")
            .setView(field).setNegativeButton("취소",null)
            .setPositiveButton(if (ui.autoApprove.isChecked) "요청 보내기" else "작업 확인",null).show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val request = field.text.toString().trim()
            if (QuestionIntent.isQuestion(request)) {
                dialog.dismiss()
                fill(request)
                preview()
                return@setOnClickListener
            }
            if (!PhoneTools.valid(request)) {
                field.error = "결제, 삭제, 인증 정보 없이 할 일을 적어 주세요."
                return@setOnClickListener
            }
            val focused = dialog.window?.decorView?.hasWindowFocus() == true
            dialog.dismiss()
            sent("${app.title} · $request")
            offerPhone(app,request,requested=focused,chosen=true)
        }
    }

    private fun reviewControl(mission: AppMission, fillCommand: Boolean, requested: Boolean = false) {
        if (!foreground || isDestroyed || busy || voice.active) return
        if (android.os.Build.VERSION.SDK_INT < 34) return resetPreview("Gemma 앱 조작은 Android 14부터 사용할 수 있어요.")
        if (fillCommand) sent("${mission.app.title}에서 ${mission.goal}")
        present(review.invalidate(), Plan.Control(mission,readiness()), "목표와 앱을 확인하세요. 30초 안에 선택할 수 있어요.",requested)
    }

    private fun editRoutine(initial:String) {
        ui.closeTools()
        if(!foreground || busy || voice.active) return
        hideKeyboard()
        resetPreview()
        RoutineEditor(this,initial,apps) { command ->
            if(foreground && !isDestroyed) {fill(command);preview(shortcut=true)}
        }.show()
    }

    private fun choosePicture() {
        ui.closeTools()
        if(!foreground || busy || voice.active) return
        hideKeyboard()
        resetPreview()
        if(!gemma) {
            AlertDialog.Builder(this).setTitle("이미지 질문 준비")
                .setMessage("기기에 저장한 이미지 한 장에 관해 질문하려면 설정에서 Gemma를 켜세요. 접근성 연결은 필요 없어요.")
                .setNegativeButton("취소",null).setPositiveButton("설정 보기") { _,_ -> options(true) }.show()
            return
        }
        AlertDialog.Builder(this).setTitle("이미지 질문")
            .setMessage("선택한 이미지 한 장을 기기에서 분석해요. 개인정보가 보이는 이미지는 피하세요.\n\nPNG, JPEG, WebP · 16 MB 이하")
            .setNegativeButton("취소",null)
            .setPositiveButton("이미지 선택") { _,_ ->
                try {
                    startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).apply {
                        type="image/*"
                        putExtra(Intent.EXTRA_LOCAL_ONLY,true)
                        putExtra(Intent.EXTRA_MIME_TYPES,arrayOf("image/jpeg","image/png","image/webp"))
                        addCategory(Intent.CATEGORY_OPENABLE)
                    },PICK_IMAGE)
                } catch(_:ActivityNotFoundException) { resetPreview("이미지 선택기를 열 수 없어요.") }
            }.show()
    }

    private fun chooseView(picked:LauncherApp?=null) {
        ui.closeTools()
        if (!foreground || voice.active || busy) return
        hideKeyboard()
        resetPreview()
        if (android.os.Build.VERSION.SDK_INT < 34) {
            resetPreview("화면 동행은 Android 14부터 지원합니다.")
            return
        }
        if (!gemma || !GuideService.available()) {
            AlertDialog.Builder(this).setTitle("화면 동행 준비")
                .setMessage("Gemma 모드와 화면 도우미가 필요해요. 설정에서 모델을 가져오고 화면 도우미를 켜세요.")
                .setPositiveButton("설정 보기") { _,_ -> options(true) }.setNegativeButton("취소",null).show()
            return
        }
        val choices = WatchApp.apps(this)
        fun confirmWatch(app: WatchApp) {
            val question = Panel(this).entry("어떤 화면인지 알려 줘",80)
            val expires = SystemClock.elapsedRealtime()+30_000
            val confirm = AlertDialog.Builder(this).setTitle("${app.label} · 화면 동행")
                .setMessage("${app.pkg}\n\n이 앱 창을 최대 90초간 약 1초 간격으로 확인해 바뀐 내용을 설명해요. 동행 중 ‘질문’을 누르면 글이나 음성으로 묻고 버튼 위치를 볼 수 있어요. 버튼은 직접 누르세요. 민감한 화면은 피하세요.\n\n질문을 적거나 비워 두세요.")
                .setView(question).setNegativeButton("취소",null)
                .setPositiveButton("동행 시작") { _,_ ->
                    val text=question.text.toString().trim()
                    when {
                        !foreground || SystemClock.elapsedRealtime()>=expires -> resetPreview("확인 시간이 지났어요.")
                        text.isNotEmpty() && !CompanionPolicy.valid(text) -> resetPreview("민감한 정보가 포함된 질문은 사용할 수 없어요.")
                        else -> GuideService.watch(this,app,text,ui.gpu.isChecked)?.let { resetPreview(it) }
                    }
                }.show()
            watchDialog = confirm
            confirm.setOnDismissListener { if (watchDialog===confirm) watchDialog=null }
            ui.observe.postDelayed({ if (!isDestroyed && confirm.isShowing) confirm.dismiss() },30_000)
        }
        val same = choices.firstOrNull { it.pkg==picked?.pkg }
        if (same!=null) confirmWatch(same)
        else AlertDialog.Builder(this).setTitle("어느 앱을 함께 볼까요?")
            .setItems(choices.map { it.label }.toTypedArray()) { _,i -> confirmWatch(choices[i]) }
            .setNegativeButton("취소",null).show()
    }

    private fun book() = RoutineBook(prefs.getString("routines", "").orEmpty(),
        prefs.getString("routineNames", "").orEmpty(), apps)
    private fun shortcuts() {
        if (!catalog.isInitialized()) return
        ui.names(book()) { invocation, focused ->
            if (available()) book().resolve(invocation)?.let { runSaved(it, invocation, focused) }
        }
    }
    private fun persist(list: List<String>, names: String) {
        prefs.edit().putString("routines", list.joinToString("\n")).putString("routineNames", names).apply()
        shortcuts()
    }
    private fun saveRoutine() {
        val command = submitted
        if (review.plan == null || Planner.example(command, apps) != review.plan) return
        val book = book()
        val next=Routines.add(book.commands,command,apps)
        if (next==null) { ui.status.text="루틴이 가득 찼어요. 내 루틴에서 하나를 삭제하세요."; return }
        persist(next, book.encode())
        ui.status.text = "저장했어요. ‘내 루틴’에서 이름을 붙여 보세요."
        ui.pin.text="내 루틴에 저장됨"
        ui.pin.isEnabled=false
    }
    private fun showRoutines() {
        ui.closeTools()
        hideKeyboard()
        resetPreview()
        val book = book()
        if (book.commands.isEmpty()) {
            resetPreview("명령 확인 후 ‘내 루틴에 저장’을 누르면 이 기기에 최대 8개까지 보관해요.")
            return
        }
        RoutineLibrary(this, book, ui.autoApprove.isChecked, { command, focused ->
            if (available()) runSaved(command,command,focused)
        }) { commands, names ->
            persist(commands, names)
            resetPreview(if (commands.size < book.commands.size) "루틴을 삭제했어요." else "루틴 이름을 저장했어요.")
            ui.revealPreview()
        }.show()
    }

    private fun fill(s: String) {
        ui.command.setText(s)
        ui.command.setSelection(ui.command.length())
    }

    private fun options(enabled: Boolean) {
        ui.closeTools()
        hideKeyboard()
        resetPreview()
        refresh()
        ui.showOptions(enabled)
    }

    private fun refresh() {
        shortcuts()
        val hasModel = model.isFile
        ui.controlHint.text = readiness().hint
        ui.mode.text = if (gemma) "Gemma 4 E2B   ·   " + if (ui.gpu.isChecked) "GPU" else "CPU" else "규칙 모드   ·   기기 내 실행"
        ui.accessStatus.text = if (GuideService.available()) "접근성 연결됨" else "접근성 꺼짐"
        ui.switchMode.visibility = if (hasModel) View.VISIBLE else View.GONE
        ui.remove.visibility = ui.switchMode.visibility
        ui.modelVoice.visibility = ui.switchMode.visibility
        ui.wave.visibility = if (hasModel && gemma) View.VISIBLE else View.GONE
        ui.vision.visibility = if (hasModel && android.os.Build.VERSION.SDK_INT >= 34) View.VISIBLE else View.GONE
        ui.warm.visibility = ui.switchMode.visibility
        ui.measure.visibility = ui.switchMode.visibility
        if (!busy) ui.measure.text = LocalModel.stats
        if (!micAllowed()) ui.listen.isChecked = false
        ui.gpu.visibility = ui.switchMode.visibility
        ui.switchMode.text = if (gemma) "규칙 모드로 전환" else "Gemma로 전환"
        ui.getModel.text = if (hasModel) "파일 다시 가져오기" else "모델 파일 가져오기"
        if (!busy) ui.info.text = if (hasModel && GemmaStartup.unsupported) GemmaStartup.ABI_HINT
            else if (hasModel) "검증한 모델이 준비됐어요. 현재 ${ui.mode.text}."
            else "규칙 모드는 바로 쓸 수 있어요. AI를 쓰려면 기기에 저장한 ${LocalModel.FILE} 파일을 선택하세요. 약 2.5 GB를 앱에 복사합니다."
    }

    private fun resetPreview(message: String = "") {
        review.invalidate()
        ui.showSummary(null)
        ui.result.visibility = View.GONE
        if (message.isNotEmpty() && ui.options.visibility!=View.VISIBLE) ui.showChat()
        ui.status.text = message
        ui.status.visibility = if (message.isEmpty()) View.GONE else View.VISIBLE
        if (message.isNotEmpty()) ui.revealPreview()
    }

    private fun hideKeyboard() {
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(ui.command.windowToken, 0)
        ui.command.clearFocus()
    }


    private fun runSaved(command: String, label: String, focused: Boolean) {
        if (!available() || command !in book().commands) return
        hideKeyboard()
        resetPreview()
        sent(label)
        submitted=command
        present(review.invalidate(),Planner.example(command,apps),"저장한 루틴을 확인해 주세요.",
            requested=true,dialogFocused=focused)
    }

    private fun offerPhone(app: LauncherApp, request: String, requested: Boolean = false, chosen: Boolean = false,
                           routed: Boolean=false) {
        present(review.invalidate(),Plan.Phone(PhoneTask(app,request),readiness()),"앱과 요청을 확인해 주세요.",
            requested,if (chosen) app else null,routed=routed)
    }

    private fun choosePhoneTarget(request: String) {
        val possible = AppCatalog(apps.entries.filter(AppMission::eligible))
        if (possible.entries.isEmpty()) return resetPreview("조작할 수 있는 앱이 없어요.")
        AppPicker.show(this,possible,control=true) { app -> if (available()) askGoal(app,request) }
    }

    /** Free speech and typed goals go to the model before legacy command matching. */
    private fun routePhone(request: String, spoken: Boolean, requested: Boolean) {
        val catalog = apps
        // Keep the opt-in one-shot voice path's model selection when auto approval is off.
        if (requested && (ui.autoApprove.isChecked || !spoken || !ui.voiceAction.isChecked)) {
            val picked = pickedApp?.takeIf { it == conversation.app }
            val explicit = AutoApproval.explicitPlan(request,catalog,picked,readiness(),TaskPermissions.read(prefs))
            if (explicit != null && (ui.autoApprove.isChecked || explicit is Plan.Direct ||
                explicit is Plan.Phone && TabNavigation.clock(explicit.task,catalog)!=null)) {
                present(review.invalidate(),explicit,"앱과 요청을 확인해 주세요.",requested=true)
                finishTalkRequest()
                return
            }
        }
        val directory = PhoneDirectory(catalog,conversation.app,request)
        val job = LocalModel.Job()
        val gpu = ui.gpu.isChecked
        currentJob = job
        busy = true
        ui.lock(true)
        ui.status.setText(R.string.phone_planning)
        ui.status.visibility = View.VISIBLE
        ui.revealPreview()
        LocalModel.worker.execute {
            val result = runCatching {
                var answer: PhoneRoute = PhoneRoute.Ask
                for (page in directory.pages) {
                    val code = LocalModel.infer(model,cacheDir,directory.prompt(page),gpu,null,job,
                        maxTokens=16,visionReady=true,appControl=true).code
                    answer = directory.decode(page,code)
                    if (answer != PhoneRoute.Ask) break
                }
                answer
            }
            runOnUiThread {
                if (isDestroyed || currentJob !== job) return@runOnUiThread
                currentJob=null
                busy=false
                ui.lock(false)
                if (!foreground || job.cancelled) return@runOnUiThread
                resetPreview()
                when (val route = result.getOrNull()) {
                    is PhoneRoute.Target -> {
                        val target = route.app
                        if (target !in apps.entries || apps.named(target.title).size > 1) {
                            if (spoken || talk.thinking) return@runOnUiThread clarifySpeech()
                            talk.stop()
                            return@runOnUiThread choosePhoneTarget(request)
                        }
                        if (route.launchOnly && catalog.matches(Planner.compact(request)).singleOrNull()==target)
                            present(review.invalidate(),Plan.Direct(target),"실행할 앱을 확인하세요.",requested=requested)
                        else offerPhone(target,request,requested=requested,routed=true)
                        if (!ui.autoApprove.isChecked && PhoneTools.canStart(spoken,ui.voiceAction.isChecked,request,catalog,target,review.plan,readiness()))
                            execute()
                    }
                    else -> {
                        // Configured routes, conversation and accessibility-free launches stay available.
                        if ((route == PhoneRoute.Chat && catalog.mentioned(request).isEmpty() && !PhoneTools.sendRequested(request)) ||
                            Planner.example(request,catalog) != null) {
                            preview(shortcut=true,alreadySent=true)
                        } else if (route != null && catalog.mentioned(request).singleOrNull()?.let(AppMission::eligible)==true) {
                            // Only offer a reviewed session. An unrecognized model response never executes.
                            offerPhone(catalog.mentioned(request).single(), request)
                        } else if (route!=null && (spoken || talk.thinking)) {
                            clarifySpeech()
                        } else {
                            ui.answer(if (route == null) "모델을 실행할 수 없어요. 설정에서 모델을 확인하세요."
                                else "앱과 할 일을 더 알려 주세요. 앱을 고르면 요청을 이어서 편집할 수 있어요.")
                            if (route != null) choosePhoneTarget(request)
                        }
                    }
                }
                finishTalkRequest()
            }
        }
    }

    private fun clarifySpeech() {
        val message="요청을 정확히 듣지 못했어요. 앱을 조작하려면 앱 이름과 할 일을 함께 말해 주세요."
        ui.answer(message)
        talk.reply(message)
    }

    private fun preview(shortcut: Boolean = false, alreadySent: Boolean = false, spoken: Boolean = false,
                        requested: Boolean = false) {
        if (!available()) return
        ui.closeTools()
        hideKeyboard()
        val original = if (alreadySent) submitted else ui.command.text.toString().trim()
        resetPreview()
        if (original.isEmpty()) return resetPreview("메시지를 입력하거나 +에서 명령 예시를 골라 주세요.")
        val question = QuestionIntent.isQuestion(original)
        val app = conversation.app
        if (!alreadySent && !shortcut && app == null) {
            ui.spaceAnswer(original)?.let { answer ->
                sent(original)
                reply(original,ChatReply(answer,listOf("남은 일 알려 줘","완료한 일 보여 줘","오늘의 브리핑")))
                return
            }
            if (!question) ui.spaceRequest(original)?.let { request ->
                talk.stop()
                fill("")
                ui.showHome()
                ui.openSpace(request)
                return
            }
        }
        conversation.newsSearch(original)?.takeUnless { question }?.let { search ->
            sent(original)
            talk.stop()
            ui.answer("‘${search.removeSuffix(" 검색해 줘")}’를 검색할 앱을 골라 주세요. 실행 전 요청을 다시 확인할 수 있어요.")
            choosePhoneTarget(search)
            return
        }
        conversation.basic(original,apps)?.let { response ->
            if (response.diagram != null) renderApps()
            sent(original)
            reply(original,response)
            return
        }
        // A question must never reach contextual shortcuts, a stored routine, the
        // app directory or the action classifier. This also applies to typed input.
        if (question) {
            if (!alreadySent) sent(original)
            if (!Planner.allowed(original) || !CompanionPolicy.valid(original)) {
                reply(original,ChatReply("앱을 조작하지 않았어요. 민감한 정보 없이 다시 질문해 주세요."))
                return
            }
            if (!gemma) {
                reply(original,ChatReply("질문으로 이해했어요. 자유롭게 대화하려면 설정에서 Gemma를 켜세요."))
                return
            }
            return answerOrPlan(original,original,review.invalidate(),conversation.prompt(original),chatOnly=true)
        }
        val followUp = gemma && conversation.isChatFollowUp(original)
        if ("루틴" in original) {
            val saved=book().resolve(original)
            if (saved!=null) {
                if (!alreadySent) sent(original)
                submitted=saved
                present(review.invalidate(),Planner.example(saved,apps),"저장한 루틴을 확인해 주세요.",requested)
                return
            }
        }
        // Exact local plans skip directory inference. Keep clock tab verification on the phone path.
        if (requested && ui.autoApprove.isChecked && !followUp) {
            val local=Planner.example(original,apps)
            val singleClock=local is Plan.Route && local.goals.singleOrNull() is Goal.Tab
            if (local!=null && !(singleClock && gemma && readiness()==ControlSetup.READY && !shortcut)) {
                if (!alreadySent) sent(original)
                present(review.invalidate(),local,"실행할 작업을 확인해 주세요.",requested=true)
                return
            }
        }
        val revisedSearch = conversation.changeSearch(original)
        val contextual = conversation.contextual(original)
        val speech = if (gemma && !shortcut && (spoken || talk.thinking) && !followUp &&
            revisedSearch==null && contextual==null && "루틴" !in original)
            SpokenRequest.classify(original,apps) else null
        if (speech==SpokenRequest.Kind.INCOMPLETE) {
            if (!alreadySent) sent(original)
            return clarifySpeech()
        }
        val chatOnly = speech==SpokenRequest.Kind.CHAT || gemma && conversation.directChat(original,apps,talk.thinking)
        if (speech==SpokenRequest.Kind.CHAT && Planner.allowed(original) && CompanionPolicy.valid(original)) {
            if (!alreadySent) sent(original)
            return answerOrPlan(original,original,review.invalidate(),conversation.prompt(original),chatOnly=true)
        }
        if (!shortcut && gemma && android.os.Build.VERSION.SDK_INT >= 34 &&
            PhoneTools.valid(original) && "루틴" !in original && !followUp && !chatOnly && revisedSearch==null &&
            contextual==null) {
            sent(original)
            return routePhone(original,spoken,requested)
        }
        if (!Planner.allowed(original)) {
            resetPreview("이 요청은 실행할 수 없어요. 민감한 정보 없이 입력해 주세요.")
            return
        }
        if (app!=null && Planner.compact(original) in listOf("열어줘","열어주세요","앱열어줘") &&
            contextual==null) return direct(app)
        if (!alreadySent) sent(original)
        val input = contextual ?: original
        if (input != original && input.length <= Planner.MAX_INPUT) submitted = input
        val known = Planner.example(input, apps)
        if (known == null) {
            AppMission.split(input,apps)?.let { (targets,goal) ->
                fun choose(target: LauncherApp) {
                    val request = AppMission.create(target,goal)
                    if (request == null) resetPreview("이 앱이나 요청은 자동 조작할 수 없어요. 민감한 정보 없이 화면 이동이나 검색을 요청하세요.")
                    else reviewControl(request,false,requested && targets.size==1)
                }
                if (targets.size == 1) choose(targets.single())
                else AppPicker.show(this,AppCatalog(targets),ambiguous=true,select=::choose)
                return
            }
        }
        if (known == null && "루틴" in Planner.compact(input)) {
            resetPreview("‘내 루틴’에서 이름을 확인하세요. 예를 들어 ‘아침 준비 루틴’이라고 불러 주세요.")
            return
        }
        if (known == null) {
            revisedSearch?.let { return reviewControl(it,false) }
            if (app!=null && (ReadingPosition.request.matches(Planner.compact(input)) ||
                    Regex("검색해|검색하고|찾아줘|탭열어|아래로내려|위로올려").containsMatchIn(Planner.compact(input)))) {
                AppMission.create(app,input)?.let { return reviewControl(it,false,requested) }
                return resetPreview("이 앱에서 지원하는 검색이나 화면 이동을 요청하세요.")
            }
        }
        val ticket = review.invalidate()
        if (known == null && !chatOnly && AppCatalog.isOpenRequest(input)) {
            val candidates = apps.matches(Planner.compact(input))
            if (candidates.size > 1) chooseApp(candidates)
            else resetPreview("열 앱을 찾지 못했어요. ‘설치된 앱’에서 이름을 확인하거나 직접 골라 주세요.")
            return
        }
        if (!gemma || known is Plan.Route || known is Plan.Direct) {
            if (known == null) {
                reply(original,ChatReply("규칙 모드에서는 앱 열기, 계산, 시계와 루틴을 도와드려요. 자유롭게 질문하려면 설정에서 Gemma를 켜세요.",
                    listOf("타이머가 어디 있어?", "계산기 열어 줘")))
                return
            }
            val controlled = known.steps().any { it !is Goal.Open }
            present(ticket, known, if (gemma && controlled) "자동 실행 시 조작 전에 Gemma가 화면을 확인해요." else "명령을 확인했어요. 30초 안에 선택하세요.",
                requested && contextual==null)
            return
        }
        // Conversation text is display-only. It never becomes a command, approval or target.
        val chatPrompt = if (known == null && CompanionPolicy.valid(input)) conversation.prompt(input) else null
        answerOrPlan(original,input,ticket,chatPrompt,chatOnly || followUp)
    }

    private fun answerOrPlan(original: String, input: String, ticket: Long, chatPrompt: String?, chatOnly: Boolean) {
        chatStartup.cancel()
        if (GemmaStartup.unsupported) {
            resetPreview()
            ui.answer(GemmaStartup.ABI_HINT)
            finishTalkRequest()
            return
        }
        busy = true
        ui.lock(true)
        ui.status.text = if (chatPrompt != null) "답변을 준비하고 있어요." else "기기에서 확인하고 있어요."
        ui.status.visibility = View.VISIBLE
        ui.revealPreview()
        val gpu = ui.gpu.isChecked
        val job = LocalModel.Job()
        currentJob = job
        LocalModel.worker.execute {
            val outcome = runCatching {
                val result=if (chatOnly || (chatPrompt!=null && !Planner.canPropose(input))) null
                    else LocalModel.classify(model, cacheDir, input, gpu, job)
                val text=if(result?.plan==null && chatPrompt!=null) {
                    val first=LocalModel.chat(model,cacheDir,chatPrompt,gpu,job) preview@{ raw ->
                        val fragment = conversation.previewText(raw) ?: return@preview false
                        runOnUiThread {
                            if (foreground && !isDestroyed && !job.cancelled && currentJob === job) {
                                ui.status.text = fragment
                                ui.revealPreview()
                            }
                        }
                        true
                    }.code
                    if (!job.cancelled && conversation.needsRetry(first))
                        LocalModel.chat(model,cacheDir,conversation.retryPrompt(input),gpu,job).code
                    else first
                } else null
                result to text
            }
            if (outcome.isFailure && !job.cancelled) runCatching { LocalModel.release() }
            runOnUiThread {
                if (isDestroyed || currentJob !== job) return@runOnUiThread
                busy = false
                ui.lock(false)
                currentJob = null
                if (!foreground || job.cancelled) return@runOnUiThread
                outcome.fold({ (r,text) ->
                    if(text!=null) {
                        resetPreview()
                        val answer = conversation.response(text)
                        if (answer == null) ui.answer("답변을 확인하기 어려워요. 질문을 조금만 바꿔 주세요.")
                        else reply(original,ChatReply(answer,listOf("더 쉽게 설명해 줘","한 줄로 요약해 줘")))
                    } else if (r != null) present(ticket, r.plan, "${r.backend}  ·  준비 ${r.loadMs} ms  ·  판단 ${r.generationMs} ms")
                }, {
                    resetPreview(if (gpu) "GPU 실행 실패. 설정에서 GPU를 끄고 다시 시도해 주세요."
                        else "모델을 실행할 수 없어요. 설정에서 ‘모델 미리 준비’를 확인하거나 규칙 모드로 전환하세요.")
                })
                finishTalkRequest()
            }
        }
    }

    private fun present(ticket: Long, plan: Plan?, details: String, requested: Boolean = false,
                        chosen: LauncherApp? = null, routed: Boolean=false, dialogFocused: Boolean=false) {
        if (!review.present(ticket, plan, SystemClock.elapsedRealtime())) return
        if (plan == null) {
            resetPreview(if (gemma) "지원하는 동작을 찾지 못했습니다. $details" else "지원하는 예시 문장과 도시 이름을 확인해 주세요.")
            return
        }
        // Editing a routine or previewing an example is never an execution request.
        val picked = chosen ?: pickedApp?.takeIf { it == conversation.app }
        val permissions=TaskPermissions.read(prefs)
        val auto = requested && permissions.enabled && available() && (chosen!=null || dialogFocused || hasWindowFocus()) &&
            !getSystemService(android.app.KeyguardManager::class.java).isKeyguardLocked &&
            (AutoApproval.allows(permissions.enabled,
                if (chosen!=null && plan is Plan.Phone) plan.task.request else submitted,
                plan,apps,picked,readiness(),GuideService.available(),permissions,routed) ||
                !routed && plan !is Plan.Phone && plan !is Plan.Control &&
                    AutoApproval.localPlan(submitted,plan,apps,GuideService.available()))
        conversation.offered(plan,apps)
        resumeTarget=conversation.target()
        renderApps()
        if (auto && review.isCurrent(ticket)) {
            talk.stop()
            ui.answer("자동 승인 · ${plan.title}")
            return execute()
        }
        val search=(plan as? Plan.Control)?.mission?.takeIf { it.searchOnly }
        val guidance=when {
            search!=null -> "검색 결과에서 멈출게요. 검색어가 앱에 전달되고 기록에 남을 수 있어요."
            plan is Plan.Phone -> "${plan.task.app.title} 화면을 보면서 진행할게요."
            plan is Plan.Control -> "선택한 앱에서 할 일을 확인해 주세요."
            plan.steps().any { it !is Goal.Open } -> "직접 따라 하거나 자동 실행할 수 있어요."
            else -> "열 화면을 확인해 주세요."
        }
        ui.answer(guidance)
        ui.status.text = when {
            requested && permissions.enabled && plan is Plan.Phone && plan.setup==ControlSetup.READY ->
                "자동 승인 보류 · 앱과 요청, 추가 권한을 확인해 주세요."
            search!=null -> "30초 안에 확인해 주세요."
            else -> details
        }
        ui.status.visibility = View.VISIBLE
        ui.result.visibility = View.VISIBLE
        if(search?.app?.pkg==HomeApps.YOUTUBE && search.query in listOf("고양이","강아지"))
            ui.followUp(listOf(if(search.query=="강아지") "고양이로 바꿔 줘" else "강아지로 바꿔 줘"))
        val line = submitted
        ui.revise.visibility = if (Planner.example(line, apps) == plan) View.VISIBLE else View.GONE
        ui.pin.visibility = ui.revise.visibility
        ui.pin.isEnabled = line !in book().commands
        ui.pin.text = if (ui.pin.isEnabled) "내 루틴에 저장" else "내 루틴에 저장됨"
        ui.resultTitle.text = if (search!=null) "${search.app.title} 검색" else plan.title
        val direct = (plan as? Plan.Direct)?.target as? LauncherApp
        ui.controlPicked.visibility = if (direct != null && AppMission.eligible(direct) &&
            readiness() != ControlSetup.UNSUPPORTED) View.VISIBLE else View.GONE
        val steps = plan.steps()
        ui.teach.visibility = if (steps.any { it !is Goal.Open }) View.VISIBLE else View.GONE
        ui.teachNote.visibility = ui.teach.visibility
        val controlSetup = (plan as? Plan.Control)?.setup ?: (plan as? Plan.Phone)?.setup
        val needsAccess = steps.isNotEmpty() && !GuideService.available()
        ui.resultBody.text = buildString {
            if (search!=null) {
                append("${search.app.pkg}\n검색어　‘${search.query}’\n")
                append("이 앱 화면을 읽고 눌러요. 민감한 화면은 피하세요. 최대 2분 · 8회 조작")
            } else append(plan.detail)
            if (controlSetup != null && controlSetup != ControlSetup.READY)
                append("\n${controlSetup.hint} 설정을 마친 뒤 명령을 다시 확인하세요.")
            if ((plan == Plan.Calculator || steps.any { it is Goal.Math || it is Goal.Key ||
                    (it is Goal.Open && it.target == Destination.CALCULATOR) }) &&
                Launchers.calculator(this@MainActivity).component?.packageName == packageName)
                append("\n이 작업은 샌즈 내장 계산기를 사용해요.")
            if (steps.isNotEmpty()) {
                if (needsAccess) append("\n\n설정에서 ‘샌즈 · 화면 도우미’를 켜고 다시 확인하세요.")
                else {
                    append("\n\n자동 실행은 화면을 읽고 조작해요. 작업 막대에서 중지할 수 있어요.")
                    if (gemma && imageMode() && steps.any { it is Goal.Math || it is Goal.Find || it is Goal.Key })
                        append("\n연습장과 계산기 창 이미지를 기기 안에서 분석해요.")
                    if (ui.listen.isChecked) append(if (VoiceCapture.enabled(this@MainActivity)) "\n작업 중 마이크를 최대 60초 켜요. 발화는 6번까지 받아요." else "\n마이크를 최대 12초 동안 한 번 켜요.")
                }
            }
        }
        ui.execute.text = when {
            needsAccess -> "설정 보기"
            controlSetup != null -> controlSetup.action
            steps.isNotEmpty() -> "자동 실행"
            else -> "실행"
        }
        ui.revealPreview()
        ui.result.postDelayed({
            if (!isDestroyed && review.isCurrent(ticket)) resetPreview("확인 시간이 지났어요. 다시 확인해 주세요.")
        }, 30_000L)
    }

    private fun teach() {
        val expected = review.plan ?: return
        if (!foreground || busy || voice.active || expected.steps().none { it !is Goal.Open }) return
        if (!GuideService.available()) { options(true); return }
        AlertDialog.Builder(this).setTitle("직접 따라하기")
            .setMessage("${expected.title}\n\n첫 화면을 열고 최대 2분 동안 다음 위치를 안내해요. 표시된 버튼은 직접 누르세요. 화면 도우미가 결과를 읽고, 다음 앱은 확인 후 열어요. 화면 캡처와 마이크는 꺼져 있어요.")
            .setNegativeButton("취소", null).setPositiveButton("안내 시작") { _, _ ->
                if (!foreground || busy || voice.active || review.consume(SystemClock.elapsedRealtime()) !== expected) {
                    resetPreview("다시 확인해 주세요.")
                } else {
                    resetPreview()
                    GuideService.teach(this, expected.steps())?.let { resetPreview(it) }
                }
            }.show()
    }

    private fun execute() {
        if (!foreground) return
        val plan = review.consume(SystemClock.elapsedRealtime())
        if (plan == null) { resetPreview("다시 확인해 주세요."); return }
        resetPreview()
        val steps = plan.steps()
        if (steps.isNotEmpty() && !GuideService.available()) { options(true); return }
        try {
            when (plan) {
                is Plan.Phone -> {
                    if (readiness() != ControlSetup.READY || plan.setup != ControlSetup.READY) {
                        setup(readiness())
                        return
                    }
                    GuideService.phone(this,plan.task,apps,ui.gpu.isChecked)?.let { resetPreview(it) }
                }
                is Plan.Control -> {
                    // Approval to visit settings is never approval to execute a task.
                    if (!plan.mayStart(readiness())) { setup(plan.setup); return }
                    GuideService.control(this,plan.mission,ui.gpu.isChecked)?.let { resetPreview(it) }
                }
                is Plan.Direct -> {
                    val intent=Launchers.intent(this,plan.target)
                    if (intent==null) resetPreview("${plan.target.title} 화면을 찾지 못했어요.")
                    else startActivity(intent)
                }
                Plan.Display -> startActivity(Intent(Settings.ACTION_DISPLAY_SETTINGS))
                Plan.Wifi -> startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
                Plan.Calculator -> startActivity(Launchers.calculator(this))
                is Plan.Digit, is Plan.Route -> {
                    val settings = Options(gemma, ui.gpu.isChecked, imageMode(), ui.listen.isChecked && micAllowed())
                    GuideService.begin(this, steps, settings)?.let { resetPreview(it) }
                }
            }
        } catch (_: RuntimeException) {
            GuideService.cancel()
            resetPreview("기기에서 이 화면을 열 수 없습니다.")
        }
    }

    private fun transcribe(input: () -> ByteArray) {
        if (!gemma || busy) return
        val gpu = ui.gpu.isChecked
        val job = LocalModel.Job()
        currentJob = job
        busy = true
        ui.lock(true)
        resetPreview("${Dictation.preferred}로 한국어 음성을 받아쓰고 있어요…")
        LocalModel.worker.execute {
            val output = runCatching {
                val wave = input()
                try { Dictation.recognize(this@MainActivity,wave,gpu,job) }
                finally { wave.fill(0) }
            }
            runOnUiThread {
                if (isDestroyed || currentJob !== job) return@runOnUiThread
                currentJob = null
                busy = false
                ui.lock(false)
                if (job.cancelled || !foreground) return@runOnUiThread
                val out = output.getOrNull()
                if (out == null) resetPreview(if (output.exceptionOrNull() is IllegalArgumentException) SpeechAudio.FORMAT
                    else "받아쓰기를 실행하지 못했어요. 모델과 입력 파일을 확인하세요.")
                else {
                    val words = SpeechAudio.clean(out.code)
                    if (words == null) resetPreview("음성을 확인하지 못했어요. 다시 시도하세요.")
                    else { fill(words); resetPreview(Dictation.status(out)) }
                }
            }
        }
    }

    private fun microphone() {
        if (talk.active || !foreground || busy) return
        if (voice.active) { stopListening(); return }
        resetPreview()
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), MIC)
            return
        }
        hideKeyboard()
        ui.lock(true, listening = true)
        if (ui.chatting) {
            ui.status.text = "듣고 있어요. 한국어로 말씀해 주세요."
            ui.status.visibility = View.VISIBLE
            ui.revealPreview()
        }
        voice.start()
        // The service can bind after the home screen appears. Kanana has its
        // own worker, so a missing Gemma runtime can load during the utterance.
        if (BuildConfig.KANANA && ui.modelVoice.isChecked)
            preparePhoneModel(prime=ui.autoApprove.isChecked)
    }

    private fun stopListening() {
        voice.stop()
        ui.lock(false)
        if (ui.chatting) resetPreview("음성 입력을 취소했어요.")
        else Toast.makeText(this,"음성 입력을 취소했어요.",Toast.LENGTH_SHORT).show()
    }

    private fun heard(text: String?, message: String) {
        ui.lock(false)
        if (!ui.chatting && text == null) {
            Toast.makeText(this,message,Toast.LENGTH_LONG).show()
            return
        }
        if (text != null) fill(text)
        if (text != null && !voice.doubtful && gemma && available() && android.os.Build.VERSION.SDK_INT >= 34)
            return preview(spoken=true,requested=true)
        resetPreview(message)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, results)
        if (requestCode == TALK_MIC) {
            if (results.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
                ui.startTalk.postDelayed({
                    if (available() && hasWindowFocus()) startTalk()
                    else if (foreground) Toast.makeText(this, "음성 대화를 눌러 시작하세요.", Toast.LENGTH_SHORT).show()
                },250)
            } else resetPreview("마이크 없이도 글자로 입력할 수 있어요.")
            return
        }
        if (requestCode == LIVE_MIC) {
            ui.listen.isChecked = results.firstOrNull() == PackageManager.PERMISSION_GRANTED
            if (!ui.listen.isChecked) Toast.makeText(this, "작업 중 음성 개입은 꺼져 있어요.", Toast.LENGTH_SHORT).show()
            return
        }
        if (requestCode == MIC && results.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            ui.voice.post {
                if (isDestroyed) return@post
                when {
                    hasWindowFocus() -> microphone()
                    ui.chatting -> resetPreview("마이크 준비 완료. 마이크 버튼을 눌러 주세요.")
                    else -> Toast.makeText(this, "마이크가 준비됐어요. 구체를 눌러 말씀해 주세요.", Toast.LENGTH_SHORT).show()
                }
            }
        } else if (requestCode == MIC) resetPreview("마이크 없이도 글자로 입력할 수 있어요.")
    }

    @Deprecated("Local file chooser")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == PICK_IMAGE && resultCode == RESULT_OK && gemma) {
            val uri=data?.data?.takeIf { it.scheme=="content" } ?: return
            startActivity(Intent(this,InquiryActivity::class.java).setData(uri))
            return
        }
        if (requestCode == PICK_WAVE && resultCode == RESULT_OK) {
            val file = data?.data ?: return
            transcribe { requireNotNull(contentResolver.openInputStream(file)).use(SpeechAudio::read) }
            return
        }
        if (requestCode != PICK_MODEL || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        ui.showOptions(true)
        if (model.parentFile!!.usableSpace < 2_750_000_000L) {
            ui.info.setText(R.string.model_space)
            return
        }
        busy = true
        ui.lock(true)
        ui.info.text = "모델을 확인합니다…"
        LocalModel.worker.execute {
            val result = runCatching {
                requireNotNull(contentResolver.openInputStream(uri)).use { input ->
                    LocalModel.install(input, model) { mb ->
                        runOnUiThread { if (!isDestroyed) ui.info.text = getString(R.string.model_copy,mb) }
                    }
                }
            }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                busy = false
                ui.lock(false)
                if (result.isSuccess) {
                    gemma = true
                    prefs.edit().putBoolean("gemma", true).apply()
                    refresh()
                    prepareHomeModel()
                } else {
                    notice = if (result.exceptionOrNull() is IllegalArgumentException)
                        "지정된 E2B 모델과 일치하지 않습니다. 개발 안내의 파일을 확인해 주세요."
                    else "파일을 가져오지 못했어요. 저장 공간과 원본 파일을 확인하세요."
                    ui.info.text = notice
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        val context = applicationContext
        val scan = lazy { runCatching { Launchers.catalog(context) }.getOrDefault(AppCatalog.EMPTY) }
        catalog = scan
        // Warm the index off the UI thread. Refresh after leaving the app to install or remove apps.
        kotlin.concurrent.thread(name = "launcher-index") {
            scan.value
            runOnUiThread { if (!isDestroyed && catalog === scan) { shortcuts();renderApps() } }
        }
    }

    override fun onResume() {
        super.onResume()
        foreground = true
        visible = true
        if (BuildConfig.KANANA && gemma && ui.modelVoice.isChecked && micAllowed())
            Dictation.warmIfInstalled(this)
        ui.refreshHome()
        ui.command.postDelayed(briefingClock,60_000L - System.currentTimeMillis() % 60_000L)
        GuideService.cancel()
        refresh()
        prepareHomeModel()
        // Binding may complete just after Android returns from the accessibility screen.
        if (!GuideService.available()) ui.controlHint.postDelayed({
            if (foreground && !isDestroyed && GuideService.available()) {
                ui.controlHint.text = readiness().hint
                ui.accessStatus.text = "접근성 연결됨"
                prepareHomeModel()
            }
        }, 900)
        notice?.let { ui.info.text = it; notice = null }
        GuideService.takeFeedback()?.let { resetPreview(); ui.answer(it) }
        GuideService.takeSummary()?.let { ui.showSummary(it) }
        val pending = handoff
        if (pending != null && intent.getLongExtra("handoff", -1L) == pending.first) {
            handoff = null
            options(false)
            fill(pending.second.orEmpty())
            resetPreview("이전 작업을 중지했어요. 새 명령을 확인하세요.")
            if (pending.second == null) ui.voice.postDelayed({
                if (foreground && !isDestroyed && !busy && !voice.active) microphone()
            }, 350)
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus && ::talk.isInitialized) talk.stop()
    }

    override fun onPause() {
        foreground = false
        visible = false
        chatStartup.cancel()
        ui.command.removeCallbacks(briefingClock)
        talk.stop()
        watchDialog?.dismiss()
        watchDialog=null
        currentJob?.cancel()
        if (voice.active) {
            voice.stop()
            ui.lock(false)
        }
        resetPreview()
        super.onPause()
    }

    override fun onTrimMemory(level: Int) { super.onTrimMemory(level); LocalModel.trim(level) }

    override fun onDestroy() {
        chatStartup.cancel()
        talk.stop()
        voice.stop()
        ui.closeTools()
        conversation.clear()
        if (isFinishing) LocalModel.worker.execute { Dictation.release(); LocalModel.release() }
        super.onDestroy()
    }

    @Deprecated("Handles settings inside this single activity")
    override fun onBackPressed() {
        when {
            talk.active -> talk.stop("음성 대화를 마쳤어요.")
            voice.active -> stopListening()
            busy -> { resetPreview("진행 중인 결과를 무시합니다."); moveTaskToBack(true) }
            ui.options.visibility == View.VISIBLE -> options(false)
            review.plan != null -> resetPreview("취소했습니다.")
            ui.chatting || conversation.app!=null -> home()
            ui.backWithinHome() -> Unit
            else -> super.onBackPressed()
        }
    }

    companion object {
        private const val PICK_MODEL = 1
        private const val MIC = 2
        private const val LIVE_MIC = 3
        private const val PICK_WAVE = 4
        private const val PICK_IMAGE = 5
        private const val TALK_MIC = 6
        private var handoff: Pair<Long, String?>? = null
        /** Read on the main thread, to keep the model loaded while the user is in a conversation. */
        var visible = false
            private set
        fun offer(words: String?): Long {
            val id = SystemClock.elapsedRealtimeNanos()
            handoff = id to words
            return id
        }
    }
}
