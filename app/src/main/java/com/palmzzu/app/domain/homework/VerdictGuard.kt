package com.palmzzu.app.domain.homework

/**
 * 判题结论的自洽性校验。
 *
 * 真机实测的那次：AI 把学生答案判成「错」，写的理由是「学生把分母去掉，写成
 * f(x)=x+√(1-x²)arcsin x」，但它自己给出的「关键结果」一字不差也是这个式子 ——
 * 学生其实做对了，AI 只是「必须挑出点毛病」。
 *
 * 模型自己写下的两个最终答案是最可靠的证据，所以这里用它来兜底：
 *  - 学生答案与 AI 自己的答案等价 → 强制判对；
 *  - 判错却既说不出错在哪、也给不出正确结果 → 降级为「看不清」而不是硬判错。
 */
object VerdictGuard {

    fun reconcile(verdict: CheckVerdict): CheckVerdict {
        if (verdict.verdict != Verdict.WRONG) return verdict

        // 判错但两个最终答案一样：这是自相矛盾，按「对」处理。
        if (equivalent(verdict.studentFinal, verdict.myFinal)) {
            return verdict.copy(
                verdict = Verdict.RIGHT,
                errorLocation = "",
                corrected = "",
                hint = "",
            )
        }

        // 判错却没有任何依据：宁可不判，也别冤枉。
        if (verdict.errorLocation.isBlank() && verdict.corrected.isBlank()) {
            return verdict.copy(
                verdict = Verdict.UNCERTAIN,
                hint = "这一张看得不太准，建议自己再对一遍关键步骤",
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
