package com.palmzzu.app.ui.sponsor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.palmzzu.app.AppGraph
import com.palmzzu.app.core.SponsorEndpoints
import com.palmzzu.app.domain.RedeemResult
import com.palmzzu.app.ui.components.GlassCard
import kotlinx.coroutines.launch

/**
 * 「我要赞助」：从关于页拆出来的独立页面。
 *
 * 关于页只讲「App 是什么、代码从哪来」；赞助是另一件事——自愿、与功能无关，
 * 单独一页才能把「钱用在哪、你会得到什么、怎么兑换」讲清楚，而不是塞在致谢后面。
 *
 * 视觉上给一个渐变主卡作为页首（全应用唯一一处大面积色块），其余信息仍用 GlassCard，
 * 保持与更多页/关于页同一套卡片语言；深浅色都只取主题角色色，不写死颜色。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SponsorScreen(onBack: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    val sponsorActive by AppGraph.sponsorCenter.isSponsor.collectAsStateWithLifecycle()
    val sponsorUntil by AppGraph.sponsorCenter.until.collectAsStateWithLifecycle()
    var redeemOpen by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { AppGraph.sponsorCenter.refresh() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("我要赞助") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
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
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SponsorHero()
            if (sponsorActive) SponsorStatusCard(sponsorUntil)
            UsageCard()
            TierCard()
            RightsCard()
            CtaSection(
                sponsorActive = sponsorActive,
                onOpenAfdian = { uriHandler.openUri(SponsorEndpoints.SPONSOR_PAGE) },
                onRedeem = { redeemOpen = true },
            )
            Text(
                text = "赞助所得归开发者个人，与上游作者及学校无关。默认下载源仍是 GitHub；" +
                    "国内镜像只同步同一版本，不早于、不优先。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            Spacer(Modifier.height(20.dp))
        }
    }

    if (redeemOpen) {
        SponsorRedeemDialog(onDismiss = { redeemOpen = false })
    }
}

/** 页首主卡：全页唯一一处渐变，负责把「为什么赞助」一句话说清 */
@Composable
private fun SponsorHero() {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(
                Brush.linearGradient(
                    listOf(
                        scheme.primaryContainer,
                        scheme.secondaryContainer,
                        scheme.tertiaryContainer,
                    ),
                ),
            ),
    ) {
        // 两枚半透明圆作背景纹样，与全局壁纸的圆角方块语言呼应，但不抢文字
        Canvas(Modifier.matchParentSize()) {
            drawCircle(
                color = scheme.primary.copy(alpha = 0.10f),
                radius = size.minDimension * 0.55f,
                center = Offset(size.width * 0.98f, size.height * -0.05f),
            )
            drawCircle(
                color = scheme.tertiary.copy(alpha = 0.14f),
                radius = size.minDimension * 0.40f,
                center = Offset(size.width * 0.02f, size.height * 1.02f),
            )
        }
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(scheme.surface.copy(alpha = 0.55f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.Favorite,
                        contentDescription = null,
                        tint = scheme.primary,
                        modifier = Modifier.size(26.dp),
                    )
                }
                Column {
                    Text(
                        text = "让好用的校园工具",
                        style = MaterialTheme.typography.titleMedium,
                        color = scheme.onPrimaryContainer,
                    )
                    Text(
                        text = "一直免费下去",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onPrimaryContainer,
                    )
                }
            }
            Text(
                text = "PalmZZU 永久免费开源，所有功能对所有人开放。赞助完全自愿，不影响任何功能。",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onPrimaryContainer.copy(alpha = 0.82f),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HeroChip("自愿")
                HeroChip("档位可选")
                HeroChip("无功能锁")
            }
        }
    }
}

@Composable
private fun HeroChip(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.45f))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

/** 已是赞助者时的状态条：只陈述事实，不做等级化表达 */
@Composable
private fun SponsorStatusCard(until: String?) {
    GlassCard(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                Icons.Filled.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Column(Modifier.weight(1f)) {
                Text("你已经是赞助者", style = MaterialTheme.typography.titleSmall)
                Text(
                    text = until?.let { "有效期至 $it" } ?: "处于赞助有效期内",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            SponsorBadge()
        }
    }
}

@Composable
private fun UsageCard() {
    GlassCard(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SectionTitle("赞助用在哪儿")
            Text(
                text = "不是买功能，也不是买优先处理——主要覆盖它继续存在和更新的成本。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            IconRow(
                icon = Icons.Filled.CloudDownload,
                title = "国内镜像与带宽",
                desc = "CNB 镜像仓的存储与下载流量",
            )
            IconRow(
                icon = Icons.Filled.Build,
                title = "开发与测试",
                desc = "构建环境、真机测试与接口联调",
            )
            IconRow(
                icon = Icons.Filled.DateRange,
                title = "长期维护",
                desc = "学校接口变化后的跟进与修复",
            )
        }
    }
}

@Composable
private fun TierCard() {
    GlassCard(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SectionTitle("三档支持（爱发电按月）")
            TierRow(
                price = "¥6.66",
                tagline = "交个朋友",
                perks = listOf("国内镜像更新，告别 GitHub 尴尬网速", "赞助者标识"),
            )
            TierDivider()
            TierRow(
                price = "¥13.14",
                tagline = "请胡同吃一顿茄煌饭",
                perks = listOf("含 ¥6.66 档全部内容", "项目 QQ 群", "群内反馈优先处理"),
            )
            TierDivider()
            TierRow(
                price = "¥20.26",
                tagline = "超大份水果捞",
                perks = listOf("含 ¥6.66 档全部内容", "富哥专属（详见爱发电页面）"),
            )
            Text(
                text = "爱发电按月计费是平台约束；兑换到 App 后，赞助者标识与国内镜像有效期 4 年，" +
                    "不受月度计费影响。档位内容以爱发电页面为准，请确认金额再支付。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun TierRow(price: String, tagline: String, perks: List<String>) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(Modifier.width(88.dp)) {
            Text(
                text = price,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = "/ 月",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(tagline, style = MaterialTheme.typography.titleSmall)
            perks.forEach { perk ->
                Text(
                    text = "· $perk",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun TierDivider() {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
}

@Composable
private fun RightsCard() {
    GlassCard(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SectionTitle("赞助者会得到")
            IconRow(
                icon = Icons.Filled.Star,
                title = "感谢标识",
                desc = "本页显示「赞助者」标识",
            )
            IconRow(
                icon = Icons.Filled.SystemUpdate,
                title = "国内镜像",
                desc = "更新默认走 CNB，国内下载更快；GitHub 不可达时也能更新",
            )
            Text(
                text = "App 内没有仅赞助者可见的功能；QQ 群等档位内容以爱发电页面为准。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun CtaSection(
    sponsorActive: Boolean,
    onOpenAfdian: () -> Unit,
    onRedeem: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Button(
            onClick = onOpenAfdian,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp),
        ) {
            Text("前往爱发电赞助", style = MaterialTheme.typography.titleSmall)
        }
        if (SponsorEndpoints.CLAIM_URL.isNotBlank()) {
            OutlinedButton(
                onClick = onRedeem,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp),
            ) {
                Text(
                    text = if (sponsorActive) "已兑换 · 重新输入订单号" else "我已赞助 · 兑换订单号",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
    )
}

@Composable
private fun IconRow(icon: ImageVector, title: String, desc: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        }
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = desc,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * 「赞助者」标识。
 *
 * 只表明"此人赞助过"，不带来任何功能差异；颜色沿用主色而非金色之类，
 * 避免把它做成等级感的东西。
 */
@Composable
private fun SponsorBadge() {
    Text(
        text = "赞助者",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

/**
 * 兑换弹窗：订单号 → 服务端校验 → 写入 4 年有效期。
 *
 * 只有服务端明确回 `ok` 才关到「完成」态；任何失败都留在输入态，用户可改可退。
 * 弹窗内不提示"订单号是否存在"的细节，与服务端一致。
 */
@Composable
private fun SponsorRedeemDialog(onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val redeeming by AppGraph.sponsorCenter.redeeming.collectAsStateWithLifecycle()
    val result by AppGraph.sponsorCenter.lastResult.collectAsStateWithLifecycle()
    var input by remember { mutableStateOf("") }

    val done = result is RedeemResult.Ok

    AlertDialog(
        onDismissRequest = {
            if (!redeeming) {
                AppGraph.sponsorCenter.clearResult()
                onDismiss()
            }
        },
        title = { Text(if (done) "兑换成功" else "输入赞助订单号") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!done) {
                    Text(
                        text = "订单号在爱发电「我的 → 赞助记录」里查看。订单号等同凭据，请勿公开。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = input,
                        onValueChange = { raw -> input = raw.filterNot { it.isWhitespace() } },
                        singleLine = true,
                        enabled = !redeeming,
                        label = { Text("订单号") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                result?.let { hint ->
                    Text(
                        text = describe(hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (hint is RedeemResult.Ok) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.error
                        },
                    )
                }
            }
        },
        confirmButton = {
            if (done) {
                TextButton(
                    onClick = {
                        AppGraph.sponsorCenter.clearResult()
                        onDismiss()
                    },
                ) { Text("完成") }
            } else {
                TextButton(
                    enabled = !redeeming && input.length >= 8,
                    onClick = { scope.launch { AppGraph.sponsorCenter.redeem(input) } },
                ) { Text(if (redeeming) "兑换中…" else "兑换") }
            }
        },
        dismissButton = {
            if (!done) {
                TextButton(
                    enabled = !redeeming,
                    onClick = {
                        AppGraph.sponsorCenter.clearResult()
                        onDismiss()
                    },
                ) { Text("取消") }
            }
        },
    )
}

private fun describe(result: RedeemResult): String = when (result) {
    is RedeemResult.Ok -> "已确认，有效期至 ${result.until}。"
    RedeemResult.NotFound -> "未找到该订单号。刚赞助的话，请等一两分钟再试。"
    RedeemResult.InvalidInput -> "订单号看起来不完整，请检查后重试。"
    RedeemResult.Network -> "网络或服务暂不可用，请稍后再试。"
    RedeemResult.NotEnabled -> "该功能尚未开放。"
}
