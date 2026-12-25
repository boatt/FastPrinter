package com.zoro.mobileprinter.core.driver

import android.content.Context
import com.zoro.mobileprinter.core.driver.api.DitherKind
import com.zoro.mobileprinter.core.driver.api.DriverFamily
import com.zoro.mobileprinter.core.driver.api.DriverResolution
import com.zoro.mobileprinter.core.driver.api.PageEncoder
import com.zoro.mobileprinter.core.driver.api.PrintTransport
import com.zoro.mobileprinter.core.driver.api.RasterOptions
import com.zoro.mobileprinter.core.driver.api.RasterPage
import com.zoro.mobileprinter.core.model.PrintDocument
import com.zoro.mobileprinter.core.model.PrintErrorCode
import com.zoro.mobileprinter.core.model.PrintOptions
import com.zoro.mobileprinter.core.model.PrintResult
import com.zoro.mobileprinter.core.model.PrinterDevice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream

/**
 * 通用协议驱动：由 [PrintTransport] + [PageEncoder] + [DriverResolution] 组合而成。
 * 新增打印机协议只需提供编码器与识别规则，无需再写新的 Usb*Driver 子类。
 */
class ProtocolDriver(
    val resolution: DriverResolution,
    private val encoder: PageEncoder,
    private val transportFactory: suspend (PrinterDevice) -> PrintTransport,
    private val context: Context,
) : PrinterDriver {

    override val supportedProtocols = listOf(resolution.protocol)

    private var transport: PrintTransport? = null

    override suspend fun connect(device: PrinterDevice) {
        transport?.close()
        transport = transportFactory(device)
    }

    override suspend fun print(document: PrintDocument, options: PrintOptions): PrintResult {
        val active = transport ?: return PrintResult(
            success = false,
            errorCode = PrintErrorCode.DEVICE_DISCONNECTED,
            message = "尚未连接打印机",
        )
        val start = System.currentTimeMillis()
        return try {
            val payload = document.rawBytes ?: encodeDocument(document, options)
            val copies = options.copies.coerceIn(1, 20)
            var total = 0L
            if (encoder.copiesInJob) {
                total += active.send(payload)
            } else {
                repeat(copies) { total += active.send(payload) }
            }
            PrintResult(
                success = true,
                bytesSent = total,
                elapsedMs = System.currentTimeMillis() - start,
            )
        } catch (e: IOException) {
            PrintResult(
                success = false,
                bytesSent = 0,
                elapsedMs = System.currentTimeMillis() - start,
                errorCode = classifyError(e),
                message = e.message ?: "USB 写入失败",
            )
        } catch (e: IllegalArgumentException) {
            PrintResult(
                success = false,
                errorCode = PrintErrorCode.DOCUMENT_PARSE_FAILED,
                message = e.message ?: "文档编码失败",
            )
        }
    }

    private suspend fun encodeDocument(document: PrintDocument, options: PrintOptions): ByteArray {
        val copies = options.copies.coerceIn(1, 20)
        val pages: List<RasterPage> = when (encoder.family) {
            DriverFamily.PDF_DIRECT -> {
                val pdf = readOriginalPdf(document)
                listOf(RasterPage.fromRaw(pdf))
            }
            else -> {
                val single = document.pages.map { page ->
                    val bitmap = page.bitmap
                        ?: throw IllegalArgumentException("没有可打印的页面")
                    RasterPage.fromBitmap(bitmap)
                }
                if (single.isEmpty()) throw IllegalArgumentException("没有可打印的页面")
                if (encoder.copiesInJob) buildList { repeat(copies) { addAll(single) } } else single
            }
        }
        val rasterOptions = RasterOptions(
            monochrome = options.grayscale,
            paperSize = options.paperSize,
            dither = resolution.profile?.dither ?: DitherKind.BAYER_8,
            profile = resolution.profile,
        )
        return encoder.encode(pages, rasterOptions)
    }

    /** 仅 PDF 直发协议按需读取原始文件，普通光栅协议不整包载入内存。 */
    private suspend fun readOriginalPdf(document: PrintDocument): ByteArray = withContext(Dispatchers.IO) {
        val uri = document.originalUri
            ?: throw IllegalArgumentException("这台打印机支持 PDF 直发，当前任务缺少原始 PDF 文件")
        val stream: InputStream = context.contentResolver.openInputStream(uri)
            ?: throw IOException("无法读取原始 PDF 文件")
        stream.use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            var total = 0L
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
                if (total > MAX_PDF_BYTES) {
                    throw IllegalArgumentException("PDF 超过 20MB，无法直发，请改用 PCL 或光栅打印机")
                }
                out.write(buffer, 0, read)
            }
            out.toByteArray()
        }
    }

    override suspend fun disconnect() {
        transport?.close()
        transport = null
    }

    private fun classifyError(e: IOException): PrintErrorCode = when {
        e.message.orEmpty().contains("权限") -> PrintErrorCode.USB_PERMISSION_DENIED
        e.message.orEmpty().contains("接口") -> PrintErrorCode.INTERFACE_BUSY
        e.message.orEmpty().contains("timeout", ignoreCase = true) ||
            e.message.orEmpty().contains("超时") -> PrintErrorCode.SEND_TIMEOUT
        e.message.orEmpty().contains("断开") ||
            e.message.orEmpty().contains("未找到设备") -> PrintErrorCode.DEVICE_DISCONNECTED
        else -> PrintErrorCode.UNKNOWN
    }

    companion object {
        private const val MAX_PDF_BYTES = 20L * 1024 * 1024
    }
}
