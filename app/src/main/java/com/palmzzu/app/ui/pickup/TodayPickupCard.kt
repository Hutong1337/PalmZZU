package com.palmzzu.app.ui.pickup

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.palmzzu.app.AppGraph
import com.palmzzu.app.domain.pickup.PickupGrouping
import com.palmzzu.app.domain.pickup.PickupUiStatus
import com.palmzzu.app.ui.components.AuiType
import com.palmzzu.app.ui.components.GlassCard
import com.palmzzu.app.ui.components.StatusPill
import com.palmzzu.app.ui.theme.AuiSize
import com.palmzzu.app.ui.theme.AuiSpacing
import kotlinx.coroutines.launch

/**
 * 首页「今日」的快递取件组件卡片（主入口）。
 *
 * 有待取件：计数 + 最近 1–2 条（同驿站不重复，驿站 + 取件码）；无数据：引导文案。
 * 整卡点击进快递取件页；回前台时刷一次本地提取（短信，如有权限），不走平台同步的节流。
 */
@Composable
fun TodayPickupCard(
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val packages by AppGraph.pickupRepository.packages.collectAsStateWithLifecycle()
    val unseenArrivalIds by AppGraph.pickupRepository.unseenArrivalIds.collectAsStateWithLifecycle()
    val waitingCount = remember(packages) { PickupGrouping.waitingCount(packages) }
    val recent = remember(packages) { PickupGrouping.recentWaiting(packages, limit = 2) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        val sms = runCatching {
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) ==
                PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        scope.launch {
            AppGraph.pickupRepository.load()
            AppGraph.pickupRepository.refreshLocal(sms)
        }
        scope.launch { runCatching { AppGraph.pickupRepository.refreshPlatforms(force = false) } }
    }

    GlassCard(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen),
    ) {
        Column(
            modifier = Modifier.padding(AuiSpacing.Card),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    Icons.Filled.Inventory2,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(AuiSize.IconAction),
                )
                Text(
                    text = "快递取件",
                    style = AuiType.CardTitle,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                if (waitingCount > 0) {
                    StatusPill(text = "待取件 $waitingCount", tint = MaterialTheme.colorScheme.primary)
                    if (unseenArrivalIds.isNotEmpty()) {
                        Box(
                            Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.error),
                        )
                    }
                } else {
                    Text(
                        text = "暂无待取件",
                        style = AuiType.Meta,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(AuiSize.IconChevron),
                )
            }
            if (recent.isEmpty()) {
                Text(
                    text = "复制取件通知或短信里的取件码，开启本地提取或登录快递账号后会自动出现在这里",
                    style = AuiType.Meta,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                recent.forEach { pkg ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                        )
                        Text(
                            text = pkg.station.ifBlank { pkg.source.displayName },
                            style = AuiType.Meta,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = pkg.code,
                            style = TextStyle(
                                fontSize = 15.sp,
                                lineHeight = 18.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                val pickedCount = remember(packages) { PickupGrouping.pickedCount(packages) }
                if (pickedCount > 0 && recent.isEmpty()) {
                    Spacer(Modifier.size(2.dp))
                }
            }
        }
    }
}
