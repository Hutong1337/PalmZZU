package com.palmzzu.app.ui.homework

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CheckIconTest {

    @Test
    fun lightVariantThreshold() {
        assertFalse(checkIconUsesLight(0f))
        assertFalse(checkIconUsesLight(0.45f))
        assertTrue(checkIconUsesLight(0.451f))
        assertTrue(checkIconUsesLight(1f))
    }

    @Test
    fun simpleVariantThreshold() {
        assertTrue(checkIconUsesSimple(24.2f))
        assertTrue(checkIconUsesSimple(27.99f))
        assertFalse(checkIconUsesSimple(28f))
        assertFalse(checkIconUsesSimple(30.8f))
        assertFalse(checkIconUsesSimple(48.4f))
    }

    @Test
    fun allVariantsHaveBaselineLayerCounts() {
        val expected = mapOf(
            "light-detail-normal" to 30,
            "light-detail-hover" to 35,
            "light-simple-normal" to 17,
            "light-simple-hover" to 22,
            "dark-detail-normal" to 30,
            "dark-detail-hover" to 35,
            "dark-simple-normal" to 17,
            "dark-simple-hover" to 22,
        )
        assertEquals(8, CheckIconData.variants.size)
        expected.forEach { (key, count) ->
            val layers = CheckIconData.variants[key]
            assertTrue("缺少变体 $key", layers != null)
            assertEquals("变体 $key 层数不符", count, layers!!.size)
        }
    }

    @Test
    fun everyVariantHasGradientBrushesAndValidLayers() {
        CheckIconData.variants.forEach { (key, layers) ->
            assertTrue("$key 缺少 LINEAR 渐变", layers.any { it.brush.type == BrushType.LINEAR })
            assertTrue("$key 缺少 RADIAL 渐变", layers.any { it.brush.type == BrushType.RADIAL })
            layers.forEachIndexed { index, layer ->
                if (layer.brush.type != BrushType.SOLID) {
                    assertTrue("$key#$index stops 为空", layer.brush.stops.isNotEmpty())
                    val offsets = layer.brush.stops.map { it.first }
                    assertTrue("$key#$index stop offset 越界", offsets.all { it in 0f..1f })
                    assertTrue(
                        "$key#$index stop offset 非递增: $offsets",
                        offsets.zipWithNext().all { (a, b) -> b >= a },
                    )
                }
                if (layer.kind == LayerKind.PATH) {
                    assertTrue("$key#$index PATH d 为空", layer.d.isNotBlank())
                }
                if (layer.paint == PaintKind.STROKE) {
                    assertTrue("$key#$index STROKE width 必须大于 0", layer.strokeWidth > 0f)
                }
            }
        }
    }
}