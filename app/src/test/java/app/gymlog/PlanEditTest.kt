package app.gymlog

import app.gymlog.data.*
import org.junit.Assert.*
import org.junit.Test

class PlanEditTest {
    private fun Plan.ids(weekday: Int) = dayOn(weekday)!!.exercises.map { it.id }

    @Test fun 休息和新开训练日() {
        val rested = plan.withoutDay(3)
        assertNull(rested.dayOn(3))
        assertEquals(listOf(3, 6, 0), rested.restDays)
        assertEquals("已经休息的再改一次没变化", rested, rested.withoutDay(3))
        val opened = rested.newDay(0)
        assertEquals(listOf(3, 6), opened.restDays)
        assertEquals("周日排在最后", 0, opened.days.last().weekday)
        assertEquals("sun", opened.days.last().id)
        assertTrue(opened.dayOn(0)!!.exercises.isEmpty() && opened.dayOn(0)!!.warmUp.isNotEmpty())
        assertEquals("空计划也有默认热身，先滚泡沫轴，最后是拿轻重量试一试", 6, Plan().newDay(2).dayOn(2)!!.warmUp.size)
    }

    @Test fun 全部改成休息() {
        val empty = WEEK_ORDER.fold(plan) { p, w -> p.withoutDay(w) }
        assertTrue(empty.days.isEmpty())
        assertEquals(WEEK_ORDER, empty.restDays)
    }

    @Test fun 复制一天会替换目标那天() {
        val p = plan.copyDay(2, 6)
        assertEquals(plan.dayOn(2)!!.exercises, p.dayOn(6)!!.exercises)
        assertEquals("sat", p.dayOn(6)!!.id)
        assertEquals("原来那天不动", plan.dayOn(2), p.dayOn(2))
        assertEquals(plan.ids(2), plan.copyDay(2, 3).ids(3))
        assertEquals("休息日没东西可复制", plan, plan.copyDay(6, 2))
    }

    @Test fun 两天对调() {
        val p = plan.swapDays(2, 5)
        assertEquals(plan.ids(5), p.ids(2))
        assertEquals(plan.ids(2), p.ids(5))
        assertEquals(DAY_IDS[2], p.dayOn(2)!!.id)
        assertEquals("换两次回到原样", plan.days, p.swapDays(2, 5).days)
        assertEquals(plan, plan.swapDays(2, 2))
        val moved = plan.swapDays(2, 6)
        assertNull("和休息日对调等于挪过去", moved.dayOn(2))
        assertEquals(plan.ids(2), moved.ids(6))
        assertEquals(listOf(2, 0), moved.restDays)
        assertEquals("两天都休息", plan.days, plan.swapDays(6, 0).days)
    }

    @Test fun 加动作_已有的不重复_排在有氧前面() {
        val p = plan.editDay(2) { it.plus(listOf(lift("shrug"), lift("db-bench-press"), lift("cardio-jog"))) }
        assertEquals(plan.ids(2).dropLast(1) + listOf("shrug", "cardio-tue", "cardio-jog"), p.ids(2))
        assertEquals("已有的保留自己的数字", plan.exercise("db-bench-press"), p.exercise("db-bench-press"))
        assertEquals(listOf("shrug"), PlanDay(weekday = 1).plus(listOf(lift("shrug"))).exercises.map { it.id })
        assertEquals("休息日没法加", plan, plan.editDay(6) { it.plus(listOf(lift("shrug"))) })
    }

    @Test fun 一次加两个一样的只留一个() =
        assertEquals(listOf("shrug"), PlanDay(weekday = 1).plus(listOf(lift("shrug"), lift("shrug"))).exercises.map { it.id })

    @Test fun 删和换动作() {
        val d = plan.dayOn(2)!!
        assertEquals(plan.ids(2) - "lat-pulldown", d.minus("lat-pulldown").exercises.map { it.id })
        assertEquals(d, d.minus("没有这个"))
        assertEquals("位置不变", 1, d.replace("lat-pulldown", lift("pull-up")).exercises.indexOfFirst { it.id == "pull-up" })
        assertEquals("换成当天已有的不生效", d, d.replace("lat-pulldown", lift("db-bench-press")))
        assertEquals("换成自己等于改数字", 5, d.replace("lat-pulldown", lift("lat-pulldown").copy(sets = 5)).exercises[1].sets)
        assertTrue(PlanDay(weekday = 1, exercises = listOf(lift("shrug"))).minus("shrug").exercises.isEmpty())
    }

    @Test fun 改动作只改这一天() {
        val both = plan.copyDay(2, 6).editDay(6) { d -> d.edit("db-bench-press") { it.copy(sets = 5) } }
        assertEquals(listOf(3, 5), listOf(2, 6).map { w -> both.dayOn(w)!!.exercises.first().sets })
    }

    @Test fun 前后挪一位_到头不动() {
        val d = PlanDay(weekday = 1, exercises = listOf(lift("shrug"), lift("plank"), lift("crunch")))
        fun PlanDay.ids() = exercises.map { it.id }
        assertEquals(listOf("plank", "shrug", "crunch"), d.move("shrug", 1).ids())
        assertEquals(listOf("shrug", "crunch", "plank"), d.move("crunch", -1).ids())
        assertEquals(d, d.move("shrug", -1))
        assertEquals(d, d.move("crunch", 1))
        assertEquals(d, d.move("没有这个", 1))
    }

    @Test fun 和一小时比多还是少() {
        assertEquals(0, plan.dayOn(2)!!.offBy())
        assertTrue(plan.dayOn(2)!!.plus(listOf(lift("barbell-squat"), lift("deadlift"))).offBy() > 5)
        assertTrue(PlanDay(weekday = 1, exercises = listOf(lift("shrug"))).offBy() < -12)
        assertEquals("可练可不练的不管", 0, PlanDay(weekday = 1, optional = true, exercises = listOf(lift("shrug"))).offBy())
        assertEquals("只有有氧的不管", 0, PlanDay(weekday = 1, exercises = listOf(lift("cardio-walk"))).offBy())
        assertEquals("空的一天不管", 0, PlanDay(weekday = 1).offBy())
    }

    @Test fun 默认热身跟着练什么走() {
        fun ids(vararg moves: String) = Catalog.warmUpFor(PlanDay("x", 2, exercises = moves.map { Catalog.find(it)!! })).map { it.id }
        assertEquals("练腿的滚大腿、活动髋和腿", listOf("foam-roll-quads", "march", "greatest-stretch", "hip-hinge", "air-squat", "warm-light"), ids("goblet-squat", "leg-curl"))
        assertEquals(listOf("foam-roll-back", "march", "cat-cow", "arm-circle", "wall-angel", "warm-light"), ids("db-bench-press", "goblet-squat"))
    }

    @Test fun 刚新开又什么都没填的一天认得出来() {
        val day = Plan().newDay(6).dayOn(6)!!
        assertTrue(day.isBlank()); assertFalse("起过名字就留着", day.copy(title = "拉伸").isBlank()); assertFalse(day.copy(exercises = listOf(Catalog.find("crunch")!!)).isBlank())
    }
}
