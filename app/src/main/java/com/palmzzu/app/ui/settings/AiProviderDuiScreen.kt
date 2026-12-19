package com.palmzzu.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.palmzzu.app.data.ai.AiProvider
import com.palmzzu.app.data.ai.AiProviderConfig
import com.palmzzu.app.ui.components.ai.AiAlertTone
import com.palmzzu.app.ui.components.ai.AiButton
import com.palmzzu.app.ui.components.ai.AiButtonSize
import com.palmzzu.app.ui.components.ai.AiButtonVariant
import com.palmzzu.app.ui.components.ai.AiCard
import com.palmzzu.app.ui.components.ai.AiDialog
import com.palmzzu.app.ui.components.ai.AiHeroCard
import com.palmzzu.app.ui.components.ai.AiIconButton
import com.palmzzu.app.ui.components.ai.AiInlineAlert
import com.palmzzu.app.ui.components.ai.AiMarkPool
import androidx.compose.ui.graphics.luminance
import com.palmzzu.app.ui.homework.CheckIcon
import com.palmzzu.app.ui.components.ai.AiPillTabs
import com.palmzzu.app.ui.components.ai.AiSparkMark
import com.palmzzu.app.ui.components.ai.AiSwitchRow
import com.palmzzu.app.ui.components.ai.AiTextField
import com.palmzzu.app.ui.components.dui.DuiCentered
import com.palmzzu.app.ui.components.dui.DuiIconTile
import com.palmzzu.app.ui.components.dui.DuiIconTone
import com.palmzzu.app.ui.components.dui.DuiPage
import com.palmzzu.app.ui.components.dui.DuiRing72
import com.palmzzu.app.ui.components.dui.DuiStatTone
import com.palmzzu.app.ui.components.dui.DuiStatusChip
import com.palmzzu.app.ui.components.dui.DuiTopBar
import com.palmzzu.app.ui.theme.AiRadius
import com.palmzzu.app.ui.theme.AiSize
import com.palmzzu.app.ui.theme.AiSpacing
import com.palmzzu.app.ui.theme.AiType

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AiProviderDuiScreen(
    onBack: () -> Unit,
    vm: AiProviderViewModel,
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val scheme = MaterialTheme.colorScheme
    val scrollState = rememberScrollState()
    val fontScale = LocalDensity.current.fontScale
    var showClearConfirm by remember { mutableStateOf(false) }

    val keyMissing = !ui.hasKey && ui.keyInput.isBlank()
    val messageLooksAuth = ui.messageIsError && (ui.message?.contains("Key", true) == true ||
        ui.message?.contains("鉴权", true) == true || ui.message?.contains("401") == true)
    val keyError = messageLooksAuth
    val urlError = ui.messageIsError && ui.baseUrl.isNotBlank() && (
        ui.message?.contains("地址", true) == true ||
            ui.message?.contains("URL", true) == true ||
            ui.message?.contains("http", true) == true
        )

    DuiPage(
        topBar = {
            DuiTopBar(
                title = "AI 服务设置",
                onBack = onBack,
                scrollState = scrollState,
            )
        },
    ) { inner ->
        DuiCentered(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner)
                .verticalScroll(scrollState)
                .padding(top = 8.dp, bottom = 32.dp),
            maxWidth = AiSize.SettingsMax,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                AiHeroCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        AiMarkPool(size = 40.dp, shape = RoundedCornerShape(AiRadius.Sm)) {
                            AiSparkMark(size = 20.dp)
                        }
                        Text(
                            text = "让 AI 帮你检查与提炼",
                            style = AiType.CardTitle.copy(fontSize = 18.sp, lineHeight = 24.sp),
                            color = scheme.onSurface,
                        )
                    }
                    Text(
                        text = "作业系统点「检查一下」时，用它读题并判断你写得对不对；资讯页的「AI 提炼 / AI 速览」也用同一份配置。只有你主动点的时候才会上传内容，不会自动跑。",
                        style = AiType.Body,
                        color = scheme.onSurfaceVariant,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf("本机加密存储", "不进备份", "不写日志").forEach { label ->
                            DuiStatusChip(text = label, tone = DuiStatTone.Neutral)
                        }
                    }
                }

                Text(
                    text = "服务商",
                    style = AiType.SectionTitle,
                    color = scheme.onSurfaceVariant,
                )
                AiPillTabs(
                    tabs = AiProvider.entries.map { it.label },
                    selectedIndex = ui.provider.ordinal,
                    onSelect = { index -> vm.selectProvider(AiProvider.entries[index]) },
                    modifier = Modifier.fillMaxWidth(),
                )

                if (ui.hasKey) {
                    AiCard(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            DuiIconTile(
                                icon = Icons.Filled.CheckCircle,
                                size = 36.dp,
                                tone = DuiIconTone.Primary,
                            )
                            Text(
                                text = "已保存 ${ui.provider.label} 的 API Key",
                                style = AiType.CardTitle,
                                color = scheme.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        ui.keyFingerprint?.let { fingerprint ->
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "指纹",
                                    style = AiType.Caption,
                                    color = scheme.onSurfaceVariant,
                                )
                                Text(
                                    text = fingerprint,
                                    style = AiType.Code,
                                    color = scheme.onSurface,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 4.dp, vertical = 6.dp),
                                )
                            }
                        }
                        Text(
                            text = "要更换服务商或 Key，请先清除后再重新配置并测试连接。",
                            style = AiType.Body,
                            color = scheme.onSurfaceVariant,
                        )
                        AiButton(
                            text = "清除并重新设置 AI-key",
                            onClick = { showClearConfirm = true },
                            variant = AiButtonVariant.Danger,
                            size = AiButtonSize.L,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                } else {
                    AiCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ai_settings_form"),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        val fieldEnabled = !ui.testing
                        AiTextField(
                            value = ui.keyInput,
                            onValueChange = vm::setKey,
                            label = "API Key *",
                            placeholder = "sk-...",
                            supportingText = if (keyError) {
                                ui.message ?: "Key 校验失败，请检查后重试"
                            } else {
                                "只存在本机加密存储里，不进备份、不写日志"
                            },
                            isError = keyError,
                            enabled = fieldEnabled,
                            leadingIcon = Icons.Filled.Lock,
                            trailingIcon = {
                                AiIconButton(
                                    onClick = vm::toggleShowKey,
                                    contentDescription = if (ui.showKey) "隐藏 Key" else "显示 Key",
                                    icon = if (ui.showKey) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                    variant = AiButtonVariant.Ghost,
                                    size = AiSize.Touch,
                                )
                            },
                            visualTransformation = if (ui.showKey) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Next,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        AiSwitchRow(
                            title = "显示 API Key",
                            checked = ui.showKey,
                            onCheckedChange = { vm.toggleShowKey() },
                            enabled = fieldEnabled,
                            modifier = Modifier.testTag("ai_key_switch"),
                        )
                        Text(
                            text = "可选：模型与地址",
                            style = AiType.SectionTitle,
                            color = scheme.onSurfaceVariant,
                        )
                        AiTextField(
                            value = ui.model,
                            onValueChange = vm::setModel,
                            label = "模型（可选）",
                            placeholder = AiProviderConfig.DEFAULT_MODEL,
                            supportingText = "留空用 deepseek-chat；自定义服务填它实际的模型名",
                            enabled = fieldEnabled,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        AiTextField(
                            value = ui.baseUrl,
                            onValueChange = vm::setBaseUrl,
                            label = "Base URL（可选）",
                            placeholder = AiProviderConfig.DEFAULT_BASE_URL,
                            supportingText = if (urlError) {
                                ui.message ?: "地址格式不正确"
                            } else {
                                "留空用 DeepSeek；保存时自动补 /chat/completions"
                            },
                            isError = urlError,
                            enabled = fieldEnabled,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Uri,
                                imeAction = ImeAction.Done,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )

                        when {
                            ui.testing -> {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    DuiRing72(size = 16.dp)
                                    Text(
                                        text = "正在连接…",
                                        style = AiType.Meta,
                                        color = scheme.onSurfaceVariant,
                                    )
                                }
                            }
                            ui.testPassed -> {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.CheckCircle,
                                        contentDescription = null,
                                        tint = scheme.primary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = "连接成功，可以保存了",
                                        style = AiType.Meta,
                                        color = scheme.primary,
                                    )
                                }
                            }
                            ui.message != null && ui.messageIsError -> {
                                AiInlineAlert(
                                    text = ui.message.orEmpty(),
                                    title = "连接失败",
                                    tone = AiAlertTone.Error,
                                )
                            }
                            ui.message != null -> {
                                AiInlineAlert(
                                    text = ui.message.orEmpty(),
                                    tone = AiAlertTone.Success,
                                )
                            }
                            else -> {
                                Text(
                                    text = if (keyMissing) {
                                        "先填入 API Key，再点「测试连接」；通过后才能保存"
                                    } else {
                                        "先点「测试连接」，通过后才能保存"
                                    },
                                    style = AiType.Meta,
                                    color = scheme.onSurfaceVariant,
                                )
                            }
                        }

                        BoxWithConstraints(Modifier.fillMaxWidth()) {
                            val stackButtons = maxWidth < 340.dp || fontScale >= 1.4f
                            if (stackButtons) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    AiButton(
                                        text = if (ui.testing) "正在测试…" else "测试连接",
                                        onClick = vm::test,
                                        variant = AiButtonVariant.Secondary,
                                        size = AiButtonSize.L,
                                        enabled = !ui.testing,
                                        loading = ui.testing,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("ai_test_btn"),
                                    )
                                    AiButton(
                                        text = "保存",
                                        onClick = vm::save,
                                        variant = AiButtonVariant.Primary,
                                        size = AiButtonSize.L,
                                        enabled = ui.canSave,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("ai_save_btn"),
                                    )
                                }
                            } else {
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    AiButton(
                                        text = if (ui.testing) "正在测试…" else "测试连接",
                                        onClick = vm::test,
                                        variant = AiButtonVariant.Secondary,
                                        size = AiButtonSize.L,
                                        enabled = !ui.testing,
                                        loading = ui.testing,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("ai_test_btn"),
                                    )
                                    AiButton(
                                        text = "保存",
                                        onClick = vm::save,
                                        variant = AiButtonVariant.Primary,
                                        size = AiButtonSize.L,
                                        enabled = ui.canSave,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("ai_save_btn"),
                                    )
                                }
                            }
                        }
                    }
                }

                Text(
                    text = "AI 生成内容可能有误；重要时间、地点与资格以官网原文为准。",
                    style = AiType.Caption,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }

    if (showClearConfirm) {
        AiDialog(
            onDismissRequest = { showClearConfirm = false },
            title = "清除这把 API Key？",
            message = "清除后「检查一下」「AI 速览 / 提炼」会暂停，直到重新配置并通过连接测试。",
            confirmLabel = "清除",
            onConfirm = {
                showClearConfirm = false
                vm.clearKey()
            },
            dismissLabel = "取消",
            onDismiss = { showClearConfirm = false },
            confirmVariant = AiButtonVariant.Danger,
        )
    }

    if (ui.showSavedDialog) {
        AiDialog(
            onDismissRequest = {
                vm.dismissSavedDialog()
                onBack()
            },
            title = "AI 服务已就绪",
            message = "现在可以用「检查一下」和「AI 速览 / 提炼」了。",
            confirmLabel = "开始使用",
            onConfirm = {
                vm.dismissSavedDialog()
                onBack()
            },
            icon = {
                AiMarkPool(size = 56.dp) {
                    CheckIcon(
                        light = scheme.surface.luminance() > 0.5f,
                        simple = false,
                        hover = 0f,
                        sizeDp = 44f,
                        contentDescription = null,
                    )
                }
            },
        )
    }
}