package kr.s25.hanmadi

import android.app.Activity
import android.app.Instrumentation
import android.content.res.Configuration
import android.os.Bundle
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.Locale

/** Installed separately for a local comparison. No activity, microphone or accessibility actions. */
class HybridProbe : Instrumentation() {
    private var mode = ""
    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        mode = arguments?.getString("mode").orEmpty()
        start()
    }
    fun report(message: String) = sendStatus(0,Bundle().apply { putString("check",message) })
    override fun onStart() {
        try {
            val prefs = targetContext.getSharedPreferences("options",0)
            val routines = prefs.getString("routines","").orEmpty()
            val spaces = targetContext.getSharedPreferences("my_spaces",0).getString("spaces_v1","[]").orEmpty()
            fun ByteArray.hex() = joinToString("") { "%02x".format(it) }
            fun digest() = MessageDigest.getInstance("SHA-256")
            val data = listOf(routines,prefs.getString("routineNames",""),spaces).joinToString("\u0000")
            report("SAVED count=${routines.lines().count{it.isNotBlank()}} digest=${digest().digest(data.toByteArray()).hex()}")
            report("OPTIONS gemma=${prefs.getBoolean("gemma",false)} localVoice=${prefs.getBoolean("modelVoice",true)} gpu=${prefs.getBoolean("gpu",false)}")
            if (mode=="snapshot") {
                val model = File(targetContext.noBackupFilesDir,"gemma-4-E2B-it.litertlm")
                val hash = digest()
                model.inputStream().use { stream ->
                    val buf = ByteArray(256*1024)
                    while (true) {
                        val n=stream.read(buf)
                        if (n<0) break
                        hash.update(buf,0,n)
                    }
                }
                report("GEMMA size=${model.length()} sha=${hash.digest().hex()}")
            } else if (mode=="launcher") checkClockLabels()
            else if (mode=="direct" || mode=="benchmark") HybridCases.direct(this,mode=="benchmark")
            else if (mode=="hybrid") HybridCases.run(this)
            else error("mode")
            finish(Activity.RESULT_OK,Bundle().apply { putString("result","PASS") })
        } catch (e:Throwable) {
            val cause = generateSequence(e){it.cause}.last()
            report("FAIL ${cause.javaClass.simpleName} ${cause.stackTrace.firstOrNull()}")
            finish(Activity.RESULT_CANCELED,Bundle())
        }
    }

    // Re-read actual translations from the installed clock. Only resolve the
    // explicit intent; this probe never opens an app or approves a request.
    private fun checkClockLabels() {
        val c = targetContext
        val clock = Launchers.catalog(c).entries.first { it.pkg in Routes.clocks }
        val source = checkNotNull(clock.source)
        check(source.resource != 0)
        val installed = c.createPackageContext(clock.pkg,0)
        val labels = listOf(Locale.KOREAN,Locale.ENGLISH).map { locale ->
            val config = Configuration().apply { setLocale(locale) }
            installed.createConfigurationContext(config).getString(source.resource).trim()
        }
        check(labels.distinct().size == 2)
        for (title in labels) {
            val intent = checkNotNull(Launchers.intent(c,clock.copy(title=title)))
            check(intent.component?.packageName == clock.pkg && intent.component?.className == clock.activity)
        }
        check(Launchers.intent(c,clock.copy(activity=clock.activity+".Other")) == null)
        check(Launchers.intent(c,clock.copy(source=source.copy(uid=source.uid+1))) == null)
        report("LAUNCH labels=${labels.joinToString("/")} sameComponent=true changedTargetRejected=true")
    }
}

private object HybridCases {
    // Compare a succession of partial decodes with a fresh decode of the
    // identical clip. Use installed assets only, never open the target app.
    fun direct(probe: HybridProbe,benchmark: Boolean) {
        val c=probe.targetContext
        val clips=ByteBuffer.wrap(probe.context.assets.open("clips.bin").use { it.readBytes() }).order(ByteOrder.LITTLE_ENDIAN)
        val timer=List(5) { ShortArray(clips.int).also { a ->
            clips.asShortBuffer().get(a)
            clips.position(clips.position()+a.size*2)
        } }.last()
        val features=FloatArray(2+128*(SpeechAudio.SAMPLES/160))
        try {
            val start=System.nanoTime()
            check(Dictation.prepare(c,cachedOnly=true))
            probe.report("DIRECT cachedReadyMs="+(System.nanoTime()-start)/1_000_000)
            fun decode(n:Int,reuse:Boolean):String {
                val wav=SpeechAudio.wav(timer,n)
                val job=LocalModel.Job()
                val at=System.nanoTime()
                val answer=try { checkNotNull(if (reuse) KananaNative.transcribePrefix(wav,job,features)
                    else KananaNative.transcribe(wav,job)) } finally { wav.fill(0) }
                val ms=(System.nanoTime()-at)/1_000_000
                val text=try { answer.toString(Charsets.UTF_8) } finally { answer.fill(0) }
                probe.report("DECODE pcmMs="+n/16+" reuse="+reuse+" reusedBufferFrames="+features[0].toInt()+" ms="+ms+" text="+text)
                return text
            }
            for (part in 1..2) {
                val frames=features[0]
                decode(timer.size*part/3,true)
                check(features[0]>frames)
            }
            val prefix=if (benchmark) features.copyOf() else null
            val full=decode(timer.size,true)
            check(decode(timer.size,false)==full)
            if (prefix!=null) {
                // Alternate the order after warmup. Copy the identical prefix
                // only, so no timed decode can see a previous final result.
                val wave=SpeechAudio.wav(timer,timer.size)
                try {
                    repeat(6) { pair ->
                        for (reuse in listOf(pair%2==0,pair%2!=0)) {
                            if (reuse) prefix.copyInto(features)
                            val out=Dictation.recognizeMic(c,wave,false,LocalModel.Job(),if (reuse) features else null)
                            check(out.backend==Dictation.KANANA && out.code==full)
                            probe.report("PAIR "+pair+" reuse="+reuse+" ms="+out.generationMs)
                        }
                    }
                } finally { wave.fill(0); prefix.fill(0f) }
            }
            val request=checkNotNull(SpeechAudio.clean(full))
            check(request.replace(" ","")=="시계앱에서타이머를열어줘")
            val apps=Launchers.catalog(c)
            val ready=ControlSetup.READY
            val task=(AutoApproval.explicitPlan(request,apps,null,ready) as Plan.Phone).task
            val tab=checkNotNull(TabNavigation.clock(task,apps))
            val items=listOf("알람","세계시각","스톱워치","타이머").mapIndexed { i,name ->
                PhoneItem("r."+i,name,"tab",100*i,550,100*i+90,605,tap=true,selected=i==2)
            }
            val screen=PhoneScreen(task.app.pkg,7,items)
            val turn=PhoneTurn(task,screen,emptyList(),PhoneHistory(),null,false,"",emptySet())
            check(turn.directTab(tab)==PhoneCall.Tap(items.last()))
            check(tab.reached(screen.copy(items=items.mapIndexed { i,item -> item.copy(selected=i==3) })))
            for (question in listOf(request+"?","시계에서 타이머 여는 방법 알려줘","How do I open the Clock")) {
                check(QuestionIntent.isQuestion(question))
                check(AutoApproval.explicitPlan(question,apps,task.app,ready)==null)
            }
            probe.report("DIRECT sameTranscript=true installedTarget="+task.app.pkg+" simulatedTab=true questionsHeld=3")
        } finally {
            features.fill(0f)
            timer.fill(0)
            Dictation.release()
        }
    }

    fun run(probe: HybridProbe) {
        val c = probe.targetContext
        val gpu = c.getSharedPreferences("options",0).getBoolean("gpu",false)
        val model = File(c.noBackupFilesDir,LocalModel.FILE)
        val clips = ByteBuffer.wrap(probe.context.assets.open("clips.bin").use { it.readBytes() }).order(ByteOrder.LITTLE_ENDIAN)
        val inputs = List(15) { ShortArray(clips.int).also { a -> clips.asShortBuffer().get(a); clips.position(clips.position()+a.size*2) } }
        check(!clips.hasRemaining())
        LocalModel.worker.submit {
            try {
                check(BuildConfig.KANANA && VoiceCapture.enabled(c))
                val cold = System.nanoTime()
                check(Dictation.prepare(c))
                probe.report("KANANA readyMs=${(System.nanoTime()-cold)/1_000_000}")
                fun speech(id: Int, samples: ShortArray): String {
                    val wav = SpeechAudio.wav(samples,samples.size)
                    val out = try { Dictation.recognize(c,wav,gpu,LocalModel.Job()) } finally { wav.fill(0) }
                    check(out.backend==Dictation.KANANA)
                    val clean = SpeechAudio.clean(out.code).orEmpty()
                    probe.report("ASR $id ${out.generationMs} $clean")
                    return clean
                }
                val timer = speech(4,inputs[4])
                check(timer.replace(" ","")=="시계앱에서타이머를열어줘")
                val directory = PhoneDirectory(Launchers.catalog(c),null,timer)
                val page = directory.pages.first()
                fun gemma(prompt: String,limit: Int): String {
                    val out=LocalModel.infer(model,c.cacheDir,prompt,gpu,null,LocalModel.Job(),maxTokens=limit,visionReady=true,appControl=true)
                    probe.report("ACTION ${out.backend} ${out.generationMs} ms")
                    return out.code
                }
                val target = directory.decode(page,gemma(directory.prompt(page),16)) as? PhoneRoute.Target
                val clock = page.first { it.pkg in Routes.clocks }
                val routed = target?.app==clock && !target.launchOnly
                probe.report("CLOCK routed=$routed")
                val items = listOf("알람","세계시각","스톱워치","타이머").mapIndexed { i,name ->
                    PhoneItem("r.$i",name,"element$i",10,100*i,400,100*i+82,tap=true)
                }
                val screen = PhoneScreen(clock.pkg,7,items)
                val turn = PhoneTurn(PhoneTask(clock,timer),screen,emptyList(),PhoneHistory(),null,false,"",emptySet(),PhoneEvidence(timer,screen,null))
                val quick = if(turn.canQuickPlan) turn.quickChoice(gemma(turn.quickPrompt(),6)) else null
                val selected = (quick ?: turn.choose(gemma(turn.prompt(),22))) == PhoneCall.Tap(items.last())
                probe.report("TIMER simulated=$selected")
                inputs.forEachIndexed { i,samples -> if(i!=4) speech(i,samples) }
                val max = ShortArray(SpeechAudio.SAMPLES)
                inputs[4].copyInto(max, max.size-inputs[4].size)
                val long = speech(15,max)
                probe.report("MAX_WAV recognized=${long.replace(" ","")=="시계앱에서타이머를열어줘"}")
                val cancelled = LocalModel.Job().apply { cancel() }
                check(runCatching { Dictation.recognize(c,SpeechAudio.wav(inputs[4],inputs[4].size),gpu,cancelled) }.isFailure)
                probe.report("CANCEL passed")
                check(routed && selected)
            } finally {
                Dictation.release()
                LocalModel.release()
            }
        }.get()
    }
}
