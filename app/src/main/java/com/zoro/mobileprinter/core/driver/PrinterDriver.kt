package com.zoro.mobileprinter.core.driver

import com.zoro.mobileprinter.core.model.PrintDocument
import com.zoro.mobileprinter.core.model.PrintOptions
import com.zoro.mobileprinter.core.model.PrintResult
import com.zoro.mobileprinter.core.model.PrinterDevice
import com.zoro.mobileprinter.core.model.PrinterProtocol

/** 统一驱动接口：新增打印机时只需增加协议适配器，不改动文件选择与任务队列。 */
interface PrinterDriver {
    val supportedProtocols: List<PrinterProtocol>

    suspend fun connect(device: PrinterDevice)

    suspend fun print(document: PrintDocument, options: PrintOptions): PrintResult

    suspend fun disconnect()
}
