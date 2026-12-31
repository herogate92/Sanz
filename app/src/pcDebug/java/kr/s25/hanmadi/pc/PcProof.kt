package kr.s25.hanmadi.pc

import android.app.Instrumentation
import android.os.Bundle
import android.util.Log
import android.os.SystemClock
import kr.s25.hanmadi.LocalModel
import java.io.File
import java.util.concurrent.TimeUnit
import org.json.JSONObject
import java.util.concurrent.Callable

/** Debug-only test entry point. Reads one local fixture from our private cache. */
class PcProof: Instrumentation() {
    override fun onCreate(arguments: Bundle?) { super.onCreate(arguments);start() }
    override fun onStart() {
        var result="FAIL"
        try {
            val app=targetContext
            val settings=File(app.cacheDir,"trial.json")
            val note=File(app.cacheDir,"note-test.json")
            if (note.isFile) {
                result=notepad(app,note)
            } else if (!settings.exists()) {
                PcLink.prepare(app)
                val ticket=ByteArray(512){it.toByte()}
                val sample=JSONObject().put("ip","192.168.0.6").put("version",1)
                    .put("sha256","ab".repeat(32))
                    .put("invitation",android.util.Base64.encodeToString(ticket,android.util.Base64.NO_WRAP))
                check(Invitation.parse(sample.toString().toByteArray()).data.contentEquals(ticket))
                check(runCatching { Invitation.parse(sample.put("version",2).toString().toByteArray()) }.isFailure)
                val intent=android.content.Intent(app,kr.s25.hanmadi.MainActivity::class.java)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                val home=startActivitySync(intent)
                val monitor=addMonitor(PcActivity::class.java.name,null,false)
                runOnMainSync {
                    val views=ArrayList<android.view.View>()
                    home.window.decorView.findViewsWithText(views,"PC 연결",android.view.View.FIND_VIEWS_WITH_TEXT)
                    check(views.single().performClick())
                }
                val activity=checkNotNull(waitForMonitorWithTimeout(monitor,8000)) as PcActivity
                waitForIdleSync()
                var found=false
                runOnMainSync {
                    val views=ArrayList<android.view.View>()
                    activity.window.decorView.findViewsWithText(views,"초대 파일 선택",android.view.View.FIND_VIEWS_WITH_TEXT)
                    found=views.isNotEmpty()
                    activity.finish()
                    home.finish()
                }
                check(found)
                result="NATIVE_READY INVITATION_OK HOME_TO_PC_UI_READY"
            } else result=trial(app,settings)
        } catch(e:Throwable) {
            Log.e("SanzProof","Trial failed",e)
            result="FAILED "+e.javaClass.simpleName
        } finally {
            finish(if(result.startsWith("FAIL"))0 else -1,Bundle().apply { putString("result",result) })
        }
    }
    /** No geometry, answers or commands from Windows. The sole signal is test readiness. */
    private fun notepad(app:android.content.Context,settings:File):String {
        val bytes=try { settings.readBytes() } finally { settings.delete() }
        val invite=Invitation.parse(bytes)
        val password=JSONObject(bytes.toString(Charsets.UTF_8)).getString("password")
        bytes.fill(0)
        val ready=File(app.cacheDir,"note-ready")
        val task=LocalModel.Job()
        val link=PcLink(app){ Log.i("SanzNote",it) }
        check(!ready.exists())
        link.start(invite,password)
        try {
            val timeout=SystemClock.elapsedRealtime()+235_000
            var seen=false
            while(link.screen==null || !ready.isFile) {
                check(link.failure==null) { link.failure?:"Disconnected" }
                check(SystemClock.elapsedRealtime()<timeout) { "Approval timed out" }
                if(link.screen!=null && !seen){
                    seen=true
                    Log.i("SanzNote","screen="+link.screen)
                }
                Thread.sleep(180)
            }
            check(ready.delete())
            Log.i("SanzNote","ready="+link.screen)
            // Allow the four-monitor framebuffer to finish its first paint after consent.
            Thread.sleep(7000)
            val runner=NoteTask(app,link,task,{ Log.i("SanzNote",it) },{ Log.i("SanzNote",it) })
            LocalModel.worker.submit(Callable {runner.run(NotePolicy.EXAMPLE)}).get(160,TimeUnit.SECONDS)
            return "PASS Notepad phone visual feedback"
        } finally {
            task.cancel()
            link.close()
            link.awaitClosed()
            ready.delete()
            LocalModel.worker.submit { LocalModel.release() }.get(10,TimeUnit.SECONDS)
        }
    }
    // The PC supplies only the window bounds and marker, never the answers.
    private fun trial(app:android.content.Context,settings:File):String {
        val spec=try { JSONObject(settings.readText()) } finally { settings.delete() }
        var x=spec.getInt("x")
        var y=spec.getInt("y")
        val tag=spec.getInt("tag")
        val width=spec.getInt("width")
        val height=spec.getInt("height")
        fun marker()=Box(x+22,y+16,448,16)
        val link=PcLink(app) { Log.i("SanzProof",it) }
        val agent=PcAgent(app)
        val job=LocalModel.Job()
        val model=File(app.noBackupFilesDir,LocalModel.FILE)
        check(model.length()==2481831936L)
        val invitation=Invitation.parse(spec.toString().toByteArray())
        fun symbol(c:Int):Char {
            val r=(c ushr 16) and 255
            val g=(c ushr 8) and 255
            val b=c and 255
            return when {
                b>135 && r>145 && g<110 -> 'M'
                b>135 && r<100 && g>145 -> 'C'
                minOf(r,g,b)>185 -> '1'
                maxOf(r,g,b)<75 -> '0'
                else -> '?'
            }
        }
        fun signature(patch:Patch)=(0..27).map{ symbol(patch.colors[8*448+it*16+8]) }.joinToString("")
        fun step(patch:Patch):Int {
            val s=signature(patch)
            if(!s.startsWith("MCMMCCMC"))return -1
            val bits=s.substring(8).reversed().toIntOrNull(2) ?: return -1
            return if((bits and 65535)==tag)bits ushr 16 else -1
        }
        fun find() {
            val (_,b)=link.preview()
            val w=b.width
            val h=b.height
            val scale=(maxOf(width,height)+1099)/1100
            val pixels=IntArray(w*h)
            b.getPixels(pixels,0,w,0,0,w,h)
            b.recycle()
            for(row in 0 until h-1)for(col in 0 until w-448/scale-1){
                val base=row*w+col
                if(symbol(pixels[base])!='M'||symbol(pixels[base+16/scale])!='C')continue
                val header=(0..7).map { symbol(pixels[base+16*it/scale]) }.joinToString("")
                if(header!="MCMMCCMC")continue
                val xx=col*scale-22
                val yy=row*scale-16
                if(!Box(xx,yy,860,334).inside(width,height))continue
                val found=link.capture(listOf(Box(xx+22,yy+16,448,16))).patches.single()
                if(step(found)==0){
                    x=xx;y=yy
                    Log.i("SanzProof","Found trial at $x,$y")
                    return
                }
            }
        }
        fun waitFor(expect:Int,timeout:Long) {
            val end=SystemClock.elapsedRealtime()+timeout
            var last=-1
            var ticks=0
            while(SystemClock.elapsedRealtime()<end) {
                check(link.failure==null) { link.failure ?: "disconnected" }
                if(link.screen?.let { it.width==width && it.height==height }==true){
                    val current=link.capture(listOf(marker())).patches.single()
                    last=step(current)
                    if(last==expect) {Thread.sleep(if(expect==0)5500 else 850);return}
                    if(ticks++%12==0){
                        Log.i("SanzProof","Waiting step=$expect seen=$last marker="+signature(current))
                        if(expect==0)find()
                    }
                    check(last!=7) { "Windows rejected step $expect" }
                }
                Thread.sleep(125)
            }
            error("Expected marker step $expect, got $last, screen="+link.screen)
        }
        link.start(invitation,spec.getString("password"))
        try {
            waitFor(0,230_000)
            val buttons=List(3){ Box(x+26+278*it,y+135,250,116) }
            val number=Box(x+26,y+135,375,116)
            // Exclude the blinking caret. The marker also signals loss of edit focus.
            val input=Box(x+467,y+149,125,90)
            Log.i("SanzProof","Received ${width}x$height trial=$tag")
            for(i in 0..5){
                val click=i%2==0
                if(i>0) waitFor(i,15_000)
                val frame=link.capture((if(click)buttons else listOf(number,input))+marker())
                check(step(frame.patches.last())==i)
                val view=Frame(frame.desktop,frame.patches.dropLast(1),frame.time)
                val decision=LocalModel.worker.submit(Callable {
                    if(click)agent.choose(view,"SUN",job) else agent.readDigits(view,4,job)
                }).get(45,TimeUnit.SECONDS)
                val out=decision.output
                Log.i("SanzProof","step=$i answer=${out.code.trim()} generation=${out.generationMs} load=${out.loadMs} backend=${out.backend}")
                val verified=Proposal(frame,decision.action,out)
                check(link.execute(verified)) { "Changed or stale screen at step $i" }
            }
            waitFor(6,15_000)
            return "PASS 3 clicks and 12 key presses"
        } finally {
            link.close()
            job.cancel()
            link.awaitClosed()
            LocalModel.worker.submit { LocalModel.release() }.get(10,TimeUnit.SECONDS)
        }
    }
}
