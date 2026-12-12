package com.palmzzu.app.ui.settings

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.palmzzu.app.AppGraph
import com.palmzzu.app.domain.DarkContrast
import com.palmzzu.app.domain.DarkMode
import com.palmzzu.app.domain.ThemePreset
import com.palmzzu.app.domain.UiPrefs
import com.palmzzu.app.ui.theme.AppBackground
import com.palmzzu.app.ui.theme.MaterialYouScheme
import com.palmzzu.app.ui.theme.rememberAppColorScheme
import com.palmzzu.app.ui.theme.rememberEffectiveDark
import kotlinx.coroutines.Dispatchers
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
}

/**
 * 「外观」页：切换整个 App 的配色与深浅色。
 *
 * 点一下**立刻全局生效**（主题在 MainActivity 上，改完整个 App 立刻重绘），
 * 所以每行左边那组色块本身就是预览色，不用再单独做一块预览区。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppearanceScreen(
    onBack: () -> Unit,
    onOpenWidgetSettings: () -> Unit = {},
    onOpenScheduleSettings: () -> Unit = {},
    vm: AppearanceViewModel = viewModel(),
) {
    val prefs by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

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

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("外观设置") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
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
                text = "深浅色",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(top = 4.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DarkMode.entries.forEach { mode ->
                    FilterChip(
                        selected = prefs.darkMode == mode,
                        onClick = { vm.setDarkMode(mode) },
                        label = { Text(mode.label()) },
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
                    FilterChip(
                        selected = prefs.darkContrast == level,
                        onClick = { vm.setDarkContrast(level) },
                        label = { Text(level.label()) },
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
                Switch(
                    checked = prefs.darkTinted,
                    onCheckedChange = { vm.setDarkTinted(it) },
                )
            }

            Text("配色", style = MaterialTheme.typography.titleSmall)

            GlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(vertical = 4.dp)) {
                    // 预览跟随「生效深浅」，对比度/保留颜色也随之联动，所见即所得
                    val previewDark = rememberEffectiveDark(prefs.darkMode)
                    ThemePreset.entries.forEach { preset ->
                        PresetRow(
                            preset = preset,
                            selected = prefs.themePreset == preset,
                            dark = previewDark,
                            darkContrast = prefs.darkContrast,
                            darkTinted = prefs.darkTinted,
                            onClick = { vm.setPreset(preset) },
                        )
                    }
                }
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
                        Switch(
                            checked = prefs.showDescriptions,
                            onCheckedChange = { vm.setShowDescriptions(it) },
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
                        Switch(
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
                        // 内置壁纸有浅色/深色两版：不强制跟主题，深色模式下也能用浅色那张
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
                                FilterChip(
                                    selected = !toneDark,
                                    onClick = { vm.setAppBackgroundTone("LIGHT") },
                                    label = { Text("浅色版") },
                                )
                                FilterChip(
                                    selected = toneDark,
                                    onClick = { vm.setAppBackgroundTone("DARK") },
                                    label = { Text("深色版") },
                                )
                            }
                        }
                        Text(
                            text = if (prefs.appBackgroundPath != null) {
                                "当前：自定义图片"
                            } else {
                                "当前：内置织纹壁纸"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 12.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    )
                    // 课表背景是独立的一套（自己的图、透明度、模糊），入口并在这里
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onOpenScheduleSettings)
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Filled.Wallpaper,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text("课表背景", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                if (prefs.backgroundPath != null) "独立设置 · 已启用" else "独立设置 · 未启用",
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

/** 相册图片按长边 1600 采样解码，别把一整张 5000px 的原图读进内存 */
private fun decodePickedImage(context: android.content.Context, uri: Uri): Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, bounds)
    }
    var sample = 1
    while (bounds.outWidth / sample > 3200) sample *= 2
    val options = BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, options)
    }
}.getOrNull()
