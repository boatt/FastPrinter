package com.zoro.mobileprinter.core.preview

import android.graphics.Bitmap
import android.net.Uri
import com.zoro.mobileprinter.core.driver.TestPageFactory
import com.zoro.mobileprinter.core.model.ColorMode
import com.zoro.mobileprinter.core.model.DocumentType
import com.zoro.mobileprinter.core.model.PrintOptions
import com.zoro.mobileprinter.core.render.AndroidDocumentRenderer
import com.zoro.mobileprinter.core.settings.PrintSettings
import com.zoro.mobileprinter.data.db.PrintJobEntity
import com.zoro.mobileprinter.data.repository.PrintJobRepository
import com.zoro.mobileprinter.service.PrintForegroundService
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** 纯计时逻辑，便于单元测试。 */
object PreviewTiming {
    const val AUTO_PRINT_DELAY_MS = 10_000L

    fun remainingMillis(deadlineAt: Long, now: Long = System.currentTimeMillis()): Long =
        (deadlineAt - now).coerceAtLeast(0L)
}

data class PreviewRequest(
    val jobId: Long,
    val fileName: String,
    val previewBitmap: Bitmap?,
    val monochrome: Boolean,
    val copies: Int,
    val deadlineAt: Long,
) {
    val optionText: String get() = "${if (monochrome) "黑白" else "彩色"} · $copies 份"
}

/**
 * 打印预览闸门：收口在打印服务执行任务之前，覆盖本地文件、测试页、
 * 微信分享、局域网网页与手机互传所有入口。
 *
 * 开启预览时先展示第一页预览并等待用户决定；10 秒无操作自动放行打印。
 * 计时器由闸门自身持有，即使 Activity 不在前台或锁屏也不会卡住队列。
 */
@Singleton
class PrintPreviewGate @Inject constructor(
    private val settings: PrintSettings,
    private val renderer: AndroidDocumentRenderer,
    private val jobRepository: PrintJobRepository,
) {
    private val _pending = MutableStateFlow<PreviewRequest?>(null)
    val pending: StateFlow<PreviewRequest?> = _pending.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var decision: CompletableDeferred<Boolean>? = null
    private var timer: Job? = null

    /** 返回 true 表示允许继续打印；false 表示用户取消，任务已标记为 CANCELLED。 */
    suspend fun awaitApproval(job: PrintJobEntity): Boolean {
        if (!settings.printPreviewEnabled) return true

        val bitmap = runCatching { renderPreview(job) }.getOrNull()
        val request = PreviewRequest(
            jobId = job.id,
            fileName = job.fileName,
            previewBitmap = bitmap,
            monochrome = job.grayscale,
            copies = job.copies,
            deadlineAt = System.currentTimeMillis() + PreviewTiming.AUTO_PRINT_DELAY_MS,
        )
        val deferred = CompletableDeferred<Boolean>()
        synchronized(this) {
            decision?.complete(true)
            decision = deferred
            timer?.cancel()
            _pending.value = request
        }
        if (!deferred.isCompleted) {
            timer = scope.launch {
                delay(PreviewTiming.AUTO_PRINT_DELAY_MS)
                confirm()
            }
        }
        val approved = try {
            deferred.await()
        } finally {
            timer?.cancel()
            timer = null
            synchronized(this) {
                if (decision === deferred) {
                    decision = null
                    _pending.value?.previewBitmap?.recycle()
                    _pending.value = null
                }
            }
        }
        if (!approved) {
            jobRepository.cancelJob(job.id)
        }
        return approved
    }

    /** 用户点「立即打印」或 10 秒超时自动触发。 */
    fun confirm() {
        synchronized(this) { decision?.complete(true); Unit }
    }

    /** 用户点「取消」：不打印该任务。 */
    fun cancel() {
        synchronized(this) { decision?.complete(false); Unit }
    }

    /** 打印服务停止时清理未完成的预览，避免残留弹窗。 */
    fun abort() {
        synchronized(this) {
            timer?.cancel()
            timer = null
            decision?.complete(false)
            decision = null
            _pending.value?.previewBitmap?.recycle()
            _pending.value = null
            Unit
        }
    }

    private suspend fun renderPreview(job: PrintJobEntity): Bitmap? {
        if (job.fileName == PrintForegroundService.BUILTIN_TEST_PAGE) {
            return TestPageFactory.previewBitmap(monochrome = job.grayscale)
        }
        val uri = job.fileUri?.let { Uri.parse(it) } ?: return null
        val type = runCatching { DocumentType.valueOf(job.fileType) }
            .getOrDefault(DocumentType.PDF)
        val options = PrintOptions(
            copies = job.copies,
            colorMode = runCatching { ColorMode.valueOf(job.colorMode) }
                .getOrDefault(ColorMode.MONOCHROME),
            scalePercent = job.scalePercent,
            pageRange = "1",
            rotationDegrees = job.rotationDegrees,
            grayscale = job.grayscale,
        )
        return renderer.renderPreview(uri, type, options)
    }
}
