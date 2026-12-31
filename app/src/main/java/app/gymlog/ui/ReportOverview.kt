package app.gymlog.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.gymlog.R
import app.gymlog.data.*
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 微笑壶铃，一个月一张，从一月排起。 */
internal val Covers = intArrayOf(
    R.drawable.cover_01, R.drawable.cover_02, R.drawable.cover_03, R.drawable.cover_04, R.drawable.cover_05, R.drawable.cover_06,
    R.drawable.cover_07, R.drawable.cover_08, R.drawable.cover_09, R.drawable.cover_10, R.drawable.cover_11, R.drawable.cover_12,
)

@Composable
internal fun ReportCover(report: Report, name: String, avatar: ImageBitmap?) {
    val period = report.period
    val m = period.month
    val colors = MiuixTheme.colorScheme
    val number = dayCount(m ?: period.year)
    val monthInk = LocalHues.current.digits.last()
    val big = buildAnnotatedString { append(number); if (m != null) withStyle(SpanStyle(color = monthInk)) { append("月") } }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val artWidth = minOf(140.dp, maxWidth * .39f)
        val bigWidth = maxWidth - artWidth * .72f
        // 年份和两位数月份都靠近插图，头像往左让开奖杯和圣诞帽。
        val avatarInset = if (m == null || m >= 10) maxOf(30.dp, bigWidth + 6.dp - (maxWidth - artWidth)) else 0.dp
        Image(
            painterResource(m?.let { Covers[it - 1] } ?: R.drawable.cover_year), "微笑壶铃的${if (m == null) "年度" else "${m}月"}封面",
            Modifier.align(Alignment.BottomEnd).size(artWidth, 130.dp), contentScale = ContentScale.Fit, alignment = Alignment.BottomEnd,
        )
        Column(Modifier.padding(start = 4.dp, bottom = 10.dp)) {
            // 大字单独量宽，头像只压住右下的一角；昵称再长也不会钻到插图下面。
            Box(Modifier.widthIn(max = bigWidth)) {
                Text(
                    big, Modifier.padding(end = 11.dp, bottom = 7.dp).clearAndSetSemantics { contentDescription = if (m == null) "${period.year} 年" else "$m 月" },
                    style = Type.hero.copy(fontSize = 116.sp, lineHeight = 1.em), maxLines = 1,
                    autoSize = TextAutoSize.StepBased(22.sp, 116.sp, 2.sp),
                )
                Avatar(name, avatar, 48.dp, Modifier.align(Alignment.BottomEnd).offset(x = -avatarInset).border(3.dp, colors.surface, CircleShape)
                    .semantics { contentDescription = "${name}的头像" })
            }
            Column(Modifier.padding(end = artWidth + 4.dp, top = 4.dp)) {
                Text("${name}的${if (m == null) "年度" else "月度"}报告", style = Type.number)
                Text(report.dateRange, Modifier.padding(top = 2.dp).clearAndSetSemantics { contentDescription = report.spokenRange },
                    style = Type.small, color = colors.onSurfaceVariantSummary, maxLines = 1, autoSize = TextAutoSize.StepBased(9.sp, 13.sp, .5.sp))
                if (report.dateNote.isNotEmpty()) Hint(report.dateNote)
            }
        }
    }
}

@Composable
internal fun ReportFacts(report: Report, timeLabel: String) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val scale = LocalDensity.current.fontScale
        val sideBySide = report.kg > 0 && maxWidth >= 300.dp * scale
        if (report.seconds == 0L) FactsCard(report, Modifier)
        else if (sideBySide) {
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FactsCard(report, Modifier.weight(2.05f).fillMaxHeight())
                TimeTotal(report.seconds, timeLabel, Modifier.weight(1f).fillMaxHeight(), compact = true)
            }
        } else Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            FactsCard(report, Modifier)
            TimeTotal(report.seconds, timeLabel, Modifier.fillMaxWidth(), compact = false)
        }
    }
}

@Composable
private fun FactsCard(report: Report, modifier: Modifier) = Block(modifier, PaddingValues(horizontal = 14.dp, vertical = 12.dp)) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Stat("最长连续", "${report.streak} 天", Modifier.weight(1f))
        if (report.gap > 0) {
            Moon()
            Stat("最长间歇", "${report.gap} 天", Modifier.weight(1f))
        }
    }
    reportTons(report.kg)?.let { tons ->
        Line(Modifier.padding(vertical = 10.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Stat("一共举了", tons, Modifier.weight(1f))
            reportCars(report.kg)?.let { cars ->
                Car()
                Column(Modifier.weight(1f).clearAndSetSemantics { contentDescription = "相当于 $cars 辆小轿车" }) {
                    FactLabel("相当于")
                    Amount("$cars 辆", singleLine = true)
                    FactLabel("小轿车")
                }
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier) {
    Column(modifier.clearAndSetSemantics { contentDescription = "$label $value" }) {
        Amount(value, singleLine = true)
        FactLabel(label)
    }
}

private val labelSize = TextAutoSize.StepBased(8.sp, Type.small.fontSize, .5.sp)
private val amountSize = TextAutoSize.StepBased(9.sp, Type.number.fontSize, .5.sp)

@Composable
private fun FactLabel(text: String) = Text(text, style = Type.small, color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
    maxLines = 1, autoSize = labelSize)

/** 窄格里的数字和单位一起缩小。时长可以在小时和分钟之间换行。 */
@Composable
private fun Amount(value: String, ink: Color = Color.Unspecified, center: Boolean = false, singleLine: Boolean = false) {
    val text = buildAnnotatedString {
        value.split(' ').forEachIndexed { i, word ->
            if (word.first().isDigit()) { if (i > 0) append(" "); append(word) }
            else withStyle(SpanStyle(fontSize = .61.em)) { if (i > 0) append("\u00a0"); append(word) }
        }
    }
    Text(text, style = Type.number, color = ink, textAlign = if (center) TextAlign.Center else TextAlign.Start,
        maxLines = if (singleLine) 1 else Int.MAX_VALUE, autoSize = if (singleLine) amountSize else null)
}

@Composable
private fun TimeTotal(seconds: Long, label: String, modifier: Modifier, compact: Boolean) {
    val hue = LocalHues.current.training
    val dark = LocalLook.current.night
    val ink = if (dark) hue.onSoft else hue.on
    val fill = if (dark) hue.soft else hue.fill
    val text = reportTime(seconds)
    val card = modifier.background(fill, RoundedCornerShape(18.dp)).padding(horizontal = 8.dp, vertical = 10.dp)
        .clearAndSetSemantics { contentDescription = "$label $text" }
    val amount: @Composable () -> Unit = {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Amount(text, ink, center = true)
            Text(label, style = Type.small, color = ink)
        }
    }
    if (compact) Column(card, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceEvenly) {
        Watch(ink, fill); amount()
    } else Row(card, horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        Watch(ink, fill); Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { amount() }
    }
}

@Composable
private fun Moon() {
    val hue = LocalHues.current.training
    Canvas(Modifier.size(24.dp)) {
        drawCircle(hue.soft)
        drawArc(hue.fill, -80f, 160f, false, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
        drawCircle(hue.onSoft.copy(alpha = .28f), 2.dp.toPx(), center - Offset(4.dp.toPx(), 3.dp.toPx()))
    }
}

private val carBody = PathParser().parsePathString("M2 13 Q2 10 6 9 L10 4 Q11 2 14 2 H21 Q23 2 25 4 L30 9 Q35 10 35 13 V17 H2 Z").toPath()
private val carWindows = PathParser().parsePathString("M10 9 L14 5 H17 V9 Z M19 5 H21 L25 9 H19 Z").toPath()

@Composable
private fun Car() {
    val hue = LocalHues.current.training
    val wheel = MiuixTheme.colorScheme.onSurface
    Canvas(Modifier.size(28.dp, 18.dp)) {
        withTransform({ scale(size.width / 36, size.height / 22, Offset.Zero) }) {
            drawPath(carBody, hue.fill); drawPath(carWindows, hue.soft)
            drawCircle(wheel, 3.5f, Offset(9f, 17f)); drawCircle(wheel, 3.5f, Offset(28f, 17f))
        }
    }
}

@Composable
private fun Watch(face: Color, hand: Color) = Canvas(Modifier.size(46.dp, 50.dp)) {
    withTransform({ scale(size.width / 46, size.height / 50, Offset.Zero) }) {
        drawLine(face, Offset(23f, 4f), Offset(23f, 11f), 4f)
        drawLine(face, Offset(20f, 3f), Offset(26f, 3f), 4f, StrokeCap.Round)
        drawLine(face, Offset(36f, 13f), Offset(39f, 9f), 4f, StrokeCap.Round)
        drawCircle(face, 19f, Offset(23f, 29f))
        drawCircle(hand.copy(alpha = .35f), 15f, Offset(23f, 29f), style = Stroke(1.2f))
        drawLine(hand, Offset(23f, 19f), Offset(23f, 29f), 2.6f, StrokeCap.Round)
        drawLine(hand, Offset(23f, 29f), Offset(30f, 33f), 2.6f, StrokeCap.Round)
    }
}

@Composable
internal fun ReportSplit(report: Report) {
    val hue = LocalHues.current.training
    val splitGap = MiuixTheme.colorScheme.surface
    val fraction = if (report.rest == 0) 1f else (report.trained.size.toFloat() / report.days).coerceIn(.30f, .70f)
    Row(Modifier.fillMaxWidth().clip(CircleShape).drawBehind {
        val cut = size.width * fraction
        val slant = 9.dp.toPx()
        val gap = 6.dp.toPx()
        if (fraction == 1f) drawRect(hue.fill) else {
            val h = size.height
            val r = 6.dp.toPx()
            val top = cut + slant - gap / 2
            val bottom = cut - slant - gap / 2
            val inset = 2 * slant * r / h
            drawRect(splitGap)
            val left = Path().apply {
                moveTo(0f, 0f); lineTo(top - r, 0f); quadraticTo(top, 0f, top - inset, r)
                lineTo(bottom + inset, h - r); quadraticTo(bottom, h, bottom - r, h); lineTo(0f, h); close()
            }
            val right = Path().apply {
                moveTo(top + gap + r, 0f); lineTo(size.width, 0f); lineTo(size.width, h); lineTo(bottom + gap + r, h)
                quadraticTo(bottom + gap, h, bottom + gap + inset, h - r); lineTo(top + gap - inset, r)
                quadraticTo(top + gap, 0f, top + gap + r, 0f); close()
            }
            drawPath(left, hue.fill)
            drawPath(right, hue.soft)
        }
    }.heightIn(min = 60.dp).padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        SplitCount("锻炼", report.trained.size, hue.on, Modifier.weight(fraction))
        if (report.rest > 0) SplitCount("休息", report.rest, hue.onSoft, Modifier.weight(1f - fraction))
    }
}

@Composable
private fun SplitCount(label: String, days: Int, ink: Color, modifier: Modifier) =
    Column(modifier.clearAndSetSemantics { contentDescription = "$label $days 天" }, horizontalAlignment = Alignment.CenterHorizontally) {
        Amount("$days 天", ink, center = true)
        Text(label, style = Type.small, color = ink)
    }
