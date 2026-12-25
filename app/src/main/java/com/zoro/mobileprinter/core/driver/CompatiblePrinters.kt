package com.zoro.mobileprinter.core.driver

import com.zoro.mobileprinter.core.driver.api.CompatibleLevel
import com.zoro.mobileprinter.core.driver.api.DriverFamily
import com.zoro.mobileprinter.core.driver.catalog.CatalogEntry
import com.zoro.mobileprinter.core.driver.catalog.PrinterCatalog
import com.zoro.mobileprinter.core.model.PrinterProtocol

data class CompatibleModel(
    val name: String,
    val level: CompatibleLevel,
    val note: String = "",
)

data class CompatiblePrinterGroup(
    val title: String,
    val protocol: PrinterProtocol,
    val summary: String,
    val models: List<CompatibleModel>,
    val catalogCount: Int = 0,
)

/**
 * 兼容清单视图：由 [PrinterCatalog] 的机型事实数据派生，按驱动家族分组。
 * 诊断页展示「代表机型 + 目录收录总数」，搜索时直接检索完整 3566 条目录。
 */
object CompatiblePrinters {

    private val FAMILY_VIEW = listOf(
        FamilyView(
            DriverFamily.CANON_BJL,
            "Canon PIXMA / BJC 光栅",
            "自研 Canon BJL 私有光栅驱动；MG2500 真机验证，MG24/25/29 同族共享命令流",
        ),
        FamilyView(
            DriverFamily.PCL,
            "PCL 5 激光与喷墨",
            "公开 PCL 5 标准（HP LaserJet / DeskJet、Brother HL、Samsung、Lexmark 等）",
        ),
        FamilyView(
            DriverFamily.ESC_P2,
            "Epson ESC/P2 喷墨",
            "公开 ESC/P2 光栅协议，覆盖 Epson Stylus / Expression / EcoTank / WorkForce 等",
        ),
        FamilyView(
            DriverFamily.ESC_POS,
            "ESC/POS 热敏小票与标签",
            "公开 ESC/POS 标准（GS v 0 光栅），58/80mm 纸宽自适应",
        ),
        FamilyView(
            DriverFamily.DPL,
            "DPL 工业标签机",
            "公开 DPL 标签协议（Datamax / Honeywell）",
        ),
        FamilyView(
            DriverFamily.PDF_DIRECT,
            "PDF / PCLm 直发",
            "原生 PDF 字节直发，保留矢量清晰度",
        ),
        FamilyView(
            DriverFamily.DYESUB,
            "热升华（待开放）",
            "Canon SELPHY / Sony / DNP 等，需专用色带介质与色彩管理，暂未开放",
        ),
        FamilyView(
            DriverFamily.POSTSCRIPT,
            "PostScript / Lexmark 私有（待开放）",
            "需 PS 解释器或厂商私有驱动，暂未开放",
        ),
    )

    private data class FamilyView(
        val family: DriverFamily,
        val title: String,
        val summary: String,
    )

    /** ESC/POS 热敏机不在 Gutenprint 目录内，由公开标准驱动直接给出代表系列。 */
    private val ESC_POS_MODELS = listOf(
        CompatibleModel("Epson TM 系列（TM-T20 / TM-T88 / TM-L90 等）", CompatibleLevel.STANDARD),
        CompatibleModel("佳博 Gprinter GP-58 / GP-80 / GP-3120 系列", CompatibleLevel.STANDARD),
        CompatibleModel("芯烨 Xprinter XP-58 / XP-80 / XP-420 系列", CompatibleLevel.STANDARD),
        CompatibleModel("汉印 HPRT / Star TSP / Bixolon / Citizen 等 ESC/POS 机型", CompatibleLevel.STANDARD),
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
                        note = if (entry.experimental) "Gutenprint 标注为实验性支持" else "",
                    )
                }
            }
            CompatiblePrinterGroup(
                title = view.title,
                protocol = catalog.protocolOf(view.family),
                summary = view.summary,
                models = representatives,
                catalogCount = all.size,
            )
        }
}
