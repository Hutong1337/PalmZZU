package com.palmzzu.app.core

/**
 * 更新链路的**全部**地址常量（唯一真源）。
 *
 * 为什么集中在一处：换仓库时只需要改这里 + `scripts/release.sh` 的 `OWNER_REPO`，
 * 不必在一堆字符串里找。历史上仓库地址曾散落在 `AppUpdate`、`AboutScreen`、`release.sh`
 * 三处，改一处忘一处就会「更新永远说已是最新」。
 *
 * ## 唯一发版平台：GitHub Releases
 *
 * - 版本检测走 `api.github.com/.../releases/latest`（公开仓不需要 token；
 *   未登录限 60 次/小时/IP，所以客户端有 24 小时节流）。
 * - APK 下载走 Release 资产直链（GitHub CDN）。
 * - 所有「打不开 / 下载失败」的兜底跳转统一到 [RELEASES_PAGE]。
 */
object UpdateEndpoints {

    /** 事实源：代码、Issue、Releases 都在这里 */
    const val OWNER_REPO = "Hutong1337/PalmZZU"

    const val GITHUB_LATEST_API = "https://api.github.com/repos/$OWNER_REPO/releases/latest"

    /** 浏览器的统一兜底入口（更新弹窗里的「打开 Releases 页」） */
    const val RELEASES_PAGE = "https://github.com/$OWNER_REPO/releases"

    const val REPO_URL = "https://github.com/$OWNER_REPO"
}
