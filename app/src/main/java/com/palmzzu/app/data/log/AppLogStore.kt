package com.palmzzu.app.data.log

import android.content.Context
import android.os.Build
import com.palmzzu.app.BuildConfig
import com.palmzzu.app.core.log.AppLog
import com.palmzzu.app.core.log.AppLogEntry
import com.palmzzu.app.core.log.AppLogKind
import java.io.File
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executor
import java.util.concurrent.Executors

/**
 * 应用内近期操作/行为日志的存储与导出文本构建。
 *
 * - 内存保留最近 [maxEntries] 条，导出即时可用；
 * - 异步追加到应用私有目录 `filesDir/logs/app.log`，冷启动恢复最近日志；
 * - 每累计 [COMPACT_EVERY] 次写入做一次整文件重写，避免文件无限增长；
 * - 导出为纯文本，不依赖任何存储权限，由调用方通过 SAF 写入用户选择的位置。
 */
class AppLogStore(
    private val logFile: File,
    private val headerProvider: () -> String,
    private val maxEntries: Int = MAX_ENTRIES,
    private val clock: () -> Long = System::currentTimeMillis,
    private val ioExecutor: Executor = Executors.newSingleThreadExecutor(),
) {

    constructor(context: Context, maxEntries: Int = MAX_ENTRIES) : this(
        logFile = File(context.applicationContext.filesDir, "$LOG_DIR/$LOG_FILE"),
        headerProvider = { buildDeviceHeader(context.applicationContext) },
        maxEntries = maxEntries,
    )

    private val lock = Any()
    private val lines = ArrayDeque<String>()
    private val timeFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
    private var writesSinceCompact = 0

    init {
        loadExisting()
        AppLog.installSink { entry -> onEntry(entry) }
    }

    fun hasLogs(): Boolean = synchronized(lock) { lines.isNotEmpty() }

    fun count(): Int = synchronized(lock) { lines.size }

    fun operation(tag: String, message: String) {
        onEntry(AppLogEntry(AppLogKind.OPERATION, tag, message, clock()))
    }

    fun behavior(tag: String, message: String) {
        onEntry(AppLogEntry(AppLogKind.BEHAVIOR, tag, message, clock()))
    }

    /** 生成可直接保存为 txt 的导出文本；无日志时返回 null。 */
    fun buildExportText(): String? {
        val body: String
        val entries: Int
        synchronized(lock) {
            if (lines.isEmpty()) return null
            entries = lines.size
            body = lines.joinToString("\n")
        }
        val header = runCatching { headerProvider() }
            .getOrElse { "PalmZZU 日志导出" }
            .trimEnd()
        val exportedAt = synchronized(lock) { timeFormat.format(Date(clock())) }
        return buildString {
            appendLine(header)
            appendLine("导出时间：$exportedAt")
            appendLine("日志条数：$entries（仅保留最近 $maxEntries 条）")
            appendLine("--- 操作与行为日志 ---")
            appendLine(body)
        }
    }

    private fun onEntry(entry: AppLogEntry) {
        val line: String
        var snapshot: List<String>? = null
        synchronized(lock) {
            line = "${timeFormat.format(Date(entry.timestamp))} [${entry.kind.label}] [${entry.tag}] ${entry.message}"
            lines.addLast(line)
            while (lines.size > maxEntries) lines.removeFirst()
            writesSinceCompact += 1
            if (writesSinceCompact >= COMPACT_EVERY) {
                writesSinceCompact = 0
                snapshot = lines.toList()
            }
        }
        val compacted = snapshot
        runCatching {
            ioExecutor.execute {
                runCatching {
                    if (compacted != null) rewriteFile(compacted) else appendLine(line)
                }
            }
        }
    }

    private fun loadExisting() {
        runCatching {
            if (!logFile.isFile) return
            val all = logFile.readLines(Charsets.UTF_8).filter { it.isNotBlank() }
            if (all.isEmpty()) return
            val recent = if (all.size > maxEntries) all.takeLast(maxEntries) else all
            synchronized(lock) {
                lines.clear()
                lines.addAll(recent)
            }
        }
    }

    private fun appendLine(line: String) {
        logFile.parentFile?.mkdirs()
        logFile.appendText(line + "\n", Charsets.UTF_8)
    }

    private fun rewriteFile(snapshot: List<String>) {
        logFile.parentFile?.mkdirs()
        val content = snapshot.joinToString("\n", postfix = "\n")
        val tmp = File(logFile.parentFile, logFile.name + ".tmp")
        tmp.writeText(content, Charsets.UTF_8)
        if (!tmp.renameTo(logFile)) {
            logFile.writeText(content, Charsets.UTF_8)
            tmp.delete()
        }
    }

    companion object {
        const val LOG_DIR = "logs"
        const val LOG_FILE = "app.log"
        const val MAX_ENTRIES = 1200
        private const val COMPACT_EVERY = 32
    }
}

private fun buildDeviceHeader(context: Context): String = buildString {
    appendLine("PalmZZU 日志导出")
    appendLine("版本：${BuildConfig.VERSION_NAME}（${BuildConfig.VERSION_CODE}）")
    appendLine("设备：${Build.MANUFACTURER} ${Build.MODEL}")
    appendLine("系统：Android ${Build.VERSION.RELEASE}（API ${Build.VERSION.SDK_INT}）")
}