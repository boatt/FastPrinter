package com.zoro.mobileprinter.core.driver.transport

import com.zoro.mobileprinter.core.driver.api.PrintTransport
import com.zoro.mobileprinter.core.usb.UsbPrinterManager

/** USB OTG Bulk 传输实现：所有协议编码器共用同一条 USB 写入通道。 */
class UsbBulkTransport(
    private val usbManager: UsbPrinterManager,
    @Suppress("UNUSED_PARAMETER") private val deviceName: String,
) : PrintTransport {
    override suspend fun send(payload: ByteArray): Long = usbManager.send(payload)

    override suspend fun close() = usbManager.close()
}
