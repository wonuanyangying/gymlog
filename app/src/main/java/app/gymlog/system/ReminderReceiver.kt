package app.gymlog.system

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import app.gymlog.MainActivity
import app.gymlog.R
import app.gymlog.data.AppData
import app.gymlog.data.PlanDay
import app.gymlog.data.Reminder
import app.gymlog.data.User
import app.gymlog.data.Users
import app.gymlog.data.dayFor
import app.gymlog.data.effectiveDay
import app.gymlog.data.estimatedMinutes
import app.gymlog.data.name
import app.gymlog.data.trainedDates
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

private const val CHANNEL = "reminder"
/** 提醒只占一条通知，后来的盖掉前面的。 */
private const val NOTE = 1
/** 通知和闹钟里写着是哪个用户的。 */
const val REMINDED_USER = "user"
/** 没有准点闹钟权限时退一步用窗口闹钟，这是系统允许的最短窗口。 */
private const val WINDOW_MILLIS = 10 * 60_000L

private fun Reminder.time() = LocalTime.of(hour, minute)

internal fun AlarmManager.canBeExact() = Build.VERSION.SDK_INT < 31 || canScheduleExactAlarms()

/** 这天要提醒练什么。可练可不练的日子和漏练提醒一样不算训练日；已经打过卡的不提醒。 */
private fun AppData.dayToRemind(date: LocalDate): PlanDay? {
    if (date in trainedDates()) return null
    return dayFor(date)?.let { effectiveDay(date, it) }?.takeIf { !it.optional && it.exercises.isNotEmpty() }
}

/** 下一次提醒的时刻，一定晚于 now。没开提醒、或计划里没有训练日时返回 null。 */
fun nextReminder(data: AppData, now: LocalDateTime): LocalDateTime? {
    val time = data.reminder?.time() ?: return null
    return (0L..7L).map { now.toLocalDate().plusDays(it).atTime(time) }.firstOrNull { it.isAfter(now) && data.dayToRemind(it.toLocalDate()) != null }
}

/** 闹钟响的时候要发的话；不用提醒时返回 null。手机休眠可能把闹钟拖过零点，那时还没到新一天的提醒时间，也不发。 */
fun reminderText(data: AppData, now: LocalDateTime): String? {
    val time = data.reminder?.time() ?: return null
    if (now.toLocalTime().isBefore(time)) return null
    val day = data.dayToRemind(now.toLocalDate()) ?: return null
    return "今天是${day.name}，约 ${day.estimatedMinutes()} 分钟"
}

/** 提醒发不发得出来。通知的总开关、“训练日提醒”这一类的开关，用户都能在系统里关掉。 */
fun Context.remindersOn() = getSystemService(NotificationManager::class.java).run { areNotificationsEnabled() && getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE }

/** 每个用户一个闹钟。编号从 0 起，第一个用户的正好替换掉旧版排好的那个。 */
private fun alarmOf(context: Context, user: Int) = PendingIntent.getBroadcast(
    context, user - Users.FIRST, Intent(context, ReminderReceiver::class.java).putExtra(REMINDED_USER, user), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
)

/** 删掉用户时用：他的闹钟不要了，写着他、还没点的通知也收掉。 */
fun cancelReminder(context: Context, user: Int) {
    context.getSystemService(AlarmManager::class.java).cancel(alarmOf(context, user))
    context.getSystemService(NotificationManager::class.java).run { if (user in remindedUsers()) cancel(NOTE) }
}

/** 通知栏里那条提醒写着哪几个人，没有就是空的。 */
private fun NotificationManager.remindedUsers(): IntArray = activeNotifications.firstOrNull { it.id == NOTE }?.notification?.extras?.getIntArray(REMINDED_USER) ?: intArrayOf()

/** 排这个用户的下一次提醒，会替换掉他之前排的；不需要提醒时取消。 */
fun scheduleReminder(context: Context, user: Int, data: AppData) {
    val alarms = context.getSystemService(AlarmManager::class.java)
    val intent = alarmOf(context, user)
    val next = nextReminder(data, LocalDateTime.now())
    if (next == null) return alarms.cancel(intent)
    val at = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    if (alarms.canBeExact()) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
    else alarms.setWindow(AlarmManager.RTC_WAKEUP, at, WINDOW_MILLIS, intent)
}

/** 一条提醒写什么，点开是谁的。[user] 为 null 时不换人，打开还是现在这个用户。 */
class ReminderNote(val title: String, val text: String, val user: Int?)

/**
 * 几个人都要练就写成一条，[alone] 是这个 app 只有一个人用。
 * 不能一人一条：系统会把它们叠成一摞，点写着小美的那一行，打开的不一定是小美。
 */
fun reminderNote(due: List<Pair<User, String>>, alone: Boolean): ReminderNote {
    val lines = due.map { (user, text) -> if (alone) text else "${user.name}，$text" }
    return if (due.size == 1) ReminderNote(lines.single(), "点开看看今天练什么", due.single().first.id)
    else ReminderNote("今天有 ${due.size} 个人要练", lines.joinToString("\n"), null)
}

/** 到点发通知；开机后闹钟会丢，在一加上更新 app 以后也丢过，都重新排。只读数据，不写。 */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val everyone = Users.peek(context)
        // 开机、更新以后每个人的都重新排，平常只管到点的这一个。旧版排的闹钟没写是谁的，那就是第一个用户
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) return everyone.forEach { (user, data) -> scheduleReminder(context, user.id, data) }
        val (user, data) = everyone.firstOrNull { (user) -> user.id == intent.getIntExtra(REMINDED_USER, Users.FIRST) } ?: return
        val now = LocalDateTime.now()
        if (reminderText(data, now) != null) notify(context, everyone, user, now)
        scheduleReminder(context, user.id, data)
    }

    private fun notify(context: Context, everyone: List<Pair<User, AppData>>, ringing: User, now: LocalDateTime) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "训练日提醒", NotificationManager.IMPORTANCE_DEFAULT))
        // 前面到点的人还没点通知，就和这次的写到一起
        val waiting = manager.remindedUsers()
        val due = everyone.filter { (user) -> user.id == ringing.id || user.id in waiting }.mapNotNull { (user, data) -> reminderText(data, now)?.let { user to it } }
        val note = reminderNote(due, alone = everyone.size == 1)
        // 重新打开，不管上次停在哪一页，都直接到今天页
        val today = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        note.user?.let { today.putExtra(REMINDED_USER, it) }
        val open = PendingIntent.getActivity(context, note.user ?: 0, today, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        manager.notify(
            NOTE,
            Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notify).setColor(context.getColor(R.color.icon_bg))
                .setContentTitle(note.title).setContentText(note.text)
                // 折起来只看得到一行，展开要看得到每个人的
                .setStyle(if (due.size > 1) Notification.BigTextStyle().bigText(note.text) else null)
                .addExtras(Bundle().apply { putIntArray(REMINDED_USER, due.map { it.first.id }.toIntArray()) })
                .setContentIntent(open).setAutoCancel(true)
                // 过了今天，“今天是胸 + 肩”就不对了
                .setTimeoutAfter(Duration.between(now, now.toLocalDate().plusDays(1).atStartOfDay()).toMillis())
                .build(),
        )
    }
}
