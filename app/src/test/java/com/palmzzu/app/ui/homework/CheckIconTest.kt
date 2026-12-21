package com.palmzzu.app.ui.homework

import com.palmzzu.app.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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
    fun resourceMatchesBackgroundLuminance() {
        assertEquals(R.drawable.check_icon_light, checkIconResource(light = true))
        assertEquals(R.drawable.check_icon_dark, checkIconResource(light = false))
        assertNotEquals(R.drawable.check_icon_light, R.drawable.check_icon_dark)
    }
}