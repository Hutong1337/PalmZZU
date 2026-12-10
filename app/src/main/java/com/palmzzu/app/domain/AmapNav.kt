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

    private val LAT_PARAM = Regex("""[?&\s](?:lat|dlat)=(-?\d{1,3}(?:\.\d{2,15}))""", RegexOption.IGNORE_CASE)
    private val LON_PARAM = Regex("""[?&\s](?:lon|lng|dlon|dlng)=(-?\d{1,3}(?:\.\d{2,15}))""", RegexOption.IGNORE_CASE)
    private val PAIR = Regex("""(-?\d{1,3}(?:\.\d{2,15}))\s*[,，]\s*(-?\d{1,3}(?:\.\d{2,15}))""")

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
        return NavParseResult.Failed(
            "没找到经纬度：可粘贴高德「分享 → 复制链接」的整段内容，或形如 34.817,113.531 的坐标",
        )
    }

    /** 短链域名；这些链接需要联网展开后才能拿到坐标。 */
    private val SHORT_HOSTS = setOf("surl.amap.com", "a.amap.com", "amap.com", "m.amap.com")
    private val HOST = Regex("""^https?://([^/?#]+)""")
    private val URL_IN_TEXT = Regex("""https?://[^\s，。；、）)】\]]+""")

    /**
     * 从「分享文本」里取出第一个链接。
     *
     * 高德分享出来的往往不是一条裸链接，而是「地点名 + 地址 + 链接」多行文本
     * （例如「高等教育\n科学大道100号…\nhttps://surl.amap.com/xxxx」），
     * 所以不能拿整段文本直接当 URL 用。
     */
    fun extractUrl(raw: String): String? {
        val match = URL_IN_TEXT.find(raw) ?: return null
        return match.value.trimEnd('.', ',', ';', '，', '。', '；', '!', '！')
    }

    /**
     * 是否是「需要联网展开」的高德短链（如 `https://surl.amap.com/hl7YLZIY10S`）。
     *
     * 已经带坐标的分享链接（uri.amap.com/marker?position=…、POI 页 lat=/lon=）不算短链，
     * 直接本地解析即可，不该为了它去发网络请求。
     */
    fun looksLikeShortLink(raw: String): Boolean {
        val text = raw.trim()
        val url = extractUrl(text) ?: text
        val host = HOST.find(url)?.groupValues?.get(1)
            ?.substringBefore(':')?.lowercase()
            ?: return false
        if (host !in SHORT_HOSTS) return false
        return parse(text) !is NavParseResult.Ok
    }

    /**
     * URL 解码候选：高德短链 302 后的 `mo=` 参数会把目标地址套两层 URL 编码，
     * 解一层不够、解三层会把中文解坏，所以按「解两层 → 解一层 → 原文」给出候选。
     * 纯函数，便于单测；网络请求不在这里。
     */
    internal fun decodedCandidates(raw: String): List<String> {
        val once = runCatching { java.net.URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw)
        val twice = runCatching { java.net.URLDecoder.decode(once, "UTF-8") }.getOrDefault(once)
        return listOf(twice, once, raw)
    }

    /**
     * 高德 App 的**路线规划** scheme：只提供骑行与步行两种方式，不提供驾车。
     *
     * ⚠️ 必须用 `amapuri://route/plan/`（高德官方 Android 入口），不能用 `androidamap://route`：
     * 后者是 iOS `iosamap://path` 的别名形态，新版高德 App 收到它时会**忽略 `t`**、
     * 直接落到「驾车」路线页 —— 这正是用户反馈「点骑行/步行，结果都是驾车」的原因。
     *
     * 参数要点：
     * - `dev=0`：坐标已是高德坐标系（GCJ-02），不需要再做偏移；
     * - `t=2` 步行 / `t=3` 骑行（骑行需高德 V7.88+）；
     * - 不传 `slat/slon`：由高德把**当前定位**当起点，符合"从我现在的位置过去"的语义。
     */
    fun amapRouteUri(p: NavPoint, mode: NavMode): String {
        val name = URLEncoder.encode(p.name.ifBlank { "教室" }, "UTF-8")
        return "amapuri://route/plan/?sourceApplication=PalmZZU" +
            "&dlat=${p.lat}&dlon=${p.lng}&dname=$name&dev=0&t=${mode.amapT}"
    }

    /**
     * 老版本高德的兼容入口：少数机型只认 `androidamap://route/plan/`（同样是 plan 路径，
     * 不是 `androidamap://route`）。作为第二跳尝试，不改变任何参数语义。
     */
    fun amapRouteUriCompat(p: NavPoint, mode: NavMode): String {
        val name = URLEncoder.encode(p.name.ifBlank { "教室" }, "UTF-8")
        return "androidamap://route/plan/?sourceApplication=PalmZZU" +
            "&dlat=${p.lat}&dlon=${p.lng}&dname=$name&dev=0&t=${mode.amapT}"
    }

    /** 依次尝试的高德 App 链接：官方 amapuri 优先，老版本 androidamap 兜底。 */
    fun amapRouteUris(p: NavPoint, mode: NavMode): List<String> =
        listOf(amapRouteUri(p, mode), amapRouteUriCompat(p, mode))

    /** 高德 Web 兜底：没装 App 时用浏览器打开（会提示唤起或在线导航） */
    fun webNaviUri(p: NavPoint, mode: NavMode): String {
        val name = URLEncoder.encode(p.name.ifBlank { "教室" }, "UTF-8")
        // callnative=1 让手机浏览器优先唤起高德 App；mode 决定骑行/步行，绝不传 car
        return "https://uri.amap.com/navigation?to=${p.lng},${p.lat},$name" +
            "&mode=${mode.webMode}&src=palmzzu&coordinate=gaode&callnative=1"
    }
}

/** 教室导航的两种出行方式（产品要求：不提供机动车导航）。 */
enum class NavMode(val label: String, val amapT: Int, val webMode: String) {
    RIDE("骑行导航", 3, "ride"),
    WALK("步行导航", 2, "walk"),
}
