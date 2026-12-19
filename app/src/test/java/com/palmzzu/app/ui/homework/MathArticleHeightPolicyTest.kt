package com.palmzzu.app.ui.homework

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MathArticleHeightPolicyTest {

    @Test
    fun `首帧估值始终落在 96 到 420dp`() {
        assertEquals(96f, MathArticleHeightPolicy.estimateHeightDp(""), 0.01f)
        assertEquals(96f, MathArticleHeightPolicy.estimateHeightDp("短题"), 0.01f)

        val medium = MathArticleHeightPolicy.estimateHeightDp("一".repeat(120))
        assertTrue(medium in 96f..420f)
        assertTrue(medium > 96f)

        assertEquals(420f, MathArticleHeightPolicy.estimateHeightDp("长".repeat(3000)), 0.01f)
    }

    @Test
    fun `增长立即接受 缩小只在 stable 时接受`() {
        assertEquals(240, MathArticleHeightPolicy.decide(currentPx = 100, incomingPx = 240, stable = false))
        // 非稳定回报的缩小必须忽略，避免字体加载前闪一下矮高度。
        assertEquals(240, MathArticleHeightPolicy.decide(currentPx = 240, incomingPx = 180, stable = false))
        // 稳定后允许收缩（例如字体到位后行高变紧凑）。
        assertEquals(180, MathArticleHeightPolicy.decide(currentPx = 240, incomingPx = 180, stable = true))
        // 非法值不覆盖已有高度。
        assertEquals(180, MathArticleHeightPolicy.decide(currentPx = 180, incomingPx = 0, stable = true))
    }

    @Test
    fun `旧 seq 的迟到回报被忽略`() {
        assertTrue(MathArticleHeightPolicy.isCurrentSeq(reportSeq = 7, currentSeq = 7))
        assertFalse(MathArticleHeightPolicy.isCurrentSeq(reportSeq = 6, currentSeq = 7))
        assertFalse(MathArticleHeightPolicy.isCurrentSeq(reportSeq = 8, currentSeq = 7))
    }
}