package com.palmzzu.app.ui.pickup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.palmzzu.app.domain.pickup.PickupManualAddRules
import com.palmzzu.app.domain.pickup.PickupPackage
import com.palmzzu.app.domain.pickup.PickupStationRules
import com.palmzzu.app.ui.components.AuiBottomSheet
import com.palmzzu.app.ui.components.AuiFilterChip
import com.palmzzu.app.ui.components.AuiType

/**
 * 手动添加「自定义包裹」底部弹层（参考菜鸟驿站添加包裹流程）。
 *
 * 快递公司 + 订单号/运单号必填；输入单号时按常见前缀自动识别快递公司，可点 chip 改选。
 * 取件码与驿站位置选填：取件码在卡片上以大字展示；驿站位置不填时由取件码推导（松园/柳园），
 * 否则归「其他驿站」。添加成功后卡片来源徽标显示「自定义包裹」。
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun PickupManualAddSheet(
    vm: PickupViewModel,
    onDismiss: () -> Unit,
    onAdded: (PickupPackage) -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    var courier by rememberSaveable { mutableStateOf("") }
    var orderNo by rememberSaveable { mutableStateOf("") }
    var pickupCode by rememberSaveable { mutableStateOf("") }
    var station by rememberSaveable { mutableStateOf("") }
    var manualCourier by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }

    val detected = remember(orderNo) { PickupManualAddRules.detectCourier(orderNo) }
    LaunchedEffect(detected) {
        if (!manualCourier && !detected.isNullOrBlank()) courier = detected
    }
    val normalizedCode = remember(pickupCode) { PickupManualAddRules.normalizePickupCode(pickupCode) }
    val derivedStation = remember(normalizedCode) { PickupStationRules.stationForPickupCode(normalizedCode) }

    fun submit() {
        if (saving) return
        val normalizedNo = PickupManualAddRules.normalizeOrderNo(orderNo)
        if (normalizedNo == null) {
            error = "请输入有效的订单号或运单号（6–32 位字母数字）"
            return
        }
        if (courier.isBlank()) {
            error = "请选择快递公司"
            return
        }
        error = null
        saving = true
        vm.addCustomPackage(courier, normalizedNo, pickupCode, station) { result ->
            saving = false
            result.onSuccess(onAdded)
                .onFailure { error = it.message ?: "添加失败，请稍后重试" }
        }
    }

    AuiBottomSheet(onDismissRequest = onDismiss) { dismiss ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(bottom = 6.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("添加自定义包裹", style = AuiType.CardTitle, color = scheme.onSurface)
                Text(
                    text = "选择快递公司并填写订单号，添加后出现在「待取件」",
                    style = AuiType.Meta,
                    color = scheme.onSurfaceVariant,
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("快递公司", style = AuiType.RowTitle, color = scheme.onSurface)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PickupManualAddRules.COURIERS.forEach { item ->
                        AuiFilterChip(
                            text = item,
                            selected = courier == item,
                            onClick = {
                                courier = item
                                manualCourier = true
                                error = null
                            },
                        )
                    }
                }
                if (!detected.isNullOrBlank() && courier == detected) {
                    Text(
                        text = "已根据单号识别：$detected，可点选其他公司修改",
                        style = AuiType.Meta,
                        color = scheme.primary,
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("订单号", style = AuiType.RowTitle, color = scheme.onSurface)
                OutlinedTextField(
                    value = orderNo,
                    onValueChange = {
                        orderNo = it.replace("\n", "").take(40)
                        error = null
                    },
                    placeholder = { Text("订单号 / 运单号，如 JT5558472700371") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Ascii,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("取件信息（选填）", style = AuiType.RowTitle, color = scheme.onSurface)
                OutlinedTextField(
                    value = pickupCode,
                    onValueChange = { pickupCode = it.replace("\n", "").take(24) },
                    placeholder = { Text("取件码，如 617-4-5403") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Ascii,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = station,
                    onValueChange = { station = it.replace("\n", "").take(30) },
                    placeholder = { Text("驿站位置，如 柳园驿站 / 菜鸟驿站") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth(),
                )
                val hint = when {
                    normalizedCode.isNotBlank() && derivedStation != null ->
                        "取件码对应驿站：$derivedStation（未填驿站位置时自动使用）"
                    normalizedCode.isNotBlank() ->
                        "未填驿站位置时，卡片归入「其他驿站」"
                    else ->
                        "取件码与驿站位置会展示在卡片上；驿站位置可留空自动识别"
                }
                Text(hint, style = AuiType.Meta, color = scheme.onSurfaceVariant)
            }

            error?.let { message ->
                Text(
                    text = message,
                    style = AuiType.Meta,
                    color = scheme.error,
                    fontWeight = FontWeight.Medium,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = { if (!saving) dismiss() },
                    enabled = !saving,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) {
                    Text("取消", style = AuiType.Button)
                }
                Button(
                    onClick = { submit() },
                    enabled = !saving && orderNo.isNotBlank() && courier.isNotBlank(),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) {
                    if (saving) {
                        CircularProgressIndicator(
                            modifier = Modifier.padding(end = 8.dp).size(16.dp),
                            strokeWidth = 2.dp,
                            color = scheme.onPrimary,
                        )
                        Text("添加中…", style = AuiType.Button)
                    } else {
                        Text("添加到待取件", style = AuiType.Button)
                    }
                }
            }

            Text(
                text = "添加的包裹只保存在本机，来源显示为「自定义包裹」",
                style = AuiType.Meta,
                color = scheme.onSurfaceVariant,
            )
        }
    }
}