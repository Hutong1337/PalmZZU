package com.palmzzu.app.core.log

/** 日志类别：操作 = 用户主动动作；行为 = 应用/网络/导航等状态变化。 */
enum class AppLogKind(val label: String) {
    OPERATION("操作"),
    BEHAVIOR("行为"),
}

data class AppLogEntry(
    val kind: AppLogKind,
    val tag: String,
    val message: String,
    val timestamp: Long = System.currentTimeMillis(),
)

/**
 * 应用内近期操作/行为日志的统一出口。
 *
 * 只记录脱敏后的动作名与结果，不写请求头、Cookie、密码、手机号等敏感内容。
 * 数据层 [com.palmzzu.app.data.log.AppLogStore] 通过 [installSink] 接收并落盘；
 * sink 尚未安装时暂存最近 100 条，安装后补发，避免启动早期事件丢失。
 */
object AppLog {

    private const val PENDING_LIMIT = 100
    private const val MAX_MESSAGE_LENGTH = 600
    private const val MAX_TAG_LENGTH = 24

    private val lock = Any()
    private var sink: ((AppLogEntry) -> Unit)? = null
    private val pending = ArrayDeque<AppLogEntry>()

    fun installSink(listener: ((AppLogEntry) -> Unit)?) {
        val replay: List<AppLogEntry>
        synchronized(lock) {
            sink = listener
            replay = if (listener != null) pending.toList() else emptyList()
            if (listener != null) pending.clear()
        }
        if (listener != null) {
            replay.forEach { entry -> runCatching { listener.invoke(entry) } }
        }
    }

    fun operation(tag: String, message: String) = emit(AppLogKind.OPERATION, tag, message)

    fun behavior(tag: String, message: String) = emit(AppLogKind.BEHAVIOR, tag, message)

    private fun emit(kind: AppLogKind, tag: String, message: String) {
        val entry = AppLogEntry(
            kind = kind,
            tag = tag.trim().ifBlank { "APP" }.take(MAX_TAG_LENGTH),
            message = sanitize(message),
            timestamp = System.currentTimeMillis(),
        )
        val target: ((AppLogEntry) -> Unit)?
        synchronized(lock) {
            target = sink
            if (target == null) {
                if (pending.size >= PENDING_LIMIT) pending.removeFirst()
                pending.addLast(entry)
            }
        }
        if (target != null) {
            runCatching { target.invoke(entry) }
        }
    }

    private fun sanitize(message: String): String =
        message.replace('\n', ' ').replace('\r', ' ').trim().take(MAX_MESSAGE_LENGTH)
}