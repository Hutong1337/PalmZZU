package com.palmzzu.app.domain.xuexitong

import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 坐标换算（纯 JVM，无 Android 依赖）。
 *
 * 学习通服务端要的是百度坐标系 **BD-09**（见 [XuexitongSignRules.shiftLocation] 注释）；
 * 而手机 GPS 给的是 WGS-84、高德分享链接/坐标是 GCJ-02，直接填会偏几百米。
 * 这里只做「单向换算到 BD-09」：
 *  - 系统定位：WGS-84 → GCJ-02 → BD-09（[wgs84ToBd09]）；
 *  - 高德粘贴：GCJ-02 → BD-09（[gcj02ToBd09]）。
 * 境外坐标保持原样，不做中国境内偏移。
 */
object XuexitongCoordinates {

    private const val PI = Math.PI
    private const val X_PI = PI * 3000.0 / 180.0
    private const val A = 6378245.0
    private const val EE = 0.00669342162296594323

    /** 中国境内粗范围（与常见的 GCJ-02 边界一致），只用来判断要不要加偏移。 */
    fun isOutOfChina(lat: Double, lon: Double): Boolean =
        lon < 72.004 || lon > 137.8347 || lat < 0.8293 || lat > 55.8271

    /** WGS-84 → GCJ-02（火星坐标）；境外原样返回。 */
    fun wgs84ToGcj02(lat: Double, lon: Double): Pair<Double, Double> {
        if (isOutOfChina(lat, lon)) return lat to lon
        var dLat = transformLat(lon - 105.0, lat - 35.0)
        var dLon = transformLon(lon - 105.0, lat - 35.0)
        val radLat = lat / 180.0 * PI
        var magic = sin(radLat)
        magic = 1 - EE * magic * magic
        val sqrtMagic = sqrt(magic)
        dLat = (dLat * 180.0) / ((A * (1 - EE)) / (magic * sqrtMagic) * PI)
        dLon = (dLon * 180.0) / (A / sqrtMagic * cos(radLat) * PI)
        return (lat + dLat) to (lon + dLon)
    }

    /** GCJ-02 → BD-09（百度坐标）；境外原样返回。 */
    fun gcj02ToBd09(lat: Double, lon: Double): Pair<Double, Double> {
        if (isOutOfChina(lat, lon)) return lat to lon
        val z = sqrt(lon * lon + lat * lat) + 0.00002 * sin(lat * X_PI)
        val theta = atan2(lat, lon) + 0.000003 * cos(lon * X_PI)
        val bdLat = z * sin(theta) + 0.006
        val bdLon = z * cos(theta) + 0.0065
        return bdLat to bdLon
    }

    /** WGS-84 → BD-09：系统定位 -> 学习通提交坐标。 */
    fun wgs84ToBd09(lat: Double, lon: Double): Pair<Double, Double> {
        if (isOutOfChina(lat, lon)) return lat to lon
        val (gLat, gLon) = wgs84ToGcj02(lat, lon)
        return gcj02ToBd09(gLat, gLon)
    }

    /** BD-09 → GCJ-02（反地理编码接口入参用），返回 `lat to lon`。 */
    fun bd09ToGcj02(lat: Double, lon: Double): Pair<Double, Double> {
        val x = lon - 0.0065
        val y = lat - 0.006
        val z = sqrt(x * x + y * y) - 0.00002 * sin(y * X_PI)
        val theta = atan2(y, x) - 0.000003 * cos(x * X_PI)
        val gcjLon = z * cos(theta)
        val gcjLat = z * sin(theta)
        return gcjLat to gcjLon
    }

    /** 转成学习通表单常用的纯数字文本：保留 6 位小数、固定英文小数点。 */
    fun format(lat: Double, lon: Double): Pair<String, String> =
        fmt(lat) to fmt(lon)

    fun fmt(value: Double): String = String.format(Locale.US, "%.6f", value)

    private fun transformLat(x: Double, y: Double): Double {
        var ret = -100.0 + 2.0 * x + 3.0 * y + 0.2 * y * y + 0.1 * x * y + 0.2 * sqrt(abs(x))
        ret += (20.0 * sin(6.0 * x * PI) + 20.0 * sin(2.0 * x * PI)) * 2.0 / 3.0
        ret += (20.0 * sin(y * PI) + 40.0 * sin(y / 3.0 * PI)) * 2.0 / 3.0
        ret += (160.0 * sin(y / 12.0 * PI) + 320.0 * sin(y * PI / 30.0)) * 2.0 / 3.0
        return ret
    }

    private fun transformLon(x: Double, y: Double): Double {
        var ret = 300.0 + x + 2.0 * y + 0.1 * x * x + 0.1 * x * y + 0.1 * sqrt(abs(x))
        ret += (20.0 * sin(6.0 * x * PI) + 20.0 * sin(2.0 * x * PI)) * 2.0 / 3.0
        ret += (20.0 * sin(x * PI) + 40.0 * sin(x / 3.0 * PI)) * 2.0 / 3.0
        ret += (150.0 * sin(x / 12.0 * PI) + 300.0 * sin(x / 30.0 * PI)) * 2.0 / 3.0
        return ret
    }
}