package com.zoro.mobileprinter.core.peer

import com.zoro.mobileprinter.core.settings.PrintSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.charset.StandardCharsets
import javax.inject.Inject
import javax.inject.Singleton

/** 向局域网内另一台快印手机发送文件并等待对方的接受/拒绝结果。 */
@Singleton
class PeerTransferClient @Inject constructor(
    private val identity: PeerIdentity,
    private val settings: PrintSettings,
) {
    data class SendResult(val decision: PeerDecision, val message: String)

    suspend fun send(
        device: PeerDevice,
        file: File,
        fileName: String,
        mime: String,
    ): Result<SendResult> = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = file.readBytes()
            if (bytes.isEmpty()) error("文件内容为空")
            val multipart = PeerHttp.buildMultipart(
                fields = mapOf(
                    "fromName" to identity.displayName,
                    "color" to if (settings.monochrome) "mono" else "color",
                    "copies" to settings.copies.toString(),
                ),
                fileField = "file",
                fileName = PeerHttp.sanitizeFileName(fileName),
                fileBytes = bytes,
                fileContentType = mime.ifBlank { "application/octet-stream" },
            )
            Socket().use { socket ->
                socket.connect(InetSocketAddress(device.host, device.port), CONNECT_TIMEOUT_MS)
                socket.soTimeout = READ_TIMEOUT_MS
                val output = socket.getOutputStream()
                val request = "POST /offer HTTP/1.1\r\n" +
                    "Host: ${device.host}:${device.port}\r\n" +
                    "Content-Type: ${multipart.contentType}\r\n" +
                    "Content-Length: ${multipart.bytes.size}\r\n" +
                    "Connection: close\r\n\r\n"
                output.write(request.toByteArray(StandardCharsets.ISO_8859_1))
                output.write(multipart.bytes)
                output.flush()

                val input = BufferedInputStream(socket.getInputStream())
                val statusLine = PeerHttp.readLine(input, 8192) ?: error("对方没有响应")
                val statusCode = statusLine.split(' ').getOrNull(1)?.toIntOrNull() ?: 0
                var contentLength = -1
                while (true) {
                    val line = PeerHttp.readLine(input, 8192) ?: break
                    if (line.isEmpty()) break
                    val colon = line.indexOf(':')
                    if (colon > 0 && line.substring(0, colon).equals("content-length", true)) {
                        contentLength = line.substring(colon + 1).trim().toIntOrNull() ?: -1
                    }
                }
                val bodyBytes = if (contentLength > 0) {
                    val buffer = ByteArray(contentLength)
                    var read = 0
                    while (read < contentLength) {
                        val n = input.read(buffer, read, contentLength - read)
                        if (n < 0) break
                        read += n
                    }
                    buffer.copyOf(read)
                } else {
                    input.readBytes()
                }
                val body = String(bodyBytes, StandardCharsets.UTF_8)
                if (statusCode != 200) {
                    val err = regexFind(body, "error")
                    error(err ?: "发送失败（$statusCode）")
                }
                when (regexFind(body, "decision")) {
                    "rejected" -> SendResult(PeerDecision.REJECT, "对方已拒绝接收")
                    "accepted" -> SendResult(PeerDecision.ACCEPT, "对方已接受，正在打印")
                    else -> error("对方的响应格式不正确")
                }
            }
        }
    }

    private fun regexFind(json: String, key: String): String? =
        Regex("\"$key\"\\s*:\\s*\"([^\"]*)\"").find(json)?.groupValues?.get(1)

    companion object {
        private const val CONNECT_TIMEOUT_MS = 5_000
        private const val READ_TIMEOUT_MS = 25_000
    }
}
