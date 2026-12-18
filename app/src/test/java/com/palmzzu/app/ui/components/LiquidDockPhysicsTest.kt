package com.palmzzu.app.ui.components

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 掌灯液态玻璃 dock 的物理与几何计算（纯 JVM，不依赖 Android） */
class LiquidDockPhysicsTest {

    @Test
    fun rubberBand_zeroAndZeroLimitReturnZero() {
        assertEquals(0f, rubberBand(0f, 0.35f), 0f)
        assertEquals(0f, rubberBand(0.5f, 0f), 0f)
    }

    @Test
    fun rubberBand_isBoundedAndKeepsSign() {
        val limit = 0.35f
        val positive = rubberBand(2f, limit)
        val negative = rubberBand(-2f, limit)
        assertTrue(positive > 0f && positive < limit)
        assertTrue(negative < 0f && negative > -limit)
        assertTrue(rubberBand(0.1f, limit) < positive)
        assertTrue(rubberBand(-0.1f, limit) > negative)
    }

    @Test
    fun rawPosFromX_mapsCellCentersToIndex() {
        val pad = 10f
        val inner = 500f
        val cell = 100f
        assertEquals(0f, rawPosFromX(pad + 50f, pad, inner, cell, ltr = true), 1e-4f)
        assertEquals(1f, rawPosFromX(pad + 150f, pad, inner, cell, ltr = true), 1e-4f)
        assertEquals(0f, rawPosFromX(pad + inner - 50f, pad, inner, cell, ltr = false), 1e-4f)
        assertEquals(1f, rawPosFromX(pad + inner - 150f, pad, inner, cell, ltr = false), 1e-4f)
    }

    @Test
    fun clampedPosFromX_appliesRubberBandOutsideBounds() {
        val inside = clampedPosFromX(2.4f, count = 5)
        assertEquals(2.4f, inside, 1e-4f)

        val beforeFirst = clampedPosFromX(-1f, count = 5)
        assertTrue(beforeFirst < 0f && beforeFirst > -LiquidDockConstants.OVERDRAG_TABS)

        val pastLast = clampedPosFromX(6f, count = 5)
        assertTrue(pastLast > 4f && pastLast < 4f + LiquidDockConstants.OVERDRAG_TABS)
    }

    @Test
    fun clampedPosFromX_singleItemStillBounded() {
        val pos = clampedPosFromX(2f, count = 1)
        assertTrue(pos > 0f && pos < LiquidDockConstants.OVERDRAG_TABS)
    }

    @Test
    fun indexFromPos_roundsAndClamps() {
        assertEquals(0, indexFromPos(-3f, 5))
        assertEquals(0, indexFromPos(0.4f, 5))
        assertEquals(1, indexFromPos(0.6f, 5))
        assertEquals(4, indexFromPos(99f, 5))
        assertEquals(0, indexFromPos(1.2f, 0))
    }

    @Test
    fun commitIndexOnRelease_withoutVelocityPicksTarget() {
        val idx = commitIndexOnRelease(
            targetPos = 2.4f,
            velocityPxPerSec = 0f,
            cellWidthPx = 100f,
            currentIdx = 2,
            count = 5,
            ltr = true,
        )
        assertEquals(2, idx)
    }

    @Test
    fun commitIndexOnRelease_velocityLeadMovesOneCellAtMost() {
        val idx = commitIndexOnRelease(
            targetPos = 1.0f,
            velocityPxPerSec = 1000f, // (1000 / 100) * 0.10 = +1 格前导
            cellWidthPx = 100f,
            currentIdx = 1,
            count = 5,
            ltr = true,
        )
        assertEquals(2, idx)

        // 即使速度极大，也不能越过当前悬停格 ±1
        val far = commitIndexOnRelease(
            targetPos = 2f,
            velocityPxPerSec = 100_000f,
            cellWidthPx = 100f,
            currentIdx = 0,
            count = 5,
            ltr = true,
        )
        assertEquals(1, far)
    }

    @Test
    fun commitIndexOnRelease_clampsAtEndsAndMirrorsForRtl() {
        val last = commitIndexOnRelease(
            targetPos = 4f,
            velocityPxPerSec = 1000f,
            cellWidthPx = 100f,
            currentIdx = 4,
            count = 5,
            ltr = true,
        )
        assertEquals(4, last)

        // RTL 下向左甩（负速度）对应向「前」一格
        val rtl = commitIndexOnRelease(
            targetPos = 1.0f,
            velocityPxPerSec = -1000f,
            cellWidthPx = 100f,
            currentIdx = 1,
            count = 5,
            ltr = false,
        )
        assertEquals(2, rtl)
    }

    @Test
    fun commitIndexOnRelease_emptyCountReturnsZero() {
        assertEquals(
            0,
            commitIndexOnRelease(1f, 500f, 100f, 0, count = 0, ltr = true),
        )
    }

    @Test
    fun jellyTarget_isZeroAtRestAndBoundedWhenMoving() {
        assertEquals(0f, jellyTarget(0f, 0f), 1e-6f)
        val stretch = jellyTarget(3f, 0f)
        assertTrue(stretch > 0f && stretch < LiquidDockConstants.JELLY_STRETCH)
        val symmetric = jellyTarget(-3f, 0f)
        assertEquals(stretch, symmetric, 1e-5f)
        // 正向速度遇反向加速度 = 急刹 → 压扁（值变小）
        val braking = jellyTarget(3f, -4000f)
        assertTrue(braking < stretch)
        assertTrue(braking > -LiquidDockConstants.JELLY_SQUASH)
    }

    @Test
    fun saturateTanh_isClampedToUnitRange() {
        assertTrue(saturateTanh(100f) in 0f..1f)
        assertTrue(saturateTanh(-100f) in -1f..0f)
        assertEquals(0f, saturateTanh(0f), 1e-6f)
    }

    @Test
    fun spring1D_convergesAndStops() {
        val spring = DockSpring1D(0f)
        spring.springTo(3f, LiquidDockConstants.LENS_STIFFNESS, LiquidDockConstants.LENS_RATIO)
        assertTrue(spring.active)
        var steps = 0
        while (spring.active && steps < 1200) {
            spring.step(1f / 60f)
            steps++
            assertTrue("弹簧数值不应发散", spring.value.isFinite() && abs(spring.value) < 20f)
        }
        assertFalse("弹簧应在有限帧内停下", spring.active)
        assertEquals(3f, spring.value, 1e-2f)
        assertTrue(steps < 600)
    }

    @Test
    fun spring1D_snapToResetsWithoutAnimation() {
        val spring = DockSpring1D(0f)
        spring.springTo(4f, 250f, 0.85f)
        spring.step(1f / 60f)
        spring.snapTo(1f)
        assertEquals(1f, spring.value, 0f)
        assertFalse(spring.active)
        assertEquals(1f, spring.target, 0f)
        assertEquals(0f, spring.velocity, 0f)
    }

    @Test
    fun spring1D_sameTargetAtRestIsNoOp() {
        val spring = DockSpring1D(2f)
        // 参数（刚度/阻尼比）变化需要按新参数重新收敛一次
        spring.springTo(2f, 250f, 0.85f)
        assertTrue(spring.active)
        repeat(600) { spring.step(1f / 60f) }
        assertFalse(spring.active)
        // 已到稳态且参数不变时，重复调用不重新激活
        spring.springTo(2f, 250f, 0.85f)
        assertFalse(spring.active)
    }

    @Test
    fun spring1D_stepClampsLargeDeltaTime() {
        val spring = DockSpring1D(0f)
        spring.springTo(1f, 250f, 0.85f)
        spring.step(5f) // 超长帧（切后台恢复）不应把数值甩飞
        assertTrue(spring.value.isFinite())
        assertTrue(abs(spring.value) < 5f)
    }
}
