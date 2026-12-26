package com.palmzzu.app.ui.xuexitong

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.School
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.palmzzu.app.data.amap.AmapShortLinkResolver
import com.palmzzu.app.data.location.DeviceLocationSource
import com.palmzzu.app.domain.NavParseResult
import com.palmzzu.app.domain.NavPoint
import com.palmzzu.app.domain.xuexitong.DeviceLocationResult
import com.palmzzu.app.domain.xuexitong.SignActivity
import com.palmzzu.app.domain.xuexitong.SignCourse
import com.palmzzu.app.domain.xuexitong.SignFlowResult
import com.palmzzu.app.domain.xuexitong.SignKind
import com.palmzzu.app.domain.xuexitong.SignPlace
import com.palmzzu.app.domain.xuexitong.SignSessionState
import com.palmzzu.app.domain.xuexitong.SignStopReason
import com.palmzzu.app.domain.xuexitong.SignVerdict
import com.palmzzu.app.domain.xuexitong.XuexitongSignRules
import kotlinx.coroutines.launch
import com.palmzzu.app.ui.components.AuiDialog
import com.palmzzu.app.ui.components.AuiEmptyState
import com.palmzzu.app.ui.components.AuiError
import com.palmzzu.app.ui.components.AuiFilterChip
import com.palmzzu.app.ui.components.AuiLoading
import com.palmzzu.app.ui.components.AuiSegmented
import com.palmzzu.app.ui.components.AuiSwitchRow
import com.palmzzu.app.ui.components.AuiTopBar
import com.palmzzu.app.ui.components.AuiTopBarAction
import com.palmzzu.app.ui.components.AuiType
import com.palmzzu.app.ui.components.GlassCard
import com.palmzzu.app.ui.components.StatusPill
import com.palmzzu.app.ui.theme.AuiRadius
import com.palmzzu.app.ui.theme.AuiSpacing

/**
 * 学习通定位签到页（路由 `xuexitong_sign`，非 tab 子页）。
 *
 * 唯一入口：更多 → 校园服务 → 学习通签到。结构：
 * 1. 「今日签到」发现区：拉课程 → 选课 → 今日签到活动 → 点选自动填入并取签到要求；
 * 2. 签到信息卡：方式（提交位置 / 不提交位置）、签到要求解析、位置区（获取当前位置 /
 *    粘贴高德链接或坐标 / 常用地点与上次成功位置一键填入 / 手动改纬度经度与本机备注）、
 *    可折叠手动输入活动与课程 ID、坐标抖动开关（默认 ±8 米）；
 *    系统定位与高德坐标都会换算成学习通要的 BD-09，只会帮用户填表，不会自动提交；
 * 3. 结果卡：只认服务器回包 + 学习通个人考勤核验结论（CONFIRMED / UNCONFIRMED / ALREADY / FAILED），
 *    UNCONFIRMED 明确写「不算签上」；签到前必弹二次确认。
 * 定位权限只在点「获取当前位置」时申请前台权限、仅用于本次签到；不写死学校坐标；
 * 未连接 / 失效 / 会话缺字段只引导去「作业系统 → 学习通」重登。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun XuexitongSignScreen(
    onBack: () -> Unit,
    onOpenHomework: () -> Unit,
    vm: XuexitongSignViewModel = viewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val locationSource = remember(context) { DeviceLocationSource(context.applicationContext) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.onForeground() }

    // 定位协程挂在当前页面的 rememberCoroutineScope 上：退出页面自动取消，底层请求也会跟着取消。
    fun locateNow() {
        if (vm.state.value.locating) return
        vm.beginLocating()
        scope.launch {
            try {
                when (val result = locationSource.currentLocation()) {
                    is DeviceLocationResult.Ok -> vm.applyDeviceFix(result.fix)
                    is DeviceLocationResult.Failed -> vm.setLocationError(result.message)
                }
            } finally {
                vm.finishLocating()
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) locateNow() else vm.setLocationPermissionDenied()
    }

    val requestLocation = {
        if (DeviceLocationSource.hasLocationPermission(context)) {
            locateNow()
        } else {
            permissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                ),
            )
        }
    }

    val openAppSettings = {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                    .setData(Uri.fromParts("package", context.packageName, null))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
        Unit
    }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            AuiTopBar(
                title = "学习通签到",
                onBack = onBack,
                actions = {
                    if (state.sessionState == SignSessionState.READY) {
                        AuiTopBarAction(
                            icon = Icons.Filled.Refresh,
                            contentDescription = "刷新课程与活动",
                            onClick = vm::refreshAll,
                        )
                    }
                },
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
            when (state.sessionState) {
                SignSessionState.NOT_CONNECTED -> SignGuideCard(
                    title = "还没连接学习通",
                    icon = Icons.Filled.School,
                    description = "登录在「作业系统」里完成：选择学习通并登录后，这里会自动带上签到会话。" +
                        "只保存会话 Cookie，不保存账号密码。",
                    actionText = "去作业系统登录学习通",
                    onAction = onOpenHomework,
                )

                SignSessionState.EXPIRED -> SignGuideCard(
                    title = "学习通登录已失效",
                    icon = Icons.Filled.Lock,
                    description = "签到流程中学习通要求重新登录。请到「作业系统 → 学习通」重新登录一次，回到这里会自动刷新。",
                    actionText = "去作业系统登录学习通",
                    onAction = onOpenHomework,
                )

                SignSessionState.INCOMPLETE -> SignGuideCard(
                    title = "签到会话缺少必要字段",
                    icon = Icons.Filled.Lock,
                    description = "当前保存的学习通会话里没有签到需要的身份字段（_uid / fid）。" +
                        "请到「作业系统 → 学习通」退出后重新登录一次，再回到这里。",
                    actionText = "去作业系统登录学习通",
                    onAction = onOpenHomework,
                )

                SignSessionState.READY -> {
                    ReadyCard()
                    DiscoveryCard(state = state, vm = vm)
                    TargetCard(
                        state = state,
                        vm = vm,
                        onRequestLocation = requestLocation,
                        onOpenSettings = openAppSettings,
                    )
                    state.result?.let { ResultCard(it) }
                    Text(
                        text = "只支持定位签到，其他类型请在学习通 App 内完成；「获取当前位置」只在你点击后申请前台定位权限，" +
                            "坐标按学习通使用的百度坐标（BD-09）换算；签到地址按最终坐标自动解析为街道地址，结果以学习通个人考勤为准。",
                        style = AuiType.Meta,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }
            Spacer(Modifier.height(28.dp))
        }
    }

    if (state.showConfirm && state.sessionState == SignSessionState.READY) {
        ConfirmSignDialog(
            state = state,
            onDismiss = vm::dismissConfirm,
            onConfirm = vm::confirmSubmit,
        )
    }
}

@Composable
private fun SignGuideCard(
    title: String,
    description: String,
    actionText: String,
    onAction: () -> Unit,
    icon: ImageVector,
) {
    GlassCard(Modifier.fillMaxWidth()) {
        AuiEmptyState(
            title = title,
            icon = icon,
            description = description,
            actionText = actionText,
            onAction = onAction,
        )
    }
}

@Composable
private fun ReadyCard() {
    GlassCard(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StatusPill(text = "已连接", withDot = true)
            Text(
                text = "签到会话已就绪",
                style = AuiType.Meta,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "仅定位签到",
                style = AuiType.Meta,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// ───────────────────────── 发现区：课程 / 活动 ─────────────────────────

@Composable
private fun DiscoveryCard(state: XuexitongSignUiState, vm: XuexitongSignViewModel) {
    GlassCard(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "今日签到",
                        style = AuiType.CardTitle,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "先选课程，再看这门课的签到活动",
                        style = AuiType.Meta,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (state.coursesLoaded && !state.coursesLoading) {
                    TextButton(onClick = vm::loadCourses) {
                        Text("刷新课程", style = AuiType.Button)
                    }
                }
            }

            when {
                state.coursesLoading -> AuiLoading(message = "正在拉取课程…")

                state.coursesError != null -> AuiError(
                    title = "拉取课程失败",
                    message = state.coursesError,
                    onRetry = vm::loadCourses,
                )

                !state.coursesLoaded -> TextButton(onClick = vm::loadCourses) {
                    Text("拉取我的课程", style = AuiType.Button)
                }

                state.courses.isEmpty() -> Text(
                    text = "没有拉到课程，可能当前账号没有课程或接口有变；可在下方展开「手动输入」填活动/课程 ID。",
                    style = AuiType.Meta,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                else -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        state.courses.forEach { course ->
                            AuiFilterChip(
                                text = courseChipLabel(course),
                                selected = state.selectedCourse.let {
                                    it != null && it.courseId == course.courseId && it.classId == course.classId
                                },
                                onClick = { vm.selectCourse(course) },
                            )
                        }
                    }
                    val selected = state.selectedCourse
                    if (selected != null) {
                        ActivitiesSection(state = state, course = selected, vm = vm)
                    } else {
                        Text(
                            text = "点一门课查看它的签到活动",
                            style = AuiType.Meta,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ActivitiesSection(
    state: XuexitongSignUiState,
    course: SignCourse,
    vm: XuexitongSignViewModel,
) {
    val courseName = course.name.ifBlank { "已选课程" }
    when {
        state.activitiesLoading -> AuiLoading(message = "正在查询「$courseName」的签到活动…")

        state.activitiesError != null -> AuiError(
            title = "查询活动失败",
            message = state.activitiesError,
            onRetry = vm::reloadActivities,
        )

        state.activities.isEmpty() -> Text(
            text = "「$courseName」暂时没有签到活动。",
            style = AuiType.Meta,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        else -> {
            Text(
                text = "「$courseName」的签到活动",
                style = AuiType.RowTitle,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val pickedId = XuexitongSignRules.parseManualInput(state.activeId).activeId
                state.activities.forEach { activity ->
                    ActivityRow(
                        activity = activity,
                        selected = pickedId == activity.id,
                        onClick = { vm.pickActivity(activity) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ActivityRow(
    activity: SignActivity,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(AuiRadius.Button)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) scheme.primary.copy(alpha = 0.12f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = activity.title.ifBlank { "签到活动 ${activity.id}" },
                style = AuiType.RowTitle,
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val meta = buildList {
                add("ID ${activity.id}")
                if (activity.timeText.isNotBlank()) add(activity.timeText)
            }.joinToString(" · ")
            Text(
                text = meta,
                style = AuiType.Meta,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        val lifecycleLabel = XuexitongSignRules.activityLifecycleLabel(activity.status)
        if (lifecycleLabel.isNotBlank()) {
            StatusPill(
                text = lifecycleLabel,
                tint = scheme.onSurfaceVariant,
            )
        }
        Text(
            text = if (selected) "已选" else "选它",
            style = AuiType.Meta,
            color = if (selected) scheme.primary else scheme.onSurfaceVariant,
        )
    }
}

private fun courseChipLabel(course: SignCourse): String {
    val name = course.name.ifBlank { "课程 ${course.courseId}" }
    return if (course.teacher.isBlank()) name else "$name · ${course.teacher}"
}

// ───────────────────────── 签到信息卡 ─────────────────────────

@Composable
private fun TargetCard(
    state: XuexitongSignUiState,
    vm: XuexitongSignViewModel,
    onRequestLocation: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var showPasteDialog by remember { mutableStateOf(false) }
    var showSavePlaceDialog by remember { mutableStateOf(false) }
    GlassCard(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "签到信息",
                    style = AuiType.CardTitle,
                    color = scheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                val inferred = state.inferredKind
                if (inferred != null) {
                    StatusPill(
                        text = inferred.label,
                        tint = if (inferred.isLocation) scheme.primary else scheme.error,
                    )
                }
            }

            if (state.activeInfoLoading) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                        color = scheme.primary,
                    )
                    Text("正在读取签到要求…", style = AuiType.Meta, color = scheme.onSurfaceVariant)
                }
            }
            state.activeInfoMessage?.let { message ->
                Text(
                    text = message,
                    style = AuiType.Meta,
                    color = if (state.activeInfoError) scheme.error else scheme.onSurfaceVariant,
                )
            }

            AuiSegmented(
                options = listOf("位置签到 · 提交位置", "位置签到 · 不提交位置"),
                selectedIndex = if (state.kind == SignKind.LOCATION_SUBMIT) 0 else 1,
                onSelect = { index ->
                    vm.setKind(if (index == 0) SignKind.LOCATION_SUBMIT else SignKind.LOCATION_NO_SUBMIT)
                },
            )

            if (state.kind == SignKind.LOCATION_SUBMIT) {
                LocationInputSection(
                    state = state,
                    vm = vm,
                    onRequestLocation = onRequestLocation,
                    onOpenSettings = onOpenSettings,
                    onPasteClick = { showPasteDialog = true },
                    onSaveClick = { showSavePlaceDialog = true },
                )
                AuiSwitchRow(
                    title = "坐标抖动",
                    subtitle = "提交前在约 ±8 米内微调坐标，默认开启",
                    checked = state.jitter,
                    onCheckedChange = vm::setJitter,
                )
            } else {
                Text(
                    text = "位置签到（不提交位置）只提交活动 / 课程 / 班级 ID，不带坐标与地址。",
                    style = AuiType.Meta,
                    color = scheme.onSurfaceVariant,
                )
            }

            if (!state.hasTarget && !state.showManual) {
                Text(
                    text = "从上方选一条签到活动，或展开下方「手动输入」填写活动 / 课程 / 班级 ID；" +
                        "坐标可点「获取当前位置」或「粘贴高德位置」。",
                    style = AuiType.Meta,
                    color = scheme.onSurfaceVariant,
                )
            } else if (state.hasTarget && !state.showManual) {
                TargetSummary(state = state)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = vm::toggleManual) {
                    Text(
                        text = if (state.showManual) "收起手动输入" else "手动输入 / 粘贴链接",
                        style = AuiType.Button,
                    )
                    Icon(
                        imageVector = if (state.showManual) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            if (state.showManual) {
                OutlinedTextField(
                    value = state.activeId,
                    onValueChange = vm::setActiveId,
                    label = { Text("活动 ID（可粘贴分享链接）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = state.courseId,
                        onValueChange = vm::setCourseId,
                        label = { Text("课程 ID") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = state.classId,
                        onValueChange = vm::setClassId,
                        label = { Text("班级 ID") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            state.inputError?.let { error ->
                Text(
                    text = error,
                    style = AuiType.Meta,
                    color = scheme.error,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextButton(
                    onClick = vm::fetchRequirement,
                    enabled = state.hasTarget && !state.activeInfoLoading,
                ) {
                    Text(
                        text = if (state.activeInfoLoading) "读取中…" else "读取签到要求",
                        style = AuiType.Button,
                    )
                }
                Spacer(Modifier.weight(1f))
                Button(
                    onClick = vm::requestConfirm,
                    enabled = state.hasTarget && !state.submitting && !state.activeInfoLoading,
                    shape = RoundedCornerShape(AuiRadius.Button),
                ) {
                    Text(if (state.submitting) "签到中…" else "签到", style = AuiType.Button)
                }
            }
        }
    }

    if (showPasteDialog) {
        PasteLocationDialog(
            onDismiss = { showPasteDialog = false },
            onPicked = { point ->
                vm.applyPastedPoint(point)
                showPasteDialog = false
            },
        )
    }
    if (showSavePlaceDialog) {
        SavePlaceDialog(
            defaultLabel = state.address.trim().ifBlank { "常用地点" }.take(20),
            onDismiss = { showSavePlaceDialog = false },
            onConfirm = { label ->
                vm.saveCurrentPlace(label)
                showSavePlaceDialog = false
            },
        )
    }
}

@Composable
private fun LocationInputSection(
    state: XuexitongSignUiState,
    vm: XuexitongSignViewModel,
    onRequestLocation: () -> Unit,
    onOpenSettings: () -> Unit,
    onPasteClick: () -> Unit,
    onSaveClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val canSave = XuexitongSignRules.isValidCoordinate(state.latitude, state.longitude)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "签到位置（学习通使用百度坐标 BD-09）",
            style = AuiType.RowTitle,
            color = scheme.onSurface,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = onRequestLocation,
                enabled = !state.locating,
                shape = RoundedCornerShape(AuiRadius.Button),
                modifier = Modifier.weight(1f),
            ) {
                if (state.locating) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                        color = scheme.onPrimary,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("定位中…", style = AuiType.Button)
                } else {
                    Text("获取当前位置", style = AuiType.Button)
                }
            }
            OutlinedButton(
                onClick = onPasteClick,
                enabled = !state.locating,
                shape = RoundedCornerShape(AuiRadius.Button),
                modifier = Modifier.weight(1f),
            ) {
                Text("粘贴高德位置", style = AuiType.Button)
            }
        }
        state.locationNote?.let { note ->
            Text(
                text = note,
                style = AuiType.Meta,
                color = if (state.locationNoteError) scheme.error else scheme.primary,
            )
        }
        if (state.locationPermissionDenied) {
            TextButton(onClick = onOpenSettings) {
                Text("去系统设置开启定位权限", style = AuiType.Button)
            }
        }
        Text(
            text = "系统定位与高德坐标都会自动换算成学习通要的 BD-09；拒绝定位权限也能用粘贴或手动填。",
            style = AuiType.Meta,
            color = scheme.onSurfaceVariant,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = state.latitude,
                onValueChange = vm::setLatitude,
                label = { Text("纬度（BD-09）") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = state.longitude,
                onValueChange = vm::setLongitude,
                label = { Text("经度（BD-09）") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
        }
        OutlinedTextField(
            value = state.address,
            onValueChange = vm::setAddress,
            label = { Text("地点备注（仅本机用，可留空）") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = "备注只在本机保存和显示；提交给学习通的地址会按最终坐标自动解析为街道地址，与学习通 App 一致。",
            style = AuiType.Meta,
            color = scheme.onSurfaceVariant,
        )
        TextButton(
            onClick = onSaveClick,
            enabled = canSave && !state.locating,
        ) {
            Text("保存为常用地点", style = AuiType.Button)
        }
        if (state.lastPlace != null || state.savedPlaces.isNotEmpty()) {
            Text(
                text = "常用地点 / 上次成功位置（仅本机保存）",
                style = AuiType.RowTitle,
                color = scheme.onSurface,
            )
            state.lastPlace?.let { place ->
                SavedPlaceRow(
                    title = "上次成功 · ${place.label.ifBlank { "签到位置" }}",
                    place = place,
                    onApply = { vm.applySavedPlace(place) },
                    onDelete = vm::clearLastPlace,
                )
            }
            state.savedPlaces.forEach { place ->
                SavedPlaceRow(
                    title = place.label.ifBlank { "常用地点" },
                    place = place,
                    onApply = { vm.applySavedPlace(place) },
                    onDelete = { vm.deleteSavedPlace(place.id) },
                )
            }
        }
    }
}

@Composable
private fun SavedPlaceRow(
    title: String,
    place: SignPlace,
    onApply: () -> Unit,
    onDelete: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = AuiType.Meta,
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val meta = buildString {
                append(place.latitude).append(", ").append(place.longitude)
                if (place.address.isNotBlank()) append(" · ").append(place.address)
            }
            Text(
                text = meta,
                style = AuiType.Meta,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        TextButton(onClick = onApply) { Text("填入", style = AuiType.Button) }
        TextButton(onClick = onDelete) {
            Text("删除", style = AuiType.Button, color = scheme.error)
        }
    }
}

@Composable
private fun PasteLocationDialog(
    onDismiss: () -> Unit,
    onPicked: (NavPoint) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var raw by remember { mutableStateOf("") }
    var parsing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    AuiDialog(onDismissRequest = { if (!parsing) onDismiss() }) {
        Text("粘贴高德位置", style = AuiType.CardTitle)
        Text(
            text = "高德地图里搜到签到地点 → 点「分享」→「复制链接」，整段内容直接粘贴，短链会自动联网展开；" +
                "也可以粘贴高德坐标，如 34.817,113.531 或 113.531,34.817，两种顺序都能识别。",
            style = AuiType.Meta,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp),
        )
        OutlinedTextField(
            value = raw,
            onValueChange = {
                raw = it
                error = null
            },
            label = { Text("高德分享链接 / 坐标") },
            minLines = 3,
            maxLines = 5,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp),
        )
        Text(
            text = "填入前会把高德坐标（GCJ-02）换算成学习通使用的百度坐标（BD-09）；" +
                "纯坐标默认按高德坐标处理，百度地图坐标请直接手动填纬度/经度。",
            style = AuiType.Meta,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp),
        )
        error?.let {
            Text(
                text = it,
                style = AuiType.Meta,
                color = scheme.error,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TextButton(
                onClick = onDismiss,
                enabled = !parsing,
                modifier = Modifier.weight(1f),
            ) { Text("取消") }
            Button(
                onClick = {
                    if (parsing) return@Button
                    parsing = true
                    error = null
                    scope.launch {
                        when (val r = AmapShortLinkResolver.resolve(raw)) {
                            is NavParseResult.Ok -> onPicked(r.point)
                            is NavParseResult.Failed -> error = r.reason
                        }
                        parsing = false
                    }
                },
                enabled = raw.isNotBlank() && !parsing,
                modifier = Modifier.weight(1f),
            ) {
                Text(if (parsing) "解析中…" else "换算并填入")
            }
        }
    }
}

@Composable
private fun SavePlaceDialog(
    defaultLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var label by remember { mutableStateOf(defaultLabel) }
    AuiDialog(onDismissRequest = onDismiss) {
        Text("保存为常用地点", style = AuiType.CardTitle)
        Text(
            text = "只保存在本机，下次可一键填入；不会自动提交签到。",
            style = AuiType.Meta,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp),
        )
        OutlinedTextField(
            value = label,
            onValueChange = { if (it.length <= 20) label = it },
            label = { Text("地点名称（最多 20 字）") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TextButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("取消") }
            Button(
                onClick = { onConfirm(label) },
                enabled = label.isNotBlank(),
                modifier = Modifier.weight(1f),
            ) { Text("保存") }
        }
    }
}

@Composable
private fun TargetSummary(state: XuexitongSignUiState) {
    val activeId = XuexitongSignRules.parseManualInput(state.activeId).activeId
    val course = state.selectedCourse
    val sameCourse = course != null &&
        course.courseId == state.courseId.trim() && course.classId == state.classId.trim()
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SummaryRow("活动 ID", activeId)
        SummaryRow(
            label = "课程 / 班级",
            value = buildString {
                if (sameCourse && course != null && course.name.isNotBlank()) {
                    append(course.name).append(" · ")
                }
                append("课程 ").append(state.courseId.trim())
                append(" / 班级 ").append(state.classId.trim())
            },
        )
        SummaryRow("签到方式", state.kind.label)
        if (state.kind != SignKind.LOCATION_SUBMIT) {
            SummaryRow("坐标", "不提交位置")
        }
    }
}

@Composable
private fun SummaryRow(label: String, value: String, valueColor: Color = MaterialTheme.colorScheme.onSurface) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            style = AuiType.Meta,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(72.dp),
        )
        Text(
            text = value,
            style = AuiType.Meta,
            color = valueColor,
            modifier = Modifier.weight(1f),
        )
    }
}

// ───────────────────────── 结果卡 ─────────────────────────

@Composable
private fun ResultCard(result: SignFlowResult) {
    val scheme = MaterialTheme.colorScheme
    GlassCard(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            when (result) {
                is SignFlowResult.Finished -> {
                    val tint = when (result.verdict) {
                        SignVerdict.CONFIRMED, SignVerdict.ALREADY -> scheme.primary
                        SignVerdict.UNCONFIRMED -> scheme.tertiary
                        SignVerdict.FAILED -> scheme.error
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        StatusPill(
                            text = XuexitongSignRules.verdictLabel(result.verdict),
                            tint = tint,
                            withDot = true,
                        )
                        Text(
                            text = "活动 ${result.activeId}",
                            style = AuiType.Meta,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        text = result.note,
                        style = AuiType.Body,
                        color = if (result.verdict == SignVerdict.FAILED) scheme.error else scheme.onSurface,
                    )
                    if (result.replyText.isNotBlank()) {
                        Text(
                            text = "服务器原话：${result.replyText.take(120)}",
                            style = AuiType.Meta,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        text = "个人考勤核验：签前=${statusLabel(result.statusBefore)} · 签后=${statusLabel(result.statusAfter)}",
                        style = AuiType.Meta,
                        color = scheme.onSurfaceVariant,
                    )
                }

                is SignFlowResult.Stopped -> {
                    val tint = if (result.reason == SignStopReason.RATE_LIMITED) scheme.tertiary else scheme.error
                    StatusPill(text = stopLabel(result.reason), tint = tint, withDot = true)
                    Text(text = result.message, style = AuiType.Body, color = scheme.onSurface)
                }

                is SignFlowResult.Rejected -> {
                    StatusPill(text = "未提交", tint = scheme.error, withDot = true)
                    Text(text = result.message, style = AuiType.Body, color = scheme.onSurface)
                }

                is SignFlowResult.Busy -> {
                    StatusPill(text = "提交中", tint = scheme.tertiary, withDot = true)
                    Text(text = result.message, style = AuiType.Body, color = scheme.onSurface)
                }
            }
        }
    }
}

private fun statusLabel(status: String): String = status.ifBlank { "未核到" }

private fun stopLabel(reason: SignStopReason): String = when (reason) {
    SignStopReason.NEED_LOGIN -> "需要重新登录"
    SignStopReason.ENDED -> "活动已结束"
    SignStopReason.RATE_LIMITED -> "被限流"
    SignStopReason.NETWORK -> "网络异常"
    SignStopReason.PARSE -> "回包异常"
    SignStopReason.NOT_READY -> "会话未就绪"
}

// ───────────────────────── 二次确认 ─────────────────────────

@Composable
private fun ConfirmSignDialog(
    state: XuexitongSignUiState,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val activeId = XuexitongSignRules.parseManualInput(state.activeId).activeId
    val course = state.selectedCourse
    val sameCourse = course != null &&
        course.courseId == state.courseId.trim() && course.classId == state.classId.trim()
    AuiDialog(onDismissRequest = onDismiss) {
        Text("确认提交定位签到？", style = AuiType.CardTitle)
        Column(
            modifier = Modifier.padding(top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            SummaryRow("活动 ID", activeId)
            SummaryRow(
                label = "课程 / 班级",
                value = buildString {
                    if (sameCourse && course != null && course.name.isNotBlank()) {
                        append(course.name).append(" · ")
                    }
                    append("课程 ").append(state.courseId.trim())
                    append(" / 班级 ").append(state.classId.trim())
                },
            )
            SummaryRow("签到方式", state.kind.label)
            if (state.kind == SignKind.LOCATION_SUBMIT) {
                SummaryRow("坐标（BD-09）", "${state.latitude.trim()}, ${state.longitude.trim()}")
                SummaryRow("签到地址", "按最终坐标自动解析街道地址")
                SummaryRow("本机备注（不上传）", XuexitongSignRules.normalizeAddress(state.address).ifBlank { "（无）" })
                SummaryRow("坐标抖动", if (state.jitter) "开启（约 ±8 米内微调）" else "关闭")
            } else {
                SummaryRow("位置", "不提交坐标与地址")
            }
        }
        Text(
            text = "提交后会真实写入学习通签到记录，无法撤销；提交后自动核对学习通个人考勤，核到已签到才算签上。",
            style = AuiType.Meta,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TextButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("取消") }
            Button(onClick = onConfirm, modifier = Modifier.weight(1f)) { Text("确认签到") }
        }
    }
}