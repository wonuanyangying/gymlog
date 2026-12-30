package app.gymlog

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Density
import app.gymlog.ui.BallArea
import app.gymlog.ui.BallSpot
import app.gymlog.ui.ballArea
import app.gymlog.ui.restSeconds
import org.junit.Assert.assertEquals
import org.junit.Test

/** 计时悬浮球停在哪。 */
class BallTest {
    private val still = 0f
    private val area = BallArea(left = 10f, right = 310f, top = 60f, bottom = 660f)

    @Test fun `没拖过就在左下角`() = assertEquals(Offset(10f, 660f), area.at(BallSpot()))

    @Test fun `松手靠到近的一边，高低不变`() {
        assertEquals(BallSpot(right = false, down = 0.5f), area.land(Offset(150f, 360f), still))
        assertEquals(BallSpot(right = true, down = 0.5f), area.land(Offset(170f, 360f), still))
    }

    @Test fun `没拖过半，但往那边甩了，就过去，高低不变`() {
        assertEquals(BallSpot(right = true, down = 0.5f), area.land(Offset(60f, 360f), 2000f))
        assertEquals(BallSpot(right = false, down = 0.5f), area.land(Offset(260f, 360f), -2000f))
        // 轻轻带一下不算甩
        assertEquals(BallSpot(right = false, down = 0.5f), area.land(Offset(60f, 360f), 200f))
    }

    @Test fun `拖不出去，也压不到标题和底部导航`() {
        assertEquals(Offset(10f, 60f), area.keep(Offset(-500f, -500f)))
        assertEquals(Offset(310f, 660f), area.keep(Offset(5000f, 5000f)))
        assertEquals(BallSpot(right = true, down = 0f), area.land(Offset(300f, -80f), 9000f))
        assertEquals(BallSpot(right = false, down = 1f), area.land(Offset(20f, 900f), -9000f))
    }

    @Test fun `记的是第几成高，换了屏幕大小还在那个位置`() {
        val spot = area.land(area.at(BallSpot(right = true, down = 0.25f)), still)
        assertEquals(BallSpot(right = true, down = 0.25f), spot)
        assertEquals(Offset(700f, 95f), BallArea(left = 10f, right = 700f, top = 60f, bottom = 200f).at(spot))
    }

    @Test fun `键盘弹出来就让到上面，收了回到原处`() {
        val spot = BallSpot(right = false, down = 0.9f)
        val typing = BallArea(left = 10f, right = 310f, top = 60f, bottom = 660f, lowest = 300f)
        assertEquals(Offset(10f, 300f), typing.keep(typing.at(spot)))
        assertEquals(Offset(10f, 600f), area.keep(area.at(spot)))
        // 弹着键盘时拖过，记的也是整屏里的位置
        assertEquals(BallSpot(right = false, down = 0.4f), typing.land(Offset(20f, 900f), still))
    }

    /** 球高 64。宽 360、高 800 的屏幕，按 1 个 dp 1 个像素算。 */
    private fun bottomOf(keyboard: Float = 800f, sheet: Float = 800f) = Density(1f).ballArea(360f, 800f, keyboard, sheet).run { keep(at(BallSpot())).y + 64 }

    @Test fun `底下让出导航栏和大按钮，键盘把大按钮顶上去了也照样让`() {
        assertEquals(800f - 78, bottomOf())
        assertEquals(500f - 78, bottomOf(keyboard = 500f))
    }

    @Test fun `面板弹出来，停在面板上沿的上面`() {
        assertEquals(400f - 6, bottomOf(sheet = 400f))
        assertEquals("键盘和面板都在，听高的那个", 300f - 6, bottomOf(keyboard = 500f, sheet = 300f))
        assertEquals("面板很矮，本来就挡不到，不用动", 800f - 78, bottomOf(sheet = 780f))
    }

    @Test fun `放不下时停在标题下面，不会跑出屏幕`() {
        assertEquals(60f + 64, bottomOf(sheet = 90f))
        val low = Density(1f).ballArea(640f, 150f)
        assertEquals(Offset(640f - 64 - 6, 60f), low.at(low.land(Offset(600f, 60f), still)))
    }

    @Test fun `休息的秒数，不满一秒算一秒，到点才是 0`() {
        assertEquals(listOf(90L, 90L, 1L, 0L), listOf(90_000L, 89_001L, 1L, 0L).map(::restSeconds))
    }
}
