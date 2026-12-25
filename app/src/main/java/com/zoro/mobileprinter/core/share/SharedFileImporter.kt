package com.zoro.mobileprinter.core.share

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import com.zoro.mobileprinter.core.model.DocumentType
import java.io.File
import java.io.IOException
import java.util.Locale

/**
 * 接收微信 / 系统文件管理器通过「用其他应用打开」或「分享」送来的文件。
 *
 * 微信提供的是带临时读权限的 content:// Uri，锁屏或打印服务重启后可能失效，
 * 因此在 Activity 收到 Intent 时立刻复制到应用私有目录，后续打印链路与网页上传完全一致。
 */
object SharedFileImporter {

    private const val MAX_BYTES = 30L * 1024 * 1024
    private const val BUFFER_SIZE = 64 * 1024

    data class ImportedFile(
        val file: File,
        val displayName: String,
        val type: DocumentType,
    )

    /** 从 VIEW / SEND / SEND_MULTIPLE Intent 中提取所有文件 Uri。 */
    fun collectUris(intent: Intent): List<Uri> {
        val result = mutableListOf<Uri>()
        when (intent.action) {
            Intent.ACTION_SEND_MULTIPLE -> {
                val list = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
                }
                list?.filterNotNull()?.let { result.addAll(it) }
            }
            Intent.ACTION_SEND -> {
                val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                }
                if (uri != null) result.add(uri)
            }
            Intent.ACTION_VIEW -> intent.data?.let { result.add(it) }
        }
        return result.distinct()
    }

    /** 把单个 Uri 安全复制到私有目录并识别文件类型。 */
    fun save(context: Context, uri: Uri): ImportedFile {
        val displayName = queryDisplayName(context, uri)
        val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull()
        val type = detectType(displayName, mime)
            ?: throw IOException("暂不支持「$displayName」，请在微信里先转成 PDF 或图片再打印")
        val stream = context.contentResolver.openInputStream(uri)
            ?: throw IOException("无法读取「$displayName」，请重新从微信分享")
        android.util.Log.i("SharedFileImporter", "saving $displayName type=$type uri=$uri")

        val dir = File(context.filesDir, "shared_imports").apply { mkdirs() }
        // 清理 7 天前的导入缓存，避免长期占用手机空间
        val cutoff = System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000
        dir.listFiles()?.filter { it.lastModified() < cutoff }?.forEach { it.delete() }

        val ext = extensionOf(displayName, type)
        val safeBase = sanitizeFileName(displayName.substringBeforeLast('.'))
            .ifBlank { "wechat_file" }
        val target = File(dir, "share_${System.currentTimeMillis()}_${(0..9999).random()}_$safeBase.$ext")
        var total = 0L
        stream.use { input ->
            target.outputStream().use { output ->
                val buf = ByteArray(BUFFER_SIZE)
                while (true) {
                    val read = input.read(buf)
                    if (read < 0) break
                    total += read
                    if (total > MAX_BYTES) {
                        throw IOException("文件超过 30MB，暂不支持打印")
                    }
                    output.write(buf, 0, read)
                }
            }
        }
        if (total == 0L) {
            target.delete()
            throw IOException("「$displayName」是空文件")
        }
        return ImportedFile(target, displayName, type)
    }

    /** 按扩展名优先、MIME 兜底识别可打印文件类型。 */
    fun detectType(fileName: String, mime: String?): DocumentType? {
        val lower = fileName.lowercase(Locale.ROOT)
        val ext = lower.substringAfterLast('.', "")
        return when (ext) {
            "pdf" -> DocumentType.PDF
            "png", "jpg", "jpeg", "webp", "gif", "bmp" -> DocumentType.IMAGE
            "txt", "md", "log", "csv" -> DocumentType.TEXT
            else -> when {
                mime == "application/pdf" -> DocumentType.PDF
                mime?.startsWith("image/") == true -> DocumentType.IMAGE
                mime?.startsWith("text/") == true -> DocumentType.TEXT
                else -> null
            }
        }
    }

    /** 去掉路径分隔符和非法字符，避免文件名穿越或落盘失败。 */
    fun sanitizeFileName(raw: String): String =
        raw.trim()
            .replace('\\', '_')
            .replace('/', '_')
            .replace(Regex("[^\\w.\\-\\u4e00-\\u9fa5]"), "_")
            .replace("..", ".")
            .take(60)

    private fun extensionOf(fileName: String, type: DocumentType): String {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (ext.isNotEmpty() && detectType(fileName, null) == type) return ext
        return when (type) {
            DocumentType.PDF -> "pdf"
            DocumentType.IMAGE -> "png"
            DocumentType.TEXT -> "txt"
            else -> "bin"
        }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String {
        runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) {
                    cursor.getString(idx)?.takeIf { it.isNotBlank() }?.let { return it }
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            ?: "微信文件"
    }
}
