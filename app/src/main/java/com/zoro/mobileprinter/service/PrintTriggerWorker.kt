package com.zoro.mobileprinter.service

import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.first

/**
 * WorkManager 持久化触发入口：把待处理任务交给前台服务执行。
 *
 * 注意：WorkManager 本身不持有 USB UsbDeviceConnection；Android 15+ 对后台启动
 * connectedDevice 类型前台服务有限制，因此主入口仍是用户在 App 内点击打印，
 * 本 Worker 仅用于系统允许时的延迟重试/开机后补发。
 */
@HiltWorker
class PrintTriggerWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val jobRepository: com.zoro.mobileprinter.data.repository.PrintJobRepository,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val pending = jobRepository.observeAll().first().any {
            it.status == com.zoro.mobileprinter.core.model.PrintJobStatus.PENDING.name
        }
        if (!pending) return Result.success()
        return try {
            PrintForegroundService.start(applicationContext)
            Result.success()
        } catch (e: IllegalStateException) {
            // 后台启动前台服务被系统限制时保留 PENDING 状态，等用户回到 App 后重新开始
            Log.w("PrintTriggerWorker", "后台启动前台服务受限：${e.message}")
            Result.retry()
        }
    }
}

object PrintQueueScheduler {
    private const val WORK_NAME = "drain_print_queue"

    fun scheduleRetry(context: Context) {
        val request = OneTimeWorkRequestBuilder<PrintTriggerWorker>().build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.KEEP, request)
    }
}
