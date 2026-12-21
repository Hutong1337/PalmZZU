package com.palmzzu.app.data.homework

import com.palmzzu.app.data.ai.AiCompletion
import com.palmzzu.app.data.ai.AiException
import com.palmzzu.app.data.ai.AiFailureKind
import com.palmzzu.app.data.ai.AiImage
import com.palmzzu.app.data.ai.AiProviderConfig
import com.palmzzu.app.data.ai.AiThinking
import com.palmzzu.app.data.ai.AiStreamProgress
import com.palmzzu.app.data.ai.AiVisionService
import com.palmzzu.app.domain.homework.CaptureOrigin
import com.palmzzu.app.domain.homework.CaptureShot
import com.palmzzu.app.domain.homework.CheckFailureKind
import com.palmzzu.app.domain.homework.CheckInput
import com.palmzzu.app.domain.homework.CheckMode
import com.palmzzu.app.domain.homework.ChoiceSolveResult
import com.palmzzu.app.domain.homework.HomeworkCheckException
import com.palmzzu.app.domain.homework.HomeworkPrompts
import com.palmzzu.app.domain.homework.RecognizedProblem
import com.palmzzu.app.domain.homework.Verdict
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeworkAiRepositoryTest {

    private val jpegQuestion = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0x01, 0x02)
    private val jpegAnswer = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0x03, 0x04)
    private val question = CaptureShot(
        id = "chk_1799000000000_aaaaaaaa.jpg",
        createdAtMs = 1_799_000_000_000L,
        byteSize = jpegQuestion.size.toLong(),
        origin = CaptureOrigin.AUTO_QUESTION,
    )
    private val answer = CaptureShot(
        id = "cap_1799000001000_bbbbbbbb.jpg",
        createdAtMs = 1_799_000_001_000L,
        byteSize = jpegAnswer.size.toLong(),
        origin = CaptureOrigin.CAPTURE,
    )
    private val problem = RecognizedProblem(
        number = "3.(17)",
        stem = "计算积分",
        type = "计算题",
        confidence = 0.9,
    )
    private val okConfig = AiProviderConfig(apiKey = "test-key")

    private data class VisionCall(
        val config: AiProviderConfig,
        val prompt: String,
        val system: String,
        val images: List<AiImage>,
        val thinking: AiThinking,
        val maxTokens: Int,
        val timeoutMs: Int,
    )

    private class FakeVision(vararg responses: Any) : AiVisionService {
        private val queue = ArrayDeque(responses.toList())
        val calls = mutableListOf<VisionCall>()

        override suspend fun vision(
            config: AiProviderConfig,
            prompt: String,
            images: List<AiImage>,
            system: String,
            thinking: AiThinking,
            maxTokens: Int,
            timeoutMs: Int,
            onProgress: ((AiStreamProgress) -> Unit)?,
        ): AiCompletion {
            calls += VisionCall(config, prompt, system, images, thinking, maxTokens, timeoutMs)
            val next = queue.removeFirstOrNull() ?: error("Unexpected extra vision call")
            if (next is Throwable) throw next
            return next as AiCompletion
        }
    }

    private fun repo(
        vision: AiVisionService,
        bytes: suspend (CaptureShot) -> ByteArray = { shot ->
            if (shot == question) jpegQuestion else jpegAnswer
        },
        config: AiProviderConfig = okConfig,
    ) = HomeworkAiRepository(
        readImageBytes = bytes,
        vision = vision,
        configProvider = { config },
    )

    private fun verdictJson(
        verdict: String = "right",
        detailed: String? = null,
        errorLocation: String = "",
        finishReason: String? = null,
    ): AiCompletion {
        val extra = if (detailed != null) {
            ",\"detailed_explanation\":\"${detailed.replace("\"", "\\\"")}\""
        } else {
            ""
        }
        val content = """{"verdict":"$verdict","student_final":"x","my_final":"x","solution":"换元","error_location":"$errorLocation","confidence":0.9$extra}"""
        return AiCompletion(content = content, finishReason = finishReason ?: "stop")
    }

    @Test
    fun `判题始终发题目原图和手稿两张图 并按模式使用预算与提示词`() = runBlocking {
        val vision = FakeVision(
            verdictJson(verdict = "right"),
            verdictJson(verdict = "right", detailed = "### 一句话思路\n先换元。"),
        )
        val repository = repo(vision)

        val concise = repository.check(
            CheckInput(problem, question, answer, manuallyEdited = false, mode = CheckMode.CONCISE),
        )
        assertEquals(Verdict.RIGHT, concise.verdict)
        assertFalse(concise.hasDetailedExplanation)

        val detailed = repository.check(
            CheckInput(problem, question, answer, manuallyEdited = true, mode = CheckMode.DETAILED),
        )
        assertTrue(detailed.hasDetailedExplanation)
        assertEquals(CheckMode.DETAILED, detailed.mode)
        assertEquals(2, vision.calls.size)

        val first = vision.calls[0]
        assertEquals(2, first.images.size)
        assertTrue(first.images[0].bytes.contentEquals(jpegQuestion))
        assertTrue(first.images[1].bytes.contentEquals(jpegAnswer))
        assertEquals(AiThinking.AUTO, first.thinking)
        assertEquals(3000, first.maxTokens)
        assertEquals(150_000, first.timeoutMs)
        assertEquals(HomeworkPrompts.checkSystem(CheckMode.CONCISE), first.system)
        assertEquals(
            HomeworkPrompts.checkUser(problem, manuallyEdited = false),
            first.prompt,
        )
        assertTrue(first.prompt.contains("自动识别稿"))
        assertTrue(first.prompt.contains("第 1 张图是题目原图"))

        val second = vision.calls[1]
        assertEquals(2, second.images.size)
        assertEquals(5000, second.maxTokens)
        assertEquals(180_000, second.timeoutMs)
        assertEquals(HomeworkPrompts.checkSystem(CheckMode.DETAILED), second.system)
        assertTrue(second.prompt.contains("已由用户校正"))
    }

    @Test
    fun `多页手稿按上传顺序与题目图一起发送并提示连续页`() = runBlocking {
        val jpegAnswer2 = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0x05, 0x06)
        val jpegAnswer3 = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0x07, 0x08)
        val answer2 = answer.copy(id = "cap_1799000002000_bb2.jpg")
        val answer3 = answer.copy(id = "cap_1799000003000_bb3.jpg")
        val vision = FakeVision(verdictJson(verdict = "right"))
        val repository = repo(
            vision = vision,
            bytes = { shot ->
                when (shot.id) {
                    question.id -> jpegQuestion
                    answer.id -> jpegAnswer
                    answer2.id -> jpegAnswer2
                    else -> jpegAnswer3
                }
            },
        )

        repository.check(
            CheckInput(
                problem = problem,
                question = question,
                answers = listOf(answer, answer2, answer3),
                manuallyEdited = false,
                mode = CheckMode.CONCISE,
            ),
        )

        val call = vision.calls.single()
        assertEquals(4, call.images.size)
        assertTrue(call.images[0].bytes.contentEquals(jpegQuestion))
        assertTrue(call.images[1].bytes.contentEquals(jpegAnswer))
        assertTrue(call.images[2].bytes.contentEquals(jpegAnswer2))
        assertTrue(call.images[3].bytes.contentEquals(jpegAnswer3))
        assertTrue(call.prompt.contains("第 2~4 张图"))
        assertTrue(call.prompt.contains("连续页"))
        assertEquals(
            HomeworkPrompts.checkUser(problem, manuallyEdited = false, answerPages = 3),
            call.prompt,
        )
    }

    @Test
    fun `输出截断时自动提高预算重试一次`() = runBlocking {
        val truncated = verdictJson(verdict = "right", finishReason = "length")
        val vision = FakeVision(truncated, verdictJson(verdict = "right"))
        val repository = repo(vision)
        val result = repository.check(
            CheckInput(problem, question, answer, manuallyEdited = false, mode = CheckMode.CONCISE),
        )
        assertEquals(Verdict.RIGHT, result.verdict)
        assertEquals(listOf(3000, 4096), vision.calls.map { it.maxTokens })
        assertEquals(listOf(150_000, 150_000), vision.calls.map { it.timeoutMs })

        val detailedVision = FakeVision(
            verdictJson(detailed = null, finishReason = "length"),
            verdictJson(detailed = "### 一句话思路\n步骤"),
        )
        repo(detailedVision).check(
            CheckInput(problem, question, answer, manuallyEdited = false, mode = CheckMode.DETAILED),
        )
        assertEquals(listOf(5000, 6500), detailedVision.calls.map { it.maxTokens })
    }

    @Test
    fun `详解字段缺失不丢四态结果`() = runBlocking {
        val vision = FakeVision(verdictJson(verdict = "right", detailed = null))
        val result = repo(vision).check(
            CheckInput(problem, question, answer, manuallyEdited = false, mode = CheckMode.DETAILED),
        )
        assertEquals(Verdict.RIGHT, result.verdict)
        assertEquals(CheckMode.DETAILED, result.mode)
        assertFalse(result.hasDetailedExplanation)
        assertEquals(1, vision.calls.size)
    }

    @Test
    fun `重试后仍截断且不可解析时报 TRUNCATED`() = runBlocking {
        val partial = AiCompletion(
            content = """{"verdict":"right","solution":"先换元""",
            finishReason = "length",
        )
        val vision = FakeVision(partial, partial)
        val error = runCatching {
            repo(vision).check(
                CheckInput(problem, question, answer, manuallyEdited = false, mode = CheckMode.CONCISE),
            )
        }.exceptionOrNull()
        assertTrue(error is HomeworkCheckException)
        val failure = (error as HomeworkCheckException).failure
        assertEquals(CheckFailureKind.TRUNCATED, failure.kind)
        assertTrue(failure.retryable)
        assertEquals(2, vision.calls.size)
    }

    @Test
    fun `重试失败但第一次可解析时保留第一次结果`() = runBlocking {
        val truncatedValid = verdictJson(verdict = "right", finishReason = "length")
        val vision = FakeVision(
            truncatedValid,
            AiException("网络超时", kind = AiFailureKind.TIMEOUT, retryable = true),
        )
        val result = repo(vision).check(
            CheckInput(problem, question, answer, manuallyEdited = false, mode = CheckMode.CONCISE),
        )
        assertEquals(Verdict.RIGHT, result.verdict)
        assertEquals(2, vision.calls.size)
    }

    @Test
    fun `识别题面关思考 用 700 预算 截断重试 1200 且超时 45 秒`() = runBlocking {
        val partial = AiCompletion(
            content = """{"stem":"半截""",
            finishReason = "length",
        )
        val ok = AiCompletion(
            content = """{"number":"3.(17)","stem":"计算积分","type":"计算题","confidence":0.9}""",
            finishReason = "stop",
        )
        val vision = FakeVision(partial, ok)
        val recognized = repo(vision).recognize(question)
        assertEquals("3.(17)", recognized.number)
        assertEquals(2, vision.calls.size)
        val first = vision.calls[0]
        assertEquals(1, first.images.size)
        assertEquals(AiThinking.DISABLED, first.thinking)
        assertEquals(700, first.maxTokens)
        assertEquals(45_000, first.timeoutMs)
        val retry = vision.calls[1]
        assertEquals(1200, retry.maxTokens)
        assertEquals(45_000, retry.timeoutMs)
        assertEquals(AiThinking.DISABLED, retry.thinking)
    }

    @Test
    fun `底层失败按分类翻译为检查失败`() = runBlocking {
        val vision = FakeVision(
            AiException(
                "请求过于频繁或额度已用尽（HTTP 429）",
                kind = AiFailureKind.RATE_LIMIT,
                retryable = true,
                httpCode = 429,
            ),
        )
        val error = runCatching {
            repo(vision).check(
                CheckInput(problem, question, answer, manuallyEdited = false, mode = CheckMode.CONCISE),
            )
        }.exceptionOrNull() as HomeworkCheckException
        assertEquals(CheckFailureKind.RATE_LIMIT, error.failure.kind)
        assertTrue(error.failure.retryable)
        assertTrue(error.failure.message.contains("请求过于频繁"))
    }

    @Test
    fun `未配置 Key 时不发请求`() = runBlocking {
        val vision = FakeVision()
        val error = runCatching {
            repo(vision, config = AiProviderConfig()).recognize(question)
        }.exceptionOrNull() as HomeworkCheckException
        assertEquals(CheckFailureKind.NOT_CONFIGURED, error.failure.kind)
        assertFalse(error.failure.retryable)
        assertTrue(vision.calls.isEmpty())
    }

    @Test
    fun `搜题只发题目图 按简评详解分预算并解析 Markdown`() = runBlocking {
        val vision = FakeVision(
            AiCompletion(
                content = "```markdown\n### 第 1 题：求最小值\n**答案**：\$x=2\$\n**思路**：配方。\n```",
                finishReason = "stop",
            ),
            AiCompletion(
                content = "### 第 1 题：求最小值\n**易错点**：漏掉定义域。",
                finishReason = "stop",
            ),
        )
        val repository = repo(vision)

        val concise = repository.solveQuestion(question, CheckMode.CONCISE)
        assertEquals("### 第 1 题：求最小值\n**答案**：\$x=2\$\n**思路**：配方。", concise)
        val detailed = repository.solveQuestion(question, CheckMode.DETAILED)
        assertTrue(detailed.contains("**易错点**"))
        assertEquals(2, vision.calls.size)

        val first = vision.calls[0]
        assertEquals(1, first.images.size)
        assertTrue(first.images[0].bytes.contentEquals(jpegQuestion))
        assertEquals(AiThinking.AUTO, first.thinking)
        assertEquals(2_500, first.maxTokens)
        assertEquals(120_000, first.timeoutMs)
        assertEquals(HomeworkPrompts.searchSystem(CheckMode.CONCISE), first.system)
        assertEquals(HomeworkPrompts.searchUser(), first.prompt)

        val second = vision.calls[1]
        assertEquals(AiThinking.AUTO, second.thinking)
        assertEquals(5_000, second.maxTokens)
        assertEquals(180_000, second.timeoutMs)
        assertEquals(HomeworkPrompts.searchSystem(CheckMode.DETAILED), second.system)
    }

    @Test
    fun `搜题输出被截断自动加预算重试一次`() = runBlocking {
        val vision = FakeVision(
            AiCompletion(content = "### 第 1 题：半截", finishReason = "length"),
            AiCompletion(content = "### 第 1 题：完整解析", finishReason = "stop"),
        )
        val text = repo(vision).solveQuestion(question, CheckMode.CONCISE)
        assertEquals("### 第 1 题：完整解析", text)
        assertEquals(2, vision.calls.size)
        assertEquals(2_500, vision.calls[0].maxTokens)
        assertEquals(3_400, vision.calls[1].maxTokens)
    }

    @Test
    fun `搜题空正文按无效输出失败`() = runBlocking {
        val vision = FakeVision(AiCompletion(content = "   ", finishReason = "stop"))
        val error = runCatching { repo(vision).solveQuestion(question, CheckMode.CONCISE) }
            .exceptionOrNull() as HomeworkCheckException
        assertEquals(CheckFailureKind.INVALID_OUTPUT, error.failure.kind)
        assertTrue(error.failure.retryable)
    }

    @Test
    fun `选择题关思考只发题目图 用 400 预算 45 秒并解析字母`() = runBlocking {
        val vision = FakeVision(
            AiCompletion(
                content = """{"type":"multiple","answer":"d, b","confidence":0.91}""",
                finishReason = "stop",
            ),
        )
        val result = repo(vision).solveChoice(question)
        assertEquals(ChoiceSolveResult.Answer("BD", 0.91), result)
        val call = vision.calls.single()
        assertEquals(1, call.images.size)
        assertTrue(call.images[0].bytes.contentEquals(jpegQuestion))
        assertEquals(AiThinking.DISABLED, call.thinking)
        assertEquals(400, call.maxTokens)
        assertEquals(45_000, call.timeoutMs)
        assertEquals(HomeworkPrompts.choiceSystem(), call.system)
        assertEquals(HomeworkPrompts.choiceUser(), call.prompt)
    }

    @Test
    fun `选择题非选择题返回 NotChoice 不猜字母`() = runBlocking {
        val vision = FakeVision(
            AiCompletion(
                content = """{"type":"other","answer":"","reason":"这是填空题"}""",
                finishReason = "stop",
            ),
        )
        val result = repo(vision).solveChoice(question)
        assertEquals(ChoiceSolveResult.NotChoice("这是填空题"), result)
    }

    @Test
    fun `选择题截断重试失败按截断处理 乱答按无效输出处理`() = runBlocking {
        val truncatedVision = FakeVision(
            AiCompletion(content = """{"type":"single","answer":""", finishReason = "length"),
            AiCompletion(content = """{"type":"single","answer":""", finishReason = "length"),
        )
        val truncated = runCatching { repo(truncatedVision).solveChoice(question) }
            .exceptionOrNull() as HomeworkCheckException
        assertEquals(CheckFailureKind.TRUNCATED, truncated.failure.kind)
        assertEquals(2, truncatedVision.calls.size)
        assertEquals(700, truncatedVision.calls[1].maxTokens)

        val badVision = FakeVision(
            AiCompletion(content = """{"type":"single","answer":"Z"}""", finishReason = "stop"),
        )
        val invalid = runCatching { repo(badVision).solveChoice(question) }
            .exceptionOrNull() as HomeworkCheckException
        assertEquals(CheckFailureKind.INVALID_OUTPUT, invalid.failure.kind)
        assertTrue(invalid.failure.retryable)
    }
}