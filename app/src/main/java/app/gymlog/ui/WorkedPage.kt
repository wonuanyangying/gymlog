package app.gymlog.ui

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.gymlog.data.*
import java.time.LocalDate
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 没练到的地方，圆点用人体模型本来的灰。 */
private val RestingMuscle = Color(0xFFB4B7BC)

private var loaded: Muscles? = null
private fun muscles(context: Context): Muscles =
    loaded ?: context.assets.open("body3d/muscles.json").bufferedReader().use { Muscles.read(it.readText()) }.also { loaded = it }

/** 从小结、日历点进来，看某一天练了哪里。 */
@Composable
fun WorkedPage(data: AppData, today: LocalDate, date: LocalDate, onBack: () -> Unit) = SubPage("练了哪里", onBack) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Margin).padding(bottom = 24.dp)) { WorkedCard(data, today, date) }
}

/** 练了哪里：3D 人体上练到的地方变成橙红色，一天一天看，或者一周一周看。[date] 是先看哪一天，不写就先看这周。 */
@Composable
fun WorkedCard(data: AppData, today: LocalDate, date: LocalDate? = null) = Block {
    val context = LocalContext.current
    val muscles = remember { muscles(context) }
    // 翻到以前看过的，第二天再打开就回到最近的。要套 key：光写 rememberSaveable(today)，切走再回来时不看 today 变没变
    var weekly by key(today) { rememberSaveable { mutableStateOf(date == null) } }
    var at by key(today) { rememberSaveable { mutableStateOf(date?.toString()) } }
    val recorded = remember(data.sessions, today) { data.recordedDates(today) }
    val span = WorkedSpan(recorded, today, weekly, at?.let(LocalDate::parse))
    val worked = remember(data, span.from, span.to) { data.worked(span.from, minOf(span.to, today), muscles) }
    val lit = remember(worked) { worked.lit(muscles.groups) }

    // 单独一页时，页面顶上已经写着了
    if (date == null) Text("练了哪里", Modifier.padding(bottom = 10.dp), style = Type.heading)
    Segmented(listOf("看一天", "看一周"), if (weekly) 1 else 0) {
        if ((it == 1) != weekly) { if (weekly) at = span.inDays()?.toString(); weekly = !weekly }
    }
    Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Arrow(Icons.AutoMirrored.Filled.KeyboardArrowLeft, if (weekly) "前一周" else "上一次练的那天", span.before) { at = it.toString() }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                if (weekly) (if (span.current) "这周，" else if (span.lastWeek) "上周，" else "") + "${span.from.monthDay()}–${span.to.monthDay()}".whole()
                else relative(today, span.from) + "${span.from.monthDay()} ${span.from.weekdayName()}",
                style = Type.item, textAlign = TextAlign.Center,
            )
            Hint(
                when {
                    worked.days == 0 -> if (span.current) "还没练" else "没有练"
                    weekly -> "练了 ${worked.days} 天" + if (worked.sets > 0) "，${worked.sets} 组" else ""
                    worked.sets > 0 -> "做了 ${worked.sets} 组"
                    else -> if (worked.blank.isEmpty()) "只做了有氧" else "只打了卡"
                },
            )
        }
        Arrow(Icons.AutoMirrored.Filled.KeyboardArrowRight, if (weekly) "后一周" else "下一次练的那天", span.after) { at = it.toString() }
    }
    BodyMap(lit, "练到的部位标成橙红色的 3D 人体")
    // 单独一页时这几行在屏幕最下面，让悬浮球躲到上面去，不然正好压住“没练到”的“没”字
    Column(Modifier.covering(date != null).padding(top = 10.dp)) {
        if (worked.main.isEmpty() && worked.side.isEmpty()) {
            if (worked.aside.isEmpty() && worked.unknown.isEmpty()) Text(if (span.current) "做完一组打了勾，练到的地方就会变成橙红色。" else "那${if (weekly) "周" else "天"}没有记动作。", style = Type.body)
        } else {
            if (worked.main.isNotEmpty()) Muscle("练到了", worked.main.joinToString("、") { (part, sets) -> "${part.label} $sets 组".whole() }, WorkingMuscle, Type.item)
            if (worked.side.isNotEmpty()) Muscle("顺带练到", worked.side.joinToString("、") { it.label.whole() }, HelpingMuscle)
            // 一天本来就练不全，只有看这周时才说“还没”，不然像今天还欠着
            if (worked.none.isNotEmpty()) Muscle((if (worked.unsure) "可能" else "") + if (weekly && span.current) "还没练到" else "没练到", worked.none.joinToString("、") { it.label.whole() }, RestingMuscle, Type.item)
        }
        worked.notes().forEach { Hint(it, Modifier.padding(top = 4.dp)) }
    }
}

/** 换行时不从中间断开，“大臂后侧 2 组”总在一起。 */
private fun String.whole() = unbroken().toList().joinToString("\u2060")

/** 没画到人体上的，说清是什么、为什么，不然会以为漏了。 */
private fun Worked.notes(): List<String> = listOfNotNull(
    "有氧${if (cardioMinutes > 0) " $cardioMinutes 分钟" else ""}没画上去，它主要练心肺。".wholeUnits().takeIf { "有氧" in aside },
    (aside - "有氧").joinToString("、").ifEmpty { null }?.let { "${it}没画上去，那是活动和放松，不专门练哪个部位。" },
    unknown.joinToString("、") { "“$it”" }.ifEmpty { null }?.let { "${it}看不出练的是哪里，没画上去。" },
    guessed.joinToString("、") { "“$it”" }.ifEmpty { null }?.let { "${it}练哪里是猜的，可能不准。" },
    blank.joinToString("、") { it.monthDay() }.ifEmpty { null }?.let { "${it}只打了卡、没记动作，不知道练了哪里。" },
)

@Composable
private fun Arrow(icon: ImageVector, label: String, to: LocalDate?, onGo: (LocalDate) -> Unit) =
    IconButton({ to?.let(onGo) }, enabled = to != null, minWidth = 48.dp, minHeight = 48.dp) {
        Icon(icon, label, tint = if (to != null) MiuixTheme.colorScheme.onSurface else MiuixTheme.colorScheme.outline)
    }
