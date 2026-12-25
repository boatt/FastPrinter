package com.zoro.mobileprinter.core.driver

import androidx.annotation.StringRes
import com.zoro.mobileprinter.R
import com.zoro.mobileprinter.core.driver.api.CompatibleLevel
import com.zoro.mobileprinter.core.driver.api.DriverFamily
import com.zoro.mobileprinter.core.driver.catalog.CatalogEntry
import com.zoro.mobileprinter.core.driver.catalog.PrinterCatalog
import com.zoro.mobileprinter.core.model.PrinterProtocol

data class CompatibleModel(
    val name: String,
    val level: CompatibleLevel,
    @param:StringRes val noteRes: Int = 0,
)

data class CompatiblePrinterGroup(
    @param:StringRes val titleRes: Int,
    val protocol: PrinterProtocol,
    @param:StringRes val summaryRes: Int,
    val models: List<CompatibleModel>,
    val catalogCount: Int = 0,
)

/**
 * 兼容清单视图：由 [PrinterCatalog] 的机型事实数据派生，按驱动家族分组。
 * 文案以字符串资源 ID 承载，由 UI 层按当前语言解析。
 */
object CompatiblePrinters {

    private val FAMILY_VIEW = listOf(
        FamilyView(
            DriverFamily.CANON_BJL,
            R.string.group_canon_title,
            R.string.group_canon_summary,
        ),
        FamilyView(
            DriverFamily.PCL,
            R.string.group_pcl_title,
            R.string.group_pcl_summary,
        ),
        FamilyView(
            DriverFamily.ESC_P2,
            R.string.group_escp2_title,
            R.string.group_escp2_summary,
        ),
        FamilyView(
            DriverFamily.ESC_POS,
            R.string.group_escpos_title,
            R.string.group_escpos_summary,
        ),
        FamilyView(
            DriverFamily.DPL,
            R.string.group_dpl_title,
            R.string.group_dpl_summary,
        ),
        FamilyView(
            DriverFamily.PDF_DIRECT,
            R.string.group_pdf_title,
            R.string.group_pdf_summary,
        ),
        FamilyView(
            DriverFamily.DYESUB,
            R.string.group_dyesub_title,
            R.string.group_dyesub_summary,
        ),
        FamilyView(
            DriverFamily.POSTSCRIPT,
            R.string.group_ps_title,
            R.string.group_ps_summary,
        ),
    )

    private data class FamilyView(
        val family: DriverFamily,
        @param:StringRes val titleRes: Int,
        @param:StringRes val summaryRes: Int,
    )

    /** ESC/POS 热敏机不在 Gutenprint 目录内，由公开标准驱动直接给出代表系列。 */
    private val ESC_POS_MODELS = listOf(
        CompatibleModel("Epson TM (TM-T20 / TM-T88 / TM-L90)", CompatibleLevel.STANDARD),
        CompatibleModel("Gprinter GP-58 / GP-80 / GP-3120", CompatibleLevel.STANDARD),
        CompatibleModel("Xprinter XP-58 / XP-80 / XP-420", CompatibleLevel.STANDARD),
        CompatibleModel("HPRT / Star TSP / Bixolon / Citizen ESC/POS", CompatibleLevel.STANDARD),
    )

    /** 由完整机型目录生成诊断页分组：每组展示代表机型 + 目录收录数。 */
    fun fromCatalog(catalog: PrinterCatalog): List<CompatiblePrinterGroup> =
        FAMILY_VIEW.mapNotNull { view ->
            val all = catalog.entries.filter { entry ->
                entry.driverFamily == view.family ||
                    (view.family == DriverFamily.POSTSCRIPT && entry.driverFamily == DriverFamily.LEXMARK)
            }
            val isEscPos = view.family == DriverFamily.ESC_POS
            if (all.isEmpty() && !isEscPos) return@mapNotNull null
            val representatives = if (isEscPos) {
                ESC_POS_MODELS
            } else {
                all.sortedWith(
                    compareBy<CatalogEntry> { catalog.levelOf(it).ordinal }
                        .thenBy { it.name },
                ).take(4).map { entry ->
                    CompatibleModel(
                        name = entry.name,
                        level = catalog.levelOf(entry),
                        noteRes = if (entry.experimental) R.string.diag_experimental else 0,
                    )
                }
            }
            CompatiblePrinterGroup(
                titleRes = view.titleRes,
                protocol = catalog.protocolOf(view.family),
                summaryRes = view.summaryRes,
                models = representatives,
                catalogCount = all.size,
            )
        }
}
