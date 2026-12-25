package com.zoro.mobileprinter.core.keepalive

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.net.wifi.WifiManager
import android.provider.Settings
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 锁屏 / Doze 保活核心。
 *
 * 1. PARTIAL_WAKE_LOCK：屏幕关闭时保持 CPU 运行，保证 USB Bulk 写入与 HTTP accept 不被挂起。
 * 2. WifiLock：防止锁屏后 Wi-Fi 进入省电休眠，保证局域网设备随时能连上网页服务。
 * 3. 电池优化白名单检测与一键设置入口：Android 6+ 的 Doze 会冻结未加白名单应用的网络，
 *    仅靠 WakeLock 挡不住 Doze，必须引导用户把「快印」加入电池优化白名单。
 *
 * 多个服务可同时持有锁，用 owner 集合做引用计数，避免一方释放影响另一方。
 */
@Singleton
class KeepAliveManager @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    private val wifiManager = context.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager

    private val wakeLock: PowerManager.WakeLock =
        powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "kuaiyin:keepalive").apply {
            setReferenceCounted(false)
        }
    private val wifiLock: WifiManager.WifiLock? = runCatching {
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            WifiManager.WIFI_MODE_FULL_LOW_LATENCY
        } else {
            @Suppress("DEPRECATION")
            WifiManager.WIFI_MODE_FULL_HIGH_PERF
        }
        wifiManager?.createWifiLock(mode, "kuaiyin:lan")
    }.onFailure { Log.w(TAG, "createWifiLock failed", it) }.getOrNull()

    private val wakeOwners = mutableSetOf<String>()
    private val wifiOwners = mutableSetOf<String>()

    /** 持有 CPU 唤醒锁（打印服务、网页服务分别用不同 owner）。 */
    @Synchronized
    fun acquireWakeLock(owner: String) {
        wakeOwners.add(owner)
        if (!wakeLock.isHeld) {
            wakeLock.acquire()
            Log.i(TAG, "PARTIAL_WAKE_LOCK acquired by $owner")
        }
    }

    @Synchronized
    fun releaseWakeLock(owner: String) {
        wakeOwners.remove(owner)
        if (wakeOwners.isEmpty() && wakeLock.isHeld) {
            wakeLock.release()
            Log.i(TAG, "PARTIAL_WAKE_LOCK released")
        }
    }

    /**
     * 强制重新注册唤醒锁。
     * 部分国产 ROM 会在锁屏时强制回收 WakeLock，但 Java 层 isHeld 仍可能为 true，
     * 因此先 release 再 acquire，确保系统侧重新登记。
     */
    @Synchronized
    fun refreshWakeLock(owner: String) {
        if (owner !in wakeOwners) return
        runCatching {
            if (wakeLock.isHeld) wakeLock.release()
            wakeLock.acquire()
        }.onFailure { Log.w(TAG, "refreshWakeLock failed", it) }
    }

    /** 持有高性能 Wi-Fi 锁，保证锁屏时局域网 HTTP 可访问。 */
    @Synchronized
    fun acquireWifiLock(owner: String) {
        val lock = wifiLock ?: return
        wifiOwners.add(owner)
        if (!lock.isHeld) {
            runCatching {
                lock.acquire()
                Log.i(TAG, "WifiLock acquired by $owner")
            }.onFailure { Log.w(TAG, "WifiLock acquire failed", it) }
        }
    }

    @Synchronized
    fun releaseWifiLock(owner: String) {
        val lock = wifiLock ?: return
        wifiOwners.remove(owner)
        if (wifiOwners.isEmpty() && lock.isHeld) {
            runCatching { lock.release() }
            Log.i(TAG, "WifiLock released")
        }
    }

    /** 强制重新注册 Wi-Fi 锁，对抗 ROM 锁屏回收。 */
    @Synchronized
    fun refreshWifiLock(owner: String) {
        val lock = wifiLock ?: return
        if (owner !in wifiOwners) return
        runCatching {
            if (lock.isHeld) lock.release()
            lock.acquire()
        }.onFailure { Log.w(TAG, "refreshWifiLock failed", it) }
    }

    /** 是否已加入电池优化白名单（未加入时锁屏一段时间后会进入 Doze 冻结网络）。 */
    fun isIgnoringBatteryOptimizations(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
        return runCatching {
            powerManager.isIgnoringBatteryOptimizations(context.packageName)
        }.getOrDefault(false)
    }

    /** 系统是否正在限制本应用后台运行（部分国产 ROM 会返回 true）。 */
    fun isBackgroundRestricted(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
        return runCatching { activityManager?.isBackgroundRestricted == true }.getOrDefault(false)
    }

    /** 一键打开「忽略电池优化」授权页；若系统不支持则回退到应用详情页。 */
    fun batteryOptimizationIntent(): Intent {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val intent = Intent(
                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:${context.packageName}"),
            )
            if (intent.resolveActivity(context.packageManager) != null) return intent
        }
        return appDetailsIntent()
    }

    /** 打开应用详情页，供用户手动允许「自启动 / 后台运行 / 锁定后台」。 */
    fun appDetailsIntent(): Intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.parse("package:${context.packageName}"),
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    companion object {
        private const val TAG = "KeepAliveManager"
        const val OWNER_WEB = "web_print"
        const val OWNER_PRINT = "print_job"
        const val OWNER_PEER = "peer_share"
    }
}
