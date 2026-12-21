package com.palmzzu.app.domain.homework

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiCheckSettingsTest {

    @Test
    fun `默认设置是默认模式 开启自动截题 简评强度`() {
        val settings = AiCheckSettings.Default
        assertEquals(AiCheckMode.DEFAULT, settings.mode)
        assertTrue(settings.autoCapture)
        assertEquals(CheckMode.CONCISE, settings.depth)
    }

    @Test
    fun `模式标签与说明齐全且三种模式可并列切换`() {
        assertEquals(listOf("默认", "搜题", "选择题"), AiCheckMode.entries.map { it.label })
        assertEquals(3, AiCheckMode.entries.map { it.caption }.toSet().size)
        assertTrue(AiCheckMode.entries.all { it.description.isNotBlank() })
        assertTrue(AiCheckMode.SEARCH.caption.contains("解析"))
    }

    @Test
    fun `存储值无法识别时回退到默认模式`() {
        assertEquals(AiCheckMode.DEFAULT, AiCheckMode.fromStored(null))
        assertEquals(AiCheckMode.DEFAULT, AiCheckMode.fromStored(""))
        assertEquals(AiCheckMode.DEFAULT, AiCheckMode.fromStored("NOT_A_MODE"))
        assertEquals(AiCheckMode.SEARCH, AiCheckMode.fromStored("SEARCH"))
        assertEquals(AiCheckMode.CHOICE, AiCheckMode.fromStored("CHOICE"))
        assertFalse(AiCheckMode.fromStored("choice").name == "CHOICE")
    }

    @Test
    fun `默认开启星标流光并选用光效1`() {
        val settings = AiCheckSettings.Default
        assertTrue(settings.starSheenEnabled)
        assertEquals(StarSheenStyle.FLOW_1, settings.starSheenStyle)
    }

    @Test
    fun `光效样式标签齐全且两种光效可并列切换`() {
        assertEquals(listOf("光效 1", "光效 2"), StarSheenStyle.entries.map { it.label })
        assertEquals(listOf("右下 → 左上", "左上 → 右下"), StarSheenStyle.entries.map { it.caption })
    }

    @Test
    fun `光效存储值无法识别时回退到光效1`() {
        assertEquals(StarSheenStyle.FLOW_1, StarSheenStyle.fromStored(null))
        assertEquals(StarSheenStyle.FLOW_1, StarSheenStyle.fromStored(""))
        assertEquals(StarSheenStyle.FLOW_1, StarSheenStyle.fromStored("FLOW_9"))
        assertEquals(StarSheenStyle.FLOW_1, StarSheenStyle.fromStored("FLOW_1"))
        assertEquals(StarSheenStyle.FLOW_2, StarSheenStyle.fromStored("FLOW_2"))
    }

    @Test
    fun `关闭流光时保留已选光效且不影响其它设置`() {
        val next = AiCheckSettings.Default.copy(starSheenEnabled = false, starSheenStyle = StarSheenStyle.FLOW_2)
        assertFalse(next.starSheenEnabled)
        assertEquals(StarSheenStyle.FLOW_2, next.starSheenStyle)
        assertEquals(AiCheckMode.DEFAULT, next.mode)
        assertTrue(next.autoCapture)
        assertEquals(CheckMode.CONCISE, next.depth)
    }
}