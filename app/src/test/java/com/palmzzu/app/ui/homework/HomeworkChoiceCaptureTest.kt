package com.palmzzu.app.ui.homework

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class HomeworkChoiceCaptureTest {

    @Test
    fun `解析 DOM 返回的带引号单题矩形`() {
        val rect = parseChoiceRectJs(
            "\"108,360,972,1080,1080,1800\"",
        )
        assertNotNull(rect)
        rect!!
        assertEquals(0.1f, rect.left, 0.0001f)
        assertEquals(0.2f, rect.top, 0.0001f)
        assertEquals(0.9f, rect.right, 0.0001f)
        assertEquals(0.6f, rect.bottom, 0.0001f)
        assertEquals(0.8f, rect.width, 0.0001f)
        assertEquals(0.4f, rect.height, 0.0001f)
    }

    @Test
    fun `解析无引号数值并裁剪到可视范围`() {
        val rect = parseChoiceRectJs("-40,20,1200,1750,1080,1800")
        assertNotNull(rect)
        rect!!
        assertEquals(0f, rect.left, 0.0001f)
        assertEquals(20f / 1800f, rect.top, 0.0001f)
        assertEquals(1f, rect.right, 0.0001f)
        assertEquals(1750f / 1800f, rect.bottom, 0.0001f)
    }

    @Test
    fun `非法或过小的矩形一律拒绝`() {
        assertNull(parseChoiceRectJs(null))
        assertNull(parseChoiceRectJs(""))
        assertNull(parseChoiceRectJs("null"))
        assertNull(parseChoiceRectJs("\"\""))
        assertNull(parseChoiceRectJs("\"1,2,3,4,1080\""))
        assertNull(parseChoiceRectJs("\"1,2,x,4,1080,1800\""))
        assertNull(parseChoiceRectJs("\"0,0,900,900,0,1800\""))
        assertNull(parseChoiceRectJs("\"500,100,400,800,1080,1800\""))
        assertNull(parseChoiceRectJs("\"0,0,80,600,1080,1800\""))
        assertNull(parseChoiceRectJs("\"0,0,900,60,1080,1800\""))
    }

    @Test
    fun `按归一化选区裁切像素并留出边距`() {
        val rect = NormalizedCropRect(0.1f, 0.2f, 0.9f, 0.8f)
        val bounds = cropPixelBounds(rect, width = 1000, height = 2000, paddingPx = 0)
        assertEquals(PixelBounds(100, 400, 900, 1600), bounds)

        val padded = cropPixelBounds(rect, width = 1000, height = 2000, paddingPx = 20)
        assertEquals(PixelBounds(80, 380, 920, 1620), padded)
    }

    @Test
    fun `裁切像素边界夹在图片内且过小返回空`() {
        val edge = cropPixelBounds(
            NormalizedCropRect(0f, 0f, 1f, 1f),
            width = 800,
            height = 1200,
            paddingPx = 40,
        )
        assertEquals(PixelBounds(0, 0, 800, 1200), edge)
        assertNull(
            cropPixelBounds(
                NormalizedCropRect(0.1f, 0.1f, 0.11f, 0.11f),
                width = 800,
                height = 1200,
                paddingPx = 0,
            ),
        )
        assertNull(cropPixelBounds(rect = NormalizedCropRect(0f, 0f, 1f, 1f), width = 0, height = 10, paddingPx = 0))
    }

    @Test
    fun `框选矩形最小尺寸与越界修正`() {
        val tiny = sanitizeCropRect(NormalizedCropRect(0.99f, 0.99f, 0.995f, 0.992f))
        assertEquals(1f, tiny.right, 0.0001f)
        assertEquals(tiny.right - NormalizedCropRect.MIN_WIDTH, tiny.left, 0.0001f)
        assertEquals(1f, tiny.bottom, 0.0001f)
        assertEquals(tiny.bottom - NormalizedCropRect.MIN_HEIGHT, tiny.top, 0.0001f)
        assertEquals(true, tiny.hasUsableSize())
    }

    @Test
    fun `拖动只平移且不跑出画面`() {
        val rect = NormalizedCropRect(0.1f, 0.2f, 0.5f, 0.6f)
        val moved = moveCropRect(rect, dx = 0.1f, dy = -0.1f)
        assertEquals(0.2f, moved.left, 0.0001f)
        assertEquals(0.1f, moved.top, 0.0001f)
        assertEquals(0.6f, moved.right, 0.0001f)
        assertEquals(0.5f, moved.bottom, 0.0001f)

        val clamped = moveCropRect(rect, dx = 2f, dy = -2f)
        assertEquals(0.6f, clamped.left, 0.0001f)
        assertEquals(1f, clamped.right, 0.0001f)
        assertEquals(0f, clamped.top, 0.0001f)
        assertEquals(0.4f, clamped.bottom, 0.0001f)
    }

    @Test
    fun `四角缩放不会翻面或小于下限`() {
        val rect = NormalizedCropRect(0.2f, 0.2f, 0.8f, 0.8f)
        val leftTop = resizeCropRect(rect, resizeLeft = true, resizeTop = true, x = 0.9f, y = 0.9f)
        assertEquals(0.8f - NormalizedCropRect.MIN_WIDTH, leftTop.left, 0.0001f)
        assertEquals(0.8f - NormalizedCropRect.MIN_HEIGHT, leftTop.top, 0.0001f)
        assertEquals(0.8f, leftTop.right, 0.0001f)
        assertEquals(0.8f, leftTop.bottom, 0.0001f)

        val rightBottom = resizeCropRect(rect, resizeLeft = false, resizeTop = false, x = 0.05f, y = 0.05f)
        assertEquals(0.2f, rightBottom.left, 0.0001f)
        assertEquals(0.2f, rightBottom.top, 0.0001f)
        assertEquals(0.2f + NormalizedCropRect.MIN_WIDTH, rightBottom.right, 0.0001f)
        assertEquals(0.2f + NormalizedCropRect.MIN_HEIGHT, rightBottom.bottom, 0.0001f)

        val expanded = resizeCropRect(rect, resizeLeft = false, resizeTop = false, x = 1.5f, y = 1.5f)
        assertEquals(1f, expanded.right, 0.0001f)
        assertEquals(1f, expanded.bottom, 0.0001f)
    }
}