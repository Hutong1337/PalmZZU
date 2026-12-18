package com.palmzzu.app.ui.pickup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.palmzzu.app.domain.pickup.PickupDetail
import com.palmzzu.app.domain.pickup.PickupSearchOutcome
import com.palmzzu.app.domain.pickup.PickupSource
import com.palmzzu.app.domain.pickup.PickupUiStatus
import com.palmzzu.app.ui.components.AuiTopBar
import com.palmzzu.app.ui.components.AuiType
import com.palmzzu.app.ui.components.GlassCard
import com.palmzzu.app.ui.components.StatusPill
import com.palmzzu.app.ui.theme.AuiSpacing
import kotlinx.coroutines.launch

/** 单号查询页（路由 pickup_search）。只调用已登录且支持查询的平台；结果可选保存为手动包裹。 */
@Composable
fun PickupSearchScreen(
    onBack: () -> Unit,
    onOpenAccounts: () -> Unit,
    vm: PickupViewModel = viewModel(),
) {
    val states by vm.loginStates.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var outcome by remember { mutableStateOf<PickupSearchOutcome?>(null) }
    var needTailFor by remember { mutableStateOf<PickupSource?>(null) }
    var phoneTail by remember { mutableStateOf("") }
    var savedId by remember { mutableStateOf<String?>(null) }

    val available = listOf(PickupSource.SF to "顺丰", PickupSource.TAOBAO to "淘宝/菜鸟", PickupSource.PDD to "拼多多")
        .filter { states[it.first]?.loggedIn == true }
        .map { it.second }

    fun toast(text: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(text)
        }
    }

    fun doSearch(tail: String? = null) {
        if (query.isBlank() || searching) return
        searching = true
        savedId = null
        vm.searchTrackingNo(query, tail) { result ->
            searching = false
            outcome = result
            needTailFor = if (result is PickupSearchOutcome.NeedPhoneTail) result.source else null
        }
    }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = { AuiTopBar(title = "单号查询", onBack = onBack) },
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
            GlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it.take(60) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("粘贴或输入运单号") },
                        trailingIcon = {
                            if (query.isNotEmpty()) {
                                TextButton(onClick = { query = ""; outcome = null; needTailFor = null }) { Text("清除") }
                            }
                        },
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = if (available.isEmpty()) "未登录支持查询的平台" else "可用平台：${available.joinToString(" · ")}",
                            style = AuiType.Meta,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        Button(onClick = { doSearch(phoneTail.takeIf { it.isNotBlank() }) }, enabled = query.isNotBlank() && !searching) {
                            Text(if (searching) "查询中…" else "查询")
                        }
                    }
                }
            }

            if (available.isEmpty()) {
                GlassCard(Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "登录顺丰 / 淘宝 / 拼多多账号后可查物流",
                            style = AuiType.Body,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onOpenAccounts) { Text("去登录 ›") }
                    }
                }
            }

            needTailFor?.let {
                GlassCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("顺丰需要收件手机后 4 位", style = AuiType.RowTitle)
                        OutlinedTextField(
                            value = phoneTail,
                            onValueChange = { v -> phoneTail = v.filter { c -> c.isDigit() }.take(4) },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = { Text("手机号后 4 位") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        )
                        Button(onClick = { doSearch(phoneTail) }, enabled = phoneTail.length == 4 && !searching) {
                            Text("验证并查询")
                        }
                    }
                }
            }

            when (val result = outcome) {
                is PickupSearchOutcome.Found -> {
                    PickupSearchResultCard(
                        detail = result.detail,
                        status = result.suggestedStatus,
                        sourceName = result.source.displayName,
                        saving = saving,
                        saved = savedId != null,
                        onSave = {
                            if (saving) return@PickupSearchResultCard
                            saving = true
                            vm.saveManualPackage(result.detail, result.suggestedStatus) { r ->
                                saving = false
                                r.onSuccess {
                                    savedId = it.id
                                    toast("已保存为包裹")
                                }.onFailure { toast(it.message ?: "保存失败") }
                            }
                        },
                    )
                }

                is PickupSearchOutcome.Failed -> {
                    GlassCard(Modifier.fillMaxWidth()) {
                        Text(
                            text = result.message,
                            style = AuiType.Body,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(14.dp),
                        )
                    }
                }

                is PickupSearchOutcome.NeedPhoneTail -> Unit

                PickupSearchOutcome.NoPlatform -> {
                    GlassCard(Modifier.fillMaxWidth()) {
                        Text(
                            text = "没有已登录且支持单号查询的平台",
                            style = AuiType.Body,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(14.dp),
                        )
                    }
                }

                null -> Unit
            }
        }
    }
}

@Composable
private fun PickupSearchResultCard(
    detail: PickupDetail,
    status: PickupUiStatus,
    sourceName: String,
    saving: Boolean,
    saved: Boolean,
    onSave: () -> Unit,
) {
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = listOfNotNull(
                        detail.trackingNo?.takeIf { it.isNotBlank() },
                        detail.courier?.takeIf { it.isNotBlank() } ?: sourceName,
                    ).joinToString(" · ").ifBlank { "物流结果" },
                    style = AuiType.RowTitle,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                StatusPill(
                    text = if (status == PickupUiStatus.PICKED) "已签收" else "待取件",
                    tint = if (status == PickupUiStatus.PICKED) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                )
            }
            detail.statusDesc?.takeIf { it.isNotBlank() }?.let {
                Text(text = it, style = AuiType.Meta, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            detail.sender?.takeIf { it.isNotBlank() }?.let {
                Text("寄：$it", style = AuiType.Meta, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            detail.receiver?.takeIf { it.isNotBlank() }?.let {
                Text("收：$it", style = AuiType.Meta, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (detail.tracks.isNotEmpty()) {
                detail.tracks.forEach { point ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = point.time,
                            style = AuiType.Meta,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = listOf(point.opName, point.description).filter { it.isNotBlank() }.joinToString(" · "),
                            style = AuiType.Body,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
            Button(onClick = onSave, enabled = !saving && !saved, modifier = Modifier.fillMaxWidth()) {
                Text(if (saved) "已保存为包裹" else if (saving) "保存中…" else "保存为包裹")
            }
        }
    }
}