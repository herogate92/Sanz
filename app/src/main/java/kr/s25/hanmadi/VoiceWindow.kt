package kr.s25.hanmadi

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.SystemClock

/** An explicitly enabled, bounded listening window. Start only while the approval activity is visible. */
class VoiceWindow : Service() {
    companion object {
        // Main thread only. False from each start request until its startForeground call.
        private var foreground = false
        fun start(context: Context, session: Long) {
            foreground = false
            context.startForegroundService(Intent(context, VoiceWindow::class.java).putExtra("session", session))
        }
        /** startForegroundService promises a startForeground call, and Android kills the app if the
         * service stops first. Until then leave it alone: onStartCommand sees that the session has
         * finished, keeps the promise and stops itself. */
        fun stop(context: Context) {
            if (foreground) context.stopService(Intent(context, VoiceWindow::class.java))
            foreground = false
        }
    }
    private var voice: KoreanVoice? = null
    private var id = -1L
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val requested = intent?.getLongExtra("session", -1L) ?: -1L
        if (intent?.action == "STOP") {
            if (id == requested) GuideService.voiceStop(requested)
            return START_NOT_STICKY
        }
        try {
            // Keep the promise before anything that can end this service.
            val local = VoiceCapture.enabled(this)
            startForeground(51, notification(requested, local), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            foreground = true
            if (!GuideService.expectsVoice(requested)) {
                stopSelf(startId)
                return START_NOT_STICKY
            }
            id = requested
            val deadline = SystemClock.elapsedRealtime() + if (local) 60_000 else 12_000
            var turns = 0
            fun arm() {
                voice?.stop()
                val next = KoreanVoice(this, { words, message ->
                    val kind = words?.let(Speech::interpret)
                    val again = local && ++turns < 6 && SystemClock.elapsedRealtime() + 800 < deadline &&
                        (kind == Interjection.PAUSE || kind == Interjection.RESUME)
                    // Stopping and pausing are always safe. Anything else needs a clear transcript.
                    val clear = voice?.doubtful != true || kind == Interjection.STOP || kind == Interjection.PAUSE
                    GuideService.heard(requested, words.takeIf { clear }, message, again)
                    if (again && GuideService.expectsVoice(requested)) arm() else stopSelf(startId)
                }, { GuideService.speechStarted(requested) }, { text ->
                    if (Speech.interpret(text) == Interjection.STOP) GuideService.voiceStop(requested)
                })
                voice = next
                next.start(deadline - SystemClock.elapsedRealtime())
            }
            arm()
        } catch (_: RuntimeException) {
            GuideService.heard(requested, null, "작업 중 마이크를 열 수 없어요.", false)
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }
    private fun notification(session: Long, local: Boolean): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("listen", "작업 중 음성 개입", NotificationManager.IMPORTANCE_LOW))
        val end = PendingIntent.getService(this, session.toInt(), Intent(this, VoiceWindow::class.java)
            .setAction("STOP").putExtra("session", session), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return Notification.Builder(this, "listen")
            .setSmallIcon(R.drawable.ic_sanz_status).setContentTitle("샌즈 · 음성 개입")
            .setContentText(if (local) "최대 60초 · 멈춰, 잠깐, 계속 또는 새 명령" else "최대 12초 동안 한 번 들어요.")
            .setOngoing(true).addAction(Notification.Action.Builder(null, "작업 중지", end).build()).build()
    }
    override fun onDestroy() {
        foreground = false
        voice?.stop()
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
}
