package com.palmzzu.app.data.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import com.palmzzu.app.domain.AppRelease
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * 应用内下载 + 校验 + 唤起系统安装器。
 *
 * ## 为什么必须校验三层（顺序即防线）
 *
 * 1. **SHA-256**（GitHub Release 资产 digest 或 CNB 镜像清单）：防传输损坏、防缓存串包。
 * 2. **签名摘要与本机一致**：这是根本防线 —— 下载链路或任何缓存节点被替换，
 *    签名对不上就装不上。
 * 3. **versionCode 严格递增**：防降级攻击（拿旧版覆盖新版，旧版可能有已知漏洞）。
 *
 * ## 为什么不能全静默安装
 *
 * minSdk 31（Android 12+）下 `REQUEST_INSTALL_PACKAGES` 只允许**拉起系统安装器**，
 * 用户必须点一次「安装」。所以这里的目标是「应用内下载 + 一键跳系统确认」，
 * 而不是绕过系统。首次还需用户到系统设置里允许「安装未知应用」，界面负责引导。
 */
class UpdateDownloader(private val context: Context) {

    sealed interface Outcome {
        /** 校验通过，文件已落在 [file]，等用户点安装 */
        data class Ready(val file: File, val sourceLabel: String) : Outcome

        /** 全部源都失败；[message] 可直接展示给用户 */
        data class Failed(val message: String) : Outcome

        /** 用户取消（不是错误，界面应恢复初始态） */
        data object Cancelled : Outcome
    }

    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        // 不下 callTimeout：7MB 在校园网可能要几分钟，超时应该由用户取消来终止
        .build()

    @Volatile
    private var activeCall: Call? = null

    @Volatile
    private var readyFile: File? = null

    /** 取消当前下载（断点文件保留，下次重试可以续传） */
    fun cancel() {
        activeCall?.cancel()
        activeCall = null
    }

    fun hasReadyFile(): Boolean = readyFile?.isFile == true

    /** 拉起系统安装器；返回 false 表示既没有就绪文件，也没有可处理的应用 */
    fun install(): Boolean {
        val file = readyFile?.takeIf { it.isFile } ?: return false
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { context.startActivity(intent) }.isSuccess
    }

    /** 是否已被允许安装未知应用（Android 8+ 的按应用授权） */
    fun canInstallPackages(): Boolean =
        runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)

    /** 跳到本应用的「安装未知应用」授权页 */
    fun openInstallSettings(): Boolean {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(intent) }.isSuccess
    }

    /**
     * 按 [AppRelease.downloads] 的顺序逐个尝试；任一源通过全部校验即返回。
     *
     * [onSource] 在每个源开始前回调（换源时界面要能从「校验中」切回「下载中」）；
     * [onProgress] 会被高频调用，调用方负责节流重组；[onVerifying] 在校验开始时回调一次，
     * 让界面从「下载中」切到「校验中」（7MB 的哈希 + 签名解析大约几百毫秒）。
     */
    suspend fun download(
        release: AppRelease,
        onSource: (label: String) -> Unit,
        onProgress: (read: Long, total: Long) -> Unit,
        onVerifying: () -> Unit,
    ): Outcome = withContext(Dispatchers.IO) {
        if (release.downloads.isEmpty()) return@withContext Outcome.Failed("这一版没有可下载的安装包")

        val dir = File(context.filesDir, "updates").apply { mkdirs() }
        val target = File(dir, UpdateVerifier.fileNameFor(release.version))
        var lastError = "没有可用的下载地址"

        release.downloads.forEachIndexed { index, source ->
            currentCoroutineContext().ensureActive()
            // 每个源一个断点文件：换源不能续传（两个源的字节流拼起来一定是坏包）
            val part = File(dir, "${target.name}.part$index")

            onSource(source.label)
            onProgress(if (part.exists()) part.length() else 0L, release.sizeBytes ?: 0L)
            val fetched = fetchTo(part, source.url, release.sizeBytes, onProgress)
            if (!fetched) {
                // 保留断点文件：网络中断后重试可从断点续传。
                // 真损坏的包会在哈希/签名校验失败时被删掉，不会卡住后续尝试。
                lastError = "无法从${source.label}下载，已尝试下一个源"
                return@forEachIndexed
            }

            onVerifying()
            verifyHash(part, release.sha256)?.let { error ->
                part.delete()
                lastError = error
                return@forEachIndexed
            }
            verifyApk(part)?.let { error ->
                part.delete()
                lastError = error
                return@forEachIndexed
            }

            if (target.exists()) target.delete()
            if (!part.renameTo(target)) {
                // rename 失败（跨分区/占用）时退回复制；复制成功再删断点文件
                runCatching { part.copyTo(target, overwrite = true) }
                    .onSuccess { part.delete() }
                    .onFailure {
                        part.delete()
                        lastError = "保存安装包失败：${it.message ?: "存储空间不足"}"
                        return@forEachIndexed
                    }
            }
            readyFile = target
            return@withContext Outcome.Ready(target, source.label)
        }

        Outcome.Failed(lastError)
    }

    /**
     * 单源下载，支持 Range 续传。
     *
     * 返回 false 表示这个源不可用（HTTP 错误 / 连接失败）；抛出的 CancellationException
     * 交给上层处理，不在这里吞掉 —— 取消和「失败」是两种状态。
     */
    private suspend fun fetchTo(
        part: File,
        url: String,
        declaredSize: Long?,
        onProgress: (Long, Long) -> Unit,
    ): Boolean {
        val existing = if (part.exists()) part.length() else 0L
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "PalmZZU-Android")
            .apply { if (existing > 0) header("Range", "bytes=$existing-") }
            .build()

        val call = http.newCall(request)
        activeCall = call
        try {
            var restartFromZero = false
            call.execute().use { response ->
                if (response.code == 416 && existing > 0) {
                    // 断点文件已完整或比远端大（进程在改名前被杀 / 资产被替换）：
                    // 删掉断点从头下一次，否则这个源会永久卡在 416。
                    restartFromZero = true
                    return@use
                }
                if (!response.isSuccessful) return false
                val body = response.body ?: return false
                // 206 = 服务端接受了 Range；200 = 忽略 Range，必须从 0 重写
                val append = response.code == 206 && existing > 0
                val startOffset = if (append) existing else 0L
                val contentLength = body.contentLength()
                val total = when {
                    contentLength > 0 -> startOffset + contentLength
                    declaredSize != null && declaredSize > 0 -> declaredSize
                    else -> 0L
                }

                var read = startOffset
                var lastEmit = 0L
                val buffer = ByteArray(64 * 1024)
                FileOutputStream(part, append).use { out ->
                    body.byteStream().use { input ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val n = input.read(buffer)
                            if (n < 0) break
                            out.write(buffer, 0, n)
                            read += n
                            val now = System.currentTimeMillis()
                            if (now - lastEmit >= 120) {
                                lastEmit = now
                                onProgress(read, total)
                            }
                        }
                    }
                }
                onProgress(read, if (total > 0) total else read)
                // 有声明大小时做一次完整性检查：短读说明连接被中途掐断，不能让半个包进校验
                return declaredSize == null || declaredSize <= 0 || part.length() >= declaredSize
            }
            if (restartFromZero) {
                part.delete()
                return fetchTo(part, url, declaredSize, onProgress)
            }
            return false
        } catch (e: IOException) {
            return false
        } finally {
            activeCall = null
        }
    }

    /** 哈希不符 → 删包换源；没提供哈希 → 跳过（签名校验仍在） */
    private fun verifyHash(file: File, expectedRaw: String?): String? {
        val expected = UpdateVerifier.normalizeSha256(expectedRaw) ?: return null
        val actual = sha256(file)
        return if (actual == expected) null else "安装包校验失败（哈希不符），已丢弃并尝试换源"
    }

    /**
     * 包名 + 签名 + 版本三项校验。
     *
     * 注意 `getPackageArchiveInfo` 的签名信息在 API 28+ 才可靠（本项目 minSdk 31，
     * 不需要兼容分支）；取不到签名一律按失败处理 —— 宁可不装，也不能装来路不明的包。
     */
    private fun verifyApk(file: File): String? {
        val pm = context.packageManager
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        val archive = pm.getPackageArchiveInfo(file.absolutePath, flags)
            ?: return "下载的文件不是可安装的 APK"
        if (archive.packageName != context.packageName) {
            return "安装包包名不符（${archive.packageName}），已拦截"
        }

        val local = runCatching { pm.getPackageInfo(context.packageName, flags) }.getOrNull()
            ?: return "读不到本机安装信息，无法校验签名"
        val archiveSigners = archive.signingInfo?.apkContentsSigners.orEmpty()
        val localSigners = local.signingInfo?.apkContentsSigners.orEmpty()
        if (archiveSigners.isEmpty() || localSigners.isEmpty()) {
            return "安装包缺少签名信息，已拦截"
        }
        val sameSigner = archiveSigners.any { candidate ->
            localSigners.any { installed -> candidate.toByteArray().contentEquals(installed.toByteArray()) }
        }
        if (!sameSigner) {
            return "签名与本机不一致，已拦截（安装包可能被篡改，或换了签名密钥）"
        }

        // 只信 APK 自身的 versionCode：远端接口不提供构建号，读包里的值最可靠
        if (!UpdateVerifier.isUpgrade(archive.longVersionCode, local.longVersionCode)) {
            return "安装包版本（${archive.longVersionCode}）不高于当前版本（${local.longVersionCode}），已拦截"
        }
        return null
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
