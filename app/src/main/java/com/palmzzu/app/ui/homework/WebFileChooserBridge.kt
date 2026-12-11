package com.palmzzu.app.ui.homework

import android.net.Uri
import android.util.Log
import android.webkit.ValueCallback
import com.palmzzu.app.domain.homework.FileChooserRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * WebView 与 Compose 选择器之间的桥。
 *
 * 网页点「图片/相机」时，`onShowFileChooser` 拿到一个**只能回填一次**的
 * `ValueCallback`；这里把它暂存起来，等用户在 Compose 里选完再交回 `Uri[]`。
 *
 * 三条纪律（都是 WebView 上传踩过的坑）：
 *  1. 新请求进来先取消旧回调 —— 否则上一个 `input` 会永远停在「选择中」，
 *     页面上的提交按钮可能因此一直禁用；
 *  2. 取消必须回填 `null`（不是空数组）：空数组会被当成「选了 0 个文件」；
 *  3. 离开页面/切题时要主动取消，不能把回调悬在半空。
 */
class WebFileChooserBridge {

    private var callback: ValueCallback<Array<Uri>>? = null
    private val pending = MutableStateFlow<FileChooserRequest?>(null)

    /** 当前待处理的请求；null 表示没有网页在选择文件。 */
    val request: StateFlow<FileChooserRequest?> = pending.asStateFlow()

    fun open(request: FileChooserRequest, callback: ValueCallback<Array<Uri>>) {
        this.callback?.onReceiveValue(null)
        this.callback = callback
        pending.value = request
        Log.i("HomeworkWeb", "chooser opened: $request")
    }

    /** 回填选中结果；空列表按「取消」处理。 */
    fun deliver(uris: List<Uri>) {
        val current = callback ?: return
        callback = null
        // 先清请求再回调：Compose 侧观察不到 pending 就不会再弹一次选择器。
        pending.value = null
        Log.i("HomeworkWeb", "chooser delivered: ${uris.size} uri(s)")
        current.onReceiveValue(if (uris.isEmpty()) null else uris.toTypedArray())
    }

    fun cancel() = deliver(emptyList())
}
