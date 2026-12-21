/*
 * Lucian UX/UI Prompt #255 · MIT License (c) 2026 Seokwoooo · https://lucianlabs.dev/uxui-prompt/#255
 *   —— 长按拾起卡片、抬起放大、其余行让位、松手落位的拖动排序动效。
 * Lucian UX/UI Prompt #358 · MIT License (c) 2026 Seokwoooo · https://lucianlabs.dev/uxui-prompt/#358
 *   —— 长按触觉反馈与按压状态；移动端改为在右侧把手上长按后直接拖动。
 */
package com.palmzzu.app.ui.todo

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.palmzzu.app.domain.todo.TodoTask

/**
 * 任务拖动状态：仅在 [TodoScreen] 的单页内存在，不落库。
 *
 * - 长按把手后记录原行位置、根坐标与所在分区；
 * - 手指拖动只更新 `pointerY`，由页面按当前行矩形计算落点；
 * - 同区分区拖动时，其他行按目标位置上下偏移让位；跨区时显示插入指示线。
 */
@Stable
internal class TodoDragState {
    var session by mutableIntStateOf(0)
        private set
    var task by mutableStateOf<TodoTask?>(null)
        private set
    var sourceSection by mutableStateOf<TodoRecentSection?>(null)
        private set
    var sourceIndex by mutableIntStateOf(-1)
        private set
    var originRect by mutableStateOf<Rect?>(null)
        private set
    var startPointerY by mutableFloatStateOf(0f)
        private set
    var pointerY by mutableFloatStateOf(0f)
        private set
    var targetSection by mutableStateOf<TodoRecentSection?>(null)
        private set
    var targetIndex by mutableIntStateOf(-1)
        private set
    var indicatorY by mutableFloatStateOf(0f)
        private set
    var overlayOrigin by mutableStateOf(Offset.Zero)
        private set

    /** taskId → 行在窗口根坐标系中的初始矩形（拖动期间冻结，不让位移污染落点计算）。 */
    val rowRects = mutableStateMapOf<String, Rect>()

    val draggingId: String? get() = task?.id
    val isDragging: Boolean get() = task != null

    fun start(
        task: TodoTask,
        section: TodoRecentSection,
        sectionIndex: Int,
        rect: Rect,
        pointerRootY: Float,
    ) {
        session++
        this.task = task
        sourceSection = section
        sourceIndex = sectionIndex
        originRect = rect
        startPointerY = pointerRootY
        pointerY = pointerRootY
        targetSection = section
        targetIndex = sectionIndex
        indicatorY = rect.top
    }

    fun moveBy(dy: Float) {
        pointerY += dy
    }

    fun updateTarget(
        nowTasks: List<TodoTask>,
        restTasks: List<TodoTask>,
        boundaryY: Float,
    ) {
        val dragged = task ?: return
        val toNow = pointerY <= boundaryY
        val base = if (toNow) nowTasks else restTasks
        val others = base.filterNot { it.id == dragged.id }
        val idx = others.count { item ->
            rowRects[item.id]?.let { rect -> pointerY > rect.center.y } == true
        }.coerceIn(0, others.size)
        targetSection = if (toNow) TodoRecentSection.TOP else TodoRecentSection.REST
        targetIndex = idx
        if (toNow != (sourceSection == TodoRecentSection.TOP)) {
            indicatorY = when {
                idx < others.size -> rowRects[others[idx].id]?.top ?: boundaryY
                others.isNotEmpty() -> rowRects[others.last().id]?.bottom ?: boundaryY
                else -> boundaryY
            }
        }
    }

    /** 同区分区内让位位移：向下拖时中间行上移，向上拖时中间行下移。 */
    fun shiftFor(section: TodoRecentSection?, index: Int, taskId: String): Float {
        if (!isDragging || taskId == draggingId) return 0f
        if (section == null || sourceSection != section || targetSection != section) return 0f
        val s = sourceIndex
        val t = targetIndex
        if (s < 0 || t < 0 || s == t) return 0f
        val height = originRect?.height ?: return 0f
        return when {
            s < t && index in (s + 1)..t -> -height
            s > t && index in t until s -> height
            else -> 0f
        }
    }

    fun updateOverlayOrigin(offset: Offset) {
        overlayOrigin = offset
    }

    fun clear() {
        task = null
        sourceSection = null
        sourceIndex = -1
        originRect = null
        startPointerY = 0f
        pointerY = 0f
        targetSection = null
        targetIndex = -1
        indicatorY = 0f
        session++
    }
}

@Composable
internal fun rememberTodoDragState(): TodoDragState = remember { TodoDragState() }

/**
 * 行内让位位移动画：同一次次拖动 session 内用 spring 滑到新偏移，
 * 松手/取消时切换 session 立刻回到 0，不拖泥带水。
 */
@Composable
internal fun rememberTodoDragShift(
    drag: TodoDragState?,
    section: TodoRecentSection?,
    index: Int,
    taskId: String,
): Float {
    val session = drag?.session ?: 0
    val target = if (drag != null && section != null && index >= 0) {
        drag.shiftFor(section, index, taskId)
    } else {
        0f
    }
    val offset = remember(session) { Animatable(0f) }
    LaunchedEffect(session, target) {
        if (offset.value != target) {
            offset.animateTo(
                targetValue = target,
                animationSpec = spring(
                    dampingRatio = 0.84f,
                    stiffness = 420f,
                    visibilityThreshold = 0.5f,
                ),
            )
        }
    }
    return offset.value
}

/** 右侧六点拖动把手：点按打开任务设置，长按开始拖动排序。 */
@Composable
internal fun TodoDragHandle(
    task: TodoTask,
    section: TodoRecentSection,
    sectionIndex: Int,
    drag: TodoDragState,
    onClick: () -> Unit,
    onDrop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val active = drag.draggingId == task.id
    Box(
        modifier = modifier
            .size(width = 44.dp, height = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .pointerInput(task.id, section, sectionIndex) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { offset ->
                        val rect = drag.rowRects[task.id]
                        if (rect != null) {
                            val pointerRootY = rect.center.y - 24.dp.toPx() + offset.y
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            drag.start(task, section, sectionIndex, rect, pointerRootY)
                        }
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        drag.moveBy(dragAmount.y)
                    },
                    onDragEnd = {
                        if (drag.draggingId == task.id) onDrop()
                    },
                    onDragCancel = {
                        if (drag.draggingId == task.id) drag.clear()
                    },
                )
            }
            .semantics {
                contentDescription = "长按拖动排序，点按打开任务设置"
            },
        contentAlignment = Alignment.Center,
    ) {
        TodoDragGrip(active = active)
    }
}

/** 六点握把；拖动时高亮主色。 */
@Composable
internal fun TodoDragGrip(
    active: Boolean,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val color = if (active) scheme.primary else scheme.onSurfaceVariant.copy(alpha = 0.62f)
    Canvas(modifier = modifier.size(width = 18.dp, height = 28.dp)) {
        val radius = 1.5.dp.toPx()
        val gapX = 6.dp.toPx()
        val gapY = 7.dp.toPx()
        val startX = size.width / 2f - gapX / 2f
        val startY = size.height / 2f - gapY
        for (row in 0..2) {
            for (col in 0..1) {
                drawCircle(
                    color = color,
                    radius = radius,
                    center = Offset(startX + col * gapX, startY + row * gapY),
                )
            }
        }
    }
}
