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
    fun `浓度被夹在可读范围里`() {
        assertEquals(HomeworkFab.MIN_ALPHA, HomeworkFab().faded(0f).alpha, 0.001f)
        assertEquals(HomeworkFab.MAX_ALPHA, HomeworkFab().faded(2f).alpha, 0.001f)
        assertEquals(0.6f, HomeworkFab().faded(0.6f).alpha, 0.001f)
        // 默认要足够实，不能一进来就淡淡的
        assertTrue(HomeworkFab().alpha >= 0.8f)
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
}
