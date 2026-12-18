package com.palmzzu.app.domain.debug

import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PreferenceProtoTest {

    @Test
    fun `parses every value kind and never leaks string content`() {
        val bytes = concat(
            entry("cookie", str("SESSION=super-secret-token-123456")),
            entry("unlocked", varintField(1, 1)),
            entry("count", varintField(3, 42)),
            entry("last_sync_at", varintField(4, 1_797_597_193_374L)),
            entry("local_read", stringSet("xt-1001", "xt-1002", "xt-1003")),
            entry("raw_blob", lenDelim(8, byteArrayOf(1, 2, 3, 4))),
            entry("ratio", concat(varint(((2 shl 3) or 5).toLong()), ByteArray(4))),
        )

        val entries = PreferenceProto.parse(bytes).associateBy { it.key }

        assertEquals(PrefValueKind.STRING, entries.getValue("cookie").kind)
        assertEquals("长度 33", entries.getValue("cookie").detail)
        assertFalse(
            "字符串内容不能出现在任何字段里",
            entries.values.any { "super-secret" in it.key || "super-secret" in it.detail },
        )
        assertEquals(PrefValueKind.BOOL, entries.getValue("unlocked").kind)
        assertEquals("true", entries.getValue("unlocked").detail)
        assertEquals("42", entries.getValue("count").detail)
        assertEquals(PrefValueKind.LONG, entries.getValue("last_sync_at").kind)
        assertEquals("1797597193374", entries.getValue("last_sync_at").detail)
        assertEquals(PrefValueKind.STRING_SET, entries.getValue("local_read").kind)
        assertEquals("3 项", entries.getValue("local_read").detail)
        assertEquals(PrefValueKind.BYTES, entries.getValue("raw_blob").kind)
        assertEquals("4 字节", entries.getValue("raw_blob").detail)
        assertEquals(PrefValueKind.FLOAT, entries.getValue("ratio").kind)
    }

    @Test
    fun `empty and malformed bytes fall back to empty without throwing`() {
        assertTrue(PreferenceProto.parseSafely(ByteArray(0)).isEmpty())
        assertTrue(PreferenceProto.parseSafely(byteArrayOf(0x0A, 0x7F, 0x11)).isEmpty())
        assertTrue(PreferenceProto.parseSafely("not-a-proto".toByteArray()).isEmpty())
    }

    // ── 极简 protobuf 编码（仅测试用） ──────────────────────────────────

    private fun concat(vararg chunks: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        chunks.forEach(out::write)
        return out.toByteArray()
    }

    private fun varint(value: Long): ByteArray {
        val out = ByteArrayOutputStream()
        var v = value
        while (true) {
            if (v and 0x7FL.inv() == 0L) {
                out.write(v.toInt())
                return out.toByteArray()
            }
            out.write(((v and 0x7F) or 0x80).toInt())
            v = v ushr 7
        }
    }

    private fun varintField(field: Int, value: Long): ByteArray =
        concat(varint(((field shl 3) or 0).toLong()), varint(value))

    private fun lenDelim(field: Int, payload: ByteArray): ByteArray =
        concat(varint(((field shl 3) or 2).toLong()), varint(payload.size.toLong()), payload)

    private fun str(s: String): ByteArray = lenDelim(5, s.toByteArray())

    private fun stringSet(vararg items: String): ByteArray {
        val out = ByteArrayOutputStream()
        items.forEach { out.write(lenDelim(1, it.toByteArray())) }
        return lenDelim(6, out.toByteArray())
    }

    private fun entry(key: String, value: ByteArray): ByteArray =
        lenDelim(1, concat(lenDelim(1, key.toByteArray()), lenDelim(2, value)))
}