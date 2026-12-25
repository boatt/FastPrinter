package com.zoro.mobileprinter.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zoro.mobileprinter.core.peer.PeerDevice
import com.zoro.mobileprinter.core.peer.PeerIncomingRequest
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

private val PeerGreen = Color(0xFF1F9D6B)
private val PeerInk = Color(0xFF132A24)
private val PeerMuted = Color(0xFF6B817A)
private val PeerLine = Color(0xFFE8EFED)
private val PeerWhite = Color(0xFFFFFFFF)
private val PeerSoft = Color(0xFFE7F6EE)

/** 选择局域网内另一台快印手机，把文件发过去打印。 */
@Composable
fun PeerShareDialog(
    devices: List<PeerDevice>,
    localName: String,
    localHasPrinter: Boolean,
    enabled: Boolean,
    sendingTo: String?,
    onEnabledChange: (Boolean) -> Unit,
    onRefresh: () -> Unit,
    onSelectDevice: (PeerDevice) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("手机互传", fontWeight = FontWeight.Bold, color = PeerInk, fontSize = 20.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "两台手机都打开快印、连上同一个 Wi-Fi，选一台手机发文件过去，对方确认后就会直接打印。",
                    fontSize = 13.sp,
                    color = PeerMuted,
                    lineHeight = 19.sp,
                )
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(PeerSoft)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Smartphone, contentDescription = null, tint = PeerGreen, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("本机：$localName", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = PeerInk, modifier = Modifier.weight(1f))
                    Text(if (localHasPrinter) "已连打印机" else "未连打印机", fontSize = 12.sp, color = PeerGreen)
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFFF6F9F8))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("后台接收互传", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = PeerInk)
                        Text("关闭后不再常驻和广播，打开本页会自动开启", fontSize = 11.sp, color = PeerMuted)
                    }
                    Switch(checked = enabled, onCheckedChange = onEnabledChange)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("附近的手机", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = PeerInk, modifier = Modifier.weight(1f))
                    TextButton(onClick = onRefresh) { Text("刷新", color = PeerGreen, fontSize = 13.sp) }
                }
                if (devices.isEmpty()) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(PeerLine)
                            .padding(vertical = 22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text("正在寻找附近的手机…", fontSize = 14.sp, color = PeerMuted)
                        Spacer(Modifier.height(4.dp))
                        Text("请让另一台手机也打开快印", fontSize = 12.sp, color = PeerMuted)
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        devices.forEach { device ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (sendingTo == device.name) PeerSoft else Color(0xFFF6F9F8))
                                    .clickable(enabled = sendingTo == null) { onSelectDevice(device) }
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    Modifier.size(36.dp).clip(CircleShape).background(PeerSoft),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(Icons.Rounded.Smartphone, contentDescription = null, tint = PeerGreen, modifier = Modifier.size(20.dp))
                                }
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(device.name, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = PeerInk)
                                    Text(
                                        if (sendingTo == device.name) "正在发送…" else "点此选择文件发送",
                                        fontSize = 12.sp,
                                        color = PeerMuted,
                                    )
                                }
                                if (device.hasPrinter) {
                                    Row(
                                        Modifier
                                            .clip(RoundedCornerShape(50))
                                            .background(PeerSoft)
                                            .padding(horizontal = 9.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(Icons.Rounded.Print, contentDescription = null, tint = PeerGreen, modifier = Modifier.size(13.dp))
                                        Spacer(Modifier.width(3.dp))
                                        Text("已连打印机", fontSize = 11.sp, color = PeerGreen)
                                    }
                                } else {
                                    Text("未连打印机", fontSize = 11.sp, color = PeerMuted)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭", color = PeerGreen) }
        },
    )
}

/** 收到另一台手机发来的文件：接受 / 拒绝，点弹窗外等同拒绝，10 秒无操作自动接受。 */
@Composable
fun PeerIncomingDialog(
    request: PeerIncomingRequest,
    onAccept: () -> Unit,
    onReject: () -> Unit,
) {
    var seconds by remember(request.id) { mutableIntStateOf(request.remainingSeconds) }
    LaunchedEffect(request.id) {
        while (isActive) {
            seconds = request.remainingSeconds
            delay(500)
        }
    }
    val sizeText = when {
        request.fileSize >= 1024 * 1024 -> String.format("%.1f MB", request.fileSize / (1024.0 * 1024.0))
        request.fileSize >= 1024 -> "${request.fileSize / 1024} KB"
        else -> "${request.fileSize} B"
    }
    AlertDialog(
        onDismissRequest = onReject,
        title = { Text("收到打印文件", fontWeight = FontWeight.Bold, color = PeerInk, fontSize = 20.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("来自：${request.fromName}", fontSize = 15.sp, color = PeerInk)
                Text("文件：${request.fileName}（$sizeText）", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = PeerInk)
                Text(
                    "${request.copies} 份 · ${if (request.color) "彩色" else "黑白"}",
                    fontSize = 13.sp,
                    color = PeerMuted,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    "$seconds 秒后自动接受并打印",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = PeerGreen,
                )
                Text("点弹窗外面或「拒绝」就不会打印", fontSize = 12.sp, color = PeerMuted)
            }
        },
        dismissButton = {
            TextButton(onClick = onReject) { Text("拒绝", color = PeerMuted) }
        },
        confirmButton = {
            Button(
                onClick = onAccept,
                colors = ButtonDefaults.buttonColors(containerColor = PeerGreen),
            ) { Text("接受并打印", color = PeerWhite) }
        },
    )
}
