package com.palmzzu.app.ui.homework

import com.palmzzu.app.domain.homework.CheckMode
import com.palmzzu.app.domain.homework.StarSheenStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 进度估算只服务动画观感：不出数字、不越界、单调增长，结束补满由调用方负责。 */
class LucianStreamProgressTest {

    @Test
    fun `还没出字时停在起始段`() {
        assertEquals(0.06f, estimatedStreamFraction(0, CheckMode.CONCISE), 1e-4f)
        assertEquals(0.06f, estimatedStreamFraction(-5, CheckMode.DETAILED), 1e-4f)
    }

    @Test
    fun `进度随字数单调增长且不超过上限`() {
        var previous = estimatedStreamFraction(0, CheckMode.CONCISE)
        for (chars in 1..4_000 step 37) {
            val current = estimatedStreamFraction(chars, CheckMode.CONCISE)
            assertTrue("chars=$chars 应不小于上一档", current >= previous)
            assertTrue("chars=$chars 不得超过 94%", current <= 0.94f + 1e-4f)
            assertTrue("chars=$chars 不得跑满", current < 1f)
            previous = current
        }
    }

    @Test
    fun `同样字数下简评比详解走得更快`() {
        val concise = estimatedStreamFraction(700, CheckMode.CONCISE)
        val detailed = estimatedStreamFraction(700, CheckMode.DETAILED)
        assertTrue("简评应快于详解", concise > detailed)
    }

    @Test
    fun `超长输出也只会逼近上限`() {
        val huge = estimatedStreamFraction(1_000_000, CheckMode.DETAILED)
        assertTrue(huge <= 0.94f + 1e-4f)
        assertTrue(huge > 0.93f)
    }

    @Test
    fun `光效1保持原版轨迹：高光带起点从 -12 扫到 24`() {
        assertEquals(-12f, starSheenBandStart(0f, StarSheenStyle.FLOW_1), 1e-4f)
        assertEquals(6f, starSheenBandStart(0.5f, StarSheenStyle.FLOW_1), 1e-4f)
        assertEquals(24f, starSheenBandStart(1f, StarSheenStyle.FLOW_1), 1e-4f)
    }

    @Test
    fun `光效2只把行进方向反过来：整条轨迹与光效1时间镜像`() {
        assertEquals(24f, starSheenBandStart(0f, StarSheenStyle.FLOW_2), 1e-4f)
        assertEquals(6f, starSheenBandStart(0.5f, StarSheenStyle.FLOW_2), 1e-4f)
        assertEquals(-12f, starSheenBandStart(1f, StarSheenStyle.FLOW_2), 1e-4f)
        for (i in 0..50) {
            val p = i / 50f
            assertEquals(
                "progress=$p 时光效2应与光效1(1-p)重合",
                starSheenBandStart(1f - p, StarSheenStyle.FLOW_1),
                starSheenBandStart(p, StarSheenStyle.FLOW_2),
                1e-4f,
            )
        }
    }

    @Test
    fun `两种光效扫过的区间与带宽一致且越界进度被夹住`() {
        val flow1Range = starSheenBandStart(1f, StarSheenStyle.FLOW_1) - starSheenBandStart(0f, StarSheenStyle.FLOW_1)
        val flow2Range = starSheenBandStart(0f, StarSheenStyle.FLOW_2) - starSheenBandStart(1f, StarSheenStyle.FLOW_2)
        assertEquals("扫过距离一致", flow1Range, flow2Range, 1e-4f)
        assertEquals(-12f, starSheenBandStart(-0.5f, StarSheenStyle.FLOW_1), 1e-4f)
        assertEquals(24f, starSheenBandStart(1.5f, StarSheenStyle.FLOW_1), 1e-4f)
        assertEquals(24f, starSheenBandStart(-0.5f, StarSheenStyle.FLOW_2), 1e-4f)
        assertEquals(-12f, starSheenBandStart(1.5f, StarSheenStyle.FLOW_2), 1e-4f)
    }
}
