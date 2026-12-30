package com.palmzzu.app.ui.pickup

import android.Manifest
import android.annotation.SuppressLint
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.palmzzu.app.domain.pickup.IdentityCode
import com.palmzzu.app.domain.pickup.PickupError
import com.palmzzu.app.domain.pickup.PickupSource
import com.palmzzu.app.domain.pickup.PddSmsCodeSentException
import com.palmzzu.app.ui.components.AuiDialog
import com.palmzzu.app.ui.components.AuiSectionTitle
import com.palmzzu.app.ui.components.AuiTopBar
import com.palmzzu.app.ui.components.AuiType
import com.palmzzu.app.ui.components.GlassCard
import com.palmzzu.app.ui.components.StatusPill
import com.palmzzu.app.ui.theme.AuiSpacing
import kotlinx.coroutines.launch

/** 账号页（路由 pickup_accounts）：本地提取权限 + 三个可用平台账号 + 菜鸟身份码。 */
@Composable
fun PickupAccountsScreen(
    onBack: () -> Unit,
    onShowIdentityCode: (IdentityCode) -> Unit = {},
    vm: PickupViewModel = viewModel(),
) {
    val context = LocalContext.current
    val states by vm.loginStates.collectAsStateWithLifecycle()
    val errors by vm.platformErrors.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var notifListener by remember { mutableStateOf(isNotificationListenerEnabled(context)) }
    var smsGranted by remember { mutableStateOf(hasSmsPermission(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        notifListener = isNotificationListenerEnabled(context)
        smsGranted = hasSmsPermission(context)
    }
    val smsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        smsGranted = granted
    }

    var loginTarget by remember { mutableStateOf<PickupSource?>(null) }
    var prefillPhone by remember { mutableStateOf("") }
    var prefillMessage by remember { mutableStateOf<String?>(null) }
    var prefillVerification by remember { mutableStateOf<PickupError.NeedsVerification?>(null) }
    var showQrDialog by remember { mutableStateOf(false) }
    var quickReloginBusy by remember { mutableStateOf(false) }
    var rememberedPddPhone by remember { mutableStateOf<String?>(null) }
    val pddAutoRelogin by vm.pddAutoReloginEnabled.collectAsStateWithLifecycle()
    LaunchedEffect(states[PickupSource.PDD]) {
        vm.loadRememberedPhone(PickupSource.PDD) { rememberedPddPhone = it }
    }

    fun toast(text: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(text)
        }
    }

    fun startQuickRelogin() {
        if (quickReloginBusy) return
        if (rememberedPddPhone.isNullOrBlank()) {
            prefillPhone = ""
            prefillMessage = "首次使用请先输入一次手机号完成登录，之后会记住手机号"
            prefillVerification = null
            loginTarget = PickupSource.PDD
            return
        }
        quickReloginBusy = true
        vm.autoReloginPdd(hasSmsPermission = smsGranted) { r ->
            quickReloginBusy = false
            val err = r.exceptionOrNull()
            when (err) {
                null -> toast("拼多多重登成功")
                is PddSmsCodeSentException -> {
                    prefillPhone = err.phone
                    prefillMessage = err.message
                    prefillVerification = null
                    loginTarget = PickupSource.PDD
                }
                is PickupError.NeedsVerification -> {
                    prefillPhone = rememberedPddPhone.orEmpty()
                    prefillMessage = null
                    prefillVerification = err
                    loginTarget = PickupSource.PDD
                }
                else -> toast(err.message ?: "重登未完成，请改用扫码或短信登录")
            }
        }
    }
    var confirmLogout by remember { mutableStateOf<PickupSource?>(null) }
    var identityCode by remember { mutableStateOf<IdentityCode?>(null) }
    var identityLoading by remember { mutableStateOf(false) }
    var identityNotice by remember { mutableStateOf<String?>(null) }

    fun loadIdentity() {
        if (identityLoading) return
        identityLoading = true
        identityNotice = null
        vm.fetchIdentityCode { r ->
            identityLoading = false
            r.onSuccess { identityCode = it }
                .onFailure {
                    val msg = it.message ?: "身份码获取失败"
                    identityNotice = msg
                    scope.launch {
                        snackbarHostState.currentSnackbarData?.dismiss()
                        snackbarHostState.showSnackbar(msg)
                    }
                }
        }
    }


    Scaffold(
        containerColor = Color.Transparent,
        topBar = { AuiTopBar(title = "快递账号与权限", onBack = onBack) },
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
            AuiSectionTitle(text = "本地提取")
            GlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("读取取件短信", style = AuiType.RowTitle, modifier = Modifier.weight(1f))
                        StatusPill(
                            text = if (smsGranted) "已开启" else "未开启",
                            tint = if (smsGranted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (!smsGranted) {
                        OutlinedButton(
                            onClick = { smsLauncher.launch(Manifest.permission.READ_SMS) },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("授权读取短信") }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("读取通知栏取件通知", style = AuiType.RowTitle, modifier = Modifier.weight(1f))
                        StatusPill(
                            text = if (notifListener) "已开启" else "未开启",
                            tint = if (notifListener) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    OutlinedButton(
                        onClick = { openNotificationAccessSettings(context) },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(if (notifListener) "管理通知使用权" else "去开启通知使用权") }
                    TextButton(onClick = { openAppNotificationSettings(context) }) {
                        Text("通知设置（新到提醒）")
                    }
                    Text(
                        text = "本地提取只在本机解析短信用来生成取件码，不会上传到任何服务器；短信和通知 7 天后自动清理。",
                        style = AuiType.Meta,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            AuiSectionTitle(text = "平台账号（只读同步）")
            listOf(
                PickupSource.PDD to "拼多多：读取待取件、在途与待发货订单，支持短信验证码登录",
                PickupSource.TAOBAO to "淘宝 / 菜鸟驿站：读取订单、驿站包裹、物流轨迹与身份码，支持短信验证码登录",
                PickupSource.SF to "顺丰：短信验证码登录，支持单号查询",
            ).forEach { (source, hint) ->
                val state = states[source]
                val needRelogin = state?.needRelogin == true
                GlassCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(source.displayName, style = AuiType.RowTitle, modifier = Modifier.weight(1f))
                            val statusText = when {
                                needRelogin -> "需重新登录"
                                state?.loggedIn == true -> "已登录"
                                else -> "未登录"
                            }
                            StatusPill(
                                text = statusText,
                                tint = when {
                                    needRelogin -> MaterialTheme.colorScheme.error
                                    state?.loggedIn == true && !state.needRelogin -> MaterialTheme.colorScheme.primary
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                        Text(hint, style = AuiType.Meta, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (needRelogin) {
                            Text(
                                "登录状态已失效，请用短信验证码重新登录后再同步",
                                style = AuiType.Meta,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        errors[source]?.let { err ->
                            Text("上次同步出错：$err", style = AuiType.Meta, color = MaterialTheme.colorScheme.error)
                        }
                        if (source == PickupSource.PDD) {
                            rememberedPddPhone?.let { ph ->
                                Text(
                                    "已记住手机号：${ph.take(3)}****${ph.takeLast(4)}（重登不用重输）",
                                    style = AuiType.Meta,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (needRelogin || state?.loggedIn != true) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = { startQuickRelogin() },
                                        enabled = !quickReloginBusy,
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Text(if (quickReloginBusy) "正在自动收验证码…" else "一键重登")
                                    }
                                    OutlinedButton(
                                        onClick = { showQrDialog = true },
                                        modifier = Modifier.weight(1f),
                                    ) { Text("扫码登录") }
                                }
                                TextButton(
                                    onClick = {
                                        prefillPhone = rememberedPddPhone.orEmpty()
                                        prefillMessage = null
                                        prefillVerification = null
                                        loginTarget = source
                                    },
                                ) { Text("手动输入手机号/验证码") }
                            } else {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = { confirmLogout = source },
                                        modifier = Modifier.weight(1f),
                                    ) { Text("退出登录") }
                                    OutlinedButton(
                                        onClick = { showQrDialog = true },
                                        modifier = Modifier.weight(1f),
                                    ) { Text("扫码授权登录") }
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text("掉线后自动抢回会话", style = AuiType.RowTitle)
                                    Text(
                                        "默认关闭（不跟官方 App 抢在线）；开启后掉线自动用已存手机号收码重登（30 分钟最多 2 次）",
                                        style = AuiType.Meta,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Switch(
                                    checked = pddAutoRelogin,
                                    onCheckedChange = { vm.setPddAutoRelogin(it) },
                                )
                            }
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (state?.loggedIn == true) {
                                    Button(onClick = { confirmLogout = source }, modifier = Modifier.weight(1f)) {
                                        Text("退出登录")
                                    }
                                } else {
                                    Button(onClick = { loginTarget = source }, modifier = Modifier.weight(1f)) {
                                        Text(if (needRelogin) "重新登录" else "登录")
                                    }
                                }
                                if (source == PickupSource.TAOBAO) {
                                    OutlinedButton(
                                        onClick = { loadIdentity() },
                                        modifier = Modifier.weight(1f),
                                    ) { Text("菜鸟身份码") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showQrDialog) {
        PddQrLoginDialog(
            vm = vm,
            onDismiss = { showQrDialog = false },
            onSuccess = {
                showQrDialog = false
                toast("拼多多扫码登录成功")
            },
        )
    }

    loginTarget?.let { source ->
        PlatformLoginDialog(
            source = source,
            vm = vm,
            initialPhone = prefillPhone,
            initialMessage = prefillMessage,
            initialVerification = prefillVerification,
            onDismiss = { loginTarget = null },
            onResult = { r ->
                r.onSuccess {
                    loginTarget = null
                    toast("${source.displayName} 登录成功")
                }.onFailure { toast(it.message ?: "登录失败") }
            },
        )
    }

    confirmLogout?.let { source ->
        AuiDialog(onDismissRequest = { confirmLogout = null }) {
            Text("退出 ${source.displayName} 账号？", style = AuiType.CardTitle)
            Text(
                text = "退出后只保留已同步到本地的包裹，之后不再同步新件。",
                style = AuiType.Meta,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextButton(onClick = { confirmLogout = null }, modifier = Modifier.weight(1f)) { Text("取消") }
                Button(
                    onClick = {
                        val target = source
                        confirmLogout = null
                        vm.logout(target) { r -> r.onFailure { toast(it.message ?: "退出失败") } }
                    },
                    modifier = Modifier.weight(1f),
                ) { Text("退出") }
            }
        }
    }

    identityCode?.let { code ->
        LaunchedEffect(code) { onShowIdentityCode(code) }
        IdentityCodeFullscreen(
            code = code,
            refreshing = identityLoading,
            notice = identityNotice,
            onRefresh = { loadIdentity() },
            onDismiss = { identityCode = null },
        )
    }
}

@Composable
internal fun PlatformLoginDialog(
    source: PickupSource,
    vm: PickupViewModel,
    initialPhone: String = "",
    initialMessage: String? = null,
    initialVerification: PickupError.NeedsVerification? = null,
    onDismiss: () -> Unit,
    onResult: (Result<Unit>) -> Unit,
) {
    var phone by remember { mutableStateOf(initialPhone) }
    var code by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(initialMessage) }
    var busy by remember { mutableStateOf(false) }
    var showCaptcha by remember { mutableStateOf(false) }
    var showQr by remember { mutableStateOf(false) }
    var verification by remember { mutableStateOf<PickupError.NeedsVerification?>(initialVerification) }

    if (showQr) {
        PddQrLoginDialog(
            vm = vm,
            onDismiss = { showQr = false },
            onSuccess = { onResult(Result.success(Unit)) },
        )
        return
    }
    var verifying by remember { mutableStateOf(false) }

    verification?.let { pending ->
        PickupWebVerificationDialog(
            error = pending,
            busy = verifying,
            onCancel = {
                if (!verifying) {
                    verification = null
                    message = "已取消安全验证，请重新获取验证码后再试"
                }
            },
            onVerified = { cookies ->
                if (!verifying) {
                    verifying = true
                    vm.completeLoginVerification(source, cookies) { r ->
                        verifying = false
                        r.fold(
                            onSuccess = {
                                verification = null
                                onResult(r)
                            },
                            onFailure = { err ->
                                verification = null
                                message = "${err.message ?: "安全验证未完成"}，请重新获取验证码后再试"
                            },
                        )
                    }
                }
            },
        )
        return
    }

    fun submitSend() {
        busy = true
        vm.sendSmsCode(source, phone) { r ->
            busy = false
            r.onSuccess { message = "验证码已发送" }.onFailure {
                message = it.message ?: "发送失败"
            }
        }
    }

    AuiDialog(onDismissRequest = onDismiss) {
        Text("${source.displayName} 登录", style = AuiType.CardTitle)
        Column(
            Modifier.padding(top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val hint = when (source) {
                PickupSource.SF -> "使用手机号和短信验证码登录，获取验证码前需完成安全验证。"
                PickupSource.TAOBAO -> "使用手机号和 4 位短信验证码登录。"
                else -> "使用手机号和短信验证码登录。"
            }
            Text(hint, style = AuiType.Meta, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (source == PickupSource.PDD) {
                OutlinedButton(
                    onClick = { showQr = true },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("用拼多多 App 扫码登录（免输手机号与验证码）") }
            }
            OutlinedTextField(
                value = phone,
                onValueChange = { phone = it.filter { c -> c.isDigit() }.take(11) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("手机号") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it.filter { c -> c.isDigit() }.take(6) },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    label = { Text("验证码") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                OutlinedButton(
                    onClick = {
                        if (source == PickupSource.SF) {
                            message = null
                            showCaptcha = true
                        } else {
                            submitSend()
                        }
                    },
                    enabled = phone.length == 11 && !busy,
                ) { Text("获取验证码") }
            }
            message?.let {
                Text(
                    it,
                    style = AuiType.Meta,
                    color = if (it.contains("已发送")) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("取消") }
                Button(
                    onClick = {
                        busy = true
                        vm.loginWithSmsCode(source, phone, code) { r ->
                            busy = false
                            r.fold(
                                onSuccess = { onResult(r) },
                                onFailure = { err ->
                                    if (err is PickupError.NeedsVerification) {
                                        message = null
                                        verification = err
                                    } else {
                                        message = err.message ?: "登录失败"
                                        onResult(r)
                                    }
                                },
                            )
                        }
                    },
                    enabled = phone.length == 11 && code.length >= 4 && !busy,
                    modifier = Modifier.weight(1f),
                ) { Text("登录") }
            }
        }
    }

    if (showCaptcha) {
        SfCaptchaDialog(
            onDismiss = { showCaptcha = false },
            onVerified = { gt ->
                showCaptcha = false
                busy = true
                vm.sendSmsCode(source, phone, gt) { r ->
                    busy = false
                    r.onSuccess { message = "验证码已发送" }.onFailure {
                        message = it.message ?: "发送失败"
                    }
                }
            },
        )
    }
}

/** 顺丰 MIMP 极验 v4 滑块：WebView 以顺丰域名作为 baseUrl 加载本地页面，避免 file:// 来源触发极验网络错误。 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun SfCaptchaDialog(
    onDismiss: () -> Unit,
    onVerified: (Map<String, String>) -> Unit,
) {
    var errorText by remember { mutableStateOf<String?>(null) }

    AuiDialog(onDismissRequest = onDismiss) {
        Text("顺丰安全验证", style = AuiType.CardTitle)
        Text(
            "完成滑块验证后会自动发送短信验证码",
            style = AuiType.Meta,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
        )
        errorText?.let {
            Text(
                "安全验证加载失败：$it，请关闭后重试",
                style = AuiType.Meta,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(bottom = 6.dp),
            )
        }
        AndroidView(
            modifier = Modifier
                .fillMaxWidth()
                .height(420.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color.White),
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    webViewClient = WebViewClient()
                    addJavascriptInterface(
                        object {
                            @JavascriptInterface
                            fun onCaptcha(raw: String) {
                                val obj = runCatching { org.json.JSONObject(raw) }.getOrNull() ?: return
                                android.os.Handler(android.os.Looper.getMainLooper()).post {
                                    if (obj.has("error")) {
                                        errorText = obj.optString("error").ifBlank { "未知错误" }
                                        return@post
                                    }
                                    val map = mapOf(
                                        "lot_number" to obj.optString("lot_number"),
                                        "captcha_output" to obj.optString("captcha_output"),
                                        "pass_token" to obj.optString("pass_token"),
                                        "gen_time" to obj.optString("gen_time"),
                                    )
                                    if (map.values.all { it.isNotBlank() }) onVerified(map)
                                }
                            }
                        },
                        "AndroidCaptcha",
                    )
                    val html = ctx.assets.open("sf_geetest.html").bufferedReader(Charsets.UTF_8).use { it.readText() }
                    loadDataWithBaseURL(
                        "https://mcs-mimp-web.sf-express.com/",
                        html,
                        "text/html",
                        "UTF-8",
                        null,
                    )
                }
            },
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            horizontalArrangement = Arrangement.End,
        ) {
            TextButton(onClick = onDismiss) { Text("关闭") }
        }
    }
}