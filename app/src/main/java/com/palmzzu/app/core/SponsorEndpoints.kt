package com.palmzzu.app.core

/**
 * 赞助与兑付相关的**全部**外部地址（唯一真源）。
 *
 * 为什么单独一个 object 而不是塞进 [UpdateEndpoints]：那条链路讲的是「版本从哪来」，
 * 这里讲的是「赞助身份怎么确认」，两件事失败时的影响面完全不同。
 */
object SponsorEndpoints {

    /** 赞助入口（爱发电）。与 README、档位说明、自媒体口播保持一致 */
    const val SPONSOR_PAGE = "https://afdian.com/a/PalmZZU"

    /**
     * 兑付接口：`POST`，body `{"orderNo":"..."}`，返回 `{"ok":true,"since":"…","until":"…"}`。
     *
     * **空串 = 未启用**：此时关于页不显示「我已赞助」入口，而不是让用户点了必然失败。
     * 部署阿里云 FC 后把完整地址填进来即可（见仓库外 `sponsor-backend/README.md`）。
     *
     * 为什么客户端不做离线校验：盐只存在服务端，App 没有任何离线判定能力。
     * 这也意味着兑付必须联网——只在用户主动点「兑换」时发生，不涉及任何自动上报。
     */
    const val CLAIM_URL = "https://sponsor-nbadlovwxq.cn-hangzhou.fcapp.run/claim"
}
