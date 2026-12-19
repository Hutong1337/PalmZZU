package com.palmzzu.app.domain.homework

/** 素材来源：普通拍照/相册导入 vs 触发检查时自动截取的题目原图。 */
enum class CaptureOrigin {
    CAPTURE,
    AUTO_QUESTION,
}

/**
 * 一张已经落盘的作业素材。
 *
 * 只带元数据、不带路径：domain 不认识 Android 的 File/Uri，
 * 真正的文件由 `data.homework.CaptureStore` 负责映射。
 */
data class CaptureShot(
    /** 文件名，同时作为唯一 id（`cap_` / `chk_` 开头 + 时刻 + 随机段）。 */
    val id: String,
    /** 落盘时刻（毫秒）；列表按它倒序，清理按来源计算 TTL。 */
    val createdAtMs: Long,
    val byteSize: Long,
    val origin: CaptureOrigin = CaptureOrigin.CAPTURE,
)