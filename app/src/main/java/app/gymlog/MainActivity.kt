package app.gymlog

import android.app.UiModeManager
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.IntentCompat
import app.gymlog.data.AppData
import app.gymlog.data.ImportException
import app.gymlog.data.Imported
import app.gymlog.data.Users
import app.gymlog.data.parseImport
import app.gymlog.system.AutoBackup
import app.gymlog.system.REMINDED_USER
import app.gymlog.system.RestService
import app.gymlog.system.scheduleReminder
import app.gymlog.ui.Accent
import app.gymlog.ui.App
import app.gymlog.ui.GymTheme
import app.gymlog.ui.readText
import app.gymlog.ui.toast
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private val users by lazy { shared ?: Users.open(applicationContext, AutoBackup::watch).also { shared = it } }
    private val store get() = users.store
    private var today by mutableStateOf(LocalDate.now())
    private var openedAt by mutableLongStateOf(System.currentTimeMillis())
    private var incoming by mutableStateOf<Imported?>(null)
    private var unread by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // 从“最近任务”再进来时，系统会把当初那个 intent 原样再给一次，里面的事已经办过了
        if (savedInstanceState == null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) {
            openReminded()
            receive(intent)
        }
        setContent {
            val dark = store.data.dark ?: isSystemInDarkTheme()
            SystemBars(dark)
            GymTheme(Accent.of(store.data.accent), dark) {
                App(users, today, openedAt, incoming, unread, onIncomingHandled = { incoming = null; unread = null })
            }
            KeepReminder(openedAt)
        }
    }

    /** 点的是谁的提醒，就打开谁的。 */
    private fun openReminded() {
        val user = intent.getIntExtra(REMINDED_USER, users.current.id)
        if (user == users.current.id) return
        // 前一个人刚改的要趁现在备份：他的页面比这里关得晚，等到那时手上已经是新的人了
        AutoBackup.onLeave(this, store, currentDate())
        users.switchTo(user)
    }

    /** 状态栏图标的颜色跟着 app 走，不跟系统。安卓 12 起再告诉系统一声，启动画面、输入法也一起换。 */
    @Composable
    private fun SystemBars(dark: Boolean) {
        val choice = store.data.dark
        LaunchedEffect(dark) {
            val style = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
            enableEdgeToEdge(style, style)
        }
        LaunchedEffect(choice) {
            if (Build.VERSION.SDK_INT >= 31) getSystemService(UiModeManager::class.java).setApplicationNightMode(
                when (choice) { null -> UiModeManager.MODE_NIGHT_AUTO; true -> UiModeManager.MODE_NIGHT_YES; false -> UiModeManager.MODE_NIGHT_NO },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        receive(intent)
    }

    override fun onStart() {
        super.onStart()
        // 回来了，组间休息改由界面上的倒计时来数
        RestService.stop(this)
    }

    override fun onResume() {
        super.onResume()
        today = currentDate()
        openedAt = System.currentTimeMillis()
    }

    override fun onStop() {
        super.onStop()
        AutoBackup.onLeave(this, store, today)
    }

    /** 每次打开 app，或者计划、提醒时间变了，都重新排下一次提醒。 */
    @Composable
    private fun KeepReminder(openedAt: Long) {
        val user = users.current.id
        val data = store.data
        LaunchedEffect(openedAt, user, data.plan, data.reminder, data.dayChoices) { scheduleReminder(applicationContext, user, data) }
        // 系统清掉闹钟以后，别的用户的也要一起补上
        LaunchedEffect(openedAt) {
            if (users.all.size > 1) withContext(Dispatchers.IO) { Users.peek(applicationContext) }.forEach { (other, saved) ->
                if (other.id != users.current.id) scheduleReminder(applicationContext, other.id, saved)
            }
        }
    }

    /** 测试版可以用 adb 指定日期，不用改手机时间。 */
    private fun currentDate(): LocalDate =
        if (BuildConfig.DEBUG) intent.getStringExtra("date")?.let(LocalDate::parse) ?: LocalDate.now() else LocalDate.now()

    /** 别的 app 分享过来的计划或备份。只预览，用户确认后才会替换。 */
    private fun receive(intent: Intent) {
        val text = when (intent.action) {
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
                ?: IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.let { readText(it).orEmpty() }
            Intent.ACTION_VIEW -> intent.data?.let { readText(it).orEmpty() }
            else -> null
        } ?: return
        if (text.isBlank()) return toast("这个文件读不出来。")
        try {
            incoming = parseImport(text, store.data)
        } catch (e: ImportException) {
            // 备份坏了改不了，说一声就行；计划没认出来的放进导入页，补几个字就能用
            if (AppData.BACKUP_KIND in text) toast(e.message!!) else unread = text
        }
    }

    private companion object {
        /** 整个进程共用一份：自动备份写完时界面可能已经重建，各拿一份会互相覆盖。 */
        var shared: Users? = null
    }
}
