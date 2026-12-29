package app.gymlog.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.gymlog.data.AppData
import app.gymlog.data.ImportException
import app.gymlog.data.Imported
import app.gymlog.data.Reminder
import app.gymlog.data.Store
import app.gymlog.data.parseImport
import app.gymlog.data.toBackupText
import app.gymlog.system.backgroundTip
import app.gymlog.system.getsFrozen
import app.gymlog.system.losesAlarms
import app.gymlog.system.openAppSettings
import app.gymlog.system.remindersOn
import app.gymlog.system.AutoBackup
import app.gymlog.system.backupFolder
import app.gymlog.system.BackupFile
import app.gymlog.system.getsCopy
import java.io.IOException
import java.time.LocalDate
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun SettingsCard(store: Store) = Section("提醒") {
    SwitchRow("组间休息倒计时", "做完一组点了圈，自动开始数", store.data.restTimer) { on -> store.update { it.copy(restTimer = on) } }
    ReminderRows(store)
}

@Composable
private fun ReminderRows(store: Store) {
    val context = LocalContext.current
    val reminder = store.data.reminder
    var allowed by remember { mutableStateOf(context.remindersOn()) }
    var refused by rememberSaveable { mutableStateOf(false) }
    var frozen by remember { mutableStateOf(context.getsFrozen()) }
    var editTime by remember { mutableStateOf(false) }
    // 关掉再打开时，沿用刚才的时间
    val lastTime = remember { mutableStateOf(reminder ?: Reminder()) }
    fun turnOn() {
        allowed = context.remindersOn()
        refused = !allowed
        if (allowed) store.update { it.copy(reminder = lastTime.value) }
    }
    // 用户可能去系统设置里改了开关再回来。刚才是因为没权限才没开成的，这时直接帮他开上
    LifecycleResumeEffect(Unit) {
        if (refused) turnOn() else allowed = context.remindersOn()
        frozen = context.getsFrozen()
        onPauseOrDispose {}
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { turnOn() }

    SwitchRow("训练日提醒", "到点还没打卡，就发条通知", reminder != null) { on ->
        when {
            !on -> { refused = false; store.update { it.copy(reminder = null) } }
            Build.VERSION.SDK_INT >= 33 && !allowed -> ask.launch(Manifest.permission.POST_NOTIFICATIONS)
            else -> turnOn()
        }
    }
    if (reminder != null) Entry("提醒时间", "%d:%02d".format(reminder.hour, reminder.minute)) { editTime = true }
    if (reminder != null && context.losesAlarms()) Hint("重启手机或更新 app 以后，要先打开一次，提醒才会接着响。", Modifier.padding(bottom = 10.dp))
    if (!allowed && (refused || reminder != null)) Notice(
        if (reminder == null) "没有通知权限，提醒发不出来，先帮你关上了。允许通知后再开。" else "系统里关了通知，提醒发不出来。", "去允许通知",
    ) {
        context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
    }
    if (frozen && (reminder != null || store.data.restTimer)) Notice("离开 app 几秒后，手机会把它冻住：歇完了不震，训练日提醒也发不出来。去设置里${context.backgroundTip()}，就好了。", "去设置") { context.openAppSettings() }
    if (editTime && reminder != null) TimeSheet(reminder, { editTime = false }) { time ->
        lastTime.value = time
        store.update { it.copy(reminder = time) }
    }
}

@Composable
private fun TimeSheet(current: Reminder, onDismiss: () -> Unit, onSave: (Reminder) -> Unit) {
    var hour by remember { mutableStateOf("${current.hour}") }
    var minute by remember { mutableStateOf("${current.minute}") }
    val h = hour.toIntOrNull()?.takeIf { it in 0..23 }
    val m = minute.toIntOrNull()?.takeIf { it in 0..59 }
    Sheet("几点提醒", onDismiss) { close ->
        // 23 点再加是 0 点；加到 60 分就进一个小时，不能停在一个存不了的时间
        NumberField("几点", "点", hour, 1.0, { hour = if (it == "24") "0" else it }, decimal = false)
        NumberField("几分", "分", minute, 5.0, { typed ->
            if (typed == "60") { minute = "0"; h?.let { hour = "${(it + 1) % 24}" } } else minute = typed
        }, decimal = false)
        Hint(if (h != null && m != null) "训练日到点还没打卡才提醒，练过了就不吵你。" else "几点填 0 到 23，几分填 0 到 59。")
        PrimaryButton("保存", enabled = h != null && m != null) { onSave(Reminder(h!!, m!!)); close() }
    }
}

/** 主题色和深色模式。 */
@Composable
fun LookCard(store: Store) = Section("外观") {
    val modes = listOf(null, false, true)
    val accent = Accent.of(store.data.accent)
    Hint("主题色", Modifier.padding(top = 4.dp, bottom = 4.dp))
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Accent.entries.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { AccentChoice(it, it == accent, Modifier.weight(1f)) { store.update { d -> d.copy(accent = it.name) } } }
            }
        }
    }
    Hint("深色模式", Modifier.padding(top = 16.dp, bottom = 8.dp))
    Segmented(listOf("跟随系统", "浅色", "深色"), modes.indexOf(store.data.dark)) { i -> store.update { it.copy(dark = modes[i]) } }
}

@Composable
private fun AccentChoice(accent: Accent, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    val swatch = accent.swatch(LocalLook.current.night)
    Row(
        modifier.clip(FieldShape).background(if (on) colors.tertiaryContainer else colors.secondaryContainer)
            .selectable(on, role = Role.RadioButton, onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Canvas(Modifier.size(18.dp)) {
            val each = 360f / swatch.size
            swatch.forEachIndexed { i, color -> drawArc(color, -90f - each / 2 + each * i, each, useCenter = true) }
        }
        Text(accent.label, style = Type.item, color = if (on) colors.onTertiaryContainer else colors.onSurface, maxLines = 1)
    }
}

/** 备份、恢复和清空，都只管现在这个用户。who 是他的昵称，只有一个人用时是 null。 */
@Composable
fun DataCard(store: Store, today: LocalDate, who: String?, onImported: (Imported) -> Unit) = Section("数据") {
    val context = LocalContext.current
    val data = store.data
    var confirmClear by remember { mutableStateOf(false) }
    var choosing by remember { mutableStateOf<List<BackupFile>?>(null) }
    val export = rememberPicker(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) context.toast(
            try {
                context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(store.data.toBackupText().toByteArray()) }
                "备份已保存"
            } catch (_: IOException) {
                "没保存成功，换个位置再试"
            },
        )
    }
    fun open(uri: Uri) {
        val text = context.readText(uri)
        if (text.isNullOrBlank()) context.toast("这个文件读不出来。")
        else try {
            onImported(parseImport(text, store.data))
        } catch (e: ImportException) {
            val reason = e.message!!
            // 其余的报错是写给“粘贴 AI 回复”的，在这里对不上
            context.toast(if ("备份文件" in reason) reason else if (AppData.BACKUP_KIND in text) "备份文件不完整，没法恢复。" else "这不是健身打卡的备份文件。")
        }
    }
    val pick = rememberPicker(OpenBackup) { uri -> uri?.let(::open) }

    val saved = data.lastBackup?.let { "，上次 ${it.asMonthDay()}" }.orEmpty()
    SwitchRow("自动备份", "练完离开时自动存到手机的“下载/${backupFolder(store.folder)}”$saved", data.autoBackup) { on -> store.update { it.copy(autoBackup = on, backupFailed = false) } }
    if (data.autoBackup && data.backupFailed) Notice("上次没备份成功，手机空间可能满了。下次离开 app 时会再试。")
    Entry("恢复备份", null) { AutoBackup.list(context, store).let { if (it.isEmpty()) pick(store.folder) else choosing = it } }
    Entry("另存一份备份", "发到电脑或换手机时用") { export("健身打卡备份-${who?.let { "$it-" }.orEmpty()}$today.json") }
    Entry("清空所有数据", null) { confirmClear = true }

    choosing?.let { files ->
        var all by remember { mutableStateOf(false) }
        Sheet("恢复到哪天", { choosing = null }) { close ->
            Column {
                files.take(if (all) files.size else BACKUPS_SHOWN).forEachIndexed { i, file ->
                    if (i > 0) Line()
                    Row(
                        Modifier.fillMaxWidth().clip(FieldShape).clickable { close(); open(file.uri) }.heightIn(min = 54.dp), verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("${file.date.monthDay()} ${file.date.weekdayName()}", Modifier.weight(1f), style = Type.item)
                        Hint(file.label.ifEmpty { if (i == 0) "最近一份" else "" })
                    }
                }
            }
            if (files.size > BACKUPS_SHOWN && !all) Link("看全部 ${files.size} 份") { all = true }
            SecondaryButton("从别的文件选", Modifier.fillMaxWidth()) { close(); pick(store.folder) }
            Hint("重装过 app 的话，以前的备份要点“从别的文件选”才看得到。")
        }
    }
    if (confirmClear) Confirm(
        "清空所有数据？", who?.let { "只清空${it}的，别的用户不受影响。" }.orEmpty() + "打卡记录、身体数据、补剂记录、计划和设置都会删掉。" + keptNote(data),
        "清空", { confirmClear = false },
    ) {
        confirmClear = false
        val kept = data.getsCopy()
        context.afterCopy(store, today, "清空前") { if (store.reset()) context.toast(if (kept) "已清空。后悔的话，点“恢复备份”找回来" else "已清空") }
    }
}

private const val BACKUPS_SHOWN = 10

/** 选备份文件，直接打开这个用户自动备份所在的文件夹。 */
private object OpenBackup : ActivityResultContract<String, Uri?>() {
    override fun createIntent(context: Context, input: String): Intent = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
        .putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/json", "text/*", "application/octet-stream"))
        .putExtra(DocumentsContract.EXTRA_INITIAL_URI, DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Download/${backupFolder(input)}"))

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? = intent?.takeIf { resultCode == Activity.RESULT_OK }?.data
}

// ---------- 行 ----------

@Composable
private fun Entry(title: String, value: String?, onClick: () -> Unit) {
    Line()
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 54.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = Type.body)
        value?.let { Hint(it) }
    }
}

@Composable
private fun SwitchRow(title: String, hint: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Line()
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onChange).heightIn(min = 54.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = Type.body)
            Hint(hint)
        }
        Switch(checked, onChange)
    }
}

@Composable
private fun Notice(text: String, action: String, onClick: () -> Unit) = Column(
    Modifier.padding(bottom = 12.dp).fillMaxWidth().background(MiuixTheme.colorScheme.tertiaryContainer, FieldShape).padding(start = 14.dp, end = 14.dp, top = 12.dp),
) {
    Text(text, style = Type.body, color = MiuixTheme.colorScheme.onTertiaryContainer)
    Link(action, onClick = onClick)
}
