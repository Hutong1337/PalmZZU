package com.palmzzu.app.data.xuexitong

import com.palmzzu.app.data.auth.TokenStore
import com.palmzzu.app.domain.xuexitong.XuexitongSignRules
import com.palmzzu.app.domain.xuexitong.XuexitongSignSession
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 学习通会话的**快照来源**（与 `LibSessionSource` / `GmsScheduleSource` 同构）。
 *
 * 登录**只**发生在现有「作业系统」WebView 里：这里只保存 WebView 的 Cookie 头
 * （加密落在 `TokenStore`），不存账号密码、不另做登录表单、不做自动重登。
 */
interface XuexitongSessionSource {
    /** 当前 Cookie 头（`k=v; k2=v2`）；未连接时返回 null */
    fun current(): String?

    fun hasSession(): Boolean

    /** 最近一次捕获/更新的时间（毫秒，0 = 从未捕获） */
    fun capturedAt(): Long

    /** 上次请求是否被判会话失效（登录页 / 401 / 302 到 passport） */
    fun isExpired(): Boolean

    fun markExpired(value: Boolean)

    /** 会话签名（优先 `_uid`/`UID`，否则整串哈希）：用于识别「换了账号」 */
    fun signature(): String?

    /** 退出登录 / 换账号时清空（TokenStore.clearAll() 会连带清掉存储字段） */
    fun clear()

    /**
     * 签到可用会话：Cookie 必须同时含 `_uid`（或 `UID`）与 `fid`。
     * 缺字段返回 null（签到页据此引导去「作业系统 → 学习通」重登，且零请求）。
     */
    fun signSession(): XuexitongSignSession? = XuexitongSignRules.signSessionOf(current())
}

/**
 * 学习通会话存储：Cookie 头落在 `TokenStore.xuexitongCookie`，
 * 随 `secure_prefs` 加密且不进任何备份（备份规则已排除该文件）。
 */
class XuexitongSessionStore(private val store: TokenStore) : XuexitongSessionSource {

    private val _expired = MutableStateFlow(false)

    /** 过期标记变化（捕获到新 Cookie 后清掉；请求判失效时置 true） */
    val expiredFlow: StateFlow<Boolean> = _expired.asStateFlow()

    override fun current(): String? = store.xuexitongCookie?.takeIf { it.isNotBlank() }

    override fun hasSession(): Boolean = !store.xuexitongCookie.isNullOrBlank()

    override fun capturedAt(): Long = store.xuexitongCookieAt

    override fun isExpired(): Boolean = _expired.value

    override fun markExpired(value: Boolean) {
        _expired.value = value
    }

    override fun clear() {
        store.xuexitongCookie = null
        store.xuexitongCookieAt = 0L
        _expired.value = false
    }

    /**
     * 现有作业 WebView 加载完学习通页面后调用：把各学习通域名取到的 Cookie 头合并进当前会话。
     *
     * @param cookies 域名 → Cookie 头（`CookieManager.getCookie(url)` 的非空返回值）。
     *                按传入顺序合并、同 key 后值覆盖，调用方把更具体的域名放后面。
     * @return 是否采集到了非空 Cookie。
     */
    fun onWebViewCookies(cookies: Map<String, String>): Boolean {
        val incoming = cookies.values.filter { it.isNotBlank() }
        if (incoming.isEmpty()) return false
        val existing = current()
        val merged = mergeCookieHeaders(existing, incoming)
        if (merged.isEmpty()) return false
        if (merged != existing) {
            store.xuexitongCookie = merged
            store.xuexitongCookieAt = System.currentTimeMillis()
            // 重新登录后 Cookie 会变：此时清掉「已失效」标记
            _expired.value = false
        }
        return true
    }

    /**
     * 会话签名：识别「换账号」。优先取用户标识 Cookie（`_uid` / `UID`），
     * 都没有时退回整串 Cookie 的哈希。
     */
    override fun signature(): String? = signatureOf(current())

    companion object {
        /** [signature] 的纯函数实现（可单测）；没有会话时返回 null。 */
        fun signatureOf(header: String?): String? {
            if (header.isNullOrBlank()) return null
            val pairs = parseCookiePairs(header)
            val uid = pairs["_uid"] ?: pairs["UID"]
            if (!uid.isNullOrBlank()) return "uid:$uid"
            return "hash:${header.hashCode().toString(16)}"
        }

        /**
         * 把已有 Cookie 头与若干新 Cookie 头合并成一条（纯函数，可单测）。
         *
         * 解析 `k=v; k2=v2`：段内用**第一个** `=` 分隔（值里可能有 `=`）；
         * 空段 / 没有 `=` / 空 key / 空 value / key 带空白的畸形段直接忽略；
         * 同 key 后值覆盖；结果按首次出现顺序拼成 `k=v; k2=v2`。
         */
        fun mergeCookieHeaders(existing: String?, incoming: Collection<String>): String {
            val pairs = LinkedHashMap<String, String>()
            if (!existing.isNullOrBlank()) pairs.putAll(parseCookiePairs(existing))
            for (header in incoming) {
                if (header.isBlank()) continue
                for ((k, v) in parseCookiePairs(header)) pairs[k] = v
            }
            if (pairs.isEmpty()) return ""
            return pairs.entries.joinToString("; ") { "${it.key}=${it.value}" }
        }

        private fun parseCookiePairs(header: String): Map<String, String> {
            val out = LinkedHashMap<String, String>()
            for (raw in header.split(';')) {
                val seg = raw.trim()
                if (seg.isEmpty()) continue
                val eq = seg.indexOf('=')
                if (eq <= 0) continue
                val key = seg.substring(0, eq).trim()
                val value = seg.substring(eq + 1).trim()
                if (key.isEmpty() || value.isEmpty()) continue
                if (key.any { it.isWhitespace() }) continue
                out[key] = value
            }
            return out
        }
    }
}
