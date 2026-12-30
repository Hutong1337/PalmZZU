package com.palmzzu.app.ui.pickup

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.palmzzu.app.domain.pickup.PddQrCode
import com.palmzzu.app.domain.pickup.PddQrPollOutcome
import com.palmzzu.app.domain.pickup.PddQrSession
import com.palmzzu.app.domain.pickup.PddQuizQuestion
import com.palmzzu.app.domain.pickup.PddVerifyPlan
import com.palmzzu.app.domain.pickup.PddVerifySubmitResult
import com.palmzzu.app.domain.pickup.PickupError
import com.palmzzu.app.domain.pickup.PickupSource
import com.palmzzu.app.ui.components.AuiDialog
import com.palmzzu.app.ui.components.AuiType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 拼多多 App 扫码授权登录弹窗（同机方案）：
 * 1. 自动生成二维码并展示；点主按钮自动存进相册（图片/PalmZZU）并跳转到拼多多 App；
 * 2. 用户在拼多多里「扫一扫 → 相册」选中刚保存的二维码确认授权；
 * 3. 若换票命中 54002 二次验证：自动分派短信码（原生输码协议直调）/ 选择题（原生作答）/ 官方验证网页。
 */
@Composable
internal fun PddQrLoginDialog(
    vm: PickupViewModel,
    onDismiss: () -> Unit,
    onSuccess: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var qr by remember { mutableStateOf<PddQrCode?>(null) }
    var session by remember { mutableStateOf<PddQrSession?>(null) }
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var status by remember { mutableStateOf("正在生成二维码…") }
    var loading by remember { mutableStateOf(true) }
    var verifyBusy by remember { mutableStateOf(false) }

    // 54002 二次验证状态
    var smsVerifySent by remember { mutableStateOf(false) }
    var smsCode by remember { mutableStateOf("") }
    var quiz by remember { mutableStateOf<PddQuizQuestion?>(null) }
    var selectedOptions by remember { mutableStateOf(setOf<String>()) }
    var quizMsg by remember { mutableStateOf<String?>(null) }
    var webVerifyUrl by remember { mutableStateOf<String?>(null) }
    var webVerifyBusy by remember { mutableStateOf(false) }
    var allowManualWebVerify by remember { mutableStateOf(false) }

    fun handleSubmitResult(result: Result<PddVerifySubmitResult>) {
        verifyBusy = false
        result.fold(
            onSuccess = { r ->
                when (r) {
                    is PddVerifySubmitResult.Success -> {
                        status = "登录成功，正在同步包裹…"
                        onSuccess()
                    }
                    is PddVerifySubmitResult.NextQuestion -> {
                        quiz = r.question
                        selectedOptions = emptySet()
                        quizMsg = if (r.question != null) "答案不正确，请再试一次" else "验证题目刷新失败，请换网页验证或重新扫码"
                    }
                    is PddVerifySubmitResult.Failed -> {
                        quizMsg = r.message
                        status = r.message
                    }
                }
            },
            onFailure = { e ->
                val msg = e.message ?: "验证请求失败，请重试"
                quizMsg = msg
                status = msg
            },
        )
    }

    fun startSecondaryVerify(s: PddQrSession) {
        verifyBusy = true
        status = "扫码已确认，正在准备安全验证…"
        scope.launch {
            vm.preparePddQrVerifyNow(s).fold(
                onSuccess = { plan ->
                    verifyBusy = false
                    when (plan) {
                        is PddVerifyPlan.SmsCode -> {
                            smsVerifySent = true
                            quiz = null
                            status = "安全验证：验证码已发送到拼多多绑定手机号，请输入短信验证码（不挤占官方 App）"
                        }
                        is PddVerifyPlan.Quiz -> {
                            quiz = plan.question
                            smsVerifySent = false
                            selectedOptions = emptySet()
                            quizMsg = null
                            status = "安全验证：请完成下方题目后点提交"
                        }
                        is PddVerifyPlan.WebPage -> {
                            status = "拼多多要求网页安全验证，正在打开官方验证页…"
                            webVerifyUrl = plan.url
                        }
                    }
                },
                onFailure = { e ->
                    verifyBusy = false
                    allowManualWebVerify = true
                    status = "自动准备验证失败：${e.message ?: "网络异常"}，可点下方「网页安全验证」继续"
                },
            )
        }
    }

    fun refreshQr() {
        loading = true
        qr = null
        session = null
        bitmap = null
        smsVerifySent = false
        smsCode = ""
        quiz = null
        selectedOptions = emptySet()
        quizMsg = null
        webVerifyUrl = null
        verifyBusy = false
        allowManualWebVerify = false
        status = "正在生成二维码…"
        scope.launch {
            vm.createPddQrNow().fold(
                onSuccess = { code ->
                    qr = code
                    session = PddQrSession(code.secretKey)
                    bitmap = runCatching { renderQrBitmap(code.content) }.getOrNull()
                    loading = false
                    status = "二维码已生成（有效期约 2 分钟，过期自动刷新）"
                },
                onFailure = { e ->
                    loading = false
                    status = e.message ?: "生成二维码失败，请点下方按钮重试"
                },
            )
        }
    }

    LaunchedEffect(Unit) { refreshQr() }

    LaunchedEffect(session) {
        val s = session ?: return@LaunchedEffect
        while (isActive) {
            when (val out = vm.pollPddQrNow(s)) {
                is PddQrPollOutcome.Success -> {
                    status = "扫码授权成功，正在同步包裹…"
                    onSuccess()
                    return@LaunchedEffect
                }
                is PddQrPollOutcome.Expired -> {
                    status = "二维码已过期，正在自动刷新…"
                    delay(600)
                    refreshQr()
                    return@LaunchedEffect
                }
                is PddQrPollOutcome.NeedVerify -> {
                    startSecondaryVerify(s)
                    return@LaunchedEffect
                }
                is PddQrPollOutcome.Failed -> {
                    status = out.message
                    allowManualWebVerify = true
                    return@LaunchedEffect
                }
                PddQrPollOutcome.Pending -> Unit
            }
            delay(2500L)
        }
    }

    AuiDialog(onDismissRequest = onDismiss) {
        Text("拼多多扫码授权登录", style = AuiType.CardTitle)
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val inVerify = smsVerifySent || quiz != null || webVerifyUrl != null || verifyBusy
            if (!inVerify) {
                Text(
                    "用拼多多官方 App 扫码授权，不走短信通道，不挤占官方 App 登录。",
                    style = AuiType.Meta,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (!inVerify) {
                Box(
                    modifier = Modifier
                        .size(204.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White)
                        .padding(10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    when {
                        bitmap != null -> Image(
                            bitmap = bitmap!!.asImageBitmap(),
                            contentDescription = "拼多多登录二维码",
                            modifier = Modifier.size(184.dp),
                        )
                        loading -> CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 2.dp)
                        else -> Text("暂未生成二维码", style = AuiType.Meta, color = Color.Gray)
                    }
                }
            }
            Text(
                status,
                style = AuiType.Meta,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.fillMaxWidth(),
            )

            if (!inVerify && !loading && qr != null) {
                Button(
                    onClick = {
                        val code = qr ?: return@Button
                        val saved = saveQrToAlbum(context, code)
                        val opened = openPddApp(context)
                        status = when {
                            saved && opened -> "二维码已存到相册并打开拼多多：扫一扫 → 右下角相册 → 选刚存的图确认即可"
                            opened -> "已打开拼多多，但相册保存失败，请截图后手动保存"
                            saved -> "二维码已存到相册（图片/PalmZZU），请手动打开拼多多扫一扫"
                            else -> "保存相册失败，请手动截图二维码"
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("存相册并打开拼多多 App 扫码") }
            }

            // 原生短信码二次验证
            if (smsVerifySent) {
                OutlinedTextField(
                    value = smsCode,
                    onValueChange = { smsCode = it.filter { c -> c.isDigit() }.take(6); quizMsg = null },
                    label = { Text("短信验证码") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth(),
                )
                quizMsg?.let {
                    Text(it, style = AuiType.Meta, color = MaterialTheme.colorScheme.error, modifier = Modifier.fillMaxWidth())
                }
                Button(
                    onClick = {
                        val s = session ?: return@Button
                        verifyBusy = true
                        quizMsg = null
                        scope.launch { handleSubmitResult(vm.submitPddVerifySmsNow(s, smsCode)) }
                    },
                    enabled = !verifyBusy && smsCode.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (verifyBusy) "正在验证…" else "验证并登录") }
            }

            // 原生选择题二次验证（type=101）
            quiz?.let { q ->
                val multi = q.correctAnswerCnt > 1
                Text(
                    q.desc.ifBlank { "请选择正确答案" } + if (multi) "（需选 ${q.correctAnswerCnt} 项）" else "（单选）",
                    style = AuiType.RowTitle,
                    modifier = Modifier.fillMaxWidth(),
                )
                quizMsg?.let {
                    Text(it, style = AuiType.Meta, color = MaterialTheme.colorScheme.error, modifier = Modifier.fillMaxWidth())
                }
                for ((key, label) in q.options) {
                    val checked = key in selectedOptions
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(enabled = !verifyBusy) {
                                selectedOptions = if (multi) {
                                    if (checked) selectedOptions - key else selectedOptions + key
                                } else {
                                    setOf(key)
                                }
                            }
                            .padding(vertical = 4.dp, horizontal = 4.dp),
                    ) {
                        if (multi) {
                            Checkbox(checked = checked, onCheckedChange = null)
                        } else {
                            RadioButton(selected = checked, onClick = null)
                        }
                        Column(Modifier.weight(1f).padding(start = 4.dp)) {
                            if (label.startsWith("http")) {
                                QuizOptionImage(url = label)
                            } else {
                                Text(label, style = AuiType.RowTitle)
                            }
                        }
                    }
                }
                val canSubmit = !verifyBusy && selectedOptions.isNotEmpty() &&
                    (!multi || selectedOptions.size == q.correctAnswerCnt)
                Button(
                    onClick = {
                        val s = session ?: return@Button
                        verifyBusy = true
                        quizMsg = null
                        scope.launch {
                            handleSubmitResult(vm.submitPddQuizNow(s, q.questionId, selectedOptions.toList()))
                        }
                    },
                    enabled = canSubmit,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (verifyBusy) "提交中…" else "提交答案") }
            }

            if (smsVerifySent || quiz != null || allowManualWebVerify) {
                TextButton(
                    onClick = {
                        val s = session ?: return@TextButton
                        scope.launch {
                            status = "正在获取官方验证页…"
                            webVerifyUrl = vm.openPddQrWebVerifyNow(s)
                        }
                    },
                    enabled = !verifyBusy,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("收不到验证码？换网页完成安全验证") }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onDismiss, enabled = !verifyBusy, modifier = Modifier.weight(1f)) { Text("取消") }
                OutlinedButton(
                    onClick = { refreshQr() },
                    enabled = !loading && !verifyBusy,
                    modifier = Modifier.weight(1f),
                ) { Text("刷新二维码") }
            }
        }
    }

    webVerifyUrl?.let { url ->
        PickupWebVerificationDialog(
            error = PickupError.NeedsVerification(PickupSource.PDD, url),
            busy = webVerifyBusy,
            useDesktopUa = true,
            actionLabel = "已提示通过？点此收尾",
            onAction = {
                val s = session ?: return@PickupWebVerificationDialog
                if (!webVerifyBusy) {
                    webVerifyBusy = true
                    scope.launch {
                        handleSubmitResult(vm.finishPddQrVerifyNow(s))
                        webVerifyBusy = false
                    }
                }
            },
            onCancel = {
                if (!webVerifyBusy) webVerifyUrl = null
            },
            onVerified = { cookies ->
                if (!webVerifyBusy) {
                    webVerifyBusy = true
                    vm.completeLoginVerification(PickupSource.PDD, cookies) { r ->
                        webVerifyBusy = false
                        if (r.isSuccess) {
                            webVerifyUrl = null
                            onSuccess()
                        } else {
                            // Cookie 收尾失败时，尝试按扫码票据 auth/ticket(status=1) 补发
                            val s = session
                            if (s != null) {
                                scope.launch {
                                    handleSubmitResult(vm.finishPddQrVerifyNow(s))
                                    webVerifyBusy = false
                                }
                            } else {
                                webVerifyUrl = null
                                status = r.exceptionOrNull()?.message ?: "安全验证未完成"
                            }
                        }
                    }
                }
            },
        )
    }
}

@Composable
private fun QuizOptionImage(url: String) {
    val bmp by produceState<Bitmap?>(initialValue = null, url) {
        value = withContext(Dispatchers.IO) {
            runCatching { java.net.URL(url).openStream().use { BitmapFactory.decodeStream(it) } }.getOrNull()
        }
    }
    val loaded = bmp
    if (loaded != null) {
        Image(
            bitmap = loaded.asImageBitmap(),
            contentDescription = "选项图片",
            modifier = Modifier.size(88.dp).padding(2.dp),
        )
    } else {
        Text("图片加载中…", style = AuiType.Meta, color = Color.Gray)
    }
}

private fun renderQrBitmap(content: String, size: Int = 600): Bitmap {
    val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size)
    val pixels = IntArray(size * size)
    for (y in 0 until size) {
        for (x in 0 until size) {
            pixels[y * size + x] = if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE
        }
    }
    return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
}

private fun saveQrToAlbum(context: Context, qr: PddQrCode): Boolean = runCatching {
    val bmp = renderQrBitmap(qr.content, 600)
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "PalmZZU-PDD-Login-${System.currentTimeMillis()}.png")
        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
        put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/PalmZZU")
        put(MediaStore.Images.Media.IS_PENDING, 1)
    }
    val resolver = context.contentResolver
    val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
    resolver.openOutputStream(uri)?.use { out -> bmp.compress(Bitmap.CompressFormat.PNG, 100, out) }
    values.clear()
    values.put(MediaStore.Images.Media.IS_PENDING, 0)
    resolver.update(uri, values, null, null)
    true
}.getOrDefault(false)

private fun openPddApp(context: Context): Boolean = runCatching {
    val intent = context.packageManager.getLaunchIntentForPackage("com.xunmeng.pinduoduo")
        ?: return false
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(intent)
    true
}.getOrDefault(false)
