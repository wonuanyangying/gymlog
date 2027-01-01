package app.gymlog.system

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import app.gymlog.MainActivity
import app.gymlog.R
import app.gymlog.data.Look
import app.gymlog.data.LookKind

private const val CHANNEL = "look"
private const val NOTE = 4
private const val DONE_NOTE = 5
/** 服务端一段最多看九分钟，网慢时光发送就要几分钟，再久就不等了，回来接着看。 */
private const val LONGEST_MS = 20 * 60_000L

/** 离开 app 时还有没发完、没看完的，挂着它系统才让联网，手机也不睡死。活还是 LookWork 在做，这里只占个位置。 */
class LookService : Service() {
    private val awake by lazy { getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "gymlog:look").apply { setReferenceCounted(false) } }
    private val main = Handler(Looper.getMainLooper())

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        live = this
        // 系统要求起来以后马上亮出通知，就算这时已经用不着了，也得先亮再收
        val note = lookNote(intent?.getStringExtra(TITLE).orEmpty()).setOngoing(true).build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTE, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else startForeground(NOTE, note)
        if (!running) quit() else {
            awake.acquire(LONGEST_MS)
            main.postDelayed(::quit, LONGEST_MS)
        }
        return START_NOT_STICKY
    }

    private fun quit() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    /** 安卓 15 起，这种服务一天有总时长，用完了会来叫停，不停会被判崩溃。 */
    override fun onTimeout(startId: Int, fgsType: Int) = quit()

    /** 从“最近任务”里划掉了，活也跟着停了，下次打开接着做。 */
    override fun onTaskRemoved(rootIntent: Intent?) = quit()

    override fun onDestroy() {
        live = null
        running = false
        main.removeCallbacksAndMessages(null)
        if (awake.isHeld) awake.release()
    }

    companion object {
        private const val TITLE = "title"
        /** 起来了的那个。都在主线程上，不会抢。 */
        private var live: LookService? = null
        /** 还要不要它。刚叫它起来就又不要了的话，等它起来再收，直接停会被系统判崩溃。 */
        var running = false
            private set

        /** 系统这时不让开就返回 false，等他回来再接着做。 */
        fun start(context: Context, look: Look): Boolean {
            val title = when (look.kind) { LookKind.MOVE -> "AI 在看你的${look.move}"; LookKind.BODY -> "AI 在读体测单"; LookKind.ADVICE -> "AI 在写健身报告" }
            running = try {
                context.startForegroundService(Intent(context, LookService::class.java).putExtra(TITLE, title))
                true
            } catch (_: IllegalStateException) { false }
            return running
        }

        fun stop(context: Context) {
            running = false
            live?.quit()
            context.getSystemService(NotificationManager::class.java).cancel(DONE_NOTE)
        }

        /** 在后台都做完了：收起服务，把结果说一声。 */
        internal fun done(context: Context, text: String?) {
            stop(context)
            if (text != null) context.getSystemService(NotificationManager::class.java).notify(DONE_NOTE, context.lookNote(text).setAutoCancel(true).build())
        }
    }
}

private fun Context.lookNote(news: String): Notification.Builder {
    // 锁屏上标题只有一行，原因、数字放到正文里，展开看得全
    val title = news.substringBefore("：")
    val more = news.substringAfter("：", "").ifEmpty { null }
    // 不出声也不震：他多半正在做一组，看一眼锁屏就知道
    getSystemService(NotificationManager::class.java).createNotificationChannel(
        NotificationChannel(CHANNEL, "AI 看完了", NotificationManager.IMPORTANCE_DEFAULT).apply { setSound(null, null); enableVibration(false) },
    )
    val open = Intent(this, MainActivity::class.java).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    return Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_notify).setColor(getColor(R.color.icon_bg)).setContentTitle(title)
        .setContentText(more).setStyle(more?.let { Notification.BigTextStyle().bigText(it) })
        .setOnlyAlertOnce(true).setContentIntent(PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE))
}
