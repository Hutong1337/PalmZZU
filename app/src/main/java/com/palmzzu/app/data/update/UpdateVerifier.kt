package com.palmzzu.app.data.update

/**
 * 安装包校验里**不依赖 Android** 的那部分（有单测，见 `UpdateVerifierTest`）。
 *
 * 真正需要 PackageManager 的签名比对在 [UpdateDownloader] 里，那部分只能真机验证；
 * 这里只钉住「哈希怎么归一化」「什么样的版本号才算升级」「文件名怎么消毒」这三件纯逻辑。
 */
object UpdateVerifier {

    private val SHA256_HEX = Regex("^[0-9a-f]{64}$")

    /**
     * 归一化 SHA-256：去空白、去 `sha256:` 前缀、转小写，并校验长度与字符集。
     *
     * 为什么必须校验：GitHub 的 digest 是 `sha256:…`、清单里可能写成大写、
     * 手抄可能少一位。**宁可返回 null（跳过哈希校验、只靠签名校验），也不能拿一个
     * 错的哈希去比**——那会把好包判成坏包，用户看到「文件损坏」却永远装不上。
     */
    fun normalizeSha256(raw: String?): String? {
        if (raw == null) return null
        val candidate = raw.trim().lowercase().removePrefix("sha256:").trim()
        return candidate.takeIf { SHA256_HEX.matches(it) }
    }

    /** 只允许「严格更新」：等于或低于当前版本一律不装（防降级/防重放旧包） */
    fun isUpgrade(remoteVersionCode: Long, localVersionCode: Long): Boolean =
        remoteVersionCode > localVersionCode

    /** 落盘文件名：版本串来自网络，必须消毒后才能拼路径（防 `../` 之类） */
    fun fileNameFor(version: String): String {
        val safe = version.trim().map { ch ->
            if (ch.isLetterOrDigit() || ch == '.' || ch == '_' || ch == '-') ch else '_'
        }.joinToString("")
        return "PalmZZU-${safe.ifBlank { "update" }}.apk"
    }
}
