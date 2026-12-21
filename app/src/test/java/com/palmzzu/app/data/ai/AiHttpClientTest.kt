package com.palmzzu.app.data.ai

import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AiHttpClientTest {

    @Before
    fun setUp() {
        AiHttpClient.clearDerivedCacheForTest()
    }

    @Test
    fun `默认客户端全进程共享同一实例`() {
        assertSame(AiHttpClient.shared(), AiHttpClient.shared())
        // AiSummaryClient 默认构造走同一个共享客户端，不会每次新建连接池。
        assertSame(AiHttpClient.shared(), AiHttpClient.shared())
    }

    @Test
    fun `共享客户端派生的分阶段超时客户端按超时组合复用`() {
        val first = AiHttpClient.derive(AiHttpClient.shared(), 150_000, 180_000)!!
        val second = AiHttpClient.derive(AiHttpClient.shared(), 150_000, 180_000)!!
        val different = AiHttpClient.derive(AiHttpClient.shared(), 45_000, 45_000)!!

        assertSame(first, second)
        assertNotSame(first, different)
        assertEquals(150_000, first.readTimeoutMillis)
        assertEquals(180_000, first.callTimeoutMillis)
        assertEquals(15_000, first.connectTimeoutMillis)
        assertEquals(30_000, first.writeTimeoutMillis)
        assertSame(AiHttpClient.shared().connectionPool, first.connectionPool)
        assertSame(AiHttpClient.shared().dispatcher, first.dispatcher)
    }

    @Test
    fun `自定义客户端仍可派生超时客户端并保留连接池`() {
        val custom = OkHttpClient.Builder().build()
        val derived = AiHttpClient.derive(custom, 60_000, 90_000)!!

        assertNotSame(custom, derived)
        assertEquals(60_000, derived.readTimeoutMillis)
        assertEquals(90_000, derived.callTimeoutMillis)
        assertSame(custom.connectionPool, derived.connectionPool)
        assertTrue(derived.connectTimeoutMillis == 15_000)
    }
}