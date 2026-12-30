package com.palmzzu.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseNotesHistoryTest {

    @Test
    fun `解析 GitHub Releases 列表时过滤草稿与预发布`() {
        val json = """
            [
              {"tag_name":"v1.2.17-beta","draft":false,"prerelease":true,"published_at":"2026-12-30T00:00:00Z","body":"- 内测"},
              {"tag_name":"v1.2.17-rc","draft":true,"prerelease":false,"published_at":"2026-12-30T00:00:00Z","body":"- 草稿"},
              {"tag_name":"v1.2.16","draft":false,"prerelease":false,"published_at":"2026-12-29T10:00:00Z","body":"**本次更新**\n- 修复了快递问题\n- 单测 10 -> 20"}
            ]
        """.trimIndent()
        val raw = ReleaseNotes.parseGithubRawReleases(json)
        assertEquals(1, raw.size)
        val top = ReleaseNotes.selectTopVersions(listOf(raw, ReleaseNotes.BUILT_IN_RAW), limit = 3)
        assertEquals(listOf("v1.2.16", "v1.2.15", "v1.2.14"), top.map { it.version })
        assertEquals("2026-12-29", top[0].publishedDate)
        assertEquals(listOf("修复了快递问题"), top[0].notes)
    }

    @Test
    fun `多来源去重以远端优先 内置兜底永远给出 3 版非空要点`() {
        val remote = listOf(
            RawReleaseNote("1.2.15", "2026-12-26", "- 远端新写的要点"),
            RawReleaseNote("v1.2.13", "2026-12-19", "- 远端 1.2.13 要点"),
        )
        val merged = ReleaseNotes.selectTopVersions(listOf(remote, ReleaseNotes.BUILT_IN_RAW), limit = 3)
        assertEquals(listOf("v1.2.15", "v1.2.14", "v1.2.13"), merged.map { it.version })
        assertEquals(listOf("远端新写的要点"), merged.first { it.version == "v1.2.15" }.notes)

        val offline = ReleaseNotes.builtInTopVersions(3)
        assertEquals(listOf("v1.2.15", "v1.2.14", "v1.2.13"), offline.map { it.version })
        offline.forEach {
            assertTrue(it.notes.isNotEmpty())
            assertFalse(it.notes.any { line -> line.contains("数据保留") || line.contains("changelog", true) })
        }
        assertTrue(ReleaseNotes.parseGithubRawReleases("not json").isEmpty())
    }
}
