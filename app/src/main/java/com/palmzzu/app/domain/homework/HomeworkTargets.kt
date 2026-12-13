package com.palmzzu.app.domain.homework

/** 作业系统里的两个平台；默认落点是**按平台各存一份**的。 */
enum class HomeworkPlatform(val label: String) {
    CHAOXING("学习通"),
    YUKETANG("长江雨课堂"),
    ;

    companion object {
        /** 从页面域名判断平台；未知域名返回 null（既不是作业平台，也不该套落点）。 */
        fun ofHost(host: String?): HomeworkPlatform? = when {
            WebLinkPolicy.isChaoxingHost(host) -> CHAOXING
            WebLinkPolicy.isYuketangHost(host) -> YUKETANG
            else -> null
        }
    }
}

/**
 * 两个平台各自记住的默认落点。
 *
 * 为什么要分开存：同一个 URL 字段只能记住一个平台，
 * 用户设了学习通的作业页就会把雨课堂的顶掉 —— 换平台等于丢配置。
 */
data class HomeworkTargets(
    val chaoxing: HomeworkTarget? = null,
    val yuketang: HomeworkTarget? = null,
) {

    fun of(platform: HomeworkPlatform?): HomeworkTarget? = when (platform) {
        HomeworkPlatform.CHAOXING -> chaoxing
        HomeworkPlatform.YUKETANG -> yuketang
        null -> null
    }

    /**
     * 「跳转作业页」真正能用的落点。
     *
     * 两个平台的判断条件不一样：
     *  · 学习通存的是课程里的作业地址，**首页地址不算落点**；
     *  · 雨课堂是单页应用，地址永远是 `/web`（`isPlatformHome` 恒为 true），
     *    唯一的身份是课程名称 —— 只按"名字是不是通用标题"判断。
     * 早期版本用统一的 `!isPlatformHome` 判断，结果雨课堂设好的作业页
     * 被当成"未设置"，点跳转只会弹提示（用户反馈的 bug）。
     */
    fun jumpable(platform: HomeworkPlatform?): HomeworkTarget? {
        val target = of(platform) ?: return null
        return when (platform) {
            HomeworkPlatform.YUKETANG ->
                target.takeIf { !HomeworkTarget.looksGeneric(it.courseName) }
            HomeworkPlatform.CHAOXING ->
                target.takeIf { !it.isPlatformHome }
            null -> null
        }
    }

    fun with(platform: HomeworkPlatform, target: HomeworkTarget?): HomeworkTargets =
        when (platform) {
            HomeworkPlatform.CHAOXING -> copy(chaoxing = target)
            HomeworkPlatform.YUKETANG -> copy(yuketang = target)
        }

    /**
     * 当前页面属于哪个默认落点（用于顶部「当前课程：xxx」）。
     *
     * 匹配分两种，因为两个平台的 URL 形态不同：
     *  · **带查询串**（学习通）：课程 id 在 `?courseId=…` 里，所以只能「全等」或
     *    「原样加上额外参数」。只比路径会把 `courseId=2` 也认成 `courseId=1`，
     *    灰字就会张冠李戴。
     *  · **不带查询串**（雨课堂）：课程在路径里（`/v2/web/course/123`），
     *    作业页是它的子路径，用前缀匹配才跟得下去。
     *
     * 切到别的课 / 回到课程列表首页时不匹配 → 灰字自动消失。
     */
    fun matchCourseName(pageUrl: String?): String? {
        val current = pageUrl?.substringBefore('#')?.trimEnd('/')
        if (current.isNullOrBlank()) return null
        return listOfNotNull(chaoxing, yuketang)
            .firstOrNull { !it.isPlatformHome && samePage(it.url, current) }
            ?.courseName?.takeIf { it.isNotBlank() }
    }

    /**
     * 两个地址是不是同一门课的页面。
     *
     * 学习通跳转后会给 URL 补参数（时间戳、enc 顺序变化），逐字符比对必然失败；
     * 所以先比**课程标识**（courseid / clazzid），这才是"同一门课"的真正依据。
     * 雨课堂的课程在路径里（`/v2/web/course/123`），退回路径前缀比对。
     */
    private fun samePage(targetUrl: String, pageUrl: String): Boolean {
        val base = targetUrl.substringBefore('#').trimEnd('/')
        if (base.isBlank()) return false
        if (base == pageUrl) return true

        val targetCourse = courseKey(targetUrl)
        val pageCourse = courseKey(pageUrl)
        if (targetCourse.isNotEmpty() && pageCourse.isNotEmpty()) {
            return targetCourse == pageCourse
        }

        return if (base.contains('?')) {
            pageUrl.startsWith("$base&")
        } else {
            pageUrl.startsWith("$base/")
        }
    }

    /** 取「课程身份」：courseid + clazzid（学习通），没有就返回空串 */
    private fun courseKey(url: String): String {
        val query = url.substringAfter('?', "").substringBefore('#')
        if (query.isBlank()) return ""
        val params = query.split('&').mapNotNull { pair ->
            val i = pair.indexOf('=')
            if (i <= 0) null else pair.substring(0, i).lowercase() to pair.substring(i + 1)
        }.toMap()
        val course = params["courseid"].orEmpty()
        val clazz = params["clazzid"].orEmpty()
        return if (course.isBlank() && clazz.isBlank()) "" else "$course/$clazz"
    }
}
