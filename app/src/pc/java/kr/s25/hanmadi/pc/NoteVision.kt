package kr.s25.hanmadi.pc

import kotlin.math.abs

internal enum class NoteVerb(val id:Int) { START(1), SEARCH(2), OPEN(3), NEW(4), FOCUS(5), WRITE(6) }

internal object NotePolicy {
    const val EXAMPLE = "오늘도 좋은 하루 보내세요."
    private val sentence=Regex("[가-힣a-zA-Z0-9 .,!?()\\-]{1,80}")
    fun valid(text:String) = sentence.matches(text) && text.any { it in '가'..'힣' }
    // A model identifies a visible state, never supplies a key, text or coordinates.
    fun accepts(code:String, expected:Int) = expected in 1..4 && code.trim()==expected.toString()
}

private fun contrast(a:Int,b:Int) = maxOf(
    abs((a and 255)-(b and 255)),
    abs(((a ushr 8) and 255)-((b ushr 8) and 255)),
    abs(((a ushr 16) and 255)-((b ushr 16) and 255))
)

/** Infer the bounds of a newly visible surface from the entire remote desktop.
 * The phone has no Windows window handles, accessibility API, monitor layout or target coordinates.
 */
internal class PcScene(val width:Int, val height:Int, val scale:Int, val pixels:IntArray) {
    private val w=width/scale
    private val h=height/scale
    init { require(pixels.size==w*h) }

    fun changedSince(before:PcScene): List<Box> {
        require(before.width==width && before.height==height && before.scale==scale)
        val tile=maxOf(4,16/scale)
        val cols=(w+tile-1)/tile
        val rows=(h+tile-1)/tile
        val hits=IntArray(cols*rows)
        for (y in 0 until h) {
            val row=y/tile*cols
            for(x in 0 until w) {
                val i=y*w+x
                if(contrast(pixels[i],before.pixels[i])>19) hits[row+x/tile]++
            }
        }
        // Require a cluster of changed pixels. Close small gaps between text and panels.
        val near=BooleanArray(hits.size)
        val threshold=maxOf(3,tile*tile/5)
        for(k in hits.indices) if(hits[k]>=threshold){
            val x=k%cols; val y=k/cols
            for(j in maxOf(0,y-1)..minOf(rows-1,y+1))
                for(i in maxOf(0,x-1)..minOf(cols-1,x+1)) near[j*cols+i]=true
        }
        val queue=IntArray(hits.size)
        val results=mutableListOf<Pair<Int,Box>>()
        val step=tile*scale
        for(seed in near.indices) {
            if(!near[seed])continue
            var head=0;var tail=0
            fun add(k:Int) { if(near[k]){near[k]=false;queue[tail++]=k} }
            add(seed)
            val dx=IntArray(cols)
            val dy=IntArray(rows)
            var total=0
            while(head<tail){
                val k=queue[head++]
                val x=k%cols;val y=k/cols
                if(hits[k]>=threshold){ dx[x]++; dy[y]++; total++ }
                if(x>0)add(k-1)
                if(x+1<cols)add(k+1)
                if(y>0)add(k-cols)
                if(y+1<rows)add(k+cols)
            }
            if(total<60)continue
            // Ignore movement in the taskbar, caret, clock and shadows on the perimeter.
            val xMin=maxOf(2,dx.maxOrNull()!!/6)
            val yMin=maxOf(2,dy.maxOrNull()!!/6)
            val left=dx.indexOfFirst{it>=xMin}
            val top=dy.indexOfFirst{it>=yMin}
            if(left<0 || top<0)continue
            val x=maxOf(0,left*step-8)
            val y=maxOf(0,top*step-8)
            val r=minOf(width,(dx.indexOfLast{it>=xMin}+1)*step+8)
            val b=minOf(height,(dy.indexOfLast{it>=yMin}+1)*step+8)
            if(r-x>=300 && b-y>=190)results+=total to Box(x,y,r-x,b-y)
        }
        return results.sortedByDescending { it.first }.map { it.second }
    }
}

/** Check for a flat text-editing area below the already identified window chrome.
 * Only click inside the uniform area. Never reuse a coordinate across screens.
 */
internal object NoteVision {
    // The older green Notepad++ icon and multicoloured toolbar are easy to
    // confuse with Windows Notepad in a downscaled screenshot. Inspect original pixels.
    data class Colors(val blue:Int, val green:Int, val orange:Int) {
        fun editorAllowed()=blue>=12 && green<40 && (orange<50 || green<12)
    }
    fun titleColors(box:Box, pixels:IntArray):Colors {
        require(pixels.size==box.w*box.h)
        var blue=0;var green=0;var orange=0
        for(y in 4 until minOf(108,box.h)) for(x in 4 until minOf(225,box.w)) {
            val c=pixels[y*box.w+x]
            val r=c ushr 16 and 255;val g=c ushr 8 and 255;val b=c and 255
            if(x<108 && y<80 && b>125 && b-r>42 && b>=g && g>57)blue++
            if(g>88 && g-r>25 && g-b>24)green++
            if(r>155 && r-b>78 && r>g && g>70)orange++
        }
        return Colors(blue,green,orange)
    }
    fun canvas(box:Box, pixels:IntArray): Box? {
        val w=box.w; val h=box.h
        if(w<300 || h<190 || pixels.size!=w*h)return null
        val mid=w/2
        val cx=pixels[h*3/5*w+mid]
        var left=mid;var right=mid
        val row=h*3/5*w
        while(left>0 && contrast(pixels[row+left-1],cx)<=6)left--
        while(right+1<w && contrast(pixels[row+right+1],cx)<=6)right++
        if(right-left<w*0.68)return null
        fun flat(y:Int):Boolean{
            var count=0
            for(x in left+5 until right-5){
                if(contrast(pixels[y*w+x],cx)>8 && ++count>3)return false
            }
            return true
        }
        var top=h*3/5;var bottom=top
        while(top>0 && flat(top-1))top--
        while(bottom+1<h && flat(bottom+1))bottom++
        if(bottom-top<80 || top>h*0.51)return null
        return Box(box.x+left,box.y+top,right-left+1,bottom-top+1)
    }

    fun textAppeared(before:IntArray, after:IntArray, w:Int, h:Int):Boolean {
        if(before.size!=after.size || before.size!=w*h || w<1 || h<1)return false
        var left=w;var right=-1;var count=0
        for(i in before.indices)if(contrast(before[i],after[i])>50) {
            val x=i%w
            left=minOf(left,x);right=maxOf(right,x);count++
        }
        return count>=16 && right-left>=5 && count<before.size/3
    }
}
