package com.palmzzu.app.ui.update

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.palmzzu.app.AppGraph
import com.palmzzu.app.core.AppVersion
import com.palmzzu.app.core.ReleaseNotes
import com.palmzzu.app.core.UpdateEndpoints
import com.palmzzu.app.domain.AppRelease
import com.palmzzu.app.domain.UpdateDownloadPhase
import com.palmzzu.app.domain.UpdateDownloadState
import com.palmzzu.app.domain.UpdatePhase
import java.util.Locale
import kotlinx.coroutines.launch

/**
 * 「检测更新」弹窗：**下载 → 准备 → 交给系统安装**全流程都在这里。
 *
 * 版式取舍：
 *  · 用 [Dialog] 而不是 AlertDialog —— 后者在平板上会被拉成一整条，
 *    而这里最宽只给 280dp，内容按「标题 / 版本 / 要点 / 状态 / 按钮」纵向排；
 *  · 正文只放**用户能感知的更新内容**：release 正文里的 CHANGELOG 链接、单测数量、
 *    Room 迁移这类工程口径由 [ReleaseNotes] 过滤掉，不往弹窗里塞；
 *  · 状态文案说人话：「正在准备安装包」而不是「校验哈希与签名」。
 */
@Composable
internal fun AppUpdateDialog(
    current: String,
    onDismiss: () -> Unit,
    onMute: (String) -> Unit,
    /**
     * 是否显示「启动时自动检测更新」开关。
     *
     * 只有从「更多 → 检测更新」手动进来时才显示：自动弹出的提示保持轻，
     * 不该顺带塞一个设置项。
     */
    showAutoCheckToggle: Boolean = false,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val release by AppGraph.updateCenter.release.collectAsState(initial = null)
    val phase by AppGraph.updateCenter.phase.collectAsState(initial = UpdatePhase.Idle)
    val rawDownload by AppGraph.updateCenter.download.collectAsState(initial = UpdateDownloadState())
    val autoCheck by AppGraph.updateCenter.autoCheckEnabled.collectAsState(initial = true)

    // 弹窗判断不受「不再提醒」影响：进来了就把当前最新版说完，红点是否还亮由入口条自己管。
    val hasNew = AppVersion.shouldShowDot(current, release?.version, muted = null)
    // 上一版的残留进度不该显示在下一版上（版本号对不上就当没有）
    val download = rawDownload.takeIf { it.version == null || it.version == release?.version }
        ?: UpdateDownloadState()
    val notes = remember(release?.version, release?.notes) {
        ReleaseNotes.clean(release?.notes)
    }

    fun openUrl(url: String?) {
        if (url.isNullOrBlank()) return
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }.onFailure {
            Toast.makeText(context, "没有找到可用的浏览器", Toast.LENGTH_SHORT).show()
        }
    }

    fun toast(message: String) =
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()

    val install = {
        when {
            !AppGraph.updateCenter.canInstallPackages() -> {
                AppGraph.updateCenter.openInstallSettings()
                toast("请先允许「安装应用」，再回来点安装")
            }
            !AppGraph.updateCenter.install() -> toast("没能打开系统安装界面，请稍后重试")
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        // 自己控制宽度：系统默认宽度在平板上会把两行文字拉成一整条。
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .padding(horizontal = 20.dp)
                .widthIn(max = 280.dp)
                .fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            shadowElevation = 12.dp,
        ) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 18.dp)) {
                Text(
                    text = when {
                        hasNew -> "发现新版本"
                        phase == UpdatePhase.Checking -> "正在检查更新"
                        else -> "检测更新"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                when {
                    hasNew && release != null -> {
                        val r = release!!
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "v$current → v${r.version}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        if (notes.isNotEmpty()) {
                            Spacer(Modifier.height(12.dp))
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    // 正常情况下 4 条要点放得下、不滚动；
                                    // 只有超大字号才需要滚，避免底部被切成半行。
                                    .heightIn(max = 240.dp)
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(7.dp),
                            ) {
                                notes.forEach { line -> NoteItem(line) }
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        DownloadStatus(release = r, download = download)
                    }

                    phase == UpdatePhase.Checking -> {
                        Spacer(Modifier.height(10.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp))
                            Text("正在连接更新服务器…", style = MaterialTheme.typography.bodyMedium)
                        }
                    }

                    release != null -> {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "当前已是最新版本 v$current",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    else -> {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = if (phase == UpdatePhase.Done) {
                                "暂时连不上更新服务器，稍后再试。"
                            } else {
                                "优先从 CNB 镜像检查新版本，失败时自动回退 GitHub。"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                // 自动检测开关：只在这个弹窗是从「更多 → 检测更新」进来时出现。
                // 关掉只停「开屏自动查 + 自动弹」；手动检查与下载始终可用。
                if (showAutoCheckToggle) {
                    HorizontalDivider(
                        modifier = Modifier.padding(top = 14.dp, bottom = 10.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "启动时自动检测更新",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (!autoCheck) {
                                Text(
                                    "关掉后仍可从这里手动检查",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Switch(
                            checked = autoCheck,
                            onCheckedChange = { enabled ->
                                scope.launch { AppGraph.uiPrefsStore.setAutoUpdateCheck(enabled) }
                            },
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))
                PrimaryAction(
                    hasNew = hasNew,
                    release = release,
                    phase = phase,
                    download = download,
                    onCheck = { AppGraph.updateCenter.checkExplicit() },
                    onDownload = { AppGraph.updateCenter.startDownload() },
                    onInstall = install,
                )
                SecondaryActions(
                    hasNew = hasNew,
                    release = release,
                    phase = phase,
                    download = download,
                    onMute = onMute,
                    onDismiss = onDismiss,
                    onOpenUrl = ::openUrl,
                )
            }
        }
    }
}

/** 一条更新要点：圆点 + 单行（最多两行）正文 */
@Composable
private fun NoteItem(text: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(
            "·",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(end = 6.dp),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            lineHeight = 18.sp,
        )
    }
}

/** 有新版时的状态区：体积 / 下载进度 / 就绪 / 失败原因 */
@Composable
private fun DownloadStatus(release: AppRelease, download: UpdateDownloadState) {
    val sizeText = formatBytes(release.sizeBytes ?: 0L)
    when (download.phase) {
        UpdateDownloadPhase.IDLE -> {
            if (sizeText.isNotEmpty()) {
                Text(
                    text = "安装包约 $sizeText",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        UpdateDownloadPhase.DOWNLOADING -> {
            if (download.totalBytes > 0) {
                LinearProgressIndicator(
                    progress = { download.fraction },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = if (download.totalBytes > 0) {
                    "下载中 ${(download.fraction * 100).toInt()}%"
                } else {
                    "正在下载…"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        UpdateDownloadPhase.VERIFYING -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 2.dp,
                )
                Text("正在准备安装包…", style = MaterialTheme.typography.labelSmall)
            }
        }

        UpdateDownloadPhase.READY -> {
            Text(
                text = "已准备好，点「安装」完成更新",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }

        UpdateDownloadPhase.FAILED -> {
            Text(
                text = download.error ?: "下载失败",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun PrimaryAction(
    hasNew: Boolean,
    release: AppRelease?,
    phase: UpdatePhase,
    download: UpdateDownloadState,
    onCheck: () -> Unit,
    onDownload: () -> Unit,
    onInstall: () -> Unit,
) {
    if (!hasNew || release == null) {
        Button(
            onClick = onCheck,
            enabled = phase != UpdatePhase.Checking,
            modifier = Modifier.fillMaxWidth().height(44.dp),
        ) {
            Text(if (phase == UpdatePhase.Checking) "检查中…" else "检查更新")
        }
        return
    }

    when (download.phase) {
        UpdateDownloadPhase.IDLE, UpdateDownloadPhase.FAILED -> Button(
            onClick = onDownload,
            modifier = Modifier.fillMaxWidth().height(44.dp),
        ) {
            Text(
                if (download.phase == UpdateDownloadPhase.FAILED) "重试下载" else "下载并安装",
                fontWeight = FontWeight.Medium,
            )
        }

        UpdateDownloadPhase.DOWNLOADING, UpdateDownloadPhase.VERIFYING -> Button(
            onClick = {},
            enabled = false,
            modifier = Modifier.fillMaxWidth().height(44.dp),
        ) {
            Text("下载中…")
        }

        UpdateDownloadPhase.READY -> Button(
            onClick = onInstall,
            modifier = Modifier.fillMaxWidth().height(44.dp),
        ) {
            Text("安装", fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun SecondaryActions(
    hasNew: Boolean,
    release: AppRelease?,
    phase: UpdatePhase,
    download: UpdateDownloadState,
    onMute: (String) -> Unit,
    onDismiss: () -> Unit,
    onOpenUrl: (String?) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
        horizontalArrangement = Arrangement.End,
    ) {
        when {
            !hasNew || release == null -> {
                // 查不到版本时给一条明确的出口：直接去 Releases 页（唯一发版平台）
                if (phase == UpdatePhase.Done && release == null) {
                    TextButton(onClick = { onOpenUrl(UpdateEndpoints.RELEASES_PAGE) }) {
                        Text("打开下载页")
                    }
                }
            }

            download.phase == UpdateDownloadPhase.DOWNLOADING ||
                download.phase == UpdateDownloadPhase.VERIFYING -> {
                TextButton(onClick = { AppGraph.updateCenter.cancelDownload() }) {
                    Text("取消下载")
                }
            }

            download.phase == UpdateDownloadPhase.FAILED -> {
                TextButton(onClick = { onOpenUrl(release.fallbackPageUrl) }) {
                    Text("浏览器下载")
                }
            }

            else -> {
                TextButton(onClick = {
                    onMute(release.version)
                    onDismiss()
                }) {
                    Text("不再提醒此版本")
                }
            }
        }
        TextButton(onClick = onDismiss) { Text("关闭") }
    }
}

/** 字节数转人话；0/未知返回空串，调用方自行决定要不要显示 */
private fun formatBytes(bytes: Long): String = when {
    bytes <= 0L -> ""
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
    else -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
}
