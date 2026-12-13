package com.palmzzu.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp

/**
 * 「赞助者」标识。
 *
 * 只表明"此人赞助过"，不带来任何功能差异；颜色沿用主色而非金色之类，
 * 避免把它做成等级感的东西。赞助页与更多页共用这一份。
 */
@Composable
fun SponsorBadge(modifier: Modifier = Modifier) {
    Text(
        text = "赞助者",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}
