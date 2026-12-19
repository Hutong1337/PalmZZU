package com.palmzzu.app.data.update

import com.palmzzu.app.core.UpdateEndpoints
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 更新渠道选择与回退顺序的纯逻辑回归。
 *
 * 约定：所有用户默认优先 CNB 镜像；CNB 清单没有可用安装包或探测失败时回退 GitHub，
 * 且无论版本信息来自哪一侧，下载列表都必须是「CNB 在前、GitHub 在后」。
 */
class UpdateClientTest {

    private val githubApk =
        "https://github.com/${UpdateEndpoints.OWNER_REPO}/releases/download/v1.2.12/PalmZZU-1.2.12.apk"

    private fun githubRelease() = UpdateParsers.parseGithubRelease(
        """
        {
          "tag_name": "v1.2.12",
          "body": "更新说明",
          "html_url": "https://github.com/${UpdateEndpoints.OWNER_REPO}/releases/tag/v1.2.12",
          "assets": [{
            "name": "PalmZZU-1.2.12.apk",
            "browser_download_url": "$githubApk",
            "size": 9127757,
            "digest": "sha256:8C6AC8B49E872727FE35D78BC0BEEEC34527036A4EF8262D07CFD6E32EFFE723"
          }]
        }
        """.trimIndent(),
    )!!

    private fun cnbRelease() = UpdateParsers.parseCnbManifest(
        """
        {
          "version": "1.2.12",
          "tag": "v1.2.12",
          "notes": "更新说明",
          "pageUrl": "https://cnb.cool/${UpdateEndpoints.CNB_REPO_SLUG}",
          "apk": {
            "name": "PZU.apk",
            "sha256": "8C6AC8B49E872727FE35D78BC0BEEEC34527036A4EF8262D07CFD6E32EFFE723",
            "size": 9127757
          }
        }
        """.trimIndent(),
    )!!

    @Test
    fun `GitHub回退结果前置CNB镜像源`() {
        val merged = githubRelease().withCnbMirror()
        assertEquals(2, merged.downloads.size)
        assertEquals("国内镜像", merged.downloads[0].label)
        assertEquals(
            UpdateEndpoints.cnbApkUrl("v1.2.12", UpdateEndpoints.CNB_APK_NAME),
            merged.downloads[0].url,
        )
        assertEquals("GitHub", merged.downloads[1].label)
        assertEquals(githubApk, merged.downloads[1].url)
    }

    @Test
    fun `CNB清单结果追加GitHub回退源`() {
        val merged = cnbRelease().withGithubFallback()
        assertEquals(2, merged.downloads.size)
        assertEquals("国内镜像", merged.downloads[0].label)
        assertEquals("GitHub", merged.downloads[1].label)
        assertEquals(githubApk, merged.downloads[1].url)
        // 清单的 pageUrl 指向镜像站时，浏览器兜底改指 GitHub Release 页
        assertEquals(
            "https://github.com/${UpdateEndpoints.OWNER_REPO}/releases/tag/v1.2.12",
            merged.fallbackPageUrl,
        )
    }

    @Test
    fun `GitHub资产缺失时仍保留CNB镜像下载源`() {
        val release = UpdateParsers.parseGithubRelease("""{"tag_name":"v1.2.13"}""")!!
        val merged = release.withCnbMirror()
        assertEquals(1, merged.downloads.size)
        assertEquals("国内镜像", merged.downloads.first().label)
        assertEquals(
            UpdateEndpoints.cnbApkUrl("v1.2.13", UpdateEndpoints.CNB_APK_NAME),
            merged.downloads.first().url,
        )
    }

    @Test
    fun `重复追加回退源不会产生重复项`() {
        val fromCnb = cnbRelease().withGithubFallback().withGithubFallback()
        assertEquals(2, fromCnb.downloads.size)
        val fromGithub = githubRelease().withCnbMirror().withCnbMirror()
        assertEquals(2, fromGithub.downloads.size)
    }

    @Test
    fun `GitHub资产直链遵循发布脚本命名约定`() {
        assertTrue(githubApk.endsWith("/releases/download/v1.2.12/PalmZZU-1.2.12.apk"))
        assertEquals(githubApk, UpdateEndpoints.githubApkUrl("v1.2.12", "1.2.12"))
    }

    @Test
    fun `CNB清单可用时不请求GitHub`() {
        var githubCalled = false
        val result = UpdateClient.resolveLatest(
            fetchCnb = { cnbRelease() },
            fetchGithub = {
                githubCalled = true
                githubRelease()
            },
        )!!
        assertFalse(githubCalled)
        assertEquals("1.2.12", result.version)
        assertEquals(listOf("国内镜像", "GitHub"), result.downloads.map { it.label })
        assertEquals(githubApk, result.downloads.last().url)
    }

    @Test
    fun `CNB请求异常时自动回退GitHub`() {
        val result = UpdateClient.resolveLatest(
            fetchCnb = { error("CNB timeout") },
            fetchGithub = { githubRelease() },
        )!!
        assertEquals(listOf("国内镜像", "GitHub"), result.downloads.map { it.label })
        assertEquals(githubApk, result.downloads.last().url)
    }

    @Test
    fun `CNB清单缺APK时回退GitHub详情`() {
        var githubCalled = false
        val result = UpdateClient.resolveLatest(
            fetchCnb = { UpdateParsers.parseCnbManifest("""{"version":"1.2.12"}""") },
            fetchGithub = {
                githubCalled = true
                githubRelease()
            },
        )!!
        assertTrue(githubCalled)
        assertEquals(listOf("国内镜像", "GitHub"), result.downloads.map { it.label })
        assertEquals(githubApk, result.downloads.last().url)
    }

    @Test
    fun `两侧都失败时返回空`() {
        assertNull(
            UpdateClient.resolveLatest(
                fetchCnb = { null },
                fetchGithub = { error("GitHub 403") },
            ),
        )
    }
}