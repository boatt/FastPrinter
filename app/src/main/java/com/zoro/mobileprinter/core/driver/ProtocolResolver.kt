package com.zoro.mobileprinter.core.driver

import android.hardware.usb.UsbConstants
import com.zoro.mobileprinter.core.driver.api.CompatibleLevel
import com.zoro.mobileprinter.core.driver.api.DriverFamily
import com.zoro.mobileprinter.core.driver.api.DriverResolution
import com.zoro.mobileprinter.core.driver.api.ResolutionConfidence
import com.zoro.mobileprinter.core.driver.catalog.PrinterCatalog
import com.zoro.mobileprinter.core.driver.encoders.CanonBjlEncoder
import com.zoro.mobileprinter.core.model.PrinterProtocol
import com.zoro.mobileprinter.core.model.UsbDeviceInfo

/**
 * 纯函数协议解析器：按「精确 VID/PID → 机型目录 → USB 标准类 → 厂商提示 → 默认驱动」依次判定。
 * 不依赖 Android Context，便于对 3566 条机型做离线规则验证。
 */
object ProtocolResolver {
    private const val CANON_VID = 0x04A9
    private const val CANON_MG2500_PID = 0x176D

    private val ESC_POS_VIDS = setOf(
        0x04B8, // Seiko Epson（TM/T 系列 POS 与热敏机）
        0x0519, // Star Micronics（TSP 系列）
        0x1D6F, // 佳博 Gprinter / 部分国产热敏机
        0x1509, // Bixolon
        0x0B21, // Citizen
        0x0AA2, // 得力 / 部分国产标签机
    )

    fun resolve(device: UsbDeviceInfo, catalog: PrinterCatalog? = null): DriverResolution {
        // 1. 真机已验证的精确 VID/PID
        if (device.vendorId == CANON_VID && device.productId == CANON_MG2500_PID) {
            return DriverResolution(
                protocol = PrinterProtocol.CANON_PIXMA,
                family = DriverFamily.CANON_BJL,
                profile = CanonBjlEncoder.MG2400_PROFILE,
                confidence = ResolutionConfidence.EXACT_VID_PID,
                reason = "VID/PID 0x04A9:0x176D 精确匹配 Canon MG2500 series（真机验证）",
                reasonKey = "diag_reason_exact",
                compatibilityLevel = CompatibleLevel.VERIFIED,
            )
        }

        // 2. 机型目录匹配（USB 产品名 / 厂商名）
        val entry = catalog?.matchUsbProduct(device.product, device.manufacturer)
        if (entry != null) {
            val family = entry.driverFamily
            if (family != null && family.encoderAvailable) {
                return DriverResolution(
                    protocol = catalog.protocolOf(family),
                    family = family,
                    profile = CanonBjlEncoder.profileFor(entry),
                    confidence = ResolutionConfidence.DEVICE_ID,
                    reason = "机型库匹配：${entry.name}（${family.label}）",
                    reasonKey = "diag_reason_catalog",
                    reasonArgs = listOf(entry.name, family.name),
                    compatibilityLevel = catalog.levelOf(entry),
                )
            }
            if (family != null) {
                return DriverResolution(
                    protocol = family.protocol,
                    family = family,
                    confidence = ResolutionConfidence.DEVICE_ID,
                    reason = "机型库匹配：${entry.name}（${family.label}，驱动尚未开放）",
                    reasonKey = "diag_reason_catalog_locked",
                    reasonArgs = listOf(entry.name, family.name),
                    compatibilityLevel = CompatibleLevel.CATALOG,
                )
            }
        }

        // IEEE1284 CMD 提示
        val hintFamily = catalog?.familyFromCommandHints(device.product)
        if (hintFamily != null && hintFamily.encoderAvailable) {
            return DriverResolution(
                protocol = if (hintFamily == DriverFamily.PDF_DIRECT) PrinterProtocol.PDF else hintFamily.protocol,
                family = hintFamily,
                confidence = ResolutionConfidence.DEVICE_ID,
                reason = "设备描述命令集提示：${hintFamily.label}",
                reasonKey = "diag_reason_hint",
                reasonArgs = listOf(hintFamily.name),
                compatibilityLevel = CompatibleLevel.STANDARD,
            )
        }

        // 3. USB 标准打印类
        val iface = device.interfaces.firstOrNull { it.usbClass == UsbConstants.USB_CLASS_PRINTER }
            ?: device.interfaces.firstOrNull()
            ?: return fallback()

        if (iface.usbClass == UsbConstants.USB_CLASS_PRINTER) {
            return when (iface.subClass) {
                0x01 -> DriverResolution(
                    protocol = PrinterProtocol.PCL,
                    family = DriverFamily.PCL,
                    confidence = ResolutionConfidence.USB_CLASS,
                    reason = "USB 打印类 subclass 0x01（PCL）",
                    reasonKey = "diag_reason_usb_pcl",
                    compatibilityLevel = CompatibleLevel.STANDARD,
                )
                0x02 -> DriverResolution(
                    protocol = PrinterProtocol.POSTSCRIPT,
                    family = DriverFamily.POSTSCRIPT,
                    confidence = ResolutionConfidence.USB_CLASS,
                    reason = "USB 打印类 subclass 0x02（PostScript）",
                    reasonKey = "diag_reason_usb_ps",
                    compatibilityLevel = CompatibleLevel.CATALOG,
                )
                0x03 -> DriverResolution(
                    protocol = PrinterProtocol.PDF,
                    family = DriverFamily.PDF_DIRECT,
                    confidence = ResolutionConfidence.USB_CLASS,
                    reason = "USB 打印类 subclass 0x03（PDF 直发）",
                    reasonKey = "diag_reason_usb_pdf",
                    compatibilityLevel = CompatibleLevel.STANDARD,
                )
                else -> when {
                    device.vendorId in ESC_POS_VIDS -> escPosHint()
                    iface.protocol == 0x01 -> DriverResolution(
                        protocol = PrinterProtocol.IPP_EVERYWHERE,
                        confidence = ResolutionConfidence.USB_CLASS,
                        reason = "USB 打印类 protocol 0x01（IPP）",
                    reasonKey = "diag_reason_usb_ipp",
                        compatibilityLevel = CompatibleLevel.CATALOG,
                    )
                    else -> fallback()
                }
            }
        }

        // 4. 厂商自定义类 0xFF
        if (iface.usbClass == UsbConstants.USB_CLASS_VENDOR_SPEC) {
            return when {
                device.vendorId in ESC_POS_VIDS -> escPosHint()
                device.vendorId == CANON_VID -> DriverResolution(
                    protocol = PrinterProtocol.CANON_PIXMA,
                    family = DriverFamily.CANON_BJL,
                    profile = CanonBjlEncoder.MG2400_PROFILE,
                    confidence = ResolutionConfidence.VENDOR_HINT,
                    reason = "Canon 厂商自定义类；尝试 MG2400 家族光栅命令流",
                reasonKey = "diag_reason_canon_vendor",
                    compatibilityLevel = CompatibleLevel.FAMILY,
                )
                else -> fallback()
            }
        }
        return fallback()
    }

    private fun escPosHint() = DriverResolution(
        protocol = PrinterProtocol.ESC_POS,
        family = DriverFamily.ESC_POS,
        confidence = ResolutionConfidence.VENDOR_HINT,
        reason = "识别为 ESC/POS 热敏/POS 打印机厂商",
                reasonKey = "diag_reason_escpos",
        compatibilityLevel = CompatibleLevel.STANDARD,
    )

    /** 未识别时默认尝试已真机验证的 Canon 光栅驱动，保证 MG2500 体验不回退。 */
    fun fallback() = DriverResolution(
        protocol = PrinterProtocol.CANON_PIXMA,
        family = DriverFamily.CANON_BJL,
        profile = CanonBjlEncoder.MG2400_PROFILE,
        confidence = ResolutionConfidence.FALLBACK,
        reason = "未识别机型，默认尝试 Canon MG2400 家族光栅驱动；可在设备诊断页查看兼容清单",
                reasonKey = "diag_reason_fallback",
        compatibilityLevel = CompatibleLevel.FAMILY,
    )

    fun diagnosisHint(device: UsbDeviceInfo, catalog: PrinterCatalog? = null): String {
        val r = resolve(device, catalog)
        return "${r.reason}。可用「打印测试页」确认实际出纸效果。"
    }

    /** 入队时统一使用的协议选择策略：本地打印、网页打印、手机互传共用，避免协议分叉。 */
    fun protocolOf(device: UsbDeviceInfo?, catalog: PrinterCatalog? = null): PrinterProtocol {
        val suggested = device?.let { resolve(it, catalog).protocol } ?: PrinterProtocol.UNKNOWN
        return if (suggested in UNIMPLEMENTED_PROTOCOLS) PrinterProtocol.CANON_PIXMA else suggested
    }

    private val UNIMPLEMENTED_PROTOCOLS = setOf(
        PrinterProtocol.UNKNOWN,
        PrinterProtocol.POSTSCRIPT,
        PrinterProtocol.IPP_EVERYWHERE,
        PrinterProtocol.MOPTRIA,
        PrinterProtocol.VENDOR_PRIVATE,
    )
}
