package com.zoro.mobileprinter.core.model

/**
 * 统一领域模型：设备描述、打印选项、打印文档与错误码。
 * 驱动层与 UI 层只依赖这些类型，不直接依赖 Android UsbDevice 等平台对象。
 */

enum class ConnectionType(val label: String) {
    USB_OTG("USB OTG"),
    BLUETOOTH_SPP("蓝牙 SPP"),
    BLUETOOTH_BLE("蓝牙 BLE"),
    NETWORK_IPP("局域网 IPP"),
    NETWORK_RAW("局域网 RAW"),
    WIFI_DIRECT("Wi-Fi Direct"),
}

enum class PrinterProtocol(val label: String) {
    ESC_POS("ESC/POS"),
    PCL("PCL"),
    PDF("PDF 直发"),
    PCLM("PCLm"),
    POSTSCRIPT("PostScript"),
    ESC_P("ESC/P"),
    ESC_P2("ESC/P2"),
    DPL("DPL 标签"),
    IPP_EVERYWHERE("IPP Everywhere"),
    MOPTRIA("Mopria"),
    CANON_PIXMA("Canon PIXMA 私有光栅"),
    VENDOR_PRIVATE("厂商私有协议"),
    UNKNOWN("未知（待探测）"),
}

enum class ColorMode(val label: String) {
    COLOR("彩色"),
    MONOCHROME("黑白"),
}

enum class PaperSize(val label: String, val widthMm: Int, val heightMm: Int) {
    A4("A4", 210, 297),
    A5("A5", 148, 210),
    LETTER("Letter", 216, 279),
    THERMAL_80MM("热敏 80mm", 80, 200),
    THERMAL_58MM("热敏 58mm", 58, 200),
    LABEL_50X30("标签 50×30mm", 50, 30),
}

enum class DocumentType(val label: String) {
    PDF("PDF"),
    IMAGE("图片"),
    TEXT("文本"),
    RAW("原始指令"),
    OFFICE("Office 文档"),
}

enum class PrintJobStatus(val label: String) {
    PENDING("待发送"),
    CONNECTING("连接中"),
    RENDERING("渲染中"),
    SENDING("发送中"),
    WAITING_PRINTER("等待打印机"),
    SUCCESS("成功"),
    FAILED("失败"),
    CANCELLED("已取消"),
}

enum class PrintErrorCode(val message: String) {
    NONE(""),
    USB_PERMISSION_DENIED("USB 权限被拒绝，请重新授权"),
    DEVICE_DISCONNECTED("设备已断开，请检查 OTG 连接与供电"),
    UNSUPPORTED_PRINTER("不支持的打印机或未识别到标准打印协议"),
    MISSING_DRIVER("缺少该型号驱动；如为 GDI 主机型打印机，需厂商 Android SDK 或打印服务"),
    PAPER_OUT("纸张耗尽或卡纸，请检查打印机状态"),
    PRINTER_OFFLINE("打印机离线或忙"),
    SEND_TIMEOUT("数据发送超时"),
    DOCUMENT_PARSE_FAILED("文档解析失败，复杂 Office 文件请先转换为 PDF"),
    INTERFACE_BUSY("USB 接口被其他应用占用，请关闭其他打印 App 后重试"),
    PERMISSION_MISSING("缺少系统权限（通知 / 前台服务）"),
    UNKNOWN("打印失败，请查看通信日志"),
}

data class UsbEndpointInfo(
    val number: Int,
    val address: String,
    val direction: String, // IN / OUT
    val type: String,      // BULK / INTERRUPT / ISOCHRONOUS / CONTROL
    val maxPacketSize: Int,
)

data class UsbInterfaceInfo(
    val index: Int,
    val id: Int,
    val usbClass: Int,
    val subClass: Int,
    val protocol: Int,
    val endpoints: List<UsbEndpointInfo>,
)

data class UsbDeviceInfo(
    val name: String,
    val vendorId: Int,
    val productId: Int,
    val manufacturer: String,
    val product: String,
    val serial: String,
    val hasPermission: Boolean,
    val interfaces: List<UsbInterfaceInfo>,
) {
    val vidHex: String get() = "0x%04X".format(vendorId)
    val pidHex: String get() = "0x%04X".format(productId)
    val displayName: String get() = product.ifBlank { "$vidHex / $pidHex" }
}

data class UsbConnectionInfo(
    val deviceName: String,
    val interfaceIndex: Int,
    val interfaceId: Int,
    val interfaceClass: Int,
    val outEndpoint: UsbEndpointInfo,
    val inEndpoint: UsbEndpointInfo?,
    val interfaces: List<UsbInterfaceInfo>,
)

data class PrinterDevice(
    val id: String,
    val displayName: String,
    val connectionType: ConnectionType,
    val protocol: PrinterProtocol,
    val vendorId: Int? = null,
    val productId: Int? = null,
    val address: String? = null, // MAC / IP / USB deviceName
    val manufacturer: String? = null,
)

data class PrintOptions(
    val copies: Int = 1,
    val colorMode: ColorMode = ColorMode.MONOCHROME,
    val paperSize: PaperSize = PaperSize.A4,
    val duplex: Boolean = false,
    val scalePercent: Int = 100,
    val pageRange: String = "", // 空表示全部，例如 "1-3,5"
    val rotationDegrees: Int = 0,
    val marginMm: Int = 5,
    val grayscale: Boolean = true,
)

data class PrintPage(
    val bitmap: android.graphics.Bitmap? = null,
    val pdfBytes: ByteArray? = null,
    val text: String? = null,
    val width: Int = 0,
    val height: Int = 0,
)

data class PrintDocument(
    val pages: List<PrintPage>,
    val originalUri: android.net.Uri? = null,
    val documentType: DocumentType,
    val rawBytes: ByteArray? = null, // 仅用于 PDF 直发内置测试页
)

data class PrintResult(
    val success: Boolean,
    val bytesSent: Long = 0,
    val elapsedMs: Long = 0,
    val errorCode: PrintErrorCode = PrintErrorCode.NONE,
    val message: String = "",
)

data class LogEntry(
    val timestamp: String,
    val tag: String,
    val message: String,
)
