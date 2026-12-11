package com.palmzzu.app.domain.homework

/**
 * 学习通入口的默认落点（某个课程的「作业」页）。
 *
 * 只存名字和 URL，不存 courseId/clazzId 这些参数：
 * 学习通的链接带 `enc` 之类的会话参数，拆开再拼容易拼错，原样保存最稳。
 */
data class HomeworkTarget(
    val courseName: String,
    val url: String,
) {
    val isValid: Boolean
        get() = url.startsWith("http") && courseName.isNotBlank()
}
