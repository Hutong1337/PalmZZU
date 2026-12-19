package com.palmzzu.app.data.log

import com.palmzzu.app.core.log.AppLog
import java.io.File
import java.nio.file.Files
import java.util.concurrent.Executor
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLogStoreTest {

    private val tempDir: File = Files.createTempDirectory("palmzzu-applog").toFile()
    private val directExecutor = Executor { it.run() }

    @After
    fun tearDown() {
        AppLog.installSink(null)
        tempDir.deleteRecursively()
    }

    private fun newStore(
        maxEntries: Int = 3,
        header: () -> String = { "PalmZZU 日志导出\n版本：1.2.12（168）" },
    ): AppLogStore = AppLogStore(
        logFile = File(tempDir, "logs/app.log"),
        headerProvider = header,
        maxEntries = maxEntries,
        clock = { 1_700_000_000_000L },
        ioExecutor = directExecutor,
    )

    @Test
    fun `empty store has no logs and no export text`() {
        val store = newStore()
        assertFalse(store.hasLogs())
        assertEquals(0, store.count())
        assertNull(store.buildExportText())
    }

    @Test
    fun `export text contains header entries and persists across reload`() {
        val store = newStore()
        store.operation("MORE", "点击导出日志")
        store.behavior("NAV", "进入页面：更多")

        assertTrue(store.hasLogs())
        assertEquals(2, store.count())

        val text = store.buildExportText()
        assertNotNull(text)
        assertTrue(text!!.contains("版本：1.2.12（168）"))
        assertTrue(text.contains("日志条数：2"))
        assertTrue(text.contains("[操作] [MORE] 点击导出日志"))
        assertTrue(text.contains("[行为] [NAV] 进入页面：更多"))

        val reloaded = newStore()
        assertEquals(2, reloaded.count())
        assertTrue(reloaded.buildExportText()!!.contains("进入页面：更多"))
    }

    @Test
    fun `ring buffer keeps only most recent entries`() {
        val store = newStore(maxEntries = 3)
        (1..5).forEach { i -> store.behavior("TAG", "event-$i") }

        assertEquals(3, store.count())
        val text = store.buildExportText()!!
        assertFalse(text.contains("event-1"))
        assertFalse(text.contains("event-2"))
        assertTrue(text.contains("event-3"))
        assertTrue(text.contains("event-5"))
    }

    @Test
    fun `global AppLog events flow into store`() {
        val store = newStore()
        AppLog.operation("TEST", "through facade")
        assertTrue(store.hasLogs())
        assertTrue(store.buildExportText()!!.contains("[操作] [TEST] through facade"))
    }

    @Test
    fun `unwritable log file does not throw and keeps memory export available`() {
        val blockedParent = File(tempDir, "blocked").apply { writeText("not a directory") }
        val store = AppLogStore(
            logFile = File(blockedParent, "app.log"),
            headerProvider = { "HEADER" },
            maxEntries = 10,
            clock = { 1_700_000_000_000L },
            ioExecutor = directExecutor,
        )
        store.operation("MORE", "still works")
        assertTrue(store.hasLogs())
        assertTrue(store.buildExportText()!!.contains("still works"))
    }

    @Test
    fun `header provider failure falls back to default title`() {
        val store = newStore(header = { error("no header") })
        store.behavior("APP", "event")
        val text = store.buildExportText()!!
        assertTrue(text.startsWith("PalmZZU 日志导出"))
        assertTrue(text.contains("[行为] [APP] event"))
    }
}