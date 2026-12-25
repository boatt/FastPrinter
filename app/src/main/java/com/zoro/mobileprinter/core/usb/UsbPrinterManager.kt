package com.zoro.mobileprinter.core.usb

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.os.Build
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import com.zoro.mobileprinter.core.model.LogEntry
import com.zoro.mobileprinter.core.model.UsbConnectionInfo
import com.zoro.mobileprinter.core.model.UsbDeviceInfo
import com.zoro.mobileprinter.core.model.UsbEndpointInfo
import com.zoro.mobileprinter.core.model.UsbInterfaceInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext

/**
 * Android USB Host 核心层。
 *
 * 职责：设备枚举、权限申请、接口/端点选择、分包 Bulk 写入、状态读取与通信日志。
 * 所有阻塞式 bulkTransfer 都在 Dispatchers.IO 上执行，串行化由 [ioMutex] 保证。
 * 注意：Android 13+ 的 USB 授权是「本次连接会话级」的，不会永久保存；
 * 前台服务持有 UsbDeviceConnection 期间才保持稳定连接。
 */
@Singleton
class UsbPrinterManager @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    companion object {
        private const val TAG = "UsbPrinterManager"
        private const val ACTION_USB_PERMISSION = "com.zoro.mobileprinter.USB_PERMISSION"
        private const val BULK_TIMEOUT_MS = 10_000
        private const val STATUS_TIMEOUT_MS = 1_500
        private const val MAX_LOG_ENTRIES = 500
    }

    private val usbManager = context.getSystemService(Context.USB_SERVICE) as UsbManager
    private val permissionIntent = PendingIntent.getBroadcast(
        context,
        0,
        Intent(ACTION_USB_PERMISSION).setPackage(context.packageName),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
    private val ioMutex = Mutex()
    private val timeFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault())

    private val _devices = MutableStateFlow<List<UsbDeviceInfo>>(emptyList())
    val devices: StateFlow<List<UsbDeviceInfo>> = _devices.asStateFlow()

    private val _connection = MutableStateFlow<UsbConnectionInfo?>(null)
    val connection: StateFlow<UsbConnectionInfo?> = _connection.asStateFlow()

    private val _logs = MutableStateFlow<List<LogEntry>>(emptyList())
    val logs: StateFlow<List<LogEntry>> = _logs.asStateFlow()

    private val _permissionResult = MutableSharedFlow<Pair<String, Boolean>>(
        extraBufferCapacity = 4,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val permissionResult: SharedFlow<Pair<String, Boolean>> = _permissionResult.asSharedFlow()

    private var activeDevice: UsbDevice? = null
    private var activeConnection: UsbDeviceConnection? = null
    private var activeInterface: UsbInterface? = null
    private var outEndpoint: UsbEndpoint? = null
    private var inEndpoint: UsbEndpoint? = null

    init {
        val filter = IntentFilter().apply {
            addAction(ACTION_USB_PERMISSION)
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                when (intent.action) {
                    ACTION_USB_PERMISSION -> {
                        val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                        val device = extractDevice(intent)
                        val name = device?.deviceName.orEmpty()
                        log("PERM", "$name granted=$granted")
                        _permissionResult.tryEmit(name to granted)
                        refreshDevices()
                    }
                    UsbManager.ACTION_USB_DEVICE_ATTACHED -> {
                        log("ATTACH", "插入 ${deviceSummary(extractDevice(intent))}")
                        refreshDevices()
                    }
                    UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                        val detached = extractDevice(intent)
                        log("DETACH", "拔出 ${deviceSummary(detached)}")
                        if (detached?.deviceName == activeDevice?.deviceName) {
                            closeInternal()
                        }
                        refreshDevices()
                    }
                }
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            context.registerReceiver(receiver, filter)
        }
        refreshDevices()
    }

    fun refreshDevices(): List<UsbDeviceInfo> {
        val list = usbManager.deviceList.values.map { device ->
            UsbDeviceInfo(
                name = device.deviceName,
                vendorId = device.vendorId,
                productId = device.productId,
                manufacturer = deviceText(device, 1),
                product = deviceText(device, 2),
                serial = deviceText(device, 3),
                hasPermission = usbManager.hasPermission(device),
                interfaces = interfaceList(device),
            )
        }
        _devices.value = list
        return list
    }

    fun hasPermission(deviceName: String): Boolean {
        val device = usbManager.deviceList.values.firstOrNull { it.deviceName == deviceName }
        return device != null && usbManager.hasPermission(device)
    }

    /** 发起 USB 权限申请，结果通过 [permissionResult] 返回。 */
    fun requestPermission(deviceName: String) {
        val device = usbManager.deviceList.values.firstOrNull { it.deviceName == deviceName }
            ?: throw IOException("未找到 USB 设备: $deviceName")
        if (usbManager.hasPermission(device)) {
            log("PERM", "$deviceName 已有访问权限")
            _permissionResult.tryEmit(deviceName to true)
            return
        }
        log("PERM", "向系统申请 $deviceName 的 USB 访问权限")
        usbManager.requestPermission(device, permissionIntent)
    }

    /** 打开设备并占用含 Bulk OUT 端点的接口。 */
    suspend fun openDevice(deviceName: String, interfaceIndex: Int? = null): UsbConnectionInfo =
        ioMutex.withLock {
            withContext(Dispatchers.IO) {
                val device = usbManager.deviceList.values.firstOrNull { it.deviceName == deviceName }
                    ?: throw IOException("未找到设备: $deviceName")
                if (!usbManager.hasPermission(device)) {
                    throw IOException("尚未获得 USB 权限，请先点击「申请权限」")
                }
                closeInternal()
                val conn = usbManager.openDevice(device)
                    ?: throw IOException("openDevice 返回 null，可能未授权或设备被占用")
                val iface = selectInterface(device, interfaceIndex)
                    ?: throw IOException("未找到含 Bulk OUT 端点的接口")
                if (!conn.claimInterface(iface, true)) {
                    conn.close()
                    throw IOException("claimInterface 失败，接口可能被其他应用占用")
                }
                val interfaces = (0 until iface.endpointCount).map { iface.getEndpoint(it) }
                val out = interfaces.firstOrNull {
                    it.type == UsbConstants.USB_ENDPOINT_XFER_BULK &&
                        it.direction == UsbConstants.USB_DIR_OUT
                }
                val input = interfaces.firstOrNull {
                    it.type == UsbConstants.USB_ENDPOINT_XFER_BULK &&
                        it.direction == UsbConstants.USB_DIR_IN
                }
                if (out == null) {
                    conn.releaseInterface(iface)
                    conn.close()
                    throw IOException("接口 #${iface.id} 中没有 Bulk OUT 端点")
                }
                activeDevice = device
                activeConnection = conn
                activeInterface = iface
                outEndpoint = out
                inEndpoint = input
                val actualIndex = (0 until device.interfaceCount)
                    .firstOrNull { device.getInterface(it) == iface } ?: 0
                val info = UsbConnectionInfo(
                    deviceName = device.deviceName,
                    interfaceIndex = actualIndex,
                    interfaceId = iface.id,
                    interfaceClass = iface.interfaceClass,
                    outEndpoint = out.toInfo(),
                    inEndpoint = input?.toInfo(),
                    interfaces = interfaceList(device),
                )
                _connection.value = info
                log(
                    "OPEN",
                    "${device.deviceName} ${deviceSummary(device)} iface=#${iface.id}" +
                        "(class=${iface.interfaceClass}) OUT=${out.address}(max=${out.maxPacketSize}) " +
                        "IN=${input?.address ?: "none"}",
                )
                info
            }
        }

    /** 分包写入打印数据；分包大小按端点 maxPacketSize 整数倍对齐，避免短包/STALL。 */
    suspend fun send(data: ByteArray): Long = ioMutex.withLock {
        withContext(Dispatchers.IO) {
            val conn = activeConnection ?: throw IOException("尚未打开 USB 连接")
            val ep = outEndpoint ?: throw IOException("没有可用的 Bulk OUT 端点")
            val packet = ep.maxPacketSize.coerceAtLeast(64)
            val chunkSize = (4096 / packet).coerceAtLeast(1) * packet
            val start = System.currentTimeMillis()
            var offset = 0
            var chunks = 0
            while (offset < data.size) {
                if (!coroutineContext.isActive) throw InterruptedException("发送已取消")
                val size = minOf(chunkSize, data.size - offset)
                val chunk = data.copyOfRange(offset, offset + size)
                var written = conn.bulkTransfer(ep, chunk, size, BULK_TIMEOUT_MS)
                if (written <= 0) {
                    // 打印机端点偶发 STALL 时先发 CLEAR_FEATURE(ENDPOINT_HALT) 再重试一次
                    try {
                        conn.controlTransfer(
                            UsbConstants.USB_DIR_OUT or UsbConstants.USB_TYPE_STANDARD or 0x02,
                            0x01, // CLEAR_FEATURE
                            0x00, // ENDPOINT_HALT
                            ep.address,
                            null, 0, 1000,
                        )
                    } catch (_: Exception) {}
                    written = conn.bulkTransfer(ep, chunk, size, BULK_TIMEOUT_MS)
                }
                if (written <= 0) {
                    throw IOException("USB 写入失败 (bulkTransfer=$written)，已写入 $offset/${data.size} 字节")
                }
                offset += written
                chunks++
            }
            val elapsed = System.currentTimeMillis() - start
            log(
                "SEND",
                "写入 ${data.size} 字节，分包=$chunkSize，包数=$chunks，耗时=${elapsed}ms，HEX=${toHex(data, 48)}",
            )
            data.size.toLong()
        }
    }

    /** 从 Bulk IN 端点读取打印机状态（不同厂商格式不同，先以 HEX 形式记录）。 */
    suspend fun readStatus(): ByteArray = ioMutex.withLock {
        withContext(Dispatchers.IO) {
            val conn = activeConnection ?: throw IOException("尚未打开 USB 连接")
            val ep = inEndpoint ?: throw IOException("当前接口没有 Bulk IN 端点，无法读取状态")
            val buffer = ByteArray(64)
            val read = conn.bulkTransfer(ep, buffer, buffer.size, STATUS_TIMEOUT_MS)
            if (read < 0) throw IOException("读取状态超时或无数据 (bulkTransfer=$read)")
            val result = buffer.copyOfRange(0, read)
            log("READ", "读取状态 ${read} 字节: ${toHex(result, 128)}")
            result
        }
    }

    suspend fun close(): Unit = ioMutex.withLock {
        withContext(Dispatchers.IO) {
            closeInternal()
            log("CLOSE", "已释放 USB 连接")
        }
    }

    fun isConnected(): Boolean = activeConnection != null

    fun clearLog() {
        _logs.value = emptyList()
    }

    private fun closeInternal() {
        try { activeConnection?.releaseInterface(activeInterface) } catch (_: Exception) {}
        try { activeConnection?.close() } catch (_: Exception) {}
        activeConnection = null
        activeInterface = null
        activeDevice = null
        outEndpoint = null
        inEndpoint = null
        _connection.value = null
    }

    private fun selectInterface(device: UsbDevice, index: Int?): UsbInterface? {
        if (index != null && index in 0 until device.interfaceCount) {
            val chosen = device.getInterface(index)
            if (hasBulkOut(chosen)) return chosen
        }
        val all = (0 until device.interfaceCount).map { device.getInterface(it) }
        return all.firstOrNull { it.interfaceClass == UsbConstants.USB_CLASS_PRINTER && hasBulkOut(it) }
            ?: all.firstOrNull { it.interfaceClass == 0xFF && hasBulkOut(it) }
            ?: all.firstOrNull { hasBulkOut(it) }
    }

    private fun hasBulkOut(iface: UsbInterface): Boolean =
        (0 until iface.endpointCount).any { i ->
            val ep = iface.getEndpoint(i)
            ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK &&
                ep.direction == UsbConstants.USB_DIR_OUT
        }

    private fun interfaceList(device: UsbDevice): List<UsbInterfaceInfo> =
        (0 until device.interfaceCount).map { index ->
            val iface = device.getInterface(index)
            UsbInterfaceInfo(
                index = index,
                id = iface.id,
                usbClass = iface.interfaceClass,
                subClass = iface.interfaceSubclass,
                protocol = iface.interfaceProtocol,
                endpoints = (0 until iface.endpointCount).map { iface.getEndpoint(it).toInfo() },
            )
        }

    private fun UsbEndpoint.toInfo() = UsbEndpointInfo(
        number = endpointNumber,
        address = "0x%02X".format(address),
        direction = if (direction == UsbConstants.USB_DIR_IN) "IN" else "OUT",
        type = when (type) {
            UsbConstants.USB_ENDPOINT_XFER_BULK -> "BULK"
            UsbConstants.USB_ENDPOINT_XFER_INT -> "INTERRUPT"
            UsbConstants.USB_ENDPOINT_XFER_ISOC -> "ISOCHRONOUS"
            else -> "CONTROL"
        },
        maxPacketSize = maxPacketSize,
    )

    /**
     * Android 12+ 的 getSerialNumber()/getManufacturerName()/getProductName()
     * 会通过 UsbSerialReader 校验 USB 权限，未授权时直接抛 SecurityException。
     * 枚举阶段必须先捕获，等用户授权后刷新才能显示完整名称。
     */
    private fun deviceText(device: UsbDevice, kind: Int): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return ""
        if (!usbManager.hasPermission(device)) return ""
        return try {
            when (kind) {
                1 -> device.manufacturerName ?: ""
                2 -> device.productName ?: ""
                else -> device.serialNumber ?: ""
            }
        } catch (_: SecurityException) {
            ""
        }
    }

    private fun extractDevice(intent: Intent): UsbDevice? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
        }

    private fun deviceSummary(device: UsbDevice?): String =
        if (device == null) "unknown" else "VID=0x%04X PID=0x%04X".format(device.vendorId, device.productId)

    private fun log(tag: String, msg: String) {
        val line = "[${timeFormat.format(Date())}] $tag $msg"
        val entry = LogEntry(timeFormat.format(Date()), tag, msg)
        _logs.value = (_logs.value + entry).takeLast(MAX_LOG_ENTRIES)
        Log.i(TAG, line)
    }

    private fun toHex(data: ByteArray, maxBytes: Int): String {
        val len = minOf(data.size, maxBytes)
        val sb = StringBuilder(len * 3)
        for (i in 0 until len) {
            if (i > 0) sb.append(' ')
            sb.append("%02X".format(data[i].toInt() and 0xFF))
        }
        if (data.size > len) sb.append(" ...")
        return sb.toString()
    }
}
