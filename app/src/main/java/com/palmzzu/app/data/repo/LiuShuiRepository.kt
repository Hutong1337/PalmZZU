package com.palmzzu.app.data.repo

import com.palmzzu.app.data.db.LiuShuiTxnDao
import com.palmzzu.app.data.db.LiuShuiTxnEntity
import com.palmzzu.app.data.db.toDomain
import com.palmzzu.app.data.liushui.AlipayCsvParser
import com.palmzzu.app.data.liushui.BillParsing
import com.palmzzu.app.data.liushui.WeChatXlsxParser
import com.palmzzu.app.domain.LiuShuiTxn
import com.palmzzu.app.domain.ManualTxnDraft
import com.palmzzu.app.domain.ManualTxnRules
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import java.util.UUID

/**
 * 流水台账仓库：写路径两条——支付宝 CSV、微信 XLSX；读路径是整表流。
 *
 * 把解析和落库放在同一个方法里，是为了让「导入」在界面上只有一个结果：
 * 解析了多少行、新进多少、重复多少、跳过多少（以及为什么跳）。
 * 用户拿到的是一句话结论，而不是"导入完成"这种没法对账的提示。
 *
 * 主键是各渠道自己的交易单号，所以同一份账单重复导入只会命中唯一约束、不会翻倍；
 * 支付宝和微信的单号空间不重叠，两边的记录可以共存在一张表里。
 */
class LiuShuiRepository(
    private val dao: LiuShuiTxnDao,
) {

    data class ImportOutcome(
        val parsed: Int,
        val inserted: Int,
        val duplicates: Int,
        val skipped: List<String>,
        /** 展示用：「CSV · GBK」/「XLSX」 */
        val format: String,
        val dateFrom: Long?,
        val dateTo: Long?,
    ) {
        val nothingParsed: Boolean get() = parsed == 0
    }

    /**
     * 整表流，对外只暴露领域模型 [LiuShuiTxn]。
     *
     * 映射放在这一层（而不是让界面直接拿实体）：`ui` 与 `domain` 都不该知道 Room 实体的存在，
     * 否则分层会被绕过；Room 的 Flow 本身负责变更推送，映射不额外触发查询。
     */
    fun observeAll(): Flow<List<LiuShuiTxn>> = dao.observeAll()
        .map { rows -> rows.map { it.toDomain() } }
        .flowOn(Dispatchers.Default)

    suspend fun clear(): Unit = dao.clear()

    /**
     * 手动记一笔：直接落一行，没有解析、没有去重步骤。
     *
     * 主键用 `manual-<uuid>`：既避开渠道交易单号（同一张账单重复导入不会和它撞），
     * 也让「这条是手动的」在主键层面就能看出来。
     *
     * @return 新记录的 id
     */
    suspend fun addManual(draft: ManualTxnDraft): String {
        val id = ManualTxnRules.ID_PREFIX + UUID.randomUUID().toString()
        dao.insertIgnore(
            listOf(
                LiuShuiTxnEntity(
                    id = id,
                    source = SOURCE_MANUAL,
                    ts = draft.ts,
                    direction = draft.direction,
                    amountCents = draft.amountCents,
                    counterpart = ManualTxnRules.normalizedCounterpart(draft.counterpart),
                    goods = "",
                    type = "手动记账",
                    status = "交易成功",
                    refundCents = 0,
                    counted = true,
                    importedAt = System.currentTimeMillis(),
                    userSource = ManualTxnRules.normalizedSource(draft.source),
                    note = "",
                    manualCategory = draft.category?.name ?: "",
                ),
            ),
        )
        return id
    }

    /** 删除单笔；返回删除行数。列表由 Room 的 Flow 自动刷新，不需要手动重查。 */
    suspend fun delete(id: String): Int = dao.deleteById(id)

    /** 批量删除（多选删除用）；空集合直接返回 0，避免拼出 `IN ()` 这种非法 SQL。 */
    suspend fun deleteMany(ids: Collection<String>): Int =
        if (ids.isEmpty()) 0 else dao.deleteByIds(ids.toList())

    /** 清空全部流水；返回前先让界面弹两次确认（由界面负责）。 */
    suspend fun deleteAll(): Unit = dao.clear()

    /** 保存用户填的「来源 / 用途备注 / 手动分类」；金额等账单字段不在这里改。 */
    suspend fun updateDetails(
        id: String,
        source: String,
        note: String,
        manualCategory: String?,
    ) = dao.updateDetails(id, source.trim(), note.trim(), manualCategory ?: "")

    suspend fun importAlipayCsv(bytes: ByteArray): ImportOutcome {
        val parsed = AlipayCsvParser.parse(bytes)
        return persist(
            rows = parsed.rows,
            skipped = parsed.skipped,
            source = SOURCE_ALIPAY,
            format = "CSV · ${parsed.encoding}",
            dateFrom = parsed.dateFrom,
            dateTo = parsed.dateTo,
        )
    }

    suspend fun importWeChatXlsx(bytes: ByteArray): ImportOutcome {
        val parsed = WeChatXlsxParser.parse(bytes)
        return persist(
            rows = parsed.rows,
            skipped = parsed.skipped,
            source = SOURCE_WECHAT,
            format = "XLSX",
            dateFrom = parsed.dateFrom,
            dateTo = parsed.dateTo,
        )
    }

    private suspend fun persist(
        rows: List<BillParsing.BillRow>,
        skipped: List<String>,
        source: String,
        format: String,
        dateFrom: Long?,
        dateTo: Long?,
    ): ImportOutcome {
        if (rows.isEmpty()) {
            return ImportOutcome(
                parsed = 0,
                inserted = 0,
                duplicates = 0,
                skipped = skipped.ifEmpty { listOf("文件里没有可导入的交易") },
                format = format,
                dateFrom = null,
                dateTo = null,
            )
        }
        val now = System.currentTimeMillis()
        val entities = rows.map {
            LiuShuiTxnEntity(
                id = it.id,
                source = source,
                ts = it.ts,
                direction = it.direction,
                amountCents = it.amountCents,
                counterpart = it.counterpart,
                goods = it.goods,
                type = it.type,
                status = it.status,
                refundCents = it.refundCents,
                counted = it.counted,
                importedAt = now,
            )
        }
        val results = dao.insertIgnore(entities)
        var inserted = 0
        entities.forEachIndexed { index, entity ->
            val rowId = results.getOrNull(index)
            if (rowId != null && rowId != -1L) {
                inserted++
            } else {
                // 同一单号再次导入（如后来发生退款）：刷新金额/退款/状态等账单字段
                dao.updateBillFields(
                    id = entity.id,
                    ts = entity.ts,
                    direction = entity.direction,
                    amountCents = entity.amountCents,
                    counterpart = entity.counterpart,
                    goods = entity.goods,
                    type = entity.type,
                    status = entity.status,
                    refundCents = entity.refundCents,
                    counted = entity.counted,
                )
            }
        }
        return ImportOutcome(
            parsed = rows.size,
            inserted = inserted,
            duplicates = rows.size - inserted,
            skipped = skipped,
            format = format,
            dateFrom = dateFrom,
            dateTo = dateTo,
        )
    }

    companion object {
        const val SOURCE_ALIPAY = "alipay"
        const val SOURCE_WECHAT = "wechat"
        const val SOURCE_CARD = "card"

        /** 手动记账：没有渠道，明细里标「手动」。 */
        const val SOURCE_MANUAL = "manual"
    }
}
