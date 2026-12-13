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
        assertEquals("国内镜像", UpdateParsers.labelOf("https://cnb.cool/o/r/-/releases/download/v1/a.apk"))
        assertEquals("备用源", UpdateParsers.labelOf("https://example.com/a.apk"))
    }

    // ------------------------------------------------------------ 国内镜像清单

    @Test
    fun `镜像清单解析出版本与直链`() {
        val raw = """
            {
              "version": "1.1.19",
              "tag": "v1.1.19",
              "notes": "修了更新检查",
              "pageUrl": "https://github.com/Hutong1337/PalmZZU/releases/tag/v1.1.19",
              "apk": {"name": "PZU.apk", "sha256": "ABCDEF0123456789ABCDEF0123456789ABCDEF0123456789ABCDEF0123456789", "size": 7341700}
            }
        """.trimIndent()

        val release = UpdateParsers.parseCnbManifest(raw)!!
        assertEquals("1.1.19", release.version)
        assertEquals("v1.1.19", release.tag)
        assertEquals("修了更新检查", release.notes)
        assertEquals(7341700L, release.sizeBytes)
        // 哈希同样归一化：大写与 sha256: 前缀都要去掉
        assertEquals(
            "abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789",
            release.sha256,
        )
        assertEquals(1, release.downloads.size)
        assertEquals("国内镜像", release.downloads.first().label)
        // 直链按 tag + 固定附件名拼出，与镜像仓布局一致
        assertEquals(
            "${UpdateEndpoints.CNB_SITE}/${UpdateEndpoints.CNB_REPO_SLUG}/-/releases/download/v1.1.19/PZU.apk",
            release.downloads.first().url,
        )
    }

    @Test
    fun `镜像仓与附件名是固定约定`() {
        // 这两条是外部约定，改动会直接让镜像地址 404，必须钉死
        assertEquals("Hutong1337/PZU-mirror", UpdateEndpoints.CNB_REPO_SLUG)
        assertEquals("PZU.apk", UpdateEndpoints.CNB_APK_NAME)
        assertTrue(UpdateEndpoints.CNB_ENABLED)
    }

    @Test
    fun `镜像清单缺version视为无效_缺apk仍给出跳转`() {
        // version 是唯一必需字段：没有版本无从比较「新旧」
        assertNull(UpdateParsers.parseCnbManifest("""{"tag":"v1.1.19"}"""))
        assertNull(UpdateParsers.parseCnbManifest("not json"))

        val noApk = UpdateParsers.parseCnbManifest("""{"version":"1.1.18"}""")!!
        assertEquals("1.1.18", noApk.version)
        // tag 缺省按 v+版本 生成
        assertEquals("v1.1.18", noApk.tag)
        assertTrue(noApk.downloads.isEmpty())
        assertEquals(UpdateEndpoints.RELEASES_PAGE, noApk.fallbackPageUrl)
    }

    @Test
    fun `镜像清单可直接给绝对地址_便于换域名不发版`() {
        val release = UpdateParsers.parseCnbManifest(
            """{"version":"1.2.0","apk":{"name":"x.apk","url":"https://cdn.example.com/x.apk"}}""",
        )!!
        assertEquals("https://cdn.example.com/x.apk", release.downloads.first().url)
    }

    @Test
    fun `镜像地址在文件名含空格时转义`() {
        // 期望值按真实 slug 拼，避免把镜像仓名写死在断言里
        assertEquals(
            "${UpdateEndpoints.CNB_SITE}/${UpdateEndpoints.CNB_REPO_SLUG}/-/releases/download/v1/a%20b.apk",
            UpdateEndpoints.cnbApkUrl("v1", "a b.apk"),
        )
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
