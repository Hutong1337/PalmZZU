package com.palmzzu.app.domain.homework

/**
 * 上传选择器的选中规则。
 *
 * 默认只选**最新一张**，不是「全部选上」：用户点上传时通常只要刚拍的那张，
 * 全选会把草稿、重拍的废片一起传进答题框（雨课堂一次提交只剩 2 次额度，错传代价高）。
 */
object CaptureSelection {

    /** 打开选择器时的初始选中：最新的 [max] 张（按时间倒序取）。 */
    fun initial(shots: List<CaptureShot>, max: Int): Set<String> {
        val limit = max.coerceAtLeast(1)
        return shots.sortedByDescending { it.createdAtMs }
            .take(limit)
            .map { it.id }
            .toSet()
    }

    /**
     * 点一张缩略图：已选则取消；未选则加入。
     *
     * 单选入口直接替换；多选到达上限后**保持不变**（由 UI 给一句「最多 9 张」），
     * 不自动踢掉最早那张 —— 用户看不见「谁被踢了」，反而容易传错。
     */
    fun toggle(current: Set<String>, id: String, max: Int): Set<String> {
        if (id in current) return current - id
        val limit = max.coerceAtLeast(1)
        if (limit == 1) return setOf(id)
        if (current.size >= limit) return current
        return current + id
    }
}
