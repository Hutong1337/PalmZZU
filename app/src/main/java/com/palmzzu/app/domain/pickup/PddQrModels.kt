package com.palmzzu.app.domain.pickup

/** 拼多多扫码登录生成的二维码信息（[content] 渲染成二维码图片供拼多多 App 识别）。 */
data class PddQrCode(val secretKey: String, val content: String)

/** 一轮扫码会话的状态游标；界面只持有引用传给仓库轮询，内部票据字段由 data 层维护。 */
class PddQrSession(val secretKey: String) {
    internal var ticket: String? = null
    internal var verifyAuthToken: String? = null
    internal var verifySalt: String = ""
    internal var quizOrder: Int = 1
}

/** 单次扫码轮询结果（纯领域模型，供 ViewModel / UI 直接使用）。 */
sealed interface PddQrPollOutcome {
    data object Pending : PddQrPollOutcome
    data object Expired : PddQrPollOutcome
    data class Success(val credential: PickupCredential) : PddQrPollOutcome
    data class NeedVerify(val verifyAuthToken: String) : PddQrPollOutcome
    data class Failed(val message: String) : PddQrPollOutcome
}

/** 拼多多 type=101 知识验证题（原生弹窗作答，options 为 选项key→文本或图片URL）。 */
data class PddQuizQuestion(
    val questionId: Int,
    val desc: String,
    val options: Map<String, String>,
    val correctAnswerCnt: Int = 1,
)

/** 54002 二次验证的分派方式：优先原生短信码（不踢官方 App），其次原生选择题，最后官方验证网页兜底。 */
sealed interface PddVerifyPlan {
    data object SmsCode : PddVerifyPlan
    data class Quiz(val question: PddQuizQuestion) : PddVerifyPlan
    data class WebPage(val url: String) : PddVerifyPlan
}

/** 二次验证（短信验证码或选择题）提交结果。 */
sealed interface PddVerifySubmitResult {
    data class Success(val credential: PickupCredential) : PddVerifySubmitResult
    /** 答错后服务端自动下发下一题（question 为 null 表示下一题拉取失败）。 */
    data class NextQuestion(val question: PddQuizQuestion?) : PddVerifySubmitResult
    data class Failed(val message: String) : PddVerifySubmitResult
}
