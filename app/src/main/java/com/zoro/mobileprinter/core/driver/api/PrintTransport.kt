package com.zoro.mobileprinter.core.driver.api

/**
 * 传输层契约：只负责把已编码的字节流投递到设备，不关心打印机协议。
 * USB / 网络 RAW 9100 / 蓝牙 SPP 均可实现此接口，从而复用同一套编码器。
 */
interface PrintTransport {
    /** 发送完整作业字节流，返回实际写入字节数；失败抛 IOException。 */
    suspend fun send(payload: ByteArray): Long

    /** 释放底层连接。 */
    suspend fun close()
}
