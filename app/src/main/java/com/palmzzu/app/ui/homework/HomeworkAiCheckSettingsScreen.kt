package com.palmzzu.app.ui.homework

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.palmzzu.app.AppGraph
import com.palmzzu.app.domain.homework.AiCheckMode
import com.palmzzu.app.domain.homework.AiCheckSettings
import com.palmzzu.app.domain.homework.CheckMode
import com.palmzzu.app.domain.homework.HomeworkFab
import com.palmzzu.app.domain.homework.StarSheenStyle
import com.palmzzu.app.ui.components.AuiSwitchRow
import com.palmzzu.app.ui.components.AuiTopBar
import com.palmzzu.app.ui.components.GlassCard
import com.palmzzu.app.ui.components.LocalAppBackground
import com.palmzzu.app.ui.components.LocalMotionScale
import com.palmzzu.app.ui.components.PhotoBackgroundLayers
import com.palmzzu.app.ui.components.RoundSlider
import com.palmzzu.app.ui.components.motionTween
import com.palmzzu.app.ui.nav.BackGuard
import com.palmzzu.app.ui.nav.DOCK_CLEARANCE
import com.palmzzu.app.ui.theme.LocalDuiTheme
import kotlin.math.roundToInt

/**
 * 「搜题与检查」设置覆盖层：从作业页右上角 ⋮ 打开，原地盖在 WebView 上，不销毁当前作业页。
 *
 * 所有改动即点即存（模式/自动截题/解析强度立即写 DataStore，滑杆松手写悬浮球偏好）；
 * AUI 与 DUI 共用同一结构，顶栏走 [AuiTopBar] 自适应，卡片用会自适应的 [GlassCard]。
 */
@Composable
internal fun HomeworkAiCheckSettingsScreen(
    settings: AiCheckSettings,
    onSettingsChange: (AiCheckSettings) -> Unit,
    fab: HomeworkFab,
    onFabChange: (HomeworkFab) -> Unit,
    onFabCommit: () -> Unit,
    onBack: () -> Unit,
) {
    val aiConfig by AppGraph.aiProviderStore.config.collectAsStateWithLifecycle()
    val aiConfigured = aiConfig.configured
    val scrollState = rememberScrollState()
    val scheme = MaterialTheme.colorScheme

    BackHandler {
        if (BackGuard.allow()) onBack()
    }

    Box(Modifier.fillMaxSize()) {
        // 覆盖层先铺不透明底，避免下面的作业网页透出来；同时吃掉空白处点击不穿透到 WebView。
        val blocker = remember { MutableInteractionSource() }
        Box(
            Modifier
                .fillMaxSize()
                .background(scheme.surface)
                .clickable(
                    interactionSource = blocker,
                    indication = null,
                    onClick = {},
                ),
        )
        if (!LocalDuiTheme) {
            LocalAppBackground.current?.let { background ->
                PhotoBackgroundLayers(
                    image = background.image,
                    opacity = background.opacity,
                    blurDp = background.blurDp,
                    scrim = background.scrim,
                )
            }
        }
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                AuiTopBar(
                    title = "AI 检查设置",
                    onBack = onBack,
                )
            },
        ) { padding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.TopCenter,
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 720.dp)
                        .fillMaxWidth()
                        .verticalScroll(scrollState)
                        .padding(horizontal = 16.dp)
                        .padding(top = 4.dp, bottom = DOCK_CLEARANCE + 24.dp)
                        .testTag(HomeworkCheckTestTags.AI_SETTINGS_SCREEN),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "点悬浮球之后做什么，由这里的模式决定；选完立即生效并记住。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                    )

                    // ① 三种模式：默认 / 搜题 / 选择题
                    GlassCard(Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            SettingsSectionHeader(
                                title = "检查模式",
                                subtitle = "三选一，悬浮球会按当前模式工作；长按球仍是拖动位置。",
                            )
                            AiCheckModeTabs(
                                selected = settings.mode,
                                onSelect = { mode -> onSettingsChange(settings.copy(mode = mode)) },
                            )
                            Text(
                                text = settings.mode.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                    }

                    // ② 自动截题 + 简评/详解（G1 双行大胶囊）
                    GlassCard(Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            SettingsSectionHeader(
                                title = "检查选项",
                                subtitle = null,
                            )
                            AuiSwitchRow(
                                title = "题目自动截取",
                                subtitle = if (settings.autoCapture) {
                                    "点悬浮球自动截取当前题目；选择题会先预框供你核对，搜题直接出解析。"
                                } else {
                                    "手动截取：点悬浮球后先框选一道题再解答/解析，一屏多题也不会读错。"
                                },
                                checked = settings.autoCapture,
                                onCheckedChange = { checked ->
                                    onSettingsChange(settings.copy(autoCapture = checked))
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag(HomeworkCheckTestTags.AI_SETTINGS_AUTO_CAPTURE),
                            )
                            HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.55f))
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = "解析强度",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = scheme.onSurface,
                                )
                                CheckModeTabs(
                                    activeMode = settings.depth,
                                    enabled = true,
                                    onSelect = { depth ->
                                        onSettingsChange(settings.copy(depth = depth))
                                    },
                                    modeTagPrefix = HomeworkCheckTestTags.AI_SETTINGS_DEPTH_PREFIX,
                                )
                                Text(
                                    text = if (settings.depth == CheckMode.CONCISE) {
                                        "搜题默认「简评」，先给答案和最关键的两三步；想听透可随时在浮层里切详解。"
                                    } else {
                                        "已设为「详解」：每题会一步步讲清为什么；搜题浮层里也能随时切回简评。"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = scheme.onSurfaceVariant,
                                )
                            }
                            HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.55f))
                            // 解析完成态：四角星流光开关 + 光效 1 / 光效 2 方向切换
                            AuiSwitchRow(
                                title = "四角星流光",
                                subtitle = if (settings.starSheenEnabled) {
                                    "解析完成后，四角星上有一层淡淡的流光循环扫过。"
                                } else {
                                    "已关闭：解析完成后四角星保持静止，不播放流光。"
                                },
                                checked = settings.starSheenEnabled,
                                onCheckedChange = { checked ->
                                    onSettingsChange(settings.copy(starSheenEnabled = checked))
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag(HomeworkCheckTestTags.AI_SETTINGS_STAR_SHEEN),
                            )
                            StarSheenStyleTabs(
                                selected = settings.starSheenStyle,
                                enabled = settings.starSheenEnabled,
                                onSelect = { style ->
                                    onSettingsChange(settings.copy(starSheenStyle = style))
                                },
                            )
                            Text(
                                text = when {
                                    !settings.starSheenEnabled ->
                                        "流光已关闭；重新开启后会沿用这里选的光效。"
                                    settings.starSheenStyle == StarSheenStyle.FLOW_1 ->
                                        "光效 1：高光从右下角扫向左上角（原版）；光效 2 与它只有方向相反。"
                                    else ->
                                        "光效 2：高光从左上角扫向右下角，时长、亮度与循环节奏和光效 1 完全一致。"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                    }

                    // ③ 悬浮球外观：位置只靠长按拖动，这里给大小/不透明度
                    GlassCard(Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            SettingsSectionHeader(
                                title = "悬浮球",
                                subtitle = null,
                            )
                            Text(
                                text = "若要修改悬浮球的位置，请长按拖动它。",
                                style = MaterialTheme.typography.labelMedium,
                                color = scheme.onSurfaceVariant,
                            )
                            RoundSlider(
                                label = "大小",
                                valueText = "${fab.sizeDp.roundToInt()}dp",
                                value = fab.sizeDp,
                                range = HomeworkFab.MIN_SIZE_DP..HomeworkFab.MAX_SIZE_DP,
                                onValueChange = { size -> onFabChange(fab.resized(size)) },
                                onValueChangeFinished = onFabCommit,
                                modifier = Modifier.testTag(HomeworkCheckTestTags.AI_SETTINGS_SIZE),
                            )
                            RoundSlider(
                                label = "不透明度",
                                valueText = "${(fab.alpha * 100).roundToInt()}%",
                                value = fab.alpha,
                                range = HomeworkFab.MIN_ALPHA..HomeworkFab.MAX_ALPHA,
                                onValueChange = { alpha -> onFabChange(fab.faded(alpha)) },
                                onValueChangeFinished = onFabCommit,
                                modifier = Modifier.testTag(HomeworkCheckTestTags.AI_SETTINGS_ALPHA),
                            )
                        }
                    }

                    if (!aiConfigured) {
                        GlassCard(Modifier.fillMaxWidth()) {
                            Text(
                                text = "还没有配置 AI 服务：请先到「我的 → AI 服务设置」填好 API Key，搜题和选择题才能出结果。",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }
                    Text(
                        text = "截图只在本机与 AI 服务之间传输；考试页面会自动停用全部 AI 辅助。",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant.copy(alpha = 0.86f),
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionHeader(title: String, subtitle: String?) {
    val scheme = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = scheme.onSurface,
        )
        if (subtitle != null) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * 三模式大胶囊：和 G1「简评 / 详解」同一套视觉语言（全宽圆角轨道 + 滑动主题色药丸 + 双行主副标），
 * 三段等宽，选中段主标约 16.5sp、说明约 10.5sp，整段高度约 64dp，方便点按。
 */
@Composable
private fun AiCheckModeTabs(
    selected: AiCheckMode,
    onSelect: (AiCheckMode) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.surface.luminance() < 0.5f
    val motion = LocalMotionScale.current
    val shape = RoundedCornerShape(50)
    val selectedTop = lerp(scheme.primary, Color.White, 0.18f)
    val borderColor = if (dark) {
        Color.White.copy(alpha = 0.12f)
    } else {
        scheme.outlineVariant.copy(alpha = 0.55f)
    }
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(72.dp)
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(scheme.surfaceContainerHigh, scheme.surfaceContainerLow),
                ),
            )
            .border(1.dp, borderColor, shape)
            .padding(4.dp),
    ) {
        val segmentWidth = maxWidth / AiCheckMode.entries.size
        val indicatorOffset by animateDpAsState(
            targetValue = segmentWidth * selected.ordinal,
            animationSpec = motionTween(200, motion),
            label = "aiCheckModeIndicator",
        )
        Box(
            modifier = Modifier
                .offset { IntOffset(indicatorOffset.roundToPx(), 0) }
                .width(segmentWidth)
                .fillMaxHeight()
                .clip(shape)
                .background(Brush.verticalGradient(listOf(selectedTop, scheme.primary))),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .selectableGroup(),
        ) {
            AiCheckMode.entries.forEach { mode ->
                val isSelected = selected == mode
                val interaction = remember(mode) { MutableInteractionSource() }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(shape)
                        .selectable(
                            selected = isSelected,
                            role = Role.Tab,
                            interactionSource = interaction,
                            indication = null,
                            onClick = { onSelect(mode) },
                        )
                        .testTag(HomeworkCheckTestTags.AI_SETTINGS_MODE_PREFIX + mode.name.lowercase()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = mode.label,
                        color = if (isSelected) scheme.onPrimary else scheme.onSurface.copy(alpha = 0.92f),
                        fontSize = 16.5.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = mode.caption,
                        color = if (isSelected) {
                            scheme.onPrimary.copy(alpha = 0.78f)
                        } else {
                            scheme.onSurfaceVariant.copy(alpha = 0.78f)
                        },
                        fontSize = 10.5.sp,
                        lineHeight = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

/**
 * 「光效 1 / 光效 2」两段小胶囊：沿用检查模式/解析强度同一套视觉（全宽圆角轨道 + 滑动主题色药丸 + 双行主副标），
 * 比三模式胶囊矮一档（58dp）；流光总开关关闭时整条降透明度且不可点，但仍显示之前选中的光效。
 */
@Composable
private fun StarSheenStyleTabs(
    selected: StarSheenStyle,
    enabled: Boolean,
    onSelect: (StarSheenStyle) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.surface.luminance() < 0.5f
    val motion = LocalMotionScale.current
    val shape = RoundedCornerShape(50)
    val selectedTop = lerp(scheme.primary, Color.White, 0.18f)
    val borderColor = if (dark) {
        Color.White.copy(alpha = 0.12f)
    } else {
        scheme.outlineVariant.copy(alpha = 0.55f)
    }
    val rowAlpha = if (enabled) 1f else 0.45f
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(58.dp)
            .alpha(rowAlpha)
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(scheme.surfaceContainerHigh, scheme.surfaceContainerLow),
                ),
            )
            .border(1.dp, borderColor, shape)
            .padding(4.dp),
    ) {
        val segmentWidth = maxWidth / StarSheenStyle.entries.size
        val indicatorOffset by animateDpAsState(
            targetValue = segmentWidth * selected.ordinal,
            animationSpec = motionTween(200, motion),
            label = "starSheenStyleIndicator",
        )
        Box(
            modifier = Modifier
                .offset { IntOffset(indicatorOffset.roundToPx(), 0) }
                .width(segmentWidth)
                .fillMaxHeight()
                .clip(shape)
                .background(Brush.verticalGradient(listOf(selectedTop, scheme.primary))),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .selectableGroup(),
        ) {
            StarSheenStyle.entries.forEach { style ->
                val isSelected = selected == style
                val interaction = remember(style) { MutableInteractionSource() }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(shape)
                        .selectable(
                            selected = isSelected,
                            enabled = enabled,
                            role = Role.Tab,
                            interactionSource = interaction,
                            indication = null,
                            onClick = { onSelect(style) },
                        )
                        .testTag(HomeworkCheckTestTags.AI_SETTINGS_STAR_SHEEN_PREFIX + style.name.lowercase()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = style.label,
                        color = if (isSelected) scheme.onPrimary else scheme.onSurface.copy(alpha = 0.92f),
                        fontSize = 15.5.sp,
                        lineHeight = 19.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = style.caption,
                        color = if (isSelected) {
                            scheme.onPrimary.copy(alpha = 0.78f)
                        } else {
                            scheme.onSurfaceVariant.copy(alpha = 0.78f)
                        },
                        fontSize = 10.5.sp,
                        lineHeight = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}