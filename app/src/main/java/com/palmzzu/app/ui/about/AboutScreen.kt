package com.palmzzu.app.ui.about

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import com.palmzzu.app.ui.components.AuiTopBar
import com.palmzzu.app.ui.components.AuiTopBarAction
import com.palmzzu.app.ui.components.AuiType
import com.palmzzu.app.ui.components.LampMark
import com.palmzzu.app.ui.components.numberStyle
import com.palmzzu.app.ui.theme.AuiRadius
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.palmzzu.app.R
import com.palmzzu.app.ui.components.AuiGlassPanel
import com.palmzzu.app.BuildConfig
import com.palmzzu.app.ui.components.GlassCard

/** 本仓库地址：与客户端三源地址共用一处定义（core/UpdateEndpoints.kt） */
private val REPO_URL = com.palmzzu.app.core.UpdateEndpoints.REPO_URL

/** 作者主页 */
private const val AUTHOR_URL = "https://github.com/Hutong1337"
private const val BILIBILI_URL = "https://space.bilibili.com/395454198"
private const val TIKTOK_URL =
    "https://www.douyin.com/user/MS4wLjABAAAAeeORFIW_TiY6C8TeSMsEvlsdGZjTJxzrNgbv3TsulBtwMOlBnWv8exAHahHwVoEo"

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
    var authorDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            AuiTopBar(
                title = "关于",
                onBack = onBack,
                actions = {
                    Box {
                        AuiTopBarAction(
                            icon = Icons.Filled.MoreVert,
                            contentDescription = "更多",
                            onClick = { menuOpen = true },
                        )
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
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(AuiRadius.Card),
                color = MaterialTheme.colorScheme.primaryContainer,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    LampMark()
                    Text(
                        "PalmZZU",
                        style = AuiType.PageTitle.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Text(
                        text = "把学校分散的网页系统（课表、教室占用、电费、校园卡、图书馆座位）" +
                            "整理成一个原生 Android App。",
                        style = AuiType.Meta,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f),
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = "版本 ${BuildConfig.VERSION_NAME}（${BuildConfig.VERSION_CODE}）",
                        style = numberStyle(AuiType.Micro),
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.65f),
                    )
                }
            }

            GlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("开源与致谢", style = AuiType.CardTitle)
                    Text(
                        text = "本项目基于 3beuml/ZZUPocket（MIT）二次创作，在原作者工作的基础上加入" +
                            "针对性功能；接口协议参考/对齐了以下社区项目：",
                        style = AuiType.Body,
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
                    Text(
                        text = "作者主页",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { authorDialog = true }
                            .padding(horizontal = 2.dp, vertical = 5.dp),
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            Spacer(Modifier.height(16.dp))
        }
    }

    if (authorDialog) {
        Dialog(
            onDismissRequest = { authorDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            AuiGlassPanel(
                modifier = Modifier
                    .padding(horizontal = 20.dp)
                    .widthIn(max = 340.dp)
                    .fillMaxWidth(),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("作者主页", style = AuiType.CardTitle, modifier = Modifier.weight(1f))
                    IconButton(onClick = { authorDialog = false }) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = "关闭",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                AuthorOption(
                    iconRes = R.drawable.ic_github,
                    label = "GitHub",
                    tint = MaterialTheme.colorScheme.onSurface,
                ) {
                    authorDialog = false
                    uriHandler.openUri(AUTHOR_URL)
                }
                AuthorOption(
                    iconRes = R.drawable.ic_bilibili,
                    label = "Bilibili",
                    tint = Color(0xFFFB7299),
                ) {
                    authorDialog = false
                    uriHandler.openUri(BILIBILI_URL)
                }
                AuthorOption(
                    iconRes = R.drawable.ic_tiktok,
                    label = "Tiktok",
                    tint = MaterialTheme.colorScheme.onSurface,
                ) {
                    authorDialog = false
                    uriHandler.openUri(TIKTOK_URL)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { authorDialog = false }) { Text("取消") }
                }
            }
        }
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
                "唯一会主动发出的，是你在「我要赞助 → 兑换订单号」里提交的那串订单号——用于换取赞助者标识与国内镜像入口。",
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

/** 作者主页里的一行：品牌图标 + 平台名 */
@Composable
private fun AuthorOption(
    iconRes: Int,
    label: String,
    tint: Color,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(tint.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(22.dp),
            )
        }
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(start = 12.dp),
        )
    }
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
