package com.zoro.mobileprinter.core.driver.api

import com.zoro.mobileprinter.core.model.PaperSize
import com.zoro.mobileprinter.core.model.PrinterProtocol

/**
 * 驱动家族：与 Gutenprint 的驱动模块一一对应；决定使用哪个编码器。
 * 家族是「能力边界」，不是「机型已验证」的承诺。
 */
enum class DriverFamily(val label: String, val protocol: PrinterProtocol, val encoderAvailable: Boolean) {
    CANON_BJL("Canon BJL 光栅", PrinterProtocol.CANON_PIXMA, true),
    PCL("PCL 5 光栅", PrinterProtocol.PCL, true),
    ESC_POS("ESC/POS 光栅", PrinterProtocol.ESC_POS, true),
    ESC_P2("Epson ESC/P2 光栅", PrinterProtocol.ESC_P2, true),
    DPL("DPL 标签光栅", PrinterProtocol.DPL, true),
    PDF_DIRECT("PDF / PCLm 直发", PrinterProtocol.PDF, true),
    DYESUB("热升华（专用介质）", PrinterProtocol.VENDOR_PRIVATE, false),
    LEXMARK("Lexmark 私有", PrinterProtocol.VENDOR_PRIVATE, false),
    POSTSCRIPT("PostScript", PrinterProtocol.POSTSCRIPT, false),
}

/** 机型能力描述：编码器按 profile 调整分辨率、可打印区与命令参数。 */
data class DriverProfile(
    val id: String,
    val family: DriverFamily,
    val displayName: String,
    val dpi: Int = 300,
    val printableWidth: Int = 0,  // 像素；0 表示由纸张尺寸推导
    val printableHeight: Int = 0,
    val commandSet: String = "",  // Gutenprint model / capability 标识
    val parameters: String = "",
    val dither: DitherKind = DitherKind.BAYER_8,
    val notes: String = "",
)

/** 识别置信度：越高越可依赖，用于诊断页说明和兜底策略。 */
enum class ResolutionConfidence(val label: String) {
    EXACT_VID_PID("VID/PID 精确匹配"),
    DEVICE_ID("USB IEEE1284 设备描述匹配"),
    USB_CLASS("USB 标准打印类"),
    VENDOR_HINT("厂商 VID 提示"),
    FALLBACK("未识别，使用默认驱动"),
}

/** 兼容等级：明确区分「实机验证」与「公开标准/同族覆盖」，不虚报支持范围。 */
enum class CompatibleLevel(val label: String, val description: String) {
    VERIFIED("真机已验证", "已在真实打印机上完整出纸验证"),
    STANDARD("标准协议通用", "按公开标准协议实现，同协议机型均可识别，未逐台实测"),
    FAMILY("同系列相近", "与已验证机型共用同一驱动家族，待逐款真机验证"),
    CATALOG("机型库收录", "Gutenprint 公开机型库收录，驱动尚未开放或待实测"),
}

/** 路由解析结果：注册表只产出此值，再交给工厂组装驱动。 */
data class DriverResolution(
    val protocol: PrinterProtocol,
    val family: DriverFamily? = null,
    val profile: DriverProfile? = null,
    val confidence: ResolutionConfidence = ResolutionConfidence.FALLBACK,
    val reason: String = "",
    val reasonKey: String = "",
    val reasonArgs: List<String> = emptyList(),
    val compatibilityLevel: CompatibleLevel = CompatibleLevel.CATALOG,
)

/** 编码器统一入参：一份作业的单份页面列表，份数由驱动组合层统一处理。 */
data class RasterOptions(
    val monochrome: Boolean = true,
    val paperSize: PaperSize = PaperSize.A4,
    val dither: DitherKind = DitherKind.BAYER_8,
    val profile: DriverProfile? = null,
)

/** 页面 / 作业编码器契约：把渲染后的页面转成目标协议的字节流。 */
interface PageEncoder {
    val family: DriverFamily

    /** true 表示多份必须编入同一个作业流（如 Canon IVEC XML 作业），由编码器处理份数。 */
    val copiesInJob: Boolean get() = false

    fun encode(pages: List<RasterPage>, options: RasterOptions): ByteArray
}
