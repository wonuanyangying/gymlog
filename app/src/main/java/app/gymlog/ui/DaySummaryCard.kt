package app.gymlog.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.gymlog.data.*
import java.time.LocalDate
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.Text

/** 这天练完后的小结。没有的数字不占位置。[left] 是还没做完的动作，都做完了是 null。没点“开始锻炼”就练完的，用时在这里填。 */
@Composable
fun DaySummaryCard(data: AppData, date: LocalDate, word: String, left: String?, onTime: () -> Unit, onWorked: () -> Unit) = Block {
    val counting = data.timer?.date == date.toString()
    val now by rememberNow(data.timer)
    val summary = data.summary(date, now)
    Text(if (left != null) "${word}练了这些" else if (counting) "${word}练完了，记得点停止" else "${word}练完了", Modifier.padding(bottom = 8.dp), style = Type.heading)
    if (left != null) Hint("没做完的：$left。" + if (counting) "不做了就点停止。" else "", Modifier.padding(bottom = 8.dp))
    val minutes = (summary.seconds / 60).toInt()
    val facts = listOf(
        Triple("动作", summary.exercises, "个"), Triple("组数", summary.sets, "组"), Triple("一共举了", summary.volume.roundToInt(), "kg"),
    ).filter { it.second > 0 }.map { (label, value, unit) -> Triple(label, "$value", unit) } + listOfNotNull(
        // 超过一小时写成“1 小时 12 分”，和底部的写法一样
        if (minutes >= 60) Triple("用时", "${minutes / 60}", "小时" + if (minutes % 60 > 0) " ${minutes % 60} 分" else "")
        else if (minutes > 0) Triple("用时", "$minutes", "分钟") else Triple("用时", null, "").takeIf { !counting },
    )
    // 每行两个，重量上万也放得下
    facts.chunked(2).forEach { pair ->
        Row(Modifier.fillMaxWidth()) {
            pair.forEach { (label, value, unit) -> Fact(label, value, unit, Modifier.weight(1f), onTime.takeIf { value == null }) }
            if (pair.size == 1 && facts.size > 1) Spacer(Modifier.weight(1f))
        }
    }
    if (summary.records.isNotEmpty()) {
        Line(Modifier.padding(vertical = 8.dp))
        Hint("破了自己的纪录")
        Text(summary.records.distinct().joinToString("、"), Modifier.padding(top = 2.dp), style = Type.item)
    }
    // 只走了跑步机的，没有练到哪个部位可看
    if (summary.sets > 0) {
        Line(Modifier.padding(top = 8.dp))
        Link("看${word}练了哪里", Modifier.fillMaxWidth(), onWorked)
    }
}
