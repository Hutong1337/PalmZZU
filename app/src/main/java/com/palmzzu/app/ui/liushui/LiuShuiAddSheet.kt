package com.palmzzu.app.ui.liushui

import com.palmzzu.app.ui.components.AuiBottomSheet
import com.palmzzu.app.ui.components.rememberTapHaptic
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SheetState
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
) {
    val zone = remember { ZoneId.systemDefault() }
    val tapHaptic = rememberTapHaptic()

    var direction by remember { mutableStateOf(-1) }
    var amountText by remember { mutableStateOf("") }
    var counterpart by remember { mutableStateOf("") }
    var source by remember { mutableStateOf("") }
    var category by remember { mutableStateOf<SpendingCategory?>(null) }
    // 时间三件套：默认取「打开表单这一刻」，用户改过任何一项才按改动后的值保存
    val nowMs = remember { System.currentTimeMillis() }
    val nowLocal = remember(nowMs) { Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDateTime() }
    var selectedDate by remember { mutableStateOf(nowLocal.toLocalDate()) }
    var hourText by remember { mutableStateOf("%02d".format(nowLocal.hour)) }
    var minuteText by remember { mutableStateOf("%02d".format(nowLocal.minute)) }
    var timeEdited by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }
    var localError by remember { mutableStateOf<String?>(null) }
    var submitting by remember { mutableStateOf(false) }
    // 写入失败时父级会回传 error：恢复按钮可点，让用户修正后重试
    LaunchedEffect(error) { if (error != null) submitting = false }

    val amountCents = ManualTxnRules.parseAmountCents(amountText)
    val autoCategory = LiuShuiRules.autoCategory(counterpart, "", "手动记账")
    val clock = ManualTxnRules.parseClock(hourText, minuteText)
    val previewText = clock?.let {
        "%d 月 %d 日 %02d:%02d".format(selectedDate.monthValue, selectedDate.dayOfMonth, it.hour, it.minute)
    } ?: "—"

    AuiBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) { _ ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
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
            Text("交易时间", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(6.dp))
            Surface(
                onClick = { showDatePicker = true; localError = null },
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        selectedDate.format(DateTimeFormatter.ofPattern("yyyy 年 M 月 d 日 EEEE")),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "选日期",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = hourText,
                    onValueChange = { raw ->
                        hourText = raw.filter { it.isDigit() }.take(2)
                        timeEdited = true
                        localError = null
                    },
                    label = { Text("时") },
                    placeholder = { Text("00") },
                    singleLine = true,
                    isError = clock == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.width(96.dp),
                )
                Text(":", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 6.dp))
                OutlinedTextField(
                    value = minuteText,
                    onValueChange = { raw ->
                        minuteText = raw.filter { it.isDigit() }.take(2)
                        timeEdited = true
                        localError = null
                    },
                    label = { Text("分") },
                    placeholder = { Text("00") },
                    singleLine = true,
                    isError = clock == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.width(96.dp),
                )
                Spacer(Modifier.weight(1f))
                Text(
                    // 只给一句当前组合后的结果，用户能立刻看出自己改成了几点
                    text = previewText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when {
                        clock == null -> "时填 0-23、分填 0-59，例如 09:05。"
                        timeEdited -> "这笔流水会记在你选的时间上，汇总与额度按它归入当天。"
                        else -> "默认是现在；可以改日期，也可以直接填时分。"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (clock == null) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                if (timeEdited) {
                    TextButton(
                        onClick = {
                            val back = Instant.ofEpochMilli(System.currentTimeMillis()).atZone(zone)
                            selectedDate = back.toLocalDate()
                            hourText = "%02d".format(back.hour)
                            minuteText = "%02d".format(back.minute)
                            timeEdited = false
                            localError = null
                        },
                    ) { Text("改回现在") }
                }
            }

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
                    val pickedClock = clock
                    if (cents == null) {
                        localError = "金额填 12 或 12.34 这样，必须大于 0"
                    } else if (pickedClock == null) {
                        localError = "时填 0-23、分填 0-59，例如 09:05"
                    } else {
                        val draft = ManualTxnDraft(
                            direction = direction,
                            amountCents = cents,
                            source = source,
                            counterpart = counterpart,
                            category = if (direction < 0) category else null,
                            // 没动过时间就取「点保存这一刻」，保持原来的默认行为
                            ts = if (timeEdited) {
                                LocalDateTime.of(selectedDate, pickedClock)
                                    .atZone(zone).toInstant().toEpochMilli()
                            } else {
                                System.currentTimeMillis()
                            },
                        )
                        val problem = ManualTxnRules.validate(draft)
                        if (problem != null) {
                            localError = problem
                        } else {
                            localError = null
                            submitting = true
                            tapHaptic()
                            onSave(draft)
                        }
                    }
                },
                enabled = amountCents != null && clock != null && !submitting,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
            ) { Text("保存") }
        }
    }

    if (showDatePicker) {
        val dateState = rememberDatePickerState(
            initialSelectedDateMillis = selectedDate.atStartOfDay(zone).toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        dateState.selectedDateMillis?.let { pickedMillis ->
                            // 选择器给的是 UTC 零点，按 UTC 取日期才不会被时区推前一天
                            selectedDate = Instant.ofEpochMilli(pickedMillis)
                                .atZone(ZoneOffset.UTC).toLocalDate()
                            timeEdited = true
                        }
                        localError = null
                        showDatePicker = false
                    },
                ) { Text("确定") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("取消") }
            },
        ) {
            DatePicker(state = dateState)
        }
    }
}

@Composable
private fun CategoryPicker(
    selected: SpendingCategory?,
    onSelect: (SpendingCategory) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SpendingCategory.entries.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { category ->
                    AddCategoryChip(
                        category = category,
                        selected = selected == category,
                        onClick = { onSelect(category) },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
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
