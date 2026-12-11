package com.palmzzu.app.domain.homework

/**
 * 一张已经落盘的作业素材。
 *
 * 只带元数据、不带路径：domain 不认识 Android 的 File/Uri，
 * 真正的文件由 `data.homework.CaptureStore` 负责映射。
 */
data class CaptureShot(
    /** 文件名，同时作为唯一 id（`cap_<拍摄时刻>_<8 位随机>.jpg`）。 */
    val id: String,
    /** 落盘时刻（毫秒）；列表按它倒序，清理按它算 7 天。 */
    val createdAtMs: Long,
    val byteSize: Long,
)
