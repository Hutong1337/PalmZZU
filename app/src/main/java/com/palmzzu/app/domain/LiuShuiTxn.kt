package com.palmzzu.app.domain

/**
 * 一条流水（跨渠道的收支台账）的**领域模型**。
 *
 * 为什么单独存在：Room 实体 `data/db/LiuShuiTxnEntity` 是存储层实现细节，
 * 而统计口径（分类、额度、回顾）与界面展示都不该依赖它 —— 否则会出现
 * `domain → data` 反向依赖、`ui` 直连 `data.db`，分层从底层被穿透
 * （`tools/check-architecture.sh` 守的就是这条线）。
 *
 * 两个类型在仓库层做一次映射（见 `data/db/LiuShuiEntities.kt` 的 `toDomain` / `fromDomain`），
 * 字段一一对应，导入、去重、迁移逻辑都不受影响。
 *
 * 字段口径（与实体一致）：
 * - 金额一律用**分**（Long）：账单里是两位小数文本，浮点累加会漂移；
 * - [direction] 与 [amountCents] 分开存：金额恒为正，+1 收入 / -1 支出 / 0 不计收支；
 * - [counted] 决定这笔是否进入汇总、额度与周期回顾；
 * - [manualCategory] 存 [SpendingCategory] 的枚举名，空 = 走自动分类规则。
 */
data class LiuShuiTxn(
    val id: String,
    /** 来源渠道：alipay / wechat / card / manual */
    val source: String,
    /** 交易时间戳（毫秒）；解析失败为 0，排序时沉底 */
    val ts: Long,
    /** +1 收入 / -1 支出 / 0 不计收支 */
    val direction: Int,
    /** 金额（分），恒为正 */
    val amountCents: Long,
    val counterpart: String,
    val goods: String,
    val type: String,
    val status: String,
    /** 成功退款（分），0 表示没退款 */
    val refundCents: Long,
    val counted: Boolean,
    val importedAt: Long,
    /** 用户填的「来源」（如 生活费 / 兼职工资 / 报销）；空 = 没填 */
    val userSource: String = "",
    /** 用户填的「用途备注」；空 = 没填 */
    val note: String = "",
    /** 手动指定的消费分类（[SpendingCategory] 的枚举名）；空 = 自动分类 */
    val manualCategory: String = "",
) {
    val isExpense: Boolean get() = direction < 0

    val isIncome: Boolean get() = direction > 0
}
