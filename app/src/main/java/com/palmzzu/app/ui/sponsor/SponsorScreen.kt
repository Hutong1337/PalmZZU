package com.palmzzu.app.ui.sponsor

import android.animation.ValueAnimator
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.palmzzu.app.AppGraph
import com.palmzzu.app.core.SponsorEndpoints
import com.palmzzu.app.domain.RedeemResult
import com.palmzzu.app.domain.UiPrefs
import com.palmzzu.app.ui.components.GlassCard
import com.palmzzu.app.ui.components.SponsorBadge
import com.palmzzu.app.ui.components.SponsorLightCard
import com.palmzzu.app.ui.components.StaggerEnter
import com.palmzzu.app.ui.components.numberStyle
import com.palmzzu.app.ui.components.pressScale
import com.palmzzu.app.ui.theme.rememberEffectiveDark
import kotlinx.coroutines.launch

/**
 * 「我要赞助」：从关于页拆出来的独立页面，也是赞助者的「掌灯」中心。
 *
 * 未赞助：Hero → 赞助去向 → 三档 → 赞助者会得到 → 底部固定 CTA。
 * 已赞助：感谢 Hero → 签名卡 → 赞助者权益 → 支持去向 → 页脚（再次支持）。
 *
 * 视觉规则来自 design/实装交接报告：Hero 用 primaryContainer 纯色 + 两枚光斑，
 * 不用多色渐变；动效只做一次性入场与主按钮按压；数字统一等宽。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SponsorScreen(onBack: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    val sponsorActive by AppGraph.sponsorCenter.isSponsor.collectAsStateWithLifecycle()
    val sponsorUntil by AppGraph.sponsorCenter.until.collectAsStateWithLifecycle()
    val prefs by AppGraph.uiPrefsStore.flow.collectAsStateWithLifecycle(initialValue = UiPrefs())
    val dark = rememberEffectiveDark(prefs.darkMode)
    var redeemOpen by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { AppGraph.sponsorCenter.refresh() }

    val openAfdian = { uriHandler.openUri(SponsorEndpoints.SPONSOR_PAGE) }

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
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    // 未赞助时底部有固定 CTA 条，内容要留出可滚动余量
                    .padding(bottom = if (sponsorActive) 24.dp else 152.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (sponsorActive) {
                    StaggerEnter(0) { ThanksHero(sponsorUntil, dark) }
                    StaggerEnter(1) { SignatureCard(sponsorUntil) }
                    StaggerEnter(2) { SponsorPerksCard() }
                    StaggerEnter(3) { UsageCard("支持去向") }
                    StaggerEnter(4) { SponsorFooter(onOpenAfdian = openAfdian) }
                } else {
                    StaggerEnter(0) { SponsorHero(dark) }
                    StaggerEnter(1) { UsageCard("赞助用在哪儿") }
                    StaggerEnter(2) { TierCard() }
                    StaggerEnter(3) { RightsCard() }
                    StaggerEnter(4) { Footnote(Modifier.padding(horizontal = 4.dp)) }
                }
            }

            if (!sponsorActive) {
                StickyCtaBar(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .zIndex(1f),
                    onOpenAfdian = openAfdian,
                    onRedeem = { redeemOpen = true },
                )
            }
        }
    }

    if (redeemOpen) {
        SponsorRedeemDialog(onDismiss = { redeemOpen = false })
    }
}

/** 页首主卡：primaryContainer 纯色 + 两枚低透明光斑，深浅色只改光斑强度 */
@Composable
private fun GlowHero(dark: Boolean, content: @Composable ColumnScope.() -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(scheme.primaryContainer),
    ) {
        Canvas(Modifier.matchParentSize()) {
            drawCircle(
                color = scheme.primary.copy(alpha = if (dark) 0.22f else 0.14f),
                radius = size.minDimension * 0.55f,
                center = Offset(size.width * 0.98f, size.height * -0.05f),
            )
            drawCircle(
                color = scheme.tertiary.copy(alpha = if (dark) 0.24f else 0.16f),
                radius = size.minDimension * 0.40f,
                center = Offset(size.width * 0.02f, size.height * 1.02f),
            )
        }
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

@Composable
private fun SponsorHero(dark: Boolean) {
    val scheme = MaterialTheme.colorScheme
    GlowHero(dark) {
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

@Composable
private fun ThanksHero(until: String?, dark: Boolean) {
    val scheme = MaterialTheme.colorScheme
    GlowHero(dark) {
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
                    text = "感谢你点亮它",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onPrimaryContainer,
                )
                Text(
                    text = "PalmZZU 赞助者",
                    style = MaterialTheme.typography.titleMedium,
                    color = scheme.onPrimaryContainer,
                )
            }
        }
        Text(
            text = until?.let { "赞助者标识与国内镜像有效期至 $it" } ?: "你正处于赞助有效期内",
            style = numberStyle(MaterialTheme.typography.bodySmall),
            color = scheme.onPrimaryContainer.copy(alpha = 0.82f),
        )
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

/** 赞助者签名卡：全页唯一一张渐变描边卡 */
@Composable
private fun SignatureCard(until: String?) {
    SponsorLightCard(Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.Favorite,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = "PalmZZU 赞助者",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = until?.let { "有效期至 $it" } ?: "处于赞助有效期内",
                    style = numberStyle(MaterialTheme.typography.bodySmall),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            SponsorBadge()
        }
        HorizontalDivider(
            modifier = Modifier.padding(vertical = 2.dp),
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                Icons.Filled.Lightbulb,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = "专属主题「掌灯」可在外观设置中切换",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SponsorPerksCard() {
    GlassCard(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SectionTitle("赞助者权益")
            PerkRow(
                icon = Icons.Filled.CloudDownload,
                title = "国内镜像",
                desc = "更新默认走 CNB；GitHub 不可达时也能更新",
                pill = "已启用",
            )
            PerkRow(
                icon = Icons.Filled.Lightbulb,
                title = "专属主题",
                desc = "「掌灯」可在外观设置中切换",
                pill = null,
            )
        }
    }
}

@Composable
private fun PerkRow(
    icon: ImageVector,
    title: String,
    desc: String,
    pill: String?,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        IconBox(icon)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = desc,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (pill != null) StatusPill(pill)
    }
}

@Composable
private fun StatusPill(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

@Composable
private fun UsageCard(title: String) {
    GlassCard(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SectionTitle(title)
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
            SectionTitle("三档支持")
            TierRow(
                price = "¥6.66",
                tagline = "请胡同喝一杯奶茶",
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
                tagline = "请胡同吃一份超大份水果捞",
                perks = listOf("含 ¥6.66 档全部内容", "富哥专属（详见爱发电页面）"),
            )
            Text(
                text = "兑换到 App 后，赞助者标识与国内镜像有效期 4 年。" +
                    "档位内容以爱发电页面为准，请确认金额再支付。",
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
        Column(Modifier.widthIn(min = 88.dp)) {
            Text(
                text = price,
                style = numberStyle(MaterialTheme.typography.titleLarge),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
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
    // 与右侧文字列对齐：价格列最小宽 88dp + 间距 14dp
    HorizontalDivider(
        modifier = Modifier.padding(start = 102.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
    )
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
            IconRow(
                icon = Icons.Filled.Lightbulb,
                title = "专属主题",
                desc = "赞助后可在外观设置选用「掌灯」",
            )
            Text(
                text = "App 功能对所有人开放；专属主题与 QQ 群等属于感谢性内容，不影响功能。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SponsorFooter(onOpenAfdian: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TextButton(onClick = onOpenAfdian) {
            Text("再次支持（爱发电）")
        }
        Footnote(Modifier.fillMaxWidth())
    }
}

@Composable
private fun StickyCtaBar(
    modifier: Modifier,
    onOpenAfdian: () -> Unit,
    onRedeem: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(
                        scheme.surface.copy(alpha = 0f),
                        scheme.surface.copy(alpha = 0.96f),
                    ),
                ),
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = onOpenAfdian,
                interactionSource = interaction,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .pressScale(interaction),
            ) {
                Text("前往爱发电赞助", style = MaterialTheme.typography.titleSmall)
            }
            if (SponsorEndpoints.CLAIM_URL.isNotBlank()) {
                TextButton(
                    onClick = onRedeem,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(
                        text = "我已赞助 · 兑换订单号",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }
}

@Composable
private fun Footnote(modifier: Modifier = Modifier) {
    Text(
        text = "赞助所得归开发者个人，与上游作者及学校无关。默认下载源仍是 GitHub；" +
            "国内镜像只同步同一版本，不早于、不优先。",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
    )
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
private fun IconBox(icon: ImageVector) {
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
}

@Composable
private fun IconRow(icon: ImageVector, title: String, desc: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        IconBox(icon)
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
                if (done) {
                    RedeemSuccessBadge()
                } else {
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
                    modifier = Modifier.defaultMinSize(minWidth = 96.dp),
                ) {
                    if (redeeming) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("兑换中…")
                    } else {
                        Text("兑换")
                    }
                }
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

/** 兑换成功的徽标点亮：0.94→1 弹性，系统关闭动画时直接显示 */
@Composable
private fun RedeemSuccessBadge() {
    val animatorsEnabled = ValueAnimator.areAnimatorsEnabled()
    var target by remember { mutableStateOf(if (animatorsEnabled) 0.94f else 1f) }
    LaunchedEffect(Unit) {
        if (animatorsEnabled) target = 1f
    }
    val scale by animateFloatAsState(
        targetValue = target,
        animationSpec = spring(dampingRatio = 0.8f),
        label = "redeemSuccessBadge",
    )
    Box(
        modifier = Modifier
            .size(56.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Filled.Check,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(28.dp),
        )
    }
}

private fun describe(result: RedeemResult): String = when (result) {
    is RedeemResult.Ok -> "已确认，有效期至 ${result.until}。"
    RedeemResult.NotFound -> "未找到该订单号。刚赞助的话，请等一两分钟再试。"
    RedeemResult.InvalidInput -> "订单号看起来不完整，请检查后重试。"
    RedeemResult.Network -> "网络或服务暂不可用，请稍后再试。"
    RedeemResult.NotEnabled -> "该功能尚未开放。"
}
