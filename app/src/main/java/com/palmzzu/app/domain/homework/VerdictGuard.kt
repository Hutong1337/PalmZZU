package com.palmzzu.app.domain.homework

/**
 * 判题结论的自洽性校验。
 *
 * 旧版把“最终答案等价”当成唯一真相，结果把“答案碰巧对了但步骤明显有错”的题
 * 强行改判成 right 并抹掉错点。v2 的约束：
 *  - 最终答案等价 + 有具体过程错点 → 改判 RIGHT_WITH_PROCESS_ISSUE，**保留**错点与详解；
 *  - 最终答案等价 + 没有过程错点（模型无依据判 wrong）→ 改判 RIGHT，并清掉矛盾的详解；
 *  - 判错却既说不出错在哪、也给不出正确结果 → 降级 UNCERTAIN；
 *  - 等价器只能证明“相等”，返回 false 不代表数学上不等价，因此不据此反推改判 RIGHT/UNCERTAIN。
 */
object VerdictGuard {

    fun reconcile(verdict: CheckVerdict): CheckVerdict = when (verdict.verdict) {
        Verdict.WRONG -> reconcileWrong(verdict)
        Verdict.RIGHT_WITH_PROCESS_ISSUE -> reconcileProcessIssue(verdict)
        Verdict.RIGHT, Verdict.UNCERTAIN -> verdict
    }

    private fun reconcileWrong(verdict: CheckVerdict): CheckVerdict {
        val sameFinal = equivalent(verdict.studentFinal, verdict.myFinal)
        if (sameFinal && verdict.errorLocation.isNotBlank()) {
            // 学生最终答案对，但模型明确指出了具体过程错误：保留证据，改成过程提示，不判全对。
            return verdict.copy(verdict = Verdict.RIGHT_WITH_PROCESS_ISSUE)
        }
        if (sameFinal) {
            // 判错却既没有错点，最终答案又与学生相同：这是模型自相矛盾，按“对”处理。
            // 详解若还在讲错误，会和结论打架，一并清空，由 UI 提示可重新生成。
            return verdict.copy(
                verdict = Verdict.RIGHT,
                errorLocation = "",
                corrected = "",
                hint = "",
                detailedExplanation = "",
            )
        }
        if (verdict.errorLocation.isBlank() && verdict.corrected.isBlank()) {
            // 判错却没有任何依据：宁可不判，也别冤枉。
            return verdict.copy(
                verdict = Verdict.UNCERTAIN,
                hint = "这一张看得不太准，建议自己再对一遍关键步骤",
            )
        }
        return verdict
    }

    private fun reconcileProcessIssue(verdict: CheckVerdict): CheckVerdict {
        if (verdict.errorLocation.isBlank()) {
            // 过程提示必须能指出具体哪一步；指不出来就不成立。
            return verdict.copy(
                verdict = Verdict.RIGHT,
                corrected = "",
                hint = verdict.hint.ifBlank { "" },
            )
        }
        return verdict
    }

    /**
     * 两个数学式是否等价。
     *
     * 只处理最常见的「写法不同、其实是同一个答案」：
     *  - 空白、乘号（· × *）、全角符号；
     *  - 加法项顺序（x + √(1-x²)arcsin x 与 √(1-x²)arcsin x + x）；
     *  - 末尾的 "+C" 视为同一个常数项。
     * 更复杂的等价变形（因式分解、通分）交给模型自己判断，这里不硬猜。
     */
    fun equivalent(a: String, b: String): Boolean {
        val left = canonical(a)
        val right = canonical(b)
        if (left.isEmpty() || right.isEmpty()) return false
        if (left == right) return true
        return sortTerms(left) == sortTerms(right)
    }

    /** 去掉答案前缀（"f(x)=" 之类）与无关符号，统一写法。 */
    private fun canonical(raw: String): String {
        var text = raw.trim().lowercase()
        if (text.isEmpty()) return ""
        // 只保留等号右边的部分：比较的是最终结果，不是「f(x)=」这种写法。
        val eq = text.indexOf('=')
        if (eq >= 0 && eq < text.length - 1) text = text.substring(eq + 1)
        text = text.replace(Regex("""\s+"""), "")
        // 数字之间的乘号必须保留成运算符：删掉会把「2×3」和「23」归一成同一个串。
        // 其余位置（如 2×x 与 2x、·arcsin 与 arcsin）仍按隐式乘法忽略。
        text = Regex("""[·×*∗]""").replace(text) { m ->
            val i = m.range.first
            val digits = i > 0 && i + 1 < text.length &&
                text[i - 1].isDigit() && text[i + 1].isDigit()
            if (digits) "*" else ""
        }
        text = text.replace("（", "(").replace("）", ")")
        text = text.replace("，", ",").replace("。", ".")
        // 去掉首尾多余括号（"f(x)" 这种函数名括号不能去，所以只在整串被包住时去）
        while (text.length > 1 && text.startsWith("(") && text.endsWith(")") &&
            balanced(text.substring(1, text.length - 1))
        ) {
            text = text.substring(1, text.length - 1)
        }
        text = text.removeSuffix("+c")
        return text
    }

    /** 按顶层 `+` 切成若干项并排序，用来忽略加法交换律。 */
    private fun sortTerms(text: String): List<String> {
        val terms = mutableListOf<String>()
        var depth = 0
        val current = StringBuilder()
        for (ch in text) {
            when (ch) {
                '(' -> { depth++; current.append(ch) }
                ')' -> { depth--; current.append(ch) }
                '+' -> {
                    if (depth == 0) {
                        terms += current.toString()
                        current.clear()
                    } else {
                        current.append(ch)
                    }
                }
                else -> current.append(ch)
            }
        }
        if (current.isNotEmpty()) terms += current.toString()
        return terms.filter { it.isNotBlank() }.sorted()
    }

    private fun balanced(text: String): Boolean {
        var depth = 0
        for (ch in text) {
            when (ch) {
                '(' -> depth++
                ')' -> {
                    depth--
                    if (depth < 0) return false
                }
            }
        }
        return depth == 0
    }
}