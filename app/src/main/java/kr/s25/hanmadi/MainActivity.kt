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
    private val review = Review()
    private val prefs by lazy { getSharedPreferences("options", MODE_PRIVATE) }
    private val model by lazy { File(noBackupFilesDir, LocalModel.FILE) }
    private var gemma = false
    private var busy = false
    private var foreground = false
    private var notice: String? = null
    private var currentJob: LocalModel.Job? = null
    private fun micAllowed() = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    private fun imageMode() = android.os.Build.VERSION.SDK_INT >= 34 && ui.vision.isChecked


    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = Screen(this)
        voice = KoreanVoice(this, ::heard)
        gemma = model.isFile && prefs.getBoolean("gemma", false)
        ui.observe.setOnClickListener { chooseView() }
        ui.picture.setOnClickListener { choosePicture() }
        ui.compose.setOnClickListener { editRoutine("") }
        ui.revise.setOnClickListener { editRoutine(ui.command.text.toString().trim()) }
        ui.pin.setOnClickListener { saveRoutine() }
        ui.routines.setOnClickListener { showRoutines() }
        ui.settings.setOnClickListener { options(true) }
        ui.back.setOnClickListener { options(false) }
        ui.accessibility.setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        ui.switchMode.setOnClickListener {
            gemma = !gemma && model.isFile
            if (!gemma) LocalModel.worker.execute { LocalModel.release() }
            prefs.edit().putBoolean("gemma", gemma).apply()
            options(false)
        }
        ui.wave.setOnClickListener {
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
        ui.modelVoice.setOnCheckedChangeListener { _, enabled -> prefs.edit().putBoolean("modelVoice", enabled).apply() }
        ui.pad.isChecked = prefs.getBoolean("pad",false)
        ui.pad.setOnCheckedChangeListener { _, enabled -> prefs.edit().putBoolean("pad", enabled).apply() }
        ui.gpu.isChecked = prefs.getBoolean("gpu", false)
        ui.gpu.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean("gpu", checked).apply()
            refresh()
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
                        prefs.edit().putBoolean("gemma", false).apply()
                        LocalModel.worker.execute { LocalModel.release() }
                        refresh()
                    } else ui.info.text = "파일을 삭제하지 못했습니다."
                }.show()
        }
        ui.command.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { resetPreview() }
            override fun afterTextChanged(s: Editable?) {}
        })
        ui.command.setOnEditorActionListener { _, _, _ -> preview(); true }
        ui.check.setOnClickListener { preview() }
        ui.voice.setOnClickListener { microphone() }
        ui.examples.forEachIndexed { i, item ->
            item.setOnClickListener { fill(Planner.samples[i]); preview() }
        }
        ui.reject.setOnClickListener { resetPreview("취소했습니다.") }
        ui.execute.setOnClickListener { execute() }
        refresh()
        resetPreview()
    }

    private fun editRoutine(initial:String) {
        if(!foreground || busy || voice.active) return
        hideKeyboard()
        resetPreview()
        RoutineEditor(this,initial) { command ->
            if(foreground && !isDestroyed) {fill(command);preview()}
        }.show()
    }

    private fun choosePicture() {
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

    private fun chooseView() {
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
        val apps = WatchApp.apps(this)
        AlertDialog.Builder(this).setTitle("어느 앱을 함께 볼까요?")
            .setItems(apps.map { it.label }.toTypedArray()) { _, i ->
                val app = apps[i]
                val question = android.widget.EditText(this).apply {
                    hint="어떤 화면인지 알려 줘"
                    inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                    filters=arrayOf(android.text.InputFilter.LengthFilter(80))
                    importantForAutofill=View.IMPORTANT_FOR_AUTOFILL_NO
                    isSaveEnabled=false
                }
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
                ui.observe.postDelayed({ if (!isDestroyed && confirm.isShowing) confirm.dismiss() },30_000)
            }.setNegativeButton("취소",null).show()
    }

    private fun saved() = Routines.list(prefs.getString("routines","").orEmpty())
    private fun persist(list: List<String>) {
        prefs.edit().putString("routines",list.joinToString("\n")).apply()
    }
    private fun saveRoutine() {
        val command = ui.command.text.toString().trim()
        if (review.plan == null || Planner.example(command) != review.plan) return
        val next=Routines.add(saved(),command)
        if (next==null) { ui.status.text="루틴이 가득 찼어요. 내 루틴에서 하나를 삭제하세요."; return }
        persist(next)
        ui.pin.text="내 루틴에 저장됨"
        ui.pin.isEnabled=false
    }
    private fun showRoutines() {
        hideKeyboard()
        resetPreview()
        val list=saved()
        if (list.isEmpty()) {
            resetPreview("명령 확인 후 ‘내 루틴에 저장’을 누르면 이 기기에 최대 8개까지 보관해요.")
            return
        }
        AlertDialog.Builder(this).setTitle("내 루틴  ·  ${list.size}/8")
            .setItems(list.toTypedArray()) { _, i -> fill(list[i]); preview() }
            .setNegativeButton("닫기",null).setNeutralButton("삭제…") { _,_ ->
                AlertDialog.Builder(this).setTitle("지울 루틴을 고르세요")
                    .setItems(list.toTypedArray()) { _,i ->
                        persist(list - list[i])
                        resetPreview("루틴을 지웠어요.")
                    }.setNegativeButton("취소",null).show()
            }.show()
    }

    private fun fill(s: String) {
        ui.command.setText(s)
        ui.command.setSelection(ui.command.length())
    }

    private fun options(enabled: Boolean) {
        hideKeyboard()
        resetPreview()
        refresh()
        ui.showOptions(enabled)
    }

    private fun refresh() {
        val hasModel = model.isFile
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
        if (!busy) ui.info.text = if (hasModel) "검증한 모델이 준비됐어요. 현재 ${ui.mode.text}."
            else "규칙 모드는 바로 쓸 수 있어요. AI를 쓰려면 기기에 저장한 ${LocalModel.FILE} 파일을 선택하세요. 약 2.5 GB를 앱에 복사합니다."
    }

    private fun resetPreview(message: String = "") {
        review.invalidate()
        ui.result.visibility = View.GONE
        ui.sampleArea.visibility = View.VISIBLE
        ui.status.text = message
        ui.status.visibility = if (message.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun hideKeyboard() {
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(ui.command.windowToken, 0)
        ui.command.clearFocus()
    }

    private fun preview() {
        if (busy || voice.active || !foreground) return
        hideKeyboard()
        val input = ui.command.text.toString().trim()
        resetPreview()
        if (!Planner.allowed(input)) {
            resetPreview(if (input.isEmpty()) "명령을 입력하거나 아래에서 예시를 골라 주세요." else "이번 실험에서 처리할 수 없는 요청입니다.")
            return
        }
        val ticket = review.invalidate()
        val known = Planner.example(input)
        if (!gemma || known is Plan.Route || known is Plan.Direct) {
            val controlled = known?.steps()?.any { it !is Goal.Open } == true
            present(ticket, known, if (gemma && controlled) "각 조작 전에 Gemma가 화면을 확인해요." else "명령을 확인했어요. 30초 안에 실행하세요.")
            return
        }
        busy = true
        ui.lock(true)
        ui.status.text = "기기에서 명령을 확인하고 있어요. 첫 로딩은 오래 걸릴 수 있어요."
        ui.status.visibility = View.VISIBLE
        val gpu = ui.gpu.isChecked
        val job = LocalModel.Job()
        currentJob = job
        LocalModel.worker.execute {
            val outcome = runCatching { LocalModel.classify(model, cacheDir, input, gpu, job) }
            if (outcome.isFailure) runCatching { LocalModel.release() }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                busy = false
                ui.lock(false)
                currentJob = null
                if (!foreground || job.cancelled) return@runOnUiThread
                outcome.fold({ r ->
                    present(ticket, r.plan, "${r.backend}  ·  준비 ${r.loadMs} ms  ·  판단 ${r.generationMs} ms")
                }, {
                    resetPreview(if (gpu) "GPU 실행 실패. 설정에서 GPU를 끄고 다시 시도해 주세요."
                        else "모델을 실행할 수 없어요. 설정에서 ‘모델 미리 준비’를 확인하거나 규칙 모드로 전환하세요.")
                })
            }
        }
    }

    private fun present(ticket: Long, plan: Plan?, details: String) {
        if (!review.present(ticket, plan, SystemClock.elapsedRealtime())) return
        if (plan == null) {
            resetPreview(if (gemma) "지원하는 동작을 찾지 못했습니다. $details" else "지원하는 예시 문장과 도시 이름을 확인해 주세요.")
            return
        }
        ui.revealPreview()
        ui.status.text = details
        ui.status.visibility = View.VISIBLE
        ui.sampleArea.visibility = View.GONE
        ui.result.visibility = View.VISIBLE
        val line = ui.command.text.toString().trim()
        ui.revise.visibility = if (Planner.example(line) == plan) View.VISIBLE else View.GONE
        ui.pin.visibility = if (Planner.example(line) == plan) View.VISIBLE else View.GONE
        ui.pin.isEnabled = line !in saved()
        ui.pin.text = if (ui.pin.isEnabled) "내 루틴에 저장" else "내 루틴에 저장됨"
        ui.resultTitle.text = plan.title
        val steps = plan.steps()
        val needsAccess = steps.isNotEmpty() && !GuideService.available()
        ui.resultBody.text = buildString {
            append(plan.detail)
            if ((plan == Plan.Calculator || steps.any { it is Goal.Math || it is Goal.Key ||
                    (it is Goal.Open && it.target == Destination.CALCULATOR) }) &&
                Launchers.calculator(this@MainActivity).component?.packageName == packageName)
                append("\n이 작업은 샌즈 내장 계산기를 사용해요.")
            if (steps.isNotEmpty()) {
                if (needsAccess) append("\n\n설정에서 ‘샌즈 · 화면 도우미’를 켜고 다시 확인하세요.")
                else {
                    append("\n\n화면을 읽고 조작합니다. 위쪽 작업 막대에서 언제든 중지할 수 있어요.")
                    if (gemma && imageMode() && steps.any { it is Goal.Math || it is Goal.Find || it is Goal.Key })
                        append("\n연습장과 계산기 창 이미지를 기기 안에서 분석해요.")
                    if (ui.listen.isChecked) append(if (VoiceCapture.enabled(this@MainActivity)) "\n작업 중 마이크를 최대 60초 켜요. 발화는 6번까지 받아요." else "\n마이크를 최대 12초 동안 한 번 켜요.")
                }
            }
        }
        ui.execute.text = if (needsAccess) "설정 보기" else "실행"
        ui.result.postDelayed({
            if (!isDestroyed && review.isCurrent(ticket)) resetPreview("확인 시간이 지났어요. 다시 확인해 주세요.")
        }, 30_000L)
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
        resetPreview("Gemma가 한국어 음성을 받아쓰고 있어요…")
        LocalModel.worker.execute {
            val output = runCatching {
                val wave = input()
                try { LocalModel.infer(model, cacheDir, SpeechAudio.PROMPT, gpu, null, job, wave, 64) }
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
                    else { fill(words); resetPreview("기기에서 받아썼어요  ·  ${out.generationMs} ms\n문장을 확인하고 명령 확인을 누르세요.") }
                }
            }
        }
    }

    private fun microphone() {
        if (voice.active) { voice.stop(); heard(null, "듣기를 중단했습니다."); return }
        resetPreview()
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), MIC)
            return
        }
        hideKeyboard()
        ui.lock(true, listening = true)
        ui.status.text = "한국어로 한 가지 작업을 말해 주세요."
        ui.status.visibility = View.VISIBLE
        voice.start()
    }

    private fun heard(text: String?, message: String) {
        ui.lock(false)
        if (text != null) fill(text)
        resetPreview(message)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, results)
        if (requestCode == LIVE_MIC) {
            ui.listen.isChecked = results.firstOrNull() == PackageManager.PERMISSION_GRANTED
            if (!ui.listen.isChecked) Toast.makeText(this, "작업 중 음성 개입은 꺼져 있어요.", Toast.LENGTH_SHORT).show()
            return
        }
        if (requestCode == MIC && results.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            ui.voice.post { if (!isDestroyed && hasWindowFocus()) microphone() else if (!isDestroyed) resetPreview("마이크 준비 완료. 말하기를 눌러 주세요.") }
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

    override fun onResume() {
        super.onResume()
        foreground = true
        GuideService.cancel()
        refresh()
        notice?.let { ui.info.text = it; notice = null }
        GuideService.takeFeedback()?.let { resetPreview(it) }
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

    override fun onPause() {
        foreground = false
        currentJob?.cancel()
        if (voice.active) {
            voice.stop()
            ui.lock(false)
        }
        resetPreview()
        super.onPause()
    }

    override fun onDestroy() {
        voice.stop()
        if (isFinishing) LocalModel.worker.execute { LocalModel.release() }
        super.onDestroy()
    }

    @Deprecated("Handles settings inside this single activity")
    override fun onBackPressed() {
        when {
            voice.active -> { voice.stop(); heard(null, "듣기를 중단했습니다.") }
            busy -> { resetPreview("진행 중인 결과를 무시합니다."); moveTaskToBack(true) }
            ui.options.visibility == View.VISIBLE -> options(false)
            review.plan != null -> resetPreview("취소했습니다.")
            else -> super.onBackPressed()
        }
    }

    companion object {
        private const val PICK_MODEL = 1
        private const val MIC = 2
        private const val LIVE_MIC = 3
        private const val PICK_WAVE = 4
        private const val PICK_IMAGE = 5
        private var handoff: Pair<Long, String?>? = null
        fun offer(words: String?): Long {
            val id = SystemClock.elapsedRealtimeNanos()
            handoff = id to words
            return id
        }
    }
}
