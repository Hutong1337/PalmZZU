package com.palmzzu.app.data.pickup

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.palmzzu.app.domain.pickup.PickupCredential
import com.palmzzu.app.domain.pickup.PickupSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** 平台会话凭证读写口（Repository 依赖它，单测可替换成内存假实现）。 */
interface PickupCredentialDataSource {
    suspend fun loadAll(): Map<PickupSource, PickupCredential>

    suspend fun save(credential: PickupCredential)

    suspend fun clear(source: PickupSource)

    suspend fun clearAll()
}

@Serializable
private data class StoredPickupCredential(
    val token: String,
    val extra: Map<String, String> = emptyMap(),
    val capturedAt: Long = 0L,
)

/**
 * 平台会话凭证存储（加密文件 pickup_secure_prefs，不进备份/换机迁移）。
 * 只存令牌，不存账号密码；每个 source.name 一个 JSON 键 `{token, extra, capturedAt}`。
 */
class PickupCredentialStore(context: Context) : PickupCredentialDataSource {

    private val appContext = context.applicationContext
    private val json = Json { ignoreUnknownKeys = true }

    private val prefs: SharedPreferences by lazy {
        val masterKey = MasterKey.Builder(appContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            appContext,
            FILE_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    override suspend fun loadAll(): Map<PickupSource, PickupCredential> = withContext(Dispatchers.IO) {
        val result = LinkedHashMap<PickupSource, PickupCredential>()
        val all = prefs.all
        for (source in PickupSource.entries) {
            val raw = all[source.name] as? String
            if (raw == null) continue
            val stored = try {
                json.decodeFromString(StoredPickupCredential.serializer(), raw)
            } catch (_: Exception) {
                continue
            }
            if (stored.token.isBlank()) continue
            result[source] = PickupCredential(
                source = source,
                token = stored.token,
                extra = stored.extra,
                capturedAt = stored.capturedAt,
            )
        }
        result
    }

    override suspend fun save(credential: PickupCredential) {
        withContext(Dispatchers.IO) {
            val stored = StoredPickupCredential(
                token = credential.token,
                extra = credential.extra,
                capturedAt = credential.capturedAt,
            )
            prefs.edit()
                .putString(credential.source.name, json.encodeToString(StoredPickupCredential.serializer(), stored))
                .commit()
            Unit
        }
    }

    override suspend fun clear(source: PickupSource) {
        withContext(Dispatchers.IO) {
            prefs.edit().remove(source.name).commit()
            Unit
        }
    }

    override suspend fun clearAll() {
        withContext(Dispatchers.IO) {
            prefs.edit().clear().commit()
            Unit
        }
    }

    private companion object {
        const val FILE_NAME = "pickup_secure_prefs"
    }
}