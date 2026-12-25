package com.zoro.mobileprinter.core.peer

import android.content.Context
import android.net.Uri
import android.util.Log
import com.zoro.mobileprinter.core.driver.DriverRegistry
import com.zoro.mobileprinter.core.model.ColorMode
import com.zoro.mobileprinter.core.model.ConnectionType
import com.zoro.mobileprinter.data.db.PrintJobEntity
import com.zoro.mobileprinter.data.repository.PrintJobRepository
import com.zoro.mobileprinter.service.PrintForegroundService
import com.zoro.mobileprinter.service.PrintQueueScheduler
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 手机互传的 TCP 服务（端口 18080..18089，与网页打印完全独立）。
 *
 * 收到另一台快印的 POST /offer 后，先把文件落到私有目录并弹出确认请求，
 * 通过 PeerTransferBus 等待用户决定；10 秒无操作自动接受并进入打印队列。
 */
@Singleton
class PeerTransferServer @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val identity: PeerIdentity,
    private val bus: PeerTransferBus,
    private val jobRepository: PrintJobRepository,
    private val driverRegistry: DriverRegistry,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var serverSocket: ServerSocket? = null

    val port: Int? get() = serverSocket?.takeUnless { it.isClosed }?.localPort

    fun start(): Int? {
        if (serverSocket != null && !serverSocket!!.isClosed) return port
        val socket = runCatching {
            var last: IOException? = null
            for (candidate in PORT_START..PORT_END) {
                try {
                    return@runCatching ServerSocket(candidate, 8, InetAddress.getByName("0.0.0.0"))
                } catch (e: IOException) {
                    last = e
                }
            }
            throw last ?: IOException("没有可用端口")
        }.onFailure { Log.e(TAG, "start failed", it) }.getOrNull() ?: return null

        serverSocket = socket
        bus.localPort = socket.localPort
        pruneOldIncoming()
        scope.launch { acceptLoop(socket) }
        Log.i(TAG, "peer server listening on ${socket.localPort}")
        return socket.localPort
    }

    fun stop() {
        serverSocket?.close()
        serverSocket = null
        bus.localPort = -1
    }

    private suspend fun acceptLoop(socket: ServerSocket) {
        while (serverSocket === socket && !socket.isClosed) {
            val client = try {
                socket.accept()
            } catch (e: SocketException) {
                break
            } catch (e: IOException) {
                Log.w(TAG, "accept failed", e)
                continue
            }
            scope.launch { handleClient(client) }
        }
    }

    private suspend fun handleClient(socket: Socket) {
        socket.use { client ->
            runCatching {
                client.soTimeout = 30_000
                val input = BufferedInputStream(client.getInputStream())
                val output = client.getOutputStream()
                val requestLine = PeerHttp.readLine(input, MAX_HEADER_BYTES) ?: return
                val parts = requestLine.split(' ')
                if (parts.size < 2) {
                    PeerHttp.writeJson(output, 400, "{\"ok\":false,\"error\":\"Bad Request\"}")
                    return
                }
                val method = parts[0].uppercase(Locale.ROOT)
                val path = parts[1].substringBefore('?')
                val headers = mutableMapOf<String, String>()
                while (true) {
                    val line = PeerHttp.readLine(input, MAX_HEADER_BYTES) ?: break
                    if (line.isEmpty()) break
                    val colon = line.indexOf(':')
                    if (colon > 0) {
                        headers[line.substring(0, colon).trim().lowercase(Locale.ROOT)] =
                            line.substring(colon + 1).trim()
                    }
                }
                when {
                    method == "GET" && path == "/status" -> {
                        val json = "{\"ok\":true,\"id\":\"${PeerHttp.jsonEscape(identity.deviceId)}\"," +
                            "\"name\":\"${PeerHttp.jsonEscape(identity.displayName)}\"," +
                            "\"port\":${bus.localPort}}"
                        PeerHttp.writeJson(output, 200, json)
                    }
                    method == "POST" && path == "/offer" -> handleOffer(input, output, headers)
                    else -> PeerHttp.writeJson(output, 404, "{\"ok\":false,\"error\":\"Not Found\"}")
                }
            }.onFailure { Log.w(TAG, "handle client failed", it) }
        }
    }

    private suspend fun handleOffer(
        input: BufferedInputStream,
        output: OutputStream,
        headers: Map<String, String>,
    ) {
        val boundary = PeerHttp.parseBoundary(headers["content-type"].orEmpty())
        if (boundary == null) {
            PeerHttp.writeJson(output, 400, "{\"ok\":false,\"error\":\"无效的互传请求\"}")
            return
        }
        val length = headers["content-length"]?.toLongOrNull() ?: -1L
        if (length <= 0L) {
            PeerHttp.writeJson(output, 411, "{\"ok\":false,\"error\":\"缺少文件大小\"}")
            return
        }
        if (length > MAX_BODY_BYTES) {
            PeerHttp.writeJson(output, 413, "{\"ok\":false,\"error\":\"文件超过 30MB\"}")
            return
        }
        val expected = length.toInt()
        val body = ByteArray(expected)
        var offset = 0
        while (offset < expected) {
            val read = input.read(body, offset, expected - offset)
            if (read < 0) break
            offset += read
        }
        if (offset < expected) {
            PeerHttp.writeJson(output, 400, "{\"ok\":false,\"error\":\"传输不完整\"}")
            return
        }

        val parts = PeerHttp.parseMultipart(body, boundary)
        val filePart = parts.firstOrNull { it.fileName != null }
        if (filePart == null || filePart.data.isEmpty()) {
            PeerHttp.writeJson(output, 400, "{\"ok\":false,\"error\":\"没有收到文件\"}")
            return
        }
        val fileName = PeerHttp.sanitizeFileName(filePart.fileName!!)
        val type = PeerHttp.detectDocumentType(fileName, filePart.contentType)
        if (type == null) {
            PeerHttp.writeJson(output, 415, "{\"ok\":false,\"error\":\"只支持 JPG / PNG / WEBP / PDF / TXT\"}")
            return
        }
        val fromName = parts.firstOrNull { it.name == "fromName" }?.text()?.trim()
            ?.take(60) ?: "另一台快印手机"
        val color = parts.firstOrNull { it.name == "color" }?.text()?.trim() == "color"
        val copies = parts.firstOrNull { it.name == "copies" }?.text()?.trim()?.toIntOrNull()
            ?.coerceIn(1, 20) ?: 1

        val dir = File(context.filesDir, "peer_incoming").apply { mkdirs() }
        val saved = File(dir, "peer_${System.currentTimeMillis()}_${(0..99999).random()}_$fileName")
        saved.writeBytes(filePart.data)

        val request = PeerIncomingRequest(
            id = System.currentTimeMillis(),
            fromName = fromName,
            fileName = fileName,
            fileSize = filePart.data.size.toLong(),
            color = color,
            copies = copies,
            savedFile = saved,
        )
        Log.i(TAG, "offer received: from=$fromName file=$fileName bytes=${filePart.data.size}")
        val decision = bus.awaitDecision(request)
        if (decision == PeerDecision.REJECT) {
            saved.delete()
            Log.i(TAG, "offer rejected: file=$fileName")
            PeerHttp.writeJson(output, 200, "{\"ok\":true,\"decision\":\"rejected\"}")
            return
        }

        val job = PrintJobEntity(
            fileName = fileName,
            fileUri = Uri.fromFile(saved).toString(),
            fileType = type.name,
            connectionType = ConnectionType.USB_OTG.name,
            protocol = driverRegistry.protocolForCurrentDevice().name,
            copies = copies,
            colorMode = if (color) ColorMode.COLOR.name else ColorMode.MONOCHROME.name,
            grayscale = !color,
        )
        val jobId = runCatching { jobRepository.insert(job) }
            .onFailure {
                saved.delete()
                Log.e(TAG, "insert job failed", it)
                PeerHttp.writeJson(output, 500, "{\"ok\":false,\"error\":\"任务保存失败\"}")
                return
            }.getOrThrow()
        runCatching {
            PrintForegroundService.start(context)
        }.onFailure {
            Log.w(TAG, "start print service deferred", it)
            PrintQueueScheduler.scheduleRetry(context)
        }
        Log.i(TAG, "offer accepted (auto or manual): job=$jobId file=$fileName")
        PeerHttp.writeJson(output, 200, "{\"ok\":true,\"decision\":\"accepted\",\"jobId\":$jobId}")
    }

    private fun pruneOldIncoming() {
        val dir = File(context.filesDir, "peer_incoming")
        val cutoff = System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000
        dir.listFiles()?.forEach { file ->
            if (file.lastModified() < cutoff) runCatching { file.delete() }
        }
    }

    companion object {
        private const val TAG = "PeerTransferServer"
        private const val PORT_START = 18080
        private const val PORT_END = 18089
        private const val MAX_HEADER_BYTES = 16 * 1024
        private const val MAX_BODY_BYTES = 31L * 1024 * 1024
    }
}
