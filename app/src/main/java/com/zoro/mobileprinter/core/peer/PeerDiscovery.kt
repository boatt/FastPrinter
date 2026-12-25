package com.zoro.mobileprinter.core.peer

import android.util.Log
import com.zoro.mobileprinter.core.usb.UsbPrinterManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 局域网设备发现：UDP 广播 19876 端口。
 *
 * 每台快印每 3 秒广播一次自身信息（设备名、传输端口、是否连着打印机），
 * 收到 DISCOVER 时立即回应；不依赖 mDNS / 路由器特殊设置，同 Wi-Fi 即可发现。
 */
@Singleton
class PeerDiscovery @Inject constructor(
    private val identity: PeerIdentity,
    private val bus: PeerTransferBus,
    private val usbManager: UsbPrinterManager,
) {
    @Volatile
    private var running = false
    private var listenSocket: DatagramSocket? = null
    private var sendSocket: DatagramSocket? = null
    private var scope: CoroutineScope? = null
    private val devices = mutableMapOf<String, PeerDevice>()

    fun start() {
        if (running) return
        val listener = runCatching {
            DatagramSocket(null).apply {
                reuseAddress = true
                broadcast = true
                bind(InetSocketAddress(PORT))
                soTimeout = 1000
            }
        }.onFailure { Log.e(TAG, "bind discovery port failed", it) }.getOrNull() ?: return
        val sender = runCatching {
            DatagramSocket().apply {
                reuseAddress = true
                broadcast = true
            }
        }.onFailure {
            listener.close()
            Log.e(TAG, "create discovery sender failed", it)
        }.getOrNull() ?: return

        listenSocket = listener
        sendSocket = sender
        running = true
        val jobScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope = jobScope
        jobScope.launch { listenLoop(listener) }
        jobScope.launch { announceLoop(sender) }
        Log.i(TAG, "discovery started on port $PORT, name=${identity.displayName}")
    }

    fun stop() {
        running = false
        scope?.cancel()
        scope = null
        runCatching { listenSocket?.close() }
        runCatching { sendSocket?.close() }
        listenSocket = null
        sendSocket = null
        synchronized(devices) { devices.clear() }
        bus.updateDevices(emptyList())
    }

    /** 用户手动点「刷新」时立即广播一次发现请求。 */
    fun refresh() {
        if (!running) return
        sendPacket("DISCOVER|${identity.deviceId}")
    }

    private fun announceLoop(sender: DatagramSocket) {
        while (running && sender.isBound && !sender.isClosed) {
            sendAnnounce(sender)
            pruneExpired()
            Thread.sleep(ANNOUNCE_INTERVAL_MS)
        }
    }

    private fun listenLoop(socket: DatagramSocket) {
        val buffer = ByteArray(4096)
        while (running && !socket.isClosed) {
            val packet = DatagramPacket(buffer, buffer.size)
            val fromHost = try {
                socket.receive(packet)
                packet.address.hostAddress
            } catch (e: java.net.SocketTimeoutException) {
                continue
            } catch (e: Exception) {
                if (!running) break
                Log.w(TAG, "discovery receive failed", e)
                continue
            } ?: continue
            val message = String(packet.data, 0, packet.length, StandardCharsets.UTF_8)
            handleMessage(message, fromHost, socket)
        }
    }

    private fun handleMessage(message: String, fromHost: String, socket: DatagramSocket) {
        val fields = message.split('|')
        if (fields.isEmpty()) return
        when (fields[0]) {
            "DISCOVER" -> sendAnnounce(socket)
            "ANNOUNCE" -> {
                if (fields.size < 5) return
                val id = fields[1]
                if (id == identity.deviceId) return
                val name = runCatching { URLDecoder.decode(fields[2], "UTF-8") }.getOrDefault(fields[2])
                val port = fields[3].toIntOrNull() ?: return
                val hasPrinter = fields[4] == "1"
                val device = PeerDevice(
                    id = id,
                    name = name,
                    host = fromHost,
                    port = port,
                    hasPrinter = hasPrinter,
                    lastSeenMs = System.currentTimeMillis(),
                )
                synchronized(devices) { devices[id] = device }
                bus.updateDevices(devices.values.toList())
            }
        }
    }

    private fun sendAnnounce(socket: DatagramSocket) {
        val port = bus.localPort
        if (port <= 0) return
        val encodedName = URLEncoder.encode(identity.displayName, "UTF-8")
        val flag = if (localHasPrinter()) "1" else "0"
        sendPacket("ANNOUNCE|${identity.deviceId}|$encodedName|$port|$flag", socket)
    }

    private fun sendPacket(text: String, socket: DatagramSocket? = sendSocket) {
        val target = socket ?: return
        val bytes = text.toByteArray(StandardCharsets.UTF_8)
        runCatching {
            target.send(DatagramPacket(bytes, bytes.size, InetAddress.getByName(BROADCAST), PORT))
        }.onFailure { Log.w(TAG, "broadcast failed: ${it.message}") }
    }

    private fun pruneExpired() {
        val cutoff = System.currentTimeMillis() - EXPIRE_MS
        val changed = synchronized(devices) {
            val before = devices.size
            devices.entries.removeIf { it.value.lastSeenMs < cutoff }
            before != devices.size
        }
        if (changed) bus.updateDevices(devices.values.toList())
    }

    /** 本机是否连着 USB 打印机（广播给对方用于标注）。 */
    private fun localHasPrinter(): Boolean =
        usbManager.devices.value.any { it.hasPermission } || usbManager.connection.value != null

    companion object {
        private const val TAG = "PeerDiscovery"
        const val PORT = 19876
        private const val BROADCAST = "255.255.255.255"
        private const val ANNOUNCE_INTERVAL_MS = 3_000L
        private const val EXPIRE_MS = 9_000L
    }
}
