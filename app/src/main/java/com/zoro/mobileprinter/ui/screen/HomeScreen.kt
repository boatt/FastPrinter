package com.zoro.mobileprinter.ui.screen

import com.zoro.mobileprinter.R
import androidx.annotation.StringRes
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
import androidx.compose.ui.res.stringResource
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
    @param:StringRes val labelRes: Int,
) {
    BOOTING(Color(0xFF9AAAB0), R.string.status_booting),
    PRINTER_MISSING(Color(0xFFF09A38), R.string.status_missing),
    DRIVER_MISMATCH(Color(0xFFF09A38), R.string.status_mismatch),
    READY(Color(0xFF2FB583), R.string.status_ready),
    PRINTING(Color(0xFF2FB583), R.string.status_printing),
    FAULT(Color(0xFFE05252), R.string.status_fault),
}

data class HomeState(
    val connected: Boolean,
    val printerName: String,
    val connectionText: String,
    val todayPages: Int,
    val message: String?,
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
            Text(stringResource(R.string.app_name), fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Ink)
            Spacer(Modifier.weight(1f))
            CircleIconButton(Icons.AutoMirrored.Rounded.HelpOutline, stringResource(R.string.help), onHelp)
            Spacer(Modifier.width(8.dp))
            CircleIconButton(Icons.Rounded.Settings, stringResource(R.string.settings), onSettings)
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
                Text(stringResource(R.string.close), fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Green)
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
                            stringResource(state.deviceStatus.labelRes),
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
                            Text(stringResource(R.string.home_connection), fontSize = 13.sp, color = Muted)
                            Spacer(Modifier.height(4.dp))
                            Text(if (state.connected) stringResource(R.string.home_usb_direct) else stringResource(R.string.home_not_connected), fontSize = 19.sp, fontWeight = FontWeight.SemiBold, color = Ink)
                        }
                        Box(Modifier.width(1.dp).height(44.dp).background(White.copy(alpha = 0.7f)))
                        Spacer(Modifier.width(18.dp))
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.home_today), fontSize = 13.sp, color = Muted)
                            Spacer(Modifier.height(4.dp))
                            Text(stringResource(R.string.home_pages, state.todayPages), fontSize = 19.sp, fontWeight = FontWeight.SemiBold, color = Ink)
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
                title = stringResource(R.string.home_print_file),
                subtitle = stringResource(R.string.home_print_file_sub),
                onClick = onPickFile,
            )
            BigActionCard(
                modifier = Modifier.weight(1f),
                filled = false,
                icon = Icons.Rounded.Print,
                title = stringResource(R.string.home_test_page),
                subtitle = stringResource(R.string.home_test_page_sub),
                onClick = onTestPage,
            )
        }

        Spacer(Modifier.height(26.dp))
        Text(stringResource(R.string.home_device_manager), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Ink)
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
                    title = stringResource(R.string.diag_title),
                    value = if (state.connected) stringResource(R.string.toast_all_ok) else stringResource(R.string.home_check),
                    onClick = onDiagnose,
                )
                Divider()
                DeviceRow(
                    icon = Icons.Rounded.History,
                    iconBg = Color(0xFFE6F7F0),
                    iconTint = Green,
                    title = stringResource(R.string.hist_title),
                    value = when {
                        state.activeCount > 0 -> stringResource(R.string.home_printing_count, state.activeCount)
                        state.historyCount > 0 -> stringResource(R.string.home_history_count, state.historyCount)
                        else -> stringResource(R.string.home_view_all)
                    },
                    onClick = onHistory,
                )
                Divider()
                DeviceRow(
                    icon = Icons.Rounded.Language,
                    iconBg = Color(0xFFE6F0FF),
                    iconTint = Color(0xFF3B82C4),
                    title = stringResource(R.string.web_title),
                    value = if (state.webServerOn) stringResource(R.string.home_web_on) else stringResource(R.string.home_web_off),
                    onClick = onWebPrint,
                )
                Divider()
                DeviceRow(
                    icon = Icons.Rounded.Smartphone,
                    iconBg = Color(0xFFE6F7F0),
                    iconTint = Green,
                    title = stringResource(R.string.peer_title),
                    value = if (state.peerDeviceCount > 0) stringResource(R.string.home_peer_count, state.peerDeviceCount) else stringResource(R.string.home_peer_off),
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
            stringResource(R.string.home_wireless_on),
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
                contentDescription = stringResource(R.string.home_copy_wireless),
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
                contentDescription = stringResource(R.string.home_temp_hide),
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
        title = { Text(stringResource(R.string.web_title), fontWeight = FontWeight.Bold, color = Ink, fontSize = 20.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.web_enable), fontSize = 16.sp, fontWeight = FontWeight.Medium, color = Ink)
                        Text(stringResource(R.string.web_enable_desc), fontSize = 13.sp, color = Muted)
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
                            Text(stringResource(R.string.web_open_address), fontSize = 13.sp, color = Muted)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                address ?: stringResource(R.string.web_getting_address),
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = Ink,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(stringResource(R.string.web_tap_copy), fontSize = 12.sp, color = Green)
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
                                if (keepAliveOk) stringResource(R.string.toast_battery_off) else stringResource(R.string.web_sleep_warn),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (keepAliveOk) Color(0xFF136F4C) else Color(0xFF9A5B12),
                            )
                            Text(
                                if (keepAliveOk) stringResource(R.string.web_battery_hint) else stringResource(R.string.web_sleep_action),
                                fontSize = 12.sp,
                                color = Muted,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (keepAliveOk) stringResource(R.string.settings) else stringResource(R.string.go_enable),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (keepAliveOk) Green else Color(0xFFB86B14),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TextButton(onClick = onCopyAddress) { Text(stringResource(R.string.copy_address), color = Green) }
                        TextButton(onClick = onOpenBrowser) { Text(stringResource(R.string.open_web), color = Green) }
                    }
                }
                if (error != null) {
                    Text(error, fontSize = 13.sp, color = Color(0xFFC64545))
                }
                Text(
                    stringResource(R.string.web_usage) + "\n" + stringResource(R.string.web_keepalive),
                    fontSize = 13.sp,
                    color = Muted,
                    lineHeight = 20.sp,
                )
            }
        },
        confirmButton = {
            Button(onClick = onDismiss, colors = ButtonDefaults.buttonColors(containerColor = Green)) {
                Text(stringResource(R.string.done), color = White)
            }
        },
    )
}

@Composable
fun SimpleInfoDialog(
    title: String,
    body: String,
    confirmLabel: String = stringResource(R.string.got_it),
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
            { TextButton(onClick = extraAction) { Text(extraLabel ?: stringResource(R.string.retry), color = Green) } }
        } else null,
    )
}
