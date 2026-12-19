package com.palmzzu.app.ui.components

import android.animation.ValueAnimator
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.palmzzu.app.ui.theme.AiRadius
import com.palmzzu.app.ui.theme.AuiRadius
import com.palmzzu.app.ui.theme.LocalDuiTheme
import com.palmzzu.app.ui.theme.PalmZZUTheme
import com.palmzzu.app.ui.theme.rememberAiColors

@Composable
fun AuiDialog(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        AuiDialogCard(modifier = modifier, content = content)
    }
}

@Composable
fun AuiDialogCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val motionScale = LocalMotionScale.current
    val reduce = !ValueAnimator.areAnimatorsEnabled() || motionScale <= 0f
    var appeared by remember { mutableStateOf(reduce) }
    LaunchedEffect(Unit) { if (!reduce) appeared = true }
    val scale by animateFloatAsState(
        targetValue = if (appeared) 1f else 0.96f,
        animationSpec = motionTween(200, motionScale),
        label = "dialogScale",
    )
    val alpha by animateFloatAsState(
        targetValue = if (appeared) 1f else 0f,
        animationSpec = motionTween(200, motionScale),
        label = "dialogAlpha",
    )
    if (LocalDuiTheme) {
        val colors = rememberAiColors(minCardAlpha = 0.88f)
        val shape = RoundedCornerShape(AiRadius.Panel)
        Box(
            modifier = modifier
                .padding(horizontal = 24.dp)
                .widthIn(max = 340.dp)
                .fillMaxWidth()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    this.alpha = alpha
                }
                .clip(shape)
                .background(colors.heroFill.copy(alpha = 0.98f))
                .border(1.dp, colors.hairline, shape),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 22.dp, vertical = 20.dp),
                content = content,
            )
        }
        return
    }
    Surface(
        modifier = modifier
            .padding(horizontal = 24.dp)
            .widthIn(max = 280.dp)
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                this.alpha = alpha
            },
        shape = RoundedCornerShape(AuiRadius.Dialog),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 12.dp,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
            content = content,
        )
    }
}

@Preview(name = "AuiDialogCard · 浅色", showBackground = true)
@Composable
private fun AuiDialogCardPreview() {
    PalmZZUTheme {
        AuiDialogCard {
            Text("发现新版本", style = AuiType.CardTitle)
            Text(
                "v1.1.19 → v1.2.10",
                style = AuiType.Meta,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}
