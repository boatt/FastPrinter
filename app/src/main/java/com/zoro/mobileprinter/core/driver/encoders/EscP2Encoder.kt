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
import kotlin.math.min

/**
 * Epson ESC/P2 光栅编码器（公开标准，覆盖 Gutenprint escp2.xml 中 589 款 Epson 喷墨机型）。
 *
 * 依据 Epson ESC/P2 Reference 的 Raster Graphics Mode 命令：
 *   ESC @ 复位 → ESC ( U 单位(1/360") → ESC ( K 色彩模式 → ESC ( c 页长
 *   → ESC ( v 打印区域 → ESC ( i 压缩模式(0=无压缩) → 逐 band 发送 ESC ( . 平面数据 → FF。
 * 未压缩模式兼容性最好；按 8 行一个 band 分平面发送（K 或 C/M/Y/K）。
 * 注意：不同 Epson 机型对 ESC ( v / ESC ( . 参数细节有差异，尚未逐台真机验证。
 */
object EscP2Encoder : PageEncoder {
    override val family: DriverFamily = DriverFamily.ESC_P2

    private const val DPI = 360
    private const val BAND_LINES = 8
    private const val PLANE_K = 0
    private const val PLANE_C = 1
    private const val PLANE_M = 2
    private const val PLANE_Y = 3

    fun pagePixels(paper: PaperSize): Pair<Int, Int> {
        val w = (ceil(paper.widthMm * DPI / 25.4).toInt() + 1) and 1.inv()
        val h = ceil(paper.heightMm * DPI / 25.4).toInt()
        return w to h
    }

    @JvmStatic
    fun encodePage(
        image: GrayBitmap,
        paper: PaperSize = PaperSize.A4,
        monochrome: Boolean = true,
        dither: DitherKind = DitherKind.BAYER_8,
    ): ByteArray {
        val (width, height) = pagePixels(paper)
        val rowBytes = (width + 7) / 8
        val gray = image.fitToCanvas(width, height)
        val mono = gray.ditherToMono(width, height, DitherEngines.of(dither))
            .packMonoRows(width, height)

        val out = ByteArrayOutputStream()
        out.write(0x1B); out.write(0x40)                       // ESC @
        escP2(out, 'U', byteArrayOf(3, 0, 1))                 // 单位 1/360 inch
        escP2(out, 'K', byteArrayOf(2, 0, if (monochrome) 0 else 1))
        escP2(out, 'c', byteArrayOf(0, 0, (height and 0xFF).toByte(), ((height ushr 8) and 0xFF).toByte())) // 页长（单位 1/360"）
        escP2(out, 'v', byteArrayOf(0) + le16(0) + le16(0) + le16(width) + le16(height)) // 打印区域
        escP2(out, 'i', byteArrayOf(3, 0, 0))                 // 无压缩

        var offset = 0
        while (offset < height) {
            val lines = min(BAND_LINES, height - offset)
            val band = ByteArray(rowBytes * lines)
            for (y in 0 until lines) {
                System.arraycopy(mono, (offset + y) * rowBytes, band, y * rowBytes, rowBytes)
            }
            escPlane(out, PLANE_K, band)
            offset += lines
        }
        out.write(0x0C)                                        // FF 出纸
        return out.toByteArray()
    }

    override fun encode(pages: List<RasterPage>, options: RasterOptions): ByteArray {
        val out = ByteArrayOutputStream()
        for (page in pages) {
            out.write(encodePage(page.toGray(), options.paperSize, options.monochrome, options.dither))
        }
        return out.toByteArray()
    }

    /** 彩色 CMYK 平面编码（需目标机型支持 ESC/P2 彩色模式）。 */
    fun encodeColorPage(page: RasterPage, paper: PaperSize, dither: DitherKind): ByteArray {
        val (width, height) = pagePixels(paper)
        val rowBytes = (width + 7) / 8
        val engine = DitherEngines.of(dither)
        val planes = Array(4) { ByteArray(rowBytes * height) }

        for (y in 0 until height) {
            val sy = min(page.height - 1, (y * page.height.toFloat() / height).toInt())
            for (x in 0 until width) {
                val sx = min(page.width - 1, (x * page.width.toFloat() / width).toInt())
                val rgb = page.argbAt(sx, sy)
                val r = (rgb ushr 16) and 0xFF
                val g = (rgb ushr 8) and 0xFF
                val b = rgb and 0xFF
                val k = minOf(255 - r, 255 - g, 255 - b)
                val c = (255 - r - k) * 255 / (255 - k).coerceAtLeast(1)
                val m = (255 - g - k) * 255 / (255 - k).coerceAtLeast(1)
                val yInk = (255 - b - k) * 255 / (255 - k).coerceAtLeast(1)
                val byteIdx = y * rowBytes + (x ushr 3)
                val bit = 0x80 ushr (x and 7)
                val threshold = 128
                if (k > threshold) planes[PLANE_K][byteIdx] = (planes[PLANE_K][byteIdx].toInt() or bit).toByte()
                if (c > threshold) planes[PLANE_C][byteIdx] = (planes[PLANE_C][byteIdx].toInt() or bit).toByte()
                if (m > threshold) planes[PLANE_M][byteIdx] = (planes[PLANE_M][byteIdx].toInt() or bit).toByte()
                if (yInk > threshold) planes[PLANE_Y][byteIdx] = (planes[PLANE_Y][byteIdx].toInt() or bit).toByte()
            }
        }

        val out = ByteArrayOutputStream()
        out.write(0x1B); out.write(0x40)
        escP2(out, 'U', byteArrayOf(3, 0, 1))
        escP2(out, 'K', byteArrayOf(2, 0, 1))
        escP2(out, 'c', byteArrayOf(0, 0, (height and 0xFF).toByte(), ((height ushr 8) and 0xFF).toByte()))
        escP2(out, 'v', byteArrayOf(0) + le16(0) + le16(0) + le16(width) + le16(height))
        escP2(out, 'i', byteArrayOf(3, 0, 0))
        var offset = 0
        while (offset < height) {
            val lines = min(BAND_LINES, height - offset)
            val size = rowBytes * lines
            for (plane in 0 until 4) {
                val band = ByteArray(size)
                for (y in 0 until lines) {
                    System.arraycopy(planes[plane], (offset + y) * rowBytes, band, y * rowBytes, rowBytes)
                }
                // 空平面可跳过，减少传输量
                if (band.any { it != 0.toByte() }) escPlane(out, plane, band)
            }
            offset += lines
        }
        out.write(0x0C)
        return out.toByteArray()
    }

    private fun escPlane(out: ByteArrayOutputStream, plane: Int, data: ByteArray) {
        if (data.isEmpty()) return
        escP2(out, '.', byteArrayOf(le16(data.size)[0], le16(data.size)[1], plane.toByte()))
        out.write(data)
    }

    private fun escP2(out: ByteArrayOutputStream, command: Char, params: ByteArray) {
        out.write(0x1B); out.write(0x28); out.write(command.code)
        out.write(params.size and 0xFF)
        out.write((params.size ushr 8) and 0xFF)
        out.write(params)
    }

    private fun le16(v: Int): ByteArray = byteArrayOf((v and 0xFF).toByte(), ((v ushr 8) and 0xFF).toByte())
}
