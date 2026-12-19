package com.palmzzu.app.ui.news

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.palmzzu.app.data.news.overviewNewCount
import com.palmzzu.app.domain.news.NewsArticle
import com.palmzzu.app.ui.components.RelativeTime
import com.palmzzu.app.ui.components.ai.AiButton
import com.palmzzu.app.ui.components.ai.AiButtonSize
import com.palmzzu.app.ui.components.ai.AiButtonVariant
import com.palmzzu.app.ui.components.ai.AiCard
import com.palmzzu.app.ui.components.ai.AiEmptyState
import com.palmzzu.app.ui.components.ai.AiIconButton
import com.palmzzu.app.ui.components.ai.AiInlineAlert
import com.palmzzu.app.ui.components.ai.AiMarkPool
import com.palmzzu.app.ui.components.ai.AiSheet
import com.palmzzu.app.ui.components.ai.AiSkeleton
import com.palmzzu.app.ui.components.ai.AiSparkMark
import com.palmzzu.app.ui.theme.AiRadius
import com.palmzzu.app.ui.theme.AiSpacing
import com.palmzzu.app.ui.theme.AiType
import kotlinx.coroutines.launch

@Composable
private fun DuiAiSheetHeader(
    title: String,
    status: String?,
    onClose: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        AiMarkPool(
            size = 36.dp,
            shape = RoundedCornerShape(AiRadius.Sm),
        ) {
            AiSparkMark(size = 16.dp)
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = AiType.SheetTitle,
                color = scheme.onSurface,
                maxLines = 1,
            )
            if (!status.isNullOrBlank()) {
                Text(
                    text = status,
                    style = AiType.Caption,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        AiIconButton(
            onClick = onClose,
            contentDescription = "关闭",
            icon = Icons.Filled.Close,
            variant = AiButtonVariant.Ghost,
        )
    }
}

@Composable
private fun DuiAiSheetSkeleton() {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        AiSkeleton(height = 16.dp, width = 180.dp)
        AiSkeleton(height = 14.dp)
        AiSkeleton(height = 14.dp, width = 280.dp)
        AiSkeleton(height = 14.dp, width = 220.dp)
        AiSkeleton(height = 90.dp, shape = RoundedCornerShape(AiRadius.Md))
    }
}

private fun duiOverviewStatus(
    overview: NewsAiOverviewUi,
    newCount: Int,
    filterStale: Boolean,
): String? {
    if (overview.text == null || overview.at <= 0) return null
    if (filterStale) return "筛选/排序已变化，请更新"
    return buildString {
        append(RelativeTime.ago(overview.at))
        append(if (newCount > 0) " · 还有 $newCount 条更新" else " · 暂无新资讯")
    }
}

/** DUI-1.0 资讯详情「AI 提炼」弹层；与旧 AUI 弹层同参数、同状态机。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NewsAiDetailDuiSheet(
    summary: String?,
    loading: Boolean,
    error: String?,
    model: String,
    at: Long,
    configured: Boolean,
    onGenerate: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenOriginal: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var settingsClosing by remember { mutableStateOf(false) }
    val closeToSettings: () -> Unit = {
        if (!settingsClosing) {
            settingsClosing = true
            scope.launch {
                sheetState.hide()
                onOpenSettings()
            }
        }
    }
    val scheme = MaterialTheme.colorScheme
    AiSheet(onDismissRequest = onDismiss, sheetState = sheetState) { dismiss ->
        DuiAiSheetHeader(
            title = "AI 提炼",
            status = if (summary != null && at > 0) RelativeTime.ago(at) else null,
            onClose = dismiss,
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .heightIn(max = 480.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(AiSpacing.Md),
        ) {
            when {
                loading -> {
                    DuiAiSheetSkeleton()
                }
                !configured -> {
                    AiEmptyState(
                        title = "还没有配置 AI 服务",
                        description = "配置 OpenAI 兼容的摘要服务后，可以把这篇资讯提炼成要点。生成时才把正文发送给服务商。",
                        mark = {
                            AiMarkPool(size = 56.dp) { AiSparkMark(size = 24.dp) }
                        },
                    )
                    AiButton(
                        text = "去配置 AI 服务",
                        onClick = closeToSettings,
                        variant = AiButtonVariant.Primary,
                        size = AiButtonSize.L,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                error != null -> {
                    AiInlineAlert(
                        text = error,
                        tone = com.palmzzu.app.ui.components.ai.AiAlertTone.Error,
                        title = "提炼失败",
                        actionLabel = "重试",
                        onAction = onGenerate,
                    )
                    if (summary != null) {
                        AiCard(contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp)) {
                            MarkdownText(markdown = summary, textStyle = AiType.AnswerBody)
                        }
                    }
                }
                summary != null -> {
                    AiCard(contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp)) {
                        MarkdownText(markdown = summary, textStyle = AiType.AnswerBody)
                    }
                }
                else -> {
                    AiEmptyState(
                        title = "还没有生成摘要",
                        description = "点下方「重新生成」开始提炼。",
                        mark = { AiMarkPool(size = 56.dp) { AiSparkMark(size = 24.dp) } },
                    )
                }
            }
            if (summary != null && !loading) {
                Text(
                    text = "由 ${model.ifBlank { "AI" }} 生成，可能有误；具体以官网原文为准。",
                    style = AiType.Caption,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AiButton(
                text = "重新生成",
                onClick = onGenerate,
                variant = AiButtonVariant.Tonal,
                enabled = configured && !loading,
                loading = loading,
                modifier = Modifier.weight(1f),
            )
            AiButton(
                text = "打开原文",
                onClick = onOpenOriginal,
                variant = AiButtonVariant.Primary,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** DUI-1.0 列表顶栏「AI 速览」弹层；与旧 AUI 弹层同参数、同状态机。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NewsAiOverviewDuiSheet(
    overview: NewsAiOverviewUi,
    articles: List<NewsArticle>,
    currentFilterKey: String,
    configured: Boolean,
    onRegenerate: () -> Unit,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    val newCount = if (overview.text != null) overviewNewCount(overview.feedIds, articles) else 0
    val filterStale = isOverviewFilterStale(overview, currentFilterKey)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var settingsClosing by remember { mutableStateOf(false) }
    val closeToSettings: () -> Unit = {
        if (!settingsClosing) {
            settingsClosing = true
            scope.launch {
                sheetState.hide()
                onOpenSettings()
            }
        }
    }
    val scheme = MaterialTheme.colorScheme
    AiSheet(onDismissRequest = onDismiss, sheetState = sheetState) { dismiss ->
        DuiAiSheetHeader(
            title = "AI 速览",
            status = duiOverviewStatus(overview, newCount, filterStale),
            onClose = dismiss,
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .heightIn(max = 480.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(AiSpacing.Md),
        ) {
            if (filterStale) {
                AiInlineAlert(
                    text = "当前筛选或排序已变化，这份速览对应的是旧列表。",
                    tone = com.palmzzu.app.ui.components.ai.AiAlertTone.Caution,
                )
            } else if (newCount > 0 && !overview.loading) {
                AiInlineAlert(
                    text = "生成后列表又新增了 $newCount 条资讯，可以更新速览。",
                    tone = com.palmzzu.app.ui.components.ai.AiAlertTone.Info,
                )
            }
            when {
                overview.loading -> {
                    DuiAiSheetSkeleton()
                }
                !configured -> {
                    AiEmptyState(
                        title = "还没有配置 AI 服务",
                        description = "配置 OpenAI 兼容的摘要服务后，可以把当前列表提炼成今日速览。",
                        mark = { AiMarkPool(size = 56.dp) { AiSparkMark(size = 24.dp) } },
                    )
                    AiButton(
                        text = "去配置 AI 服务",
                        onClick = closeToSettings,
                        variant = AiButtonVariant.Primary,
                        size = AiButtonSize.L,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                overview.error != null -> {
                    AiInlineAlert(
                        text = overview.error,
                        tone = com.palmzzu.app.ui.components.ai.AiAlertTone.Error,
                        title = "速览生成失败",
                        actionLabel = "重试",
                        onAction = onRegenerate,
                    )
                    if (overview.text != null) {
                        AiCard(contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp)) {
                            MarkdownText(markdown = overview.text, textStyle = AiType.AnswerBody)
                        }
                    }
                }
                overview.text != null -> {
                    AiCard(contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp)) {
                        MarkdownText(markdown = overview.text, textStyle = AiType.AnswerBody)
                    }
                }
                else -> {
                    AiEmptyState(
                        title = "正在准备速览",
                        description = "生成完成后会在这里展示当前列表的重点。",
                        mark = { AiMarkPool(size = 56.dp) { AiSparkMark(size = 24.dp) } },
                    )
                }
            }
            if (overview.text != null && !overview.loading) {
                Text(
                    text = "由 ${overview.model.ifBlank { "AI" }} 生成，可能有误；以官网原文为准。",
                    style = AiType.Caption,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
        val actionText = when {
            filterStale -> "更新速览"
            newCount > 0 -> "更新速览（+$newCount）"
            else -> "重新生成"
        }
        AiButton(
            text = actionText,
            onClick = onRegenerate,
            variant = AiButtonVariant.Primary,
            size = AiButtonSize.L,
            enabled = configured && !overview.loading,
            loading = overview.loading,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
        )
    }
}