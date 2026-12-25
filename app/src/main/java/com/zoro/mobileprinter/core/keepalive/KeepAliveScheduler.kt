package com.zoro.mobileprinter.core.keepalive

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager

/**
 * 保活看门狗：每 5 分钟检查一次网页打印开关与待打印任务。
 *
 * 进程仍存活但服务被系统单独回收时，可由本闹钟立即拉起；
 * 若进程已被完全杀掉或手机重启， broadcast 会重新拉起进程并尽力恢复服务，
 * 被系统后台启动策略拒绝时静默等待用户打开 App（开关已持久化，会自动恢复）。
 */
object KeepAliveScheduler {

    const val ACTION_TICK = "com.zoro.mobileprinter.action.KEEPALIVE_TICK"
    private const val REQUEST_CODE = 9001
    private const val INTERVAL_MS = 5 * 60 * 1000L
    private const val BOOT_WORK_NAME = "keepalive_restore_after_boot"

    fun schedule(context: Context) {
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, KeepAliveReceiver::class.java).setAction(ACTION_TICK)
        val pending = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        runCatching {
            alarm.setInexactRepeating(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + INTERVAL_MS,
                INTERVAL_MS,
                pending,
            )
        }
    }

    /** 开机 / 应用升级后交给 WorkManager 再补一次恢复，绕开开机广播瞬间的后台启动限制。 */
    fun scheduleBootRestore(context: Context) {
        val request = OneTimeWorkRequestBuilder<KeepAliveWorker>().build()
        runCatching {
            WorkManager.getInstance(context)
                .enqueueUniqueWork(BOOT_WORK_NAME, ExistingWorkPolicy.REPLACE, request)
        }
    }
}
