package com.zoro.mobileprinter.ui.screen

import com.zoro.mobileprinter.R
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.zoro.mobileprinter.core.preview.PreviewRequest
import com.zoro.mobileprinter.core.preview.PreviewTiming
import kotlinx.coroutines.delay

/**
 * 打印预览页：显示首页内容、黑白/彩色与份数，10 秒无操作自动开始打印。
 * 点「取消」或按返回键 / 点外部都视为取消，不会触发出纸。
 */
@Composable
fun PrintPreviewDialog(
    request: PreviewRequest,
    onPrintNow: () -> Unit,
    onCancel: () -> Unit,
) {
    var remaining by remember(request.deadlineAt) {
        mutableLongStateOf(PreviewTiming.remainingMillis(request.deadlineAt))
    }
    LaunchedEffect(request.deadlineAt) {
        while (true) {
            remaining = PreviewTiming.remainingMillis(request.deadlineAt)
            if (remaining <= 0L) break
            delay(100)
        }
    }
    val seconds = ((remaining + 999) / 1000).toInt().coerceAtLeast(0)
    val progress = (1f - remaining.toFloat() / PreviewTiming.AUTO_PRINT_DELAY_MS).coerceIn(0f, 1f)
    val previewImage = remember(request.previewBitmap) { request.previewBitmap?.asImageBitmap() }

    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(dismissOnBackPress = true, dismissOnClickOutside = true),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(Color(0xFFF4F8F7))
                .padding(horizontal = 20.dp, vertical = 22.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Rounded.Print,
                    contentDescription = null,
                    tint = Color(0xFF1F9D6B),
                    modifier = Modifier.size(24.dp),
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.preview_title), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color(0xFF132A24))
                    Text(
                        request.fileName,
                        fontSize = 13.sp,
                        color = Color(0xFF6B817A),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            // 白底纸张预览区：等比居中，不变形、透明区域保持白底
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(360.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xFFE7EFEC)),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .fillMaxHeight(0.92f)
                        .aspectRatio(0.707f)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.White),
                    contentAlignment = Alignment.Center,
                ) {
                    if (previewImage != null) {
                        Image(
                            bitmap = previewImage,
                            contentDescription = stringResource(R.string.preview_content_desc),
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Fit,
                        )
                    } else {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                Icons.Rounded.Description,
                                contentDescription = null,
                                tint = Color(0xFF9BB2AA),
                                modifier = Modifier.size(42.dp),
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                stringResource(R.string.preview_generating),
                                fontSize = 14.sp,
                                color = Color(0xFF6B817A),
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(
                        R.string.preview_option,
                        stringResource(if (request.monochrome) R.string.web_mono else R.string.web_colored),
                        request.copies,
                    ),
                    fontSize = 14.sp,
                    color = Color(0xFF132A24),
                )
                Text(
                    if (seconds > 0) stringResource(R.string.preview_auto, seconds) else stringResource(R.string.preview_starting),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color(0xFF1F9D6B),
                )
            }
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
                color = Color(0xFF1F9D6B),
                trackColor = Color(0xFFDCE8E3),
            )

            Spacer(Modifier.height(20.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier.weight(1f).height(50.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFF132A24)),
                ) {
                    Text(stringResource(R.string.cancel), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                }
                Button(
                    onClick = onPrintNow,
                    modifier = Modifier.weight(1.4f).height(50.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1F9D6B)),
                ) {
                    Text(stringResource(R.string.preview_print_now), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
            }
        }
    }
}
