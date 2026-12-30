package com.palmzzu.app.ui.pickup

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.palmzzu.app.domain.pickup.PickupSource
import com.palmzzu.app.domain.pickup.PlatformLoginState
import com.palmzzu.app.ui.components.AuiType
import com.palmzzu.app.ui.components.GlassCard
import com.palmzzu.app.ui.theme.AuiRadius

/** 取件页登录状态卡固定展示的三平台（顺序：拼多多 / 淘宝 / 顺丰）。 */
private val LoginPlatforms = listOf(
    PickupSource.PDD,
    PickupSource.TAOBAO,
    PickupSource.SF,
)

/**
 * 取件页「登录状态」卡：位于「待取件」摘要卡上方，一行展示拼多多 / 淘宝 / 顺丰。
 *
 * - 状态只用主题色角色（primary / error / onSurfaceVariant），深色浅色一致；
 * - 凭证未读完前显示「读取中」，避免首帧闪成「未登录」；
 * - 整卡可点，进入平台账号页管理登录。
 */
@Composable
internal fun PickupLoginStatusCard(
    states: Map<PickupSource, PlatformLoginState>,
    loaded: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    pddQuickBusy: Boolean = false,
    onPddQuickRelogin: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(AuiRadius.Card)
    GlassCard(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "登录状态",
                    style = AuiType.RowTitle,
                    color = scheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "管理 ›",
                    style = AuiType.Meta,
                    color = scheme.primary,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LoginPlatforms.forEach { source ->
                    PlatformLoginTile(
                        source = source,
                        state = states[source],
                        loading = !loaded,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            if (states[PickupSource.PDD]?.needRelogin == true && onPddQuickRelogin != null) {
                OutlinedButton(
                    onClick = onPddQuickRelogin,
                    enabled = !pddQuickBusy,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = if (pddQuickBusy) "正在自动收验证码，通常 10 秒内完成…" else "拼多多一键重登（自动读验证码）",
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }    }
}

@Composable
private fun PlatformLoginTile(
    source: PickupSource,
    state: PlatformLoginState?,
    loading: Boolean,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val online = !loading && state?.loggedIn == true && state.needRelogin != true
    val expired = !loading && state?.needRelogin == true
    val statusText = when {
        loading -> "读取中"
        expired -> "需重新登录"
        online -> "已登录"
        else -> "未登录"
    }
    val tint = when {
        loading -> scheme.onSurfaceVariant.copy(alpha = 0.72f)
        expired -> scheme.error
        online -> scheme.primary
        else -> scheme.onSurfaceVariant
    }
    val fill = when {
        online -> scheme.primary.copy(alpha = 0.08f)
        expired -> scheme.error.copy(alpha = 0.08f)
        else -> scheme.onSurfaceVariant.copy(alpha = 0.06f)
    }
    val borderAlpha = if (online || expired) 0.30f else 0.16f
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(fill)
            .border(1.dp, tint.copy(alpha = borderAlpha), shape)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            text = source.displayName,
            style = AuiType.Body.copy(fontWeight = FontWeight.SemiBold),
            color = scheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Box(
                Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(tint),
            )
            Text(
                text = statusText,
                style = AuiType.Meta,
                color = tint,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}