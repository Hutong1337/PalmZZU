package com.palmzzu.app.domain

/**
 * 一次兑付尝试的结果。
 *
 * 界面对「订单号不存在」与「已过期」给同一句提示（服务端也刻意不区分），
 * 避免这个接口被用来探测某个订单号是否真实存在。
 */
sealed interface RedeemResult {

    /** 兑换成功；[until] 是服务端按「订单起始日 + 4 年」算好的到期日（ISO-8601） */
    data class Ok(val until: String) : RedeemResult

    /** 订单号不存在，或对应的赞助已过期 */
    data object NotFound : RedeemResult

    /** 订单号已兑付过：一次性凭据已被使用，不能再兑换 */
    data object AlreadyUsed : RedeemResult

    /** 本地就能判出的无效输入（太短、全是空格） */
    data object InvalidInput : RedeemResult

    /** 网络不通、服务异常、返回体无法解析——一律当作"稍后再试" */
    data object Network : RedeemResult

    /** 兑付接口尚未配置（`SponsorEndpoints.CLAIM_URL` 为空），入口本不该出现 */
    data object NotEnabled : RedeemResult
}
