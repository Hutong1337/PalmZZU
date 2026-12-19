package com.palmzzu.app.ui.liushui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AttachMoney
import androidx.compose.material.icons.filled.DirectionsSubway
import androidx.compose.material.icons.filled.MedicalServices
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material.icons.automirrored.filled.Sort
import com.palmzzu.app.ui.components.LocalCardAlpha
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import com.palmzzu.app.ui.components.AuiListRow
import com.palmzzu.app.ui.components.AuiNumber
import com.palmzzu.app.ui.components.AuiGlassPanel
import com.palmzzu.app.ui.components.AuiTopBar
import com.palmzzu.app.ui.components.GlassCard
import com.palmzzu.app.ui.components.LocalLampTheme
import com.palmzzu.app.ui.components.LocalMotionScale
import com.palmzzu.app.ui.components.motionTween
import com.palmzzu.app.ui.components.rememberTapHaptic
import com.palmzzu.app.ui.components.AuiTopBarAction
import com.palmzzu.app.ui.components.AuiType
import com.palmzzu.app.ui.components.ai.AiButton
import com.palmzzu.app.ui.components.ai.AiButtonSize
import com.palmzzu.app.ui.components.ai.AiButtonVariant
import com.palmzzu.app.ui.components.numberStyle
import com.palmzzu.app.ui.theme.AiSize
import com.palmzzu.app.ui.theme.AuiSize
import com.palmzzu.app.ui.theme.LocalDuiTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.palmzzu.app.data.repo.LiuShuiRepository
import com.palmzzu.app.domain.BudgetVerdict
import com.palmzzu.app.domain.CategoryTotal
import com.palmzzu.app.domain.FlowFilter
import com.palmzzu.app.domain.LiuShuiTxn
import com.palmzzu.app.domain.PeriodReview
import com.palmzzu.app.domain.SpendingCategory
import com.palmzzu.app.domain.TimeScope
import com.palmzzu.app.ui.nav.DOCK_CLEARANCE
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId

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
    val isDui = LocalDuiTheme
    val txns by vm.txns.collectAsStateWithLifecycle()
    val motionScale = LocalMotionScale.current
    val tapHaptic = rememberTapHaptic()
    val limits by vm.limits.collectAsStateWithLifecycle()

    var showLimitDialog by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<LiuShuiTxn?>(null) }
    var sourceFilter by rememberSaveable { mutableStateOf(SourceFilter.ALL) }
    var timeScope by rememberSaveable { mutableStateOf(TimeScope.ALL) }
    var categoryFilter by rememberSaveable { mutableStateOf<SpendingCategory?>(null) }
    var flowFilter by rememberSaveable { mutableStateOf(FlowFilter.ALL) }
    // 「超支提醒」收起态：默认展开；用 rememberSaveable 是为了切深色/转屏后不弹回展开
    var overspendCollapsed by rememberSaveable { mutableStateOf(false) }
    var showHelp by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showAddSheet by remember { mutableStateOf(false) }
    var addError by remember { mutableStateOf<String?>(null) }
    // 弹层关闭要「先 hide 播退场，再清父状态」：状态提升到这里，父级回调里自行收尾。
    val addSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val detailSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    // 删除管理：showDeleteDialog 是入口弹窗，deleteStage 0=关闭 1=第一次确认 2=第二次确认
    var showDeleteDialog by remember { mutableStateOf(false) }
    var deleteStage by remember { mutableStateOf(0) }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    // 明细排序：默认按时间（最新在上），也可按金额（金额大的在上）
    var sortMode by rememberSaveable { mutableStateOf(DetailSort.TIME) }

    // 时间 / 分类 / 收支 / 来源筛选、汇总、评估和明细排序统一在后台线程计算。
    // 切 tab 或界面重组时直接复用 ViewModel 缓存，不在主线程做全表扫描/排序/格式化。
    val zone = ZoneId.systemDefault()
    val query = LiuShuiQuery(
        timeScope = timeScope,
        categoryFilter = categoryFilter,
        flowFilter = flowFilter,
        sourceFilter = sourceFilter,
        sortMode = sortMode,
        todayEpochDay = LocalDate.now(zone).toEpochDay(),
    )
    var derived by remember { mutableStateOf(vm.cachedDerived(txns, limits, query)) }
    LaunchedEffect(txns, limits, query) {
        val cached = vm.cachedDerived(txns, limits, query)
        if (cached != null) {
            derived = cached
        } else {
            val computed = withContext(Dispatchers.Default) {
                LiuShuiDerivedCalculator.compute(txns, limits, query, zone = zone)
            }
            vm.rememberDerived(txns, limits, query, computed)
            derived = computed
        }
    }
    val ui = derived ?: remember(limits, query) {
        // 预加载尚未完成时的轻量占位，只按空列表构造，不做全表扫描。
        LiuShuiDerivedCalculator.compute(emptyList(), limits, query, zone = zone)
    }
    val summary = ui.summary
    val statuses = ui.statuses
    val reviews = ui.reviews
    val sortedTxns = ui.sortedTxns
    // 汇总口径 = 时间 + 分类 + 收支三个筛选；来源筛选只作用在明细（1.0.7 起如此），
    // 否则「只看支付宝」会把顶部汇总变成全时段数字，和「今日 / 本月」对不上。
    val summaryFiltersActive = ui.summaryFiltersActive
    val filtersActive = ui.filtersActive
    val filteredExpenseCents = ui.filteredExpenseCents
    val filteredIncomeCents = ui.filteredIncomeCents
    val filteredCount = ui.filteredCount
    val categoryTotals = ui.categoryTotals
    val evaluation = ui.evaluation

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

    val openAddSheet = {
        addError = null
        showAddSheet = true
    }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            AuiTopBar(
                title = "流水",
                actions = {
                    if (isDui) {
                        AiButton(
                            text = "记一笔",
                            onClick = openAddSheet,
                            leadingIcon = Icons.Filled.Add,
                            variant = AiButtonVariant.Tonal,
                            size = AiButtonSize.S,
                            modifier = Modifier.padding(end = 4.dp),
                        )
                    }
                    AuiTopBarAction(
                        icon = Icons.Filled.DeleteSweep,
                        contentDescription = "删除流水",
                        onClick = { showDeleteDialog = true },
                    )
                },
            )
        },
        floatingActionButton = {
            // 多选删除时把「记一笔」收起来：它和底部的「已选 N 笔 / 删除 / 取消」浮条抢位置，
            // 会挡住「取消」。DUI 下入口在顶栏，不再用悬浮按钮压住卡片。
            if (selectionMode || isDui) return@Scaffold
            // 底栏是浮层（不在 Scaffold 的 bottomBar 里），所以这里手动让出 DOCK_CLEARANCE 的高度。
            // 48dp 触控胶囊，底边与 dock 上沿留 8dp；导入卡已移到页面底部，首屏不再被它挡住。
            Surface(
                onClick = openAddSheet,
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shadowElevation = 4.dp,
                modifier = Modifier.padding(bottom = DOCK_CLEARANCE - 8.dp),
            ) {
                Row(
                    modifier = Modifier
                        .height(44.dp)
                        .padding(start = 12.dp, end = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Filled.Add,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text("记一笔", style = AuiType.Button)
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize()) {
        val emptyListText = when {
            txns.isEmpty() ->
                "还没有流水。用页面底部的「支付宝（CSV）」或「微信（XLSX）」导入一份账单，或点右下角「记一笔」手动记录。"
            filtersActive ->
                "当前筛选条件下没有流水。可以把时间、分类、收支或来源放宽一档再试。"
            sourceFilter == SourceFilter.CARD ->
                "「仅校园卡」还没有流水。校园卡流水要等校园卡账单接入后才会出现在这里。"
            else ->
                "「${sourceFilter.label}」还没有流水。可能这份账单还没导入，或者导出时选的不是这个渠道。"
        }
        // 列表切换时仍保留 150ms 淡入，但改为在绘制阶段读取动画值，
        // 不再通过 key(fadeState) 重建整棵列表，也避免新旧列表同时组合。
        var firstListFade by remember { mutableStateOf(true) }
        val listAlpha = remember { Animatable(1f) }
        LaunchedEffect(ui.rows) {
            if (firstListFade) {
                firstListFade = false
            } else {
                listAlpha.snapTo(0f)
                listAlpha.animateTo(1f, motionTween(150, motionScale))
            }
        }
        val lampTheme = LocalLampTheme.current
        val overspentReviews = if (timeScope == TimeScope.ALL) {
            reviews.filter { it.verdict == BudgetVerdict.OVERSPENT }
        } else {
            emptyList()
        }
        val normalReviews = if (timeScope == TimeScope.ALL) {
            reviews.filter { it.verdict != BudgetVerdict.OVERSPENT }
        } else {
            emptyList()
        }
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .then(
                    if (isDui) Modifier.padding(bottom = AiSize.DockClearance) else Modifier,
                )
                .padding(horizontal = 16.dp),
        ) {
            item(key = "liushui_top_spacer") {
                Spacer(Modifier.height(8.dp))
            }

            // 筛选汇总卡（m04647 起）挪到「校园卡消费」下方，页面顶部只保留常态汇总。
            if (!summaryFiltersActive) {
                item(key = "liushui_summary") {
                    SummaryCard(summary)
                }
            }

            item(key = "liushui_limits") {
                Column(Modifier.fillMaxWidth()) {
                    Spacer(Modifier.height(12.dp))
                    BudgetLimitsCard(limits = limits, statuses = statuses, onEdit = { showLimitDialog = true })
                }
            }

            // 选了「当日/上周/上月」时，评估已经并进上面的筛选汇总卡，
            // 这里不再重复画上周/上月的回顾卡。
            // 顶部各卡片拆成独立 Lazy 项：首屏只组合真正可见的卡片，其余滚到附近再组合。
            if (overspentReviews.isNotEmpty()) {
                item(key = "liushui_overspend") {
                    Column(Modifier.fillMaxWidth()) {
                        Spacer(Modifier.height(12.dp))
                        OverspendSection(
                            reviews = overspentReviews,
                            collapsed = overspendCollapsed,
                            onToggle = { overspendCollapsed = !overspendCollapsed },
                        )
                    }
                }
            }
            normalReviews.forEachIndexed { index, review ->
                item(key = "liushui_review_$index") {
                    Column(Modifier.fillMaxWidth()) {
                        Spacer(Modifier.height(12.dp))
                        PeriodReviewCard(review)
                    }
                }
            }

            item(key = "liushui_entry") {
                Column(Modifier.fillMaxWidth()) {
                    Spacer(Modifier.height(12.dp))
                    LiuShuiEntryCard(
                        title = "校园卡消费",
                        subtitle = "余额、今日消费与明细 · 原「首页 → 校园卡」",
                        onOpen = onOpenCard,
                    )
                }
            }

            if (summaryFiltersActive) {
                item(key = "liushui_filter_summary") {
                    Column(Modifier.fillMaxWidth()) {
                        Spacer(Modifier.height(16.dp))
                        FilterSummaryCard(
                            // 来源筛选只作用于明细，不参与汇总，所以标题里也不带它。
                            title = filterTitle(timeScope, categoryFilter, flowFilter, SourceFilter.ALL),
                            expenseCents = filteredExpenseCents,
                            incomeCents = filteredIncomeCents,
                            count = filteredCount,
                            evaluation = evaluation,
                        )
                    }
                }

                // 「按时间段查看各分类」：选了当日/上周/上月、又没锁定单个分类时，
                // 紧跟汇总卡给一张分类合计表（支出、收入分开）。
                if (timeScope != TimeScope.ALL && categoryFilter == null) {
                    item(key = "liushui_category_totals") {
                        Column(Modifier.fillMaxWidth()) {
                            Spacer(Modifier.height(12.dp))
                            CategoryTotalsCard(
                                title = timeScope.label,
                                totals = categoryTotals,
                            )
                        }
                    }
                }
            }

            item(key = "liushui_filter_panel") {
                Column(Modifier.fillMaxWidth()) {
                    Spacer(Modifier.height(12.dp))
                    AuiGlassPanel(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = 14.dp,
                        container = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilterDropdown(
                                label = "时间",
                                options = TimeScope.entries.map { it.label },
                                selectedIndex = timeScope.ordinal,
                                onSelect = { timeScope = TimeScope.entries[it] },
                                modifier = Modifier.weight(1f),
                            )
                            FilterDropdown(
                                label = "分类",
                                options = listOf("全部") + SpendingCategory.entries.map { it.label },
                                selectedIndex = categoryFilter?.let { SpendingCategory.entries.indexOf(it) + 1 } ?: 0,
                                onSelect = { categoryFilter = if (it == 0) null else SpendingCategory.entries[it - 1] },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilterDropdown(
                                label = "收支",
                                options = FlowFilter.entries.map { it.label },
                                selectedIndex = flowFilter.ordinal,
                                onSelect = { flowFilter = FlowFilter.entries[it] },
                                modifier = Modifier.weight(1f),
                            )
                            FilterDropdown(
                                label = "来源",
                                options = SourceFilter.entries.map { it.label },
                                selectedIndex = sourceFilter.ordinal,
                                onSelect = { sourceFilter = SourceFilter.entries[it] },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            item(key = "liushui_detail_header") {
                Column(Modifier.fillMaxWidth()) {
                    Spacer(Modifier.height(16.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "明细",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f),
                        )
                        Box {
                            IconButton(onClick = { showSortMenu = true }) {
                                Icon(
                                    Icons.AutoMirrored.Filled.Sort,
                                    contentDescription = "排序方式",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            DropdownMenu(
                                expanded = showSortMenu,
                                onDismissRequest = { showSortMenu = false },
                            ) {
                                DetailSort.entries.forEach { mode ->
                                    DropdownMenuItem(
                                        text = { Text(mode.label) },
                                        leadingIcon = {
                                            if (sortMode == mode) {
                                                Icon(Icons.Filled.Check, contentDescription = null)
                                            }
                                        },
                                        onClick = {
                                            sortMode = mode
                                            showSortMenu = false
                                        },
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }
            }

            if (ui.rows.isEmpty()) {
                item(key = "liushui_empty") {
                    Text(
                        emptyListText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer { alpha = listAlpha.value },
                    )
                }
            } else if (lampTheme) {
                item(key = "liushui_lamp_list") {
                    LampTransactionList(
                        rows = ui.rows,
                        hasMore = ui.hasMore,
                        selecting = selectionMode,
                        selectedIds = selectedIds,
                        onToggle = { txn ->
                            selectedIds = if (txn.id in selectedIds) selectedIds - txn.id else selectedIds + txn.id
                        },
                        onEdit = { if (!selectionMode) editing = it },
                        modifier = Modifier.graphicsLayer { alpha = listAlpha.value },
                    )
                }
            } else {
                items(
                    items = ui.rows,
                    key = { it.txn.id },
                ) { row ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer { alpha = listAlpha.value },
                    ) {
                        row.dayHeader?.let { header ->
                            Spacer(Modifier.height(10.dp))
                            Text(
                                header,
                                style = AuiType.Meta,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(4.dp))
                        }
                        TransactionRow(
                            row = row,
                            selecting = selectionMode,
                            selected = row.txn.id in selectedIds,
                            onToggle = {
                                val id = row.txn.id
                                selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
                            },
                            onEdit = { if (!selectionMode) editing = row.txn },
                        )
                    }
                }
                if (ui.hasMore) {
                    item(key = "liushui_limit_footer") {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "只显示最近 $LIUSHUI_DETAIL_LIMIT 笔，其余仍在库里。",
                            style = AuiType.Meta,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.graphicsLayer { alpha = listAlpha.value },
                        )
                    }
                }
            }

            item(key = "liushui_footer") {
                Column(Modifier.fillMaxWidth()) {
                    Spacer(Modifier.height(16.dp))

                    ImportCard(
                        importing = vm.importing,
                        outcome = vm.lastOutcome,
                        error = vm.error,
                        onShowHelp = { showHelp = true },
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

                    Spacer(Modifier.height(if (isDui) 24.dp else DOCK_CLEARANCE + 56.dp))
                }
            }
        }

        // 多选模式下固定一条操作栏，浮在底栏之上：显示已选笔数，删除 / 取消。
        if (selectionMode) {
            DeleteSelectionBar(
                count = selectedIds.size,
                onDelete = { deleteStage = 3 },
                onCancel = {
                    selectionMode = false
                    selectedIds = emptySet()
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(
                        bottom = if (isDui) {
                            AiSize.DockClearance + 8.dp
                        } else {
                            DOCK_CLEARANCE + 8.dp
                        },
                    )
                    .padding(horizontal = 16.dp),
            )
        }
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
                sheetState = detailSheetState,
                txn = txn,
                onDismiss = { editing = null },
                onSave = { source, note, category ->
                    vm.updateDetails(txn.id, source, note, category)
                    scope.launch {
                        detailSheetState.hide()
                        editing = null
                    }
                },
                onDelete = {
                    vm.deleteTxn(txn.id)
                    scope.launch {
                        detailSheetState.hide()
                        editing = null
                    }
                },
            )
        }
        if (showHelp) {
            ImportHelpDialog(onDismiss = { showHelp = false })
        }
        if (showAddSheet) {
            LiuShuiAddSheet(
                sheetState = addSheetState,
                error = addError,
                onDismiss = {
                    showAddSheet = false
                    addError = null
                },
                onSave = { draft ->
                    vm.addManual(draft) { err ->
                        if (err == null) {
                            scope.launch {
                                addSheetState.hide()
                                showAddSheet = false
                                addError = null
                                // 新记录可能是手动来源，切回「全部显示」，否则会被当前筛选藏起来
                                sourceFilter = SourceFilter.ALL
                            }
                        } else {
                            addError = err
                        }
                    }
                },
            )
        }

        // ── 删除入口：多选删除 / 清空全部（清空要确认两次）──────────────────
        if (showDeleteDialog) {
            val count = txns.size
            AlertDialog(
                onDismissRequest = { showDeleteDialog = false },
                title = { Text("删除流水") },
                text = {
                    Column {
                        Text(
                            if (count == 0) {
                                "现在还没有流水可删。"
                            } else {
                                "共 $count 笔流水。可以进入多选逐笔勾选删除，也可以一次清空全部。"
                            },
                        )
                        // 危险操作单独一行，避免三个按钮挤在一行被裁掉
                        TextButton(
                            onClick = {
                                deleteStage = 1
                                showDeleteDialog = false
                            },
                            enabled = count > 0,
                            modifier = Modifier.align(Alignment.Start),
                        ) { Text("清空全部", color = MaterialTheme.colorScheme.error) }
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            selectionMode = true
                            selectedIds = emptySet()
                            showDeleteDialog = false
                        },
                        enabled = count > 0,
                    ) { Text("批量选择") }
                },
                dismissButton = {
                    TextButton(onClick = { showDeleteDialog = false }) { Text("取消") }
                },
            )
        }

        if (deleteStage == 1) {
            AlertDialog(
                onDismissRequest = { deleteStage = 0 },
                title = { Text("清空全部流水？") },
                text = { Text("共 ${txns.size} 笔，删除后无法恢复。") },
                confirmButton = {
                    TextButton(onClick = { deleteStage = 2 }) { Text("继续") }
                },
                dismissButton = {
                    TextButton(onClick = { deleteStage = 0 }) { Text("取消") }
                },
            )
        }

        if (deleteStage == 2) {
            AlertDialog(
                onDismissRequest = { deleteStage = 0 },
                title = { Text("再确认一次") },
                text = { Text("确实要删除全部 ${txns.size} 笔流水吗？删除后无法撤销。") },
                confirmButton = {
                    TextButton(onClick = {
                        tapHaptic()
                        vm.deleteAll()
                        deleteStage = 0
                        selectionMode = false
                        selectedIds = emptySet()
                    }) { Text("确认删除", color = MaterialTheme.colorScheme.error) }
                },
                dismissButton = {
                    TextButton(onClick = { deleteStage = 0 }) { Text("返回") }
                },
            )
        }

        if (deleteStage == 3) {
            AlertDialog(
                onDismissRequest = { deleteStage = 0 },
                title = { Text("删除选中的 ${selectedIds.size} 笔？") },
                text = { Text("删除后无法恢复。") },
                confirmButton = {
                    TextButton(onClick = {
                        tapHaptic()
                        vm.deleteTxns(selectedIds)
                        selectedIds = emptySet()
                        selectionMode = false
                        deleteStage = 0
                    }) { Text("删除", color = MaterialTheme.colorScheme.error) }
                },
                dismissButton = {
                    TextButton(onClick = { deleteStage = 0 }) { Text("取消") }
                },
            )
        }
    }
}

@Composable
private fun DeleteSelectionBar(
    count: Int,
    onDelete: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 6.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "已选 $count 笔",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onDelete, enabled = count > 0) {
                Text("删除", color = if (count > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick = onCancel) { Text("取消") }
        }
    }
}

@Composable
private fun SummaryCard(summary: LiuShuiViewModel.Summary) {
    GlassCard(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("本月", style = AuiType.CardTitle)
                Spacer(Modifier.weight(1f))
                Text(
                    "收支概览",
                    style = AuiType.Meta,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                AmountBlock("支出", summary.monthExpenseCents, negative = true)
                AmountBlock("收入", summary.monthIncomeCents, negative = false)
            }
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                CompactAmount("今日", summary.todayExpenseCents, summary.todayIncomeCents)
                CompactAmount("本周", summary.weekExpenseCents, summary.weekIncomeCents)
            }
        }
    }
}

@Composable
private fun AmountBlock(label: String, cents: Long, negative: Boolean) {
    Column {
        Text(
            label,
            style = AuiType.Meta,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        AuiNumber(
            value = (if (negative) "−" else "+") + formatMoney(cents),
            style = AuiType.Amount,
            color = if (negative) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.primary
            },
        )
    }
}

@Composable
private fun CompactAmount(label: String, expenseCents: Long, incomeCents: Long) {
    val stack = LocalDensity.current.fontScale >= 1.3f
    Column {
        Text(
            label,
            style = AuiType.Meta,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val expense = @Composable {
            Text(
                "−" + formatMoney(expenseCents),
                style = numberStyle(AuiType.RowTitle),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
            )
        }
        val income = @Composable {
            Text(
                "+" + formatMoney(incomeCents),
                style = numberStyle(AuiType.RowTitle),
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                softWrap = false,
            )
        }
        if (stack) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                expense()
                income()
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                expense()
                income()
            }
        }
    }
}

@Composable
private fun ImportCard(
    importing: Boolean,
    outcome: LiuShuiRepository.ImportOutcome?,
    error: String?,
    onPickAlipay: () -> Unit,
    onPickWechat: () -> Unit,
    onShowHelp: () -> Unit,
) {
    GlassCard(Modifier.fillMaxWidth()) {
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
                Spacer(Modifier.weight(1f))
                IconButton(
                    onClick = onShowHelp,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        Icons.AutoMirrored.Outlined.HelpOutline,
                        contentDescription = "导入说明",
                        modifier = Modifier.size(20.dp),
                        // 灰色、不抢主按钮的视觉重量
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "支付宝 / 微信各导一次；重复导入不会翻倍。",
                style = AuiType.Meta,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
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

/** 「导入账单」右侧 ? 的说明内容：渠道、文件、上传、结果、异常。 */
private val IMPORT_STEPS = listOf(
    "选渠道" to "支付宝导出的是 CSV，微信导出的是 XLSX，不要选错按钮。",
    "准备文件" to "支付宝：我的 → 账单 → 开具交易流水证明 → 用于个人对账 → 接收方式选「支付宝接收」，下载 CSV。" +
        "微信：我 → 服务 → 钱包 → 账单 → 常见问题 → 下载账单 → 用于个人对账，拿到未加密的 XLSX（不用解压密码）。",
    "上传导入" to "点对应按钮，在系统文件选择器里选中刚下载的文件，等解析完成。",
    "查看结果" to "导入卡会显示解析/新增/重复行数；明细按日分组，可与账单逐笔核对。" +
        "已全额退款的扣款不计入支出，配对的退款收入也不计入收入，两笔都只在明细里保留。",
    "异常处理" to "提示缺列或不是 xlsx：多半选错了文件或文件被改动，回原渠道重新导出；重复导入只会提示重复，不会翻倍。",
)

/** 原本常驻页面的「怎么做」卡片，1.1.0 起收进这个弹层，减少首屏常驻内容。 */
@Composable
private fun ImportHelpDialog(onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 2.dp,
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                Modifier
                    .heightIn(max = 560.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 18.dp),
            ) {
                Text(
                    "怎么做",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(10.dp))
                IMPORT_STEPS.forEachIndexed { index, (title, body) ->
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
                Spacer(Modifier.height(10.dp))
                Row {
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text("知道了") }
                }
            }
        }
    }
}

@Composable
private fun ImportResultText(outcome: LiuShuiRepository.ImportOutcome) {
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
private fun LampTransactionList(
    rows: List<LiuShuiRow>,
    hasMore: Boolean,
    selecting: Boolean,
    selectedIds: Set<String>,
    onToggle: (LiuShuiTxn) -> Unit,
    onEdit: (LiuShuiTxn) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        GlassCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                rows.forEachIndexed { index, row ->
                    if (index > 0) {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                        )
                    }
                    LampTxnRow(
                        row = row,
                        selecting = selecting,
                        selected = row.txn.id in selectedIds,
                        onToggle = { onToggle(row.txn) },
                        onEdit = { onEdit(row.txn) },
                    )
                }
            }
        }
        if (hasMore) {
            Spacer(Modifier.height(8.dp))
            Text(
                "只显示最近 $LIUSHUI_DETAIL_LIMIT 笔，其余仍在库里。",
                style = AuiType.Meta,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun LampTxnRow(
    row: LiuShuiRow,
    selecting: Boolean,
    selected: Boolean,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
) {
    val txn = row.txn
    val amountColor = if (txn.direction > 0) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val icon = if (txn.direction > 0) Icons.Filled.AttachMoney else categoryIcon(row.category)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { if (selecting) onToggle() else onEdit() }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (selecting) {
            Checkbox(checked = selected, onCheckedChange = { onToggle() })
        }
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(17.dp),
            )
        }
        Column(Modifier.weight(1f)) {
            Text(row.title, style = AuiType.RowTitle, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
            Text(row.lampSubtitle, style = AuiType.Meta, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        Text(
            row.amountText,
            style = numberStyle(AuiType.RowTitle),
            color = amountColor,
        )
    }
}

private fun categoryIcon(category: SpendingCategory?): androidx.compose.ui.graphics.vector.ImageVector =
    when (category) {
        SpendingCategory.FOOD -> Icons.Filled.Restaurant
        SpendingCategory.COMMUTE -> Icons.Filled.DirectionsSubway
        SpendingCategory.SHOPPING -> Icons.Filled.ShoppingBag
        SpendingCategory.DAILY -> Icons.Filled.ShoppingCart
        SpendingCategory.MEDICAL -> Icons.Filled.MedicalServices
        SpendingCategory.UTILITIES -> Icons.Filled.WaterDrop
        else -> Icons.Filled.Payments
    }

@Composable
private fun TransactionRow(
    row: LiuShuiRow,
    selecting: Boolean,
    selected: Boolean,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
) {
    val txn = row.txn
    // 明细行字号/字色：外观设置里可调，改善加背景后看不清的问题
    val detail = LocalLiuShuiDetail.current
    val scale = detail.fontScale.coerceIn(0.85f, 1.35f)
    val darkTheme = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val tone = if (darkTheme) detail.darkTone else detail.lightTone
    val bodyColor = when (tone) {
        "STRONG" -> MaterialTheme.colorScheme.onSurface
        "SOFT" -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.onSurface
    }
    val subColor = when (tone) {
        "STRONG" -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.92f)
        "SOFT" -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    fun scaled(style: androidx.compose.ui.text.TextStyle) = style.copy(
        fontSize = style.fontSize * scale,
        lineHeight = style.lineHeight * scale,
    )

    val amountColor = when {
        !txn.counted -> MaterialTheme.colorScheme.onSurfaceVariant
        txn.direction < 0 -> MaterialTheme.colorScheme.onSurface
        else -> MaterialTheme.colorScheme.primary
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { if (selecting) onToggle() else onEdit() }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selecting) {
            Checkbox(
                checked = selected,
                onCheckedChange = { onToggle() },
                modifier = Modifier.padding(end = 4.dp),
            )
        }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    row.title,
                    style = scaled(AuiType.RowTitle),
                    color = bodyColor,
                    maxLines = 1,
                    // 标签先量、标题后分剩余宽度：名字再长也不会把来源标识挤掉
                    modifier = Modifier.weight(1f, fill = false),
                )
                row.sourceLabel.takeIf { it.isNotBlank() }?.let { label ->
                    Spacer(Modifier.width(6.dp))
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    ) {
                        Text(
                            label,
                            style = AuiType.Micro,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                        )
                    }
                }
            }
            Text(
                row.subtitle,
                style = scaled(AuiType.Meta),
                color = subColor,
                maxLines = 1,
            )
            if (row.noteText.isNotBlank()) {
                Text(
                    row.noteText,
                    style = scaled(AuiType.Meta),
                    color = subColor.copy(alpha = 0.75f),
                    maxLines = 1,
                )
            }
        }
        Text(
            row.amountText,
            style = numberStyle(scaled(AuiType.RowTitle)),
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
    GlassCard(Modifier.fillMaxWidth()) {
        AuiListRow(
            title = title,
            subtitle = subtitle,
            icon = Icons.Filled.CreditCard,
            onClick = onOpen,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp),
        )
    }
}

/** 明细筛选下拉框：点开是选项列表，选中后自动收起并刷新数据。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FilterDropdown(
    label: String,
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val selected = options.getOrElse(selectedIndex) { options.firstOrNull().orEmpty() }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        modifier = modifier,
    ) {
        OutlinedTextField(
            value = selected,
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            label = { Text(label, style = MaterialTheme.typography.labelSmall) },
            textStyle = MaterialTheme.typography.bodyMedium,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                .fillMaxWidth(),
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            options.forEachIndexed { index, option ->
                DropdownMenuItem(
                    text = { Text(option) },
                    onClick = {
                        onSelect(index)
                        expanded = false
                    },
                    trailingIcon = {
                        if (index == selectedIndex) {
                            Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                    },
                )
            }
        }
    }
}

/** 某时间段的分类合计：每个分类给总支出与总收入（金额单位元）。 */
@Composable
private fun CategoryTotalsCard(title: String, totals: List<CategoryTotal>) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = cardSurface(MaterialTheme.colorScheme.surfaceContainerLow),
        ),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text("分类合计", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(2.dp))
            Text(
                "$title · 各分类的总支出与总收入",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth()) {
                Text(
                    "分类",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "总支出",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(78.dp),
                    textAlign = TextAlign.End,
                )
                Text(
                    "总收入",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(78.dp),
                    textAlign = TextAlign.End,
                )
            }
            Spacer(Modifier.height(4.dp))
            if (totals.isEmpty()) {
                Text(
                    "这段时间没有流水。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                totals.forEach { item ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            item.category.label,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            "−" + formatMoney(item.expenseCents),
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.End,
                            color = if (item.expenseCents > 0) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.width(78.dp),
                        )
                        Text(
                            "+" + formatMoney(item.incomeCents),
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.End,
                            color = if (item.incomeCents > 0) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.width(78.dp),
                        )
                    }
                }
            }
        }
    }
}

/** 筛选生效时的汇总卡：金额与笔数跟着筛选结果走，带周期的还给一句评估。 */
@Composable
private fun FilterSummaryCard(
    title: String,
    expenseCents: Long,
    incomeCents: Long,
    count: Int,
    evaluation: PeriodReview?,
) {
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(
                title,
                style = AuiType.Meta,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                FilteredAmount("总支出", expenseCents, negative = true)
                FilteredAmount("总收入", incomeCents, negative = false)
                Column {
                    Text(
                        "笔数",
                        style = AuiType.Meta,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        "$count 笔",
                        style = numberStyle(AuiType.RowTitle),
                    )
                }
            }
            evaluation?.let { review ->
                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        review.verdict.label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = when (review.verdict) {
                            com.palmzzu.app.domain.BudgetVerdict.OVERSPENT -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.primary
                        },
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        review.title + "评估",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    review.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun FilteredAmount(label: String, cents: Long, negative: Boolean) {
    Column {
        Text(
            label,
            style = AuiType.Meta,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            (if (negative) "−" else "+") + formatMoney(cents),
            style = numberStyle(AuiType.RowTitle),
            color = if (negative) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.primary
            },
        )
    }
}

/** 汇总卡的标题：把当前生效的筛选维度拼出来，一眼能看出数字是哪个口径。 */
private fun filterTitle(
    timeScope: TimeScope,
    category: SpendingCategory?,
    flow: FlowFilter,
    source: SourceFilter,
): String {
    val parts = buildList {
        if (timeScope != TimeScope.ALL) add(timeScope.label)
        category?.let { add(it.label) }
        if (flow != FlowFilter.ALL) add(flow.label)
        if (source != SourceFilter.ALL) add(source.label)
    }
    return if (parts.isEmpty()) "筛选结果" else "筛选 · " + parts.joinToString(" · ")
}

/** 明细的来源筛选。source = null 表示全部；取值与实体 `source` 字段一致。 */
internal enum class SourceFilter(val label: String, val source: String?) {
    ALL("全部显示", null),
    WECHAT("仅微信", "wechat"),
    ALIPAY("仅支付宝", "alipay"),
    CARD("仅校园卡", "card"),
}

/** 明细排序方式 */
internal enum class DetailSort(val label: String) {
    TIME("按时间（最新在上）"),
    AMOUNT("按金额（金额最大在上）"),
}

/** 卡片容器色：乘上全局「卡片浓度」，让流水页也能被外观设置统一控制 */
@Composable
private fun cardSurface(base: Color): Color {
    val alpha = LocalCardAlpha.current.coerceIn(0.35f, 1f)
    return base.copy(alpha = alpha)
}
