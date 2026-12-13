package com.palmzzu.app.data.homework

import com.palmzzu.app.data.ai.AiException
import com.palmzzu.app.data.ai.AiImage
import com.palmzzu.app.data.ai.AiProviderConfig
import com.palmzzu.app.data.ai.AiSummaryClient
import com.palmzzu.app.data.ai.AiThinking
import com.palmzzu.app.data.ai.AiVisionService
import com.palmzzu.app.domain.homework.CheckVerdict
import com.palmzzu.app.domain.homework.CaptureShot
import com.palmzzu.app.domain.homework.HomeworkAiParser
import com.palmzzu.app.domain.homework.HomeworkPrompts
import com.palmzzu.app.domain.homework.RecognizedProblem
import com.palmzzu.app.domain.homework.VerdictGuard
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 作业辅助的 AI 入口：把素材文件读成图片 → 调视觉模型 → 解析结构化结果。
 *
 * 两次调用的参数刻意不同：
 *  - **识别**关思考、给 700 tokens（实测 0.5s 出结果；开思考会把预算花在推理上）；
 *  - **判题**保留思考、给 2000 tokens（需要真的推导，实测约 340 思考 tokens）。
 *
 * 只读本机素材，不落任何中间结果：题目与解答照片用一次就够，没必要再复制一份。
 */
class HomeworkAiRepository(
    private val captures: CaptureStore,
    private val vision: AiVisionService,
    private val configProvider: () -> AiProviderConfig,
) {

    constructor(captures: CaptureStore, configProvider: () -> AiProviderConfig) : this(
        captures = captures,
        vision = AiSummaryClient(),
        configProvider = configProvider,
    )

    suspend fun recognize(question: CaptureShot): RecognizedProblem {
        val config = requireConfig()
        val raw = vision.vision(
            config = config,
            prompt = HomeworkPrompts.recognizeUser(),
            system = HomeworkPrompts.recognizeSystem(),
            images = listOf(readImage(question)),
            thinking = AiThinking.DISABLED,
            // 700 时复杂公式会被截断，题面读一半；给到 1200 有富余。
            maxTokens = 1_200,
        )
        return HomeworkAiParser.parseProblem(raw)
            ?: throw AiException("没读出题面，换一张更清楚、只含题目的图试试")
    }

    /** [answer] 是学生的手写解答；题面识别结果由调用方传入，避免重复识别同一张图。 */
    suspend fun check(problem: RecognizedProblem, answer: CaptureShot): CheckVerdict {
        val config = requireConfig()
        val raw = vision.vision(
            config = config,
            prompt = HomeworkPrompts.checkUser(problem),
            system = HomeworkPrompts.checkSystem(),
            images = listOf(readImage(answer)),
            thinking = AiThinking.AUTO,
            // 判题要先自己推导再逐行核对，2000 不够时 JSON 会被截在半句上。
            maxTokens = 3_000,
        )
        val parsed = HomeworkAiParser.parseVerdict(raw)
            ?: throw AiException("判题结果没看懂，请重试一次；连续失败就换一张更清楚的解答图")
        // 模型自己写下的两个最终答案如果一致，就不该判错（实测出现过自相矛盾的判错）。
        return VerdictGuard.reconcile(parsed)
    }

    private fun requireConfig(): AiProviderConfig {
        val config = configProvider()
        if (!config.configured) {
            throw AiException("还没有配置 API Key，先到「更多 → AI 服务设置」填一个")
        }
        return config
    }

    private suspend fun readImage(shot: CaptureShot): AiImage = withContext(Dispatchers.IO) {
        val file = captures.file(shot)
        if (!file.exists()) throw IOException("这张图已经不在本机了，请重新拍")
        AiImage.of(file.readBytes())
    }
}
