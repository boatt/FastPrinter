package com.zoro.mobileprinter.core.driver.encoders

import com.zoro.mobileprinter.core.driver.GrayBitmap
import com.zoro.mobileprinter.core.driver.api.DitherKind
import com.zoro.mobileprinter.core.driver.api.DriverFamily
import com.zoro.mobileprinter.core.driver.api.PageEncoder
import com.zoro.mobileprinter.core.driver.api.RasterOptions
import com.zoro.mobileprinter.core.driver.api.RasterPage
import com.zoro.mobileprinter.core.driver.ditherToMono
import com.zoro.mobileprinter.core.driver.fitToCanvas
import com.zoro.mobileprinter.core.driver.packMonoRows
import com.zoro.mobileprinter.core.driver.raster.DitherEngines
import com.zoro.mobileprinter.core.model.PaperSize
import java.io.ByteArrayOutputStream
import kotlin.math.ceil

/**
 * DPL（Datamax Printer Language）标签光栅编码器。
 * 覆盖 Gutenprint dpl.xml 中 Datamax / Honeywell 标签机。
 *
 * 命令结构：`! 0 200 200 <w> <h> 1` 设置标签 → `R 0 0 <w> <h>` 位图区域
 * → 每行十六进制位图数据 → `PRINT` 打印。203dpi（8 dots/mm）。
 */
object DplEncoder : PageEncoder {
    override val family: DriverFamily = DriverFamily.DPL

    private const val DPI = 203
    private val HEX = "0123456789ABCDEF".toCharArray()

    fun labelPixels(paper: PaperSize): Pair<Int, Int> {
        val w = (ceil(paper.widthMm * DPI / 25.4).toInt() + 7) and 7.inv()
        val h = ceil(paper.heightMm * DPI / 25.4).toInt()
        return w to h
    }

    @JvmStatic
    fun encodePage(
        image: GrayBitmap,
        paper: PaperSize = PaperSize.LABEL_50X30,
        dither: DitherKind = DitherKind.BAYER_4,
    ): ByteArray {
        val (width, height) = labelPixels(paper)
        val rowBytes = (width + 7) / 8
        val packed = image.fitToCanvas(width, height)
            .ditherToMono(width, height, DitherEngines.of(dither))
            .packMonoRows(width, height)

        val out = ByteArrayOutputStream()
        out.write("! 0 200 200 $width $height 1\r\n".toByteArray(Charsets.US_ASCII))
        out.write("R 0 0 $width $height\r\n".toByteArray(Charsets.US_ASCII))
        val rowHex = CharArray(rowBytes * 2)
        for (y in 0 until height) {
            val base = y * rowBytes
            for (i in 0 until rowBytes) {
                val b = packed[base + i].toInt() and 0xFF
                rowHex[i * 2] = HEX[b ushr 4]
                rowHex[i * 2 + 1] = HEX[b and 0x0F]
            }
            out.write(String(rowHex).toByteArray(Charsets.US_ASCII))
            out.write("\r\n".toByteArray(Charsets.US_ASCII))
        }
        out.write("PRINT\r\n".toByteArray(Charsets.US_ASCII))
        return out.toByteArray()
    }

    override fun encode(pages: List<RasterPage>, options: RasterOptions): ByteArray {
        val out = ByteArrayOutputStream()
        for (page in pages) out.write(encodePage(page.toGray(), options.paperSize, options.dither))
        return out.toByteArray()
    }
}
