package com.palmzzu.app.ui.debug

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.palmzzu.app.AppGraph
import com.palmzzu.app.domain.debug.DebugBoard
import com.palmzzu.app.domain.debug.DebugCatalog
import com.palmzzu.app.domain.debug.DebugModule
import com.palmzzu.app.domain.debug.DebugModuleState
import com.palmzzu.app.domain.debug.DebugOpResult
import com.palmzzu.app.domain.debug.DebugScenario
import com.palmzzu.app.domain.debug.DebugSnapshotMeta
import com.palmzzu.app.ui.components.AuiChip
import com.palmzzu.app.ui.components.AuiSectionTitle
import com.palmzzu.app.ui.components.AuiTopBar
import com.palmzzu.app.ui.components.GlassCard
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

private val TIME_FMT = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault())

/** 一次待确认的写操作（弹二次确认框，确认后才真正落盘）。 */
private class PendingAction(
    val title: String,
    val body: String,
    val confirmLabel: String,
    val execute: suspend () -> DebugOpResult,
)

/**
 * 调试页（仅解锁后可见）：测试数据种子 / 模块清空与还原 / 状态看板 / 隐藏入口 / 重启应用。
 *
 * 沿用 AUI 组件（AuiTopBar + GlassCard + AuiChip），随深浅色与页面背景自适应。
 * 所有数据读写都经 [AppGraph.debugRepository]；本页不直接碰 DataStore / Room。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DebugScreen(onBack: () -> Unit) {
    val repo = AppGraph.debugRepository
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    var board by remember { mutableStateOf<DebugBoard?>(null) }
    var busy by remember { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(0) }
    var expandedDs by remember { mutableStateOf<Set<String>>(emptySet()) }
    var pending by remember { mutableStateOf<PendingAction?>(null) }
    var result by remember { mutableStateOf<DebugOpResult?>(null) }

    LaunchedEffect(tick) {
        board = runCatching { repo.board() }.getOrNull()
    }

    fun run(action: PendingAction) {
        if (busy) return
        scope.launch {
            busy = true
            val r = runCatching { action.execute() }
                .getOrElse { e -> DebugOpResult(false, "操作失败：${e.message ?: e.javaClass.simpleName}") }
            busy = false
            result = r
            tick++
        }
    }

    fun confirmSeed(module: DebugModule, scenario: DebugScenario) {
        pending = PendingAction(
            title = "注入「${module.title}」测试数据？",
            body = "场景：${scenario.label}\n${scenario.desc}\n\n" +
                "将用调试数据覆盖当前模块数据；写入前会自动快照当前状态（每模块只保留最近 1 份，覆盖旧快照），" +
                "之后可在本页点「还原」恢复。",
            confirmLabel = "注入",
            execute = { repo.applySeed(module, scenario.id) },
        )
    }

    fun confirmClear(module: DebugModule) {
        pending = PendingAction(
            title = "清空「${module.title}」？",
            body = "将清空该模块当前数据；清空前会自动快照当前状态（覆盖旧快照），可在本页点「还原」恢复。",
            confirmLabel = "清空",
            execute = { repo.clearModule(module) },
        )
    }

    fun confirmRestore(module: DebugModule) {
        pending = PendingAction(
            title = "还原「${module.title}」？",
            body = "将把该模块恢复到最近一次注入前的快照，还原后快照会被清除。",
            confirmLabel = "还原",
            execute = { repo.restoreModule(module) },
        )
    }

    fun confirmRestoreAll() {
        pending = PendingAction(
            title = "全部还原？",
            body = "将把所有有快照的模块依次还原到注入前状态，还原后快照全部清除。",
            confirmLabel = "全部还原",
            execute = { repo.restoreAll() },
        )
    }

    Scaffold(
        topBar = {
            AuiTopBar(
                title = "调试",
                onBack = onBack,
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Spacer(Modifier.height(4.dp))

            // ── 顶部操作卡 ──────────────────────────────────────────────
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("调试入口已解锁", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "写入类操作直接写真实 DataStore / Room；每次写入前自动快照（每模块只留最近 1 份），可随时还原。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    repo.setUnlocked(false)
                                    Toast.makeText(
                                        context,
                                        "调试入口已隐藏（登录状态页连点标题 7 次可重新解锁）",
                                        Toast.LENGTH_LONG,
                                    ).show()
                                    onBack()
                                }
                            },
                        ) { Text("隐藏调试入口") }
                        OutlinedButton(onClick = { repo.restartApp() }) { Text("重启应用") }
                    }
                    val hasAnySnap = board?.modules?.any { it.snapshot.exists } == true
                    OutlinedButton(
                        onClick = { confirmRestoreAll() },
                        enabled = !busy && hasAnySnap,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("全部还原（有快照的模块）") }
                }
            }

            AuiSectionTitle("测试数据种子")
            val modules = board?.modules.orEmpty()
            if (modules.isEmpty()) {
                Text(
                    "读取中…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            for (m in modules) {
                ModuleCard(
                    state = m,
                    busy = busy,
                    onSeed = { sc -> confirmSeed(m.module, sc) },
                    onClear = { confirmClear(m.module) },
                    onRestore = { confirmRestore(m.module) },
                )
            }

            AuiSectionTitle(
                text = "状态看板",
                trailing = {
                    TextButton(onClick = { tick++ }, enabled = !busy) { Text("刷新") }
                },
            )
            val b = board
            if (b == null) {
                Text(
                    "读取中…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                SessionCard(b)
                TablesCard(b)
                DataStoreCard(
                    board = b,
                    expanded = expandedDs,
                    onToggle = { name ->
                        expandedDs = if (name in expandedDs) expandedDs - name else expandedDs + name
                    },
                )
                Text(
                    "看板生成于 ${TIME_FMT.format(Date(b.loadedAt))}；字符串类字段只显示长度，不显示内容。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline,
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    // ── 二次确认框 ──────────────────────────────────────────────────────
    pending?.let { action ->
        AlertDialog(
            onDismissRequest = { if (!busy) pending = null },
            title = { Text(action.title) },
            text = { Text(action.body) },
            confirmButton = {
                TextButton(
                    onClick = {
                        pending = null
                        run(action)
                    },
                    enabled = !busy,
                ) { Text(action.confirmLabel) }
            },
            dismissButton = {
                TextButton(onClick = { pending = null }, enabled = !busy) { Text("取消") }
            },
        )
    }

    // ── 结果提示 + 一键重启 ─────────────────────────────────────────────
    result?.let { res ->
        AlertDialog(
            onDismissRequest = { result = null },
            title = { Text(if (res.ok) "操作完成" else "操作失败") },
            text = {
                Text(
                    if (res.ok) {
                        "${res.message}\n\n数据已写入本机；建议重启应用，让全部界面与单例状态从磁盘重新加载。"
                    } else {
                        res.message
                    },
                )
            },
            confirmButton = {
                if (res.ok) {
                    TextButton(
                        onClick = {
                            result = null
                            repo.restartApp()
                        },
                    ) { Text("重启应用") }
                } else {
                    TextButton(onClick = { result = null }) { Text("知道了") }
                }
            },
            dismissButton = if (res.ok) {
                { TextButton(onClick = { result = null }) { Text("稍后") } }
            } else {
                null
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ModuleCard(
    state: DebugModuleState,
    busy: Boolean,
    onSeed: (DebugScenario) -> Unit,
    onClear: () -> Unit,
    onRestore: () -> Unit,
) {
    val module = state.module
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(module.title, style = MaterialTheme.typography.titleSmall)
                Text(
                    state.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    module.desc,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline,
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(0.dp),
            ) {
                for (sc in DebugCatalog.scenariosOf(module)) {
                    AuiChip(
                        text = sc.label,
                        onClick = { if (!busy) onSeed(sc) },
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onClear, enabled = !busy) { Text("清空本模块") }
                TextButton(onClick = onRestore, enabled = !busy && state.snapshot.exists) { Text("还原") }
            }
            Text(
                snapshotText(state.snapshot),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun snapshotText(meta: DebugSnapshotMeta): String {
    if (!meta.exists) return "快照：无（首次写入前自动创建）"
    return "快照：${TIME_FMT.format(Date(meta.savedAt))} · ${fmtBytes(meta.sizeBytes)}（点「还原」可恢复）"
}

private fun fmtBytes(bytes: Long): String = when {
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> String.format(Locale.getDefault(), "%.1f KB", bytes / 1024.0)
    else -> String.format(Locale.getDefault(), "%.2f MB", bytes / (1024.0 * 1024.0))
}

@Composable
private fun StatusDot(ok: Boolean) {
    val color = if (ok) Color(0xFF2E9E6B) else MaterialTheme.colorScheme.outline
    Box(
        Modifier
            .size(8.dp)
            .clip(CircleShape)
            .background(color),
    )
}

@Composable
private fun SessionCard(board: DebugBoard) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("会话状态", style = MaterialTheme.typography.titleSmall)
            for (s in board.sessions) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    StatusDot(s.ok)
                    Text(s.label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    Text(
                        s.detail,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (s.ok) Color(0xFF2E9E6B) else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun TablesCard(board: DebugBoard) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text("数据库表行数", style = MaterialTheme.typography.titleSmall)
            for (t in board.tables) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        t.table,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        t.rows.toString(),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    )
                }
            }
        }
    }
}

@Composable
private fun DataStoreCard(
    board: DebugBoard,
    expanded: Set<String>,
    onToggle: (String) -> Unit,
) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text("DataStore 摘要（已脱敏）", style = MaterialTheme.typography.titleSmall)
            Text(
                "只显示 key、类型与长度/计数，不显示任何字符串内容。点一行展开键列表。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (board.dataStores.isEmpty()) {
                Text("（还没生成 DataStore 文件）", style = MaterialTheme.typography.bodySmall)
            }
            for (ds in board.dataStores) {
                val open = ds.fileName in expanded
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onToggle(ds.fileName) }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = if (open) "收起" else "展开",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                    Column(Modifier.weight(1f)) {
                        Text(
                            ds.fileName,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        )
                        Text(
                            "${fmtBytes(ds.sizeBytes)} · ${ds.entries.size} 个键",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (open) {
                    if (ds.entries.isEmpty()) {
                        Text(
                            "（空）",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline,
                            modifier = Modifier.padding(start = 22.dp, bottom = 4.dp),
                        )
                    }
                    for (e in ds.entries.sortedBy { it.key }) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 22.dp, top = 2.dp, bottom = 2.dp),
                        ) {
                            Text(
                                e.key,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                "${e.kind.label} · ${e.detail}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}