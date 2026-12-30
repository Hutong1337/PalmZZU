package com.palmzzu.app.ui.campus

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.palmzzu.app.ui.components.AuiType
import androidx.compose.ui.unit.sp
import com.palmzzu.app.domain.Period
import com.palmzzu.app.domain.RoomRow

/** 表头：教室号列 + 各节次序号；序号上方按会话组标出上午/下午/晚上；当前时间的节次高亮 */
@Composable
internal fun UnitHeaderRow(periods: List<Period>, marks: List<UnitDivider?>, currentUnit: Int) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        if (periods.isNotEmpty()) {
            // ── 时段标签行：上午/下午/晚上按会话组居中，列数越多权重越大；
            // 组间垫实线分隔带同宽的空隙。组宽用纯 weight 对齐，与格子行相差的
            // 1-2dp 花在小标签的居中上，肉眼可忽略。
            Row(Modifier.fillMaxWidth()) {
                Spacer(Modifier.width(CODE_COL_WIDTH.dp))
                sessionGroups(periods, marks).forEachIndexed { index, (label, columns) ->
                    if (index > 0) Spacer(Modifier.width(UNIT_SESSION_GAP))
                    Text(
                        text = label,
                        // 行高压到字高（labelSmall 默认 16sp 行高）：表头收 ~3dp
                        style = MaterialTheme.typography.labelSmall.copy(lineHeight = 12.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(columns.toFloat()),
                    )
                }
            }
        }
        // ── 节次序号 + 开课时间：与占格行同构，当前节次胶囊高亮，一眼对应「现在」 ──
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.width(CODE_COL_WIDTH.dp)) {
                Text(
                    text = "教室",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "点行看明细",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, lineHeight = 10.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                )
            }
            periods.forEachIndexed { index, period ->
                marks.getOrNull(index)?.let { UnitDividerMark(height = 28.dp, kind = it) }
                val isNow = period.indexNo == currentUnit
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(5.dp))
                        .background(
                            if (isNow) MaterialTheme.colorScheme.primary else androidx.compose.ui.graphics.Color.Transparent,
                        )
                        .padding(vertical = 2.dp),
                ) {
                    Text(
                        text = "${period.indexNo}",
                        style = MaterialTheme.typography.labelSmall.copy(lineHeight = 13.sp),
                        color = if (isNow) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                        fontWeight = if (isNow) FontWeight.Bold else FontWeight.Medium,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                    )
                    Text(
                        text = period.startText.removePrefix("0"),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.sp, lineHeight = 9.sp),
                        color = if (isNow) {
                            MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.9f)
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

/**
 * 节次列分界处的一道竖线，两级强度（视觉口径沿用课表网格：
 * outlineVariant + Compose 没有内置虚线、drawBehind + dashPathEffect 自绘这同一套）：
 * - SESSION（上/下午/晚上）：更宽的缝 + 实线，重一点的笔画才像"换段落"；
 * - PAIR（两节连排）：窄缝 + 虚线，把"同一次课"的两节圈在一起。
 * dash 用 3/3 比课表的 4/4 密一点——20dp 高的短线密节距才读得出"虚线"而非两点。
 */
@Composable
internal fun UnitDividerMark(height: Dp, kind: UnitDivider) {
    val session = kind == UnitDivider.SESSION
    val lineColor = MaterialTheme.colorScheme.outlineVariant
        .copy(alpha = if (session) 0.75f else 0.45f)
    Box(
        Modifier
            .width(if (session) UNIT_SESSION_GAP else UNIT_PAIR_GAP)
            .height(height)
            .drawBehind {
                if (session) {
                    drawLine(lineColor, Offset(center.x, 0f), Offset(center.x, size.height), strokeWidth = 1.dp.toPx())
                } else {
                    drawLine(
                        lineColor,
                        Offset(center.x, 0f),
                        Offset(center.x, size.height),
                        strokeWidth = 0.7.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx())),
                    )
                }
            },
    )
}

@Composable
internal fun BuildingHeader(name: String, count: Int) {
    Text(
        text = "$name（$count 间）",
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 12.dp, top = 12.dp, bottom = 4.dp),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun RoomRowView(
    room: RoomRow,
    unitMarks: List<UnitDivider?>,
    currentUnit: Int,
    onLongPress: () -> Unit,
    onClick: () -> Unit = {},
) {
    // 空闲=实心深绿+白字「空」，有课=浅灰底+灰字「课」，当前节次列紫框。
    // 性能：整行格子（底色、描边、分隔线、文字）全部在一块 Canvas 上绘制，替代原来
    // 每行 12 组「Box + Text + 分割线」共 40+ 个 Compose 节点，显著降低进页首帧组合与测量耗时。
    val occupiedBg = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
    val occupiedFg = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
    val freeBg = Color(0xFF237A43)
    val freeFg = Color.White
    val currentBorder = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
    val sessionLine = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f)
    val pairLine = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    val cells = if (room.occupied.size >= unitMarks.size) {
        room.occupied
    } else {
        room.occupied + List(unitMarks.size - room.occupied.size) { false }
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = room.code,
            style = AuiType.Micro.copy(fontWeight = FontWeight.Medium),
            maxLines = 1,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .width(CODE_COL_WIDTH.dp)
                .clip(RoundedCornerShape(6.dp))
                .combinedClickable(onClick = onClick, onLongClick = onLongPress),
        )
        Spacer(
            Modifier
                .weight(1f)
                .height(32.dp)
                .drawBehind {
                    val count = cells.size
                    if (count == 0 || size.width <= 0f) return@drawBehind
                    val padPx = 1.dp.toPx()
                    val corner = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                    val borderPx = 1.5.dp.toPx()
                    val pairGapPx = UNIT_PAIR_GAP.toPx()
                    val sessionGapPx = UNIT_SESSION_GAP.toPx()
                    val gaps = FloatArray(count) { i ->
                        when (unitMarks.getOrNull(i)) {
                            UnitDivider.SESSION -> sessionGapPx
                            UnitDivider.PAIR -> pairGapPx
                            null -> 0f
                        }
                    }
                    val totalGap = gaps.sum()
                    val slotW = ((size.width - totalGap) / count).coerceAtLeast(1f)
                    val freeTextPx = 10.sp.toPx()
                    val occupiedTextPx = 9.sp.toPx()
                    val freePaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        color = freeFg.toArgb()
                        textSize = freeTextPx
                        typeface = android.graphics.Typeface.DEFAULT_BOLD
                        textAlign = android.graphics.Paint.Align.CENTER
                    }
                    val occupiedPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        color = occupiedFg.toArgb()
                        textSize = occupiedTextPx
                        typeface = android.graphics.Typeface.DEFAULT
                        textAlign = android.graphics.Paint.Align.CENTER
                    }
                    val sessionStroke = 1.dp.toPx()
                    val pairStroke = 0.7.dp.toPx()
                    val dashEffect = android.graphics.DashPathEffect(
                        floatArrayOf(3.dp.toPx(), 3.dp.toPx()),
                        0f,
                    )
                    val linePaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
                    val canvas = drawContext.canvas.nativeCanvas
                    var x = 0f
                    cells.forEachIndexed { index, occupied ->
                        val gapW = gaps[index]
                        if (gapW > 0f) {
                            val kind = unitMarks.getOrNull(index)
                            val cx = x + gapW / 2f
                            linePaint.pathEffect = if (kind == UnitDivider.PAIR) dashEffect else null
                            linePaint.strokeWidth = if (kind == UnitDivider.SESSION) sessionStroke else pairStroke
                            linePaint.color = (if (kind == UnitDivider.SESSION) sessionLine else pairLine).toArgb()
                            canvas.drawLine(cx, 0f, cx, size.height, linePaint)
                        }
                        val innerLeft = x + gapW + padPx
                        val innerW = (slotW - 2 * padPx).coerceAtLeast(1f)
                        val centerX = innerLeft + innerW / 2f
                        drawRoundRect(
                            color = if (occupied) occupiedBg else freeBg,
                            topLeft = Offset(innerLeft, 0f),
                            size = Size(innerW, size.height),
                            cornerRadius = corner,
                        )
                        if (index == currentUnit - 1) {
                            val inset = borderPx / 2f
                            drawRoundRect(
                                color = currentBorder,
                                topLeft = Offset(innerLeft + inset, inset),
                                size = Size(innerW - 2 * inset, size.height - 2 * inset),
                                cornerRadius = CornerRadius(corner.x - inset, corner.y - inset),
                                style = Stroke(width = borderPx),
                            )
                        }
                        val p = if (occupied) occupiedPaint else freePaint
                        val baseline = size.height / 2f - (p.ascent() + p.descent()) / 2f
                        canvas.drawText(if (occupied) "课" else "空", centerX, baseline, p)
                        x += gapW + slotW
                    }
                },
        )
    }
}

@Composable
internal fun LoadingRow() {
    Row(
        Modifier.fillMaxWidth().padding(16.dp),
        horizontalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
    }
}
