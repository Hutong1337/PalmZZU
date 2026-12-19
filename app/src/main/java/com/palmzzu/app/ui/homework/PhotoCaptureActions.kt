package com.palmzzu.app.ui.homework

import android.content.Intent
import android.content.pm.PackageManager
import android.provider.MediaStore
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import com.palmzzu.app.AppGraph
import com.palmzzu.app.domain.homework.CaptureShot
import java.io.File
import kotlinx.coroutines.launch

/** 拍照/相册导入的入口；[busy] 表示正在压缩落盘，期间应禁用按钮。 */
class PhotoCaptureActions(
    val takePhoto: () -> Unit,
    val pickFromGallery: () -> Unit,
    val busy: Boolean,
)

/**
 * 应用内拍照 + 相册导入的统一实现（作业上传与检查工作台共用）。
 *
 * 这里有两个容易踩的点，集中处理一次：
 *  1. `TakePicture` 不会给 `EXTRA_OUTPUT` 的 content Uri 加写权限，
 *     必须在启动前查相机包名并 `grantUriPermission`，否则相机保存时抛 SecurityException；
 *  2. 相机原图先写 `cache/homework/`，压缩转存后再删 —— 中途被杀最多留一张缓存图。
 */
@Composable
fun rememberPhotoCaptureActions(
    onSaved: (CaptureShot) -> Unit,
    onMessage: (String) -> Unit,
    /** 压缩落盘期间通知外部（检查页用来禁用槽位/档案操作）。 */
    onBusyChanged: (Boolean) -> Unit = {},
    /** 没拿到照片（取消相机/取消选图/无相机/保存失败）时通知外部清掉待填槽位。 */
    onCaptureAborted: () -> Unit = {},
): PhotoCaptureActions {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    // 系统相机期间本应用可能被回收重建：路径/包名要 saveable，否则回调回来照片被丢弃
    var cameraTargetPath by rememberSaveable { mutableStateOf<String?>(null) }
    var cameraPackage by rememberSaveable { mutableStateOf<String?>(null) }
    val cameraTarget: File? = cameraTargetPath?.let { File(it) }
    val latestOnSaved by rememberUpdatedState(onSaved)
    val latestOnMessage by rememberUpdatedState(onMessage)
    val latestOnBusyChanged by rememberUpdatedState(onBusyChanged)
    val latestOnCaptureAborted by rememberUpdatedState(onCaptureAborted)

    fun setBusy(value: Boolean) {
        busy = value
        latestOnBusyChanged(value)
    }

    fun releaseCameraAccess(pkg: String?, file: File?) {
        if (pkg == null || file == null) return
        val uri = runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }.getOrNull() ?: return
        runCatching {
            context.revokeUriPermission(
                uri,
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
    }

    fun save(block: suspend () -> CaptureShot, failure: String) {
        if (busy) return
        scope.launch {
            setBusy(true)
            runCatching { block() }
                .onSuccess { latestOnSaved(it) }
                .onFailure {
                    latestOnMessage(it.message ?: failure)
                    latestOnCaptureAborted()
                }
            setBusy(false)
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        val target = cameraTarget
        val pkg = cameraPackage
        cameraTargetPath = null
        cameraPackage = null
        releaseCameraAccess(pkg, target)
        if (saved && target != null) {
            save({ AppGraph.captureStore.ingest(target) }, "拍照失败，请重试")
        } else {
            latestOnCaptureAborted()
        }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            save({ AppGraph.captureStore.importFrom(uri) }, "导入失败，请换一张")
        } else {
            latestOnCaptureAborted()
        }
    }

    fun takePhoto() {
        if (busy) return
        val target = runCatching { AppGraph.captureStore.newTempFile() }
            .getOrElse {
                latestOnMessage("存储不可用，无法保存照片")
                latestOnCaptureAborted()
                return
            }
        val photoUri = runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", target)
        }.getOrElse {
            latestOnMessage("相机输出路径配置有误")
            latestOnCaptureAborted()
            return
        }
        val pkg = runCatching {
            context.packageManager.resolveActivity(
                Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, photoUri),
                PackageManager.MATCH_DEFAULT_ONLY,
            )?.activityInfo?.packageName
        }.getOrNull()
        Log.i("HomeworkCapture", "camera=$pkg uri=$photoUri")
        if (pkg == null) {
            latestOnMessage("没有可用的相机应用，可从相册导入")
            latestOnCaptureAborted()
            return
        }
        runCatching {
            context.grantUriPermission(
                pkg,
                photoUri,
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
        cameraTargetPath = target.absolutePath
        cameraPackage = pkg
        runCatching { cameraLauncher.launch(photoUri) }.onFailure {
            cameraTargetPath = null
            cameraPackage = null
            releaseCameraAccess(pkg, target)
            latestOnMessage("相机启动失败，可从相册导入")
            latestOnCaptureAborted()
        }
    }

    fun pickFromGallery() {
        if (busy) return
        importLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
        )
    }

    return remember(busy) {
        PhotoCaptureActions(
            takePhoto = ::takePhoto,
            pickFromGallery = ::pickFromGallery,
            busy = busy,
        )
    }
}