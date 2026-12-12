package com.palmzzu.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Release 正文清洗：弹窗里只留用户能感知的要点 */
class ReleaseNotesTest {

    /** 与真实 release 正文同构：CHANGELOG 链接 + 加粗要点 + 工程口径尾行 */
    private val body = """
        详细更新说明见 [CHANGELOG.md](https://github.com/Hutong1337/PalmZZU/blob/main/CHANGELOG.md)。

        - **作业系统**：底栏正中新增入口，内嵌雨课堂与学习通两个网页，网页要上传作业图片时直接调起相机或相册，拍完的照片可另存到系统相册。
        - **返回手势**：一次手势只退一层。
        - 单测 776 → 830，无 Room 迁移，覆盖安装数据保留。
    """.trimIndent()

    @Test
    fun `去掉链接行与工程口径 只留功能要点`() {
        val items = ReleaseNotes.clean(body)
        assertEquals(2, items.size)
        assertTrue(items[0].startsWith("作业系统："))
        assertTrue(items[1].startsWith("返回手势："))
        items.forEach {
            assertFalse("不该出现 markdown 记号：$it", it.contains("**"))
            assertFalse("不该出现工程口径：$it", it.contains("单测"))
            assertFalse("不该出现 CHANGELOG：$it", it.contains("CHANGELOG"))
            assertFalse("不该出现迁移说明：$it", it.contains("迁移"))
        }
    }

    @Test
    fun `过长的条目会被压缩并带省略号`() {
        val long = "- **判题更可靠**：" + "提示词改为先独立求解再逐行比对".repeat(6)
        val items = ReleaseNotes.clean(long, maxChars = 40)
        assertEquals(1, items.size)
        assertTrue(items[0].endsWith("…"))
        assertTrue("长度应受控，实际 ${items[0].length}", items[0].length <= 41)
    }

    @Test
    fun `最多保留 5 条`() {
        val many = (1..9).joinToString("\n") { "- 第 $it 项更新" }
        assertEquals(ReleaseNotes.DEFAULT_MAX_ITEMS, ReleaseNotes.clean(many).size)
    }

    @Test
    fun `空正文不会炸`() {
        assertTrue(ReleaseNotes.clean(null).isEmpty())
        assertTrue(ReleaseNotes.clean("").isEmpty())
        assertTrue(ReleaseNotes.clean("   \n\n  ").isEmpty())
    }

    @Test
    fun `链接与井号被剥掉 文字保留`() {
        val items = ReleaseNotes.clean("### 本次更新\n- 详见 [发布说明](https://example.com/x)")
        assertEquals(listOf("本次更新", "详见 发布说明"), items)
    }
}
