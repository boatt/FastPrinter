package com.zoro.mobileprinter.core.driver

import android.content.Context
import com.zoro.mobileprinter.core.driver.api.DriverFamily
import com.zoro.mobileprinter.core.driver.api.DriverResolution
import com.zoro.mobileprinter.core.driver.catalog.PrinterCatalog
import com.zoro.mobileprinter.core.driver.encoders.CanonBjlEncoder
import com.zoro.mobileprinter.core.driver.encoders.EncoderFactory
import com.zoro.mobileprinter.core.driver.transport.UsbBulkTransport
import com.zoro.mobileprinter.core.model.PrinterDevice
import com.zoro.mobileprinter.core.model.PrinterProtocol
import com.zoro.mobileprinter.core.model.UsbDeviceInfo
import com.zoro.mobileprinter.core.model.UsbInterfaceInfo
import com.zoro.mobileprinter.core.usb.UsbPrinterManager
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

/**
 * 驱动注册表 / 路由层：
 * 1. 解析 USB 设备 → [DriverResolution]（家族、能力表、置信度、兼容等级）；
 * 2. 按协议组合 [PageEncoder] + [PrintTransport] 生成 [ProtocolDriver]。
 * 新增打印机协议只需在 [ProtocolResolver] 加识别规则、在 [EncoderFactory] 注册编码器。
 */
@Singleton
class DriverRegistry @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val usbManager: UsbPrinterManager,
    private val catalogProvider: Provider<PrinterCatalog>,
) {
    /** 3566 条机型目录只在真正需要识别/诊断时解析，不占冷启动主线程。 */
    val catalog: PrinterCatalog get() = catalogProvider.get()
    /** 已实现真实文档编码的协议。 */
    val supportedProtocols: List<PrinterProtocol> = listOf(
        PrinterProtocol.CANON_PIXMA,
        PrinterProtocol.ESC_POS,
        PrinterProtocol.PCL,
        PrinterProtocol.ESC_P2,
        PrinterProtocol.DPL,
        PrinterProtocol.PDF,
        PrinterProtocol.PCLM,
    )

    fun resolve(device: UsbDeviceInfo): DriverResolution = ProtocolResolver.resolve(device, catalog)

    fun suggestProtocol(device: UsbDeviceInfo): PrinterProtocol = resolve(device).protocol

    fun diagnosisHint(device: UsbDeviceInfo): String = ProtocolResolver.diagnosisHint(device, catalog)

    /** 当前已枚举 USB 设备的解析结果，优先已授权设备。 */
    fun resolveCurrentDevice(): DriverResolution? {
        val device = usbManager.devices.value.firstOrNull { it.hasPermission }
            ?: usbManager.devices.value.firstOrNull()
            ?: return null
        return resolve(device)
    }

    /** 本地 / 网页 / 互传三条入队路径共用的协议决策。 */
    fun protocolForCurrentDevice(): PrinterProtocol =
        ProtocolResolver.protocolOf(usbManager.devices.value.firstOrNull { it.hasPermission }
            ?: usbManager.devices.value.firstOrNull(), catalog)

    /** 按任务协议与设备信息组装驱动实例。 */
    fun create(protocol: PrinterProtocol, device: PrinterDevice): PrinterDriver? {
        val family = familyOf(protocol) ?: return null
        val encoder = EncoderFactory.create(family) ?: return null
        val info = UsbDeviceInfo(
            name = device.address.orEmpty(),
            vendorId = device.vendorId ?: -1,
            productId = device.productId ?: -1,
            manufacturer = device.manufacturer.orEmpty(),
            product = device.displayName,
            serial = "",
            hasPermission = true,
            interfaces = listOf(UsbInterfaceInfo(0, 0, 0xFF, 0, 0, emptyList())),
        )
        val detected = resolve(info)
        val resolution = detected.copy(
            protocol = protocol,
            family = family,
            profile = when {
                family == DriverFamily.CANON_BJL && detected.family == DriverFamily.CANON_BJL -> detected.profile
                family == DriverFamily.CANON_BJL -> CanonBjlEncoder.MG2400_PROFILE
                else -> null
            },
        )
        return ProtocolDriver(resolution, encoder, { target ->
            val name = target.address ?: throw IOException("缺少 USB 设备地址")
            usbManager.openDevice(name)
            UsbBulkTransport(usbManager, name)
        }, context)
    }

    companion object {
        fun familyOf(protocol: PrinterProtocol): DriverFamily? = when (protocol) {
            PrinterProtocol.CANON_PIXMA -> DriverFamily.CANON_BJL
            PrinterProtocol.PCL -> DriverFamily.PCL
            PrinterProtocol.ESC_POS -> DriverFamily.ESC_POS
            PrinterProtocol.ESC_P2 -> DriverFamily.ESC_P2
            PrinterProtocol.DPL -> DriverFamily.DPL
            PrinterProtocol.PDF, PrinterProtocol.PCLM -> DriverFamily.PDF_DIRECT
            PrinterProtocol.POSTSCRIPT -> DriverFamily.POSTSCRIPT
            else -> null
        }
    }
}
