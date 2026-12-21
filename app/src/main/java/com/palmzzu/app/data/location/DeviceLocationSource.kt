package com.palmzzu.app.data.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import com.palmzzu.app.domain.xuexitong.DeviceLocationFix
import com.palmzzu.app.domain.xuexitong.DeviceLocationResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * 一次性的前台系统定位（minSdk 31，直接用系统 [LocationManager]，不引入高德/百度定位 SDK）。
 *
 * - 只在前台、用户点「获取当前位置」后调用；权限由页面申请，这里再兜底检查一次。
 * - GPS 与 NETWORK 并发请求，谁先给出可用坐标先用谁；精度够好（≤ 50 米）就提前结束，
 *   否则等到超时（默认 10 秒）。
 * - 超时/失败时回退最近 2 分钟内的 lastKnownLocation（标记 [DeviceLocationFix.fromLastKnown]）。
 * - 检测到模拟定位（[Location.isMock]）直接拒绝，绝不填入。
 * - 定位被取消（离开页面）时会取消底层请求并关闭通道。
 */
class DeviceLocationSource(
    context: Context,
    private val timeoutMs: Long = DEFAULT_TIMEOUT_MS,
) {
    private val appContext = context.applicationContext

    @SuppressLint("MissingPermission")
    suspend fun currentLocation(): DeviceLocationResult {
        if (!hasLocationPermission(appContext)) {
            return DeviceLocationResult.Failed("没有定位权限：可到系统设置开启，或改用「粘贴高德位置」")
        }
        val manager = appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return DeviceLocationResult.Failed("系统定位服务不可用，请改用「粘贴高德位置」")

        val providers = buildList {
            if (runCatching { manager.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false)) {
                add(LocationManager.GPS_PROVIDER)
            }
            if (runCatching { manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false)) {
                add(LocationManager.NETWORK_PROVIDER)
            }
        }
        if (providers.isEmpty()) {
            return DeviceLocationResult.Failed("系统定位已关闭：请打开定位开关后重试，或改用「粘贴高德位置」")
        }

        val fresh = try {
            requestFresh(manager, providers)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
        val usableFresh = fresh.filterNot { it.isMock }
        if (usableFresh.isNotEmpty()) {
            return bestOf(usableFresh)?.let { toOk(it, fromLastKnown = false) }
                ?: DeviceLocationResult.Failed("没有拿到可用定位，请改用「粘贴高德位置」")
        }
        if (fresh.any { it.isMock }) {
            return DeviceLocationResult.Failed("检测到模拟定位：请关闭模拟位置后重试，或改用粘贴真实位置")
        }

        val now = System.currentTimeMillis()
        val lastKnown = providers.mapNotNull { provider ->
            runCatching { manager.getLastKnownLocation(provider) }.getOrNull()
        }
        val freshEnough = lastKnown.filter { loc ->
            !loc.isMock && loc.time > 0 && now - loc.time in 0..LAST_KNOWN_MAX_AGE_MS
        }
        val fallback = bestOf(freshEnough)
            ?: return DeviceLocationResult.Failed("定位超时：室内可到窗边重试，或改用「粘贴高德位置」")
        return toOk(fallback, fromLastKnown = true)
    }

    /** 并发请求 GPS / NETWORK；拿到精度足够好的就提前返回，超时返回已经拿到的部分。 */
    private suspend fun requestFresh(manager: LocationManager, providers: List<String>): List<Location> {
        val channel = Channel<Location?>(Channel.UNLIMITED)
        val signal = CancellationSignal()
        val job: Job = CoroutineScope(Dispatchers.Main.immediate).launch {
            providers.forEach { provider ->
                launch {
                    val loc = try {
                        requestOnce(manager, provider, signal)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                    runCatching { channel.trySend(loc) }
                }
            }
        }
        val out = ArrayList<Location>(providers.size)
        try {
            withTimeoutOrNull(timeoutMs) {
                repeat(providers.size) {
                    val loc = channel.receive() ?: return@repeat
                    out += loc
                    if (accuracyOf(loc) <= GOOD_ACCURACY_M) return@withTimeoutOrNull
                }
            }
        } finally {
            signal.cancel()
            job.cancel()
            channel.close()
        }
        return out
    }

    @SuppressLint("MissingPermission")
    private suspend fun requestOnce(
        manager: LocationManager,
        provider: String,
        signal: CancellationSignal,
    ): Location? = suspendCancellableCoroutine { cont ->
        try {
            manager.getCurrentLocation(
                provider,
                signal,
                ContextCompat.getMainExecutor(appContext),
            ) { loc ->
                if (cont.isActive) cont.resume(loc)
            }
        } catch (e: SecurityException) {
            if (cont.isActive) cont.resume(null)
        } catch (_: Exception) {
            if (cont.isActive) cont.resume(null)
        }
    }

    private fun toOk(loc: Location, fromLastKnown: Boolean): DeviceLocationResult.Ok =
        DeviceLocationResult.Ok(
            DeviceLocationFix(
                latitude = loc.latitude,
                longitude = loc.longitude,
                accuracyMeters = if (loc.hasAccuracy() && loc.accuracy > 0f) loc.accuracy else null,
                timestampMs = loc.time,
                fromLastKnown = fromLastKnown,
            ),
        )

    private fun bestOf(list: List<Location>): Location? =
        list.minByOrNull { accuracyOf(it) }

    private fun accuracyOf(loc: Location): Float =
        if (loc.hasAccuracy() && loc.accuracy > 0f) loc.accuracy else UNKNOWN_ACCURACY_M

    companion object {
        const val DEFAULT_TIMEOUT_MS = 10_000L
        private const val GOOD_ACCURACY_M = 50f
        private const val UNKNOWN_ACCURACY_M = 9_999f
        private const val LAST_KNOWN_MAX_AGE_MS = 2 * 60 * 1000L

        fun hasLocationPermission(context: Context): Boolean =
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
    }
}