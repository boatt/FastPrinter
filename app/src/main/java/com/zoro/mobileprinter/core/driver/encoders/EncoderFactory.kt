package com.zoro.mobileprinter.core.driver.encoders

import com.zoro.mobileprinter.core.driver.api.DriverFamily
import com.zoro.mobileprinter.core.driver.api.PageEncoder

/** 编码器工厂：驱动家族到编码实现的唯一映射点，新增协议只需在此注册。 */
object EncoderFactory {
    fun create(family: DriverFamily): PageEncoder? = when (family) {
        DriverFamily.CANON_BJL -> CanonBjlEncoder
        DriverFamily.PCL -> PclEncoder
        DriverFamily.ESC_POS -> EscPosEncoder
        DriverFamily.ESC_P2 -> EscP2Encoder
        DriverFamily.DPL -> DplEncoder
        DriverFamily.PDF_DIRECT -> PdfPassThroughEncoder
        DriverFamily.DYESUB, DriverFamily.LEXMARK, DriverFamily.POSTSCRIPT -> null
    }
}
