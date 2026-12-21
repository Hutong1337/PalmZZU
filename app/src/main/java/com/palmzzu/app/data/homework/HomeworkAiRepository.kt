package com.palmzzu.app.data.homework

import com.palmzzu.app.data.ai.AiCompletion
import com.palmzzu.app.data.ai.AiException
import com.palmzzu.app.data.ai.AiFailureKind
import com.palmzzu.app.data.ai.AiImage
import com.palmzzu.app.data.ai.AiProviderConfig
import com.palmzzu.app.data.ai.AiStreamProgress
import com.palmzzu.app.data.ai.AiSummaryClient
import com.palmzzu.app.data.ai.AiThinking
import com.palmzzu.app.data.ai.AiVisionService
import com.palmzzu.app.domain.homework.CaptureShot
import com.palmzzu.app.domain.homework.CheckFailure
import com.palmzzu.app.domain.homework.CheckFailureKind
import com.palmzzu.app.domain.homework.CheckInput
import com.palmzzu.app.domain.homework.CheckMode
import com.palmzzu.app.domain.homework.CheckProgress
import com.palmzzu.app.domain.homework.CheckVerdict
import com.palmzzu.app.domain.homework.ChoiceSolveResult
import com.palmzzu.app.domain.homework.HomeworkAiParser
import com.palmzzu.app.domain.homework.HomeworkCheckException
import com.palmzzu.app.domain.homework.HomeworkChecker
import com.palmzzu.app.domain.homework.HomeworkPrompts
import com.palmzzu.app.domain.homework.HomeworkSolver
import com.palmzzu.app.domain.homework.RecognizedProblem
import com.palmzzu.app.domain.homework.VerdictGuard
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 作业辅助的 AI 入口：把素材文件读成图片 → 调视觉模型 → 解析结构化结果。
 *
 * 预算与超时（按模式区分）：
 *  - 识别题面：700 tokens、45s、关思考；被截断自动升到 1200 重试一次；
 *  - 简评：3000 tokens、150s、开思考；截断重试 4096；
 *  - 详解：5000 tokens、180s；截断重试 6500；详解字段缺失不丢整次结果。
 *
 * 判题**始终发送题目原图 + 手稿两张图**，顺序即图 1 / 图 2；识别稿只作为可校正的文字资料。
 * 只读本机素材，不落任何中间结果：题目与解答照片用一次就够，没必要再复制一份。
 */
class HomeworkAiRepository(
    private val readImageBytes: suspend (CaptureShot) -> ByteArray,
    private val vision: AiVisionService,
    private val configProvider: () -> AiProviderConfig,
) : HomeworkChecker, HomeworkSolver {

    constructor(
        captures: CaptureStore,
        vision: AiVisionService,
        configProvider: () -> AiProviderConfig,
    ) : this(
        readImageBytes = { shot ->
            val file = captures.file(shot)
            if (!file.exists()) {
                throw HomeworkCheckException(
                    CheckFailure(
                        message = "这张图已经不在本机了，请重新拍",
                        kind = CheckFailureKind.INPUT_INVALID,
                        retryable = false,
                    ),
                )
            }
            file.readBytes()
        },
        vision = vision,
        configProvider = configProvider,
    )

    constructor(captures: CaptureStore, configProvider: () -> AiProviderConfig) : this(
        captures = captures,
        vision = AiSummaryClient(),
        configProvider = configProvider,
    )

    override suspend fun recognize(question: CaptureShot): RecognizedProblem {
        val config = requireConfig()
        val image = readImage(question)
        val first = callVision(
            config = config,
            prompt = HomeworkPrompts.recognizeUser(),
            system = HomeworkPrompts.recognizeSystem(),
            images = listOf(image),
            thinking = AiThinking.DISABLED,
            maxTokens = RECOGNIZE_TOKENS,
            timeoutMs = RECOGNIZE_TIMEOUT_MS,
        )
        val effective = if (first.finishReason == "length") {
            // 第一次已经能解析但 finish_reason=length：仍然按方案加预算重试一次，
            // 只有重试失败时才退回第一次的可解析结果；取消必须原样抛出。
            val firstUsable = HomeworkAiParser.parseProblem(first.content) != null
            try {
                callVision(
                    config = config,
                    prompt = HomeworkPrompts.recognizeUser(),
                    system = HomeworkPrompts.recognizeSystem(),
                    images = listOf(image),
                    thinking = AiThinking.DISABLED,
                    maxTokens = RECOGNIZE_RETRY_TOKENS,
                    timeoutMs = RECOGNIZE_TIMEOUT_MS,
                )
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: HomeworkCheckException) {
                if (firstUsable) first else throw error
            }
        } else {
            first
        }
        return HomeworkAiParser.parseProblem(effective.content)
            ?: throw HomeworkCheckException(
                CheckFailure(
                    message = if (effective.finishReason == "length") {
                        "读题结果被截断，换一张只含本题的清晰截图再试"
                    } else {
                        "没读出题面，换一张更清楚、只含题目的图试试"
                    },
                    kind = if (effective.finishReason == "length") {
                        CheckFailureKind.TRUNCATED
                    } else {
                        CheckFailureKind.INVALID_OUTPUT
                    },
                    retryable = true,
                ),
            )
    }

    override suspend fun check(input: CheckInput): CheckVerdict {
        val config = requireConfig()
        val images = buildList {
            add(readImage(input.question))
            input.answers.forEach { add(readImage(it)) }
        }
        val budget = when (input.mode) {
            CheckMode.CONCISE -> CONCISE_BUDGET
            CheckMode.DETAILED -> DETAILED_BUDGET
        }
        val prompt = HomeworkPrompts.checkUser(
            problem = input.problem,
            manuallyEdited = input.manuallyEdited,
            answerPages = input.answers.size,
        )
        val system = HomeworkPrompts.checkSystem(input.mode)
        val progress = input.onProgress?.let { callback ->
            { p: AiStreamProgress -> callback(CheckProgress(p.receivedFirstToken, p.generatedChars)) }
        }
        val first = callVision(
            config = config,
            prompt = prompt,
            system = system,
            images = images,
            thinking = AiThinking.AUTO,
            maxTokens = budget.maxTokens,
            timeoutMs = budget.timeoutMs,
            onProgress = progress,
        )
        val effective = if (first.finishReason == "length") {
            // 输出被 max_tokens 截断：自动提高预算重试一次。
            // 若重试本身失败，而第一次已经能解析出四态结论，不丢这次结果；
            // 详解缺失时由 UI 显示「详解未生成完整，点此重试」。
            try {
                callVision(
                    config = config,
                    prompt = prompt,
                    system = system,
                    images = images,
                    thinking = AiThinking.AUTO,
                    maxTokens = budget.retryTokens,
                    timeoutMs = budget.timeoutMs,
                    onProgress = progress,
                )
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: HomeworkCheckException) {
                if (HomeworkAiParser.parseVerdict(first.content, input.mode) != null) first else throw error
            }
        } else {
            first
        }
        val parsed = HomeworkAiParser.parseVerdict(effective.content, input.mode)
            ?: run {
                val truncated = effective.finishReason == "length" || first.finishReason == "length"
                throw HomeworkCheckException(
                    CheckFailure(
                        message = if (truncated) {
                            "判题输出被截断，结果没有生成完整，请重试"
                        } else {
                            "判题结果没看懂，请重试一次；连续失败就换一张更清楚的解答图"
                        },
                        kind = if (truncated) CheckFailureKind.TRUNCATED else CheckFailureKind.INVALID_OUTPUT,
                        retryable = true,
                    ),
                )
            }
        // 模型写下的两个最终答案与错点做自洽校验（四态规则见 VerdictGuard）。
        return VerdictGuard.reconcile(parsed)
    }

    /**
     * 搜题模式：只发题目截图（不要求手稿），返回可直接渲染的 Markdown 解析。
     *
     * 预算按解析强度区分：简评 2500 tokens / 120s，详解 5000 tokens / 180s；
     * 输出被 max_tokens 截断时自动加预算重试一次，重试失败才按失败返回。
     */
    override suspend fun solveQuestion(
        question: CaptureShot,
        mode: CheckMode,
        onProgress: ((CheckProgress) -> Unit)?,
    ): String {
        val config = requireConfig()
        val image = readImage(question)
        val budget = when (mode) {
            CheckMode.CONCISE -> SEARCH_CONCISE_BUDGET
            CheckMode.DETAILED -> SEARCH_DETAILED_BUDGET
        }
        val prompt = HomeworkPrompts.searchUser()
        val system = HomeworkPrompts.searchSystem(mode)
        val progress = onProgress?.let { callback ->
            { p: AiStreamProgress -> callback(CheckProgress(p.receivedFirstToken, p.generatedChars)) }
        }
        val first = callVision(
            config = config,
            prompt = prompt,
            system = system,
            images = listOf(image),
            thinking = AiThinking.AUTO,
            maxTokens = budget.maxTokens,
            timeoutMs = budget.timeoutMs,
            onProgress = progress,
        )
        val effective = if (first.finishReason == "length") {
            try {
                callVision(
                    config = config,
                    prompt = prompt,
                    system = system,
                    images = listOf(image),
                    thinking = AiThinking.AUTO,
                    maxTokens = budget.retryTokens,
                    timeoutMs = budget.timeoutMs,
                    onProgress = progress,
                )
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: HomeworkCheckException) {
                if (HomeworkAiParser.parseSearch(first.content) != null) first else throw error
            }
        } else {
            first
        }
        return HomeworkAiParser.parseSearch(effective.content)
            ?: throw HomeworkCheckException(
                CheckFailure(
                    message = if (effective.finishReason == "length" || first.finishReason == "length") {
                        "解析生成被截断了，请重试"
                    } else {
                        "AI 没有返回可读的解析，请重试一次"
                    },
                    kind = if (effective.finishReason == "length" || first.finishReason == "length") {
                        CheckFailureKind.TRUNCATED
                    } else {
                        CheckFailureKind.INVALID_OUTPUT
                    },
                    retryable = true,
                ),
            )
    }

    /**
     * 选择题模式：只发题目截图，要求模型只返回选项字母 JSON。
     *
     * 追求快：关掉思考、400 tokens、45s；只有输出被截断才加预算重试一次。
     * 非选择题返回 [ChoiceSolveResult.NotChoice]，解析失败抛 [HomeworkCheckException]。
     */
    override suspend fun solveChoice(question: CaptureShot): ChoiceSolveResult {
        val config = requireConfig()
        val image = readImage(question)
        val prompt = HomeworkPrompts.choiceUser()
        val system = HomeworkPrompts.choiceSystem()
        val first = callVision(
            config = config,
            prompt = prompt,
            system = system,
            images = listOf(image),
            thinking = AiThinking.DISABLED,
            maxTokens = CHOICE_TOKENS,
            timeoutMs = CHOICE_TIMEOUT_MS,
        )
        val effective = if (first.finishReason == "length") {
            try {
                callVision(
                    config = config,
                    prompt = prompt,
                    system = system,
                    images = listOf(image),
                    thinking = AiThinking.DISABLED,
                    maxTokens = CHOICE_RETRY_TOKENS,
                    timeoutMs = CHOICE_TIMEOUT_MS,
                )
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: HomeworkCheckException) {
                if (HomeworkAiParser.parseChoice(first.content) != null) first else throw error
            }
        } else {
            first
        }
        return HomeworkAiParser.parseChoice(effective.content)
            ?: throw HomeworkCheckException(
                CheckFailure(
                    message = if (effective.finishReason == "length" || first.finishReason == "length") {
                        "选择题答案被截断了，请重试"
                    } else {
                        "没读出选择题答案，请把这道题对准屏幕中央再试"
                    },
                    kind = if (effective.finishReason == "length" || first.finishReason == "length") {
                        CheckFailureKind.TRUNCATED
                    } else {
                        CheckFailureKind.INVALID_OUTPUT
                    },
                    retryable = true,
                ),
            )
    }

    private fun requireConfig(): AiProviderConfig {
        val config = configProvider()
        if (!config.configured) {
            throw HomeworkCheckException(
                CheckFailure(
                    message = "还没有配置 API Key，先到「更多 → AI 服务设置」填一个",
                    kind = CheckFailureKind.NOT_CONFIGURED,
                    retryable = false,
                ),
            )
        }
        return config
    }

    private suspend fun readImage(shot: CaptureShot): AiImage {
        val bytes = try {
            withContext(Dispatchers.IO) { readImageBytes(shot) }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: HomeworkCheckException) {
            throw error
        } catch (error: Exception) {
            throw HomeworkCheckException(
                CheckFailure(
                    message = "读取照片失败，请重新拍一张",
                    kind = CheckFailureKind.INPUT_INVALID,
                    retryable = false,
                ),
                error,
            )
        }
        if (bytes.isEmpty()) {
            throw HomeworkCheckException(
                CheckFailure(
                    message = "这张图是空的，请重新拍一张",
                    kind = CheckFailureKind.INPUT_INVALID,
                    retryable = false,
                ),
            )
        }
        return AiImage.of(bytes)
    }

    private suspend fun callVision(
        config: AiProviderConfig,
        prompt: String,
        system: String,
        images: List<AiImage>,
        thinking: AiThinking,
        maxTokens: Int,
        timeoutMs: Int,
        onProgress: ((AiStreamProgress) -> Unit)? = null,
    ): AiCompletion = try {
        vision.vision(
            config = config,
            prompt = prompt,
            system = system,
            images = images,
            thinking = thinking,
            maxTokens = maxTokens,
            timeoutMs = timeoutMs,
            onProgress = onProgress,
        )
    } catch (e: HomeworkCheckException) {
        throw e
    } catch (e: AiException) {
        throw HomeworkCheckException(mapAiFailure(e), e)
    } catch (e: IOException) {
        throw HomeworkCheckException(
            CheckFailure(
                message = "网络连接中断了，请检查网络后重试",
                kind = CheckFailureKind.NETWORK,
                retryable = true,
            ),
            e,
        )
    }

    private fun mapAiFailure(e: AiException): CheckFailure {
        val kind = when (e.kind) {
            AiFailureKind.NOT_CONFIGURED -> CheckFailureKind.NOT_CONFIGURED
            AiFailureKind.INVALID_URL -> CheckFailureKind.INVALID_URL
            AiFailureKind.AUTH -> CheckFailureKind.AUTH
            AiFailureKind.QUOTA -> CheckFailureKind.QUOTA
            AiFailureKind.RATE_LIMIT -> CheckFailureKind.RATE_LIMIT
            AiFailureKind.SERVER -> CheckFailureKind.SERVER
            AiFailureKind.TIMEOUT -> CheckFailureKind.TIMEOUT
            AiFailureKind.NETWORK -> CheckFailureKind.NETWORK
            AiFailureKind.TRUNCATED -> CheckFailureKind.TRUNCATED
            AiFailureKind.INVALID_OUTPUT -> CheckFailureKind.INVALID_OUTPUT
            AiFailureKind.INPUT_INVALID -> CheckFailureKind.INPUT_INVALID
            AiFailureKind.UNKNOWN -> CheckFailureKind.UNKNOWN
        }
        return CheckFailure(
            message = e.message?.takeIf { it.isNotBlank() } ?: "AI 请求失败，请重试",
            kind = kind,
            retryable = e.retryable,
        )
    }

    private data class CheckBudget(
        val maxTokens: Int,
        val retryTokens: Int,
        val timeoutMs: Int,
    )

    private companion object {
        const val RECOGNIZE_TOKENS = 700
        const val RECOGNIZE_RETRY_TOKENS = 1_200
        const val RECOGNIZE_TIMEOUT_MS = 45_000
        val CONCISE_BUDGET = CheckBudget(maxTokens = 3_000, retryTokens = 4_096, timeoutMs = 150_000)
        val DETAILED_BUDGET = CheckBudget(maxTokens = 5_000, retryTokens = 6_500, timeoutMs = 180_000)
        val SEARCH_CONCISE_BUDGET = CheckBudget(maxTokens = 2_500, retryTokens = 3_400, timeoutMs = 120_000)
        val SEARCH_DETAILED_BUDGET = CheckBudget(maxTokens = 5_000, retryTokens = 6_500, timeoutMs = 180_000)
        const val CHOICE_TOKENS = 400
        const val CHOICE_RETRY_TOKENS = 700
        const val CHOICE_TIMEOUT_MS = 45_000
    }
}