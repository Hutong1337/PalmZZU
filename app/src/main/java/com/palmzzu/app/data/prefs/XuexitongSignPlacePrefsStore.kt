package com.palmzzu.app.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.palmzzu.app.domain.xuexitong.SignPlace
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.xuexitongSignPlaceDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "xuexitong_sign_places",
)

/**
 * 学习通签到：常用地点 + 上次成功签到坐标（只存本机 DataStore、不上传、不随账号登出清空）。
 *
 * - 常用地点最多 [MAX_PLACES] 条；同一坐标（经度+纬度一致）再次保存时覆盖旧条目并置顶。
 * - 解析失败/字段缺失时按空处理，绝不因坏数据让签到页崩掉。
 * - 构造里注入 [DataStore] 与 [Json] 方便纯 JVM 单测（同 NewsPrefsStore）。
 */
class XuexitongSignPlacePrefsStore internal constructor(
    private val dataStore: DataStore<Preferences>,
    private val json: Json,
) {
    constructor(context: Context, json: Json) : this(context.xuexitongSignPlaceDataStore, json)

    data class Snapshot(
        val places: List<SignPlace> = emptyList(),
        val lastSuccess: SignPlace? = null,
    )

    val flow: Flow<Snapshot> = dataStore.data.map { prefs ->
        Snapshot(
            places = decodePlaces(prefs[PLACES_KEY]),
            lastSuccess = decodePlace(prefs[LAST_KEY]),
        )
    }

    /** 保存常用地点；坐标为空直接忽略。 */
    suspend fun addPlace(place: SignPlace) {
        if (place.latitude.isBlank() || place.longitude.isBlank()) return
        dataStore.edit { prefs ->
            val current = decodePlaces(prefs[PLACES_KEY])
            val same = current.firstOrNull {
                it.latitude == place.latitude && it.longitude == place.longitude
            }
            val merged = if (same != null) place.copy(id = same.id) else place
            val kept = current.filterNot { it.id == merged.id }
            val next = (listOf(merged) + kept).take(MAX_PLACES)
            prefs[PLACES_KEY] = json.encodeToString(next)
        }
    }

    suspend fun removePlace(id: String) {
        dataStore.edit { prefs ->
            val current = decodePlaces(prefs[PLACES_KEY])
            if (current.none { it.id == id }) return@edit
            val next = current.filterNot { it.id == id }
            if (next.isEmpty()) prefs.remove(PLACES_KEY) else prefs[PLACES_KEY] = json.encodeToString(next)
        }
    }

    /** 记录最近一次定位签到确认成功时提交的坐标（不覆盖常用地点列表）。 */
    suspend fun saveLastSuccess(place: SignPlace) {
        if (place.latitude.isBlank() || place.longitude.isBlank()) return
        dataStore.edit { prefs ->
            prefs[LAST_KEY] = json.encodeToString(place)
        }
    }

    suspend fun clearLastSuccess() {
        dataStore.edit { prefs -> prefs.remove(LAST_KEY) }
    }

    private fun decodePlaces(raw: String?): List<SignPlace> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<SignPlace>>(raw) }.getOrDefault(emptyList())
    }

    private fun decodePlace(raw: String?): SignPlace? {
        if (raw.isNullOrBlank()) return null
        return runCatching { json.decodeFromString<SignPlace>(raw) }.getOrNull()
    }

    companion object {
        const val MAX_PLACES = 6
        private val PLACES_KEY = stringPreferencesKey("sign_places_v1")
        private val LAST_KEY = stringPreferencesKey("sign_last_success_v1")
    }
}