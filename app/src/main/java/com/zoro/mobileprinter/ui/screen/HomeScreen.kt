package com.zoro.mobileprinter.ui.screen

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Bg = Color(0xFFF4F8F7)
private val MintStart = Color(0xFFDDF6EA)
private val MintEnd = Color(0xFFB2E8D4)
private val Green = Color(0xFF1F9D6B)
private val Ink = Color(0xFF132A24)
private val Muted = Color(0xFF6B817A)
private val White = Color(0xFFFFFFFF)
private val Line = Color(0xFFE8EFED)

/** 面向普通用户的设备状态灯效：颜色、节奏与一眼能懂的提示语。 */
enum class DeviceStatus(
    val lightColor: Color,
    val label: String,
    val lightEffect: String,
) {
    BOOTING(Color(0xFF9AAAB0), "正在启动", "白色慢呼吸"),
    PRINTER_MISSING(Color(0xFFF09A38), "检查 USB 或打印机电源", "橙色常亮"),
    DRIVER_MISMATCH(Color(0xFFF09A38), "型号未匹配，正在后台处理", "橙色慢呼吸"),
    READY(Color(0xFF2FB583), "可以打印", "绿色微亮"),
    PRINTING(Color(0xFF2FB583), "正在处理打印任务", "绿色快呼吸"),
    FAULT(Color(0xFFE05252), "打印故障，点设备诊断", "红色双闪"),
}

data class HomeState(
    val connected: Boolean,
    val printerName: String,
    val connectionText: String,
    val todayPages: Int,
    val message: String?,
    val statusLabel: String? = null,
    val historyCount: Int = 0,
    val activeCount: Int = 0,
    val deviceStatus: DeviceStatus = DeviceStatus.READY,
    val webServerOn: Boolean = false,
    val webBannerDismissed: Boolean = false,
    val peerDeviceCount: Int = 0,
)

@Composable
fun HomeScreen(
    state: HomeState,
    onPickFile: () -> Unit,
    onTestPage: () -> Unit,
    onHelp: () -> Unit,
    onSettings: () -> Unit,
    onDeviceInfo: () -> Unit,
    onDiagnose: () -> Unit,
    onHistory: () -> Unit,
    onWebPrint: () -> Unit,
    onPeerShare: () -> Unit,
    onCopyWebAddress: () -> Unit,
    onDismissWebBanner: () -> Unit,
    onDismissMessage: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .background(Bg)
            // 状态栏留白必须放在 verticalScroll 之前，内容滚动时才不会钻进状态栏
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 18.dp),
    ) {
        // 顶部标题栏
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Green),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Print, contentDescription = null, tint = White, modifier = Modifier.size(26.dp))
            }
            Spacer(Modifier.width(12.dp))
            Text("快印", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Ink)
            Spacer(Modifier.weight(1f))
            CircleIconButton(Icons.AutoMirrored.Rounded.HelpOutline, "帮助", onHelp)
            Spacer(Modifier.width(8.dp))
            CircleIconButton(Icons.Rounded.Settings, "设置", onSettings)
        }

        // 网页打印开关一开启就紧跟标题显示提示条，关闭即消失；小 X 仅临时隐藏，不影响服务
        if (state.webServerOn && !state.webBannerDismissed) {
            Spacer(Modifier.height(10.dp))
            WirelessBanner(
                onCopy = onCopyWebAddress,
                onDismiss = onDismissWebBanner,
            )
        }

        Spacer(Modifier.height(16.dp))

        // 非阻塞提示条：随时可以关闭，不会挡住操作
        state.message?.let { msg ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFFE7F6EE))
                    .clickable(onClick = onDismissMessage)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(msg, fontSize = 15.sp, color = Ink, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                Text("关闭", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Green)
            }
            Spacer(Modifier.height(12.dp))
        }

        // 打印机状态大卡
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            colors = CardDefaults.cardColors(containerColor = MintStart),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        ) {
            Box(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(22.dp)) {
                    Row(
                        Modifier
                            .background(White.copy(alpha = 0.85f), RoundedCornerShape(50))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StatusLight(state.deviceStatus)
                        Spacer(Modifier.width(7.dp))
                        Text(
                            state.statusLabel ?: state.deviceStatus.label,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = Ink,
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(
                        state.printerName,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold,
                        color = Ink,
                        lineHeight = 34.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(end = 110.dp),
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(
                        Modifier.clickable(onClick = onDeviceInfo),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(state.connectionText, fontSize = 16.sp, color = Ink)
                        Spacer(Modifier.width(4.dp))
                        Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp), tint = Ink)
                    }
                    Spacer(Modifier.height(20.dp))
                    Box(Modifier.fillMaxWidth().height(1.dp).background(White.copy(alpha = 0.7f)))
                    Spacer(Modifier.height(16.dp))
                    Row {
                        Column(Modifier.weight(1f)) {
                            Text("连接方式", fontSize = 13.sp, color = Muted)
                            Spacer(Modifier.height(4.dp))
                            Text(if (state.connected) "USB 直连" else "未连接", fontSize = 19.sp, fontWeight = FontWeight.SemiBold, color = Ink)
                        }
                        Box(Modifier.width(1.dp).height(44.dp).background(White.copy(alpha = 0.7f)))
                        Spacer(Modifier.width(18.dp))
                        Column(Modifier.weight(1f)) {
                            Text("今日已打印", fontSize = 13.sp, color = Muted)
                            Spacer(Modifier.height(4.dp))
                            Text("${state.todayPages} 页", fontSize = 19.sp, fontWeight = FontWeight.SemiBold, color = Ink)
                        }
                    }
                }
                // 右侧友好打印机插画
                PrinterIllustration(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .width(120.dp)
                        .padding(top = 28.dp, end = 10.dp),
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        // 两大主按钮
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BigActionCard(
                modifier = Modifier.weight(1f),
                filled = true,
                icon = Icons.Rounded.Description,
                title = "文件打印",
                subtitle = "PDF / JPG / PNG",
                onClick = onPickFile,
            )
            BigActionCard(
                modifier = Modifier.weight(1f),
                filled = false,
                icon = Icons.Rounded.Print,
                title = "打印测试页",
                subtitle = "检查打印效果",
                onClick = onTestPage,
            )
        }

        Spacer(Modifier.height(26.dp))
        Text("设备管理", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Ink)
        Spacer(Modifier.height(12.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = White),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        ) {
            Column(Modifier.padding(vertical = 6.dp)) {
                DeviceRow(
                    icon = Icons.AutoMirrored.Rounded.HelpOutline,
                    iconBg = Color(0xFFEFE6FF),
                    iconTint = Color(0xFF8B63D6),
                    title = "设备诊断",
                    value = if (state.connected) "一切正常" else "点此检查",
                    onClick = onDiagnose,
                )
                Divider()
                DeviceRow(
                    icon = Icons.Rounded.History,
                    iconBg = Color(0xFFE6F7F0),
                    iconTint = Green,
                    title = "打印记录",
                    value = when {
                        state.activeCount > 0 -> "打印中 ${state.activeCount} 个"
                        state.historyCount > 0 -> "${state.historyCount} 条记录"
                        else -> "查看全部"
                    },
                    onClick = onHistory,
                )
                Divider()
                DeviceRow(
                    icon = Icons.Rounded.Language,
                    iconBg = Color(0xFFE6F0FF),
                    iconTint = Color(0xFF3B82C4),
                    title = "网页打印",
                    value = if (state.webServerOn) "已开启" else "局域网传文件",
                    onClick = onWebPrint,
                )
                Divider()
                DeviceRow(
                    icon = Icons.Rounded.Smartphone,
                    iconBg = Color(0xFFE6F7F0),
                    iconTint = Green,
                    title = "手机互传",
                    value = if (state.peerDeviceCount > 0) "${state.peerDeviceCount} 台附近手机" else "发给另一台手机",
                    onClick = onPeerShare,
                )
            }
        }

        Spacer(Modifier.height(24.dp))
    }
}

/** 无线打印已开启提示条：绿点 + 文案 + 复制图标 + X；点复制图标复制链接，点 X 临时隐藏（服务照常运行）。 */
@Composable
private fun WirelessBanner(
    onCopy: () -> Unit,
    onDismiss: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFFE7F6EE))
            .padding(start = 14.dp, top = 8.dp, end = 6.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(9.dp)
                .clip(CircleShape)
                .background(Green),
        )
        Spacer(Modifier.width(9.dp))
        Text(
            "无线打印已开启",
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color(0xFF136F4C),
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(4.dp))
        Box(
            Modifier
                .size(32.dp)
                .clip(CircleShape)
                .clickable(onClick = onCopy),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.ContentCopy,
                contentDescription = "复制无线打印地址",
                tint = Color(0xFF136F4C),
                modifier = Modifier.size(18.dp),
            )
        }
        Box(
            Modifier
                .size(30.dp)
                .clip(CircleShape)
                .clickable(onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.Close,
                contentDescription = "临时关闭提示",
                tint = Muted,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/** 设备状态呼吸灯：常亮 / 慢呼吸 / 快呼吸 / 双闪，颜色与节奏对应 DeviceStatus。 */
@Composable
private fun StatusLight(status: DeviceStatus, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "deviceStatus")
    val alpha by when (status) {
        DeviceStatus.BOOTING -> transition.animateFloat(
            initialValue = 0.2f, targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1200), RepeatMode.Reverse),
            label = "boot",
        )
        DeviceStatus.PRINTER_MISSING -> transition.animateFloat(
            initialValue = 1f, targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1000)),
            label = "missing",
        )
        DeviceStatus.DRIVER_MISMATCH -> transition.animateFloat(
            initialValue = 0.3f, targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1100), RepeatMode.Reverse),
            label = "mismatch",
        )
        DeviceStatus.READY -> transition.animateFloat(
            initialValue = 0.85f, targetValue = 0.85f,
            animationSpec = infiniteRepeatable(tween(1000)),
            label = "ready",
        )
        DeviceStatus.PRINTING -> transition.animateFloat(
            initialValue = 0.25f, targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(350), RepeatMode.Reverse),
            label = "printing",
        )
        DeviceStatus.FAULT -> transition.animateFloat(
            initialValue = 1f, targetValue = 1f,
            animationSpec = infiniteRepeatable(
                keyframes {
                    durationMillis = 1600
                    1f at 0
                    0.12f at 160
                    1f at 320
                    0.12f at 480
                    1f at 640
                    0.12f at 1600
                },
            ),
            label = "fault",
        )
    }
    Box(modifier.size(14.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(14.dp)
                .clip(CircleShape)
                .background(status.lightColor.copy(alpha = alpha * 0.28f)),
        )
        Box(
            Modifier
                .size(9.dp)
                .clip(CircleShape)
                .background(status.lightColor.copy(alpha = alpha)),
        )
    }
}

@Composable
fun CircleIconButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(White),
    ) {
        Icon(icon, contentDescription = label, tint = Ink, modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun BigActionCard(
    modifier: Modifier,
    filled: Boolean,
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Card(
        modifier = modifier
            .height(180.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = if (filled) Green else White),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(Modifier.fillMaxSize().padding(18.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = if (filled) White else Green,
                    modifier = Modifier.size(34.dp),
                )
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = null,
                    tint = if (filled) White.copy(alpha = 0.85f) else Muted,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(Modifier.weight(1f))
            Text(title, fontSize = 23.sp, fontWeight = FontWeight.Bold, color = if (filled) White else Ink)
            Spacer(Modifier.height(4.dp))
            Text(subtitle, fontSize = 13.sp, color = if (filled) White.copy(alpha = 0.85f) else Muted)
        }
    }
}

@Composable
private fun DeviceRow(
    icon: ImageVector,
    iconBg: Color,
    iconTint: Color,
    title: String,
    value: String,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(iconBg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(14.dp))
        Text(title, fontSize = 17.sp, fontWeight = FontWeight.Medium, color = Ink, modifier = Modifier.weight(1f))
        Text(value, fontSize = 14.sp, color = Muted)
        Spacer(Modifier.width(4.dp))
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = Muted, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun Divider() {
    Box(Modifier.padding(horizontal = 18.dp).fillMaxWidth().height(1.dp).background(Line))
}

@Composable
private fun PrinterIllustration(modifier: Modifier) {
    Canvas(modifier.aspectRatio(1.25f)) {
        val w = size.width
        val h = size.height
        val body = Color(0xFFF7FBFA)
        val outline = Color(0xFF5D8B7E)
        val accent = Color(0xFF2FB583)
        // 上方出来的一张纸
        drawRoundRect(
            color = White,
            topLeft = Offset(w * 0.28f, h * 0.06f),
            size = Size(w * 0.44f, h * 0.42f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(6f, 6f),
        )
        drawRoundRect(
            color = accent.copy(alpha = 0.6f),
            topLeft = Offset(w * 0.34f, h * 0.14f),
            size = Size(w * 0.30f, h * 0.025f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(2f, 2f),
        )
        drawRoundRect(
            color = accent.copy(alpha = 0.35f),
            topLeft = Offset(w * 0.34f, h * 0.21f),
            size = Size(w * 0.22f, h * 0.025f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(2f, 2f),
        )
        // 机身
        drawRoundRect(
            color = body,
            topLeft = Offset(w * 0.08f, h * 0.36f),
            size = Size(w * 0.84f, h * 0.46f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(16f, 16f),
        )
        drawRoundRect(
            color = outline.copy(alpha = 0.35f),
            topLeft = Offset(w * 0.08f, h * 0.36f),
            size = Size(w * 0.84f, h * 0.46f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(16f, 16f),
            style = Stroke(width = 2.5f),
        )
        // 出纸口
        drawRoundRect(
            color = Color(0xFFD7E6E1),
            topLeft = Offset(w * 0.18f, h * 0.56f),
            size = Size(w * 0.64f, h * 0.16f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(6f, 6f),
        )
        // 出具的纸
        drawRoundRect(
            color = White,
            topLeft = Offset(w * 0.24f, h * 0.64f),
            size = Size(w * 0.52f, h * 0.28f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(4f, 4f),
        )
        drawRoundRect(
            color = accent.copy(alpha = 0.55f),
            topLeft = Offset(w * 0.31f, h * 0.72f),
            size = Size(w * 0.38f, h * 0.025f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(2f, 2f),
        )
        drawRoundRect(
            color = accent.copy(alpha = 0.3f),
            topLeft = Offset(w * 0.31f, h * 0.79f),
            size = Size(w * 0.26f, h * 0.025f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(2f, 2f),
        )
        // 指示灯
        drawCircle(color = accent, radius = 5f, center = Offset(w * 0.80f, h * 0.45f))
        val path = Path().apply {
            moveTo(w * 0.18f, h * 0.83f)
            lineTo(w * 0.82f, h * 0.83f)
        }
        drawPath(path, color = outline.copy(alpha = 0.25f), style = Stroke(width = 2f))
    }
}

@Composable
fun SettingsDialog(
    monochrome: Boolean,
    copies: Int,
    printPreview: Boolean,
    onMonochromeChange: (Boolean) -> Unit,
    onCopiesChange: (Int) -> Unit,
    onPrintPreviewChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("打印设置", fontWeight = FontWeight.Bold, color = Ink, fontSize = 20.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("颜色", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = Muted)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ChoiceChip("黑白", monochrome, Modifier.weight(1f)) { onMonochromeChange(true) }
                    ChoiceChip("彩色", !monochrome, Modifier.weight(1f)) { onMonochromeChange(false) }
                }
                Spacer(Modifier.height(4.dp))
                Text("打印几份", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = Muted)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf(1, 2, 3).forEach { n ->
                        ChoiceChip("$n 份", copies == n, Modifier.weight(1f)) { onCopiesChange(n) }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "打印预览",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = Ink,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = printPreview,
                        onCheckedChange = onPrintPreviewChange,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = White,
                            checkedTrackColor = Green,
                            uncheckedThumbColor = White,
                            uncheckedTrackColor = Color(0xFFCFDCD7),
                        ),
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss, colors = ButtonDefaults.buttonColors(containerColor = Green)) {
                Text("完成", color = White)
            }
        },
    )
}

@Composable
fun WebPrintDialog(
    enabled: Boolean,
    address: String?,
    error: String?,
    keepAliveOk: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    onCopyAddress: () -> Unit,
    onOpenBrowser: () -> Unit,
    onOpenKeepAliveSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("网页打印", fontWeight = FontWeight.Bold, color = Ink, fontSize = 20.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("开启网页打印", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = Ink)
                        Text("让同一 Wi-Fi 的设备发文件到手机打印", fontSize = 13.sp, color = Muted)
                    }
                    Switch(
                        checked = enabled,
                        onCheckedChange = onEnabledChange,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = White,
                            checkedTrackColor = Green,
                            uncheckedThumbColor = White,
                            uncheckedTrackColor = Color(0xFFCFDCD7),
                        ),
                    )
                }
                if (enabled) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFFE7F6EE))
                            .clickable(onClick = onCopyAddress)
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                    ) {
                        Column {
                            Text("在浏览器打开这个地址", fontSize = 13.sp, color = Muted)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                address ?: "正在获取局域网地址…",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = Ink,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text("点一下可复制", fontSize = 12.sp, color = Green)
                        }
                    }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (keepAliveOk) Color(0xFFE7F6EE) else Color(0xFFFFF1DF))
                            .clickable(onClick = onOpenKeepAliveSettings)
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (keepAliveOk) "电池优化已关闭" else "锁屏可能被系统暂停",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (keepAliveOk) Color(0xFF136F4C) else Color(0xFF9A5B12),
                            )
                            Text(
                                if (keepAliveOk) "点此设置自启动 / 后台运行" else "点此允许后台运行、关闭电池优化",
                                fontSize = 12.sp,
                                color = Muted,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (keepAliveOk) "设置" else "去开启",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (keepAliveOk) Green else Color(0xFFB86B14),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TextButton(onClick = onCopyAddress) { Text("复制地址", color = Green) }
                        TextButton(onClick = onOpenBrowser) { Text("打开网页", color = Green) }
                    }
                }
                if (error != null) {
                    Text(error, fontSize = 13.sp, color = Color(0xFFC64545))
                }
                Text(
                    "用法：电脑、平板或其他手机连上同一个 Wi-Fi，打开上面的网页，选照片或 PDF 点「开始打印」，文件会直接送到这台手机出纸。颜色和份数可在网页上选，不用装任何软件。\n" +
                        "锁屏也能继续打印和传文件：在系统设置里给「快印」允许后台运行、允许自启动、锁定后台并关闭电池优化；打印过程中请勿拔插 USB 线。",
                    fontSize = 13.sp,
                    color = Muted,
                    lineHeight = 20.sp,
                )
            }
        },
        confirmButton = {
            Button(onClick = onDismiss, colors = ButtonDefaults.buttonColors(containerColor = Green)) {
                Text("完成", color = White)
            }
        },
    )
}

@Composable
private fun ChoiceChip(
    label: String,
    selected: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) Green else Line)
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = if (selected) White else Ink)
    }
}

@Composable
fun SimpleInfoDialog(
    title: String,
    body: String,
    confirmLabel: String = "知道了",
    onDismiss: () -> Unit,
    extraAction: (() -> Unit)? = null,
    extraLabel: String? = null,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.Bold, color = Ink, fontSize = 20.sp) },
        text = { Text(body, fontSize = 16.sp, color = Ink, lineHeight = 24.sp) },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = Green),
            ) { Text(confirmLabel, color = White) }
        },
        dismissButton = if (extraAction != null) {
            { TextButton(onClick = extraAction) { Text(extraLabel ?: "重试", color = Green) } }
        } else null,
    )
}
