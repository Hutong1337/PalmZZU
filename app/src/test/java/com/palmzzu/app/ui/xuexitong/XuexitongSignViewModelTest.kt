package com.palmzzu.app.ui.xuexitong

import com.palmzzu.app.data.prefs.XuexitongSignPlacePrefsStore
import com.palmzzu.app.data.repo.XuexitongSignRepository
import com.palmzzu.app.domain.NavPoint
import com.palmzzu.app.domain.xuexitong.DeviceLocationFix
import com.palmzzu.app.domain.xuexitong.SignFlowResult
import com.palmzzu.app.domain.xuexitong.SignKind
import com.palmzzu.app.domain.xuexitong.SignPlace
import com.palmzzu.app.domain.xuexitong.SignSessionState
import com.palmzzu.app.domain.xuexitong.SignVerdict
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 签到页定位辅助：系统定位 / 高德粘贴换算、常用地点填入与上次成功坐标保存。 */
@OptIn(ExperimentalCoroutinesApi::class)
class XuexitongSignViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val repo = mockk<XuexitongSignRepository>(relaxed = true)
    private val store = mockk<XuexitongSignPlacePrefsStore>(relaxed = true)
    private val sessionState = MutableStateFlow(SignSessionState.READY)
    private val submitting = MutableStateFlow(false)
    private val snapshot = MutableStateFlow(XuexitongSignPlacePrefsStore.Snapshot())
    private lateinit var vm: XuexitongSignViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        every { repo.sessionSignature() } returns "sig"
        every { repo.sessionState } returns sessionState
        every { repo.submitting } returns submitting
        every { store.flow } returns snapshot
        vm = XuexitongSignViewModel(repo, store)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `device fix is converted from wgs84 to bd09 with accuracy note`() = runTest(dispatcher) {
        vm.applyDeviceFix(
            DeviceLocationFix(
                latitude = 39.90469,
                longitude = 116.40717,
                accuracyMeters = 12f,
                timestampMs = 1_000L,
                fromLastKnown = false,
            ),
        )
        val s = vm.state.value
        assertEquals("39.912358", s.latitude)
        assertEquals("116.419815", s.longitude)
        assertFalse(s.locating)
        assertFalse(s.locationNoteError)
        assertNotNull(s.locationNote)
        assertTrue(s.locationNote!!.contains("±12 米"))
        assertTrue(s.locationNote!!.contains("BD-09"))
    }

    @Test
    fun `pasted amap point is converted from gcj02 to bd09`() = runTest(dispatcher) {
        vm.applyPastedPoint(NavPoint(lat = 39.915, lng = 116.404))
        val s = vm.state.value
        assertEquals("39.921337", s.latitude)
        assertEquals("116.410369", s.longitude)
        assertFalse(s.locating)
        assertFalse(s.locationNoteError)
        assertTrue(s.locationNote!!.contains("高德"))
    }

    @Test
    fun `saved place fills coordinates as is and current coordinate can be saved`() = runTest(dispatcher) {
        val place = SignPlace(
            id = "p1",
            label = "图书馆",
            latitude = "34.817000",
            longitude = "113.531000",
            address = "郑州大学图书馆",
        )
        vm.applySavedPlace(place)
        assertEquals("34.817000", vm.state.value.latitude)
        assertEquals("113.531000", vm.state.value.longitude)
        assertEquals("郑州大学图书馆", vm.state.value.address)
        assertTrue(vm.state.value.locationNote!!.contains("图书馆"))

        vm.setLatitude("34.818")
        vm.setLongitude("113.532")
        vm.setAddress("教学楼")
        vm.saveCurrentPlace("  教学楼  ")
        advanceUntilIdle()
        coVerify {
            store.addPlace(
                match {
                    it.label == "教学楼" &&
                        it.latitude == "34.818" &&
                        it.longitude == "113.532" &&
                        it.address == "教学楼"
                },
            )
        }
    }

    @Test
    fun `confirmed location sign remembers submitted coordinates`() = runTest(dispatcher) {
        coEvery { repo.submitLocationSign(any()) } returns SignFlowResult.Finished(
            verdict = SignVerdict.CONFIRMED,
            kind = SignKind.LOCATION_SUBMIT,
            activeId = "123456",
            replyOk = true,
            replyText = "success",
            statusBefore = "待签到",
            statusAfter = "已签到",
            note = "ok",
        )
        vm.setActiveId("123456")
        vm.setCourseId("111")
        vm.setClassId("222")
        vm.setLatitude("34.817000")
        vm.setLongitude("113.531000")
        vm.setAddress("图书馆")
        vm.requestConfirm()
        assertTrue(vm.state.value.showConfirm)

        vm.confirmSubmit()
        advanceUntilIdle()
        coVerify {
            store.saveLastSuccess(
                match {
                    it.latitude == "34.817000" &&
                        it.longitude == "113.531000" &&
                        it.address == "图书馆" &&
                        it.label == "图书馆"
                },
            )
        }
    }

    @Test
    fun `permission denied and manual coordinate edit affect notes correctly`() = runTest(dispatcher) {
        vm.setLocationPermissionDenied()
        assertTrue(vm.state.value.locationPermissionDenied)
        assertTrue(vm.state.value.locationNoteError)

        vm.applyDeviceFix(
            DeviceLocationFix(
                latitude = 39.90469,
                longitude = 116.40717,
                accuracyMeters = null,
                timestampMs = 1_000L,
                fromLastKnown = true,
            ),
        )
        assertFalse(vm.state.value.locationPermissionDenied)
        assertTrue(vm.state.value.locationNote!!.contains("最近一次定位"))

        vm.setLatitude("39.9")
        assertNull(vm.state.value.locationNote)
        assertFalse(vm.state.value.locationNoteError)
    }
}