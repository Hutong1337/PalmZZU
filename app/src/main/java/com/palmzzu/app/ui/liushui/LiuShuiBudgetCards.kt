package com.palmzzu.app.ui.liushui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ArrowDropUp
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import com.palmzzu.app.domain.BudgetLimits
import com.palmzzu.app.domain.BudgetPeriod
import com.palmzzu.app.domain.BudgetStatus
import com.palmzzu.app.domain.BudgetVerdict
import com.palmzzu.app.domain.PeriodReview
import com.palmzzu.app.ui.components.AuiGlassPanel
import com.palmzzu.app.ui.components.AuiType
import com.palmzzu.app.ui.components.GlassCard
import com.palmzzu.app.ui.components.numberStyle
import com.palmzzu.app.ui.theme.AuiSize
import kotlin.math.roundToLong

/**
 * 「消费额度」卡：今日 / 本周 / 本月三条，超出额度转红并给一句差额。
 *
 * 额度存在偏好里，单位是元，但内部一律用分算——显示与输入都在这里做一次换算。
 */
@Composable
internal fun BudgetLimitsCard(
    limits: BudgetLimits,
    statuses: List<BudgetStatus>,
    onEdit: () -> Unit,
) {
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("消费额度", style = AuiType.CardTitle, modifier = Modifier.weight(1f))
                IconButton(onClick = onEdit, modifier = Modifier.size(AuiSize.Touch)) {
                    Icon(
                        Icons.Filled.Edit,
                        contentDescription = "设置消费额度",
                        modifier = Modifier.size(AuiSize.IconAction),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            if (!limits.hasAny) {
                Text(
                    "还没有设置额度。设了之后，今日/本周/本月的支出一旦超线就会变红提醒。",
                    style = AuiType.Body,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                statuses.forEach { status ->
                    BudgetStatusRow(status)
                }
            }
        }
    }
}

@Composable
private fun BudgetStatusRow(status: BudgetStatus) {
    val exceeded = status.exceeded
    val color = if (exceeded) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    val fraction = if (status.limitCents > 0) {
        (status.spentCents.toFloat() / status.limitCents).coerceIn(0f, 1f)
    } else {
        0f
    }
    Column(Modifier.padding(vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                status.period.label,
                style = AuiType.Meta,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Text(
                "¥" + formatMoney(status.spentCents) + " / ¥" + formatMoney(status.limitCents),
                style = numberStyle(AuiType.RowTitle),
                color = color,
            )
        }
        Spacer(Modifier.height(5.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(fraction)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(
                        if (exceeded) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                    ),
            )
        }
        if (exceeded) {
            Text(
                "已超出 ¥" + formatMoney(status.spentCents - status.limitCents) + "，注意控制支出",
                style = AuiType.Meta,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

/** 额度设置对话框；0 表示关闭该周期的提醒。 */
@Composable
internal fun BudgetLimitsDialog(
    limits: BudgetLimits,
    onDismiss: () -> Unit,
    onSave: (Long, Long, Long) -> Unit,
) {
    var dayText by remember { mutableStateOf(yuanText(limits.dailyCents)) }
    var weekText by remember { mutableStateOf(yuanText(limits.weeklyCents)) }
    var monthText by remember { mutableStateOf(yuanText(limits.monthlyCents)) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("消费额度") },
        text = {
            Column {
                Text(
                    "按元填写，留空或填 0 表示不提醒该周期。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                LimitField("每日上限", dayText) { dayText = it }
                Spacer(Modifier.height(8.dp))
                LimitField("每周上限", weekText) { weekText = it }
                Spacer(Modifier.height(8.dp))
                LimitField("每月上限", monthText) { monthText = it }
                if (error != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(error!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val day = parseYuan(dayText)
                val week = parseYuan(weekText)
                val month = parseYuan(monthText)
                if (day < 0 || week < 0 || month < 0) {
                    error = "金额要填正数，或者留空表示不提醒"
                } else {
                    onSave(day, week, month)
                }
            }) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun LimitField(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
        modifier = Modifier.fillMaxWidth(),
    )
}

private fun yuanText(cents: Long): String =
    if (cents <= 0) "" else String.format(java.util.Locale.CHINA, "%.2f", cents / 100.0).trimEnd('0').trimEnd('.')

/** "12.5" → 1250 分；空串 → 0（=关闭）；非法 → -1。 */
private fun parseYuan(text: String): Long {
    val raw = text.trim()
    if (raw.isEmpty()) return 0
    val v = raw.replace("¥", "").replace(",", "").toDoubleOrNull() ?: return -1
    // "NaN" 能过 toDoubleOrNull，但范围判断对它都为 false，roundToLong 会直接抛异常崩主线程
    if (!v.isFinite() || v < 0 || v > 10_000_000) return -1
    return (v * 100).roundToLong()
}

/**
 * 「超支提醒」分区：可收起 / 展开。
 *
 * 为什么给一个折叠：上周 + 上月两个超支卡各五六行，首屏会把导入、明细全挤下去；
 * 只想知道"有没有超"的人收起来就够了。收起态仍留一行摘要（各周期金额），
 * 信息不丢，只是不占版面。
 *
 * 三角用 Material 的 ArrowDropUp / ArrowDropDown（实心小三角），点标题整行都能切换。
 */
@Composable
internal fun OverspendSection(
    reviews: List<PeriodReview>,
    collapsed: Boolean,
    onToggle: () -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onToggle)
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "超支提醒",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.weight(1f),
            )
            Text(
                "${reviews.size} 条",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Icon(
                imageVector = if (collapsed) Icons.Filled.ArrowDropDown else Icons.Filled.ArrowDropUp,
                contentDescription = if (collapsed) "展开超支提醒" else "收起超支提醒",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (collapsed) {
            Text(
                text = "已收起 · " + reviews.joinToString(" · ") {
                    "${it.title} ¥${formatMoney(it.totalCents)}"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            reviews.forEach { review ->
                Spacer(Modifier.height(12.dp))
                PeriodReviewCard(review)
            }
        }
    }
}

/**
 * 已结束周期的回顾卡（上周 / 上月）：结论 + 一句话总结 + 建议。
 *
 * 「节俭 / 正常 / 超支」用三套容器色，深色模式下会自动换成对应的深色容器，
 * 不写死颜色，保证和「外观」设置里的强调色、明暗、对比度一起走。
 */
private val AMOUNT_REGEX = Regex("¥[\\d,]+(?:\\.[\\d]+)?")

private fun highlightAmounts(text: String, color: androidx.compose.ui.graphics.Color) =
    buildAnnotatedString {
        var last = 0
        AMOUNT_REGEX.findAll(text).forEach { m ->
            append(text.substring(last, m.range.first))
            withStyle(SpanStyle(color = color, fontWeight = FontWeight.Bold)) {
                append(m.value)
            }
            last = m.range.last + 1
        }
        append(text.substring(last))
    }

@Composable
internal fun PeriodReviewCard(review: PeriodReview) {
    val verdictColor = when (review.verdict) {
        BudgetVerdict.FRUGAL -> MaterialTheme.colorScheme.secondary
        BudgetVerdict.NORMAL -> MaterialTheme.colorScheme.onSurfaceVariant
        BudgetVerdict.OVERSPENT -> MaterialTheme.colorScheme.error
    }
    AuiGlassPanel(
        modifier = Modifier.fillMaxWidth(),
        container = if (review.verdict == BudgetVerdict.OVERSPENT) {
            MaterialTheme.colorScheme.errorContainer
        } else {
            null
        },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                review.title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Text(
                review.verdict.label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = verdictColor,
            )
        }
        Text(
            "${review.start} ~ ${review.endInclusive} · ${review.count} 笔",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = if (review.verdict == BudgetVerdict.OVERSPENT) {
                highlightAmounts(review.summary, MaterialTheme.colorScheme.error)
            } else {
                AnnotatedString(review.summary)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        review.suggestions.forEach { line ->
            Spacer(Modifier.height(6.dp))
            Text(
                "· $line",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
