package com.palmzzu.app.ui.liushui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.palmzzu.app.domain.LiuShuiRules
import com.palmzzu.app.domain.ManualTxnDraft
import com.palmzzu.app.domain.ManualTxnRules
import com.palmzzu.app.domain.SpendingCategory
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * 「记一笔」底部表单。
 *
 * 六个字段就是用户要求的全部：流水类型（扣款/收款）、金额、对方商户、来源、分类、交易时间。
 * - 金额用文本输入再按 [ManualTxnRules.parseAmountCents] 解析，不依赖 IME 的小数键盘差异；
 * - 分类只对扣款显示，且允许留空（留空 = 按对方/来源走自动规则）；
 * - 交易时间默认「现在」，点时间行先选日期、再选时分；
 * - 保存按钮在金额非法时禁用，错误文案展示在按钮上方。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LiuShuiAddSheet(
    error: String?,
    onDismiss: () -> Unit,
    onSave: (ManualTxnDraft) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val zone = remember { ZoneId.systemDefault() }

    var direction by remember { mutableStateOf(-1) }
    var amountText by remember { mutableStateOf("") }
    var counterpart by remember { mutableStateOf("") }
    var source by remember { mutableStateOf("") }
    var category by remember { mutableStateOf<SpendingCategory?>(null) }
    var timestamp by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var localError by remember { mutableStateOf<String?>(null) }

    val amountCents = ManualTxnRules.parseAmountCents(amountText)
    val autoCategory = LiuShuiRules.autoCategory(counterpart, "", "手动记账")

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
        ) {
            Text(
                "记一笔",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                "手动记的流水和导入的账单一起参与汇总、额度与回顾。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(16.dp))
            Text("流水类型", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(6.dp))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf(-1 to "扣款", 1 to "收款").forEachIndexed { index, (value, label) ->
                    SegmentedButton(
                        selected = direction == value,
                        onClick = { direction = value },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = 2),
                    ) { Text(label) }
                }
            }

            Spacer(Modifier.height(16.dp))
            OutlinedTextField(
                value = amountText,
                onValueChange = { raw ->
                    amountText = raw.filter { it.isDigit() || it == '.' }.take(11)
                    localError = null
                },
                label = { Text("金额") },
                prefix = { Text("¥") },
                singleLine = true,
                isError = amountText.isNotBlank() && amountCents == null,
                supportingText = {
                    Text(
                        if (amountText.isNotBlank() && amountCents == null) "填 12 或 12.34 这样，必须大于 0"
                        else "最多两位小数",
                    )
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = counterpart,
                onValueChange = { counterpart = it },
                label = { Text("对方商户") },
                placeholder = { Text("如 淘宝 / 郑州大学食堂") },
                singleLine = true,
                supportingText = { Text("留空会显示「${ManualTxnRules.DEFAULT_COUNTERPART}」") },
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = source,
                onValueChange = { source = it },
                label = { Text("来源") },
                placeholder = { Text("如 生活费 / 工资 / 微信零钱") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            if (direction < 0) {
                Spacer(Modifier.height(16.dp))
                Text("分类", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(4.dp))
                Text(
                    "不选就按自动规则归到「${autoCategory.label}」；选了以你选的为准。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                CategoryPicker(
                    selected = category,
                    onSelect = { category = it },
                )
            }

            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("交易时间", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                TextButton(onClick = { showDatePicker = true }) {
                    Text(instantText(timestamp, zone))
                }
            }

            localError?.let {
                Spacer(Modifier.height(4.dp))
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            error?.let {
                Spacer(Modifier.height(4.dp))
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }

            Spacer(Modifier.height(16.dp))
            Button(
                onClick = {
                    val cents = amountCents
                    if (cents == null) {
                        localError = "金额填 12 或 12.34 这样，必须大于 0"
                    } else {
                        val draft = ManualTxnDraft(
                            direction = direction,
                            amountCents = cents,
                            source = source,
                            counterpart = counterpart,
                            category = if (direction < 0) category else null,
                            ts = timestamp,
                        )
                        val problem = ManualTxnRules.validate(draft)
                        if (problem != null) {
                            localError = problem
                        } else {
                            localError = null
                            onSave(draft)
                        }
                    }
                },
                enabled = amountCents != null,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
            ) { Text("保存") }
        }
    }

    if (showDatePicker) {
        val dateState = rememberDatePickerState(initialSelectedDateMillis = timestamp)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        dateState.selectedDateMillis?.let { pickedMillis ->
                            val pickedDate = Instant.ofEpochMilli(pickedMillis)
                                .atZone(ZoneOffset.UTC).toLocalDate()
                            val oldTime = Instant.ofEpochMilli(timestamp).atZone(zone).toLocalTime()
                            timestamp = LocalDateTime.of(pickedDate, oldTime)
                                .atZone(zone).toInstant().toEpochMilli()
                        }
                        showDatePicker = false
                        showTimePicker = true
                    },
                ) { Text("下一步") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("取消") }
            },
        ) {
            DatePicker(state = dateState)
        }
    }

    if (showTimePicker) {
        val zoned = Instant.ofEpochMilli(timestamp).atZone(zone)
        val timeState = rememberTimePickerState(
            initialHour = zoned.hour,
            initialMinute = zoned.minute,
            is24Hour = true,
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text("选择交易时间") },
            text = { TimePicker(state = timeState) },
            confirmButton = {
                TextButton(
                    onClick = {
                        val date = Instant.ofEpochMilli(timestamp).atZone(zone).toLocalDate()
                        timestamp = LocalDateTime.of(date, LocalTime.of(timeState.hour, timeState.minute))
                            .atZone(zone).toInstant().toEpochMilli()
                        showTimePicker = false
                    },
                ) { Text("确定") }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun CategoryPicker(
    selected: SpendingCategory?,
    onSelect: (SpendingCategory) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SpendingCategory.entries.take(2).forEach { category ->
            AddCategoryChip(
                category = category,
                selected = selected == category,
                onClick = { onSelect(category) },
                modifier = Modifier.weight(1f),
            )
        }
    }
    Spacer(Modifier.height(6.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SpendingCategory.entries.drop(2).forEach { category ->
            AddCategoryChip(
                category = category,
                selected = selected == category,
                onClick = { onSelect(category) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun AddCategoryChip(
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

private fun instantText(ts: Long, zone: ZoneId): String =
    Instant.ofEpochMilli(ts).atZone(zone).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
