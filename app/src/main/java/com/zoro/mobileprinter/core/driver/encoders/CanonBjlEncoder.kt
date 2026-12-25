package com.zoro.mobileprinter.core.driver.encoders

import android.graphics.Bitmap
import com.zoro.mobileprinter.core.driver.CanonPixmaEncoder
import com.zoro.mobileprinter.core.driver.api.DitherKind
import com.zoro.mobileprinter.core.driver.api.DriverFamily
import com.zoro.mobileprinter.core.driver.api.DriverProfile
import com.zoro.mobileprinter.core.driver.api.PageEncoder
import com.zoro.mobileprinter.core.driver.api.RasterOptions
import com.zoro.mobileprinter.core.driver.api.RasterPage
import com.zoro.mobileprinter.core.driver.catalog.CatalogEntry

/**
 * Canon BJL 光栅家族编码器。
 *
 * 已验证的 MG2400/MG2500/MG2900 能力表（Gutenprint model 8002400）共用同一套
 * 300dpi A4 普通纸命令流；[CanonPixmaEncoder] 保留为底层字节生成器以确保
 * MG2500 真机出纸行为不回归。其他 Canon 系列能力表不同，不复用此 profile。
 */
object CanonBjlEncoder : PageEncoder {
    override val family: DriverFamily = DriverFamily.CANON_BJL
    override val copiesInJob: Boolean = true

    val MG2400_PROFILE = DriverProfile(
        id = "canon-bjl-8002400",
        family = DriverFamily.CANON_BJL,
        displayName = "Canon PIXMA MG2400 / MG2500 / MG2900 series",
        dpi = 300,
        printableWidth = CanonPixmaEncoder.PRINT_WIDTH,
        printableHeight = CanonPixmaEncoder.PRINT_HEIGHT,
        commandSet = "8002400",
        parameters = "PIXMA_iP4300_params",
        dither = DitherKind.BAYER_8,
        notes = "MG2500 真机出纸验证；同能力表机型共享命令流",
    )

    val profiles: List<DriverProfile> = listOf(MG2400_PROFILE)

    /** 按目录条目匹配能力表；仅对已确认同能力表的 MG24/25/29 系列返回 profile。 */
    fun profileFor(entry: CatalogEntry): DriverProfile? =
        if (entry.driverFamily == DriverFamily.CANON_BJL &&
            entry.model == MG2400_PROFILE.commandSet
        ) MG2400_PROFILE else null

    override fun encode(pages: List<RasterPage>, options: RasterOptions): ByteArray {
        val bitmaps = pages.mapNotNull { it.bitmap as? Bitmap }
        require(bitmaps.size == pages.size) { "Canon BJL 彩色编码需要 Android Bitmap 页面" }
        return CanonPixmaEncoder.encodeJob(
            bitmaps,
            monochrome = options.monochrome,
        )
    }
}
