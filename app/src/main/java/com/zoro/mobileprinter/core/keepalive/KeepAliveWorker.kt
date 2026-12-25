package com.zoro.mobileprinter.core.keepalive

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.zoro.mobileprinter.core.settings.PrintSettings
import com.zoro.mobileprinter.service.PeerShareService
import com.zoro.mobileprinter.service.PrintQueueScheduler
import com.zoro.mobileprinter.service.WebPrintService
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

/** 开机 / 升级后的延迟补发：恢复网页打印服务与未完成的打印任务。 */
@HiltWorker
class KeepAliveWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val settings: PrintSettings,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        KeepAliveScheduler.schedule(applicationContext)
        if (settings.webServerEnabled) {
            runCatching { WebPrintService.start(applicationContext) }
        }
        if (settings.peerShareEnabled) {
            runCatching { PeerShareService.start(applicationContext) }
        }
        PrintQueueScheduler.scheduleRetry(applicationContext)
        return Result.success()
    }
}
