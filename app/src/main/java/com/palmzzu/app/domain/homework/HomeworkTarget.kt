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

    /**
     * 这条落点是不是「平台首页」。
     *
     * 首页地址当然不是"某门课的作业页"：当成默认页的话，进来就等于没跳
     * （雨课堂的课程列表就是 `/m/v2`，之前误存过一条，表现正是"跳到主页"）。
     */
    val isPlatformHome: Boolean
        get() {
            val host = url.substringAfter("://", "").substringBefore('/').substringBefore(':')
            val path = "/" + url.substringAfter("://", "").substringAfter('/', "").substringBefore('?')
                .trim('/')
            if (host.contains("yuketang.cn")) {
                return path == "/" || path == "/web" || path == "/m/v2" || path == "/v2/web"
            }
            if (host.contains("chaoxing.com")) {
                // 学习通首页：i.chaoxing.com 与课程列表 /visit/interaction
                return path == "/" || path == "/base" || path == "/visit/interaction"
            }
            return false
        }

    companion object {
        /**
         * 这些是页面标题，不是课程名：早期版本保存时抓的是 `document.title`，
         * 学习通的作业页标题就是「作业列表」「作业」。当成课程名显示会张冠李戴。
         */
        private val GENERIC = setOf(
            "作业列表", "作业", "学习通作业", "雨课堂课程", "默认作业页", "长江雨课堂", "学习通",
        )

        fun looksGeneric(name: String?): Boolean {
            val value = name?.trim().orEmpty()
            return value.isEmpty() || value in GENERIC
        }
    }
}
