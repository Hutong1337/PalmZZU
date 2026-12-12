package com.palmzzu.app.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.palmzzu.app.domain.homework.HomeworkPlatform
import com.palmzzu.app.domain.homework.HomeworkTarget
import com.palmzzu.app.domain.homework.HomeworkTargets
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.homeworkTargetStore: DataStore<Preferences> by preferencesDataStore(
    name = "homework_target",
)

/**
 * 作业系统各平台的默认落点（学习通 / 长江雨课堂**各存一份**）。
 *
 * 为什么不塞进 UiPrefs：它跟界面偏好没关系，清缓存/重置界面设置时不该把用户选的课程弄丢。
 *
 * 兼容：学习通沿用 1.1.13 的两个旧键（`target_course_name` / `target_url`），
 * 老用户升级后原来的默认作业页直接还在，不需要重设。
 */
class HomeworkTargetStore(context: Context) {

    private val store = context.applicationContext.homeworkTargetStore

    val flow: Flow<HomeworkTargets> = store.data.map { prefs ->
        HomeworkTargets(
            chaoxing = read(prefs, KEY_CX_NAME, KEY_CX_URL),
            yuketang = read(prefs, KEY_YKT_NAME, KEY_YKT_URL),
        )
    }

    suspend fun save(platform: HomeworkPlatform, target: HomeworkTarget) {
        store.edit { prefs ->
            when (platform) {
                HomeworkPlatform.CHAOXING -> {
                    prefs[KEY_CX_NAME] = target.courseName
                    prefs[KEY_CX_URL] = target.url
                }

                HomeworkPlatform.YUKETANG -> {
                    prefs[KEY_YKT_NAME] = target.courseName
                    prefs[KEY_YKT_URL] = target.url
                }
            }
        }
    }

    suspend fun clear(platform: HomeworkPlatform) {
        store.edit { prefs ->
            when (platform) {
                HomeworkPlatform.CHAOXING -> {
                    prefs.remove(KEY_CX_NAME)
                    prefs.remove(KEY_CX_URL)
                }

                HomeworkPlatform.YUKETANG -> {
                    prefs.remove(KEY_YKT_NAME)
                    prefs.remove(KEY_YKT_URL)
                }
            }
        }
    }

    private fun read(
        prefs: Preferences,
        nameKey: Preferences.Key<String>,
        urlKey: Preferences.Key<String>,
    ): HomeworkTarget? {
        val url = prefs[urlKey].orEmpty()
        if (url.isBlank()) return null
        return HomeworkTarget(courseName = prefs[nameKey].orEmpty(), url = url)
    }

    private companion object {
        // 学习通：键名保持不变，兼容已发布的 1.1.13
        val KEY_CX_NAME = stringPreferencesKey("target_course_name")
        val KEY_CX_URL = stringPreferencesKey("target_url")

        val KEY_YKT_NAME = stringPreferencesKey("yuketang_course_name")
        val KEY_YKT_URL = stringPreferencesKey("yuketang_url")
    }
}
