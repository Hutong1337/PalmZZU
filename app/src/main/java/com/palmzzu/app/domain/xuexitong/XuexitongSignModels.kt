package com.palmzzu.app.domain.xuexitong

import kotlinx.serialization.Serializable

/**
 * 学习通定位签到的领域模型（纯数据，无 Android / OkHttp 依赖）。
 *
 * 签到方式 [SignKind] 与参考项目 `Kind` 对齐：协议层靠它决定要不要带坐标，
 * 本页 UI 只支持 [SignKind.LOCATION_SUBMIT] 与 [SignKind.LOCATION_NO_SUBMIT]，
 * 其他类型只做识别并给出「不支持」提示，不猜、不代签。
 */
enum class SignKind(val label: String) {
    NORMAL("普通签到"),
    GESTURE("手势签到"),
    CODE("签到码签到"),
    PHOTO_NO_UPLOAD("拍照签到（不提交图片）"),
    LOCATION_NO_SUBMIT("位置签到（不提交位置）"),
    LOCATION_SUBMIT("位置签到（提交位置）"),
    PHOTO_UPLOAD("拍照签到（提交图片）"),
    QRCODE("二维码签到"),
    FACE("人脸签到");

    /** 是否是本页支持的定位签到。 */
    val isLocation: Boolean
        get() = this == LOCATION_SUBMIT || this == LOCATION_NO_SUBMIT
}

/** 签到页的会话状态：未连接 / 已失效 / 会话缺少签到字段 / 可签到。 */
enum class SignSessionState { NOT_CONNECTED, EXPIRED, INCOMPLETE, READY }

/**
 * 签到可用会话：Cookie 里必须同时有 `_uid`（或 `UID`）与 `fid`。
 *
 * 缺字段时不做请求，直接引导去「作业系统 → 学习通」重新登录。
 */
data class XuexitongSignSession(
    val cookie: String,
    val uid: String,
    val fid: String,
)

/** 课程（含班级）：课程列表接口的一条有效结果。 */
data class SignCourse(
    val courseId: String,
    val classId: String,
    val name: String,
    val teacher: String = "",
)

/** 某门课下的一条活动（只保留签到类）。 */
data class SignActivity(
    val id: String,
    val title: String = "",
    val startMs: Long = 0L,
    val timeText: String = "",
    val typeRaw: String = "",
    val status: String = "",
    val courseId: String = "",
    val classId: String = "",
    val courseName: String = "",
)

/**
 * 个人考勤状态（来自 `/v2/apis/sign/getAttendInfo` 的 `data.status`）。
 * 与学习通活动列表里的活动生命周期 `status`（1=进行中、2=已结束）不是一回事。
 */
enum class AttendState { SIGNED, NOT_SIGNED, OTHER }

data class AttendStatus(val state: AttendState, val code: Int) {
    val signed: Boolean get() = state == AttendState.SIGNED

    val label: String
        get() = when (state) {
            AttendState.SIGNED -> "已签到"
            AttendState.NOT_SIGNED -> "未签到"
            AttendState.OTHER -> "特殊状态($code)"
        }
}

/** `getPPTActiveInfo` 的签到要求（容错解析后的字段）。 */
data class SignActiveInfo(
    val signCode: String = "",
    val otherId: String = "",
    val ifRefreshEwm: String = "",
    val contentJson: String = "",
    val ifPhoto: String = "",
    val activeSort: String = "",
    val locationText: String = "",
    val latitude: String = "",
    val longitude: String = "",
)

/** 签到回包的原始判定（只认服务端原话，不包装成成功）。 */
data class SignReply(
    val ok: Boolean,
    val serverText: String,
)

/** 一次签到的最终判据（服务器回包 + `getAttendInfo` 个人考勤核验）。 */
enum class SignVerdict { CONFIRMED, UNCONFIRMED, ALREADY, FAILED }

/** 手动输入解析结果（`activeId` 必填，课程/班级 id 能从文本里抠到就一并带上）。 */
data class ParsedSignTarget(
    val activeId: String = "",
    val courseId: String = "",
    val classId: String = "",
)

/** 签到客户端统一结果分类（对应交接文档 P0-3）。 */
sealed interface SignFetchResult<out T> {
    data class Ok<T>(val data: T) : SignFetchResult<T>
    data class NeedLogin(val message: String) : SignFetchResult<Nothing>
    data class Ended(val message: String) : SignFetchResult<Nothing>
    data class NetworkError(val message: String) : SignFetchResult<Nothing>
    data class ParseFailed(val message: String) : SignFetchResult<Nothing>
    data class Rejected(val message: String) : SignFetchResult<Nothing>
    data class RateLimited(val message: String) : SignFetchResult<Nothing>
}

/** 课程列表解析结果（未登录单独一类，避免被当成「没有课程」）。 */
sealed interface CourseParseResult {
    data class Ok(val courses: List<SignCourse>) : CourseParseResult
    data class NeedLogin(val message: String) : CourseParseResult
    data class ParseFailed(val reason: String) : CourseParseResult
}

/** 一次定位签到的完整流程结果。 */
sealed interface SignFlowResult {
    /** 服务器回包与个人考勤核验之后的结论。 */
    data class Finished(
        val verdict: SignVerdict,
        val kind: SignKind,
        val activeId: String,
        val replyOk: Boolean,
        val replyText: String,
        val statusBefore: String,
        val statusAfter: String,
        val note: String,
    ) : SignFlowResult

    /** 流程在请求阶段被明确终止（需重登 / 已结束 / 限流 / 网络 / 解析）。 */
    data class Stopped(val reason: SignStopReason, val message: String) : SignFlowResult

    /** 参数校验未通过，未发任何请求。 */
    data class Rejected(val message: String) : SignFlowResult

    /** 已有一次提交在进行中（防连点）。 */
    data class Busy(val message: String) : SignFlowResult
}

enum class SignStopReason { NEED_LOGIN, ENDED, RATE_LIMITED, NETWORK, PARSE, NOT_READY }

/** 防重复提交用的请求（仓库层再做一次纯规则校验后才会发）。 */
data class LocationSignRequest(
    val activeId: String,
    val courseId: String,
    val classId: String,
    val kind: SignKind,
    /** 本机备注（仅用于本地标签/常用地点，绝不作为学习通 `address` 参数上传）。 */
    val address: String = "",
    val latitude: String = "",
    val longitude: String = "",
    val jitter: Boolean = true,
    /** 签前已知状态文字（仓库会以 `getAttendInfo` 实测值覆盖）。 */
    val statusBefore: String = "",
)

/** 本机保存的常用签到地点（坐标已是学习通使用的 BD-09 文本）。 */
@Serializable
data class SignPlace(
    val id: String,
    val label: String,
    val latitude: String,
    val longitude: String,
    val address: String = "",
    val savedAt: Long = 0L,
)

/** 系统定位拿到的一次原始定位（WGS-84，尚未换算 BD-09）。 */
data class DeviceLocationFix(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float?,
    val timestampMs: Long,
    val fromLastKnown: Boolean,
)

/** 系统定位结果：成功带原始坐标，失败带一句能直接给用户看的原因。 */
sealed interface DeviceLocationResult {
    data class Ok(val fix: DeviceLocationFix) : DeviceLocationResult
    data class Failed(val message: String) : DeviceLocationResult
}