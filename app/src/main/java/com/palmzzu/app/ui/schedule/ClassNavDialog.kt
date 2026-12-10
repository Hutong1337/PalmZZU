package com.palmzzu.app.ui.schedule

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.palmzzu.app.data.amap.AmapShortLinkResolver
import com.palmzzu.app.domain.AmapNav
import com.palmzzu.app.domain.NavParseResult
import com.palmzzu.app.domain.NavMode
import com.palmzzu.app.domain.NavPoint
import com.palmzzu.app.domain.Session
import kotlinx.coroutines.launch

/**
 * 「教室导航」小窗（1.0.9）。
 *
 * 长按课表里的一节课弹出：中间是主操作「导航至对应教室」，下方左侧留一个很小字号的
 * 「设置教室导航点」——用来从高德粘贴路径点。没绑定时中间的句子会变成
 * 「还没有导航点？点击设置教室导航点」，后半句是蓝色下划线的按钮样式。
 *
 * 导航点按「课程代码|教室」绑定，存 DataStore（见 UiPrefsStore.setClassNavPoint）。
 */
@Composable
fun ClassNavDialog(
    session: Session,
    point: NavPoint?,
    onDismiss: () -> Unit,
    onSave: (NavPoint) -> Unit,
    onClear: () -> Unit,
) {
    var editing by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val room = session.roomText?.trim().orEmpty()
    val hasRoom = room.isNotEmpty()

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 2.dp,
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 18.dp)) {
                // 标题：课程名 + 教室（没填教室时提示，导航按钮同时置灰）
                Text(
                    text = session.courseName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Filled.Place,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = if (hasRoom) room else "这节课没填教室",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp),
                    )
                }

                Spacer(Modifier.height(14.dp))

                // 绑定状态：未绑定给出可点的引导句；已绑定显示是哪个点
                if (point == null) {
                    Text(
                        text = "还没有导航点？",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "点击设置教室导航点",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        textDecoration = TextDecoration.Underline,
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .clickable(role = Role.Button) { editing = true },
                    )
                } else {
                    Text(
                        text = "已绑定导航点${point.name.takeIf { it.isNotBlank() }?.let { "：$it" } ?: ""}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Spacer(Modifier.height(18.dp))

                // 主操作：骑行 / 步行两个明确入口，不提供机动车导航
                val enabled = point != null && hasRoom
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    NavModeButton(
                        mode = NavMode.RIDE,
                        icon = Icons.AutoMirrored.Filled.DirectionsBike,
                        enabled = enabled,
                        filled = true,
                        onClick = { launchAmapNav(context, point?.copy(name = room), NavMode.RIDE) },
                        modifier = Modifier.weight(1f),
                    )
                    NavModeButton(
                        mode = NavMode.WALK,
                        icon = Icons.AutoMirrored.Filled.DirectionsWalk,
                        enabled = enabled,
                        filled = false,
                        onClick = { launchAmapNav(context, point?.copy(name = room), NavMode.WALK) },
                        modifier = Modifier.weight(1f),
                    )
                }

                Spacer(Modifier.height(6.dp))

                // 左下角：小字设置按钮（重设也走这里）；右侧关闭
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        onClick = { editing = true },
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp),
                    ) {
                        Text("设置教室导航点", fontSize = 12.sp)
                    }
                    if (point != null) {
                        TextButton(
                            onClick = { onClear() },
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp),
                        ) {
                            Text("清除绑定", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text("关闭", fontSize = 14.sp) }
                }
            }
        }
    }

    if (editing) {
        NavPointEditorDialog(
            room = room,
            onDismiss = { editing = false },
            onSave = { p ->
                editing = false
                onSave(p)
            },
        )
    }
}

/** 粘贴高德路径点 / 分享链接 → 解析成坐标。保存成功后由调用方写入 DataStore。 */
@Composable
private fun NavPointEditorDialog(
    room: String,
    onDismiss: () -> Unit,
    onSave: (NavPoint) -> Unit,
) {
    var raw by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var parsing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 2.dp,
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 18.dp)) {
                Text(
                    text = "设置教室导航点",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    // 旧文案把「分享 → 复制链接」和「一串坐标」并列，容易被理解成"复制出来就是坐标"，
                    // 实际复制到的是 surl.amap.com 短链（人要自己去找坐标就对不上）。这里分开说清：
                    // ① 复制链接后**整段粘**进来即可，短链会自动展开；
                    // ② 真要手填坐标，两种顺序都认（解析会按中国经纬度范围判方向）。
                    text = "在高德地图里搜到「${room.ifEmpty { "这节课的教室" }}」→ 点「分享」→「复制链接」，" +
                        "把复制到的整段内容直接粘贴进来，短链（surl.amap.com/…）会自动联网展开。\n" +
                        "也可以粘贴高德坐标，如 34.817,113.531 或 113.531,34.817 —— 两种顺序都能识别；" +
                        "坐标须来自高德（其他地图的坐标可能偏移）。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = raw,
                    onValueChange = {
                        raw = it
                        error = null
                    },
                    label = { Text("高德路径点 / 分享链接") },
                    minLines = 3,
                    maxLines = 5,
                    isError = error != null,
                    supportingText = error?.let { { Text(it, color = MaterialTheme.colorScheme.error) } },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text("取消") }
                    Spacer(Modifier.size(6.dp))
                    Button(
                        onClick = {
                            if (parsing) return@Button
                            scope.launch {
                                parsing = true
                                when (val r = AmapShortLinkResolver.resolve(raw)) {
                                    is NavParseResult.Ok -> onSave(r.point.copy(name = room))
                                    is NavParseResult.Failed -> error = r.reason
                                }
                                parsing = false
                            }
                        },
                        enabled = raw.isNotBlank() && !parsing,
                    ) { Text(if (parsing) "解析中…" else "保存") }
                }
            }
        }
    }
}

/** 骑行 / 步行按钮：选中态用实心主色，另一个用描边，两者行为完全独立。 */
@Composable
private fun NavModeButton(
    mode: NavMode,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    enabled: Boolean,
    filled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (filled) {
        Button(
            onClick = onClick,
            enabled = enabled,
            shape = RoundedCornerShape(16.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 14.dp),
            modifier = modifier.height(52.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ),
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(6.dp))
            Text(mode.label, fontSize = 15.sp, fontWeight = FontWeight.Medium)
        }
    } else {
        OutlinedButton(
            onClick = onClick,
            enabled = enabled,
            shape = RoundedCornerShape(16.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 14.dp),
            modifier = modifier.height(52.dp),
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(6.dp))
            Text(mode.label, fontSize = 15.sp, fontWeight = FontWeight.Medium)
        }
    }
}

/**
 * 依次尝试把导航点交给高德 App：
 * ① `amapuri://route/plan/`（官方入口，能正确区分骑行/步行）→ 指定包名，再退隐式；
 * ② `androidamap://route/plan/`（老版本高德兼容）→ 同样先指定包名；
 * ③ 都不行才打开高德网页版（`mode=ride/walk`，也不会落到驾车）。
 * 全部失败路径都有 Toast。
 *
 * 之所以要两套 scheme：官方入口是高德的 `amapuri`，少数老客户端只认 `androidamap`；
 * 而 `startActivity` 成功与否只能反映"有没有 App 接这个 scheme"，所以按顺序试。
 */
private fun launchAmapNav(context: android.content.Context, p: NavPoint?, mode: NavMode) {
    if (p == null) return
    for (uri in AmapNav.amapRouteUris(p, mode)) {
        if (startView(context, uri, "com.autonavi.minimap")) return
        if (startView(context, uri, null)) return
    }
    val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse(AmapNav.webNaviUri(p, mode)))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(webIntent) }
        .onFailure {
            val reason = if (it is ActivityNotFoundException) "没有可打开高德的 App 或浏览器" else "打开高德失败：${it.message}"
            Toast.makeText(context, reason, Toast.LENGTH_SHORT).show()
        }
}

private fun startView(context: android.content.Context, uri: String, pkg: String?): Boolean {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uri)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (pkg != null) intent.setPackage(pkg)
    return runCatching { context.startActivity(intent) }.isSuccess
}
