package com.zoro.mobileprinter.core.driver

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import kotlin.math.min
import kotlin.math.roundToInt
import java.io.ByteArrayOutputStream

/**
 * Canon PIXMA MG2500 series（USB 0x04A9:0x176D）纯 Kotlin 光栅驱动编码器。
 *
 * 指令序列逐字节对齐 Gutenprint 5.3 `src/main/print-canon.c` 中
 * PIXMA MG2400 / MG2500（model_id=3，CANON_CAP_XML）的 A4 普通纸
 * 300x300dpi、1-bit CMYK、8 行/块多光栅模式实际输出流。
 * Gutenprint 以 GPL-2.0-or-later 发布，本实现按其输出协议独立重写。
 *
 * 数据结构：
 *   PREXML(680) + BJL 结束头 + ESC(b/q/d/t/c/p/P/T/l/v/I/J/L
 *   + 每 8 行按 C/M/Y/K 分别发一个 ESC(F 块（每块含 8 行 PackBits + 0x80 行尾）
 *   + FF + ESC(b 0 + ESC@ + POSTXML(263)
 */
object CanonPixmaEncoder {

    /** 300dpi 下 A4 可打印区（与 Gutenprint 300dpi 参考流一致：300 字节/行 × 8 bit）。 */
    const val PAGE_WIDTH = 2480
    const val PAGE_HEIGHT = 3508
    const val PRINT_WIDTH = 2400
    const val PRINT_HEIGHT = 3400

    private const val LINES_PER_BLOCK = 8
    private const val BYTES_PER_LINE = PRINT_WIDTH / 8 // 300

    private val CHANNELS = charArrayOf('C', 'M', 'Y', 'K')

    /** Canon IVEC XML 作业开始头：StartJob + ModeShift（680 字节）。 */
    const val PREXML =
        "<?xml version=\"1.0\" encoding=\"utf-8\" ?><cmd xmlns:ivec=\"http://www.canon.com/ns/cmd/2008/07/common/\">" +
            "<ivec:contents><ivec:operation>StartJob</ivec:operation>" +
            "<ivec:param_set servicetype=\"print\"><ivec:jobID>00000001</ivec:jobID><ivec:bidi>0</ivec:bidi>" +
            "</ivec:param_set></ivec:contents></cmd>" +
            "<?xml version=\"1.0\" encoding=\"utf-8\" ?><cmd xmlns:ivec=\"http://www.canon.com/ns/cmd/2008/07/common/\" " +
            "xmlns:vcn=\"http://www.canon.com/ns/cmd/2008/07/canon/\"><ivec:contents>" +
            "<ivec:operation>VendorCmd</ivec:operation><ivec:param_set servicetype=\"print\">" +
            "<vcn:ijoperation>ModeShift</vcn:ijoperation><vcn:ijmode>1</vcn:ijmode>" +
            "<ivec:jobID>00000001</ivec:jobID></ivec:param_set></ivec:contents></cmd>"

    /** Canon IVEC XML 作业结束尾：EndJob（263 字节）。 */
    const val POSTXML =
        "<?xml version=\"1.0\" encoding=\"utf-8\" ?><cmd xmlns:ivec=\"http://www.canon.com/ns/cmd/2008/07/common/\">" +
            "<ivec:contents><ivec:operation>EndJob</ivec:operation>" +
            "<ivec:param_set servicetype=\"print\"><ivec:jobID>00000001</ivec:jobID>" +
            "</ivec:param_set></ivec:contents></cmd>"

    /** Gutenprint MG2400/MG2500 300dpi 初始化命令，逐字节对齐参考输出。 */
    val INIT_COMMANDS: ByteArray by lazy { buildInitCommands() }

    /** 生成完整打印作业：XML 头 + 每页光栅流 + ESC@ + XML 尾。 */
    fun encodeJob(pages: List<Bitmap>, monochrome: Boolean = false): ByteArray {
        val out = ByteArrayOutputStream(128 * 1024)
        out.write(PREXML.toByteArray(Charsets.US_ASCII))
        for (page in pages) {
            out.write(encodePage(page, monochrome))
        }
        out.write(jobEndCommands())
        return out.toByteArray()
    }

    /** 图片在 A4 可打印区内的等比居中布局（不拉伸、不裁切）。 */
    data class FitRect(val left: Int, val top: Int, val width: Int, val height: Int)

    /** 计算 src 等比缩放后居中放置在 PRINT_WIDTH × PRINT_HEIGHT 内的位置与尺寸。 */
    fun fitToPage(srcWidth: Int, srcHeight: Int): FitRect {
        require(srcWidth > 0 && srcHeight > 0) { "图片尺寸必须大于 0" }
        val scale = min(PRINT_WIDTH.toFloat() / srcWidth, PRINT_HEIGHT.toFloat() / srcHeight)
        val width = (srcWidth * scale).roundToInt().coerceIn(1, PRINT_WIDTH)
        val height = (srcHeight * scale).roundToInt().coerceIn(1, PRINT_HEIGHT)
        return FitRect(
            left = (PRINT_WIDTH - width) / 2,
            top = (PRINT_HEIGHT - height) / 2,
            width = width,
            height = height,
        )
    }

    /** 生成单页打印流；bitmap 可以是任意尺寸，会等比缩放并居中到 A4 可打印区。 */
    fun encodePage(bitmap: Bitmap, monochrome: Boolean = false): ByteArray {
        val out = ByteArrayOutputStream(64 * 1024)
        out.write(INIT_COMMANDS)

        val planes = rasterize(bitmap, monochrome)
        val blockBytes = ByteArrayOutputStream(4096)

        for (blockStart in 0 until PRINT_HEIGHT step LINES_PER_BLOCK) {
            // 每个颜色通道单独一个 ESC(F 块（Gutenprint canon_write_multiraster）
            for (channelIndex in CHANNELS.indices) {
                val plane = planes[channelIndex]
                blockBytes.reset()
                for (y in blockStart until blockStart + LINES_PER_BLOCK) {
                    val lineStart = y * BYTES_PER_LINE
                    val raw = plane.copyOfRange(lineStart, lineStart + BYTES_PER_LINE)
                    // 与 Gutenprint canon_compress 一致：全 0 行直接以 0x80 结束
                    if (raw.any { it != 0.toByte() }) {
                        blockBytes.write(packBits(raw))
                    }
                    blockBytes.write(0x80)
                }
                val payload = blockBytes.toByteArray()
                out.write(byteArrayOf(0x1B, 0x28, 0x46))
                out.write(payload.size and 0xFF)
                out.write((payload.size ushr 8) and 0xFF)
                out.write(payload)
            }
        }

        out.write(endCommands())
        return out.toByteArray()
    }

    /** 4x Bayer 有序抖动矩阵，把 RGB 转成 CMYK 1-bit 平面。 */
    private val bayer4 = intArrayOf(
        0, 8, 2, 10,
        12, 4, 14, 6,
        3, 11, 1, 9,
        15, 7, 13, 5,
    )

    private fun rasterize(bitmap: Bitmap, monochrome: Boolean): Array<ByteArray> {
        // 先铺白底，再把原图等比缩放后居中绘入：
        // 1) 不按页面宽高硬拉伸，避免正方形/宽屏图片变形；
        // 2) 透明 PNG 的透明像素按 alpha 合成到白色，避免透明背景被当成黑色铺满整页。
        val page = Bitmap.createBitmap(PRINT_WIDTH, PRINT_HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(page)
        canvas.drawColor(Color.WHITE)
        val fit = fitToPage(bitmap.width, bitmap.height)
        val fitted = if (fit.width == bitmap.width && fit.height == bitmap.height) {
            bitmap
        } else {
            Bitmap.createScaledBitmap(bitmap, fit.width, fit.height, true)
        }
        canvas.drawBitmap(
            fitted,
            fit.left.toFloat(),
            fit.top.toFloat(),
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG),
        )
        if (fitted !== bitmap) fitted.recycle()

        val channelBuffers = Array(CHANNELS.size) { ByteArray(PRINT_HEIGHT * BYTES_PER_LINE) }
        val pixels = IntArray(PRINT_WIDTH * PRINT_HEIGHT)
        page.getPixels(pixels, 0, PRINT_WIDTH, 0, 0, PRINT_WIDTH, PRINT_HEIGHT)
        page.recycle()

        var p = 0
        for (y in 0 until PRINT_HEIGHT) {
            val rowBase = y * BYTES_PER_LINE
            val bayerRow = (y and 3) * 4
            for (x in 0 until PRINT_WIDTH) {
                val rgb = pixels[p++]
                val r = Color.red(rgb)
                val g = Color.green(rgb)
                val b = Color.blue(rgb)
                val threshold = (bayer4[bayerRow + (x and 3)] + 0.5) * 16.0
                val k: Int
                val c: Int
                val m: Int
                val yInk: Int
                if (monochrome) {
                    val gray = (r * 30 + g * 59 + b * 11) / 100
                    // 保留 0..255 墨量，交给后面的有序抖动阈值比较；
                    // 不能预先二值化成 0/1，否则永远小于 threshold（8..248）导致整页空白。
                    k = 255 - gray
                    c = 0; m = 0; yInk = 0
                } else {
                    k = minOf(255 - r, 255 - g, 255 - b)
                    c = (255 - r - k) * 255 / (255 - k).coerceAtLeast(1)
                    m = (255 - g - k) * 255 / (255 - k).coerceAtLeast(1)
                    yInk = (255 - b - k) * 255 / (255 - k).coerceAtLeast(1)
                }
                val byteIndex = rowBase + (x ushr 3)
                val bit = 0x80 ushr (x and 7)
                if (k > threshold) channelBuffers[3][byteIndex] = (channelBuffers[3][byteIndex].toInt() or bit).toByte()
                if (c > threshold) channelBuffers[0][byteIndex] = (channelBuffers[0][byteIndex].toInt() or bit).toByte()
                if (m > threshold) channelBuffers[1][byteIndex] = (channelBuffers[1][byteIndex].toInt() or bit).toByte()
                if (yInk > threshold) channelBuffers[2][byteIndex] = (channelBuffers[2][byteIndex].toInt() or bit).toByte()
            }
        }
        return channelBuffers
    }

    /** TIFF PackBits 压缩；0x80 为行尾标记。 */
    fun packBits(input: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(input.size)
        var i = 0
        while (i < input.size) {
            var run = 1
            while (i + run < input.size && input[i + run] == input[i] && run < 128) run++
            if (run >= 3) {
                out.write((257 - run) and 0xFF)
                out.write(input[i].toInt() and 0xFF)
                i += run
            } else {
                val start = i
                var j = i
                while (j < input.size && j - start < 128) {
                    var nextRun = 1
                    while (j + nextRun < input.size && input[j + nextRun] == input[j] && nextRun < 3) nextRun++
                    if (nextRun >= 3 && j > start) break
                    j++
                }
                out.write((j - start - 1) and 0xFF)
                out.write(input, start, j - start)
                i = j
            }
        }
        return out.toByteArray()
    }

    /** Gutenprint MG2400/2500 300dpi A4 普通纸初始化序列（BJL 结束头 + 13 条 ESC 命令）。 */
    private fun buildInitCommands(): ByteArray {
        val out = ByteArrayOutputStream(256)
        // MG2400/2500 的 control_cmdlist 为空：只发 ESC[K 结束 BJL 块，不发 BJLSTART/ControlMode
        out.write(byteArrayOf(0x1B, 0x5B, 0x4B, 0x02, 0x00, 0x00, 0x0F))
        cmd(out, 0x1B, 0x28, 0x62, 0x01)                 // ESC(b 1 0x01 压缩
        cmd(out, 0x1B, 0x28, 0x71, 0x01)                 // ESC(q 1 0x01 页 ID
        cmd(out, 0x1B, 0x28, 0x64, 0x01, 0x2C, 0x01, 0x2C) // ESC(d 4 300x300dpi
        escT(out)                                         // ESC(t 42 字节 13-ink 扩展表
        cmd(out, 0x1B, 0x28, 0x63, 0x30, 0x00, 0x01)     // ESC(c 3 model 3 / 普通纸 / 质量 1
        escP(out)                                         // ESC(p 46 字节页面几何
        cmd(out, 0x1B, 0x28, 0x50, 0x00, 0x00, 0x00, 0x00, 0x01, 0x00, 0x01, 0x00, 0x00)
        cmd(out, 0x1B, 0x28, 0x54, 0x03, 0x04, 0x04)     // ESC(T 双墨盒
        cmd(out, 0x1B, 0x28, 0x6C, 0x34, 0x00, 0x00)     // ESC(l model 3 + 后置托盘 4
        cmd(out, 0x1B, 0x28, 0x76, 0x00)                 // ESC(v 纵向
        cmd(out, 0x1B, 0x28, 0x49, 0x01)                 // ESC(I 启用多光栅
        cmd(out, 0x1B, 0x28, 0x4A, LINES_PER_BLOCK)      // ESC(J 8 行/块
        out.write(byteArrayOf(0x1B, 0x28, 0x4C, 0x04, 0x00, 0x43, 0x4D, 0x59, 0x4B)) // ESC(L CMYK
        return out.toByteArray()
    }

    /** 单页结束：FF 换新页 + ESC(b 0 关闭压缩。 */
    fun endCommands(): ByteArray = byteArrayOf(
        0x0C,
        0x1B, 0x28, 0x62, 0x01, 0x00, 0x00,
    )

    /** 整个作业结束：ESC@ 复位（仅 2 字节）+ IVEC EndJob XML。 */
    fun jobEndCommands(): ByteArray {
        val out = ByteArrayOutputStream(POSTXML.length + 2)
        out.write(byteArrayOf(0x1B, 0x40))
        out.write(POSTXML.toByteArray(Charsets.US_ASCII))
        return out.toByteArray()
    }

    private fun escT(out: ByteArrayOutputStream) {
        // 13 inks × 3 + 3 = 42 字节，MODE_FLAG_IP8500
        val buf = ByteArray(42)
        buf[0] = 0x80.toByte()
        buf[1] = 0x00
        buf[2] = 0x01
        for (i in 0 until 4) {
            buf[3 + i * 3] = 0x01     // 1 bit per pixel
            buf[3 + i * 3 + 2] = 0x02 // 2 levels
        }
        out.write(byteArrayOf(0x1B, 0x28, 0x74))
        out.write(buf.size and 0xFF)
        out.write((buf.size ushr 8) and 0xFF)
        out.write(buf)
    }

    /** Gutenprint MG2400/2500 300dpi A4 普通纸 ESC(p 页面几何参数（46 字节，逐字节对齐）。 */
    private val ESC_P_A4_300DPI = byteArrayOf(
        0x02, 0xAA.toByte(), 0x00, 0x00, 0x01, 0xE0.toByte(), 0x00, 0x00,
        0x00, 0x00, 0x00, 0x00, 0x02, 0x58, 0x00, 0x00,
        0x00, 0x53, 0x00, 0x00, 0x00, 0x4B, 0x00, 0x00,
        0x12, 0xB7.toByte(), 0x00, 0x00, 0x1A, 0xA0.toByte(), 0x00, 0x00,
        0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
        0x13, 0x5E, 0x00, 0x00, 0x1B, 0x68,
    )

    private fun escP(out: ByteArrayOutputStream) {
        out.write(byteArrayOf(0x1B, 0x28, 0x70))
        out.write(ESC_P_A4_300DPI.size and 0xFF)
        out.write((ESC_P_A4_300DPI.size ushr 8) and 0xFF)
        out.write(ESC_P_A4_300DPI)
    }

    /** 写入 ESC( / ESC[ 命令：前 3 字节为前缀+命令码，随后 2 字节小端参数长度，再跟参数。 */
    private fun cmd(out: ByteArrayOutputStream, vararg bytes: Int) {
        require(bytes.size >= 3)
        for (i in 0 until 3) out.write(bytes[i] and 0xFF)
        val argc = bytes.size - 3
        out.write(argc and 0xFF)
        out.write((argc ushr 8) and 0xFF)
        for (i in 3 until bytes.size) out.write(bytes[i] and 0xFF)
    }
}
