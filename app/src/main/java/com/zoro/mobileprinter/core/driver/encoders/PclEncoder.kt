package com.zoro.mobileprinter.core.driver.encoders

import com.zoro.mobileprinter.core.driver.GrayBitmap
import com.zoro.mobileprinter.core.driver.api.DitherKind
import com.zoro.mobileprinter.core.driver.api.DriverFamily
import com.zoro.mobileprinter.core.driver.api.PageEncoder
import com.zoro.mobileprinter.core.driver.api.RasterOptions
import com.zoro.mobileprinter.core.driver.api.RasterPage
import com.zoro.mobileprinter.core.driver.ditherToMono
import com.zoro.mobileprinter.core.driver.fitToCanvas
import com.zoro.mobileprinter.core.driver.packBitsRow
import com.zoro.mobileprinter.core.driver.packMonoRows
import com.zoro.mobileprinter.core.driver.raster.DitherEngines
import com.zoro.mobileprinter.core.model.PaperSize
import java.io.ByteArrayOutputStream
import kotlin.math.ceil

/**
 * PCL 5 标准光栅编码器（公开标准，覆盖 HP LaserJet / DeskJet / OfficeJet、
 * Brother HL、Samsung、Lexmark 等支持 PCL 的激光与喷墨打印机）。
 *
 * 默认 300dpi 1-bit 未压缩光栅（最大兼容性）；可选 Delta Row 压缩减少 USB 数据量。
 * 参考 Gutenprint print-pcl.c 的压缩模式思路，独立实现 Kotlin。
 */
object PclEncoder : PageEncoder {
    override val family: DriverFamily = DriverFamily.PCL

    private const val DPI = 300

    fun pagePixels(paper: PaperSize): Pair<Int, Int> {
        val w = ceil(paper.widthMm * DPI / 25.4).toInt() and 1.inv()
        val h = ceil(paper.heightMm * DPI / 25.4).toInt()
        return w to h
    }

    /** 默认未压缩光栅，保证最广泛的 PCL 兼容。 */
    @JvmStatic
    fun encodePage(
        image: GrayBitmap,
        paper: PaperSize = PaperSize.A4,
        dither: DitherKind = DitherKind.BAYER_4,
    ): ByteArray = encodeInternal(image, paper, dither, compressed = false)

    /** Delta Row（PCL 模式 2）压缩光栅：适合大批量文档，减少约 60% USB 数据量。 */
    @JvmStatic
    fun encodePageCompressed(
        image: GrayBitmap,
        paper: PaperSize = PaperSize.A4,
        dither: DitherKind = DitherKind.BAYER_8,
    ): ByteArray = encodeInternal(image, paper, dither, compressed = true)

    @JvmStatic
    fun encodePages(
        pages: List<GrayBitmap>,
        paper: PaperSize = PaperSize.A4,
        copies: Int = 1,
        dither: DitherKind = DitherKind.BAYER_4,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        repeat(copies.coerceAtLeast(1)) {
            for (page in pages) out.write(encodePage(page, paper, dither))
        }
        return out.toByteArray()
    }

    override fun encode(pages: List<RasterPage>, options: RasterOptions): ByteArray {
        val out = ByteArrayOutputStream()
        val compressed = options.profile?.notes?.contains("delta", ignoreCase = true) == true
        for (page in pages) {
            out.write(
                encodeInternal(page.toGray(), options.paperSize, options.dither, compressed),
            )
        }
        return out.toByteArray()
    }

    private fun encodeInternal(
        image: GrayBitmap,
        paper: PaperSize,
        dither: DitherKind,
        compressed: Boolean,
    ): ByteArray {
        val (width, height) = pagePixels(paper)
        val gray = image.fitToCanvas(width, height)
        val mono = gray.ditherToMono(width, height, DitherEngines.of(dither))
        val packed = mono.packMonoRows(width, height)
        val rowBytes = (width + 7) / 8

        val out = ByteArrayOutputStream()
        esc(out, "E")                     // 打印机复位
        esc(out, "&l0E")                  // 顶部边距 0
        esc(out, "&l0F")                  // 文本长度 0（纯图形模式）
        esc(out, "*p${DPI}Y")             // 300 dpi
        esc(out, "*r0S")                  // 光栅宽度 0（默认页宽）
        esc(out, "*r0A")                  // 开始光栅图形
        esc(out, "*r${height}T")          // 光栅高度（行数）
        if (compressed) esc(out, "*b2M")  // Delta Row 压缩模式

        var previous = ByteArray(rowBytes)
        for (y in 0 until height) {
            val row = packed.copyOfRange(y * rowBytes, (y + 1) * rowBytes)
            if (!compressed) {
                esc(out, "*b${rowBytes}W")
                out.write(row)
            } else {
                val seeds = mutableListOf<Int>()
                val runs = ByteArrayOutputStream()
                for (i in row.indices) {
                    val xor = (row[i].toInt() xor previous[i].toInt()) and 0xFF
                    if (xor != 0) {
                        seeds.add(i)
                        runs.write(xor)
                    }
                }
                val count = seeds.size
                esc(out, "*b${count + 2}W")
                out.write((count ushr 8) and 0xFF)
                out.write(count and 0xFF)
                runs.writeTo(out) // 空行时仅含 2 字节种子数 0
                previous = row
            }
        }
        esc(out, "*rB")                   // 结束光栅图形
        esc(out, "*b0M")                  // 恢复未压缩
        out.write(0x0C)                   // FF 换页出纸
        return out.toByteArray()
    }

    private fun esc(out: ByteArrayOutputStream, args: String) {
        out.write(0x1B)
        out.write(args.toByteArray(Charsets.US_ASCII))
    }
}
