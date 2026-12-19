package com.palmzzu.app

import android.app.Application
import com.palmzzu.app.data.work.EnergySamplingWorker
import com.palmzzu.app.data.work.PickupSyncWorker
import com.palmzzu.app.data.work.ScheduleSyncWorker
import com.palmzzu.app.data.work.XuexitongNoticeWorker
import com.palmzzu.app.reminder.ClassReminderScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class PalmZZUApp : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super.onCreate()
        AppGraph.init(this)
        AppGraph.appLogStore.behavior(
            "APP",
            "应用启动 · v${BuildConfig.VERSION_NAME}（${BuildConfig.VERSION_CODE}）",
        )
        AppGraph.pomodoroNotifications.ensureChannels()
        AppGraph.classReminderNotifications.ensureChannel()
        // 学习通通知：独立渠道 + 6 小时周期同步（无会话时不发请求）
        AppGraph.xuexitongNotifications.ensureChannel()
        XuexitongNoticeWorker.schedule(this)

        // 快递平台同步：新到包裹渠道 + 2 小时周期同步（无平台凭证时不发请求）
        AppGraph.pickupArrivalNotifier.ensureChannel()
        PickupSyncWorker.schedule(this)

        // 课表：每天早 7 点自动同步一次，防止教务临时调课后 App 还显示旧课表。
        ScheduleSyncWorker.scheduleOnStart(this)
        ScheduleSyncWorker.scheduleCatchUpIfNeeded(this)

        // 课程提醒：启动时重排一次（闹钟可能被 ROM 清掉、课表可能在别处更新过）。
        // 开关默认关；关着的时候 reschedule 只会撤销旧闹钟，不留任何后台唤醒。
        ClassReminderScheduler.rescheduleAsync(this)

        // 电量定时采样：学校不给历史用电量，只能靠按点采样差分算（尽力而为）
        EnergySamplingWorker.schedule(this)

        // 番茄钟可能在上一轮进程里就被杀了 —— 启动时把状态接回来。
        // 剩余时间是用墙钟算的，所以"接回来"之后不用做任何补偿。
        appScope.launch {
            runCatching { AppGraph.pomodoroEngine.restore() }
        }
    }
}
