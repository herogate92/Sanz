package kr.s25.hanmadi.pc

internal data class Box(val x: Int,val y: Int,val w: Int,val h: Int) {
    fun inside(width: Int,height: Int) = x>=0 && y>=0 && w>0 && h>0 && x<=width-w && y<=height-h
}

internal sealed interface Operation {
    data class Click(val index: Int): Operation
    data class Digits(val value: String): Operation
}

internal object PcPolicy {
    fun localAddress(text: String): Boolean {
        val octets = text.split('.').map {
            if (!it.matches(Regex("0|[1-9][0-9]{0,2}"))) return false
            it.toInt().also { n -> if(n>255)return false }
        }
        return octets.size==4 && octets.last() in 1..254 && (octets[0]==10 ||
                (octets[0]==192 && octets[1]==168) || (octets[0]==172 && octets[1] in 16..31))
    }
    fun click(answer: String,count: Int): Operation.Click? {
        if (count !in 2..4) return null
        val s = answer.trim()
        if (s.length!=1 || s[0] !in '1'..'4') return null
        val i = s.toInt()-1
        return if (i<count) Operation.Click(i) else null
    }
    fun digits(answer: String, length: Int): Operation.Digits? {
        val s=answer.trim()
        if(length !in 1..8 || s.length!=length || s.any { it !in '0'..'9' }) return null
        return Operation.Digits(s)
    }
    fun fresh(start: Long,now: Long)=now-start in 0..45_000
    fun matches(a:IntArray,b:IntArray): Boolean {
        if (a.size!=b.size || a.isEmpty()) return false
        var changed=0
        // Allow codec noise. Reject shifted controls or text changes.
        for(i in a.indices) {
            val x=a[i];val y=b[i]
            if(kotlin.math.abs((x and 255)-(y and 255))>42 ||
               kotlin.math.abs(((x shr 8) and 255)-((y shr 8) and 255))>42 ||
               kotlin.math.abs(((x shr 16) and 255)-((y shr 16) and 255))>42) {
                if(++changed>maxOf(2,a.size/500))return false
            }
        }
        return true
    }
}
