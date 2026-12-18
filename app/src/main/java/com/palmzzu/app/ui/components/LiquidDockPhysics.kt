package com.palmzzu.app.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sqrt

/**
 * 掌灯液态玻璃 dock 的物理与几何计算（纯 Kotlin，可 JVM 单测）。
 *
 * 数值与手感来自 youwu 的 FlClash 液态玻璃底栏（`LiquidGlassDock.kt`）：
 * 透镜跟随、抬起/回落、撑开/回弹、越界拉伸、果冻形变各一组弹簧，
 * 以及「松手时按速度前导提交索引」的判定。这里只保留与 Android/Compose 无关的部分，
 * 状态更新用快照状态（`value` / `active`），绘制层读取时只触发重绘、不触发整棵树重组。
 */
internal object LiquidDockConstants {
    /** 拖出左右边界时最多额外偏移的格数（橡皮筋上限） */
    const val OVERDRAG_TABS = 0.35f
    /** 果冻：速度拉伸 / 急刹压扁 / 速度归一 / 刹车归一 / 横纵比例 */
    const val JELLY_STRETCH = 0.22f
    const val JELLY_SQUASH = 0.16f
    const val JELLY_SPEED = 2.8f
    const val JELLY_BRAKE = 22.0f
    const val JELLY_ASPECT = 1.4f
    /** 透镜落回判定：lift 已升起且 lens 离目标够近 */
    const val LIFT_SNAP = 0.96f
    const val LIFT_RELEASE = 0.04f
    /** 拖到边缘外时底栏横向拉伸的幅度 */
    const val PULL_STRETCH = 0.50f
    /** 透镜内选中项内容的放大系数 */
    const val LENS_CONTENT_SCALE = 0.035f
    /** 松手速度折算成格数的系数（vx / cellWidth * 0.10） */
    const val VELOCITY_LEAD = 0.10f

    // 弹簧参数：刚度、阻尼比（与 youwu 调校值一致）
    const val LENS_STIFFNESS = 250f
    const val LENS_RATIO = 0.85f
    const val LENS_DRAG_STIFFNESS = 1024f
    const val LENS_DRAG_RATIO = 0.90f
    const val LIFT_UP_STIFFNESS = 260f
    const val LIFT_UP_RATIO = 0.96f
    const val LIFT_SETTLE_STIFFNESS = 240f
    const val LIFT_SETTLE_RATIO = 0.96f
    const val SWELL_UP_STIFFNESS = 311f
    const val SWELL_UP_RATIO = 0.72f
    const val SWELL_SETTLE_STIFFNESS = 311f
    const val SWELL_SETTLE_RATIO = 0.593f
    const val STRETCH_ACTIVE_STIFFNESS = 680f
    const val STRETCH_ACTIVE_RATIO = 0.85f
    const val STRETCH_SETTLE_STIFFNESS = 311f
    const val STRETCH_SETTLE_RATIO = 0.55f
    const val JELLY_STIFFNESS = 105f
    const val JELLY_RATIO = 0.38f
}

/** 平滑限幅的 tanh，避免极端速度把形变量推到失真 */
internal fun saturateTanh(v: Float): Float =
    1f - 2f / (exp(2f * v.coerceIn(-12f, 12f)) + 1f)

/**
 * 橡皮筋阻尼：越界越远，阻力越大，最终不会超过 [limit]。
 * 正负方向对称。
 */
internal fun rubberBand(overshoot: Float, limit: Float): Float {
    if (limit <= 0f || overshoot == 0f) return 0f
    val pull = 1f - 1f / (abs(overshoot) * 0.55f / limit + 1f)
    return limit * pull * overshoot.sign
}

/**
 * 手指横坐标 → 以「格」为单位的连续位置（第 0 格中心 = 0）。
 * RTL 下镜像。
 */
internal fun rawPosFromX(
    xPx: Float,
    padPx: Float,
    innerWidthPx: Float,
    cellWidthPx: Float,
    ltr: Boolean,
): Float {
    val local = xPx - padPx
    val logical = if (ltr) local else innerWidthPx - local
    return logical / cellWidthPx.coerceAtLeast(1f) - 0.5f
}

/** 把连续位置夹在 `[0, count-1]`，越界部分用 [rubberBand] 阻尼 */
internal fun clampedPosFromX(
    rawPos: Float,
    count: Int,
    limit: Float = LiquidDockConstants.OVERDRAG_TABS,
): Float {
    val last = (count - 1).coerceAtLeast(0).toFloat()
    return when {
        rawPos < 0f -> rubberBand(rawPos, limit)
        rawPos > last -> last + rubberBand(rawPos - last, limit)
        else -> rawPos
    }
}

/** 连续位置 → 最近格索引（四舍五入并夹在合法范围） */
internal fun indexFromPos(pos: Float, count: Int): Int {
    if (count <= 0) return 0
    return pos.roundToInt().coerceIn(0, count - 1)
}

/**
 * 松手时决定最终落点：
 * - 基础是当前透镜目标位置；
 * - 快速滑动时按水平速度加一个前导量（最多越过当前悬停格一格），
 *   避免「手已经划到下一格但速度没来得及等透镜跟过去」；
 * - 最终夹在 `currentIdx ± 1` 与 `0..count-1` 内。
 */
internal fun commitIndexOnRelease(
    targetPos: Float,
    velocityPxPerSec: Float,
    cellWidthPx: Float,
    currentIdx: Int,
    count: Int,
    ltr: Boolean,
): Int {
    if (count <= 0) return 0
    val lead = (velocityPxPerSec / cellWidthPx.coerceAtLeast(1f)) *
        LiquidDockConstants.VELOCITY_LEAD * (if (ltr) 1f else -1f)
    return (targetPos + lead).roundToInt()
        .coerceIn(currentIdx - 1, currentIdx + 1)
        .coerceIn(0, count - 1)
}

/**
 * 果冻形变目标：被弹簧速度拉伸、被反向加速度（急刹）压扁。
 * 正值横向拉长、纵向压扁；负值相反。
 */
internal fun jellyTarget(velocity: Float, acceleration: Float): Float {
    val braking = max(0f, -acceleration * velocity.sign)
    return LiquidDockConstants.JELLY_STRETCH * saturateTanh(abs(velocity) / LiquidDockConstants.JELLY_SPEED) -
        LiquidDockConstants.JELLY_SQUASH * saturateTanh(braking / LiquidDockConstants.JELLY_BRAKE)
}

/**
 * 单轴阻尼弹簧（半隐式积分 + 子步进）。
 *
 * `value` 与 `active` 是快照状态：绘制层的 `offset{}` / `graphicsLayer{}` / `drawWithContent`
 * 读它们时只会失效绘制，不会重组整棵组件树；`snapshotFlow` 靠 `active` 决定循环何时停，
 * 静止后不再有每帧回调。
 */
internal class DockSpring1D(initial: Float, private val rest: Float = 1e-3f) {
    var value by mutableFloatStateOf(initial)
    var active by mutableStateOf(false)

    var velocity: Float = 0f
        private set
    var target: Float = initial
        private set
    var stiffness: Float = 380f
        private set
    var dampingRatio: Float = 0.85f
        private set

    /** 当前加速度（给果冻形变判断「急刹」用） */
    val acceleration: Float
        get() {
            if (!active) return 0f
            val c = 2f * dampingRatio * sqrt(stiffness)
            return stiffness * (target - value) - c * velocity
        }

    fun springTo(newTarget: Float, newStiffness: Float, newRatio: Float) {
        if (target == newTarget && stiffness == newStiffness && dampingRatio == newRatio &&
            (active || (abs(value - newTarget) <= rest && abs(velocity) <= rest))
        ) {
            return
        }
        target = newTarget
        stiffness = newStiffness
        dampingRatio = newRatio
        active = true
    }

    fun step(dtSec: Float) {
        if (!active) return
        val dt = dtSec.coerceIn(0.0005f, 0.05f)
        val subSteps = (dt / 0.002f).toInt().coerceIn(1, 25)
        val h = dt / subSteps
        val k = stiffness
        val c = 2f * dampingRatio * sqrt(k)
        val velRest = rest * sqrt(k)
        var x = value
        var v = velocity
        repeat(subSteps) {
            val a = k * (target - x) - c * v
            v += a * h
            x += v * h
        }
        if (abs(x - target) <= rest && abs(v) <= velRest) {
            value = target
            velocity = 0f
            active = false
        } else {
            value = x
            velocity = v
        }
    }

    /** 直接跳到终态并停止（动效关闭 / 外部选中项变化时用） */
    fun snapTo(newValue: Float) {
        value = newValue
        velocity = 0f
        target = newValue
        active = false
    }
}
