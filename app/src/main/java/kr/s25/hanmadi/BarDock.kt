package kr.s25.hanmadi

import kotlin.math.abs

/** Look for the closest free span on this edge first. No screen contents are retained. */
internal data class BarDock(val right: Boolean, val y: Int) {
    fun avoid(items: List<PhoneItem>, width: Int, height: Int, barWidth: Int, barHeight: Int,
              margin: Int, top: Int): BarDock {
        val bottom=height-barHeight-margin
        if (bottom<top || barWidth+2*margin>width) return this
        for (edge in listOf(right,!right)) {
            val x=if (edge) width-barWidth-margin else margin
            val obstacles=items.filter {
                (it.tap || it.edit || (!it.scroll && it.label.isNotBlank())) &&
                    it.left < x+barWidth+margin && it.right > x-margin && it.bottom > top-margin
            }.sortedBy { it.top }
            var start=top
            var best: Int?=null
            fun consider(end: Int) {
                if (start>end) return
                val candidate=y.coerceIn(start,end)
                if (abs(candidate-y)<(best?.let { abs(it-y) } ?: Int.MAX_VALUE)) best=candidate
            }
            for (node in obstacles) {
                consider(minOf(bottom,node.top-barHeight-margin))
                start=maxOf(start,node.bottom+margin)
                if (start>bottom) break
            }
            consider(bottom)
            best?.let { return BarDock(edge,it) }
        }
        return this
    }
}
