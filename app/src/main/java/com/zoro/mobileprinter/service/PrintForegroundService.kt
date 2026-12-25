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
                updateNotification(getString(R.string.notif_cancelling))
            }
            ACTION_CANCEL_ALL -> {
                cancelRequested = true
                previewGate.cancel()
                updateNotification(getString(R.string.notif_cancelling_all))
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
            buildNotification(getString(R.string.notif_ready)),
            if (Build.VERSION.SDK_INT >= 34) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else 0,
        )
        queueState.update(ServiceState(running = true, message = getString(R.string.notif_ready)))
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
            .setContentTitle(getString(R.string.notif_title))
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(contentIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, getString(R.string.notif_cancel_action), cancelIntent)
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
            queueState.update(ServiceState(running = false, message = getString(R.string.notif_idle)))
            stopSelf()
        }
    }

    private suspend fun executeJob(job: PrintJobEntity) {
        var driver: com.zoro.mobileprinter.core.driver.PrinterDriver? = null
        try {
            jobRepository.updateState(job.id, PrintJobStatus.CONNECTING, 5)
            updateNotification(getString(R.string.notif_connecting))

            val protocol = runCatching { PrinterProtocol.valueOf(job.protocol) }
                .getOrDefault(PrinterProtocol.UNKNOWN)
            val printer = resolvePrinter(protocol)
            driver = driverRegistry.create(protocol, printer)
            if (driver == null) {
                jobRepository.updateState(
                    job.id,
                    PrintJobStatus.FAILED,
                    errorCode = PrintErrorCode.MISSING_DRIVER,
                    errorMessage = getString(R.string.notif_missing_driver, protocol.label),
                )
                return
            }
            driver.connect(printer)

            jobRepository.updateState(job.id, PrintJobStatus.RENDERING, 20)
            val document = buildDocument(job, protocol)
            if (cancelRequested) {
                jobRepository.updateState(job.id, PrintJobStatus.CANCELLED, errorMessage = getString(R.string.notif_user_cancel))
                return
            }

            jobRepository.updateState(job.id, PrintJobStatus.SENDING, 40)
            updateNotification(getString(R.string.notif_sending, job.fileName))
            val result = driver.print(document, job.toOptions())
            if (cancelRequested) {
                jobRepository.updateState(job.id, PrintJobStatus.CANCELLED, errorMessage = getString(R.string.hist_cancelled_msg))
                updateNotification(getString(R.string.notif_cancelled_file, job.fileName))
                return
            }
            if (result.success) {
                jobRepository.updateState(job.id, PrintJobStatus.SUCCESS, 100)
                updateNotification(getString(R.string.notif_done, job.fileName))
            } else {
                jobRepository.updateState(
                    job.id,
                    PrintJobStatus.FAILED,
                    errorCode = result.errorCode,
                    errorMessage = result.message.ifBlank { getString(errorMessageRes(result.errorCode)) },
                )
                updateNotification(getString(R.string.notif_failed, getString(errorMessageRes(result.errorCode))))
            }
        } catch (e: IOException) {
            if (cancelRequested) {
                jobRepository.updateState(job.id, PrintJobStatus.CANCELLED, errorMessage = getString(R.string.hist_cancelled_msg))
                return
            }
            jobRepository.updateState(
                job.id,
                PrintJobStatus.FAILED,
                errorCode = PrintErrorCode.DEVICE_DISCONNECTED,
                errorMessage = e.message ?: getString(R.string.notif_conn_error),
            )
            updateNotification(getString(R.string.notif_failed, e.message ?: getString(R.string.notif_conn_error)))
        } catch (e: Exception) {
            if (cancelRequested) {
                jobRepository.updateState(job.id, PrintJobStatus.CANCELLED, errorMessage = getString(R.string.hist_cancelled_msg))
                return
            }
            jobRepository.updateState(
                job.id,
                PrintJobStatus.FAILED,
                errorCode = PrintErrorCode.UNKNOWN,
                errorMessage = e.message ?: e.toString(),
            )
            updateNotification(getString(R.string.notif_failed, e.message ?: getString(R.string.notif_unknown_error)))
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
            ?: throw IOException(getString(R.string.notif_no_usb))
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
            ?: throw IOException(getString(R.string.notif_missing_file))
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
        queueState.update(ServiceState(running = false, message = getString(R.string.notif_stopped)))
        super.onDestroy()
    }

    private fun errorMessageRes(code: PrintErrorCode): Int = when (code) {
        PrintErrorCode.USB_PERMISSION_DENIED, PrintErrorCode.PERMISSION_MISSING -> R.string.hist_error_permission
        PrintErrorCode.DEVICE_DISCONNECTED, PrintErrorCode.PRINTER_OFFLINE, PrintErrorCode.PAPER_OUT -> R.string.hist_error_disconnected
        PrintErrorCode.SEND_TIMEOUT -> R.string.hist_error_timeout
        PrintErrorCode.INTERFACE_BUSY -> R.string.hist_error_busy
        else -> R.string.hist_error_failed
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
