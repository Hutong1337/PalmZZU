package com.palmzzu.app.data.xuexitong

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.palmzzu.app.domain.xuexitong.XuexitongLocalSnapshot
import com.palmzzu.app.domain.xuexitong.XuexitongNotice
import com.palmzzu.app.domain.xuexitong.XuexitongRules
import kotlinx.coroutines.flow.first
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

private val Context.xuexitongDataStore: DataStore<Preferences> by preferencesDataStore(name = "xuexitong")

/** 学习通本地数据的读写口（Repository 依赖它，单测可替换成内存假实现）。 */
interface XuexitongLocalDataSource {
    suspend fun snapshot(): XuexitongLocalSnapshot

    suspend fun write(snapshot: XuexitongLocalSnapshot)

    suspend fun clear()
}

/**
 * 学习通通知的本地存储（DataStore `xuexitong`）：
 * `notices_json`、`local_read`、`archived_ids`、`baseline_done`、`last_fetch_at`、`notified_ids`、`session_sig`。
 *
 * 文件名沿用 `datastore/` 目录（云备份规则已整目录排除），无需新增备份规则。
 * 损坏的 JSON 回落空列表，不抛异常。
 */
class XuexitongLocalStore(context: Context, private val json: Json) : XuexitongLocalDataSource {

    private val store = context.applicationContext.xuexitongDataStore
    private val listSerializer = ListSerializer(XuexitongNotice.serializer())

    override suspend fun snapshot(): XuexitongLocalSnapshot {
        val p = store.data.first()
        val notices = p[KEY_NOTICES_JSON]?.let { raw ->
            runCatching { json.decodeFromString(listSerializer, raw) }.getOrElse { emptyList() }
        } ?: emptyList()
        return XuexitongLocalSnapshot(
            notices = notices.take(XuexitongRules.MAX_NOTICES),
            readIds = p[KEY_LOCAL_READ] ?: emptySet(),
            archivedIds = p[KEY_ARCHIVED_IDS] ?: emptySet(),
            baselineDone = p[KEY_BASELINE_DONE] ?: false,
            lastFetchAt = p[KEY_LAST_FETCH_AT] ?: 0L,
            notifiedIds = p[KEY_NOTIFIED_IDS] ?: emptySet(),
            sessionSig = p[KEY_SESSION_SIG] ?: "",
        )
    }

    override suspend fun write(snapshot: XuexitongLocalSnapshot) {
        val noticesJson = runCatching {
            json.encodeToString(listSerializer, snapshot.notices.take(XuexitongRules.MAX_NOTICES))
        }.getOrDefault("[]")
        store.edit { p ->
            p[KEY_NOTICES_JSON] = noticesJson
            p[KEY_LOCAL_READ] = snapshot.readIds
            p[KEY_ARCHIVED_IDS] = snapshot.archivedIds
            p[KEY_BASELINE_DONE] = snapshot.baselineDone
            p[KEY_LAST_FETCH_AT] = snapshot.lastFetchAt
            p[KEY_NOTIFIED_IDS] = snapshot.notifiedIds
            p[KEY_SESSION_SIG] = snapshot.sessionSig
        }
    }

    override suspend fun clear() {
        store.edit { it.clear() }
    }

    private companion object {
        val KEY_NOTICES_JSON = stringPreferencesKey("notices_json")
        val KEY_LOCAL_READ = stringSetPreferencesKey("local_read")
        val KEY_ARCHIVED_IDS = stringSetPreferencesKey("archived_ids")
        val KEY_BASELINE_DONE = booleanPreferencesKey("baseline_done")
        val KEY_LAST_FETCH_AT = longPreferencesKey("last_fetch_at")
        val KEY_NOTIFIED_IDS = stringSetPreferencesKey("notified_ids")
        val KEY_SESSION_SIG = stringPreferencesKey("session_sig")
    }
}
