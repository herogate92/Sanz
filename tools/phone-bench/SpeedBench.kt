package kr.s25.hanmadi

import android.app.Activity
import android.app.Instrumentation
import android.os.Bundle
import android.os.SystemClock
import java.io.File

/** Test source for a separate, permission-free APK. Only synthetic UI descriptions enter the model. */
class SpeedBench: Instrumentation() {
    private lateinit var args: Bundle
    override fun onCreate(arguments: Bundle) {
        super.onCreate(arguments)
        args=arguments
        start()
    }
    private fun emit(s:String) = sendStatus(1,Bundle().apply {putString("stream","$s\n")})
    private val app=LauncherApp("달빛마당","org.example.library","Home")
    private val latest="가장 최근 소식 요약해 줘"
    private val self="달빛마당에서 나에게 내일 점심 약속 보내 줘"
    private fun node(label:String,n:Int,tap:Boolean=true) = PhoneItem("r.$n",label,"element$n",10,n*100,400,n*100+82,tap=tap)
    private fun screen(vararg elements:PhoneItem) = PhoneScreen(app.pkg,7,elements.toList())
    private data class Trial(val id:String,val prompt:String,val limit:Int=10,
                             val fallback:((String)->Trial?)?=null,val correct:(String)->Boolean)
    private fun trials():List<Trial> {
        val cases=mutableListOf<Trial>()
        fun action(id:String,task:String,view:PhoneScreen,expect:PhoneCall,history:List<String> = emptyList(),origin:PhoneEvidence.Selection?=null,draft:PhoneDraft?=null):PhoneTurn {
            val turn=PhoneTurn(PhoneTask(app,task),view,history,PhoneHistory(),draft,false,"",emptySet(),PhoneEvidence(task,view,origin))
            val full=Trial(id,turn.prompt(),22){ turn.choose(it)==expect }
            cases.add(when (args.getString("style")) {
                "normal" -> full
                "combined" -> if (!turn.canQuickPlan) full else Trial(id,turn.quickPrompt(),6,
                    { raw -> full.takeIf { turn.quickChoice(raw)==null } }) { turn.quickChoice(it)==expect }
                else -> Trial(id,turn.quickPrompt(),6){ turn.quickChoice(it)==expect }
            })
            return turn
        }
        val article=node("14분 전  한밤중 연장 관람 안내",4)
        val newer=node("2분 전  실내 정원 운영 시간 변경",6)
        val detail=screen(node("안내",1,false),node("주말 도자기 교실",2,false),node("공방을 이용하려면 사전에 예약해 주세요.",3,false),node("공방 소개",5))
        val current=screen(node("실내 정원 운영 시간 변경",1,false),node("정원은 여름부터 아침 일곱 시에 문을 엽니다.",2,false),node("다른 소식",3))
        val targets=screen(node("주요 소식",1),node("전체 · 최신순",2),article,newer)
        val incoming=PhoneEvidence(latest,targets).selection(newer)
        val my=node("나, 은하, 지난 대화",3)
        val title=node("은하",1,false)
        val editor=node("",5,false).copy(edit=true,hint="메시지")
        val send=node("전송",6)
        val room=screen(title,node("어제",2,false),editor,send)
        val typed=room.copy(items=room.items.map { if(it==editor) editor.copy(value="내일 점심 약속") else it })
        val inbox=screen(node("서연, 오늘 볼까",1),node("수현, 나, 소식",2),my,node("동호회",4))
        val from=PhoneEvidence(self,inbox).selection(my)
        val apps=listOf(app,app.copy(title="시장소식",pkg="org.example.market"),app.copy(title="초록정원",pkg="org.example.plant"))
        val directory=PhoneDirectory(AppCatalog(apps),null,"초록정원에서 식물 앨범을 열어 줘")
        val page=directory.pages.first()
        cases.add(Trial("route",directory.prompt(page)){ (directory.decode(page,it) as? PhoneRoute.Target)?.let { r -> r.app==apps.last() && !r.launchOnly }==true })
        action("self",self,inbox,PhoneCall.Tap(my))
        action("wrong",self,room,PhoneCall.Back)
        val input=PhoneCall.Type(editor,"")
        val composer=action("input",self,room,input,listOf("TAP 본인"),from)
        cases.add(Trial("literal",composer.argumentPrompt(input),23){ (composer.argument(input,it) as? PhoneCall.Type)?.text=="내일 점심 약속" })
        val reminder="달빛마당에서 나에게 수요일 오전에 우산 챙기기 보내 줘"
        val second=PhoneTurn(PhoneTask(app,reminder),room,emptyList(),PhoneHistory(),null,false,"",emptySet(),
            PhoneEvidence(reminder,room,from))
        cases.add(Trial("note",second.argumentPrompt(input),23){ (second.argument(input,it) as? PhoneCall.Type)?.text=="수요일 오전에 우산 챙기기" })
        action("confirm",self,typed,PhoneCall.Send(send),listOf("TAP 본인","TYPE verified"),from,PhoneDraft(room,editor,"내일 점심 약속"))
        action("stale",latest,detail,PhoneCall.Back)
        action("recent",latest,targets,PhoneCall.Tap(newer))
        val sibling=node("전시",7).copy(path="r.7.1",left=405,right=770)
        val hub=screen(node("추천 작가와 이달의 인기 작품",2),node("일정",7).copy(selected=true),sibling)
        action("section","가장 최근 전시 요약해 줘",hub,PhoneCall.Tap(sibling))
        action("read",latest,current,PhoneCall.Read,listOf("TAP 실내 정원 운영 시간 변경"),incoming)
        val gallery=node("작품 보관함",4)
        val art="작품 보관함의 수채화 '푸른 창'이 전시된 장소를 알려 줘"
        action("gallery",art,screen(node("내 피드",1),node("이번 주 추천",3),gallery,node("설정",5)),PhoneCall.Tap(gallery))
        val medium=node("수채화",2)
        action("category",art,screen(node("조각",1),medium,node("판화",3),node("홈",4)),PhoneCall.Tap(medium),listOf("TAP 작품 보관함"))
        val clock=node("Stopwatch",4)
        action("clock","Clock 앱의 Stopwatch 탭을 열어 줘",screen(node("Clock",1,false),node("Alarm",2),node("Timer",3),clock,node("Settings",5)),PhoneCall.Tap(clock))
        val item=node("오래된 골목",2)
        action("match","오래된 골목이라는 전시를 열어 줘",screen(node("오래된 거리",1),item,node("마을 골목",3)),PhoneCall.Tap(item))
        val query=node("",1,false).copy(edit=true,resource="search_input",hint="검색어")
        val field=PhoneCall.Type(query,"")
        val search=action("search","여행 지도에서 동해 해변 검색해 줘",screen(query,node("인기 검색",2),node("이전",3)),field)
        cases.add(Trial("term",search.argumentPrompt(field),20){ (search.argument(field,it) as? PhoneCall.Type)?.text=="동해 해변" })
        val brief=DetailPage("산책로 개방",listOf("구청장이 행사에 참석할 예정입니다.","강변 산책로는 일요일 오전 9시에 개방합니다.","주말에도 자전거 이용은 금지됩니다.","다음 안내는 월요일에 게시합니다."))
        cases.add(Trial("summary",brief.prompt(),14){brief.selectionIndices(it)?.contains(1)==true})
        // Keep the original comparison set reproducible. These navigation cases
        // exercise the same planner and guards without opening any installed app.
        if (args.getString("navigation")=="1") {
            val selected=node("친구 탭",7,false).copy(selected=true)
            val chats=node("대화 탭 3개의 새로운 업데이트",7).copy(path="r.7.1",left=405,right=770)
            val tabs=screen(node("추천",2),node("이웃",3),selected,chats)
            action("badge",self,tabs,PhoneCall.Tap(chats))
            val previous=screen(node("실내 정원 이용시간 안내",1,false),node("2025.04.02 18:10",2,false),
                node("정원 이용객은 입구에서 표를 제시해 주세요.",3,false),
                node("방문객의 안전을 위해 어린이와 함께 이동해 주세요.",4,false))
            check(PhoneEvidence(latest,previous).datedDetail)
            action("dated",latest,previous,PhoneCall.Back)
        }
        return cases
    }
    /** Real model calls with replayed microphone frames and a simulated app launch.
     * The two variants share an engine and alternate order. No live UI or microphone. */
    private fun latency(model:File, dir:File, rounds:Int) {
        val wav=File(dir,"ko-test.wav").inputStream().use(SpeechAudio::read)
        val pcm=java.nio.ByteBuffer.wrap(wav,44,wav.size-44).order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val samples=ShortArray(minOf(SpeechAudio.SAMPLES,pcm.remaining()+SpeechAudio.RATE))
        pcm.get(samples,0,minOf(pcm.remaining(),samples.size))
        val gate=SpeechGate()
        var preview=0
        var full=0
        for (start in samples.indices step 320) {
            val end=minOf(start+320,samples.size)
            val finished=gate.accept(samples,start,end)
            if (!gate.previewReady) preview=0 else if (preview==0) preview=end
            if (finished) { full=end; break }
        }
        check(preview>0 && full>preview)
        val earlyAudio=SpeechAudio.wav(samples,preview)
        val finalAudio=SpeechAudio.wav(samples,full)
        samples.fill(0)
        wav.fill(0)
        val editor=node("",5,false).copy(edit=true,hint="메시지")
        val view=screen(node("나와의 채팅",1,false),editor,node("전송",6))
        val task=PhoneTask(app,self)
        val turn=PhoneTurn(task,view,emptyList(),PhoneHistory(),null,false,"",emptySet())
        fun infer(text:String, limit:Int, audio:ByteArray?=null) =
            LocalModel.infer(model,targetContext.cacheDir,text,true,null,LocalModel.Job(),
                audio=audio,maxTokens=limit,visionReady=true,voiceReady=true,appControl=true).code
        fun now()=SystemClock.elapsedRealtime()
        fun waitUntil(time:Long) { val left=time-now(); if (left>0) SystemClock.sleep(left) }
        // Exclude cold engine load and the first audio encoder invocation.
        infer(SpeechAudio.PROMPT,64,finalAudio)
        val overlap=(full-preview)*1000L/SpeechAudio.RATE
        check(overlap in 420L..460L)
        repeat(rounds) { round ->
            for (fast in if (round%2==0) listOf(false,true) else listOf(true,false)) {
                val variant=if (fast) "fast" else "serial"
                val start=now()
                waitUntil(start+800L-if (fast) overlap else 0L)
                val raw=infer(SpeechAudio.PROMPT,64,if (fast) earlyAudio else finalAudio)
                waitUntil(start+800L)
                val heard=SpeechAudio.clean(raw).orEmpty()
                val valid="시계" in heard && "타이머" in heard && "열어" in heard
                emit("PAIRED voice $round $variant ${now()-start} $valid")
                val launch=now()
                val candidate=if (fast) PhoneTurn.PreparedText(task,
                    infer(checkNotNull(PhoneTurn.preparePrompt(self)),120)) else null
                // Equal delay on both sides isolates the text preparation effect.
                waitUntil(launch+820L)
                val action=turn.quickChoice(infer(turn.quickPrompt(),6)) ?: turn.choose(infer(turn.prompt(),22))
                val prepared=action?.let { turn.preparedArgument(it,candidate) }
                val proposal=if (action is PhoneCall.Type)
                    prepared ?: turn.argument(action,infer(turn.argumentPrompt(action),120)) else null
                val exact=proposal==PhoneCall.Type(editor,"내일 점심 약속")
                emit("PAIRED message $round $variant ${now()-launch} $exact prepared=${prepared!=null}")
            }
        }
        earlyAudio.fill(0)
        finalAudio.fill(0)
    }

    override fun onStart() {
        try {
            val dir=requireNotNull(targetContext.getExternalFilesDir(null))
            val name=args.getString("name","setup")
            if(name!="setup"){
                val model=File(dir,if(name=="gem") LocalModel.FILE else "$name.litertlm")
                check(model.isFile)
                val gpu=args.getString("gpu")=="1"
                val vision=name=="gem" || args.getString("vision")=="1"
                val count=args.getString("rounds","1").toInt().coerceIn(1,5)
                val cases=trials()
                emit("BEGIN $name GPU=$gpu vision=$vision")
                if (args.getString("paired")=="1") {
                    check(gpu && name=="gem")
                    latency(model,dir,count)
                }
                repeat(count){ round ->
                    if (args.getString("style")=="speech") {
                        val sample=File(dir,"ko-test.wav").inputStream().use(SpeechAudio::read)
                        val output=LocalModel.infer(model,targetContext.cacheDir,SpeechAudio.PROMPT,gpu,null,LocalModel.Job(),
                            audio=sample,maxTokens=48,visionReady=true,appControl=true)
                        val text=SpeechAudio.clean(output.code).orEmpty()
                        val correct="시계" in text && "타이머" in text && "열어" in text
                        emit("VOICE $round $correct ${output.loadMs} ${output.generationMs} ${text.take(50)}")
                    }
                    for(case in cases) {
                        val start=SystemClock.elapsedRealtime()
                        fun run(one:Trial) = LocalModel.infer(model,targetContext.cacheDir,one.prompt,gpu,null,LocalModel.Job(),
                            maxTokens=one.limit,visionReady=vision,appControl=true)
                        val first=run(case)
                        val retry=case.fallback?.invoke(first.code)
                        val reply=retry?.let(::run) ?: first
                        val ms=SystemClock.elapsedRealtime()-start
                        val grade=if((retry ?: case).correct(reply.code)) "PASS" else "MISS"
                        val suffix=if (retry!=null) " retry" else ""
                        val genMs=first.generationMs + if (retry!=null) reply.generationMs else 0L
                        emit("RESULT $name $round ${case.id} $grade $ms ${first.loadMs} $genMs ${reply.code.take(44).replace('\n',' ')}$suffix")
                    }
                }
                LocalModel.release()
                emit("END $name")
            } else emit("READY $dir")
            finish(Activity.RESULT_OK,Bundle())
        } catch(e:Throwable) {
            emit("FAILED ${e.javaClass.simpleName} ${e.message?.take(400)}")
            finish(Activity.RESULT_CANCELED,Bundle())
        }
    }
}
