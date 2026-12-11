package com.palmzzu.app.domain.homework

/**
 * 把 LaTeX 片段转成手机上一眼能读的文字。
 *
 * 为什么要它：识别结果原来直接把 `$\int \frac{f(x)}{\sqrt{1-x^2}} \, dx$`
 * 原样贴在卡片里 —— 用户看到的是源码，不是数学。模型偶尔仍会回 LaTeX，
 * 历史数据里也都是 LaTeX，所以这里做一层兜底转换；提示词另外要求直接给可读文本。
 *
 * 只覆盖作业题里常见的写法（分式、根号、上下标、希腊字母、积分号），
 * 不追求完整 LaTeX 解析 —— 转不了的部分原样保留，至少不会把题面弄丢。
 */
object MathText {

    private val COMMANDS = mapOf(
        "int" to "∫", "iint" to "∬", "oint" to "∮",
        "sum" to "∑", "prod" to "∏", "infty" to "∞", "partial" to "∂", "nabla" to "∇",
        "pm" to "±", "mp" to "∓", "times" to "×", "div" to "÷", "cdot" to "·", "ast" to "∗",
        "le" to "≤", "leq" to "≤", "ge" to "≥", "geq" to "≥", "ne" to "≠", "neq" to "≠",
        "approx" to "≈", "equiv" to "≡", "sim" to "∼", "propto" to "∝",
        "to" to "→", "rightarrow" to "→", "leftarrow" to "←", "Rightarrow" to "⇒",
        "Leftrightarrow" to "⇔", "longrightarrow" to "⟶",
        "in" to "∈", "notin" to "∉", "subset" to "⊂", "supset" to "⊃", "cup" to "∪", "cap" to "∩",
        "forall" to "∀", "exists" to "∃", "emptyset" to "∅", "therefore" to "∴", "because" to "∵",
        "alpha" to "α", "beta" to "β", "gamma" to "γ", "delta" to "δ", "epsilon" to "ε",
        "varepsilon" to "ε", "zeta" to "ζ", "eta" to "η", "theta" to "θ", "lambda" to "λ",
        "mu" to "μ", "nu" to "ν", "xi" to "ξ", "pi" to "π", "rho" to "ρ", "sigma" to "σ",
        "tau" to "τ", "phi" to "φ", "varphi" to "φ", "chi" to "χ", "psi" to "ψ", "omega" to "ω",
        "Delta" to "Δ", "Sigma" to "Σ", "Omega" to "Ω", "Gamma" to "Γ", "Theta" to "Θ",
        "arcsin" to "arcsin", "arccos" to "arccos", "arctan" to "arctan",
        "sin" to "sin", "cos" to "cos", "tan" to "tan", "cot" to "cot", "sec" to "sec", "csc" to "csc",
        "ln" to "ln", "log" to "log", "lg" to "lg", "exp" to "exp", "lim" to "lim",
        "max" to "max", "min" to "min", "sup" to "sup", "inf" to "inf",
        "left" to "", "right" to "", "displaystyle" to "", "limits" to "", "nolimits" to "",
        "quad" to " ", "qquad" to "  ", "hspace" to "", "text" to "", "mathrm" to "", "mathbf" to "",
    )

    /** 直接占位的间距命令，连参数一起丢掉。 */
    private val SPACING = setOf("\\,", "\\;", "\\!", "\\:", "\\ ", "\\\\")

    private val SUPERSCRIPTS = mapOf(
        '0' to '⁰', '1' to '¹', '2' to '²', '3' to '³', '4' to '⁴',
        '5' to '⁵', '6' to '⁶', '7' to '⁷', '8' to '⁸', '9' to '⁹',
        '+' to '⁺', '-' to '⁻', 'n' to 'ⁿ', 'i' to 'ⁱ',
    )

    private val SUBSCRIPTS = mapOf(
        '0' to '₀', '1' to '₁', '2' to '₂', '3' to '₃', '4' to '₄',
        '5' to '₅', '6' to '₆', '7' to '₇', '8' to '₈', '9' to '₉',
        '+' to '₊', '-' to '₋', 'n' to 'ₙ', 'i' to 'ᵢ', 'j' to 'ⱼ',
    )

    /**
     * 需要交给 KaTeX 渲染的文本保持原样；纯文本才转成可读写法。
     *
     * 判据：出现 `$`（公式定界符）或反斜杠命令（\frac 之类）就认为它本来就是 LaTeX，
     * 再做 readable 转换反而会把公式拆坏。
     */
    fun smart(raw: String): String {
        val text = raw.trim()
        if (text.isEmpty()) return text
        if (text.contains('$') || text.contains('\\')) return text
        return readable(text)
    }

    fun readable(raw: String): String {
        if (raw.isBlank()) return raw
        var text = raw
        // 先拆掉 $ / $$ 包裹；块级公式另外补空格，避免和中文粘在一起。
        text = text.replace("$$", " ").replace("$", "")
        text = text.replace("\\[", " ").replace("\\]", " ")
        text = text.replace("\\(", " ").replace("\\)", " ")
        text = replaceFrac(text)
        text = replaceSqrt(text)
        text = replaceScripts(text)
        text = stripSpacing(text)
        text = replaceCommands(text)
        text = text.replace(Regex("""\\([{}])"""), "$1")
        text = text.replace(Regex("""[ \t]{2,}"""), " ")
        text = text.replace(Regex("""\s*\n\s*"""), "\n")
        return text.trim()
    }

    /** `\frac{a}{b}` → `(a)/(b)`，支持大括号嵌套。 */
    private fun replaceFrac(input: String): String {
        var text = input
        var guard = 0
        while (guard++ < 200) {
            val start = text.indexOf("\\frac")
            if (start < 0) break
            val numerator = readGroup(text, start + 5) ?: break
            val denominator = readGroup(text, numerator.second) ?: break
            val replacement = "(${numerator.first.trim()})/(${denominator.first.trim()})"
            text = text.substring(0, start) + replacement + text.substring(denominator.second)
        }
        return text
    }

    /** `\sqrt{a}` → `√(a)`；`\sqrt[n]{a}` → `√[n](a)`。 */
    private fun replaceSqrt(input: String): String {
        var text = input
        var guard = 0
        while (guard++ < 200) {
            val start = text.indexOf("\\sqrt")
            if (start < 0) break
            var cursor = start + 5
            var index = ""
            if (cursor < text.length && text[cursor] == '[') {
                val close = text.indexOf(']', cursor)
                if (close < 0) break
                index = text.substring(cursor + 1, close).trim()
                cursor = close + 1
            }
            val group = readGroup(text, cursor) ?: break
            val prefix = if (index.isEmpty()) "" else "$index"
            val replacement = "$prefix√(${group.first.trim()})"
            text = text.substring(0, start) + replacement + text.substring(group.second)
        }
        return text
    }

    /** `^{2}` → `²`，`_{n}` → `ₙ`；转换不了的保留 `^(…)`。 */
    private fun replaceScripts(input: String): String {
        var text = input
        text = replaceScript(text, '^', SUPERSCRIPTS)
        text = replaceScript(text, '_', SUBSCRIPTS)
        return text
    }

    private fun replaceScript(input: String, marker: Char, table: Map<Char, Char>): String {
        val out = StringBuilder(input.length)
        var i = 0
        while (i < input.length) {
            val c = input[i]
            if (c != marker) {
                out.append(c)
                i++
                continue
            }
            var cursor = i + 1
            val content: String
            val end: Int
            if (cursor < input.length && input[cursor] == '{') {
                val close = matchingBrace(input, cursor)
                if (close < 0) {
                    out.append(c)
                    i++
                    continue
                }
                content = input.substring(cursor + 1, close)
                end = close + 1
            } else if (cursor < input.length) {
                content = input[cursor].toString()
                end = cursor + 1
            } else {
                out.append(c)
                i++
                continue
            }
            val converted = content.map { table[it] }
            if (content.isNotEmpty() && converted.none { it == null }) {
                converted.forEach { out.append(it) }
            } else {
                out.append(marker).append('(').append(content.trim()).append(')')
            }
            i = end
        }
        return out.toString()
    }

    private fun stripSpacing(input: String): String {
        var text = input
        SPACING.forEach { text = text.replace(it, " ") }
        return text
    }

    private fun replaceCommands(input: String): String {
        var text = input
        // 长命令优先，避免 \arctan 被 \arc 之类先吃掉。
        COMMANDS.entries.sortedByDescending { it.key.length }.forEach { (name, symbol) ->
            text = text.replace("\\$name", symbol)
        }
        // 剩下的未知命令去掉反斜杠，至少不把 \xxx 显示给用户。
        text = text.replace(Regex("""\\([A-Za-z]+)"""), "$1")
        return text
    }

    /**
     * 读从 [from] 开始的第一个 `{...}` 组，返回 (内容, 结束下标)。
     * [from] 处允许有空格。
     */
    private fun readGroup(text: String, from: Int): Pair<String, Int>? {
        var cursor = from
        while (cursor < text.length && text[cursor].isWhitespace()) cursor++
        if (cursor >= text.length || text[cursor] != '{') return null
        val close = matchingBrace(text, cursor)
        if (close < 0) return null
        return text.substring(cursor + 1, close) to close + 1
    }

    private fun matchingBrace(text: String, openIndex: Int): Int {
        var depth = 0
        for (i in openIndex until text.length) {
            when (text[i]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return i
                }
            }
        }
        return -1
    }
}
