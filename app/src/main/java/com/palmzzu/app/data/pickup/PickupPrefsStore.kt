package com.palmzzu.app.data.pickup

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.palmzzu.app.domain.pickup.PickupPackage
import kotlinx.coroutines.flow.first
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

private val Context.pickupLocalDataStore: DataStore<Preferences> by preferencesDataStore(name = "pickup_local")

/** `pickup_local` 的一次读快照。 */
data class PickupLocalSnapshot(
    val packages: List<PickupPackage> = emptyList(),
    val notifiedIds: Set<String> = emptySet(),
    val lastSyncAt: Long = 0L,
    val lastForegroundSyncAt: Long = 0L,
    val baselineSources: Set<String> = emptySet(),
    val unseenArrivalIds: Set<String> = emptySet(),
)

/** 包裹业务数据的读写口（Repository 依赖它，单测可替换成内存假实现）。 */
interface PickupLocalDataSource {
    suspend fun load(): PickupLocalSnapshot

    suspend fun savePackages(packages: List<PickupPackage>)

    suspend fun saveNotifiedIds(ids: Set<String>)

    suspend fun setLastSyncAt(ms: Long)

    suspend fun setLastForegroundSyncAt(ms: Long)

    suspend fun saveBaselineSources(ids: Set<String>)

    suspend fun saveUnseenArrivalIds(ids: Set<String>)

    suspend fun clear()
}

/**
 * 快递取件本地业务存储（DataStore `pickup_local`）：
 * 包裹列表 JSON、已通知 id 集合、上次同步时间（平台同步 / 前台节流用）。
 *
 * 文件名沿用 `datastore/` 目录（云备份规则已整目录排除），数据只在本机；
 * 损坏的 JSON 回落空列表，不抛异常。
 */
class PickupPrefsStore(context: Context, private val json: Json) : PickupLocalDataSource {

    private val store = context.applicationContext.pickupLocalDataStore
    private val listSerializer = ListSerializer(PickupPackage.serializer())

    override suspend fun load(): PickupLocalSnapshot {
        val p = store.data.first()
        val packages = p[KEY_PACKAGES_JSON]?.let { raw ->
            runCatching { json.decodeFromString(listSerializer, raw) }.getOrElse { emptyList() }
        } ?: emptyList()
        return PickupLocalSnapshot(
            packages = packages,
            notifiedIds = p[KEY_NOTIFIED_IDS] ?: emptySet(),
            lastSyncAt = p[KEY_LAST_SYNC_AT] ?: 0L,
            lastForegroundSyncAt = p[KEY_LAST_FG_SYNC_AT] ?: 0L,
            baselineSources = p[KEY_BASELINE_SOURCES] ?: emptySet(),
            unseenArrivalIds = p[KEY_UNSEEN_ARRIVAL_IDS] ?: emptySet(),
        )
    }

    override suspend fun savePackages(packages: List<PickupPackage>) {
        val text = runCatching { json.encodeToString(listSerializer, packages) }.getOrDefault("[]")
        store.edit { it[KEY_PACKAGES_JSON] = text }
    }

    override suspend fun saveNotifiedIds(ids: Set<String>) {
        store.edit { it[KEY_NOTIFIED_IDS] = ids }
    }

    override suspend fun setLastSyncAt(ms: Long) {
        store.edit { it[KEY_LAST_SYNC_AT] = ms }
    }

    override suspend fun setLastForegroundSyncAt(ms: Long) {
        store.edit { it[KEY_LAST_FG_SYNC_AT] = ms }
    }

    override suspend fun saveBaselineSources(ids: Set<String>) {
        store.edit { it[KEY_BASELINE_SOURCES] = ids }
    }

    override suspend fun saveUnseenArrivalIds(ids: Set<String>) {
        store.edit { it[KEY_UNSEEN_ARRIVAL_IDS] = ids }
    }

    override suspend fun clear() {
        store.edit { it.clear() }
    }

    private companion object {
        val KEY_PACKAGES_JSON = stringPreferencesKey("packages_json")
        val KEY_NOTIFIED_IDS = stringSetPreferencesKey("notified_ids")
        val KEY_LAST_SYNC_AT = longPreferencesKey("last_sync_at")
        val KEY_LAST_FG_SYNC_AT = longPreferencesKey("last_foreground_sync_at")
        val KEY_BASELINE_SOURCES = stringSetPreferencesKey("baseline_sources")
        val KEY_UNSEEN_ARRIVAL_IDS = stringSetPreferencesKey("unseen_arrival_ids")
    }
}
