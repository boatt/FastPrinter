package com.zoro.mobileprinter.service

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.zoro.mobileprinter.MainActivity
import com.zoro.mobileprinter.MobilePrinterApp
import com.zoro.mobileprinter.R
import com.zoro.mobileprinter.core.driver.DriverRegistry
import com.zoro.mobileprinter.core.driver.TestPageFactory
import com.zoro.mobileprinter.core.keepalive.KeepAliveManager
import com.zoro.mobileprinter.core.model.ConnectionType
import com.zoro.mobileprinter.core.model.DocumentType
import com.zoro.mobileprinter.core.model.PrintDocument
import com.zoro.mobileprinter.core.model.PrintErrorCode
import com.zoro.mobileprinter.core.model.PrintJobStatus
import com.zoro.mobileprinter.core.model.PrintOptions
import com.zoro.mobileprinter.core.model.PrinterDevice
import com.zoro.mobileprinter.core.model.PrinterProtocol
import com.zoro.mobileprinter.core.preview.PrintPreviewGate
import com.zoro.mobileprinter.core.render.AndroidDocumentRenderer
import com.zoro.mobileprinter.core.usb.UsbPrinterManager
import com.zoro.mobileprinter.data.db.PrintJobEntity
import com.zoro.mobileprinter.data.repository.PrintJobRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import javax.inject.Inject

/**
 * 持有 USB 连接的后台打印服务。
 *
 * WorkManager 只负责持久化调度与重试，不持有 USB 连接；
 * 实际连接与串行任务执行由本前台服务完成（foregroundServiceType = specialUse）。
 */
@AndroidEntryPoint
class PrintForegroundService : Service() {

    @Inject lateinit var jobRepository: PrintJobRepository
    @Inject lateinit var usbManager: UsbPrinterManager
    @Inject lateinit var driverRegistry: DriverRegistry
    @Inject lateinit var renderer: AndroidDocumentRenderer
    @Inject lateinit var previewGate: PrintPreviewGate
    @Inject lateinit var queueState: PrintQueueState
    @Inject lateinit var keepAlive: KeepAliveManager

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val drainMutex = Mutex()
    private var activeJobId: Long? = null
    private var cancelRequested = false
    private val keepAliveHandler = Handler(Looper.getMainLooper())
    private val lockRefreshRunnable = object : Runnable {
        override fun run() {
            keepAlive.refreshWakeLock(KeepAliveManager.OWNER_PRINT)
            keepAliveHandler.postDelayed(this, PRINT_LOCK_REFRESH_MS)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> {
                cancelRequested = true
                previewGate.cancel()
                updateNotification("正在取消当前任务…")
            }
            ACTION_CANCEL_ALL -> {
                cancelRequested = true
                previewGate.cancel()
                updateNotification("正在取消所有待打印任务…")
                scope.launch {
                    jobRepository.cancelAllActive()
                    if (jobRepository.getPending().isEmpty()) stopSelf()
                }
            }
            ACTION_STOP -> {
                cancelRequested = true
                previewGate.abort()
                stopSelf()
            }
            else -> {
                // 新任务启动必须复位取消标记，否则残留标记会让新任务卡在 PENDING
                cancelRequested = false
                if (!hasSpecialUseForegroundPermission()) {
                    Log.w(TAG, "缺少 FOREGROUND_SERVICE_SPECIAL_USE 权限，无法启动前台服务")
                    stopSelf()
                    return START_NOT_STICKY
                }
                // 前台化失败时只退出服务，绝不连累 App 进程崩溃
                val foregroundOk = runCatching { startAsForeground() }
                    .onFailure { Log.e(TAG, "startForeground failed", it) }
                    .isSuccess
                if (!foregroundOk) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                // 锁屏打印期间保持 CPU 唤醒，避免 USB Bulk 传输中途被系统冻结
                keepAlive.acquireWakeLock(KeepAliveManager.OWNER_PRINT)
                keepAliveHandler.removeCallbacks(lockRefreshRunnable)
                keepAliveHandler.postDelayed(lockRefreshRunnable, PRINT_LOCK_REFRESH_MS)
                scope.launch { drainQueue() }
            }
        }
        return START_STICKY
    }

    private fun hasSpecialUseForegroundPermission(): Boolean {
        if (Build.VERSION.SDK_INT < 34) return true
        return ContextCompat.checkSelfPermission(
            this,
            "android.permission.FOREGROUND_SERVICE_SPECIAL_USE",
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun startAsForeground() {
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            buildNotification("打印服务就绪"),
            if (Build.VERSION.SDK_INT >= 34) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else 0,
        )
        queueState.update(ServiceState(running = true, message = "打印服务就绪"))
    }

    private fun buildNotification(text: String): Notification {
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val cancelIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, PrintForegroundService::class.java).setAction(ACTION_CANCEL),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, MobilePrinterApp.CHANNEL_PRINT)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(contentIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "取消任务", cancelIntent)
            .build()
    }

    private fun updateNotification(text: String) {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(text))
        queueState.update(ServiceState(running = true, activeJobId = activeJobId, message = text))
    }

    private suspend fun drainQueue() = drainMutex.withLock {
        try {
            while (!cancelRequested) {
                val job = jobRepository.getPending().firstOrNull() ?: break
                cancelRequested = false
                activeJobId = job.id
                // 打印前先看预览；10 秒无操作或用户点「立即打印」后才会进入实际出纸流程
                if (previewGate.awaitApproval(job)) {
                    executeJob(job)
                }
                activeJobId = null
            }
        } finally {
            cancelRequested = false
            activeJobId = null
            keepAliveHandler.removeCallbacks(lockRefreshRunnable)
            queueState.update(ServiceState(running = false, message = "打印服务已空闲"))
            stopSelf()
        }
    }

    private suspend fun executeJob(job: PrintJobEntity) {
        var driver: com.zoro.mobileprinter.core.driver.PrinterDriver? = null
        try {
            jobRepository.updateState(job.id, PrintJobStatus.CONNECTING, 5)
            updateNotification("正在连接打印机…")

            val protocol = runCatching { PrinterProtocol.valueOf(job.protocol) }
                .getOrDefault(PrinterProtocol.UNKNOWN)
            val printer = resolvePrinter(protocol)
            driver = driverRegistry.create(protocol, printer)
            if (driver == null) {
                jobRepository.updateState(
                    job.id,
                    PrintJobStatus.FAILED,
                    errorCode = PrintErrorCode.MISSING_DRIVER,
                    errorMessage = "未找到协议 ${protocol.label} 的驱动；若是 GDI 打印机需厂商 SDK",
                )
                return
            }
            driver.connect(printer)

            jobRepository.updateState(job.id, PrintJobStatus.RENDERING, 20)
            val document = buildDocument(job, protocol)
            if (cancelRequested) {
                jobRepository.updateState(job.id, PrintJobStatus.CANCELLED, errorMessage = "用户取消")
                return
            }

            jobRepository.updateState(job.id, PrintJobStatus.SENDING, 40)
            updateNotification("正在发送 ${job.fileName}…")
            val result = driver.print(document, job.toOptions())
            if (cancelRequested) {
                jobRepository.updateState(job.id, PrintJobStatus.CANCELLED, errorMessage = "已取消这次打印")
                updateNotification("已取消：${job.fileName}")
                return
            }
            if (result.success) {
                jobRepository.updateState(job.id, PrintJobStatus.SUCCESS, 100)
                updateNotification("已完成：${job.fileName}")
            } else {
                jobRepository.updateState(
                    job.id,
                    PrintJobStatus.FAILED,
                    errorCode = result.errorCode,
                    errorMessage = result.message.ifBlank { result.errorCode.message },
                )
                updateNotification("失败：${result.errorCode.message}")
            }
        } catch (e: IOException) {
            if (cancelRequested) {
                jobRepository.updateState(job.id, PrintJobStatus.CANCELLED, errorMessage = "已取消这次打印")
                return
            }
            jobRepository.updateState(
                job.id,
                PrintJobStatus.FAILED,
                errorCode = PrintErrorCode.DEVICE_DISCONNECTED,
                errorMessage = e.message ?: "连接或写入异常",
            )
            updateNotification("失败：${e.message ?: "连接异常"}")
        } catch (e: Exception) {
            if (cancelRequested) {
                jobRepository.updateState(job.id, PrintJobStatus.CANCELLED, errorMessage = "已取消这次打印")
                return
            }
            jobRepository.updateState(
                job.id,
                PrintJobStatus.FAILED,
                errorCode = PrintErrorCode.UNKNOWN,
                errorMessage = e.message ?: e.toString(),
            )
            updateNotification("失败：${e.message ?: "未知错误"}")
        } finally {
            try { driver?.disconnect() } catch (_: Exception) {}
        }
    }

    /** 多设备同时插入时，优先选与任务协议匹配且已授权的设备，避免发错端口。 */
    private suspend fun resolvePrinter(protocol: PrinterProtocol): PrinterDevice {
        val devices = usbManager.refreshDevices()
        val device = devices.firstOrNull { it.hasPermission && driverRegistry.resolve(it).protocol == protocol }
            ?: devices.firstOrNull { driverRegistry.resolve(it).protocol == protocol }
            ?: devices.firstOrNull { it.hasPermission }
            ?: devices.firstOrNull()
            ?: throw IOException("未检测到 USB 设备，请确认 OTG 与打印机供电")
        return PrinterDevice(
            id = "usb:${device.vendorId}:${device.productId}:${device.name}",
            displayName = device.displayName,
            connectionType = ConnectionType.USB_OTG,
            protocol = protocol,
            vendorId = device.vendorId,
            productId = device.productId,
            address = device.name,
            manufacturer = device.manufacturer.ifBlank { null },
        )
    }

    private suspend fun buildDocument(job: PrintJobEntity, protocol: PrinterProtocol): PrintDocument {
        if (job.fileName == BUILTIN_TEST_PAGE) {
            return TestPageFactory.forProtocol(protocol)
        }
        val uri = job.fileUri?.let { Uri.parse(it) }
            ?: throw IOException("任务缺少文件路径")
        val type = runCatching { DocumentType.valueOf(job.fileType) }
            .getOrDefault(DocumentType.PDF)
        return renderer.render(uri, type, job.toOptions())
    }

    private fun PrintJobEntity.toOptions() = PrintOptions(
        copies = copies,
        colorMode = runCatching { com.zoro.mobileprinter.core.model.ColorMode.valueOf(colorMode) }
            .getOrDefault(com.zoro.mobileprinter.core.model.ColorMode.MONOCHROME),
        paperSize = com.zoro.mobileprinter.core.model.PaperSize.A4,
        scalePercent = scalePercent,
        pageRange = pageRange,
        rotationDegrees = rotationDegrees,
        grayscale = grayscale,
    )

    override fun onDestroy() {
        cancelRequested = true
        previewGate.abort()
        keepAliveHandler.removeCallbacks(lockRefreshRunnable)
        keepAlive.releaseWakeLock(KeepAliveManager.OWNER_PRINT)
        scope.cancel()
        queueState.update(ServiceState(running = false, message = "服务已停止"))
        super.onDestroy()
    }

    companion object {
        private const val TAG = "PrintService"
        private const val NOTIFICATION_ID = 2026
        private const val PRINT_LOCK_REFRESH_MS = 15_000L
        const val ACTION_START = "com.zoro.mobileprinter.action.START_PRINT_SERVICE"
        const val ACTION_CANCEL = "com.zoro.mobileprinter.action.CANCEL_JOB"
        const val ACTION_CANCEL_ALL = "com.zoro.mobileprinter.action.CANCEL_ALL_JOBS"
        const val ACTION_STOP = "com.zoro.mobileprinter.action.STOP_PRINT_SERVICE"
        const val BUILTIN_TEST_PAGE = "内置测试页"

        fun start(context: Context) {
            val intent = Intent(context, PrintForegroundService::class.java).setAction(ACTION_START)
            context.startForegroundService(intent)
        }

        fun cancel(context: Context) {
            val intent = Intent(context, PrintForegroundService::class.java).setAction(ACTION_CANCEL)
            context.startService(intent)
        }

        fun cancelAll(context: Context) {
            runCatching {
                val intent = Intent(context, PrintForegroundService::class.java).setAction(ACTION_CANCEL_ALL)
                context.startService(intent)
            }
        }
    }
}
