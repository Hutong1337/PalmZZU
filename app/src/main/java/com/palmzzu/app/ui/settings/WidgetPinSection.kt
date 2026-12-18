package com.palmzzu.app.ui.settings

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.palmzzu.app.R
import com.palmzzu.app.domain.UiPrefs
import com.palmzzu.app.ui.components.AuiType
import com.palmzzu.app.ui.components.DescriptionText
import com.palmzzu.app.ui.components.GlassCard
import com.palmzzu.app.ui.widget.EnergyCardWidget
import com.palmzzu.app.ui.widget.NextClassWidget
import com.palmzzu.app.ui.widget.TodayClassesWidget
import com.palmzzu.app.ui.widget.WeekClassesWidget
import com.palmzzu.app.ui.widget.WidgetPreviewBuilder

/** 「当前启动器不支持 requestPinAppWidget」时的统一引导文案（由设置页用 Snackbar 弹出） */
const val WIDGET_PIN_UNSUPPORTED_HINT = "当前启动器不支持，请长按桌面空白处从组件列表添加"

private data class WidgetPinSpec(
    val name: String,
    val sizeLabel: String,
    val canvasWidthDp: Int,
    val canvasHeightDp: Int,
    val provider: Class<*>,
    /** 非空 = 直接 inflate 现有的 `widget_*_preview.xml`；空 = 用真实渲染构建（一周课表） */
    val previewLayoutId: Int?,
)

private val PIN_SPECS = listOf(
    WidgetPinSpec(
        name = "下一节课",
        sizeLabel = "2×2 · 下一节课与再下一节",
        canvasWidthDp = 163,
        canvasHeightDp = 195,
        provider = NextClassWidget::class.java,
        previewLayoutId = R.layout.widget_next_class_preview,
    ),
    WidgetPinSpec(
        name = "今明课表",
        sizeLabel = "4×2 · 今天与明天的课",
        canvasWidthDp = 342,
        canvasHeightDp = 195,
        provider = TodayClassesWidget::class.java,
        previewLayoutId = R.layout.widget_today_classes_preview,
    ),
    WidgetPinSpec(
        name = "一周课表",
        sizeLabel = "4×5 · 一周网格",
        canvasWidthDp = WidgetPreviewBuilder.WEEK_PREVIEW_WIDTH_DP,
        canvasHeightDp = WidgetPreviewBuilder.WEEK_PREVIEW_HEIGHT_DP,
        provider = WeekClassesWidget::class.java,
        previewLayoutId = null,
    ),
    WidgetPinSpec(
        name = "电量与校园卡",
        sizeLabel = "4×2 · 宿舍电量与校园卡余额",
        canvasWidthDp = 342,
        canvasHeightDp = 195,
        provider = EnergyCardWidget::class.java,
        previewLayoutId = R.layout.widget_energy_card_preview,
    ),
)

/**
 * 「添加到桌面」分组（W1）：4 个现有组件的真实预览 + 一键 Pin（`requestPinAppWidget`）。
 *
 * 不新建 Activity、不改 Manifest、不动任何 Provider：点按钮先查
 * `isRequestPinAppWidgetSupported()`，支持就走系统确认框；不支持由 [onUnsupported] 给出文字指引。
 * 预览按真实画布尺寸渲染，宽度不够时等比缩小（不拉伸变形）；不改下方原有设置项。
 */
@Composable
fun WidgetPinSection(
    prefs: UiPrefs,
    onUnsupported: () -> Unit,
) {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = "添加到桌面",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 4.dp),
        )
        PIN_SPECS.forEach { spec ->
            WidgetPreviewCard(
                spec = spec,
                prefs = prefs,
                onPin = {
                    if (!pinWidget(context, spec.provider)) onUnsupported()
                },
            )
        }
        DescriptionText(
            "点「添加到桌面」会弹出系统确认框，确认后组件出现在桌面。" +
                "若当前启动器不支持，请长按桌面空白处，从「小组件」列表里添加。",
            modifier = Modifier.padding(horizontal = 2.dp),
        )
    }
}

@Composable
private fun WidgetPreviewCard(
    spec: WidgetPinSpec,
    prefs: UiPrefs,
    onPin: () -> Unit,
) {
    GlassCard(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = spec.name,
                        style = AuiType.RowTitle,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = spec.sizeLabel,
                        style = AuiType.Meta,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                FilledTonalButton(
                    onClick = onPin,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                ) {
                    Text("添加到桌面", style = AuiType.Button, maxLines = 1)
                }
            }
            WidgetPreviewFrame(spec = spec, prefs = prefs)
        }
    }
}

/**
 * 真实预览容器：按真实画布 dp 尺寸 inflate/渲染，宽度不够时用 graphicsLayer 等比缩放
 * （布局仍按原始尺寸测量，字号/行高与桌面一致）。
 */
@Composable
private fun WidgetPreviewFrame(spec: WidgetPinSpec, prefs: UiPrefs) {
    BoxWithConstraints(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        val canvasW = spec.canvasWidthDp.dp
        val canvasH = spec.canvasHeightDp.dp
        val scale = if (maxWidth < canvasW) maxWidth / canvasW else 1f
        Box(
            modifier = Modifier
                .size(canvasW * scale, canvasH * scale)
                .clip(RoundedCornerShape(18.dp)),
        ) {
            val factory: (Context) -> View = remember(
                spec,
                prefs.themePreset,
                prefs.darkMode,
                prefs.darkContrast,
                prefs.darkTinted,
                prefs.themeStyle,
            ) {
                { ctx ->
                    val view = if (spec.previewLayoutId != null) {
                        LayoutInflater.from(ctx).inflate(spec.previewLayoutId, FrameLayout(ctx), false)
                    } else {
                        WidgetPreviewBuilder.weekPreview(ctx, prefs)
                            .apply(ctx, FrameLayout(ctx))
                    }
                    // 预览只展示外观：去掉 RemoteViews 绑定的点击（否则点预览会跳课表页）
                    disableClicks(view)
                    view
                }
            }
            AndroidView(
                factory = factory,
                modifier = Modifier
                    .requiredSize(canvasW, canvasH)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = TransformOrigin(0f, 0f)
                    },
            )
        }
    }
}

private fun disableClicks(view: View) {
    view.setOnClickListener(null)
    view.isClickable = false
    if (view is ViewGroup) {
        for (i in 0 until view.childCount) disableClicks(view.getChildAt(i))
    }
}

/** 请求把组件固定到桌面；启动器不支持或系统拒绝时返回 false */
private fun pinWidget(context: Context, provider: Class<*>): Boolean {
    val mgr = AppWidgetManager.getInstance(context) ?: return false
    if (!mgr.isRequestPinAppWidgetSupported) return false
    return runCatching {
        mgr.requestPinAppWidget(ComponentName(context, provider), null, null)
    }.getOrDefault(false)
}
