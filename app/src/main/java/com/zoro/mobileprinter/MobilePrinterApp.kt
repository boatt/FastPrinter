package com.zoro.mobileprinter

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.zoro.mobileprinter.core.keepalive.KeepAliveScheduler
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class MobilePrinterApp : Application(), Configuration.Provider {

    @Inject lateinit var workerFactory: HiltWorkerFactory

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()
        // WorkManager 延迟到首次真正 getInstance 时初始化（由 Configuration.Provider 提供 HiltWorkerFactory），
        // 避免冷启动同步打开 Room/WorkDatabase 与调度线程池。
        createNotificationChannel()
        KeepAliveScheduler.schedule(this)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_PRINT,
            getString(R.string.channel_print),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.channel_print_desc)
            setShowBadge(false)
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    companion object {
        const val CHANNEL_PRINT = "print_service"
    }
}
