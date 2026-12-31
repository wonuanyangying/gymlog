package app.gymlog.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.gymlog.data.*
import app.gymlog.system.canSaveToAlbum
import app.gymlog.system.saveToAlbum
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ReportNotice(title: String, dismiss: () -> Unit, open: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxWidth().background(colors.tertiaryContainer, RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 6.dp)) {
        val actions: @Composable () -> Unit = {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Link("不看了", onClick = dismiss)
                PageButton("去看", onClick = open)
            }
        }
        if (maxWidth < 290.dp * LocalDensity.current.fontScale) {
            Column { Text(title, style = Type.item); Box(Modifier.align(Alignment.End)) { actions() } }
        } else Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = Type.item)
            actions()
        }
    }
}

@Composable
internal fun ReportPage(users: Users, store: Store, today: LocalDate, page: Page.Report, nav: Nav) {
    val data = store.data
    val trained = remember(data.sessions, data.marks, today) { data.trainedDates().filterTo(mutableSetOf()) { it <= today } }
    var yearly by rememberSaveable { mutableStateOf(page.yearly) }
    val periods = remember(trained, today, yearly) { data.reportPeriods(today, yearly) }
    var at by rememberSaveable { mutableStateOf(page.at?.toString()) }
    val month = at?.let(YearMonth::parse)
    val latest = remember(trained, today) { trained.maxOrNull() ?: today }
    val period = periods.reportAt(yearly, month, latest)
    val index = periods.indexOf(period)
    val context = LocalContext.current
    val muscles = remember { muscles(context) }
    val report = remember(data, period, today) { data.report(period, today, muscles) }
    val notice = remember(data.seenReportMonth, trained, today) { data.reportNotice(today) }
    LaunchedEffect(notice, period) { if (notice == period) store.update { it.seenReport(period, today) } }
    val user = users.current
    val avatar = users.rememberAvatar(user)
    val picture = rememberPagePicture()

    SubPage("训练报告", nav::back) {
        key(period) {
            val scope = rememberCoroutineScope()
            var saving by remember { mutableStateOf(false) }
            // 只有正文进长图。翻页后从封面看，从动作记录回来则留在原处。
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Column(Modifier.padding(horizontal = Margin)) {
                    Segmented(listOf("月报", "年报"), if (yearly) 1 else 0) {
                        if (!saving && yearly != (it == 1)) {
                            if (month == null || month.atDay(1) !in period) at = period.monthIn(trained, today).toString()
                            yearly = it == 1
                        }
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        ReportArrow(true, yearly, !saving && index > 0) { at = periods[index - 1].monthIn(trained, today).toString() }
                        Text(period.label, Modifier.weight(1f), style = Type.item, textAlign = TextAlign.Center)
                        ReportArrow(false, yearly, !saving && index >= 0 && index < periods.lastIndex) { at = periods[index + 1].monthIn(trained, today).toString() }
                    }
                }
                if (report == null) {
                    Block(Modifier.padding(horizontal = Margin)) {
                        Text(period.emptyReportText(ongoing = today in period), style = Type.body)
                    }
                } else {
                    PictureColumn(picture) {
                        ReportContent(report, today, user.name, avatar, muscles.groups, data.durations) { if (!saving) nav.detail(it, records = true) }
                    }
                    if (canSaveToAlbum) PrimaryButton(
                        if (saving) "正在存图…" else "存到相册",
                        Modifier.padding(horizontal = Margin).padding(bottom = 20.dp).covering(true), enabled = !saving,
                    ) {
                        if (!saving) {
                            saving = true
                            scope.launch {
                                try {
                                    val bitmap = picture.capture()
                                    // 开始写相册以后，离开页面也要能看到结果。
                                    withContext(NonCancellable) {
                                        val saved = bitmap != null && try {
                                            withContext(Dispatchers.IO) { context.saveToAlbum(bitmap, period, user) }
                                        } finally { bitmap.recycle() }
                                        context.toast(if (saved) "存到相册了，在“健身打卡”里" else "没存成，稍后再试。")
                                    }
                                } finally { saving = false }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ReportContent(report: Report, today: LocalDate, name: String, avatar: ImageBitmap?, groups: List<String>, durations: Map<String, Long>, open: (String) -> Unit) =
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val timeLabel = remember(report, durations) { report.timeTotalLabel(durations) }
        Column { ReportCover(report, name, avatar); ReportFacts(report, timeLabel) }
        ReportSplit(report)
        ReportDays(report, today)
        if (report.seconds > 0) ReportTimes(report, remember(report, durations) { report.timingNote(durations) })
        if (report.worked.hasMappedParts) ReportBody(report.worked, groups, report.ongoing)
        if (report.gains.isNotEmpty()) ReportGains(report.gains, open)
        Hint("健身打卡 · ${report.period.label}", Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp, bottom = 6.dp))
    }

@Composable
private fun ReportArrow(back: Boolean, yearly: Boolean, enabled: Boolean, go: () -> Unit) =
    IconButton(go, Modifier.semantics(mergeDescendants = true) { role = Role.Button; if (!enabled) disabled() },
        enabled = enabled, minWidth = 48.dp, minHeight = 48.dp) {
        Icon(
            if (back) Icons.AutoMirrored.Filled.KeyboardArrowLeft else Icons.AutoMirrored.Filled.KeyboardArrowRight,
            (if (back) "上一" else "下一") + if (yearly) "年" else "个月",
            tint = if (enabled) MiuixTheme.colorScheme.onSurface else MiuixTheme.colorScheme.outline,
        )
    }
