package com.palmzzu.app.domain.xuexitong

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 坐标换算纯规则：WGS-84 / GCJ-02 → BD-09、境外原样、格式化与坐标校验。 */
class XuexitongCoordinatesTest {

    @Test
    fun `gcj02ToBd09 converts domestic high amap point to baidu`() {
        // 常见参考点：高德 GCJ-02 (116.404, 39.915) → 百度 BD-09 (116.410369, 39.921337)。
        val (lat, lon) = XuexitongCoordinates.gcj02ToBd09(39.915, 116.404)
        assertEquals(39.921337, lat, 1e-5)
        assertEquals(116.410369, lon, 1e-5)
    }

    @Test
    fun `wgs84ToGcj02 and wgs84ToBd09 match standard offsets`() {
        // 北京参考点 WGS-84 (39.90469, 116.40717)。
        val (gLat, gLon) = XuexitongCoordinates.wgs84ToGcj02(39.90469, 116.40717)
        assertEquals(39.906093, gLat, 1e-5)
        assertEquals(116.413412, gLon, 1e-5)

        val (bLat, bLon) = XuexitongCoordinates.wgs84ToBd09(39.90469, 116.40717)
        assertEquals(39.912358, bLat, 1e-5)
        assertEquals(116.419815, bLon, 1e-5)
        // 两段换算必须和一步到位一致。
        val (bLat2, bLon2) = XuexitongCoordinates.gcj02ToBd09(gLat, gLon)
        assertEquals(bLat, bLat2, 1e-12)
        assertEquals(bLon, bLon2, 1e-12)
    }

    @Test
    fun `bd09ToGcj02 is inverse of gcj02ToBd09 and matches known point`() {
        val (gLat, gLon) = XuexitongCoordinates.bd09ToGcj02(34.824478, 113.543230)
        assertEquals(34.818255, gLat, 1e-5)
        assertEquals(113.536781, gLon, 1e-5)

        val (bLat, bLon) = XuexitongCoordinates.gcj02ToBd09(gLat, gLon)
        assertEquals(34.824478, bLat, 1e-6)
        assertEquals(113.543230, bLon, 1e-6)
    }

    @Test
    fun `out of china coordinates stay unchanged`() {
        // 纽约附近：不在中国境内偏移范围，原样返回。
        val (gLat, gLon) = XuexitongCoordinates.wgs84ToGcj02(40.7128, -74.0060)
        assertEquals(40.7128, gLat, 0.0)
        assertEquals(-74.0060, gLon, 0.0)
        val (bLat, bLon) = XuexitongCoordinates.wgs84ToBd09(40.7128, -74.0060)
        assertEquals(40.7128, bLat, 0.0)
        assertEquals(-74.0060, bLon, 0.0)
        val (cLat, cLon) = XuexitongCoordinates.gcj02ToBd09(40.7128, -74.0060)
        assertEquals(40.7128, cLat, 0.0)
        assertEquals(-74.0060, cLon, 0.0)
        assertTrue(XuexitongCoordinates.isOutOfChina(40.7128, -74.0060))
        assertFalse(XuexitongCoordinates.isOutOfChina(39.90469, 116.40717))
    }

    @Test
    fun `format keeps six decimals with english dot`() {
        val (lat, lon) = XuexitongCoordinates.format(34.8171234, 113.5319876)
        assertEquals("34.817123", lat)
        assertEquals("113.531988", lon)
    }

    @Test
    fun `isValidCoordinate rejects blanks non numbers out of range and zero point`() {
        assertTrue(XuexitongSignRules.isValidCoordinate("34.817", "113.531"))
        assertTrue(XuexitongSignRules.isValidCoordinate("-33.9", "151.2"))
        assertFalse(XuexitongSignRules.isValidCoordinate("", "113.531"))
        assertFalse(XuexitongSignRules.isValidCoordinate("abc", "113.531"))
        assertFalse(XuexitongSignRules.isValidCoordinate("NaN", "113.531"))
        assertFalse(XuexitongSignRules.isValidCoordinate("91", "113.531"))
        assertFalse(XuexitongSignRules.isValidCoordinate("34.8", "181"))
        assertFalse(XuexitongSignRules.isValidCoordinate("0", "0"))
    }
}