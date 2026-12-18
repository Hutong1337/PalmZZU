package com.palmzzu.app.ui.homework

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import com.palmzzu.app.ui.components.AuiTopBar
import com.palmzzu.app.ui.components.AuiType
import com.palmzzu.app.ui.theme.AuiRadius
import com.palmzzu.app.ui.theme.AuiSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.palmzzu.app.ui.components.LocalAppBackground
import com.palmzzu.app.ui.components.PhotoBackgroundLayers
import com.palmzzu.app.AppGraph
import com.palmzzu.app.ui.nav.DOCK_CLEARANCE
import com.palmzzu.app.ui.nav.BackGuard
import com.palmzzu.app.domain.homework.CaptureShot
import com.palmzzu.app.domain.homework.CheckVerdict
import com.palmzzu.app.domain.homework.RecognizedProblem
import com.palmzzu.app.domain.homework.Verdict
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** 两个槽位：题目图和手写解答。 */
private enum class Slot { QUESTION, ANSWER }

/** 检查流程的阶段；只用于按钮文案与进度条，不参与业务判断。 */
private enum class Stage { IDLE, RECOGNIZING, CHECKING }

/**
 * 单题工作台：题目图 + 我的解答 → AI 先读题、再判对错。
 *
 * 设计上刻意保留「识别结果」这一层：数学题最常见的问题不是判错，而是**题面读错**
 * （公式漏项、题号认成页面序号）。把读到的题面摊开给用户看，判题结论才可信。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeworkCheckScreen(onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }

    // 一次返回手势只退一层：pop 之后同一个手势不再触发下层作业页的 WebView goBack。
    BackHandler {
        if (BackGuard.allow()) onBack()
    }

    var question by remember { mutableStateOf<CaptureShot?>(null) }
    var answer by remember { mutableStateOf<CaptureShot?>(null) }
    // 点槽位直接进相机，不再先弹一层选择框；这个变量只用来记住"这一张要填哪个槽"。
    var shooting by remember { mutableStateOf<Slot?>(null) }
    // 只有「拍照」才往系统相册存一份；从相册导入的本来就是相册里的图，
    // 再存一次会变成两份（真机反馈：导入自己的解答后相册里多出一张重复图）。
    var shootingFromCamera by remember { mutableStateOf(false) }
    var shots by remember { mutableStateOf<List<CaptureShot>>(emptyList()) }
    var selection by remember { mutableStateOf<Set<String>>(emptySet()) }
    var recognized by remember { mutableStateOf<RecognizedProblem?>(null) }
    var verdict by remember { mutableStateOf<CheckVerdict?>(null) }
    var stage by remember { mutableStateOf(Stage.IDLE) }
    var error by remember { mutableStateOf<String?>(null) }
    var checkJob by remember { mutableStateOf<Job?>(null) }
    var checkToken by remember { mutableIntStateOf(0) }

    fun toast(text: String) {
        scope.launch { snackbar.showSnackbar(text) }
    }

    /** 换图时取消在途识别/判题，并让旧请求返回后也无法写回结论 */
    fun cancelCheck() {
        checkToken++
        checkJob?.cancel()
        checkJob = null
        if (stage != Stage.IDLE) stage = Stage.IDLE
        error = null
    }

    // 拍完/导入后直接填进当前槽位并收起选择器：少一次「用这张」的点击。
    val capture = rememberPhotoCaptureActions(
        onSaved = { shot ->
            when (shooting) {
                Slot.QUESTION -> {
                    cancelCheck()
                    question = shot
                    recognized = null
                    verdict = null
                }
                Slot.ANSWER -> {
                    cancelCheck()
                    answer = shot
                    verdict = null
                    // 拍照的解答另存一份到相册（提交作业要从相册传）；
                    // 相册导入的不存，避免同一张图在相册里出现两次。
                    if (shootingFromCamera) {
                        scope.launch {
                            val file = AppGraph.captureStore.file(shot)
                            if (saveShotToGallery(context, file, "PalmZZU_answer")) {
                                snackbar.showSnackbar("解答照片已存到相册「PalmZZU」")
                            }
                        }
                    }
                }
                null -> Unit
            }
            shooting = null
        },
        onMessage = ::toast,
    )

    /** 点槽位：直接拉起相机（系统相机里本身就能切到相册）。 */
    fun shoot(slot: Slot) {
        shooting = slot
        shootingFromCamera = true
        capture.takePhoto()
    }

    fun pickFromAlbum(slot: Slot) {
        shooting = slot
        shootingFromCamera = false
        capture.pickFromGallery()
    }

    fun startCheck() {
        val questionShot = question ?: return
        val answerShot = answer ?: return
        if (stage != Stage.IDLE) return
        val token = ++checkToken
        error = null
        verdict = null
        stage = if (recognized == null) Stage.RECOGNIZING else Stage.CHECKING
        checkJob = scope.launch {
            try {
                // 题面识别只做一次：换解答不用重新读题。
                val problem = recognized ?: run {
                    val fresh = AppGraph.homeworkAiRepository.recognize(questionShot)
                    if (token != checkToken) return@launch
                    recognized = fresh
                    fresh
                }
                if (token != checkToken) return@launch
                stage = Stage.CHECKING
                val result = AppGraph.homeworkAiRepository.check(problem, answerShot)
                if (token != checkToken) return@launch
                verdict = result
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (token == checkToken) error = e.message ?: "检查失败，请重试"
            } finally {
                if (token == checkToken) {
                    stage = Stage.IDLE
                    checkJob = null
                }
            }
        }
    }

    // 这是盖在 WebView 上的覆盖层：不自己画背景的话，
    // 页面透明后下面那层网页（蓝底课程页）会整片透出来。
    val background = LocalAppBackground.current
    Box(Modifier.fillMaxSize()) {
        // 先铺一层**不透明**底色：背景图本身是可调透明度的，
        // 只叠图的话下面 WebView 的课程页会透上来（截图里的"背景残留"）。
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface))
        background?.let {
            PhotoBackgroundLayers(
                image = it.image,
                opacity = it.opacity,
                blurDp = it.blurDp,
                scrim = it.scrim,
            )
        }
    Scaffold(
        containerColor = if (background == null) {
            MaterialTheme.colorScheme.background
        } else {
            Color.Transparent
        },
        topBar = {
            AuiTopBar(
                title = "检查一下",
                onBack = onBack,
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "点图片直接拍照，拍完可以核对；AI 会先把题目读成文字，再判断过程对不对。",
                style = AuiType.Body,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )

            ShotSlot(
                label = "题目",
                shot = question,
                onClick = { shoot(Slot.QUESTION) },
                onPickAlbum = { pickFromAlbum(Slot.QUESTION) },
            )
            ShotSlot(
                label = "我的解答",
                shot = answer,
                onClick = { shoot(Slot.ANSWER) },
                onPickAlbum = { pickFromAlbum(Slot.ANSWER) },
            )

            if (stage != Stage.IDLE) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            Button(
                onClick = ::startCheck,
                shape = RoundedCornerShape(AuiRadius.Button),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = AuiSize.Touch),
                enabled = question != null && answer != null && stage == Stage.IDLE,
            ) {
                Text(
                    when (stage) {
                        Stage.IDLE -> if (verdict == null) "检查一下" else "重新检查"
                        Stage.RECOGNIZING -> "正在识别题面…"
                        Stage.CHECKING -> "正在检查解答…"
                    },
                )
            }
            Text(
                "AI 只检查照片里看得清的步骤；结论仅供参考，提交前请自己确认。",
                style = AuiType.Meta,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )

            error?.let { message ->
                ErrorCard(message = message)
            }

            recognized?.let { problem ->
                ProblemCard(problem)
            }

            verdict?.let { result ->
                VerdictCard(result)
            }

            Text(
                "需要先在「更多 → AI 服务设置」配置 API Key；照片只在本机，直连你填的服务商。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    // 底部要空出悬浮 dock 的高度：否则结果最后几行会被胶囊压住，
                    // 看起来像"内容被截断、滚不到底"
                    .padding(top = 8.dp, bottom = DOCK_CLEARANCE + 16.dp),
            )
        }
    }
    }
}

/** 一个图片槽位：有图就显示缩略图 + 标签，没图就是「点这里拍照」。 */
@Composable
private fun ShotSlot(
    label: String,
    shot: CaptureShot?,
    onClick: () -> Unit,
    onPickAlbum: () -> Unit,
) {
    val file = remember(shot?.id) { shot?.let { AppGraph.captureStore.file(it) } }
    val thumbnail = rememberShotThumbnail(file, 720)

    OutlinedCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(160.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
        ) {
            if (thumbnail != null) {
                Image(
                    bitmap = thumbnail,
                    contentDescription = label,
                    modifier = Modifier.fillMaxSize(),
                    // Fit 而不是 Crop：竖拍的作业照片放进横框里，Crop 只留中间一条，
                    // 用户没法确认自己选的到底是哪张。
                    contentScale = ContentScale.Fit,
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        Icons.Filled.AddAPhoto,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(26.dp),
                    )
                    Text(
                        "点这里拍照",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f),
                contentColor = MaterialTheme.colorScheme.onSurface,
                shape = RoundedCornerShape(bottomEnd = 10.dp),
                modifier = Modifier.align(Alignment.TopStart),
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
            // 相机里也能切相册，但系统相机各不相同；这里留一个明确入口，不必靠运气。
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f),
                contentColor = MaterialTheme.colorScheme.onSurface,
                shape = RoundedCornerShape(bottomStart = 10.dp),
                modifier = Modifier.align(Alignment.BottomEnd),
            ) {
                IconButton(onClick = onPickAlbum, modifier = Modifier.size(36.dp)) {
                    Icon(
                        Icons.Filled.PhotoLibrary,
                        contentDescription = "从相册选",
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ProblemCard(problem: RecognizedProblem) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        ),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "读到的题目",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    problem.title,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            SelectionContainer {
                // KaTeX 排版：行间公式居中、分式与根号按数学规范绘制。
                MathArticle(
                    text = problem.stem,
                    fontSizeSp = 15f,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            if (problem.needsReview) {
                Text(
                    "题面可能读得不完整（置信度 ${(problem.confidence * 100).toInt()}%），检查结论要打个折扣。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun VerdictCard(verdict: CheckVerdict) {
    val accent = when (verdict.verdict) {
        Verdict.RIGHT -> MaterialTheme.colorScheme.primary
        Verdict.WRONG -> MaterialTheme.colorScheme.error
        Verdict.UNCERTAIN -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val container = when (verdict.verdict) {
        Verdict.RIGHT -> MaterialTheme.colorScheme.primaryContainer
        Verdict.WRONG -> MaterialTheme.colorScheme.errorContainer
        Verdict.UNCERTAIN -> MaterialTheme.colorScheme.surfaceVariant
    }
    val icon = when (verdict.verdict) {
        Verdict.RIGHT -> Icons.Filled.CheckCircle
        Verdict.WRONG -> Icons.Filled.ErrorOutline
        Verdict.UNCERTAIN -> Icons.Filled.HelpOutline
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = container),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
                Text(
                    verdict.verdict.label,
                    style = MaterialTheme.typography.titleMedium,
                    color = accent,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            VerdictBody(verdict)
            Text(
                "AI 置信度 ${(verdict.confidence * 100).toInt()}%",
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

/**
 * 结论正文：错在哪 / 建议 / 关键结果 / 正确思路 合成一篇交给 KaTeX。
 *
 * 拆成四个 WebView 既慢又碎，合成一篇后公式可以独立成行居中，
 * 观感才接近 DeepSeek 那种「讲解 + 公式」的排版。
 */
@Composable
private fun VerdictBody(verdict: CheckVerdict) {
    val text = buildString {
        if (verdict.errorLocation.isNotBlank()) {
            appendLine("**错在哪**：${verdict.errorLocation}")
            appendLine()
        }
        if (verdict.hint.isNotBlank()) {
            appendLine("**建议**：${verdict.hint}")
            appendLine()
        }
        if (verdict.corrected.isNotBlank()) {
            appendLine("**关键结果**：${verdict.corrected}")
            appendLine()
        }
        if (verdict.solution.isNotBlank()) {
            appendLine("**正确思路**")
            appendLine(verdict.solution)
        }
    }.trim()
    if (text.isBlank()) return
    MathArticle(
        text = text,
        fontSizeSp = 15f,
        modifier = Modifier.padding(top = 8.dp),
    )
}

@Composable
private fun ErrorCard(message: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
    ) {
        Text(
            message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.padding(14.dp),
        )
    }
}
