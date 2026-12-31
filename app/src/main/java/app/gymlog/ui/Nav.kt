package app.gymlog.ui

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import app.gymlog.data.Exercise
import app.gymlog.data.Plan
import java.time.LocalDate
import java.time.YearMonth

/** 盖在三个主页面上面的二级页面。 */
sealed interface Page {
    /** 动作说明页。records 是先看“我的记录”那一半。 */
    data class Detail(val exerciseId: String, val records: Boolean = false) : Page
    data class Looks(val exerciseId: String) : Page
    data class Look(val id: String) : Page
    /** 体测单：拍照上传、曲线、以前的每一份。 */
    data object BodyTests : Page
    data class BodyTest(val id: String) : Page
    /** AI 写的健身报告：出一份新的、以前的每一份。 */
    data object Advices : Page
    data class Advice(val id: String) : Page
    /** 动作库：只浏览。 */
    data object Library : Page
    /** 从动作库里挑动作。single 时点一个就返回；exclude 里的显示为“已在计划里”，不能再选。part 是先列哪个部位的，换动作时多半换同一个部位的。 */
    class Pick(val title: String, val exclude: Set<String>, val single: Boolean, val part: String? = null, val onPicked: (List<Exercise>) -> Unit) : Page
    /** 编辑整周。 */
    data object EditPlan : Page
    /** 编辑某一天。weekday：0 周日，1 周一。 */
    data class EditDay(val weekday: Int) : Page
    /** 补打卡或修改过去某一天。 */
    data class Past(val date: LocalDate) : Page
    /** 某一天练了哪里，那一周的也能看。 */
    data class Worked(val date: LocalDate) : Page
    data class Report(val yearly: Boolean = false, val at: YearMonth? = null) : Page
    /** 改自己的头像和昵称；adding 时是加一个用户。 */
    data class Profile(val adding: Boolean) : Page
    /** 管理补剂。adding 是一进来就加一种。 */
    data class Supplements(val adding: Boolean) : Page
    /** 体重或腰围的全部记录。 */
    data class BodyLog(val kind: Body) : Page
    /** 让 AI 改计划。[request] 是先替他写好的话。 */
    data class Ai(val request: String = "") : Page
    /** 粘贴 AI 的回复。text 是从别的 app 分享过来、没认出来的内容，补几个字就能用。 */
    data class Import(val text: String = "") : Page
    /** 导入前预览。skipped 是没看懂的几行。 */
    data class Preview(val plan: Plan, val skipped: List<String>) : Page
}

/** 这一页是不是还在滑进来。费时的东西（3D）等停稳了再开始，滑动才不卡。 */
val LocalMoving = compositionLocalOf { false }

/** 页面栈。返回键和返回按钮都走 back()。 */
class Nav {
    private var opened = 0

    /** 每次打开都给一个新序号，再次打开同类页面不会带出上次的搜索词和滚动位置。 */
    var stack by mutableStateOf(emptyList<IndexedValue<Page>>())
        private set
    var tab by mutableStateOf(TODAY)
    /** 离开了今天页：去了别的标签，或者打开了二级页面。 */
    val away get() = stack.isNotEmpty() || tab != TODAY
    /** 今天页的日历面板开没开。右上角的按钮能开，休息日底部的大按钮也能开。 */
    var calendar by mutableStateOf(false)
    /** 是点了底部的大按钮来挑练什么的，先替他选中最近的一个训练日。 */
    var picking by mutableStateOf(false)
    /** 刚换上的动作。挑动作的页面盖着时，下面那页的状态改不到，等它回来自己来取。 */
    var swapped by mutableStateOf<String?>(null)

    fun open(page: Page) { stack = stack + IndexedValue(++opened, page) }
    fun back() { stack = stack.dropLast(1) }
    fun home(toTab: Int = tab) { stack = emptyList(); tab = toTab }
    fun detail(exerciseId: String, records: Boolean = false) = open(Page.Detail(exerciseId, records))

    companion object {
        const val TODAY = 0
        const val PLAN = 1
        const val ME = 2
    }
}

/** 组间休息倒计时，按结束时刻算。跟着界面状态一起存，app 在后台被系统清掉再回来也接得上。 */
class RestClock {
    var endsAt by mutableStateOf<Long?>(null)
        private set
    var totalSeconds by mutableStateOf(0)
        private set

    /** 歇完做哪一组，离开 app 后写在通知里。 */
    var next: String? = null
        private set

    fun start(seconds: Int, next: String?, now: Long = System.currentTimeMillis()) { totalSeconds = seconds; this.next = next; endsAt = now + seconds * 1000L }
    fun add(seconds: Int) { endsAt = endsAt?.plus(seconds * 1000L); totalSeconds += seconds }
    fun stop() { endsAt = null }

    companion object {
        val Saver = listSaver<RestClock, Any?>({ listOf(it.endsAt, it.totalSeconds, it.next) }) { (endsAt, total, next) ->
            RestClock().also { it.endsAt = endsAt as Long?; it.totalSeconds = total as Int; it.next = next as String? }
        }
    }
}
