package com.palmzzu.app.data.prefs

import com.palmzzu.app.domain.AppTheme
import com.palmzzu.app.domain.effectiveTheme
import org.junit.Assert.assertEquals
import org.junit.Test

/** 三主题迁移与生效规则（§11.2 / §11.6）。 */
class AppThemeTest {

    @Test
    fun `新键有效时原值优先于旧键`() {
        assertEquals(AppTheme.DUI_1_0, resolveStoredTheme("DUI_1_0", "LAMP"))
        assertEquals(AppTheme.AUI_1_0, resolveStoredTheme("AUI_1_0", "LAMP"))
        assertEquals(AppTheme.AUI_2_0, resolveStoredTheme("AUI_2_0", "DEFAULT"))
    }

    @Test
    fun `没有新键时旧默认与未设置迁移到 AUI 1`() {
        assertEquals(AppTheme.AUI_1_0, resolveStoredTheme(null, "DEFAULT"))
        assertEquals(AppTheme.AUI_1_0, resolveStoredTheme(null, null))
        assertEquals(AppTheme.AUI_1_0, resolveStoredTheme(null, ""))
    }

    @Test
    fun `没有新键时旧掌灯迁移到 AUI 2`() {
        assertEquals(AppTheme.AUI_2_0, resolveStoredTheme(null, "LAMP"))
    }

    @Test
    fun `非法新键回退到旧键规则或 AUI 1`() {
        assertEquals(AppTheme.AUI_1_0, resolveStoredTheme("nonsense", null))
        assertEquals(AppTheme.AUI_1_0, resolveStoredTheme("nonsense", "DEFAULT"))
        assertEquals(AppTheme.AUI_2_0, resolveStoredTheme("nonsense", "LAMP"))
    }

    @Test
    fun `旧键值也能被 fromKey 识别`() {
        assertEquals(AppTheme.AUI_1_0, AppTheme.fromKey("DEFAULT"))
        assertEquals(AppTheme.AUI_2_0, AppTheme.fromKey("LAMP"))
        assertEquals(AppTheme.DUI_1_0, AppTheme.fromKey("DUI_1_0"))
        assertEquals(null, AppTheme.fromKey("other"))
    }

    @Test
    fun `DUI 与 AUI 1 始终可用而 AUI 2 仅赞助者生效`() {
        assertEquals(AppTheme.DUI_1_0, effectiveTheme(AppTheme.DUI_1_0, sponsorActive = false))
        assertEquals(AppTheme.AUI_1_0, effectiveTheme(AppTheme.AUI_1_0, sponsorActive = false))
        assertEquals(AppTheme.AUI_2_0, effectiveTheme(AppTheme.AUI_2_0, sponsorActive = true))
        assertEquals(AppTheme.AUI_1_0, effectiveTheme(AppTheme.AUI_2_0, sponsorActive = false))
    }

    @Test
    fun `默认偏好使用 AUI 1`() {
        assertEquals(AppTheme.AUI_1_0, com.palmzzu.app.domain.UiPrefs().appTheme)
    }

    @Test
    fun `枚举存储键往返稳定`() {
        AppTheme.entries.forEach { theme ->
            assertEquals(theme, AppTheme.fromKey(theme.storageKey))
        }
    }
}