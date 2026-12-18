package com.palmzzu.app.domain.debug

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DebugCatalogTest {

    @Test
    fun `all six modules have at least two scenarios with unique ids`() {
        assertEquals(6, DebugModule.entries.size)
        var total = 0
        for (m in DebugModule.entries) {
            val list = DebugCatalog.scenariosOf(m)
            assertTrue("${m.id} 至少 2 个场景", list.size >= 2)
            assertEquals("${m.id} 场景 id 不能重复", list.size, list.map { it.id }.toSet().size)
            assertTrue("${m.id} 场景标签不能为空", list.all { it.label.isNotBlank() && it.desc.isNotBlank() })
            total += list.size
        }
        assertEquals(18, total)
    }

    @Test
    fun `every module except home appearance exposes an empty scenario`() {
        val emptyScenarios = DebugModule.entries.filter { m ->
            DebugCatalog.scenariosOf(m).any { it.id == "empty" }
        }.toSet()
        assertEquals(
            setOf(
                DebugModule.PICKUP,
                DebugModule.XUEXITONG,
                DebugModule.SCHEDULE,
                DebugModule.LIUSHUI,
                DebugModule.FOCUS,
            ),
            emptyScenarios,
        )
    }

    @Test
    fun `label lookup falls back to raw id`() {
        assertEquals("空", DebugCatalog.labelOf(DebugModule.FOCUS, "empty"))
        assertEquals("nope", DebugCatalog.labelOf(DebugModule.FOCUS, "nope"))
    }

    @Test
    fun `tap unlock requires seven consecutive taps`() {
        var count = 0
        for (i in 1..6) {
            val r = DebugTapUnlock.tap(count)
            assertFalse("第 $i 次不该解锁", r.unlocked)
            count = r.count
            assertEquals(i, count)
        }
        assertNull(DebugTapUnlock.tap(0).hint)
        assertEquals("再点 4 次解锁调试入口", DebugTapUnlock.tap(2).hint)
        assertEquals("再点 1 次解锁调试入口", DebugTapUnlock.tap(5).hint)

        val seventh = DebugTapUnlock.tap(count)
        assertTrue(seventh.unlocked)
        assertEquals(0, seventh.count)
        assertNull(seventh.hint)
    }
}