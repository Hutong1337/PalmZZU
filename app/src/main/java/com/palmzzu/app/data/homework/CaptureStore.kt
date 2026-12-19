package com.palmzzu.app.data.homework

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.content.FileProvider
import com.palmzzu.app.domain.homework.CaptureNaming
import com.palmzzu.app.domain.homework.CaptureOrigin
import com.palmzzu.app.domain.homework.CaptureShot
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 作业素材库（应用私有目录）。
 *
 * 设计取舍：
 *  - **只存文件、不建表**：P0 只需要"最近拍的几张"，文件名里带时间与来源前缀，列举目录即可，
 *    不必为它提前开 Room 表、写 v15 迁移；
 *  - **原图不进相册**：平台内置相机拍的照片不落公共存储，正是"拍三遍"的根因。
 *    这里拍完就落 `files/homework/captures/`，WebView 上传时以 content:// 交给网页；
 *  - **来源隔离**：普通素材 `cap_` 保留 7 天、出现在上传列表；自动截题 `chk_` 保留 24 小时、
 *    不出现在上传列表，只给检查模块用；
 *  - 清理发生在 list()/saveCheckQuestion() 里，避免额外闹钟/Worker；
 *  - 相机先把原图写 `cache/homework/`，压缩后转存 `files/homework/`：
 *    缓存目录里的大图即使因为进程被杀没来得及删，系统也会回收。
 */
class CaptureStore(private val context: Context) {

    private val captureDir: File get() = File(context.filesDir, "homework/captures")
    private val tempDir: File get() = File(context.cacheDir, "homework")

    /** 相机输出目标（FileProvider 只映射这两个目录，别的私有文件不共享）。 */
    fun newTempFile(): File {
        tempDir.mkdirs()
        return File(tempDir, "tmp_${System.currentTimeMillis()}_${randomSuffix()}.jpg")
    }

    /** 相机拍完：压缩 → 转存 → 删临时文件。空文件通常意味着系统相机被中途取消。 */
    suspend fun ingest(temp: File): CaptureShot = withContext(Dispatchers.IO) {
        try {
            val raw = temp.inputStream().use { readCapped(it) }
            if (raw.isEmpty()) throw IOException("相机没有保存照片，请重拍")
            save(ImageCompressor.compress(raw), System.currentTimeMillis(), CaptureOrigin.CAPTURE)
        } finally {
            temp.delete()
        }
    }

    /** 相册导入：同样压缩后再落盘，避免把 8MB 原图直接传给平台。 */
    suspend fun importFrom(uri: Uri): CaptureShot = withContext(Dispatchers.IO) {
        val raw = context.contentResolver.openInputStream(uri)?.use { readCapped(it) }
            ?: throw IOException("读不到这张图片，请换一张试试")
        save(ImageCompressor.compress(raw), System.currentTimeMillis(), CaptureOrigin.CAPTURE)
    }

    /**
     * 自动截题落盘：Bitmap 直压（长边 1200 / q85）为 JPEG，以 `chk_` 保存。
     *
     * 保存成功后删掉除新图以外的自动题图（同一时间只保留当前题目的自动截图）；
     * 先保存再删旧图，避免保存失败时把旧图丢了。
     */
    suspend fun saveCheckQuestion(bitmap: Bitmap): CaptureShot = withContext(Dispatchers.Default) {
        val compressed = ImageCompressor.compress(bitmap)
        val createdAtMs = System.currentTimeMillis()
        val shot = save(compressed, createdAtMs, CaptureOrigin.AUTO_QUESTION)
        captureDir.listFiles().orEmpty().forEach { file ->
            val parsed = CaptureNaming.parse(file.name, file.length())
            if (parsed?.origin == CaptureOrigin.AUTO_QUESTION && parsed.id != shot.id) {
                file.delete()
            }
        }
        shot
    }

    /** 只删除自动题图；传入普通素材时不做任何事，避免误删上传库照片。 */
    suspend fun deleteAutoQuestion(shot: CaptureShot) = withContext(Dispatchers.IO) {
        if (shot.origin == CaptureOrigin.AUTO_QUESTION) file(shot).delete()
        Unit
    }

    /** 边读边数，超过上限立即中止，避免先整包 readBytes 再校验导致 OOM */
    private fun readCapped(input: InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        var total = 0
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            total += n
            if (total > MAX_INPUT_BYTES) {
                throw IOException("图片超过 ${MAX_INPUT_BYTES / (1024 * 1024)}MB，请先压缩")
            }
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }

    /** 最新在前；只返回普通素材（`chk_` 不进上传列表）；顺路做清理，失败不影响列表。 */
    suspend fun list(): List<CaptureShot> = withContext(Dispatchers.IO) {
        runCatching { prune() }
        captureDir.listFiles().orEmpty()
            .mapNotNull { file -> CaptureNaming.parse(file.name, file.length()) }
            .filter { it.origin == CaptureOrigin.CAPTURE }
            .sortedByDescending { it.createdAtMs }
    }

    fun file(shot: CaptureShot): File = File(captureDir, shot.id)

    fun uri(shot: CaptureShot): Uri = FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        file(shot),
    )

    suspend fun delete(shot: CaptureShot) = withContext(Dispatchers.IO) {
        file(shot).delete()
        Unit
    }

    /** 普通素材 7 天、自动题图 24 小时、相机临时文件 1 小时。 */
    private fun prune(nowMs: Long = System.currentTimeMillis()) {
        val captureCutoff = nowMs - KEEP_DAYS * 24L * 60L * 60L * 1000L
        val autoCutoff = nowMs - AUTO_KEEP_MS
        captureDir.listFiles().orEmpty().forEach { file ->
            val shot = CaptureNaming.parse(file.name, file.length())
            val cutoff = when (shot?.origin) {
                CaptureOrigin.AUTO_QUESTION -> autoCutoff
                CaptureOrigin.CAPTURE -> captureCutoff
                null -> Long.MAX_VALUE
            }
            if (shot == null || shot.createdAtMs < cutoff) file.delete()
        }
        val tempCutoff = nowMs - TEMP_KEEP_MS
        tempDir.listFiles().orEmpty().forEach { file ->
            if (file.lastModified() < tempCutoff) file.delete()
        }
    }

    private fun save(
        compressed: ImageCompressor.Output,
        createdAtMs: Long,
        origin: CaptureOrigin,
    ): CaptureShot {
        captureDir.mkdirs()
        repeat(5) {
            val id = CaptureNaming.newId(createdAtMs, randomSuffix(), origin)
            val target = File(captureDir, id)
            if (target.exists()) return@repeat
            target.writeBytes(compressed.bytes)
            return CaptureShot(
                id = id,
                createdAtMs = createdAtMs,
                byteSize = target.length(),
                origin = origin,
            )
        }
        throw IOException("保存照片失败，请检查存储空间")
    }

    private fun randomSuffix(): String = UUID.randomUUID().toString().replace("-", "").take(8)

    private companion object {
        const val KEEP_DAYS = 7L
        const val AUTO_KEEP_MS = 24L * 60L * 60L * 1000L
        const val TEMP_KEEP_MS = 60L * 60L * 1000L
        const val MAX_INPUT_BYTES = 40 * 1024 * 1024
    }
}