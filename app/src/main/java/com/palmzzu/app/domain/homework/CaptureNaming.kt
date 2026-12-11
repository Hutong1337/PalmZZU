package com.palmzzu.app.domain.homework

/**
 * 素材文件的命名规则。
 *
 * 为什么把时间写进文件名：不需要 Room 表、不需要侧车 JSON，
 * 一次目录列举就能恢复「拍摄时刻 + 体积」，重启后也不会丢顺序。
 * 代价是改名即失效，所以这里集中定义、只由 CaptureStore 使用。
 */
object CaptureNaming {

    const val EXTENSION = ".jpg"

    private const val PREFIX = "cap_"

    /** 时间至少 10 位（2001 年以后），随机段 4–16 位字母数字。 */
    private val ID_PATTERN = Regex("""^cap_(\d{10,})_([A-Za-z0-9]{4,16})\.jpg$""")

    private val SUFFIX_PATTERN = Regex("""^[A-Za-z0-9]{4,16}$""")

    fun newId(createdAtMs: Long, suffix: String): String {
        require(createdAtMs > 0) { "时间戳必须为正" }
        require(SUFFIX_PATTERN.matches(suffix)) { "随机段只能是字母数字" }
        return "$PREFIX$createdAtMs" + "_" + suffix + EXTENSION
    }

    /** 解析失败（临时文件、用户手动放进来的图）返回 null，由调用方忽略。 */
    fun parse(fileName: String, byteSize: Long): CaptureShot? {
        val match = ID_PATTERN.matchEntire(fileName) ?: return null
        val createdAt = match.groupValues[1].toLongOrNull() ?: return null
        if (createdAt <= 0L) return null
        return CaptureShot(id = fileName, createdAtMs = createdAt, byteSize = byteSize)
    }
}
