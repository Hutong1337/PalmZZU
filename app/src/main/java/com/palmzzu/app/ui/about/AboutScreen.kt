package com.palmzzu.app.ui.about

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.palmzzu.app.AppGraph
import com.palmzzu.app.BuildConfig
import com.palmzzu.app.core.SponsorEndpoints
import com.palmzzu.app.domain.RedeemResult
import com.palmzzu.app.ui.components.GlassCard
import kotlinx.coroutines.launch

/** 本仓库地址：与客户端三源地址共用一处定义（core/UpdateEndpoints.kt） */
private val REPO_URL = com.palmzzu.app.core.UpdateEndpoints.REPO_URL

/** 作者主页 */
private const val AUTHOR_URL = "https://github.com/Hutong1337"

/**
 * 「关于」页：保留**App 是什么 / 开源与致谢 / 版本号**三块。
 *
 * 「数据与隐私」「数据从哪来」属于"要查的时候才看"的长文本，
 * 常驻页面会把真正想找的东西推下去，所以收进右上角菜单，点开用弹窗读。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(onBack: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    var menuOpen by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf<AboutInfo?>(null) }

    // 赞助状态：进入页面读一次；兑换成功后由 SponsorCenter 自行刷新
    val sponsorActive by AppGraph.sponsorCenter.isSponsor.collectAsStateWithLifecycle()
    val sponsorUntil by AppGraph.sponsorCenter.until.collectAsStateWithLifecycle()
    var redeemOpen by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { AppGraph.sponsorCenter.refresh() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("关于") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "更多")
                        }
                        DropdownMenu(
                            expanded = menuOpen,
                            onDismissRequest = { menuOpen = false },
                        ) {
                            AboutInfo.entries.forEach { entry ->
                                DropdownMenuItem(
                                    text = { Text(entry.title) },
                                    onClick = {
                                        menuOpen = false
                                        info = entry
                                    },
                                )
                            }
                        }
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
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                ),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("PalmZZU", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "把学校分散的网页系统（课表、教室占用、电费、校园卡、图书馆座位）" +
                            "整理成一个原生 Android App。",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }

            GlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("开源与致谢", style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = "本项目基于 3beuml/ZZUPocket（MIT）二次创作，在原作者工作的基础上加入" +
                            "针对性功能；接口协议参考/对齐了以下社区项目：",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    LinkRow("3beuml/ZZUPocket（MIT，上游）", "https://github.com/3beuml/ZZUPocket", uriHandler)
                    LinkRow("Illustar0/ZZU.Py（MIT）", "https://github.com/Illustar0/ZZU.Py", uriHandler)
                    LinkRow(
                        "Elykia093/ZZU-Electricity-Monitor（MIT）",
                        "https://github.com/Elykia093/ZZU-Electricity-Monitor",
                        uriHandler,
                    )
                    LinkRow(
                        "rimrose/ZZU-Dorm-Electricity-Balance-Base（MIT）",
                        "https://github.com/rimrose/ZZU-Dorm-Electricity-Balance-Base",
                        uriHandler,
                    )
                    LinkRow("第三方归属声明（NOTICE）", "$REPO_URL/blob/main/NOTICE", uriHandler)
                    LinkRow("作者主页（GitHub）", AUTHOR_URL, uriHandler)
                    LinkRow("项目仓库", REPO_URL, uriHandler)
                }
            }

            GlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("赞助与支持", style = MaterialTheme.typography.titleSmall)
                        if (sponsorActive) SponsorBadge()
                    }
                    Text(
                        text = "永久免费开源，所有功能对所有人开放。赞助完全自愿、金额随意，" +
                            "不影响任何功能；默认下载源是 GitHub，赞助后默认走国内镜像。",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (sponsorActive) {
                        Text(
                            text = sponsorUntil?.let { "赞助有效期至 $it" } ?: "处于赞助有效期内",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    LinkRow("自愿赞助（爱发电）", SponsorEndpoints.SPONSOR_PAGE, uriHandler)
                    if (SponsorEndpoints.CLAIM_URL.isNotBlank()) {
                        ActionRow(
                            label = if (sponsorActive) "已兑换 · 重新输入订单号" else "我已赞助 · 输入订单号",
                            onClick = { redeemOpen = true },
                        )
                    }
                }
            }

            Text(
                text = "版本 ${BuildConfig.VERSION_NAME}（${BuildConfig.VERSION_CODE}）",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 24.dp),
            )
        }
    }

    if (redeemOpen) {
        SponsorRedeemDialog(onDismiss = { redeemOpen = false })
    }

    info?.let { entry ->
        AlertDialog(
            onDismissRequest = { info = null },
            title = { Text(entry.title) },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 340.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    entry.bullets.forEach { line ->
                        Text(
                            text = "· $line",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { info = null }) { Text("知道了") }
            },
        )
    }
}

/**
 * 菜单里的两段长文本。
 *
 * 文案与行为必须一致：改了数据流向再回来改这里，别让"隐私说明"变成远古文档。
 */
private enum class AboutInfo(val title: String, val bullets: List<String>) {
    PRIVACY(
        title = "数据与隐私",
        bullets = listOf(
            "密码只在本机加密保存（AES-256-GCM + 系统 Keystore），用于教务前置网关的自动认证；" +
                "不上传服务器、不进入云备份，退出登录即清除。统一身份认证的令牌同样只加密存本机。",
            "课表、专注记录、电费采样等数据只存在本机数据库，不上传任何服务器。" +
                "唯一会主动发出的，是你在「我已赞助」里提交的那串订单号——用于换取赞助者标识与国内镜像入口。",
            "退出登录会清除本机令牌；卸载 App 会一并清掉所有本地数据。",
            "只读接口：不做电费充值、不做校园卡转账、不做自动抢座。",
        ),
    ),
    SOURCES(
        title = "数据从哪来",
        bullets = listOf(
            "课表 / 教室占用：教务系统（按真实日期匹配，调休调课也能对上）。",
            "电费：一卡通平台。学校不提供历史用电量接口，所以历史曲线由本机定时采样推算。",
            "校园卡：一卡通平台消费流水（本地留存，只增不改）。",
            "图书馆座位：内嵌学校原版网页。",
            "资讯：学校官网公开栏目；AI 摘要走你自己配置的服务商。",
        ),
    ),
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

/** 可点击文字行，样式与 [LinkRow] 一致，但触发的是页面内动作而不是打开浏览器 */
@Composable
private fun ActionRow(label: String, onClick: () -> Unit) {
    Text(
        text = label,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 5.dp),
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

/**
 * 链接行：可点击文本，而不是 TextButton。
 *
 * M3 的按钮有 48dp 最小触控高度（`minimumInteractiveComponentSize`），
 * 六条链接能撑出一屏、行距还忽大忽小；这里是次级链接，用 26dp 行高换整页一屏收得下。
 */
@Composable
private fun LinkRow(label: String, url: String, uriHandler: UriHandler) {
    Text(
        text = label,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .clickable { uriHandler.openUri(url) }
            .padding(horizontal = 2.dp, vertical = 5.dp),
    )
}
