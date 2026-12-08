package com.palmzzu.app.ui.liushui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.palmzzu.app.data.db.LiuShuiTxnEntity
import com.palmzzu.app.domain.LiuShuiAnalysis
import com.palmzzu.app.domain.LiuShuiRules
import com.palmzzu.app.ui.nav.DOCK_CLEARANCE
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 「流水」主分区。
 *
 * 本轮范围（用户定）：**支付宝 CSV + 微信 XLSX 两种账单导入 + 汇总 + 明细**。
 * - 微信账单只收官方导出的**未加密 xlsx**，不做 zip 导入（微信下载下来就是 xlsx）；
 * - 不做通知监听（要「通知使用权」，漏记与合规风险都在）；
 * - 不做 zip 导入：支付宝的「支付宝接收」直接给 csv，「邮箱接收」的 zip 由用户自己解压。
 *
 * 导入用 SAF（ACTION_OPEN_DOCUMENT），只申请这一次选中的那一个文件的读权限，
 * 不需要「所有文件访问权限」，也不用碰 /Download 的固定路径。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiuShuiScreen(
    onOpenCard: () -> Unit,
    vm: LiuShuiViewModel = viewModel(),
) {
    val context = LocalContext.current
    val txns by vm.txns.collectAsStateWithLifecycle()
    val summary = LiuShuiViewModel.summarize(txns)
    val limits by vm.limits.collectAsStateWithLifecycle()
    val statuses = remember(txns, limits) { LiuShuiAnalysis.statuses(txns, limits) }
    val reviews = remember(txns, limits) { LiuShuiAnalysis.completedReviews(txns, limits) }
    var showLimitDialog by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<LiuShuiTxnEntity?>(null) }
    var sourceFilter by remember { mutableStateOf(SourceFilter.ALL) }

    // 部分文件管理器把 csv/xlsx 报成 text/plain 或 application/octet-stream，
    // 所以 mime 放宽到这几类；选中后再按文件头校验，比"选不中文件"体验好。
    val alipayPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) vm.import(context, uri, LiuShuiViewModel.Channel.ALIPAY)
    }
    val wechatPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) vm.import(context, uri, LiuShuiViewModel.Channel.WECHAT)
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text("流水") }) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            Spacer(Modifier.height(8.dp))

            SummaryCard(summary)

            Spacer(Modifier.height(12.dp))

            BudgetLimitsCard(limits = limits, statuses = statuses, onEdit = { showLimitDialog = true })

            reviews.forEach { review ->
                Spacer(Modifier.height(12.dp))
                PeriodReviewCard(review)
            }

            Spacer(Modifier.height(12.dp))

            ImportCard(
                importing = vm.importing,
                outcome = vm.lastOutcome,
                error = vm.error,
                onPickAlipay = {
                    alipayPicker.launch(
                        arrayOf(
                            "text/csv",
                            "text/comma-separated-values",
                            "application/csv",
                            "text/plain",
                            "application/octet-stream",
                        ),
                    )
                },
                onPickWechat = {
                    wechatPicker.launch(
                        arrayOf(
                            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                            "application/vnd.ms-excel",
                            "application/octet-stream",
                            "text/plain",
                        ),
                    )
                },
            )

            Spacer(Modifier.height(12.dp))

            HowToCard()

            Spacer(Modifier.height(12.dp))

            LiuShuiEntryCard(
                title = "校园卡消费",
                subtitle = "余额、今日消费与明细 · 原「首页 → 校园卡」",
                onOpen = onOpenCard,
            )

            Spacer(Modifier.height(16.dp))

            Text("明细", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))

            // 来源筛选只作用于下面的明细列表；汇总 / 额度 / 回顾始终是全渠道口径。
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SourceFilter.entries.forEach { filter ->
                    SourceChip(
                        label = filter.label,
                        selected = sourceFilter == filter,
                        onClick = { sourceFilter = filter },
                    )
                }
            }

            Spacer(Modifier.height(4.dp))

            val visibleTxns = LiuShuiRules.filterBySource(txns, sourceFilter.source)
            if (txns.isEmpty()) {
                Text(
                    "还没有流水。用上面的「支付宝（CSV）」或「微信（XLSX）」导入一份账单即可。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else if (visibleTxns.isEmpty()) {
                Text(
                    if (sourceFilter == SourceFilter.CARD) {
                        "「仅校园卡」还没有流水。校园卡流水要等校园卡账单接入后才会出现在这里。"
                    } else {
                        "「${sourceFilter.label}」还没有流水。可能这份账单还没导入，或者导出时选的不是这个渠道。"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                TransactionList(visibleTxns, limit = 300, onEdit = { editing = it })
            }

            Spacer(Modifier.height(DOCK_CLEARANCE))
        }

        if (showLimitDialog) {
            BudgetLimitsDialog(
                limits = limits,
                onDismiss = { showLimitDialog = false },
                onSave = { day, week, month ->
                    vm.saveLimits(day, week, month)
                    showLimitDialog = false
                },
            )
        }
        editing?.let { txn ->
            LiuShuiDetailSheet(
                txn = txn,
                onDismiss = { editing = null },
                onSave = { source, note, category ->
                    vm.updateDetails(txn.id, source, note, category)
                    editing = null
                },
            )
        }
    }
}

@Composable
private fun SummaryCard(summary: LiuShuiViewModel.Summary) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
        ),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text("今日", style = MaterialTheme.typography.labelMedium)
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                AmountBlock("支出", summary.todayExpenseCents, negative = true)
                AmountBlock("收入", summary.todayIncomeCents, negative = false)
            }
            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.12f))
            Spacer(Modifier.height(12.dp))
            Text("本月", style = MaterialTheme.typography.labelMedium)
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                AmountBlock("支出", summary.monthExpenseCents, negative = true)
                AmountBlock("收入", summary.monthIncomeCents, negative = false)
            }
        }
    }
}

@Composable
private fun AmountBlock(label: String, cents: Long, negative: Boolean) {
    Column {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.7f),
        )
        Text(
            (if (negative) "−" else "+") + formatMoney(cents),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
        )
    }
}

@Composable
private fun ImportCard(
    importing: Boolean,
    outcome: com.palmzzu.app.data.repo.LiuShuiRepository.ImportOutcome?,
    error: String?,
    onPickAlipay: () -> Unit,
    onPickWechat: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.AutoMirrored.Filled.ReceiptLong,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.size(8.dp))
                Text("导入账单", style = MaterialTheme.typography.titleSmall)
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "支付宝和微信的账单各选各的渠道，一次导一份；重复导入不会翻倍。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onPickAlipay,
                    enabled = !importing,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                ) {
                    if (importing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    } else {
                        Icon(Icons.Filled.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.size(8.dp))
                    Text("支付宝（CSV）")
                }
                Button(
                    onClick = onPickWechat,
                    enabled = !importing,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                ) {
                    if (importing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    } else {
                        Icon(Icons.Filled.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.size(8.dp))
                    Text("微信（XLSX）")
                }
            }
            if (importing) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "正在解析…文件大时请稍等",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (error != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    error,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (outcome != null) {
                Spacer(Modifier.height(8.dp))
                ImportResultText(outcome)
            }
        }
    }
}

/** 「怎么做」提示：分条列项，覆盖渠道、文件、上传、结果、异常。 */
@Composable
private fun HowToCard() {
    val steps = listOf(
        "选渠道" to "支付宝导出的是 CSV，微信导出的是 XLSX，不要选错按钮。",
        "准备文件" to "支付宝：我的 → 账单 → 开具交易流水证明 → 用于个人对账 → 接收方式选「支付宝接收」，下载 CSV。" +
            "微信：我 → 服务 → 钱包 → 账单 → 常见问题 → 下载账单 → 用于个人对账，拿到未加密的 XLSX（不用解压密码）。",
        "上传导入" to "点对应按钮，在系统文件选择器里选中刚下载的文件，等解析完成。",
        "查看结果" to "导入卡会显示解析/新增/重复行数；明细按日分组，可与账单逐笔核对。",
        "异常处理" to "提示缺列或不是 xlsx：多半选错了文件或文件被改动，回原渠道重新导出；重复导入只会提示重复，不会翻倍。",
    )
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text("怎么做", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(8.dp))
            steps.forEachIndexed { index, (title, body) ->
                Row(Modifier.padding(vertical = 4.dp)) {
                    Text(
                        "${index + 1}.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.size(8.dp))
                    Column {
                        Text(title, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            body,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ImportResultText(outcome: com.palmzzu.app.data.repo.LiuShuiRepository.ImportOutcome) {
    val headline = when {
        outcome.nothingParsed -> "没有读到交易"
        outcome.inserted > 0 -> "导入 ${outcome.inserted} 笔"
        else -> "这 ${outcome.duplicates} 笔都已经导入过了"
    }
    val details = buildList {
        add("解析 ${outcome.parsed} 行")
        if (outcome.duplicates > 0 && outcome.inserted > 0) add("其中 ${outcome.duplicates} 行重复")
        add(outcome.format)
        if (outcome.skipped.isNotEmpty()) add("跳过 ${outcome.skipped.size} 行")
    }.joinToString(" · ")

    Text(headline, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
    Text(
        details,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    outcome.skipped.take(3).forEach {
        Text(
            it,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (outcome.skipped.size > 3) {
        Text(
            "…另有 ${outcome.skipped.size - 3} 行被跳过",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * 明细的来源选择小胶囊。
 *
 * 用自绘 Surface 而不是 Material 的 FilterChip：后者默认内边距大，四个中文标签
 * 在 360dp 屏上正好差一点点挤不进来（第四个会被裁掉），这里按 8dp 横向内边距收紧。
 */
@Composable
private fun SourceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surface
        },
        contentColor = if (selected) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        border = if (selected) {
            null
        } else {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        },
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun TransactionList(
    txns: List<LiuShuiTxnEntity>,
    limit: Int,
    onEdit: (LiuShuiTxnEntity) -> Unit,
) {
    val zone = ZoneId.systemDefault()
    val dayFormat = DateTimeFormatter.ofPattern("M月d日 EEEE")
    var lastDay: LocalDate? = null
    Column {
        txns.take(limit).forEach { txn ->
            val day = Instant.ofEpochMilli(txn.ts).atZone(zone).toLocalDate()
            if (day != lastDay) {
                lastDay = day
                Spacer(Modifier.height(10.dp))
                Text(
                    day.format(dayFormat),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
            }
            TransactionRow(txn, zone, onEdit)
        }
        if (txns.size > limit) {
            Spacer(Modifier.height(8.dp))
            Text(
                "只显示最近 $limit 笔，其余仍在库里。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun TransactionRow(
    txn: LiuShuiTxnEntity,
    zone: ZoneId,
    onEdit: (LiuShuiTxnEntity) -> Unit,
) {
    val title = txn.counterpart.ifBlank { txn.type.ifBlank { "未知交易" } }
    val time = Instant.ofEpochMilli(txn.ts).atZone(zone)
        .format(DateTimeFormatter.ofPattern("HH:mm"))
    val amountColor = when {
        !txn.counted -> MaterialTheme.colorScheme.onSurfaceVariant
        txn.direction < 0 -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.primary
    }
    val sign = when {
        txn.direction < 0 -> "−"
        txn.direction > 0 -> "+"
        else -> ""
    }
    val category = if (txn.counted && txn.direction < 0) LiuShuiRules.effectiveCategory(txn) else null
    val noteText = txn.note.ifBlank { txn.userSource }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onEdit(txn) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    // 标签先量、标题后分剩余宽度：名字再长也不会把来源标识挤掉
                    modifier = Modifier.weight(1f, fill = false),
                )
                LiuShuiRules.sourceLabel(txn.source).takeIf { it.isNotBlank() }?.let { label ->
                    Spacer(Modifier.width(6.dp))
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    ) {
                        Text(
                            label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                        )
                    }
                }
            }
            Text(
                listOfNotNull(time, txn.status.ifBlank { txn.type }, category?.label)
                    .filter { it.isNotBlank() }
                    .joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            if (noteText.isNotBlank()) {
                Text(
                    noteText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                    maxLines = 1,
                )
            }
        }
        Text(
            sign + formatMoney(txn.amountCents),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = amountColor,
        )
    }
}

@Composable
private fun LiuShuiEntryCard(
    title: String,
    subtitle: String,
    onOpen: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onOpen),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.CreditCard,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 明细的来源筛选。source = null 表示全部；取值与实体 `source` 字段一致。 */
private enum class SourceFilter(val label: String, val source: String?) {
    ALL("全部显示", null),
    WECHAT("仅微信", "wechat"),
    ALIPAY("仅支付宝", "alipay"),
    CARD("仅校园卡", "card"),
}
