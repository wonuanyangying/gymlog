package app.gymlog.system

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.gymlog.MainActivity
import app.gymlog.R

private const val CHANNEL = "rest"
/** 和训练日提醒的编号错开。倒数的和到点的分开两条：收掉前一条和发出后一条，先后说不准。 */
private const val NOTE = 2
private const val OVER_NOTE = 3
/** “休息好了”在通知栏里留这么久，没点就自己收掉。 */
private const val OVER_MS = 60_000L

/** 正在数的是什么：几点到，通知上写什么，到点以后又写什么。 */
class Counting(val endsAt: Long, val title: String, val text: String?, val over: String, val overText: String?) {
    fun putInto(intent: Intent): Intent = intent.putExtra("endsAt", endsAt).putExtra("title", title).putExtra("text", text).putExtra("over", over).putExtra("overText", overText)

    companion object {
        /** 没写几点到的不算，返回 null。 */
        fun from(intent: Intent?): Counting? = intent?.getLongExtra("endsAt", 0)?.takeIf { it > 0 }
            ?.let { Counting(it, intent.getStringExtra("title").orEmpty(), intent.getStringExtra("text"), intent.getStringExtra("over").orEmpty(), intent.getStringExtra("overText")) }
    }
}

/** 按闹钟的用途震动：没有用途的震动，app 退到后台就会被系统忽略。 */
@Suppress("DEPRECATION")
fun Context.vibrateRestOver() = getSystemService(Vibrator::class.java).vibrate(
    VibrationEffect.createWaveform(longArrayOf(0, 300, 150, 300), -1),
    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build(),
)

/**
 * 组间休息、有氧倒计时的时候锁屏、切到别的 app：通知栏和锁屏上接着倒数，到点震一下。回到 app 就收起来。
 *
 * 前台服务和系统闹钟两样都用，谁先到谁来震：有的手机只放行其中一样。
 * 一加这类手机两样都拦，试下来十次里有六次没震，要用户在系统里允许后台运行才行，见 Background.kt。
 */
class RestService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private val awake by lazy { getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "gymlog:rest").apply { setReferenceCounted(false) } }

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        main.removeCallbacksAndMessages(null)
        // 没写几点到，就是不用数了：回到 app 里了，或者已经到点了
        val counting = Counting.from(intent) ?: return finish(startId)
        val left = (counting.endsAt - System.currentTimeMillis()).coerceAtLeast(0)
        val note = restNote(counting.title, counting.text).setOngoing(true).setWhen(counting.endsAt).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true).build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(NOTE, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(NOTE, note)
        // 锁屏后手机会休眠，下面的倒计时会跟着停，数完以前先不让它睡
        awake.acquire(left + 5000)
        main.postDelayed({
            // 晚了还轮到这里，是中间被冻住、用户自己打开 app 才醒的，再震只会吓一跳
            over(this, counting, lateBy = 3000)
            finish(startId)
        }, left)
        return START_NOT_STICKY
    }

    /** 带上编号：这时又离开了 app 的话，新的一次已经在路上，不能把它一起停掉。 */
    private fun finish(startId: Int): Int {
        // 到点的那条是另发的，这里只收掉倒数的
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf(startId)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        running = false
        main.removeCallbacksAndMessages(null)
        if (awake.isHeld) awake.release()
    }

    companion object {
        private var running = false

        /** 处理过的那次是几点到。倒计时和闹钟差不多同时到，先来的做，后来的不再做；回到 app 以后都不算了。 */
        private var handled = 0L

        /** 上次离开以后被手机冻住，到点没震。界面看到这个会告诉用户怎么办。 */
        var wasFrozen by mutableStateOf(false)

        /** 离开 app 时调。 */
        fun start(context: Context, counting: Counting) {
            context.getSystemService(AlarmManager::class.java).run { if (canBeExact()) setAlarmClock(AlarmManager.AlarmClockInfo(counting.endsAt, null), context.alarm(counting)) }
            try {
                context.startForegroundService(counting.putInto(Intent(context, RestService::class.java)))
                running = true
            } catch (_: IllegalStateException) {
                // 系统不让这时候开服务，就靠闹钟
            }
        }

        /** 回到 app 时调：不数了，通知也收掉。不能用 stopService：刚离开就回来的话，服务还没起来就被停，系统会让 app 崩掉。 */
        fun stop(context: Context) {
            context.getSystemService(AlarmManager::class.java).cancel(context.alarm(null))
            if (running) context.startService(Intent(context, RestService::class.java))
            running = false
            context.getSystemService(NotificationManager::class.java).cancel(OVER_NOTE)
        }

        /** 到点了。晚了超过 lateBy 毫秒才轮到的，不震，记下被冻过。 */
        internal fun over(context: Context, counting: Counting, lateBy: Long) {
            if (counting.endsAt == handled) return
            handled = counting.endsAt
            context.getSystemService(AlarmManager::class.java).cancel(context.alarm(null))
            val onTime = System.currentTimeMillis() - counting.endsAt <= lateBy
            context.backgroundWorks = onTime
            wasFrozen = !onTime
            if (!onTime) return
            context.vibrateRestOver()
            context.getSystemService(NotificationManager::class.java).notify(OVER_NOTE, context.restNote(counting.over, counting.overText).setAutoCancel(true).setTimeoutAfter(OVER_MS).build())
        }

        private fun Context.alarm(counting: Counting?) = PendingIntent.getBroadcast(
            this, 0, Intent(this, RestReceiver::class.java).let { counting?.putInto(it) ?: it }, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}

/** 闹钟响了：服务被冻住的话由它来震，顺便让服务收尾。 */
class RestReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) { Counting.from(intent)?.let { RestService.over(context, it, lateBy = 60_000) } }
}

private fun Context.restNote(title: String, text: String?): Notification.Builder {
    // 不出声也不震，到点由上面自己震；重要程度不能再低，不然锁屏上看不到
    getSystemService(NotificationManager::class.java).createNotificationChannel(
        NotificationChannel(CHANNEL, "休息和有氧倒计时", NotificationManager.IMPORTANCE_DEFAULT).apply { setSound(null, null); enableVibration(false) },
    )
    // 和点桌面图标一样，回到刚才那一页
    val open = Intent(this, MainActivity::class.java).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    return Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_notify).setColor(getColor(R.color.icon_bg))
        .setContentTitle(title).setContentText(text).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_PUBLIC).setCategory(Notification.CATEGORY_WORKOUT)
        .setContentIntent(PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE))
        .apply { if (Build.VERSION.SDK_INT >= 31) setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE) }
}
