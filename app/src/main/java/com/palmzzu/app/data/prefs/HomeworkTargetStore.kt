package com.palmzzu.app.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.palmzzu.app.domain.homework.HomeworkTarget
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.homeworkTargetStore: DataStore<Preferences> by preferencesDataStore(
    name = "homework_target",
)

/**
 * 「作业系统 → 学习通」入口的默认落点。
 *
 * 单独一个 Store 而不是塞进 UiPrefs：它跟界面偏好没关系，
 * 清缓存/重置界面设置时不该把用户选的课程一起弄丢。
 */
class HomeworkTargetStore(context: Context) {

    private val store = context.applicationContext.homeworkTargetStore

    val flow: Flow<HomeworkTarget?> = store.data.map { prefs ->
        val url = prefs[KEY_URL].orEmpty()
        val name = prefs[KEY_NAME].orEmpty()
        if (url.isBlank()) null else HomeworkTarget(courseName = name, url = url)
    }

    suspend fun current(): HomeworkTarget? = flow.first()

    suspend fun save(target: HomeworkTarget) {
        store.edit { prefs ->
            prefs[KEY_NAME] = target.courseName
            prefs[KEY_URL] = target.url
        }
    }

    suspend fun clear() {
        store.edit { prefs ->
            prefs.remove(KEY_NAME)
            prefs.remove(KEY_URL)
        }
    }

    private companion object {
        val KEY_NAME = stringPreferencesKey("target_course_name")
        val KEY_URL = stringPreferencesKey("target_url")
    }
}
