package com.palmzzu.app.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Release 正文 → 更新弹窗里的**要点列表**。
 *
 * Release 正文是写给「看仓库的人」的：里面有 CHANGELOG 链接、单测数量、Room 迁移、
 * 覆盖率、`**加粗**` 语法。这些对普通用户是噪音 —— 弹窗里出现「单测 776 → 830」
 * 只会让人以为装错了东西。所以这里做一次纯文本清洗：
 *
 *  ① 丢掉「详细更新说明见 …」这类链接行；
 *  ② 丢掉测试 / 迁移 / 覆盖率这类工程口径的行；
 *  ③ 去掉 markdown 记号（`**`、反引号、`[文字](链接)` 只留文字）；
 *  ④ 每条压到一句能读完的长度，最多 [DEFAULT_MAX_ITEMS] 条。
 *
 * 纯字符串逻辑，有单测（`ReleaseNotesTest`）；不做 HTML 解析，宁可漏掉也不乱码。
 */
object ReleaseNotes {

    const val DEFAULT_MAX_ITEMS = 4

    /** 单条上限：再长就不是「要点」了。按中文字符算，约两行半。 */
    const val DEFAULT_MAX_CHARS = 56

    /** 这些行是工程口径，不进用户弹窗 */
    private val NOISE = listOf(
        "单测", "单元测试", "测试项", "测试数",
        "room 迁移", "迁移", "覆盖率", "coverage",
        "changelog", "详细更新说明", "更新说明见",
        "覆盖安装数据保留", "数据保留",
    )

    fun clean(
        raw: String?,
        maxItems: Int = DEFAULT_MAX_ITEMS,
        maxChars: Int = DEFAULT_MAX_CHARS,
    ): List<String> {
        if (raw.isNullOrBlank()) return emptyList()

        val out = LinkedHashSet<String>()
        raw.lineSequence().forEach { line ->
            if (out.size >= maxItems) return@forEach
            val stripped = stripMarkdown(line)
            if (stripped.isBlank()) return@forEach
            val lower = stripped.lowercase()
            if (NOISE.any { lower.contains(it) }) return@forEach
            val item = trimToSentence(stripped, maxChars)
            if (item.isNotBlank()) out += item
        }
        return out.take(maxItems)
    }

    /** 去掉标题井号、列表符号、加粗/斜体/行内代码，链接只留文字 */
    private fun stripMarkdown(line: String): String {
        var s = line.trim()
        s = s.replace(Regex("^#{1,6}\\s*"), "")
        s = s.replace(Regex("^[-*•·]\\s+"), "")
        s = s.replace(Regex("^\\d+[.、)]\\s*"), "")
        s = s.replace(Regex("\\[([^\\]]+)]\\([^)]*\\)"), "$1")
        s = s.replace("**", "").replace("__", "").replace("`", "")
        return s.replace(Regex("\\s{2,}"), " ").trim()
    }

    /**
     * 压到一句能读完的长度。
     *
     * 优先在句末标点处截断（读起来完整）；没有句末标点才硬截。
     * 始终加省略号，让用户知道原文更长。
     */
    private fun trimToSentence(text: String, maxChars: Int): String {
        if (text.length <= maxChars) return text
        val head = text.take(maxChars)
        val cut = head.indexOfLast { it in "。！？；;.!?" }
        if (cut >= maxChars / 3) {
            val body = head.take(cut + 1)
            // 正好停在句号上：这句已经完整，再加省略号反而像没说完
            return if (body.last() in "。！？") body
            else body.trimEnd('，', ',', '、', ' ', '：', ':', '；', ';') + "…"
        }
        return head.trimEnd('，', ',', '、', ' ', '：', ':', '；', ';') + "…"
    }

    // ---------- 更新公告页（最近 3 个版本，App 内投放口径） ----------

    /** 解析 GitHub `/releases` 数组为原始三元组（version、发布日期 YYYY-MM-DD、原始正文）；过滤草稿与预发布。 */
    fun parseGithubRawReleases(jsonText: String): List<RawReleaseNote> = runCatching {
        Json.parseToJsonElement(jsonText).jsonArray.mapNotNull { el ->
            val obj = el.jsonObject
            if (obj["draft"]?.jsonPrimitive?.booleanOrNull == true) return@mapNotNull null
            if (obj["prerelease"]?.jsonPrimitive?.booleanOrNull == true) return@mapNotNull null
            val tag = obj["tag_name"]?.jsonPrimitive?.content.orEmpty().trim()
            if (tag.isBlank()) return@mapNotNull null
            RawReleaseNote(
                version = tag,
                publishedDate = obj["published_at"]?.jsonPrimitive?.content.orEmpty().take(10),
                body = obj["body"]?.jsonPrimitive?.content.orEmpty(),
            )
        }
    }.getOrDefault(emptyList())

    /**
     * 合并多个来源（远端列表优先、内置兜底在后），按版本号从高到低排序、去重，取前 [limit] 个版本。
     * 每条要点走与更新弹窗一致的 [clean] 清洗口径，但条数与字数上限放宽以适配整页阅读。
     */
    fun selectTopVersions(
        sources: List<List<RawReleaseNote>>,
        limit: Int = 3,
    ): List<ReleaseNoteVersion> {
        val byVersion = LinkedHashMap<String, RawReleaseNote>()
        for (list in sources) {
            for (item in list) {
                val key = item.version.trim().removePrefix("v").removePrefix("V")
                if (key.isBlank() || byVersion.containsKey(key)) continue
                byVersion[key] = item.copy(version = key)
            }
        }
        return byVersion.values
            .sortedWith { a, b -> AppVersion.compare(b.version, a.version) }
            .take(limit)
            .map { raw ->
                ReleaseNoteVersion(
                    version = "v" + raw.version.trim().removePrefix("v").removePrefix("V"),
                    publishedDate = raw.publishedDate,
                    notes = clean(raw.body, maxItems = PAGE_MAX_ITEMS + 2, maxChars = PAGE_MAX_CHARS)
                        .filterNot { it in HEADING_WORDS }
                        .take(PAGE_MAX_ITEMS),
                )
            }
            .filter { it.notes.isNotEmpty() }
    }

    /** 离线/首帧兜底：GitHub Releases 上最近 3 个已发布正式版正文（与 App 内更新弹窗同一来源）。 */
    val BUILT_IN_RAW: List<RawReleaseNote> = listOf(
        RawReleaseNote(
            version = "1.2.15",
            publishedDate = "2026-12-26",
            body = """
                **本次更新**

                - 修复了快递已取件但状态不同步的问题：已取件的包裹会自动通过驿站复核和物流轨迹转为「已签收」，不再停留在「待取件」或「在途」。
                - 改进了学习通定位签到：按学习通官方客户端的防伪校验方式提交位置，修复了签到前误报「活动已结束」以及部分活动无法提交的问题。
                - 修复了学习通签到结果误判：已过期回包不再当作成功，签到后以个人考勤为准，确认已签到才提示「已确认签上」，未核到会如实说明原因。
                - 改进了学习通签到的地址显示：提交的地址改为按最终签到坐标自动解析为街道地址，本机「地点备注」仅保存在本机不再上传；签到活动列表正确显示「进行中 / 已结束」。
            """.trimIndent(),
        ),
        RawReleaseNote(
            version = "1.2.14",
            publishedDate = "2026-12-21",
            body = """
                **本次更新**

                - 增加了「任务」功能：可新建学习任务、生活随手记与带步骤的学习目标（前一步完成后才解锁下一步），支持每天 / 每周 / 每月重复、任务提醒（有具体时间提前 10 分钟，仅有日期时当天 08:00 提醒；通知里可直接完成、延后 10 分钟或打开看看）、完成撤销与恢复、AI 帮拆步骤，以及 JSON 备份导入导出。
                - 增加了首页「现在先做」卡片与任务排序：任务页可按「现在先做 / 接下来」分区管理，支持右侧把手拖拽排序与跨区互转，任务设置可调「现在先做」数量（1–6）、保存日期格式与默认提醒 / 重复。
                - 增加了考试信息同步：在课表设置中开启「同步考试信息到课表」后，自动获取当前学期考试安排并以独立配色显示在课表，点击可查看日期、时间、地点与类型；默认关闭，关闭时清空本机考试缓存。
                - 改进了「检查一下」：新增默认 / 搜题 / 选择题三种模式与「搜题与检查」设置页；搜题结果改为可拖拽底部浮层并支持简评 / 详解对比，选择题先框选题目再作答，手稿最多支持 3 页并自动合并重检；考试页面自动停用 AI 辅助；生成过程改用进度条与思考星标动效，深色模式下行内公式同步适配。
                - 改进了学习通定位签到：可获取当前位置、粘贴高德链接 / 坐标并自动换算为百度坐标，支持保存常用地点与上次成功位置一键填入；定位权限为可选，拒绝后仍可粘贴或手动填写。
                - 改进了快递系统：手动添加包裹默认按单号自动识别快递公司（可手动改选），添加后自动查询菜鸟补全取件码；无码待取件支持同步后自动补码、「一键补全 / 获取取件码」，查不到时标记「暂未入库」并在次日重查；修复了复制取件码 / 单号未写入剪贴板的问题。
                - 增加了「更多 → 调试与反馈」分组与「加入QQ群」入口，导出日志移入该分组。
            """.trimIndent(),
        ),
        RawReleaseNote(
            version = "1.2.13",
            publishedDate = "2026-12-19",
            body = """
                **本次更新**

                - 更新渠道向所有用户开放 CNB 国内镜像：检测更新与下载默认优先走 CNB，镜像不可用、清单没有可用安装包或下载失败时自动回退 GitHub Releases，不再与赞助状态挂钩。
                - 增加可选主题 DUI-1.0「棱镜釉光」：重做顶栏、底栏、卡片、列表行、筛选、滑杆与弹层的视觉和动效，检查工作台、资讯 AI 与 AI 服务设置改用 DUI 专用布局；默认主题保持 AUI-1.0，AUI-2.0（掌灯）仍可在外观设置里切换。
                - 重做了「检查一下」：在作业页点悬浮球会自动截取当前可见题目并开始读题，上传手稿后自动判题；新增「简评 / 详解」两种模式与四态判定（做对了 / 答案对但过程有疑点 / 过程或答案有问题 / 看不清），详解用四段人话讲清思路与错点；题面与结论继续用 KaTeX 排版。
                - 改进了快递系统：新增取件页「登录状态」卡（拼多多 / 淘宝 / 顺丰）、右下角「+」手动添加自定义包裹（11 家快递公司，按运单号前缀自动识别）与登录安全验证弹窗；修复平台账号同步易掉线、临时异常被误判登录失效，以及拼多多服务器时间解析、淘宝会话回写、顺丰验证码流程等问题。
                - 增加了应用内日志系统：「更多 → 系统 → 导出日志」把近期操作与行为日志导出为 txt 保存到手机，记录页面切换、网络请求结果与快递登录、同步等关键动作；手机号等敏感字段自动脱敏，日志只存本机。
            """.trimIndent(),
        ),
    )

    const val PAGE_MAX_ITEMS = 8
    const val PAGE_MAX_CHARS = 110

    /** 整页卡片里多余的小标题（clean 清洗后剩下的纯标题行） */
    private val HEADING_WORDS = setOf("本次更新", "更新内容", "更新说明", "版本更新")

    fun builtInTopVersions(limit: Int = 3): List<ReleaseNoteVersion> =
        selectTopVersions(listOf(BUILT_IN_RAW), limit = limit)
}

/** GitHub Release 原始条目（供更新公告合并、排序、清洗）。 */
data class RawReleaseNote(val version: String, val publishedDate: String, val body: String)

/** 更新公告页展示的一版更新记录（要点已按 App 内弹窗口径清洗）。 */
data class ReleaseNoteVersion(val version: String, val publishedDate: String, val notes: List<String>)
