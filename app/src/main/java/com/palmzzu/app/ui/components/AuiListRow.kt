package com.palmzzu.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.palmzzu.app.ui.components.dui.DuiIconTile
import com.palmzzu.app.ui.theme.AiRadius
import com.palmzzu.app.ui.theme.AiType
import com.palmzzu.app.ui.theme.AuiAlpha
import com.palmzzu.app.ui.theme.AuiRadius
import com.palmzzu.app.ui.theme.AuiSize
import com.palmzzu.app.ui.theme.AuiSpacing
import com.palmzzu.app.ui.theme.LocalDuiTheme
import com.palmzzu.app.ui.theme.PalmZZUTheme

@Composable
fun AuiIconTile(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.primary,
    container: Color = MaterialTheme.colorScheme.primary.copy(alpha = AuiAlpha.Tint),
    size: Dp = AuiSize.IconTile,
) {
    if (LocalDuiTheme) {
        DuiIconTile(icon = icon, modifier = modifier, size = 36.dp)
        return
    }
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(AuiRadius.Tile))
            .background(container),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(AuiSize.IconTileGlyph),
        )
    }
}

/**
 * 通用列表/入口行。
 *
 * 副标题受「显示描述」开关控制；onClick 为空时是静态行。
 * 尾部默认给 chevron，传了 [trailing] 则由调用方完全接管。
 */
@Composable
fun AuiListRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    /** 副标题下的第三行小字（如任务保存日期）；默认不显示。 */
    meta: String? = null,
    icon: ImageVector? = null,
    iconTint: Color = MaterialTheme.colorScheme.primary,
    tileColor: Color = MaterialTheme.colorScheme.primary.copy(alpha = AuiAlpha.Tint),
    onClick: (() -> Unit)? = null,
    alwaysShowSubtitle: Boolean = false,
    showChevron: Boolean = onClick != null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val shownSubtitle = subtitle?.takeIf {
        alwaysShowSubtitle || LocalShowDescriptions.current
    }
    val hasMeta = !meta.isNullOrBlank()
    if (LocalDuiTheme) {
        val scheme = MaterialTheme.colorScheme
        Row(
            modifier = modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 62.dp)
                .clip(RoundedCornerShape(AiRadius.Md))
                .then(
                    if (onClick != null) {
                        Modifier.clickable(role = Role.Button, onClick = onClick)
                    } else {
                        Modifier
                    },
                )
                .padding(horizontal = 12.dp)
                .padding(
                    top = if (hasMeta) 8.dp else 10.dp,
                    bottom = 10.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when {
                leading != null -> leading()
                icon != null -> DuiIconTile(icon = icon, size = 36.dp)
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(if (hasMeta) 1.dp else 2.dp),
            ) {
                Text(
                    text = title,
                    style = AiType.RowTitle,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (shownSubtitle != null) {
                    Text(
                        text = shownSubtitle,
                        style = AiType.Meta,
                        color = scheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (hasMeta) {
                    Text(
                        text = meta.orEmpty(),
                        style = AiType.Caption.copy(fontFeatureSettings = "tnum"),
                        color = scheme.onSurfaceVariant.copy(alpha = 0.68f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (trailing != null) {
                trailing()
            } else if (showChevron && onClick != null) {
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        return
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = AuiSize.Touch)
            .then(
                if (onClick != null) {
                    Modifier.clickable(role = Role.Button, onClick = onClick)
                } else {
                    Modifier
                },
            )
            .padding(
                top = if (hasMeta) 6.dp else AuiSpacing.Row,
                bottom = if (hasMeta) 8.dp else AuiSpacing.Row,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        when {
            leading != null -> leading()
            icon != null -> AuiIconTile(icon, tint = iconTint, container = tileColor)
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(if (hasMeta) 1.dp else 2.dp),
        ) {
            Text(
                text = title,
                style = AuiType.RowTitle,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (shownSubtitle != null) {
                Text(
                    text = shownSubtitle,
                    style = AuiType.Meta,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (hasMeta) {
                Text(
                    text = meta.orEmpty(),
                    style = AuiType.Micro.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.68f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (trailing != null) {
            trailing()
        } else if (showChevron) {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(AuiSize.IconChevron),
            )
        }
    }
}

@Preview(name = "AuiListRow · 浅色", showBackground = true)
@Composable
private fun AuiListRowPreview() {
    PalmZZUTheme {
        AuiSectionCard(
            modifier = Modifier.padding(AuiSpacing.Page),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                horizontal = 14.dp,
                vertical = 4.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            AuiListRow(
                title = "外观",
                subtitle = "主题、深浅色与背景",
                icon = Icons.Filled.Star,
                onClick = {},
            )
            AuiListRow(
                title = "赞助者中心",
                subtitle = "感谢你点亮它",
                icon = Icons.Filled.Star,
                onClick = {},
                trailing = {
                    SponsorBadge()
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.size(AuiSize.IconChevron),
                    )
                },
            )
        }
    }
}
