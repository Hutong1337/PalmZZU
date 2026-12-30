package com.palmzzu.app.domain.pickup

/**
 * 运单号归一化与平台提示（纯规则，可 JVM 单测）。
 *
 * 规则来自《PALMZZU-PICKUP-PORTING-REPORT-v3》§5.1：
 * - 去掉空白/连字符并转大写；优先抽「快递前缀 + 字母数字段」；
 * - 否则取 10–20 位字母数字串；
 * - 纯 11 位手机号不算运单号。
 */
object PickupTrackingRules {

    /** 常见快递前缀（含顺丰 SF、圆通 YT 等；长前缀放前面避免被短前缀截断）。 */
    private const val PREFIXES =
        "SF|YT|JT|JD|ZTO|STO|YD|EMS|DB|KK|DPK|TT|YUNDA|JDVA|JDV|JDX|77|78"

    private val prefixedRegex = Regex("($PREFIXES)[A-Z0-9]{8,18}")
    private val genericRegex = Regex("[A-Z0-9]{10,20}")
    private val phoneRegex = Regex("^1[3-9]\\d{9}$")
    private val phoneTailRegex = Regex("^\\d{4}$")

    fun normalizeTrackingNo(raw: String): String {
        val cleaned = raw.trim().uppercase()
            .replace(Regex("[\\s\\-]"), "")
        if (cleaned.isEmpty()) return ""
        val prefixed = prefixedRegex.find(cleaned)?.value
        val candidate = prefixed ?: genericRegex.find(cleaned)?.value ?: return ""
        if (phoneRegex.matches(candidate)) return ""
        return candidate
    }

    fun isPhoneTail(s: String): Boolean = phoneTailRegex.matches(s)

    /** 单号平台提示：SF→SF；YT→TAOBAO；其它 null（按默认顺序尝试）。 */
    fun hintSource(normalized: String): PickupSource? = when {
        normalized.startsWith("SF") -> PickupSource.SF
        normalized.startsWith("YT") -> PickupSource.TAOBAO
        else -> null
    }

    /**
     * 物流轨迹文案是否表示「已在驿站完成取件」（菜鸟取件完成提示）。
     *
     * 用于把仅剩 IN_TRANSIT 的订单件（订单未确认收货，但轨迹已显示取件完成）提升为已签收。
     * 先排除「请凭取货码及时取件 / 待取件」等未完成提示，再匹配完成态关键词，避免误判。
     */
    fun isPickedUpTransitText(text: String?): Boolean {
        val t = text?.trim().orEmpty()
        if (t.isEmpty()) return false
        // 未完成态优先排除：这些文案里也含「取件 / 签收」二字
        if (t.contains("请凭") || t.contains("及时取件") || t.contains("待取") || t.contains("待提") ||
            t.contains("待领") || t.contains("待签收") || t.contains("未签收") || t.contains("未取") ||
            t.contains("取件码") || t.contains("取货码") || t.contains("前往取件") || t.contains("超时")
        ) {
            return false
        }
        return t.contains("完成取件") || t.contains("取件完成") || t.contains("已取件") ||
            t.contains("取件成功") || t.contains("已签收") || t.contains("签收成功")
    }

    /**
     * 结合物流轨迹修正订单件状态：仅当当前为 [PickupUiStatus.IN_TRANSIT] 且任一轨迹命中
     * 「完成取件」时提升为 [PickupUiStatus.PICKED]，其余原样返回。
     */
    /**
     * 状态文案是否明确表示「已签收 / 已取件」。
     *
     * 先排除「待签收 / 未签收 / 待取件」等未完成词——它们同样包含「签收」「取件」子串，
     * 直接 `contains("签收")` 会把驿站待取件误判成已签收。
     */
    fun isPickedStatusText(text: String?): Boolean {
        val t = text?.trim().orEmpty()
        if (t.isEmpty()) return false
        if (t.contains("待签收") || t.contains("未签收") || t.contains("待取") || t.contains("待提") ||
            t.contains("待领") || t.contains("未取") || t.contains("请凭") || t.contains("取件码") ||
            t.contains("取货码") || t.contains("前往取") || t.contains("未完成")
        ) {
            return false
        }
        return t.contains("已签收") || t.contains("签收成功") || t.contains("已取件") ||
            t.contains("已取货") || t.contains("已提货") || t.contains("取件完成") ||
            t.contains("完成取件") || t.contains("取件成功") || t.contains("已完成")
    }

    fun pickupStatusFromTransit(
        current: PickupUiStatus,
        trackDescriptions: List<String?>,
    ): PickupUiStatus = if (current == PickupUiStatus.IN_TRANSIT &&
        trackDescriptions.any { isPickedUpTransitText(it) }
    ) {
        PickupUiStatus.PICKED
    } else {
        current
    }
}