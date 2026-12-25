package com.zoro.mobileprinter.service

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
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
import com.zoro.mobileprinter.core.peer.PeerDiscovery
import com.zoro.mobileprinter.core.peer.PeerTransferServer
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * 常驻前台服务：维持「手机互传」的 UDP 发现与 TCP 接收服务，
 * 持 CPU/Wi-Fi 锁，锁屏时另一台手机也能把文件发过来并自动打印。
 */
@AndroidEntryPoint
class PeerShareService : Service() {

    @Inject lateinit var peerServer: PeerTransferServer
    @Inject lateinit var discovery: PeerDiscovery
    @Inject lateinit var keepAlive: KeepAliveManager

    private val handler = Handler(Looper.getMainLooper())
    private val lockRefreshRunnable = object : Runnable {
        override fun run() {
            if (peerServer.port == null) return
            keepAlive.refreshWakeLock(KeepAliveManager.OWNER_PEER)
            keepAlive.refreshWifiLock(KeepAliveManager.OWNER_PEER)
            handler.postDelayed(this, LOCK_REFRESH_MS)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!hasForegroundPermission()) {
            Log.w(TAG, "缺少前台服务权限，无法开启手机互传")
            stopSelf()
            return START_NOT_STICKY
        }
        val port = peerServer.start()
        if (port == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        discovery.start()
        discovery.refresh()
        keepAlive.acquireWakeLock(KeepAliveManager.OWNER_PEER)
        keepAlive.acquireWifiLock(KeepAliveManager.OWNER_PEER)

        val foregroundOk = runCatching {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                buildNotification(),
                if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0,
            )
        }.onFailure { Log.e(TAG, "startForeground failed", it) }.isSuccess
        if (foregroundOk) {
            handler.removeCallbacks(lockRefreshRunnable)
            handler.postDelayed(lockRefreshRunnable, LOCK_REFRESH_MS)
        } else {
            stopSelf()
        }
        return START_STICKY
    }

    private fun hasForegroundPermission(): Boolean {
        if (Build.VERSION.SDK_INT < 34) return true
        return ContextCompat.checkSelfPermission(
            this,
            "android.permission.FOREGROUND_SERVICE_SPECIAL_USE",
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, MobilePrinterApp.CHANNEL_PRINT)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(getString(R.string.peer_notif_title))
            .setContentText(getString(R.string.peer_notif_text))
            .setOngoing(true)
            .setContentIntent(openIntent)
            .build()
    }

    override fun onDestroy() {
        handler.removeCallbacks(lockRefreshRunnable)
        discovery.stop()
        peerServer.stop()
        keepAlive.releaseWifiLock(KeepAliveManager.OWNER_PEER)
        keepAlive.releaseWakeLock(KeepAliveManager.OWNER_PEER)
        runCatching { getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID) }
        super.onDestroy()
    }

    companion object {
        private const val TAG = "PeerShareService"
        private const val NOTIFICATION_ID = 2028
        private const val LOCK_REFRESH_MS = 30_000L
        const val ACTION_STOP = "com.zoro.mobileprinter.action.STOP_PEER_SHARE"

        fun start(context: Context) {
            runCatching { context.startForegroundService(Intent(context, PeerShareService::class.java)) }
        }

        fun stop(context: Context) {
            runCatching {
                context.startService(Intent(context, PeerShareService::class.java).setAction(ACTION_STOP))
            }
        }
    }
}
