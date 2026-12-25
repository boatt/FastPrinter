package com.zoro.mobileprinter

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.usb.UsbManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.zoro.mobileprinter.core.model.PrintJobStatus
import com.zoro.mobileprinter.core.peer.PeerDecision
import com.zoro.mobileprinter.core.peer.PeerDevice
import com.zoro.mobileprinter.core.settings.PrintSettings
import com.zoro.mobileprinter.core.share.SharedFileImporter
import com.zoro.mobileprinter.data.db.PrintJobEntity
import com.zoro.mobileprinter.ui.screen.DeviceStatus
import com.zoro.mobileprinter.ui.screen.DiagnoseScreen
import com.zoro.mobileprinter.ui.screen.HistoryScreen
import com.zoro.mobileprinter.ui.screen.HomeScreen
import com.zoro.mobileprinter.ui.screen.HomeState
import com.zoro.mobileprinter.ui.screen.PeerIncomingDialog
import com.zoro.mobileprinter.ui.screen.PeerShareDialog
import com.zoro.mobileprinter.ui.screen.PrintPreviewDialog
import com.zoro.mobileprinter.ui.screen.SettingsDialog
import com.zoro.mobileprinter.ui.screen.SimpleInfoDialog
import com.zoro.mobileprinter.ui.screen.WebPrintDialog
import com.zoro.mobileprinter.ui.theme.MobilePrinterTheme
import com.zoro.mobileprinter.ui.viewmodel.ProbeViewModel
import com.zoro.mobileprinter.service.PeerShareService
import com.zoro.mobileprinter.service.WebPrintService
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar

private enum class DialogKind { NONE, HELP, SETTINGS, DEVICE, WEB, PEER }

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val vm: ProbeViewModel by viewModels()

    private lateinit var settings: PrintSettings
    private var monochrome by mutableStateOf(true)
    private var copies by mutableStateOf(1)
    private var dialog by mutableStateOf(DialogKind.NONE)
    private var peerTarget by mutableStateOf<PeerDevice?>(null)
    private var showHistory by mutableStateOf(false)
    private var showDiagnose by mutableStateOf(false)
    private var lastRequestedDevice by mutableStateOf<String?>(null)
    // 记录已展示过结果的最后一条任务，避免同一条 SUCCESS 反复提示
    private var shownResultJobId by mutableLongStateOf(-1L)
    private var dismissedVmMessage by mutableStateOf<String?>(null)
    private var webBannerDismissed by mutableStateOf(false)
    private var keepAliveOk by mutableStateOf(true)
    private var peerShareEnabled by mutableStateOf(false)
    private var printPreviewEnabled by mutableStateOf(true)
    private val startedAt = System.currentTimeMillis()

    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { /* 用户拒绝时任务仍可入队，但前台服务通知不可见 */ }

    private val pickFiles = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris: List<Uri> ->
        uris.forEach { uri ->
            val name = describeName(uri)
            val mime = contentResolver.getType(uri).orEmpty()
            vm.printFile(uri, name, mime, monochrome, copies)
        }
    }

    private val pickPeerFile = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        val device = peerTarget
        peerTarget = null
        if (uri == null || device == null) {
            vm.peerBus.setSendingTo(null)
            return@registerForActivityResult
        }
        val name = describeName(uri)
        val mime = contentResolver.getType(uri).orEmpty()
        vm.peerBus.setSendingTo(device.name)
        Toast.makeText(this, "正在发送到 ${device.name}…", Toast.LENGTH_SHORT).show()
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val imported = SharedFileImporter.save(this@MainActivity, uri)
                    try {
                        vm.peerClient.send(device, imported.file, imported.displayName, mime).getOrThrow()
                    } finally {
                        imported.file.delete()
                    }
                }
            }
            vm.peerBus.setSendingTo(null)
            val text = result.fold(
                onSuccess = { it.message },
                onFailure = { "发送失败：${it.message ?: "网络异常"}" },
            )
            Toast.makeText(this@MainActivity, text, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = PrintSettings(this)
        monochrome = settings.monochrome
        copies = settings.copies
        peerShareEnabled = settings.peerShareEnabled
        printPreviewEnabled = settings.printPreviewEnabled
        // 分享入口必须同步一次性消费 Intent，避免延迟期间 Activity 重建导致丢失
        handleIncomingShare(intent)
        val launchIntent = intent
        setContent {
            MobilePrinterTheme {
                val devices by vm.devices.collectAsState()
                val connection by vm.connection.collectAsState()
                when {
                    showHistory -> HistoryScreen(
                        jobs = vm.jobs.collectAsState(initial = emptyList()).value,
                        onBack = { showHistory = false },
                        onCancelJob = { vm.cancelJob(it) },
                        onCancelAllPending = { vm.cancelAllPending() },
                        onRetry = { vm.retryJob(it) },
                        onDelete = { vm.deleteJob(it) },
                        onClearFinished = { vm.clearFinishedJobs() },
                    )
                    showDiagnose -> {
                        val device = devices.firstOrNull { it.hasPermission } ?: devices.firstOrNull()
                        DiagnoseScreen(
                            connected = device != null || connection != null,
                            deviceName = device?.displayName ?: connection?.deviceName,
                            vendorId = device?.vendorId,
                            productId = device?.productId,
                            resolution = device?.let { vm.driverRegistry.resolve(it) },
                            catalog = vm.driverRegistry.catalog,
                            onBack = { showDiagnose = false },
                            onRecheck = {
                                vm.refresh()
                                handleUsbIntent(null)
                            },
                        )
                    }
                    else -> PrinterHome()
                }
                // 收到另一台手机的文件时立即弹窗，无论当前在首页还是打印记录页
                val incoming by vm.peerBus.incoming.collectAsState()
                incoming?.let { request ->
                    PeerIncomingDialog(
                        request = request,
                        onAccept = { vm.peerBus.decide(PeerDecision.ACCEPT) },
                        onReject = { vm.peerBus.decide(PeerDecision.REJECT) },
                    )
                }
                // 打印预览页：所有打印入口统一先预览，10 秒无操作自动开始打印
                val preview by vm.previewGate.pending.collectAsState()
                preview?.let { request ->
                    PrintPreviewDialog(
                        request = request,
                        onPrintNow = { vm.previewGate.confirm() },
                        onCancel = { vm.previewGate.cancel() },
                    )
                }
            }
        }
        // 首帧提交后再做权限弹窗、USB 枚举、服务恢复与机型目录预热，缩短冷启动关键路径
        window.decorView.post { runStartupTasks(launchIntent) }
    }

    private fun runStartupTasks(intent: Intent?) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                vm.refresh()
                // 后台预热 3566 条机型目录，用户点打印或诊断时无需等待解析
                runCatching { vm.driverRegistry.catalog }
                // 网页打印开关持久化：重启 App / 手机后自动恢复监听
                if (settings.webServerEnabled) {
                    runCatching { WebPrintService.start(this@MainActivity) }
                        .onFailure { android.util.Log.w("MainActivity", "恢复网页打印服务失败", it) }
                }
                // 手机互传仅在用户打开开关后常驻，默认不广播、不持锁
                if (peerShareEnabled) {
                    runCatching { PeerShareService.start(this@MainActivity) }
                        .onFailure { android.util.Log.w("MainActivity", "启动手机互传服务失败", it) }
                }
            }
            handleUsbIntent(intent)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleUsbIntent(intent)
        handleIncomingShare(intent)
    }

    override fun onResume() {
        super.onResume()
        keepAliveOk = vm.keepAlive.isIgnoringBatteryOptimizations() &&
            !vm.keepAlive.isBackgroundRestricted()
        vm.peerDiscovery.refresh()
    }

    private fun handleUsbIntent(intent: Intent?) {
        if (intent?.action == UsbManager.ACTION_USB_DEVICE_ATTACHED) {
            vm.refresh()
        }
        // 有权限时自动打开接口，普通用户无需任何手动操作
        val device = vm.usbManager.devices.value.firstOrNull { vm.usbManager.hasPermission(it.name) }
        if (device != null && vm.connection.value?.deviceName != device.name) {
            vm.openDevice(device.name)
        }
    }

    /** 微信「用其他应用打开 / 分享」送来的文件：自动保存到本地并入队打印。 */
    private fun handleIncomingShare(intent: Intent?) {
        if (intent == null) return
        val uris = SharedFileImporter.collectUris(intent)
        android.util.Log.i("MainActivity", "incoming share action=${intent.action} uris=$uris")
        // 立即一次性消费，避免 Activity 重建时再次导入同一文件
        intent.data = null
        intent.removeExtra(Intent.EXTRA_STREAM)
        if (uris.isEmpty()) return
        Toast.makeText(this, "已收到文件，正在加入打印…", Toast.LENGTH_SHORT).show()
        vm.importSharedFiles(uris, monochrome, copies)
    }

    private fun describeName(uri: Uri): String {
        contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (cursor.moveToFirst() && idx >= 0) {
                return cursor.getString(idx) ?: "文件"
            }
        }
        return "文件"
    }

    @Composable
    private fun PrinterHome() {
        val devices by vm.devices.collectAsState()
        val connection by vm.connection.collectAsState()
        val jobs by vm.jobs.collectAsState(initial = emptyList())
        val vmMessage by vm.message.collectAsState()
        val webServerOn by vm.webServerRunning.collectAsState()
        val webAddress by vm.webAddress.collectAsState()
        val webError by vm.webError.collectAsState()
        val peerDevices by vm.peerBus.devices.collectAsState()
        val peerSendingTo by vm.peerBus.sendingTo.collectAsState()

        // 网页打印关闭后重置临时隐藏状态，下次开启时地址条会重新出现
        LaunchedEffect(webServerOn) {
            if (!webServerOn) webBannerDismissed = false
        }

        // 已获授权的 USB 设备存在即算「已连接」，不因打印结束释放连接而误报等待连接
        val authorizedDevice = devices.firstOrNull { it.hasPermission }
        val connected = authorizedDevice != null || connection != null
        val activeJob = jobs.filter { it.createdAt >= startedAt }.firstOrNull { it.isActive() }
        val latestJob = jobs.filter { it.createdAt >= startedAt }.maxByOrNull { it.id }

        // 新插入未授权的设备自动弹一次授权请求
        LaunchedEffect(devices) {
            if (devices.isEmpty()) lastRequestedDevice = null
            val candidate = devices.firstOrNull { !it.hasPermission }
            if (candidate != null && candidate.name != lastRequestedDevice) {
                lastRequestedDevice = candidate.name
                vm.requestPermissionAndOpen(candidate.name)
            }
        }

        val printerName = if (connected) {
            devices.firstOrNull { it.name == connection?.deviceName }?.displayName
                ?: authorizedDevice?.displayName
                ?: "Canon MG2500 series"
        } else "还没有连接打印机"

        val todayStart = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
        }.timeInMillis
        val todayPages = jobs.filter {
            it.status == PrintJobStatus.SUCCESS.name && it.createdAt >= todayStart
        }.sumOf { it.copies }

        // 结果提示只对每条新任务展示一次，关闭后不会反复出现
        val resultMessage = if (
            latestJob != null && latestJob.id > shownResultJobId && latestJob.isTerminal()
        ) {
            translateJobResult(latestJob.status, latestJob.errorMessage)
        } else null
        val transientVmMessage = vmMessage?.takeIf { it != dismissedVmMessage }
        val message = resultMessage ?: transientVmMessage?.takeIf {
            activeJob != null || it.contains("失败") || it.contains("拒绝") || it.contains("取消") ||
                it.contains("暂不支持") || it.contains("已连接") || it.contains("已开启")
        }

        // 识别到 USB 打印机但型号/驱动不匹配（非 Canon MG2500 04A9:176D）
        val unsupportedPrinter = devices.firstOrNull { d ->
            val looksLikePrinter = d.interfaces.any { it.usbClass == 7 || it.usbClass == 0xFF }
            looksLikePrinter && !(d.vendorId == 0x04A9 && d.productId == 0x176D)
        }
        val deviceStatus = when {
            activeJob != null -> DeviceStatus.PRINTING
            !connected && unsupportedPrinter != null -> DeviceStatus.DRIVER_MISMATCH
            !connected -> DeviceStatus.PRINTER_MISSING
            latestJob?.status == PrintJobStatus.FAILED.name -> DeviceStatus.FAULT
            else -> DeviceStatus.READY
        }

        HomeScreen(
            state = HomeState(
                connected = connected,
                printerName = printerName,
                connectionText = if (connected) "USB OTG 已连接" else "插上 USB 线后会自动连接",
                statusLabel = deviceStatus.label,
                deviceStatus = deviceStatus,
                todayPages = todayPages,
                message = message,
                historyCount = jobs.size,
                activeCount = jobs.count { it.isActive() },
                webServerOn = webServerOn,
                webBannerDismissed = webBannerDismissed,
                peerDeviceCount = peerDevices.size,
            ),
            onPickFile = { pickFiles.launch(
                arrayOf("application/pdf", "image/*", "text/plain"),
            ) },
            onTestPage = { vm.printTestPage(monochrome, copies) },
            onHelp = { dialog = DialogKind.HELP },
            onSettings = { dialog = DialogKind.SETTINGS },
            onDeviceInfo = { dialog = DialogKind.DEVICE },
            onDiagnose = { showDiagnose = true },
            onHistory = { showHistory = true },
            onWebPrint = { dialog = DialogKind.WEB },
            onPeerShare = {
                if (!peerShareEnabled) applyPeerShareEnabled(true)
                vm.peerDiscovery.refresh()
                dialog = DialogKind.PEER
            },
            onCopyWebAddress = { copyWebAddress() },
            onDismissWebBanner = { webBannerDismissed = true },
            onDismissMessage = {
                if (latestJob != null && latestJob.id > shownResultJobId) {
                    shownResultJobId = latestJob.id
                }
                dismissedVmMessage = vmMessage
                vm.clearMessage()
            },
        )

        when (dialog) {
            DialogKind.NONE -> Unit
            DialogKind.HELP -> SimpleInfoDialog(
                title = "怎么打印？",
                body = "1. 用 OTG 转接头把手机和打印机连起来\n" +
                    "2. 打开打印机电源，等屏幕上显示「打印就绪」\n" +
                    "3. 点「打印测试页」试试，或者点「文件打印」选一张图片 / PDF\n" +
                    "4. 微信里的文件：点右上角「…」→「用其他应用打开」→ 选「快印」，就会直接打印\n" +
                    "5. 另一台手机：两部手机都打开快印、连同一个 Wi-Fi，没连打印机的手机点「手机互传」选对方发文件；对方 10 秒不操作会自动接受并打印",
                onDismiss = { dialog = DialogKind.NONE },
            )
            DialogKind.SETTINGS -> SettingsDialog(
                monochrome = monochrome,
                copies = copies,
                printPreview = printPreviewEnabled,
                onMonochromeChange = {
                    monochrome = it
                    settings.monochrome = it
                },
                onCopiesChange = {
                    copies = it
                    settings.copies = it
                },
                onPrintPreviewChange = {
                    printPreviewEnabled = it
                    settings.printPreviewEnabled = it
                },
                onDismiss = { dialog = DialogKind.NONE },
            )
            DialogKind.DEVICE -> SimpleInfoDialog(
                title = "打印机连接",
                body = if (connected) {
                    "已找到 $printerName，可以开始打印啦。\n如果不出纸，请检查打印机是否开机、是否放了纸。"
                } else {
                    "还没有找到打印机。\n请把 OTG 转接头插到手机，再用 USB 线连接打印机并开机。"
                },
                confirmLabel = "好",
                onDismiss = { dialog = DialogKind.NONE },
                extraAction = { dialog = DialogKind.NONE; handleUsbIntent(null) },
                extraLabel = "重新查找",
            )
            DialogKind.WEB -> WebPrintDialog(
                enabled = webServerOn,
                address = webAddress,
                error = webError,
                keepAliveOk = keepAliveOk,
                onEnabledChange = { vm.setWebServerEnabled(it) },
                onCopyAddress = { copyWebAddress() },
                onOpenBrowser = {
                    val address = webAddress
                    if (address != null) {
                        runCatching {
                            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(address)))
                        }.onFailure {
                            Toast.makeText(this, "没有找到浏览器", Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                onOpenKeepAliveSettings = {
                    val km = vm.keepAlive
                    val intent = if (!km.isIgnoringBatteryOptimizations()) {
                        km.batteryOptimizationIntent()
                    } else {
                        km.appDetailsIntent()
                    }
                    runCatching {
                        startActivity(intent)
                    }.onFailure {
                        Toast.makeText(this, "请到系统设置 → 应用管理 → 快印，允许后台运行", Toast.LENGTH_LONG).show()
                    }
                },
                onDismiss = { dialog = DialogKind.NONE },
            )
            DialogKind.PEER -> PeerShareDialog(
                devices = peerDevices,
                localName = vm.peerIdentity.displayName,
                localHasPrinter = connected,
                enabled = peerShareEnabled,
                sendingTo = peerSendingTo,
                onEnabledChange = { applyPeerShareEnabled(it) },
                onRefresh = { vm.peerDiscovery.refresh() },
                onSelectDevice = { device ->
                    peerTarget = device
                    dialog = DialogKind.NONE
                    pickPeerFile.launch(
                        arrayOf("application/pdf", "image/*", "text/plain"),
                    )
                },
                onDismiss = { dialog = DialogKind.NONE },
            )
        }
    }

    private fun applyPeerShareEnabled(enabled: Boolean) {
        peerShareEnabled = enabled
        settings.peerShareEnabled = enabled
        if (enabled) {
            runCatching { PeerShareService.start(this) }
                .onFailure { Toast.makeText(this, "开启手机互传失败，请重试", Toast.LENGTH_SHORT).show() }
        } else {
            PeerShareService.stop(this)
        }
    }

    private fun copyWebAddress() {
        val address = vm.webAddress.value
        if (address == null) {
            Toast.makeText(this, "正在获取局域网地址…", Toast.LENGTH_SHORT).show()
            return
        }
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("网页打印地址", address))
        Toast.makeText(this, "地址已复制：$address", Toast.LENGTH_SHORT).show()
    }

    private fun translateJobResult(status: String, error: String?): String = when (status) {
        PrintJobStatus.SUCCESS.name -> "打印完成，请取走纸张"
        PrintJobStatus.CANCELLED.name -> "已取消打印"
        PrintJobStatus.FAILED.name -> when {
            error.orEmpty().contains("权限") -> "请在弹窗中允许连接 USB 设备，然后再试一次"
            error.orEmpty().contains("断开") || error.orEmpty().contains("未检测") ->
                "打印机好像断开了，请检查 OTG 线和打印机电源"
            error.orEmpty().contains("超时") -> "发送超时，请重新插拔 USB 线再试"
            else -> "这次打印没成功，请检查打印机是否开机、有纸，再试一次"
        }
        else -> ""
    }
}

private fun PrintJobEntity.isActive(): Boolean = when (status) {
    PrintJobStatus.PENDING.name,
    PrintJobStatus.CONNECTING.name,
    PrintJobStatus.RENDERING.name,
    PrintJobStatus.SENDING.name,
    PrintJobStatus.WAITING_PRINTER.name,
    -> true
    else -> false
}

private fun PrintJobEntity.isTerminal(): Boolean = status in setOf(
    PrintJobStatus.SUCCESS.name,
    PrintJobStatus.FAILED.name,
    PrintJobStatus.CANCELLED.name,
)
