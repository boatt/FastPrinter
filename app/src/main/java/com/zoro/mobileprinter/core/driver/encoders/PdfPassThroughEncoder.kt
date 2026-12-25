package com.zoro.mobileprinter.core.driver.encoders

import com.zoro.mobileprinter.core.driver.api.DriverFamily
import com.zoro.mobileprinter.core.driver.api.PageEncoder
import com.zoro.mobileprinter.core.driver.api.RasterOptions
import com.zoro.mobileprinter.core.driver.api.RasterPage

/** PDF / PCLm 直发编码器：原样透传 PDF 字节，保留矢量质量。 */
object PdfPassThroughEncoder : PageEncoder {
    override val family: DriverFamily = DriverFamily.PDF_DIRECT

    override fun encode(pages: List<RasterPage>, options: RasterOptions): ByteArray {
        val pdf = pages.firstNotNullOfOrNull { it.raw }
            ?: throw IllegalArgumentException("PDF 直发需要原始 PDF 字节")
        return pdf
    }
}
