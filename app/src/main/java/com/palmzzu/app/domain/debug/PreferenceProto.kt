package com.palmzzu.app.domain.debug

import java.nio.charset.StandardCharsets

/** DataStore 偏好值类型（只用于状态看板的脱敏展示）。 */
enum class PrefValueKind(val label: String) {
    BOOL("布尔"),
    INT("整数"),
    LONG("长整数"),
    FLOAT("浮点"),
    DOUBLE("双精度"),
    STRING("字符串"),
    STRING_SET("字符串集合"),
    BYTES("字节"),
    UNKNOWN("未知"),
}

/**
 * 一条偏好摘要：**只有 key、类型与长度/计数**，永不携带字符串/字节内容。
 * 例：`cookie (字符串, 长度 312)`、`local_read (字符串集合, 8 项)`。
 */
data class PrefEntry(
    val key: String,
    val kind: PrefValueKind,
    val detail: String,
)

/**
 * 极简 DataStore preferences_pb 解析器（脱敏摘要用，纯 Kotlin，可单测）。
 *
 * 只认 `PreferenceMap { map<string, Value> preferences = 1 }` 的 wire 结构：
 * - map entry：field 1 = key(string)，field 2 = Value(message)
 * - Value oneof：1 bool / 2 float / 3 int32 / 4 int64 / 5 string / 6 StringSet{repeated string = 1} / 7 double / 8 bytes
 *
 * 字符串只统计长度、集合只统计项数、bytes 只统计字节数 —— 敏感字段（cookie/token 等）
 * 的内容不会进入任何返回值。坏数据不抛异常，返回空结果。
 */
object PreferenceProto {

    private const val MAX_BYTES = 16 * 1024 * 1024

    fun parseSafely(bytes: ByteArray): List<PrefEntry> =
        if (bytes.isEmpty() || bytes.size > MAX_BYTES) {
            emptyList()
        } else {
            runCatching { parse(bytes) }.getOrElse { emptyList() }
        }

    fun parse(bytes: ByteArray): List<PrefEntry> {
        val out = ArrayList<PrefEntry>()
        val top = Cursor(bytes, 0, bytes.size)
        while (top.hasMore()) {
            val tag = top.readVarint().toInt()
            val field = tag ushr 3
            val wire = tag and 7
            if (field == 1 && wire == 2) {
                parseEntry(top.readBytes())?.let(out::add)
            } else {
                top.skip(wire)
            }
        }
        return out
    }

    private fun parseEntry(bytes: ByteArray): PrefEntry? {
        val c = Cursor(bytes, 0, bytes.size)
        var key: String? = null
        var valueBytes: ByteArray? = null
        while (c.hasMore()) {
            val tag = c.readVarint().toInt()
            val field = tag ushr 3
            val wire = tag and 7
            when {
                field == 1 && wire == 2 -> key = String(c.readBytes(), StandardCharsets.UTF_8)
                field == 2 && wire == 2 -> valueBytes = c.readBytes()
                else -> c.skip(wire)
            }
        }
        val k = key ?: return null
        val v = valueBytes ?: return PrefEntry(k, PrefValueKind.UNKNOWN, "空值")
        return parseValue(k, v)
    }

    private fun parseValue(key: String, bytes: ByteArray): PrefEntry {
        if (bytes.isEmpty()) return PrefEntry(key, PrefValueKind.UNKNOWN, "空值")
        val c = Cursor(bytes, 0, bytes.size)
        val tag = c.readVarint().toInt()
        val field = tag ushr 3
        val wire = tag and 7
        return when {
            field == 1 && wire == 0 -> {
                val b = c.readVarint() != 0L
                PrefEntry(key, PrefValueKind.BOOL, if (b) "true" else "false")
            }
            field == 2 && wire == 5 -> {
                c.skip(wire)
                PrefEntry(key, PrefValueKind.FLOAT, "（数值已隐藏）")
            }
            field == 3 && wire == 0 -> {
                val n = c.readVarint().toInt()
                PrefEntry(key, PrefValueKind.INT, n.toString())
            }
            field == 4 && wire == 0 -> {
                val n = c.readVarint()
                PrefEntry(key, PrefValueKind.LONG, n.toString())
            }
            field == 5 && wire == 2 -> {
                val s = String(c.readBytes(), StandardCharsets.UTF_8)
                PrefEntry(key, PrefValueKind.STRING, "长度 ${s.length}")
            }
            field == 6 && wire == 2 -> {
                val n = countStrings(c.readBytes())
                PrefEntry(key, PrefValueKind.STRING_SET, "$n 项")
            }
            field == 7 && wire == 1 -> {
                c.skip(wire)
                PrefEntry(key, PrefValueKind.DOUBLE, "（数值已隐藏）")
            }
            field == 8 && wire == 2 -> {
                val raw = c.readBytes()
                PrefEntry(key, PrefValueKind.BYTES, "${raw.size} 字节")
            }
            else -> PrefEntry(key, PrefValueKind.UNKNOWN, "未识别类型")
        }
    }

    /** 数 StringSet 子消息里 repeated string(field 1, wire 2) 的条数；不保留内容。 */
    private fun countStrings(bytes: ByteArray): Int {
        val c = Cursor(bytes, 0, bytes.size)
        var n = 0
        while (c.hasMore()) {
            val tag = c.readVarint().toInt()
            val field = tag ushr 3
            val wire = tag and 7
            if (field == 1 && wire == 2) {
                c.readBytes()
                n++
            } else {
                c.skip(wire)
            }
        }
        return n
    }

    private class Cursor(private val buf: ByteArray, var pos: Int, private val end: Int) {

        fun hasMore(): Boolean = pos < end

        fun readVarint(): Long {
            var result = 0L
            var shift = 0
            while (true) {
                require(pos < end) { "truncated varint" }
                val b = buf[pos++].toInt() and 0xFF
                result = result or ((b and 0x7F).toLong() shl shift)
                if (b and 0x80 == 0) return result
                shift += 7
                require(shift <= 63) { "varint too long" }
            }
        }

        fun readBytes(): ByteArray {
            val len = readVarint().toInt()
            require(len >= 0 && len <= end - pos) { "bad length" }
            val arr = buf.copyOfRange(pos, pos + len)
            pos += len
            return arr
        }

        fun skip(wire: Int) {
            when (wire) {
                0 -> readVarint()
                1 -> pos += 8
                2 -> pos += readVarint().toInt()
                5 -> pos += 4
                else -> throw IllegalArgumentException("bad wire type $wire")
            }
            require(pos <= end) { "truncated field" }
        }
    }
}