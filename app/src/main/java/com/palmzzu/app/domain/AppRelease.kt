package com.palmzzu.app.domain

import com.palmzzu.app.core.UpdateEndpoints

/**
 * 一次可用的「新版本」信息，字段来自 GitHub `releases/latest` 或 CNB 镜像 `latest.json`。
 *
 * 为什么不再有 `versionCode` / `minSdk`：GitHub 的 Release 接口不提供构建号，
 * 唯一可靠的来源是 APK 自身 —— 安装校验时用 `PackageManager` 直接读包里的
 * `longVersionCode` 判断「是否真的更新」，比相信远端字段更可靠。
 *
 * 它放在领域层而不是 data：界面直接渲染它（「更多」页的更新弹窗），
 * 不该为了一个类型注解去 import 数据层实现。
 */
data class AppRelease(
    /** 去掉 `v` 前缀的版本名，与本地 versionName 同口径 */
    val version: String,
    /**
     * 原始 tag（含 `v` 前缀）。
     *
     * 国内镜像按**同名 tag** 建 Release，构造镜像直链时要用原始 tag 而不是拼 `v$version`——
     * GitHub 上偶尔会有 `v1.1.14-bgtest` 这类后缀，拼接会造出 404 地址。
     * 来自镜像清单时同样填镜像给出的 tag。
     */
    val tag: String = "",
    /** Release 正文（发布时写的更新说明） */
    val notes: String = "",
    /** Release 页；为空时退到 [UpdateEndpoints.RELEASES_PAGE] */
    val pageUrl: String = "",
    /** 可下载的 APK 资产（GitHub Release 里可能有多个 .apk） */
    val downloads: List<UpdateDownload> = emptyList(),
    /** APK 的 SHA-256（十六进制小写，不带 `sha256:` 前缀）；GitHub 新版 API 会给 digest */
    val sha256: String? = null,
    /** APK 字节数；null = 未知（进度条退化为不确定态） */
    val sizeBytes: Long? = null,
) {
    /** 首个下载地址；没有资产时为 null（界面退化为打开 [pageUrl]） */
    val downloadUrl: String? get() = downloads.firstOrNull()?.url

    /** 浏览器兜底地址：发布页优先，没有就退到 Releases 列表 */
    val fallbackPageUrl: String
        get() = pageUrl.ifBlank { UpdateEndpoints.RELEASES_PAGE }
}

/**
 * 一个下载地址。
 *
 * [label] 是给用户看的来源名；CNB 国内镜像默认排在第一项，GitHub 作为回退源。
 * 失败提示里用它说清「从哪儿下的」。
 */
data class UpdateDownload(
    val label: String,
    val url: String,
)

/** 应用内更新的下载阶段（界面按它决定按钮与进度显示） */
enum class UpdateDownloadPhase {
    /** 还没开始，或用户取消了 */
    IDLE,

    /** 正在下载（[UpdateDownloadState.fraction] 可能为 0 表示总长未知） */
    DOWNLOADING,

    /** 下载完成，正在做哈希 / 签名 / 版本校验 */
    VERIFYING,

    /** 校验通过，文件已就绪，等用户点「安装」 */
    READY,

    /** 失败（[UpdateDownloadState.error] 有原因） */
    FAILED,
}

/**
 * 下载状态快照。放在领域层是因为它是**界面直接渲染的数据**：
 * 弹窗要显示进度、来源、错误原因，不该让 ui 去 import `data.update`。
 */
data class UpdateDownloadState(
    val phase: UpdateDownloadPhase = UpdateDownloadPhase.IDLE,
    val bytesRead: Long = 0L,
    /** 0 = 总长未知（服务端没给 Content-Length，或断点续传时算不出来） */
    val totalBytes: Long = 0L,
    /** 实际提供文件的那个源（校验通过后才填） */
    val sourceLabel: String? = null,
    /** 失败原因（中文，可直接展示） */
    val error: String? = null,
    /** 这一份状态对应的版本名，避免换版本后旧进度残留 */
    val version: String? = null,
) {
    /** 0f..1f；总长未知时返回 0f，界面改用不确定进度条 */
    val fraction: Float
        get() = if (totalBytes > 0L) (bytesRead.toFloat() / totalBytes).coerceIn(0f, 1f) else 0f
}

/**
 * 「手动检查更新」的阶段（弹窗用来区分「正在检查 / 查完了」）。
 *
 * 注意与 [UpdateDownloadPhase] 区别：这个只描述**检查**这一步，
 * 下载进度在 [UpdateDownloadState] 里。两者分开是因为手动检查与下载可以
 * 互不影响地发生（比如查完关掉弹窗，下载仍在后台继续）。
 */
sealed interface UpdatePhase {
    data object Idle : UpdatePhase
    data object Checking : UpdatePhase
    data object Done : UpdatePhase
}
