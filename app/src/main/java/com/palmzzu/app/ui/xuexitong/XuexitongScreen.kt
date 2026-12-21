package com.palmzzu.app.ui.xuexitong

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.School
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.palmzzu.app.domain.xuexitong.NoticeCategory
import com.palmzzu.app.domain.xuexitong.NoticeFilter
import com.palmzzu.app.domain.xuexitong.XuexitongNotice
import com.palmzzu.app.domain.xuexitong.XuexitongRules
import com.palmzzu.app.domain.xuexitong.XuexitongSessionState
import com.palmzzu.app.reminder.ClassReminderScheduler
import com.palmzzu.app.ui.components.AuiEmptyState
import com.palmzzu.app.ui.components.AuiError
import com.palmzzu.app.ui.components.AuiLoading
import com.palmzzu.app.ui.components.AuiSegmented
import com.palmzzu.app.ui.components.AuiSwitchRow
import com.palmzzu.app.ui.components.AuiTopBar
import com.palmzzu.app.ui.components.AuiTopBarAction
import com.palmzzu.app.ui.components.AuiType
import com.palmzzu.app.ui.components.GlassCard
import com.palmzzu.app.ui.components.StaggerEnter
import com.palmzzu.app.ui.components.StatusPill
import com.palmzzu.app.ui.theme.AuiRadius
import com.palmzzu.app.ui.theme.AuiSize
import com.palmzzu.app.ui.theme.AuiSpacing
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

/**
 * 学习通通知页（路由 `xuexitong_notices`，非 tab 子页）。
 *
 * 只读：列表、未读/全部/归档筛选、标记已读/未读、归档、复制标题、打开任务页；
 * 不代写、不提交、不提供登录表单 —— 未连接/失效时只引导去「作业系统 → 学习通」登录。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun XuexitongScreen(
    onBack: () -> Unit,
    onOpenHomework: () -> Unit,
    /** 打开任务页：url + 通知附件的 examOrWork（`exam` / `work` / 其他），考试任务据此停用 AI 辅助。 */
    onOpenTask: (String, String) -> Unit,
    vm: XuexitongViewModel = viewModel(),
) {
    val state by vm.ui.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var hasNotif by remember { mutableStateOf(ClassReminderScheduler.hasNotificationPermission(context)) }
    var expandedKey by rememberSaveable { mutableStateOf<String?>(null) }

    // 回到前台：重读通知权限 + 会话；刚登录完会自动刷新
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        hasNotif = ClassReminderScheduler.hasNotificationPermission(context)
        vm.onForeground()
    }

    fun toast(text: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(text)
        }
    }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            AuiTopBar(
                title = "学习通通知",
                onBack = onBack,
                actions = {
                    if (state.sessionState == XuexitongSessionState.CONNECTED) {
                        AuiTopBarAction(
                            icon = Icons.Filled.Refresh,
                            contentDescription = "刷新",
                            onClick = vm::refresh,
                        )
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = AuiSpacing.Page),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (state.sessionState) {
                XuexitongSessionState.NOT_CONNECTED -> SessionGuideCard(
                    title = "还没连接学习通",
                    icon = Icons.Filled.School,
                    description = "登录在「作业系统」里完成：选择学习通并登录后，这里会自动同步通知列表。" +
                        "只保存会话 Cookie，不保存账号密码。",
                    actionText = "去作业系统登录学习通",
                    onAction = onOpenHomework,
                )

                XuexitongSessionState.EXPIRED -> SessionGuideCard(
                    title = "学习通登录已失效",
                    icon = Icons.Filled.Lock,
                    description = "同步时学习通要求重新登录。请到「作业系统 → 学习通」重新登录一次，回到这里会自动刷新。",
                    actionText = "去作业系统登录学习通",
                    onAction = onOpenHomework,
                )

                XuexitongSessionState.CONNECTED -> {
                    // 状态卡：连接状态 + 最近同步 + 提醒开关
                    GlassCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                StatusPill(text = "已连接", withDot = true)
                                val last = state.snapshot.lastFetchAt
                                Text(
                                    text = when {
                                        state.syncing -> "正在同步…"
                                        last > 0L -> "最近同步 ${formatTime(last)}"
                                        else -> "尚未同步"
                                    },
                                    style = AuiType.Meta,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            AuiSwitchRow(
                                title = "新通知提醒",
                                subtitle = "发现新通知时弹一条系统通知",
                                checked = state.notifyEnabled,
                                onCheckedChange = vm::setNotifyEnabled,
                            )
                            if (state.notifyEnabled && !hasNotif) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = "系统通知权限未开启，提醒不会显示",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.weight(1f),
                                    )
                                    TextButton(onClick = { openNotificationSettings(context) }) {
                                        Text("去开启", style = AuiType.Button)
                                    }
                                }
                            }
                        }
                    }

                    if (state.lastError != null) {
                        GlassCard(Modifier.fillMaxWidth()) {
                            AuiError(title = "同步失败", message = state.lastError, onRetry = vm::refresh)
                        }
                    }

                    AuiSegmented(
                        options = listOf(
                            if (state.unreadCount > 0) "未读 ${state.unreadCount}" else "未读",
                            "全部",
                            "归档",
                        ),
                        selectedIndex = state.filter.ordinal,
                        onSelect = { vm.setFilter(NoticeFilter.entries[it]) },
                    )

                    val visible = state.visible
                    if (state.syncing && state.snapshot.notices.isEmpty()) {
                        AuiLoading(message = "正在读取通知…")
                    } else if (visible.isEmpty()) {
                        val (title, description) = when (state.filter) {
                            NoticeFilter.UNREAD -> "没有未读通知" to "有新通知时会出现在这里"
                            NoticeFilter.ALL -> "还没有通知" to "登录学习通后，点右上角刷新或等待自动同步"
                            NoticeFilter.ARCHIVED -> "没有归档通知" to "归档后的通知会收在这里"
                        }
                        AuiEmptyState(
                            title = title,
                            description = description,
                            icon = Icons.Filled.Inbox,
                        )
                    } else {
                        if (state.filter == NoticeFilter.UNREAD) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                TextButton(onClick = vm::markAllRead) {
                                    Text("全部标为已读", style = AuiType.Button)
                                }
                            }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            visible.forEachIndexed { index, notice ->
                                val key = XuexitongRules.noticeKey(notice)
                                val read = key in state.snapshot.readIds
                                val archived = key in state.snapshot.archivedIds
                                StaggerEnter(index) {
                                    NoticeCard(
                                        notice = notice,
                                        read = read,
                                        archived = archived,
                                        expanded = expandedKey == key,
                                        onOpen = {
                                            vm.markRead(key)
                                            if (notice.attachmentUrl.isNotBlank()) {
                                                onOpenTask(notice.attachmentUrl, notice.attachmentKind)
                                            } else {
                                                expandedKey = if (expandedKey == key) null else key
                                            }
                                        },
                                        onToggleRead = {
                                            vm.toggleRead(notice)
                                            toast(if (read) "已标为未读" else "已标为已读")
                                        },
                                        onArchive = {
                                            if (expandedKey == key) expandedKey = null
                                            vm.archive(key)
                                            toast("已归档")
                                        },
                                        onUnarchive = {
                                            vm.unarchive(key)
                                            toast("已取消归档")
                                        },
                                        onCopyTitle = {
                                            clipboard.setText(AnnotatedString(notice.title))
                                            toast("已复制标题")
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Text(
                text = "仅只读同步，不代写、不提交",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 28.dp),
            )
        }
    }
}

@Composable
private fun SessionGuideCard(
    title: String,
    description: String,
    actionText: String,
    onAction: () -> Unit,
    icon: ImageVector,
) {
    GlassCard(Modifier.fillMaxWidth()) {
        AuiEmptyState(
            title = title,
            icon = icon,
            description = description,
            actionText = actionText,
            onAction = onAction,
        )
    }
}

@Composable
private fun NoticeCard(
    notice: XuexitongNotice,
    read: Boolean,
    archived: Boolean,
    expanded: Boolean,
    onOpen: () -> Unit,
    onToggleRead: () -> Unit,
    onArchive: () -> Unit,
    onUnarchive: () -> Unit,
    onCopyTitle: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var menuOpen by remember { mutableStateOf(false) }
    val hasUrl = notice.attachmentUrl.isNotBlank()
    val timeLabel = noticeTimeLabel(notice)
    val pill = categoryPill(notice.category)

    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(AuiRadius.Card))
            .clickable(onClick = onOpen),
    ) {
        Column(Modifier.padding(start = 14.dp, end = 2.dp, top = 2.dp, bottom = 12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (!read) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(scheme.primary)
                            .clearAndSetSemantics { contentDescription = "未读" },
                    )
                }
                if (pill != null) {
                    StatusPill(text = pill.first, tint = pill.second)
                }
                Spacer(Modifier.weight(1f))
                if (timeLabel.isNotEmpty()) {
                    Text(
                        text = timeLabel,
                        style = AuiType.Meta,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box {
                    IconButton(
                        onClick = { menuOpen = true },
                        modifier = Modifier.size(AuiSize.Touch),
                    ) {
                        Icon(
                            Icons.Filled.MoreVert,
                            contentDescription = "更多操作",
                            tint = scheme.onSurfaceVariant,
                            modifier = Modifier.size(AuiSize.IconAction),
                        )
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(if (read) "标为未读" else "标为已读") },
                            onClick = {
                                menuOpen = false
                                onToggleRead()
                            },
                        )
                        if (archived) {
                            DropdownMenuItem(
                                text = { Text("取消归档") },
                                onClick = {
                                    menuOpen = false
                                    onUnarchive()
                                },
                            )
                        } else {
                            DropdownMenuItem(
                                text = { Text("归档") },
                                onClick = {
                                    menuOpen = false
                                    onArchive()
                                },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("复制标题") },
                            onClick = {
                                menuOpen = false
                                onCopyTitle()
                            },
                        )
                        if (hasUrl) {
                            DropdownMenuItem(
                                text = { Text("打开任务页") },
                                onClick = {
                                    menuOpen = false
                                    onOpen()
                                },
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier.padding(end = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = notice.title.ifBlank { "（无标题通知）" },
                    style = AuiType.RowTitle,
                    color = scheme.onSurface,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                val sender = notice.sender.trim()
                if (sender.isNotEmpty()) {
                    Text(
                        text = sender,
                        style = AuiType.Meta,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val content = notice.content.trim()
                if (content.isNotEmpty() && content != notice.title.trim()) {
                    Text(
                        text = content,
                        style = AuiType.Meta,
                        color = scheme.onSurfaceVariant,
                        maxLines = if (expanded) 30 else 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val deadline = notice.deadline?.trim().orEmpty()
                if (deadline.isNotEmpty()) {
                    Text(
                        text = "截止 $deadline",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.tertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val attachment = notice.attachmentName.trim()
                if (attachment.isNotEmpty() && (expanded || hasUrl)) {
                    Text(
                        text = "附件：$attachment",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (hasUrl) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            Icons.Filled.OpenInNew,
                            contentDescription = null,
                            tint = scheme.primary,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = "打开任务页",
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.primary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun categoryPill(category: NoticeCategory): Pair<String, Color>? {
    val scheme = MaterialTheme.colorScheme
    return when (category) {
        NoticeCategory.HOMEWORK -> "作业" to scheme.primary
        NoticeCategory.SIGNIN -> "签到" to scheme.tertiary
        NoticeCategory.ANNOUNCEMENT -> "通知" to scheme.secondary
        NoticeCategory.OTHER -> "其他" to scheme.onSurfaceVariant
        NoticeCategory.UNKNOWN -> null
    }
}

private fun noticeTimeLabel(notice: XuexitongNotice): String {
    val text = notice.timeText.trim()
    if (text.isNotEmpty()) return text
    return if (notice.timeMillis > 0L) formatTime(notice.timeMillis) else ""
}

private fun formatTime(millis: Long): String =
    runCatching { SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(millis)) }.getOrDefault("")

private fun openNotificationSettings(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}
