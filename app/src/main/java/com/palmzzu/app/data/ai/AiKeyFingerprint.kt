package com.palmzzu.app.data.ai

import java.security.MessageDigest

/**
 * Key 的"指纹"：只用来区分"现在存的是哪一把"，**不泄露 Key 本身**。
 *
 * 为什么不做 `sk-****3f9a` 这种掩码：首尾各露几个字符，配合 DeepSeek 的
 * 固定前缀，等于把一部分真实密钥放在屏幕上；截图、投屏、共享屏幕时都可能外泄。
 * 这里改用 SHA-256 的前 4 个字节做标识 —— 不可逆、也无法和 Key 的任意片段对上，
 * 但两把不同的 Key 几乎不会撞（碰撞概率 1/2^32）。
 */
object AiKeyFingerprint {

    /** 返回形如 `3F7C-1A9B` 的 8 位十六进制；空 Key 返回 null。 */
    fun of(apiKey: String?): String? {
        val key = apiKey?.trim().orEmpty()
        if (key.isEmpty()) return null
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(key.toByteArray(Charsets.UTF_8))
        val hex = buildString {
            // 只取前 4 字节：够区分，又不至于让人拿它去反推
            for (i in 0 until 4) append("%02X".format(digest[i]))
        }
        return "${hex.take(4)}-${hex.drop(4)}"
    }
}
