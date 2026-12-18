package com.palmzzu.app.ui.liushui

import com.palmzzu.app.ui.components.AuiBottomSheet
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.palmzzu.app.domain.LiuShuiRules
import com.palmzzu.app.domain.LiuShuiTxn
import com.palmzzu.app.domain.SpendingCategory
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 单笔详情：查看账单原始字段，并编辑「来源 / 用途备注 / 分类」。
 *
 * 只有这三项允许用户改——金额、单号、状态永远以账单为准，
 * 否则「核对账单」这件事就失去意义了。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LiuShuiDetailSheet(
    txn: LiuShuiTxn,
    onDismiss: () -> Unit,
    onSave: (source: String, note: String, manualCategory: String?) -> Unit,
    onDelete: () -> Unit,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
) {
    val autoCategory = LiuShuiRules.autoCategory(txn.counterpart, txn.goods, txn.type, txn.note)
    var source by remember(txn.id) { mutableStateOf(txn.userSource) }
    var note by remember(txn.id) { mutableStateOf(txn.note) }
    var manual by remember(txn.id) { mutableStateOf(LiuShuiRules.parseManual(txn.manualCategory)) }
    var confirmingDelete by remember(txn.id) { mutableStateOf(false) }
    var closing by remember(txn.id) { mutableStateOf(false) }

    AuiBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) { _ ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
        ) {
            Text(
                txn.counterpart.ifBlank { txn.type.ifBlank { "未知交易" } },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                (if (txn.direction < 0) "支出" else if (txn.direction > 0) "收入" else "不计收支") +
                    "  ¥" + formatMoney(txn.amountCents) +
                    if (txn.refundCents > 0) "（已退 ¥" + formatMoney(txn.refundCents) + "）" else "",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                color = if (txn.direction < 0) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(12.dp))

            DetailLine("时间", instantText(txn.ts))
            DetailLine("渠道", channelLabel(txn.source))
            DetailLine("商品", txn.goods.ifBlank { "—" })
            DetailLine("类型", txn.type.ifBlank { "—" })
            DetailLine("状态", txn.status.ifBlank { "—" })
            DetailLine("单号", txn.id)
            if (!txn.counted) {
                Spacer(Modifier.height(4.dp))
                Text(
                    "这笔没计入汇总（状态不是「交易成功」或不参与收支）。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(16.dp))
            HorizontalDivider()
            Spacer(Modifier.height(16.dp))

            OutlinedTextField(
                value = source,
                onValueChange = { source = it },
                label = { Text("来源") },
                placeholder = { Text("如：生活费、兼职工资、报销") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text("用途备注") },
                placeholder = { Text("如：周三午饭、宿舍日用品") },
                minLines = 2,
                maxLines = 4,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Text,
                    imeAction = ImeAction.Done,
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(16.dp))
            Text("分类", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(4.dp))
            Text(
                "自动识别为「${autoCategory.label}」；手动选的分类优先于自动规则，并计入统计。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))

            CategoryRow(
                title = "自动（${autoCategory.label}）",
                selected = manual == null,
                onClick = { manual = null },
            )
            Spacer(Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SpendingCategory.entries.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { category ->
                            CategoryChip(
                                category = category,
                                selected = manual == category,
                                onClick = { manual = category },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }

            Spacer(Modifier.height(20.dp))
            Button(
                onClick = {
                    if (!closing) {
                        closing = true
                        onSave(source, note, manual?.name)
                    }
                },
                enabled = !closing,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
            ) { Text("保存") }

            Spacer(Modifier.height(8.dp))
            TextButton(
                onClick = { confirmingDelete = true },
                enabled = !closing,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("删除这笔流水", color = MaterialTheme.colorScheme.error)
            }
        }
    }

    if (confirmingDelete) {
        AlertDialog(
            onDismissRequest = { confirmingDelete = false },
            title = { Text("删除这笔流水？") },
            text = { Text("删除后无法恢复，汇总、额度与回顾会立刻按删除后的数据重算。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (!closing) {
                            closing = true
                            confirmingDelete = false
                            onDelete()
                        }
                    },
                    enabled = !closing,
                ) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmingDelete = false }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun CategoryRow(title: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(title, style = MaterialTheme.typography.bodySmall) },
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun CategoryChip(
    category: SpendingCategory,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Text(
                category.label,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 2.dp),
            )
        },
        modifier = modifier,
    )
}

@Composable
private fun DetailLine(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(width = 56.dp, height = 20.dp),
        )
        Text(value, style = MaterialTheme.typography.bodySmall)
    }
}

private fun instantText(ts: Long): String =
    if (ts <= 0) "—"
    else Instant.ofEpochMilli(ts).atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
