package com.palmzzu.app.data.debug

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import com.palmzzu.app.BuildConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.debugPrefsDataStore by preferencesDataStore(name = "debug_prefs")

/**
 * 调试入口的开关（DataStore `debug_prefs`，只在本机）。
 *
 * 只存一个布尔 `entry_unlocked`：
 * - 从没写过时按包类型给默认值 —— debug 包默认可见（true），release 包默认隐藏（false）；
 * - release 包在「登录状态」页标题连点 7 次后写 true 解锁（持久化）；
 * - 调试页顶部「隐藏调试入口」写 false 重新上锁。
 */
class DebugPrefsStore(context: Context) {

    private val store = context.applicationContext.debugPrefsDataStore

    /** 调试入口是否可见（未写入过时：debug 包 true / release 包 false） */
    val unlocked: Flow<Boolean> = store.data.map { p -> p[KEY_UNLOCKED] ?: BuildConfig.DEBUG }

    suspend fun setUnlocked(value: Boolean) {
        store.edit { p -> p[KEY_UNLOCKED] = value }
    }

    private companion object {
        val KEY_UNLOCKED = booleanPreferencesKey("entry_unlocked")
    }
}