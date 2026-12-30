package com.palmzzu.app.ui.campus

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight

import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.SettingsInputAntenna
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material.icons.filled.SystemUpdate
import com.palmzzu.app.ui.components.GlassCard
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.palmzzu.app.AppGraph
import com.palmzzu.app.domain.UiPrefs
import com.palmzzu.app.ui.components.AuiIconTile
import com.palmzzu.app.ui.components.AuiListRow
import com.palmzzu.app.ui.components.AuiTopBar
import com.palmzzu.app.ui.components.AuiType
import com.palmzzu.app.ui.components.SponsorBadge
import com.palmzzu.app.ui.nav.DOCK_CLEARANCE
import com.palmzzu.app.ui.theme.AuiAlpha
import com.palmzzu.app.ui.theme.AuiSize
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val QQ_GROUP_URL = "https://qun.qq.com/universal-share/share?ac=1&authKey=OB1g%2Fsxh%2FNtWtsUl7UVMoUvpUXIxsZRfTolbJ%2BO1qfv6tekSsCd521hmPpIld5FA&busi_data=eyJncm91cENvZGUiOiIxMTQwMzIzNzUxIiwidG9rZW4iOiJnVUorUFRiQ1luU1lWV2U5UjVFbmZsUVFvR3JTbHcrUXRMZXZTTWhMbVhLWmVLbEZXQUxtcFZFc1dGUTg2Ti8xIiwidWluIjoiMTE1NDY0NjcxNCJ9&data=Wd01IJ-DVHxzcPg0H0OeIJ7Aagq85Z9bDwGDYVy8Vbr3puztdFgSAgwAuKh8sBGvcwy-dZN2C5oLoAtCInCKnw&svctype=4&tempid=h5_group_info"

/**
 * 「更多」= 分组入口页。
 *
 * 只放**没有第二个入口**的功能：电费 / 校园卡 / 图书馆 / 空教室 / 学习记录都在别处
 * 有常驻入口（首页卡片、流水 tab、右上角图标），这里不再重复摆一遍。
 * 开发期的接口自检收在「登录状态」页里，且只在 debug 包显示。
 */
@Composable
fun CampusScreen(
    onOpenLogin: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    /** 更多 → 网关认证：学校统一身份验证网关的状态与手动兜底 */
    onOpenGateway: () -> Unit = {},
    /**
     * 资讯雷达的唯一入口。
     *
     * 底栏已固定五格（首页 / 课表 / 作业系统 / 流水 / 更多），雷达不再是 tab，
     * 这一条是它唯一能进去的地方 —— 删这里等于把功能藏没。
     */
    onOpenNews: () -> Unit = {},
    onOpenClassReminder: () -> Unit = {},
    /** 更多 → 学习空间 → 任务（学习目标 / 步骤 / 生活随手记；首页卡片是另一入口） */
    onOpenTodo: () -> Unit = {},
    /** 更多 → 校园服务 → 学习通通知（作业、考试与课程通知，只读同步） */
    onOpenXuexitong: () -> Unit = {},
    /** 更多 → 校园服务 → 学习通签到（定位签到唯一入口；复用作业系统的学习通会话） */
    onOpenXuexitongSign: () -> Unit = {},
    /** 更多 → 校园服务 → 取件码（快递取件；首页组件卡片是主入口，这里保留发现入口） */
    onOpenPickup: () -> Unit = {},
    onOpenAiProvider: () -> Unit = {},
    onOpenAbout: () -> Unit = {},
    /** 更多 → 我要赞助：自愿赞助说明与订单号兑换 */
    onOpenSponsor: () -> Unit = {},
    /** 更多 → 更新公告：最近 3 个版本的 App 内更新要点 */
    onOpenReleaseNotes: () -> Unit = {},
    onOpenAppearance: () -> Unit = {},
    onOpenWidgetSettings: () -> Unit = {},
    /** 有没有比本机新的版本：判定与弹窗都在 AppNav 统一做，这里只负责显示 */
    hasUpdate: Boolean = false,
    latestVersion: String? = null,
    /** 「启动时自动检测更新」当前开关值，用于副标题如实反映状态 */
    autoCheckEnabled: Boolean = true,
    /** 打开更新面板（手动入口：永远重新查一次，忽略「不再提醒」） */
    onOpenUpdate: () -> Unit = {},
) {
    var loggedIn by remember { mutableStateOf(AppGraph.authRepository.isLoggedIn()) }
    // 从登录页返回时重新读一次：这一页没有自己的 ViewModel，否则会一直显示"登录 / 切换账号"
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        loggedIn = AppGraph.authRepository.isLoggedIn()
    }

    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var pendingLogText by remember { mutableStateOf<String?>(null) }
    // 导出日志：复用学习统计的 SAF 系统保存框，无需存储权限；失败/取消/无日志都有明确反馈
    val exportLogLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri ->
        val content = pendingLogText
        pendingLogText = null
        when {
            uri == null -> {
                AppGraph.appLogStore.behavior("EXPORT", "已取消日志导出")
                Toast.makeText(context, "已取消导出", Toast.LENGTH_SHORT).show()
            }
            content.isNullOrBlank() -> {
                Toast.makeText(context, "暂无可导出的日志", Toast.LENGTH_SHORT).show()
            }
            else -> scope.launch {
                val ok = runCatching {
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { os ->
                            os.write(content.toByteArray(Charsets.UTF_8))
                            os.flush()
                        } ?: error("openOutputStream returned null")
                    }
                }.isSuccess
                if (ok) {
                    AppGraph.appLogStore.behavior("EXPORT", "日志导出成功")
                    Toast.makeText(context, "日志已导出", Toast.LENGTH_SHORT).show()
                } else {
                    AppGraph.appLogStore.behavior("EXPORT", "日志导出失败")
                    Toast.makeText(context, "导出失败，请重试", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
    val onExportLogs: () -> Unit = {
        if (!AppGraph.appLogStore.hasLogs()) {
            AppGraph.appLogStore.behavior("EXPORT", "无日志可导出")
            Toast.makeText(context, "暂无可导出的日志", Toast.LENGTH_SHORT).show()
        } else {
            AppGraph.appLogStore.operation("MORE", "点击导出日志")
            val exportText = AppGraph.appLogStore.buildExportText()
            if (exportText.isNullOrBlank()) {
                Toast.makeText(context, "暂无可导出的日志", Toast.LENGTH_SHORT).show()
            } else {
                pendingLogText = exportText
                val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
                exportLogLauncher.launch("PalmZZU-logs-$stamp.txt")
            }
        }
    }
    val onOpenQqGroup: () -> Unit = {
        AppGraph.appLogStore.operation("MORE", "点击加入QQ群")
        if (runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(QQ_GROUP_URL)))
            }.isFailure
        ) {
            AppGraph.appLogStore.behavior("MORE", "打开QQ群失败")
            Toast.makeText(context, "未找到可用浏览器，请稍后重试", Toast.LENGTH_SHORT).show()
        }
    }
    // 「显示描述」是全局偏好：改一下 AppNav 根部的 CompositionLocal 就会全树重组
    val prefs by AppGraph.uiPrefsStore.flow.collectAsStateWithLifecycle(initialValue = UiPrefs())
    val sponsorActive by AppGraph.sponsorCenter.isSponsor.collectAsStateWithLifecycle()

    Scaffold(
        containerColor = Color.Transparent,
        topBar = { AuiTopBar(title = "更多") },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                // 悬浮 dock 是覆盖层：垫出尾部余量，末尾条目能完整滚出胶囊
                .padding(bottom = DOCK_CLEARANCE),
        ) {
            GroupTitle("账号与安全")
            EntryCard {
                // 登录态直接写进副标题，一个入口两种状态 ——
                // 之前"已登录 / 登录状态"两个条目登录后都指向同一个页，纯属重复。
                // 已登录时别把用户丢到登录表单上（issue #2 报告者提出）。
                Entry(
                    Icons.Filled.Person,
                    "账号",
                    // 登录态本身就是全部信息，页面里自然有「查看/退出」的动作，不必在副标题复述
                    if (loggedIn) "已登录" else "未登录 · 点这里登录",
                    if (loggedIn) onOpenDiagnostics else onOpenLogin,
                    // 登录态是状态，不是描述：关掉「显示描述」也必须留着
                    alwaysShowSubtitle = true,
                )
                Entry(
                    Icons.Filled.VpnKey,
                    "网关认证",
                    "学校统一身份验证的状态与手动处理",
                    onOpenGateway,
                )
                Entry(
                    Icons.Filled.AutoAwesome,
                    "AI 服务设置",
                    "检查作业、提炼资讯 · DeepSeek 或兼容接口",
                    onOpenAiProvider,
                )
            }

            GroupTitle("学习空间")
            EntryCard {
                Entry(
                    Icons.Filled.CheckCircle,
                    "任务",
                    "学习目标拆步骤 · 生活随手记 · 现在先做哪件",
                    onOpenTodo,
                )
                Entry(
                    Icons.Filled.NotificationsActive,
                    "课程提醒",
                    if (prefs.classReminderEnabled) {
                        "已开启 · 课前 ${prefs.classReminderLeadMinutes} 分钟通知"
                    } else {
                        "上课前弹一条通知（默认关）"
                    },
                    onOpenClassReminder,
                )
                // 从「更多」进入是普通压栈，返回回到这里，不改变底栏选中态。
                Entry(
                    Icons.Filled.Radar,
                    "资讯雷达",
                    "五个公开栏目 · 关注主题",
                    onOpenNews,
                )
            }

            GroupTitle("校园服务")
            EntryCard {
                // 快递取件：入口行保留便于发现（主入口在首页「今日」的组件卡片）
                Entry(
                    Icons.Filled.LocalShipping,
                    "取件码",
                    "快递取件 · 取件码聚合",
                    onOpenPickup,
                )
                // 学习通通知唯一入口：登录复用作业系统 WebView 的学习通会话，不另做登录
                Entry(
                    Icons.Filled.School,
                    "学习通通知",
                    "作业、考试与课程通知",
                    onOpenXuexitong,
                )
                // 学习通定位签到唯一下入口：复用作业系统的学习通会话，只支持定位签到
                Entry(
                    Icons.Filled.LocationOn,
                    "学习通签到",
                    "定位签到 · 课程与活动",
                    onOpenXuexitongSign,
                )
            }

            GroupTitle("外观与界面")
            EntryCard {
                // 配色、深浅色、显示描述、背景、小组件都收进这一页：
                // 「更多」只留一个入口，避免同一类设置散在三处。
                Entry(
                    Icons.Filled.Palette,
                    "外观设置",
                    "配色 / 深浅色 / 背景 / 小组件",
                    onOpenAppearance,
                )
            }

            GroupTitle("系统")
            EntryCard {
                Entry(Icons.Filled.Info, "关于", "数据来源、隐私与致谢", onOpenAbout)
                Entry(
                    Icons.Filled.Favorite,
                    if (sponsorActive) "赞助者中心" else "我要赞助",
                    if (sponsorActive) {
                        "感谢你点亮它 · 专属主题与感谢标识"
                    } else {
                        "自愿赞助 · 不影响任何功能"
                    },
                    onOpenSponsor,
                    trailingBadge = sponsorActive,
                )
                Entry(
                    Icons.Filled.Campaign,
                    "更新公告",
                    "最近 3 个版本的更新内容",
                    onOpenReleaseNotes,
                )
                // 有新 release 时副标题直接给出结论 + 图标红点；否则如实说清「会不会自动查」。
                Entry(
                    Icons.Filled.SystemUpdate,
                    "检测更新",
                    when {
                        hasUpdate -> "发现新版本 v$latestVersion · 点击查看"
                        !autoCheckEnabled -> "当前 v${AppGraph.localVersionName()} · 自动检测已关闭"
                        else -> "当前 v${AppGraph.localVersionName()} · 点这里手动检查"
                    },
                    onOpenUpdate,
                    // 版本号 / 有无新版是状态，不是描述
                    alwaysShowSubtitle = true,
                    badge = hasUpdate,
                )
            }

            GroupTitle("调试与反馈")
            EntryCard {
                Entry(
                    Icons.Filled.FileDownload,
                    "导出日志",
                    "导出近期操作与行为日志，报错时发给开发者",
                    onExportLogs,
                    alwaysShowSubtitle = true,
                )
                Entry(
                    Icons.Filled.Groups,
                    "加入QQ群",
                    "在默认浏览器中打开 QQ 群，反馈问题与建议",
                    onOpenQqGroup,
                )
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun GroupTitle(text: String) {
    // 与卡片的屏幕边距（16dp）对齐；今天/课表页的页边距也是 16dp，全局一个节奏
    Text(
        text = text,
        style = AuiType.Meta,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 6.dp),
    )
}

@Composable
private fun EntryCard(content: @Composable () -> Unit) {
    GlassCard(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Column(content = { content() })
    }
}

@Composable
private fun Entry(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: (() -> Unit)? = null,
    /** 登录态、版本号这类状态文案：即使关掉「显示描述」也要常显 */
    alwaysShowSubtitle: Boolean = false,
    /** 「有新东西」角标：图标右上角一枚小圆点（检测更新用） */
    badge: Boolean = false,
    /** 尾部「赞助者」徽标（赞助者中心入口用） */
    trailingBadge: Boolean = false,
) {
    val enabled = onClick != null
    val iconTint = if (enabled) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outline
    }
    val tileColor = if (enabled) {
        MaterialTheme.colorScheme.primary.copy(alpha = AuiAlpha.Tint)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = AuiAlpha.Disabled)
    }
    AuiListRow(
        title = title,
        subtitle = subtitle,
        onClick = onClick,
        alwaysShowSubtitle = alwaysShowSubtitle,
        showChevron = enabled && !trailingBadge,
        icon = if (badge) null else icon,
        iconTint = iconTint,
        tileColor = tileColor,
        modifier = Modifier.padding(horizontal = 14.dp),
        leading = if (badge) {
            {
                Box {
                    AuiIconTile(icon, tint = iconTint, container = tileColor)
                    Box(
                        Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = 3.dp, y = (-2).dp)
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.error),
                    )
                }
            }
        } else {
            null
        },
        trailing = if (trailingBadge) {
            {
                SponsorBadge()
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(AuiSize.IconChevron),
                )
            }
        } else {
            null
        },
    )
}
