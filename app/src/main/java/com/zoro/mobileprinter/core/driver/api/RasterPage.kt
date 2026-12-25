package com.zoro.mobileprinter.core.driver.api

/** 灰度像素容器：0 = 黑，255 = 白；纯 Kotlin，便于单元测试。 */
data class GrayBitmap(
    val width: Int,
    val height: Int,
    val grayAt: (x: Int, y: Int) -> Int,
)

/**
 * 统一的页面输入：既支持 Android Bitmap（彩色 CMYK 编码零拷贝），
 * 也支持纯 JVM 的 ARGB / 灰度数组（单元测试与后台渲染）。
 */
data class RasterPage(
    val width: Int,
    val height: Int,
    val argb: IntArray? = null,
    val bitmap: Any? = null,
    val raw: ByteArray? = null,
) {
    /** 读取合成到白底后的 ARGB 像素。 */
    fun argbAt(x: Int, y: Int): Int {
        val a = argb
        if (a != null) return a[y * width + x]
        val b = bitmap as? android.graphics.Bitmap
            ?: throw IllegalStateException("RasterPage 没有可读取的像素数据")
        return b.getPixel(x, y)
    }

    /** 转成灰度视图（透明像素一律合成到白底，避免出现黑块）。 */
    fun toGray(): GrayBitmap = GrayBitmap(width, height) { x, y -> grayOf(argbAt(x, y)) }

    companion object {
        /** 透传型编码器的原始文档字节（如 PDF 直发）。 */
        fun fromRaw(bytes: ByteArray): RasterPage =
            RasterPage(0, 0, null, null, bytes)

        fun fromBitmap(bitmap: android.graphics.Bitmap): RasterPage =
            RasterPage(bitmap.width, bitmap.height, null, bitmap)

        fun fromArgb(pixels: IntArray, width: Int, height: Int): RasterPage {
            require(pixels.size >= width * height) { "ARGB 像素数组长度不足" }
            return RasterPage(width, height, pixels, null)
        }

        fun fromGray(gray: GrayBitmap): RasterPage {
            val px = IntArray(gray.width * gray.height)
            for (y in 0 until gray.height) {
                for (x in 0 until gray.width) {
                    val g = gray.grayAt(x, y).coerceIn(0, 255)
                    px[y * gray.width + x] = (0xFF shl 24) or (g shl 16) or (g shl 8) or g
                }
            }
            return RasterPage(gray.width, gray.height, px, null)
        }
    }
}

/** 把 ARGB 合成到白底后取 0..255 灰度值（BT.601 权重）。 */
fun grayOf(argb: Int): Int {
    val a = (argb ushr 24) and 0xFF
    val r = (argb ushr 16) and 0xFF
    val g = (argb ushr 8) and 0xFF
    val b = argb and 0xFF
    val wr = (r * a + 255 * (255 - a)) / 255
    val wg = (g * a + 255 * (255 - a)) / 255
    val wb = (b * a + 255 * (255 - a)) / 255
    return (wr * 77 + wg * 150 + wb * 29) ushr 8
}
