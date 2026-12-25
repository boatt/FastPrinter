package com.zoro.mobileprinter.core.keepalive

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.zoro.mobileprinter.core.settings.PrintSettings
import com.zoro.mobileprinter.service.PeerShareService
import com.zoro.mobileprinter.service.PrintQueueScheduler
import com.zoro.mobileprinter.service.WebPrintService

/**
 * 系统事件与定时看门狗接收器。
 *
 * 后台启动前台服务受 Android 12+ 限制，这里全部 runCatching 兜底：
 * 成功则锁屏/开机后自动恢复，被系统拒绝时保持开关与任务持久化，等用户打开 App 后自动续上。
 */
class KeepAliveReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            KeepAliveScheduler.ACTION_TICK,
            -> {
                KeepAliveScheduler.schedule(context)
                if (intent.action != KeepAliveScheduler.ACTION_TICK) {
                    KeepAliveScheduler.scheduleBootRestore(context)
                }
                // 网页打印与手机互传开关均为持久化状态；仅用户主动打开/关闭时才变更
                val settings = PrintSettings(context)
                if (settings.webServerEnabled) {
                    runCatching { WebPrintService.start(context) }
                }
                if (settings.peerShareEnabled) {
                    runCatching { PeerShareService.start(context) }
                }
                // 有未完成打印任务时由 WorkManager 触发队列服务
                PrintQueueScheduler.scheduleRetry(context)
            }
        }
    }
}
