package com.palmzzu.app.ui.homework

/**
 * 原生公式渲染（JLaTeXMath PoC）使用的轻量文档模型与解析器。
 *
 * 解析规则与 `assets/math/render.js` 的 KaTeX 版本保持一致：先保护 `$…$` / `$$…$$` /
 * `\(…\)` / `\[…\]` 公式，再按轻量 Markdown（标题、无序/有序列表、加粗、段落换行）切块。
 * 纯 Kotlin，便于在 JVM 单测里直接验证，不依赖 Android/Compose。
 */
internal sealed interface NativeMathBlock {
    data class Heading(val level: Int, val inlines: List<NativeMathInline>) : NativeMathBlock
    data class Paragraph(val lines: List<List<NativeMathInline>>) : NativeMathBlock
    data class BulletList(val items: List<List<NativeMathInline>>) : NativeMathBlock
    data class NumberedList(val start: Int, val items: List<List<NativeMathInline>>) : NativeMathBlock
    data class DisplayFormula(val tex: String) : NativeMathBlock
}

internal sealed interface NativeMathInline {
    data class PlainText(val value: String, val bold: Boolean = false) : NativeMathInline
    data class Formula(val tex: String, val display: Boolean = false) : NativeMathInline
}

internal object NativeMathParser {

    private const val PH_INLINE_START = '\uE000'
    private const val PH_INLINE_END = '\uE001'
    private const val PH_DISPLAY_START = '\uE002'
    private const val PH_DISPLAY_END = '\uE003'

    private val FORMULA_RE = Regex(
        """\$\$([\s\S]+?)\$\$|\$([^$\n]+?)\$|\\\[([\s\S]+?)\\\]|\\\(([\s\S]+?)\\\)""",
    )
    private val INLINE_PLACEHOLDER_RE = Regex(
        "$PH_INLINE_START(\\d+)$PH_INLINE_END|$PH_DISPLAY_START(\\d+)$PH_DISPLAY_END",
    )
    private val DISPLAY_ONLY_RE = Regex("""^\s*$PH_DISPLAY_START(\d+)$PH_DISPLAY_END\s*$""")
    private val HEADING_RE = Regex("""^\s{0,3}#{1,6}\s+(.*)$""")
    private val UL_RE = Regex("""^\s*[-*+]\s+(.*)$""")
    private val OL_RE = Regex("""^\s*(\d+)[.)]\s+(.*)$""")
    private val BOLD_RE = Regex("""\*\*([\s\S]+?)\*\*""")
    private val CJK_RE = Regex("[\u3400-\u4DBF\u4E00-\u9FFF\uF900-\uFAFF]")

    private data class FormulaDef(val tex: String, val display: Boolean)
    private data class Protected(val text: String, val formulas: List<FormulaDef>)

    fun parse(raw: String): List<NativeMathBlock> {
        if (raw.isBlank()) return emptyList()
        val protectedDoc = protect(raw.replace("\r\n", "\n"))
        val lines = protectedDoc.text.split('\n')
        val blocks = mutableListOf<NativeMathBlock>()
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            if (line.isBlank()) {
                i++
                continue
            }

            val displayIndex = displayIndexForLine(line)
            if (displayIndex >= 0) {
                protectedDoc.formulas.getOrNull(displayIndex)?.let {
                    blocks += NativeMathBlock.DisplayFormula(it.tex)
                }
                i++
                continue
            }

            val heading = HEADING_RE.matchEntire(line)
            if (heading != null) {
                val level = line.trimStart().takeWhile { it == '#' }.length.coerceIn(1, 6)
                blocks += NativeMathBlock.Heading(level, parseInline(heading.groupValues[1], protectedDoc.formulas))
                i++
                continue
            }

            if (UL_RE.matchEntire(line) != null) {
                val items = mutableListOf<List<NativeMathInline>>()
                while (i < lines.size) {
                    val match = UL_RE.matchEntire(lines[i]) ?: break
                    items += parseInline(match.groupValues[1], protectedDoc.formulas)
                    i++
                }
                blocks += NativeMathBlock.BulletList(items)
                continue
            }

            val olMatch = OL_RE.matchEntire(line)
            if (olMatch != null) {
                val start = olMatch.groupValues[1].toIntOrNull() ?: 1
                val items = mutableListOf<List<NativeMathInline>>()
                while (i < lines.size) {
                    val match = OL_RE.matchEntire(lines[i]) ?: break
                    items += parseInline(match.groupValues[2], protectedDoc.formulas)
                    i++
                }
                blocks += NativeMathBlock.NumberedList(start, items)
                continue
            }

            val paragraphLines = mutableListOf<List<NativeMathInline>>()
            while (i < lines.size && !isBlockBoundary(lines[i])) {
                paragraphLines += parseInline(lines[i], protectedDoc.formulas)
                i++
            }
            if (paragraphLines.isNotEmpty()) {
                blocks += NativeMathBlock.Paragraph(paragraphLines)
            } else {
                // 理论上不会走到这里；兜底防止异常输入导致死循环。
                i++
            }
        }
        return blocks
    }

    /** JLatexMath-Android 0.2.0 自带字体没有 CJK 字形；含中文的公式回退给 WebView+KaTeX。 */
    fun hasCjkFormula(raw: String): Boolean = hasCjkFormula(parse(raw))

    fun hasCjkFormula(blocks: List<NativeMathBlock>): Boolean {
        fun inlinesContainCjk(inlines: List<NativeMathInline>): Boolean =
            inlines.any { inline ->
                inline is NativeMathInline.Formula && CJK_RE.containsMatchIn(inline.tex)
            }

        return blocks.any { block ->
            when (block) {
                is NativeMathBlock.DisplayFormula -> CJK_RE.containsMatchIn(block.tex)
                is NativeMathBlock.Heading -> inlinesContainCjk(block.inlines)
                is NativeMathBlock.Paragraph -> block.lines.any(::inlinesContainCjk)
                is NativeMathBlock.BulletList -> block.items.any(::inlinesContainCjk)
                is NativeMathBlock.NumberedList -> block.items.any(::inlinesContainCjk)
            }
        }
    }

    private fun protect(raw: String): Protected {
        val formulas = mutableListOf<FormulaDef>()
        val out = StringBuilder(raw.length + 16)
        var last = 0
        for (match in FORMULA_RE.findAll(raw)) {
            if (match.range.first > last) out.append(raw, last, match.range.first)
            val displayTex = match.groups[1]?.value ?: match.groups[3]?.value
            val inlineTex = match.groups[2]?.value ?: match.groups[4]?.value
            val tex = displayTex ?: inlineTex ?: ""
            val display = displayTex != null
            val index = formulas.size
            formulas += FormulaDef(tex, display)
            if (display) {
                out.append("\n\n")
                    .append(PH_DISPLAY_START)
                    .append(index)
                    .append(PH_DISPLAY_END)
                    .append("\n\n")
            } else {
                out.append(PH_INLINE_START).append(index).append(PH_INLINE_END)
            }
            last = match.range.last + 1
        }
        if (last < raw.length) out.append(raw, last, raw.length)
        return Protected(out.toString(), formulas)
    }

    private fun displayIndexForLine(line: String): Int =
        DISPLAY_ONLY_RE.matchEntire(line)?.groupValues?.get(1)?.toIntOrNull() ?: -1

    private fun isBlockBoundary(line: String): Boolean =
        line.isBlank() ||
            displayIndexForLine(line) >= 0 ||
            HEADING_RE.matchEntire(line) != null ||
            UL_RE.matchEntire(line) != null ||
            OL_RE.matchEntire(line) != null

    private fun parseInline(text: String, formulas: List<FormulaDef>): List<NativeMathInline> {
        val out = mutableListOf<NativeMathInline>()
        var last = 0
        for (match in BOLD_RE.findAll(text)) {
            if (match.range.first > last) {
                appendTextWithFormulas(out, text.substring(last, match.range.first), false, formulas)
            }
            appendTextWithFormulas(out, match.groupValues[1], true, formulas)
            last = match.range.last + 1
        }
        if (last < text.length) {
            appendTextWithFormulas(out, text.substring(last), false, formulas)
        }
        return out
    }

    private fun appendTextWithFormulas(
        out: MutableList<NativeMathInline>,
        text: String,
        bold: Boolean,
        formulas: List<FormulaDef>,
    ) {
        var last = 0
        for (match in INLINE_PLACEHOLDER_RE.findAll(text)) {
            if (match.range.first > last) {
                appendMergedText(out, text.substring(last, match.range.first), bold)
            }
            val inlineIndex = match.groupValues[1].toIntOrNull()
            val displayIndex = match.groupValues[2].toIntOrNull()
            val formula = when {
                inlineIndex != null -> formulas.getOrNull(inlineIndex)
                displayIndex != null -> formulas.getOrNull(displayIndex)
                else -> null
            }
            if (formula != null) {
                out += NativeMathInline.Formula(formula.tex, formula.display)
            } else {
                appendMergedText(out, match.value, bold)
            }
            last = match.range.last + 1
        }
        if (last < text.length) {
            appendMergedText(out, text.substring(last), bold)
        }
    }

    private fun appendMergedText(out: MutableList<NativeMathInline>, value: String, bold: Boolean) {
        if (value.isEmpty()) return
        val last = out.lastOrNull()
        if (last is NativeMathInline.PlainText && last.bold == bold) {
            out[out.lastIndex] = last.copy(value = last.value + value)
        } else {
            out += NativeMathInline.PlainText(value, bold)
        }
    }
}