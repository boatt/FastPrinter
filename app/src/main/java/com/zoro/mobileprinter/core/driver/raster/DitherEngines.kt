package com.zoro.mobileprinter.core.driver.raster

import com.zoro.mobileprinter.core.driver.api.DitherEngine
import com.zoro.mobileprinter.core.driver.api.DitherKind

/**
 * 抖动算法实现（独立 Kotlin 实现，参考 Gutenprint 公开的 ordered / error-diffusion 方法思路）。
 * 有序抖动速度快、适合文本与图表；蛇形误差扩散层次更平滑、适合照片。
 */
object DitherEngines {
    private val cache = mutableMapOf<DitherKind, DitherEngine>()

    fun of(kind: DitherKind): DitherEngine = cache.getOrPut(kind) {
        when (kind) {
            DitherKind.BAYER_4 -> OrderedDither(DitherKind.BAYER_4, bayerMatrix(2))
            DitherKind.BAYER_8 -> OrderedDither(DitherKind.BAYER_8, bayerMatrix(3))
            DitherKind.EVEN_TONE -> EvenToneDither()
        }
    }

    /** 递归生成 2^order × 2^order Bayer 阈值矩阵（order=2 即经典 4×4）。 */
    fun bayerMatrix(order: Int): IntArray {
        require(order in 1..4) { "Bayer 阶数必须在 1..4" }
        var m = intArrayOf(0)
        repeat(order) {
            val n = kotlin.math.sqrt(m.size.toDouble()).toInt()
            val next = IntArray((2 * n) * (2 * n))
            for (y in 0 until n) {
                for (x in 0 until n) {
                    val v = 4 * m[y * n + x]
                    next[y * (2 * n) + x] = v
                    next[y * (2 * n) + (x + n)] = v + 2
                    next[(y + n) * (2 * n) + x] = v + 3
                    next[(y + n) * (2 * n) + (x + n)] = v + 1
                }
            }
            m = next
        }
        return m
    }

    /** 有序抖动：阈值按矩阵归一化到 0..256。 */
    class OrderedDither(
        override val kind: DitherKind,
        private val matrix: IntArray,
    ) : DitherEngine {
        private val size: Int = kotlin.math.sqrt(matrix.size.toDouble()).toInt()
        private val thresholds: IntArray = matrix.map { ((it + 0.5) * 256.0 / matrix.size).toInt() }.toIntArray()

        override fun toMono(gray: ByteArray, width: Int, height: Int): ByteArray {
            val out = ByteArray(width * height)
            for (y in 0 until height) {
                val row = (y % size) * size
                val base = y * width
                for (x in 0 until width) {
                    val v = gray[base + x].toInt() and 0xFF
                    if (v < thresholds[row + (x % size)]) out[base + x] = 1
                }
            }
            return out
        }
    }

    /** 蛇形（serpentine）Floyd-Steinberg 误差扩散，减少水平条纹与「蠕虫」伪影。 */
    class EvenToneDither : DitherEngine {
        override val kind: DitherKind = DitherKind.EVEN_TONE

        override fun toMono(gray: ByteArray, width: Int, height: Int): ByteArray {
            val out = ByteArray(width * height)
            if (width <= 0 || height <= 0) return out
            val error = FloatArray(width * height)
            for (y in 0 until height) {
                val leftToRight = (y and 1) == 0
                val xRange = if (leftToRight) 0 until width else width - 1 downTo 0
                for (x in xRange) {
                    val idx = y * width + x
                    val value = (gray[idx].toInt() and 0xFF) + error[idx]
                    val ink = if (value < 128f) 1 else 0
                    out[idx] = ink.toByte()
                    val diff = value - if (ink == 1) 0f else 255f
                    if (y + 1 >= height) continue
                    val dx = if (leftToRight) 1 else -1
                    add(error, y + 1, x + dx, width, height, diff * 7f / 16f)
                    add(error, y + 1, x, width, height, diff * 5f / 16f)
                    add(error, y + 1, x - dx, width, height, diff * 3f / 16f)
                    add(error, y, x + dx, width, height, diff * 1f / 16f)
                }
            }
            return out
        }

        private fun add(
            buf: FloatArray,
            y: Int,
            x: Int,
            width: Int,
            height: Int,
            delta: Float,
        ) {
            if (y in 0 until height && x in 0 until width) buf[y * width + x] += delta
        }
    }
}
