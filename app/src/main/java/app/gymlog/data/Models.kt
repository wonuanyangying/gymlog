package app.gymlog.data

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable

/** 训练计划。字段名和给 AI 的格式一致，导入导出用同一份结构。 */
@Serializable
data class Plan(
    val planName: String = "我的计划",
    val cycleStart: String? = null,
    val cycleWeeks: Int = 8,
    val days: List<PlanDay> = emptyList(),
    val restDays: List<Int> = emptyList(),
    /** 起步重量重新定过的动作：动作 id → 从哪天起重新算。那天以前的重量不照抄，练过一次以后就照旧。只有内置计划换新时用，不给 AI 看。 */
    val startOver: Map<String, String> = emptyMap(),
)

/** weekday：0 是周日，1 是周一。 */
@Serializable
data class PlanDay(
    val id: String = "",
    val weekday: Int,
    val title: String = "",
    val optional: Boolean = false,
    val warmUp: List<WarmUpMove> = emptyList(),
    val exercises: List<Exercise> = emptyList(),
)

/** 热身里的一步。amount 直接写给人看，例如“每侧 3 次”。 */
@Serializable
data class WarmUpMove(
    val id: String = "",
    val name: String,
    val amount: String = "",
    val cue: String? = null,
)

/** 带 EncodeDefault 的字段总是写出来，AI 看到的计划才完整。 */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class Exercise(
    val id: String = "",
    val name: String,
    @EncodeDefault val type: String = STRENGTH,
    val minutes: Int? = null,
    /** 跑步机的坡度（%）和速度（km/h），别的有氧没有。 */
    val incline: Double? = null,
    val speed: Double? = null,
    @EncodeDefault val sets: Int = 3,
    val setsMax: Int? = null,
    @EncodeDefault val reps: List<Int> = listOf(10, 10),
    val perSide: Boolean = false,
    /** 按秒数坚持的动作，例如平板支撑；这时 reps 表示秒数。 */
    val hold: Boolean = false,
    @EncodeDefault val weightType: String = BODYWEIGHT,
    val weight: List<Double> = emptyList(),
    val increment: Double? = null,
    val restSeconds: Int? = null,
    val priority: Boolean = false,
    val isNew: Boolean = false,
    val note: String? = null,
    /** AI 写的简短要领。内置动作不需要。 */
    val cues: List<String> = emptyList(),
    /** AI 为内置库里没有的动作写的完整说明。 */
    val guide: Guide? = null,
) {
    val isCardio get() = type == CARDIO
    val lower get() = reps.first()
    val upper get() = reps.last()

    companion object {
        const val STRENGTH = "strength"
        const val CARDIO = "cardio"
        const val PER_HAND = "perHand"
        const val TOTAL = "total"
        const val BODYWEIGHT = "bodyweight"
    }
}

@Serializable
data class SetLog(val weight: Double? = null, val reps: Int = 0, val done: Boolean = false)

/** 一个动作在某一天的记录。名称和重量类型存快照，换计划后历史仍然看得懂。 */
@Serializable
data class ExerciseLog(
    val exerciseId: String,
    val name: String,
    val type: String = Exercise.STRENGTH,
    val weightType: String = Exercise.BODYWEIGHT,
    val perSide: Boolean = false,
    val hold: Boolean = false,
    val minutes: Int? = null,
    val sets: List<SetLog>,
    val skipped: Boolean = false,
    /** 这次在跑步机上走的坡度（%）和速度（km/h）。 */
    val incline: Double? = null,
    val speed: Double? = null,
) {
    val isCardio get() = type == Exercise.CARDIO
    val doneCount get() = sets.count { it.done }
    val isDone get() = sets.isNotEmpty() && sets.all { it.done }
}

@Serializable
data class Session(
    val date: String,
    val dayId: String,
    val title: String,
    val items: List<ExerciseLog>,
    /** 做完的热身动作。只热身不算练了一天。 */
    val warmUpDone: Set<String> = emptySet(),
    /** 只在这一天生效的改动：临时加的动作、临时去掉的动作、临时换掉的动作（原 id → 新动作）。 */
    val extra: List<Exercise> = emptyList(),
    val hidden: Set<String> = emptySet(),
    val swaps: Map<String, Exercise> = emptyMap(),
) {
    val hasDone get() = items.any { it.doneCount > 0 }
    val isAdjusted get() = extra.isNotEmpty() || hidden.isNotEmpty() || swaps.isNotEmpty()
}

@Serializable
data class WeightEntry(
    val date: String, val kg: Double,
    /** 由体测单记的，跟着那份体测改和删；他自己称的是假。 */
    val fromTest: Boolean = false,
)

/** 正在进行的计时。存开始时刻，所以锁屏、关掉 app 都不影响。[auto] 表示跟着首勾或跑步机倒计时开表。 */
@Serializable
data class RunningTimer(val date: String, val startedAt: Long, val lastTickAt: Long? = null, val auto: Boolean = false)

/**
 * 正在倒数的有氧。存的是几点走完，所以锁屏、关掉 app 都不影响。暂停的时候 [endsAt] 是空的，[left] 是还剩多少毫秒。
 * [title] 是开始时的样子，[log] 是要记的那条，走着的时候改了坡度也跟着改：走到一半换了计划，也记得上、记得对。
 */
@Serializable
data class CardioTimer(
    val date: String, val dayId: String, val title: String, val log: ExerciseLog, val seconds: Int, val endsAt: Long? = null, val left: Long = 0,
) {
    val exerciseId get() = log.exerciseId
    val name get() = log.name
}

@Serializable
data class WaistEntry(val date: String, val cm: Double)

/** 一种补剂。记录里存的是 id，改名以后以前的还对得上。 */
@Serializable
data class Supplement(val id: String, val name: String)

/** 训练日提醒：到点还没打卡就发一条通知。 */
@Serializable
data class Reminder(val hour: Int = 11, val minute: Int = 40)

/** app 的全部数据，也是备份文件的内容。 */
@Serializable
data class AppData(
    val kind: String = BACKUP_KIND,
    val version: Int = 1,
    val plan: Plan = Plan(),
    /** 换掉的那份计划：导入新的、升级换了内置计划以前用的。自己改几笔不动它。 */
    val previousPlan: Plan? = null,
    /** 自己动手改计划以前的样子，和是哪天改的。同一天里分几次改也算一次，能一起撤销。 */
    val beforeEdit: Plan? = null,
    val editedOn: String? = null,
    val sessions: List<Session> = emptyList(),
    val heightCm: Double? = null,
    val weights: List<WeightEntry> = emptyList(),
    /** 练过但没记动作的日子，只在日历上打个标记。 */
    val marks: Set<String> = emptySet(),
    /** 旧版只记了以前练过几天，没记是哪几天。现在都标在 [marks] 里，这一项留给旧备份。 */
    val priorDays: Int = 0,
    val increments: Map<String, Double> = emptyMap(),
    val newFlags: Map<String, Boolean> = emptyMap(),
    /** 每周（以周一日期为键）是否减到 2 组。 */
    val lightWeeks: Map<String, Boolean> = emptyMap(),
    val waists: List<WaistEntry> = emptyList(),
    /** 在吃的补剂，自己能加、改名、删。 */
    val supplements: List<Supplement> = FIRST_SUPPLEMENTS,
    /** 每天吃了哪几种：日期 → 补剂 id。 */
    val taken: Map<String, Set<String>> = emptyMap(),
    /** 某天手动换成练哪一天的内容：日期 → 训练日 id。 */
    val dayChoices: Map<String, String> = emptyMap(),
    val timer: RunningTimer? = null,
    val cardio: CardioTimer? = null,
    /** 每天练了多少秒，以日期为键。 */
    val durations: Map<String, Long> = emptyMap(),
    /** 打勾后自动开始组间休息倒计时。 */
    val restTimer: Boolean = true,
    val reminder: Reminder? = null,
    /** 深色模式：true 深色，false 浅色，null 跟随系统。 */
    val dark: Boolean? = null,
    /** 主题色的名字，见 Accent；null 是默认的。 */
    val accent: String? = null,
    /** 自动备份开没开，和上次备份的日期。 */
    val autoBackup: Boolean = true,
    val lastBackup: String? = null,
    /** 上次自动备份没写成功，下次离开时再试。 */
    val backupFailed: Boolean = false,
    /** 存数据时内置计划是第几版。旧数据没有这一项，算 0。 */
    val builtInPlan: Int = 0,
    /** 看过或关掉的上月报告，按年月记。十二月这一条提醒看年报。 */
    val seenReportMonth: String? = null,
    /** 让 AI 看过的：动作、体测单，和它写的健身报告。画面单独存在当前用户的目录，不进备份。 */
    val looks: List<Look> = emptyList(),
    /** 每四周自动出一份健身报告。 */
    val autoAdvice: Boolean = false,
    /** 哪天点了“这次不用”，从那天起再等四周。 */
    val adviceSkipped: String? = null,
) {
    companion object {
        const val BACKUP_KIND = "gymlog-backup"
    }
}
