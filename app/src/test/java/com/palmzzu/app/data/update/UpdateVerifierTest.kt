package com.palmzzu.app.data.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 安装包校验里可纯 JVM 验证的部分。
 *
 * 三条承诺：
 *  · 哈希只在**格式正确**时才参与比较 —— 错的哈希会把好包判成坏包，比不校验更糟；
 *  · 只接受严格更高的 versionCode（防降级）；
 *  · 落盘文件名必须消毒（版本串来自网络）。
 */
class UpdateVerifierTest {

    @Test
    fun `哈希_接受带前缀与大写`() {
        val hex = "abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789"
        assertEquals(hex, UpdateVerifier.normalizeSha256(hex))
        assertEquals(hex, UpdateVerifier.normalizeSha256(hex.uppercase()))
        assertEquals(hex, UpdateVerifier.normalizeSha256("sha256:$hex"))
        assertEquals(hex, UpdateVerifier.normalizeSha256("  sha256:${hex.uppercase()}  "))
    }

    @Test
    fun `哈希_格式不对返回null而不是返回错值`() {
        assertNull(UpdateVerifier.normalizeSha256(null))
        assertNull(UpdateVerifier.normalizeSha256(""))
        assertNull(UpdateVerifier.normalizeSha256("abc"))                       // 太短
        assertNull(UpdateVerifier.normalizeSha256("z".repeat(64)))              // 非十六进制
        assertNull(UpdateVerifier.normalizeSha256("a".repeat(63)))              // 少一位
        assertNull(UpdateVerifier.normalizeSha256("a".repeat(65)))              // 多一位
    }

    @Test
    fun `版本_只接受严格升级`() {
        assertTrue(UpdateVerifier.isUpgrade(157, 156))
        assertFalse(UpdateVerifier.isUpgrade(156, 156))   // 同版本重装没有意义
        assertFalse(UpdateVerifier.isUpgrade(155, 156))   // 降级必须拦住
    }

    @Test
    fun `文件名_消毒路径分隔符与空版本`() {
        assertEquals("PalmZZU-1.1.12.apk", UpdateVerifier.fileNameFor("1.1.12"))
        assertEquals("PalmZZU-.._.._etc_passwd.apk", UpdateVerifier.fileNameFor("../../etc/passwd"))
        assertEquals("PalmZZU-update.apk", UpdateVerifier.fileNameFor("   "))
        // 绝对不能出现路径分隔符
        assertFalse(UpdateVerifier.fileNameFor("a/b\\c").contains("/"))
        assertFalse(UpdateVerifier.fileNameFor("a/b\\c").contains("\\"))
    }
}
