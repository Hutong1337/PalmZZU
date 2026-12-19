package com.palmzzu.app.domain.homework

/** 一次检查请求所处的阶段；失败时用来告诉 UI 该重试读题还是重试判题。 */
enum class CheckStage {
    RECOGNIZE,
    CHECK,
}

/** 判题流式进度（只表示阶段，不是半截结论）。 */
data class CheckProgress(
    val receivedFirstToken: Boolean = false,
    val generatedChars: Int = 0,
)

/**
 * 判题输入：题目原图 + 手稿 + 识别稿（用户可校正）+ 模式。
 *
 * 题目原图必须一起发：手稿只反映学生写的答案，识别稿可能漏项；
 * 题目原图是判断“答案是否等价、过程是否成立”的第一手依据。
 */
data class CheckInput(
    val problem: RecognizedProblem,
    val question: CaptureShot,
    val answer: CaptureShot,
    val manuallyEdited: Boolean,
    val mode: CheckMode,
    val onProgress: ((CheckProgress) -> Unit)? = null,
)

/** 检查模块对 AI 仓库的最小依赖；单测可注入假实现，不碰网络与 Android 存储。 */
interface HomeworkChecker {
    suspend fun recognize(question: CaptureShot): RecognizedProblem
    suspend fun check(input: CheckInput): CheckVerdict
}

/** 失败分类：UI 据此决定是否给「重试」、是否提示去配置 Key。 */
enum class CheckFailureKind {
    NOT_CONFIGURED,
    INVALID_URL,
    INPUT_INVALID,
    NETWORK,
    TIMEOUT,
    RATE_LIMIT,
    SERVER,
    AUTH,
    QUOTA,
    TRUNCATED,
    INVALID_OUTPUT,
    CANCELLED,
    INTERRUPTED,
    UNKNOWN;

    /**
     * 去「AI 服务设置」改完配置后就能重试的失败。
     *
     * 这些失败的数据层 [CheckFailure.retryable] 是 false（原样重发只会再失败一次），
     * 但用户从设置页回来已经修好了配置，界面上的「重试」必须可用。
     */
    val fixedInSettings: Boolean
        get() = when (this) {
            NOT_CONFIGURED, INVALID_URL, AUTH, QUOTA -> true
            else -> false
        }
}

data class CheckFailure(
    val message: String,
    val kind: CheckFailureKind = CheckFailureKind.UNKNOWN,
    val retryable: Boolean = true,
)

/** 数据层把底层异常翻译成带分类的失败，领域/UI 不依赖 HTTP 客户端细节。 */
class HomeworkCheckException(
    val failure: CheckFailure,
    cause: Throwable? = null,
) : Exception(failure.message, cause)