package com.palmzzu.app.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.palmzzu.app.domain.homework.AiCheckMode
import com.palmzzu.app.domain.homework.AiCheckSettings
import com.palmzzu.app.domain.homework.CheckMode
import com.palmzzu.app.domain.homework.HomeworkFab
import com.palmzzu.app.domain.homework.StarSheenStyle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.homeworkFabStore: DataStore<Preferences> by preferencesDataStore(
    name = "homework_fab",
)

/**
 * 作业系统「检查一下」悬浮球的落点与大小。
 *
 * 单独一个 Store 而不是塞进 UiPrefs：它只服务这一个页面，
 * 而用户摆好的位置跟主题、底栏这些界面偏好没有关系 ——
 * 塞进去的话，「恢复默认界面设置」会顺手把他挪过的球一起清掉。
 */
class HomeworkFabStore(context: Context) {

    private val store = context.applicationContext.homeworkFabStore

    val flow: Flow<HomeworkFab> = store.data.map { prefs ->
        HomeworkFab.sanitized(
            x = prefs[KEY_X] ?: HomeworkFab.DEFAULT_X_FRACTION,
            y = prefs[KEY_Y] ?: HomeworkFab.DEFAULT_Y_FRACTION,
            size = prefs[KEY_SIZE] ?: HomeworkFab.DEFAULT_SIZE_DP,
            alpha = prefs[KEY_ALPHA] ?: HomeworkFab.DEFAULT_ALPHA,
        )
    }

    /** 「搜题与检查」设置：模式、默认模式自动截题开关、解析强度、完成态星标流光。 */
    val aiSettingsFlow: Flow<AiCheckSettings> = store.data.map { prefs ->
        AiCheckSettings(
            mode = AiCheckMode.fromStored(prefs[KEY_AI_MODE]),
            autoCapture = prefs[KEY_AI_AUTO_CAPTURE] ?: true,
            depth = CheckMode.entries.firstOrNull { it.name == prefs[KEY_AI_DEPTH] }
                ?: CheckMode.CONCISE,
            starSheenEnabled = prefs[KEY_AI_STAR_SHEEN_ENABLED] ?: true,
            starSheenStyle = StarSheenStyle.fromStored(prefs[KEY_AI_STAR_SHEEN_STYLE]),
        )
    }

    suspend fun save(fab: HomeworkFab) {
        store.edit { prefs ->
            prefs[KEY_X] = fab.xFraction
            prefs[KEY_Y] = fab.yFraction
            prefs[KEY_SIZE] = fab.sizeDp
            prefs[KEY_ALPHA] = fab.alpha
        }
    }

    suspend fun saveAiSettings(settings: AiCheckSettings) {
        store.edit { prefs ->
            prefs[KEY_AI_MODE] = settings.mode.name
            prefs[KEY_AI_AUTO_CAPTURE] = settings.autoCapture
            prefs[KEY_AI_DEPTH] = settings.depth.name
            prefs[KEY_AI_STAR_SHEEN_ENABLED] = settings.starSheenEnabled
            prefs[KEY_AI_STAR_SHEEN_STYLE] = settings.starSheenStyle.name
        }
    }

    private companion object {
        val KEY_X = floatPreferencesKey("fab_x_fraction")
        val KEY_Y = floatPreferencesKey("fab_y_fraction")
        val KEY_SIZE = floatPreferencesKey("fab_size_dp")
        val KEY_ALPHA = floatPreferencesKey("fab_alpha")
        val KEY_AI_MODE = stringPreferencesKey("ai_check_mode")
        val KEY_AI_AUTO_CAPTURE = booleanPreferencesKey("ai_check_auto_capture")
        val KEY_AI_DEPTH = stringPreferencesKey("ai_check_depth")
        val KEY_AI_STAR_SHEEN_ENABLED = booleanPreferencesKey("ai_check_star_sheen_enabled")
        val KEY_AI_STAR_SHEEN_STYLE = stringPreferencesKey("ai_check_star_sheen_style")
    }
}
