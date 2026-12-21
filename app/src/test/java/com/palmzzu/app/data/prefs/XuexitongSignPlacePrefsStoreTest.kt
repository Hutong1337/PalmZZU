package com.palmzzu.app.data.prefs

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.palmzzu.app.domain.xuexitong.SignPlace
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** 学习通签到常用地点 / 上次成功坐标的本机持久化规则。 */
class XuexitongSignPlacePrefsStoreTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private fun place(id: String, label: String, lat: String = "34.817", lon: String = "113.531", addr: String = "") =
        SignPlace(id = id, label = label, latitude = lat, longitude = lon, address = addr, savedAt = 1L)

    @Test
    fun `addPlace dedupes same coordinates moves to front and caps at max`() = runTest {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val store = XuexitongSignPlacePrefsStore(
                PreferenceDataStoreFactory.create(
                    scope = scope,
                    produceFile = { File(temporaryFolder.root, "sign_places.preferences_pb") },
                ),
                Json { ignoreUnknownKeys = true; encodeDefaults = true },
            )

            repeat(XuexitongSignPlacePrefsStore.MAX_PLACES + 2) { index ->
                store.addPlace(place("id-$index", "地点$index", lat = "34.80$index"))
            }
            val capped = store.flow.first().places
            assertEquals(XuexitongSignPlacePrefsStore.MAX_PLACES, capped.size)
            assertEquals("地点7", capped.first().label)
            assertEquals("id-2", capped.last().id)

            // 同一坐标再次保存：覆盖旧条目、保留旧 id、更新标签并置顶，不增加总数。
            store.addPlace(place("new-id", "新标签", lat = "34.803", lon = "113.531", addr = "图书馆"))
            val after = store.flow.first().places
            assertEquals(XuexitongSignPlacePrefsStore.MAX_PLACES, after.size)
            assertEquals("新标签", after.first().label)
            assertEquals("id-3", after.first().id)
            assertEquals("图书馆", after.first().address)
            assertEquals(1, after.count { it.latitude == "34.803" })
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `removePlace and lastSuccess round trip`() = runTest {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val store = XuexitongSignPlacePrefsStore(
                PreferenceDataStoreFactory.create(
                    scope = scope,
                    produceFile = { File(temporaryFolder.root, "sign_places.preferences_pb") },
                ),
                Json { ignoreUnknownKeys = true; encodeDefaults = true },
            )

            store.addPlace(place("a", "图书馆"))
            store.addPlace(place("b", "教学楼", lat = "34.818"))
            store.removePlace("a")
            assertEquals(listOf("b"), store.flow.first().places.map { it.id })

            store.removePlace("not-exist")
            assertEquals(listOf("b"), store.flow.first().places.map { it.id })

            val last = place("last_success", "上次签到", lat = "34.900", lon = "113.600", addr = "南门")
            store.saveLastSuccess(last)
            val saved = store.flow.first().lastSuccess
            assertNotNull(saved)
            assertEquals("34.900", saved!!.latitude)
            assertEquals("南门", saved.address)

            store.clearLastSuccess()
            assertNull(store.flow.first().lastSuccess)
            // 清上次成功不影响常用地点列表。
            assertEquals(listOf("b"), store.flow.first().places.map { it.id })
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `addPlace ignores blank coordinates`() = runTest {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val store = XuexitongSignPlacePrefsStore(
                PreferenceDataStoreFactory.create(
                    scope = scope,
                    produceFile = { File(temporaryFolder.root, "sign_places.preferences_pb") },
                ),
                Json { ignoreUnknownKeys = true; encodeDefaults = true },
            )
            store.addPlace(place("bad", "空坐标", lat = "", lon = ""))
            assertEquals(0, store.flow.first().places.size)
        } finally {
            scope.cancel()
        }
    }
}