package com.palmzzu.app.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.palmzzu.app.domain.homework.HomeworkFab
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

    suspend fun save(fab: HomeworkFab) {
        store.edit { prefs ->
            prefs[KEY_X] = fab.xFraction
            prefs[KEY_Y] = fab.yFraction
            prefs[KEY_SIZE] = fab.sizeDp
            prefs[KEY_ALPHA] = fab.alpha
        }
    }

    private companion object {
        val KEY_X = floatPreferencesKey("fab_x_fraction")
        val KEY_Y = floatPreferencesKey("fab_y_fraction")
        val KEY_SIZE = floatPreferencesKey("fab_size_dp")
        val KEY_ALPHA = floatPreferencesKey("fab_alpha")
    }
}
