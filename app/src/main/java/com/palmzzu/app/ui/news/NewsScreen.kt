package com.palmzzu.app.ui.news

import android.content.res.Configuration
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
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
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.palmzzu.app.domain.news.NewsArticle
import com.palmzzu.app.domain.news.NewsCategory
import com.palmzzu.app.domain.news.NewsFeedFilter
import com.palmzzu.app.domain.news.NewsSection
import com.palmzzu.app.domain.news.NewsSortMode
import com.palmzzu.app.domain.news.NewsTopic
import com.palmzzu.app.ui.components.AuiChip
import com.palmzzu.app.ui.components.AuiTopBar
import com.palmzzu.app.ui.components.AuiTopBarAction
import com.palmzzu.app.ui.components.AuiType
import com.palmzzu.app.ui.components.GlassCard
import com.palmzzu.app.ui.components.LocalMotionScale
import com.palmzzu.app.ui.components.RelativeTime
import com.palmzzu.app.ui.components.StatusPill
import com.palmzzu.app.ui.components.motionTween
import com.palmzzu.app.ui.components.rememberSheetDismiss
import com.palmzzu.app.ui.nav.DOCK_CLEARANCE
import com.palmzzu.app.ui.theme.AuiSize
import com.palmzzu.app.ui.theme.LocalDuiTheme
import com.palmzzu.app.ui.theme.PalmZZUTheme

/** 列表页只依赖这份不可变快照，可直接由 StateFlow 收集后传入。 */
data class NewsUiState(
    val articles: List<NewsArticle> = emptyList(),
    val refreshing: Boolean = false,
    val error: String? = null,
    val lastUpdated: Long? = null,
    val filter: NewsFeedFilter = NewsFeedFilter(),
    /** 后台已经拉到、但用户还没点「有新新闻」的条数 */
    val pendingCount: Int = 0,
    /** 当前列表是否来自上次缓存 */
    val usingCache: Boolean = false,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewsScreen(
    state: NewsUiState,
    onToggleTopic: (NewsTopic) -> Unit,
    onOnlyFollowedChange: (Boolean) -> Unit,
    onSortModeChange: (NewsSortMode) -> Unit,
    onRefresh: () -> Unit,
    onApplyPending: () -> Unit,
    onOpenArticle: (NewsArticle) -> Unit,
    onOpenOriginal: (NewsArticle) -> Unit,
    /** null = 底栏 tab 模式，不显示返回箭头 */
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
    if (LocalDuiTheme) {
        DuiNewsScreen(
            state = state,
            onToggleTopic = onToggleTopic,
            onOnlyFollowedChange = onOnlyFollowedChange,
            onSortModeChange = onSortModeChange,
            onRefresh = onRefresh,
            onApplyPending = onApplyPending,
            onOpenArticle = onOpenArticle,
            onOpenOriginal = onOpenOriginal,
            onBack = onBack,
            onResetFilters = onResetFilters,
            onClearFilters = onClearFilters,
            aiOverview = aiOverview,
            aiOverviewOpen = aiOverviewOpen,
            aiOverviewFilterKey = aiOverviewFilterKey,
            aiConfigured = aiConfigured,
            onAiOverview = onAiOverview,
            onRegenerateAiOverview = onRegenerateAiOverview,
            onOpenAiSettings = onOpenAiSettings,
            onDismissAiOverview = onDismissAiOverview,
            isTab = isTab,
            modifier = modifier,
        )
        return
    }
    var showFilters by remember { mutableStateOf(false) }
    val motionScale = LocalMotionScale.current
    // 用户点「有新新闻」后，等新列表真正落位再滚到顶部；先滚会让旧列表锚点
    // 把顶部新卡片顶到屏幕外。
    var scrollToTopWhenApplied by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    // 筛选条件实际变化后回到顶部；首次进入或单纯重组不改变用户当前位置。
    var previousFilter by remember { mutableStateOf<NewsFeedFilter?>(null) }
    LaunchedEffect(state.filter) {
        val previous = previousFilter
        previousFilter = state.filter
        if (previous != null && previous != state.filter) {
            withFrameNanos { }
            listState.scrollToItem(0)
        }
    }

    // 首屏（缓存或第一次拉取）不播放入场动画；等第一个列表落位一帧后再开启，
    // 之后的刷新、点「有新新闻」才有淡入/上移。
    var animateItems by remember { mutableStateOf(false) }
    LaunchedEffect(state.articles.isNotEmpty()) {
        if (state.articles.isNotEmpty() && !animateItems) {
            withFrameNanos { }
            animateItems = true
        }
    }

    // 弹层退出动画期间 pendingCount 已经归零，用最后一次非零值保持文案不闪。
    var lastPendingCount by remember { mutableIntStateOf(0) }
    SideEffect {
        if (state.pendingCount > 0) lastPendingCount = state.pendingCount
    }

    LaunchedEffect(state.pendingCount) {
        if (scrollToTopWhenApplied && state.pendingCount == 0) {
            // 等两帧：第一帧让新列表完成组合与 measure，第二帧再滚；
            // 立刻滚会被 LazyColumn「保持当前首项」的锚定逻辑抵消（新卡片藏在上面）。
            // 注意 flag 必须最后复位：它参与重组，提前复位会取消这个滚动协程。
            withFrameNanos { }
            withFrameNanos { }
            listState.animateScrollToItem(0)
            scrollToTopWhenApplied = false
        }
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            AuiTopBar(
                titleContent = {
                    Column {
                        Text("资讯雷达", style = AuiType.PageTitle)
                        Text(
                            text = "校园官网 · 公开资讯",
                            style = AuiType.Micro,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                onBack = onBack,
                actions = {
                    TextButton(
                        onClick = onAiOverview,
                        modifier = Modifier.defaultMinSize(minHeight = AuiSize.Touch),
                    ) {
                        if (aiOverview.loading) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(
                                Icons.Filled.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("AI 速览", style = AuiType.Meta)
                        }
                    }
                    if (state.refreshing) {
                        Box(Modifier.size(AuiSize.Touch), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        }
                    } else {
                        AuiTopBarAction(
                            icon = Icons.Filled.Refresh,
                            contentDescription = "刷新",
                            onClick = onRefresh,
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            NewsFilterBar(
                filterActive = state.filter.isActive,
                lastUpdated = state.lastUpdated,
                refreshing = state.refreshing,
                onOpenFilters = { showFilters = true },
            )
            // 错误提示固定在列表外：如果放在 LazyColumn 顶部，从缓存进入后
            // 列表会把当前首项锚住，提示就被顶到屏幕上方看不见了（真机复现）。
            state.error?.takeIf { it.isNotBlank() }?.let { message ->
                GlassCard(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 4.dp),
                ) {
                    Column(
                        Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            text = if (state.articles.isEmpty()) {
                                "资讯加载失败"
                            } else {
                                "暂时无法获取最新资讯"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.error,
                        )
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Box(Modifier.fillMaxWidth().weight(1f)) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    // tab 模式下内容从悬浮 dock 底下穿过，需要留出尾部余量；
                    // 非 tab（预览或旧入口）按普通全屏页处理。
                    contentPadding = PaddingValues(
                        top = 8.dp,
                        bottom = if (isTab) DOCK_CLEARANCE else 24.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (state.articles.isEmpty()) {
                        item {
                            NewsEmptyContent(
                                refreshing = state.refreshing,
                                hasError = !state.error.isNullOrBlank(),
                                filtered = state.filter.onlyFollowed && state.filter.topics.isNotEmpty(),
                                onRefresh = onRefresh,
                                onClearFilters = onClearFilters,
                            )
                        }
                    } else {
                        items(state.articles, key = { it.id }) { article ->
                            NewsArticleCard(
                                article = article,
                                onOpenArticle = { onOpenArticle(article) },
                                onOpenOriginal = { onOpenOriginal(article) },
                                modifier = Modifier
                                    .padding(horizontal = 16.dp)
                                    // key + animateItem：新卡片淡入，旧卡片平滑让位。
                                    .then(if (animateItems) Modifier.animateItem() else Modifier),
                            )
                        }
                    }
                }

                androidx.compose.animation.AnimatedVisibility(
                    visible = state.pendingCount > 0,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 8.dp),
                    enter = slideInVertically(motionTween(200, motionScale)) { -it } +
                        fadeIn(motionTween(200, motionScale)),
                    exit = slideOutVertically(motionTween(160, motionScale)) { -it } +
                        fadeOut(motionTween(160, motionScale)),
                ) {
                    NewNewsPill(
                        count = lastPendingCount,
                        onClick = {
                            scrollToTopWhenApplied = true
                            onApplyPending()
                        },
                    )
                }
            }
        }
    }

    if (showFilters) {
        NewsFilterSheet(
            filter = state.filter,
            onToggleTopic = onToggleTopic,
            onOnlyFollowedChange = onOnlyFollowedChange,
            onSortModeChange = onSortModeChange,
            onReset = onResetFilters,
            onDismiss = { showFilters = false },
        )
    }

    if (aiOverviewOpen) {
        NewsAiOverviewSheet(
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

/** 顶部固定条：只留一个「筛选」入口 + 更新时间，兴趣/分类都收进弹层。 */
@Composable
private fun NewsFilterBar(
    filterActive: Boolean,
    lastUpdated: Long?,
    refreshing: Boolean,
    onOpenFilters: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AuiChip(
            text = "筛选",
            selected = filterActive,
            onClick = onOpenFilters,
            leading = {
                Icon(
                    Icons.Filled.Tune,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
            },
        )
        Spacer(Modifier.weight(1f))
        val status = when {
            refreshing && lastUpdated != null -> "更新中…"
            lastUpdated != null -> "更新于 ${RelativeTime.ago(lastUpdated)}"
            refreshing -> "加载中…"
            else -> ""
        }
        if (status.isNotEmpty()) {
            Text(
                text = status,
                style = AuiType.Meta,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 统一关注主题；默认优先推荐，用户显式开启后才隐藏其他资讯。 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun NewsFilterSheet(
    filter: NewsFeedFilter,
    onToggleTopic: (NewsTopic) -> Unit,
    onOnlyFollowedChange: (Boolean) -> Unit,
    onSortModeChange: (NewsSortMode) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    // 筛选内容比半屏高：直接全展开，避免用户还要再上滑才看得到开关和「完成」。
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    // 「完成」按钮也要播退场：先 hide 再清父状态；手势/遮罩/返回由 M3 自己 hide 后回调。
    val closeSheet = rememberSheetDismiss(sheetState, onDismiss)

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("筛选", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onReset) { Text("重置") }
            }
            Text(
                "排序方式",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NewsSortMode.entries.forEach { mode ->
                    FilterChip(
                        selected = filter.effectiveSortMode == mode,
                        onClick = { onSortModeChange(mode) },
                        label = { Text(mode.label) },
                        enabled = mode != NewsSortMode.RELEVANCE || filter.canPrioritizeFollowed,
                        modifier = Modifier.height(36.dp),
                    )
                }
            }
            if (!filter.canPrioritizeFollowed) {
                Text(
                    "选择关注主题后可使用「关注优先」。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                "关注内容",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 4.dp),
            )
            Text(
                "选择你关心的主题，可多选。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                NewsTopic.entries.forEach { topic ->
                    FilterChip(
                        selected = topic in filter.topics,
                        onClick = { onToggleTopic(topic) },
                        label = { Text(topic.label) },
                        modifier = Modifier.height(36.dp),
                    )
                }
            }
            Surface(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("只看关注内容", style = MaterialTheme.typography.titleSmall)
                        Text(
                            if (filter.topics.isEmpty()) {
                                "未选主题时显示全部资讯"
                            } else if (filter.onlyFollowed) {
                                "隐藏无关资讯，只显示所选主题"
                            } else if (filter.effectiveSortMode == NewsSortMode.RELEVANCE) {
                                "相关资讯优先，其他资讯仍然保留"
                            } else {
                                "按发布时间排列，严格筛选仍可单独开启"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(checked = filter.onlyFollowed, onCheckedChange = onOnlyFollowedChange)
                }
            }
            Button(
                onClick = closeSheet,
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            ) {
                Text("完成")
            }
        }
    }
}

/** 仿 X 的蓝色小胶囊：浮在列表顶部，点击才应用后台拉好的新列表。 */
@Composable
private fun NewNewsPill(
    count: Int,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        shadowElevation = 6.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Filled.ArrowUpward,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = "有新新闻 · $count 条",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun NewsEmptyContent(
    refreshing: Boolean,
    hasError: Boolean,
    filtered: Boolean,
    onRefresh: () -> Unit,
    onClearFilters: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (refreshing) {
            CircularProgressIndicator()
            Text(
                text = "正在读取校园公开资讯…",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Text(
                text = if (filtered) "当前关注内容暂无资讯" else "暂无资讯",
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = when {
                    hasError -> "请检查网络后重试，或稍后再来查看。"
                    filtered -> "可更换关注主题，或清除筛选查看全部资讯。"
                    else -> "还没有可显示的公开资讯，可点击刷新重试。"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (filtered) {
                OutlinedButton(onClick = onClearFilters) { Text("清除筛选") }
            } else {
                OutlinedButton(onClick = onRefresh) { Text("刷新") }
            }
        }
    }
}

@Composable
private fun NewsArticleCard(
    article: NewsArticle,
    onOpenArticle: () -> Unit,
    onOpenOriginal: () -> Unit,
    modifier: Modifier = Modifier,
) {
    GlassCard(modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenArticle).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusPill("匹配 ${article.matchScore.coerceIn(0, 100)}")
                Spacer(Modifier.width(8.dp))
                Text(
                    text = listOf(
                        article.category.label,
                        article.publisher.ifBlank { article.section.label },
                        article.publishedAt,
                    ).filter { it.isNotBlank() }.joinToString(" · "),
                    style = AuiType.Meta,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = article.title,
                style = AuiType.CardTitle,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = article.excerpt.ifBlank { "打开查看官网原文与本地要点" },
                style = AuiType.Body,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            article.matchReasons.firstOrNull { it.isNotBlank() }?.let { reason ->
                Text(
                    text = reason,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onOpenArticle) { Text("本地要点") }
                Spacer(Modifier.width(4.dp))
                TextButton(onClick = onOpenOriginal, enabled = article.url.isNotBlank()) {
                    Text("原文")
                }
            }
        }
    }
}

private val previewArticle = NewsArticle(
    id = "preview",
    title = "关于举办大学生创新竞赛校内选拔赛的通知",
    url = "https://www.zzu.edu.cn/",
    publishedAt = "2026-11-23",
    section = NewsSection.NOTICE,
    publisher = "教务处",
    excerpt = "现将校内选拔赛报名安排、作品要求与评审流程通知如下，请有意参赛的同学及时查看。",
    category = NewsCategory.COMPETITION,
    matchScore = 82,
    matchReasons = listOf("命中兴趣「学科竞赛」"),
    keyPoints = listOf("报名截止：11 月 30 日", "以团队形式提交作品"),
)

@Preview(name = "资讯雷达 · 浅色", showBackground = true)
@Preview(
    name = "资讯雷达 · 深色",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun NewsScreenPreview() {
    PalmZZUTheme {
        NewsScreen(
            state = NewsUiState(
                articles = listOf(previewArticle),
                lastUpdated = System.currentTimeMillis(),
                pendingCount = 3,
            ),
            onToggleTopic = {},
            onOnlyFollowedChange = {},
            onSortModeChange = {},
            onRefresh = {},
            onApplyPending = {},
            onOpenArticle = {},
            onOpenOriginal = {},
            onBack = {},
        )
    }
}
