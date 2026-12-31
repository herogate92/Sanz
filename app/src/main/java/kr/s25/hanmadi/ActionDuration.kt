package kr.s25.hanmadi

/** Display only. Session limits and approval deadlines still use elapsedRealtime. */
internal class ActionDuration(start: Long) {
    private var since: Long? = start
    private var accumulated = 0L

    fun pause(now: Long) {
        val previous = since ?: return
        accumulated += now - previous
        since = null
    }

    fun resume(now: Long) {
        if (since == null) since = now
    }

    fun label(now: Long): String {
        val ms = accumulated + (since?.let { now - it } ?: 0L)
        val tenths = (ms + 50) / 100
        return "${tenths / 10}.${tenths % 10}초"
    }
}
