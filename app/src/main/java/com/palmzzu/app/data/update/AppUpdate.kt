package com.palmzzu.app.data.update

import android.content.Context
import com.palmzzu.app.AppGraph
import com.palmzzu.app.BuildConfig
import com.palmzzu.app.domain.AppRelease
import com.palmzzu.app.domain.UpdateDownloadPhase
import com.palmzzu.app.domain.UpdateDownloadState
import com.palmzzu.app.domain.UpdatePhase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * 检测更新的纯逻辑（有单测，见 AppUpdateTest）。
 *
 * 版本比较刻意用 **versionName 语义比较**：远端 release 只有 tag/versionName，
 * 用同一口径即可；激进用户从 0.32.4 direct 跳 0.33.0 也天然正确。
 * `versionCode` 只在**安装校验**里用（防降级），两套口径各司其职。
 */
object AppUpdate {

    /** 版本比较（纯逻辑本体在 `core/AppVersion.kt`，界面也要用） */
    fun compareVersions(a: String?, b: String?): Int = com.palmzzu.app.core.AppVersion.compare(a, b)

    /**
     * 红点 = 远端有比本地**新**的版本，且不是用户已经点过「不再提醒」的那一个。
     * 屏蔽只认具体版本：之后出了更新的版本，仍然会提醒 —— 所以这里只判不等。
     */
    fun shouldShowDot(current: String?, latest: String?, muted: String?): Boolean =
        com.palmzzu.app.core.AppVersion.shouldShowDot(current, latest, muted)

    /** 本机 versionName；读不到（理论不可能）返回空串，红点判定的所有比较都按「最旧」处理 */
    fun localVersion(context: Context): String =
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: ""

}

/**
 * 检测更新的进程内状态中心：更多页入口、弹窗、dock 角标共享同一份。
 *
 *  · 开屏自动查一次（[checkOnLaunch]，每个进程一次；关掉开关就不查。失败无声、红点不误报）；
 *  · 手动查（[checkExplicit]）给弹窗完整的 Checking→结论 状态；
 *  · 下载（[startDownload]）→ 校验 → [install]，状态在 [download] 里，可取消；
 *  · 「不再提醒」落在 UiPrefsStore（[setUpdateMutedVersion]），重启后依然生效。
 *
 * 为什么用 object：它是「一次运行内唯一」的东西，且需要在没有 ViewModel 的地方
 * （MainActivity 开屏、更多页）都能取到；状态用 StateFlow 暴露，ui 只经
 * `AppGraph.updateCenter` 访问，不 import 本包（架构护栏的要求）。
 */
object UpdateCenter {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * 读本地赞助状态；任何异常一律按**非赞助者**处理。
     *
     * 失败方向必须朝「只走 GitHub」：误判成赞助者会让非赞助者用到镜像源，
     * 而误判成非赞助者只是少一条加速链路，不影响更新能否完成。
     */
    private suspend fun sponsorActive(): Boolean =
        runCatching { AppGraph.sponsorStore.isSponsor() }.getOrDefault(false)

    /** 本地赞助测试包（`-PsponsorTest=true`）直接读 CNB 清单；发布构建恒为 false */
    private val preferCnbForTest: Boolean = BuildConfig.FORCE_SPONSOR

    private val _release = MutableStateFlow<AppRelease?>(null)

    /** 最近一次成功拉到的远端 release；null = 还没查到过（不等于没有新版） */
    val release: StateFlow<AppRelease?> = _release

    private val _phase = MutableStateFlow<UpdatePhase>(UpdatePhase.Idle)
    val phase: StateFlow<UpdatePhase> = _phase

    private val _download = MutableStateFlow(UpdateDownloadState())

    /** 应用内下载 / 校验 / 待安装的状态，弹窗直接渲染 */
    val download: StateFlow<UpdateDownloadState> = _download

    /** 「启动时自动检测更新」开关；关掉只影响开屏那次请求，手动检查照旧 */
    val autoCheckEnabled: StateFlow<Boolean> =
        AppGraph.uiPrefsStore.flow
            .map { it.autoUpdateCheck }
            .stateIn(scope, SharingStarted.WhileSubscribed(5_000), true)

    /** 被「不再提醒」的版本号；持久化在 UiPrefsStore，重启后依然生效 */
    val mutedVersion: StateFlow<String?> =
        AppGraph.uiPrefsStore.flow
            .map { it.updateMutedVersion }
            .stateIn(scope, SharingStarted.WhileSubscribed(5_000), null)

    /**
     * 本次进程是否已经自动弹过更新提示。
     *
     * 放这里而不是 Compose 的 remember：转屏、切深色、从后台回来都会重建 Activity，
     * remember 会丢，结果就是同一次运行里反复弹同一个版本。
     */
    @Volatile
    private var autoPrompted = false

    /** 本次运行是否已自动弹过（供界面避免重复弹窗） */
    fun autoPromptedThisRun(): Boolean = autoPrompted

    fun markAutoPrompted() {
        autoPrompted = true
    }

    /**
     * 开屏自动检测：**每个进程最多一次**。
     *
     * 转屏/深浅色切换会重建 Activity、再走一次 onCreate，但那不是"再次启动"，
     * 不该再打一次 GitHub；真正的冷启动进程是新的，标志自然复位。
     * 开关关掉时连请求都不发（GitHub 未登录接口 60 次/小时/IP，没必要浪费配额）。
     */
    fun checkOnLaunch() {
        if (!launchCheckStarted.compareAndSet(false, true)) return
        scope.launch {
            val enabled = runCatching {
                AppGraph.uiPrefsStore.flow.first().autoUpdateCheck
            }.getOrDefault(true)
            if (!enabled) return@launch

            val result = UpdateClient.fetch(
                isSponsor = sponsorActive(),
                preferCnb = preferCnbForTest,
            ) ?: return@launch
            _release.value = result
            // 只记成功：失败不写时间戳（仍是诊断信息，不再用于节流）
            runCatching { AppGraph.uiPrefsStore.setUpdateLastCheckMs(System.currentTimeMillis()) }
        }
    }

    private val launchCheckStarted = java.util.concurrent.atomic.AtomicBoolean(false)

    private var downloadJob: Job? = null

    /**
     * 每次开始/取消下载自增。迟到的进度回调拿旧 token 写入会被丢弃 ——
     * 否则「取消后进度条又跳回来」这种竞态会让用户以为没取消成功。
     */
    @Volatile
    private var downloadToken = 0

    @Volatile
    private var downloaderRef: UpdateDownloader? = null

    private fun downloader(): UpdateDownloader? {
        downloaderRef?.let { return it }
        val context = AppGraph.appContextOrNull() ?: return null
        return UpdateDownloader(context).also { downloaderRef = it }
    }

    /** 手动检查：完整走一遍 Checking → Done，结论状态由 phase + release 表达 */
    fun checkExplicit() {
        scope.launch {
            _phase.value = UpdatePhase.Checking
            val result = UpdateClient.fetch(
                isSponsor = sponsorActive(),
                preferCnb = preferCnbForTest,
            )
            if (result != null) {
                _release.value = result
                runCatching { AppGraph.uiPrefsStore.setUpdateLastCheckMs(System.currentTimeMillis()) }
            }
            _phase.value = UpdatePhase.Done
        }
    }

    /**
     * 开始下载当前 [release]；重复点击无副作用（已在下载就直接返回）。
     * 进度通过 [download] 暴露，界面不需要自己起协程。
     */
    fun startDownload() {
        val release = _release.value ?: return
        if (downloadJob?.isActive == true) return

        val token = ++downloadToken
        _download.value = UpdateDownloadState(
            phase = UpdateDownloadPhase.DOWNLOADING,
            totalBytes = release.sizeBytes ?: 0L,
            version = release.version,
        )

        downloadJob = scope.launch {
            val worker = downloader()
            if (worker == null) {
                _download.value = UpdateDownloadState(
                    phase = UpdateDownloadPhase.FAILED,
                    error = "应用上下文未就绪，请重启 App 后再试",
                    version = release.version,
                )
                return@launch
            }

            val outcome = try {
                worker.download(
                    release = release,
                    onSource = { label ->
                        if (token == downloadToken) {
                            // 换源时把状态切回下载中：否则上一源留下的「校验中」会一直挂着
                            _download.value = _download.value.copy(
                                phase = UpdateDownloadPhase.DOWNLOADING,
                                sourceLabel = label,
                                bytesRead = 0L,
                            )
                        }
                    },
                    onProgress = { read, total ->
                        if (token == downloadToken) {
                            val current = _download.value
                            if (current.phase == UpdateDownloadPhase.DOWNLOADING) {
                                _download.value = current.copy(
                                    bytesRead = read,
                                    totalBytes = if (total > 0) total else current.totalBytes,
                                )
                            }
                        }
                    },
                    onVerifying = {
                        if (token == downloadToken) {
                            _download.value = _download.value.copy(phase = UpdateDownloadPhase.VERIFYING)
                        }
                    },
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                UpdateDownloader.Outcome.Failed(e.message ?: "下载失败，请检查网络后重试")
            }

            if (token != downloadToken) return@launch
            when (outcome) {
                is UpdateDownloader.Outcome.Ready -> _download.value = UpdateDownloadState(
                    phase = UpdateDownloadPhase.READY,
                    bytesRead = outcome.file.length(),
                    totalBytes = outcome.file.length(),
                    sourceLabel = outcome.sourceLabel,
                    version = release.version,
                )
                is UpdateDownloader.Outcome.Failed -> _download.value = UpdateDownloadState(
                    phase = UpdateDownloadPhase.FAILED,
                    error = outcome.message,
                    version = release.version,
                )
                UpdateDownloader.Outcome.Cancelled -> _download.value = UpdateDownloadState()
            }
        }
    }

    /** 取消下载；断点文件保留，下次重试能续传 */
    fun cancelDownload() {
        downloadToken++
        downloadJob?.cancel()
        downloadJob = null
        downloader()?.cancel()
        _download.value = UpdateDownloadState()
    }

    /** 拉起系统安装器；返回 false 表示没有就绪文件或系统没有处理程序 */
    fun install(): Boolean = downloader()?.install() ?: false

    /** 是否已被允许安装未知应用 */
    fun canInstallPackages(): Boolean = downloader()?.canInstallPackages() ?: true

    /** 跳到系统「安装未知应用」授权页 */
    fun openInstallSettings(): Boolean = downloader()?.openInstallSettings() ?: false

    suspend fun setUpdateMutedVersion(v: String?) {
        AppGraph.uiPrefsStore.setUpdateMutedVersion(v)
    }
}
