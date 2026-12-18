package com.palmzzu.app.data.pickup

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.palmzzu.app.domain.pickup.Address
import kotlinx.coroutines.flow.first
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

private val Context.pickupAddressDataStore: DataStore<Preferences> by preferencesDataStore(name = "pickup_addresses")

/** 地址本的读写口（Repository 依赖它，单测可替换成内存假实现）。 */
interface PickupAddressDataSource {
    suspend fun load(): List<Address>

    suspend fun save(addresses: List<Address>)

    suspend fun clear()
}

/**
 * 手动地址本（DataStore `pickup_addresses`）：纯本地，只用于复制 / 填写，
 * 不参与任何平台请求；云备份已随 `datastore/` 整目录排除。
 */
class PickupAddressStore(context: Context, private val json: Json) : PickupAddressDataSource {

    private val store = context.applicationContext.pickupAddressDataStore
    private val listSerializer = ListSerializer(Address.serializer())

    override suspend fun load(): List<Address> {
        val raw = store.data.first()[KEY_ADDRESSES_JSON] ?: return emptyList()
        return runCatching { json.decodeFromString(listSerializer, raw) }.getOrElse { emptyList() }
    }

    override suspend fun save(addresses: List<Address>) {
        val text = runCatching { json.encodeToString(listSerializer, addresses) }.getOrDefault("[]")
        store.edit { it[KEY_ADDRESSES_JSON] = text }
    }

    override suspend fun clear() {
        store.edit { it.clear() }
    }

    private companion object {
        val KEY_ADDRESSES_JSON = stringPreferencesKey("addresses_json")
    }
}
