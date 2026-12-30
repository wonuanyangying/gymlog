package app.gymlog

import app.gymlog.data.*
import java.io.File
import java.nio.file.Files
import java.time.LocalDate

/** 几个测试文件共用的数据和小工具。 */
internal fun resource(name: String) =
    LogicTest::class.java.classLoader!!.getResourceAsStream(name)!!.bufferedReader().readText()

private fun readPlan(name: String) = AppJson.decodeFromString(Plan.serializer(), resource(name))
/** 大部分测试用第一版计划，数字和动作都是照着它写的。 */
internal val plan: Plan = readPlan("plan_v1.json")
/** 第二版自带的计划，2026-12-28 以前用的。 */
internal val secondPlan: Plan = readPlan("plan_v2.json")
/** 第四版自带的计划：和现在的只差热身。 */
internal val fourthPlan: Plan = readPlan("plan_v4.json")
/** 现在自带的计划。 */
internal val builtInPlan: Plan = readPlan("default_plan.json")
internal fun day(s: String) = LocalDate.parse(s)
/** 全新的数据：之前练过 6 天，没标是哪几天。 */
internal fun newStore(dir: File = Files.createTempDirectory("gymlog").toFile()) = Store(dir) { plan }.apply {
    if (dir.list().isNullOrEmpty()) update { it.copy(marks = emptySet(), priorDays = 6) }
}
internal fun Plan.exercise(id: String) = days.flatMap { it.exercises }.first { it.id == id }
internal fun lift(id: String) = Catalog.find(id)!!

/** 做完某天的一个动作。 */
internal fun Store.complete(date: LocalDate, id: String, weight: Double? = null, reps: Int? = null) {
    val d = data.dayFor(date)!!
    editSets(date, d, id) { log ->
        log.copy(sets = log.sets.map { it.copy(weight = weight ?: it.weight, reps = reps ?: it.reps, done = true) })
    }
}
