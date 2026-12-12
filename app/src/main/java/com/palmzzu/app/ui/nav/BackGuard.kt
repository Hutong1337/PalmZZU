package com.palmzzu.app.ui.nav

import android.os.SystemClock

/**
 * 返回动作节流：**一次手势只允许退一层**。
 *
 * 真机复现（小米 15）：在「检查一下」页面用侧滑返回，手势还没结束时
 * 检查页已经 pop 掉，紧接着同一个手势又触发了下层作业页的 `BackHandler`，
 * 于是 WebView 又 goBack 一次 —— 一次手势退了两层。
 *
 * 这里是两个页面共享的一道闸：第一次放行，[WINDOW_MS] 内的后续请求全部忽略。
 * 单独用时间窗而不是"手势结束回调"，是因为 Compose 拿不到指针抬起的时机，
 * 而人手一次侧滑很少超过 0.9 秒。
 */
object BackGuard {
    /**
     * 1600ms：实测慢速侧滑从「检查页 pop」到「下层页面收到返回」可以超过 1 秒，
     * 900ms 会漏放过去，于是雨课堂会再退一层（退到课程列表）。宁可多挡一会儿：
     * 1.6 秒内连续两次返回本来也不是正常操作。
     */
    private const val WINDOW_MS = 1_600L
    private var lastAllowedAt = 0L

    fun allow(): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (now - lastAllowedAt < WINDOW_MS) return false
        lastAllowedAt = now
        return true
    }
}
