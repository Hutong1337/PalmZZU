package com.palmzzu.app.data.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import com.palmzzu.app.domain.LiuShuiTxn
import kotlinx.coroutines.flow.Flow

/**
 * 流水（跨渠道的收支台账）。
 *
 * 主键直接复用支付渠道给的**交易号**——它天然唯一、天然幂等，所以同一份账单
 * 导入两次不会重复计，导入时也不需要额外的去重表（`INSERT OR IGNORE` 即可）。
 *
 * 金额一律存**分**（Long），不用 Double：账单里是 "12.34" 这种两位小数文本，
 * 浮点累加会漂移（0.1+0.2 那套），而分是整数、加减绝对精确。
 *
 * `direction` 与 `amountCents` 分开存：金额始终是绝对值，
 * 方向靠 +1/-1 表达，界面上要按方向染色的地方不用再判断正负号。
 */
@Entity(
    tableName = "liushui_txns",
    indices = [Index("ts"), Index("source")],
)
data class LiuShuiTxnEntity(
    @PrimaryKey val id: String,
    /** 来源渠道：alipay / wechat / card（本轮只写 alipay，字段先留好） */
    val source: String,
    /** 交易时间戳（毫秒）；解析失败为 0，排序时沉底 */
    val ts: Long,
    /** +1 收入 / -1 支出 / 0 不计收支 */
    val direction: Int,
    /** 金额（分），恒为正 */
    val amountCents: Long,
    /** 交易对方 */
    val counterpart: String,
    /** 商品名称 */
    val goods: String,
    /** 渠道原始类型，如「即时到账交易」 */
    val type: String,
    /** 渠道原始状态，如「交易成功」「交易关闭」 */
    val status: String,
    /** 成功退款（分），0 表示没退款 */
    val refundCents: Long,
    /** 是否计入收支汇总：只统计「交易成功」这类真正成交的单子 */
    val counted: Boolean,
    val importedAt: Long,
    /** 用户填的「来源」（如 生活费 / 兼职工资 / 报销）；空 = 没填 */
    val userSource: String = "",
    /** 用户填的「用途备注」；空 = 没填 */
    val note: String = "",
    /**
     * 手动指定的消费分类（[com.palmzzu.app.domain.SpendingCategory] 的枚举名）；
     * 空 = 用自动分类。手动值在展示与统计里**优先**于自动规则。
     */
    val manualCategory: String = "",
)

@Dao
interface LiuShuiTxnDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(items: List<LiuShuiTxnEntity>): List<Long>

    /** 重复导入时刷新账单侧字段；用户填的来源/备注/分类与 importedAt 保持不变 */
    @Query(
        "UPDATE liushui_txns SET ts = :ts, direction = :direction, amountCents = :amountCents, " +
            "counterpart = :counterpart, goods = :goods, type = :type, status = :status, " +
            "refundCents = :refundCents, counted = :counted WHERE id = :id",
    )
    suspend fun updateBillFields(
        id: String,
        ts: Long,
        direction: Int,
        amountCents: Long,
        counterpart: String,
        goods: String,
        type: String,
        status: String,
        refundCents: Long,
        counted: Boolean,
    )

    @Query("SELECT * FROM liushui_txns ORDER BY ts DESC, id DESC")
    fun observeAll(): Flow<List<LiuShuiTxnEntity>>

    @Query("DELETE FROM liushui_txns")
    suspend fun clear()

    /** 删除单笔（手动记账与导入的流水都允许删）；返回受影响行数，>0 表示确实删掉了。 */
    @Query("DELETE FROM liushui_txns WHERE id = :id")
    suspend fun deleteById(id: String): Int

    /** 批量删除（多选删除用）；返回受影响行数。 */
    @Query("DELETE FROM liushui_txns WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>): Int

    /** 只改用户填的三项，其余字段（金额、单号、状态）永远以账单为准。 */
    @Query(
        "UPDATE liushui_txns SET userSource = :source, note = :note, manualCategory = :category " +
            "WHERE id = :id",
    )
    suspend fun updateDetails(id: String, source: String, note: String, category: String)
}

/**
 * 实体 ↔ 领域模型的映射。
 *
 * 只有数据层知道 Room 实体长什么样；`domain` 的统计规则与 `ui` 的展示一律用 [LiuShuiTxn]。
 * 放在这里而不是 domain：映射方向是 data → domain，符合分层单向依赖
 * （domain 反过来 import data.db 会被 `tools/check-architecture.sh` 拦下）。
 *
 * 字段一一对应，**不要在这里做任何业务判断**（分类、计数、方向归一化都归 domain）。
 */
fun LiuShuiTxnEntity.toDomain(): LiuShuiTxn = LiuShuiTxn(
    id = id,
    source = source,
    ts = ts,
    direction = direction,
    amountCents = amountCents,
    counterpart = counterpart,
    goods = goods,
    type = type,
    status = status,
    refundCents = refundCents,
    counted = counted,
    importedAt = importedAt,
    userSource = userSource,
    note = note,
    manualCategory = manualCategory,
)

fun LiuShuiTxn.toEntity(): LiuShuiTxnEntity = LiuShuiTxnEntity(
    id = id,
    source = source,
    ts = ts,
    direction = direction,
    amountCents = amountCents,
    counterpart = counterpart,
    goods = goods,
    type = type,
    status = status,
    refundCents = refundCents,
    counted = counted,
    importedAt = importedAt,
    userSource = userSource,
    note = note,
    manualCategory = manualCategory,
)
