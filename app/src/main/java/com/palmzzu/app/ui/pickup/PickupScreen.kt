package com.palmzzu.app.ui.pickup

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContactPage
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.ManageAccounts
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.palmzzu.app.domain.pickup.IdentityCode
import com.palmzzu.app.domain.pickup.PickupGrouping
import com.palmzzu.app.domain.pickup.PickupPackage
import com.palmzzu.app.domain.pickup.PickupSource
import com.palmzzu.app.domain.pickup.PickupStationRules
import com.palmzzu.app.domain.pickup.PickupTitleRules
import com.palmzzu.app.domain.pickup.PickupUiStatus
import com.palmzzu.app.ui.components.AuiEmptyState
import com.palmzzu.app.ui.components.AuiSegmented
import com.palmzzu.app.ui.components.AuiTopBar
import com.palmzzu.app.ui.components.AuiTopBarAction
import com.palmzzu.app.ui.components.AuiType
import com.palmzzu.app.ui.components.DescriptionText
import com.palmzzu.app.ui.components.GlassCard
import com.palmzzu.app.ui.components.StatusPill
import com.palmzzu.app.ui.theme.AuiRadius
import com.palmzzu.app.ui.theme.AuiSize
import com.palmzzu.app.ui.theme.AuiSpacing
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 快递取件页（路由 `pickup`，非 tab 子页）。
 *
 * 本阶段提供：摘要（待取件计数）、本地提取权限引导（通知使用权 / 短信，可关）、
 * 待取件 / 在途 / 已签收分段、按驿站分组的取件码列表、全屏亮码、复制 / 标记已取 / 删除（Snackbar 撤销）、
 * 顶栏地址本入口；支持从通知深链进入时高亮目标包裹（`highlightId`）。
 * 平台账号、单号查询、身份码与账号页待平台适配层接入。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PickupScreen(
    onBack: () -> Unit,
    onOpenAddresses: () -> Unit = {},
    onOpenAccounts: () -> Unit = {},
    onOpenSearch: () -> Unit = {},
    highlightId: String? = null,
    /** 作为底部导航 tab 打开时不显示返回箭头，并给悬浮 dock 让出底部与按钮空间 */
    isTab: Boolean = false,
    vm: PickupViewModel = viewModel(),
) {
    val packages by vm.packages.collectAsStateWithLifecycle()
    val lastSyncAt by vm.lastSyncAt.collectAsStateWithLifecycle()
    val syncing by vm.syncing.collectAsStateWithLifecycle()
    val backfilling by vm.backfilling.collectAsStateWithLifecycle()
    val loginStates by vm.loginStates.collectAsStateWithLifecycle()
    val authLoaded by vm.authLoaded.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var selectedFilter by rememberSaveable { mutableIntStateOf(2) }
    var fullscreen by remember { mutableStateOf<PickupPackage?>(null) }
    var detailTarget by remember { mutableStateOf<PickupPackage?>(null) }
    var menuId by remember { mutableStateOf<String?>(null) }
    var hidePermissionCard by rememberSaveable { mutableStateOf(false) }
    var highlightKey by rememberSaveable { mutableStateOf(highlightId) }
    var identityCode by remember { mutableStateOf<IdentityCode?>(null) }
    var identityLoading by remember { mutableStateOf(false) }
    var identityNotice by remember { mutableStateOf<String?>(null) }
    var showAddSheet by rememberSaveable { mutableStateOf(false) }

    var smsGranted by remember { mutableStateOf(hasSmsPermission(context)) }
    var pddQuickBusy by remember { mutableStateOf(false) }
    var pddManualPrefill by remember {
        mutableStateOf<Triple<String, String?, com.palmzzu.app.domain.pickup.PickupError.NeedsVerification?>?>(null)
    }
    var listenerEnabled by remember { mutableStateOf(isNotificationListenerEnabled(context)) }

    val smsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        smsGranted = granted
        vm.refreshLocal(granted)
    }

    LaunchedEffect(Unit) {
        smsGranted = hasSmsPermission(context)
        listenerEnabled = isNotificationListenerEnabled(context)
        vm.refreshLocal(smsGranted)
        vm.markArrivalsSeen()
        vm.refreshPlatforms(force = false)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        smsGranted = hasSmsPermission(context)
        listenerEnabled = isNotificationListenerEnabled(context)
        vm.refreshLocal(smsGranted)
        vm.markArrivalsSeen()
        vm.refreshPlatforms(force = false)
    }

    // 深链高亮：页面已打开时收到新的高亮目标也要更新
    LaunchedEffect(highlightId) {
        if (highlightId != null) highlightKey = highlightId
    }

    // 深链高亮：定位到目标包裹并短暂高亮后淡出
    LaunchedEffect(highlightKey, packages) {
        if (highlightKey != null && packages.any { it.id == highlightKey }) {
            selectedFilter = packages.firstOrNull { it.id == highlightKey }?.let {
                when (it.status) {
                    PickupUiStatus.UNSHIPPED -> 0
                    PickupUiStatus.IN_TRANSIT -> 1
                    PickupUiStatus.WAIT_PICKUP -> 2
                    PickupUiStatus.PICKED -> 3
                }
            } ?: 2
            delay(1800)
            highlightKey = null
        }
    }

    fun toast(text: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(text)
        }
    }

    /**
     * 写系统剪贴板（与输入法粘贴板同源）。返回是否真的写入：
     * 空文本不写也不返回 true，避免「已复制」提示却粘贴为空。
     */
    fun copyText(text: String): Boolean {
        val value = text.trim()
        if (value.isEmpty()) return false
        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
        return runCatching {
            manager.setPrimaryClip(ClipData.newPlainText("palmzzu", value))
        }.isSuccess
    }

    fun showUndo(message: String, onUndo: () -> Unit) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            val result = snackbarHostState.showSnackbar(
                message = message,
                actionLabel = "撤销",
                duration = SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) onUndo()
        }
    }

    fun loadIdentity() {
        if (identityLoading) return
        identityLoading = true
        identityNotice = null
        vm.fetchIdentityCode { r ->
            identityLoading = false
            r.onSuccess { identityCode = it }
                .onFailure {
                    val msg = it.message ?: "身份码获取失败"
                    identityNotice = msg
                    toast(msg)
                }
        }
    }

    fun syncNow() {
        if (syncing) return
        vm.refreshPlatforms(force = true) { result ->
            result.onSuccess { report ->
                when {
                    // 只有已登录平台参与同步与成功判定；未登录平台不算失败
                    report.loggedIn.isEmpty() -> toast("请先到账号页登录平台账号")
                    report.allSucceeded -> toast("同步成功")
                    else -> {
                        val parts = ArrayList<String>()
                        if (report.succeeded.isNotEmpty()) {
                            parts += "已同步 " + report.succeeded.joinToString("、") { it.displayName }
                        }
                        report.relogin.forEach { parts += "${it.displayName} 登录已失效，请重新登录" }
                        report.failed.forEach { (source, err) -> parts += "${source.displayName}：$err" }
                        toast(parts.joinToString("；").take(180))
                    }
                }
            }.onFailure { toast("同步失败：${it.message ?: "请稍后重试"}") }
        }
    }

    /**
     * 手动补取件码（顶部「一键补全」/ 卡片「获取取件码」）：未登录、风控、未入库都给出提示。
     */
    fun backfillNow(targetId: String? = null) {
        if (backfilling) return
        vm.backfillPickupCodes(manual = true, targetId = targetId) { r ->
            val msg = when {
                r.needLogin -> "请先到账号页登录淘宝，才能获取取件码"
                r.relogin -> "淘宝登录已失效，请重新登录后再试"
                r.filled > 0 && r.picked > 0 ->
                    "已补全 ${r.filled} 件取件码，${r.picked} 件已取件已移到已签收"
                r.filled > 0 -> "已补全 ${r.filled} 件取件码"
                r.picked > 0 -> "${r.picked} 件已取件，已移到已签收"
                r.notArrived > 0 -> "${r.notArrived} 件暂未入库，明天自动重查"
                r.throttled > 0 -> "未入库的包裹今天已查过，明天再试"
                else -> "没有需要补取件码的包裹"
            }
            toast(msg)
        }
    }

    val waitingCount = PickupGrouping.waitingCount(packages)
    val pickedCount = PickupGrouping.pickedCount(packages)
    val transitCount = packages.count { it.status == PickupUiStatus.IN_TRANSIT }
    val unshippedCount = PickupGrouping.unshippedCount(packages)
    // 待取件里还没有取件码、但有快递单号可查菜鸟的件数
    val missingCodeCount = packages.count {
        it.status == PickupUiStatus.WAIT_PICKUP &&
            !PickupGrouping.isValidPickupCode(it.code) &&
            !it.trackingNo.isNullOrBlank()
    }
    val shown = packages.filter {
        when (selectedFilter) {
            0 -> it.status == PickupUiStatus.UNSHIPPED
            1 -> it.status == PickupUiStatus.IN_TRANSIT
            2 -> it.status == PickupUiStatus.WAIT_PICKUP
            else -> it.status == PickupUiStatus.PICKED
        }
    }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                AuiTopBar(
                    title = if (isTab) "快递" else "快递取件",
                    onBack = if (isTab) null else onBack,
                    actions = {
                        AuiTopBarAction(
                            icon = Icons.Filled.ContactPage,
                            contentDescription = "地址本",
                            onClick = onOpenAddresses,
                        )
                        AuiTopBarAction(
                            icon = Icons.Filled.ManageAccounts,
                            contentDescription = "快递账号",
                            onClick = onOpenAccounts,
                        )
                        AuiTopBarAction(
                            icon = Icons.Filled.Refresh,
                            contentDescription = "刷新",
                            onClick = {
                                vm.refreshLocal(smsGranted)
                                syncNow()
                                listenerEnabled = isNotificationListenerEnabled(context)
                            },
                        )
                    },
                )
            },
            snackbarHost = {
                SnackbarHost(
                    snackbarHostState,
                    modifier = Modifier.padding(bottom = if (isTab) 84.dp else 0.dp),
                )
            },
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = AuiSpacing.Page),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // 登录状态卡：位于「待取件」摘要卡上方
                PickupLoginStatusCard(
                    states = loginStates,
                    loaded = authLoaded,
                    onClick = onOpenAccounts,
                    pddQuickBusy = pddQuickBusy,
                    onPddQuickRelogin = {
                        if (!pddQuickBusy) {
                            pddQuickBusy = true
                            vm.autoReloginPdd(hasSmsPermission = smsGranted) { r ->
                                pddQuickBusy = false
                                val err = r.exceptionOrNull()
                                when (err) {
                                    null -> toast("拼多多重登成功")
                                    is com.palmzzu.app.domain.pickup.PddSmsCodeSentException -> {
                                        pddManualPrefill = Triple(err.phone, err.message, null)
                                    }
                                    is com.palmzzu.app.domain.pickup.PickupError.NeedsVerification -> {
                                        pddManualPrefill = Triple("", null, err)
                                    }
                                    else -> toast(err?.message ?: "自动重登未完成，可去管理页扫码登录")
                                }
                            }
                        }
                    },
                )

                pddManualPrefill?.let { (ph, msg, ver) ->
                    PlatformLoginDialog(
                        source = com.palmzzu.app.domain.pickup.PickupSource.PDD,
                        vm = vm,
                        initialPhone = ph,
                        initialMessage = msg,
                        initialVerification = ver,
                        onDismiss = { pddManualPrefill = null },
                        onResult = { r ->
                            pddManualPrefill = null
                            if (r.isSuccess) toast("拼多多重登成功")
                        },
                    )
                }

                // 摘要卡
                GlassCard(Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "待取件",
                                style = AuiType.Meta,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text(
                                    text = "$waitingCount",
                                    style = AuiType.Amount,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = "件",
                                    style = AuiType.Meta,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(start = 3.dp, bottom = 5.dp),
                                )
                            }
                        }
                        Column(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(enabled = !syncing, onClick = { syncNow() })
                                .padding(start = 10.dp, top = 4.dp, bottom = 4.dp),
                            horizontalAlignment = Alignment.End,
                        ) {
                            if (missingCodeCount > 0) {
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable(enabled = !backfilling) { backfillNow() }
                                        .padding(start = 10.dp, top = 2.dp, bottom = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    if (backfilling) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(12.dp),
                                            strokeWidth = 1.5.dp,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                    Text(
                                        text = if (backfilling) "补码中…" else "一键补全 $missingCodeCount",
                                        style = AuiType.Meta,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                if (syncing) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(12.dp),
                                        strokeWidth = 1.5.dp,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                } else {
                                    Icon(
                                        Icons.Filled.Refresh,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                                Text(
                                    text = if (syncing) "同步中…" else "平台同步",
                                    style = AuiType.Meta,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            Text(
                                text = "本地提取 " + if (smsGranted || listenerEnabled) "已开启" else "未开启",
                                style = AuiType.Meta,
                                color = if (smsGranted || listenerEnabled) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                            Text(
                                text = formatPickupTime(lastSyncAt).ifBlank { "尚未同步" },
                                style = AuiType.Meta,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                // 淘宝身份码入口：紧贴“待取件”摘要卡下方
                GlassCard(
                    Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !identityLoading) { loadIdentity() },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            Icons.Filled.ContactPage,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(AuiSize.IconAction),
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "淘宝取件身份码",
                                style = AuiType.RowTitle.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = "驿站取件出示 · 条码 + XNST 明文",
                                style = AuiType.Meta,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (identityLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        } else {
                            Text(
                                text = "亮码 ›",
                                style = AuiType.Meta,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }

                // 单号查询入口
                GlassCard(
                    Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenSearch),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            Icons.Filled.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(AuiSize.IconAction),
                        )
                        Text(
                            text = "输入或粘贴单号查物流",
                            style = AuiType.RowTitle,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "去查询 ›",
                            style = AuiType.Meta,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                // 权限引导卡（按需出现，可关掉本次会话）
                if (!hidePermissionCard && (!listenerEnabled || !smsGranted)) {
                    GlassCard(Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(verticalAlignment = Alignment.Top) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = "开启本地提取",
                                        style = AuiType.RowTitle,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    DescriptionText("从通知栏和短信里自动识别取件码，只在本机解析、不上传")
                                }
                                TextButton(onClick = { hidePermissionCard = true }) {
                                    Text("知道了", style = AuiType.Button)
                                }
                            }
                            PermissionRow(
                                icon = { Icon(Icons.Filled.Notifications, null, tint = MaterialTheme.colorScheme.primary) },
                                title = "通知使用权",
                                stateText = if (listenerEnabled) "已开启" else "未开启",
                                enabled = listenerEnabled,
                                actionText = "去开启",
                                onAction = { openNotificationAccessSettings(context) },
                            )
                            PermissionRow(
                                icon = { Icon(Icons.Filled.Sms, null, tint = MaterialTheme.colorScheme.primary) },
                                title = "短信取件码",
                                stateText = if (smsGranted) "已开启" else "未开启（只读近 3 天已读短信）",
                                enabled = smsGranted,
                                actionText = "去开启",
                                onAction = { smsLauncher.launch(Manifest.permission.READ_SMS) },
                            )
                        }
                    }
                }

                AuiSegmented(
                    options = listOf(
                        "未发货 $unshippedCount",
                        "在途 $transitCount",
                        "待取件 $waitingCount",
                        "已签收 $pickedCount",
                    ),
                    selectedIndex = selectedFilter,
                    onSelect = { selectedFilter = it },
                )

                when {
                    shown.isEmpty() -> AuiEmptyState(
                        title = when (selectedFilter) {
                            0 -> "暂无未发货订单"
                            1 -> "暂无在途包裹"
                            2 -> "暂无待取件"
                            else -> "暂无已签收"
                        },
                        description = when (selectedFilter) {
                            0 -> "已登录平台后，待发货订单会自动同步到这里"
                            1 -> "已登录平台发往驿站的包裹会显示在这里"
                            2 -> "开启通知使用权或短信权限后，取件码会自动出现在这里；也可点右下角 + 手动添加自定义包裹"
                            else -> "标记已取的包裹会收在这里，保留 15 天"
                        },
                        icon = Icons.Filled.Inventory2,
                    )

                    selectedFilter == 2 -> {
                        val groups = PickupGrouping.groupByStation(shown)
                        groups.forEach { group ->
                            GlassCard(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(horizontal = 10.dp, vertical = 4.dp)) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 6.dp, end = 4.dp, top = 8.dp, bottom = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        val stationLabel = PickupStationRules.stationForPickupCode(group.items.firstOrNull()?.code)
                                            ?: group.station
                                        Text(
                                            text = stationLabel.ifBlank { "其他驿站" },
                                            style = AuiType.RowTitle,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.weight(1f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        StatusPill("${group.items.size}")
                                    }
                                    group.items.forEach { pkg ->
                                        PickupCodeRow(
                                            pkg = pkg,
                                            highlighted = highlightKey == pkg.id,
                                            menuOpen = menuId == pkg.id,
                                            onMenuOpen = { menuId = pkg.id },
                                            onMenuDismiss = { if (menuId == pkg.id) menuId = null },
                                            onOpen = {
                                                if (pkg.code.isNotBlank()) fullscreen = pkg
                                                else detailTarget = pkg
                                            },
                                            onOpenDetail = { detailTarget = pkg },
                                            onCopy = {
                                                val hasCode = pkg.code.isNotBlank()
                                                val text = pkg.code.ifBlank { pkg.trackingNo.orEmpty() }
                                                if (copyText(text)) {
                                                    toast(if (hasCode) "已复制取件码" else "已复制单号")
                                                } else {
                                                    toast("暂无可复制的取件码或单号")
                                                }
                                            },
                                            onMarkPicked = {
                                                vm.markPicked(pkg.id) { previous ->
                                                    if (previous != null) showUndo("已标记已取") { vm.restore(previous) }
                                                }
                                            },
                                            onFetchCode = if (!pkg.trackingNo.isNullOrBlank() &&
                                                !PickupGrouping.isValidPickupCode(pkg.code)
                                            ) {
                                                { backfillNow(pkg.id) }
                                            } else {
                                                null
                                            },
                                            onDelete = {
                                                vm.delete(pkg.id) { previous ->
                                                    if (previous != null) showUndo("已删除") { vm.restore(previous) }
                                                }
                                            },
                                        )
                                    }
                                    Spacer(Modifier.size(4.dp))
                                }
                            }
                        }
                    }

                    selectedFilter == 1 -> {
                        shown.sortedByDescending { it.arrivedAt }.forEach { pkg ->
                            GlassCard(Modifier.fillMaxWidth()) {
                                PickupCodeRow(
                                    pkg = pkg,
                                    highlighted = highlightKey == pkg.id,
                                    menuOpen = menuId == pkg.id,
                                    onMenuOpen = { menuId = pkg.id },
                                    onMenuDismiss = { if (menuId == pkg.id) menuId = null },
                                    onOpen = { detailTarget = pkg },
                                    onOpenDetail = { detailTarget = pkg },
                                    onCopy = {
                                        if (copyText(pkg.trackingNo.orEmpty())) toast("已复制单号")
                                        else toast("暂无可复制的单号")
                                    },
                                    onMarkPicked = null,
                                    onDelete = {
                                        vm.delete(pkg.id) { previous ->
                                            if (previous != null) showUndo("已删除") { vm.restore(previous) }
                                        }
                                    },
                                )
                            }
                        }
                    }

                    selectedFilter == 0 -> {
                        shown.sortedByDescending { it.arrivedAt }.forEach { pkg ->
                            GlassCard(Modifier.fillMaxWidth()) {
                                PickupCodeRow(
                                    pkg = pkg,
                                    highlighted = highlightKey == pkg.id,
                                    menuOpen = menuId == pkg.id,
                                    onMenuOpen = { menuId = pkg.id },
                                    onMenuDismiss = { if (menuId == pkg.id) menuId = null },
                                    onOpen = { detailTarget = pkg },
                                    onOpenDetail = { detailTarget = pkg },
                                    onCopy = {
                                        val text = pkg.trackingNo.orEmpty()
                                        if (copyText(text)) toast("已复制单号") else toast("暂无可复制的单号")
                                    },
                                    onMarkPicked = null,
                                    onDelete = {
                                        vm.delete(pkg.id) { previous ->
                                            if (previous != null) showUndo("已删除") { vm.restore(previous) }
                                        }
                                    },
                                )
                            }
                        }
                    }

                    else -> {
                        shown.forEach { pkg ->
                            GlassCard(Modifier.fillMaxWidth()) {
                                PickupCodeRow(
                                    pkg = pkg,
                                    highlighted = highlightKey == pkg.id,
                                    menuOpen = menuId == pkg.id,
                                    onMenuOpen = { menuId = pkg.id },
                                    onMenuDismiss = { if (menuId == pkg.id) menuId = null },
                                    onOpen = { detailTarget = pkg },
                                    onOpenDetail = { detailTarget = pkg },
                                    onCopy = {
                                        if (copyText(pkg.trackingNo.orEmpty())) toast("已复制单号")
                                        else toast("暂无可复制的单号")
                                    },
                                    onMarkPicked = null,
                                    onMarkWaiting = { vm.markWaiting(pkg.id) },
                                    onDelete = {
                                        vm.delete(pkg.id) { previous ->
                                            if (previous != null) showUndo("已删除") { vm.restore(previous) }
                                        }
                                    },
                                )
                            }
                        }
                    }
                }

                Text(
                    text = "取件码只在本机解析与保存，不上传、不代取",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = if (isTab) 150.dp else 92.dp),
                )
            }
        }

        // 手动添加包裹：右下角圆形悬浮按钮
        FloatingActionButton(
            onClick = { showAddSheet = true },
            shape = CircleShape,
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            elevation = FloatingActionButtonDefaults.elevation(
                defaultElevation = 3.dp,
                pressedElevation = 1.dp,
                focusedElevation = 3.dp,
                hoveredElevation = 4.dp,
            ),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = 18.dp, bottom = if (isTab) 96.dp else 18.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.Add,
                contentDescription = "手动添加包裹",
                modifier = Modifier.size(26.dp),
            )
        }

        fullscreen?.let { pkg ->
            FullscreenCodeOverlay(
                code = pkg.code.ifBlank { pkg.trackingNo.orEmpty() },
                title = pkg.station.ifBlank { pkg.source.displayName },
                subtitle = listOfNotNull(
                    pkg.courier?.takeIf { it.isNotBlank() },
                    formatPickupTime(pkg.arrivedAt),
                ).joinToString(" · ").takeIf { it.isNotBlank() },
                onDismiss = { fullscreen = null },
            )
        }
        detailTarget?.let { pkg ->
            PickupDetailSheet(
                pkg = pkg,
                onDismiss = { detailTarget = null },
                onOpenAccounts = onOpenAccounts,
                onOpenSearch = onOpenSearch,
                vm = vm,
            )
        }
        identityCode?.let { code ->
            IdentityCodeFullscreen(
                code = code,
                refreshing = identityLoading,
                notice = identityNotice,
                onRefresh = { loadIdentity() },
                onDismiss = { identityCode = null },
            )
        }
        if (showAddSheet) {
            PickupManualAddSheet(
                vm = vm,
                onDismiss = { showAddSheet = false },
                onAdded = { pkg ->
                    showAddSheet = false
                    selectedFilter = 2
                    highlightKey = pkg.id
                    toast("已添加自定义包裹")
                },
            )
        }
    }
}

@Composable
private fun PermissionRow(
    icon: @Composable () -> Unit,
    title: String,
    stateText: String,
    enabled: Boolean,
    actionText: String,
    onAction: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) { icon() }
        Column(Modifier.weight(1f)) {
            Text(title, style = AuiType.RowTitle, color = MaterialTheme.colorScheme.onSurface)
            Text(
                text = stateText,
                style = AuiType.Meta,
                color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (!enabled) {
            TextButton(onClick = onAction) {
                Text(actionText, style = AuiType.Button)
            }
        }
    }
}

@Composable
private fun PickupCodeRow(
    pkg: PickupPackage,
    highlighted: Boolean,
    menuOpen: Boolean,
    onMenuOpen: () -> Unit,
    onMenuDismiss: () -> Unit,
    onOpen: () -> Unit,
    onOpenDetail: () -> Unit,
    onCopy: () -> Unit,
    onMarkPicked: (() -> Unit)?,
    onDelete: () -> Unit,
    onMarkWaiting: (() -> Unit)? = null,
    onFetchCode: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val status = pkg.status
    val picked = status == PickupUiStatus.PICKED
    val bg = if (highlighted) scheme.primaryContainer.copy(alpha = 0.35f) else Color.Transparent
    val statusLabel = when (status) {
        PickupUiStatus.WAIT_PICKUP -> "待取件"
        PickupUiStatus.IN_TRANSIT -> "在途"
        PickupUiStatus.UNSHIPPED -> "未发货"
        PickupUiStatus.PICKED -> "已签收"
    }
    val statusTint = when (status) {
        PickupUiStatus.WAIT_PICKUP -> scheme.primary
        PickupUiStatus.IN_TRANSIT -> scheme.tertiary
        PickupUiStatus.UNSHIPPED -> scheme.secondary
        PickupUiStatus.PICKED -> scheme.onSurfaceVariant
    }
    val title = pkg.summary?.takeIf { it.isNotBlank() }
        ?: pkg.station.takeIf { it.isNotBlank() }
        ?: "${pkg.source.displayName}包裹"
    // 标题：默认只露「关键词」（短标签），点标题文字才展开完整商品名，再点收起（可逆）
    val fullTitle = remember(title) { PickupTitleRules.normalize(title) }
    val keyword = remember(fullTitle) { PickupTitleRules.keyword(fullTitle) }
    val canExpandTitle = keyword != fullTitle
    var titleExpanded by rememberSaveable(pkg.id) { mutableStateOf(false) }
    // 已签收的包裹隐藏取件码：主行只显示快递单号；待取件才优先展示取件码
    val mainCode = if (picked) "" else pkg.code.ifBlank { pkg.trackingNo.orEmpty() }
    val signedTracking = pkg.trackingNo.orEmpty()
    val copyLabel = when {
        picked -> if (signedTracking.isNotBlank()) "复制单号" else null
        pkg.code.isNotBlank() -> "复制取件码"
        !pkg.trackingNo.isNullOrBlank() -> "复制单号"
        else -> null
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(AuiRadius.Tile))
            .background(bg)
            .clickable(onClick = onOpen)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        // 顶部：商品关键词（点按展开 / 收起完整名称） + 来源平台徽标 + 状态标签
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(6.dp))
                    .then(
                        if (canExpandTitle) {
                            Modifier.clickable(
                                onClick = { titleExpanded = !titleExpanded },
                                role = Role.Button,
                            )
                        } else {
                            Modifier
                        },
                    ),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = if (titleExpanded) fullTitle else keyword,
                    style = AuiType.RowTitle.copy(fontWeight = FontWeight.SemiBold),
                    color = if (picked) scheme.onSurface else scheme.primary,
                    modifier = Modifier.weight(1f, fill = false),
                    maxLines = if (titleExpanded) 4 else 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (canExpandTitle) {
                    Icon(
                        imageVector = if (titleExpanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                        contentDescription = if (titleExpanded) "收起商品名称" else "展开完整商品名称",
                        tint = if (picked) scheme.onSurfaceVariant else scheme.primary.copy(alpha = 0.85f),
                        modifier = Modifier.padding(top = 3.dp).size(16.dp),
                    )
                }
            }
            PlatformBadge(source = pkg.source)
            StatusPill(text = statusLabel, tint = statusTint)
        }
        // 中部：来源圆点 + 取件码/运单号 + 更多菜单
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(sourceDotColor(pkg.source, scheme)),
            )
            if (picked) {
                Text(
                    text = if (signedTracking.isNotBlank()) "快递单号 $signedTracking" else "暂无快递单号",
                    style = TextStyle(
                        fontSize = 16.sp,
                        lineHeight = 22.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.Monospace,
                    ),
                    color = if (signedTracking.isNotBlank()) scheme.onSurface else scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            } else if (mainCode.isNotBlank()) {
                Text(
                    text = mainCode,
                    style = TextStyle(
                        fontSize = 24.sp,
                        lineHeight = 28.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 0.5.sp,
                    ),
                    color = if (picked) scheme.onSurfaceVariant else scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            } else {
                Text(
                    text = if (status == PickupUiStatus.UNSHIPPED) "等待商家发货" else "暂无单号",
                    style = AuiType.RowTitle,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
            }
            Box {
                IconButton(onClick = onMenuOpen, modifier = Modifier.size(AuiSize.Touch)) {
                    Icon(
                        Icons.Filled.MoreVert,
                        contentDescription = "更多操作",
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(AuiSize.IconAction),
                    )
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = onMenuDismiss) {
                    DropdownMenuItem(
                        text = { Text("查看物流") },
                        onClick = {
                            onMenuDismiss()
                            onOpenDetail()
                        },
                    )
                    if (copyLabel != null) {
                        DropdownMenuItem(
                            text = { Text(copyLabel) },
                            onClick = {
                                onMenuDismiss()
                                onCopy()
                            },
                        )
                    }
                    if (onFetchCode != null) {
                        DropdownMenuItem(
                            text = { Text("获取取件码") },
                            onClick = {
                                onMenuDismiss()
                                onFetchCode()
                            },
                        )
                    }
                    if (onMarkPicked != null && !picked && status != PickupUiStatus.UNSHIPPED) {
                        DropdownMenuItem(
                            text = { Text("标记已取") },
                            onClick = {
                                onMenuDismiss()
                                onMarkPicked()
                            },
                        )
                    }
                    if (onMarkWaiting != null && picked) {
                        DropdownMenuItem(
                            text = { Text("恢复待取件") },
                            onClick = {
                                onMenuDismiss()
                                onMarkWaiting()
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("删除") },
                        onClick = {
                            onMenuDismiss()
                            onDelete()
                        },
                    )
                }
            }
        }
        val meta = listOfNotNull(
            statusLabel.takeIf { status != PickupUiStatus.WAIT_PICKUP },
            pkg.station.takeIf { it.isNotBlank() },
            pkg.courier?.takeIf { it.isNotBlank() },
            formatPickupTime(pkg.arrivedAt),
        ).joinToString(" · ")
        if (meta.isNotBlank()) {
            Text(
                text = meta,
                style = AuiType.Meta,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 16.dp),
            )
        }
        // 底部：仅展示快递公司单号（平台订单号不展示）
        pkg.trackingNo?.takeIf { !picked && it.isNotBlank() && it != mainCode }?.let { trackingNo ->
            Text(
                text = "快递单号 $trackingNo",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 16.dp),
            )
        }
        // 查过菜鸟但还没取件码：标「暂未入库」，每天自动重查一次
        if (status == PickupUiStatus.WAIT_PICKUP &&
            pkg.codeCheckedAt != null &&
            !PickupGrouping.isValidPickupCode(pkg.code)
        ) {
            Text(
                text = "暂未入库 · 明天自动重查",
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 16.dp),
            )
        }
    }
}

/**
 * 订单来源平台徽标（淘宝 / 拼多多 / 短信 / 通知 …）：平台色圆点 + 描边小标签。
 *
 * 和右侧「状态胶囊」(StatusPill，全圆角 + 实心浅底) 在形状与配色上都区分开，
 * 也不抢商品标题的视觉层级 —— 一眼能分清「这是哪来的单」。
 */
@Composable
private fun PlatformBadge(source: PickupSource) {
    val scheme = MaterialTheme.colorScheme
    val accent = sourceDotColor(source, scheme)
    val shape = RoundedCornerShape(6.dp)
    Row(
        modifier = Modifier
            .clip(shape)
            .background(accent.copy(alpha = 0.10f))
            .border(1.dp, accent.copy(alpha = 0.45f), shape)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(accent),
        )
        Text(
            text = source.displayName,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = scheme.onSurface,
            maxLines = 1,
        )
    }
}

private fun sourceDotColor(source: PickupSource, scheme: androidx.compose.material3.ColorScheme): Color = when (source) {
    PickupSource.SMS -> scheme.primary
    PickupSource.NOTIFICATION -> scheme.tertiary
    PickupSource.MANUAL -> scheme.onSurfaceVariant
    PickupSource.PDD -> Color(0xFFE02E24)
    PickupSource.TAOBAO -> Color(0xFFFF5000)
    PickupSource.JD -> Color(0xFFE1251B)
    PickupSource.SF -> Color(0xFF3C3C3C)
}

private fun formatPickupTime(millis: Long): String {
    if (millis <= 0L) return ""
    return runCatching {
        val pattern = if (System.currentTimeMillis() - millis < 86_400_000L) "HH:mm" else "MM-dd HH:mm"
        SimpleDateFormat(pattern, Locale.getDefault()).format(Date(millis))
    }.getOrDefault("")
}
