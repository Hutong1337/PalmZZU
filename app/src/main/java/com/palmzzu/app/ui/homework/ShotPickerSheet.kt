package com.palmzzu.app.ui.homework

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import com.palmzzu.app.AppGraph
import com.palmzzu.app.domain.homework.CaptureShot
import com.palmzzu.app.domain.homework.FileChooserRequest
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val GRID_TIME_FORMAT = DateTimeFormatter.ofPattern("M/d HH:mm")
private val TODAY_TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm")

/**
 * 网页上传入口的素材选择器。
 *
 * 与系统相册的两个差别，正是这个功能存在的理由：
 *  1. 只列本应用刚拍/刚导入的图 —— 不用在几百张相册图里翻作业；
 *  2. 默认选最新一张、可多选但最多 9 张 —— 对齐雨课堂单题配额，避免误传草稿。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShotPickerSheet(
    request: FileChooserRequest,
    shots: List<CaptureShot>,
    selection: Set<String>,
    busy: Boolean,
    onToggle: (CaptureShot) -> Unit,
    onCapture: () -> Unit,
    onImport: () -> Unit,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
    /** 复用到「检查这题」的选图时改标题与说明，其余行为与上传选择器完全一致。 */
    title: String = "选择要上传的图片",
    note: String? = null,
    confirmLabel: (Int) -> String = { count ->
        if (count == 0) "先选一张图片" else "用选中的 $count 张"
    },
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var closing by remember { mutableStateOf(false) }
    // 取消/确认都会让父级清掉 request（弹层立刻被移除）：
    // 先 hide 播完退场，再触发 bridge 的状态机；连点只触发一次。
    val closeThen: (() -> Unit) -> Unit = { action ->
        if (!closing) {
            closing = true
            scope.launch {
                sheetState.hide()
                action()
            }
        }
    }
    ModalBottomSheet(
        onDismissRequest = onCancel,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                text = note ?: if (request.multiple) {
                    "可多选，最多 ${request.maxSelection} 张；只从本应用素材里选，不会进相册"
                } else {
                    "单选；只从本应用素材里选，不会进相册"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )

            if (shots.isEmpty()) {
                EmptyHint()
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 300.dp)
                        .padding(top = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(shots, key = { it.id }) { shot ->
                        ShotCell(
                            shot = shot,
                            selected = shot.id in selection,
                            onClick = { onToggle(shot) },
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(onClick = onCapture, modifier = Modifier.weight(1f), enabled = !busy) {
                    Icon(Icons.Filled.AddAPhoto, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("拍照", modifier = Modifier.padding(start = 6.dp))
                }
                OutlinedButton(onClick = onImport, modifier = Modifier.weight(1f), enabled = !busy) {
                    Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("相册导入", modifier = Modifier.padding(start = 6.dp))
                }
            }

            Button(
                onClick = { closeThen(onConfirm) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                enabled = selection.isNotEmpty() && !busy,
            ) {
                if (busy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                } else {
                    Text(confirmLabel(selection.size))
                }
            }
            TextButton(
                onClick = { closeThen(onCancel) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
            ) {
                Text("取消")
            }
        }
    }
}

@Composable
private fun EmptyHint() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 160.dp)
            .padding(top = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            Icons.Filled.Image,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.outline,
            modifier = Modifier.size(36.dp),
        )
        Text(
            "还没有素材。先拍一张，或者从相册导入。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 10.dp),
        )
    }
}

@Composable
private fun ShotCell(shot: CaptureShot, selected: Boolean, onClick: () -> Unit) {
    val density = LocalDensity.current
    val targetPx = with(density) { 120.dp.roundToPx() }
    // 文件名即 id，且永不复用，所以 remember 的 key 用 id 就够。
    val file = remember(shot.id) { AppGraph.captureStore.file(shot) }
    val thumbnail = rememberShotThumbnail(file, targetPx)
    val shape = RoundedCornerShape(12.dp)
    val accent = MaterialTheme.colorScheme.primary

    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick),
    ) {
        if (thumbnail != null) {
            Image(
                bitmap = thumbnail,
                contentDescription = "素材 ${shotTimeLabel(shot.createdAtMs)}",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        } else {
            Icon(
                Icons.Filled.Image,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(28.dp),
            )
        }

        Text(
            text = shotTimeLabel(shot.createdAtMs),
            style = MaterialTheme.typography.labelSmall,
            fontSize = 10.sp,
            color = Color.White,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.45f))
                .padding(horizontal = 6.dp, vertical = 3.dp),
        )

        if (selected) {
            Box(
                Modifier
                    .fillMaxSize()
                    .border(2.dp, accent, shape)
                    .background(accent.copy(alpha = 0.16f)),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .background(MaterialTheme.colorScheme.surface, CircleShape)
                    .padding(1.dp),
            ) {
                Icon(
                    Icons.Filled.CheckCircle,
                    contentDescription = "已选中",
                    tint = accent,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

/** 今天只显示时刻，跨天补日期——作业往往是当天拍的，多一个日期反而看不清。 */
private fun shotTimeLabel(createdAtMs: Long): String {
    val zone = ZoneId.systemDefault()
    val time = LocalDateTime.ofInstant(Instant.ofEpochMilli(createdAtMs), zone)
    return if (time.toLocalDate() == LocalDate.now(zone)) {
        time.format(TODAY_TIME_FORMAT)
    } else {
        time.format(GRID_TIME_FORMAT)
    }
}
