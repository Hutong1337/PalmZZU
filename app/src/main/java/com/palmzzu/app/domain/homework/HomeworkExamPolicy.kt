package com.palmzzu.app.domain.homework

/**
 * 考试 / 作业的边界判定：学习通考试与雨课堂考试一律停用 AI 作业辅助。
 *
 * 判定顺序（先看强信号，最后才看标题，避免课程名带「考试」误伤正常作业）：
 *  1. [examHint]：来自学习通通知附件的 `examOrWork=exam`，直接判考试（作业/考试共用网关地址）；
 *  2. URL 明确是考试：考试专用域名、考试路径段、考试查询参数；
 *  3. URL 明确是作业（学习通 `work` / 雨课堂 `homework` 路径）：不再看标题，正常作业放行；
 *  4. 标题命中「考试页面级」文案（如「考试详情」「在线考试」「试卷」等）；
 *  5. 其余一律按普通页面处理，保持原有作业识别/答题/提交流程不受影响。
 *
 * 注意：学习通通知任务网关 `examApi/intoexamorwork` 是作业与考试共用入口，
 * 单看 URL 无法判断，必须交给 [examHint] 或跳转后的真实地址 / 页面标题判断。
 */
object HomeworkExamPolicy {

    /** 考试页上统一的停用提示（页面顶部灰字、拦截 Toast 共用）。 */
    const val EXAM_BLOCKED_MESSAGE = "当前是考试页面，已停用 AI 作业辅助"

    private val COMMON_EXAM_QUERY_KEYS = setOf(
        "examid", "exam_id",
        "examrelationid", "exam_relation_id",
        "exampaperid", "exam_paper_id",
    )

    private val YUKETANG_EXAM_QUERY_KEYS = setOf(
        "paperid", "paper_id",
    )

    private val CHAOXING_EXAM_SEGMENTS = setOf(
        "exam", "exams", "exam-ans", "exam_ans", "examapi", "exam-api",
        "examlist", "exam-list", "exam_list",
        "examcenter", "exam-center", "exam_center",
        "examtest", "exam-test", "exam_test",
        "exampaper", "exam-paper", "exam_paper",
        "examdetail", "exam-detail", "exam_detail",
        "kaoshi",
    )

    private val YUKETANG_EXAM_SEGMENTS = CHAOXING_EXAM_SEGMENTS + setOf(
        "paper", "papers", "paperlist", "paper-list", "paper_list",
        "paperdetail", "paper-detail", "paper_detail",
    )

    private val EXAM_TITLE_PHRASES = listOf(
        "在线考试", "考试详情", "考试列表", "我的考试", "考试中心", "考试系统", "考试中",
        "课程考试", "期末考试", "期中考试", "随堂考试",
        "在线监考", "诚信考试", "考试须知", "考试说明", "考试入口", "开始考试", "进入考试",
        "交卷", "答题卡", "答题中", "在线答题", "开始答题", "考试答题",
        "试卷详情", "试卷列表", "考试试卷", "在线试卷", "我的试卷", "提交试卷", "确认交卷",
        "雨课堂考试", "超星考试", "学习通考试",
    )

    private val EXAM_TITLE_TOKENS = listOf(
        "考试", "试卷", "exam", "exams", "examination",
    )

    private val EXAM_HOST_REGEX = Regex("^(exam\\d*|exams|examapi|exam-api|kaoshi)$")

    /** 学习通通知附件里的 `examOrWork` 字段：`exam` 即考试任务。 */
    fun isExamTaskKind(kind: String?): Boolean =
        kind?.trim()?.equals("exam", ignoreCase = true) == true

    /**
     * 当前页面是否属于考试场景。
     *
     * @param url 主框架当前地址（可为空）
     * @param title 页面标题（WebView 标题；单页应用路由切换后也会更新）
     * @param examHint 已知是考试任务时为 true（来自通知附件 `examOrWork=exam`）
     */
    fun isExamPage(
        url: String?,
        title: String? = null,
        examHint: Boolean = false,
    ): Boolean {
        if (examHint) return true
        val page = parsePage(url) ?: return isExamTitle(title)
        val chaoxing = WebLinkPolicy.isChaoxingHost(page.host)
        val yuketang = WebLinkPolicy.isYuketangHost(page.host)
        if (chaoxing || yuketang) {
            if (isExamHost(page.host)) return true
            if (isExamUrl(page, yuketang)) return true
            // 明确的作业地址（且没有考试 URL 信号）：课程名里出现「考试」也不拦
            if (isHomeworkUrl(page, chaoxing, yuketang)) return false
        }
        return isExamTitle(title)
    }

    private data class PageUrl(
        val host: String,
        val segments: List<String>,
        val params: Map<String, String>,
    )

    private fun parsePage(raw: String?): PageUrl? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null
        val scheme = WebLinkPolicy.schemeOf(text) ?: return null
        if (scheme != "http" && scheme != "https") return null
        val afterScheme = text.substringAfter("://", "")
        if (afterScheme.isEmpty()) return null
        val authorityAndRest = afterScheme.substringBefore('#')
        val authority = authorityAndRest.substringBefore('/').substringBefore('?')
        val host = authority.substringAfterLast('@').substringBefore(':').lowercase()
        if (host.isEmpty()) return null
        val path = authorityAndRest.substringAfter('/', "").substringBefore('?')
        val query = authorityAndRest.substringAfter('?', "").substringBefore('#')
        val segments = path.split('/').map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        val params = LinkedHashMap<String, String>()
        if (query.isNotEmpty()) {
            for (pair in query.split('&')) {
                if (pair.isEmpty()) continue
                val eq = pair.indexOf('=')
                val key = (if (eq >= 0) pair.substring(0, eq) else pair).lowercase()
                val value = if (eq >= 0) pair.substring(eq + 1).lowercase() else ""
                if (key.isNotEmpty()) params[key] = value
            }
        }
        return PageUrl(host = host, segments = segments, params = params)
    }

    private fun isExamHost(host: String): Boolean {
        val labels = host.split('.')
        val first = labels.firstOrNull().orEmpty()
        if (EXAM_HOST_REGEX.matches(first)) return true
        if (first.startsWith("exam-") || first.startsWith("exam_")) return true
        return labels.any { it == "kaoshi" }
    }

    private fun isExamUrl(page: PageUrl, yuketang: Boolean): Boolean {
        val segs = page.segments
        // 通知任务网关 examApi/intoexamorwork 作业/考试共用，不能只凭 URL 判考试
        val gateway = segs.any { it == "examapi" || it == "exam-api" } &&
            segs.any { it.contains("intoexamorwork") }
        if (!gateway) {
            val examSegments = if (yuketang) YUKETANG_EXAM_SEGMENTS else CHAOXING_EXAM_SEGMENTS
            if (segs.any { seg ->
                    seg in examSegments || seg.startsWith("exam-") || seg.startsWith("exam_")
                }
            ) {
                return true
            }
        }
        return hasExamQuery(page, yuketang)
    }

    private fun hasExamQuery(page: PageUrl, yuketang: Boolean): Boolean {
        for ((key, value) in page.params) {
            if (key == "examorwork" || key == "exam_or_work") {
                if (value == "exam") return true
                continue
            }
            if (key in COMMON_EXAM_QUERY_KEYS) return true
            if (yuketang && key in YUKETANG_EXAM_QUERY_KEYS) return true
        }
        return false
    }

    private fun isHomeworkUrl(page: PageUrl, chaoxing: Boolean, yuketang: Boolean): Boolean {
        if (chaoxing) {
            if (page.segments.any { seg ->
                    seg == "work" || seg == "works" || seg == "worklist" ||
                        seg.startsWith("work-") || seg.startsWith("work_") ||
                        seg.contains("homework")
                }
            ) {
                return true
            }
        }
        if (yuketang) {
            if (page.segments.any { seg ->
                    seg == "homework" || seg == "homeworks" || seg == "homeworklist" ||
                        seg.startsWith("homework-") || seg.startsWith("homework_") ||
                        seg.contains("homework")
                }
            ) {
                return true
            }
        }
        return false
    }

    private fun isExamTitle(title: String?): Boolean {
        val text = title.orEmpty().trim().lowercase()
        if (text.isEmpty()) return false
        if (EXAM_TITLE_PHRASES.any { text.contains(it) }) return true
        return EXAM_TITLE_TOKENS.any { containsToken(text, it) }
    }

    /** 英文/中文词都要落在分隔符或标题两端，避免「四级考试辅导」这类课程名误判。 */
    private fun containsToken(text: String, token: String): Boolean {
        var from = 0
        while (from <= text.length - token.length) {
            val index = text.indexOf(token, from)
            if (index < 0) return false
            val before = text.getOrNull(index - 1)
            val after = text.getOrNull(index + token.length)
            if (isBoundary(before) && isBoundary(after)) return true
            from = index + 1
        }
        return false
    }

    private fun isBoundary(ch: Char?): Boolean = ch == null || !ch.isLetterOrDigit()
}