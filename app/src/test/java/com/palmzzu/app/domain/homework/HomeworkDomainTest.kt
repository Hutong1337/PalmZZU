package com.palmzzu.app.domain.homework

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptureNamingTest {

    @Test
    fun `文件名可往返解析出时刻与体积`() {
        val id = CaptureNaming.newId(createdAtMs = 1_799_000_000_000L, suffix = "a1b2c3d4")
        assertEquals("cap_1799000000000_a1b2c3d4.jpg", id)

        val shot = CaptureNaming.parse(id, byteSize = 32_768L)
        assertEquals(id, shot?.id)
        assertEquals(1_799_000_000_000L, shot?.createdAtMs)
        assertEquals(32_768L, shot?.byteSize)
        assertEquals(CaptureOrigin.CAPTURE, shot?.origin)
    }

    @Test
    fun `自动题图用 chk 前缀并能解析出来源`() {
        val id = CaptureNaming.newId(
            createdAtMs = 1_799_000_000_000L,
            suffix = "a1b2c3d4",
            origin = CaptureOrigin.AUTO_QUESTION,
        )
        assertEquals("chk_1799000000000_a1b2c3d4.jpg", id)
        val shot = CaptureNaming.parse(id, byteSize = 2048L)
        assertEquals(CaptureOrigin.AUTO_QUESTION, shot?.origin)
        assertEquals(1_799_000_000_000L, shot?.createdAtMs)
    }

    @Test
    fun `临时文件与外来图片不会被当成素材`() {
        assertNull(CaptureNaming.parse("tmp_1799000000000.jpg", 1024))
        assertNull(CaptureNaming.parse("IMG_0001.jpg", 1024))
        assertNull(CaptureNaming.parse("cap_1799000000000_x.jpg", 1024))
        assertNull(CaptureNaming.parse("cap_1799000000000_a1b2c3d4.png", 1024))
        assertNull(CaptureNaming.parse("chk_1799000000000_a1b2c3d4.png", 1024))
        assertNull(CaptureNaming.parse("foo_1799000000000_a1b2c3d4.jpg", 1024))
    }

    @Test
    fun `随机段只接受字母数字`() {
        val error = runCatching { CaptureNaming.newId(1_799_000_000_000L, "a-1") }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }
}

class FileChooserRequestTest {

    @Test
    fun `单选与多选的选择上限`() {
        assertEquals(1, FileChooserRequest(multiple = false).maxSelection)
        assertEquals(9, FileChooserRequest(multiple = true).maxSelection)
    }

    @Test
    fun `图片入口的各种 acceptTypes 写法都认`() {
        assertTrue(FileChooserRequest().acceptsImages())
        assertTrue(FileChooserRequest(acceptTypes = listOf("*/*")).acceptsImages())
        assertTrue(FileChooserRequest(acceptTypes = listOf("image/*")).acceptsImages())
        assertTrue(FileChooserRequest(acceptTypes = listOf(".jpg", ".png")).acceptsImages())
        assertTrue(
            FileChooserRequest(acceptTypes = listOf("application/pdf", "image/*")).acceptsImages(),
        )
        assertTrue(FileChooserRequest(acceptTypes = listOf("IMAGE/PNG")).acceptsImages())
    }

    @Test
    fun `附件入口不算图片入口`() {
        assertFalse(FileChooserRequest(acceptTypes = listOf(".pdf")).acceptsImages())
        assertFalse(FileChooserRequest(acceptTypes = listOf("application/pdf")).acceptsImages())
    }
}

class CaptureSelectionTest {

    private fun shot(id: String, at: Long) = CaptureShot(id = id, createdAtMs = at, byteSize = 1)

    private val shots = listOf(
        shot("old", 1_000L),
        shot("new", 3_000L),
        shot("mid", 2_000L),
    )

    @Test
    fun `默认只选最新一张`() {
        assertEquals(setOf("new"), CaptureSelection.initial(shots, max = 1))
    }

    @Test
    fun `多选时默认取最新的若干张`() {
        assertEquals(setOf("new", "mid"), CaptureSelection.initial(shots, max = 2))
        // 上限大于素材数时不补空位、也不报错
        assertEquals(setOf("new", "mid", "old"), CaptureSelection.initial(shots, max = 9))
    }

    @Test
    fun `单选入口点另一张是替换而不是叠加`() {
        assertEquals(setOf("old"), CaptureSelection.toggle(setOf("new"), "old", max = 1))
        assertEquals(emptySet<String>(), CaptureSelection.toggle(setOf("new"), "new", max = 1))
    }

    @Test
    fun `多选到达上限后不再加入`() {
        val full = setOf("new", "mid")
        assertEquals(full, CaptureSelection.toggle(full, "old", max = 2))
        assertEquals(setOf("new"), CaptureSelection.toggle(full, "mid", max = 2))
    }
}
