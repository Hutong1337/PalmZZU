package com.palmzzu.app.domain.debug

/** 某模块快照的元信息（无快照时 exists = false）。 */
data class DebugSnapshotMeta(
    val exists: Boolean = false,
    val savedAt: Long = 0L,
    val sizeBytes: Long = 0L,
)

/** 调试页单个模块卡片的展示状态。 */
data class DebugModuleState(
    val module: DebugModule,
    /** 当前数据的一句话概览（不含敏感内容） */
    val summary: String,
    val snapshot: DebugSnapshotMeta = DebugSnapshotMeta(),
)

/** 状态看板：一个 DataStore 文件的脱敏摘要。 */
data class DebugDataStoreSummary(
    val fileName: String,
    val sizeBytes: Long,
    val entries: List<PrefEntry>,
)

/** 状态看板：数据库一张表的行数。 */
data class DebugTableCount(
    val table: String,
    val rows: Int,
)

/** 状态看板：一条会话状态。 */
data class DebugSessionFlag(
    val label: String,
    val ok: Boolean,
    val detail: String,
)

/** 调试页「状态看板」一次快照。 */
data class DebugBoard(
    val loadedAt: Long,
    val modules: List<DebugModuleState>,
    val dataStores: List<DebugDataStoreSummary>,
    val tables: List<DebugTableCount>,
    val sessions: List<DebugSessionFlag>,
)

/** 种子 / 清空 / 还原操作的结果。 */
data class DebugOpResult(
    val ok: Boolean,
    val message: String,
)