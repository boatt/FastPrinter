package com.zoro.mobileprinter.core.driver.api

/** 抖动算法类型：有序抖动速度快，误差扩散照片层次更好。 */
enum class DitherKind(val label: String) {
    BAYER_4("4×4 有序抖动"),
    BAYER_8("8×8 有序抖动"),
    EVEN_TONE("误差扩散（照片推荐）"),
}

/** 灰度 → 1-bit 墨点引擎，可被所有光栅编码器共享。 */
interface DitherEngine {
    val kind: DitherKind

    /** 返回 0/1 单通道位图，1 = 打墨点。 */
    fun toMono(gray: ByteArray, width: Int, height: Int): ByteArray
}
