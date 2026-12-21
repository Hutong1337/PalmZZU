package com.palmzzu.app.domain.homework

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 「检查一下」悬浮球的落点规则（拖动、缩放、坏数据兜底） */
class HomeworkFabTest {

    @Test
    fun `默认落点在右下、避开底部 dock`() {
        val fab = HomeworkFab()
        assertTrue("默认应贴右侧", fab.xFraction >= 0.85f)
        // 用户要求默认放在右下角、dock 上方：0.7–0.85 这一段既贴底又不压到 dock
        assertTrue("默认应在右下角且避开底部 dock", fab.yFraction in 0.70f..0.85f)
        assertEquals(HomeworkFab.DEFAULT_SIZE_DP, fab.sizeDp, 0.01f)
    }

    @Test
    fun `拖动越界就停在边上`() {
        val fab = HomeworkFab(xFraction = 0.5f, yFraction = 0.5f)
        assertEquals(1f, fab.movedBy(2f, 2f).xFraction, 0.001f)
        assertEquals(1f, fab.movedBy(2f, 2f).yFraction, 0.001f)
        assertEquals(0f, fab.movedBy(-2f, -2f).xFraction, 0.001f)
        assertEquals(0f, fab.movedBy(-2f, -2f).yFraction, 0.001f)
    }

    @Test
    fun `拖动是增量而不是绝对值`() {
        val fab = HomeworkFab(xFraction = 0.4f, yFraction = 0.4f).movedBy(0.1f, -0.2f)
        assertEquals(0.5f, fab.xFraction, 0.001f)
        assertEquals(0.2f, fab.yFraction, 0.001f)
    }

    @Test
    fun `不透明度被夹在可读范围里`() {
        assertEquals(HomeworkFab.MIN_ALPHA, HomeworkFab().faded(0f).alpha, 0.001f)
        assertEquals(HomeworkFab.MAX_ALPHA, HomeworkFab().faded(2f).alpha, 0.001f)
        assertEquals(0.7f, HomeworkFab().faded(0.7f).alpha, 0.001f)
        // 默认完整显示立体图标，不再靠半透明底圆藏着
        assertEquals(1f, HomeworkFab().alpha, 0.001f)
        assertEquals(0.55f, HomeworkFab.MIN_ALPHA, 0.001f)
    }

    @Test
    fun `悬浮球视觉图标约占热区八成`() {
        val fab = HomeworkFab()
        val iconDp = fab.sizeDp * HomeworkFab.ICON_RATIO
        assertEquals(44.8f, iconDp, 0.01f)
        // 最小球也必须用细节版（≥28dp），且仍然明显大于热区一半
        assertTrue(HomeworkFab.MIN_SIZE_DP * HomeworkFab.ICON_RATIO >= 28f)
    }

    @Test
    fun `尺寸被夹在可点范围里`() {
        assertEquals(HomeworkFab.MIN_SIZE_DP, HomeworkFab().resized(10f).sizeDp, 0.001f)
        assertEquals(HomeworkFab.MAX_SIZE_DP, HomeworkFab().resized(400f).sizeDp, 0.001f)
        assertEquals(64f, HomeworkFab().resized(64f).sizeDp, 0.001f)
    }

    @Test
    fun `坏数据不会把球弄丢`() {
        // 旧版本写过 NaN / 越界值：必须回落到能看见、能点的位置。
        val nan = HomeworkFab.sanitized(Float.NaN, Float.NaN, Float.NaN, Float.NaN)
        assertEquals(HomeworkFab.DEFAULT_X_FRACTION, nan.xFraction, 0.001f)
        assertEquals(HomeworkFab.DEFAULT_Y_FRACTION, nan.yFraction, 0.001f)
        assertEquals(HomeworkFab.DEFAULT_SIZE_DP, nan.sizeDp, 0.001f)
        assertEquals(HomeworkFab.DEFAULT_ALPHA, nan.alpha, 0.001f)

        val wild = HomeworkFab.sanitized(9f, -3f, 500f, -2f)
        assertTrue(wild.xFraction in 0f..1f)
        assertEquals(0f, wild.yFraction, 0.001f)
        assertFalse(wild.sizeDp > HomeworkFab.MAX_SIZE_DP)
        assertEquals(HomeworkFab.MIN_ALPHA, wild.alpha, 0.001f)
    }

    @Test
    fun `单选答案保持圆球 多选按字母数横向紧凑展开`() {
        assertEquals(56f, HomeworkFab.answerPillWidthDp(56f, 1, 300f), 0.01f)
        val two = HomeworkFab.answerPillWidthDp(56f, 2, 300f)
        val four = HomeworkFab.answerPillWidthDp(56f, 4, 300f)
        val eight = HomeworkFab.answerPillWidthDp(56f, 8, 300f)
        assertTrue("两字母胶囊至少不比圆球窄", two >= 56f)
        assertTrue("四字母应比两字母宽", four > two)
        assertTrue("八字母应比四字母宽", eight > four)
        // 紧凑：每多一个字母的增量约一个字号宽（远小于一个球径），不是每个字母一格大圆。
        assertTrue((four - two) / 2f < 56f * 0.45f)
        // 不超出可用宽度
        assertTrue(HomeworkFab.answerPillWidthDp(88f, 8, 160f) <= 160f)
    }

    @Test
    fun `多选胶囊以原球中心展开并向左收进屏幕内`() {
        val size = 56f
        val width = HomeworkFab.answerPillWidthDp(size, 4, 352f)
        // 球在默认最右侧：中心锚定后左移，右边界不超过可用宽度 - 4dp 安全边距（由 UI 再加 4）。
        val rawLeft = (360f - size) * 0.9f
        val left = HomeworkFab.answerPillLeftDp(rawLeft, size, width, 352f)
        assertEquals(rawLeft + (size - width) / 2f, left, 0.001f)
        assertTrue(left >= 0f)
        assertTrue(left + width <= 352f + 0.001f)

        // 球拖到最左侧：向左展开会被夹回 0，不会出现负偏移。
        assertEquals(0f, HomeworkFab.answerPillLeftDp(0f, size, width, 352f), 0.001f)
    }

    @Test
    fun `答案字母字号随球大小缩放且始终可读`() {
        assertEquals(22.4f, HomeworkFab.answerFontSizeSp(56f), 0.01f)
        assertTrue(HomeworkFab.answerFontSizeSp(44f) >= 16f)
        assertTrue(HomeworkFab.answerFontSizeSp(88f) <= 30f)
        assertTrue(HomeworkFab.answerFontSizeSp(88f) > HomeworkFab.answerFontSizeSp(56f))
    }
}
