package com.palmzzu.app.ui.todo

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.palmzzu.app.domain.TodoDateFormat
import com.palmzzu.app.domain.todo.TodoRepeat
import com.palmzzu.app.domain.todo.TodoRules
import com.palmzzu.app.ui.components.AuiBottomSheet
import com.palmzzu.app.ui.components.AuiSegmented
import com.palmzzu.app.ui.components.AuiSwitchRow
import com.palmzzu.app.ui.components.AuiType
import com.palmzzu.app.ui.theme.AiType
import com.palmzzu.app.ui.theme.LocalDuiTheme

/**
 * 「任务设置」底部弹层：即选即生效，没有保存按钮。
 *
 * 这里只改界面偏好（日期格式、首页/现在先做数量上限、新建任务默认提醒/重复），
 * 不会回写任何已有任务的数据。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TodoSettingsSheet(
    dateFormat: TodoDateFormat,
    nowLimit: Int,
    defaultRemind: Boolean,
    defaultRepeat: TodoRepeat,
    onDateFormatChange: (TodoDateFormat) -> Unit,
    onNowLimitChange: (Int) -> Unit,
    onDefaultRemindChange: (Boolean) -> Unit,
    onDefaultRepeatChange: (TodoRepeat) -> Unit,
    onDismiss: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val titleStyle = if (LocalDuiTheme) AiType.SheetTitle else AuiType.CardTitle
    val sectionStyle = if (LocalDuiTheme) AiType.CardTitle else AuiType.CardTitle
    val metaStyle = if (LocalDuiTheme) AiType.Meta else AuiType.Meta
    val previewStamp = remember { System.currentTimeMillis() }
    val previewDate = TodoRules.savedDateLabel(previewStamp, format = dateFormat).orEmpty()

    AuiBottomSheet(onDismissRequest = onDismiss) { dismiss ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "任务设置",
                style = titleStyle,
                color = scheme.onSurface,
            )
            Text(
                text = "修改即生效并记住，只影响显示和新建默认值，不会改动已有任务。",
                style = metaStyle,
                color = scheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(2.dp))
            Text(
                text = "保存日期格式",
                style = sectionStyle,
                color = scheme.onSurface,
            )
            AuiSegmented(
                options = listOf("年份后两位/月/日", "月/日"),
                selectedIndex = dateFormat.ordinal,
                onSelect = { onDateFormatChange(TodoDateFormat.entries[it]) },
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = "预览：$previewDate（只影响任务行下方的灰色保存日期）",
                style = metaStyle,
                color = scheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(2.dp))
            Text(
                text = "首页展示 / 「现在先做」数量",
                style = sectionStyle,
                color = scheme.onSurface,
            )
            AuiSegmented(
                options = (1..6).map { "$it 件" },
                selectedIndex = (nowLimit - 1).coerceIn(0, 5),
                onSelect = { onNowLimitChange(it + 1) },
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = "默认 3 件、最多 6 件；同时作用于首页卡片和任务页顶部「现在先做」。在每个任务的编辑页可单独设置「现在先做 / 接下来」与是否在首页展示；长按任务右侧把手可拖动排序。",
                style = metaStyle,
                color = scheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(2.dp))
            Text(
                text = "新任务默认值",
                style = sectionStyle,
                color = scheme.onSurface,
            )
            Text(
                text = "只在新建单条学习 / 生活任务时套用；目标步骤和已有任务不受影响。",
                style = metaStyle,
                color = scheme.onSurfaceVariant,
            )
            AuiSwitchRow(
                title = "默认开启“到点提醒我”",
                subtitle = if (defaultRemind) {
                    "新建任务会预开提醒；设了截止时间后自动按默认规则提醒"
                } else {
                    "关闭：新建任务默认不提醒，需要时在编辑页手动打开"
                },
                checked = defaultRemind,
                onCheckedChange = onDefaultRemindChange,
            )
            Text(
                text = "默认重复",
                style = metaStyle,
                color = scheme.onSurfaceVariant,
            )
            AuiSegmented(
                options = TodoRepeat.entries.map { it.label },
                selectedIndex = defaultRepeat.ordinal.coerceIn(0, TodoRepeat.entries.lastIndex),
                onSelect = { onDefaultRepeatChange(TodoRepeat.entries[it]) },
                modifier = Modifier.fillMaxWidth(),
            )
            if (defaultRepeat != TodoRepeat.NONE) {
                Text(
                    text = "未设截止时间就保存新建任务时，会先提示补上截止日期（不会自动改时间）。",
                    style = metaStyle,
                    color = scheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(4.dp))
            TodoButton(
                text = "完成",
                onClick = dismiss,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}