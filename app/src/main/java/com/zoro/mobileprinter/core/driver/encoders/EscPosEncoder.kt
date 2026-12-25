package com.zoro.mobileprinter.core.driver.encoders

import com.zoro.mobileprinter.core.driver.api.DitherKind
import com.zoro.mobileprinter.core.driver.api.DriverFamily
import com.zoro.mobileprinter.core.driver.api.PageEncoder
import com.zoro.mobileprinter.core.driver.api.RasterOptions
import com.zoro.mobileprinter.core.driver.api.RasterPage
import com.zoro.mobileprinter.core.driver.GrayBitmap
import com.zoro.mobileprinter.core.driver.ditherToMono
import com.zoro.mobileprinter.core.driver.fitToCanvas
import com.zoro.mobileprinter.core.driver.packMonoRows
import com.zoro.mobileprinter.core.driver.raster.DitherEngines
import com.zoro.mobileprinter.core.model.PaperSize
import java.io.ByteArrayOutputStream

/**
 * ESC/POS 标准光栅编码器（公开标准，覆盖 58/80mm 热敏小票机、标签机与 POS 打印机）。
 * 使用 GS v 0 光栅位图命令（1-bit，白底合成 + 可插拔抖动），分块发送适配接收缓冲。
 */
object EscPosEncoder : PageEncoder {
    override val family: DriverFamily = DriverFamily.ESC_POS

    private const val MAX_BLOCK_LINES = 256

    fun dotsPerLine(paper: PaperSize): Int = when (paper) {
        PaperSize.THERMAL_58MM -> 384
        PaperSize.LABEL_50X30 -> 384
        else -> 576 // 80mm 及默认宽
    }

    /** 将一页灰度图编码为 ESC/POS 字节流。 */
    @JvmStatic
    fun encodePage(
        image: GrayBitmap,
        paper: PaperSize = PaperSize.THERMAL_80MM,
        dither: DitherKind = DitherKind.BAYER_4,
    ): ByteArray {
        val dots = dotsPerLine(paper)
        val scaledHeight = if (image.width > 0) {
            (image.height.toLong() * dots / image.width).toInt().coerceIn(1, 8192)
        } else 1
        val gray = image.fitToCanvas(dots, scaledHeight)
        val packed = gray.ditherToMono(dots, scaledHeight, DitherEngines.of(dither))
            .packMonoRows(dots, scaledHeight)
        val rowBytes = (dots + 7) / 8

        val out = ByteArrayOutputStream()
        out.write(0x1B); out.write(0x40)       // ESC @ 初始化
        out.write(0x1B); out.write(0x61); out.write(0x00) // ESC a 0 左对齐
        out.write(0x1B); out.write(0x33); out.write(0x00) // ESC 3 0 最小行距

        var offset = 0
        while (offset < scaledHeight) {
            val lines = minOf(MAX_BLOCK_LINES, scaledHeight - offset)
            out.write(0x1D); out.write(0x76); out.write(0x30); out.write(0x00) // GS v 0 m=0
            out.write(rowBytes and 0xFF)
            out.write((rowBytes ushr 8) and 0xFF)
            out.write(lines and 0xFF)
            out.write((lines ushr 8) and 0xFF)
            for (y in offset until offset + lines) {
                out.write(packed, y * rowBytes, rowBytes)
            }
            offset += lines
        }
        out.write(0x1B); out.write(0x64); out.write(0x03) // ESC d 3 走纸
        return out.toByteArray()
    }

    @JvmStatic
    fun encodePages(
        pages: List<GrayBitmap>,
        paper: PaperSize = PaperSize.THERMAL_80MM,
        copies: Int = 1,
        dither: DitherKind = DitherKind.BAYER_4,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        repeat(copies.coerceAtLeast(1)) {
            for (page in pages) out.write(encodePage(page, paper, dither))
        }
        return out.toByteArray()
    }

    override fun encode(pages: List<RasterPage>, options: RasterOptions): ByteArray =
        encodePages(
            pages.map { it.toGray() },
            options.paperSize,
            copies = 1,
            dither = options.dither,
        )
}
