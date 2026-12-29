package app.gymlog

import app.gymlog.data.*
import app.gymlog.system.*
import java.time.LocalDateTime
import org.junit.Assert.*
import org.junit.Test

class ReminderTest {
    private val on = AppData(plan = plan, reminder = Reminder(11, 40))
    private fun at(s: String) = LocalDateTime.parse(s)

    @Test fun 只在训练日提醒_过了点就排下一次() {
        assertEquals(at("2026-12-30T11:40"), nextReminder(on, at("2026-12-30T08:00")))
        assertEquals(at("2026-12-31T11:40"), nextReminder(on, at("2026-12-30T11:40")))
        assertEquals("周末和可练可不练的周一不提醒", at("2027-01-05T11:40"), nextReminder(on, at("2027-01-01T12:00")))
    }

    @Test fun 今天练过就不再提醒() {
        val done = Session("2026-12-30", "wed", "下肢 A", listOf(ExerciseLog("goblet-squat", "高脚杯深蹲", sets = listOf(SetLog(12.0, 8, true)))))
        assertEquals(at("2026-12-31T11:40"), nextReminder(on.copy(sessions = listOf(done)), at("2026-12-30T08:00")))
    }

    @Test fun 一个人的点开就是他_几个人的写成一条_点开不换人() {
        val me = User(1, "我"); val mei = User(2, "小美"); fun ReminderNote.all() = listOf(title, text, user)
        assertEquals("只有一个人用，不写是谁", listOf("今天是胸 + 肩", "点开看看今天练什么", 1), reminderNote(listOf(me to "今天是胸 + 肩"), alone = true).all())
        assertEquals(listOf("小美，今天是背", "点开看看今天练什么", 2), reminderNote(listOf(mei to "今天是背"), alone = false).all())
        assertEquals(listOf("今天有 2 个人要练", "我，今天是胸 + 肩\n小美，今天是背", null), reminderNote(listOf(me to "今天是胸 + 肩", mei to "今天是背"), alone = false).all())
    }

    @Test fun 没开提醒或没有计划就没有下一次() {
        assertNull(nextReminder(on.copy(reminder = null), at("2026-12-30T08:00")))
        assertNull(nextReminder(on.copy(plan = Plan()), at("2026-12-30T08:00")))
    }
}
