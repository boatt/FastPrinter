package com.zoro.mobileprinter.core.peer

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** 局域网内被发现的另一台快印手机。 */
data class PeerDevice(
    val id: String,
    val name: String,
    val host: String,
    val port: Int,
    val hasPrinter: Boolean,
    val lastSeenMs: Long = System.currentTimeMillis(),
) {
    val address: String get() = "http://$host:$port"
}

enum class PeerDecision { ACCEPT, REJECT }

/** 收到对方发来的待确认文件（10 秒无操作自动接受并打印）。 */
data class PeerIncomingRequest(
    val id: Long,
    val fromName: String,
    val fileName: String,
    val fileSize: Long,
    val color: Boolean,
    val copies: Int,
    val savedFile: File,
    val createdAtMs: Long = System.currentTimeMillis(),
    val autoAcceptMs: Long = PEER_AUTO_ACCEPT_MS,
) {
    val expiresAtMs: Long get() = createdAtMs + autoAcceptMs
    val remainingSeconds: Int get() = ((expiresAtMs - System.currentTimeMillis() + 999) / 1000).coerceAtLeast(0).toInt()
}

/**
 * 手机互传的进程内状态总线：
 * - 设备发现列表（UDP 广播更新）
 * - 待用户确认的接收请求（HTTP /offer 挂起等待，最多 10 秒）
 * - 本机传输服务端口
 *
 * 接受 / 拒绝 / 点弹窗外 / 超时都走同一条 decide 路径，保证只决定一次。
 */
@Singleton
class PeerTransferBus @Inject constructor() {

    private val lock = Any()
    private var pending: Pending? = null
    private data class Pending(val id: Long, val deferred: CompletableDeferred<PeerDecision>)

    private val _devices = MutableStateFlow<List<PeerDevice>>(emptyList())
    val devices: StateFlow<List<PeerDevice>> = _devices.asStateFlow()

    private val _incoming = MutableStateFlow<PeerIncomingRequest?>(null)
    val incoming: StateFlow<PeerIncomingRequest?> = _incoming.asStateFlow()

    private val _sendingTo = MutableStateFlow<String?>(null)
    val sendingTo: StateFlow<String?> = _sendingTo.asStateFlow()

    @Volatile
    var localPort: Int = -1

    fun updateDevices(devices: List<PeerDevice>) {
        _devices.value = devices.sortedByDescending { it.hasPrinter }
    }

    fun setSendingTo(name: String?) {
        _sendingTo.value = name
    }

    /** 挂起等待用户决定；10 秒无操作自动 ACCEPT。busy 时立即返回 REJECT。 */
    suspend fun awaitDecision(request: PeerIncomingRequest): PeerDecision {
        val deferred = CompletableDeferred<PeerDecision>()
        val accepted = synchronized(lock) {
            if (pending != null) false else {
                pending = Pending(request.id, deferred)
                _incoming.value = request
                true
            }
        }
        if (!accepted) return PeerDecision.REJECT
        return try {
            withTimeoutOrNull(request.autoAcceptMs) { deferred.await() } ?: PeerDecision.ACCEPT
        } finally {
            synchronized(lock) {
                if (pending?.id == request.id) {
                    pending = null
                    _incoming.value = null
                }
            }
        }
    }

    /** 用户点「接受 / 拒绝」，或点击弹窗外（等同拒绝）。 */
    fun decide(decision: PeerDecision) {
        val current = synchronized(lock) {
            val p = pending ?: return
            pending = null
            _incoming.value = null
            p
        }
        current.deferred.complete(decision)
    }

}

const val PEER_AUTO_ACCEPT_MS = 10_000L
