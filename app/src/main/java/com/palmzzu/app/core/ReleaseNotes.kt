package com.palmzzu.app.core

/**
 * Release 正文 → 更新弹窗里的**要点列表**。
 *
 * Release 正文是写给「看仓库的人」的：里面有 CHANGELOG 链接、单测数量、Room 迁移、
 * 覆盖率、`**加粗**` 语法。这些对普通用户是噪音 —— 弹窗里出现「单测 776 → 830」
 * 只会让人以为装错了东西。所以这里做一次纯文本清洗：
 *
 *  ① 丢掉「详细更新说明见 …」这类链接行；
 *  ② 丢掉测试 / 迁移 / 覆盖率这类工程口径的行；
 *  ③ 去掉 markdown 记号（`**`、反引号、`[文字](链接)` 只留文字）；
 *  ④ 每条压到一句能读完的长度，最多 [DEFAULT_MAX_ITEMS] 条。
 *
 * 纯字符串逻辑，有单测（`ReleaseNotesTest`）；不做 HTML 解析，宁可漏掉也不乱码。
 */
object ReleaseNotes {

    const val DEFAULT_MAX_ITEMS = 4

    /** 单条上限：再长就不是「要点」了。按中文字符算，约两行半。 */
    const val DEFAULT_MAX_CHARS = 56

    /** 这些行是工程口径，不进用户弹窗 */
    private val NOISE = listOf(
        "单测", "单元测试", "测试项", "测试数",
        "room 迁移", "迁移", "覆盖率", "coverage",
        "changelog", "详细更新说明", "更新说明见",
        "覆盖安装数据保留", "数据保留",
    )

    fun clean(
        raw: String?,
        maxItems: Int = DEFAULT_MAX_ITEMS,
        maxChars: Int = DEFAULT_MAX_CHARS,
    ): List<String> {
        if (raw.isNullOrBlank()) return emptyList()

        val out = LinkedHashSet<String>()
        raw.lineSequence().forEach { line ->
            if (out.size >= maxItems) return@forEach
            val stripped = stripMarkdown(line)
            if (stripped.isBlank()) return@forEach
            val lower = stripped.lowercase()
            if (NOISE.any { lower.contains(it) }) return@forEach
            val item = trimToSentence(stripped, maxChars)
            if (item.isNotBlank()) out += item
        }
        return out.take(maxItems)
    }

    /** 去掉标题井号、列表符号、加粗/斜体/行内代码，链接只留文字 */
    private fun stripMarkdown(line: String): String {
        var s = line.trim()
        s = s.replace(Regex("^#{1,6}\\s*"), "")
        s = s.replace(Regex("^[-*•·]\\s+"), "")
        s = s.replace(Regex("^\\d+[.、)]\\s*"), "")
        s = s.replace(Regex("\\[([^\\]]+)]\\([^)]*\\)"), "$1")
        s = s.replace("**", "").replace("__", "").replace("`", "")
        return s.replace(Regex("\\s{2,}"), " ").trim()
    }

    /**
     * 压到一句能读完的长度。
     *
     * 优先在句末标点处截断（读起来完整）；没有句末标点才硬截。
     * 始终加省略号，让用户知道原文更长。
     */
    private fun trimToSentence(text: String, maxChars: Int): String {
        if (text.length <= maxChars) return text
        val head = text.take(maxChars)
        val cut = head.indexOfLast { it in "。！？；;.!?" }
        if (cut >= maxChars / 3) {
            val body = head.take(cut + 1)
            // 正好停在句号上：这句已经完整，再加省略号反而像没说完
            return if (body.last() in "。！？") body
            else body.trimEnd('，', ',', '、', ' ', '：', ':', '；', ';') + "…"
        }
        return head.trimEnd('，', ',', '、', ' ', '：', ':', '；', ';') + "…"
    }
}
