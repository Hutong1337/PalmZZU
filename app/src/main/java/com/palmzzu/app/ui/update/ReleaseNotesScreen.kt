package com.palmzzu.app.ui.update

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.palmzzu.app.AppGraph
import com.palmzzu.app.core.ReleaseNoteVersion
import com.palmzzu.app.core.ReleaseNotes
import com.palmzzu.app.core.UpdateEndpoints
import com.palmzzu.app.ui.components.AuiTopBar
import com.palmzzu.app.ui.components.AuiTopBarAction
import com.palmzzu.app.ui.components.AuiType
import com.palmzzu.app.ui.components.GlassCard
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class ReleaseNotesViewModel : ViewModel() {
    private val _items = MutableStateFlow(ReleaseNotes.builtInTopVersions(3))
    val items: StateFlow<List<ReleaseNoteVersion>> = _items.asStateFlow()

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    private var loadedOnce = false

    fun refresh(force: Boolean = false) {
        if (loadedOnce && !force) return
        if (_refreshing.value) return
        loadedOnce = true
        viewModelScope.launch {
            _refreshing.value = true
            try {
                val latest = AppGraph.updateCenter.fetchReleaseNotesHistory()
                if (latest.isNotEmpty()) _items.value = latest
            } finally {
                _refreshing.value = false
            }
        }
    }
}

/**
 * 「更多 → 更新公告」：展示最近 3 个正式版的更新要点（与 App 内更新弹窗同一投放口径，非 CHANGELOG 原文），
 * 底部跳转 GitHub Releases 查看更早版本。
 */
@Composable
fun ReleaseNotesScreen(
    onBack: () -> Unit,
    vm: ReleaseNotesViewModel = viewModel(),
) {
    val items by vm.items.collectAsStateWithLifecycle()
    val refreshing by vm.refreshing.collectAsStateWithLifecycle()
    val uriHandler = LocalUriHandler.current

    LaunchedEffect(Unit) { vm.refresh() }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            AuiTopBar(
                title = "更新公告",
                onBack = onBack,
                actions = {
                    AuiTopBarAction(
                        icon = Icons.Filled.Refresh,
                        contentDescription = "刷新更新公告",
                        onClick = { vm.refresh(force = true) },
                    )
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = "这里列出最近 3 个正式版在 App 内更新提示中投放的更新要点，不是完整 CHANGELOG。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            for (entry in items) {
                ReleaseVersionCard(entry)
            }

            if (refreshing) {
                Text(
                    text = "正在检查线上是否有更新的版本记录…",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            GlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("更早的版本", style = AuiType.CardTitle)
                    Text(
                        "想看超过最近 3 个版本的更新内容，可以前往 GitHub 仓库的 Releases 页浏览全部历史版本。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(
                        onClick = {
                            runCatching { uriHandler.openUri(UpdateEndpoints.RELEASES_PAGE) }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("前往 GitHub 查看更早更新")
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun ReleaseVersionCard(entry: ReleaseNoteVersion) {
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    entry.version,
                    style = AuiType.CardTitle,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
                if (entry.publishedDate.isNotBlank()) {
                    Text(
                        entry.publishedDate,
                        style = AuiType.Meta,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            entry.notes.forEach { line ->
                Row(Modifier.fillMaxWidth()) {
                    Text(
                        "·",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(end = 6.dp),
                    )
                    Text(
                        line,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}
