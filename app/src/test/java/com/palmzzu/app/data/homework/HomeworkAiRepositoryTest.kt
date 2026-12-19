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
}