package com.zoro.mobileprinter.service

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.zoro.mobileprinter.MainActivity
import com.zoro.mobileprinter.MobilePrinterApp
import com.zoro.mobileprinter.R
import com.zoro.mobileprinter.core.keepalive.KeepAliveManager
import com.zoro.mobileprinter.core.settings.PrintSettings
import com.zoro.mobileprinter.core.web.LanPrintServer
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/** 前台服务：保持局域网网页打印常驻，持 CPU/Wi-Fi 锁，锁屏也能访问与打印。 */
@AndroidEntryPoint
class WebPrintService : Service() {

    @Inject lateinit var lanServer: LanPrintServer
    @Inject lateinit var keepAlive: KeepAliveManager
    @Inject lateinit var settings: PrintSettings

    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private val keepAliveHandler = Handler(Looper.getMainLooper())
    private val lockRefreshRunnable = object : Runnable {
        override fun run() {
            if (!lanServer.running.value) return
            keepAlive.refreshWakeLock(KeepAliveManager.OWNER_WEB)
            keepAlive.refreshWifiLock(KeepAliveManager.OWNER_WEB)
            keepAliveHandler.postDelayed(this, LOCK_REFRESH_MS)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            settings.webServerEnabled = false
            lanServer.stop()
            releaseKeepAlive()
            stopSelf()
            return START_NOT_STICKY
        }
        if (!hasForegroundPermission()) {
            Log.w(TAG, "缺少前台服务权限，无法开启网页打印")
            lanServer.reportError(getString(R.string.web_notif_no_perm))
            stopSelf()
            return START_NOT_STICKY
        }
        val alreadyRunning = lanServer.running.value
        val port = lanServer.start()
        if (port == null) {
            settings.webServerEnabled = false
            releaseKeepAlive()
            stopSelf()
            return START_NOT_STICKY
        }
        // 锁屏时 CPU 与 Wi-Fi 都不能休眠，否则 HTTP 监听和打印任务会被冻结
        keepAlive.acquireWakeLock(KeepAliveManager.OWNER_WEB)
        keepAlive.acquireWifiLock(KeepAliveManager.OWNER_WEB)
        if (!alreadyRunning) registerNetworkListener()

        // 前台化失败时只关闭网页服务，绝不让整个 App 进程崩溃
        val foregroundOk = runCatching {
            startAsForeground(lanServer.address.value ?: getString(R.string.web_notif_port, port))
        }.onFailure {
            Log.e(TAG, "startForeground failed", it)
            lanServer.reportError(getString(R.string.web_notif_error, it.message.orEmpty()))
            lanServer.stop()
            releaseKeepAlive()
        }.isSuccess
        if (foregroundOk) {
            keepAliveHandler.removeCallbacks(lockRefreshRunnable)
            keepAliveHandler.postDelayed(lockRefreshRunnable, LOCK_REFRESH_MS)
        } else {
            stopSelf()
        }
        return START_STICKY
    }

    private fun registerNetworkListener() {
        if (networkCallback != null) return
        val cm = getSystemService(ConnectivityManager::class.java) ?: return
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = refreshAddressAndNotification()
            override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) =
                refreshAddressAndNotification()
        }
        runCatching {
            cm.registerDefaultNetworkCallback(callback)
            networkCallback = callback
        }.onFailure { Log.w(TAG, "registerNetworkListener failed", it) }
    }

    /** Wi-Fi 重连 / IP 变化后刷新显示地址与通知，监听 socket 绑定 0.0.0.0 不受影响。 */
    private fun refreshAddressAndNotification() {
        val newAddress = lanServer.refreshAddress() ?: return
        runCatching { startAsForeground(newAddress) }
    }

    private fun unregisterNetworkListener() {
        networkCallback?.let { callback ->
            runCatching { getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(callback) }
            networkCallback = null
        }
    }

    private fun releaseKeepAlive() {
        keepAlive.releaseWifiLock(KeepAliveManager.OWNER_WEB)
        keepAlive.releaseWakeLock(KeepAliveManager.OWNER_WEB)
    }

    private fun hasForegroundPermission(): Boolean {
        if (Build.VERSION.SDK_INT < 34) return true
        return ContextCompat.checkSelfPermission(
            this,
            "android.permission.FOREGROUND_SERVICE_SPECIAL_USE",
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun startAsForeground(address: String) {
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            buildNotification(address),
            if (Build.VERSION.SDK_INT >= 34) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else 0,
        )
    }

    private fun buildNotification(address: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, WebPrintService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, MobilePrinterApp.CHANNEL_PRINT)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(getString(R.string.web_notif_title))
            .setContentText(getString(R.string.web_notif_text, address))
            .setSubText(getString(R.string.web_notif_sub))
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, getString(R.string.close), stopIntent)
            .build()
    }

    override fun onDestroy() {
        keepAliveHandler.removeCallbacks(lockRefreshRunnable)
        unregisterNetworkListener()
        lanServer.stop()
        releaseKeepAlive()
        getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
        super.onDestroy()
    }

    companion object {
        private const val TAG = "WebPrintService"
        private const val NOTIFICATION_ID = 2027
        private const val LOCK_REFRESH_MS = 30_000L
        const val ACTION_STOP = "com.zoro.mobileprinter.action.STOP_WEB_PRINT"

        fun start(context: Context) {
            context.startForegroundService(Intent(context, WebPrintService::class.java))
        }

        fun stop(context: Context) {
            context.startService(Intent(context, WebPrintService::class.java).setAction(ACTION_STOP))
        }
    }
}
