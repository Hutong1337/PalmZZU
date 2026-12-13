package com.palmzzu.app.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.palmzzu.app.BuildConfig
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.sponsorPrefs: DataStore<Preferences> by preferencesDataStore(name = "sponsor_prefs")

/**
 * 「赞助者」状态的本地真源，同时决定更新走哪条源。
 *
 * 为什么只能放本地：本项目没有后端服务器（README 的隐私口径），无法在线核验订单，
 * 所以赞助状态是**本机记录的事实**——用户录入赞助凭据后写入，有效期自录入之日起 4 年。
 *
 * 它是 `UpdateClient` 的分支条件：**非赞助者只用 GitHub；赞助者默认 CNB 镜像**。
 *
 * 边界要说清：这是产品口径上的闸门，不是密码学防护。镜像仓是公开仓，
 * 手工构造地址仍可能取到包；真正的防线是签名与 SHA-256/versionCode 三层校验，
 * 由此保证「最坏情况只是装不上，不可能装上伪造包」。
 */
class SponsorStore(context: Context) {

    private val store = context.applicationContext.sponsorPrefs

    /** 是否在有效期内；界面用它决定是否显示「赞助者」标识 */
    val isSponsorFlow: Flow<Boolean> = store.data.map { prefs -> isActive(prefs[KEY_UNTIL]) }

    /** 是否在有效期内（更新链路用它选源，见 `UpdateClient.fetch`） */
    suspend fun isSponsor(): Boolean = isActive(store.data.first()[KEY_UNTIL])

    /** 到期日（ISO-8601）；从未录入返回 null */
    suspend fun until(): String? = store.data.first()[KEY_UNTIL]

    /** 剩余天数；非赞助者返回 0（界面小字用，不参与任何判定） */
    suspend fun daysLeft(): Long {
        val date = parse(store.data.first()[KEY_UNTIL]) ?: return 0
        return maxOf(0, date.toEpochDay() - LocalDate.now().toEpochDay())
    }

    /** 录入赞助：自今天起 4 年。返回到期日，便于界面立刻回显 */
    suspend fun activate(): String {
        val until = LocalDate.now().plusYears(VALID_YEARS).toString()
        store.edit { it[KEY_UNTIL] = until }
        return until
    }

    /**
     * 直接用服务端给的到期日写入。
     *
     * 兑付接口（`POST /claim`）已按「订单起始日 + 4 年」算好，客户端不再自己加 4 年，
     * 避免两侧口径漂移（尤其是用户晚几个月才兑换的情况）。日期非法则返回 false、不写状态。
     */
    suspend fun activateUntil(untilIso: String): Boolean {
        val date = parse(untilIso) ?: return false
        store.edit { it[KEY_UNTIL] = date.toString() }
        return true
    }

    /** 清除状态（换机、误录、到期后手动重置） */
    suspend fun clear() {
        store.edit { it.remove(KEY_UNTIL) }
    }

    private fun isActive(raw: String?): Boolean {
        // 本地测试包（-PsponsorTest=true）视为赞助者；release 恒 false
        if (BuildConfig.FORCE_SPONSOR) return true
        val date = parse(raw) ?: return false
        // 到期当天仍算有效：避免用户在当地时间零点后突然失去权益
        return !date.isBefore(LocalDate.now())
    }

    private fun parse(raw: String?): LocalDate? =
        raw?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    private companion object {
        val KEY_UNTIL = stringPreferencesKey("sponsor_until")

        /** 与档位说明、README 一致的固定期限 */
        const val VALID_YEARS = 4L
    }
}
