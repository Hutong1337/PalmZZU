package com.palmzzu.app.domain.homework

/**
 * 网页跳转该怎么处理。
 *
 * 这些规则来自实测：学习通登录页里
 *  - 《隐私政策》《用户协议》《客服》都是 `target="_blank"`，WebView 不开多窗口时点击**静默失效**；
 *  - 「微信 / QQ」第三方登录用 `location.href` 跳到 `/oauth2/...`，最终可能落到 `weixin://`；
 *  - 登录成功后会跳到 `http://i.mooc.chaoxing.com/space/index`（明文），被 Android 的明文策略拦掉。
 *
 * 所以「点不动」不是页面坏了，而是我们把这些跳转吞掉了。这里把「吞掉」改成分类处理：
 * 页面内加载 / 交给外部应用 / 明确拒绝并给提示。
 */
enum class WebLinkTarget {
    /** 留在作业 WebView 里继续加载。 */
    IN_PAGE,

    /** 交给系统里的别的应用（微信、支付宝、拨号、邮件…）。 */
    EXTERNAL_APP,

    /** 不加载也不外跳，由调用方给用户一句提示。 */
    BLOCKED,
}

object WebLinkPolicy {
    /** 这些协议要交给对应 App：微信登录、支付宝、QQ、拨号、邮件等。 */
    private val EXTERNAL_SCHEMES = setOf(
        "weixin", "wechat",
        "alipays", "alipay",
        "mqq", "mqqapi", "mqqwpa", "mqqopensdkapi",
        "tel", "mailto", "sms", "geo",
        "intent", "market",
        "baiduboxapp", "upwallet",
    )

    /** 这些是页面脚本用的，交给 WebView 自己处理，不走 URL 拦截。 */
    private val INTERNAL_SCHEMES = setOf("javascript", "data", "about", "blob")

    /**
     * 只认「冒号前、且冒号前不含 / ? #」的形状，避免把
     * `https://host/a:b` 里的 a 当协议。
     */
    fun schemeOf(url: String?): String? {
        val value = url?.trim().orEmpty()
        if (value.isEmpty()) return null
        val colon = value.indexOf(':')
        if (colon <= 0) return null
        val head = value.substring(0, colon)
        if (head.any { it == '/' || it == '?' || it == '#' || it.isWhitespace() }) return null
        return head.lowercase()
    }

    fun classify(url: String?): WebLinkTarget {
        val scheme = schemeOf(url) ?: return WebLinkTarget.BLOCKED
        return when (scheme) {
            "http", "https" -> WebLinkTarget.IN_PAGE
            in INTERNAL_SCHEMES -> WebLinkTarget.BLOCKED
            in EXTERNAL_SCHEMES -> WebLinkTarget.EXTERNAL_APP
            else -> WebLinkTarget.BLOCKED
        }
    }

    /**
     * 页面脚本自己的协议（`javascript:` / `about:` / `data:` / `blob:`）。
     *
     * 这些**必须交回 WebView**，不能由 URL 拦截器返回 true ——
     * 学习通的「新用户注册 / 验证码登录 / 登录」全是
     * `<a href="javaScript:void(0)" onclick="...">`，拦截器一旦接管，
     * 不同内核版本下就会出现「按钮有按压反馈但没有任何响应」。
     */
    fun isPageScriptScheme(scheme: String?): Boolean =
        scheme?.lowercase() in INTERNAL_SCHEMES

    /** 雨课堂（含长江/荷塘等分站）：登录方式要限定为账号（手机号）登录。 */
    fun isYuketangHost(host: String?): Boolean {
        val value = host?.lowercase()?.trim().orEmpty()
        if (value.isEmpty()) return false
        return value == "yuketang.cn" || value.endsWith(".yuketang.cn")
    }

    /** 学习通 / 超星域名：登录页脚本健康检查只在这里做。 */
    fun isChaoxingHost(host: String?): Boolean {
        val value = host?.lowercase()?.trim().orEmpty()
        if (value.isEmpty()) return false
        return value == "chaoxing.com" ||
            value.endsWith(".chaoxing.com") ||
            value == "chaoxing.cn" ||
            value.endsWith(".chaoxing.cn")
    }
}
