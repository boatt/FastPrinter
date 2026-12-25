package com.zoro.mobileprinter.core.driver

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Typeface
import com.zoro.mobileprinter.core.driver.CanonPixmaEncoder
import com.zoro.mobileprinter.core.model.DocumentType
import com.zoro.mobileprinter.core.model.PrintDocument
import com.zoro.mobileprinter.core.model.PrintPage
import com.zoro.mobileprinter.core.model.PrinterProtocol
import com.zoro.mobileprinter.core.usb.TestPages

/**
 * 统一测试页：所有光栅协议共用同一张「快印打印测试页」位图，
 * 由对应编码器按协议生成真实字节流，测试页即验证编码器链路，不再发探测期 ASCII 文本。
 * PDF 直发协议例外，使用最小合法 PDF 字节流。
 */
object TestPageFactory {

    fun forProtocol(protocol: PrinterProtocol): PrintDocument = when (protocol) {
        PrinterProtocol.PDF, PrinterProtocol.PCLM -> PrintDocument(
            pages = emptyList(),
            documentType = DocumentType.RAW,
            rawBytes = TestPages.pdf(),
        )
        else -> PrintDocument(
            pages = listOf(PrintPage(bitmap = sharedTestBitmap())),
            originalUri = null,
            documentType = DocumentType.IMAGE,
        )
    }

    /**
     * 预览用缩略测试页：与真实测试页同内容，仅缩到小尺寸避免预览占内存。
     * 黑白模式下按当前打印设置灰度化，保证测试页预览与普通文件预览颜色一致。
     */
    fun previewBitmap(monochrome: Boolean = false): Bitmap {
        val full = sharedTestBitmap()
        val scale = 960f / maxOf(full.width, full.height)
        val small = Bitmap.createScaledBitmap(
            full,
            (full.width * scale).toInt().coerceAtLeast(1),
            (full.height * scale).toInt().coerceAtLeast(1),
            true,
        )
        full.recycle()
        if (!monochrome) return small
        val gray = Bitmap.createBitmap(small.width, small.height, Bitmap.Config.ARGB_8888)
        gray.eraseColor(Color.WHITE)
        val canvas = Canvas(gray)
        val paint = Paint().apply {
            colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
        }
        canvas.drawBitmap(small, 0f, 0f, paint)
        small.recycle()
        return gray
    }

    /** 一页大字号彩色测试页（A4，300dpi 画布，编码器按目标纸张等比缩放）。 */
    private fun sharedTestBitmap(): Bitmap {
        val bitmap = Bitmap.createBitmap(
            CanonPixmaEncoder.PAGE_WIDTH,
            CanonPixmaEncoder.PAGE_HEIGHT,
            Bitmap.Config.ARGB_8888,
        )
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        val left = 150f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(20, 90, 80) }
        paint.typeface = Typeface.DEFAULT_BOLD
        paint.textSize = 150f
        canvas.drawText("打印测试页", left, 420f, paint)
        paint.textSize = 72f
        paint.typeface = Typeface.DEFAULT
        paint.color = Color.rgb(60, 60, 60)
        canvas.drawText("快印 · 驱动测试", left, 560f, paint)
        canvas.drawText("如果你看到这一页，说明驱动已经正常工作啦！", left, 680f, paint)

        val bars = intArrayOf(
            Color.rgb(0, 160, 220),
            Color.rgb(220, 40, 150),
            Color.rgb(250, 210, 0),
            Color.rgb(30, 30, 30),
            Color.rgb(40, 160, 90),
            Color.rgb(240, 100, 40),
        )
        val barWidth = 320f
        val barHeight = 420f
        bars.forEachIndexed { index, color ->
            paint.color = color
            val x = left + index * (barWidth + 24f)
            canvas.drawRect(x, 900f, x + barWidth, 900f + barHeight, paint)
        }

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 8f
        paint.color = Color.rgb(30, 30, 30)
        for (i in 0..12) {
            val y = 1550f + i * 110f
            canvas.drawLine(left, y, CanonPixmaEncoder.PAGE_WIDTH - 150f, y, paint)
        }
        paint.style = Paint.Style.FILL
        paint.textSize = 56f
        paint.color = Color.rgb(20, 90, 80)
        canvas.drawText("USB OTG 直连 · 无需电脑 · 无需服务器", left, 3100f, paint)
        return bitmap
    }
}
