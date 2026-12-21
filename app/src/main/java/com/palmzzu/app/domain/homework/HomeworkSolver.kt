package com.palmzzu.app.domain.homework

/** 选择题模式的一次求解结果。 */
sealed interface ChoiceSolveResult {
    /**
     * 解出了选项字母：1–8 个大写字母、已升序去重（如 "B"、"ACD"）。
     * [confidence] 仅用于内部日志/后续扩展，不直接打扰悬浮球上的字母。
     */
    data class Answer(val letters: String, val confidence: Double) : ChoiceSolveResult

    /** 当前屏幕不是选择题（或选项被截断/看不清），[message] 是一句可展示的中文原因。 */
    data class NotChoice(val message: String) : ChoiceSolveResult
}

/**
 * 搜题与选择题模式对 AI 层的最小依赖。
 *
 * 与 [HomeworkChecker] 分开：原来的判题/读题接口不被迫增加方法，
 * 既有单测里的假实现无需改动；[com.palmzzu.app.data.homework.HomeworkAiRepository] 同时实现两者。
 */
interface HomeworkSolver {
    /**
     * 解答题目截图（不含手稿），返回直接可渲染的 Markdown 解析。
     * [mode] 决定简评/详解，[onProgress] 只上报流式进度、不暴露半截正文。
     */
    suspend fun solveQuestion(
        question: CaptureShot,
        mode: CheckMode,
        onProgress: ((CheckProgress) -> Unit)? = null,
    ): String

    /** 只解屏幕上的选择题；非选择题返回 [ChoiceSolveResult.NotChoice]，<b>绝不猜字母</b>。 */
    suspend fun solveChoice(question: CaptureShot): ChoiceSolveResult
}