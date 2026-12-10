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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.palmzzu.app.AppGraph
import com.palmzzu.app.core.AppVersion
import com.palmzzu.app.core.UpdateEndpoints
import com.palmzzu.app.domain.AppRelease
import com.palmzzu.app.domain.UpdateDownloadPhase
import com.palmzzu.app.domain.UpdateDownloadState
import com.palmzzu.app.domain.UpdatePhase
import java.util.Locale

/**
 * 「检测更新」弹窗：**下载 → 校验 → 安装**全流程都在这里。
 *
 * 设计取舍：
 *  · 检查结果仍是三分支（有新版 / 已是最新 / 连不上），但「有新版」不再把用户甩去浏览器，
 *    而是直接在应用内下载。Android 12+ 不允许静默安装，所以最后一跳仍是系统安装器 ——
 *    目标是「应用内下载 + 一键跳系统确认」，不是绕过系统。
 *  · 失败一定要给出**下一步**：换源由下载器自动完成；界面据实显示原因，并提供
 *    「浏览器下载」作为最后退路（三个源全挂时它还能用）。
 *  · 进度与错误用普通 Text 而不是 DescriptionText：后者受「显示描述」开关控制，
 *    关掉描述的用户不该连错误原因都看不到。
 */
@Composable
internal fun AppUpdateDialog(
    current: String,
    onDismiss: () -> Unit,
    onMute: (String) -> Unit,
) {
    val context = LocalContext.current
    val release by AppGraph.updateCenter.release.collectAsState(initial = null)
    val phase by AppGraph.updateCenter.phase.collectAsState(initial = UpdatePhase.Idle)
    val rawDownload by AppGraph.updateCenter.download.collectAsState(initial = UpdateDownloadState())

    // 弹窗判断不受「不再提醒」影响：进来了就把当前最新版说完，红点是否还亮由入口条自己管。
    val hasNew = AppVersion.shouldShowDot(current, release?.version, muted = null)
    // 上一版的残留进度不该显示在下一版上（版本号对不上就当没有）
    val download = rawDownload.takeIf { it.version == null || it.version == release?.version }
        ?: UpdateDownloadState()

    fun openUrl(url: String?) {
        if (url.isNullOrBlank()) return
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }.onFailure {
            Toast.makeText(context, "没有找到可用的浏览器", Toast.LENGTH_SHORT).show()
        }
    }

    fun toast(message: String) = Toast.makeText(context, message, Toast.LENGTH_SHORT).show()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                when {
                    hasNew -> "发现新版本"
                    phase == UpdatePhase.Checking -> "正在检查更新"
                    else -> "检测更新"
                },
            )
        },
        text = {
            Column(Modifier.fillMaxWidth()) {
                when {
                    hasNew && release != null -> {
                        val r = release!!
                        Text(
                            text = "当前 v$current → 最新 v${r.version}",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.height(8.dp))
                        // 更新说明可能很长：单独滚动，别把下载按钮顶出屏幕
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(max = 168.dp)
                                .verticalScroll(rememberScrollState()),
                        ) {
                            Text(
                                text = r.notes.takeIf { it.isNotBlank() }
                                    ?: "（这次 release 没写更新说明）",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        DownloadStatus(release = r, download = download)
                    }

                    phase == UpdatePhase.Checking -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp))
                            Text("正在连接更新服务器……", style = MaterialTheme.typography.bodyMedium)
                        }
                        Spacer(Modifier.height(16.dp))
                    }

                    release != null -> {
                        Text(
                            "当前已是最新版本 v$current",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Spacer(Modifier.height(16.dp))
                    }

                    else -> {
                        Text(
                            text = if (phase == UpdatePhase.Done) {
                                "连不上 GitHub（网络被拦截，或接口暂时不可达）"
                            } else {
                                "点「检查更新」检查一次"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        if (phase == UpdatePhase.Done) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "可换移动数据再试；也可以直接打开 GitHub Releases 页手动下载。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.height(16.dp))
                    }
                }
            }
        },
        confirmButton = {
            if (hasNew && release != null) {
                when (download.phase) {
                    UpdateDownloadPhase.IDLE, UpdateDownloadPhase.FAILED -> TextButton(
                        onClick = { AppGraph.updateCenter.startDownload() },
                    ) {
                        Text(if (download.phase == UpdateDownloadPhase.FAILED) "重试下载" else "下载并安装")
                    }

                    UpdateDownloadPhase.DOWNLOADING, UpdateDownloadPhase.VERIFYING -> TextButton(
                        onClick = {},
                        enabled = false,
                    ) {
                        Text(if (download.phase == UpdateDownloadPhase.DOWNLOADING) "下载中…" else "校验中…")
                    }

                    UpdateDownloadPhase.READY -> TextButton(
                        onClick = {
                            if (!AppGraph.updateCenter.canInstallPackages()) {
                                AppGraph.updateCenter.openInstallSettings()
                                toast("请先允许「安装未知应用」，再回来点安装")
                            } else if (!AppGraph.updateCenter.install()) {
                                toast("没能唤起系统安装器，请稍后重试")
                            }
                        },
                    ) {
                        Text("安装")
                    }
                }
            } else {
                TextButton(
                    onClick = { AppGraph.updateCenter.checkExplicit() },
                    enabled = phase != UpdatePhase.Checking,
                ) {
                    Text(if (phase == UpdatePhase.Checking) "检查中…" else "检查更新")
                }
            }
        },
        dismissButton = {
            if (hasNew && release != null) {
                Row {
                    when {
                        download.phase == UpdateDownloadPhase.DOWNLOADING || download.phase == UpdateDownloadPhase.VERIFYING ->
                            TextButton(onClick = { AppGraph.updateCenter.cancelDownload() }) { Text("取消下载") }

                        download.phase == UpdateDownloadPhase.FAILED ->
                            TextButton(onClick = { openUrl(release!!.fallbackPageUrl) }) {
                                Text("浏览器下载")
                            }

                        else -> TextButton(onClick = {
                            onMute(release!!.version)
                            onDismiss()
                        }) {
                            Text("不再提醒此版本")
                        }
                    }
                    TextButton(onClick = onDismiss) { Text("关闭") }
                }
            } else {
                Row {
                    // 查不到版本时给一条明确的出口：直接去 Releases 页（唯一发版平台）
                    if (phase == UpdatePhase.Done && release == null) {
                        TextButton(onClick = { openUrl(UpdateEndpoints.RELEASES_PAGE) }) {
                            Text("打开 Releases 页")
                        }
                    }
                    TextButton(onClick = onDismiss) { Text("关闭") }
                }
            }
        },
    )
}

/** 有新版时的状态区：下载进度 / 校验 / 就绪 / 失败原因 */
@Composable
private fun DownloadStatus(
    release: AppRelease,
    download: UpdateDownloadState,
) {
    val sizeText = formatBytes(release.sizeBytes ?: 0L)
    when (download.phase) {
        UpdateDownloadPhase.IDLE -> {
            Text(
                text = buildString {
                    append("下载源：GitHub Releases")
                    if (sizeText.isNotEmpty()) append(" · 约 $sizeText")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "下载完成后会校验哈希与签名，再交给系统安装器确认。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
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
                text = buildString {
                    append("正在从${download.sourceLabel ?: "镜像"}下载 ")
                    if (download.totalBytes > 0) {
                        append("${formatBytes(download.bytesRead)} / ${formatBytes(download.totalBytes)}")
                        append("（${(download.fraction * 100).toInt()}%）")
                    } else {
                        append(formatBytes(download.bytesRead).ifEmpty { "…" })
                    }
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        UpdateDownloadPhase.VERIFYING -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp))
                Text("正在校验安装包（哈希 + 签名）…", style = MaterialTheme.typography.bodySmall)
            }
        }

        UpdateDownloadPhase.READY -> {
            Text(
                text = "校验通过" + download.sourceLabel?.let { "，来自 $it" }.orEmpty(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "点「安装」后会弹出系统安装界面；首次安装需允许本应用「安装未知应用」。覆盖安装会保留数据。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        UpdateDownloadPhase.FAILED -> {
            Text(
                text = download.error ?: "下载失败",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "会自动换源重试；若一直失败，改用「浏览器下载」。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 字节数转人话；0/未知返回空串，调用方自行决定要不要显示 */
private fun formatBytes(bytes: Long): String = when {
    bytes <= 0L -> ""
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
    else -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
}
