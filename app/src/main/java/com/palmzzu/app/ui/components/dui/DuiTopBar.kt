package com.palmzzu.app.ui.components.dui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.palmzzu.app.ui.components.ai.AiButtonVariant
import com.palmzzu.app.ui.components.ai.AiIconButton
import com.palmzzu.app.ui.components.ai.aiTween
import com.palmzzu.app.ui.components.ai.rememberAiMotionScale
import com.palmzzu.app.ui.theme.AiAlpha
import com.palmzzu.app.ui.theme.AiRadius
import com.palmzzu.app.ui.theme.AiSize
import com.palmzzu.app.ui.theme.AiType
import com.palmzzu.app.ui.theme.rememberAiColors

/**
 * 全站 DUI 顶栏：52dp + 状态栏；滚动超过 8dp 后 160ms 收成近实底。
 * 页面传同一个 [scrollState] 即可，不传则保持透明。
 */
@Composable
fun DuiTopBar(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    scrollState: ScrollState? = null,
    collapsedOverride: Boolean? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val colors = rememberAiColors(minCardAlpha = 0.88f)
    val motion = rememberAiMotionScale()
    val collapsed = collapsedOverride ?: (scrollState != null && scrollState.value > 8)
    val bg by animateColorAsState(
        targetValue = if (collapsed) scheme.surface.copy(alpha = 0.94f) else Color.Transparent,
        animationSpec = aiTween(160, motion),
        label = "duiTopBarBg",
    )
    val lineAlpha by animateDpAsState(
        targetValue = if (collapsed) 1.dp else 0.dp,
        animationSpec = aiTween(160, motion),
        label = "duiTopBarLine",
    )
    Box(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .height(AiSize.TopBar)
                .background(bg)
                .drawBehind {
                    if (lineAlpha > 0.dp) {
                        val h = 1.dp.toPx()
                        drawRect(
                            color = colors.hairline,
                            topLeft = androidx.compose.ui.geometry.Offset(0f, size.height - h),
                            size = androidx.compose.ui.geometry.Size(size.width, h),
                        )
                    }
                }
                .padding(start = if (onBack != null) 4.dp else 16.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) {
                AiIconButton(
                    onClick = onBack,
                    contentDescription = "返回",
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    variant = AiButtonVariant.Ghost,
                    size = AiSize.Touch,
                )
                Spacer(Modifier.width(2.dp))
            }
            Text(
                text = title,
                modifier = Modifier.weight(1f),
                style = AiType.PageTitle,
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            actions()
        }
    }
}

@Composable
fun DuiTopBarAction(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badge: Boolean = false,
    enabled: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    Box(modifier = modifier.size(AiSize.Touch), contentAlignment = Alignment.Center) {
        AiIconButton(
            onClick = onClick,
            contentDescription = contentDescription,
            icon = icon,
            variant = AiButtonVariant.Ghost,
            enabled = enabled,
            size = AiSize.Touch,
            modifier = Modifier.semantics { this.contentDescription = contentDescription },
        )
        if (badge) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 10.dp, end = 10.dp)
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(scheme.surface)
                    .padding(1.5.dp)
                    .clip(CircleShape)
                    .background(scheme.error),
            )
        }
    }
}

/** 仅供需要小圆角 hover 底的自定义顶栏按钮复用。 */
internal val DuiHoverShape = RoundedCornerShape(AiRadius.Md)