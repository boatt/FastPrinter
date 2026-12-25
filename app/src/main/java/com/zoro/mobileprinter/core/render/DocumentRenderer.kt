package com.zoro.mobileprinter.core.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.zoro.mobileprinter.core.model.DocumentType
import com.zoro.mobileprinter.core.model.PrintDocument
import com.zoro.mobileprinter.core.model.PrintErrorCode
import com.zoro.mobileprinter.core.model.PrintOptions
import com.zoro.mobileprinter.core.model.PrintPage
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** 文档 → 页位图 的统一渲染接口，下游编码器只消费位图或原始文件 Uri。 */
interface DocumentRenderer {
    suspend fun render(uri: Uri, type: DocumentType, options: PrintOptions): PrintDocument

    /** 仅渲染第一页并缩放到预览尺寸，避免多页文档预览耗时或占用过多内存。 */
    suspend fun renderPreview(uri: Uri, type: DocumentType, options: PrintOptions): Bitmap? =
        render(uri, type, options.copy(copies = 1, pageRange = "1")).pages.firstOrNull()?.bitmap
}

/**
 * 基于 Android 原生 PdfRenderer / BitmapFactory 的本地渲染实现。
 * 不依赖 PDFBox，避免大体积与 Dex 方法数压力；仅支持 PDF、图片与基础文本。
 */
@Singleton
class AndroidDocumentRenderer @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : DocumentRenderer {

    override suspend fun render(uri: Uri, type: DocumentType, options: PrintOptions): PrintDocument =
        withContext(Dispatchers.IO) {
            when (type) {
                DocumentType.PDF -> renderPdf(uri, options)
                DocumentType.IMAGE -> renderImage(uri, options)
                DocumentType.TEXT -> renderText(uri, options)
                DocumentType.OFFICE, DocumentType.RAW -> throw IOException(
                    "暂不支持 ${type.label} 直接渲染；复杂 Office 文件请先转换为 PDF",
                )
            }
        }

    override suspend fun renderPreview(
        uri: Uri,
        type: DocumentType,
        options: PrintOptions,
    ): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val first = render(uri, type, options.copy(copies = 1, pageRange = "1"))
                .pages.firstOrNull()?.bitmap ?: return@runCatching null
            val scale = minOf(
                1f,
                PREVIEW_MAX_SIDE.toFloat() / maxOf(first.width, first.height).coerceAtLeast(1),
            )
            if (scale >= 1f) {
                first
            } else {
                val width = (first.width * scale).toInt().coerceAtLeast(1)
                val height = (first.height * scale).toInt().coerceAtLeast(1)
                val small = Bitmap.createScaledBitmap(first, width, height, true)
                first.recycle()
                small
            }
        }.getOrNull()
    }

    private fun renderPdf(uri: Uri, options: PrintOptions): PrintDocument {
        val pfd: ParcelFileDescriptor = context.contentResolver.openFileDescriptor(uri, "r")
            ?: throw IOException("无法打开 PDF 文件")
        return pfd.use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                val wanted = com.zoro.mobileprinter.core.render.parsePageRange(
                    options.pageRange,
                    renderer.pageCount,
                )
                val pages = wanted.map { index ->
                    renderer.openPage(index).use { page ->
                        // 150 dpi 作为默认平衡档位；按总像素上限收缩，避免大幅面 PDF 撑爆内存
                        val baseScale = 150f / 72f * (options.scalePercent / 100f).coerceIn(0.25f, 2f)
                        val estimatedPixels = page.width.toFloat() * page.height * baseScale * baseScale
                        val shrink = if (estimatedPixels > MAX_PAGE_PIXELS) {
                            kotlin.math.sqrt(MAX_PAGE_PIXELS / estimatedPixels)
                        } else 1f
                        val scale = baseScale * shrink
                        val width = (page.width * scale).toInt().coerceIn(1, MAX_BITMAP_SIDE)
                        val height = (page.height * scale).toInt().coerceIn(1, MAX_BITMAP_SIDE)
                        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                        bitmap.eraseColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                        val finalBitmap = if (options.grayscale) toGrayscale(bitmap) else bitmap
                        if (finalBitmap !== bitmap) bitmap.recycle()
                        val rotated = rotate(finalBitmap, options.rotationDegrees)
                        PrintPage(bitmap = rotated, width = rotated.width, height = rotated.height)
                    }
                }
                PrintDocument(
                    pages = pages,
                    originalUri = uri,
                    documentType = DocumentType.PDF,
                )
            }
        }
    }

    private fun renderImage(uri: Uri, options: PrintOptions): PrintDocument {
        // 先只读尺寸，按目标尺寸计算 inSampleSize，避免高像素照片原图解码 OOM
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching {
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
        }
        val targetScale = (options.scalePercent / 100f).coerceIn(0.25f, 2f)
        val maxSourceSide = MAX_BITMAP_SIDE * targetScale
        val sample = maxOf(
            1,
            kotlin.math.ceil(maxOf(bounds.outWidth, bounds.outHeight) / maxSourceSide).toInt(),
        )
        val stream = context.contentResolver.openInputStream(uri)
            ?: throw IOException("无法打开图片文件")
        val raw = stream.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: throw IOException("图片解码失败")
        val orientation = try {
            context.contentResolver.openInputStream(uri)?.use { ExifInterface(it) }
                ?.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
                ?: ExifInterface.ORIENTATION_NORMAL
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }
        val exifDegrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }
        val corrected = rotate(raw, exifDegrees + options.rotationDegrees)
        val targetWidth = (corrected.width * targetScale).toInt().coerceIn(1, MAX_BITMAP_SIDE)
        val targetHeight = (corrected.height * targetScale).toInt().coerceIn(1, MAX_BITMAP_SIDE)
        val scaled = Bitmap.createScaledBitmap(corrected, targetWidth, targetHeight, true)
        if (scaled !== corrected) corrected.recycle()
        val finalBitmap = if (options.grayscale) toGrayscale(scaled) else scaled
        if (finalBitmap !== scaled) scaled.recycle()
        return PrintDocument(
            pages = listOf(PrintPage(bitmap = finalBitmap, width = finalBitmap.width, height = finalBitmap.height)),
            originalUri = uri,
            documentType = DocumentType.IMAGE,
        )
    }

    private fun renderText(uri: Uri, options: PrintOptions): PrintDocument {
        val text = context.contentResolver.openInputStream(uri)?.use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var total = 0
            while (total < MAX_TEXT_BYTES) {
                val read = input.read(buffer, 0, minOf(buffer.size, MAX_TEXT_BYTES - total))
                if (read < 0) break
                out.write(buffer, 0, read)
                total += read
            }
            out.toString("UTF-8")
        } ?: throw IOException("无法读取文本文件")
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 32f
        }
        val width = 1240
        val height = 1754
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.WHITE)
        val canvas = Canvas(bitmap)
        val margin = 80f
        var y = margin + paint.textSize
        for (line in text.lineSequence()) {
            if (y > height - margin) break
            canvas.drawText(line, margin, y, paint)
            y += paint.textSize * 1.4f
        }
        return PrintDocument(
            pages = listOf(PrintPage(bitmap = bitmap, width = width, height = height)),
            originalUri = uri,
            documentType = DocumentType.TEXT,
        )
    }

    private fun toGrayscale(src: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        // 透明像素先合成到白底，避免灰度化后透明区残留黑色 RGB
        out.eraseColor(Color.WHITE)
        val canvas = Canvas(out)
        val paint = Paint().apply {
            colorFilter = android.graphics.ColorMatrixColorFilter(
                android.graphics.ColorMatrix().apply { setSaturation(0f) },
            )
        }
        canvas.drawBitmap(src, 0f, 0f, paint)
        return out
    }

    private fun rotate(src: Bitmap, degrees: Int): Bitmap {
        val normalized = ((degrees % 360) + 360) % 360
        if (normalized == 0) return src
        val matrix = Matrix().apply { postRotate(normalized.toFloat()) }
        val out = Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true)
        if (out !== src) src.recycle()
        return out
    }

    companion object {
        private const val MAX_BITMAP_SIDE = 2600
        private const val MAX_PAGE_PIXELS = 8_000_000L
        private const val MAX_TEXT_BYTES = 256 * 1024
        private const val PREVIEW_MAX_SIDE = 960
    }
}
