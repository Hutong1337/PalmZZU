package com.palmzzu.app.data.sponsor

import com.palmzzu.app.core.SponsorEndpoints
import com.palmzzu.app.domain.RedeemResult
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * 兑付：把订单号交给服务端，换回有效期。
 *
 * 客户端**没有任何离线判定能力**——盐在服务端，`sha256(订单号+盐)` 只在 FC 上算。
 * 这是有意的：即使 APK 被反编译，也拿不到既能验证又能伪造的算法。
 *
 * 代价是必须联网，但只在用户主动点「兑换」时发生，且只上传订单号一项。
 */
object SponsorVerifier {

    private const val USER_AGENT = "PalmZZU-Android"

    private const val MIN_ORDER_NO_LENGTH = 8

    private val json = Json { ignoreUnknownKeys = true }

    private val media = "application/json; charset=utf-8".toMediaType()

    private val http = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.SECONDS)
        .build()

    suspend fun claim(orderNo: String): RedeemResult = withContext(Dispatchers.IO) {
        // 空地址 = 后端还没部署。入口按理不会出现，这里再兜一层，避免打空请求
        if (SponsorEndpoints.CLAIM_URL.isBlank()) return@withContext RedeemResult.NotEnabled

        val trimmed = orderNo.trim()
        if (trimmed.length < MIN_ORDER_NO_LENGTH) return@withContext RedeemResult.InvalidInput

        val payload = buildJsonObject { put("orderNo", trimmed) }
            .toString()
            .toRequestBody(media)

        val request = Request.Builder()
            .url(SponsorEndpoints.CLAIM_URL)
            .post(payload)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .build()

        runCatching {
            http.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                parse(response.code, text)
            }
        }.getOrDefault(RedeemResult.Network)
    }

    private fun parse(httpCode: Int, raw: String): RedeemResult {
        val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
            ?: return RedeemResult.Network

        val ok = (root["ok"] as? JsonPrimitive)?.booleanOrNull == true
        if (httpCode == 200 && ok) {
            val until = (root["until"] as? JsonPrimitive)?.contentOrNull?.trim()
            // 200 但没给到期日 = 服务端异常，按失败处理，绝不写半个状态
            return if (until.isNullOrBlank()) RedeemResult.Network else RedeemResult.Ok(until)
        }

        return when (httpCode) {
            400 -> RedeemResult.InvalidInput
            404 -> RedeemResult.NotFound
            409 -> RedeemResult.AlreadyUsed
            else -> RedeemResult.Network
        }
    }
}
