package com.palmzzu.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.palmzzu.app.AppGraph
import com.palmzzu.app.data.ai.AiEndpoint
import com.palmzzu.app.data.ai.AiKeyFingerprint
import com.palmzzu.app.data.ai.AiProvider
import com.palmzzu.app.data.ai.AiProviderConfig
import com.palmzzu.app.data.ai.AiSummaryClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AiSettingsUi(
    val provider: AiProvider = AiProvider.DEEPSEEK,
    val baseUrl: String = "",
    val model: String = "",
    /** 只存用户这次新输入的 Key；留空表示沿用已保存的 Key */
    val keyInput: String = "",
    val hasKey: Boolean = false,
    /** Key 的不可逆指纹，用来区分"存的是哪一把"，不含 Key 片段 */
    val keyFingerprint: String? = null,
    val showKey: Boolean = false,
    val testing: Boolean = false,
    /** 本轮配置是否通过了连接测试；没通过不允许保存 */
    val testPassed: Boolean = false,
    /** 保存成功后弹「AI-key 设置成功」，确认即退出本页 */
    val showSavedDialog: Boolean = false,
    val message: String? = null,
    val messageIsError: Boolean = false,
) {
    /** 只要改动过任一配置，之前那次"测试通过"就作废 */
    val canSave: Boolean get() = testPassed && !testing
}

class AiProviderViewModel : ViewModel() {
    private val store = AppGraph.aiProviderStore
    private val client = AiSummaryClient()

    private val _ui = MutableStateFlow(
        store.config.value.let { config ->
            AiSettingsUi(
                provider = config.provider,
                baseUrl = config.baseUrl,
                model = config.model,
                hasKey = config.configured,
                keyFingerprint = AiKeyFingerprint.of(config.apiKey),
            )
        },
    )
    val ui: StateFlow<AiSettingsUi> = _ui.asStateFlow()

    fun selectProvider(provider: AiProvider) {
        _ui.update { it.copy(provider = provider, message = null, testPassed = false) }
    }

    fun setBaseUrl(value: String) =
        _ui.update { it.copy(baseUrl = value, message = null, testPassed = false) }

    fun setModel(value: String) =
        _ui.update { it.copy(model = value, message = null, testPassed = false) }

    fun setKey(value: String) =
        _ui.update { it.copy(keyInput = value, message = null, testPassed = false) }

    fun toggleShowKey() = _ui.update { it.copy(showKey = !it.showKey) }

    fun save() {
        val state = _ui.value
        if (!state.testPassed) {
            _ui.update {
                it.copy(
                    message = "保存失败：还没通过连接测试，先点「测试连接」",
                    messageIsError = true,
                )
            }
            return
        }
        val error = AiEndpoint.validate(state.baseUrl)
        if (error != null) {
            _ui.update { it.copy(message = "保存失败：$error", messageIsError = true) }
            return
        }
        val saved = store.save(
            provider = state.provider,
            baseUrl = state.baseUrl,
            model = state.model,
            apiKey = state.keyInput.takeIf(String::isNotBlank),
        )
        _ui.update {
            it.copy(
                keyInput = "",
                hasKey = store.config.value.configured,
                keyFingerprint = AiKeyFingerprint.of(store.config.value.apiKey),
                // 成功：交给成功弹窗；失败：小字写清原因
                message = if (saved) null else "保存失败：系统密钥存储不可用",
                messageIsError = !saved,
                showSavedDialog = saved,
            )
        }
    }

    /** 成功弹窗点了「确认」 */
    fun dismissSavedDialog() = _ui.update { it.copy(showSavedDialog = false) }

    fun clearKey() {
        val cleared = store.clearKey()
        _ui.update {
            it.copy(
                keyInput = "",
                hasKey = store.config.value.configured,
                keyFingerprint = AiKeyFingerprint.of(store.config.value.apiKey),
                testPassed = false,
                message = if (cleared) "已清除 API Key" else "清除失败：系统密钥存储不可用",
                messageIsError = !cleared,
            )
        }
    }

    fun test() {
        if (_ui.value.testing) return
        val state = _ui.value
        val baseError = AiEndpoint.validate(state.baseUrl)
        if (baseError != null) {
            _ui.update { it.copy(message = baseError, messageIsError = true) }
            return
        }
        val config = AiProviderConfig(
            provider = state.provider,
            baseUrl = state.baseUrl,
            model = state.model,
            apiKey = state.keyInput.ifBlank { store.config.value.apiKey },
        )
        if (!config.configured) {
            _ui.update { it.copy(message = "请先填写 API Key", messageIsError = true) }
            return
        }

        viewModelScope.launch {
            _ui.update { it.copy(testing = true, message = null) }
            val result = runCatching { client.test(config) }
            _ui.update { current ->
                // 测试期间用户可能改了配置：只有当前输入仍与发起测试时一致，才认这次测试结果。
                // 首次填写的新 Key 还没存进 store，不能拿 store 里的旧空值来比对，
                // 否则第一次配置永远会被判成「配置已修改」，保存按钮一直不可用。
                val currentEffectiveKey = current.keyInput.ifBlank { store.config.value.apiKey }
                val unchanged = current.provider == state.provider &&
                    current.baseUrl == state.baseUrl &&
                    current.model == state.model &&
                    current.keyInput == state.keyInput &&
                    currentEffectiveKey == config.apiKey
                val passed = result.isSuccess && unchanged
                current.copy(
                    testing = false,
                    testPassed = passed,
                    message = when {
                        result.isFailure -> "连接失败：${result.exceptionOrNull()?.message ?: "请检查网络或接口地址"}"
                        !unchanged -> "配置已修改，请重新测试"
                        else -> "连接成功：${config.effectiveModel} · ${result.getOrNull()}"
                    },
                    messageIsError = !passed,
                )
            }
        }
    }
}
