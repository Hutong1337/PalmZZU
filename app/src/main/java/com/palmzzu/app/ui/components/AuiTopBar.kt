package com.palmzzu.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.palmzzu.app.ui.components.ai.AiIconButton
import com.palmzzu.app.ui.components.ai.AiButtonVariant
import com.palmzzu.app.ui.components.dui.DuiTopBar
import com.palmzzu.app.ui.components.dui.DuiTopBarAction
import com.palmzzu.app.ui.theme.AiSize
import com.palmzzu.app.ui.theme.AiType
import com.palmzzu.app.ui.theme.AuiSize
import com.palmzzu.app.ui.theme.AuiSpacing
import com.palmzzu.app.ui.theme.LocalDuiTheme
import com.palmzzu.app.ui.theme.PalmZZUTheme

/**
 * AUI 统一顶栏：48dp 内容高 + 状态栏 inset，透明底。
 *
 * 与 M3 TopAppBar 的 64dp 不同，样稿是 48dp；标题单行省略，
 * 返回/动作都保持 48dp 触控区。
 */
@Composable
fun AuiTopBar(
    modifier: Modifier = Modifier,
    title: String? = null,
    onBack: (() -> Unit)? = null,
    transparent: Boolean = true,
    titleContent: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    if (LocalDuiTheme) {
        if (titleContent == null) {
            DuiTopBar(
                title = title.orEmpty(),
                modifier = modifier,
                onBack = onBack,
                actions = actions,
            )
        } else {
            val scheme = MaterialTheme.colorScheme
            Row(
                modifier = modifier
                    .fillMaxWidth()
                    .then(if (transparent) Modifier else Modifier.background(scheme.surface))
                    .statusBarsPadding()
                    .height(AiSize.TopBar)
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
                }
                Box(
                    modifier = Modifier.weight(1f).padding(start = if (onBack != null) 2.dp else 0.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    titleContent()
                }
                actions()
            }
        }
        return
    }
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (transparent) Modifier
                else Modifier.background(scheme.surface),
            )
            .windowInsetsPadding(WindowInsets.statusBars),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (LocalLampTheme.current) AuiSize.TopBar else 56.dp)
                .padding(
                    start = if (onBack != null) 0.dp else AuiSpacing.Page,
                    end = 4.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.size(AuiSize.Touch),
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "返回",
                        tint = scheme.onSurface,
                        modifier = Modifier.size(AuiSize.IconBack),
                    )
                }
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = if (onBack != null) 2.dp else 0.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (titleContent != null) {
                    titleContent()
                } else {
                    Text(
                        text = title.orEmpty(),
                        style = if (LocalLampTheme.current) AuiType.PageTitle else MaterialTheme.typography.titleLarge,
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            actions()
        }
    }
}

@Composable
fun AuiTopBarAction(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    /** 未读 / 有新内容角标：图标右上角一枚 8dp 小圆点（与「更多」页 Entry 的红点同规格） */
    badge: Boolean = false,
) {
    if (LocalDuiTheme) {
        DuiTopBarAction(
            icon = icon,
            contentDescription = contentDescription,
            onClick = onClick,
            badge = badge,
        )
        return
    }
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(AuiSize.Touch),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                icon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(AuiSize.IconAction),
            )
            if (badge) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 3.dp, y = (-2).dp)
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.error),
                )
            }
        }
    }
}

@Preview(name = "AuiTopBar · 浅色", showBackground = true)
@Composable
private fun AuiTopBarPreview() {
    PalmZZUTheme {
        AuiTopBar(
            title = "首页",
            onBack = {},
            actions = {
                AuiTopBarAction(
                    icon = Icons.Filled.MoreVert,
                    contentDescription = "更多",
                    onClick = {},
                )
            },
        )
    }
}
