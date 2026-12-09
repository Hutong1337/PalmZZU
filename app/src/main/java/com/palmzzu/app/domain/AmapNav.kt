package com.palmzzu.app.domain

import kotlinx.serialization.Serializable
import java.net.URLEncoder

/**
 * 一节课的「教室导航点」（高德坐标系 GCJ-02）。
 *
 * 为什么要单独存：课表里的教室只是「材料馆 504」这种文字，高德并不认识；
 * 用户在课表长按某节课 → 从高德地图里把该教室的路径点粘进来，绑定到
 * 「课程代码 + 教室」这条键上，以后同一间教室的课都能直接导航。
 */
@Serializable
data class NavPoint(
    val lat: Double,
    val lng: Double,
    /** 展示名（默认用课表里的教室文字） */
    val name: String = "",
)

/** 解析结果：成功带上点，失败带一句能给用户看的原因 */
sealed interface NavParseResult {
    data class Ok(val point: NavPoint) : NavParseResult
    data class Failed(val reason: String) : NavParseResult
}

/**
 * 高德「路径点 / 位置分享」解析与导航链接构造。
 *
 * 用户从高德复制出来的东西有几种常见形态，全部兼容：
 *  - `androidamap://navi?...&lat=34.817&lon=113.531...`（分享的导航链接）
 *  - `https://uri.amap.com/marker?position=113.531,34.817&name=...`
 *  - `...?lat=34.817&lon=113.531`（POI 详情页参数）
 *  - 纯文本坐标 `113.531,34.817` 或 `34.817,113.531`
 *
 * 高德的顺序是 **经度在前**（lng,lat），但用户手抄时常写成纬度在前，
 * 所以一对数字要按中国经纬度范围判一次方向，判不出来才报错。
 */
object AmapNav {

    private val LAT_PARAM = Regex("""[?&\s](?:lat|dlat)=(-?\d{1,3}(?:\.\d{2,8}))""", RegexOption.IGNORE_CASE)
    private val LON_PARAM = Regex("""[?&\s](?:lon|lng|dlon|dlng)=(-?\d{1,3}(?:\.\d{2,8}))""", RegexOption.IGNORE_CASE)
    private val PAIR = Regex("""(-?\d{1,3}(?:\.\d{2,8}))\s*[,，]\s*(-?\d{1,3}(?:\.\d{2,8}))""")

    /** 中国境内粗范围（含港澳台与南海），只用来判定「哪个是经度」 */
    private fun validLng(v: Double) = v in 70.0..140.0
    private fun validLat(v: Double) = v in 3.0..60.0

    /** 课程键：课程代码（空则课程名）+ 教室；同一门课换教室会得到不同的键 */
    fun classKey(courseCode: String, courseName: String, room: String?): String {
        val course = courseCode.ifBlank { courseName }.trim()
        return "$course|${room.orEmpty().trim()}"
    }

    fun parse(raw: String): NavParseResult {
        val text = raw.trim()
        if (text.isEmpty()) return NavParseResult.Failed("先粘贴高德里的路径点或分享链接")

        // ① 显式参数（最可靠）
        val latParam = LAT_PARAM.find(text)?.groupValues?.get(1)?.toDoubleOrNull()
        val lonParam = LON_PARAM.find(text)?.groupValues?.get(1)?.toDoubleOrNull()
        if (latParam != null && lonParam != null) {
            return if (validLat(latParam) && validLng(lonParam)) {
                NavParseResult.Ok(NavPoint(lat = latParam, lng = lonParam))
            } else {
                NavParseResult.Failed("经纬度超出中国范围：$lonParam,$latParam")
            }
        }

        // ② 一对数字（position=113.5,34.8 / 纯文本都走这里）
        for (m in PAIR.findAll(text)) {
            val a = m.groupValues[1].toDoubleOrNull() ?: continue
            val b = m.groupValues[2].toDoubleOrNull() ?: continue
            when {
                validLng(a) && validLat(b) -> return NavParseResult.Ok(NavPoint(lat = b, lng = a))
                validLat(a) && validLng(b) -> return NavParseResult.Ok(NavPoint(lat = a, lng = b))
            }
        }
        return NavParseResult.Failed("没找到经纬度，可复制高德「分享 → 复制链接」或形如 113.531,34.817 的坐标")
    }

    /** 高德 App 的导航 scheme（带 package 时会直接调到高德，未安装会抛） */
    fun amapNaviUri(p: NavPoint): String =
        "androidamap://navi?sourceApplication=PalmZZU&lat=${p.lat}&lon=${p.lng}&dev=0&style=2"

    /** 高德 Web 兜底：没装 App 时用浏览器打开（会提示唤起或在线导航） */
    fun webNaviUri(p: NavPoint): String {
        val name = URLEncoder.encode(p.name.ifBlank { "教室" }, "UTF-8")
        // callnative=1 让手机浏览器优先唤起高德 App
        return "https://uri.amap.com/navigation?to=${p.lng},${p.lat},$name" +
            "&mode=car&policy=1&src=palmzzu&coordinate=gaode&callnative=1"
    }
}
