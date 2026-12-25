package com.zoro.mobileprinter.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.zoro.mobileprinter.core.driver.DriverRegistry
import com.zoro.mobileprinter.core.keepalive.KeepAliveManager
import com.zoro.mobileprinter.core.model.ColorMode
import com.zoro.mobileprinter.core.model.ConnectionType
import com.zoro.mobileprinter.core.model.DocumentType
import com.zoro.mobileprinter.core.model.PrintErrorCode
import com.zoro.mobileprinter.core.model.PrintJobStatus
import com.zoro.mobileprinter.core.preview.PrintPreviewGate
import com.zoro.mobileprinter.core.peer.PeerDiscovery
import com.zoro.mobileprinter.core.peer.PeerIdentity
import com.zoro.mobileprinter.core.peer.PeerTransferBus
import com.zoro.mobileprinter.core.peer.PeerTransferClient
import com.zoro.mobileprinter.core.settings.PrintSettings
import com.zoro.mobileprinter.core.share.SharedFileImporter
import com.zoro.mobileprinter.core.usb.UsbPrinterManager
import com.zoro.mobileprinter.core.web.LanPrintServer
import com.zoro.mobileprinter.data.db.PrintJobEntity
import com.zoro.mobileprinter.data.repository.PrintJobRepository
import com.zoro.mobileprinter.service.PrintForegroundService
import com.zoro.mobileprinter.service.PrintQueueScheduler
import com.zoro.mobileprinter.service.PrintQueueState
import com.zoro.mobileprinter.service.WebPrintService
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** 首页与打印队列的唯一 ViewModel：只负责入队、状态展示与开关，不碰协议字节。 */
@HiltViewModel
class ProbeViewModel @Inject constructor(
    application: Application,
    val usbManager: UsbPrinterManager,
    val driverRegistry: DriverRegistry,
    private val jobRepository: PrintJobRepository,
    val previewGate: PrintPreviewGate,
    val queueState: PrintQueueState,
    val lanServer: LanPrintServer,
    val settings: PrintSettings,
    val keepAlive: KeepAliveManager,
    val peerBus: PeerTransferBus,
    val peerDiscovery: PeerDiscovery,
    val peerIdentity: PeerIdentity,
    val peerClient: PeerTransferClient,
) : AndroidViewModel(application) {

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private var pendingOpenDevice: String? = null

    val devices = usbManager.devices
    val connection = usbManager.connection
    val jobs = jobRepository.observeAll()
    val webServerRunning = lanServer.running
    val webAddress = lanServer.address
    val webError = lanServer.lastError

    init {
        viewModelScope.launch {
            usbManager.permissionResult.collectLatest { (deviceName, granted) ->
                if (deviceName == pendingOpenDevice) {
                    pendingOpenDevice = null
                    if (granted) {
                        runCatching { usbManager.openDevice(deviceName) }
                            .onFailure { _message.value = "打开设备失败：${it.message}" }
                    } else {
                        _message.value = "USB 权限被拒绝"
                    }
                }
            }
        }
    }

    fun refresh() = usbManager.refreshDevices()

    fun requestPermissionAndOpen(deviceName: String) {
        pendingOpenDevice = deviceName
        runCatching { usbManager.requestPermission(deviceName) }
            .onFailure {
                pendingOpenDevice = null
                _message.value = "申请权限失败：${it.message}（设备可能已拔出）"
            }
    }

    fun openDevice(deviceName: String) {
        viewModelScope.launch {
            _busy.value = true
            try {
                val info = usbManager.openDevice(deviceName)
                _message.value = "已连接 USB 打印机（接口 #${info.interfaceId}）"
            } catch (e: Exception) {
                _message.value = "打开失败：${e.message}"
            } finally {
                _busy.value = false
            }
        }
    }

    fun clearMessage() { _message.value = null }

    /** 开启 / 关闭局域网网页打印入口，由前台服务保持监听并记住开关状态。 */
    fun setWebServerEnabled(enabled: Boolean) {
        settings.webServerEnabled = enabled
        if (enabled) {
            runCatching {
                WebPrintService.start(getApplication())
                _message.value = "网页打印已开启，同一 Wi-Fi 打开手机显示的地址即可打印"
            }.onFailure {
                _message.value = "开启失败：${it.message}"
            }
        } else {
            WebPrintService.stop(getApplication())
            _message.value = "已关闭网页打印"
        }
    }

    /** 面向普通用户的一键打印：内置测试页，按当前设备自动选择驱动。 */
    fun printTestPage(monochrome: Boolean, copies: Int) {
        viewModelScope.launch {
            try {
                val job = PrintJobEntity(
                    fileName = PrintForegroundService.BUILTIN_TEST_PAGE,
                    fileType = DocumentType.IMAGE.name,
                    connectionType = ConnectionType.USB_OTG.name,
                    protocol = driverRegistry.protocolForCurrentDevice().name,
                    copies = copies,
                    colorMode = if (monochrome) ColorMode.MONOCHROME.name else ColorMode.COLOR.name,
                    grayscale = monochrome,
                )
                jobRepository.insert(job)
                PrintForegroundService.start(getApplication())
                _message.value = "正在打印测试页…"
            } catch (e: Exception) {
                _message.value = "启动打印失败：${e.message}"
            }
        }
    }

    /** 面向普通用户的文件打印：自动识别图片 / PDF / 文本，按当前设备自动选择驱动。 */
    fun printFile(uri: Uri, name: String, mimeType: String, monochrome: Boolean, copies: Int) {
        val type = SharedFileImporter.detectType(name, mimeType)
        if (type == null || type !in setOf(DocumentType.IMAGE, DocumentType.PDF, DocumentType.TEXT)) {
            _message.value = "暂不支持「$name」，请选择图片 / PDF / TXT 文件"
            return
        }
        viewModelScope.launch {
            try {
                val job = PrintJobEntity(
                    fileName = name,
                    fileUri = uri.toString(),
                    fileType = type.name,
                    connectionType = ConnectionType.USB_OTG.name,
                    protocol = driverRegistry.protocolForCurrentDevice().name,
                    copies = copies,
                    colorMode = if (monochrome) ColorMode.MONOCHROME.name else ColorMode.COLOR.name,
                    grayscale = monochrome,
                )
                jobRepository.insert(job)
                PrintForegroundService.start(getApplication())
                _message.value = "正在打印 $name…"
            } catch (e: Exception) {
                _message.value = "启动打印失败：${e.message}"
            }
        }
    }

    /** 从微信 / 系统分享收到的文件：先复制到私有目录，再按当前设置自动入队打印。 */
    fun importSharedFiles(uris: List<Uri>, monochrome: Boolean, copies: Int) {
        if (uris.isEmpty()) return
        val app = getApplication<Application>()
        viewModelScope.launch {
            val imported = mutableListOf<SharedFileImporter.ImportedFile>()
            val errors = mutableListOf<String>()
            withContext(Dispatchers.IO) {
                for (uri in uris) {
                    runCatching { SharedFileImporter.save(app, uri) }
                        .onSuccess { imported.add(it) }
                        .onFailure { errors.add(it.message ?: "文件读取失败") }
                }
            }
            for (file in imported) {
                try {
                    jobRepository.insert(
                        PrintJobEntity(
                            fileName = file.displayName,
                            fileUri = Uri.fromFile(file.file).toString(),
                            fileType = file.type.name,
                            connectionType = ConnectionType.USB_OTG.name,
                            protocol = driverRegistry.protocolForCurrentDevice().name,
                            copies = copies,
                            colorMode = if (monochrome) ColorMode.MONOCHROME.name else ColorMode.COLOR.name,
                            grayscale = monochrome,
                        ),
                    )
                } catch (e: Exception) {
                    errors.add("入队失败：${e.message}")
                }
            }
            if (imported.isNotEmpty()) {
                runCatching {
                    PrintForegroundService.start(app)
                }.onFailure {
                    PrintQueueScheduler.scheduleRetry(app)
                }
                val names = imported.joinToString("、") { it.displayName }
                _message.value = if (imported.size == 1) "正在打印 $names…" else "已加入 ${imported.size} 个文件：$names"
            }
            if (errors.isNotEmpty()) {
                _message.value = "导入失败：" + errors.distinct().joinToString("；")
            }
        }
    }

    /** 取消单条排队或打印中的任务。 */
    fun cancelJob(job: PrintJobEntity) {
        viewModelScope.launch {
            jobRepository.cancelJob(job.id)
            PrintForegroundService.cancel(getApplication())
            _message.value = "已取消：${job.fileName}"
        }
    }

    /** 一键取消当前打印队列里的全部待打印与打印中任务。 */
    fun cancelAllPending() {
        viewModelScope.launch {
            jobRepository.cancelAllActive()
            PrintForegroundService.cancelAll(getApplication())
            _message.value = "已取消全部待打印任务"
        }
    }

    /** 从打印记录里「再打一次」：按原参数新建一条任务并入队。 */
    fun retryJob(source: PrintJobEntity) {
        viewModelScope.launch {
            try {
                val job = source.copy(
                    id = 0,
                    protocol = driverRegistry.protocolForCurrentDevice().name,
                    status = PrintJobStatus.PENDING.name,
                    progress = 0,
                    errorCode = PrintErrorCode.NONE.name,
                    errorMessage = "",
                    createdAt = System.currentTimeMillis(),
                    updatedAt = System.currentTimeMillis(),
                )
                jobRepository.insert(job)
                PrintForegroundService.start(getApplication())
                _message.value = "正在重新打印…"
            } catch (e: Exception) {
                _message.value = "启动打印失败：${e.message}"
            }
        }
    }

    fun deleteJob(job: PrintJobEntity) {
        viewModelScope.launch { jobRepository.delete(job) }
    }

    fun clearFinishedJobs() {
        viewModelScope.launch { jobRepository.clearFinished() }
    }
}
