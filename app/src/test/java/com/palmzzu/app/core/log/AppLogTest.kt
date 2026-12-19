package com.palmzzu.app.core.log

import org.junit.Assert.assertEquals
import org.junit.Test

class AppLogTest {

    @Test
    fun `operation and behavior reach sink with sanitized message and tag`() {
        val received = mutableListOf<AppLogEntry>()
        AppLog.installSink { received.add(it) }
        try {
            AppLog.operation(" MORE ", "点击导出日志\n第二行\r第三行")
            AppLog.behavior("NET", "GET /api/test → 200")
            AppLog.behavior("", "tag fallback")
        } finally {
            AppLog.installSink(null)
        }

        assertEquals(3, received.size)

        assertEquals(AppLogKind.OPERATION, received[0].kind)
        assertEquals("MORE", received[0].tag)
        assertEquals("点击导出日志 第二行 第三行", received[0].message)

        assertEquals(AppLogKind.BEHAVIOR, received[1].kind)
        assertEquals("NET", received[1].tag)
        assertEquals("GET /api/test → 200", received[1].message)

        assertEquals("APP", received[2].tag)
    }
}