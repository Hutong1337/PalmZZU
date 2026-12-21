package com.palmzzu.app.data.ai

/**
 * 任务「AI 帮我拆」的提示词。
 *
 * 隐私边界：只发送用户正在写的这一条目标标题，不附带其他任务、课表、账号或任何本地数据。
 */
object AiTodoPrompts {

    fun system(): String = """
        你是学习目标拆解助手。只根据用户给出的目标，把它拆成 3 到 8 个按先后顺序完成的小步骤。
        要求：
        1. 步骤具体、短小，每条不超过 20 个字，能直接执行；
        2. 按先做后做的顺序排列，不要输出时间、日期、提醒；
        3. 只输出严格 JSON，格式为 {"steps":["步骤一","步骤二"]}，不要输出其他文字或代码块。
    """.trimIndent()

    fun user(goalTitle: String): String =
        "目标：${goalTitle.trim()}\n请只针对这个目标拆分步骤。"
}