package com.zoro.mobileprinter.ui.screen

import com.zoro.mobileprinter.R
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zoro.mobileprinter.core.model.PrintErrorCode
import com.zoro.mobileprinter.core.model.PrintJobStatus
import com.zoro.mobileprinter.data.db.PrintJobEntity
import com.zoro.mobileprinter.service.PrintForegroundService
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class HistoryFilter(@param:StringRes val labelRes: Int) {
    ALL(R.string.hist_all), PENDING(R.string.hist_pending), ACTIVE(R.string.hist_printing), DONE(R.string.hist_done), FAILED(R.string.hist_failed),
}

private val Bg = Color(0xFFF4F8F7)
private val MintStart = Color(0xFFDDF6EA)
private val Green = Color(0xFF1F9D6B)
private val Ink = Color(0xFF132A24)
private val Muted = Color(0xFF6B817A)
private val White = Color(0xFFFFFFFF)
private val Line = Color(0xFFE8EFED)
private val Red = Color(0xFFD9534F)
private val Amber = Color(0xFFD98A2B)
private val Blue = Color(0xFF3B82C4)

private val timeFormat = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault())

@Composable
fun HistoryScreen(
    jobs: List<PrintJobEntity>,
    onBack: () -> Unit,
    onCancelJob: (PrintJobEntity) -> Unit,
    onCancelAllPending: () -> Unit,
    onRetry: (PrintJobEntity) -> Unit,
    onDelete: (PrintJobEntity) -> Unit,
    onClearFinished: () -> Unit,
) {
    var filter by remember { mutableStateOf(HistoryFilter.ALL) }

    val waitingCount = jobs.count { it.isWaiting() }
    val printingCount = jobs.count { it.isPrinting() }
    val doneCount = jobs.count { it.status == PrintJobStatus.SUCCESS.name }
    val failedCount = jobs.count { it.status == PrintJobStatus.FAILED.name || it.status == PrintJobStatus.CANCELLED.name }
    val queueCount = waitingCount + printingCount

    val visible = when (filter) {
        HistoryFilter.ALL -> jobs
        HistoryFilter.PENDING -> jobs.filter { it.isWaiting() }
        HistoryFilter.ACTIVE -> jobs.filter { it.isPrinting() }
        HistoryFilter.DONE -> jobs.filter { it.status == PrintJobStatus.SUCCESS.name }
        HistoryFilter.FAILED -> jobs.filter { it.status == PrintJobStatus.FAILED.name || it.status == PrintJobStatus.CANCELLED.name }
    }.sortedByDescending { it.id }

    Column(
        Modifier
            .fillMaxSize()
            .background(Bg)
            .statusBarsPadding()
            .padding(horizontal = 20.dp, vertical = 18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircleIconButton(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back), onBack)
            Spacer(Modifier.width(12.dp))
            Text(stringResource(R.string.hist_title), fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Ink)
            Spacer(Modifier.weight(1f))
            if (filter == HistoryFilter.PENDING) {
                if (queueCount > 0) {
                    TextButton(onClick = onCancelAllPending) {
                        Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp), tint = Red)
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.hist_cancel_all), fontSize = 14.sp, color = Red)
                    }
                }
            } else if (doneCount + failedCount > 0) {
                TextButton(onClick = onClearFinished) {
                    Text(stringResource(R.string.hist_clear), fontSize = 14.sp, color = Muted)
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(stringResource(HistoryFilter.ALL.labelRes), filter == HistoryFilter.ALL, Modifier.weight(1f)) { filter = HistoryFilter.ALL }
            FilterChip(stringResource(R.string.hist_tab_pending, waitingCount), filter == HistoryFilter.PENDING, Modifier.weight(1f)) { filter = HistoryFilter.PENDING }
            FilterChip(stringResource(R.string.hist_tab_printing, printingCount), filter == HistoryFilter.ACTIVE, Modifier.weight(1f)) { filter = HistoryFilter.ACTIVE }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(stringResource(R.string.hist_tab_done, doneCount), filter == HistoryFilter.DONE, Modifier.weight(1f)) { filter = HistoryFilter.DONE }
            FilterChip(stringResource(R.string.hist_tab_failed, failedCount), filter == HistoryFilter.FAILED, Modifier.weight(1f)) { filter = HistoryFilter.FAILED }
            Spacer(Modifier.weight(1f))
        }

        Spacer(Modifier.height(16.dp))
        if (visible.isEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = White),
                elevation = CardDefaults.cardElevation(0.dp),
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 48.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(Icons.Rounded.History, contentDescription = null, tint = MintStart, modifier = Modifier.size(56.dp))
                    Spacer(Modifier.height(12.dp))
                    Text(
                        if (filter == HistoryFilter.PENDING) stringResource(R.string.hist_no_pending) else stringResource(R.string.hist_empty),
                        fontSize = 18.sp, fontWeight = FontWeight.Medium, color = Ink,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        when (filter) {
                            HistoryFilter.PENDING -> stringResource(R.string.hist_pending_hint)
                            else -> stringResource(R.string.hist_empty_hint)
                        },
                        fontSize = 14.sp, color = Muted,
                    )
                }
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(visible, key = { it.id }) { job ->
                    JobRecordCard(
                        job = job,
                        onCancel = { onCancelJob(job) },
                        onRetry = { onRetry(job) },
                        onDelete = { onDelete(job) },
                    )
                }
                item { Spacer(Modifier.height(12.dp)) }
            }
        }
    }
}

@Composable
private fun JobRecordCard(
    job: PrintJobEntity,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onDelete: () -> Unit,
) {
    val status = runCatching { PrintJobStatus.valueOf(job.status) }
        .getOrDefault(PrintJobStatus.FAILED)
    val statusInfo: Triple<String, Color, ImageVector> = when (status) {
        PrintJobStatus.SUCCESS -> Triple(stringResource(R.string.hist_done), Green, Icons.Rounded.CheckCircle)
        PrintJobStatus.FAILED -> Triple(stringResource(R.string.hist_failed), Red, Icons.Rounded.ErrorOutline)
        PrintJobStatus.CANCELLED -> Triple(stringResource(R.string.hist_cancelled), Muted, Icons.Rounded.Close)
        PrintJobStatus.PENDING, PrintJobStatus.WAITING_PRINTER -> Triple(stringResource(R.string.hist_waiting), Amber, Icons.Rounded.Schedule)
        else -> Triple(stringResource(R.string.hist_printing), Blue, Icons.Rounded.Schedule)
    }
    val (label, color, icon) = statusInfo
    val title = if (job.fileName == PrintForegroundService.BUILTIN_TEST_PAGE) {
        stringResource(R.string.hist_test_page)
    } else job.fileName

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = White),
        elevation = CardDefaults.cardElevation(0.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(color.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        stringResource(R.string.hist_item_meta, timeFormat.format(Date(job.createdAt)), job.copies),
                        fontSize = 13.sp,
                        color = Muted,
                    )
                }
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(color.copy(alpha = 0.12f))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = color)
                }
            }

            if (status == PrintJobStatus.FAILED || status == PrintJobStatus.CANCELLED) {
                Spacer(Modifier.height(10.dp))
                Text(friendlyError(job.errorCode, status), fontSize = 14.sp, color = if (status == PrintJobStatus.FAILED) Red else Muted)
            }

            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (job.isActive()) {
                    TextButton(onClick = onCancel) { Text(stringResource(R.string.hist_cancel), fontSize = 14.sp, color = Amber) }
                } else {
                    TextButton(onClick = onRetry) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp), tint = Green)
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.hist_reprint), fontSize = 14.sp, color = Green)
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.hist_delete), tint = Muted, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun FilterChip(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) Green else White)
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = if (selected) White else Ink)
    }
}

/** 已入队但还没开始打印、正在等待打印机的任务。 */
private fun PrintJobEntity.isWaiting(): Boolean = status in setOf(
    PrintJobStatus.PENDING.name,
    PrintJobStatus.WAITING_PRINTER.name,
)

/** 正在连接 / 渲染 / 发送中的任务。 */
private fun PrintJobEntity.isPrinting(): Boolean = status in setOf(
    PrintJobStatus.CONNECTING.name,
    PrintJobStatus.RENDERING.name,
    PrintJobStatus.SENDING.name,
)

private fun PrintJobEntity.isActive(): Boolean = isWaiting() || isPrinting()

@Composable
private fun friendlyError(errorCode: String, status: PrintJobStatus): String {
    if (status == PrintJobStatus.CANCELLED) return stringResource(R.string.hist_cancelled_msg)
    return when (runCatching { PrintErrorCode.valueOf(errorCode) }.getOrDefault(PrintErrorCode.UNKNOWN)) {
        PrintErrorCode.USB_PERMISSION_DENIED, PrintErrorCode.PERMISSION_MISSING -> stringResource(R.string.hist_error_permission)
        PrintErrorCode.DEVICE_DISCONNECTED, PrintErrorCode.PRINTER_OFFLINE, PrintErrorCode.PAPER_OUT ->
            stringResource(R.string.hist_error_disconnected)
        PrintErrorCode.SEND_TIMEOUT -> stringResource(R.string.hist_error_timeout)
        PrintErrorCode.INTERFACE_BUSY -> stringResource(R.string.hist_error_busy)
        else -> stringResource(R.string.hist_error_failed)
    }
}
