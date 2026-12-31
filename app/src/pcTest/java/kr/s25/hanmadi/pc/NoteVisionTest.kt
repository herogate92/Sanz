package kr.s25.hanmadi.pc

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class NoteVisionTest {
    @Test fun rejectGreenEditorToolbarsAndMissingIcon(){
        val rect=Box(0,0,540,250)
        val data=IntArray(rect.w*rect.h){0xffffff}
        assertFalse(NoteVision.titleColors(rect,data).editorAllowed())
        for(y in 13..31)for(x in 12..26)data[y*rect.w+x]=0x1199ee
        assertTrue(NoteVision.titleColors(rect,data).editorAllowed())
        for(y in 57..67)for(x in 12..19)data[y*rect.w+x]=0x25bf30
        assertFalse(NoteVision.titleColors(rect,data).editorAllowed())
    }
    @Test fun aSingleKoreanSentenceOnly(){
        assertTrue(NotePolicy.valid(NotePolicy.EXAMPLE))
        assertTrue(NotePolicy.valid("오늘은 S25로 1번 시험합니다!"))
        for (bad in listOf(""," ","abc123","키\n입력","문장\t","가".repeat(81),"가\u0000","<가>","안😀"))
            assertFalse(NotePolicy.valid(bad))
    }

    @Test fun unrecognizedOrOutOfOrderModelRepliesFailClosed(){
        assertTrue(NotePolicy.accepts(" 3\n",3))
        for(bad in listOf("0","2","3 1","3.","press enter","03","３","3\n4"))
            assertFalse(NotePolicy.accepts(bad,3))
        assertFalse(NotePolicy.accepts("5",5))
    }

    @Test fun locateNewPanelAcrossScaledMonitorsWithoutCoordinates(){
        val w=3640;val h=3600;val scale=3
        val old=PcScene(w,h,scale,IntArray(w/scale*(h/scale)))
        val a=old.pixels.copyOf()
        for(y in 492 until 772)for(x in 572 until 792)a[y*(w/scale)+x]=0xf0f4ff
        for(y in 30 until 55)for(x in 210 until 239)a[y*(w/scale)+x]=0x999999
        val box=PcScene(w,h,scale,a).changedSince(old).single()
        assertTrue(abs(box.x-1716)<26 && abs(box.y-1476)<26)
        assertTrue(box.w>=650 && box.h>=830)
        assertTrue(box.inside(w,h))
    }

    @Test fun noWindowFromAnimationOrStaticSurface(){
        val raw=IntArray(800*640)
        val initial=PcScene(800,640,1,raw)
        assertTrue(initial.changedSince(initial).isEmpty())
        val after=raw.copyOf()
        for(y in 605..635)for(x in 300..780)after[y*800+x]=0xeeeeee
        assertTrue(PcScene(800,640,1,after).changedSince(initial).isEmpty())
    }

    @Test fun identifyCanvasBelowToolbarAndRejectBusyText(){
        val box=Box(1512,704,680,440)
        val a=IntArray(box.w*box.h){ if(it/box.w in 96..410)0xeeeeee else 0x3a4859 }
        assertEquals(Box(box.x,box.y+96,680,315),NoteVision.canvas(box,a))
        for (i in a.indices step 4)a[i]=0x222222
        assertNull(NoteVision.canvas(box,a))
    }

    @Test fun aBlinkingCaretIsNotAnEnteredLine(){
        val initial=IntArray(320*100)
        val changed=initial.copyOf()
        for(y in 4..25)changed[y*320+8]=0xffffff
        assertFalse(NoteVision.textAppeared(initial,changed,320,100))
        for(y in 4..25)for(x in 8..110 step 6)changed[y*320+x]=0xffffff
        assertTrue(NoteVision.textAppeared(initial,changed,320,100))
    }
}
