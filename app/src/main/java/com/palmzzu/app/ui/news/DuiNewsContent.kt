package com.palmzzu.app.ui.news

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Article
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.palmzzu.app.domain.news.NewsArticle
import com.palmzzu.app.domain.news.NewsFeedFilter
import com.palmzzu.app.domain.news.NewsSortMode
import com.palmzzu.app.domain.news.NewsTopic
import com.palmzzu.app.ui.components.RelativeTime
import com.palmzzu.app.ui.components.ai.AiButton
import com.palmzzu.app.ui.components.ai.AiButtonSize
import com.palmzzu.app.ui.components.ai.AiButtonVariant
import com.palmzzu.app.ui.components.ai.AiCard
import com.palmzzu.app.ui.components.ai.AiChip
import com.palmzzu.app.ui.components.ai.AiEmptyState
import com.palmzzu.app.ui.components.ai.AiHeroCard
import com.palmzzu.app.ui.components.ai.AiInlineAlert
import com.palmzzu.app.ui.components.ai.AiMarkPool
import com.palmzzu.app.ui.components.ai.AiSheet
import com.palmzzu.app.ui.components.ai.AiSkeleton
import com.palmzzu.app.ui.components.ai.AiSwitchRow
import com.palmzzu.app.ui.components.ai.AiAlertTone
import com.palmzzu.app.ui.components.dui.DuiCentered
import com.palmzzu.app.ui.components.dui.DuiFilterChip
import com.palmzzu.app.ui.components.dui.DuiPage
import com.palmzzu.app.ui.components.dui.DuiRing72
import com.palmzzu.app.ui.components.dui.DuiStatusChip
import com.palmzzu.app.ui.components.dui.DuiStatTone
import com.palmzzu.app.ui.components.dui.DuiTopBar
import com.palmzzu.app.ui.components.dui.DuiTopBarAction
import com.palmzzu.app.ui.theme.AiSize
import com.palmzzu.app.ui.theme.AiSpacing
import com.palmzzu.app.ui.theme.AiType
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope

private const val DUI_NEWS_MAX_WIDTH = 720
private const val DUI_SLOW_HINT_MS = 4000L

@Composable
internal fun DuiNewsScreen(
    state: NewsUiState,
    onToggleTopic: (NewsTopic) -> Unit,
    onOnlyFollowedChange: (Boolean) -> Unit,
    onSortModeChange: (NewsSortMode) -> Unit,
    onRefresh: () -> Unit,
    onApplyPending: () -> Unit,
    onOpenArticle: (NewsArticle) -> Unit,
    onOpenOriginal: (NewsArticle) -> Unit,
    onBack: (() -> Unit)? = null,
    onResetFilters: () -> Unit = {},
    onClearFilters: () -> Unit = {},
    aiOverview: NewsAiOverviewUi = NewsAiOverviewUi(),
    aiOverviewOpen: Boolean = false,
    aiOverviewFilterKey: String = "",
    aiConfigured: Boolean = false,
    onAiOverview: () -> Unit = {},
    onRegenerateAiOverview: () -> Unit = {},
    onOpenAiSettings: () -> Unit = {},
    onDismissAiOverview: () -> Unit = {},
    isTab: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    var showFilters by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    var scrollToTopWhenApplied by remember { mutableStateOf(false) }
    var previousFilter by remember { mutableStateOf<NewsFeedFilter?>(null) }

    LaunchedEffect(state.filter) {
        val previous = previousFilter
        previousFilter = state.filter
        if (previous != null && previous != state.filter) {
            withFrameNanos { }
            listState.scrollToItem(0)
        }
    }
    LaunchedEffect(state.pendingCount) {
        if (scrollToTopWhenApplied && state.pendingCount == 0) {
            withFrameNanos { }
            withFrameNanos { }
            listState.animateScrollToItem(0)
            scrollToTopWhenApplied = false
        }
    }
    val collapsed = listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 8

    DuiPage(
        modifier = modifier,
        topBar = {
            DuiTopBar(
                title = "资讯雷达",
                onBack = onBack,
                collapsedOverride = collapsed,
                actions = {
                    AiButton(
                        text = "AI 速览",
                        onClick = onAiOverview,
                        variant = AiButtonVariant.Ghost,
                        size = AiButtonSize.M,
                        loading = aiOverview.loading,
                        leadingIcon = if (aiOverview.loading) null else Icons.Filled.AutoAwesome,
                    )
                    if (state.refreshing) {
                        Box(
                            modifier = Modifier.size(AiSize.Touch),
                            contentAlignment = Alignment.Center,
                        ) {
                            DuiRing72(size = 18.dp)
                        }
                    } else {
                        DuiTopBarAction(
                            icon = Icons.Filled.Refresh,
                            contentDescription = "刷新",
                            onClick = onRefresh,
                        )
                    }
                },
            )
        },
    ) { inner ->
        DuiCentered(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner),
            maxWidth = DUI_NEWS_MAX_WIDTH.dp,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DuiFilterChip(
                    text = "筛选",
                    selected = state.filter.isActive,
                    onClick = { showFilters = true },
                    leadingIcon = Icons.Filled.Tune,
                )
                Spacer(Modifier.weight(1f))
                val status = when {
                    state.refreshing && state.lastUpdated != null -> "更新中…"
                    state.lastUpdated != null -> "更新于 ${RelativeTime.ago(state.lastUpdated)}"
                    state.refreshing -> "加载中…"
                    else -> ""
                }
                if (status.isNotBlank()) {
                    Text(
                        text = status,
                        style = AiType.Caption,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
            state.error?.takeIf { it.isNotBlank() }?.let { message ->
                AiInlineAlert(
                    text = message,
                    title = if (state.articles.isEmpty()) "资讯加载失败" else "暂时无法获取最新资讯",
                    tone = AiAlertTone.Error,
                    actionLabel = "重试",
                    onAction = onRefresh,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        top = 4.dp,
                        bottom = if (isTab) AiSize.DockClearance + 8.dp else 24.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (state.articles.isEmpty()) {
                        item {
                            val filtered = state.filter.onlyFollowed && state.filter.topics.isNotEmpty()
                            AiEmptyState(
                                title = when {
                                    state.refreshing -> "正在读取校园公开资讯…"
                                    filtered -> "当前关注内容暂无资讯"
                                    else -> "暂无资讯"
                                },
                                description = when {
                                    state.refreshing -> null
                                    !state.error.isNullOrBlank() -> "请检查网络后重试，或稍后再来查看。"
                                    filtered -> "可更换关注主题，或清除筛选查看全部资讯。"
                                    else -> "还没有可显示的公开资讯，可点击刷新重试。"
                                },
                                mark = {
                                    AiMarkPool(size = 56.dp) {
                                        Icon(
                                            imageVector = Icons.Filled.Article,
                                            contentDescription = null,
                                            tint = scheme.primary,
                                            modifier = Modifier.size(24.dp),
                                        )
                                    }
                                },
                                action = {
                                    if (state.refreshing) {
                                        DuiRing72(size = 20.dp)
                                    } else if (filtered) {
                                        AiButton(
                                            text = "清除筛选",
                                            onClick = onClearFilters,
                                            variant = AiButtonVariant.Tonal,
                                        )
                                    } else {
                                        AiButton(
                                            text = "刷新",
                                            onClick = onRefresh,
                                            variant = AiButtonVariant.Primary,
                                        )
                                    }
                                },
                            )
                        }
                    } else {
                        items(state.articles, key = { it.id }) { article ->
                            DuiNewsArticleCard(
                                article = article,
                                onOpenArticle = { onOpenArticle(article) },
                                onOpenOriginal = { onOpenOriginal(article) },
                            )
                        }
                    }
                }
                if (state.pendingCount > 0) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 8.dp),
                    ) {
                        AiButton(
                            text = "有新新闻 · ${state.pendingCount} 条",
                            onClick = {
                                scrollToTopWhenApplied = true
                                onApplyPending()
                            },
                            variant = AiButtonVariant.Primary,
                            size = AiButtonSize.M,
                            leadingIcon = Icons.Filled.ArrowUpward,
                        )
                    }
                }
            }
        }
    }

    if (showFilters) {
        DuiNewsFilterSheet(
            filter = state.filter,
            onToggleTopic = onToggleTopic,
            onOnlyFollowedChange = onOnlyFollowedChange,
            onSortModeChange = onSortModeChange,
            onReset = onResetFilters,
            onDismiss = { showFilters = false },
        )
    }
    if (aiOverviewOpen) {
        NewsAiOverviewDuiSheet(
            overview = aiOverview,
            articles = state.articles,
            currentFilterKey = aiOverviewFilterKey,
            configured = aiConfigured,
            onRegenerate = onRegenerateAiOverview,
            onOpenSettings = onOpenAiSettings,
            onDismiss = onDismissAiOverview,
        )
    }
    }

@Composable
private fun DuiNewsArticleCard(
    article: NewsArticle,
    onOpenArticle: () -> Unit,
    onOpenOriginal: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    AiCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onOpenArticle,
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            DuiStatusChip(
                text = "匹配 ${article.matchScore.coerceIn(0, 100)}",
                tone = DuiStatTone.Neutral,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = listOf(
                    article.category.label,
                    article.publisher.ifBlank { article.section.label },
                    article.publishedAt,
                ).filter { it.isNotBlank() }.joinToString(" · "),
                style = AiType.Caption,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = article.title,
            style = AiType.CardTitle.copy(fontSize = 15.sp, lineHeight = 21.sp),
            color = scheme.onSurface,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = article.excerpt.ifBlank { "打开查看官网原文与本地要点" },
            style = AiType.Body,
            color = scheme.onSurfaceVariant,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        article.matchReasons.firstOrNull { it.isNotBlank() }?.let { reason ->
            Text(
                text = reason,
                style = AiType.Caption,
                color = scheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AiButton(
                text = "本地要点",
                onClick = onOpenArticle,
                variant = AiButtonVariant.Ghost,
                size = AiButtonSize.S,
            )
            Spacer(Modifier.width(4.dp))
            AiButton(
                text = "原文",
                onClick = onOpenOriginal,
                variant = AiButtonVariant.Ghost,
                size = AiButtonSize.S,
                enabled = article.url.isNotBlank(),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun DuiNewsFilterSheet(
    filter: NewsFeedFilter,
    onToggleTopic: (NewsTopic) -> Unit,
    onOnlyFollowedChange: (Boolean) -> Unit,
    onSortModeChange: (NewsSortMode) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    AiSheet(onDismissRequest = onDismiss, sheetState = sheetState) { dismiss ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(AiSpacing.Md),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("筛选", style = AiType.SheetTitle, color = scheme.onSurface)
                Spacer(Modifier.weight(1f))
                AiButton(
                    text = "重置",
                    onClick = onReset,
                    variant = AiButtonVariant.Ghost,
                    size = AiButtonSize.S,
                )
            }
            Text("排序方式", style = AiType.SectionTitle, color = scheme.primary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NewsSortMode.entries.forEach { mode ->
                    val enabled = mode != NewsSortMode.RELEVANCE || filter.canPrioritizeFollowed
                    DuiFilterChip(
                        text = mode.label,
                        selected = filter.effectiveSortMode == mode,
                        onClick = { onSortModeChange(mode) },
                        enabled = enabled,
                    )
                }
            }
            if (!filter.canPrioritizeFollowed) {
                Text(
                    text = "选择关注主题后可使用「关注优先」。",
                    style = AiType.Caption,
                    color = scheme.onSurfaceVariant,
                )
            }
            Text("关注内容", style = AiType.SectionTitle, color = scheme.primary)
            Text(
                text = "选择你关心的主题，可多选。",
                style = AiType.Caption,
                color = scheme.onSurfaceVariant,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                NewsTopic.entries.forEach { topic ->
                    DuiFilterChip(
                        text = topic.label,
                        selected = topic in filter.topics,
                        onClick = { onToggleTopic(topic) },
                    )
                }
            }
            AiSwitchRow(
                title = "只看关注内容",
                checked = filter.onlyFollowed,
                onCheckedChange = onOnlyFollowedChange,
                subtitle = when {
                    filter.topics.isEmpty() -> "未选主题时显示全部资讯"
                    filter.onlyFollowed -> "隐藏无关资讯，只显示所选主题"
                    filter.effectiveSortMode == NewsSortMode.RELEVANCE -> "相关资讯优先，其他资讯仍然保留"
                    else -> "按发布时间排列，严格筛选仍可单独开启"
                },
            )
            AiButton(
                text = "完成",
                onClick = dismiss,
                variant = AiButtonVariant.Primary,
                size = AiButtonSize.L,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DuiNewsDetailScreen(
    article: NewsArticle,
    loading: Boolean = false,
    error: String? = null,
    aiLoading: Boolean = false,
    onOpenAi: () -> Unit = {},
    onRetryDetail: () -> Unit = {},
    onBack: () -> Unit,
    onOpenOriginal: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val scrollState = rememberScrollState()
    var slow by remember(article.id) { mutableStateOf(false) }
    LaunchedEffect(article.id, loading) {
        slow = false
        if (loading) {
            delay(DUI_SLOW_HINT_MS)
            slow = true
        }
    }
    val paragraphs = remember(article.body) {
        article.body
            .split(Regex("\\r?\\n\\s*\\r?\\n"))
            .flatMap { block -> if (block.contains('\n')) block.lines() else listOf(block) }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
    }

    DuiPage(
        modifier = modifier,
        topBar = {
            DuiTopBar(
                title = "资讯详情",
                onBack = onBack,
                scrollState = scrollState,
            )
        },
    ) { inner ->
        DuiCentered(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner)
                .verticalScroll(scrollState)
                .padding(top = 6.dp, bottom = 28.dp),
            maxWidth = DUI_NEWS_MAX_WIDTH.dp,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AiHeroCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = listOf(
                            article.section.label,
                            article.publisher.ifBlank { "校园官网" },
                            article.publishedAt,
                            article.category.label,
                        ).filter { it.isNotBlank() }.joinToString(" · "),
                        style = AiType.Caption,
                        color = scheme.onSurfaceVariant,
                    )
                    Text(
                        text = article.title,
                        style = AiType.Hero,
                        color = scheme.onSurface,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AiButton(
                            text = "打开官网原文",
                            onClick = { onOpenOriginal(article.url) },
                            variant = AiButtonVariant.Primary,
                            enabled = article.url.isNotBlank(),
                        )
                        AiButton(
                            text = "AI 提炼",
                            onClick = onOpenAi,
                            variant = AiButtonVariant.Tonal,
                            enabled = canOpenAiDetail(loading, article.body),
                            loading = aiLoading,
                            leadingIcon = if (aiLoading) null else Icons.Filled.AutoAwesome,
                        )
                    }
                    if (loading && article.body.isBlank()) {
                        Text(
                            text = "正文加载中，完成后才能生成 AI 提炼",
                            style = AiType.Caption,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }

                if (loading && article.body.isBlank()) {
                    AiCard(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            DuiRing72(size = 18.dp)
                            Text("正在加载正文…", style = AiType.Meta, color = scheme.onSurfaceVariant)
                        }
                        AiSkeleton(height = 12.dp)
                        AiSkeleton(height = 12.dp, width = 260.dp)
                        AiSkeleton(height = 12.dp, width = 200.dp)
                        article.excerpt.takeIf { it.isNotBlank() }?.let { excerpt ->
                            Text(text = excerpt, style = AiType.Body, color = scheme.onSurface)
                            Text(
                                text = "先显示列表摘要，完整正文加载完成后替换",
                                style = AiType.Caption,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                        if (slow) {
                            Text(
                                text = "官网响应较慢，可以先读上面的摘要，或点「打开官网原文」。",
                                style = AiType.Caption,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                error?.takeIf { it.isNotBlank() }?.let { message ->
                    AiInlineAlert(
                        text = message,
                        title = if (article.body.isBlank()) "正文加载失败" else "暂时无法更新，已保留已有正文",
                        tone = AiAlertTone.Error,
                        actionLabel = "重试",
                        onAction = onRetryDetail,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                if (article.keyPoints.isNotEmpty() || !article.eventDate.isNullOrBlank() ||
                    !article.eventPlace.isNullOrBlank()
                ) {
                    AiCard(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("本地要点", style = AiType.SectionTitle, color = scheme.primary)
                        article.eventDate?.takeIf { it.isNotBlank() }?.let { value ->
                            Row {
                                Text(
                                    text = "活动时间",
                                    style = AiType.Meta,
                                    color = scheme.onSurfaceVariant,
                                    modifier = Modifier.width(72.dp),
                                )
                                Text(text = value, style = AiType.Body, color = scheme.onSurface)
                            }
                        }
                        article.eventPlace?.takeIf { it.isNotBlank() }?.let { value ->
                            Row {
                                Text(
                                    text = "活动地点",
                                    style = AiType.Meta,
                                    color = scheme.onSurfaceVariant,
                                    modifier = Modifier.width(72.dp),
                                )
                                Text(text = value, style = AiType.Body, color = scheme.onSurface)
                            }
                        }
                        article.keyPoints.forEach { point ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("•", style = AiType.Body, color = scheme.primary)
                                Text(text = point, style = AiType.Body, color = scheme.onSurface)
                            }
                        }
                    }
                }

                AiCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("正文", style = AiType.SectionTitle, color = scheme.primary)
                    when {
                        paragraphs.isNotEmpty() -> paragraphs.forEach { paragraph ->
                            Text(text = paragraph, style = AiType.AnswerBody, color = scheme.onSurface)
                        }
                        loading -> Unit
                        !error.isNullOrBlank() -> Text(
                            text = "可点击「打开官网原文」阅读完整内容。",
                            style = AiType.Body,
                            color = scheme.onSurfaceVariant,
                        )
                        else -> Text(
                            text = article.excerpt.ifBlank { "暂未获取到正文，可打开官网原文查看。" },
                            style = AiType.Body,
                            color = scheme.onSurface,
                        )
                    }
                }
            }
        }
    }
}