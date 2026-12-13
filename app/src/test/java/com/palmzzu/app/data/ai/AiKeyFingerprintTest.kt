package com.palmzzu.app.data.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 指纹的用途：区分"存的是哪一把 Key"，同时不能泄露 Key 本身 */
class AiKeyFingerprintTest {

    private val key = "sk-1234567890abcdef1234567890abcdef"

    @Test
    fun `同一把 Key 指纹稳定`() {
        assertEquals(AiKeyFingerprint.of(key), AiKeyFingerprint.of(key))
        // 前后空白不影响
        assertEquals(AiKeyFingerprint.of(key), AiKeyFingerprint.of("  $key "))
    }

    @Test
    fun `不同 Key 指纹不同`() {
        assertNotEquals(AiKeyFingerprint.of(key), AiKeyFingerprint.of("sk-ffffffffffffffffffffffffffffffff"))
    }

    @Test
    fun `空 Key 没有指纹`() {
        assertNull(AiKeyFingerprint.of(""))
        assertNull(AiKeyFingerprint.of("   "))
        assertNull(AiKeyFingerprint.of(null))
    }

    @Test
    fun `指纹里不含 Key 的任何片段`() {
        val fp = AiKeyFingerprint.of(key)!!
        // 只允许 A-F 与数字、且形如 XXXX-XXXX
        assertTrue(Regex("^[0-9A-F]{4}-[0-9A-F]{4}$").matches(fp))
        // 逐段检查：Key 里任何 3 位以上的连续片段都不该出现在指纹中
        key.replace("-", "").windowed(3).forEach { piece ->
            assertFalse("指纹不应包含 Key 片段 $piece", fp.contains(piece, ignoreCase = true))
        }
        // 也不该出现用户能一眼对上的前后缀
        assertFalse(fp.contains("sk-", ignoreCase = true))
        assertFalse(fp.contains(key.takeLast(4), ignoreCase = true))
    }
}
