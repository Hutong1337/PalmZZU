package com.palmzzu.app.data.pickup.platform

import com.palmzzu.app.domain.pickup.IdentityCode
import com.palmzzu.app.domain.pickup.PickupCredential
import com.palmzzu.app.domain.pickup.PickupDetail
import com.palmzzu.app.domain.pickup.PickupError
import com.palmzzu.app.domain.pickup.PickupLoginMode
import com.palmzzu.app.domain.pickup.PickupPackage
import com.palmzzu.app.domain.pickup.PickupSource
import com.palmzzu.app.domain.pickup.PickupUiStatus

/**
 * 平台适配器统一契约（报告 v3 §5.2）。
 *
 * 约束：只实现本应用需要的查询/登录，不做自动抢购/改地址/签收；所有失败统一抛
 * [PickupError]（由 Repository 按平台降级）。各平台自带限速与退避，不依赖全局 300ms 限速。
 */
interface PlatformAdapter {
    val source: PickupSource
    val loginMode: PickupLoginMode
    val supportsDetail: Boolean
    val supportsIdentityCode: Boolean
    val supportsTrackingSearch: Boolean
    val pageSize: Int get() = 10

    // 登录：不支持的抛 PickupError.Unsupported；失败抛 LoginFailed/Network 等
    suspend fun sendSmsCode(phone: String, payload: Map<String, String> = emptyMap()) {
        throw PickupError.Unsupported(source)
    }

    suspend fun loginWithSmsCode(
        phone: String,
        code: String,
        payload: Map<String, String> = emptyMap(),
    ): PickupCredential = throw PickupError.Unsupported(source)

    // 数据：只读
    suspend fun checkAlive(credential: PickupCredential): Boolean

    suspend fun fetchExpressList(credential: PickupCredential, page: Int): List<PickupPackage>

    suspend fun fetchPickupCode(credential: PickupCredential, item: PickupPackage): String? = null

    suspend fun fetchDetail(credential: PickupCredential, item: PickupPackage): PickupDetail =
        throw PickupError.Unsupported(source)

    suspend fun fetchIdentityCode(credential: PickupCredential): IdentityCode =
        throw PickupError.Unsupported(source)

    suspend fun searchByTrackingNo(
        credential: PickupCredential,
        trackingNo: String,
        phoneTail: String? = null,
    ): PickupDetail = throw PickupError.Unsupported(source)
}

/** 适配器产物到界面三态的兜底映射用（各平台自己的映射规则在各自 Adapter 内实现）。 */
internal fun PickupPackage.normalizedStatus(): PickupUiStatus = status