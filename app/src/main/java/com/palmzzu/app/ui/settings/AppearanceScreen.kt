package com.palmzzu.app.ui.settings

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.palmzzu.app.ui.components.DescriptionText
import com.palmzzu.app.ui.components.GlassCard
import com.palmzzu.app.ui.components.HintText
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import com.palmzzu.app.ui.components.AuiColorSwatchGrid
import com.palmzzu.app.ui.components.AuiFilterChip
import com.palmzzu.app.ui.components.AuiTopBar
import com.palmzzu.app.ui.components.ai.AiSwitch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.palmzzu.app.AppGraph
import com.palmzzu.app.domain.AppTheme
import com.palmzzu.app.domain.DarkContrast
import com.palmzzu.app.domain.DarkMode
import com.palmzzu.app.domain.ThemePreset
import com.palmzzu.app.domain.UiPrefs
import com.palmzzu.app.domain.effectiveTheme
import com.palmzzu.app.ui.components.RoundSlider
import com.palmzzu.app.ui.schedule.ScheduleBackground
import com.palmzzu.app.ui.schedule.rememberScheduleBackground
import com.palmzzu.app.ui.theme.AiRadius
import com.palmzzu.app.ui.theme.AppBackground
import com.palmzzu.app.ui.theme.LocalDuiTheme
import com.palmzzu.app.ui.theme.MaterialYouScheme
import com.palmzzu.app.ui.theme.rememberAiColors
import com.palmzzu.app.ui.theme.rememberAppColorScheme
import com.palmzzu.app.ui.theme.rememberEffectiveDark
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.dynamicDarkColorScheme

/** 预设的中文名（放 UI 层，偏好存储里只存枚举） */
private fun ThemePreset.label(): String = when (this) {
    ThemePreset.DYNAMIC -> "跟随壁纸（动态取色）"
    ThemePreset.PURPLE -> "紫"
    ThemePreset.BLUE -> "蓝"
    ThemePreset.TEAL -> "青"
    ThemePreset.GREEN -> "绿"
    ThemePreset.AMBER -> "琥珀"
    ThemePreset.PINK -> "玫红"
    ThemePreset.GRAPHITE -> "石墨"
    ThemePreset.LAMP -> "掌灯色"
}

private fun DarkMode.label(): String = when (this) {
    DarkMode.SYSTEM -> "跟随系统"
    DarkMode.LIGHT -> "始终浅色"
    DarkMode.DARK -> "始终深色"
}

private fun DarkContrast.label(): String = when (this) {
    DarkContrast.STANDARD -> "标准"
    DarkContrast.MEDIUM -> "中"
    DarkContrast.HIGH -> "高"
}

class AppearanceViewModel : ViewModel() {

    private val store = AppGraph.uiPrefsStore

    private val _state = MutableStateFlow(UiPrefs())
    val state: StateFlow<UiPrefs> = _state.asStateFlow()

    init {
        viewModelScope.launch { store.flow.collect { _state.value = it } }
    }

    fun setPreset(preset: ThemePreset) {
        viewModelScope.launch { store.setThemePreset(preset) }
    }

    fun setAppTheme(theme: AppTheme) {
        viewModelScope.launch { store.setAppTheme(theme) }
    }

    fun setDarkMode(mode: DarkMode) {
        viewModelScope.launch { store.setDarkMode(mode) }
    }

    fun setDarkContrast(v: DarkContrast) {
        viewModelScope.launch { store.setDarkContrast(v) }
    }

    fun setDarkTinted(v: Boolean) {
        viewModelScope.launch { store.setDarkTinted(v) }
    }

    fun setShowDescriptions(v: Boolean) {
        viewModelScope.launch { store.setShowDescriptions(v) }
    }

    fun setDockPickupEnabled(v: Boolean) {
        viewModelScope.launch { store.setDockPickupEnabled(v) }
    }

    fun setAppBackgroundEnabled(v: Boolean) {
        viewModelScope.launch { store.setAppBackgroundEnabled(v) }
    }

    /** path 为 null = 回到内置织纹壁纸 */
    fun setAppBackgroundPath(path: String?) {
        viewModelScope.launch { store.setAppBackground(path) }
    }

    /** 内置背景明暗：LIGHT / DARK（AUTO = 跟随深浅色） */
    fun setAppBackgroundTone(tone: String) {
        viewModelScope.launch { store.setAppBackgroundTone(tone) }
    }

    fun setAppBgOpacity(v: Float) = viewModelScope.launch { store.setAppBgOpacity(v) }.let {}

    fun setAppBgBlur(v: Float) = viewModelScope.launch { store.setAppBgBlur(v) }.let {}

    fun setAppBgScrim(v: Float) = viewModelScope.launch { store.setAppBgScrim(v) }.let {}

    fun setCardAlpha(v: Float) = viewModelScope.launch { store.setCardAlpha(v) }.let {}

    fun setScheduleBgOpacity(v: Float) = viewModelScope.launch { store.setBackgroundOpacity(v) }.let {}

    fun setScheduleBgBlur(v: Float) = viewModelScope.launch { store.setBackgroundBlur(v) }.let {}

    fun setScheduleBgScrim(v: Float) = viewModelScope.launch { store.setBackgroundScrim(v) }.let {}

    fun setWallpaperNavBar(v: Boolean) = viewModelScope.launch { store.setWallpaperNavBar(v) }.let {}

    fun setLiushuiFontScale(v: Float) = viewModelScope.launch { store.setLiushuiFontScale(v) }.let {}

    fun setLiushuiTone(light: Boolean, tone: String) =
        viewModelScope.launch { store.setLiushuiTone(light, tone) }.let {}

    fun clearScheduleBackground(context: android.content.Context) {
        ScheduleBackground.clear(context)
        viewModelScope.launch { store.clearBackground() }
    }
}

/**
 * 「外观」页：切换整个 App 的配色与深浅色。
 *
 * 点一下**立刻全局生效**（主题在 MainActivity 上，改完整个 App 立刻重绘），
 * 所以每行左边那组色块本身就是预览色，不用再单独做一块预览区。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AppearanceScreen(
    onBack: () -> Unit,
    onOpenWidgetSettings: () -> Unit = {},
    onOpenScheduleSettings: () -> Unit = {},
    /** 选完课表背景图 → 进裁剪页（和原「课程表设置」同一条链路） */
    onOpenCrop: (Uri) -> Unit = {},
    /** 用留存的原始图重新裁剪 */
    onRecrop: () -> Unit = {},
    vm: AppearanceViewModel = viewModel(),
) {
    val prefs by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // 「掌灯」是赞助者专属：非赞助者完全不显示这一行；赞助到期由 SponsorCenter 回落并清掉选择
    val isSponsor by AppGraph.sponsorCenter.isSponsor.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { AppGraph.sponsorCenter.refresh() }
    val visiblePresets = remember(isSponsor) {
        ThemePreset.entries.filter { it != ThemePreset.LAMP || isSponsor }
    }
    val selectedPreset = if (prefs.themePreset == ThemePreset.LAMP && !isSponsor) {
        ThemePreset.DYNAMIC
    } else {
        prefs.themePreset
    }
    // 主题三选：AUI-1.0（默认，免费）、DUI-1.0（可选，免费）、AUI-2.0（旧掌灯，赞助者专属）
    val selectedTheme = effectiveTheme(prefs.appTheme, isSponsor)
    val scheduleBg = rememberScheduleBackground(
        context = context,
        path = prefs.backgroundPath,
        version = prefs.backgroundVersion,
    )
    val cropPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri -> if (uri != null) onOpenCrop(uri) }

    // 选一张图 → 复制进私有目录（不记相册 URI，否则原图删了背景就变白板）
    val pickImage = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val bitmap = withContext(Dispatchers.IO) { decodePickedImage(context, uri) }
            if (bitmap == null) {
                Toast.makeText(context, "这张图读不出来，换一张试试", Toast.LENGTH_SHORT).show()
            } else {
                val ok = withContext(Dispatchers.IO) { AppBackground.save(context, bitmap) }
                if (ok) {
                    vm.setAppBackgroundPath(AppBackground.file(context).absolutePath)
                } else {
                    Toast.makeText(context, "保存失败，检查存储空间", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val isDui = LocalDuiTheme
    val duiColors = rememberAiColors(minCardAlpha = 0.88f)
    val duiPanelShape = RoundedCornerShape(AiRadius.Panel)
    Scaffold(
        containerColor = if (isDui) Color.Transparent else MaterialTheme.colorScheme.background,
        topBar = {
            AuiTopBar(
                title = "外观设置",
                onBack = onBack,
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .then(
                    if (isDui) {
                        Modifier
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .clip(duiPanelShape)
                            .background(duiColors.heroFill.copy(alpha = 0.92f))
                            .border(1.dp, duiColors.hairline, duiPanelShape)
                    } else {
                        Modifier
                    },
                )
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "主题",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(top = 4.dp),
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val themeOptions = buildList {
                    add(Triple(AppTheme.AUI_1_0, "AUI-1.0", "theme_option_aui1"))
                    add(Triple(AppTheme.DUI_1_0, "DUI-1.0", "theme_option_dui"))
                    if (isSponsor) add(Triple(AppTheme.AUI_2_0, "AUI-2.0", "theme_option_aui2"))
                }
                themeOptions.forEach { (theme, label, tag) ->
                    val selected = selectedTheme == theme
                    AuiFilterChip(
                        text = label,
                        selected = selected,
                        onClick = { vm.setAppTheme(theme) },
                        modifier = Modifier
                            .testTag(tag)
                            .semantics {
                                contentDescription = if (selected) "$label 主题，已选中" else "$label 主题"
                            },
                    )
                }
            }
            Text(
                text = if (isSponsor) {
                    "AUI-1.0 是免费默认主题；DUI-1.0（棱镜釉光）与 AUI-2.0 可随时切换。"
                } else {
                    "AUI-1.0 是免费默认主题；DUI-1.0（棱镜釉光）可随时切换。AUI-2.0 为赞助者主题。"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Text(
                text = "深浅色",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(top = 4.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DarkMode.entries.forEach { mode ->
                    AuiFilterChip(
                        text = mode.label(),
                        selected = prefs.darkMode == mode,
                        onClick = { vm.setDarkMode(mode) },
                    )
                }
            }

            Text(
                text = "深色对比度",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(top = 4.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DarkContrast.entries.forEach { level ->
                    AuiFilterChip(
                        text = level.label(),
                        selected = prefs.darkContrast == level,
                        onClick = { vm.setDarkContrast(level) },
                    )
                }
            }

            Text(
                text = "深色保留颜色",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(top = 4.dp),
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "深色底带主色色相、整体不再乌黑",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.weight(1f))
                AiSwitch(
                    checked = prefs.darkTinted,
                    onCheckedChange = { vm.setDarkTinted(it) },
                )
            }

            Text("配色", style = MaterialTheme.typography.titleSmall)

            GlassCard(Modifier.fillMaxWidth()) {
                val dynamicColor = MaterialTheme.colorScheme.primary
                AuiColorSwatchGrid(
                    items = visiblePresets,
                    selected = selectedPreset,
                    onSelect = { vm.setPreset(it) },
                    label = { preset ->
                        when (preset) {
                            ThemePreset.DYNAMIC -> "跟随壁纸"
                            ThemePreset.LAMP -> "掌灯色"
                            else -> preset.label()
                        }
                    },
                    color = { preset ->
                        preset.seedArgb?.let { Color(it) } ?: dynamicColor
                    },
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                )
            }

            Text("显示", style = MaterialTheme.typography.titleSmall)
            GlassCard(Modifier.fillMaxWidth()) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("显示描述", style = MaterialTheme.typography.bodyLarge)
                            DescriptionText("开启时显示原理、例外与错误原因")
                        }
                        AiSwitch(
                            checked = prefs.showDescriptions,
                            onCheckedChange = { vm.setShowDescriptions(it) },
                        )
                    }
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("底部导航栏显示「快递」", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "开启后「快递」出现在「流水」和「更多」之间",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        AiSwitch(
                            checked = prefs.dockPickupEnabled,
                            onCheckedChange = { vm.setDockPickupEnabled(it) },
                        )
                    }
                    EntryRow(
                        icon = Icons.Filled.Widgets,
                        title = "小组件设置",
                        subtitle = "时间 / 地点 / 行样式 · 各桌面组件",
                        onClick = onOpenWidgetSettings,
                    )
                }
            }

            Text("背景", style = MaterialTheme.typography.titleSmall)
            GlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("页面背景", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "首页 / 流水 / 作业系统 / 更多 共用这一张",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        AiSwitch(
                            checked = prefs.appBackgroundEnabled,
                            onCheckedChange = { vm.setAppBackgroundEnabled(it) },
                        )
                    }

                    if (prefs.appBackgroundEnabled) {
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { pickImage.launch("image/*") }) {
                                Text("选择图片")
                            }
                            if (prefs.appBackgroundPath != null) {
                                TextButton(onClick = {
                                    AppBackground.clear(context)
                                    vm.setAppBackgroundPath(null)
                                }) { Text("恢复默认") }
                            }
                        }
                        if (prefs.appBackgroundPath == null) {
                            val themeDark = rememberEffectiveDark(prefs.darkMode)
                            val toneDark = when (prefs.appBackgroundTone) {
                                "LIGHT" -> false
                                "DARK" -> true
                                else -> themeDark
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(top = 4.dp),
                            ) {
                                AuiFilterChip(
                                    text = "浅色版",
                                    selected = !toneDark,
                                    onClick = { vm.setAppBackgroundTone("LIGHT") },
                                )
                                AuiFilterChip(
                                    text = "深色版",
                                    selected = toneDark,
                                    onClick = { vm.setAppBackgroundTone("DARK") },
                                )
                            }
                        }

                        // 浓淡 / 模糊 / 底色浓度：和课表壁纸同一套手感
                        LiveRoundSlider(
                            label = "壁纸浓淡",
                            value = prefs.appBgOpacity,
                            range = 0.15f..0.95f,
                            valueText = { "${(it * 100).roundToInt()}%" },
                            onCommit = { vm.setAppBgOpacity(it) },
                        )
                        LiveRoundSlider(
                            label = "模糊",
                            value = prefs.appBgBlur,
                            range = 0f..20f,
                            valueText = { if (it < 0.5f) "清晰" else "${it.roundToInt()}" },
                            onCommit = { vm.setAppBgBlur(it) },
                        )
                        LiveRoundSlider(
                            label = "底色浓度",
                            value = prefs.appBgScrim,
                            range = 0f..0.9f,
                            valueText = { "${(it * 100).roundToInt()}%" },
                            onCommit = { vm.setAppBgScrim(it) },
                        )
                        Text(
                            text = if (prefs.appBackgroundPath != null) {
                                "当前：自定义图片"
                            } else {
                                "当前：内置织纹壁纸"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 12.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    )

                    // 卡片底色：背景图被卡片挡住时往左调，透出纹理
                    Text("卡片", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "调低后卡片能透出背景纹理，文字对比度会一起下降",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    LiveRoundSlider(
                        label = "卡片浓度",
                        value = prefs.cardAlpha,
                        range = 0.35f..1f,
                        valueText = { "${(it * 100).roundToInt()}%" },
                        onCommit = { vm.setCardAlpha(it) },
                    )

                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 12.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    )

                    // 课表背景：独立的一套（自己的图与参数），设置也搬到这里
                    Text("课表背景", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "只影响课表，与上面的页面背景互不干扰",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (scheduleBg != null) {
                        Image(
                            bitmap = scheduleBg,
                            contentDescription = "当前的课表背景",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(96.dp)
                                .padding(top = 8.dp)
                                .clip(RoundedCornerShape(10.dp)),
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 8.dp),
                    ) {
                        OutlinedButton(onClick = {
                            cropPicker.launch(
                                PickVisualMediaRequest(
                                    ActivityResultContracts.PickVisualMedia.ImageOnly,
                                ),
                            )
                        }) { Text(if (scheduleBg == null) "选择图片" else "换一张") }
                        if (scheduleBg != null) {
                            TextButton(onClick = onRecrop) { Text("重新裁剪") }
                        }
                    }
                    if (scheduleBg != null) {
                        LiveRoundSlider(
                            label = "壁纸浓淡",
                            value = prefs.backgroundOpacity,
                            range = 0.15f..0.95f,
                            valueText = { "${(it * 100).roundToInt()}%" },
                            onCommit = { vm.setScheduleBgOpacity(it) },
                        )
                        LiveRoundSlider(
                            label = "模糊",
                            value = prefs.backgroundBlur,
                            range = 0f..20f,
                            valueText = { if (it < 0.5f) "清晰" else "${it.roundToInt()}" },
                            onCommit = { vm.setScheduleBgBlur(it) },
                        )
                        LiveRoundSlider(
                            label = "底色浓度",
                            value = prefs.backgroundScrim,
                            range = 0f..0.9f,
                            valueText = { "${(it * 100).roundToInt()}%" },
                            onCommit = { vm.setScheduleBgScrim(it) },
                        )
                        TextButton(onClick = { vm.clearScheduleBackground(context) }) {
                            Text("恢复默认壁纸")
                        }
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 12.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    )

                    AiSwitch(
                        checked = prefs.wallpaperNavBar,
                        onCheckedChange = { vm.setWallpaperNavBar(it) },
                    )
                    Text(
                        "底部导航栏一起透明（有背景的页面都生效）",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Text("流水明细", style = MaterialTheme.typography.titleSmall)
            GlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(
                        "加了背景之后，明细行的灰字容易糊在花纹上，这里可以调大字号、换字色",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    LiveRoundSlider(
                        label = "字号",
                        value = prefs.liushuiFontScale,
                        range = 0.85f..1.35f,
                        valueText = { "${(it * 100).roundToInt()}%" },
                        onCommit = { vm.setLiushuiFontScale(it) },
                    )
                    ToneRow(
                        title = "浅色模式字色",
                        selected = prefs.liushuiLightTone,
                        onSelect = { vm.setLiushuiTone(light = true, it) },
                    )
                    ToneRow(
                        title = "深色模式字色",
                        selected = prefs.liushuiDarkTone,
                        onSelect = { vm.setLiushuiTone(light = false, it) },
                    )
                }
            }

            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("说明", style = MaterialTheme.typography.titleSmall)
                    // 用户要做决定的事只有一件：深浅色各管各的、两个深色选项只在深色下生效；
                    // 取色算法（种子色 / Material You / Expressive 规则）是实现细节，进描述层。
                    HintText("深浅色可以单独设；对比度与保留颜色只在深色下生效")
                    DescriptionText(
                        "「跟随壁纸」= 系统动态取色（Material You），跟壁纸同色；其余配色用 " +
                            "Material 3 种子色算法，与系统原生同规则。\n" +
                            "对比度：中/高档把文字、容器、边线整体推亮，「跟随壁纸」的选中/高档会以壁纸主色重算。\n" +
                            "保留颜色：深色表面带上配色/壁纸的主色色相、比默认深色亮一档，可与对比度叠加。"
                    )
                }
            }

            Spacer(Modifier.width(1.dp))
        }
    }
}

/** 一行配色：左边三色块（主色 / 主色容器 / 第三色），右边名字，选中打勾 */
@Composable
private fun PresetRow(
    preset: ThemePreset,
    selected: Boolean,
    dark: Boolean,
    darkContrast: DarkContrast,
    darkTinted: Boolean,
    onClick: () -> Unit,
) {
    val swatches = rememberPresetSwatches(preset, dark, darkContrast, darkTinted)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(width = 56.dp, height = 28.dp)) {
            swatches.forEachIndexed { index, color ->
                Swatch(color = color, offsetIndex = index)
            }
        }
        Text(
            text = preset.label(),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Icon(
                Icons.Filled.Check,
                contentDescription = "已选中",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** 三个重叠的圆点，用来看这套配色长什么样 */
@Composable
private fun Swatch(color: Color, offsetIndex: Int) {
    Box(
        Modifier
            .padding(start = (offsetIndex * 14).dp)
            .size(28.dp)
            .clip(CircleShape)
            .background(color)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
    )
}

/** 某个预设（按当前生效深浅 + 对比度 + 保留颜色）的三个代表色 */
@Composable
private fun rememberPresetSwatches(
    preset: ThemePreset,
    dark: Boolean,
    darkContrast: DarkContrast,
    darkTinted: Boolean,
): List<Color> {
    // 与全局主题同一套生成逻辑（rememberAppColorScheme 内部已做 remember）
    val scheme = rememberAppColorScheme(
        preset = preset,
        dark = dark,
        darkContrast = darkContrast,
        darkTinted = darkTinted,
    )
    return listOf(scheme.primary, scheme.primaryContainer, scheme.tertiary)
}

/** 一行"入口"（图标 + 标题 + 副标题 + 箭头），外观设置里复用 */
@Composable
private fun EntryRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            Icons.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * 外观页滑块：拖动期间只更新本地值（即时跟手），120ms 去抖后写一次偏好，松手立即写入。
 *
 * 直接用 RoundSlider + onValueChange 写 DataStore 会每帧写盘并触发全应用 flow 回流重组。
 */
@Composable
private fun LiveRoundSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    valueText: (Float) -> String,
    onCommit: (Float) -> Unit,
) {
    var live by remember { mutableStateOf(value) }
    var dragging by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()

    // 外部偏好回流时同步（拖动中不覆盖本地值）
    LaunchedEffect(value) {
        if (!dragging) live = value
    }

    RoundSlider(
        label = label,
        valueText = valueText(live),
        value = live,
        range = range,
        onValueChange = { v ->
            dragging = true
            live = v
            pending?.cancel()
            pending = scope.launch {
                delay(120)
                onCommit(v)
            }
        },
        onValueChangeFinished = {
            dragging = false
            pending?.cancel()
            onCommit(live)
        },
    )
}

/** 相册图片按长边 1600 采样解码，别把一整张 5000px 的原图读进内存 */
private fun decodePickedImage(context: android.content.Context, uri: Uri): Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, bounds)
    }
    var sample = 1
    val w = bounds.outWidth.coerceAtLeast(0)
    val h = bounds.outHeight.coerceAtLeast(0)
    // 按长边与总像素同时采样，避免 1080×20000 这类长截图几乎不缩小导致 OOM
    while (maxOf(w / sample, h / sample) > 2048 ||
        (w.toLong() / sample) * (h.toLong() / sample) > 4_000_000L
    ) {
        sample *= 2
    }
    val options = BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, options)
    }
}.getOrNull()

/** 三档字色：跟随主题 / 更清晰 / 更柔和 */
@Composable
private fun ToneRow(title: String, selected: String, onSelect: (String) -> Unit) {
    val options = listOf("AUTO" to "跟随主题", "STRONG" to "更清晰", "SOFT" to "更柔和")
    Column(Modifier.padding(top = 6.dp)) {
        Text(title, style = MaterialTheme.typography.labelMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (value, label) ->
                AuiFilterChip(
                    text = label,
                    selected = selected == value,
                    onClick = { onSelect(value) },
                )
            }
        }
    }
}
