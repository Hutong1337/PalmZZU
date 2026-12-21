package com.palmzzu.app.data.ai

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import okhttp3.Call
import okhttp3.OkHttpClient

/**
 * AI 请求共享的 OkHttpClient 仓库。
 *
 * 所有 AI 调用共用一个基础客户端（连接池、Dispatcher、连接复用），
 * 仅在需要分阶段超时时通过 `newBuilder()` 派生，并缓存常见超时组合，
 * 避免每次请求都新建一套连接池与线程池。
 */
internal object AiHttpClient {

    const val CONNECT_TIMEOUT_SECONDS = 15L
    const val WRITE_TIMEOUT_SECONDS = 30L
    private const val DEFAULT_READ_TIMEOUT_SECONDS = 60L
    private const val DEFAULT_CALL_TIMEOUT_SECONDS = 90L

    private val sharedBase: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(DEFAULT_READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .writeTimeout(WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .callTimeout(DEFAULT_CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    private val derivedCache = ConcurrentHashMap<Long, OkHttpClient>()

    /** 进程内共享的默认客户端；不挂日志拦截器，Key 与正文不进 logcat。 */
    fun shared(): OkHttpClient = sharedBase

    /**
     * 按请求类型派生分阶段超时的客户端；自定义 OkHttpClient 仍通过 newBuilder 复制，
     * 仅单测里的假 Call.Factory 直接返回 null 交给调用方处理。
     */
    fun derive(factory: Call.Factory, readTimeoutMs: Int, callTimeoutMs: Int): OkHttpClient? {
        if (factory !is OkHttpClient) return null
        val read = readTimeoutMs.toLong().coerceAtLeast(1_000L)
        val call = callTimeoutMs.toLong().coerceAtLeast(1_000L)
        if (factory !== sharedBase) return build(factory, read, call)
        val key = (read shl 32) or (call and 0xFFFF_FFFFL)
        return derivedCache.getOrPut(key) { build(sharedBase, read, call) }
    }

    private fun build(base: OkHttpClient, readTimeoutMs: Long, callTimeoutMs: Long): OkHttpClient =
        base.newBuilder()
            .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .writeTimeout(WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(readTimeoutMs, TimeUnit.MILLISECONDS)
            .callTimeout(callTimeoutMs, TimeUnit.MILLISECONDS)
            .build()

    /** 测试用：清空派生缓存，避免测试间共享派生客户端造成状态泄漏。 */
    fun clearDerivedCacheForTest() {
        derivedCache.clear()
    }
}