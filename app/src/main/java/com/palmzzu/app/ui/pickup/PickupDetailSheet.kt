package com.palmzzu.app.ui.pickup

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.palmzzu.app.domain.pickup.PickupDetail
import com.palmzzu.app.domain.pickup.PickupPackage
import com.palmzzu.app.domain.pickup.PickupUiStatus
import com.palmzzu.app.domain.pickup.TrackPoint
import com.palmzzu.app.ui.components.AuiBottomSheet
import com.palmzzu.app.ui.components.AuiType
import com.palmzzu.app.ui.components.StatusPill

/**
 * 包裹物流详情弹层：无取件码/已签收/手动包裹点击后加载详情。
 * 自己不做缓存，失败给出下一步引导（去登录 / 去单号查询 / 重试）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PickupDetailSheet(
    pkg: PickupPackage,
    onDismiss: () -> Unit,
    onOpenAccounts: () -> Unit = {},
    onOpenSearch: () -> Unit = {},
    vm: PickupViewModel = viewModel(),
) {
    var loading by remember(pkg.id) { mutableStateOf(true) }
    var detail by remember(pkg.id) { mutableStateOf<PickupDetail?>(null) }
    var error by remember(pkg.id) { mutableStateOf<String?>(null) }
    var retry by remember(pkg.id) { mutableIntStateOf(0) }

    LaunchedEffect(pkg.id, retry) {
        loading = true
        error = null
        vm.fetchDetail(pkg) { result ->
            loading = false
            result.onSuccess { detail = it }.onFailure {
                val msg = it.message ?: "加载失败"
                error = msg
            }
        }
    }

    AuiBottomSheet(onDismissRequest = onDismiss) { dismiss ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "物流详情",
                    style = AuiType.CardTitle,
                    modifier = Modifier.weight(1f),
                )
                StatusPill(
                    text = pkg.source.displayName,
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
            Text(
                text = listOfNotNull(
                    (detail?.trackingNo?.takeIf { it.isNotBlank() } ?: pkg.trackingNo)?.takeIf { it.isNotBlank() },
                    (detail?.courier?.takeIf { it.isNotBlank() } ?: pkg.courier)?.takeIf { it.isNotBlank() },
                    pkg.station.takeIf { it.isNotBlank() },
                ).joinToString(" · ").ifBlank { pkg.id },
                style = AuiType.Meta,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            when {
                loading -> Row(
                    modifier = Modifier.padding(vertical = 22.dp).fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.size(10.dp))
                    Text("正在查询物流…", style = AuiType.Body, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                error != null -> Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val msg = error.orEmpty()
                    val guide = when {
                        msg.contains("登录") || msg.contains("失效") -> "先在账号页登录对应平台后再查看"
                        msg.contains("不支持") -> "当前包裹来源不支持直接查物流，可粘贴运单号到单号查询"
                        else -> msg
                    }
                    Text(guide, style = AuiType.Body, color = MaterialTheme.colorScheme.error)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { retry++ }) { Text("重试") }
                        if (msg.contains("登录") || msg.contains("失效")) {
                            TextButton(onClick = { dismiss(); onOpenAccounts() }) { Text("去登录") }
                        } else {
                            TextButton(onClick = { dismiss(); onOpenSearch() }) { Text("去单号查询") }
                        }
                    }
                }

                else -> {
                    val d = detail
                    if (d != null) {
                        if (!d.statusDesc.isNullOrBlank()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(MaterialTheme.shapes.medium)
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(
                                    Modifier.size(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
                                )
                                Text(
                                    text = d.statusDesc.orEmpty(),
                                    style = AuiType.RowTitle,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                        if (!d.sender.isNullOrBlank()) {
                            Text("寄件：${d.sender}", style = AuiType.Meta, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (!d.receiver.isNullOrBlank()) {
                            Text("收件：${d.receiver}", style = AuiType.Meta, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (d.tracks.isEmpty()) {
                            val unshipped = pkg.status == PickupUiStatus.UNSHIPPED ||
                                d.statusDesc.orEmpty().contains("待发货")
                            Text(
                                if (unshipped) {
                                    "商家尚未发货，发货后可查看物流轨迹"
                                } else {
                                    "暂无物流轨迹，稍后重试或到单号查询查看"
                                },
                                style = AuiType.Body,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 8.dp),
                            )
                        } else {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 420.dp)
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                d.tracks.forEachIndexed { index, point ->
                                    TrackRow(point = point, latest = index == 0)
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(2.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = dismiss) { Text("关闭") }
            }
        }
    }
}

@Composable
private fun TrackRow(point: TrackPoint, latest: Boolean) {
    val scheme = MaterialTheme.colorScheme
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (latest) scheme.primary else scheme.onSurfaceVariant.copy(alpha = 0.4f)),
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val text = listOf(point.opName, point.description).filter { it.isNotBlank() }.joinToString(" · ")
            Text(
                text = text.ifBlank { "物流更新" },
                style = AuiType.Body,
                color = if (latest) scheme.onSurface else scheme.onSurfaceVariant,
            )
            if (point.time.isNotBlank()) {
                Text(point.time, style = AuiType.Meta, color = scheme.onSurfaceVariant)
            }
        }
    }
}