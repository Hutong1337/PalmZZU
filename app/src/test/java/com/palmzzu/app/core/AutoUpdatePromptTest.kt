package com.palmzzu.app.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 启动时「要不要自动弹更新提示」的判定（[AppVersion.shouldAutoPrompt]）。
 *
 * 这几条就是产品口径，改动前先看这里：
 *  · 开关关掉不弹；本次运行弹过就不弹（避免转屏/返回重进重复弹）；
 *  · 只有更**新**才弹，同版本/更旧都不弹；
 *  · 「不再提醒」只屏蔽那一个版本，之后发布更高版本要恢复提示。
 */
class AutoUpdatePromptTest {

    @Test
    fun `远端更新且没忽略过 要弹`() {
        assertTrue(
            AppVersion.shouldAutoPrompt(
                current = "1.1.13",
                latest = "1.1.14",
                muted = null,
                autoCheckEnabled = true,
                alreadyPrompted = false,
            ),
        )
    }

    @Test
    fun `已是最新 不弹`() {
        assertFalse(
            AppVersion.shouldAutoPrompt(
                current = "1.1.13",
                latest = "1.1.13",
                muted = null,
                autoCheckEnabled = true,
                alreadyPrompted = false,
            ),
        )
        // 远端比本机还旧（用户装了测试包）也不该提示"升级"
        assertFalse(
            AppVersion.shouldAutoPrompt("1.1.14", "1.1.13", null, true, false),
        )
    }

    @Test
    fun `用户关掉自动检测 不弹`() {
        assertFalse(
            AppVersion.shouldAutoPrompt("1.1.13", "1.1.14", null, autoCheckEnabled = false, alreadyPrompted = false),
        )
    }

    @Test
    fun `本次运行已经弹过 不再弹`() {
        assertFalse(
            AppVersion.shouldAutoPrompt("1.1.13", "1.1.14", null, autoCheckEnabled = true, alreadyPrompted = true),
        )
    }

    @Test
    fun `忽略过的那个版本不弹 但更高版本恢复提示`() {
        assertFalse(
            AppVersion.shouldAutoPrompt("1.1.13", "1.1.13", muted = "1.1.13", autoCheckEnabled = true, alreadyPrompted = false),
        )
        assertFalse(
            AppVersion.shouldAutoPrompt("1.1.13", "1.1.14", muted = "1.1.14", autoCheckEnabled = true, alreadyPrompted = false),
        )
        // 忽略 1.1.13 后 1.1.14 发布 → 必须重新提示
        assertTrue(
            AppVersion.shouldAutoPrompt("1.1.13", "1.1.14", muted = "1.1.13", autoCheckEnabled = true, alreadyPrompted = false),
        )
    }

    @Test
    fun `远端还没查到（null）不弹`() {
        assertFalse(
            AppVersion.shouldAutoPrompt("1.1.13", null, null, autoCheckEnabled = true, alreadyPrompted = false),
        )
    }

    @Test
    fun `预发布版装了正式版 要提示`() {
        // 0.33.0-rc1 < 0.33.0：装 rc 的用户在正式版发布后应该收到提示
        assertTrue(
            AppVersion.shouldAutoPrompt("0.33.0-rc1", "0.33.0", null, autoCheckEnabled = true, alreadyPrompted = false),
        )
    }
}
