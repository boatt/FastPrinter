package com.zoro.mobileprinter.core.driver

import android.graphics.Bitmap
import com.zoro.mobileprinter.core.driver.api.DitherEngine
import com.zoro.mobileprinter.core.driver.api.DitherKind
import com.zoro.mobileprinter.core.driver.api.grayOf
import com.zoro.mobileprinter.core.driver.raster.DitherEngines
import kotlin.math.min

/** 兼容旧包路径的类型别名；规范定义在 core.driver.api。 */
typealias GrayBitmap = com.zoro.mobileprinter.core.driver.api.GrayBitmap

fun Bitmap.toGrayBitmap(): GrayBitmap {
    val w = width
    val h = height
    val pixels = IntArray(w * h)
    getPixels(pixels, 0, w, 0, 0, w, h)
    return GrayBitmap(w, h) { x, y -> grayOf(pixels[y * w + x]) }
}

/** 等比居中放入 targetWidth × targetHeight，四周填白；返回 0..255 灰度数组。 */
fun GrayBitmap.fitToCanvas(targetWidth: Int, targetHeight: Int): ByteArray {
    val out = ByteArray(targetWidth * targetHeight) { 255.toByte() }
    if (width <= 0 || height <= 0 || targetWidth <= 0 || targetHeight <= 0) return out
    val scale = min(targetWidth.toFloat() / width, targetHeight.toFloat() / height)
    val drawW = (width * scale).toInt().coerceAtLeast(1)
    val drawH = (height * scale).toInt().coerceAtLeast(1)
    val offX = (targetWidth - drawW) / 2
    val offY = (targetHeight - drawH) / 2
    for (dy in 0 until drawH) {
        val sy = min(height - 1, (dy * height.toFloat() / drawH).toInt())
        val rowOut = (offY + dy) * targetWidth + offX
        for (dx in 0 until drawW) {
            val sx = min(width - 1, (dx * width.toFloat() / drawW).toInt())
            out[rowOut + dx] = grayAt(sx, sy).coerceIn(0, 255).toByte()
        }
    }
    return out
}

/** 使用指定抖动引擎把灰度转成 0/1（1 = 黑点）。 */
fun ByteArray.ditherToMono(width: Int, height: Int, engine: DitherEngine): ByteArray =
    engine.toMono(this, width, height)

/** 默认 4×4 有序抖动，兼容旧调用。 */
fun ByteArray.ditherToMono(width: Int, height: Int): ByteArray =
    ditherToMono(width, height, DitherEngines.of(DitherKind.BAYER_4))

/** 按每行 8 个像素打包为字节，MSB 为左侧像素，1 = 黑。 */
fun ByteArray.packMonoRows(width: Int, height: Int): ByteArray {
    val rowBytes = (width + 7) / 8
    val out = ByteArray(rowBytes * height)
    for (y in 0 until height) {
        for (x in 0 until width) {
            if (this[y * width + x] != 0.toByte()) {
                val idx = y * rowBytes + (x ushr 3)
                out[idx] = (out[idx].toInt() or (0x80 ushr (x and 7))).toByte()
            }
        }
    }
    return out
}

/** 灰度位图 → 指定尺寸的白底 1-bit 打包行数据。 */
fun GrayBitmap.toPackedMono(
    targetWidth: Int,
    targetHeight: Int,
    engine: DitherEngine = DitherEngines.of(DitherKind.BAYER_8),
): ByteArray = fitToCanvas(targetWidth, targetHeight)
    .ditherToMono(targetWidth, targetHeight, engine)
    .packMonoRows(targetWidth, targetHeight)

/** TIFF PackBits 压缩一行（0x80 行尾标记由调用方追加）。 */
fun ByteArray.packBitsRow(): ByteArray {
    val input = this
    val out = java.io.ByteArrayOutputStream(input.size)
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
