package com.palmzzu.app.ui.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.palmzzu.app.ui.components.AuiGlassPanel
import com.palmzzu.app.ui.components.AuiTopBar
import com.palmzzu.app.ui.components.AuiType
import com.palmzzu.app.ui.components.LocalMotionScale
import com.palmzzu.app.ui.components.motionTween
import com.palmzzu.app.ui.components.rememberTapHaptic
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.palmzzu.app.data.ai.AiProvider
import com.palmzzu.app.data.ai.AiProviderConfig
import com.palmzzu.app.ui.components.GlassCard

/**
 * 更多 → 账号 → AI 服务设置。
 *
 * 只配置 OpenAI 兼容的服务；不会自动调用，也不经过项目后端。
 * 保存前必须先通过「测试连接」，避免把打不通的 Key 存进去。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiProviderScreen(
    onBack: () -> Unit,
    vm: AiProviderViewModel = viewModel(),
) {
    if (com.palmzzu.app.ui.theme.LocalDuiTheme) {
        AiProviderDuiScreen(onBack = onBack, vm = vm)
        return
    }
    val ui by vm.ui.collectAsStateWithLifecycle()
    val scheme = MaterialTheme.colorScheme
    val motionScale = LocalMotionScale.current
    val tapHaptic = rememberTapHaptic()
    val saveContainer by animateColorAsState(
        targetValue = if (ui.canSave) scheme.primary else scheme.onSurface.copy(alpha = 0.12f),
        animationSpec = motionTween(180, motionScale),
        label = "aiSaveContainer",
    )
    val saveContent by animateColorAsState(
        targetValue = if (ui.canSave) scheme.onPrimary else scheme.onSurface.copy(alpha = 0.38f),
        animationSpec = motionTween(180, motionScale),
        label = "aiSaveContent",
    )
    val testContent by animateColorAsState(
        targetValue = if (ui.testing) scheme.onSurface.copy(alpha = 0.38f) else scheme.primary,
        animationSpec = motionTween(180, motionScale),
        label = "aiTestContent",
    )
    LaunchedEffect(ui.showSavedDialog) {
        if (ui.showSavedDialog) tapHaptic()
    }

    Scaffold(
        topBar = {
            AuiTopBar(
                title = "AI 服务设置",
                onBack = onBack,
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            GlassCard(Modifier.fillMaxWidth()) {
                Column(
                    Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("AI 检查与 AI 提炼", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "作业系统点「检查一下」时，用它读题并判断你写得对不对；" +
                            "资讯页的「AI 提炼 / AI 速览」也用同一份配置。只有你主动点的时候才会上传内容，不会自动跑。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        AiProvider.entries.forEachIndexed { index, provider ->
                            SegmentedButton(
                                selected = ui.provider == provider,
                                onClick = { vm.selectProvider(provider) },
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = index,
                                    count = AiProvider.entries.size,
                                ),
                            ) {
                                Text(provider.label)
                            }
                        }
                    }
                }
            }

            // 已经存过 Key：不再显示整块表单，只留一个显眼的「清除并重新设置」
            if (ui.hasKey) {
                GlassCard(Modifier.fillMaxWidth()) {
                    Column(
                        Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            "已保存 ${ui.provider.label} 的 API Key",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        // 只给不可逆指纹：能认出"是哪一把"，又不会把 Key 露出来
                        ui.keyFingerprint?.let { fingerprint ->
                            Text(
                                "指纹 $fingerprint",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Button(
                            onClick = {
                                tapHaptic()
                                vm.clearKey()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                        ) {
                            Text("清除并重新设置 AI-key", style = MaterialTheme.typography.titleSmall)
                        }
                    }
                }
            } else {
                GlassCard(Modifier.fillMaxWidth()) {
                    Column(
                        Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        OutlinedTextField(
                            value = ui.baseUrl,
                            onValueChange = vm::setBaseUrl,
                            label = { Text("Base URL") },
                            placeholder = { Text(AiProviderConfig.DEFAULT_BASE_URL) },
                            supportingText = { Text("留空用 DeepSeek；保存时自动补 /chat/completions") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        OutlinedTextField(
                            value = ui.model,
                            onValueChange = vm::setModel,
                            label = { Text("模型") },
                            placeholder = { Text(AiProviderConfig.DEFAULT_MODEL) },
                            supportingText = { Text("留空用 deepseek-chat；自定义服务填它实际的模型名") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        OutlinedTextField(
                            value = ui.keyInput,
                            onValueChange = vm::setKey,
                            label = { Text("API Key") },
                            placeholder = { Text("sk-...") },
                            supportingText = { Text("只存在本机加密存储里，不进备份、不写日志") },
                            singleLine = true,
                            visualTransformation = if (ui.showKey) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            trailingIcon = {
                                IconButton(onClick = vm::toggleShowKey) {
                                    Icon(
                                        if (ui.showKey) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                        contentDescription = if (ui.showKey) "隐藏 Key" else "显示 Key",
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )

                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedButton(
                                onClick = vm::test,
                                enabled = !ui.testing,
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = testContent,
                                    disabledContentColor = testContent,
                                ),
                                modifier = Modifier.weight(1f),
                            ) {
                                if (ui.testing) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.padding(end = 8.dp).size(16.dp),
                                        strokeWidth = 2.dp,
                                    )
                                }
                                Text("测试连接")
                            }
                            // 没测试通过之前不给存：按钮置灰，原因写在下面小字里
                            Button(
                                onClick = vm::save,
                                enabled = ui.canSave,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = saveContainer,
                                    contentColor = saveContent,
                                    disabledContainerColor = saveContainer,
                                    disabledContentColor = saveContent,
                                ),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("保存")
                            }
                        }

                        AnimatedVisibility(
                            visible = !ui.canSave,
                            enter = fadeIn(motionTween(160, motionScale)),
                            exit = fadeOut(motionTween(120, motionScale)),
                        ) {
                            Text(
                                "保存失败：还没通过连接测试，先点「测试连接」",
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.error,
                            )
                        }

                        AnimatedContent(
                            targetState = ui.message to ui.messageIsError,
                            transitionSpec = {
                                fadeIn(motionTween(160, motionScale)) togetherWith
                                    fadeOut(motionTween(120, motionScale))
                            },
                            label = "aiMessage",
                        ) { state ->
                            val message = state.first
                            if (message != null) {
                                Text(
                                    text = message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (state.second) scheme.error else scheme.primary,
                                )
                            }
                        }
                    }
                }
            }

            Text(
                "AI 生成内容可能有误；重要时间、地点与资格以官网原文为准。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (ui.showSavedDialog) {
        Dialog(
            onDismissRequest = {
                vm.dismissSavedDialog()
                onBack()
            },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            var appeared by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { appeared = true }
            val dialogScale by animateFloatAsState(
                targetValue = if (appeared) 1f else 0.94f,
                animationSpec = motionTween(180, motionScale),
                label = "aiSavedDialogScale",
            )
            val dialogAlpha by animateFloatAsState(
                targetValue = if (appeared) 1f else 0f,
                animationSpec = motionTween(140, motionScale),
                label = "aiSavedDialogAlpha",
            )
            AuiGlassPanel(
                modifier = Modifier
                    .padding(horizontal = 20.dp)
                    .widthIn(max = 340.dp)
                    .fillMaxWidth()
                    .graphicsLayer {
                        scaleX = dialogScale
                        scaleY = dialogScale
                        alpha = dialogAlpha
                    },
            ) {
                Text("AI-key 设置成功！", style = AuiType.CardTitle)
                Spacer(Modifier.height(8.dp))
                Text(
                    "现在可以用「检查一下」和「AI 提炼」了。",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(
                        onClick = {
                            vm.dismissSavedDialog()
                            onBack()
                        },
                    ) { Text("确认") }
                }
            }
        }
    }
}
