package com.palmzzu.app.ui.homework

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/** 框选会话：整屏截图由 [ChoiceCropOverlay] 离开 Composition 时负责回收。 */
internal data class ChoiceCropSession(
    val bitmap: Bitmap,
    val initialRect: NormalizedCropRect,
    val sourceUrl: String? = null,
    val autoFramed: Boolean = false,
    /** true 表示这次框选服务于「搜题」手动截取，确认后走搜题解析；false 为选择题。 */
    val forSearch: Boolean = false,
)

private enum class CropDragMode {
    Move,
    ResizeLeftTop,
    ResizeLeftBottom,
    ResizeRightTop,
    ResizeRightBottom,
    DrawNew,
}

/**
 * 选择题框选确认层：每次点击悬浮球都先展示整屏画面与建议选区（可能来自 DOM 自动定位），
 * 用户拖动/缩放或重新框出单道题后确认，只把框内区域交给 AI，避免一屏多题时默默答错题。
 */
@Composable
internal fun ChoiceCropOverlay(
    bitmap: Bitmap,
    initialRect: NormalizedCropRect,
    busy: Boolean,
    onCancel: () -> Unit,
    onConfirm: (NormalizedCropRect) -> Unit,
    autoFramed: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
    val rectState = remember(bitmap) { mutableStateOf(sanitizeCropRect(initialRect)) }
    // 由浮层持有截图生命周期：等 Composition 真正移除 Image 后再回收，避免还在一帧绘制时被回收。
    DisposableEffect(bitmap) {
        onDispose { if (!bitmap.isRecycled) bitmap.recycle() }
    }
    BackHandler { if (!busy) onCancel() }

    Box(
        modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag(HomeworkCheckTestTags.CHOICE_CROP_OVERLAY),
    ) {
        Image(
            bitmap = imageBitmap,
            contentDescription = "当前屏幕截图，拖框选择一道选择题",
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.fillMaxSize(),
        )

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(bitmap) {
                    var mode: CropDragMode? = null
                    var drawAnchor = Offset.Zero
                    var lastPosition = Offset.Zero
                    detectDragGestures(
                        onDragStart = { position ->
                            val rect = rectState.value
                            val width = size.width.toFloat().coerceAtLeast(1f)
                            val height = size.height.toFloat().coerceAtLeast(1f)
                            val radius = 34.dp.toPx()
                            fun near(nx: Float, ny: Float): Boolean {
                                return abs(position.x - nx * width) <= radius &&
                                    abs(position.y - ny * height) <= radius
                            }
                            val px = position.x / width
                            val py = position.y / height
                            mode = when {
                                near(rect.left, rect.top) -> CropDragMode.ResizeLeftTop
                                near(rect.right, rect.top) -> CropDragMode.ResizeRightTop
                                near(rect.left, rect.bottom) -> CropDragMode.ResizeLeftBottom
                                near(rect.right, rect.bottom) -> CropDragMode.ResizeRightBottom
                                px in rect.left..rect.right && py in rect.top..rect.bottom -> CropDragMode.Move
                                else -> CropDragMode.DrawNew
                            }
                            if (mode == CropDragMode.DrawNew) {
                                drawAnchor = position
                                rectState.value = rectAround(drawAnchor, position, width, height)
                            }
                            lastPosition = position
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            val width = size.width.toFloat().coerceAtLeast(1f)
                            val height = size.height.toFloat().coerceAtLeast(1f)
                            val position = change.position
                            val current = rectState.value
                            when (mode) {
                                CropDragMode.Move -> {
                                    rectState.value = moveCropRect(
                                        current,
                                        (position.x - lastPosition.x) / width,
                                        (position.y - lastPosition.y) / height,
                                    )
                                }
                                CropDragMode.ResizeLeftTop -> {
                                    rectState.value = resizeCropRect(
                                        current,
                                        resizeLeft = true,
                                        resizeTop = true,
                                        x = (position.x / width).coerceIn(0f, 1f),
                                        y = (position.y / height).coerceIn(0f, 1f),
                                    )
                                }
                                CropDragMode.ResizeLeftBottom -> {
                                    rectState.value = resizeCropRect(
                                        current,
                                        resizeLeft = true,
                                        resizeTop = false,
                                        x = (position.x / width).coerceIn(0f, 1f),
                                        y = (position.y / height).coerceIn(0f, 1f),
                                    )
                                }
                                CropDragMode.ResizeRightTop -> {
                                    rectState.value = resizeCropRect(
                                        current,
                                        resizeLeft = false,
                                        resizeTop = true,
                                        x = (position.x / width).coerceIn(0f, 1f),
                                        y = (position.y / height).coerceIn(0f, 1f),
                                    )
                                }
                                CropDragMode.ResizeRightBottom -> {
                                    rectState.value = resizeCropRect(
                                        current,
                                        resizeLeft = false,
                                        resizeTop = false,
                                        x = (position.x / width).coerceIn(0f, 1f),
                                        y = (position.y / height).coerceIn(0f, 1f),
                                    )
                                }
                                CropDragMode.DrawNew -> {
                                    rectState.value = rectAround(drawAnchor, position, width, height)
                                }
                                null -> Unit
                            }
                            lastPosition = position
                        },
                        onDragEnd = { mode = null },
                        onDragCancel = { mode = null },
                    )
                },
        ) {
            val rect = rectState.value
            val left = rect.left * size.width
            val top = rect.top * size.height
            val right = rect.right * size.width
            val bottom = rect.bottom * size.height
            val scrim = Color.Black.copy(alpha = 0.58f)
            drawRect(scrim, topLeft = Offset(0f, 0f), size = Size(size.width, top.coerceAtLeast(0f)))
            drawRect(
                scrim,
                topLeft = Offset(0f, bottom),
                size = Size(size.width, (size.height - bottom).coerceAtLeast(0f)),
            )
            drawRect(
                scrim,
                topLeft = Offset(0f, top),
                size = Size(left.coerceAtLeast(0f), (bottom - top).coerceAtLeast(0f)),
            )
            drawRect(
                scrim,
                topLeft = Offset(right, top),
                size = Size((size.width - right).coerceAtLeast(0f), (bottom - top).coerceAtLeast(0f)),
            )
            drawRect(
                color = scheme.primary,
                topLeft = Offset(left, top),
                size = Size((right - left).coerceAtLeast(0f), (bottom - top).coerceAtLeast(0f)),
                style = Stroke(width = 2.dp.toPx()),
            )
            val corners = listOf(
                Offset(left, top),
                Offset(right, top),
                Offset(left, bottom),
                Offset(right, bottom),
            )
            val outer = 10.dp.toPx()
            val inner = 6.dp.toPx()
            corners.forEach { center ->
                drawCircle(Color.White, outer, center)
                drawCircle(scheme.primary, inner, center)
            }
        }

        Surface(
            color = scheme.surface.copy(alpha = 0.94f),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                // 说明放在底部操作卡里，避免顶部提示条挡住要核对的题干。
                Text(
                    text = if (autoFramed) "已自动框选，请核对题目" else "未自动定位，请框选一道题",
                    color = scheme.onSurface,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "拖框内移动 · 拖四角缩放 · 拖空白处重画",
                    color = scheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall,
                )
                Row(
                    modifier = Modifier.padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(
                        onClick = onCancel,
                        enabled = !busy,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag(HomeworkCheckTestTags.CHOICE_CROP_CANCEL),
                    ) {
                        Text("取消")
                    }
                    Button(
                        onClick = { onConfirm(rectState.value) },
                        enabled = !busy,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag(HomeworkCheckTestTags.CHOICE_CROP_CONFIRM),
                    ) {
                        Text(if (busy) "处理中…" else "解答")
                    }
                }
            }
        }
    }
}

internal fun sanitizeCropRect(rect: NormalizedCropRect): NormalizedCropRect {
    var left = minOf(rect.left, rect.right).coerceIn(0f, 1f)
    var right = maxOf(rect.left, rect.right).coerceIn(0f, 1f)
    var top = minOf(rect.top, rect.bottom).coerceIn(0f, 1f)
    var bottom = maxOf(rect.top, rect.bottom).coerceIn(0f, 1f)
    if (right - left < NormalizedCropRect.MIN_WIDTH) {
        right = (left + NormalizedCropRect.MIN_WIDTH).coerceAtMost(1f)
        left = (right - NormalizedCropRect.MIN_WIDTH).coerceAtLeast(0f)
    }
    if (bottom - top < NormalizedCropRect.MIN_HEIGHT) {
        bottom = (top + NormalizedCropRect.MIN_HEIGHT).coerceAtMost(1f)
        top = (bottom - NormalizedCropRect.MIN_HEIGHT).coerceAtLeast(0f)
    }
    return NormalizedCropRect(left, top, right, bottom)
}

internal fun moveCropRect(rect: NormalizedCropRect, dx: Float, dy: Float): NormalizedCropRect {
    val dxClamped = dx.coerceIn(-rect.left, 1f - rect.right)
    val dyClamped = dy.coerceIn(-rect.top, 1f - rect.bottom)
    return NormalizedCropRect(
        left = rect.left + dxClamped,
        top = rect.top + dyClamped,
        right = rect.right + dxClamped,
        bottom = rect.bottom + dyClamped,
    )
}

internal fun resizeCropRect(
    rect: NormalizedCropRect,
    resizeLeft: Boolean,
    resizeTop: Boolean,
    x: Float,
    y: Float,
): NormalizedCropRect {
    var left = rect.left
    var right = rect.right
    var top = rect.top
    var bottom = rect.bottom
    if (resizeLeft) {
        left = x.coerceIn(0f, right - NormalizedCropRect.MIN_WIDTH)
    } else {
        right = x.coerceIn(left + NormalizedCropRect.MIN_WIDTH, 1f)
    }
    if (resizeTop) {
        top = y.coerceIn(0f, bottom - NormalizedCropRect.MIN_HEIGHT)
    } else {
        bottom = y.coerceIn(top + NormalizedCropRect.MIN_HEIGHT, 1f)
    }
    return NormalizedCropRect(left, top, right, bottom)
}

private fun rectAround(anchor: Offset, current: Offset, width: Float, height: Float): NormalizedCropRect {
    val ax = (anchor.x / width).coerceIn(0f, 1f)
    val ay = (anchor.y / height).coerceIn(0f, 1f)
    val cx = (current.x / width).coerceIn(0f, 1f)
    val cy = (current.y / height).coerceIn(0f, 1f)
    return sanitizeCropRect(NormalizedCropRect(minOf(ax, cx), minOf(ay, cy), maxOf(ax, cx), maxOf(ay, cy)))
}