package com.palmzzu.app.ui.pickup

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContactPage
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.palmzzu.app.AppGraph
import com.palmzzu.app.domain.pickup.Address
import com.palmzzu.app.domain.pickup.AddressDraft
import com.palmzzu.app.domain.pickup.PickupAddressRules
import com.palmzzu.app.ui.components.AuiDialog
import com.palmzzu.app.ui.components.AuiEmptyState
import com.palmzzu.app.ui.components.AuiFilterChip
import com.palmzzu.app.ui.components.AuiSwitchRow
import com.palmzzu.app.ui.components.AuiTopBar
import com.palmzzu.app.ui.components.AuiTopBarAction
import com.palmzzu.app.ui.components.AuiType
import com.palmzzu.app.ui.components.GlassCard
import com.palmzzu.app.ui.components.StatusPill
import com.palmzzu.app.ui.theme.AuiSpacing
import kotlinx.coroutines.launch

/**
 * 地址本（路由 `pickup_addresses`）：常用收货地址的新增 / 编辑 / 复制 / 设默认 / 删除。
 *
 * 纯本地、只用于复制与填写，不参与任何平台请求、不上传；保存在 `pickup_addresses`（不进云备份）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PickupAddressesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val addresses by AppGraph.pickupRepository.addresses.collectAsStateWithLifecycle()

    var showEditor by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Address?>(null) }
    var pendingDelete by remember { mutableStateOf<Address?>(null) }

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
                title = "地址本",
                onBack = onBack,
                actions = {
                    AuiTopBarAction(
                        icon = Icons.Filled.Add,
                        contentDescription = "新增地址",
                        onClick = {
                            editing = null
                            showEditor = true
                        },
                    )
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
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (addresses.isEmpty()) {
                AuiEmptyState(
                    title = "还没有地址",
                    description = "存下常用收货地址，填表时一键复制；只存在本机、不上传",
                    icon = Icons.Filled.ContactPage,
                    actionText = "新增地址",
                    onAction = {
                        editing = null
                        showEditor = true
                    },
                )
            } else {
                addresses.forEach { address ->
                    AddressCard(
                        address = address,
                        onCopy = {
                            clipboard.setText(AnnotatedString(PickupAddressRules.copyText(address)))
                            toast("已复制地址")
                        },
                        onSetDefault = {
                            scope.launch {
                                AppGraph.pickupRepository.setDefaultAddress(address.id)
                                toast("已设为默认")
                            }
                        },
                        onEdit = {
                            editing = address
                            showEditor = true
                        },
                        onDelete = { pendingDelete = address },
                    )
                }
            }
            Text(
                text = "只保存在本机，用于复制填写，不上传、不参与任何平台请求",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 28.dp),
            )
        }

        if (showEditor) {
            AddressEditorDialog(
                initial = editing,
                onDismiss = { showEditor = false },
                onSave = { draft ->
                    scope.launch {
                        AppGraph.pickupRepository.upsertAddress(draft)
                        showEditor = false
                        toast("已保存")
                    }
                },
            )
        }

        pendingDelete?.let { target ->
            AuiDialog(onDismissRequest = { pendingDelete = null }) {
                Text(
                    text = "删除地址",
                    style = AuiType.CardTitle,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "确定删除「${target.label} · ${target.name}」？",
                    style = AuiType.Body,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { pendingDelete = null }) {
                        Text("取消", style = AuiType.Button)
                    }
                    TextButton(onClick = {
                        scope.launch {
                            AppGraph.pickupRepository.deleteAddress(target.id)
                            pendingDelete = null
                            toast("已删除")
                        }
                    }) {
                        Text("删除", style = AuiType.Button, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

@Composable
private fun AddressCard(
    address: Address,
    onCopy: () -> Unit,
    onSetDefault: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    GlassCard(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                StatusPill(
                    text = address.label,
                    tint = if (address.isDefault) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
                if (address.isDefault) {
                    StatusPill(
                        text = "默认",
                        tint = MaterialTheme.colorScheme.primary,
                        withDot = true,
                    )
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onCopy) {
                    Text("复制", style = AuiType.Button)
                }
            }
            Text(
                text = "${address.name}  ${address.phone}",
                style = AuiType.RowTitle,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = address.detail,
                style = AuiType.Body,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                if (!address.isDefault) {
                    TextButton(onClick = onSetDefault) {
                        Text("设为默认", style = AuiType.Button)
                    }
                }
                TextButton(onClick = onEdit) {
                    Text("编辑", style = AuiType.Button)
                }
                TextButton(onClick = onDelete) {
                    Text("删除", style = AuiType.Button, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun AddressEditorDialog(
    initial: Address?,
    onDismiss: () -> Unit,
    onSave: (AddressDraft) -> Unit,
) {
    var label by remember { mutableStateOf(initial?.label ?: PickupAddressRules.PRESET_LABELS.first()) }
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var phone by remember { mutableStateOf(initial?.phone.orEmpty()) }
    var detail by remember { mutableStateOf(initial?.detail.orEmpty()) }
    var isDefault by remember { mutableStateOf(initial?.isDefault ?: false) }
    var submitted by remember { mutableStateOf(false) }
    val validation = PickupAddressRules.validate(name, phone, detail, label)

    AuiDialog(onDismissRequest = onDismiss) {
        Text(
            text = if (initial == null) "新增地址" else "编辑地址",
            style = AuiType.CardTitle,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            PickupAddressRules.PRESET_LABELS.forEach { preset ->
                AuiFilterChip(
                    text = preset,
                    selected = label == preset,
                    onClick = { label = preset },
                )
            }
        }
        Spacer(Modifier.height(6.dp))

        OutlinedTextField(
            value = label,
            onValueChange = { label = it.take(PickupAddressRules.MAX_LABEL_LEN + 2) },
            label = { Text("标签") },
            singleLine = true,
            isError = submitted && validation.labelError != null,
            supportingText = if (submitted && validation.labelError != null) {
                { Text(validation.labelError.orEmpty()) }
            } else {
                null
            },
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("收件人") },
            singleLine = true,
            isError = submitted && validation.nameError != null,
            supportingText = if (submitted && validation.nameError != null) {
                { Text(validation.nameError.orEmpty()) }
            } else {
                null
            },
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = phone,
            onValueChange = { phone = it.filter { ch -> ch.isDigit() }.take(PickupAddressRules.PHONE_LENGTH) },
            label = { Text("手机号") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            isError = submitted && validation.phoneError != null,
            supportingText = if (submitted && validation.phoneError != null) {
                { Text(validation.phoneError.orEmpty()) }
            } else {
                null
            },
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = detail,
            onValueChange = { detail = it },
            label = { Text("详细地址") },
            minLines = 2,
            maxLines = 3,
            isError = submitted && validation.detailError != null,
            supportingText = if (submitted && validation.detailError != null) {
                { Text(validation.detailError.orEmpty()) }
            } else {
                null
            },
            modifier = Modifier.fillMaxWidth(),
        )
        AuiSwitchRow(
            title = "设为默认地址",
            checked = isDefault,
            onCheckedChange = { isDefault = it },
        )
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDismiss) {
                Text("取消", style = AuiType.Button)
            }
            TextButton(onClick = {
                submitted = true
                if (validation.ok) {
                    onSave(
                        AddressDraft(
                            id = initial?.id,
                            label = label.trim(),
                            name = name.trim(),
                            phone = phone.trim(),
                            detail = detail.trim(),
                            isDefault = isDefault,
                        ),
                    )
                }
            }) {
                Text("保存", style = AuiType.Button)
            }
        }
    }
}
