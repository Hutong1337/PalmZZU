package com.palmzzu.app.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.palmzzu.app.ui.components.ai.AiSheet
import com.palmzzu.app.ui.theme.AuiAlpha
import com.palmzzu.app.ui.theme.AuiRadius
import com.palmzzu.app.ui.theme.LocalDuiTheme
import com.palmzzu.app.ui.theme.PalmZZUTheme
import kotlinx.coroutines.launch

/**
 * 按钮/成功回调触发的「先播退场动画、再清父级状态」关闭器。
 *
 * ModalBottomSheet 的手势/遮罩/返回由 Material3 自己先 hide 再回调，
 * 但页面内按钮直接改父状态会让整个弹层瞬消；统一用这个函数：
 * 只有「hide() 完成」后才执行 [onDismiss]，且连点只触发一次。
 * 不要用它包 ModalBottomSheet 的 onDismissRequest（那条路径 M3 已经 hide 过）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun rememberSheetDismiss(sheetState: SheetState, onDismiss: () -> Unit): () -> Unit {
    val scope = rememberCoroutineScope()
    val latestOnDismiss by rememberUpdatedState(onDismiss)
    var closing by remember { mutableStateOf(false) }
    return remember(sheetState, scope) {
        {
            if (!closing) {
                closing = true
                scope.launch {
                    sheetState.hide()
                    latestOnDismiss()
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuiBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    content: @Composable ColumnScope.(dismiss: () -> Unit) -> Unit,
) {
    if (LocalDuiTheme) {
        AiSheet(
            onDismissRequest = onDismissRequest,
            modifier = modifier,
            sheetState = sheetState,
            content = content,
        )
        return
    }
    val scope = rememberCoroutineScope()
    var closing by remember { mutableStateOf(false) }
    val dismiss: () -> Unit = {
        if (!closing) {
            closing = true
            scope.launch {
                sheetState.hide()
                onDismissRequest()
            }
        }
    }
    ModalBottomSheet(
        // 手势/遮罩/返回：M3 已先 hide 再回调，这里不再包一层。
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = AuiRadius.Sheet, topEnd = AuiRadius.Sheet),
        containerColor = MaterialTheme.colorScheme.surface,
        scrimColor = MaterialTheme.colorScheme.scrim.copy(alpha = AuiAlpha.Scrim),
        dragHandle = { BottomSheetDefaults.DragHandle() },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .padding(bottom = 16.dp),
        ) {
            content(dismiss)
        }
    }
}

@Preview(name = "AuiBottomSheet · 内容", showBackground = true)
@Composable
private fun AuiBottomSheetContentPreview() {
    PalmZZUTheme {
        Column(Modifier.padding(18.dp)) {
            Text("支出", style = AuiType.CardTitle)
            Text(
                "现在 · 12月14日 09:41",
                style = AuiType.Meta,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}
