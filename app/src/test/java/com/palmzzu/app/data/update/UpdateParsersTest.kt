package com.palmzzu.app.data.update

import com.palmzzu.app.core.UpdateEndpoints
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * GitHub Release 解析的回归。
 *
 * 这段逻辑决定「用户能不能看到新版」与「下载地址从哪来」，而且全部可以纯 JVM 验证，
 * 所以钉得细一点：字段缺失、脏数据都要按约定降级，而不是抛异常。
 */
class UpdateParsersTest {

    @Test
    fun `解析出版本说明与资产`() {
        val raw = """
            {
              "tag_name": "v1.1.12",
              "body": "修了骑行导航",
              "html_url": "https://github.com/o/r/releases/tag/v1.1.12",
              "assets": [
                {"name": "notes.txt", "browser_download_url": "https://github.com/o/r/notes.txt"},
                {"name": "PalmZZU-1.1.12.apk",
                 "browser_download_url": "https://github.com/o/r/releases/download/v1.1.12/PalmZZU-1.1.12.apk",
                 "size": 7341700,
                 "digest": "sha256:ABCDEF0123456789ABCDEF0123456789ABCDEF0123456789ABCDEF0123456789"}
              ]
            }
        """.trimIndent()

        val release = UpdateParsers.parseGithubRelease(raw)!!
        assertEquals("1.1.12", release.version)
        assertEquals("修了骑行导航", release.notes)
        assertEquals("https://github.com/o/r/releases/tag/v1.1.12", release.pageUrl)
        assertEquals(1, release.downloads.size)
        assertEquals("GitHub", release.downloads.first().label)
        assertEquals(7341700L, release.sizeBytes)
        // digest 的 "sha256:" 前缀与大写都要归一化
        assertEquals(
            "abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789",
            release.sha256,
        )
    }

    @Test
    fun `没有apk资产时仍返回版本_但下载地址为空`() {
        val release = UpdateParsers.parseGithubRelease(
            """{"tag_name":"v1.2.0","body":"","assets":[]}""",
        )!!
        assertEquals("1.2.0", release.version)
        assertTrue(release.downloads.isEmpty())
        assertNull(release.downloadUrl)
        // 兜底跳转仍然可用：这是「唯一发版平台」的固定入口
        assertEquals(UpdateEndpoints.RELEASES_PAGE, release.fallbackPageUrl)
    }

    @Test
    fun `没有html_url时兜底跳Release列表`() {
        val release = UpdateParsers.parseGithubRelease("""{"tag_name":"v1.0.1"}""")!!
        assertTrue(release.pageUrl.isEmpty())
        assertEquals(UpdateEndpoints.RELEASES_PAGE, release.fallbackPageUrl)
    }

    @Test
    fun `多个apk资产按返回顺序保留`() {
        val release = UpdateParsers.parseGithubRelease(
            """{"tag_name":"v1.0.0","assets":[
                 {"name":"a.apk","browser_download_url":"https://github.com/o/r/a.apk"},
                 {"name":"b.apk","browser_download_url":"https://github.com/o/r/b.apk"}]}""",
        )!!
        assertEquals(2, release.downloads.size)
        assertEquals("https://github.com/o/r/a.apk", release.downloadUrl)
    }

    @Test
    fun `标签分类只在已知域名上给出明确名字`() {
        assertEquals("GitHub", UpdateParsers.labelOf("https://github.com/o/r/a.apk"))
        assertEquals("GitHub 加速", UpdateParsers.labelOf("https://objects.githubusercontent.com/x"))
        assertEquals("备用源", UpdateParsers.labelOf("https://example.com/a.apk"))
    }

    @Test
    fun `脏数据一律返回null而不是抛异常`() {
        assertNull(UpdateParsers.parseGithubRelease("not json"))
        assertNull(UpdateParsers.parseGithubRelease("""{"assets":[]}"""))
        assertNull(UpdateParsers.parseGithubRelease("[]"))
        assertNull(UpdateParsers.parseGithubRelease("\u0000"))
        // tag 只有空白也算无效
        assertNull(UpdateParsers.parseGithubRelease("""{"tag_name":"   "}"""))
    }
}
