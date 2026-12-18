package com.palmzzu.app.ui.pickup

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.oned.Code128Writer
import com.google.zxing.qrcode.QRCodeWriter
import com.palmzzu.app.domain.pickup.IdentityCode
import com.palmzzu.app.ui.components.LocalAppBackground
import com.palmzzu.app.ui.components.PhotoBackgroundLayers
import com.palmzzu.app.ui.components.rememberTapHaptic
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 全屏亮码（取件码 / 身份码共用）。
 *
 * - 窗口亮度拉满 + 常亮，退出时恢复原亮度；
 * - 底色跟全局页面背景一致：默认是主题 [MaterialTheme.colorScheme.surface]，
 *   开了「统一背景图」时铺同一套照片图层（与作业系统覆盖层同一配方）；
 *   文案 / 图标全部走主题色，不再写死白字（原来纯黑底才成立）；
 * - 大号等宽取件码 + Code128 条码（条码图裁到条宽，白卡内只留 ~10dp 静区；可编码时）
 *   或二维码（传入 `qrContent` 时）；
 * - 1:1 跟手向下拖动，松手按速度做动量投影（`v/1000 × 0.998/(1-0.998)`）决定关闭还是弹回；
 * - ✕ / 返回 / 点击 / 下滑都可关闭，尊重 `LocalMotionScale` 的弱动画约定（关闭退化为直接关）。
 */
@Composable
fun FullscreenCodeOverlay(
    code: String,
    title: String,
    subtitle: String? = null,
    barcodeContent: String? = code,
    qrContent: String? = null,
    barcodeFirst: Boolean = false,
    onRefresh: (() -> Unit)? = null,
    refreshing: Boolean = false,
    notice: String? = null,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val haptic = rememberTapHaptic()
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme
    val appBg = LocalAppBackground.current
    val offsetY = remember { Animatable(0f) }
    val barcode = remember(barcodeContent) { barcodeContent?.takeIf { it.isNotBlank() }?.let { generateBarcodeBitmap(it) } }
    val qr = remember(qrContent) { qrContent?.takeIf { it.isNotBlank() }?.let { generateQrBitmap(it) } }

    DisposableEffect(activity) {
        val window = activity?.window
        val prevBrightness = window?.attributes?.screenBrightness
        runCatching {
            window?.let { w ->
                val lp = w.attributes
                lp.screenBrightness = 1f
                w.attributes = lp
                w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
        onDispose {
            runCatching {
                window?.let { w ->
                    val lp = w.attributes
                    lp.screenBrightness = prevBrightness ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                    w.attributes = lp
                    w.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }
        }
    }

    BackHandler(onBack = onDismiss)

    Box(
        modifier = Modifier
            .fillMaxSize()
            // 卡片底色 = 全局页面背景（原来是纯黑灯箱，与 app 其它页面割裂）
            .background(scheme.surface)
            .graphicsLayer { translationY = offsetY.value }
            .pointerInput(Unit) {
                var lastTime = 0L
                var velocity = 0f
                detectVerticalDragGestures(
                    onDragStart = {
                        lastTime = 0L
                        velocity = 0f
                    },
                    onVerticalDrag = { change, dragAmount ->
                        change.consume()
                        val now = change.uptimeMillis
                        if (lastTime > 0L) {
                            val dt = (now - lastTime).coerceAtLeast(1L)
                            velocity = velocity * 0.6f + (dragAmount / dt * 1000f) * 0.4f
                        }
                        lastTime = now
                        scope.launch { offsetY.snapTo((offsetY.value + dragAmount).coerceAtLeast(0f)) }
                    },
                    onDragEnd = {
                        val projected = offsetY.value + (velocity / 1000f) * 0.998f / (1f - 0.998f)
                        if (projected > size.height * 0.22f || velocity > 900f) {
                            haptic()
                            onDismiss()
                        } else {
                            scope.launch {
                                offsetY.animateTo(0f, spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow))
                            }
                        }
                    },
                    onDragCancel = {
                        scope.launch { offsetY.animateTo(0f, spring()) }
                    },
                )
            },
    ) {
        // 开了「统一背景图」：和首页 / 其他页铺同一套照片图层（覆盖层拿不到 AppNav 的位图，
        // 用 LocalAppBackground 下发的参数自绘；不透明底色已在上一层铺过，不会透出下面的取件页）
        if (appBg != null) {
            PhotoBackgroundLayers(
                image = appBg.image,
                opacity = appBg.opacity,
                blurDp = appBg.blurDp,
                scrim = appBg.scrim,
            )
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                )
                .padding(horizontal = 16.dp)
                .padding(top = 72.dp, bottom = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = title.ifBlank { "取件码" },
                color = scheme.onSurface.copy(alpha = 0.82f),
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    color = scheme.onSurfaceVariant,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                )
            }
            if (!notice.isNullOrBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = notice,
                    color = scheme.error,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                )
            }
            Spacer(Modifier.height(20.dp))
            // 身份码只有二维码、没有取件码文本时，不显示大号“（无取件码）”占位
            val showCodeText = code.isNotBlank() || qr == null
            val codeBlock: @Composable () -> Unit = {
                if (showCodeText) {
                    Text(
                        text = code.ifBlank { "（无取件码）" },
                        color = scheme.onSurface,
                        style = TextStyle(
                            fontSize = when {
                                code.length > 16 -> 25.sp
                                code.length > 11 -> 38.sp
                                code.length > 7 -> 52.sp
                                else -> 62.sp
                            },
                            lineHeight = when {
                                code.length > 16 -> 32.sp
                                code.length > 11 -> 46.sp
                                code.length > 7 -> 60.sp
                                else -> 68.sp
                            },
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = if (code.length > 16) 0.5.sp else 1.sp,
                            textAlign = TextAlign.Center,
                        ),
                        maxLines = 1,
                    )
                }
            }
            // 白卡撑满内容宽、高度固定 104dp；条码图本身已裁到条宽（见 generateBarcodeBitmap），
            // 这里只留 10dp 左右静区 + 6dp 上下边 → 条码几乎占满整张白卡
            val barcodeBlock: @Composable () -> Unit = {
                if (barcode != null) {
                    Image(
                        bitmap = barcode,
                        contentDescription = "取件码条码",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(104.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White)
                            .border(1.dp, scheme.outlineVariant.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }
            if (barcodeFirst && barcode != null) {
                barcodeBlock()
                if (showCodeText) {
                    Spacer(Modifier.height(18.dp))
                    codeBlock()
                }
            } else {
                codeBlock()
                if (barcode != null) {
                    Spacer(Modifier.height(26.dp))
                    barcodeBlock()
                }
            }
            if (qr != null) {
                Spacer(Modifier.height(20.dp))
                Image(
                    bitmap = qr,
                    contentDescription = "二维码",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .size(210.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White)
                        .border(1.dp, scheme.outlineVariant.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
                        .padding(10.dp),
                )
            }
            Spacer(Modifier.height(30.dp))
            Text(
                text = "向下滑动或点击关闭",
                color = scheme.onSurfaceVariant.copy(alpha = 0.75f),
                fontSize = 12.sp,
            )
        }
        if (onRefresh != null) {
            IconButton(
                onClick = { if (!refreshing) onRefresh() },
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(8.dp),
            ) {
                if (refreshing) {
                    CircularProgressIndicator(
                        color = scheme.primary,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(20.dp),
                    )
                } else {
                    Icon(Icons.Filled.Refresh, contentDescription = "刷新身份码", tint = scheme.onSurfaceVariant)
                }
            }
        }
        IconButton(
            onClick = onDismiss,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(8.dp),
        ) {
            Icon(Icons.Filled.Close, contentDescription = "关闭", tint = scheme.onSurfaceVariant)
        }
    }
}

/** 身份码全屏展示：倒计时、过期提示与刷新统一在各入口复用。 */
@Composable
fun IdentityCodeFullscreen(
    code: IdentityCode,
    refreshing: Boolean,
    notice: String?,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit,
) {
    var now by remember(code) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(code) {
        while (true) {
            delay(1000)
            now = System.currentTimeMillis()
        }
    }
    val expireAt = code.expireAt
    val expired = expireAt != null && now >= expireAt
    val leftText = expireAt?.let { exp ->
        val left = ((exp - now) / 1000).coerceAtLeast(0)
        if (left > 0) "${left / 60} 分 ${left % 60} 秒后过期" else "已过期，请点左上角刷新"
    }
    val timeText = expireAt?.let {
        "过期时间：" + SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(it))
    }
    val isBarcode = code.type == "BARCODE"
    FullscreenCodeOverlay(
        code = if (isBarcode) code.content else "",
        title = "菜鸟驿站身份码",
        subtitle = listOfNotNull(timeText, leftText, "向驿站工作人员出示").joinToString(" · "),
        barcodeContent = if (isBarcode) code.content else null,
        qrContent = if (!isBarcode) code.content else null,
        barcodeFirst = isBarcode,
        onRefresh = onRefresh,
        refreshing = refreshing,
        notice = if (expired) "身份码已过期，请刷新后再出示" else notice,
        onDismiss = onDismiss,
    )
}

private fun Context.findActivity(): Activity? {
    var ctx: Context = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

/**
 * 生成 Code128 条码；内容含非 ASCII 或编码失败时返回 null（只显示大号文本）。
 *
 * 分辨率从 720×180 提到 1440×344；MARGIN=0 后把矩阵裁到黑条实际占用的列
 * （ZXing 为凑整数倍模块宽会在两侧留一大片空白，旧版条码只占白卡的 52% 就是这么来的）。
 * 两侧静区改由 Compose 的 10dp 水平 padding 统一给，条码占白卡宽度从 ~52% 提到 ~94%。
 */
internal fun generateBarcodeBitmap(content: String, width: Int = 1440, height: Int = 344): ImageBitmap? = runCatching {
    require(content.isNotBlank())
    val matrix = Code128Writer().encode(
        content,
        BarcodeFormat.CODE_128,
        width,
        height,
        mapOf(EncodeHintType.MARGIN to 0),
    )
    matrix.trimToBars().toImageBitmap()
}.getOrNull()

/** 只保留自左向右第一条到最右一条之间的列（行高不变）。 */
private fun BitMatrix.trimToBars(): BitMatrix {
    var left = width
    var right = -1
    for (y in 0 until height) {
        for (x in 0 until width) {
            if (this[x, y]) {
                if (x < left) left = x
                if (x > right) right = x
            }
        }
    }
    if (right < left) return this
    val outW = right - left + 1
    val out = BitMatrix(outW, height)
    for (y in 0 until height) {
        for (x in 0 until outW) {
            if (this[left + x, y]) out.set(x, y)
        }
    }
    return out
}

/** 生成二维码；失败返回 null */
internal fun generateQrBitmap(content: String, size: Int = 640): ImageBitmap? = runCatching {
    require(content.isNotBlank())
    val matrix = QRCodeWriter().encode(
        content,
        BarcodeFormat.QR_CODE,
        size,
        size,
        mapOf(EncodeHintType.MARGIN to 2, EncodeHintType.CHARACTER_SET to "UTF-8"),
    )
    matrix.toImageBitmap()
}.getOrNull()

private fun BitMatrix.toImageBitmap(): ImageBitmap {
    val w = width
    val h = height
    val pixels = IntArray(w * h)
    for (y in 0 until h) {
        val offset = y * w
        for (x in 0 until w) {
            pixels[offset + x] = if (this[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE
        }
    }
    return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888).asImageBitmap()
}
