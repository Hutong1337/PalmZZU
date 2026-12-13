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
 *
 * ## 国内镜像：CNB 公开镜像仓（只同步，不发版；仅赞助者使用）
 *
 * 强约束（与 README「赞助」「关于」页口径一致）：
 * - **默认源是 GitHub**；只有**赞助者**才把镜像作为默认下载源；
 * - 非赞助者不提供镜像入口，客户端也不会为非赞助者拼任何镜像地址；
 * - 镜像**不早于、不优先、不独占**，版本号一律以 GitHub 为准，只同步同一份字节。
 *
 * 落点：镜像按 GitHub 的**同名 tag** 建 Release，附件名固定为 [CNB_APK_NAME]；
 * 哈希与签名仍由 `UpdateVerifier` 的 SHA-256 / 包名签名 / versionCode 三层校验兜底。
 *
 * 资产直链格式（匿名可下，302 到 `asset.cnb.cool`）：
 * `https://cnb.cool/{slug}/-/releases/download/{tag}/{file}`
 *
 * [CNB_REPO_SLUG] 留空即整体关闭镜像链路（探测与下载都不会碰 CNB），
 * 停用镜像不需要改调用方。
 */
object UpdateEndpoints {

    /** 事实源：代码、Issue、Releases 都在这里 */
    const val OWNER_REPO = "Hutong1337/PalmZZU"

    const val GITHUB_LATEST_API = "https://api.github.com/repos/$OWNER_REPO/releases/latest"

    /** 浏览器的统一兜底入口（更新弹窗里的「打开 Releases 页」） */
    const val RELEASES_PAGE = "https://github.com/$OWNER_REPO/releases"

    const val REPO_URL = "https://github.com/$OWNER_REPO"

    // ------------------------------------------------------------ 国内镜像

    /** 镜像仓（**只放 Release 附件与 latest.json，不放源码**）；置空即停用镜像 */
    const val CNB_REPO_SLUG = "Hutong1337/PZU-mirror"

    const val CNB_SITE = "https://cnb.cool"

    /**
     * 镜像清单（raw 文件，main 分支）。
     *
     * 为什么用 raw 而不是 Release 附件：清单要能被「只查版本、不下载」的场景低成本读取，
     * 且必须在 `api.github.com` 不可达时也能拿到版本信息（否则国内用户永远「已是最新」）。
     *
     * CNB 对不存在的 raw 文件会返回 200 + 404 页面，所以解析端必须校验内容，
     * 见 `UpdateParsers.parseCnbManifest`。
     */
    const val CNB_MANIFEST = "$CNB_SITE/$CNB_REPO_SLUG/-/git/raw/main/latest.json"

    /**
     * 镜像仓里的 APK **固定附件名**。
     *
     * 固定名让镜像仓的同步脚本与 `.cnb.yml` 不必解析版本号，改版本也不会因文件名规则变化而 404。
     * 版本正确性由 **SHA-256 校验**保证：镜像滞后时哈希必然不匹配，下载器自动回退 GitHub。
     * 清单里的 `apk.name` 若显式给出，仍以清单为准（换名不必发版）。
     */
    const val CNB_APK_NAME = "PZU.apk"

    /** 镜像是否启用：slug 留空 = 关闭，整条链路自动跳过 */
    val CNB_ENABLED: Boolean
        get() = CNB_REPO_SLUG.isNotBlank()

    /**
     * 某个 tag 下的 APK 直链。
     *
     * [fileName] 必须与 GitHub 资产名**完全一致**（含大小写与扩展名），
     * 否则镜像仓上是另一个文件，会 404 或被哈希校验拒绝。
     */
    fun cnbApkUrl(tag: String, fileName: String): String =
        "$CNB_SITE/$CNB_REPO_SLUG/-/releases/download/$tag/${encodePathSegment(fileName)}"

    /** 路径段的最小转义：文件名由发布脚本控制，只可能出现空格这类字符 */
    private fun encodePathSegment(raw: String): String =
        raw.replace("%", "%25").replace(" ", "%20")
}
