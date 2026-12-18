package com.palmzzu.app.ui.liushui

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.palmzzu.app.AppGraph
import com.palmzzu.app.data.repo.LiuShuiRepository
import com.palmzzu.app.domain.BudgetLimits
import com.palmzzu.app.domain.LiuShuiAnalysis
import com.palmzzu.app.domain.LiuShuiTxn
import com.palmzzu.app.domain.ManualTxnDraft
import com.palmzzu.app.domain.ManualTxnRules
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * 流水分区的状态。
 *
 * 本轮承载「支付宝 CSV / 微信 XLSX 导入 + 汇总 + 明细」，手工记账与消费分类
 * 等主功能阶段再往这里加，所以这里刻意没有把状态拆成多个包。
 */
class LiuShuiViewModel(
    private val repo: LiuShuiRepository = AppGraph.liuShuiRepository,
) : ViewModel() {

    /** 导入渠道：决定用哪个解析器和文件类型校验。 */
    enum class Channel { ALIPAY, WECHAT }

    val txns: StateFlow<List<LiuShuiTxn>> = repo.observeAll()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private data class CachedDerived(
        val txns: List<LiuShuiTxn>,
        val limits: BudgetLimits,
        val query: LiuShuiQuery,
        val value: LiuShuiDerived,
    )

    @Volatile
    private var lastDerived: CachedDerived? = null

    /** 切回流水页时直接命中上次结果，避免首帧闪 0 或重复计算。 */
    internal fun cachedDerived(
        txns: List<LiuShuiTxn>,
        limits: BudgetLimits,
        query: LiuShuiQuery,
    ): LiuShuiDerived? {
        val cached = lastDerived ?: return null
        return cached.value.takeIf {
            cached.txns === txns && cached.limits == limits && cached.query == query
        }
    }

    internal fun rememberDerived(
        txns: List<LiuShuiTxn>,
        limits: BudgetLimits,
        query: LiuShuiQuery,
        value: LiuShuiDerived,
    ) {
        lastDerived = CachedDerived(txns, limits, query, value)
    }

    var importing by mutableStateOf(false)
        private set

    /** 最近一次导入的结果；界面上一条，导入成功/失败都给明确结论。 */
    var lastOutcome by mutableStateOf<LiuShuiRepository.ImportOutcome?>(null)
        private set

    var error by mutableStateOf<String?>(null)
        private set

    /** 手动记账落库中：拦连续双击，避免生成两条内容相同的流水 */
    private var manualSaving = false

    /** 每日/每周/每月消费额度（分）；0 = 未设。 */
    val limits: StateFlow<BudgetLimits> = AppGraph.uiPrefsStore.flow
        .map {
            BudgetLimits(
                dailyCents = it.liushuiDailyLimitCents,
                weeklyCents = it.liushuiWeeklyLimitCents,
                monthlyCents = it.liushuiMonthlyLimitCents,
            )
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, BudgetLimits())

    init {
        // 应用启动即预加载并后台算好默认条件（全部/时间倒序）的派生结果；
        // 不阻塞主线程，用户第一次切到流水页时可命中缓存。
        viewModelScope.launch {
            combine(txns, limits) { list, budget -> list to budget }
                .collectLatest { (list, budget) ->
                    val zone = ZoneId.systemDefault()
                    val query = LiuShuiQuery(todayEpochDay = LocalDate.now(zone).toEpochDay())
                    val value = withContext(Dispatchers.Default) {
                        LiuShuiDerivedCalculator.compute(list, budget, query, zone = zone)
                    }
                    rememberDerived(list, budget, query, value)
                }
        }
    }

    fun saveLimits(dailyCents: Long, weeklyCents: Long, monthlyCents: Long) {
        viewModelScope.launch {
            AppGraph.uiPrefsStore.setLiuShuiLimit("day", dailyCents)
            AppGraph.uiPrefsStore.setLiuShuiLimit("week", weeklyCents)
            AppGraph.uiPrefsStore.setLiuShuiLimit("month", monthlyCents)
        }
    }

    /** 保存单笔的「来源 / 用途备注 / 手动分类」；manual 传 null = 恢复自动分类。 */
    fun updateDetails(id: String, source: String, note: String, manualCategory: String?) {
        viewModelScope.launch { repo.updateDetails(id, source, note, manualCategory) }
    }

    /**
     * 手动记一笔。
     *
     * 校验放在写库之前：金额/时间不合法时直接回错误文案，不产生任何数据库改动。
     * 异步结果通过 [onResult] 回到界面（null = 已保存），界面据此关闭底部表单或显示错误。
     */
    fun addManual(draft: ManualTxnDraft, onResult: (String?) -> Unit) {
        val problem = ManualTxnRules.validate(draft)
        if (problem != null) {
            onResult(problem)
            return
        }
        if (manualSaving) return
        manualSaving = true
        viewModelScope.launch {
            try {
                val result = runCatching { repo.addManual(draft) }
                onResult(
                    result.exceptionOrNull()?.let {
                        "保存失败：${it.message ?: it::class.java.simpleName}"
                    },
                )
            } finally {
                manualSaving = false
            }
        }
    }

    /** 删除单笔流水；列表是 Room Flow，删完会自动刷新，不需要手动重查。 */
    fun deleteTxn(id: String) {
        viewModelScope.launch { repo.delete(id) }
    }

    /** 批量删除选中的流水；同样是 Flow 驱动刷新。 */
    fun deleteTxns(ids: Collection<String>) {
        if (ids.isEmpty()) return
        viewModelScope.launch { repo.deleteMany(ids) }
    }

    /** 清空全部流水（界面负责两次确认）。 */
    fun deleteAll() {
        viewModelScope.launch { repo.deleteAll() }
    }

    /** 从系统文件选择器拿到的 URI 读字节并解析——SAF 只给这一个文件的临时读权限，够用且零权限弹窗。 */
    fun import(context: Context, uri: Uri, channel: Channel) {
        if (importing) return
        importing = true
        error = null
        viewModelScope.launch {
            val bytes = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                }.getOrNull()
            }
            if (bytes == null || bytes.isEmpty()) {
                error = "读不到文件内容，换一个文件或重新导出试试"
                importing = false
                return@launch
            }
            // 选错渠道时立刻给结论，不要等解析器报"找不到表头"这种二次错误
            val looksZip = bytes.size >= 2 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()
            if (channel == Channel.WECHAT && !looksZip) {
                error = "选到的文件不是 xlsx。微信账单请下载「账单流水文件」xlsx，不要选 csv 或截图。"
                importing = false
                return@launch
            }
            if (channel == Channel.ALIPAY && looksZip) {
                error = "选到的是压缩包/Excel 文件。支付宝渠道只收 CSV：先解压，再选里面的 .csv。"
                importing = false
                return@launch
            }
            val outcome = runCatching {
                when (channel) {
                    Channel.ALIPAY -> repo.importAlipayCsv(bytes)
                    Channel.WECHAT -> repo.importWeChatXlsx(bytes)
                }
            }
            importing = false
            outcome.onSuccess { lastOutcome = it }
                .onFailure { error = "导入失败：${it.message ?: it::class.java.simpleName}" }
        }
    }

    /** 顶部汇总：今日 / 本周 / 本月，收入、支出分开，金额单位是分。 */
    data class Summary(
        val todayExpenseCents: Long = 0,
        val todayIncomeCents: Long = 0,
        val weekExpenseCents: Long = 0,
        val weekIncomeCents: Long = 0,
        val monthExpenseCents: Long = 0,
        val monthIncomeCents: Long = 0,
    )

    companion object {
        /** 纯函数，方便单测；分区/月份都用设备本地时区。 */
        fun summarize(
            txns: List<LiuShuiTxn>,
            nowMillis: Long = System.currentTimeMillis(),
            zone: ZoneId = ZoneId.systemDefault(),
        ): Summary {
            val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
            val weekStart = LiuShuiAnalysis.weekStart(today)
            val weekEnd = weekStart.plusWeeks(1)
            var todayExpense = 0L
            var todayIncome = 0L
            var weekExpense = 0L
            var weekIncome = 0L
            var monthExpense = 0L
            var monthIncome = 0L
            for (t in txns) {
                if (!t.counted || t.ts <= 0) continue
                val date = Instant.ofEpochMilli(t.ts).atZone(zone).toLocalDate()
                val inMonth = date.year == today.year && date.monthValue == today.monthValue
                val isToday = date == today
                val inWeek = !date.isBefore(weekStart) && date.isBefore(weekEnd)
                if (t.direction < 0) {
                    if (isToday) todayExpense += t.amountCents
                    if (inWeek) weekExpense += t.amountCents
                    if (inMonth) monthExpense += t.amountCents
                } else if (t.direction > 0) {
                    if (isToday) todayIncome += t.amountCents
                    if (inWeek) weekIncome += t.amountCents
                    if (inMonth) monthIncome += t.amountCents
                }
            }
            return Summary(
                todayExpenseCents = todayExpense,
                todayIncomeCents = todayIncome,
                weekExpenseCents = weekExpense,
                weekIncomeCents = weekIncome,
                monthExpenseCents = monthExpense,
                monthIncomeCents = monthIncome,
            )
        }

        fun dayOf(ts: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDate =
            Instant.ofEpochMilli(ts).atZone(zone).toLocalDate()
    }
}
